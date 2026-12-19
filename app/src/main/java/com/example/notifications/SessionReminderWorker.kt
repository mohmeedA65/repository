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
import com.example.data.StudioLocalSnapshotCache
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import com.example.widget.WidgetBackgroundRefreshScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

class SessionReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val PAST_SESSION_CUTOFF_MILLIS = 2L * 60L * 60L * 1000L

        internal fun buildNotificationCallIntent(clientPhone: String): Intent? {
            val dialPhone = ReceiptGenerator.normalizeDialPhone(clientPhone)
            if (dialPhone.isBlank()) return null
            return Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialPhone")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        internal fun buildNotificationMapsIntent(context: Context, location: String): Intent? {
            val appIntent = ReceiptGenerator.buildGoogleMapsAppIntent(location) ?: return null
            val pm = context.packageManager
            val canHandleAppIntent = runCatching {
                val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.resolveActivity(appIntent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.resolveActivity(appIntent, 0)
                }
                resolved != null
            }.getOrDefault(false)
            val resolvedIntent = if (canHandleAppIntent) {
                appIntent
            } else {
                ReceiptGenerator.buildGoogleMapsWebIntent(location) ?: appIntent
            }
            return resolvedIntent.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        internal fun postVerifiedReminderNotification(
            context: Context,
            bookingId: String,
            clientName: String,
            clientPhone: String,
            packageName: String,
            sessionTimeText: String,
            location: String,
            remainingText: String,
            sessionDateMillis: Long = 0L
        ): Boolean {
            AppLocalization.load(context)
            SessionReminderScheduler.ensureChannel(context)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }

            val nowMillis = System.currentTimeMillis()
            // Suppress phantom overdue reminders (e.g., phone was turned off past the session time)
            if (sessionDateMillis > 0L && nowMillis > sessionDateMillis + PAST_SESSION_CUTOFF_MILLIS) {
                return false
            }

            // Re-verify against latest local snapshot cache so cancelled/deleted/completed bookings never fire
            var liveClientName = clientName
            var liveClientPhone = clientPhone
            var liveLocation = location
            var liveRemainingText = remainingText
            var liveSessionMillis = sessionDateMillis
            val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()?.takeIf { it.isNotBlank() }
            val ownerId = when {
                signedInUid != null -> StudioLocalSnapshotCache.loadSharedWorkspace(context, signedInUid)
                    ?.ownerUid?.takeIf { it.isNotBlank() } ?: signedInUid
                else -> WidgetBackgroundRefreshScheduler.loadSavedWorkspaceOwnerId(context).takeIf { it.isNotBlank() }
            }
            if (ownerId != null && bookingId.isNotBlank()) {
                val cached = StudioLocalSnapshotCache.load(context, ownerId)
                val cachedBookings = cached?.bookings
                if (cachedBookings != null) {
                    val liveBooking = cachedBookings.firstOrNull { it.id == bookingId }
                    if (liveBooking == null) return false
                    if (!liveBooking.statusEnum().isEditable) return false
                    if (liveBooking.sessionDateMillis > 0L && nowMillis > liveBooking.sessionDateMillis + PAST_SESSION_CUTOFF_MILLIS) {
                        return false
                    }
                    liveSessionMillis = liveBooking.sessionDateMillis
                    if (liveBooking.clientName.isNotBlank()) liveClientName = liveBooking.clientName
                    if (liveBooking.primaryPhone().isNotBlank()) liveClientPhone = liveBooking.primaryPhone()
                    if (liveBooking.location.isNotBlank()) liveLocation = liveBooking.location
                    val currency = cached.profile?.currency?.ifBlank { "ج.م" } ?: "ج.م"
                    val rem = liveBooking.remainingAmount()
                    liveRemainingText = if (liveBooking.totalAmount <= 0.0) {
                        ""
                    } else if (rem > 0.0) {
                        ReceiptGenerator.formatMoney(rem, currency)
                    } else {
                        AppLocalization.tr("مدفوع بالكامل", "Paid in full")
                    }
                }
            }

            // Respect the user's "تمام، عارف" acknowledgment for this session
            if (liveSessionMillis > 0L && SessionReminderScheduler.wasReminderAcknowledged(context, bookingId, liveSessionMillis)) {
                return false
            }
            // Only one of the two triggers (WorkManager, alarm backup) may post this reminder.
            if (!SessionReminderScheduler.tryClaimReminderFire(context, bookingId, liveSessionMillis)) {
                return false
            }

            val safeName = liveClientName.ifBlank { AppLocalization.tr("عميل", "Client") }
            val safePkg = packageName.ifBlank { AppLocalization.tr("سيشن تصوير", "Photo Session") }
            val notifId = SessionReminderScheduler.notificationIdForBooking(bookingId)
            val callStyleEnabled = SessionReminderScheduler.isCallStyleAlertsEnabled(context)
            val urgencyHeadline = SessionReminderScheduler.computeOrderUrgencyHeadline(
                sessionDateMillis = liveSessionMillis,
                nowMillis = nowMillis,
                isEnglish = AppLocalization.isEnglish()
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
            }
            val contentPendingIntent = PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = if (callStyleEnabled) {
                "📞 $urgencyHeadline — $safeName"
            } else {
                AppLocalization.tr("اقترب موعد سيشن: $safeName", "Upcoming Session: $safeName")
            }
            val bodyParts = buildList {
                add(safePkg)
                if (sessionTimeText.isNotBlank()) add(AppLocalization.tr("الموعد: $sessionTimeText", "Time: $sessionTimeText"))
                if (liveLocation.isNotBlank()) add(AppLocalization.tr("المكان: $liveLocation", "Location: $liveLocation"))
                if (liveRemainingText.isNotBlank()) add(AppLocalization.tr("المتبقي: $liveRemainingText", "Balance: $liveRemainingText"))
            }
            val body = bodyParts.joinToString(" • ")

            val targetChannel = if (callStyleEnabled) {
                SessionReminderScheduler.ensureUrgentCallChannel(context)
                SessionReminderScheduler.URGENT_CALL_CHANNEL_ID
            } else {
                SessionReminderScheduler.CHANNEL_ID
            }

            val builder = NotificationCompat.Builder(context, targetChannel)
                .setSmallIcon(R.drawable.ic_stat_studio_reminder)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)

            if (callStyleEnabled) {
                val alarmIntent = Intent(context, ShootAlarmActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                    putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
                    putExtra(SessionReminderScheduler.EXTRA_CLIENT_NAME, safeName)
                    putExtra(SessionReminderScheduler.EXTRA_CLIENT_PHONE, liveClientPhone)
                    putExtra(SessionReminderScheduler.EXTRA_PACKAGE_NAME, safePkg)
                    putExtra(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT, sessionTimeText)
                    putExtra(SessionReminderScheduler.EXTRA_LOCATION, liveLocation)
                    putExtra(SessionReminderScheduler.EXTRA_REMAINING_TEXT, liveRemainingText)
                    putExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, liveSessionMillis)
                    putExtra(SessionReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                    putExtra(SessionReminderScheduler.EXTRA_URGENCY_HEADLINE, urgencyHeadline)
                }
                val fullScreenPi = PendingIntent.getActivity(
                    context,
                    notifId + 3_000_000,
                    alarmIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_CALL)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setFullScreenIntent(fullScreenPi, true)
                    .setContentIntent(fullScreenPi)

                val ackPi = PendingIntent.getBroadcast(
                    context,
                    notifId + 4_000_000,
                    Intent(context, SessionReminderReceiver::class.java).apply {
                        action = SessionReminderScheduler.ACTION_ACK_REMINDER
                        putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
                        putExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, liveSessionMillis)
                        putExtra(SessionReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(
                    R.drawable.ic_stat_studio_reminder,
                    AppLocalization.tr("تمام، عارف ✓", "Got It ✓"),
                    ackPi
                )

                val dismissPi = PendingIntent.getBroadcast(
                    context,
                    notifId + 5_000_000,
                    Intent(context, SessionReminderReceiver::class.java).apply {
                        action = SessionReminderScheduler.ACTION_DISMISS_REMINDER
                        putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
                        putExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, liveSessionMillis)
                        putExtra(SessionReminderScheduler.EXTRA_NOTIFICATION_ID, notifId)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(
                    R.drawable.ic_stat_studio_reminder,
                    AppLocalization.tr("إغلاق", "Dismiss"),
                    dismissPi
                )
            } else {
                builder
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setContentIntent(contentPendingIntent)
            }

            buildNotificationCallIntent(liveClientPhone)?.let { callIntent ->
                val callPendingIntent = PendingIntent.getActivity(
                    context,
                    notifId + 1_000_000,
                    callIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(
                    R.drawable.ic_widget_call,
                    AppLocalization.tr("اتصال بالعميل", "Call Client"),
                    callPendingIntent
                )
            }

            if (!callStyleEnabled || liveClientPhone.isBlank()) {
                buildNotificationMapsIntent(context, liveLocation)?.let { mapsIntent ->
                    val mapsPendingIntent = PendingIntent.getActivity(
                        context,
                        notifId + 2_000_000,
                        mapsIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    builder.addAction(
                        R.drawable.ic_widget_map,
                        AppLocalization.tr("خرائط جوجل", "Google Maps"),
                        mapsPendingIntent
                    )
                }
            }

            val posted = runCatching {
                NotificationManagerCompat.from(context).notify(notifId, builder.build())
                true
            }.getOrDefault(false)
            if (!posted && liveSessionMillis > 0L) {
                // Let the other trigger try again.
                SessionReminderScheduler.clearReminderFired(context, bookingId)
            }
            return posted
        }
    }

    override suspend fun doWork(): Result {
        val bookingId = inputData.getString(SessionReminderScheduler.EXTRA_BOOKING_ID) ?: "session_reminder"
        val clientName = inputData.getString(SessionReminderScheduler.EXTRA_CLIENT_NAME).orEmpty()
        val clientPhone = inputData.getString(SessionReminderScheduler.EXTRA_CLIENT_PHONE).orEmpty()
        val packageName = inputData.getString(SessionReminderScheduler.EXTRA_PACKAGE_NAME).orEmpty()
        val sessionTimeText = inputData.getString(SessionReminderScheduler.EXTRA_SESSION_TIME_TEXT).orEmpty()
        val location = inputData.getString(SessionReminderScheduler.EXTRA_LOCATION).orEmpty()
        val remainingText = inputData.getString(SessionReminderScheduler.EXTRA_REMAINING_TEXT).orEmpty()
        val sessionDateMillis = inputData.getLong(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, 0L)

        postVerifiedReminderNotification(
            context = applicationContext,
            bookingId = bookingId,
            clientName = clientName,
            clientPhone = clientPhone,
            packageName = packageName,
            sessionTimeText = sessionTimeText,
            location = location,
            remainingText = remainingText,
            sessionDateMillis = sessionDateMillis
        )
        return Result.success()
    }
}
