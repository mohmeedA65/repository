package com.example.data

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

// =============================================================================
// 1. BOOKING CALENDAR LOGIC (Monthly RTL Sat->Fri + Yearly 12-Month Overview)
// =============================================================================

@Immutable
data class CalendarDayCell(
    val year: Int,
    val monthZeroBased: Int,
    val dayOfMonth: Int,
    val startOfDayMillis: Long,
    val bookings: List<Booking>,
    val activeBookingsCount: Int,
    val hasConfirmed: Boolean,
    val hasPending: Boolean,
    val hasCompleted: Boolean,
    val hasConflict: Boolean,
    val isToday: Boolean
)

@Immutable
data class MonthKpis(
    val activeBookingsCount: Int,
    val uniqueBookedDays: Int,
    val totalDaysInMonth: Int,
    val revenue: Double,
    val collected: Double,
    val remaining: Double,
    val netProfit: Double
)

@Immutable
data class MonthCalendarData(
    val year: Int,
    val monthZeroBased: Int,
    val leadingBlanks: Int,
    val days: List<CalendarDayCell>,
    val kpis: MonthKpis
)

@Immutable
data class MonthOverviewTile(
    val year: Int,
    val monthZeroBased: Int,
    val arabicName: String,
    val activeBookingsCount: Int,
    val uniqueBookedDays: Int,
    val totalDaysInMonth: Int,
    val revenue: Double,
    val collected: Double,
    val remaining: Double,
    val hasRemaining: Boolean
)

@Immutable
data class YearCalendarSummary(
    val year: Int,
    val months: List<MonthOverviewTile>,
    val totalBookings: Int,
    val totalUniqueBookedDays: Int,
    val totalDaysInYear: Int,
    val totalRevenue: Double,
    val totalCollected: Double,
    val totalRemaining: Double,
    val totalNetProfit: Double
)

object BookingCalendarLogic {
    val ARABIC_MONTHS: List<String> = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    val ENGLISH_MONTHS: List<String> = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    // Saturday-first week headers (Sat -> Fri)
    val ARABIC_WEEKDAYS_SAT_FIRST: List<String> = listOf(
        "سبت", "أحد", "إثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة"
    )

    val ENGLISH_WEEKDAYS_SAT_FIRST: List<String> = listOf(
        "Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri"
    )

    fun arabicMonthName(monthZeroBased: Int): String =
        ARABIC_MONTHS.getOrElse(monthZeroBased.coerceIn(0, 11)) { "" }

    fun monthName(
        monthZeroBased: Int,
        language: AppLanguage = AppLocalization.currentLanguage
    ): String =
        if (language.isEnglish) {
            ENGLISH_MONTHS.getOrElse(monthZeroBased.coerceIn(0, 11)) { "" }
        } else {
            arabicMonthName(monthZeroBased)
        }

    fun weekdaysSatFirst(language: AppLanguage = AppLocalization.currentLanguage): List<String> =
        if (language.isEnglish) ENGLISH_WEEKDAYS_SAT_FIRST else ARABIC_WEEKDAYS_SAT_FIRST

    fun daysInMonth(year: Int, monthZeroBased: Int): Int {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased.coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    fun startOfDayMillis(year: Int, monthZeroBased: Int, dayOfMonth: Int, hour: Int = 12): Long {
        return Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, dayOfMonth)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Converts Calendar.DAY_OF_WEEK (Sunday=1..Saturday=7) into Saturday-first column index (Sat=0, Sun=1..Fri=6).
     */
    fun saturdayFirstIndex(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.SATURDAY -> 0
        Calendar.SUNDAY -> 1
        Calendar.MONDAY -> 2
        Calendar.TUESDAY -> 3
        Calendar.WEDNESDAY -> 4
        Calendar.THURSDAY -> 5
        Calendar.FRIDAY -> 6
        else -> 0
    }

    fun buildMonthGrid(
        year: Int,
        monthZeroBased: Int,
        bookings: List<Booking>,
        todayMillis: Long = System.currentTimeMillis()
    ): MonthCalendarData {
        val safeMonth = monthZeroBased.coerceIn(0, 11)
        val totalDays = daysInMonth(year, safeMonth)
        val firstDayCal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, safeMonth)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val leadingBlanks = saturdayFirstIndex(firstDayCal.get(Calendar.DAY_OF_WEEK))

        val todayCal = Calendar.getInstance().apply { timeInMillis = todayMillis }
        val todayY = todayCal.get(Calendar.YEAR)
        val todayM = todayCal.get(Calendar.MONTH)
        val todayD = todayCal.get(Calendar.DAY_OF_MONTH)

        val dayMap = mutableMapOf<Int, MutableList<Booking>>()
        val tempCal = Calendar.getInstance()
        for (booking in bookings) {
            if (booking.sessionDateMillis <= 0L) continue
            tempCal.timeInMillis = booking.sessionDateMillis
            if (tempCal.get(Calendar.YEAR) == year && tempCal.get(Calendar.MONTH) == safeMonth) {
                val d = tempCal.get(Calendar.DAY_OF_MONTH)
                dayMap.getOrPut(d) { mutableListOf() }.add(booking)
            }
        }

        var monthActiveCount = 0
        var monthUniqueBookedDays = 0
        var monthRevenue = 0.0
        var monthCollected = 0.0
        var monthRemaining = 0.0
        var monthNetProfit = 0.0

        val dayStartCal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, safeMonth)
            set(Calendar.HOUR_OF_DAY, 16)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val cells = (1..totalDays).map { day ->
            val dayBookings = (dayMap[day] ?: emptyList()).sortedBy { it.sessionDateMillis }
            val activeDayBookings = dayBookings.filter { it.statusEnum() != BookingStatus.CANCELLED }

            if (activeDayBookings.isNotEmpty()) {
                monthUniqueBookedDays++
                monthActiveCount += activeDayBookings.size
                for (b in activeDayBookings) {
                    monthRevenue += b.totalAmount
                    monthCollected += b.depositAmount
                    monthRemaining += b.remainingAmount()
                    monthNetProfit += b.financials().netProfit
                }
            }

            val hasConflict = hasAnySlotConflict(activeDayBookings)
            val hasConfirmed = activeDayBookings.any {
                it.statusEnum() == BookingStatus.CONFIRMED || it.statusEnum() == BookingStatus.IN_PROGRESS
            }
            val hasPending = activeDayBookings.any { it.statusEnum() == BookingStatus.PENDING }
            val hasCompleted = activeDayBookings.any { it.statusEnum() == BookingStatus.COMPLETED }

            dayStartCal.set(Calendar.DAY_OF_MONTH, day)
            CalendarDayCell(
                year = year,
                monthZeroBased = safeMonth,
                dayOfMonth = day,
                startOfDayMillis = dayStartCal.timeInMillis,
                bookings = dayBookings,
                activeBookingsCount = activeDayBookings.size,
                hasConfirmed = hasConfirmed,
                hasPending = hasPending,
                hasCompleted = hasCompleted,
                hasConflict = hasConflict,
                isToday = (year == todayY && safeMonth == todayM && day == todayD)
            )
        }

        return MonthCalendarData(
            year = year,
            monthZeroBased = safeMonth,
            leadingBlanks = leadingBlanks,
            days = cells,
            kpis = MonthKpis(
                activeBookingsCount = monthActiveCount,
                uniqueBookedDays = monthUniqueBookedDays,
                totalDaysInMonth = totalDays,
                revenue = monthRevenue,
                collected = monthCollected,
                remaining = monthRemaining,
                netProfit = monthNetProfit
            )
        )
    }

    fun buildYearlySummary(
        year: Int,
        bookings: List<Booking>
    ): YearCalendarSummary {
        val tempCal = Calendar.getInstance()
        val byMonth = Array(12) { mutableListOf<Booking>() }
        for (booking in bookings) {
            if (booking.sessionDateMillis <= 0L) continue
            if (booking.statusEnum() == BookingStatus.CANCELLED) continue
            tempCal.timeInMillis = booking.sessionDateMillis
            if (tempCal.get(Calendar.YEAR) == year) {
                val m = tempCal.get(Calendar.MONTH)
                if (m in 0..11) byMonth[m].add(booking)
            }
        }

        var totalBookings = 0
        var totalUniqueDays = 0
        var totalRevenue = 0.0
        var totalCollected = 0.0
        var totalRemaining = 0.0
        var totalNetProfit = 0.0

        val tiles = (0..11).map { m ->
            val list = byMonth[m]
            val daysSet = HashSet<Int>()
            var rev = 0.0
            var col = 0.0
            var rem = 0.0
            var net = 0.0
            for (b in list) {
                tempCal.timeInMillis = b.sessionDateMillis
                daysSet.add(tempCal.get(Calendar.DAY_OF_MONTH))
                rev += b.totalAmount
                col += b.depositAmount
                rem += b.remainingAmount()
                net += b.financials().netProfit
            }
            totalBookings += list.size
            totalUniqueDays += daysSet.size
            totalRevenue += rev
            totalCollected += col
            totalRemaining += rem
            totalNetProfit += net

            MonthOverviewTile(
                year = year,
                monthZeroBased = m,
                arabicName = monthName(m),
                activeBookingsCount = list.size,
                uniqueBookedDays = daysSet.size,
                totalDaysInMonth = daysInMonth(year, m),
                revenue = rev,
                collected = col,
                remaining = rem,
                hasRemaining = rem > 0.0
            )
        }

        return YearCalendarSummary(
            year = year,
            months = tiles,
            totalBookings = totalBookings,
            totalUniqueBookedDays = totalUniqueDays,
            totalDaysInYear = if (isLeapYear(year)) 366 else 365,
            totalRevenue = totalRevenue,
            totalCollected = totalCollected,
            totalRemaining = totalRemaining,
            totalNetProfit = totalNetProfit
        )
    }

    fun formatCompactAmount(amount: Double): String {
        val absVal = abs(amount)
        val sign = if (amount < 0.0) "-" else ""
        return when {
            absVal >= 1_000_000.0 -> {
                val m = absVal / 1_000_000.0
                if (m % 1.0 < 0.05) "${sign}${m.toLong()}M" else "${sign}${String.format(Locale.US, "%.1fM", m)}"
            }
            absVal >= 1_000.0 -> {
                val k = absVal / 1_000.0
                if (k % 1.0 < 0.05) "${sign}${k.toLong()}k" else "${sign}${String.format(Locale.US, "%.1fk", k)}"
            }
            else -> "${sign}${absVal.roundToInt()}"
        }
    }

    private fun hasAnySlotConflict(activeDayBookings: List<Booking>): Boolean {
        val timed = activeDayBookings.filter { it.hasExplicitTime && it.sessionDateMillis > 0L }
            .sortedBy { it.sessionDateMillis }
        if (timed.size < 2) return false
        val windowMs = 2L * 60L * 60L * 1000L
        for (i in 0 until timed.lastIndex) {
            if (abs(timed[i + 1].sessionDateMillis - timed[i].sessionDateMillis) < windowMs) {
                return true
            }
        }
        return false
    }
}

