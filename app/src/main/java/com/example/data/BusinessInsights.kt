package com.example.data

import androidx.compose.runtime.Immutable
import com.example.data.BusinessDays.daysInMonth
import com.example.data.BusinessDays.firstDayOf
import com.example.data.BusinessDays.lastDays
import com.example.data.BusinessDays.monthOfDay
import com.example.data.BusinessDays.monthRange
import com.example.data.BusinessDays.weekdayOf
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

@Immutable
data class DatedPayment(val day: Int, val amount: Double)

@Immutable
data class OrderFacts(
    val booking: Booking,
    val shoot: Int?,
    /** The day the client booked, or null when nobody recorded it (old orders brought in from a sheet). */
    val booked: Int?,
    val live: Boolean,
    val price: Double,
    val paid: Double,
    val left: Double,
    val crew: Double,
    val printing: Double,
    /** Price less the team and printing, before the studio's general expenses. */
    val profit: Double,
    /** Payments whose day is known. */
    val payments: List<DatedPayment>,
    val source: OrderSource?
) {
    /** A client who really paid a deposit, not just asked. */
    val isBooking: Boolean get() = live && paid > 0
    val createdMillis: Long get() = booking.createdAt?.toDate()?.time ?: 0L

    /** The day an order counts as sold. An ad brought it, so the day it was written down is close enough. */
    val soldDay: Int? get() = booked ?: createdMillis.takeIf { it > 0 }?.let(BusinessDays::dayOf)
}

@Immutable
data class CostFacts(val day: Int?, val amount: Double, val category: String, val record: AdRecord?)

@Immutable
data class Business(
    val today: Int,
    val orders: List<OrderFacts>,
    val costs: List<CostFacts>,
    val ads: List<AdRecord>,
    /** What was really paid to the team, by order id. */
    val crewPaid: Map<String, Double>
)

@Immutable
data class ProfitReport(
    val orders: Int,
    val cancelled: Int,
    /** Paid on orders that were cancelled. It is in none of the other numbers. */
    val cancelledPaid: Double,
    /** The price of the orders. */
    val booked: Double,
    /** What their clients paid so far. */
    val collected: Double,
    val remaining: Double,
    val crew: Double,
    val printing: Double,
    val ads: Double,
    val otherExpenses: Double,
    val netProfit: Double,
    /** Collected money less what was really paid out. */
    val cashProfit: Double,
    /** Payments dated inside the period, whatever the day of the shoot. */
    val received: Double,
    val averageOrder: Double,
    val averageProfit: Double,
    val withoutPrice: Int,
    /** Orders already shot that have a price but no team cost: their profit may look too high. */
    val withoutCrew: Int
)

@Immutable
data class CategoryCost(val category: String, val amount: Double)

@Immutable
data class Comparison(val range: DayRange, val before: DayRange, val now: ProfitReport, val then: ProfitReport)

@Immutable
data class MonthResult(val month: Int, val orders: Int, val booked: Double, val received: Double, val netProfit: Double)

@Immutable
data class Occasion(val key: String, val ar: String, val en: String)

enum class GroupBy { PACKAGE, OCCASION }

@Immutable
data class GroupProfit(
    val key: String,
    val ar: String,
    val en: String,
    val orders: Int,
    val booked: Double,
    val profit: Double,
    val averageOrder: Double,
    val averageProfit: Double
)

@Immutable
data class CampaignResult(
    val key: String,
    val name: String,
    /** The days its reports cover, null when it only has orders in this period. */
    val from: Int?,
    val to: Int?,
    val spend: Double,
    val budget: Double?,
    val budgetKind: AdBudgetKind?,
    /** null when the reports did not say. */
    val messages: Double?,
    val interested: Double?,
    /** Orders whose client came from it, cancelled ones left out. */
    val orders: Int,
    /** Those that paid a deposit: only these count as bookings. */
    val bookings: Int,
    val value: Double,
    val collected: Double,
    /** What those bookings leave after the team, printing and the campaign itself. */
    val profit: Double
)

@Immutable
data class AdsSummary(
    /** Everything recorded as advertising in the period, from reports or by hand. */
    val spend: Double,
    /** The part that has a report behind it. */
    val reported: Double,
    /** Messages, and the spend of the campaigns that reported them. */
    val messages: Double?,
    val messagesSpend: Double,
    val interested: Double?,
    /** New bookings of the period: any order with a deposit, whoever brought it. */
    val bookings: Int,
    val bookingsValue: Double,
    /** How many of them say where the client came from, and how many say an ad. */
    val withSource: Int,
    val fromAds: Int,
    /** From an ad, but nobody chose which campaign. */
    val withoutCampaign: Int,
    val fromAdsValue: Double,
    val fromAdsProfit: Double
) {
    /** Below this share of orders with a known source, what an ad brought is not known either. */
    fun sourcesKnown(): Boolean = bookings > 0 && withSource.toDouble() / bookings >= BusinessInsights.ENOUGH_SOURCES
}

/** No kind: nobody wrote it down. */
@Immutable
data class SourceShare(val kind: SourceKind?, val bookings: Int, val value: Double)

enum class Verdict { GOOD, NORMAL, WEAK, TEST }
enum class Confidence { HIGH, MEDIUM, LOW }

@Immutable
data class SlotResult(
    /** The weekday (0 is Sunday), or the four-hour part of the day (0 is midnight to 4). */
    val slot: Int,
    /** How many days, or hours, it was tried. */
    val times: Int,
    val spend: Double,
    val messages: Double,
    /** Messages for the same money against the other slots: 1.3 is 30% more. null when it can't be told. */
    val ratio: Double?,
    val verdict: Verdict,
    val confidence: Confidence?
)

@Immutable
data class SlotReport(
    val from: Int,
    val to: Int,
    /** Days with spend and a known number of messages. */
    val days: Int,
    val spend: Double,
    val messages: Double,
    val enough: Boolean,
    val slots: List<SlotResult>
) {
    val range: DayRange get() = DayRange(from, to)
}

@Immutable
data class AdDay(val day: Int, val spend: Double, val messages: Double?)

