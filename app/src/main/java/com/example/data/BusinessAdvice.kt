package com.example.data

import androidx.compose.runtime.Immutable
import com.example.data.BusinessDays.daysInMonth
import com.example.data.BusinessDays.firstDayOf
import com.example.data.BusinessDays.lastDays
import com.example.data.BusinessDays.monthOfDay
import com.example.data.BusinessDays.monthRange
import com.example.data.BusinessInsights.ENOUGH_ORDERS
import com.example.data.BusinessInsights.soldIn
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** TAG: too few orders say where their client came from. FEW: too few bookings to judge by. */
enum class BudgetVerdict { RAISE, KEEP, LOWER, TAG, FEW, NO_ADS }

@Immutable
data class BudgetAdvice(
    val range: DayRange,
    val verdict: BudgetVerdict,
    val spend: Double,
    /** The bookings the spend is divided by: from ads only, or all of them when too few have a source. */
    val bookings: Int,
    val onlyAds: Boolean,
    val cost: Double?,
    /** What one of those bookings leaves after the team and printing. */
    val orderProfit: Double,
    val sold: Int,
    val withSource: Int
)

@Immutable
data class TestBudget(
    val from: Int,
    val to: Int,
    /** Days with spend among those 28. */
    val days: Int,
    val weekly: Double,
    val suggested: Double
)

/**
 * SEASON: how busy the shoots people book now usually are. SPEND, MESSAGES: for 30 days of ads.
 * CONVERSION: bookings out of 100 messages. CANCELLED: bookings of the period that were called off.
 */
enum class TrendCause { SEASON, SPEND, MESSAGE_COST, MESSAGES, CONVERSION, PRICE, CANCELLED }

@Immutable
data class TrendReason(val type: TrendCause, val now: Double, val usual: Double)

enum class TrendChange { DOWN, UP, SAME, FEW }

@Immutable
data class BookingsTrend(
    val range: DayRange,
    val before: DayRange,
    val now: Int,
    /** For 30 days, from the 90 before. */
    val usual: Double,
    val change: TrendChange,
    /** The difference is too big to be chance. */
    val clear: Boolean,
    /** What changed along with it. Only when bookings are down. */
    val reasons: List<TrendReason>
)

@Immutable
sealed interface ProfitStep {
    data class Collect(val count: Int, val total: Double) : ProfitStep

    /** What a booking from the ads costs (null when they brought none) against what it leaves. */
    data class AdsBudget(val verdict: BudgetVerdict, val spend: Double, val cost: Double?, val leaves: Double) : ProfitStep
    data class StopCampaign(val reason: WasteReason, val name: String, val spend: Double, val now: Double, val usual: Double) : ProfitStep
    data class CutExpenses(val category: String, val over: Double) : ProfitStep
    data class PushPackage(val name: String, val profit: Double, val usual: Double) : ProfitStep

    /** Out of 100 of price, what the package leaves after the team and printing. */
    data class LowMargin(val name: String, val keeps: Double, val usual: Double) : ProfitStep
    data class MoveDays(val good: List<Int>, val weak: List<Int>) : ProfitStep
    data class TagOrders(val count: Int) : ProfitStep
    data class AddPrices(val count: Int) : ProfitStep
}

@Immutable
data class DataGaps(
    /** Orders of the last year, and those to come, without a price. */
    val withoutPrice: Int,
    /** Already shot with a price but no team cost, so their profit may look too high. */
    val withoutCrew: Int,
    /** Orders whose booking day nobody recorded. */
    val withoutBookedDay: Int,
    /** Bookings of the last 90 days that do not say where the client came from, out of all of them. */
    val withoutSource: Int,
    val bookings: Int,
    /** The last day the ads reports cover. */
    val adsUntil: Int?
)

/**
 * What to do about the numbers: the ads budget, why bookings fell, and where the profit can grow.
 * Only numbers and choices; [BusinessWords] puts them in words. Same rules as businessAdvice.ts on the iPhone.
 */
object BusinessAdvice {
    private const val ENOUGH_BOOKINGS = 10

    // --- The ads budget ---

