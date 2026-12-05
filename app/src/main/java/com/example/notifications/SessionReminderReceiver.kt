package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * AlarmManager fallback receiver that wakes cleanly even during Doze mode so near-term
 * photography session reminders are delivered on time instead of being deferred by WorkManager.
 */
class SessionReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val bookingId = intent.getStringExtra(SessionReminderScheduler.EXTRA_BOOKING_ID) ?: return
        val clientName = intent.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_NAME).orEmpty()
        val clientPhone = intent.getStringExtra(SessionReminderScheduler.EXTRA_CLIENT_PHONE).orEmpty()
        val packageName = intent.getStringExtra(SessionReminderScheduler.EXTRA_PACKAGE_NAME).orEmpty()
        val sessionTimeText = intent.getStringExtra(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = intent.getStringExtra(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = intent.getStringExtra(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()
        val sessionDateMillis = intent.getLongExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, 0L)

        SessionReminderWorker.postVerifiedReminderNotification(
            context = context.applicationContext,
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
