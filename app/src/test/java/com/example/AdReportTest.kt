package com.example

import com.example.InventedStudios.items
import com.example.InventedStudios.millis
import com.example.InventedStudios.month
import com.example.InventedStudios.objects
import com.example.InventedStudios.record
import com.example.data.AdBudgetKind
import com.example.data.AdImport
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.AdSlot
import com.example.data.BusinessDays
import com.example.data.MoneyInsights
import com.example.data.OrderSource
import com.example.data.OrderSources
import com.example.data.SourceKind
import com.example.data.StudioExpense
import com.example.data.WaitingSource
import com.example.importing.AdColumn
import com.example.importing.AdProblem
import com.example.importing.AdReportReader
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The same cases as the iPhone app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdReportTest {
    private val cases = JSONObject(InventedStudios.text("ad_report_cases.json"))
    private val note = cases.getJSONArray("notes").getJSONObject(0)
    private fun records(list: JSONArray): List<AdRecord> = list.objects().map(::record)
    private fun JSONObject.numberOrNull(name: String) = if (isNull(name)) null else getDouble(name)

    @Test
    fun readsEveryReport() {
        for (c in cases.getJSONArray("reports").objects()) {
            val title = c.getString("title")
            val sheet = AdReportReader.sheetOf(c.getJSONArray("grid").items().map { row -> (row as JSONArray).items().map { it?.toString().orEmpty() } })
            val chosen = c.optJSONObject("choose")?.let { o -> o.keys().asSequence().associate { AdColumn.valueOf(it) to o.getInt(it) } }.orEmpty()
            val columns = AdReportReader.guessColumns(sheet) + chosen
            val report = AdReportReader.read(sheet, columns, c.getDouble("rate"), c.getString("today"))
            val problems = c.optJSONArray("problems")?.objects().orEmpty().map {
                AdProblem(
                    AdProblem.Code.valueOf(it.getString("code")), it.optInt("row"), it.optString("text"), it.optString("from"), it.optString("to"), it.optString("campaign")
                )
            }
            assertEquals(title, problems, report.problems)
            if (problems.isNotEmpty()) continue
            assertEquals(title, records(c.getJSONArray("records")), report.records)
            assertEquals(title, c.getString("currency"), AdReportReader.currencyOf(sheet.headers[columns.getValue(AdColumn.SPEND)]))
            assertEquals(title, listOf(c.getString("from"), c.getString("to")), listOf(report.from, report.to))
            assertEquals(title, c.getDouble("spend"), report.spend, 0.0)
            assertEquals(title, c.numberOrNull("messages"), report.messages)
            assertEquals(title, listOf(c.getBoolean("byDay"), c.getBoolean("byHour")), listOf(report.byDay, report.byHour))
        }
    }

    @Test
    fun joinsANewerReportWithAnOlderOne() {
        for (c in cases.getJSONArray("merges").objects()) {
            fun at(name: String) = if (c.isNull(name)) null else record(c.getJSONObject(name))
            assertEquals(c.getString("title"), at("expected"), AdRecords.merge(at("old"), at("fresh")!!))
        }
    }

    @Test
    fun isWrittenAsAnExpenseAndReadBackTheSame() {
        for (c in cases.getJSONArray("notes").objects()) {
            val r = record(c.getJSONObject("record"))
            val e = AdRecords.expense(r)
            assertEquals(r.id, e.id)
            assertEquals(c.getString("note"), e.note)
            assertEquals(c.getDouble("amount"), e.amount, 0.0)
            assertEquals(c.getInt("day"), BusinessDays.dayOfMonth(BusinessDays.dayOf(e.dateMillis)))
            assertEquals(r, AdRecords.read(e))
        }
    }

    @Test
    fun fitsAFullMonthIntoTheNote() {
        val days = (1..31).map { AdSlot(it, 1234.56, 123.0) }
        val hours = (0..23).map { AdSlot(it, 1234.56, 123.0) }
        val whole = AdRecords.daysMask(1, 31)
        val full = record(note.getJSONObject("record")).copy(
            month = 2026 * 12 + 11, days = days, hours = hours, covered = whole, hoursCovered = whole, interested = 99.0, budget = 5000.5, budgetKind = AdBudgetKind.DAILY
        )
        assertTrue(AdRecords.note(full).length <= 1000)
        assertEquals(days, AdRecords.read(AdRecords.expense(full))?.days)
    }

    @Test
    fun neverCountsTheSameAdsTwice() {
        for (c in cases.getJSONArray("imports").objects()) {
            val title = c.getString("title")
            val typed = c.getJSONArray("expenses").objects().mapIndexed { i, e ->
                StudioExpense(id = "e$i", title = "إعلانات", category = e.getString("category"), amount = e.getDouble("amount"), dateMillis = millis(e.getString("date"), 12))
            }
            val old = records(c.getJSONArray("old"))
            val fresh = records(c.getJSONArray("fresh"))
            val expenses = typed + old.map(AdRecords::expense)
            val plan = AdRecords.planImport(fresh, expenses, c.getBoolean("sameAds"))
            assertEquals(title, AdImport(records(c.getJSONArray("records")), c.getJSONArray("conflicts").items().map { it.toString() }, c.getInt("updated")), plan)
            assertEquals(title, c.getDouble("typed"), AdRecords.typedByHand(fresh.map { it.month }.toSet(), expenses).sumOf { it.amount }, 0.0)
            assertEquals(title, records(c.getJSONArray("restored")), AdRecords.costsToRestore(expenses))
            val after = typed + old.filter { o -> plan.records.none { it.id == o.id } }.map(AdRecords::expense) + plan.records.map(AdRecords::expense)
            assertEquals(title, c.getDouble("reported"), AdRecords.reportedCost(millis("2026-12-15", 12), after), 0.0)
        }
    }

    @Test
    fun listsTheCampaignsNewestFirstAndNeverAsAMonthlyBill() {
        fun make(name: String, at: String, spend: Double) =
            AdRecords.expense(record(note.getJSONObject("record")).copy(id = AdRecords.idOf(month(at), name), campaign = name, month = month(at), spend = spend))
        val list = listOf(make("خطوبة", "2026-10", 100.0), make("خطوبه", "2026-11", 100.0), make("أفراح", "2026-11", 900.0), make("قديمة", "2026-09", 900.0))
        assertEquals(listOf("أفراح", "خطوبه", "قديمة"), AdRecords.campaignNames(list))
        assertEquals(emptyList<Any>(), MoneyInsights.missingRecurringExpenses(list, millis("2026-12-20")))
    }

    @Test
    fun readsNumbersCurrenciesAndIds() {
        for (pair in cases.getJSONArray("numbers").items()) {
            val (text, value) = (pair as JSONArray).items()
            assertEquals(text.toString(), (value as Number?)?.toDouble(), AdReportReader.readNumber(text.toString()))
        }
        assertEquals(listOf("EGP", "EGP", "EGP", "USD", "USD", "EGP", ""), listOf("ج.م", "جنيه", "EGP", "usd", "$", "ج.م.", "غيره").map(AdReportReader::currencyCode))
        assertEquals("ad_202612_byy91g1e218ja", AdRecords.idOf(month("2026-12"), "A"))
        assertEquals(AdRecords.idOf(month("2026-12"), "افراح الشتا"), AdRecords.idOf(month("2026-12"), " أفراح  الشتا "))
        assertNotEquals(AdRecords.idOf(month("2026-12"), "أفراح الشتا"), AdRecords.idOf(month("2026-11"), "أفراح الشتا"))
    }

    @Test
    fun keepsWhereTheClientCameFromUntilItIsSent() {
        val server = listOf(OrderSource("a", SourceKind.PAGE, "", 10), OrderSource("b", SourceKind.AD, "أفراح", 20))
        val waiting = listOf(WaitingSource("a", SourceKind.AD, "خطوبة", 30), WaitingSource("b", null, "", 5), WaitingSource("c", SourceKind.OTHER, "", 1))
        assertEquals(listOf("a", "c"), OrderSources.stillWaiting(server, waiting).map { it.bookingId })
        assertEquals(
            listOf(OrderSource("a", SourceKind.AD, "خطوبة", 30), OrderSource("b", SourceKind.AD, "أفراح", 20), OrderSource("c", SourceKind.OTHER, "", 1)),
            OrderSources.merge(server, OrderSources.stillWaiting(server, waiting))
        )
        assertEquals(listOf("a"), OrderSources.merge(server, listOf(WaitingSource("b", null, "", 30))).map { it.bookingId })
        assertNull(OrderSources.read("a", "SOMETHING", "x", 1))
        assertEquals("", OrderSources.read("a", "PAGE", "أفراح", 1)?.campaign)
    }
}