@Immutable
data class BookingDays(
    val from: Int,
    val to: Int,
    val total: Int,
    /** Bookings made on each weekday, 0 is Sunday. */
    val counts: List<Int>,
    /** The weekday that is clearly ahead of the others, or null when the difference can be chance. */
    val best: Int?,
    /** From ads only, inside the days the ads reports cover. */
    val adCounts: List<Int>,
    val adValues: List<Double>,
    val adTotal: Int
)

@Immutable
data class AdWeekday(val slot: Int, val spend: Double, val bookings: Int, val value: Double)

enum class SeasonKind { ALL, WEDDING, ENGAGEMENT }

@Immutable
data class SeasonReport(
    val kind: SeasonKind,
    /** The months it was worked out from. */
    val from: Int,
    val to: Int,
    val orders: Int,
    val years: Int,
    /** For January to December: how its orders compare with an average month. 1.4 is 40% more. */
    val index: List<Double>,
    val high: List<Int>,
    val low: List<Int>
)

@Immutable
data class ForecastTest(val month: Int, val expected: Double, val actual: Int)

enum class ForecastMethod { PACE, AVERAGE }

@Immutable
data class Forecast(
    val month: Int,
    /** Orders already booked for it, and their price. */
    val bookedOrders: Int,
    val bookedValue: Double,
    /** Orders expected in all, with the likely lowest and highest. */
    val orders: Double,
    val low: Double,
    val high: Double,
    val revenue: Double,
    val revenueLow: Double,
    val revenueHigh: Double,
    val profit: Double,
    val profitLow: Double,
    val profitHigh: Double,
    /** What it is worked out from: orders that usually still come in this late, or an average month. */
    val method: ForecastMethod,
    val basedOn: Int,
    /** The same way tried on months that already passed, oldest first. */
    val tests: List<ForecastTest>,
    /** How far those were from the truth on average, 0.2 is 20%. null with too few of them. */
    val error: Double?,
    val confidence: Confidence,
    val averageOrders: Double,
    val averagePrice: Double,
    /** Team and printing out of each pound of price. */
    val directShare: Double,
    val monthlyExpenses: Double,
    /** HIGH: even the best likely result is below an average month. */
    val decline: Confidence
)

enum class WasteReason { NO_MESSAGES, EXPENSIVE, NO_BOOKINGS }

@Immutable
sealed interface BusinessAlert {
    data class ExpensesUp(val category: String?, val now: Double, val usual: Double) : BusinessAlert
    data class BookingsDown(val now: Int, val usual: Double) : BusinessAlert
    data class MessageCostUp(val now: Double, val usual: Double, val from: Int, val to: Int) : BusinessAlert
    data class ConversionDown(val now: Double, val usual: Double, val onlyAds: Boolean, val month: Int) : BusinessAlert
    data class PackageDown(val name: String, val now: Double, val usual: Double) : BusinessAlert
    data class CancelledUp(val count: Int, val now: Double, val usual: Double) : BusinessAlert
    data class Uncollected(val count: Int, val total: Double, val oldest: Int) : BusinessAlert
    data class CampaignWaste(
        val reason: WasteReason, val name: String, val spend: Double, val messages: Double, val now: Double, val usual: Double
    ) : BusinessAlert
}

internal fun average(list: List<Double>): Double = if (list.isEmpty()) 0.0 else list.sum() / list.size

/**
 * What the studio's own orders, expenses and ads reports say about its profit, its ads and next month.
 * Only numbers here; [BusinessWords] puts them in words. Same rules as business.ts on the iPhone, and both
 * are tested on the same made-up studios (business_cases.json).
 *
 * An order's price counts once, on the day of the shoot. What was collected is counted apart from it.
 */
object BusinessInsights {
    /** Fewer orders than this say too little about a package. */
    const val ENOUGH_ORDERS = 3
    const val ENOUGH_SOURCES = 0.6
    private const val MIN_BOOKINGS = 35

    /** Bookings from ads needed before the weekdays are compared by what they brought back. */
    const val ENOUGH_AD_BOOKINGS = MIN_BOOKINGS

    // --- The facts, worked out once ---

    /** Written by an import or when an old total was split: their date is not the day the client paid. */
    private const val IMPORTED_NOTE = "مدفوع قبل الاستيراد من Excel"
    private val UNDATED_NOTES = setOf(IMPORTED_NOTE, "دفعة سابقة", "Previous payment")
    private const val BULK_ORDERS = 5
    private const val BULK_MILLIS = 60_000L

    /** Orders saved together in one go came from a file or a sheet. */
    private fun savedInBulk(bookings: List<Booking>): Set<String> {
        val saved = bookings.mapNotNull { b -> b.createdAt?.toDate()?.time?.takeIf { it > 0 }?.let { it to b.id } }.sortedBy { it.first }
        val bulk = HashSet<String>()
        for (i in BULK_ORDERS - 1 until saved.size) {
            if (saved[i].first - saved[i - BULK_ORDERS + 1].first > BULK_MILLIS) continue
            for (j in i - BULK_ORDERS + 1..i) bulk += saved[j].second
        }
        return bulk
    }

    private fun bookedDay(b: Booking, shoot: Int?, payments: List<DatedPayment>, bulk: Set<String>): Int? {
        val imported = b.id.startsWith("sheet_") || b.id in bulk || IMPORTED_NOTE in b.paymentHistory
        val createdMillis = b.createdAt?.toDate()?.time ?: 0L
        if (createdMillis > 0 && !imported) {
            val created = BusinessDays.dayOf(createdMillis)
            // An order written down after its shoot was booked some other day.
            if (shoot == null || created <= shoot + 1) return created
        }
        return payments.minOfOrNull { it.day }?.takeIf { shoot == null || it <= shoot }
    }