// =============================================================================
// 2. CLIENTS CRM AGGREGATOR (Zero-Extra-Collection Smart Directory)
// =============================================================================

@Immutable
data class ClientProfileSummary(
    val key: String,
    val name: String,
    val phone: String,
    val phone2: String,
    val bookingCount: Int,
    val totalBookingsCount: Int = bookingCount,
    val totalAmount: Double,
    val totalPaid: Double,
    val totalRemaining: Double,
    val isVip: Boolean,
    val lastSessionMillis: Long,
    val bookings: List<Booking>,
    /** Two orders on one day with one package and price: both are real receipts, but one may be typed twice. */
    val maybeRepeated: Boolean = false
) {
    /** Orders put together by name alone, with no phone to tell two people of the same name apart. */
    val maybeSeveralPeople: Boolean get() = key.startsWith("n:") && bookings.size > 1

    val searchWords: String by lazy {
        listOf(name, phone, phone2).joinToString("\n") { StudioArabicSearch.normalize(it) }
    }
}

object ClientCrmAggregator {
    private const val GENERATED_RECEIPT = "sh-"

    fun normalizePhoneKey(phone: String): String {
        val primary = StudioPhoneUtils.extractPhones(phone).firstOrNull().orEmpty()
        val digits = primary.filter { it.isDigit() }
        return if (digits.length >= 8) digits.takeLast(10) else digits
    }

    private fun bookingRichnessScore(b: Booking): Int {
        var score = 0
        if (b.location.isNotBlank()) score++
        if (b.photographerName.isNotBlank()) score++
        if (b.packageName.isNotBlank()) score++
        if (b.notes.isNotBlank()) score++
        if (b.deliveryDate.isNotBlank()) score++
        if (b.depositAmount > 0.0) score++
        if (b.totalAmount > 0.0) score++
        return score
    }

    /**
     * Collapses repeated rows for the same client (duplicate Sheet rows with same normalized receipt
     * number or duplicate bookings on the exact same real calendar day in the same active/cancelled state)
     * so repeated exports/rows do not inflate session counts or create false VIP entries.
     */
    private fun deduplicateClientBookings(clientBookings: List<Booking>, trustReceipts: Boolean): List<Booking> {
        if (clientBookings.size <= 1) return clientBookings
        val prioritized = clientBookings.sortedWith(
            compareByDescending<Booking> { it.statusEnum() != BookingStatus.CANCELLED }
                .thenByDescending { it.updatedAt?.toDate()?.time ?: it.createdAt?.toDate()?.time ?: 0L }
                .thenByDescending { bookingRichnessScore(it) }
                .thenByDescending { StudioDigits.normalizeToLatin(it.receiptNumber).trim().toLongOrNull() ?: 0L }
                .thenByDescending { it.sessionDateMillis }
        )

        val kept = ArrayList<Booking>(prioritized.size)
        val seenReceiptKeys = HashSet<String>()
        for (candidate in prioritized) {
            val receiptKey = StudioDigits.normalizeToLatin(candidate.receiptNumber).trim().lowercase(Locale.US)
            if (receiptKey.isNotBlank() && receiptKey in seenReceiptKeys) {
                continue
            }
            val candidateCancelled = candidate.statusEnum() == BookingStatus.CANCELLED
            val isSameRealDayDup = candidate.sessionDateMillis >= 86_400_000L &&
                kept.any { existing ->
                    val existingReceipt = StudioDigits.normalizeToLatin(existing.receiptNumber).trim().lowercase(Locale.US)
                    val distinctReceipts = receiptKey.isNotBlank() && existingReceipt.isNotBlank() && receiptKey != existingReceipt
                    // Two real receipts are two orders. Only a number the app made up for a sheet row that has none can repeat one.
                    val twoRealReceipts = trustReceipts && distinctReceipts &&
                        !receiptKey.startsWith(GENERATED_RECEIPT) && !existingReceipt.startsWith(GENERATED_RECEIPT)
                    val distinctExplicitTimes = candidate.hasExplicitTime && existing.hasExplicitTime &&
                        kotlin.math.abs(candidate.sessionDateMillis - existing.sessionDateMillis) >= 60_000L
                    val distinctPackagesOrTotals =
                        !candidate.packageName.trim().equals(existing.packageName.trim(), ignoreCase = true) ||
                            kotlin.math.abs(candidate.totalAmount - existing.totalAmount) > 0.01
                    if (twoRealReceipts || (distinctReceipts && (distinctExplicitTimes || distinctPackagesOrTotals))) {
                        false
                    } else {
                        existing.sessionDateMillis >= 86_400_000L &&
                            (existing.statusEnum() == BookingStatus.CANCELLED) == candidateCancelled &&
                            BookingAutoLifecycleLogic.isSameLocalDay(existing.sessionDateMillis, candidate.sessionDateMillis)
                    }
                }
            if (isSameRealDayDup) {
                if (receiptKey.isNotBlank()) seenReceiptKeys.add(receiptKey)
                continue
            }
            if (receiptKey.isNotBlank()) seenReceiptKeys.add(receiptKey)
            kept.add(candidate)
        }
        return kept
    }

    fun aggregateClients(bookings: List<Booking>): List<ClientProfileSummary> {
        val grouped = LinkedHashMap<String, MutableList<Booking>>()
        val phoneKeyToGroup = HashMap<String, String>()
        for (b in bookings) {
            val phoneKeys = b.resolvedPhones()
                .map { normalizePhoneKey(it) }
                .filter { it.length >= 8 }
            val matchedGroups = phoneKeys.mapNotNull { phoneKeyToGroup[it] }.distinct()
            val nameKey = StudioArabicSearch.normalize(b.clientName)
            val groupKey = when {
                matchedGroups.isNotEmpty() -> {
                    val primary = matchedGroups.first()
                    // Transitively merge secondary phone groups into the primary group
                    for (other in matchedGroups.drop(1)) {
                        val moved = grouped.remove(other).orEmpty()
                        if (moved.isNotEmpty()) {
                            grouped.getOrPut(primary) { mutableListOf() }.addAll(moved)
                        }
                        val iter = phoneKeyToGroup.entries.iterator()
                        while (iter.hasNext()) {
                            val entry = iter.next()
                            if (entry.value == other) entry.setValue(primary)
                        }
                    }
                    primary
                }
                phoneKeys.isNotEmpty() -> "p:${phoneKeys.first()}"
                nameKey.isNotBlank() -> "n:$nameKey"
                else -> continue
            }
            for (pk in phoneKeys) {
                phoneKeyToGroup[pk] = groupKey
            }
            grouped.getOrPut(groupKey) { mutableListOf() }.add(b)
        }

        return grouped.map { (key, list) ->
            val sorted = deduplicateClientBookings(list, trustReceipts = true).sortedByDescending { it.sessionDateMillis }
            // Counted once per day here, so an order typed twice does not make someone a regular client.
            val visits = deduplicateClientBookings(list, trustReceipts = false)
            val active = sorted.filter { it.statusEnum() != BookingStatus.CANCELLED }
            val latest = sorted.first()
            val allPhones = sorted.flatMap { it.resolvedPhones() }
                .distinctBy { StudioPhoneUtils.comparisonKey(it) }
            val primaryPhone = allPhones.getOrElse(0) { "" }
            val secondaryPhone = allPhones.getOrElse(1) { "" }
            val totalAmt = active.sumOf { it.totalAmount }
            val totalPaid = active.sumOf { it.depositAmount }
            val totalRem = active.sumOf { it.remainingAmount() }
            ClientProfileSummary(
                key = key,
                name = latest.clientName.ifBlank { "عميل" },
                phone = primaryPhone,
                phone2 = secondaryPhone,
                bookingCount = active.size,
                totalBookingsCount = sorted.size,
                totalAmount = totalAmt,
                totalPaid = totalPaid,
                totalRemaining = totalRem,
                isVip = visits.count { it.statusEnum() != BookingStatus.CANCELLED } > 1,
                maybeRepeated = visits.size < sorted.size,
                lastSessionMillis = sorted.maxOfOrNull { it.sessionDateMillis } ?: 0L,
                bookings = sorted
            )
        }.sortedWith(
            compareByDescending<ClientProfileSummary> { it.isVip }
                .thenByDescending { it.lastSessionMillis }
        )
    }