    /**
     * Whether a booking from ads leaves more than it costs, over three months. When the sources are not known
     * the spend is spread over every booking, which is the least a booking can have cost.
     */
    fun budgetAdvice(data: Business): BudgetAdvice {
        val range = monthRange(monthOfDay(data.today) - 2, 3)
        val s = BusinessInsights.adsSummary(data, range)
        val onlyAds = s.sourcesKnown()
        val sold = soldIn(data, range)
        val counted = sold.filter { !onlyAds || it.source?.kind == SourceKind.AD }
        val cost = if (counted.isNotEmpty() && s.spend > 0) s.spend / counted.size else null
        fun profits(list: List<OrderFacts>) = list.filter { it.price > 0 }.map { it.profit }
        val orderProfit = average(profits(counted).ifEmpty { profits(sold) })
        // The bookings it takes to win the spend back. Far fewer than that is a loss even when they are few.
        val needed = if (orderProfit > 0) s.spend / orderProfit else 0.0
        val verdict = when {
            s.spend <= 0 -> BudgetVerdict.NO_ADS
            cost == null || counted.size < ENOUGH_BOOKINGS ->
                if (onlyAds && needed > 0 && (needed - counted.size) / sqrt(needed) >= 1.64) BudgetVerdict.LOWER else BudgetVerdict.FEW
            onlyAds -> if (cost > orderProfit * 0.9) BudgetVerdict.LOWER else if (cost <= orderProfit * 0.5) BudgetVerdict.RAISE else BudgetVerdict.KEEP
            else -> if (cost > orderProfit) BudgetVerdict.LOWER else BudgetVerdict.TAG
        }
        return BudgetAdvice(range, verdict, s.spend, counted.size, onlyAds, cost, orderProfit, s.bookings, s.withSource)
    }

    /** What to try next week: the usual week of the last 28 reported days, a fifth more or less at most. */
    fun testBudget(data: Business): TestBudget? {
        val days = BusinessInsights.adDays(data.ads).filter { it.spend > 0 }
        val to = days.lastOrNull()?.day ?: return null
        val recent = days.filter { it.day > to - 28 }
        if (to < data.today - 45 || recent.size < 14) return null
        val weekly = recent.sumOf { it.spend } / 4
        val change = when (budgetAdvice(data).verdict) {
            BudgetVerdict.RAISE -> 1.2
            BudgetVerdict.LOWER -> 0.8
            else -> 1.0
        }
        val step = if (weekly >= 200) 10 else 1
        return TestBudget(to - 27, to, recent.size, weekly, Math.round(weekly * change / step) * step.toDouble())
    }

    /** Campaigns with plenty of messages and far fewer bookings out of them than the others get. None while the orders do not say where they came from. */
    fun chattyCampaigns(data: Business, range: DayRange): List<CampaignResult> {
        if (!BusinessInsights.adsSummary(data, range).sourcesKnown()) return emptyList()
        val all = BusinessInsights.campaignResults(data, range).filter { (it.messages ?: 0.0) > 0 }
        val rate = if (all.isEmpty()) 0.0 else all.sumOf { it.bookings } / all.sumOf { it.messages!! }
        if (rate == 0.0) return all.filter { it.messages!! >= 100 }
        return all.filter {
            val expected = it.messages!! * rate
            it.messages >= 30 && it.bookings <= expected * 0.5 && (expected - it.bookings) / sqrt(expected) >= 1.28
        }
    }

    // --- Why bookings fell ---

    /** What the ads did for each day the reports cover. */
    private class AdsRate(val spend: Double, val messageSpend: Double, val messages: Double, val days: Int) {
        val costPerMessage: Double get() = messageSpend / messages
    }

