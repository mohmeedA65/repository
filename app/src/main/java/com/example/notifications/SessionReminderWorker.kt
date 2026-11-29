package com.example.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.receipt.ReceiptGenerator

class SessionReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"

        internal fun buildNotificationCallIntent(clientPhone: String): Intent? {
            val dialPhone = ReceiptGenerator.normalizeDialPhone(clientPhone)
            if (dialPhone.isBlank()) return null
            return Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialPhone")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        internal fun buildNotificationMapsIntent(context: Context, location: String): Intent? {
            val appIntent = ReceiptGenerator.buildGoogleMapsAppIntent(location) ?: return null
            val hasMapsApp = runCatching {
                context.packageManager.getPackageInfo(GOOGLE_MAPS_PACKAGE, 0)
            }.isSuccess
            val resolved = if (hasMapsApp) {
                appIntent
            } else {
                ReceiptGenerator.buildGoogleMapsWebIntent(location) ?: appIntent
            }
            return resolved.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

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
        val clientPhone = inputData.getString(SessionReminderScheduler.EXTRA_CLIENT_PHONE).orEmpty()
        val packageName = inputData.getString(SessionReminderScheduler.EXTRA_PACKAGE_NAME) ?: "سيشن تصوير"
        val sessionTimeText = inputData.getString(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = inputData.getString(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = inputData.getString(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
        }
        val baseRequestCode = bookingId.hashCode()
        val contentPendingIntent = PendingIntent.getActivity(
            applicationContext,
            baseRequestCode,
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

        val builder = NotificationCompat.Builder(applicationContext, SessionReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        buildNotificationCallIntent(clientPhone)?.let { callIntent ->
            val callPendingIntent = PendingIntent.getActivity(
                applicationContext,
                (baseRequestCode * 31) + 1,
                callIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_widget_call, "اتصال بالعميل", callPendingIntent)
        }

        buildNotificationMapsIntent(applicationContext, location)?.let { mapsIntent ->
            val mapsPendingIntent = PendingIntent.getActivity(
                applicationContext,
                (baseRequestCode * 31) + 2,
                mapsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(R.drawable.ic_widget_map, "خرائط جوجل", mapsPendingIntent)
        }

        val notification = builder.build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(baseRequestCode, notification)
        }
        return Result.success()
    }
}
