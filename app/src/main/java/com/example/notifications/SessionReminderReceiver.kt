package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
        val notifId = intent.getIntExtra(
            SessionReminderScheduler.EXTRA_NOTIFICATION_ID,
            if (bookingId.isNotBlank()) SessionReminderScheduler.notificationIdForBooking(bookingId) else 0
        )
        val clientName = intent.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_NAME).orEmpty()
        val clientPhone = intent.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_PHONE).orEmpty()
        val packageName = intent.getStringExtra(SessionReminderScheduler.EXTRA_PACKAGE_NAME).orEmpty()
        val sessionTimeText = intent.getStringExtra(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = intent.getStringExtra(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = intent.getStringExtra(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()

        val work = {
            if (action == SessionReminderScheduler.ACTION_ACK_REMINDER ||
                action == SessionReminderScheduler.ACTION_DISMISS_REMINDER
            ) {
                if (notifId != 0) {
                    runCatching { NotificationManagerCompat.from(appCtx).cancel(notifId) }
                }
                if (action == SessionReminderScheduler.ACTION_ACK_REMINDER &&
                    bookingId.isNotBlank() &&
                    sessionDateMillis > 0L
                ) {
                    SessionReminderScheduler.markReminderAcknowledged(appCtx, bookingId, sessionDateMillis)
                }
            } else if (bookingId.isNotBlank()) {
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

        val pendingResult = goAsync()
        if (pendingResult == null) {
            work()
        } else {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    work()
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
