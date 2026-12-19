package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.MainActivity
import com.example.R
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.StudioLocalSnapshotCache
import com.example.location.LocationTrackingPrefs
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import com.example.widget.WidgetBackgroundRefreshScheduler
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

object SessionReminderScheduler {
    const val CHANNEL_ID = "farouk_studio_session_reminders"
    const val URGENT_CALL_CHANNEL_ID = "farouk_studio_urgent_shoot_call_v1"
    const val WORK_TAG_PREFIX = "session_reminder_"

    const val ACTION_ACK_REMINDER = "com.example.notifications.ACTION_ACK_REMINDER"
    const val ACTION_DISMISS_REMINDER = "com.example.notifications.ACTION_DISMISS_REMINDER"

    const val EXTRA_BOOKING_ID = "extra_booking_id"
    const val EXTRA_CLIENT_NAME = "extra_client_name"
    const val EXTRA_CLIENT_PHONE = "extra_client_phone"
    const val EXTRA_PACKAGE_NAME = "extra_package_name"
    const val EXTRA_SESSION_TIME_TEXT = "extra_session_time_text"
    const val EXTRA_LOCATION = "extra_location"
    const val EXTRA_REMAINING_TEXT = "extra_remaining_text"
    const val EXTRA_SESSION_DATE_MILLIS = "extra_session_date_millis"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    const val EXTRA_IS_TEST_ALERT = "extra_is_test_alert"
    const val EXTRA_URGENCY_HEADLINE = "extra_urgency_headline"

    private const val PREFS_NAME = "studio_reminders_prefs"
    private const val KEY_SCHEDULED_IDS = "scheduled_booking_ids"
    private const val KEY_FP_PREFIX = "fp_"
    private const val KEY_FIRED_SESSION_PREFIX = "fired_session_"
    private const val KEY_ACK_SESSION_PREFIX = "ack_session_"
    private const val KEY_CALL_STYLE_ALERTS_ENABLED = "call_style_alerts_enabled"
    private const val MAX_ALARM_LEAD_MILLIS = 7L * 24L * 60L * 60L * 1000L
    private const val NOTIFICATION_ID_BASE = 200_000
    private val SHORT_WINDOW_FALLBACK_MINUTES = longArrayOf(120L, 60L)
    private val syncLock = Any()

    fun uniqueWorkName(bookingId: String): String = "$WORK_TAG_PREFIX$bookingId"

    fun notificationIdForBooking(bookingId: String): Int =
        NOTIFICATION_ID_BASE + (bookingId.hashCode() and 0x000FFFFF)

    fun markReminderFired(context: Context, bookingId: String, sessionDateMillis: Long) {
        if (bookingId.isBlank() || sessionDateMillis <= 0L) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong("$KEY_FIRED_SESSION_PREFIX$bookingId", sessionDateMillis)
            .apply()
    }

    private val fireClaimLock = Any()