    fun facts(
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        assignments: List<CrewAssignment>,
        sources: List<OrderSource>,
        nowMillis: Long
    ): Business {
        val bulk = savedInBulk(bookings)
        val sourceOf = sources.associateBy { it.bookingId }
        val copies = assignments.groupBy { it.bookingId }
        return Business(
            today = BusinessDays.dayOf(nowMillis),
            orders = bookings.map { b ->
                val money = b.financials()
                val shoot = b.sessionDateMillis.takeIf { it > 0 }?.let(BusinessDays::dayOf)
                val payments = b.paymentRecords()
                    .filter { it.dateMillis > 0 && it.note !in UNDATED_NOTES }
                    .map { DatedPayment(BusinessDays.dayOf(it.dateMillis), it.amount) }
                OrderFacts(
                    booking = b,
                    shoot = shoot,
                    booked = bookedDay(b, shoot, payments, bulk),
                    live = b.statusEnum() != BookingStatus.CANCELLED,
                    price = money.finalTotal,
                    paid = money.depositAmount,
                    left = money.remaining,
                    crew = money.photographerFee,
                    printing = money.printCost,
                    profit = money.netProfit,
                    payments = payments,
                    source = sourceOf[b.id]
                )
            },
            costs = expenses.map { e ->
                CostFacts(
                    day = e.dateMillis.takeIf { it > 0 }?.let(BusinessDays::dayOf),
                    amount = e.amount.coerceAtLeast(0.0),
                    category = e.category,
                    record = AdRecords.read(e)
                )
            },
            ads = AdRecords.readAll(expenses),
            crewPaid = bookings.associate { it.id to ExpenseAndTeamAnalytics.paidCrewCost(it, copies[it.id].orEmpty()) }
        )
    }

    // --- Profit ---

    /** The part of a campaign's month that falls in the range: by its own days when the report has them. */
    private fun shareOfRecord(r: AdRecord, range: DayRange): Double {
        val first = firstDayOf(r.month)
        fun inside(day: Int) = first + day - 1 in range
        val daily = r.days.sumOf { it.spend }
        if (daily > 0 && abs(daily - r.spend) < 0.05) return r.days.filter { inside(it.at) }.sumOf { it.spend } / daily
        val days = (1..daysInMonth(r.month)).filter { AdRecords.hasDay(r.covered, it) }
        return if (days.isEmpty()) 0.0 else days.count(::inside).toDouble() / days.size
    }

    private fun costIn(c: CostFacts, range: DayRange): Double {
        if (range.isAll || c.record == null) return if (c.day in range) c.amount else 0.0
        // A campaign's month is one expense. A range that cuts the month takes only its own days of it.
        val month = monthRange(c.record.month)
        if (month.from >= range.from && month.to <= range.to) return c.amount
        return if (month.to < range.from || month.from > range.to) 0.0 else c.amount * shareOfRecord(c.record, range)
    }

    fun profitReport(data: Business, range: DayRange): ProfitReport {
        val (live, off) = data.orders.filter { it.shoot in range }.partition { it.live }
        val priced = live.filter { it.price > 0 }
        val booked = live.sumOf { it.price }
        val collected = live.sumOf { it.paid }
        val crew = live.sumOf { it.crew }
        val printing = live.sumOf { it.printing }
        val (adCosts, otherCosts) = data.costs.partition { it.category == ExpenseCategory.ADS.name }
        val ads = adCosts.sumOf { costIn(it, range) }
        val otherExpenses = otherCosts.sumOf { costIn(it, range) }
        return ProfitReport(
            orders = live.size,
            cancelled = off.size,
            cancelledPaid = off.sumOf { it.paid },
            booked = booked,
            collected = collected,
            remaining = live.sumOf { it.left },
            crew = crew,
            printing = printing,
            ads = ads,
            otherExpenses = otherExpenses,
            netProfit = booked - crew - printing - ads - otherExpenses,
            cashProfit = collected - printing - live.sumOf { data.crewPaid[it.booking.id] ?: 0.0 } - ads - otherExpenses,
            received = data.orders.filter { it.live }.sumOf { o -> o.payments.filter { it.day in range }.sumOf { it.amount } },
            averageOrder = average(priced.map { it.price }),
            averageProfit = average(priced.map { it.profit }),
            withoutPrice = live.size - priced.size,
            withoutCrew = priced.count { it.crew <= 0 && it.shoot != null && it.shoot < data.today }
        )
    }

    /** What was spent in the period by category, the biggest first. Team and printing costs are on the orders. */
    fun expensesByCategory(data: Business, range: DayRange): List<CategoryCost> =
        data.costs.groupBy { it.category }
            .map { (category, list) -> CategoryCost(category, list.sumOf { costIn(it, range) }) }
            .filter { it.amount > 0 }
            .sortedWith(compareByDescending<CategoryCost> { it.amount }.thenBy { it.category })

    private fun compare(data: Business, range: DayRange, before: DayRange): Comparison? {
        val then = profitReport(data, before)
        return if (then.orders > 0) Comparison(range, before, profitReport(data, range), then) else null
    }

    /** The first [days] days of a month, or all of a shorter one. */
    private fun startOfMonth(month: Int, days: Int): DayRange {
        val whole = monthRange(month)
        return DayRange(whole.from, min(whole.to, whole.from + days - 1))
    }

    /** A month against another one. The current month is compared up to the same day. */
    fun compareMonths(data: Business, month: Int, other: Int): Comparison? {
        val current = monthOfDay(data.today)
        if (month > current) return null
        val days = if (month == current) data.today - firstDayOf(month) + 1 else 31
        return compare(data, startOfMonth(month, days), startOfMonth(other, days))
    }

    /** A year against the one before, up to the same day, and only from the first whole month both years have. */
    fun compareYears(data: Business, year: Int): Comparison? {
        val current = monthOfDay(data.today)
        if (year * 12 > current) return null
        val started = data.orders.filter { it.live }.mapNotNull { it.shoot }.minOrNull() ?: return null
        // The month the studio started in is rarely a whole one, so the comparison begins after it.
        val skip = max(0, monthOfDay(started) + 1 - (year - 1) * 12)
        if (skip >= 12) return null
        val last = min(year * 12 + 11, current)
        if (year * 12 + skip > last) return null
        val days = if (last == current) data.today - firstDayOf(current) + 1 else 31
        return compare(
            data,
            DayRange(firstDayOf(year * 12 + skip), startOfMonth(last, days).to),
            DayRange(firstDayOf((year - 1) * 12 + skip), startOfMonth(last - 12, days).to)
        )
    }

