package com.example.data

import androidx.compose.runtime.Immutable
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** A cost that came in each of the last two months and is not recorded this month yet. */
@Immutable
data class RecurringExpense(
    val title: String,
    val category: ExpenseCategory,
    val amount: Double,
    val lastDayOfMonth: Int
)

/** What this month should end on: what is booked and recorded so far, less the usual costs still to come. */
@Immutable
data class MonthOutlook(
    val expectedProfit: Double,
    val upcomingShoots: Int,
    val stillToCollect: Double,
    val missingExpenses: List<RecurringExpense>,
    /** Average profit of the last three months, or null when there is too little history. */
    val usualProfit: Double?
) {
    val missingTotal: Double get() = missingExpenses.sumOf { it.amount }

    fun differenceFromUsualPercent(): Int? =
        usualProfit?.takeIf { it > 0.0 }?.let { ((expectedProfit - it) / it * 100.0).roundToInt() }
}

@Immutable
data class PlaceStats(
    val key: String,
    val name: String,
    val visits: Int,
    val income: Double,
    val lastVisitMillis: Long,
    /** Average time on site in minutes, 0 when no arrival was recorded there. */
    val averageMinutes: Int,
    /** What to open in the maps app: the pinned point when there is one, otherwise the name. */
    val mapQuery: String
) {
    val averageIncome: Double get() = if (visits > 0) income / visits else 0.0
}

sealed interface MoneyTipAction {
    data class OpenBooking(val bookingId: String) : MoneyTipAction
    data class RecordExpense(val expense: RecurringExpense) : MoneyTipAction
    data object ShowPlaces : MoneyTipAction
    data object ShowTeam : MoneyTipAction
}

@Immutable
data class MoneyTip(
    val id: String,
    val title: String,
    val detail: String,
    val tone: InsightSeverity,
    val action: MoneyTipAction? = null
)

/** Reads the studio's own orders and expenses and says what is worth doing about the money. */
object MoneyInsights {
    private const val SAME_PLACE_METERS = 150.0
    private const val LOW_MARGIN = 0.25
    private const val DAY_MILLIS = 86_400_000L
    private val LINK = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val LAT_LNG = Regex("""-?\d{1,3}\.\d+\s*[,،]\s*-?\d{1,3}\.\d+""")
    private val BILL_WORDS = setOf(
        "فاتوره", "فواتير", "مصاريف", "مصروف", "دفع", "اشتراك", "قسط", "شراء", "حساب", "bill", "monthly", "the"
    )
    private val MONTH_WORDS = setOf(
        "شهر", "يناير", "فبراير", "مارس", "ابريل", "مايو", "يونيو", "يونيه", "يوليو", "يوليه",
        "اغسطس", "سبتمبر", "اكتوبر", "نوفمبر", "ديسمبر", "january", "february", "march", "april", "may",
        "june", "july", "august", "september", "october", "november", "december"
    )

    /** "تصوير واحد", "تصويرين", "4 تصويرات", "12 تصوير". */
    fun arabicCount(count: Int, one: String, two: String, few: String): String = when (count) {
        1 -> one
        2 -> two
        in 3..10 -> "$count $few"
        else -> "$count ${one.removeSuffix(" واحد")}"
    }

    fun visitsText(visits: Int): String = AppLocalization.tr(
        arabicCount(visits, "مرة", "مرتين", "مرات"),
        if (visits == 1) "once" else "$visits times"
    )

    // --- This month ---

    fun missingRecurringExpenses(expenses: List<StudioExpense>, nowMillis: Long): List<RecurringExpense> {
        val thisMonth = monthIndex(nowMillis)
        val byKey = expenses.filter { it.dateMillis > 0L && it.amount > 0.0 && !AdRecords.isAdRecord(it) }
            .groupBy(::billKey)
        return byKey.values.mapNotNull { list ->
            val months = list.groupBy { monthIndex(it.dateMillis) }
            val last = months[thisMonth - 1].orEmpty()
            val before = months[thisMonth - 2].orEmpty()
            // Something bought several times a month (like transport) is not a monthly bill.
            if (thisMonth in months || last.size !in 1..2 || before.size !in 1..2) return@mapNotNull null
            val latest = last.maxBy { it.dateMillis }
            RecurringExpense(
                title = withoutMonth(latest.title).ifBlank { latest.title },
                category = latest.categoryEnum(),
                amount = last.sumOf { it.amount },
                lastDayOfMonth = calendar(latest.dateMillis).get(Calendar.DAY_OF_MONTH)
            )
        }.sortedByDescending { it.amount }
    }