    fun suggestClients(query: String, bookings: List<Booking>, limit: Int = 4): List<ClientProfileSummary> {
        val norm = StudioArabicSearch.normalize(query)
        if (norm.length < 2) return emptyList()
        return aggregateClients(bookings).filter { client ->
            StudioArabicSearch.containsAny(
                norm,
                client.name,
                StudioDigits.normalizeToLatin(client.phone),
                StudioDigits.normalizeToLatin(client.phone2)
            )
        }.take(limit)
    }

    fun findMatchingClient(name: String, phone: String, bookings: List<Booking>): ClientProfileSummary? {
        val phoneKey = normalizePhoneKey(phone)
        val normName = StudioArabicSearch.normalize(name)
        if (phoneKey.length < 8 && normName.length < 3) return null
        val clients = aggregateClients(bookings)
        if (phoneKey.length >= 8) {
            clients.firstOrNull { normalizePhoneKey(it.phone) == phoneKey || normalizePhoneKey(it.phone2) == phoneKey }
                ?.let { return it }
        }
        if (normName.length >= 3) {
            return clients.firstOrNull { StudioArabicSearch.normalize(it.name) == normName }
        }
        return null
    }
}

// =============================================================================
// 3. EXPENSES, REAL NET PROFIT, PHOTOGRAPHER PAYOUTS & DELIVERY QUEUE
// =============================================================================

@Immutable
data class StudioFinancialReport(
    val bookingsCount: Int,
    val revenue: Double,
    val collected: Double,
    val remaining: Double,
    val printCosts: Double,
    val photographerFees: Double,
    val operatingExpenses: Double,
    val realNetProfit: Double,
    val collectionRatePercent: Int,
    val expenseByCategory: Map<ExpenseCategory, Double>
)

@Immutable
data class PhotographerPayoutSummary(
    val photographerName: String,
    val bookingCount: Int,
    val totalFees: Double,
    val paidFees: Double,
    val unpaidFees: Double,
    val unpaidBookingIds: List<String>,
    val paidBookingIds: List<String> = emptyList(),
    /** Members' own copies of orders; their fee is marked paid there, not on the order. */
    val unpaidAssignmentIds: List<String> = emptyList(),
    val paidAssignmentIds: List<String> = emptyList(),
    /** Cash taken from clients and not handed over yet, and the orders it belongs to. */
    val cashHeld: Double = 0.0,
    val cashBookingIds: List<String> = emptyList()
)

@Immutable
data class DeliveryQueueItem(
    val booking: Booking,
    val stage: DeliveryStage,
    val deliveryDateMillis: Long?,
    val isOverdue: Boolean,
    val isDueWithin3Days: Boolean
)

object ExpenseAndTeamAnalytics {

    fun filterBookingsByPeriod(
        bookings: List<Booking>,
        year: Int?,
        monthZeroBased: Int?
    ): List<Booking> {
        if (year == null) return bookings
        val cal = Calendar.getInstance()
        return bookings.filter { b ->
            if (b.sessionDateMillis <= 0L) return@filter false
            cal.timeInMillis = b.sessionDateMillis
            val sameYear = cal.get(Calendar.YEAR) == year
            val sameMonth = monthZeroBased == null || cal.get(Calendar.MONTH) == monthZeroBased
            sameYear && sameMonth
        }
    }

    fun filterExpensesByPeriod(
        expenses: List<StudioExpense>,
        year: Int?,
        monthZeroBased: Int?
    ): List<StudioExpense> {
        if (year == null) return expenses
        val cal = Calendar.getInstance()
        return expenses.filter { e ->
            if (e.dateMillis <= 0L) return@filter false
            cal.timeInMillis = e.dateMillis
            val sameYear = cal.get(Calendar.YEAR) == year
            val sameMonth = monthZeroBased == null || cal.get(Calendar.MONTH) == monthZeroBased
            sameYear && sameMonth
        }
    }

    fun computeFinancialReport(
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        year: Int? = null,
        monthZeroBased: Int? = null
    ): StudioFinancialReport {
        val periodBookings = filterBookingsByPeriod(bookings, year, monthZeroBased)
            .filter { it.statusEnum() != BookingStatus.CANCELLED }
        val periodExpenses = filterExpensesByPeriod(expenses, year, monthZeroBased)

        val revenue = periodBookings.sumOf { it.totalAmount }
        val collected = periodBookings.sumOf { it.depositAmount }
        val remaining = periodBookings.sumOf { it.remainingAmount() }
        val printCosts = periodBookings.sumOf { it.printCost.coerceAtLeast(0.0) }
        val photographerFees = periodBookings.sumOf { it.crewCost() }
        val operatingExpenses = periodExpenses.sumOf { it.amount.coerceAtLeast(0.0) }
        val realNetProfit = revenue - printCosts - photographerFees - operatingExpenses
        val collectionRate = if (revenue > 0.0) ((collected / revenue) * 100.0).roundToInt().coerceIn(0, 100) else 0

        val byCat = LinkedHashMap<ExpenseCategory, Double>()
        for (e in periodExpenses) {
            val cat = e.categoryEnum()
            byCat[cat] = (byCat[cat] ?: 0.0) + e.amount.coerceAtLeast(0.0)
        }

        return StudioFinancialReport(
            bookingsCount = periodBookings.size,
            revenue = revenue,
            collected = collected,
            remaining = remaining,
            printCosts = printCosts,
            photographerFees = photographerFees,
            operatingExpenses = operatingExpenses,
            realNetProfit = realNetProfit,
            collectionRatePercent = collectionRate,
            expenseByCategory = byCat
        )
    }

    /**
     * What each photographer earned, got and still has of the studio's cash. Orders sent to members'
     * accounts are counted per member; the rest by the photographer name typed on the order.
     */
    fun aggregatePhotographerPayouts(
        bookings: List<Booking>,
        assignmentsByBooking: Map<String, List<CrewAssignment>> = emptyMap()
    ): List<PhotographerPayoutSummary> {
        class Account(var name: String) {
            val orders = HashSet<String>()
            var paid = 0.0
            var unpaid = 0.0
            var cash = 0.0
            val unpaidOrders = mutableListOf<String>()
            val paidOrders = mutableListOf<String>()
            val unpaidCopies = mutableListOf<String>()
            val paidCopies = mutableListOf<String>()
            val cashOrders = mutableListOf<String>()

            fun addFee(fee: Double, isPaid: Boolean, orderId: String?, copyId: String?) {
                if (isPaid) paid += fee else unpaid += fee
                orderId?.takeIf { it.isNotBlank() }?.let { (if (isPaid) paidOrders else unpaidOrders).add(it) }
                copyId?.takeIf { it.isNotBlank() }?.let { (if (isPaid) paidCopies else unpaidCopies).add(it) }
            }
        }

        val accounts = LinkedHashMap<String, Account>()
        fun hasFullSpelling(name: String) = name.any { it == 'أ' || it == 'إ' || it == 'ة' }
        fun account(rawName: String): Account? {
            val name = rawName.trim().replace(Regex("\\s+"), " ")
            val key = StudioArabicSearch.normalize(name)
            if (key.isBlank()) return null
            return accounts.getOrPut(key) { Account(name) }.also {
                if (hasFullSpelling(name) && !hasFullSpelling(it.name)) it.name = name
            }
        }

        bookings.forEachIndexed { index, b ->
            if (b.statusEnum() == BookingStatus.CANCELLED) return@forEachIndexed
            val orderKey = b.id.ifBlank { "#$index" }
            val copies = assignmentsByBooking[b.id].orEmpty()
            for (copy in copies) {
                val cash = copy.cashToHandOver()
                if (copy.fee <= 0.0 && cash <= 0.0) continue
                val account = account(copy.memberName.ifBlank { copy.memberEmail.substringBefore('@') }) ?: continue
                account.orders.add(orderKey)
                if (copy.fee > 0.0) {
                    // One photographer and one fee: it may have been marked paid on the order itself.
                    val feeIsOnOrder = b.crewFees.values.none { it > 0.0 }
                    account.addFee(copy.fee, copy.feePaid || (feeIsOnOrder && b.photographerPaid), b.id.takeIf { feeIsOnOrder }, copy.id)
                }
                if (cash > 0.0) {
                    account.cash += cash
                    account.cashOrders.add(b.id)
                }
            }
            if (copies.none { it.fee > 0.0 } && b.photographerFee > 0.0) {
                val account = account(b.photographerName) ?: return@forEachIndexed
                account.orders.add(orderKey)
                account.addFee(b.photographerFee, b.photographerPaid, b.id, null)
            }
        }
        return accounts.values.map {
            PhotographerPayoutSummary(
                photographerName = it.name,
                bookingCount = it.orders.size,
                totalFees = it.paid + it.unpaid,
                paidFees = it.paid,
                unpaidFees = it.unpaid,
                unpaidBookingIds = it.unpaidOrders,
                paidBookingIds = it.paidOrders,
                unpaidAssignmentIds = it.unpaidCopies,
                paidAssignmentIds = it.paidCopies,
                cashHeld = it.cash,
                cashBookingIds = it.cashOrders
            )
        }.sortedWith(
            compareByDescending<PhotographerPayoutSummary> { it.unpaidFees }
                .thenByDescending { it.totalFees }
        )
    }