    /** [count] months ending with [last], oldest first. */
    fun monthResults(data: Business, last: Int, count: Int): List<MonthResult> = (last - count + 1..last).map { month ->
        val r = profitReport(data, monthRange(month))
        MonthResult(month, r.orders, r.booked, r.received, r.netProfit)
    }

    // --- Packages and occasions ---

    private class KnownOccasion(val occasion: Occasion, val words: List<String>)

    private fun known(key: String, ar: String, en: String, vararg words: String) = KnownOccasion(Occasion(key, ar, en), words.toList())
    private val OCCASIONS = listOf(
        known("WEDDING", "فرح", "Wedding", "فرح", "افراح", "زفاف", "زواج", "عرس", "wedding", "weddings"),
        known("ANNIVERSARY", "عيد زواج", "Anniversary", "عيد زواج", "anniversary"),
        known("ENGAGEMENT", "خطوبة", "Engagement", "خطوبه", "خطبه", "engagement"),
        known("KETAB", "كتب كتاب", "Katb ketab", "كتب كتاب", "عقد قران", "katb ketab"),
        known("HENNA", "حنة", "Henna", "حنه", "henna"),
        known("BIRTHDAY", "عيد ميلاد", "Birthday", "عيد ميلاد", "birthday"),
        known("GRADUATION", "تخرج", "Graduation", "تخرج", "graduation"),
        known("SEBOU", "سبوع", "Sebou", "سبوع", "sebou"),
        known("SESSION", "سيشن", "Session", "سيشن", "session", "photosession")
    )
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")

    /** "والحنة" is "حنة" with "and the" written onto it. */
    private fun bare(word: String): String {
        val alone = if (word.length > 3) word.removePrefix("و") else word
        return if (alone.length >= 5) alone.removePrefix("ال") else alone
    }

    /** "حفل زفاف" and "Wedding" are the same kind of work. Only for counting: the order keeps its own words. */
    fun occasionOf(typed: String): Occasion? {
        val plain = StudioArabicSearch.normalize(typed)
        if (plain.isEmpty()) return null
        val words = " ${plain.split(NOT_WORD).joinToString(" ", transform = ::bare)} "
        // "فرح وحنة" is neither of the two alone.
        return OCCASIONS.filter { o -> o.words.any { " $it " in words } }.singleOrNull()?.occasion
            ?: Occasion(plain, typed.trim(), typed.trim())
    }

    private fun packageOf(name: String): Occasion? {
        val line = name.trim().substringBefore('\n').trim()
        return if (line.isEmpty()) null else Occasion(StudioArabicSearch.normalize(line), line, line)
    }

    /** Priced orders grouped by package or by occasion, the biggest profit first. Before the general expenses. */
    fun groupProfits(data: Business, range: DayRange, by: GroupBy): List<GroupProfit> =
        data.orders
            .filter { it.live && it.price > 0 && it.shoot in range }
            .mapNotNull { o ->
                val name = if (by == GroupBy.OCCASION) occasionOf(o.booking.occasionType) else packageOf(o.booking.packageName)
                name?.let { it to o }
            }
            .groupBy { it.first.key }.values
            .map { list ->
                val (key, ar, en) = list[0].first
                val booked = list.sumOf { it.second.price }
                val profit = list.sumOf { it.second.profit }
                GroupProfit(key, ar, en, list.size, booked, profit, booked / list.size, profit / list.size)
            }
            .sortedWith(compareByDescending<GroupProfit> { it.profit }.thenBy { it.key })

    // --- Campaigns ---

    fun costPerMessage(spend: Double, messages: Double?): Double? = if (messages != null && messages > 0 && spend > 0) spend / messages else null
    fun costPerBooking(spend: Double, bookings: Int): Double? = if (bookings > 0 && spend > 0) spend / bookings else null

    /** How many of a hundred messages became a paid booking. */
    fun conversion(messages: Double?, bookings: Int): Double? = if (messages != null && messages > 0) bookings / messages * 100 else null

    /** The price of its bookings for each pound spent. */
    fun roas(spend: Double, value: Double): Double? = if (spend > 0) value / spend else null

    /** The bookings made in a period. */
    fun soldIn(data: Business, range: DayRange): List<OrderFacts> = data.orders.filter { it.isBooking && it.booked != null && it.booked in range }

    fun recordRange(r: AdRecord): DayRange {
        val days = (1..daysInMonth(r.month)).filter { AdRecords.hasDay(r.covered, it) }
        val first = firstDayOf(r.month)
        return if (days.isEmpty()) monthRange(r.month) else DayRange(first + days.first() - 1, first + days.last() - 1)
    }

    private fun addKnown(list: List<Double?>): Double? = list.filterNotNull().takeIf { it.isNotEmpty() }?.sum()

    /** Every campaign of the period with what it really brought, the biggest spend first. Whole months only. */
    fun campaignResults(data: Business, range: DayRange): List<CampaignResult> {
        val records = data.ads.filter { firstDayOf(it.month) in range }.groupBy { AdRecords.campaignKey(it.campaign) }
        val orders = data.orders
            .filter { it.live && it.source?.kind == SourceKind.AD && it.source.campaign.isNotEmpty() && it.soldDay in range }
            .groupBy { AdRecords.campaignKey(it.source!!.campaign) }
        return (records.keys + orders.keys).map { key ->
            val months = records[key].orEmpty().sortedBy { it.month }
            val from = orders[key].orEmpty()
            val paid = from.filter { it.isBooking }
            val spend = months.sumOf { it.spend }
            val budgeted = months.lastOrNull { it.budget != null }
            val spans = months.map(::recordRange)
            CampaignResult(
                key = key,
                name = months.lastOrNull()?.campaign ?: from[0].source!!.campaign,
                from = spans.minOfOrNull { it.from },
                to = spans.maxOfOrNull { it.to },
                spend = spend,
                budget = budgeted?.budget,
                budgetKind = budgeted?.budgetKind,
                // A month that did not report its messages would make each one look too expensive.
                messages = if (months.isNotEmpty() && months.all { it.messages != null }) months.sumOf { it.messages ?: 0.0 } else null,
                interested = addKnown(months.map { it.interested }),
                orders = from.size,
                bookings = paid.size,
                value = paid.sumOf { it.price },
                collected = paid.sumOf { it.paid },
                profit = paid.sumOf { it.profit } - spend
            )
        }.sortedWith(compareByDescending<CampaignResult> { it.spend }.thenBy { it.key })
    }

