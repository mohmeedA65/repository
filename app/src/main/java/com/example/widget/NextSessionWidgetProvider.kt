package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.StudioLocalSnapshotCache
import com.example.notifications.SessionReminderScheduler
import com.example.notifications.SessionReminderWorker
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import com.example.update.StudioDeviceIdentity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class NextSessionWidgetSnapshot(
    val bookingId: String = "",
    val studioName: String = "استوديو فاروق",
    val clientName: String = "",
    val packageName: String = "",
    val sessionDateMillis: Long = 0L,
    val hasExplicitTime: Boolean = true,
    val location: String = "",
    val clientPhone: String = "",
    val remainingAmount: Double = 0.0,
    val currency: String = "ج.م",
    val todaySessionsCount: Int = 0,
    val upcomingSessionsCount: Int = 0,
    val lastSyncedAtMillis: Long = 0L
) {
    val hasActiveBooking: Boolean
        get() = bookingId.isNotBlank() && clientName.isNotBlank() && sessionDateMillis > 0L
}

object NextSessionWidgetLogic {
    const val SESSION_FINISHED_GRACE_MILLIS = 2L * 60L * 60L * 1000L

    fun isBookingActiveForWidget(
        booking: Booking,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!booking.statusEnum().isEditable || booking.sessionDateMillis <= 0L) return false
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        if (booking.sessionDateMillis < todayStart) return false
        return !booking.hasExplicitTime || (booking.sessionDateMillis + SESSION_FINISHED_GRACE_MILLIS) > nowMillis
    }

    fun isSnapshotExpired(
        snapshot: NextSessionWidgetSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!snapshot.hasActiveBooking) return false
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        if (snapshot.sessionDateMillis < todayStart) return true
        return snapshot.hasExplicitTime && (snapshot.sessionDateMillis + SESSION_FINISHED_GRACE_MILLIS) <= nowMillis
    }

    fun computeNextAutoRefreshMillis(
        bookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val nextMidnight = BookingAutoLifecycleLogic.addLocalDays(todayStart, 1) + 5_000L
        var earliest = nextMidnight

        for (booking in bookings) {
            if (!booking.statusEnum().isEditable || booking.sessionDateMillis <= 0L) continue
            if (booking.hasExplicitTime) {
                val startTrigger = booking.sessionDateMillis + 5_000L
                if (startTrigger > nowMillis && startTrigger < earliest) {
                    earliest = startTrigger
                }
                val finishTrigger = booking.sessionDateMillis + SESSION_FINISHED_GRACE_MILLIS + 5_000L
                if (finishTrigger > nowMillis && finishTrigger < earliest) {
                    earliest = finishTrigger
                }
            }
        }
        return earliest.coerceAtLeast(nowMillis + 60_000L)
    }

    fun selectNextSessionSnapshot(
        bookings: List<Booking>,
        studioName: String,
        currency: String,
        nowMillis: Long = System.currentTimeMillis(),
        lastSyncedAtMillis: Long = 0L
    ): NextSessionWidgetSnapshot {
        val cleanStudio = studioName.trim().ifBlank { "استوديو فاروق" }
        val cleanCurrency = currency.trim().ifBlank { "ج.م" }
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val tomorrowStart = BookingAutoLifecycleLogic.addLocalDays(todayStart, 1)

        val upcoming = bookings
            .filter { b -> isBookingActiveForWidget(b, nowMillis) }
            .sortedBy { it.sessionDateMillis }

        val todayCount = upcoming.count { it.sessionDateMillis in todayStart until tomorrowStart }
        val next = upcoming.firstOrNull() ?: return NextSessionWidgetSnapshot(
            studioName = cleanStudio,
            currency = cleanCurrency,
            todaySessionsCount = 0,
            upcomingSessionsCount = 0,
            lastSyncedAtMillis = lastSyncedAtMillis
        )

        return NextSessionWidgetSnapshot(
            bookingId = next.id,
            studioName = cleanStudio,
            clientName = next.clientName.trim(),
            packageName = next.packageName.trim().ifBlank {
                next.occasionType.trim().ifBlank { AppLocalization.tr("جلسة تصوير", "Photo Session") }
            },
            sessionDateMillis = next.sessionDateMillis,
            hasExplicitTime = next.hasExplicitTime,
            location = next.location.trim(),
            clientPhone = next.primaryPhone(),
            // NaN marks a booking without a price (or one hidden from a photographer)
            remainingAmount = if (next.totalAmount <= 0.0) Double.NaN else next.remainingAmount(),
            currency = cleanCurrency,
            todaySessionsCount = todayCount,
            upcomingSessionsCount = upcoming.size,
            lastSyncedAtMillis = lastSyncedAtMillis
        )
    }

    fun formatBadgeLabel(
        snapshot: NextSessionWidgetSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (!snapshot.hasActiveBooking) {
            return snapshot.studioName.ifBlank { AppLocalization.tr("استوديو فاروق", "Farouk Studio") }
        }
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val sessionDayStart = BookingAutoLifecycleLogic.startOfTodayMillis(snapshot.sessionDateMillis)
        return if (sessionDayStart == todayStart) {
            if (!snapshot.hasExplicitTime) {
                AppLocalization.tr("السيشن القادم اليوم", "Next Session Today")
            } else {
                val diffMins = ((snapshot.sessionDateMillis - nowMillis) / 60_000L).toInt()
                when {
                    diffMins <= 0 -> AppLocalization.tr("السيشن القادم اليوم • في موعده", "Next Session Today • Now")
                    diffMins < 60 -> AppLocalization.tr(
                        "السيشن القادم اليوم • بعد $diffMins دقيقة",
                        "Next Session Today • In $diffMins min"
                    )
                    else -> {
                        val rawTime = SimpleDateFormat("hh:mm a", Locale.US)
                            .format(Date(snapshot.sessionDateMillis))
                        val timeText = if (AppLocalization.isEnglish()) rawTime else rawTime.replace("AM", "ص").replace("PM", "م")
                        AppLocalization.tr("السيشن القادم اليوم • $timeText", "Next Session Today • $timeText")
                    }
                }
            }
        } else {
            val countdown = BookingAutoLifecycleLogic.formatSmartCountdownArabic(
                sessionMillis = snapshot.sessionDateMillis,
                hasExplicitTime = snapshot.hasExplicitTime,
                nowMillis = nowMillis
            ).let { if (AppLocalization.isEnglish()) it else it.replace("AM", "ص").replace("PM", "م") }
            AppLocalization.tr("السيشن القادم • $countdown", "Next Session • $countdown")
        }
    }

    fun formatDateTimeLine(snapshot: NextSessionWidgetSnapshot): String {
        if (!snapshot.hasActiveBooking) return ""
        val dateText = ReceiptGenerator.formatSessionShortDate(snapshot.sessionDateMillis)
        val timeText = if (snapshot.hasExplicitTime) {
            val rawTime = SimpleDateFormat("hh:mm a", Locale.US)
                .format(Date(snapshot.sessionDateMillis))
            if (AppLocalization.isEnglish()) rawTime else rawTime.replace("AM", "ص").replace("PM", "م")
        } else {
            ""
        }
        return listOf(snapshot.packageName, dateText, timeText)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
    }

    fun formatRemainingLabel(snapshot: NextSessionWidgetSnapshot): String {
        if (!snapshot.hasActiveBooking || snapshot.remainingAmount.isNaN()) return ""
        return if (snapshot.remainingAmount <= 0.0) {
            AppLocalization.tr("مدفوع بالكامل ✓", "Paid in Full ✓")
        } else {
            val money = ReceiptGenerator.formatMoney(snapshot.remainingAmount, snapshot.currency)
            AppLocalization.tr("المتبقي: $money", "Balance: $money")
        }
    }
}

