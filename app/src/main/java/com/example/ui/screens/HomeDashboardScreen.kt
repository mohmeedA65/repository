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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.ConnectedDevice
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.receipt.ReceiptGenerator
import com.example.widget.NextSessionWidgetLogic
import com.example.ui.StudioKpis
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedCurrency
import com.example.ui.i18n.tr
import com.example.ui.components.BookingStatusBadge
import com.example.ui.components.LiveConnectedTeamCard
import com.example.ui.components.LiveOnSiteBadge
import com.example.ui.components.StudioLoadingSkeleton
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioDarkEmerald
import com.example.update.AppUpdateUiState
import java.util.Calendar
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    bookingsState: UiState<List<Booking>>,
    profile: StudioProfile,
    kpis: StudioKpis,
    hasNotificationPermission: Boolean,
    clockMillis: Long = System.currentTimeMillis(),
    isRefreshingFromSheet: Boolean = false,
    onRefreshFromSheets: () -> Unit = {},
    onRetry: () -> Unit = {},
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
    onOpenClients: () -> Unit = {},
    onOpenAnalytics: () -> Unit = {},
    appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    onDownloadAndInstallUpdate: () -> Unit = {},
    onOpenTeamDevices: () -> Unit = {},
    connectedDevices: List<ConnectedDevice> = emptyList(),
    localDeviceId: String = "",
    localMemberName: String = "",
    cloudLocationRulesPending: Boolean = false,
    onRetryCloudSync: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val appLanguage = LocalAppLanguage.current
    val haptic = LocalHapticFeedback.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val displayCurrency = localizedCurrency(currency)
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    val indigo = semanticIndigoColor()

    val nowMillis = clockMillis
    val greetingHour = remember(nowMillis) {
        Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
    }
    val greetingText = when (greetingHour) {
        in 5..11 -> tr("صباح الخير", "Good morning")
        in 12..16 -> tr("طاب يومك", "Good afternoon")
        else -> tr("مساء الخير", "Good evening")
    }

    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val upcomingBookings = remember(allBookings, nowMillis) {
        allBookings
            .filter { NextSessionWidgetLogic.isBookingActiveForWidget(it, nowMillis) }
            .sortedBy { it.sessionDateMillis }
    }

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
            item(key = "home_brand_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = greetingText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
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

            // Unified App Update Banner when a newer version is available
            val availableUpdate = appUpdateState.availableUpdate
            if (availableUpdate != null) {
                item(key = "home_update_banner", contentType = "update_banner") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onOpenTeamDevices),
                        shape = RoundedCornerShape(18.dp),
                        color = emerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SystemUpdate,
                                    contentDescription = null,
                                    tint = emerald,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (appUpdateState.isDownloadedApkCurrent()) {
                                            tr(
                                                "التحديث جاهز للتثبيت الفوري (v${availableUpdate.versionName}) ⚡",
                                                "Update Ready for 1-Tap Install (v${availableUpdate.versionName}) ⚡"
                                            )
                                        } else {
                                            tr(
                                                "تحديث موحّد جديد (v${availableUpdate.versionName})",
                                                "Unified Update Available (v${availableUpdate.versionName})"
                                            )
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (appUpdateState.isDownloadedApkCurrent()) {
                                            tr(
                                                "تم التحميل تلقائياً في الخلفية — اضغط «تثبيت» للتحديث فوراً بدون انتظار.",
                                                "Downloaded automatically in the background — tap Install to update immediately."
                                            )
                                        } else {
                                            availableUpdate.releaseNotes.ifBlank {
                                                tr(
                                                    "إصدار موحّد جديد متاح لجميع الأجهزة المتصلة.",
                                                    "A new unified build is ready for all connected devices."
                                                )
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Button(
                                    onClick = onDownloadAndInstallUpdate,
                                    enabled = !appUpdateState.isDownloading,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = emerald),
                                    modifier = Modifier.testTag("home_app_update_button")
                                ) {
                                    Text(
                                        text = if (appUpdateState.isDownloadedApkCurrent()) {
                                            tr("تثبيت", "Install")
                                        } else {
                                            tr("تحديث", "Update")
                                        },
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (appUpdateState.isDownloading) {
                                LinearProgressIndicator(
                                    progress = { (appUpdateState.downloadProgress / 100f).coerceIn(0f, 1f) },
                                    color = emerald,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Notification permission prompt card only when missing
            if (!hasNotificationPermission) {
                item(key = "home_notif_prompt", contentType = "banner") {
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
            item(key = "home_kpi_strip", contentType = "kpi_row") {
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

            // Quick Actions: New Booking + Expense + 1-Tap Studio Shortcuts
            item(key = "home_quick_actions", contentType = "quick_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCreateNewBooking()
                            },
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenClients)
                                .testTag("home_quick_clients_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PeopleOutline,
                                    contentDescription = null,
                                    tint = studioTheme.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("دليل العملاء", "Clients Directory"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenAnalytics)
                                .testTag("home_quick_analytics_button"),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Analytics,
                                    contentDescription = null,
                                    tint = emerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("التقارير والأرباح", "Analytics & Profit"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item(key = "home_live_team_devices", contentType = "team_devices") {
                LiveConnectedTeamCard(
                    connectedDevices = connectedDevices,
                    bookings = allBookings,
                    localDeviceId = localDeviceId,
                    localMemberName = localMemberName,
                    cloudLocationRulesPending = cloudLocationRulesPending,
                    clockMillis = nowMillis,
                    onOpenBooking = onOpenBooking,
                    onOpenTeamDevices = onOpenTeamDevices,
                    onRetryCloudSync = onRetryCloudSync
                )
            }

            if (kpis.pendingDeliveriesCount > 0 || kpis.urgentDeliveriesCount > 0) {
                item(key = "home_delivery_banner", contentType = "banner") {
                    val hasUrgent = kpis.urgentDeliveriesCount > 0
                    val deliveryAccent = if (hasUrgent) crimson else indigo
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenFollowUpsTab)
                            .testTag("home_delivery_queue_banner"),
                        shape = RoundedCornerShape(16.dp),
                        color = deliveryAccent.copy(alpha = 0.11f),
                        border = BorderStroke(1.dp, deliveryAccent.copy(alpha = 0.42f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.TaskAlt,
                                contentDescription = null,
                                tint = deliveryAccent,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("طابور التسليمات والمونتاج", "Delivery & Editing Queue"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (hasUrgent) {
                                        tr(
                                            "${kpis.pendingDeliveriesCount} قيد التسليم • ${kpis.urgentDeliveriesCount} موعد تسليم عاجل أو متأخر",
                                            "${kpis.pendingDeliveriesCount} in delivery • ${kpis.urgentDeliveriesCount} urgent or overdue"
                                        )
                                    } else {
                                        tr(
                                            "${kpis.pendingDeliveriesCount} جلسة بانتظار إكمال المونتاج والتسليم",
                                            "${kpis.pendingDeliveriesCount} sessions awaiting final editing & delivery"
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = deliveryAccent
                                )
                            }
                            Text(
                                text = tr("عرض", "View"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = deliveryAccent
                            )
                        }
                    }
                }
            }

            when (bookingsState) {
                is UiState.Loading -> {
                    item {
                        StudioLoadingSkeleton(cardCount = 3)
                    }
                }

                is UiState.Error -> {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = bookingsState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                OutlinedButton(
                                    onClick = onRetry,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("home_retry_button")
                                ) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("إعادة المحاولة", "Retry"))
                                }
                            }
                        }
                    }
                }

                is UiState.Empty, is UiState.Success -> {
                    val nextSession = upcomingBookings.firstOrNull()

                    if (nextSession != null) {
                        item(key = "home_next_spotlight", contentType = "spotlight") {
                            NextSessionSpotlightCard(
                                nextSession = nextSession,
                                currency = currency,
                                nowMillis = nowMillis,
                                onOpenSession = { booking -> onOpenBooking(booking) }
                            )
                        }
                    }

                    item(key = "home_upcoming_header", contentType = "section_header") {
                        StudioSectionHeader(
                            title = tr("مواعيد اليوم والقادمة", "Today & Upcoming"),
                            actionLabel = if (allBookings.isNotEmpty()) {
                                tr("عرض الكل (${allBookings.size})", "View All (${allBookings.size})")
                            } else {
                                null
                            },
                            onAction = if (allBookings.isNotEmpty()) onOpenAllBookings else null,
                            actionTag = "view_all_bookings_link"
                        )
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
            .heightIn(min = 108.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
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
                    if (nextSession.activeOnSiteSessions().isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        LiveOnSiteBadge(booking = nextSession, onDarkSurface = true)
                    }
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
                                .clickable { ReceiptGenerator.openBookingLocationInGoogleMaps(context, nextSession) }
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
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(13.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.width(72.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = timeText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = countdown,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = booking.clientName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = remainingText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (remaining <= 0.0) emerald else amber,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    BookingStatusBadge(status = booking.statusEnum())
                }
                if (booking.activeOnSiteSessions().isNotEmpty()) {
                    LiveOnSiteBadge(booking = booking)
                }
            }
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