    /** What was really paid to the team for one order. */
    fun paidCrewCost(booking: Booking, copies: List<CrewAssignment>): Double {
        val withFee = copies.filter { it.fee > 0.0 }
        if (withFee.isEmpty()) return if (booking.photographerPaid) booking.photographerFee.coerceAtLeast(0.0) else 0.0
        val paidOnOrder = booking.photographerPaid && booking.crewFees.values.none { it > 0.0 }
        return withFee.filter { it.feePaid || paidOnOrder }.sumOf { it.fee }
    }

    fun suggestPhotographers(bookings: List<Booking>, query: String = "", limit: Int = 6): List<String> {
        val normQuery = StudioArabicSearch.normalize(query)
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        for (b in bookings) {
            val clean = b.photographerName.trim().replace(Regex("\\s+"), " ")
            val key = StudioArabicSearch.normalize(clean)
            if (key.isEmpty()) continue
            if (normQuery.isNotEmpty() && !key.contains(normQuery)) continue
            val prev = counts[key]
            counts[key] = (prev?.first ?: clean) to ((prev?.second ?: 0) + 1)
        }
        return counts.values.sortedByDescending { it.second }.map { it.first }.take(limit)
    }

    fun suggestLocations(bookings: List<Booking>, query: String = "", limit: Int = 6): List<String> {
        val normQuery = StudioArabicSearch.normalize(query)
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        for (b in bookings) {
            val clean = b.location.trim().replace(Regex("\\s+"), " ")
            val key = StudioArabicSearch.normalize(clean)
            if (key.isEmpty()) continue
            if (normQuery.isNotEmpty() && !key.contains(normQuery)) continue
            val prev = counts[key]
            counts[key] = (prev?.first ?: clean) to ((prev?.second ?: 0) + 1)
        }
        return counts.values.sortedByDescending { it.second }.map { it.first }.take(limit)
    }

