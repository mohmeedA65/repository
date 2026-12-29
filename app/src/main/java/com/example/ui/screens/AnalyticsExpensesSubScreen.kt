package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CalendarMonth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdRecords
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.BookingStatus
import com.example.data.CrewAssignment
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.ExpenseCategory
import com.example.data.MoneyInsights
import com.example.data.MoneyTipAction
import com.example.data.RecurringExpense
import com.example.data.StudioCsvExporter
import com.example.data.StudioDigits
import com.example.data.StudioExpense
import com.example.data.StudioProfile
import com.example.data.WhatsAppTemplates
import com.example.receipt.ReceiptGenerator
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

private enum class MoneyTab(val arabicLabel: String, val englishLabel: String) {
    SUMMARY("الملخص", "Summary"),
    PLACES("الأماكن", "Places"),
    EXPENSES("المصاريف", "Expenses"),
    TEAM("المصورين", "Team")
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
    onMarkPhotographerPaid: (List<String>, List<String>, String, Boolean) -> Unit,
    onBookingClick: (String) -> Unit = {},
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

    var tab by rememberSaveable { mutableStateOf(MoneyTab.SUMMARY) }
    var billToRecord by remember { mutableStateOf<RecurringExpense?>(null) }
    var showAddExpenseDialog by rememberSaveable { mutableStateOf(false) }
    var editingExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingExpenseId by rememberSaveable { mutableStateOf<String?>(null) }
    var settlingPhotographerName by rememberSaveable { mutableStateOf<String?>(null) }
    var reopeningPhotographerName by rememberSaveable { mutableStateOf<String?>(null) }
    var isExportingCsv by remember { mutableStateOf(false) }

