package com.example

import com.example.InventedStudios.fields
import com.example.InventedStudios.iso
import com.example.InventedStudios.items
import com.example.InventedStudios.month
import com.example.InventedStudios.objects
import com.example.InventedStudios.plain
import com.example.InventedStudios.range
import com.example.InventedStudios.ym
import com.example.data.BusinessAdvice
import com.example.data.BusinessAlert
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.GroupBy
import com.example.data.Occasion
import com.example.data.ProfitStep
import com.example.data.SeasonKind
import java.util.TimeZone
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The expected numbers of the invented studios come from a separate calculation, not from this code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BusinessInsightsTest {
    /** The separate calculation names a package or a campaign by its search form. */
    private fun folded(name: Any?) = name.toString().lowercase().replace(Regex("[أإ]"), "ا").replace('ة', 'ه').replace('ى', 'ي')

    private fun eachStudio(check: (studio: JSONObject, expected: JSONObject, same: (String, Any?, Any?) -> Unit) -> Unit) {
        for (s in InventedStudios.all) {
            check(s, s.getJSONObject("expected")) { what, actual, wanted ->
                assertNull("${s.getString("title")}, $what", InventedStudios.difference(plain(actual), wanted))
            }
        }
    }

    private fun dated(value: Any?): Map<String, Any?>? = value?.let { v ->
        fields(v).mapValues { (k, x) -> if ((k == "from" || k == "to") && x != null) iso(x as Int) else x }
    }

    private fun without(value: Any?, vararg names: String) = fields(value) - names.toSet()
    private fun withoutRange(o: JSONObject) = JSONObject(o.toString()).apply { remove("range") }

    @Test
    fun profit() = eachStudio { s, e, same ->
        val data = InventedStudios.facts(s)
        for (p in e.getJSONArray("profit").objects()) same("profit", BusinessInsights.profitReport(data, range(p.opt("range"))), withoutRange(p))
        val current = BusinessDays.monthOfDay(data.today)
        same("months", BusinessInsights.monthResults(data, current, 12).map { fields(it) + ("month" to ym(it.month)) }, e.get("months"))
        for (c in e.getJSONArray("spent").objects()) same("spent", BusinessInsights.expensesByCategory(data, range(c.opt("range"))), c.get("result"))
        for (c in e.getJSONArray("compareMonths").objects()) {
            same("months compared", BusinessInsights.compareMonths(data, month(c.getString("month")), month(c.getString("other"))), c.get("result"))
        }
        for (c in e.getJSONArray("compareYears").objects()) same("years compared", BusinessInsights.compareYears(data, c.getInt("year")), c.get("result"))
    }

    @Test
    fun saysTheSameAsTheFinanceScreen() {
        for (s in InventedStudios.all) {
            val data = InventedStudios.facts(s)
            for (m in BusinessInsights.monthResults(data, BusinessDays.monthOfDay(data.today), 24)) {
                val finance = ExpenseAndTeamAnalytics.computeFinancialReport(InventedStudios.bookings(s), InventedStudios.expenses(s), m.month / 12, m.month % 12)
                val what = "${s.getString("title")} ${ym(m.month)}"
                assertEquals(what, finance.bookingsCount, m.orders)
                assertEquals(what, finance.revenue, m.booked, 0.001)
                assertEquals(what, finance.realNetProfit, m.netProfit, 0.001)
            }
        }
    }

    @Test
    fun packagesAndOccasions() = eachStudio { s, e, same ->
        val data = InventedStudios.facts(s)
        for ((name, by) in listOf("packages" to GroupBy.PACKAGE, "occasions" to GroupBy.OCCASION)) {
            for (g in e.getJSONArray(name).objects()) {
                same(name, BusinessInsights.groupProfits(data, range(g.opt("range")), by).map { without(it, "ar", "en") }, g.get("result"))
            }
        }
    }

    @Test
    fun ads() = eachStudio { s, e, same ->
        val data = InventedStudios.facts(s)
        for (c in e.getJSONArray("campaigns").objects()) {
            same("campaigns", BusinessInsights.campaignResults(data, range(c.opt("range"))).map { dated(it)!! - "name" }, c.get("result"))
        }
        for (c in e.getJSONArray("summaries").objects()) same("summary", BusinessInsights.adsSummary(data, range(c.opt("range"))), withoutRange(c))
        for (c in e.getJSONArray("mix").objects()) same("sources", BusinessInsights.sourceMix(data, range(c.opt("range"))), c.get("result"))
        for (c in e.getJSONArray("chatty").objects()) same("chatty", BusinessAdvice.chattyCampaigns(data, range(c.opt("range"))).map { it.key }, c.get("result"))
        same("weekdays", dated(BusinessInsights.weekdayReport(data)), e.get("weekdays"))
        same("hours", dated(BusinessInsights.hourReport(data)), e.get("hours"))
        same("booking days", dated(BusinessInsights.bookingDays(data)), e.get("bookingDays"))
        same("ad weekdays", BusinessInsights.adWeekdays(data), e.get("adWeekdays"))
    }

    @Test
    fun seasonsAndNextMonth() = eachStudio { s, e, same ->
        val data = InventedStudios.facts(s)
        same("seasons", SeasonKind.entries.map { k -> BusinessInsights.seasonReport(data, k)?.let { fields(it) + mapOf("from" to ym(it.from), "to" to ym(it.to)) } }, e.get("seasons"))
        same("leads", SeasonKind.entries.map { BusinessInsights.usualLeadDays(data, it) }, e.get("leads"))
        val f = BusinessInsights.forecastNextMonth(data)
        same("forecast", f?.let { fields(it) + mapOf("month" to ym(it.month), "tests" to it.tests.map { t -> listOf(ym(t.month), t.expected, t.actual) }) }, e.get("forecast"))
    }

    private fun typed(value: Any): Map<String, Any?> {
        val type = when (value) {
            is BusinessAlert.ExpensesUp -> "EXPENSES_UP"
            is BusinessAlert.BookingsDown -> "BOOKINGS_DOWN"
            is BusinessAlert.MessageCostUp -> "MESSAGE_COST_UP"
            is BusinessAlert.ConversionDown -> "CONVERSION_DOWN"
            is BusinessAlert.PackageDown -> "PACKAGE_DOWN"
            is BusinessAlert.CancelledUp -> "CANCELLED_UP"
            is BusinessAlert.Uncollected -> "UNCOLLECTED"
            is BusinessAlert.CampaignWaste -> "CAMPAIGN_WASTE"
            is ProfitStep.Collect -> "COLLECT"
            is ProfitStep.AdsBudget -> "ADS_BUDGET"
            is ProfitStep.StopCampaign -> "STOP_CAMPAIGN"
            is ProfitStep.CutExpenses -> "CUT_EXPENSES"
            is ProfitStep.PushPackage -> "PUSH_PACKAGE"
            is ProfitStep.LowMargin -> "LOW_MARGIN"
            is ProfitStep.MoveDays -> "MOVE_DAYS"
            is ProfitStep.TagOrders -> "TAG_ORDERS"
            is ProfitStep.AddPrices -> "ADD_PRICES"
            else -> error("unknown $value")
        }
        return dated(value)!!.mapValues { (k, x) ->
            when (k) {
                "name" -> folded(x)
                "oldest" -> iso(x as Int)
                "month" -> ym(x as Int)
                else -> x
            }
        } + ("type" to type)
    }

    @Test
    fun adviceAndAlerts() = eachStudio { s, e, same ->
        val data = InventedStudios.facts(s)
        same("budget", BusinessAdvice.budgetAdvice(data), e.get("budget"))
        same("test budget", dated(BusinessAdvice.testBudget(data)), e.get("testBudget"))
        same("trend", BusinessAdvice.bookingsTrend(data), e.get("trend"))
        same("steps", BusinessAdvice.profitSteps(data).map(::typed), e.get("steps"))
        val gaps = BusinessAdvice.dataGaps(data)
        same("gaps", fields(gaps) + ("adsUntil" to gaps.adsUntil?.let(::iso)), e.get("gaps"))
        same("alerts", BusinessInsights.alerts(data).map(::typed), e.get("alerts"))
    }

    @Test
    fun joinsDifferentWordsForTheSameWorkNeverTwoKinds() {
        fun key(text: String) = BusinessInsights.occasionOf(text)?.key
        assertEquals(
            listOf("WEDDING", "WEDDING", "WEDDING", "ENGAGEMENT", "KETAB", null),
            listOf("فرح", "حفل الزفاف", "Wedding", "خطوبة ومها", "كتب الكتاب", "").map(::key)
        )
        assertEquals("فرح وحنه", key("فرح وحنة"))
        assertEquals(Occasion("فرح وخطوبه", "فرح وخطوبة", "فرح وخطوبة"), BusinessInsights.occasionOf(" فرح وخطوبة "))
        assertEquals("عيد زواج", key("عيد زواج"))
        assertEquals("حفله شركه", key("حفلة شركة"))
    }

    /** Checked against the phone's own calendar, also where the clocks change. */
    @Test
    fun daysAndMonthsFollowTheCalendar() {
        val before = TimeZone.getDefault()
        try {
            for (zone in listOf("UTC", "Africa/Cairo", "America/New_York")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val calendar = java.util.Calendar.getInstance()
                for (day in -800..40_000 step 13) {
                    calendar.timeInMillis = BusinessDays.noonOf(day)
                    assertEquals(day, BusinessDays.dayOf(calendar.timeInMillis))
                    assertEquals(calendar.get(java.util.Calendar.YEAR) * 12 + calendar.get(java.util.Calendar.MONTH), BusinessDays.monthOfDay(day))
                    assertEquals(calendar.get(java.util.Calendar.DAY_OF_MONTH), BusinessDays.dayOfMonth(day))
                    assertEquals(calendar.get(java.util.Calendar.DAY_OF_WEEK) - 1, BusinessDays.weekdayOf(day))
                    assertEquals(calendar.getActualMaximum(java.util.Calendar.DAY_OF_MONTH), BusinessDays.daysInMonth(BusinessDays.monthOfDay(day)))
                }
            }
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun theFileHoldsAllTheStudios() = assertEquals(12, InventedStudios.all.size.also { check(InventedStudios.all[0].getJSONArray("orders").items().isNotEmpty()) })
}