    /** Null when the reports cover too little of the range. A campaign reported without its days counts with its average day. */
    private fun adsRate(data: Business, range: DayRange): AdsRate? {
        fun covers(r: AdRecord, day: Int) = r.month == monthOfDay(day) && AdRecords.hasDay(r.covered, day - firstDayOf(r.month) + 1)
        val days = (range.from..range.to).toList()
        val covered = days.count { day -> data.ads.any { covers(it, day) } }
        if (covered * 2 < days.size) return null
        var spend = 0.0
        var messageSpend = 0.0
        var messages = 0.0
        fun add(cost: Double, told: Double?) {
            spend += cost / covered
            if (told == null) return
            messageSpend += cost / covered
            messages += told / covered
        }
        for (r in data.ads) {
            val first = firstDayOf(r.month)
            if (r.days.isNotEmpty()) {
                r.days.filter { first + it.at - 1 in range }.forEach { add(it.spend, if (r.messages == null) null else it.messages) }
            } else {
                val whole = (1..daysInMonth(r.month)).count { AdRecords.hasDay(r.covered, it) }
                val share = days.count { covers(r, it) }.toDouble() / max(1, whole)
                if (share > 0) add(r.spend * share, r.messages?.let { it * share })
            }
        }
        return AdsRate(spend, messageSpend, messages, covered)
    }

    /** New bookings of the last 30 days against the 90 before them, and what else changed at the same time. */
    fun bookingsTrend(data: Business): BookingsTrend {
        val range = lastDays(data.today, 30)
        val before = lastDays(data.today, 90, 30)
        val sold = soldIn(data, range)
        val soldBefore = soldIn(data, before)
        val now = sold.size
        val usual = soldBefore.size / 3.0
        // Three whole stretches to compare with, or the studio is too new.
        val known = listOf(30, 60, 90).all { soldIn(data, lastDays(data.today, 30, it)).isNotEmpty() }
        val change = when {
            !known || usual < 3 -> TrendChange.FEW
            now <= usual * 0.85 -> TrendChange.DOWN
            now >= usual * 1.15 -> TrendChange.UP
            else -> TrendChange.SAME
        }
        val clear = change != TrendChange.FEW && abs(now - usual) / sqrt(usual * 4 / 3) >= 1.28
        val reasons = if (change == TrendChange.DOWN) reasons(data, range, before, sold, soldBefore) else emptyList()
        return BookingsTrend(range, before, now, usual, change, clear, reasons)
    }

    private fun reasons(data: Business, range: DayRange, before: DayRange, sold: List<OrderFacts>, soldBefore: List<OrderFacts>): List<TrendReason> {
        val reasons = mutableListOf<TrendReason>()
        fun add(type: TrendCause, now: Double, usual: Double) { reasons += TrendReason(type, now, usual) }
        val season = BusinessInsights.seasonReport(data, SeasonKind.ALL)
        val lead = BusinessInsights.usualLeadDays(data)
        if (season != null && lead != null) {
            fun busy(r: DayRange) = average((r.from..r.to).map { season.index[monthOfDay(it + lead) % 12] })
            if (busy(range) <= busy(before) * 0.85) add(TrendCause.SEASON, busy(range), busy(before))
        }
        val a = adsRate(data, range)
        val b = adsRate(data, before)
        if (a != null && b != null) {
            val enough = a.messages * a.days >= 30 && b.messages * b.days >= 30
            if (a.spend <= b.spend * 0.8) add(TrendCause.SPEND, a.spend * 30, b.spend * 30)
            if (enough && a.costPerMessage >= b.costPerMessage * 1.25) add(TrendCause.MESSAGE_COST, a.costPerMessage, b.costPerMessage)
            if (reasons.all { it.type == TrendCause.SEASON } && b.messages * b.days >= 30 && a.messages <= b.messages * 0.8) {
                add(TrendCause.MESSAGES, a.messages * 30, b.messages * 30)
            }
            if (enough) {
                val each = sold.size / (a.messages * 30) * 100
                val eachBefore = soldBefore.size / 3.0 / (b.messages * 30) * 100
                if (each <= eachBefore * 0.7) add(TrendCause.CONVERSION, each, eachBefore)
            }
        }
        val prices = sold.map { it.price }.filter { it > 0 }
        val pricesBefore = soldBefore.map { it.price }.filter { it > 0 }
        if (prices.size >= 3 && pricesBefore.size >= 10 && average(prices) >= average(pricesBefore) * 1.15) {
            add(TrendCause.PRICE, average(prices), average(pricesBefore))
        }
        fun off(r: DayRange) = data.orders.count { !it.live && it.booked != null && it.booked in r }
        if (off(range) >= 2 && off(range) >= off(before) / 3.0 * 2) add(TrendCause.CANCELLED, off(range).toDouble(), off(before) / 3.0)
        return reasons
    }