object NextSessionWidgetUpdater {
    private const val PREFS_NAME = "farouk_next_session_widget_prefs"
    private const val KEY_BOOKING_ID = "booking_id"
    private const val KEY_STUDIO_NAME = "studio_name"
    private const val KEY_CLIENT_NAME = "client_name"
    private const val KEY_PACKAGE_NAME = "package_name"
    private const val KEY_SESSION_MILLIS = "session_millis"
    private const val KEY_HAS_EXPLICIT_TIME = "has_explicit_time"
    private const val KEY_LOCATION = "location"
    private const val KEY_CLIENT_PHONE = "client_phone"
    private const val KEY_REMAINING_AMOUNT = "remaining_amount"
    private const val KEY_CURRENCY = "currency"
    private const val KEY_TODAY_COUNT = "today_count"
    private const val KEY_UPCOMING_COUNT = "upcoming_count"
    private const val KEY_LAST_SYNCED = "last_synced"

    fun saveSnapshot(context: Context, snapshot: NextSessionWidgetSnapshot) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BOOKING_ID, snapshot.bookingId)
            .putString(KEY_STUDIO_NAME, snapshot.studioName)
            .putString(KEY_CLIENT_NAME, snapshot.clientName)
            .putString(KEY_PACKAGE_NAME, snapshot.packageName)
            .putLong(KEY_SESSION_MILLIS, snapshot.sessionDateMillis)
            .putBoolean(KEY_HAS_EXPLICIT_TIME, snapshot.hasExplicitTime)
            .putString(KEY_LOCATION, snapshot.location)
            .putString(KEY_CLIENT_PHONE, snapshot.clientPhone)
            .putLong(KEY_REMAINING_AMOUNT, java.lang.Double.doubleToRawLongBits(snapshot.remainingAmount))
            .putString(KEY_CURRENCY, snapshot.currency)
            .putInt(KEY_TODAY_COUNT, snapshot.todaySessionsCount)
            .putInt(KEY_UPCOMING_COUNT, snapshot.upcomingSessionsCount)
            .putLong(KEY_LAST_SYNCED, snapshot.lastSyncedAtMillis)
            .apply()
    }

    fun loadSnapshot(context: Context): NextSessionWidgetSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val rawRemBits = prefs.getLong(KEY_REMAINING_AMOUNT, java.lang.Double.doubleToRawLongBits(0.0))
        return NextSessionWidgetSnapshot(
            bookingId = prefs.getString(KEY_BOOKING_ID, "").orEmpty(),
            studioName = prefs.getString(KEY_STUDIO_NAME, "استوديو فاروق").orEmpty().ifBlank { "استوديو فاروق" },
            clientName = prefs.getString(KEY_CLIENT_NAME, "").orEmpty(),
            packageName = prefs.getString(KEY_PACKAGE_NAME, "").orEmpty(),
            sessionDateMillis = prefs.getLong(KEY_SESSION_MILLIS, 0L),
            hasExplicitTime = prefs.getBoolean(KEY_HAS_EXPLICIT_TIME, true),
            location = prefs.getString(KEY_LOCATION, "").orEmpty(),
            clientPhone = prefs.getString(KEY_CLIENT_PHONE, "").orEmpty(),
            remainingAmount = java.lang.Double.longBitsToDouble(rawRemBits),
            currency = prefs.getString(KEY_CURRENCY, "ج.م").orEmpty().ifBlank { "ج.م" },
            todaySessionsCount = prefs.getInt(KEY_TODAY_COUNT, 0),
            upcomingSessionsCount = prefs.getInt(KEY_UPCOMING_COUNT, 0),
            lastSyncedAtMillis = prefs.getLong(KEY_LAST_SYNCED, 0L)
        )
    }

    fun updateFromBookings(
        context: Context,
        bookings: List<Booking>,
        studioName: String,
        currency: String,
        nowMillis: Long = System.currentTimeMillis(),
        lastSyncedAtMillis: Long = loadSnapshot(context).lastSyncedAtMillis,
        workspaceOwnerId: String? = null
    ) {
        val snapshot = NextSessionWidgetLogic.selectNextSessionSnapshot(
            bookings = bookings,
            studioName = studioName,
            currency = currency,
            nowMillis = nowMillis,
            lastSyncedAtMillis = lastSyncedAtMillis
        )
        saveSnapshot(context, snapshot)
        pushUpdates(context, nowMillis, reloadFromCache = false)
        val nextRefreshAt = NextSessionWidgetLogic.computeNextAutoRefreshMillis(bookings, nowMillis)
        WidgetBackgroundRefreshScheduler.scheduleNextTransitionRefresh(
            context = context,
            triggerAtMillis = nextRefreshAt,
            nowMillis = nowMillis,
            workspaceOwnerId = workspaceOwnerId
        )
    }

    fun hasInstalledWidgets(context: Context): Boolean {
        val appWidgetManager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return false
        val component = ComponentName(context, NextSessionWidgetProvider::class.java)
        val widgetIds = runCatching { appWidgetManager.getAppWidgetIds(component) }.getOrNull()
        return widgetIds != null && widgetIds.isNotEmpty()
    }

    fun clearOnSignOut(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        WidgetBackgroundRefreshScheduler.saveWorkspaceOwnerId(context, null)
        WidgetBackgroundRefreshScheduler.cancelAll(context)
        pushUpdates(context, reloadFromCache = false)
    }

    private fun resolveCacheOwnerId(context: Context): String? {
        val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (signedInUid != null) {
            val sharedOwner = StudioLocalSnapshotCache.loadSharedWorkspace(context, signedInUid)
                ?.ownerUid
                ?.takeIf { it.isNotBlank() }
            return sharedOwner ?: signedInUid
        }
        return WidgetBackgroundRefreshScheduler.loadSavedWorkspaceOwnerId(context)
            .takeIf { it.isNotBlank() }
    }

    private fun refreshSnapshotFromLocalCache(
        context: Context,
        nowMillis: Long,
        fallback: NextSessionWidgetSnapshot
    ): Pair<NextSessionWidgetSnapshot, List<Booking>>? {
        val ownerId = resolveCacheOwnerId(context) ?: return null
        val cached = StudioLocalSnapshotCache.load(context, ownerId) ?: return null
        val bookings = cached.bookings ?: return null
        val profile = cached.profile
        val freshSnapshot = NextSessionWidgetLogic.selectNextSessionSnapshot(
            bookings = bookings,
            studioName = profile?.studioName?.ifBlank { fallback.studioName } ?: fallback.studioName,
            currency = profile?.currency?.ifBlank { fallback.currency } ?: fallback.currency,
            nowMillis = nowMillis,
            lastSyncedAtMillis = fallback.lastSyncedAtMillis
        )
        return freshSnapshot to bookings
    }

    fun pushUpdates(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        reloadFromCache: Boolean = true
    ) {
        AppLocalization.load(context)
        var snapshot = loadSnapshot(context)
        var cachedBookings: List<Booking>? = null
        if (reloadFromCache) {
            val refreshed = refreshSnapshotFromLocalCache(context, nowMillis, snapshot)
            if (refreshed != null) {
                snapshot = refreshed.first
                cachedBookings = refreshed.second
                saveSnapshot(context, snapshot)
            } else if (NextSessionWidgetLogic.isSnapshotExpired(snapshot, nowMillis)) {
                snapshot = snapshot.copy(
                    bookingId = "",
                    clientName = "",
                    packageName = "",
                    sessionDateMillis = 0L,
                    location = "",
                    clientPhone = "",
                    remainingAmount = 0.0,
                    todaySessionsCount = 0,
                    upcomingSessionsCount = 0
                )
                saveSnapshot(context, snapshot)
            }
        }

        val appWidgetManager = runCatching { AppWidgetManager.getInstance(context) }.getOrNull() ?: return
        val component = ComponentName(context, NextSessionWidgetProvider::class.java)
        val widgetIds = runCatching { appWidgetManager.getAppWidgetIds(component) }.getOrNull() ?: return
        if (widgetIds.isEmpty()) return

        for (widgetId in widgetIds) {
            val views = buildRemoteViews(context, widgetId, snapshot, nowMillis)
            appWidgetManager.updateAppWidget(widgetId, views)
        }

        if (reloadFromCache && cachedBookings != null) {
            val nextRefreshAt = NextSessionWidgetLogic.computeNextAutoRefreshMillis(cachedBookings, nowMillis)
            WidgetBackgroundRefreshScheduler.scheduleNextTransitionRefresh(
                context = context,
                triggerAtMillis = nextRefreshAt,
                nowMillis = nowMillis
            )
        }
    }

    internal fun buildRemoteViews(
        context: Context,
        appWidgetId: Int,
        snapshot: NextSessionWidgetSnapshot,
        nowMillis: Long = System.currentTimeMillis()
    ): RemoteViews {
        AppLocalization.load(context)
        val views = RemoteViews(context.packageName, R.layout.widget_next_session)
        views.setTextViewText(R.id.widget_badge, NextSessionWidgetLogic.formatBadgeLabel(snapshot, nowMillis))
        views.setTextViewText(R.id.widget_btn_call_text, AppLocalization.tr("اتصال", "Call"))
        views.setTextViewText(R.id.widget_btn_maps_text, AppLocalization.tr("خرائط", "Maps"))
        views.setTextViewText(
            R.id.widget_empty_title,
            AppLocalization.tr("لا توجد جلسات قادمة مسجلة", "No upcoming sessions scheduled")
        )
        views.setTextViewText(
            R.id.widget_empty_subtitle,
            AppLocalization.tr("اضغط لفتح التطبيق وإضافة حجز جديد", "Tap to open app and add a new booking")
        )

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (snapshot.hasActiveBooking) {
                putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, snapshot.bookingId)
            }
        }
        val rootPendingIntent = PendingIntent.getActivity(
            context,
            (appWidgetId * 100) + 1,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, rootPendingIntent)

        val refreshIntent = Intent(context, NextSessionWidgetProvider::class.java).apply {
            action = ACTION_REFRESH_WIDGET
            putExtra(EXTRA_WIDGET_INTERNAL_TOKEN, StudioDeviceIdentity.getOrCreateInternalIntentToken(context))
        }
        val refreshPendingIntent = PendingIntent.getBroadcast(
            context,
            (appWidgetId * 100) + 4,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_btn_refresh, refreshPendingIntent)

        if (snapshot.hasActiveBooking) {
            views.setViewVisibility(R.id.widget_content_container, View.VISIBLE)
            views.setViewVisibility(R.id.widget_empty_container, View.GONE)

            val countText = when {
                snapshot.todaySessionsCount > 0 -> AppLocalization.tr("اليوم: ${snapshot.todaySessionsCount}", "Today: ${snapshot.todaySessionsCount}")
                snapshot.upcomingSessionsCount > 0 -> AppLocalization.tr("القادم: ${snapshot.upcomingSessionsCount}", "Upcoming: ${snapshot.upcomingSessionsCount}")
                else -> ""
            }
            views.setTextViewText(R.id.widget_today_count, countText)
            views.setViewVisibility(
                R.id.widget_today_count,
                if (countText.isNotBlank()) View.VISIBLE else View.GONE
            )

            views.setTextViewText(R.id.widget_client_name, snapshot.clientName)
            views.setTextViewText(R.id.widget_subtitle, NextSessionWidgetLogic.formatDateTimeLine(snapshot))

            if (snapshot.location.isNotBlank()) {
                views.setTextViewText(R.id.widget_location, "📍 ${snapshot.location}")
                views.setViewVisibility(R.id.widget_location, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_location, View.GONE)
            }

            views.setTextViewText(R.id.widget_remaining, NextSessionWidgetLogic.formatRemainingLabel(snapshot))

            val callIntent = SessionReminderWorker.buildNotificationCallIntent(snapshot.clientPhone)
            if (callIntent != null) {
                val callPi = PendingIntent.getActivity(
                    context,
                    (appWidgetId * 100) + 2,
                    callIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_btn_call, callPi)
                views.setViewVisibility(R.id.widget_btn_call, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_btn_call, View.GONE)
            }

            val mapsIntent = SessionReminderWorker.buildNotificationMapsIntent(context, snapshot.location)
            if (mapsIntent != null) {
                val mapsPi = PendingIntent.getActivity(
                    context,
                    (appWidgetId * 100) + 3,
                    mapsIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_btn_maps, mapsPi)
                views.setViewVisibility(R.id.widget_btn_maps, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_btn_maps, View.GONE)
            }
        } else {
            views.setViewVisibility(R.id.widget_content_container, View.GONE)
            views.setViewVisibility(R.id.widget_empty_container, View.VISIBLE)
            views.setViewVisibility(R.id.widget_today_count, View.GONE)
        }

        return views
    }
}