    LaunchedEffect(autoOpenAddExpense) {
        if (autoOpenAddExpense) {
            tab = MoneyTab.EXPENSES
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
    val photographerPayouts = remember(periodBookings, crewAssignmentsByBooking) {
        ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(periodBookings, crewAssignmentsByBooking)
    }
    val settlingPayout = remember(photographerPayouts, settlingPhotographerName) {
        settlingPhotographerName?.let { name -> photographerPayouts.firstOrNull { it.photographerName == name } }
    }
    val reopeningPayout = remember(photographerPayouts, reopeningPhotographerName) {
        reopeningPhotographerName?.let { name -> photographerPayouts.firstOrNull { it.photographerName == name } }
    }
    val cashProfit = remember(periodBookings, report, crewAssignmentsByBooking) {
        val paidFees = periodBookings
            .filter { it.statusEnum() != BookingStatus.CANCELLED }
            .sumOf { ExpenseAndTeamAnalytics.paidCrewCost(it, crewAssignmentsByBooking[it.id].orEmpty()) }
        report.collected - report.printCosts - paidFees - report.operatingExpenses
    }
    val expenseCategoryEntries = remember(report.expenseByCategory) {
        report.expenseByCategory.entries
            .filter { it.value > 0.0 }
            .sortedByDescending { it.value }
    }

    // The clock ticks all the time; these only change with the day.
    val today = remember(clockMillis) { BookingAutoLifecycleLogic.startOfTodayMillis(clockMillis) }
    val isThisMonth = periodMode == ReportPeriodMode.MONTH &&
        selectedYear == nowCal.get(Calendar.YEAR) && selectedMonth == nowCal.get(Calendar.MONTH)
    val outlook = remember(bookings, expenses, today) { MoneyInsights.monthOutlook(bookings, expenses, today) }
    val tips = remember(bookings, expenses, crewAssignmentsByBooking, currency, today, appLanguage) {
        MoneyInsights.tips(
            bookings = bookings,
            expenses = expenses,
            team = ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(bookings, crewAssignmentsByBooking),
            currency = currency,
            nowMillis = today
        )
    }
    val lateBalances = remember(bookings, today) { MoneyInsights.lateClientBalances(bookings, today) }
    val monthlyBars = remember(bookings, today) { monthlyIncome(bookings, today) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.US) }

    fun openBill(bill: RecurringExpense) {
        tab = MoneyTab.EXPENSES
        editingExpenseId = null
        billToRecord = bill
        showAddExpenseDialog = true
    }

    // Ads written by hand in a month whose reports already count a cost: asked about before they count twice.
    var adsToConfirm by remember { mutableStateOf<StudioExpense?>(null) }
    fun saveAndClose(saved: StudioExpense) {
        onSaveExpense(saved)
        showAddExpenseDialog = false
        editingExpenseId = null
        billToRecord = null
    }

    fun exportCsv() {
        if (isExportingCsv) return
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SubScreenTopBar(title = tr("الفلوس والمصاريف", "Money and expenses"), onBack = onBack) {
                TextButton(
                    onClick = { exportCsv() },
                    enabled = !isExportingCsv,
                    modifier = Modifier.testTag("export_csv_report_button")
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isExportingCsv) tr("بيتجهز...", "Preparing...") else tr("ملف Excel", "Excel file"))
                }
            }
        }

        item {
            MoneySegments(
                options = MoneyTab.entries.map { it to tr(it.arabicLabel, it.englishLabel) },
                selected = tab,
                tagPrefix = "money_tab",
                main = true,
                onSelect = { tab = it }
            )
        }

        if (tab != MoneyTab.PLACES) {
            item {
                PeriodPicker(
                    mode = periodMode,
                    label = periodLabel,
                    onModeChange = { periodMode = it },
                    onStep = { step ->
                        if (periodMode == ReportPeriodMode.MONTH) {
                            val index = selectedYear * 12 + selectedMonth + step
                            selectedYear = index / 12
                            selectedMonth = index % 12
                        } else {
                            selectedYear += step
                        }
                    }
                )
            }
        }

        when (tab) {
            MoneyTab.SUMMARY -> {
                item { ProfitCard(report, cashProfit, outlook.takeIf { isThisMonth }, periodLabel, currency) }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AnalyticsStatCard(
                                title = tr("الدخل (${MoneyInsights.arabicCount(report.bookingsCount, "حجز واحد", "حجزين", "حجوزات")})", "Income (${report.bookingsCount} bookings)"),
                                value = ReceiptGenerator.formatMoney(report.revenue, currency),
                                accent = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            AnalyticsStatCard(
                                title = tr("اتحصّل", "Collected"),
                                value = ReceiptGenerator.formatMoney(report.collected, currency),
                                accent = emerald,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AnalyticsStatCard(
                                title = tr("باقي على العملاء", "Clients still owe"),
                                value = ReceiptGenerator.formatMoney(report.remaining, currency),
                                accent = amber,
                                modifier = Modifier.weight(1f)
                            )
                            AnalyticsStatCard(
                                title = tr("المصورين والطباعة والمصاريف", "Team, printing and expenses"),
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
                if (tips.isNotEmpty()) {
                    item {
                        MoneyTipsCard(tips) { action ->
                            when (action) {
                                is MoneyTipAction.OpenBooking -> onBookingClick(action.bookingId)
                                is MoneyTipAction.RecordExpense -> openBill(action.expense)
                                MoneyTipAction.ShowPlaces -> tab = MoneyTab.PLACES
                                MoneyTipAction.ShowTeam -> {
                                    // The cash may be from any month.
                                    periodMode = ReportPeriodMode.ALL
                                    tab = MoneyTab.TEAM
                                }
                            }
                        }
                    }
                }
                if (lateBalances.isNotEmpty()) {
                    item {
                        LateBalancesCard(
                            bookings = lateBalances,
                            currency = currency,
                            nowMillis = clockMillis,
                            onOpen = { onBookingClick(it.id) },
                            onRemind = { booking ->
                                val message = WhatsAppTemplates.buildForBooking(booking, profile, clockMillis)
                                    .first { it.id == "remaining_balance" }.message
                                ReceiptGenerator.openWhatsAppDirect(context, booking.primaryPhone(), message)
                            }
                        )
                    }
                }
                item {
                    MonthlyIncomeCard(
                        months = monthlyBars,
                        selected = if (periodMode == ReportPeriodMode.MONTH) selectedYear * 12 + selectedMonth else null,
                        onSelect = { month ->
                            periodMode = ReportPeriodMode.MONTH
                            selectedYear = month / 12
                            selectedMonth = month % 12
                        }
                    )
                }
            }

            MoneyTab.PLACES -> item {
                PlacesCard(bookings = bookings, nowMillis = clockMillis, currency = currency) { place ->
                    if (!ReceiptGenerator.openLocationInGoogleMaps(context, place.mapQuery)) {
                        onFeedback(AppLocalization.tr("مش لاقي تطبيق خرايط على الموبايل", "No maps app on this phone"))
                    }
                }
            }

            MoneyTab.EXPENSES -> {
                if (isThisMonth && outlook.missingExpenses.isNotEmpty()) {
                    item { UsualBillsCard(outlook.missingExpenses, currency, onRecord = { openBill(it) }) }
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
                                            AdRecords.noteText(exp, appLanguage).let { if (it.isNotBlank()) " · $it" else "" },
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
                                    // A campaign report changes by importing it again, never by hand.
                                    if (!AdRecords.isAdRecord(exp)) IconButton(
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
            }

            MoneyTab.TEAM -> {
                if (photographerPayouts.isEmpty()) {
                    item {
                        MoneyCard {
                            Text(
                                text = tr(
                                    "مفيش أجور مصورين في $periodLabel. اختار المصور وأجره من الحجز، وحسابه هيظهر هنا.",
                                    "No photographer fees in $periodLabel. Pick a photographer and fee on a booking and the account shows here."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                items(photographerPayouts, key = { it.photographerName }) { payout ->
                    TeamAccountCard(
                        account = payout,
                        currency = currency,
                        onSettle = { settlingPhotographerName = payout.photographerName },
                        onReopen = { reopeningPhotographerName = payout.photographerName },
                        onOpenCashOrder = { payout.cashBookingIds.firstOrNull()?.let(onBookingClick) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(28.dp)) }
    }

    if (showAddExpenseDialog) {
        ExpenseEditorDialog(
            initial = editingExpense ?: billToRecord?.let {
                StudioExpense(title = it.title, category = it.category.name, amount = it.amount, dateMillis = System.currentTimeMillis())
            },
            currency = currency,
            onDismiss = {
                showAddExpenseDialog = false
                editingExpenseId = null
                billToRecord = null
            },
            onSave = { saved ->
                if (AdRecords.mayCountTwice(editingExpense, saved, expenses)) {
                    adsToConfirm = saved
                } else {
                    saveAndClose(saved)
                }
            }
        )
    }

    adsToConfirm?.let { ads ->
        val reported = ReceiptGenerator.formatMoney(AdRecords.reportedCost(ads.dateMillis, expenses), currency)
        AlertDialog(
            onDismissRequest = { adsToConfirm = null },
            title = { Text(tr("دي إعلانات تانية؟", "Are these other ads?")) },
            text = {
                Text(
                    tr(
                        "تقارير الحملات محسوب فيها $reported إعلانات في نفس الشهر. سجّل المصروف ده بس لو اتصرف على حاجة غيرها.",
                        "The ads reports already count $reported in the same month. Save this only if it was spent on something else."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        adsToConfirm = null
                        saveAndClose(ads)
                    },
                    modifier = Modifier.testTag("confirm_other_ads")
                ) { Text(tr("أيوه، سجّله كمان", "Yes, save it too")) }
            },
            dismissButton = { TextButton(onClick = { adsToConfirm = null }) { Text(tr("رجوع", "Go back")) } }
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
                        "هل تريد تأكيد تسديد مستحقات المصور \"${settlingPayout.photographerName}\" وقيمتها ${ReceiptGenerator.formatMoney(settlingPayout.unpaidFees, currency)}؟",
                        "Mark payout for \"${settlingPayout.photographerName}\" (${ReceiptGenerator.formatMoney(settlingPayout.unpaidFees, currency)}) as settled?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMarkPhotographerPaid(
                            settlingPayout.unpaidBookingIds,
                            settlingPayout.unpaidAssignmentIds,
                            settlingPayout.photographerName,
                            true
                        )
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
                        "هل تريد التراجع عن تسديد مستحقات \"${reopeningPayout.photographerName}\" (${ReceiptGenerator.formatMoney(reopeningPayout.paidFees, currency)}) ورجوعها كأنها ما اتدفعتش؟",
                        "Mark \"${reopeningPayout.photographerName}\" (${ReceiptGenerator.formatMoney(reopeningPayout.paidFees, currency)}) as not paid again?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onMarkPhotographerPaid(
                            reopeningPayout.paidBookingIds,
                            reopeningPayout.paidAssignmentIds,
                            reopeningPayout.photographerName,
                            false
                        )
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
private fun PeriodPicker(
    mode: ReportPeriodMode,
    label: String,
    onModeChange: (ReportPeriodMode) -> Unit,
    onStep: (Int) -> Unit
) {
    val english = LocalAppLanguage.current.isEnglish
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MoneySegments(
            options = ReportPeriodMode.entries.map { it to it.displayLabel(LocalAppLanguage.current) },
            selected = mode,
            tagPrefix = "report_period",
            onSelect = onModeChange
        )
        if (mode != ReportPeriodMode.ALL) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { onStep(-1) }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (english) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight,
                        contentDescription = tr("الفترة السابقة", "Previous period")
                    )
                }
                Text(text = label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                IconButton(onClick = { onStep(1) }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (english) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                        contentDescription = tr("الفترة التالية", "Next period")
                    )
                }
            }
        }
    }
}

/** Income of the last six months by month index (year * 12 + month), oldest first. */
private fun monthlyIncome(bookings: List<Booking>, nowMillis: Long): List<Pair<Int, Double>> {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val current = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
    val totals = DoubleArray(6)
    for (b in bookings) {
        if (b.statusEnum() == BookingStatus.CANCELLED || b.sessionDateMillis <= 0L) continue
        cal.timeInMillis = b.sessionDateMillis
        val slot = 5 - (current - (cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)))
        if (slot in 0..5) totals[slot] += b.totalAmount
    }
    return totals.mapIndexed { slot, total -> (current - 5 + slot) to total }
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
        title = { Text(if (initial?.id.isNullOrBlank()) tr("تسجيل مصروف جديد", "Add New Expense") else tr("تعديل المصروف", "Edit Expense")) },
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
