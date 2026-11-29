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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingCalendarLogic
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.receipt.ReceiptGenerator
import com.example.ui.StudioKpis
import com.example.ui.components.BookingStatusBadge
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioCharcoal
import com.example.ui.theme.StudioDarkEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    bookingsState: UiState<List<Booking>>,
    profile: StudioProfile,
    kpis: StudioKpis,
    hasNotificationPermission: Boolean,
    isRefreshingFromSheet: Boolean = false,
    onRefreshFromSheets: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    onCreateNewBooking: () -> Unit,
    onOpenBooking: (Booking) -> Unit,
    onOpenAllBookings: () -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenDeliveriesTab: () -> Unit = {},
    onQuickAddExpense: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currency = profile.currency.ifBlank { "ج.م" }
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    val indigo = semanticIndigoColor()

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val upcomingBookings = remember(allBookings, nowMillis) {
        allBookings
            .filter {
                it.statusEnum().isEditable &&
                    it.sessionDateMillis >= nowMillis - 3_600_000L
            }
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
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = profile.studioName.ifBlank { "استوديو فاروق" },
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
                            color = StudioGold
                        )
                    }
                    if (isRefreshingFromSheet) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = StudioGold
                            )
                            Text(
                                text = "تحديث...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                                    text = "تفعيل تنبيهات السيشن",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "ليصلك تذكير تلقائي قبل كل موعد.",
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
                                Text("تفعيل", color = Color.White)
                            }
                        }
                    }
                }
            }

            // Smart Delivery Alert Strip (shown only when deliveries are due within 3 days or overdue)
            if (kpis.urgentDeliveriesCount > 0) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenDeliveriesTab() }
                            .testTag("home_urgent_deliveries_banner"),
                        shape = RoundedCornerShape(16.dp),
                        color = crimson.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, crimson.copy(alpha = 0.48f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = "تنبيه تسليم",
                                tint = crimson,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "لديك ${kpis.urgentDeliveriesCount} جلسة يقترب أو تأخر موعد تسليمها",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = crimson
                                )
                                Text(
                                    text = "اضغط لمتابعة مرحلة المونتاج والتسليم الآن",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "عرض التسليمات",
                                tint = crimson
                            )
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
                        title = "حجوزات الشهر",
                        value = "${kpis.monthlyBookingsCount}",
                        subtitle = "${kpis.upcomingCount} قادم",
                        icon = Icons.Outlined.EventAvailable,
                        accentColor = StudioGold,
                        onClick = onOpenAllBookings,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        title = "المتبقي",
                        value = BookingCalendarLogic.formatCompactAmount(kpis.totalRemaining),
                        subtitle = if (kpis.totalRemaining <= 0.0) "خالص ✓" else currency,
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        accentColor = if (kpis.totalRemaining <= 0.0) emerald else amber,
                        onClick = onOpenAllBookings,
                        modifier = Modifier.weight(1f)
                    )
                    CompactKpiTile(
                        title = "تسليمات",
                        value = "${kpis.pendingDeliveriesCount}",
                        subtitle = if (kpis.urgentDeliveriesCount > 0) "${kpis.urgentDeliveriesCount} عاجل" else "قيد العمل",
                        icon = Icons.Outlined.AutoFixHigh,
                        accentColor = if (kpis.urgentDeliveriesCount > 0) crimson else indigo,
                        onClick = onOpenDeliveriesTab,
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
                            containerColor = StudioGold,
                            contentColor = StudioObsidian
                        ),
                        modifier = Modifier
                            .weight(1.45f)
                            .height(52.dp)
                            .testTag("home_new_booking_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "حجز جديد",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onQuickAddExpense,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("home_quick_expense_button")
                    ) {
                        Icon(
                            Icons.Outlined.AccountBalanceWallet,
                            contentDescription = null,
                            tint = StudioGold,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "+ مصروف",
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
                            CircularProgressIndicator(color = StudioGold)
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
                                text = "مواعيد اليوم والقادمة",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (allBookings.isNotEmpty()) {
                                Text(
                                    text = "عرض الكل (${allBookings.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StudioGold,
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
                        items(upcomingBookings.take(8), key = { it.id }) { booking ->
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
private fun NextSessionSpotlightCard(
    nextSession: Booking,
    currency: String,
    nowMillis: Long,
    onOpenSession: (Booking) -> Unit
) {
    val countdownLabel = remember(nextSession.sessionDateMillis, nowMillis) {
        formatCountdownArabic(nextSession.sessionDateMillis, nowMillis)
    }
    val dateLabel = if (nextSession.hasExplicitTime) {
        "${ReceiptGenerator.formatSessionShortDate(nextSession.sessionDateMillis)} • ${formatArabicCompactTime(nextSession.sessionDateMillis)}"
    } else {
        ReceiptGenerator.formatSessionShortDate(nextSession.sessionDateMillis)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenSession(nextSession) }
            .testTag("next_session_spotlight_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = StudioObsidian),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(colors = listOf(StudioObsidian, StudioCharcoal)))
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = StudioGold.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Outlined.Schedule, contentDescription = null, tint = StudioGold, modifier = Modifier.size(14.dp))
                            Text(
                                text = "السيشن القادم • $countdownLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioGold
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
                        color = StudioGold,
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
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(15.dp))
                            Text(
                                text = nextSession.location,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.88f),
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
                            text = "المتبقي عند التصوير",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f)
                        )
                        Text(
                            text = if (nextSession.remainingAmount() <= 0.0) {
                                "خالص الدفع"
                            } else {
                                ReceiptGenerator.formatMoney(nextSession.remainingAmount(), currency)
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (nextSession.remainingAmount() <= 0.0) StudioDarkEmerald else StudioGold
                        )
                    }
                    OutlinedButton(
                        onClick = { onOpenSession(nextSession) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StudioGold),
                        modifier = Modifier.height(44.dp).testTag("spotlight_open_receipt_button")
                    ) {
                        Text("عرض الإيصال HD", color = StudioGold)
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
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val countdown = remember(booking.sessionDateMillis, nowMillis) {
        formatCountdownArabic(booking.sessionDateMillis, nowMillis)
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
                        text = if (booking.hasExplicitTime) {
                            formatArabicCompactTime(booking.sessionDateMillis)
                        } else {
                            "طوال اليوم"
                        },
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
                    text = "${booking.packageName} • ${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = if (booking.remainingAmount() <= 0.0) {
                    "مدفوع"
                } else {
                    ReceiptGenerator.formatMoney(booking.remainingAmount(), currency)
                },
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = if (booking.remainingAmount() <= 0.0) emerald else amber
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
            Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = StudioGold, modifier = Modifier.size(34.dp))
            Text(
                text = "لا توجد جلسات قادمة حالياً",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = if (hasSheetUrl) {
                    "اسحب لأسفل لتحديث الحجوزات من Google Sheets أو أضف حجزاً جديداً."
                } else {
                    "أضف حجزاً جديداً، أو اربط رابط Google Sheets من الإعدادات لجلب حجوزاتك المسجلة تلقائياً."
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
                Text(if (hasSheetUrl) "تحديث من Google Sheets" else "ربط Google Sheets في الإعدادات")
            }
        }
    }
}

private fun formatArabicCompactTime(sessionMillis: Long): String {
    val raw = ReceiptGenerator.formatSessionTime(sessionMillis)
    return raw.replace("AM", "ص").replace("PM", "م")
}

fun formatCountdownArabic(
    sessionMillis: Long,
    nowMillis: Long = System.currentTimeMillis()
): String {
    val diff = sessionMillis - nowMillis
    if (diff <= 0L) return "اليوم الآن"
    val hours = TimeUnit.MILLISECONDS.toHours(diff)
    val days = TimeUnit.MILLISECONDS.toDays(diff)
    return when {
        hours < 1L -> "أقل من ساعة"
        hours < 24L -> "بعد $hours س"
        days == 1L -> "غداً"
        days == 2L -> "بعد يومين"
        else -> "بعد $days أيام"
    }
}