    /** The days of a month that the ads reports cover, all campaigns together. */
    fun reportedDays(data: Business, month: Int): Int {
        val covered = data.ads.filter { it.month == month }.fold(0) { all, r -> all or r.covered }
        return (1..daysInMonth(month)).count { AdRecords.hasDay(covered, it) }
    }

    fun adsSummary(data: Business, range: DayRange): AdsSummary {
        val records = data.ads.filter { firstDayOf(it.month) in range }
        val told = records.filter { it.messages != null }
        val sold = data.orders.filter { it.isBooking && it.booked in range }
        val fromAds = sold.filter { it.source?.kind == SourceKind.AD }
        return AdsSummary(
            spend = data.costs.filter { it.category == ExpenseCategory.ADS.name }.sumOf { costIn(it, range) },
            reported = records.sumOf { it.spend },
            messages = addKnown(told.map { it.messages }),
            messagesSpend = told.sumOf { it.spend },
            interested = addKnown(records.map { it.interested }),
            bookings = sold.size,
            bookingsValue = sold.sumOf { it.price },
            withSource = sold.count { it.source != null },
            fromAds = fromAds.size,
            withoutCampaign = fromAds.count { it.source!!.campaign.isEmpty() },
            fromAdsValue = fromAds.sumOf { it.price },
            fromAdsProfit = fromAds.sumOf { it.profit }
        )
    }

    /** Where the clients who booked came from, the most first. */
    fun sourceMix(data: Business, range: DayRange): List<SourceShare> =
        data.orders.filter { it.isBooking && it.booked in range }
            .groupBy { it.source?.kind }
            .map { (kind, list) -> SourceShare(kind, list.size, list.sumOf { it.price }) }
            .sortedWith(compareByDescending<SourceShare> { it.bookings }.thenBy { it.kind?.name.orEmpty() })

    // --- Which days and hours bring more ---

    private const val ADS_WINDOW = 180
    private const val MIN_AD_DAYS = 21
    private const val MIN_MESSAGES = 60
    private const val MIN_HOUR_MESSAGES = 100
    private const val MIN_TRIES = 4

    /** One month can be an unusual one: no high confidence before about two months of the same weekday. */
    private const val SURE_TRIES = 8
    private const val MIN_EXPECTED = 10

    private class Cell(val slot: Int, val spend: Double, val messages: Double)

    /**
     * Compares what each slot brings for the same money with all the others together. A difference counts
     * only when it is big enough to matter and too big to be chance, allowing for how much days really vary.
     */
    private fun judge(cells: List<Cell>, slots: Int, enough: Boolean): List<SlotResult> {
        val totals = (0 until slots).map { slot ->
            val of = cells.filter { it.slot == slot }
            SlotResult(slot, of.size, of.sumOf { it.spend }, of.sumOf { it.messages }, null, Verdict.TEST, null)
        }
        val spend = totals.sumOf { it.spend }
        val messages = totals.sumOf { it.messages }
        val chi = cells.sumOf { c ->
            val expected = totals[c.slot].messages / totals[c.slot].spend * c.spend
            if (expected > 0) (c.messages - expected) * (c.messages - expected) / expected else 0.0
        }
        val freedom = cells.size - totals.count { it.times > 0 }
        val spread = if (freedom > 0) max(1.0, chi / freedom) else 1.0
        return totals.map { t ->
            val restSpend = spend - t.spend
            if (!enough || t.times < MIN_TRIES || restSpend <= 0 || messages * t.spend / spend < MIN_EXPECTED) return@map t
            val own = t.messages + 0.5
            val rest = messages - t.messages + 0.5
            val ratio = own / t.spend / (rest / restSpend)
            val z = ln(ratio) / sqrt(spread * (1 / own + 1 / rest))
            val verdict = if (ratio >= 1.15 && z >= 2.33) Verdict.GOOD else if (ratio <= 0.87 && z <= -2.33) Verdict.WEAK else Verdict.NORMAL
            val confidence = when {
                verdict == Verdict.NORMAL -> null
                abs(z) >= 2.97 && t.times >= SURE_TRIES -> Confidence.HIGH
                else -> Confidence.MEDIUM
            }
            t.copy(ratio = ratio, verdict = verdict, confidence = confidence)
        }
    }

    /** All campaigns together, day by day. A day whose messages are not known for some campaign has none. */
    fun adDays(ads: List<AdRecord>): List<AdDay> =
        ads.flatMap { r -> r.days.map { AdDay(firstDayOf(r.month) + it.at - 1, it.spend, it.messages) } }
            .groupBy { it.day }
            .map { (day, list) ->
                AdDay(day, list.sumOf { it.spend }, if (list.all { it.messages != null }) list.sumOf { it.messages!! } else null)
            }
            .sortedBy { it.day }

    /** The days of the week, by the messages they bring for the same money. */
    fun weekdayReport(data: Business): SlotReport? {
        val days = adDays(data.ads.filter { it.messages != null }).filter { it.spend > 0 && it.messages != null }
        val to = days.lastOrNull()?.day ?: return null
        val recent = days.filter { it.day > to - ADS_WINDOW }
        val messages = recent.sumOf { it.messages!! }
        val enough = recent.size >= MIN_AD_DAYS && messages >= MIN_MESSAGES
        return SlotReport(
            from = recent[0].day, to = to, days = recent.size, spend = recent.sumOf { it.spend }, messages = messages, enough = enough,
            slots = judge(recent.map { Cell(weekdayOf(it.day), it.spend, it.messages!!) }, 7, enough)
        )
    }

    /** The same for six parts of the day, from reports split by hour. */
    fun hourReport(data: Business): SlotReport? {
        fun told(h: AdSlot) = h.messages != null && h.spend > 0
        val records = data.ads.filter { it.hours.any(::told) }
        val last = records.maxOfOrNull { it.month } ?: return null
        val recent = records.filter { it.month > last - 6 }
        val cells = recent.flatMap { r -> r.hours.filter(::told).map { Cell(it.at / 4, it.spend, it.messages!!) } }
        val messages = cells.sumOf { it.messages }
        val enough = messages >= MIN_HOUR_MESSAGES
        val spans = recent.map(::recordRange)
        return SlotReport(
            from = spans.minOf { it.from }, to = spans.maxOf { it.to }, days = 0,
            spend = cells.sumOf { it.spend }, messages = messages, enough = enough, slots = judge(cells, 6, enough)
        )
    }

