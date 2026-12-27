package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.ui.i18n.ownDirection
import com.example.data.BookingStatus
import com.example.data.DayScheduleText
import com.example.data.PendingDeliveries
import com.example.ui.BookingFilter
import com.example.ui.components.HomeTask
import com.example.ui.components.HomeTasksCard
import com.example.ui.components.MonthMoneyCard
import com.example.ui.components.WeekDay
import com.example.ui.components.WeekFilmStrip
import com.example.ui.components.shareStudioText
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import com.example.data.LocalStudioPermissions
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.PendingPayment
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.receipt.ReceiptGenerator
import com.example.widget.NextSessionWidgetLogic
import com.example.ui.StudioKpis
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.components.BookingStatusBadge
import com.example.ui.components.LiveOnSiteBadge
import com.example.ui.components.StudioInlineStatusBanner
import com.example.ui.components.StudioLoadingSkeleton
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.PlayfairDisplayFontFamily
import com.example.ui.theme.StudioAmber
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
    onOpenFiltered: (BookingFilter) -> Unit = {},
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
    /** Team members' names by lowercase email, for the day's schedule text. */
    memberNames: Map<String, String> = emptyMap(),
    /** Paid amounts two phones changed at once; each waits for a choice inside its order. */
    paidAmountsToReview: List<PendingPayment> = emptyList(),
    modifier: Modifier = Modifier
) {
    val permissions = LocalStudioPermissions.current
    val appLanguage = LocalAppLanguage.current
    val context = LocalContext.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()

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

    var selectedDay by rememberSaveable { mutableIntStateOf(0) }
    val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
    val week = remember(allBookings, todayStart) {
        (0..6).map { offset ->
            val day = BookingAutoLifecycleLogic.addLocalDays(todayStart, offset)
            WeekDay(day, DayScheduleText.forDay(allBookings, day).size)
        }
    }
    val daySessions = remember(allBookings, week, selectedDay) { DayScheduleText.forDay(allBookings, week[selectedDay].startMillis) }
    val monthBookings = remember(allBookings, todayStart) {
        val cal = Calendar.getInstance().apply { timeInMillis = todayStart }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        allBookings.filter {
            if (it.sessionDateMillis <= 0L || it.statusEnum() == BookingStatus.CANCELLED) return@filter false
            cal.timeInMillis = it.sessionDateMillis
            cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month
        }
    }
    val deliveries = remember(allBookings, todayStart) { PendingDeliveries(todayStart).let { rule -> allBookings.count(rule::isPending) } }
    val unpaid = remember(allBookings, todayStart) {
        allBookings.filter { it.statusEnum() != BookingStatus.CANCELLED && it.sessionDateMillis in 1 until todayStart && it.remainingAmount() > 0.0 }
    }
    val waitingDeposit = remember(allBookings) { allBookings.count { it.statusEnum() == BookingStatus.PENDING } }
    val tasks = buildList {
        if (deliveries > 0) add(
            HomeTask("deliveries", Icons.Outlined.PhotoLibrary, tr("صور مستنية التسليم", "Photos to deliver"), tr("$deliveries أوردر", "$deliveries order(s)")) { onOpenFiltered(BookingFilter.TO_DELIVER) }
        )
        if (permissions.canSeeBookingMoney && unpaid.isNotEmpty()) {
            val sum = ReceiptGenerator.formatMoney(unpaid.sumOf { it.remainingAmount() }, currency)
            add(HomeTask("unpaid", Icons.Outlined.Payments, tr("فلوس باقية بعد التصوير", "Unpaid after the shoot"), tr("$sum عند ${unpaid.size} عميل", "$sum from ${unpaid.size} client(s)")) { onOpenFiltered(BookingFilter.BALANCE_DUE) })
        }
        if (waitingDeposit > 0) add(
            HomeTask("deposits", Icons.Outlined.Schedule, tr("مستنيين العربون", "Waiting for a deposit"), tr("$waitingDeposit حجز", "$waitingDeposit booking(s)")) { onOpenFiltered(BookingFilter.PENDING) }
        )
        if (permissions.canUseFollowUps && kpis.pendingFollowUps > 0) add(
            HomeTask(
                "follow_ups", Icons.Outlined.TaskAlt, tr("مهام المتابعة", "Follow-ups"),
                if (kpis.overdueFollowUps > 0) tr("${kpis.pendingFollowUps} مفتوحة، منها ${kpis.overdueFollowUps} متأخرة", "${kpis.pendingFollowUps} open, ${kpis.overdueFollowUps} overdue")
                else tr("${kpis.pendingFollowUps} مفتوحة", "${kpis.pendingFollowUps} open"),
                onOpenFollowUpsTab
            )
        )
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
                            color = LocalStudioTheme.current.accentText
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
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(onClick = onOpenTeamDevices),
                        shape = RoundedCornerShape(22.dp),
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
                                    shape = RoundedCornerShape(14.dp),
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
                        shape = RoundedCornerShape(22.dp),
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
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = StudioAmber),
                                modifier = Modifier.testTag("enable_notifications_button")
                            ) {
                                Text(tr("تفعيل", "Enable"), color = Color.White)
                            }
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
                            shape = RoundedCornerShape(20.dp),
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
                                    shape = RoundedCornerShape(14.dp),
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
                    items(paidAmountsToReview, key = { "review_${it.id}" }) { review ->
                        val order = allBookings.firstOrNull { review.path.endsWith("/bookings/${it.id}") }
                        StudioInlineStatusBanner(
                            icon = Icons.Outlined.ErrorOutline,
                            message = tr("المدفوع في أوردر «${review.clientName}» محتاج مراجعة", "Check the paid amount of “${review.clientName}”"),
                            tint = semanticCrimsonColor(),
                            action = order?.let { { TextButton(onClick = { onOpenBooking(it) }) { Text(tr("راجعه", "Check")) } } }
                        )
                    }
                    item(key = "home_next_spotlight", contentType = "spotlight") {
                        HomeHeroCard(
                            nextSession = upcomingBookings.firstOrNull(),
                            currency = currency,
                            nowMillis = nowMillis,
                            week = week,
                            selectedDay = selectedDay,
                            onSelectDay = { selectedDay = it },
                            onOpenSession = onOpenBooking,
                            onCreateBooking = onCreateNewBooking
                        )
                    }

                    if (allBookings.isEmpty()) {
                        item(key = "home_empty") {
                            EmptyUpcomingCallout(
                                hasSheetUrl = profile.googleSheetsUrl.isNotBlank(),
                                onOpenSettings = onOpenSettings,
                                onRefreshFromSheets = onRefreshFromSheets
                            )
                        }
                    }

                    item(key = "home_day_header", contentType = "section_header") {
                        StudioSectionHeader(
                            title = when (selectedDay) {
                                0 -> tr("النهارده", "Today")
                                1 -> tr("بكرة", "Tomorrow")
                                else -> ReceiptGenerator.formatSessionDate(week[selectedDay].startMillis)
                            },
                            actionLabel = if (daySessions.isNotEmpty()) tr("ابعت الجدول للفريق", "Send to the team") else null,
                            onAction = if (daySessions.isNotEmpty()) {
                                {
                                    shareStudioText(
                                        context,
                                        DayScheduleText.build(allBookings, week[selectedDay].startMillis) { email ->
                                            memberNames[email.lowercase()].orEmpty().ifBlank { email.substringBefore('@') }
                                        }
                                    )
                                }
                            } else null,
                            actionTag = "home_send_schedule"
                        )
                    }
                    if (daySessions.isEmpty()) {
                        item(key = "home_day_empty") {
                            Text(
                                text = tr("مفيش تصوير في اليوم ده.", "No shoots on this day."),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(daySessions, key = { "day_${it.id}" }, contentType = { "upcoming_session_row" }) { booking ->
                            CompactUpcomingSessionRow(booking, currency, nowMillis) { onOpenBooking(booking) }
                        }
                    }

                    if (tasks.isNotEmpty()) {
                        item(key = "home_tasks_header", contentType = "section_header") {
                            StudioSectionHeader(title = tr("محتاج متابعة", "Needs attention"))
                        }
                        item(key = "home_tasks") { HomeTasksCard(tasks) }
                    }

                    val later = upcomingBookings.filter { b -> daySessions.none { it.id == b.id } }.take(5)
                    if (later.isNotEmpty()) {
                        item(key = "home_upcoming_header", contentType = "section_header") {
                            StudioSectionHeader(
                                title = tr("الحجوزات الجاية", "Coming up"),
                                actionLabel = tr("عرض الكل (${allBookings.size})", "View All (${allBookings.size})"),
                                onAction = onOpenAllBookings,
                                actionTag = "view_all_bookings_link"
                            )
                        }
                        items(later, key = { it.id }, contentType = { "upcoming_session_row" }) { booking ->
                            CompactUpcomingSessionRow(booking, currency, nowMillis) { onOpenBooking(booking) }
                        }
                    }

                    if (permissions.canSeeBookingMoney && monthBookings.isNotEmpty()) {
                        item(key = "home_month_header", contentType = "section_header") {
                            StudioSectionHeader(title = BookingCalendarLogic.monthName(Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.MONTH)))
                        }
                        item(key = "home_month") {
                            MonthMoneyCard(
                                collected = monthBookings.sumOf { it.depositAmount },
                                total = monthBookings.sumOf { it.totalAmount },
                                bookings = monthBookings.size,
                                currency = currency,
                                onClick = if (permissions.canSeeProfitAndExpenses) onOpenAnalytics else onOpenAllBookings
                            )
                        }
                    }

                    if (permissions.canCreateAndEditBookings) item(key = "home_shortcuts") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HomeShortcut(tr("العملاء", "Clients"), Icons.Outlined.PeopleOutline, "home_quick_clients_button", onOpenClients, Modifier.weight(1f))
                            if (permissions.canSeeProfitAndExpenses) {
                                HomeShortcut(tr("ضيف مصروف", "Add expense"), Icons.Outlined.AccountBalanceWallet, "home_quick_expense_button", onQuickAddExpense, Modifier.weight(1f))
                                HomeShortcut(tr("الأرباح", "Profit"), Icons.Outlined.Analytics, "home_quick_analytics_button", onOpenAnalytics, Modifier.weight(1f))
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun HomeShortcut(label: String, icon: ImageVector, tag: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.heightIn(min = 72.dp).testTag(tag)
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The next shoot, with the coming week as a strip of film under it. */
@Composable
private fun HomeHeroCard(
    nextSession: Booking?,
    currency: String,
    nowMillis: Long,
    week: List<WeekDay>,
    selectedDay: Int,
    onSelectDay: (Int) -> Unit,
    onOpenSession: (Booking) -> Unit,
    onCreateBooking: () -> Unit
) {
    val studioTheme = LocalStudioTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(colors = listOf(studioTheme.heroEnd, studioTheme.heroStart)))
            .testTag("next_session_spotlight_card")
    ) {
        if (nextSession != null) {
            NextSessionDetails(nextSession, currency, nowMillis, onOpenSession)
        } else {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("مفيش تصوير جاي", "No sessions coming up"), style = MaterialTheme.typography.headlineLarge, color = Color.White)
                Text(tr("أول ما تضيف حجز هيظهر هنا بميعاده ومكانه.", "New bookings show up here with their time and place."), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f))
                if (LocalStudioPermissions.current.canCreateAndEditBookings) Button(
                    onClick = onCreateBooking,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = studioTheme.heroAccent, contentColor = Color(0xFF17171A)),
                    modifier = Modifier.height(48.dp).testTag("home_new_booking_button")
                ) { Text(tr("ضيف حجز", "Add a booking"), fontWeight = FontWeight.Bold) }
            }
        }
        WeekFilmStrip(week, selectedDay, onSelectDay)
    }
}

