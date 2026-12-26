package com.example

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentRecord
import com.example.data.StudioRepository
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.SheetBookingRow
import com.example.sync.SheetField
import com.example.sync.SheetMergePlan
import com.example.sync.SheetMergePlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetMergePlannerTest {

    private val day = GoogleSheetsSyncClient.parseSessionMillis("20/08/2099")

    private fun order(
        receipt: String = "1001", id: String = "b$receipt", name: String = "منى علي", phone: String = "01012345678",
        change: Booking.() -> Booking = { this }
    ) = Booking(
        id = id, receiptNumber = receipt, clientName = name, clientPhone = phone, occasionType = "زفاف", packageName = "باقة ذهبية",
        sessionDateMillis = day, location = "قاعة النيل", totalAmount = 5000.0, depositAmount = 1000.0, photographerName = "أحمد",
        printCost = 300.0, status = BookingStatus.CONFIRMED.name, syncedToSheet = true, pendingSync = false,
        paymentHistory = PaymentHistoryCodec.serialize(listOf(PaymentRecord(1000.0, "CASH", 1_000L, "عربون")))
    ).change()

    /** The row the app itself writes for an order, with some cells changed by hand in the sheet. */
    private fun cells(order: Booking, vararg edits: Pair<String, Any?>): Map<String, Any?> =
        GoogleSheetsSyncClient.buildBookingFieldsMap(order) + edits

    private fun rows(vararg cells: Map<String, Any?>): List<SheetBookingRow> {
        fun json(v: Any?) = if (v is Number) v.toString() else "\"${v?.toString().orEmpty().replace("\"", "\\\"")}\""
        val body = cells.joinToString(",") { row -> row.entries.joinToString(",", "{", "}") { "\"${it.key}\":${json(it.value)}" } }
        val result = GoogleSheetsSyncClient.parseBookingsFromSheetResponse("{\"bookings\":[$body]}", "owner")
        assertTrue(result.message, result.success)
        return result.rows
    }

    private fun plan(rows: List<SheetBookingRow>, vararg app: Booking, seen: List<Booking> = app.toList(), deleted: List<String> = emptyList()): SheetMergePlan =
        SheetMergePlanner.plan(rows, seen, app.toList(), deleted)

    private fun SheetMergePlan.isQuiet() = creates.isEmpty() && updates.isEmpty() && issues.isEmpty()

    @Test
    fun `what the app wrote comes back without changing anything`() {
        val plain = order()
        val rich = order("1002") {
            copy(
                clientPhone2 = "01199887766", extrasSummary = "ألبوم:500 | درون:300", extrasTotal = 800.0, hasExplicitTime = true,
                sessionDateMillis = GoogleSheetsSyncClient.parseSessionMillis("20/08/2099 18:30"), totalAmount = 5000.5
            )
        }
        val noOccasion = order("1003") { copy(occasionType = "") }
        val foreign = order("1004", phone = "+447911123456")
        val formula = order("1005", name = "=SUM(1)") { copy(location = "-القاعة", photographerName = "@أحمد") }
        for (o in listOf(plain, rich, noOccasion, foreign, formula)) {
            assertTrue(o.receiptNumber, plan(rows(cells(o)), o).isQuiet())
        }
    }

    @Test
    fun `text that looks like a formula goes up as text`() {
        val sent = GoogleSheetsSyncClient.buildBookingFieldsMap(order(name = "=IMPORTXML(1)") { copy(location = "+قاعة") })
        assertEquals("'=IMPORTXML(1)", sent["clientName"])
        assertEquals("'+قاعة", sent["location"])
        assertEquals("01012345678", sent["phone"])
        assertEquals("=IMPORTXML(1)", rows(sent).single().booking.clientName)
    }

    @Test
    fun `empty cells never wipe an order`() {
        val o = order()
        val empty = cells(o).mapValues { (k, v) -> if (k == "receiptId" || k == "clientName") v else "" }
        assertTrue(plan(rows(empty), o).isQuiet())
        assertTrue(plan(rows(mapOf("receiptId" to "1001", "clientName" to "")), o).isQuiet())
    }

    @Test
    fun `unreadable cells change nothing and are reported with their row`() {
        val o = order()
        val result = plan(rows(cells(o, "totalAmount" to "#REF!", "deposit" to "الف", "eventDate" to "قريب", "phone" to "0101")), o)
        assertTrue(result.updates.isEmpty())
        assertEquals(4, result.issues.size)
        assertTrue(result.issues.all { it.rowNumber == 2 && it.clientName == "منى علي" })
    }

    @Test
    fun `a zero in the sheet keeps the app's amount and says so`() {
        val o = order()
        val result = plan(rows(cells(o, "totalAmount" to 0, "deposit" to "0", "printCost" to 0)), o)
        assertTrue(result.updates.isEmpty())
        assertEquals(3, result.issues.size)
    }

    @Test
    fun `real corrections in the sheet reach only their own fields`() {
        val o = order { copy(clientPhone2 = "01199887766", venueLat = 30.0, venueLng = 31.0) }
        val result = plan(rows(cells(o, "phone" to 1055555555, "totalAmount" to "6,500", "location" to "قاعة القمر", "eventDate" to "21/8/99")), o)
        val update = result.updates.single()
        assertEquals(setOf(SheetField.PHONE, SheetField.TOTAL, SheetField.LOCATION), update.fields - SheetField.DATE)
        assertEquals("01055555555", update.after.clientPhone)
        assertEquals("01199887766", update.after.clientPhone2)
        assertEquals(6500.0, update.after.totalAmount, 0.0)
        assertEquals(null, update.after.venueLat)
        assertEquals("21/08/2099", GoogleSheetsSyncClient.formatEventDateDdMmYyyy(update.after.sessionDateMillis))
        assertEquals(o.paymentHistory, update.after.paymentHistory)
        assertEquals(o.depositAmount, update.after.depositAmount, 0.0)
    }

    @Test
    fun `money is read the way it is written`() {
        val o = order()
        fun total(cell: Any) = plan(rows(cells(o, "totalAmount" to cell)), o)
        assertEquals(1500.0, total("1 500").updates.single().after.totalAmount, 0.0)
        assertEquals(7000.0, total("7000 ج.م").updates.single().after.totalAmount, 0.0)
        assertEquals(1, total("5.000").issues.size)
        assertTrue(total("5.000").updates.isEmpty())
    }

    @Test
    fun `a new day keeps the hour the app knows`() {
        val o = order { copy(sessionDateMillis = GoogleSheetsSyncClient.parseSessionMillis("20/08/2099 18:30"), hasExplicitTime = true) }
        val after = plan(rows(cells(o, "eventDate" to "22/08/2099", "offer" to "باقة ذهبية")), o).updates.single().after
        assertEquals(GoogleSheetsSyncClient.parseSessionMillis("22/08/2099 18:30"), after.sessionDateMillis)
        assertTrue(after.hasExplicitTime)
    }

    @Test
    fun `orders waiting to go up or edited during the sync are left alone`() {
        val o = order()
        val sheet = rows(cells(o, "location" to "مكان قديم"))
        assertTrue(plan(sheet, o.copy(pendingSync = true)).updates.isEmpty())
        assertTrue(plan(sheet, o.copy(syncedToSheet = false)).updates.isEmpty())
        assertTrue(plan(sheet, o, seen = listOf(o.copy(totalAmount = 4000.0))).updates.isEmpty())
        assertTrue(plan(sheet, o, seen = emptyList()).updates.isEmpty())
        assertEquals(1, plan(sheet, o).updates.size)
    }

    @Test
    fun `a payment the sheet has not seen is sent again, not undone`() {
        val paid = order {
            copy(depositAmount = 3000.0, paymentHistory = PaymentHistoryCodec.serialize(listOf(PaymentRecord(1000.0, "CASH", 1_000L), PaymentRecord(2000.0, "CASH", 2_000L))))
        }
        for (o in listOf(paid, paid.copy(status = BookingStatus.COMPLETED.name))) {
            val update = plan(rows(cells(o, "deposit" to 1000)), o).updates.single()
            assertTrue(update.sendAgain)
            assertTrue(update.fields.isEmpty())
            assertEquals(3000.0, update.after.depositAmount, 0.0)
        }
        assertEquals(3500.0, plan(rows(cells(paid, "deposit" to 3500)), paid).updates.single().after.depositAmount, 0.0)
    }

    @Test
    fun `finished orders take only a payment and cancelled ones nothing`() {
        val done = order { copy(status = BookingStatus.COMPLETED.name) }
        val update = plan(rows(cells(done, "deposit" to 5000, "location" to "غيره", "totalAmount" to 9000)), done).updates.single()
        assertEquals(setOf(SheetField.DEPOSIT), update.fields)
        val cancelled = order { copy(status = BookingStatus.CANCELLED.name) }
        assertTrue(plan(rows(cells(cancelled, "deposit" to 5000)), cancelled).isQuiet())
    }

    @Test
    fun `fees set per member and a profit formula never become the photographer's fee`() {
        val o = order { copy(photographerFee = 700.0) }
        assertTrue(plan(rows(cells(o, "netProfit" to 1000)), o).updates.isEmpty())
        val team = order { copy(crewFees = mapOf("k" to 400.0)) }
        assertTrue(plan(rows(cells(team, "photographerFee" to 900)), team).updates.isEmpty())
        assertEquals(900.0, plan(rows(cells(o, "photographerFee" to 900)), o).updates.single().after.photographerFee, 0.0)
    }

    @Test
    fun `rows without a receipt keep their order when the sheet is sorted`() {
        fun row(name: String, phone: String) = mapOf("receiptId" to "", "clientName" to name, "phone" to phone, "occasion" to "زفاف", "eventDate" to "20/08/2099", "totalAmount" to 3000, "deposit" to 500)
        val a = row("منى علي", "01012345678")
        val b = row("سارة حسن", "01112345678")
        val first = plan(rows(a, b)).creates
        val saved = first.map { it.copy(id = StudioRepository.deterministicSheetDocId(it.receiptNumber)) }.toTypedArray()
        assertEquals(2, saved.map { it.receiptNumber }.toSet().size)
        assertTrue(plan(rows(b, a), *saved).isQuiet())
        // Orders brought in by an older version, whose number came from the row's place.
        val old = rows(a, b).map { it.booking.copy(id = "old${it.rowNumber}", receiptNumber = it.legacyReceipt) }.toTypedArray()
        assertTrue(plan(rows(b, a), *old).isQuiet())
        // A corrected date moves the same order.
        val moved = plan(rows(a + ("eventDate" to "25/08/2099"), b), *saved)
        assertTrue(moved.creates.isEmpty())
        assertEquals(setOf(SheetField.DATE), moved.updates.single().fields)
        // A second shoot for the same client is its own order, wherever its row is.
        val second = plan(rows(a + ("eventDate" to "25/09/2099"), a, b), *saved)
        assertEquals(1, second.creates.size)
        assertTrue(second.updates.isEmpty())
        // Deleted in the app: it stays deleted.
        assertTrue(plan(rows(a), deleted = listOf(first[0].receiptNumber)).isQuiet())
    }

    @Test
    fun `rows the app cannot read are reported instead of saved wrong`() {
        val good = mapOf("receiptId" to "7", "clientName" to "هدى", "phone" to "01012345678", "eventDate" to "15/08/26", "totalAmount" to 3000, "deposit" to 500)
        val created = plan(rows(good)).creates.single()
        assertEquals("15/08/2026", GoogleSheetsSyncClient.formatEventDateDdMmYyyy(created.sessionDateMillis))
        for (bad in listOf("eventDate" to "31/02/2026", "totalAmount" to "5.000", "deposit" to "-200")) {
            val result = plan(rows(good + bad))
            assertTrue(bad.toString(), result.creates.isEmpty())
            assertEquals(1, result.issues.size)
        }
        val oddPhone = plan(rows(good + ("phone" to "رقم أخوها 123")))
        assertEquals("", oddPhone.creates.single().clientPhone)
        assertTrue(oddPhone.creates.single().notes.contains("رقم أخوها 123"))
        assertEquals(1, oddPhone.issues.size)
        assertTrue(plan(rows(good + ("eventDate" to ""))).creates.single().sessionDateMillis == 0L)
    }

    @Test
    fun `repeated receipts are reported and never mixed`() {
        val o = order()
        val twice = plan(rows(cells(o), cells(o, "clientName" to "حد تاني", "location" to "غيره")), o)
        assertTrue(twice.updates.isEmpty())
        assertEquals(3, twice.issues.single().rowNumber)

        val other = order(id = "x", name = "سلمى") { copy(sessionDateMillis = day + 86_400_000L * 3) }
        val shared = plan(rows(cells(o, "location" to "قاعة جديدة")), o, other)
        assertEquals("b1001", shared.updates.single().before.id)
        val stranger = plan(rows(cells(o, "clientName" to "اسم مختلف")), o, other)
        assertTrue(stranger.updates.isEmpty() && stranger.creates.isEmpty())
        assertEquals(1, stranger.issues.size)
    }

    @Test
    fun `only words that end an order change its status, and a reopened one stays open`() {
        val o = order()
        assertTrue(plan(rows(cells(o, "calendarStatus" to "Added")), o).isQuiet())
        assertEquals(BookingStatus.CANCELLED.name, plan(rows(cells(o, "calendarStatus" to "ملغي")), o).updates.single().after.status)
        val done = rows(cells(o, "status" to "مكتمل"))
        assertEquals(BookingStatus.COMPLETED.name, plan(done, o).updates.single().after.status)
        assertTrue(SheetMergePlanner.plan(done, listOf(o), listOf(o), reopenedIds = setOf(o.id)).updates.isEmpty())
        assertFalse(SheetMergePlanner.sameContent(o, o.copy(depositAmount = 2.0)))
    }

    @Test
    fun `a deletion waits under its own id, the same one the iPhone uses`() {
        assertEquals("del_fs-1001", StudioRepository.sheetDeletionId("fs-1001"))
        assertEquals("del__-1_wgzv", StudioRepository.sheetDeletionId("ا-1"))
        assertTrue(StudioRepository.sheetDeletionId("إيصال 5") != StudioRepository.sheetDeletionId("إيصار 5"))
    }

    @Test
    fun `a deposit written in the sheet confirms the order, like a payment in the app`() {
        val waiting = order { copy(status = BookingStatus.PENDING.name, depositAmount = 0.0, paymentHistory = "") }
        val update = plan(rows(cells(waiting, "deposit" to 1500)), waiting).updates.single()
        assertEquals(1500.0, update.after.depositAmount, 0.0)
        assertEquals(BookingStatus.CONFIRMED.name, update.after.status)
        assertTrue(update.fields.toString(), SheetField.STATUS in update.fields)
    }
}