    fun parseDeliveryDateMillis(raw: String): Long? {
        val clean = StudioDigits.normalizeToLatin(raw).trim()
        if (clean.isBlank()) return null
        val patterns = when {
            Regex("^\\d{4}-\\d{1,2}-\\d{1,2}$").matches(clean) -> listOf("yyyy-M-d")
            Regex("^\\d{4}/\\d{1,2}/\\d{1,2}$").matches(clean) -> listOf("yyyy/M/d")
            Regex("^\\d{1,2}/\\d{1,2}/\\d{4}$").matches(clean) -> listOf("d/M/yyyy")
            Regex("^\\d{1,2}-\\d{1,2}-\\d{4}$").matches(clean) -> listOf("d-M-yyyy")
            Regex("^\\d{1,2}/\\d{1,2}/\\d{2}$").matches(clean) -> listOf("d/M/yy")
            Regex("^\\d{1,2}-\\d{1,2}-\\d{2}$").matches(clean) -> listOf("d-M-yy")
            else -> listOf("yyyy-MM-dd", "d/M/yyyy", "d-M-yyyy")
        }
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                val date = fmt.parse(clean)
                if (date != null) {
                    val cal = Calendar.getInstance().apply {
                        time = date
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (cal.get(Calendar.YEAR) in 2000..2150) {
                        return cal.timeInMillis
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun findPendingDeliveries(
        bookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DeliveryQueueItem> {
        val threeDaysMs = 3L * 24L * 60L * 60L * 1000L
        return bookings.mapNotNull { booking ->
            val status = booking.statusEnum()
            if (status == BookingStatus.CANCELLED) return@mapNotNull null
            val stage = booking.deliveryStageEnum()
            if (stage == DeliveryStage.DELIVERED) return@mapNotNull null

            val sessionAlreadyStartedOrDone =
                status == BookingStatus.COMPLETED ||
                    status == BookingStatus.IN_PROGRESS ||
                    stage != DeliveryStage.NOT_STARTED ||
                    (booking.sessionDateMillis in 1L..nowMillis)

            if (!sessionAlreadyStartedOrDone) return@mapNotNull null

            val fourteenDaysMs = 14L * 24L * 60L * 60L * 1000L
            val dueMillis = parseDeliveryDateMillis(booking.deliveryDate)
            val isOverdue = if (dueMillis != null) {
                dueMillis < nowMillis
            } else {
                booking.sessionDateMillis > 0L && (nowMillis - booking.sessionDateMillis) > fourteenDaysMs
            }
            val isDueSoon = dueMillis != null && dueMillis in nowMillis..(nowMillis + threeDaysMs)

            DeliveryQueueItem(
                booking = booking,
                stage = stage,
                deliveryDateMillis = dueMillis,
                isOverdue = isOverdue,
                isDueWithin3Days = isDueSoon
            )
        }.sortedWith(
            compareBy<DeliveryQueueItem> { if (it.isOverdue) 0 else if (it.isDueWithin3Days) 1 else 2 }
                .thenBy { it.deliveryDateMillis ?: Long.MAX_VALUE }
                .thenBy { it.booking.sessionDateMillis }
        )
    }
}

// =============================================================================
// 4. QUICK WHATSAPP TEMPLATES
// =============================================================================

@Immutable
data class WhatsAppTemplateItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val message: String
)

object WhatsAppTemplates {
    /** "اليوم" / "غداً" / "بعد غد", or empty when the shoot is further away, past, or has no date. */
    fun relativeDayWord(sessionMillis: Long, nowMillis: Long): String {
        if (sessionMillis <= 0L) return ""
        return when (PhotographerOrders.daysUntil(sessionMillis, nowMillis)) {
            0 -> "اليوم"
            1 -> "غداً"
            2 -> "بعد غد"
            else -> ""
        }
    }

    /** What a photographer usually needs to tell the client before the shoot. */
    fun buildForPhotographer(order: CrewAssignment, photographer: String, studioName: String): List<String> {
        val studio = studioName.ifBlank { "استوديو فاروق" }
        val hello = "أهلاً أ/ ${order.clientName}، أنا $photographer المصور من $studio 📸"
        val place = if (order.location.isNotBlank()) " في ${order.location}" else ""
        val confirm = if (order.sessionDateMillis > 0L) {
            val time = if (order.hasExplicitTime) " الساعة ${ReceiptGenerator.formatSessionTime(order.sessionDateMillis)}" else ""
            "$hello\nحابب أأكد مع حضرتك ميعاد التصوير: ${ReceiptGenerator.formatSessionDate(order.sessionDateMillis)}$time$place. لو في أي تغيير بلغني."
        } else {
            "$hello\nحابب أحدد مع حضرتك ميعاد ومكان التصوير."
        }
        return listOf(
            confirm,
            "$hello\nممكن حضرتك تبعتلي اللوكيشن على الخريطة؟",
            "$hello\nأنا في الطريق لحضرتك دلوقتي 🚗",
            "$hello\nأنا وصلت المكان ومستني حضرتك."
        )
    }

    fun buildForBooking(
        booking: Booking,
        profile: StudioProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WhatsAppTemplateItem> {
        val studio = profile.studioName.ifBlank { "استوديو فاروق" }
        val currency = profile.currency.ifBlank { "ج.م" }
        val dateStr = ReceiptGenerator.formatSessionDate(booking.sessionDateMillis)
        val timeStr = if (booking.hasExplicitTime) ReceiptGenerator.formatSessionTime(booking.sessionDateMillis) else ""
        val dateTimeStr = if (timeStr.isNotBlank()) "$dateStr الساعة $timeStr" else dateStr
        val remainingStr = ReceiptGenerator.formatMoney(booking.remainingAmount(), currency)
        val totalStr = ReceiptGenerator.formatMoney(booking.totalAmount, currency)
        val depositStr = ReceiptGenerator.formatMoney(booking.depositAmount, currency)
        val galleryLine = if (booking.galleryLink.isNotBlank()) {
            "\nرابط تحميل الصور:\n${booking.galleryLink.trim()}"
        } else {
            "\nسأرسل لك رابط الصور حالاً 📸"
        }

        val items = mutableListOf(
            WhatsAppTemplateItem(
                id = "confirm_receipt",
                title = AppLocalization.tr("تأكيد الحجز وتفاصيل الإيصال", "Booking Confirmation & Receipt Details"),
                subtitle = AppLocalization.tr("إرسال ملخص الحجز والباقة والمبالغ للعميل", "Send booking, package, and payment summary to client"),
                message = buildString {
                    appendLine("أهلاً أ/ ${booking.clientName} ✨")
                    appendLine("يسعدنا تأكيد حجزك مع $studio 📸")
                    appendLine("• رقم الإيصال: #${booking.receiptNumber}")
                    appendLine("• الباقة: ${booking.packageName}")
                    appendLine("• الموعد: $dateTimeStr")
                    if (booking.location.isNotBlank()) appendLine("• المكان: ${booking.location}")
                    appendLine("• الإجمالي: $totalStr | المدفوع: $depositStr | المتبقي: $remainingStr")
                    append("في انتظارك بكل حماس 🤍")
                }
            ),
            WhatsAppTemplateItem(
                id = "reminder_24h",
                title = AppLocalization.tr("تذكير بالموعد وطلب اللوكيشن", "Session Reminder + Location"),
                subtitle = AppLocalization.tr("تأكيد الموعد وطلب إرسال الموقع", "Confirm the session and request GPS location"),
                message = buildString {
                    appendLine("أهلاً أ/ ${booking.clientName} 👋")
                    val day = relativeDayWord(booking.sessionDateMillis, nowMillis)
                    appendLine(
                        when {
                            day.isNotBlank() -> "معك $studio — نذكرك بأن موعد السيشن الخاص بك $day بإذن الله ($dateTimeStr) 📸"
                            booking.sessionDateMillis > 0L -> "معك $studio — نذكرك بموعد السيشن الخاص بك بإذن الله: $dateTimeStr 📸"
                            else -> "معك $studio — نود تحديد موعد السيشن الخاص بك 📸"
                        }
                    )
                    if (booking.location.isNotBlank()) {
                        appendLine("المكان المسجل لدينا: ${booking.location}")
                    }
                    append("برجاء إرسال اللوكيشن الدقيق (GPS) وتأكيد الموعد لضمان أفضل تنظيم ✨")
                }
            ),
            WhatsAppTemplateItem(
                id = "remaining_balance",
                title = AppLocalization.tr("تذكير بسداد المتبقي", "Remaining Balance Reminder"),
                subtitle = if (booking.remainingAmount() > 0.0) {
                    AppLocalization.tr("المتبقي حالياً: $remainingStr", "Current balance: $remainingStr")
                } else {
                    AppLocalization.tr("الرصيد مسدد بالكامل", "Paid in full")
                },
                message = buildString {
                    appendLine("أهلاً أ/ ${booking.clientName} 🌷")
                    appendLine("معك $studio بخصوص حجز رقم #${booking.receiptNumber} (${booking.packageName}).")
                    if (booking.remainingAmount() > 0.0) {
                        appendLine("نود التذكير بأن المبلغ المتبقي هو $remainingStr.")
                    } else {
                        append("نشكرك على سداد كامل قيمة الحجز.")
                    }
                    if (booking.remainingAmount() > 0.0) {
                        append("في حالة التحويل عبر انستاباي أو فودافون كاش برجاء إرسال صورة الإيصال، وشكراً لتعاونك ✨")
                    }
                }
            ),
            WhatsAppTemplateItem(
                id = "gallery_ready",
                title = AppLocalization.tr("صورك جاهزة للتحميل + الرابط", "Gallery Ready + Download Link"),
                subtitle = if (booking.galleryLink.isNotBlank()) {
                    AppLocalization.tr("يتضمن رابط الجاليري المحفوظ", "Includes saved gallery link")
                } else {
                    AppLocalization.tr("أضف الرابط أو أرسله لاحقاً", "Add or send the link later")
                },
                message = buildString {
                    appendLine("أهلاً أ/ ${booking.clientName} 🎉📸")
                    appendLine("بشرى سارة من $studio! صورك أصبحت جاهزة الآن بعد الفرز والمونتاج بأعلى جودة.")
                    appendLine(galleryLine.trim())
                    append("\nنتمنى أن تنال الصور إعجابك وتبقى ذكرى جميلة دائماً 🤍")
                }
            ),
            WhatsAppTemplateItem(
                id = "post_delivery_thanks",
                title = AppLocalization.tr("شكر وطلب تقييم بعد التسليم", "Post-Delivery Thank You & Review"),
                subtitle = AppLocalization.tr("متابعة لطيفة لتعزيز ثقة العملاء", "Warm follow-up to request a client review"),
                message = buildString {
                    appendLine("أهلاً أ/ ${booking.clientName} 🌟")
                    appendLine("تشرّفنا جداً بتصويرك في $studio ونتمنى تكون الصور نالت إعجابك الكامل 📸✨")
                    append("رأيك يهمنا جداً، لو عندك أي ملاحظة أو حابب تشاركنا تقييمك لتجربتك معنا يسعدنا جداً نسمع منك 🤍")
                }
            )
        )
        if (booking.depositAmount <= 0.0 && booking.totalAmount > 0.0) {
            items.add(
                1,
                WhatsAppTemplateItem(
                    id = "deposit_reminder",
                    title = AppLocalization.tr("طلب عربون لتثبيت الموعد", "Deposit Request to Confirm Date"),
                    subtitle = AppLocalization.tr("لم يتم تحصيل عربون بعد — تثبيت الموعد نهائياً", "No deposit collected yet — secure booking date"),
                    message = buildString {
                        appendLine("أهلاً أ/ ${booking.clientName} ✨")
                        appendLine("معك $studio بخصوص حجز #${booking.receiptNumber} بتاريخ $dateTimeStr 📸")
                        appendLine("لتأكيد وتثبيت الموعد نهائياً في جدول التصوير، برجاء تحويل العربون وإرسال صورة الإيصال.")
                        append("قيمة الباقة الإجمالية: $totalStr — يسعدنا خدمتك دائماً 🤍")
                    }
                )
            )
        }
        return items
    }

    fun recommendTemplateId(booking: Booking, nowMillis: Long = System.currentTimeMillis()): String {
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val twoDaysAfterToday = BookingAutoLifecycleLogic.addLocalDays(todayStart, 2)
        val stage = booking.deliveryStageEnum()
        return when {
            stage == DeliveryStage.DELIVERED -> "post_delivery_thanks"
            stage == DeliveryStage.READY || booking.galleryLink.isNotBlank() -> "gallery_ready"
            booking.remainingAmount() > 0.0 && booking.sessionDateMillis in 1L until todayStart -> "remaining_balance"
            booking.depositAmount <= 0.0 && booking.totalAmount > 0.0 && booking.statusEnum() == BookingStatus.PENDING -> "deposit_reminder"
            booking.sessionDateMillis in todayStart..twoDaysAfterToday -> "reminder_24h"
            else -> "confirm_receipt"
        }
    }

    fun buildSmartOrderedForBooking(
        booking: Booking,
        profile: StudioProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WhatsAppTemplateItem> {
        val all = buildForBooking(booking, profile, nowMillis)
        val recId = recommendTemplateId(booking, nowMillis)
        val rec = all.firstOrNull { it.id == recId } ?: return all
        return listOf(rec) + all.filter { it.id != recId }
    }

    fun pickSmartWhatsAppMessage(
        booking: Booking,
        profile: StudioProfile,
        nowMillis: Long = System.currentTimeMillis()
    ): WhatsAppTemplateItem {
        return buildSmartOrderedForBooking(booking, profile, nowMillis).first()
    }
}

/** Orders whose photos the client is still waiting for. Same rule as the iPhone app. */
class PendingDeliveries(nowMillis: Long) {
    // Worked out once: a calendar per order froze the screen for seconds in a studio with thousands of orders.
    private val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
    private val oldestUntracked = BookingAutoLifecycleLogic.addLocalDays(todayStart, -RECENT_DAYS)

    fun isPending(booking: Booking): Boolean {
        val status = booking.statusEnum()
        if (status == BookingStatus.CANCELLED || booking.sessionDateMillis <= 0L) return false
        if (booking.sessionDateMillis >= todayStart && status != BookingStatus.COMPLETED) return false
        return when (booking.deliveryStageEnum()) {
            DeliveryStage.DELIVERED -> false
            // Old orders from before anyone tracked delivery would otherwise fill the list.
            DeliveryStage.NOT_STARTED -> booking.sessionDateMillis >= oldestUntracked
            else -> true
        }
    }

    companion object {
        private const val RECENT_DAYS = 60

        fun isPending(booking: Booking, nowMillis: Long): Boolean = PendingDeliveries(nowMillis).isPending(booking)
    }
}

/** One day's shoots as text for the team's group. Never carries prices. Same text as the iPhone app. */
object DayScheduleText {
    fun build(bookings: List<Booking>, dayMillis: Long, memberName: (String) -> String): String {
        val list = forDay(bookings, dayMillis)
        if (list.isEmpty()) return ""
        val blocks = list.mapIndexed { index, b ->
            val time = if (b.hasExplicitTime) ReceiptGenerator.formatSessionTime(b.sessionDateMillis) else "الوقت لسه ما اتحددش"
            val team = if (b.assignedEmails.isNotEmpty()) b.assignedEmails.joinToString("، ") { memberName(it) } else b.photographerName.trim()
            listOf(
                "${index + 1}) $time: ${b.clientName}",
                listOf(b.occasionType, b.packageName).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" - "),
                b.location.trim().takeIf { it.isNotEmpty() }?.let { "المكان: $it" },
                if (b.hasResolvedVenueCoordinates()) "الخريطة: https://maps.google.com/?q=${b.venueLat},${b.venueLng}" else null,
                b.resolvedPhones().joinToString(" / ").takeIf { it.isNotEmpty() }?.let { "الموبايل: $it" },
                team.takeIf { it.isNotEmpty() }?.let { "الفريق: $it" },
                b.crewNote.trim().takeIf { it.isNotEmpty() }?.let { "المطلوب: $it" }
            ).filterNot { it.isNullOrEmpty() }.joinToString("\n")
        }
        return (listOf("📸 جدول التصوير: ${ReceiptGenerator.formatSessionDate(dayMillis)}") + blocks).joinToString("\n\n")
    }

    /** That day's live shoots: the ones with an hour first, in order. */
    fun forDay(bookings: List<Booking>, dayMillis: Long): List<Booking> {
        val start = BookingAutoLifecycleLogic.startOfTodayMillis(dayMillis)
        val end = BookingAutoLifecycleLogic.addLocalDays(start, 1)
        return bookings
            .filter { it.sessionDateMillis > 0L && it.sessionDateMillis in start until end && it.statusEnum() != BookingStatus.CANCELLED }
            .sortedWith(compareByDescending<Booking> { it.hasExplicitTime }.thenBy { it.sessionDateMillis })
    }
}

/** The message that sends someone the app: the right link for each phone. */
object AppInviteText {
    const val ANDROID_URL = "https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk"
    const val IPHONE_URL = "https://mohmeeda65.github.io/repository/"

    fun build(memberEmail: String = ""): String {
        val email = memberEmail.trim()
        return AppLocalization.tr(
            listOf(
                "تطبيق استوديو فاروق 📸",
                "لو موبايلك أندرويد حمّله من هنا:\n$ANDROID_URL",
                "لو موبايلك آيفون افتح اللينك ده في Safari، ودوس «مشاركة» وبعدها «إضافة إلى الشاشة الرئيسية»:\n$IPHONE_URL",
                if (email.isNotEmpty()) "وادخل بحساب Gmail ده:\n$email" else "وادخل بحساب Gmail اللي اتضاف في الاستوديو."
            ).joinToString("\n\n"),
            listOf(
                "Farouk Studio app 📸",
                "Android: $ANDROID_URL",
                "iPhone: open this link in Safari, tap Share, then \"Add to Home Screen\": $IPHONE_URL",
                if (email.isNotEmpty()) "Sign in with this Gmail: $email" else "Sign in with the Gmail the studio added."
            ).joinToString("\n\n")
        )
    }
}

// =============================================================================
// 5. EXCEL-COMPATIBLE CSV EXPORTER (UTF-8 BOM + FileProvider Share)
// =============================================================================

object StudioCsvExporter {
    /** Line breaks and control characters: some programs start a new cell at them, past the check for formulas. */
    private val UNSEEN_CHARACTERS = Regex("[\\p{Cntrl}\\u2028\\u2029]+")

    const val UTF8_BOM = "\uFEFF"

    private fun csvCell(raw: String): String {
        val clean = raw.replace(UNSEEN_CHARACTERS, " ")
        val trimmedStart = clean.trimStart()
        val guarded = if (
            trimmedStart.startsWith("=") ||
            trimmedStart.startsWith("+") ||
            trimmedStart.startsWith("-") ||
            trimmedStart.startsWith("@")
        ) {
            "'$clean"
        } else {
            clean
        }
        return if (guarded.contains(',') || guarded.contains('"') || guarded.contains(';')) {
            "\"${guarded.replace("\"", "\"\"")}\""
        } else {
            guarded
        }
    }

    /** Excel turns 01012345678 into 1012345678 unless the cell says it is text. */
    private fun csvPhone(raw: String): String {
        val phone = StudioDigits.normalizeToLatin(raw).trim()
        return if (phone.startsWith("0") && phone.all { it.isDigit() }) "\"=\"\"$phone\"\"\"" else csvCell(raw)
    }

    private fun csvNumber(value: Double): String = GoogleSheetsSyncClient.formatNumericString(value)

    fun buildCsvContent(
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        currency: String,
        periodLabel: String,
        studioName: String = "استوديو فاروق"
    ): String {
        val effectiveStudioName = studioName.trim().ifBlank { "استوديو فاروق" }
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val sb = StringBuilder()
        sb.append(UTF8_BOM)
        sb.appendLine("${csvCell("تقرير $effectiveStudioName المالي")},${csvCell(periodLabel)}")
        sb.appendLine()

        // Section 1: Bookings
        sb.appendLine(
            listOf(
                "رقم الإيصال", "اسم العميل", "الهاتف", "المناسبة", "الباقة",
                "تاريخ السيشن", "الحالة", "مرحلة التسليم", "الإجمالي ($currency)",
                "المدفوع ($currency)", "المتبقي ($currency)", "المصور",
                "أجر المصور", "تم دفع المصور", "تكلفة الطباعة", "صافي ربح الحجز",
                "الهاتف 2", "المكان", "الإضافات", "ملاحظات"
            ).joinToString(",") { csvCell(it) }
        )

        val activeBookings = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED }
        for (b in bookings.sortedByDescending { it.sessionDateMillis }) {
            val dateStr = if (b.sessionDateMillis > 0L) dateFmt.format(Date(b.sessionDateMillis)) else ""
            val row = listOf(
                csvCell(b.receiptNumber),
                csvCell(b.clientName),
                csvPhone(b.clientPhone),
                csvCell(b.occasionType),
                csvCell(b.packageName),
                csvCell(dateStr),
                csvCell(b.statusEnum().arabicLabel),
                csvCell(b.deliveryStageEnum().arabicLabel),
                csvNumber(b.totalAmount),
                csvNumber(b.depositAmount),
                csvNumber(b.remainingAmount()),
                csvCell(b.photographerName),
                csvNumber(b.crewCost()),
                csvCell(if (b.photographerPaid) "نعم" else "لا"),
                csvNumber(b.printCost),
                csvNumber(b.financials().netProfit),
                csvPhone(b.clientPhone2),
                csvCell(b.location),
                csvCell(b.extrasList().joinToString(" + ") { "${it.label} ${csvNumber(it.price)}" }),
                csvCell(b.notes)
            )
            sb.appendLine(row.joinToString(","))
        }

        sb.appendLine()
        // Section 2: Operating Expenses
        sb.appendLine(
            listOf("المصروف", "التصنيف", "التاريخ", "المبلغ ($currency)", "ملاحظات")
                .joinToString(",") { csvCell(it) }
        )
        for (e in expenses.sortedByDescending { it.dateMillis }) {
            val dateStr = if (e.dateMillis > 0L) dateFmt.format(Date(e.dateMillis)) else ""
            sb.appendLine(
                listOf(
                    csvCell(e.title),
                    csvCell(e.categoryEnum().arabicLabel),
                    csvCell(dateStr),
                    csvNumber(e.amount),
                    csvCell(AdRecords.noteText(e, AppLanguage.ARABIC))
                ).joinToString(",")
            )
        }

        // Section 3: Summary
        val totalRev = activeBookings.sumOf { it.totalAmount }
        val totalCol = activeBookings.sumOf { it.depositAmount }
        val totalRem = activeBookings.sumOf { it.remainingAmount() }
        val totalPrint = activeBookings.sumOf { it.printCost }
        val totalPhoto = activeBookings.sumOf { it.crewCost() }
        val totalExp = expenses.sumOf { it.amount }
        val realNet = totalRev - totalPrint - totalPhoto - totalExp

        sb.appendLine()
        sb.appendLine("${csvCell("الملخص المالي")},${csvCell("القيمة ($currency)")}")
        sb.appendLine("${csvCell("إجمالي الإيرادات (الحجوزات النشطة)")},${csvNumber(totalRev)}")
        sb.appendLine("${csvCell("إجمالي المحصّل")},${csvNumber(totalCol)}")
        sb.appendLine("${csvCell("المتبقي للتحصيل")},${csvNumber(totalRem)}")
        sb.appendLine("${csvCell("تكاليف الطباعة")},${csvNumber(totalPrint)}")
        sb.appendLine("${csvCell("أجور المصورين")},${csvNumber(totalPhoto)}")
        sb.appendLine("${csvCell("المصروفات التشغيلية")},${csvNumber(totalExp)}")
        sb.appendLine("${csvCell("صافي الربح الحقيقي")},${csvNumber(realNet)}")

        return sb.toString()
    }

    suspend fun exportAndShareCsvAsync(
        context: Context,
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        currency: String,
        periodLabel: String,
        studioName: String = "استوديو فاروق"
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val effectiveStudioName = studioName.trim().ifBlank { "استوديو فاروق" }
            val csvText = buildCsvContent(bookings, expenses, currency, periodLabel, effectiveStudioName)
            val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
            val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
            reportsDir.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.forEachIndexed { idx, oldFile ->
                    if (idx >= 15 || oldFile.lastModified() < cutoff) {
                        oldFile.delete()
                    }
                }
            val safeSuffix = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val file = File(reportsDir, "farouk_studio_report_$safeSuffix.csv")
            file.writeBytes(csvText.toByteArray(StandardCharsets.UTF_8))
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

            withContext(Dispatchers.Main) {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(
                        Intent.EXTRA_SUBJECT,
                        AppLocalization.tr("تقرير $effectiveStudioName — $periodLabel", "$effectiveStudioName Report — $periodLabel")
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(
                    shareIntent,
                    AppLocalization.tr("مشاركة أو فتح التقرير (CSV / Excel)", "Share or Open Report (CSV / Excel)")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}

// =============================================================================
// 6. SMART AUTO-COMPLETE LIFECYCLE LOGIC FOR PAST BOOKINGS
// =============================================================================

object BookingAutoLifecycleLogic {

    private val localCalTl: ThreadLocal<Calendar> = ThreadLocal.withInitial { Calendar.getInstance() }

    private fun threadCalendar(millis: Long): Calendar {
        val cal = localCalTl.get()!!
        val defaultTz = TimeZone.getDefault()
        if (cal.timeZone.id != defaultTz.id) {
            cal.timeZone = defaultTz
        }
        cal.timeInMillis = millis
        return cal
    }

    /**
     * Returns local midnight (00:00:00.000) of the day containing [nowMillis].
     */
    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return threadCalendar(nowMillis).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Adds [days] local calendar days to [baseMillis] safely across DST transitions.
     */
    fun addLocalDays(baseMillis: Long, days: Int): Long {
        return threadCalendar(baseMillis).apply {
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis
    }

    /**
     * Finds active bookings (PENDING, CONFIRMED, IN_PROGRESS) whose session day has
     * fully ended (strictly before local midnight of [nowMillis]), excluding any IDs
     * in [excludedBookingIds] and ignoring COMPLETED, CANCELLED, or undated bookings.
     */
    fun findPastActiveBookingsToComplete(
        bookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis(),
        excludedBookingIds: Set<String> = emptySet()
    ): List<Booking> {
        val todayStart = startOfTodayMillis(nowMillis)
        return bookings.filter { booking ->
            booking.id.isNotBlank() &&
                booking.id !in excludedBookingIds &&
                booking.sessionDateMillis > 0L &&
                booking.sessionDateMillis < todayStart &&
                booking.statusEnum().isEditable
        }
    }

    fun isSameLocalDay(firstMillis: Long, secondMillis: Long): Boolean {
        if (firstMillis <= 0L || secondMillis <= 0L) return false
        val cal = threadCalendar(firstMillis)
        val y1 = cal.get(Calendar.YEAR)
        val d1 = cal.get(Calendar.DAY_OF_YEAR)
        cal.timeInMillis = secondMillis
        return cal.get(Calendar.YEAR) == y1 && cal.get(Calendar.DAY_OF_YEAR) == d1
    }

    fun formatArabicDaysCount(days: Int): String = if (AppLocalization.isEnglish()) {
        when {
            days <= 0 -> "Today"
            days == 1 -> "1 day"
            else -> "$days days"
        }
    } else {
        when {
            days <= 0 -> "اليوم"
            days == 1 -> "يوم واحد"
            days == 2 -> "يومان"
            days in 3..10 -> "$days أيام"
            else -> "$days يوم"
        }
    }

    fun formatSmartCountdownArabic(
        sessionMillis: Long,
        hasExplicitTime: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (sessionMillis <= 0L) return AppLocalization.tr("غير محدد", "Not set")
        val todayStart = startOfTodayMillis(nowMillis)
        val sessionDayStart = startOfTodayMillis(sessionMillis)
        val dayDiff = kotlin.math.round((sessionDayStart - todayStart) / 86_400_000.0).toInt()
        return if (AppLocalization.isEnglish()) {
            when {
                dayDiff < 0 -> "Ended"
                dayDiff == 0 -> {
                    if (!hasExplicitTime) {
                        "Today (All day)"
                    } else {
                        val diffMins = ((sessionMillis - nowMillis) / 60_000L).toInt()
                        when {
                            diffMins <= 0 -> "Today (Now)"
                            diffMins < 60 -> "In $diffMins min"
                            else -> "Today • ${ReceiptGenerator.formatSessionTime(sessionMillis)}"
                        }
                    }
                }
                dayDiff == 1 -> if (hasExplicitTime) "Tomorrow • ${ReceiptGenerator.formatSessionTime(sessionMillis)}" else "Tomorrow"
                else -> "In ${formatArabicDaysCount(dayDiff)}"
            }
        } else {
            when {
                dayDiff < 0 -> "انتهى الموعد"
                dayDiff == 0 -> {
                    if (!hasExplicitTime) {
                        "اليوم (بدون وقت)"
                    } else {
                        val diffMins = ((sessionMillis - nowMillis) / 60_000L).toInt()
                        when {
                            diffMins <= 0 -> "اليوم (في موعده)"
                            diffMins < 60 -> "بعد $diffMins دقيقة"
                            else -> "اليوم • ${ReceiptGenerator.formatSessionTime(sessionMillis)}"
                        }
                    }
                }
                dayDiff == 1 -> if (hasExplicitTime) "غداً • ${ReceiptGenerator.formatSessionTime(sessionMillis)}" else "غداً"
                else -> "بعد ${formatArabicDaysCount(dayDiff)}"
            }
        }
    }
}

// =============================================================================
// 7. STUDIO INTELLIGENCE ENGINE (Priority Scoring, Smart Insights & Pulse)
// =============================================================================

enum class SmartCtaType { WHATSAPP, COLLECT_PAYMENT, DELIVERY, CONFIRM_DEPOSIT }

enum class InsightSeverity { CRITICAL, WARNING, OPPORTUNITY, POSITIVE }

@Immutable
data class SmartPriorityItem(
    val booking: Booking,
    val urgencyScore: Int,
    val reasonLabel: String,
    val suggestedActionLabel: String,
    val ctaType: SmartCtaType
)

@Immutable
data class SmartInsight(
    val id: String,
    val title: String,
    val detail: String,
    val severity: InsightSeverity
)

@Immutable
data class StudioPulseSummary(
    val todayCount: Int,
    val upcoming7DaysCount: Int,
    val unconfirmedCount: Int,
    val overdueDeliveryCount: Int,
    val unpaidBalanceCount: Int,
    val totalOverdueReceivables: Double,
    val readinessPercent: Int,
    val dailyGoalText: String,
    val topPriority: SmartPriorityItem?,
    val insights: List<SmartInsight>
)

object StudioIntelligenceEngine {

    fun prioritizeFollowUps(
        bookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis(),
        includePastDue: Boolean = false
    ): List<SmartPriorityItem> {
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val tomorrowStart = BookingAutoLifecycleLogic.addLocalDays(todayStart, 1)
        val dayAfterTomorrowStart = BookingAutoLifecycleLogic.addLocalDays(todayStart, 2)
        val twoDaysEnd = BookingAutoLifecycleLogic.addLocalDays(todayStart, 3) - 1L
        val sevenDaysEnd = BookingAutoLifecycleLogic.addLocalDays(todayStart, 8) - 1L

        return bookings.mapNotNull { b ->
            val status = b.statusEnum()
            if (status == BookingStatus.CANCELLED) return@mapNotNull null

            val remaining = b.remainingAmount()
            val isTodayOrFuture = b.sessionDateMillis >= todayStart
            val isPastDueBalance = includePastDue &&
                remaining > 0.0 &&
                b.sessionDateMillis in 1L until todayStart

            if (!includePastDue && (!status.isEditable || !isTodayOrFuture)) {
                return@mapNotNull null
            }

            val isToday = status.isEditable && b.sessionDateMillis in todayStart until tomorrowStart
            val isTomorrow = status.isEditable && b.sessionDateMillis in tomorrowStart until dayAfterTomorrowStart
            val isApproaching48h = status.isEditable && b.sessionDateMillis in todayStart..twoDaysEnd
            val isUpcoming7Days = status.isEditable &&
                !isApproaching48h &&
                b.sessionDateMillis in (twoDaysEnd + 1L)..sevenDaysEnd
            val isLaterFuture = status.isEditable && b.sessionDateMillis > sevenDaysEnd
            val isUnconfirmedDeposit = status == BookingStatus.PENDING &&
                b.depositAmount <= 0.0 &&
                b.totalAmount > 0.0 &&
                isTodayOrFuture

            val reasons = mutableListOf<String>()
            var score = 0
            var ctaType = SmartCtaType.WHATSAPP
            var ctaLabel = AppLocalization.tr("واتساب", "WhatsApp")

            when {
                isToday -> {
                    score += 100
                    reasons += AppLocalization.tr("سيشن اليوم", "Today's Session")
                }
                isTomorrow -> {
                    score += 85
                    reasons += AppLocalization.tr("سيشن غداً", "Tomorrow's Session")
                }
                isApproaching48h -> {
                    score += 80
                    reasons += AppLocalization.tr("سيشن خلال يومين", "Within 2 Days")
                }
                isUpcoming7Days -> {
                    score += 55
                    reasons += AppLocalization.tr("سيشن خلال 7 أيام", "Within 7 Days")
                }
                isLaterFuture -> {
                    score += 25
                    reasons += AppLocalization.tr("حجز قادم", "Upcoming Booking")
                }
            }

            if (isUnconfirmedDeposit) {
                score += 10
                reasons += AppLocalization.tr("بدون عربون", "No Deposit")
                ctaType = SmartCtaType.CONFIRM_DEPOSIT
                ctaLabel = AppLocalization.tr("تحصيل عربون", "Collect Deposit")
            } else if (remaining > 0.0 && isApproaching48h) {
                score += 5
                reasons += AppLocalization.tr("تحصيل عند التصوير", "Collect on Shoot Day")
            } else if (remaining > 0.0 && isTodayOrFuture) {
                score += 5
                reasons += AppLocalization.tr("عليه مبلغ متبقي", "Balance Due")
                if (isLaterFuture) {
                    ctaType = SmartCtaType.COLLECT_PAYMENT
                    ctaLabel = AppLocalization.tr("تسجيل دفعة", "Record Payment")
                }
            } else if (isPastDueBalance) {
                score += 15 + (remaining / 1000.0).toInt().coerceAtMost(10)
                reasons += AppLocalization.tr("متبقي تحصيل بعد السيشن", "Past-Due Balance")
                ctaType = SmartCtaType.COLLECT_PAYMENT
                ctaLabel = AppLocalization.tr("تسجيل دفعة", "Record Payment")
            }

            if (score <= 0) return@mapNotNull null

            SmartPriorityItem(
                booking = b,
                urgencyScore = score,
                reasonLabel = reasons.joinToString(" • "),
                suggestedActionLabel = ctaLabel,
                ctaType = ctaType
            )
        }.sortedWith(
            compareByDescending<SmartPriorityItem> { it.urgencyScore }
                .thenBy { if (it.booking.sessionDateMillis > 0L) it.booking.sessionDateMillis else Long.MAX_VALUE }
        )
    }

    fun detectInsights(
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        currency: String = "ج.م",
        nowMillis: Long = System.currentTimeMillis(),
        precomputedClients: List<ClientProfileSummary>? = null
    ): List<SmartInsight> {
        val insights = mutableListOf<SmartInsight>()
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val futureActive = bookings.filter {
            it.statusEnum().isEditable && it.sessionDateMillis >= todayStart
        }

        // 1. Past-due unpaid receivables
        val pastUnpaid = bookings.filter {
            it.statusEnum() != BookingStatus.CANCELLED &&
                it.sessionDateMillis in 1L until todayStart &&
                it.remainingAmount() > 0.0
        }
        if (pastUnpaid.isNotEmpty()) {
            val sumDue = pastUnpaid.sumOf { it.remainingAmount() }
            val sumStr = ReceiptGenerator.formatMoney(sumDue, currency)
            insights += SmartInsight(
                id = "past_receivables",
                title = AppLocalization.tr("مستحقات منتهية بانتظار التحصيل", "Past-Due Balances Pending"),
                detail = AppLocalization.tr(
                    "${pastUnpaid.size} حجوزات انتهى موعدها وبها متبقي $sumStr.",
                    "${pastUnpaid.size} past bookings still have $sumStr unpaid."
                ),
                severity = InsightSeverity.WARNING
            )
        }

        // 3. Unconfirmed approaching bookings
        val sevenDaysEnd = BookingAutoLifecycleLogic.addLocalDays(todayStart, 7)
        val unconfirmedSoon = futureActive.filter {
            it.statusEnum() == BookingStatus.PENDING &&
                it.depositAmount <= 0.0 &&
                it.totalAmount > 0.0 &&
                it.sessionDateMillis <= sevenDaysEnd
        }
        if (unconfirmedSoon.isNotEmpty()) {
            insights += SmartInsight(
                id = "unconfirmed_deposit",
                title = AppLocalization.tr(
                    "${unconfirmedSoon.size} حجوزات خلال أسبوع بدون عربون",
                    "${unconfirmedSoon.size} Bookings This Week Without Deposit"
                ),
                detail = AppLocalization.tr(
                    "أرسل طلب عربون عبر واتساب لتأكيد الجدية وتجنب الإلغاء المفاجئ.",
                    "Follow up via WhatsApp to confirm deposits and prevent last-minute cancellations."
                ),
                severity = InsightSeverity.WARNING
            )
        }

        // 4. Unpaid photographer payouts
        val payouts = ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(bookings)
        val unpaidTotal = payouts.sumOf { it.unpaidFees }
        if (unpaidTotal > 0.0) {
            val countPhotogs = payouts.count { it.unpaidFees > 0.0 }
            val unpaidStr = ReceiptGenerator.formatMoney(unpaidTotal, currency)
            insights += SmartInsight(
                id = "photographer_payouts",
                title = AppLocalization.tr("مستحقات مصورين غير مسددة", "Unpaid Photographer Payouts"),
                detail = AppLocalization.tr(
                    "$unpaidStr مستحقة لـ $countPhotogs مصور — يمكن تسويتها من التقارير.",
                    "$unpaidStr owed to $countPhotogs photographer(s) — settle from Analytics."
                ),
                severity = InsightSeverity.OPPORTUNITY
            )
        }

        // 5. Positive / VIP health if no critical blockers
        val clients = precomputedClients ?: ClientCrmAggregator.aggregateClients(bookings)
        val vipCount = clients.count { it.isVip }
        if (vipCount > 0 && insights.none { it.severity == InsightSeverity.CRITICAL }) {
            insights += SmartInsight(
                id = "vip_retention",
                title = AppLocalization.tr("نمو ولاء العملاء ($vipCount عملاء VIP)", "Strong Client Loyalty ($vipCount VIPs)"),
                detail = AppLocalization.tr(
                    "لديك عملاء متكررون! إرسال تهنئة أو عرض خصم للولاء يرفع حجوزات الشهر القادم.",
                    "You have repeat clients! Offering a loyalty perk helps boost next month's bookings."
                ),
                severity = InsightSeverity.POSITIVE
            )
        }

        // Fallback if totally clear
        if (insights.isEmpty() && bookings.isNotEmpty()) {
            val net = ExpenseAndTeamAnalytics.computeFinancialReport(bookings, expenses, null, null).realNetProfit
            val netStr = ReceiptGenerator.formatMoney(net, currency)
            insights += SmartInsight(
                id = "all_clear",
                title = AppLocalization.tr("الاستوديو يعمل بسلاسة ممتازة", "Studio Running Smoothly"),
                detail = AppLocalization.tr(
                    "جميع المواعيد والمستحقات مستقرة حالياً • صافي الربح التراكمي: $netStr.",
                    "All schedules and balances are on track • Cumulative net profit: $netStr."
                ),
                severity = InsightSeverity.POSITIVE
            )
        }

        return insights.take(4)
    }

    fun computePulse(
        bookings: List<Booking>,
        expenses: List<StudioExpense>,
        currency: String = "ج.م",
        nowMillis: Long = System.currentTimeMillis(),
        precomputedPriorities: List<SmartPriorityItem>? = null,
        precomputedClients: List<ClientProfileSummary>? = null
    ): StudioPulseSummary {
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val tomorrowStart = BookingAutoLifecycleLogic.addLocalDays(todayStart, 1)
        val sevenDaysEnd = BookingAutoLifecycleLogic.addLocalDays(todayStart, 7)

        val active = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED }
        val todayCount = active.count { it.statusEnum().isEditable && it.sessionDateMillis in todayStart until tomorrowStart }
        val upcoming7 = active.count { it.statusEnum().isEditable && it.sessionDateMillis in todayStart..sevenDaysEnd }
        val unconfirmed = active.count { it.statusEnum() == BookingStatus.PENDING && it.depositAmount <= 0.0 && it.sessionDateMillis >= todayStart }
        val pastUnpaid = active.filter { it.sessionDateMillis in 1L until todayStart && it.remainingAmount() > 0.0 }
        val totalOverdueReceivables = pastUnpaid.sumOf { it.remainingAmount() }

        val priorities = precomputedPriorities ?: prioritizeFollowUps(bookings, nowMillis, includePastDue = false)
        val topPriorityItem = priorities.firstOrNull()
            ?: if (pastUnpaid.isNotEmpty()) {
                prioritizeFollowUps(bookings, nowMillis, includePastDue = true).firstOrNull()
            } else {
                null
            }
        val insights = detectInsights(
            bookings = bookings,
            expenses = expenses,
            currency = currency,
            nowMillis = nowMillis,
            precomputedClients = precomputedClients
        )

        // Readiness: start at 100%, penalize operational friction proportionally
        val deductions = (unconfirmed * 8 + pastUnpaid.size * 7).coerceAtMost(70)
        val readinessPercent = if (active.isEmpty()) 100 else (100 - deductions).coerceIn(25, 100)

        val dailyGoalText = when {
            todayCount > 0 -> AppLocalization.tr(
                "لديك $todayCount سيشن اليوم — راجع اللوكيشن والأرصدة قبل الانطلاق",
                "You have $todayCount session(s) today — verify venues and balances before heading out"
            )
            topPriorityItem != null -> AppLocalization.tr(
                "أولوية الآن: ${topPriorityItem.reasonLabel} مع أ/ ${topPriorityItem.booking.clientName}",
                "Top priority: ${topPriorityItem.reasonLabel} — ${topPriorityItem.booking.clientName}"
            )
            upcoming7 > 0 -> AppLocalization.tr(
                "لديك $upcoming7 حجوزات خلال 7 أيام والجدول مستقر",
                "You have $upcoming7 booking(s) over the next 7 days — schedule is on track"
            )
            else -> AppLocalization.tr(
                "الجدول هادئ حالياً — وقت ممتاز لمتابعة العملاء القدامى",
                "Schedule is clear right now — great time to reconnect with past clients"
            )
        }

        val overdueDeliveries = ExpenseAndTeamAnalytics.findPendingDeliveries(bookings, nowMillis).count { it.isOverdue }

        return StudioPulseSummary(
            todayCount = todayCount,
            upcoming7DaysCount = upcoming7,
            unconfirmedCount = unconfirmed,
            overdueDeliveryCount = overdueDeliveries,
            unpaidBalanceCount = pastUnpaid.size,
            totalOverdueReceivables = totalOverdueReceivables,
            readinessPercent = readinessPercent,
            dailyGoalText = dailyGoalText,
            topPriority = topPriorityItem,
            insights = insights
        )
    }
}

