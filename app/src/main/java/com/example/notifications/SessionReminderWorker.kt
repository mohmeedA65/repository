package com.example.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R

class SessionReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        SessionReminderScheduler.ensureChannel(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return Result.success()
        }

        val bookingId = inputData.getString(SessionReminderScheduler.EXTRA_BOOKING_ID) ?: "session_reminder"
        val clientName = inputData.getString(SessionReminderScheduler.EXTRA_CLIENT_NAME) ?: "عميل"
        val packageName = inputData.getString(SessionReminderScheduler.EXTRA_PACKAGE_NAME) ?: "سيشن تصوير"
        val sessionTimeText = inputData.getString(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = inputData.getString(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = inputData.getString(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            applicationContext,
            bookingId.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "اقترب موعد سيشن: $clientName"
        val bodyParts = buildList {
            add(packageName)
            if (sessionTimeText.isNotBlank()) add("الموعد: $sessionTimeText")
            if (location.isNotBlank()) add("المكان: $location")
            if (remainingText.isNotBlank()) add("المتبقي: $remainingText")
        }
        val body = bodyParts.joinToString(" • ")

        val notification = NotificationCompat.Builder(applicationContext, SessionReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(bookingId.hashCode(), notification)
        }
        return Result.success()
    }
}