    /** The days clients really book on, over the last year. */
    fun bookingDays(data: Business): BookingDays {
        val range = lastDays(data.today, 365)
        val sold = soldIn(data, range)
        fun on(list: List<OrderFacts>) = (0..6).map { d -> list.filter { weekdayOf(it.booked!!) == d } }
        val counts = on(sold).map { it.size }
        val top = counts.indexOf(counts.max())
        val z = if (sold.isEmpty()) 0.0 else (counts[top] - sold.size / 7.0) / sqrt(sold.size * 6 / 49.0)
        val week = weekdayReport(data)
        val fromAds = if (week == null) emptyList() else sold.filter { it.source?.kind == SourceKind.AD && it.booked in week.range }
        return BookingDays(
            from = range.from, to = range.to, total = sold.size, counts = counts,
            best = if (sold.size >= MIN_BOOKINGS && z >= 2.33) top else null,
            adCounts = on(fromAds).map { it.size }, adValues = on(fromAds).map { list -> list.sumOf { it.price } }, adTotal = fromAds.size
        )
    }

    /** What each weekday's ads money brought back. Null with too few bookings, or when much of the money is not split by day: its bookings would look free. */
    fun adWeekdays(data: Business): List<AdWeekday>? {
        val week = weekdayReport(data) ?: return null
        val days = bookingDays(data)
        if (days.adTotal < ENOUGH_AD_BOOKINGS || week.spend < 0.8 * adsSummary(data, week.range).spend) return null
        return week.slots.map { AdWeekday(it.slot, it.spend, days.adCounts[it.slot], days.adValues[it.slot]) }
    }

    // --- Seasons ---

    /** The first month of steady work: walking back from now, before any three empty months in a row. */
    private fun historyStart(counts: Map<Int, Int>, last: Int): Int? {
        var start: Int? = null
        var empty = 0
        var month = last
        while (month > last - 60 && empty < 3) {
            if ((counts[month] ?: 0) > 0) {
                start = month
                empty = 0
            } else empty++
            month--
        }
        // The month the studio started in is rarely a whole one.
        return start?.plus(1)
    }

    private fun monthCounts(orders: List<OrderFacts>): Map<Int, Int> =
        orders.filter { it.live && it.shoot != null }.groupingBy { monthOfDay(it.shoot!!) }.eachCount()

    private fun isKind(o: OrderFacts, kind: SeasonKind) = kind == SeasonKind.ALL || occasionOf(o.booking.occasionType)?.key == kind.name

    /** Which months are busier, from at least one whole year. Weddings and engagements are looked at alone too. */
    fun seasonReport(data: Business, kind: SeasonKind): SeasonReport? {
        val to = monthOfDay(data.today) - 1
        val start = historyStart(monthCounts(data.orders), to) ?: return null
        val years = min(3, (to - start + 1).floorDiv(12))
        if (years < 1) return null
        val from = to - years * 12 + 1
        val whole = monthRange(from, years * 12)
        val chosen = data.orders.filter { it.live && it.shoot != null && it.shoot in whole && isKind(it, kind) }
        if (chosen.size < (if (kind == SeasonKind.ALL) 24 else 20)) return null
        val counts = monthCounts(chosen)
        val usual = chosen.size / 12.0
        val totals = (0..11).map { m -> counts.filterKeys { it % 12 == m }.values.sum() }
        fun z(m: Int) = (totals[m] - usual) / sqrt(usual)
        return SeasonReport(
            kind = kind, from = from, to = to, orders = chosen.size, years = years,
            index = totals.map { it / usual },
            high = (0..11).filter { totals[it] / usual >= 1.3 && z(it) >= 1.64 },
            low = (0..11).filter { totals[it] / usual <= 0.7 && z(it) <= -1.64 }
        )
    }

    /** How many days before the shoot a client usually books: the middle one of the last two years. */
    fun usualLeadDays(data: Business, kind: SeasonKind = SeasonKind.ALL): Int? {
        val leads = data.orders
            .filter { it.live && it.shoot != null && it.booked != null && it.shoot > data.today - 730 && it.shoot >= it.booked && isKind(it, kind) }
            .map { it.shoot!! - it.booked!! }
            .sorted()
        if (leads.size < 10) return null
        val half = leads.size / 2
        return Math.round(if (leads.size % 2 == 1) leads[half].toDouble() else (leads[half - 1] + leads[half]) / 2.0).toInt()
    }

    // --- Next month ---

    private const val PACE_MONTHS = 6

    /** [early]: the part of its orders that was booked by the same point before it started, null when too few dates are known. */
    private class PastMonth(val month: Int, val total: Int, val early: Double?)

    private fun pastMonth(orders: List<OrderFacts>, month: Int, daysBefore: Int): PastMonth {
        val list = orders.filter { it.live && it.shoot != null && monthOfDay(it.shoot) == month }
        val dated = list.mapNotNull { it.booked }
        val cutoff = firstDayOf(month) - daysBefore
        val early = if (list.isNotEmpty() && dated.size.toDouble() / list.size >= 0.7) dated.count { it <= cutoff }.toDouble() / dated.size else null
        return PastMonth(month, list.size, early)
    }

    /** Orders that usually still come in after this point, from the months before. */
    private fun latePace(months: List<PastMonth>): Double = average(months.map { it.total * (1 - it.early!!) })

