package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.BookingStatus
import com.example.data.CrewAssignment
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.ExpenseCategory
import com.example.data.InsightSeverity
import com.example.data.StudioCsvExporter
import com.example.data.StudioDigits
import com.example.data.StudioExpense
import com.example.data.StudioIntelligenceEngine
import com.example.data.StudioProfile
import com.example.receipt.ReceiptGenerator
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedCurrency
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioDarkCrimson
import com.example.ui.theme.StudioDarkEmerald
import com.example.ui.theme.StudioEmerald
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private enum class ReportPeriodMode(val arabicLabel: String, val englishLabel: String) {
    MONTH("شهري", "Monthly"),
    YEAR("سنوي", "Yearly"),
    ALL("الكل", "All");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel
}

@Composable
internal fun AnalyticsExpensesSubScreen(
    bookings: List<Booking>,
    expenses: List<StudioExpense>,
    profile: StudioProfile,
    clockMillis: Long = System.currentTimeMillis(),
    crewAssignmentsByBooking: Map<String, List<CrewAssignment>> = emptyMap(),
    autoOpenAddExpense: Boolean = false,
    onConsumeAutoOpenExpense: () -> Unit = {},
    onSaveExpense: (StudioExpense) -> Unit,
    onDeleteExpense: (StudioExpense) -> Unit,
    onMarkPhotographerPaid: (List<String>, String, Boolean) -> Unit,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val currency = profile.currency.ifBlank { "ج.م" }
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()

    val nowCal = remember(clockMillis) {
        Calendar.getInstance().apply { timeInMillis = clockMillis }
    }
    var periodMode by rememberSaveable { mutableStateOf(ReportPeriodMode.MONTH) }
    var selectedYear by rememberSaveable { mutableIntStateOf(nowCal.get(Calendar.YEAR)) }
    var selectedMonth by rememberSaveable { mutableIntStateOf(nowCal.get(Calendar.MONTH)) }

    var showAddExpenseDialog by rememberSaveable { mutableStateOf(false) }
    var editingExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    var settlingPhotographerName by rememberSaveable { mutableStateOf<String?>(null) }
    var reopeningPhotographerName by rememberSaveable { mutableStateOf<String?>(null) }
    var isExportingCsv by remember { mutableStateOf(false) }

    LaunchedEffect(autoOpenAddExpense) {
        if (autoOpenAddExpense) {
            editingExpenseId = null
            showAddExpenseDialog = true
            onConsumeAutoOpenExpense()
        }
    }

    val editingExpense = remember(expenses, editingExpenseId) {
        editingExpenseId?.let { id -> expenses.firstOrNull { it.id == id } }
    }
    val deletingExpense = remember(expenses, deletingExpenseId) {
        deletingExpenseId?.let { id -> expenses.firstOrNull { it.id == id } }
    }

    val filterYear = if (periodMode == ReportPeriodMode.ALL) null else selectedYear
    val filterMonth = if (periodMode == ReportPeriodMode.MONTH) selectedMonth else null
    val periodLabel = when (periodMode) {
        ReportPeriodMode.MONTH -> "${BookingCalendarLogic.monthName(selectedMonth, appLanguage)} $selectedYear"
        ReportPeriodMode.YEAR -> tr("سنة $selectedYear", "Year $selectedYear")
        ReportPeriodMode.ALL -> tr("جميع الفترات", "All Time")
    }

    val periodBookings = remember(bookings, filterYear, filterMonth) {
        ExpenseAndTeamAnalytics.filterBookingsByPeriod(bookings, filterYear, filterMonth)
    }
    val periodExpenses = remember(expenses, filterYear, filterMonth) {
        ExpenseAndTeamAnalytics.filterExpensesByPeriod(expenses, filterYear, filterMonth)
    }
    val report = remember(bookings, expenses, filterYear, filterMonth) {
        ExpenseAndTeamAnalytics.computeFinancialReport(bookings, expenses, filterYear, filterMonth)
    }
    val photographerPayouts = remember(periodBookings) {
        ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(periodBookings)
    }
    val settlingPayout = remember(photographerPayouts, settlingPhotographerName) {
        settlingPhotographerName?.let { name -> photographerPayouts.firstOrNull { it.photographerName == name } }
    }
    val reopeningPayout = remember(photographerPayouts, reopeningPhotographerName) {
        reopeningPhotographerName?.let { name -> photographerPayouts.firstOrNull { it.photographerName == name } }
    }
    val actualCashFlowProfit = remember(periodBookings, report, crewAssignmentsByBooking) {
        val paidPhotoFees = periodBookings
            .filter { it.statusEnum() != BookingStatus.CANCELLED }
            .sumOf { booking ->
                if (booking.crewFees.values.any { it > 0.0 }) {
                    // Fees set per member are marked paid one by one on the order's team card.
                    crewAssignmentsByBooking[booking.id].orEmpty().filter { it.feePaid }.sumOf { it.fee }
                } else if (booking.photographerPaid) {
                    booking.photographerFee.coerceAtLeast(0.0)
                } else {
                    0.0
                }
            }
        report.collected - report.printCosts - paidPhotoFees - report.operatingExpenses
    }
    val expenseCategoryEntries = remember(report.expenseByCategory) {
        report.expenseByCategory.entries
            .filter { it.value > 0.0 }
            .sortedByDescending { it.value }
    }

    // 6-Month Revenue Bar Chart Data (single-pass O(N) bucketing keyed by day boundary)
    val todayStartMillis = remember(clockMillis) {
        BookingAutoLifecycleLogic.startOfTodayMillis(clockMillis)
    }
    val monthlyBars = remember(bookings, todayStartMillis, appLanguage) {
        val cal = Calendar.getInstance().apply { timeInMillis = todayStartMillis }
        val monthFmt = SimpleDateFormat("MMM", if (appLanguage.isEnglish) Locale.US else Locale.forLanguageTag("ar-EG-u-nu-latn"))
        val monthKeys = ArrayList<Pair<Int, String>>(6)
        val totals = DoubleArray(6)
        val keyToIndex = HashMap<Int, Int>(8)
        for (i in 0 until 6) {
            val back = 5 - i
            val mCal = (cal.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, -back)
            }
            val bucketKey = mCal.get(Calendar.YEAR) * 12 + mCal.get(Calendar.MONTH)
            monthKeys.add(bucketKey to monthFmt.format(mCal.time))
            keyToIndex[bucketKey] = i
        }
        val bCal = Calendar.getInstance()
        for (b in bookings) {
            if (b.statusEnum() == BookingStatus.CANCELLED || b.sessionDateMillis <= 0L) continue
            bCal.timeInMillis = b.sessionDateMillis
            val idx = keyToIndex[bCal.get(Calendar.YEAR) * 12 + bCal.get(Calendar.MONTH)]
            if (idx != null) {
                totals[idx] += b.totalAmount
            }
        }
        monthKeys.mapIndexed { idx, (_, label) -> label to totals[idx] }
    }
    val maxBar = (monthlyBars.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.US) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("التقارير والمصروفات", "Analytics & Expenses"), onBack = onBack) }

        // Period Filter + CSV Export Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ReportPeriodMode.entries.forEach { mode ->
                                val selected = periodMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) studioTheme.accent else Color.Transparent)
                                        .clickable { periodMode = mode }
                                        .testTag("report_period_${mode.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.displayLabel(appLanguage),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) studioTheme.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    if (periodMode != ReportPeriodMode.ALL) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (periodMode == ReportPeriodMode.MONTH) {
                                        if (selectedMonth == 0) {
                                            selectedYear -= 1
                                            selectedMonth = 11
                                        } else {
                                            selectedMonth -= 1
                                        }
                                    } else {
                                        selectedYear -= 1
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (appLanguage.isEnglish) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight,
                                    contentDescription = tr("الفترة السابقة", "Previous period")
                                )
                            }
                            Text(
                                text = periodLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = {
                                    if (periodMode == ReportPeriodMode.MONTH) {
                                        if (selectedMonth == 11) {
                                            selectedYear += 1
                                            selectedMonth = 0
                                        } else {
                                            selectedMonth += 1
                                        }
                                    } else {
                                        selectedYear += 1
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (appLanguage.isEnglish) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                                    contentDescription = tr("الفترة التالية", "Next period")
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (!isExportingCsv) {
                                isExportingCsv = true
                                scope.launch {
                                    val ok = StudioCsvExporter.exportAndShareCsvAsync(
                                        context = context,
                                        bookings = periodBookings,
                                        expenses = periodExpenses,
                                        currency = currency,
                                        periodLabel = periodLabel,
                                        studioName = profile.studioName
                                    )
                                    isExportingCsv = false
                                    if (!ok) onFeedback(AppLocalization.tr("تعذر تصدير ملف التقرير CSV", "Failed to export CSV report"))
                                }
                            }
                        },
                        enabled = !isExportingCsv,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, studioTheme.accent),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("export_csv_report_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isExportingCsv) {
                                tr("جاري تجهيز ملف Excel / CSV...", "Preparing Excel / CSV file...")
                            } else {
                                tr("تصدير تقرير ($periodLabel) — CSV / Excel", "Export Report ($periodLabel) — CSV / Excel")
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Real Net Profit Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = studioTheme.heroStart,
                border = BorderStroke(1.dp, studioTheme.heroAccent.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(colors = listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("صافي الربح الحقيقي ($periodLabel)", "Real Net Profit ($periodLabel)"),
                            style = MaterialTheme.typography.labelLarge,
                            color = Color(0xFFD1CCC2)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = studioTheme.heroAccent.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = tr("تحصيل ${report.collectionRatePercent}%", "Collected ${report.collectionRatePercent}%"),
                                fontFamily = MoneyFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = studioTheme.heroAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = ReceiptGenerator.formatMoney(report.realNetProfit, currency),
                        fontFamily = MoneyFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp,
                        color = if (report.realNetProfit >= 0.0) StudioDarkEmerald else StudioDarkCrimson
                    )

                    Text(
                        text = tr(
                            "الإيرادات − (الطباعة + أجور المصورين + المصروفات التشغيلية)",
                            "Revenue − (Printing + Photographer Fees + Operating Expenses)"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFA8A296)
                    )

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("التدفق النقدي الفعلي (الكاش باليد):", "Actual Cash-Flow Profit:"),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD1CCC2)
                            )
                            Text(
                                text = ReceiptGenerator.formatMoney(actualCashFlowProfit, currency),
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (actualCashFlowProfit >= 0.0) StudioDarkEmerald else StudioDarkCrimson
                            )
                        }
                    }
                }
            }
        }

        // KPI Breakdown Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnalyticsStatCard(
                        title = tr("الإيرادات (${report.bookingsCount} حجز)", "Revenue (${report.bookingsCount} bookings)"),
                        value = ReceiptGenerator.formatMoney(report.revenue, currency),
                        accent = studioTheme.accent,
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsStatCard(
                        title = tr("المحصّل فعلياً", "Collected"),
                        value = ReceiptGenerator.formatMoney(report.collected, currency),
                        accent = emerald,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnalyticsStatCard(
                        title = tr("المتبقي تحصيله", "Outstanding"),
                        value = ReceiptGenerator.formatMoney(report.remaining, currency),
                        accent = amber,
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsStatCard(
                        title = tr("مصروفات + طباعة وفريق", "Expenses + Print & Team"),
                        value = ReceiptGenerator.formatMoney(
                            report.operatingExpenses + report.printCosts + report.photographerFees,
                            currency
                        ),
                        accent = crimson,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Smart Business Insights & Month-over-Month Trend Card
        if (bookings.isNotEmpty()) {
            item {
                val insights = remember(bookings, expenses, currency, clockMillis, appLanguage) {
                    StudioIntelligenceEngine.detectInsights(bookings, expenses, currency, clockMillis)
                }
                val currentMonthRev = monthlyBars.lastOrNull()?.second ?: 0.0
                val prevMonthRev = monthlyBars.dropLast(1).lastOrNull()?.second ?: 0.0
                val growthText = when {
                    prevMonthRev > 0.0 -> {
                        val deltaPct = (((currentMonthRev - prevMonthRev) / prevMonthRev) * 100.0).toInt()
                        if (deltaPct >= 0) {
                            tr("نمو +$deltaPct% مقارنة بالشهر الماضي", "Up +$deltaPct% vs last month")
                        } else {
                            tr("تغير $deltaPct% مقارنة بالشهر الماضي", "Down $deltaPct% vs last month")
                        }
                    }
                    currentMonthRev > 0.0 -> tr(
                        "إيرادات الشهر الحالي: ${ReceiptGenerator.formatMoney(currentMonthRev, currency)}",
                        "This month revenue: ${ReceiptGenerator.formatMoney(currentMonthRev, currency)}"
                    )
                    else -> tr("تحليل ذكي للأداء المالي والتشغيلي", "Smart financial & operational insights")
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("تحليلات ذكية للاستوديو", "Smart Studio Insights"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = growthText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (currentMonthRev >= prevMonthRev) emerald else amber,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        insights.take(3).forEach { insight ->
                            val iColor = when (insight.severity) {
                                InsightSeverity.CRITICAL -> crimson
                                InsightSeverity.WARNING -> amber
                                InsightSeverity.OPPORTUNITY -> studioTheme.accent
                                InsightSeverity.POSITIVE -> emerald
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = iColor.copy(alpha = 0.09f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                                    Text(
                                        text = insight.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = iColor
                                    )
                                    Text(
                                        text = insight.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6-Month Revenue Bar Chart
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = tr("الإيرادات خلال آخر 6 أشهر", "Revenue Over Last 6 Months"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().height(126.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        monthlyBars.forEach { (monthLabel, amount) ->
                            val frac = (amount / maxBar).toFloat().coerceIn(0.05f, 1f)
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                if (amount > 0.0) {
                                    Text(
                                        text = BookingCalendarLogic.formatCompactAmount(amount),
                                        fontFamily = MoneyFontFamily,
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.65f)
                                        .height((76f * frac).dp)
                                        .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                        .background(if (amount > 0.0) studioTheme.accent else MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = monthLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Expense Breakdown by Category (renders computed report.expenseByCategory)
        if (expenseCategoryEntries.isNotEmpty() && report.operatingExpenses > 0.0) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("expense_category_breakdown_card"),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = tr("توزيع المصروفات حسب التصنيف", "Expense Breakdown by Category"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        expenseCategoryEntries.forEach { (category, catAmount) ->
                            val ratio = (catAmount / report.operatingExpenses).toFloat().coerceIn(0f, 1f)
                            val pct = (ratio * 100f).toInt()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${category.displayLabel(appLanguage)} ($pct%)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = ReceiptGenerator.formatMoney(catAmount, currency),
                                        fontFamily = MoneyFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = crimson
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(crimson.copy(alpha = 0.85f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Operating Expenses Section Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = tr("المصروفات التشغيلية (${periodExpenses.size})", "Operating Expenses (${periodExpenses.size})"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = {
                        editingExpenseId = null
                        showAddExpenseDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent),
                    modifier = Modifier.heightIn(min = 40.dp).testTag("add_expense_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(tr("مصروف", "Expense"), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        if (periodExpenses.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = studioTheme.accent)
                        Text(
                            text = tr(
                                "لا توجد مصروفات مسجلة في $periodLabel. أضف الإيجار أو الإعلانات أو المعدات لحساب صافي الربح الحقيقي.",
                                "No expenses recorded for $periodLabel. Add rent, ads, or gear costs to calculate real net profit."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(periodExpenses, key = { it.id }) { exp ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = exp.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Text(
                                        text = exp.categoryEnum().displayLabel(appLanguage),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = dateFmt.format(Date(exp.dateMillis)) +
                                    if (exp.note.isNotBlank()) " · ${exp.note}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = ReceiptGenerator.formatMoney(exp.amount, currency),
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = crimson,
                                maxLines = 1,
                                softWrap = false
                            )
                            IconButton(
                                onClick = {
                                    editingExpenseId = exp.id
                                    showAddExpenseDialog = true
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = tr("تعديل المصروف", "Edit expense"), modifier = Modifier.size(17.dp))
                            }
                            IconButton(
                                onClick = { deletingExpenseId = exp.id },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = tr("حذف المصروف", "Delete expense"), tint = crimson, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }

        // Photographers & Team Payouts Section
        item {
            StudioSectionHeader(
                title = tr("حسابات المصورين والفريق (${photographerPayouts.size})", "Photographers & Team Payouts (${photographerPayouts.size})"),
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (photographerPayouts.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = tr(
                            "لا توجد أجور مصورين مسجلة في $periodLabel. أضف اسم المصور وأجره داخل أي حجز لتتبع مستحقاته هنا.",
                            "No photographer fees recorded for $periodLabel. Assign a photographer and fee inside any booking to track payouts here."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(photographerPayouts, key = { it.photographerName }) { payout ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (payout.unpaidFees > 0.0) amber.copy(alpha = 0.45f) else emerald.copy(alpha = 0.4f)
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = payout.photographerName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = tr(
                                        "${payout.bookingCount} سيشن • الإجمالي: ${ReceiptGenerator.formatMoney(payout.totalFees, currency)}",
                                        "${payout.bookingCount} sessions • Total: ${ReceiptGenerator.formatMoney(payout.totalFees, currency)}"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (payout.unpaidFees > 0.0) {
                                Button(
                                    onClick = { settlingPhotographerName = payout.photographerName },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald, contentColor = Color.White),
                                    modifier = Modifier.heightIn(min = 40.dp).testTag("settle_photographer_${payout.photographerName}")
                                ) {
                                    Text(tr("تسديد المستحق", "Settle Due"), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = emerald, modifier = Modifier.size(18.dp))
                                    Text(tr("مسدد", "Settled"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = emerald)
                                    if (payout.paidBookingIds.isNotEmpty()) {
                                        OutlinedButton(
                                            onClick = { reopeningPhotographerName = payout.photographerName },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier
                                                .heightIn(min = 34.dp)
                                                .testTag("reopen_photographer_${payout.photographerName}")
                                        ) {
                                            Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(tr("تراجع", "Reopen"), fontSize = 11.sp, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = tr(
                                    "مدفوع: ${ReceiptGenerator.formatMoney(payout.paidFees, currency)}",
                                    "Paid: ${ReceiptGenerator.formatMoney(payout.paidFees, currency)}"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = emerald
                            )
                            Text(
                                text = tr(
                                    "مستحق: ${ReceiptGenerator.formatMoney(payout.unpaidFees, currency)}",
                                    "Due: ${ReceiptGenerator.formatMoney(payout.unpaidFees, currency)}"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (payout.unpaidFees > 0.0) amber else emerald
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(28.dp)) }
    }

    if (showAddExpenseDialog) {
        ExpenseEditorDialog(
            initial = editingExpense,
            currency = currency,
            onDismiss = {
                showAddExpenseDialog = false
                editingExpenseId = null
            },
            onSave = { saved ->
                onSaveExpense(saved)
                showAddExpenseDialog = false
                editingExpenseId = null
            }
        )
    }

    if (deletingExpense != null) {
        AlertDialog(
            onDismissRequest = { deletingExpenseId = null },
            title = { Text(tr("حذف المصروف", "Delete Expense")) },
            text = { Text(tr("هل تريد حذف المصروف \"${deletingExpense.title}\"؟", "Delete expense \"${deletingExpense.title}\"?")) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteExpense(deletingExpense)
                        deletingExpenseId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("حذف", "Delete"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { deletingExpenseId = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    if (settlingPayout != null) {
        AlertDialog(
            onDismissRequest = { settlingPhotographerName = null },
            title = { Text(tr("تأكيد تسديد مستحقات المصور", "Confirm Photographer Payout")) },
            text = {
                Text(
                    tr(
                        "هل تريد تأكيد تسديد مستحقات المصور \"${settlingPayout.photographerName}\" لعدد ${settlingPayout.unpaidBookingIds.size} سيشن بإجمالي ${ReceiptGenerator.formatMoney(settlingPayout.unpaidFees, currency)}؟",
                        "Mark payout for \"${settlingPayout.photographerName}\" (${settlingPayout.unpaidBookingIds.size} sessions, total ${ReceiptGenerator.formatMoney(settlingPayout.unpaidFees, currency)}) as settled?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMarkPhotographerPaid(settlingPayout.unpaidBookingIds, settlingPayout.photographerName, true)
                        settlingPhotographerName = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_settle_photographer_button")
                ) { Text(tr("تأكيد التسديد", "Confirm Payout"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { settlingPhotographerName = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    if (reopeningPayout != null) {
        AlertDialog(
            onDismissRequest = { reopeningPhotographerName = null },
            title = { Text(tr("إعادة فتح مستحقات المصور", "Reopen Photographer Payout")) },
            text = {
                Text(
                    tr(
                        "هل تريد التراجع عن تسديد مستحقات \"${reopeningPayout.photographerName}\" لعدد ${reopeningPayout.paidBookingIds.size} سيشن وإعادتها كغير مسددة؟",
                        "Mark ${reopeningPayout.paidBookingIds.size} settled session(s) for \"${reopeningPayout.photographerName}\" back as unpaid?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMarkPhotographerPaid(reopeningPayout.paidBookingIds, reopeningPayout.photographerName, false)
                        reopeningPhotographerName = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = amber, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_reopen_photographer_button")
                ) { Text(tr("إعادة فتح المستحق", "Reopen Payout"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { reopeningPhotographerName = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun AnalyticsStatCard(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.heightIn(min = 72.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontFamily = MoneyFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpenseEditorDialog(
    initial: StudioExpense?,
    currency: String,
    onDismiss: () -> Unit,
    onSave: (StudioExpense) -> Unit
) {
    var title by rememberSaveable(initial?.id) { mutableStateOf(initial?.title.orEmpty()) }
    var amountText by rememberSaveable(initial?.id) {
        mutableStateOf(
            if (initial != null && initial.amount > 0.0) {
                if (initial.amount % 1.0 == 0.0) initial.amount.toLong().toString() else initial.amount.toString()
            } else ""
        )
    }
    var category by rememberSaveable(initial?.id) { mutableStateOf(initial?.categoryEnum() ?: ExpenseCategory.OTHER) }
    var dateMillis by rememberSaveable(initial?.id) {
        mutableLongStateOf(initial?.dateMillis?.takeIf { it > 0L } ?: System.currentTimeMillis())
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }

    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
    val displayCurrency = localizedCurrency(currency)
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.US) }
    val parsedAmount = StudioDigits.parseNumberOrZero(amountText)
    val canSave = title.trim().isNotEmpty() && parsedAmount > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("تسجيل مصروف جديد", "Add New Expense") else tr("تعديل المصروف", "Edit Expense")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(160) },
                    label = { Text(tr("البيان (مثال: إيجار الاستوديو / إعلان فيسبوك)", "Description (e.g. Studio rent / Facebook ads)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("expense_title_input")
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                    label = { Text(tr("المبلغ ($displayCurrency)", "Amount ($displayCurrency)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("expense_amount_input")
                )
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("expense_date_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = tr("تاريخ المصروف", "Expense date"),
                        tint = studioTheme.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("التاريخ: ${dateFmt.format(Date(dateMillis))}", "Date: ${dateFmt.format(Date(dateMillis))}"),
                        fontFamily = MoneyFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(tr("التصنيف:", "Category:"), style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ExpenseCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.displayLabel(appLanguage)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = studioTheme.accent,
                                selectedLabelColor = studioTheme.onAccent
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(500) },
                    label = { Text(tr("ملاحظات (اختياري)", "Notes (optional)")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        StudioExpense(
                            id = initial?.id.orEmpty(),
                            userId = initial?.userId.orEmpty(),
                            title = title.trim(),
                            category = category.name,
                            amount = parsedAmount,
                            dateMillis = dateMillis,
                            note = note.trim()
                        )
                    )
                },
                enabled = canSave,
                colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent),
                modifier = Modifier.testTag("expense_save_button")
            ) {
                Text(tr("حفظ", "Save"), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء", "Cancel")) }
        }
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = localMillisToUtcMidnight(dateMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { utcMillis ->
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = utcMillis
                        }
                        dateMillis = Calendar.getInstance().apply {
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.HOUR_OF_DAY, 12)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                    }
                    showDatePicker = false
                }) { Text(tr("تأكيد", "Confirm")) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
        ) { DatePicker(state = pickerState) }
    }
}