@Composable
private fun NextSessionDetails(session: Booking, currency: String, nowMillis: Long, onOpen: (Booking) -> Unit) {
    val context = LocalContext.current
    val studioTheme = LocalStudioTheme.current
    val soft = Color.White.copy(alpha = 0.78f)
    val remaining = session.remainingAmount()
    val time = if (session.hasExplicitTime) formatArabicCompactTime(session.sessionDateMillis) else tr("الوقت لسه ما اتحددش", "No time yet")
    Column(
        Modifier.fillMaxWidth().clickable { onOpen(session) }.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatCountdownArabic(session.sessionDateMillis, nowMillis, session.hasExplicitTime), style = MaterialTheme.typography.titleMedium, color = studioTheme.heroAccent, modifier = Modifier.weight(1f))
            if (LocalStudioPermissions.current.canSeeBookingMoney) Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.14f)) {
                Text(
                    if (remaining <= 0.0) tr("مدفوع بالكامل", "Paid in full")
                    else tr("باقي ${ReceiptGenerator.formatMoney(remaining, currency)}", "${ReceiptGenerator.formatMoney(remaining, currency)} left"),
                    style = MaterialTheme.typography.labelMedium, color = Color.White,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                )
            }
        }
        Text(session.clientName, style = MaterialTheme.typography.displayMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val kind = listOf(session.occasionType, session.packageName).filter { it.isNotBlank() }.distinct().joinToString(tr("، ", ", "))
        if (kind.isNotBlank()) Text(kind, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (session.activeOnSiteSessions().isNotEmpty()) LiveOnSiteBadge(booking = session, onDarkSurface = true)
        HeroLine(Icons.Outlined.Schedule, ReceiptGenerator.formatSessionDate(session.sessionDateMillis) + tr("، ", ", ") + time)
        if (session.location.isNotBlank()) HeroLine(Icons.Outlined.LocationOn, session.location)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onOpen(session) },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = studioTheme.heroAccent, contentColor = Color(0xFF17171A)),
                modifier = Modifier.weight(1f).height(48.dp).testTag("spotlight_open_receipt_button")
            ) { Text(tr("افتح الحجز", "Open booking"), fontWeight = FontWeight.Bold, maxLines = 1) }
            val phone = session.primaryPhone()
            if (phone.isNotBlank()) {
                HeroIconButton(Icons.Outlined.Call, tr("اتصال بالعميل", "Call the client")) { ReceiptGenerator.dialClient(context, phone) }
                HeroIconButton(Icons.AutoMirrored.Outlined.Chat, tr("واتساب العميل", "WhatsApp the client")) { ReceiptGenerator.openWhatsAppDirect(context, phone, "") }
            }
            if (session.location.isNotBlank() || session.hasResolvedVenueCoordinates()) {
                HeroIconButton(Icons.Outlined.NearMe, tr("فتح الموقع على خرائط جوجل", "Open location in Google Maps"), "spotlight_open_maps_button") {
                    ReceiptGenerator.openBookingLocationInGoogleMaps(context, session)
                }
            }
        }
    }
}