    /** Next month, from what is already booked and what usually still comes. null when there is too little to go on. */
    fun forecastNextMonth(data: Business): Forecast? {
        val current = monthOfDay(data.today)
        val month = current + 1
        val daysBefore = firstDayOf(month) - data.today
        val start = historyStart(monthCounts(data.orders), current - 1) ?: return null
        val history = (current - min(24, current - start) until current).map { pastMonth(data.orders, it, daysBefore) }
        if (history.size < 3) return null

        val coming = data.orders.filter { it.live && it.shoot != null && monthOfDay(it.shoot) == month }
        val paced = history.filter { it.early != null }
        val usePace = paced.size >= 3 && history.takeLast(3).all { it.early != null }
        val season = seasonReport(data, SeasonKind.ALL)

        /** An average month, moved up or down when a whole year says that month is different. */
        fun averageMonth(before: List<PastMonth>, target: Int, withSeason: Boolean): Double {
            val used = before.takeLast(PACE_MONTHS)
            val usual = average(used.map { it.total.toDouble() })
            if (!withSeason || season == null) return usual
            val usedIndex = average(used.map { season.index[it.month % 12] })
            return if (usedIndex > 0) usual * season.index[target % 12] / usedIndex else usual
        }
        val from = if (usePace) paced else history
        val tests = from.indices.filter { it >= 3 }.takeLast(PACE_MONTHS).map { i ->
            val m = from[i]
            val before = from.take(i)
            val expected = if (usePace) m.total * m.early!! + latePace(before.takeLast(PACE_MONTHS)) else averageMonth(before, m.month, false)
            ForecastTest(m.month, expected, m.total)
        }

        val late = if (usePace) latePace(paced.takeLast(PACE_MONTHS)) else 0.0
        val orders = if (usePace) coming.size + late else max(coming.size.toDouble(), averageMonth(history, month, true))
        val spread = if (tests.size >= 3) sqrt(average(tests.map { (it.expected - it.actual) * (it.expected - it.actual) })) else sqrt(max(1.0, orders - coming.size))
        val margin = max(1.0, 1.28 * spread)
        val low = max(coming.size.toDouble(), orders - margin)
        val high = orders + margin

        val recent = monthRange(current - 6, 6)
        val priced = data.orders.filter { it.live && it.price > 0 && it.shoot in recent }
        val averagePrice = average(priced.map { it.price })
        val directShare = if (priced.isEmpty()) 0.0 else priced.sumOf { it.crew + it.printing } / priced.sumOf { it.price }
        val monthlyExpenses = average((current - 3 until current).map { m -> profitReport(data, monthRange(m)).let { it.ads + it.otherExpenses } })
        val bookedValue = coming.sumOf { it.price }
        val unpriced = coming.count { it.price <= 0 }
        fun revenueOf(count: Double) = bookedValue + (count - coming.size + unpriced) * averagePrice
        fun profitOf(count: Double) = revenueOf(count) * (1 - directShare) - monthlyExpenses

        val actual = tests.sumOf { it.actual }
        val error = if (tests.size >= 3 && actual > 0) tests.sumOf { abs(it.expected - it.actual) } / actual else null
        val averageOrders = average(history.takeLast(PACE_MONTHS).map { it.total.toDouble() })
        return Forecast(
            month = month, bookedOrders = coming.size, bookedValue = bookedValue, orders = orders, low = low, high = high,
            revenue = revenueOf(orders), revenueLow = revenueOf(low), revenueHigh = revenueOf(high),
            profit = profitOf(orders), profitLow = profitOf(low), profitHigh = profitOf(high),
            method = if (usePace) ForecastMethod.PACE else ForecastMethod.AVERAGE,
            basedOn = min(PACE_MONTHS, from.size),
            tests = tests, error = error,
            // Past months that came out close are not enough: a wide guess for this one is not a sure one.
            confidence = when {
                error == null || error > 0.35 -> Confidence.LOW
                error <= 0.2 && tests.size >= 5 && high - low <= orders * 0.6 -> Confidence.HIGH
                else -> Confidence.MEDIUM
            },
            averageOrders = averageOrders, averagePrice = averagePrice, directShare = directShare, monthlyExpenses = monthlyExpenses,
            decline = if (high < averageOrders) Confidence.HIGH else if (orders < averageOrders * 0.85) Confidence.MEDIUM else Confidence.LOW
        )
    }

    // --- What needs a look ---

    /** Things that got clearly worse, from enough numbers to say so. */
    fun alerts(data: Business): List<BusinessAlert> {
        val alerts = mutableListOf<BusinessAlert>()
        val today = data.today
        val current = monthOfDay(today)

        // Money clients still owe after their shoot.
        val late = data.orders.filter { it.live && it.left > 0 && it.shoot != null && it.shoot < today }
        if (late.isNotEmpty()) alerts += BusinessAlert.Uncollected(late.size, late.sumOf { it.left }, late.minOf { it.shoot!! })

        alerts += expenseAlerts(data, current)

        // New bookings of the last 30 days against the three times 30 days before them.
        val earlier = listOf(30, 60, 90).map { soldIn(data, lastDays(today, 30, it)).size }
        val usualSold = earlier.sum() / 3.0
        val sold = soldIn(data, lastDays(today, 30)).size
        if (earlier.all { it > 0 } && usualSold >= 3 && sold <= usualSold * 0.7 && (usualSold - sold) / sqrt(usualSold + usualSold / 3) >= 1.28) {
            alerts += BusinessAlert.BookingsDown(sold, usualSold)
        }
        messageCostAlert(data)?.let { alerts += it }
        conversionAlert(data, current)?.let { alerts += it }

        // A package that earns less for each order than it did.
        val older = groupProfits(data, DayRange(today - 269, today - 90), GroupBy.PACKAGE).associateBy { it.key }
        groupProfits(data, DayRange(today - 89, today), GroupBy.PACKAGE).mapNotNull { g ->
            val before = older[g.key] ?: return@mapNotNull null
            val less = g.orders >= ENOUGH_ORDERS && before.orders >= ENOUGH_ORDERS && before.averageProfit > 0 && g.averageProfit <= before.averageProfit * 0.85
            if (less) BusinessAlert.PackageDown(g.ar, g.averageProfit, before.averageProfit) else null
        }.minByOrNull { it.now / it.usual }?.let { alerts += it }

        // Orders of this month that were cancelled, against the three months before.
        fun share(list: List<ProfitReport>): Double {
            val off = list.sumOf { it.cancelled }
            val all = off + list.sumOf { it.orders }
            return if (all > 0) off.toDouble() / all else 0.0
        }
        val thisMonth = profitReport(data, monthRange(current))
        val before = (1..3).map { profitReport(data, monthRange(current - it)) }
        if (thisMonth.cancelled >= 3 && before.sumOf { it.orders } >= 6 && share(listOf(thisMonth)) >= share(before) * 2) {
            alerts += BusinessAlert.CancelledUp(thisMonth.cancelled, share(listOf(thisMonth)) * 100, share(before) * 100)
        }
        return alerts + wastedCampaigns(data, current)
    }

