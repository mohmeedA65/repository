package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat

/**
 * AlarmManager fallback receiver that wakes cleanly even during Doze mode so near-term
 * photography session reminders are delivered on time instead of being deferred by WorkManager.
 * Also handles inline notification Acknowledge / Dismiss actions.
 */
class SessionReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val appCtx = context.applicationContext ?: context
        val action = intent.action
        val bookingId = intent.getStringExtra(SessionReminderScheduler.EXTRA_BOOKING_ID).orEmpty()
        val sessionDateMillis = intent.getLongExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, 0L)

        if (action == SessionReminderScheduler.ACTION_ACK_REMINDER ||
            action == SessionReminderScheduler.ACTION_DISMISS_REMINDER
        ) {
            val notifId = intent.getIntExtra(
                SessionReminderScheduler.EXTRA_NOTIFICATION_ID,
                if (bookingId.isNotBlank()) SessionReminderScheduler.notificationIdForBooking(bookingId) else 0
            )
            if (notifId != 0) {
                runCatching { NotificationManagerCompat.from(appCtx).cancel(notifId) }
            }
            if (action == SessionReminderScheduler.ACTION_ACK_REMINDER &&
                bookingId.isNotBlank() &&
                sessionDateMillis > 0L
            ) {
                SessionReminderScheduler.markReminderAcknowledged(appCtx, bookingId, sessionDateMillis)
            }
            return
        }

        if (bookingId.isBlank()) return
        val clientName = intent.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_NAME).orEmpty()
        val clientPhone = intent.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_PHONE).orEmpty()
        val packageName = intent.getStringExtra(SessionReminderScheduler.EXTRA_PACKAGE_NAME).orEmpty()
        val sessionTimeText = intent.getStringExtra(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = intent.getStringExtra(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = intent.getStringExtra(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()

        SessionReminderWorker.postVerifiedReminderNotification(
            context = appCtx,
            bookingId = bookingId,
            clientName = clientName,
            clientPhone = clientPhone,
            packageName = packageName,
            sessionTimeText = sessionTimeText,
            location = location,
            remainingText = remainingText,
            sessionDateMillis = sessionDateMillis
        )
    }
}