@Composable
private fun HeroLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = LocalStudioTheme.current.heroAccent, modifier = Modifier.size(17.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun HeroIconButton(icon: ImageVector, label: String, tag: String = "", onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.12f), modifier = Modifier.size(48.dp).testTag(tag)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp)) }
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
            .substringBefore(" • ") // the time is already written on the line above
    }
    val timeText = remember(booking.sessionDateMillis, booking.hasExplicitTime, appLanguage) {
        if (booking.hasExplicitTime) formatArabicCompactTime(booking.sessionDateMillis) else AppLocalization.tr("طوال اليوم", "All Day")
    }
    val subtitleText = remember(booking.packageName, booking.sessionDateMillis, appLanguage) {
        "${ownDirection(booking.packageName)} • ${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)}"
    }
    val remaining = booking.remainingAmount()
    val remainingText = remember(remaining, currency, appLanguage) {
        if (remaining <= 0.0) AppLocalization.tr("مدفوع", "Paid") else ReceiptGenerator.formatMoney(remaining, currency)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable { onClick() }
            .testTag("upcoming_booking_card_${booking.id}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                        fontFamily = MoneyFontFamily,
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
                    if (LocalStudioPermissions.current.canSeeBookingMoney) Text(
                        text = remainingText,
                        fontFamily = MoneyFontFamily,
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
        shape = RoundedCornerShape(22.dp),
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
                shape = RoundedCornerShape(14.dp),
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