    /** This month's expenses, even before it ends, against whole months. */
    private fun expenseAlerts(data: Business, current: Int): List<BusinessAlert> {
        fun spentIn(month: Int, category: String?) = data.costs.filter { category == null || it.category == category }.sumOf { costIn(it, monthRange(month)) }
        fun usualSpend(category: String?): Double {
            val months = (1..3).map { spentIn(current - it, category) }.filter { it > 0 }
            return if (months.size >= 2) average(months) else 0.0
        }
        val allUsual = usualSpend(null)
        val allNow = spentIn(current, null)
        val jump = data.costs.map { it.category }.distinct()
            .map { BusinessAlert.ExpensesUp(it, spentIn(current, it), usualSpend(it)) }
            .filter { it.usual > 0 && it.now >= it.usual * 1.5 && it.now - it.usual >= allUsual * 0.1 }
            .maxByOrNull { it.now - it.usual }
        // One category that explains most of the rise says it better than the total.
        val explained = if (jump == null) 0.0 else jump.now - jump.usual
        val total = BusinessAlert.ExpensesUp(null, allNow, allUsual)
            .takeIf { allUsual > 0 && allNow >= allUsual * 1.3 && explained < (allNow - allUsual) * 0.7 }
        return listOfNotNull(total, jump)
    }

    /** The price of a message in the last 14 days of the reports against the 42 before them. */
    private fun messageCostAlert(data: Business): BusinessAlert? {
        val days = adDays(data.ads.filter { it.messages != null }).filter { it.messages != null }
        val end = days.lastOrNull()?.day ?: return null
        if (end < data.today - 45) return null
        val now = days.filter { it.day in end - 13..end }
        val before = days.filter { it.day in end - 55..end - 14 }
        val messages = now.sumOf { it.messages!! }
        val messagesBefore = before.sumOf { it.messages!! }
        if (messages < 30 || messagesBefore < 30) return null
        val cost = now.sumOf { it.spend } / messages
        val usual = before.sumOf { it.spend } / messagesBefore
        val z = ln(cost / usual) / sqrt(2 * (1 / messages + 1 / messagesBefore))
        return if (cost >= usual * 1.25 && z >= 1.64) BusinessAlert.MessageCostUp(cost, usual, end - 13, end) else null
    }

    /** Messages that became bookings: the last month the reports cover whole against the two before it. */
    private fun conversionAlert(data: Business, current: Int): BusinessAlert? {
        val monthly = data.ads.filter { it.month < current && it.messages != null }.map { it.month }.distinct()
            .filter { reportedDays(data, it) >= daysInMonth(it) * 0.9 }
            .sortedDescending()
        if (monthly.size < 2 || monthly[0] < current - 2) return null
        val summaries = monthly.filter { it >= monthly[0] - 2 }.map { adsSummary(data, monthRange(it)) }
        val onlyAds = summaries.all { it.sourcesKnown() }
        fun count(s: AdsSummary) = if (onlyAds) s.fromAds else s.bookings
        val last = summaries[0]
        val before = summaries.drop(1)
        val messages = last.messages ?: 0.0
        val messagesBefore = before.sumOf { it.messages ?: 0.0 }
        val soldBefore = before.sumOf(::count)
        if (messages < 100 || messagesBefore < 100 || soldBefore == 0) return null
        val now = count(last) / messages
        val usual = soldBefore / messagesBefore
        val expected = usual * messages
        val worse = now <= usual * 0.7 && (expected - count(last)) / sqrt(expected) >= 1.28
        return if (worse) BusinessAlert.ConversionDown(now * 100, usual * 100, onlyAds, monthly[0]) else null
    }

    /** Campaigns of the last two months that cost far more than they bring. */
    private fun wastedCampaigns(data: Business, current: Int): List<BusinessAlert> {
        val range = monthRange(current - 1, 2)
        val campaigns = campaignResults(data, range).filter { it.spend > 0 }
        val withMessages = campaigns.filter { it.messages != null }
        val summary = adsSummary(data, range)
        val named = summary.sourcesKnown() && summary.withoutCampaign <= summary.fromAds * 0.2
        val perBooking = if (summary.fromAds >= 3) summary.reported / summary.fromAds else 0.0
        return campaigns.mapNotNull { c ->
            val others = withMessages.filter { it.key != c.key }
            val otherMessages = others.sumOf { it.messages!! }
            val usual = if (otherMessages >= 30) others.sumOf { it.spend } / otherMessages else 0.0
            fun alert(reason: WasteReason, now: Double, than: Double) = BusinessAlert.CampaignWaste(reason, c.name, c.spend, c.messages ?: 0.0, now, than)
            // Dear messages are no waste when they turn into bookings at a normal price.
            val paysOff = named && c.bookings > 0 && (perBooking == 0.0 || c.spend / c.bookings <= perBooking * 1.5)
            if (c.messages != null && usual > 0 && !paysOff) {
                val expected = c.spend / usual
                if (c.messages == 0.0 && expected >= 5) return@mapNotNull alert(WasteReason.NO_MESSAGES, c.spend, usual)
                if (c.messages > 0 && c.spend / c.messages >= usual * 1.5 && (expected - c.messages) / sqrt(expected) >= 2.33) {
                    return@mapNotNull alert(WasteReason.EXPENSIVE, c.spend / c.messages, usual)
                }
            }
            if (named && c.bookings == 0 && perBooking > 0 && c.spend >= perBooking * 3) alert(WasteReason.NO_BOOKINGS, c.spend, perBooking) else null
        }
    }
}

/** The facts and what needs a look in them, worked out together away from the screen. */
@Immutable
data class BusinessNow(val data: Business, val alerts: List<BusinessAlert>)