    /**
     * The same bill is rarely typed the same way twice: "إيجار الاستوديو" one month, "إيجار شهر 11" the
     * next. The category and the first word that names the thing tell bills apart.
     */
    private fun billKey(expense: StudioExpense): String {
        val words = StudioArabicSearch.normalize(withoutMonth(expense.title)).split(' ').filter { it.isNotBlank() }
        val name = words.firstOrNull { it !in BILL_WORDS } ?: words.firstOrNull().orEmpty()
        return expense.category + ":" + if (name.length > 4) name.removePrefix("ال") else name
    }

    fun monthOutlook(bookings: List<Booking>, expenses: List<StudioExpense>, nowMillis: Long): MonthOutlook {
        val now = calendar(nowMillis)
        val report = reportFor(bookings, expenses, monthIndex(nowMillis))
        val missing = missingRecurringExpenses(expenses, nowMillis)
        val tomorrow = BookingAutoLifecycleLogic.addLocalDays(BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis), 1)
        val upcoming = ExpenseAndTeamAnalytics
            .filterBookingsByPeriod(bookings, now.get(Calendar.YEAR), now.get(Calendar.MONTH))
            .count { it.statusEnum() != BookingStatus.CANCELLED && it.sessionDateMillis >= tomorrow }
        return MonthOutlook(
            expectedProfit = report.realNetProfit - missing.sumOf { it.amount },
            upcomingShoots = upcoming,
            stillToCollect = report.remaining,
            missingExpenses = missing,
            usualProfit = usualProfit(bookings, expenses, monthIndex(nowMillis))
        )
    }

    private fun usualProfit(bookings: List<Booking>, expenses: List<StudioExpense>, thisMonth: Int): Double? {
        val reports = (1..3).map { reportFor(bookings, expenses, thisMonth - it) }.filter { it.bookingsCount > 0 }
        return if (reports.size < 2) null else reports.sumOf { it.realNetProfit } / reports.size
    }

    // --- Who owes money ---

    /** Orders already shot with money left on the client, oldest first. */
    fun lateClientBalances(bookings: List<Booking>, nowMillis: Long): List<Booking> {
        val today = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        return bookings.filter {
            it.statusEnum() != BookingStatus.CANCELLED && it.sessionDateMillis in 1L until today && it.remainingAmount() > 0.0
        }.sortedBy { it.sessionDateMillis }
    }

    // --- Places ---

    /** Places the studio has shot at, most visited first. Upcoming and cancelled orders do not count. */
    fun topPlaces(bookings: List<Booking>, nowMillis: Long, sinceMillis: Long = 0L): List<PlaceStats> {
        val groups = LinkedHashMap<String, MutableList<Booking>>()
        val unnamed = ArrayList<Booking>()
        for (b in bookings) {
            if (b.statusEnum() == BookingStatus.CANCELLED) continue
            if (b.sessionDateMillis !in maxOf(1L, sinceMillis)..nowMillis) continue
            val key = placeKey(b.location)
            when {
                key.isNotEmpty() -> groups.getOrPut(key) { mutableListOf() }.add(b)
                b.hasResolvedVenueCoordinates() -> unnamed.add(b)
                b.location.isNotBlank() -> groups.getOrPut(b.location.trim()) { mutableListOf() }.add(b)
            }
        }
        // An order with only a map pin belongs to the named place at that same spot, if there is one.
        for (b in unnamed) {
            val near = groups.entries
                .mapNotNull { (key, list) -> list.mapNotNull { metersBetween(b, it) }.minOrNull()?.let { key to it } }
                .filter { it.second <= SAME_PLACE_METERS }
                .minByOrNull { it.second }
            groups.getOrPut(near?.first ?: "pin:${b.venueLat},${b.venueLng}") { mutableListOf() }.add(b)
        }
        return groups.map { (key, list) ->
            val names = list.map { placeName(it.location) }.filter { it.isNotEmpty() }
            val pinned = list.filter { it.hasResolvedVenueCoordinates() }.maxByOrNull { it.sessionDateMillis }
            val times = list.mapNotNull { b ->
                b.locationSessions.values.filter { !it.isOnSite }.maxOfOrNull { it.totalMinutes }?.takeIf { it > 0L }
            }
            val name = names.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            PlaceStats(
                key = key,
                name = name ?: AppLocalization.tr("مكان على الخريطة", "Place on the map"),
                visits = list.size,
                income = list.sumOf { it.totalAmount },
                lastVisitMillis = list.maxOf { it.sessionDateMillis },
                averageMinutes = if (times.isEmpty()) 0 else times.average().roundToInt(),
                mapQuery = pinned?.let { "${it.venueLat},${it.venueLng}" } ?: list.last().location.trim()
            )
        }.sortedWith(compareByDescending<PlaceStats> { it.visits }.thenByDescending { it.income })
    }

    /** The place's name as typed, without a map link or raw coordinates. */
    private fun placeName(location: String): String =
        LAT_LNG.replace(LINK.replace(StudioDigits.normalizeToLatin(location), " "), " ")
            .trim(' ', '-', ',', '،', '.', '\n')
            .replace(Regex("\\s+"), " ")

    /** "قاعة الماسة" and "الماسه" are the same place. */
    private fun placeKey(location: String): String {
        val words = StudioArabicSearch.normalize(placeName(location)).split(' ', '-', '،', ',').filter { it.isNotBlank() }
        val meaningful = words.filter { it != "قاعه" && it != "القاعه" && it != "hall" }.ifEmpty { words }
        return meaningful.joinToString(" ") { if (it.length > 4) it.removePrefix("ال") else it }
    }

    private fun metersBetween(a: Booking, b: Booking): Double? {
        if (!a.hasResolvedVenueCoordinates() || !b.hasResolvedVenueCoordinates()) return null
        val metersPerDegree = 111_320.0
        val dLat = (a.venueLat!! - b.venueLat!!) * metersPerDegree
        val dLng = (a.venueLng!! - b.venueLng!!) * metersPerDegree * cos(Math.toRadians(a.venueLat))
        return hypot(dLat, dLng)
    }

    // --- Suggestions ---

    /** Suggestions from the studio's own numbers, the ones that lose money first. Each needs enough orders behind it. */
    fun tips(
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        team: List<PhotographerPayoutSummary>,
        currency: String,
        nowMillis: Long
    ): List<MoneyTip> {
        fun money(amount: Double) = ReceiptGenerator.formatMoney(amount, currency)
        fun tr(ar: String, en: String) = AppLocalization.tr(ar, en)
        val live = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED && it.sessionDateMillis > 0L }
        val lastYear = live.filter { it.sessionDateMillis in (nowMillis - 365L * DAY_MILLIS)..nowMillis }
        val tips = ArrayList<MoneyTip>()

        val holding = team.filter { it.cashHeld > 0.0 }
        if (holding.isNotEmpty()) {
            val who = holding.joinToString(tr("، ", ", ")) { "${it.photographerName} ${money(it.cashHeld)}" }
            tips += MoneyTip(
                id = "cash_with_team",
                title = tr("فلوس لسه مع المصورين", "Cash still with the photographers"),
                detail = tr("حصّلوها من العملاء ولسه ما استلمتهاش: $who.", "Collected from clients and not handed over yet: $who."),
                tone = InsightSeverity.WARNING,
                action = MoneyTipAction.ShowTeam
            )
        }

        val today = calendar(nowMillis).get(Calendar.DAY_OF_MONTH)
        missingRecurringExpenses(expenses, nowMillis).filter { it.lastDayOfMonth <= today }.take(2).forEach { bill ->
            tips += MoneyTip(
                id = "recurring_${bill.title}",
                title = tr("«${bill.title}» لسه ما اتسجلش الشهر ده", "\"${bill.title}\" is not recorded this month"),
                detail = tr(
                    "اتسجل الشهرين اللي فاتوا، وآخر مرة كان ${money(bill.amount)}. من غيره الربح بيبان أعلى من الحقيقة.",
                    "It was recorded in the last two months, ${money(bill.amount)} last time. Without it the profit looks too high."
                ),
                tone = InsightSeverity.WARNING,
                action = MoneyTipAction.RecordExpense(bill)
            )
        }

        val thin = live.filter {
            it.sessionDateMillis >= nowMillis - 60L * DAY_MILLIS && it.totalAmount > 0.0 && jobCost(it) > 0.0 &&
                jobProfit(it) / it.totalAmount < LOW_MARGIN
        }.sortedBy { jobProfit(it) / it.totalAmount }
        thin.firstOrNull()?.let { worst ->
            val more = if (thin.size > 1) tr(" وفي ${thin.size - 1} غيره كده.", " ${thin.size - 1} more like it.") else ""
            tips += MoneyTip(
                id = "low_margin",
                title = tr("حجز ${worst.clientName} مكسبه قليل", "${worst.clientName}'s order earns little"),
                detail = tr(
                    "سعره ${money(worst.totalAmount)}، والمصورين والطباعة ${money(jobCost(worst))}. راجع الأجر أو السعر.$more",
                    "Priced ${money(worst.totalAmount)}, team and printing cost ${money(jobCost(worst))}. Review the fees or the price.$more"
                ),
                tone = InsightSeverity.WARNING,
                action = worst.id.takeIf { it.isNotBlank() }?.let { MoneyTipAction.OpenBooking(it) }
            )
        }

        expenseJump(expenses, nowMillis)?.let { (category, now, usual) ->
            val label = category.displayLabel()
            tips += MoneyTip(
                id = "expense_jump",
                title = tr("مصاريف «$label» زادت الشهر ده", "$label spending is up this month"),
                detail = tr("وصلت ${money(now)}، ومتوسط الشهور اللي فاتت ${money(usual)}.", "${money(now)} so far, against a usual ${money(usual)}."),
                tone = InsightSeverity.WARNING
            )
        }

        nextMonthIsQuiet(live, nowMillis)?.let { (next, usual) ->
            tips += MoneyTip(
                id = "quiet_month",
                title = tr("الشهر الجاي لسه فاضي", "Next month is still quiet"),
                detail = tr(
                    "محجوز فيه $next، ومتوسطك $usual في الشهر. وقت مناسب لعرض أو رسالة لعملاءك القدام.",
                    "$next booked, against your usual $usual a month. A good time for an offer or a message to past clients."
                ),
                tone = InsightSeverity.OPPORTUNITY
            )
        }

        busiestDay(lastYear)?.let { (day, share) ->
            tips += MoneyTip(
                id = "busy_day",
                title = tr("يوم $day عليه $share% من شغلك", "$share% of your work is on $day"),
                detail = tr(
                    "جرّب سعر أعلى ليوم $day، وعرض على الأيام الهادية.",
                    "Try a higher price for $day and an offer on the quiet days."
                ),
                tone = InsightSeverity.OPPORTUNITY
            )
        }

        bestPackage(lastYear)?.let { (name, average, usual) ->
            tips += MoneyTip(
                id = "best_package",
                title = tr("أكتر باقة بتكسّبك: $name", "Your best earning package: $name"),
                detail = tr(
                    "مكسبها ${money(average)} في المتوسط، ومتوسط كل شغلك ${money(usual)}. رشّحها الأول للعميل الجديد.",
                    "It earns ${money(average)} on average, against ${money(usual)} overall. Offer it first to new clients."
                ),
                tone = InsightSeverity.OPPORTUNITY
            )
        }

        topPlaces(lastYear, nowMillis).firstOrNull()?.takeIf { it.visits >= 4 }?.let { place ->
            tips += MoneyTip(
                id = "partner_place",
                title = tr("صورت في «${place.name}» ${visitsText(place.visits)}", "You shot at \"${place.name}\" ${visitsText(place.visits)}"),
                detail = tr(
                    "جابتلك ${money(place.income)} في سنة. اتفق مع إدارة المكان يرشحوك لعملاءهم.",
                    "It brought ${money(place.income)} in a year. Ask them to recommend you to their clients."
                ),
                tone = InsightSeverity.OPPORTUNITY,
                action = MoneyTipAction.ShowPlaces
            )
        }
        return tips
    }

    private fun jobCost(b: Booking): Double = b.crewCost() + b.printCost.coerceAtLeast(0.0)

    private fun jobProfit(b: Booking): Double = b.totalAmount - jobCost(b)

    /** The category furthest above its usual month: half as much again or more. */
    private fun expenseJump(expenses: List<StudioExpense>, nowMillis: Long): Triple<ExpenseCategory, Double, Double>? {
        val thisMonth = monthIndex(nowMillis)
        return expenses.filter { it.dateMillis > 0L && it.amount > 0.0 }.groupBy { it.categoryEnum() }
            .mapNotNull { (category, list) ->
                val byMonth = list.groupBy { monthIndex(it.dateMillis) }.mapValues { (_, l) -> l.sumOf { it.amount } }
                val past = (1..3).mapNotNull { byMonth[thisMonth - it] }
                val now = byMonth[thisMonth] ?: return@mapNotNull null
                val usual = past.average()
                if (past.size >= 2 && now >= usual * 1.5) Triple(category, now, usual) else null
            }.maxByOrNull { it.second - it.third }
    }

    /** Near the end of a month, how the next one compares with the usual count of shoots. */
    private fun nextMonthIsQuiet(live: List<Booking>, nowMillis: Long): Pair<Int, Int>? {
        if (calendar(nowMillis).get(Calendar.DAY_OF_MONTH) < 20) return null
        val thisMonth = monthIndex(nowMillis)
        val counts = live.groupingBy { monthIndex(it.sessionDateMillis) }.eachCount()
        val past = (1..3).mapNotNull { counts[thisMonth - it] }
        if (past.size < 2) return null
        val usual = past.average().roundToInt()
        val next = counts[thisMonth + 1] ?: 0
        return if (usual >= 3 && next * 2 < usual) next to usual else null
    }

    private fun busiestDay(lastYear: List<Booking>): Pair<String, Int>? {
        if (lastYear.size < 12) return null
        val (day, count) = lastYear.groupingBy { calendar(it.sessionDateMillis).get(Calendar.DAY_OF_WEEK) }
            .eachCount().maxBy { it.value }
        val share = (count * 100.0 / lastYear.size).roundToInt()
        return if (share >= 35) dayName(day) to share else null
    }

    private fun dayName(calendarDay: Int): String = when (calendarDay) {
        Calendar.SATURDAY -> AppLocalization.tr("السبت", "Saturday")
        Calendar.SUNDAY -> AppLocalization.tr("الأحد", "Sunday")
        Calendar.MONDAY -> AppLocalization.tr("الاتنين", "Monday")
        Calendar.TUESDAY -> AppLocalization.tr("التلات", "Tuesday")
        Calendar.WEDNESDAY -> AppLocalization.tr("الأربع", "Wednesday")
        Calendar.THURSDAY -> AppLocalization.tr("الخميس", "Thursday")
        else -> AppLocalization.tr("الجمعة", "Friday")
    }

    private fun bestPackage(lastYear: List<Booking>): Triple<String, Double, Double>? {
        val priced = lastYear.filter { it.totalAmount > 0.0 }
        val packages = priced.filter { it.packageName.isNotBlank() }
            .groupBy { StudioArabicSearch.normalize(it.packageName) }.values.filter { it.size >= 3 }
        if (packages.size < 2) return null
        val usual = priced.sumOf { jobProfit(it) } / priced.size
        val best = packages.maxBy { list -> list.sumOf { jobProfit(it) } / list.size }
        val average = best.sumOf { jobProfit(it) } / best.size
        val name = best.last().packageName.trim().lineSequence().first().let { if (it.length > 40) it.take(39) + "…" else it }
        return if (usual > 0.0 && average >= usual * 1.2) Triple(name, average, usual) else null
    }

    // --- Dates ---

    private fun reportFor(bookings: List<Booking>, expenses: List<StudioExpense>, monthIndex: Int): StudioFinancialReport =
        ExpenseAndTeamAnalytics.computeFinancialReport(bookings, expenses, monthIndex / 12, monthIndex % 12)

    /** "إيجار شهر 11" and "إيجار ديسمبر" are the same bill. */
    private fun withoutMonth(title: String): String = title.trim().split(Regex("\\s+")).filterNot { word ->
        val plain = StudioArabicSearch.normalize(word).trim('/', '-', '(', ')', '.')
        plain in MONTH_WORDS || plain.toDoubleOrNull() != null || plain.matches(Regex("\\d{1,2}[/-]\\d{2,4}"))
    }.joinToString(" ")

    private fun calendar(millis: Long): Calendar = Calendar.getInstance().apply { timeInMillis = millis }

    private fun monthIndex(millis: Long): Int = calendar(millis).let { it.get(Calendar.YEAR) * 12 + it.get(Calendar.MONTH) }
}
