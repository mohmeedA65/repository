package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.Booking
import com.example.data.StudioLocalSnapshotCache
import com.example.notifications.SessionReminderScheduler
import com.example.ui.i18n.AppLocalization
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

object LocationGeofenceManager {
    private const val TAG = "LocationGeofenceMgr"
    const val CHANNEL_ID = "farouk_studio_location_tracking"
    const val ACTION_GEOFENCE_EVENT = "com.example.action.VENUE_GEOFENCE_EVENT"
    const val GEOFENCE_ID_PREFIX = "venue_"
    private const val GEOFENCE_PENDING_INTENT_REQUEST_CODE = 61021
    private const val NOTIFICATION_ID_BASE = 300_000
    private const val MAX_ARMED_GEOFENCES = 20

    fun geofenceRequestIdForBooking(bookingId: String): String = "$GEOFENCE_ID_PREFIX$bookingId"

    fun extractBookingIdFromRequestId(requestId: String): String =
        if (requestId.startsWith(GEOFENCE_ID_PREFIX)) {
            requestId.removePrefix(GEOFENCE_ID_PREFIX).trim()
        } else {
            requestId.trim()
        }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    AppLocalization.tr("تتبع اللوكيشن التلقائي", "Automatic Venue GPS Tracking"),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = AppLocalization.tr(
                        "إشعارات الوصول والمغادرة التلقائية لأماكن التصوير",
                        "Automatic arrival and departure notifications at photo-shoot venues"
                    )
                    enableVibration(true)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildGeofencePendingIntent(context: Context): PendingIntent {
        val appCtx = context.applicationContext ?: context
        val intent = Intent(appCtx, LocationGeofenceReceiver::class.java).apply {
            action = ACTION_GEOFENCE_EVENT
        }
        val mutabilityFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        return PendingIntent.getBroadcast(
            appCtx,
            GEOFENCE_PENDING_INTENT_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun armTodayGeofences(
        context: Context,
        bookings: List<Booking>,
        workspaceOwnerId: String,
        nowMillis: Long = System.currentTimeMillis(),
        forceReRegister: Boolean = false
    ): Int {
        val appCtx = context.applicationContext ?: context
        if (workspaceOwnerId.isBlank() ||
            !LocationTrackingPrefs.isAutoTrackingEnabled(appCtx) ||
            !LocationTrackingPrefs.hasFineLocationPermission(appCtx)
        ) {
            disarmAllGeofences(appCtx)
            return 0
        }
        if (!LocationTrackingPrefs.hasFullGeofencePermission(appCtx) ||
            !LocationTrackingPrefs.isDeviceLocationEnabled(appCtx)
        ) {
            return 0
        }

        val eligible = bookings
            .filter { LocationSessionEngine.isEligibleForTodayGeofence(it, nowMillis) }
            .sortedBy { it.sessionDateMillis }
            .take(MAX_ARMED_GEOFENCES)

        if (eligible.isEmpty()) {
            if (LocationTrackingPrefs.getArmedFingerprint(appCtx).isNotEmpty()) {
                disarmAllGeofences(appCtx)
            }
            return 0
        }

        val metaList = eligible.mapNotNull { b ->
            val lat = b.venueLat ?: return@mapNotNull null
            val lng = b.venueLng ?: return@mapNotNull null
            val radius = b.venueRadiusMeters.coerceIn(100, 2000)
            ArmedGeofenceMeta(
                bookingId = b.id,
                workspaceOwnerId = workspaceOwnerId,
                clientName = b.clientName.trim(),
                location = b.location.trim(),
                lat = lat,
                lng = lng,
                radiusMeters = radius
            )
        }
        val fingerprint = metaList.joinToString(";") {
            "${it.workspaceOwnerId}|${it.bookingId}|${it.lat}|${it.lng}|${it.radiusMeters}"
        }
        if (!forceReRegister && fingerprint == LocationTrackingPrefs.getArmedFingerprint(appCtx)) {
            return metaList.size
        }

        val geofences = metaList.map { meta ->
            Geofence.Builder()
                .setRequestId(geofenceRequestIdForBooking(meta.bookingId))
                .setCircularRegion(meta.lat, meta.lng, meta.radiusMeters.toFloat())
                .setExpirationDuration(24L * 60L * 60L * 1000L)
                .setNotificationResponsiveness(30_000)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .build()
        }

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(geofences)
            .build()

        val client = LocationServices.getGeofencingClient(appCtx)
        val pendingIntent = buildGeofencePendingIntent(appCtx)

        return try {
            runCatching { client.removeGeofences(pendingIntent).await() }
            client.addGeofences(request, pendingIntent).await()
            LocationTrackingPrefs.saveArmedGeofences(appCtx, fingerprint, metaList)
            metaList.size
        } catch (ce: CancellationException) {
            throw ce
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing location permission while arming geofences", se)
            0
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register venue geofences", e)
            0
        }
    }

    suspend fun disarmAllGeofences(context: Context) {
        val appCtx = context.applicationContext ?: context
        try {
            val client = LocationServices.getGeofencingClient(appCtx)
            client.removeGeofences(buildGeofencePendingIntent(appCtx)).await()
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Failed to remove geofences", e)
        } finally {
            LocationTrackingPrefs.clearArmedGeofences(appCtx)
        }
    }

    /**
     * Re-arms today's geofences from local snapshot cache after device reboot or date change.
     */
    suspend fun rearmGeofencesFromCache(context: Context): Int {
        val appCtx = context.applicationContext ?: context
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(appCtx) ||
            !LocationTrackingPrefs.hasFullGeofencePermission(appCtx) ||
            !LocationTrackingPrefs.isDeviceLocationEnabled(appCtx)
        ) {
            return 0
        }
        val workspaceOwnerId = LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(appCtx)
        if (workspaceOwnerId.isBlank()) return 0
        val cached = StudioLocalSnapshotCache.load(appCtx, workspaceOwnerId) ?: return 0
        val bookings = cached.bookings.orEmpty()
        return armTodayGeofences(
            context = appCtx,
            bookings = bookings,
            workspaceOwnerId = workspaceOwnerId,
            forceReRegister = true
        )
    }

    fun postArrivalNotification(
        context: Context,
        bookingId: String,
        locationName: String,
        clientName: String
    ) {
        val appCtx = context.applicationContext ?: context
        AppLocalization.load(appCtx)
        val safeLocation = locationName.ifBlank { AppLocalization.tr("موقع التصوير", "Venue") }
        val clientSuffix = if (clientName.isNotBlank()) " ($clientName)" else ""
        val title = AppLocalization.tr("وصول تلقائي للوكيشن", "Arrived at Shoot Venue")
        val body = AppLocalization.tr(
            "📍 وصلت إلى $safeLocation$clientSuffix — بدأ حساب الوقت تلقائيًا",
            "📍 Arrived at $safeLocation$clientSuffix — timer started automatically"
        )
        postNotification(appCtx, bookingId, title, body)
    }

    fun postDepartureNotification(
        context: Context,
        bookingId: String,
        locationName: String,
        totalMinutes: Long
    ) {
        val appCtx = context.applicationContext ?: context
        AppLocalization.load(appCtx)
        val safeLocation = locationName.ifBlank { AppLocalization.tr("موقع التصوير", "Venue") }
        val durationText = LocationSessionEngine.formatDurationLocalized(
            totalMinutes = totalMinutes,
            isEnglish = AppLocalization.isEnglish()
        )
        val title = AppLocalization.tr("مغادرة اللوكيشن", "Left Shoot Venue")
        val body = AppLocalization.tr(
            "✅ غادرت $safeLocation — مدة التواجد: $durationText",
            "✅ Left $safeLocation — total time on-site: $durationText"
        )
        postNotification(appCtx, bookingId, title, body)
    }

    private fun postNotification(
        context: Context,
        bookingId: String,
        title: String,
        body: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureNotificationChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
        }
        val notifId = NOTIFICATION_ID_BASE + (bookingId.hashCode() and 0x000FFFFF)
        val contentPi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(contentPi)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }
}