    /**
     * Claims the one reminder for this order's session. WorkManager and the AlarmManager backup
     * fire at the same moment for the same reminder; checking "already fired?" and marking it
     * afterwards let both through, so the order showed twice with the tone played twice. The
     * claim checks and marks under one lock, written synchronously, so only the first one posts.
     */
    fun tryClaimReminderFire(context: Context, bookingId: String, sessionDateMillis: Long): Boolean {
        if (bookingId.isBlank() || sessionDateMillis <= 0L) return true
        synchronized(fireClaimLock) {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getLong("$KEY_FIRED_SESSION_PREFIX$bookingId", 0L) == sessionDateMillis) return false
            prefs.edit().putLong("$KEY_FIRED_SESSION_PREFIX$bookingId", sessionDateMillis).commit()
            return true
        }
    }

    fun wasReminderFiredForSession(context: Context, bookingId: String, sessionDateMillis: Long): Boolean {
        if (bookingId.isBlank() || sessionDateMillis <= 0L) return false
        val firedAt = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong("$KEY_FIRED_SESSION_PREFIX$bookingId", 0L)
        return firedAt == sessionDateMillis
    }

    fun clearReminderFired(context: Context, bookingId: String) {
        if (bookingId.isBlank()) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove("$KEY_FIRED_SESSION_PREFIX$bookingId")
            .apply()
    }

    fun markReminderAcknowledged(context: Context, bookingId: String, sessionDateMillis: Long) {
        if (bookingId.isBlank() || sessionDateMillis <= 0L) return
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong("$KEY_ACK_SESSION_PREFIX$bookingId", sessionDateMillis)
            .putLong("$KEY_FIRED_SESSION_PREFIX$bookingId", sessionDateMillis)
            .apply()
    }

    fun wasReminderAcknowledged(context: Context, bookingId: String, sessionDateMillis: Long): Boolean {
        if (bookingId.isBlank() || sessionDateMillis <= 0L) return false
        val ackAt = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong("$KEY_ACK_SESSION_PREFIX$bookingId", 0L)
        return ackAt == sessionDateMillis
    }

    fun isCallStyleAlertsEnabled(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        return appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_CALL_STYLE_ALERTS_ENABLED, true)
    }

    fun setCallStyleAlertsEnabled(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_CALL_STYLE_ALERTS_ENABLED, enabled)
            .apply()
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val appCtx = context.applicationContext ?: context
        val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return runCatching { manager.canUseFullScreenIntent() }.getOrDefault(false)
    }

    fun openFullScreenIntentSettings(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fullScreenIntent = Intent(
                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                Uri.parse("package:${appCtx.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { appCtx.startActivity(fullScreenIntent); true }.getOrDefault(false)) {
                return true
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notifSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, appCtx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { appCtx.startActivity(notifSettings); true }.getOrDefault(false)) {
                return true
            }
        }
        val detailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${appCtx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { appCtx.startActivity(detailsIntent); true }.getOrDefault(false)
    }

    fun computeOrderUrgencyHeadline(
        sessionDateMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        isEnglish: Boolean = AppLocalization.isEnglish()
    ): String {
        if (sessionDateMillis <= 0L) {
            return if (isEnglish) "Upcoming Shoot Order!" else "عندك أوردر قادم!"
        }
        val tomorrowAnchor = BookingAutoLifecycleLogic.addLocalDays(nowMillis, 1)
        return when {
            BookingAutoLifecycleLogic.isSameLocalDay(sessionDateMillis, nowMillis) ->
                if (isEnglish) "You Have a Shoot TODAY!" else "عندك أوردر النهاردة!"
            BookingAutoLifecycleLogic.isSameLocalDay(sessionDateMillis, tomorrowAnchor) ->
                if (isEnglish) "You Have a Shoot TOMORROW!" else "عندك أوردر بكرة!"
            else ->
                if (isEnglish) "Upcoming Shoot Reminder!" else "تذكير بموعد أوردر قريب!"
        }
    }

    /**
     * Computes delay in milliseconds before firing the session reminder.
     * When the primary lead window has already passed for a near-term session (e.g. a session
     * booked 8 hours from now with a 24h lead), gracefully steps down to a shorter lead window
     * (2 hours or 1 hour before), while still returning null once <= 1 hour remains so no
     * repeating 15-second notification loop can occur.
     */
    fun computeReminderDelayMillis(
        sessionDateMillis: Long,
        reminderMinutesBefore: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (reminderMinutesBefore <= 0L || sessionDateMillis <= nowMillis) return null
        val leadMillis = reminderMinutesBefore * 60_000L
        val triggerAt = sessionDateMillis - leadMillis
        if (triggerAt > nowMillis) {
            return triggerAt - nowMillis
        }
        for (fallbackMinutes in SHORT_WINDOW_FALLBACK_MINUTES) {
            if (fallbackMinutes >= reminderMinutesBefore) continue
            val fallbackTrigger = sessionDateMillis - (fallbackMinutes * 60_000L)
            if (fallbackTrigger > nowMillis) {
                return fallbackTrigger - nowMillis
            }
        }
        return null
    }

    fun reminderFingerprint(booking: Booking, currency: String): String {
        return listOf(
            booking.sessionDateMillis.toString(),
            booking.reminderMinutesBefore.toString(),
            booking.hasExplicitTime.toString(),
            ReceiptGenerator.formatNumberLatin(booking.remainingAmount()),
            booking.location.trim(),
            booking.clientName.trim(),
            booking.primaryPhone(),
            booking.packageName.trim(),
            currency,
            AppLocalization.currentLanguage.name,
            TimeZone.getDefault().id
        ).joinToString("|")
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun ensureUrgentCallChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (manager.getNotificationChannel(URGENT_CALL_CHANNEL_ID) == null) {
                val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val channel = NotificationChannel(
                    URGENT_CALL_CHANNEL_ID,
                    AppLocalization.tr("تنبيه الأوردرات كالمكالمة", "Urgent Incoming-Call Shoot Alerts"),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = AppLocalization.tr(
                        "نافذة منبثقة فورية بملء الشاشة لتذكيرك بمواعيد التصوير",
                        "Full-screen incoming-call style popup alerts for upcoming shoots"
                    )
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 450L, 350L, 450L)
                    if (ringtoneUri != null) {
                        setSound(ringtoneUri, audioAttrs)
                    }
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun shouldScheduleReminder(
        booking: Booking,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (booking.id.isBlank()) return false
        return booking.statusEnum().isEditable &&
            booking.reminderMinutesBefore > 0L &&
            booking.sessionDateMillis > nowMillis
    }

    private fun buildReminderInputData(booking: Booking, currency: String): Data {
        val dateLocale = if (AppLocalization.isEnglish()) Locale.US else Locale.forLanguageTag("ar")
        val sessionTimeText = if (booking.hasExplicitTime) {
            SimpleDateFormat("EEE d MMM • hh:mm a", dateLocale)
                .format(Date(booking.sessionDateMillis))
        } else {
            SimpleDateFormat("EEE d MMM", dateLocale)
                .format(Date(booking.sessionDateMillis))
        }
        val remaining = booking.remainingAmount()
        val remainingText = if (booking.totalAmount <= 0.0) {
            "" // No price on this booking (or hidden from a photographer): say nothing about payment
        } else if (remaining > 0.0) {
            ReceiptGenerator.formatMoney(remaining, currency)
        } else {
            AppLocalization.tr("مدفوع بالكامل", "Paid in full")
        }

        return Data.Builder()
            .putString(EXTRA_BOOKING_ID, booking.id)
            .putString(EXTRA_CLIENT_NAME, booking.clientName)
            .putString(EXTRA_CLIENT_PHONE, booking.primaryPhone())
            .putString(EXTRA_PACKAGE_NAME, booking.packageName)
            .putString(EXTRA_SESSION_TIME_TEXT, sessionTimeText)
            .putString(EXTRA_LOCATION, booking.location)
            .putString(EXTRA_REMAINING_TEXT, remainingText)
            .putLong(EXTRA_SESSION_DATE_MILLIS, booking.sessionDateMillis)
            .build()
    }

    fun buildReminderWorkRequest(
        booking: Booking,
        currency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): OneTimeWorkRequest? {
        if (!shouldScheduleReminder(booking, nowMillis)) return null
        val delayMillis = computeReminderDelayMillis(
            sessionDateMillis = booking.sessionDateMillis,
            reminderMinutesBefore = booking.reminderMinutesBefore,
            nowMillis = nowMillis
        ) ?: return null

        val inputData = buildReminderInputData(booking, currency)

        return OneTimeWorkRequestBuilder<SessionReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(WORK_TAG_PREFIX)
            .addTag(uniqueWorkName(booking.id))
            .build()
    }

    fun syncReminders(
        context: Context,
        bookings: List<Booking>,
        currency: String,
        nowMillis: Long = System.currentTimeMillis()
    ) = synchronized(syncLock) {
        ensureChannel(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previouslyScheduled = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet())?.toMutableSet()
            ?: mutableSetOf()
        val activeIds = mutableSetOf<String>()
        val editor = prefs.edit()

        for (booking in bookings) {
            if (booking.id.isBlank()) continue
            val alreadyFired = wasReminderFiredForSession(context, booking.id, booking.sessionDateMillis)
            val delay = if (!alreadyFired && shouldScheduleReminder(booking, nowMillis)) {
                computeReminderDelayMillis(booking.sessionDateMillis, booking.reminderMinutesBefore, nowMillis)
            } else {
                null
            }

            if (delay != null) {
                val fp = reminderFingerprint(booking, currency)
                val storedFp = prefs.getString("$KEY_FP_PREFIX${booking.id}", null)
                if (storedFp != fp || booking.id !in previouslyScheduled) {
                    if (scheduleReminder(context, booking, currency, nowMillis)) {
                        editor.putString("$KEY_FP_PREFIX${booking.id}", fp)
                        activeIds.add(booking.id)
                    }
                } else {
                    activeIds.add(booking.id)
                }
            } else {
                if (booking.id in previouslyScheduled) {
                    cancelReminder(context, booking.id)
                    editor.remove("$KEY_FP_PREFIX${booking.id}")
                }
            }
        }

        // Cancel orphaned reminders for bookings deleted from Firestore
        for (oldId in previouslyScheduled) {
            if (oldId !in activeIds) {
                cancelReminder(context, oldId)
                editor.remove("$KEY_FP_PREFIX$oldId")
            }
        }

        editor.putStringSet(KEY_SCHEDULED_IDS, activeIds).apply()
    }

    fun rescheduleRemindersFromCache(context: Context, nowMillis: Long = System.currentTimeMillis()) {
        val appCtx = context.applicationContext ?: context
        val ownerId = LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(appCtx)
            .takeIf { it.isNotBlank() }
            ?: WidgetBackgroundRefreshScheduler.loadSavedWorkspaceOwnerId(appCtx).takeIf { it.isNotBlank() }
            ?: return
        val cached = StudioLocalSnapshotCache.load(appCtx, ownerId) ?: return
        val bookings = cached.bookings ?: return
        val currency = cached.profile?.currency?.ifBlank { "ج.م" } ?: "ج.م"
        // Force refresh of fingerprints on boot/time/timezone change so alarms & delays re-align
        synchronized(syncLock) {
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_SCHEDULED_IDS)
                .apply()
        }
        syncReminders(appCtx, bookings, currency, nowMillis)
    }

    private fun buildAlarmPendingIntent(
        context: Context,
        bookingId: String,
        intentBuilder: (Intent.() -> Unit)? = null
    ): PendingIntent {
        val intent = Intent(context.applicationContext, SessionReminderReceiver::class.java).apply {
            putExtra(EXTRA_BOOKING_ID, bookingId)
            intentBuilder?.invoke(this)
        }
        return PendingIntent.getBroadcast(
            context.applicationContext,
            notificationIdForBooking(bookingId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun scheduleReminder(
        context: Context,
        booking: Booking,
        currency: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (booking.id.isBlank() || booking.reminderMinutesBefore <= 0L) return false
        ensureChannel(context)

        val delayMillis = computeReminderDelayMillis(
            sessionDateMillis = booking.sessionDateMillis,
            reminderMinutesBefore = booking.reminderMinutesBefore,
            nowMillis = nowMillis
        )
        val workRequest = buildReminderWorkRequest(booking, currency, nowMillis)
        if (delayMillis == null || workRequest == null) {
            cancelReminder(context, booking.id)
            return false
        }

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(booking.id),
            ExistingWorkPolicy.REPLACE,
            workRequest
        )

        // Schedule a Doze-resilient AlarmManager backup for near-term shoots (<= 7 days)
        if (delayMillis <= MAX_ALARM_LEAD_MILLIS) {
            val triggerAtMillis = nowMillis + delayMillis
            val input = buildReminderInputData(booking, currency)
            val pi = buildAlarmPendingIntent(context, booking.id) {
                putExtra(EXTRA_CLIENT_NAME, input.getString(EXTRA_CLIENT_NAME).orEmpty())
                putExtra(EXTRA_CLIENT_PHONE, input.getString(EXTRA_CLIENT_PHONE).orEmpty())
                putExtra(EXTRA_PACKAGE_NAME, input.getString(EXTRA_PACKAGE_NAME).orEmpty())
                putExtra(EXTRA_SESSION_TIME_TEXT, input.getString(EXTRA_SESSION_TIME_TEXT).orEmpty())
                putExtra(EXTRA_LOCATION, input.getString(EXTRA_LOCATION).orEmpty())
                putExtra(EXTRA_REMAINING_TEXT, input.getString(EXTRA_REMAINING_TEXT).orEmpty())
                putExtra(EXTRA_SESSION_DATE_MILLIS, booking.sessionDateMillis)
            }
            val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            runCatching {
                am?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        }
        return true
    }

    fun cancelReminder(context: Context, bookingId: String) {
        if (bookingId.isBlank()) return
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(bookingId))
        val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        runCatching {
            am?.cancel(buildAlarmPendingIntent(context, bookingId))
        }
    }

    fun cancelAllScheduledReminders(context: Context) = synchronized(syncLock) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val scheduled = prefs.getStringSet(KEY_SCHEDULED_IDS, emptySet()).orEmpty()
        val wm = WorkManager.getInstance(context)
        val am = context.applicationContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        scheduled.forEach { bookingId ->
            if (bookingId.isNotBlank()) {
                wm.cancelUniqueWork(uniqueWorkName(bookingId))
                runCatching { am?.cancel(buildAlarmPendingIntent(context, bookingId)) }
            }
        }
        wm.cancelAllWorkByTag(WORK_TAG_PREFIX)
        prefs.edit().clear().apply()
    }

    fun scheduleSnoozeReminder(
        context: Context,
        bookingId: String,
        clientName: String,
        clientPhone: String,
        packageName: String,
        sessionTimeText: String,
        location: String,
        remainingText: String,
        sessionDateMillis: Long,
        snoozeMinutes: Long = 60L
    ) {
        if (bookingId.isBlank()) return
        val appCtx = context.applicationContext ?: context
        clearReminderFired(appCtx, bookingId)
        val delayMillis = snoozeMinutes.coerceIn(5L, 720L) * 60_000L
        val triggerAtMillis = System.currentTimeMillis() + delayMillis

        val inputData = Data.Builder()
            .putString(EXTRA_BOOKING_ID, bookingId)
            .putString(EXTRA_CLIENT_NAME, clientName)
            .putString(EXTRA_CLIENT_PHONE, clientPhone)
            .putString(EXTRA_PACKAGE_NAME, packageName)
            .putString(EXTRA_SESSION_TIME_TEXT, sessionTimeText)
            .putString(EXTRA_LOCATION, location)
            .putString(EXTRA_REMAINING_TEXT, remainingText)
            .putLong(EXTRA_SESSION_DATE_MILLIS, sessionDateMillis)
            .build()

        val workRequest = OneTimeWorkRequestBuilder<SessionReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(WORK_TAG_PREFIX)
            .addTag(uniqueWorkName(bookingId))
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            uniqueWorkName(bookingId),
            ExistingWorkPolicy.REPLACE,
            workRequest
        )

        val pi = buildAlarmPendingIntent(appCtx, bookingId) {
            putExtra(EXTRA_CLIENT_NAME, clientName)
            putExtra(EXTRA_CLIENT_PHONE, clientPhone)
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_SESSION_TIME_TEXT, sessionTimeText)
            putExtra(EXTRA_LOCATION, location)
            putExtra(EXTRA_REMAINING_TEXT, remainingText)
            putExtra(EXTRA_SESSION_DATE_MILLIS, sessionDateMillis)
        }
        val am = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        runCatching {
            am?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    fun sendTestCallStyleAlert(context: Context, studioName: String): Boolean {
        val appCtx = context.applicationContext ?: context
        ensureUrgentCallChannel(appCtx)
        val studioLabel = studioName.ifBlank { AppLocalization.tr("استوديو فاروق", "Farouk Studio") }
        val sampleHeadline = AppLocalization.tr("عندك أوردر بكرة!", "You Have a Shoot TOMORROW!")
        val sampleClient = AppLocalization.tr("عميل تجريبي • $studioLabel", "Sample Client • $studioLabel")
        val samplePackage = AppLocalization.tr("باقة الزفاف الكاملة", "Full Wedding Package")
        val sampleTime = AppLocalization.tr("غداً • 04:00 م", "Tomorrow • 04:00 PM")
        val sampleLocation = AppLocalization.tr("قصر البارون", "Baron Palace")
        val sampleRemaining = AppLocalization.tr("3,500 ج.م", "3,500 EGP")

        val alarmIntent = Intent(context, ShootAlarmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_BOOKING_ID, "test_call_alert")
            putExtra(EXTRA_CLIENT_NAME, sampleClient)
            putExtra(EXTRA_CLIENT_PHONE, "")
            putExtra(EXTRA_PACKAGE_NAME, samplePackage)
            putExtra(EXTRA_SESSION_TIME_TEXT, sampleTime)
            putExtra(EXTRA_LOCATION, sampleLocation)
            putExtra(EXTRA_REMAINING_TEXT, sampleRemaining)
            putExtra(EXTRA_SESSION_DATE_MILLIS, System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
            putExtra(EXTRA_NOTIFICATION_ID, 9902)
            putExtra(EXTRA_IS_TEST_ALERT, true)
            putExtra(EXTRA_URGENCY_HEADLINE, sampleHeadline)
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            val fullScreenPi = PendingIntent.getActivity(
                appCtx,
                9902,
                alarmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(appCtx, URGENT_CALL_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_studio_reminder)
                .setContentTitle("📞 $sampleHeadline — $sampleClient")
                .setContentText("$samplePackage • $sampleTime • $sampleLocation")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setFullScreenIntent(fullScreenPi, true)
                .setContentIntent(fullScreenPi)
                .build()
            runCatching { NotificationManagerCompat.from(appCtx).notify(9902, notif) }
        }

        return runCatching {
            context.startActivity(alarmIntent)
            true
        }.getOrDefault(false)
    }

    fun sendTestNotification(context: Context, studioName: String): Boolean {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return false

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            9901,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val studioLabel = studioName.ifBlank { AppLocalization.tr("استوديو فاروق", "Farouk Studio") }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(AppLocalization.tr("تذكير تجريبي — $studioLabel", "Test Reminder — $studioLabel"))
            .setContentText(
                AppLocalization.tr(
                    "إشعارات مواعيد السيشن مفعّلة بنجاح! ستصلك تنبيهات تلقائية قبل كل جلسة.",
                    "Session reminders are active! You will receive automatic alerts before each shoot."
                )
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    AppLocalization.tr(
                        "إشعارات مواعيد السيشن مفعّلة بنجاح! سيقوم التطبيق بتنبيهك تلقائياً قبل اقتراب موعد كل حجز مع اسم العميل والمكان والمبلغ المتبقي.",
                        "Session reminders are active! You will automatically be notified before each upcoming session with the client name, venue, and remaining balance."
                    )
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return runCatching {
            NotificationManagerCompat.from(context).notify(9901, notification)
            true
        }.getOrDefault(false)
    }
}
