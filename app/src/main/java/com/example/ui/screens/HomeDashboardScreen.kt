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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.InsightSeverity
import com.example.data.SmartPriorityItem
import com.example.data.StudioExpense
import com.example.data.StudioIntelligenceEngine
import com.example.data.StudioProfile
import com.example.data.StudioPulseSummary
import com.example.data.UiState
import com.example.receipt.ReceiptGenerator
import com.example.ui.StudioKpis
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedCurrency
import com.example.ui.i18n.tr
import com.example.ui.components.BookingStatusBadge
import com.example.ui.components.PhoneActionPickerDialog
import com.example.ui.components.PhonePickerRequest
import com.example.ui.components.dispatchPhoneAction
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioDarkEmerald
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    bookingsState: UiState<List<Booking>>,
    profile: StudioProfile,
    kpis: StudioKpis,
    hasNotificationPermission: Boolean,
    allExpenses: List<StudioExpense> = emptyList(),
    precomputedPulse: StudioPulseSummary? = null,
    clockMillis: Long = System.currentTimeMillis(),
    isRefreshingFromSheet: Boolean = false,
    onRefreshFromSheets: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    onCreateNewBooking: () -> Unit,
    onOpenBooking: (Booking) -> Unit,
    onOpenCalendarTab: () -> Unit = {},
    onOpenBalanceDueBookings: () -> Unit = {},
    onOpenAllBookings: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenFollowUpsTab: () -> Unit = {},
    onOpenAppearance: () -> Unit = {},
    onQuickAddExpense: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val displayCurrency = localizedCurrency(currency)
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    val indigo = semanticIndigoColor()

    val nowMillis = clockMillis

    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val todayStartMillis = remember(nowMillis) {
        BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
    }
    val upcomingBookings = remember(allBookings, todayStartMillis) {
        allBookings
            .filter {
                it.statusEnum().isEditable &&
                    it.sessionDateMillis >= todayStartMillis
            }
            .sortedBy { it.sessionDateMillis }
    }
    val studioPulse = precomputedPulse ?: remember(allBookings, allExpenses, currency, todayStartMillis, appLanguage) {
        StudioIntelligenceEngine.computePulse(allBookings, allExpenses, currency, nowMillis)
    }
    var showSmartInsightsDetails by rememberSaveable { mutableStateOf(false) }
    var phonePickerRequest by remember { mutableStateOf<PhonePickerRequest?>(null) }

    PullToRefreshBox(
        isRefreshing = isRefreshingFromSheet,
        onRefresh = onRefreshFromSheets,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Studio Brand Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (appLanguage.isEnglish && (profile.studioName.isBlank() || profile.studioName == "استوديو فاروق")) {
                                "Farouk Studio"
                            } else {
                                profile.studioName.ifBlank { tr("استوديو فاروق", "Farouk Studio") }
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = profile.studioEnglishName.ifBlank { "FAROUK STUDIO" }.uppercase(Locale.US),
                            fontFamily = PlayfairDisplayFontFamily,
                            fontSize = 11.sp,
                            letterSpacing = 1.8.sp,
                            color = studioTheme.accent
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isRefreshingFromSheet) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = studioTheme.accent
                            )
                            Text(
                                text = tr("تحديث...", "Syncing..."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = studioTheme.accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onOpenAppearance)
                                .testTag("home_theme_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.Palette,
                                    contentDescription = tr("تغيير ثيم التطبيق", "Theme & Language"),
                                    tint = studioTheme.accent,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Notification permission prompt card only when missing
            if (!hasNotificationPermission) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, amber.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("تفعيل تنبيهات السيشن", "Enable Session Reminders"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr("ليصلك تذكير تلقائي قبل كل موعد.", "Get automatic alerts before every shoot."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = onRequestNotificationPermission,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = StudioAmber),
                                modifier = Modifier.testTag("enable_notifications_button")
                            ) {
                                Text(tr("تفعيل", "Enable"), color = Color.White)
                            }
                        }
                    }
                }
            }

            // 3 Compact KPI Tiles in one balanced row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactKpiTile(
                        title = tr("حجوزات الشهر", "This Month"),
                        value = "${kpis.monthlyBookingsCount}",
                        subtitle = tr("${kpis.upcomingCount} قادم", "${kpis.upcomingCount} upcoming"),
                        icon = Icons.Outlined.EventAvailable,
                        accentColor = studioTheme.accent,
                        onClick = onOpenCalendarTab,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        title = tr("المتبقي", "Balance Due"),
                        value = BookingCalendarLogic.formatCompactAmount(kpis.totalRemaining),
                        subtitle = if (kpis.totalRemaining <= 0.0) tr("خالص ✓", "Settled ✓") else displayCurrency,
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        accentColor = if (kpis.totalRemaining <= 0.0) emerald else amber,
                        onClick = onOpenBalanceDueBookings,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        title = tr("المتابعة", "Follow-Ups"),
                        value = "${kpis.pendingFollowUps}",
                        subtitle = if (kpis.overdueFollowUps > 0) {
                            tr("${kpis.overdueFollowUps} متأخرة", "${kpis.overdueFollowUps} overdue")
                        } else {
                            tr("مفتوحة ✓", "Open ✓")
                        },
                        icon = Icons.Outlined.TaskAlt,
                        accentColor = if (kpis.overdueFollowUps > 0) crimson else indigo,
                        onClick = onOpenFollowUpsTab,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 2 Balanced Quick Action Buttons: New Booking + Add Expense
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onCreateNewBooking,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = studioTheme.accent,
                            contentColor = studioTheme.onAccent
                        ),
                        modifier = Modifier
                            .weight(1.45f)
                            .height(52.dp)
                            .testTag("home_new_booking_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("حجز جديد", "New Booking"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onQuickAddExpense,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("home_quick_expense_button")
                    ) {
                        Icon(
                            Icons.Outlined.AccountBalanceWallet,
                            contentDescription = null,
                            tint = studioTheme.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("+ مصروف", "+ Expense"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            when (bookingsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = studioTheme.accent)
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = bookingsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }

                is UiState.Empty, is UiState.Success -> {
                    if (allBookings.isNotEmpty()) {
                        item {
                            SmartStudioPulseCard(
                                pulse = studioPulse,
                                expanded = showSmartInsightsDetails,
                                onToggleExpand = { showSmartInsightsDetails = !showSmartInsightsDetails },
                                onOpenPriorityBooking = { booking -> onOpenBooking(booking) },
                                onQuickWhatsApp = { booking ->
                                    dispatchPhoneAction(
                                        context = context,
                                        clientName = booking.clientName,
                                        phones = booking.resolvedPhones(),
                                        whatsappMessage = ""
                                    ) { phonePickerRequest = it }
                                }
                            )
                        }
                    }

                    val nextSession = upcomingBookings.firstOrNull()

                    if (nextSession != null) {
                        item {
                            NextSessionSpotlightCard(
                                nextSession = nextSession,
                                currency = currency,
                                nowMillis = nowMillis,
                                onOpenSession = { booking -> onOpenBooking(booking) }
                            )
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("مواعيد اليوم والقادمة", "Today & Upcoming"),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (allBookings.isNotEmpty()) {
                                Text(
                                    text = tr("عرض الكل (${allBookings.size})", "View All (${allBookings.size})"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = studioTheme.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onOpenAllBookings() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                        .testTag("view_all_bookings_link")
                                )
                            }
                        }
                    }

                    if (upcomingBookings.isEmpty()) {
                        item {
                            EmptyUpcomingCallout(
                                hasSheetUrl = profile.googleSheetsUrl.isNotBlank(),
                                onOpenSettings = onOpenSettings,
                                onRefreshFromSheets = onRefreshFromSheets
                            )
                        }
                    } else {
                        items(
                            items = upcomingBookings.take(8),
                            key = { it.id },
                            contentType = { "upcoming_session_row" }
                        ) { booking ->
                            CompactUpcomingSessionRow(
                                booking = booking,
                                currency = currency,
                                nowMillis = nowMillis,
                                onClick = { onOpenBooking(booking) }
                            )
                        }
                    }

                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }

    phonePickerRequest?.let { req ->
        PhoneActionPickerDialog(
            request = req,
            onSelectPhone = { chosen ->
                phonePickerRequest = null
                val waMsg = req.whatsappMessage
                if (waMsg != null) {
                    ReceiptGenerator.openWhatsAppDirect(context, chosen, waMsg)
                } else {
                    ReceiptGenerator.dialClient(context, chosen)
                }
            },
            onDismiss = { phonePickerRequest = null }
        )
    }
}

@Composable
private fun CompactKpiTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = icon, contentDescription = title, tint = accentColor, modifier = Modifier.size(16.dp))
            }
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmartStudioPulseCard(
    pulse: StudioPulseSummary,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenPriorityBooking: (Booking) -> Unit,
    onQuickWhatsApp: (Booking) -> Unit
) {
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    val topSeverity = pulse.insights.firstOrNull()?.severity
    val accent = when (topSeverity) {
        InsightSeverity.CRITICAL -> crimson
        InsightSeverity.WARNING -> amber
        InsightSeverity.OPPORTUNITY -> studioTheme.accent
        else -> emerald
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .testTag("smart_studio_pulse_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                    Text(
                        text = tr("المساعد الذكي للاستوديو", "Smart Studio Assistant"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accent.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = tr("جاهزية ${pulse.readinessPercent}%", "Readiness ${pulse.readinessPercent}%"),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = pulse.dailyGoalText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (expanded && pulse.insights.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    pulse.insights.forEach { insight ->
                        val iColor = when (insight.severity) {
                            InsightSeverity.CRITICAL -> crimson
                            InsightSeverity.WARNING -> amber
                            InsightSeverity.OPPORTUNITY -> studioTheme.accent
                            InsightSeverity.POSITIVE -> emerald
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = iColor.copy(alpha = 0.08f),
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

            val topPriority: SmartPriorityItem? = pulse.topPriority
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) {
                        tr("إخفاء التفاصيل ▲", "Hide Details ▲")
                    } else {
                        tr("عرض ${pulse.insights.size} تنبيهات ذكية ▼", "View ${pulse.insights.size} Smart Insights ▼")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = studioTheme.accent,
                    fontWeight = FontWeight.SemiBold
                )
                if (topPriority != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { onQuickWhatsApp(topPriority.booking) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, emerald.copy(alpha = 0.6f))
                        ) {
                            Text(tr("واتساب", "WhatsApp"), style = MaterialTheme.typography.labelSmall, color = emerald, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { onOpenPriorityBooking(topPriority.booking) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent)
                        ) {
                            Text(topPriority.suggestedActionLabel, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NextSessionSpotlightCard(
    nextSession: Booking,
    currency: String,
    nowMillis: Long,
    onOpenSession: (Booking) -> Unit
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val studioTheme = LocalStudioTheme.current
    val countdownLabel = remember(nextSession.sessionDateMillis, nextSession.hasExplicitTime, nowMillis, appLanguage) {
        BookingAutoLifecycleLogic.formatSmartCountdownArabic(
            sessionMillis = nextSession.sessionDateMillis,
            hasExplicitTime = nextSession.hasExplicitTime,
            nowMillis = nowMillis
        )
    }
    val dateLabel = remember(nextSession.sessionDateMillis, nextSession.hasExplicitTime, appLanguage) {
        if (nextSession.hasExplicitTime) {
            "${ReceiptGenerator.formatSessionShortDate(nextSession.sessionDateMillis)} • ${formatArabicCompactTime(nextSession.sessionDateMillis)}"
        } else {
            ReceiptGenerator.formatSessionShortDate(nextSession.sessionDateMillis)
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenSession(nextSession) }
            .testTag("next_session_spotlight_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = studioTheme.heroStart),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(colors = listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = studioTheme.heroAccent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, studioTheme.heroAccent.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, tint = studioTheme.heroAccent, modifier = Modifier.size(14.dp))
                            Text(
                                text = tr("السيشن القادم • $countdownLabel", "Next Session • $countdownLabel"),
                                style = MaterialTheme.typography.labelSmall,
                                color = studioTheme.heroAccent
                            )
                        }
                    }
                    Text(
                        text = "#${nextSession.receiptNumber}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = nextSession.clientName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = nextSession.packageName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = studioTheme.heroAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                    if (nextSession.location.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { ReceiptGenerator.openLocationInGoogleMaps(context, nextSession.location) }
                                .padding(vertical = 2.dp, horizontal = 4.dp)
                                .testTag("spotlight_open_maps_button")
                        ) {
                            Icon(Icons.Outlined.LocationOn, contentDescription = tr("فتح الموقع على خرائط جوجل", "Open location in Google Maps"), tint = studioTheme.heroAccent, modifier = Modifier.size(15.dp))
                            Text(
                                text = nextSession.location,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.92f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = tr("المتبقي عند التصوير", "Balance Due on Shoot Day"),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        Text(
                            text = if (nextSession.remainingAmount() <= 0.0) {
                                tr("خالص الدفع", "Paid in Full")
                            } else {
                                ReceiptGenerator.formatMoney(nextSession.remainingAmount(), currency)
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (nextSession.remainingAmount() <= 0.0) StudioDarkEmerald else studioTheme.heroAccent
                        )
                    }
                    OutlinedButton(
                        onClick = { onOpenSession(nextSession) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, studioTheme.heroAccent),
                        modifier = Modifier.height(44.dp).testTag("spotlight_open_receipt_button")
                    ) {
                        Text(tr("عرض الإيصال HD", "View HD Receipt"), color = studioTheme.heroAccent)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactUpcomingSessionRow(
    booking: Booking,
    currency: String,
    nowMillis: Long,
    onClick: () -> Unit
) {
    val appLanguage = LocalAppLanguage.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val countdown = remember(booking.sessionDateMillis, booking.hasExplicitTime, nowMillis, appLanguage) {
        formatCountdownArabic(booking.sessionDateMillis, nowMillis, booking.hasExplicitTime)
    }
    val timeText = remember(booking.sessionDateMillis, booking.hasExplicitTime, appLanguage) {
        if (booking.hasExplicitTime) formatArabicCompactTime(booking.sessionDateMillis) else AppLocalization.tr("طوال اليوم", "All Day")
    }
    val subtitleText = remember(booking.packageName, booking.sessionDateMillis, appLanguage) {
        "${booking.packageName} • ${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)}"
    }
    val remaining = booking.remainingAmount()
    val remainingText = remember(remaining, currency, appLanguage) {
        if (remaining <= 0.0) AppLocalization.tr("مدفوع", "Paid") else ReceiptGenerator.formatMoney(remaining, currency)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("upcoming_booking_card_${booking.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.widthIn(min = 74.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = timeText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                    Text(
                        text = countdown,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = booking.clientName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    BookingStatusBadge(status = booking.statusEnum())
                }
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = remainingText,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = if (remaining <= 0.0) emerald else amber
            )
        }
    }
}

@Composable
private fun EmptyUpcomingCallout(
    hasSheetUrl: Boolean,
    onOpenSettings: () -> Unit,
    onRefreshFromSheets: () -> Unit
) {
    val studioTheme = LocalStudioTheme.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(34.dp))
            Text(
                text = tr("لا توجد جلسات قادمة حالياً", "No Upcoming Sessions"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasSheetUrl) {
                    tr(
                        "اسحب لأسفل لتحديث الحجوزات من Google Sheets أو أضف حجزاً جديداً.",
                        "Pull down to refresh bookings from Google Sheets or create a new booking."
                    )
                } else {
                    tr(
                        "أضف حجزاً جديداً، أو اربط رابط Google Sheets من الإعدادات لجلب حجوزاتك المسجلة تلقائياً.",
                        "Create a new booking, or link Google Sheets in Settings to import your schedule automatically."
                    )
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = if (hasSheetUrl) onRefreshFromSheets else onOpenSettings,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("empty_home_sheets_action_button")
            ) {
                Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    if (hasSheetUrl) tr("تحديث من Google Sheets", "Refresh from Google Sheets")
                    else tr("ربط Google Sheets في الإعدادات", "Connect Google Sheets in Settings")
                )
            }
        }
    }
}

private fun formatArabicCompactTime(sessionMillis: Long): String {
    val raw = ReceiptGenerator.formatSessionTime(sessionMillis)
    return if (AppLocalization.isEnglish()) raw else raw.replace("AM", "ص").replace("PM", "م")
}

fun formatCountdownArabic(
    sessionMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
    hasExplicitTime: Boolean = true
): String {
    return BookingAutoLifecycleLogic.formatSmartCountdownArabic(
        sessionMillis = sessionMillis,
        hasExplicitTime = hasExplicitTime,
        nowMillis = nowMillis
    )
}