    // --- Where the profit can grow ---

    /** A year of work up to today. */
    fun lastYear(data: Business): DayRange = lastDays(data.today, 365)

    /** Everything in the studio's own numbers that can add to the profit, money first. */
    fun profitSteps(data: Business): List<ProfitStep> {
        val steps = mutableListOf<ProfitStep>()
        val alerts = BusinessInsights.alerts(data)
        alerts.filterIsInstance<BusinessAlert.Uncollected>().forEach { steps += ProfitStep.Collect(it.count, it.total) }
        val advice = budgetAdvice(data)
        fun budget(verdict: BudgetVerdict) {
            if (advice.verdict == verdict) steps += ProfitStep.AdsBudget(verdict, advice.spend, if (advice.bookings > 0) advice.cost else null, advice.orderProfit)
        }
        budget(BudgetVerdict.LOWER)
        alerts.filterIsInstance<BusinessAlert.CampaignWaste>().sortedByDescending { it.spend }.take(2).forEach {
            steps += ProfitStep.StopCampaign(it.reason, it.name, it.spend, it.now, it.usual)
        }
        alerts.filterIsInstance<BusinessAlert.ExpensesUp>().forEach {
            if (it.category != null && it.category != ExpenseCategory.ADS.name) steps += ProfitStep.CutExpenses(it.category, it.now - it.usual)
        }

        val all = BusinessInsights.groupProfits(data, lastYear(data), GroupBy.PACKAGE)
        val known = all.filter { it.orders >= ENOUGH_ORDERS }
        val usual = BusinessInsights.profitReport(data, lastYear(data)).averageProfit
        val booked = all.sumOf { it.booked }
        val margin = if (booked > 0) all.sumOf { it.profit } / booked else 0.0
        if (known.size >= 2) {
            val best = known.maxBy { it.averageProfit }
            if (usual > 0 && best.averageProfit >= usual * 1.2) steps += ProfitStep.PushPackage(best.ar, best.averageProfit, usual)
            val worst = known.minBy { it.profit / it.booked }
            val keeps = worst.profit / worst.booked
            if (margin > 0 && keeps <= margin * 0.6) steps += ProfitStep.LowMargin(worst.ar, keeps * 100, margin * 100)
        }

        budget(BudgetVerdict.RAISE)
        val slots = BusinessInsights.weekdayReport(data)?.slots.orEmpty()
        val weak = slots.filter { it.verdict == Verdict.WEAK }.map { it.slot }
        if (weak.isNotEmpty()) steps += ProfitStep.MoveDays(slots.filter { it.verdict == Verdict.GOOD }.map { it.slot }, weak)
        val gaps = dataGaps(data)
        if (advice.spend > 0 && !advice.onlyAds && gaps.withoutSource > 0) steps += ProfitStep.TagOrders(gaps.withoutSource)
        if (gaps.withoutPrice > 0) steps += ProfitStep.AddPrices(gaps.withoutPrice)
        return steps
    }

    // --- What is missing ---

    fun dataGaps(data: Business): DataGaps {
        val orders = data.orders.filter { it.live && it.shoot != null && it.shoot >= data.today - 364 }
        val sold = soldIn(data, lastDays(data.today, 90))
        return DataGaps(
            withoutPrice = orders.count { it.price <= 0 },
            withoutCrew = orders.count { it.price > 0 && it.crew <= 0 && it.shoot!! < data.today },
            withoutBookedDay = orders.count { it.booked == null },
            withoutSource = sold.count { it.source == null },
            bookings = sold.size,
            adsUntil = data.ads.mapNotNull { r -> AdRecords.daysOf(r.covered).lastOrNull()?.let { firstDayOf(r.month) + it - 1 } }.maxOrNull()
        )
    }

    /** The newest bookings that do not say where the client came from. */
    fun untagged(data: Business): List<OrderFacts> =
        data.orders
            .filter { it.isBooking && it.source == null && (it.soldDay ?: 0) > data.today - 90 }
            .sortedWith(compareByDescending<OrderFacts> { it.booked ?: 0 }.thenByDescending { it.createdMillis })
}
