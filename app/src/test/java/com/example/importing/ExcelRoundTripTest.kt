package com.example.importing

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DeliveryStage
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentMethod
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A studio's whole book of orders goes out to Excel and comes back with nothing changed. */
class ExcelRoundTripTest {
    private val now = at(2026, 12, 27, 10)
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, min, 0) }.timeInMillis

    private val names = listOf("منى أحمد", "أ. هبة عليّ", "John O'Neil", "Sara & Karim", "محمد Ahmed", "شركة \"النور\" <للأفراح>", "عبد الرحمٰن ١٢")
    private val places = listOf("", "قاعة الماسة، مدينة نصر", "Four Seasons - Nile Plaza", "=HYPERLINK(1)", "شارع ٩")
    private val packs = listOf("باقة ذهبية", "Gold package", "سيشن خطوبة", "001")

    private fun studio(count: Int): List<Booking> = (0 until count).map { i ->
        val status = BookingStatus.entries[i % BookingStatus.entries.size]
        val total = when (i % 7) { 0 -> 0.0; 1 -> 4999.5; 2 -> 1250.25; else -> 1000.0 * (i % 30 + 1) }
        val deposit = when { total == 0.0 -> 0.0; i % 5 == 0 -> total; i % 5 == 1 -> 0.0; else -> Math.round(total * 25) / 100.0 }
        val time = i % 3 == 0
        Booking(
            id = "b$i",
            receiptNumber = when (i % 4) { 0 -> "%05d".format(i); 1 -> "FS-26%06d".format(i); 2 -> "R/$i"; else -> "$i" },
            clientName = names[i % names.size],
            clientPhone = if (i % 11 == 0) "" else "010%08d".format(i),
            clientPhone2 = if (i % 6 == 0 && i % 11 != 0) "+20115%07d".format(i) else "",
            occasionType = listOf("زفاف", "حنة + Henna night في البيت", "", "Birthday")[i % 4],
            packageName = packs[i % packs.size],
            sessionDateMillis = if (i % 13 == 0) 0L else at(2025 + i % 3, 1 + i % 12, 1 + i % 28, if (time) i % 24 else 12, if (time) 5 * (i % 12) else 0),
            hasExplicitTime = time && i % 13 != 0,
            location = places[i % places.size],
            status = status.name,
            totalAmount = total,
            depositAmount = deposit,
            paymentMethod = PaymentMethod.entries[i % PaymentMethod.entries.size].name,
            photographerName = listOf("", "كريم", "Sara")[i % 3],
            photographerFee = if (i % 3 == 0) 0.0 else 700.5,
            printCost = if (i % 2 == 0) 0.0 else 250.75,
            deliveryStage = DeliveryStage.entries[i % DeliveryStage.entries.size].name,
            deliveryDate = if (i % 4 == 0) "2027-01-%02d".format(1 + i % 28) else "",
            notes = if (i % 9 == 0) "سطر أول\nسطر تاني، =1+1" else ""
        )
    }

    private fun read(orders: List<Booking>) = ImportFileReader.read("x.xlsx", BookingExcelFiles.export(orders, emptyList()))
    private fun plan(book: ImportWorkbook, existing: List<Booking>) =
        BookingImportPlanner.plan(book.sheets.flatMap { ImportColumns.tablesOf(it) }, existing, emptyList(), null, now)

    /** Everything the file carries. */
    private fun facts(b: Booking) = listOf(
        b.receiptNumber, b.clientName, b.resolvedPhones(), b.occasionType, b.packageName, b.sessionDateMillis, b.hasExplicitTime,
        b.location, b.status, b.totalAmount, b.depositAmount, b.remainingAmount(), b.paymentMethod, b.photographerName,
        b.photographerFee, b.printCost, b.deliveryStage, b.deliveryDate, b.notes
    )

    @Test
    fun `importing the app's own file over the same orders changes nothing`() {
        val orders = studio(3000)
        val rows = plan(read(orders), orders).rows
        assertEquals(3000, rows.size)
        val odd = rows.filter { it.state != RowState.SAME }
        assertTrue(
            "${odd.size} rows differ: " + odd.take(6).joinToString("\n") { "${it.number} ${it.state} ${it.title} ${it.changes} ${it.problems.map { p -> p.text.en }} ${it.duplicateReason?.en}" },
            odd.isEmpty()
        )
    }

    @Test
    fun `importing it into an empty app brings every order back as it was`() {
        val orders = studio(3000)
        val plan = plan(read(orders), emptyList())
        val everything = plan.rows.filter { RowAction.ADD in it.allowed }.associate { it.key to RowAction.ADD }
        var next = 0
        val back = ImportCommit.build(plan, everything, emptyList(), sendToTeam = false, markPendingSync = false, nowMillis = now) { "NEW${next++}" }.creates
        val byReceipt = back.associateBy { it.receiptNumber }
        val wrong = orders.mapNotNull { o ->
            val b = byReceipt[o.receiptNumber] ?: return@mapNotNull "${o.receiptNumber} missing"
            facts(o).zip(facts(b)).filter { (x, y) -> x != y }.takeIf { it.isNotEmpty() }?.let { "${o.receiptNumber}: $it" }
        }
        assertTrue("${wrong.size} orders came back different:\n" + wrong.take(12).joinToString("\n"), wrong.isEmpty())
        assertEquals(0, next)
        assertEquals(orders.sumOf { it.depositAmount }, back.sumOf { b -> PaymentHistoryCodec.parse(b.paymentHistory).sumOf { it.amount } }, 0.01)
    }

    @Test
    fun `damaged and empty rows are reported and the good ones still come in`() {
        val text = "رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ,المدفوع\n" +
            "001,منى,01012345678,15/05/2027,0,0\n" +
            "002,منى,,15/05/2027,5000,\n" +
            "003,منى,01112345678,35/15/2027,5000,100\n" +
            "004,منى,01212345678,16/05/2027,خمسة,100\n" +
            ",,,,,\n" +
            "005,,01512345678,17/05/2027,5000,6000\n" +
            "006,هبة,01512345679,17/05/2027,#REF!,\n"
        val plan = plan(ImportFileReader.read("a.csv", text.toByteArray()), emptyList())
        val states = plan.rows.associate { it.number to it.state }
        assertEquals("0 is a real total", 0.0, plan.rows.first { it.number == 2 }.booking!!.totalAmount, 0.0)
        assertEquals("001", plan.rows.first { it.number == 2 }.booking!!.receiptNumber)
        listOf(4, 5, 8).forEach { assertEquals("row $it", RowState.ERROR, states[it]) }
        assertTrue("$states", states[7] == RowState.ERROR || states[7] == RowState.REVIEW)
        assertTrue("one name, different orders", plan.rows.none { it.state == RowState.DUPLICATE })
    }
}