class NextSessionWidgetProvider : AppWidgetProvider() {
    private fun runAsyncOffMain(block: () -> Unit) {
        val pendingResult = goAsync()
        if (pendingResult == null) {
            block()
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                block()
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        val appCtx = context.applicationContext ?: context
        runAsyncOffMain {
            NextSessionWidgetUpdater.pushUpdates(appCtx)
            WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(appCtx)
            WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(appCtx, forceSheetsSync = false)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val appCtx = context.applicationContext ?: context
        runAsyncOffMain {
            NextSessionWidgetUpdater.pushUpdates(appCtx)
            WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(appCtx)
            WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(appCtx, forceSheetsSync = false)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appCtx = context.applicationContext ?: context
        val action = intent.action
        if (action != ACTION_REFRESH_WIDGET && action != ACTION_SCHEDULED_REFRESH) {
            return
        }
        if (!StudioDeviceIdentity.isValidInternalIntentToken(
                appCtx,
                intent.getStringExtra(EXTRA_WIDGET_INTERNAL_TOKEN)
            )
        ) {
            return
        }
        when (action) {
            ACTION_REFRESH_WIDGET -> {
                runAsyncOffMain {
                    NextSessionWidgetUpdater.pushUpdates(appCtx)
                    WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(appCtx)
                    WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(appCtx, forceSheetsSync = true)
                }
            }
            ACTION_SCHEDULED_REFRESH -> {
                runAsyncOffMain {
                    NextSessionWidgetUpdater.pushUpdates(appCtx)
                    WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(appCtx)
                    WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(appCtx, forceSheetsSync = false)
                }
            }
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetBackgroundRefreshScheduler.cancelAll(context)
    }
}
