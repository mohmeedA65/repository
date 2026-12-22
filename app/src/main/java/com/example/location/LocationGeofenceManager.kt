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
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.Booking
import com.example.data.StudioLocalSnapshotCache
import com.example.notifications.SessionReminderScheduler
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

object LocationGeofenceManager {
    private const val TAG = "LocationGeofenceMgr"
    const val CHANNEL_ID = "farouk_studio_location_tracking"
    const val ACTION_GEOFENCE_EVENT = "com.example.action.VENUE_GEOFENCE_EVENT"
    const val GEOFENCE_ID_PREFIX = "venue_"
    private const val GEOFENCE_PENDING_INTENT_REQUEST_CODE = 61021
    private const val NOTIFICATION_ID_BASE = 300_000
    private const val MAX_ARMED_GEOFENCES = 20
    private const val STALE_REARM_INTERVAL_MILLIS = 6L * 60L * 60L * 1000L

    private val armMutex = Mutex()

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
    ): Int = armMutex.withLock {
        val appCtx = context.applicationContext ?: context
        if (workspaceOwnerId.isNotBlank()) {
            LocationTrackingPrefs.saveActiveWorkspaceOwnerId(appCtx, workspaceOwnerId)
        }
        if (workspaceOwnerId.isBlank()) {
            disarmAllGeofencesInternal(appCtx, GeofenceArmStatus.IDLE)
            VenueGeofenceArmScheduler.cancel(appCtx)
            return@withLock 0
        }
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(appCtx)) {
            disarmAllGeofencesInternal(appCtx, GeofenceArmStatus.DISABLED)
            VenueGeofenceArmScheduler.cancel(appCtx)
            return@withLock 0
        }
        if (!LocationTrackingPrefs.hasFineLocationPermission(appCtx)) {
            disarmAllGeofencesInternal(appCtx, GeofenceArmStatus.MISSING_FINE_PERMISSION)
            VenueGeofenceArmScheduler.cancel(appCtx)
            return@withLock 0
        }
        if (!LocationTrackingPrefs.hasFullGeofencePermission(appCtx)) {
            // Clear stale fingerprint so granting Background Location later always triggers fresh registration
            LocationTrackingPrefs.saveRuntimeStatus(
                context = appCtx,
                status = GeofenceArmStatus.MISSING_BACKGROUND_PERMISSION,
                nowMillis = nowMillis
            )
            VenueGeofenceArmScheduler.cancel(appCtx)
            return@withLock 0
        }
        if (!LocationTrackingPrefs.isDeviceLocationEnabled(appCtx)) {
            // Android clears Play Services geofences whenever GPS is turned off — never keep stale armed state
            LocationTrackingPrefs.saveRuntimeStatus(
                context = appCtx,
                status = GeofenceArmStatus.GPS_OFF,
                nowMillis = nowMillis
            )
            VenueGeofenceArmScheduler.scheduleNextArm(appCtx, bookings, nowMillis)
            return@withLock 0
        }

        val eligible = bookings
            .filter { LocationSessionEngine.isEligibleForTodayGeofence(it, nowMillis) }
            .filter { LocationSessionEngine.isAutoCheckInFor(it, com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email) }
            .sortedBy { it.sessionDateMillis }
            .take(MAX_ARMED_GEOFENCES)

        if (eligible.isEmpty()) {
            if (LocationTrackingPrefs.getArmedFingerprint(appCtx).isNotEmpty()) {
                disarmAllGeofencesInternal(appCtx, GeofenceArmStatus.NO_TODAY_VENUES)
            } else {
                LocationTrackingPrefs.saveRuntimeStatus(
                    context = appCtx,
                    status = GeofenceArmStatus.NO_TODAY_VENUES,
                    nowMillis = nowMillis
                )
            }
            VenueGeofenceArmScheduler.scheduleNextArm(appCtx, bookings, nowMillis)
            return@withLock 0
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
        if (metaList.isEmpty()) {
            disarmAllGeofencesInternal(appCtx, GeofenceArmStatus.NO_TODAY_VENUES)
            VenueGeofenceArmScheduler.scheduleNextArm(appCtx, bookings, nowMillis)
            return@withLock 0
        }

        val fingerprint = metaList.joinToString(";") {
            "${it.workspaceOwnerId}|${it.bookingId}|${it.lat}|${it.lng}|${it.radiusMeters}"
        }
        val lastArmedAt = LocationTrackingPrefs.getArmedAtMillis(appCtx)
        val isStale = lastArmedAt <= 0L || (nowMillis - lastArmedAt) >= STALE_REARM_INTERVAL_MILLIS
        val currentlyArmed = LocationTrackingPrefs.loadRuntimeSnapshot(appCtx).status == GeofenceArmStatus.ARMED
        if (!forceReRegister && !isStale && currentlyArmed && fingerprint == LocationTrackingPrefs.getArmedFingerprint(appCtx)) {
            VenueGeofenceArmScheduler.scheduleNextArm(appCtx, bookings, nowMillis)
            return@withLock metaList.size
        }

        val geofences = metaList.map { meta ->
            Geofence.Builder()
                .setRequestId(geofenceRequestIdForBooking(meta.bookingId))
                .setCircularRegion(meta.lat, meta.lng, meta.radiusMeters.toFloat())
                .setExpirationDuration(24L * 60L * 60L * 1000L)
                .setNotificationResponsiveness(15_000)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
                .build()
        }

        val request = GeofencingRequest.Builder()
            // EXIT too: registering again while already away must still end an open check-in.
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER or GeofencingRequest.INITIAL_TRIGGER_EXIT)
            .addGeofences(geofences)
            .build()

        val client = LocationServices.getGeofencingClient(appCtx)
        val pendingIntent = buildGeofencePendingIntent(appCtx)

        return@withLock try {
            runCatching { client.removeGeofences(pendingIntent).await() }
            client.addGeofences(request, pendingIntent).await()
            LocationTrackingPrefs.saveArmedGeofences(appCtx, fingerprint, metaList, nowMillis)
            VenueGeofenceArmScheduler.scheduleNextArm(appCtx, bookings, nowMillis)
            metaList.size
        } catch (ce: CancellationException) {
            throw ce
        } catch (se: SecurityException) {
            Log.w(TAG, "Missing location permission while arming geofences", se)
            LocationTrackingPrefs.saveRuntimeStatus(
                context = appCtx,
                status = GeofenceArmStatus.MISSING_BACKGROUND_PERMISSION,
                errorCode = GeofenceStatusCodes.GEOFENCE_INSUFFICIENT_LOCATION_PERMISSION,
                errorDetail = se.message.orEmpty(),
                nowMillis = nowMillis
            )
            0
        } catch (ae: ApiException) {
            Log.w(TAG, "Play Services geofence registration failed code=${ae.statusCode}", ae)
            LocationTrackingPrefs.saveRuntimeStatus(
                context = appCtx,
                status = GeofenceArmStatus.ERROR,
                errorCode = ae.statusCode,
                errorDetail = formatGeofenceApiError(ae.statusCode),
                nowMillis = nowMillis
            )
            0
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register venue geofences", e)
            LocationTrackingPrefs.saveRuntimeStatus(
                context = appCtx,
                status = GeofenceArmStatus.ERROR,
                errorCode = -1,
                errorDetail = e.localizedMessage.orEmpty(),
                nowMillis = nowMillis
            )
            0
        }
    }

    fun formatGeofenceApiError(statusCode: Int): String = when (statusCode) {
        GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE -> AppLocalization.tr(
            "خدمة النطاق الجغرافي غير متاحة — فعّل «دقة موقع Google» من إعدادات الموقع بالهاتف.",
            "Geofencing unavailable — enable Google Location Accuracy in phone Location settings."
        )
        GeofenceStatusCodes.GEOFENCE_INSUFFICIENT_LOCATION_PERMISSION -> AppLocalization.tr(
            "يلزم منح إذن الموقع «السماح طوال الوقت» ليعمل التتبع في الخلفية.",
            "\"Allow all the time\" location permission is required for background geofencing."
        )
        GeofenceStatusCodes.GEOFENCE_TOO_MANY_GEOFENCES -> AppLocalization.tr(
            "تم تجاوز الحد الأقصى للنطاقات الجغرافية على الهاتف.",
            "Device geofence limit reached."
        )
        else -> AppLocalization.tr(
            "تعذر تفعيل النطاق الجغرافي (رمز $statusCode) — تأكد من خدمات Google Play والموقع.",
            "Failed to register geofence (code $statusCode) — check Google Play Services & GPS."
        )
    }

    suspend fun disarmAllGeofences(context: Context) {
        armMutex.withLock {
            val appCtx = context.applicationContext ?: context
            disarmAllGeofencesInternal(appCtx, GeofenceArmStatus.DISABLED)
            VenueGeofenceArmScheduler.cancel(appCtx)
        }
    }

    private suspend fun disarmAllGeofencesInternal(context: Context, nextStatus: GeofenceArmStatus) {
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
            LocationTrackingPrefs.saveRuntimeStatus(appCtx, nextStatus)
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
        val overlay = LocationTrackingPrefs.loadLocalOverlay(appCtx, workspaceOwnerId)
        val bookings = LocationTrackingPrefs.applyLocalOverlay(cached.bookings.orEmpty(), overlay)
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
        totalMinutes: Long,
        leftAtMillis: Long,
        needsReview: Boolean = false
    ) {
        val appCtx = context.applicationContext ?: context
        AppLocalization.load(appCtx)
        val safeLocation = locationName.ifBlank { AppLocalization.tr("موقع التصوير", "Venue") }
        val durationText = LocationSessionEngine.formatDurationLocalized(
            totalMinutes = totalMinutes,
            isEnglish = AppLocalization.isEnglish()
        )
        val leftAt = ReceiptGenerator.formatSessionTime(leftAtMillis)
        val title = AppLocalization.tr("مغادرة اللوكيشن", "Left Shoot Venue")
        val body = if (needsReview) {
            AppLocalization.tr(
                "غادرت $safeLocation، واتسجل الخروج $leftAt. الموبايل كان موقف التطبيق، فراجع وقت الخروج من الأوردر.",
                "Left $safeLocation, recorded at $leftAt. The phone had stopped the app, so check the leaving time in the order."
            )
        } else {
            AppLocalization.tr(
                "✅ غادرت $safeLocation الساعة $leftAt — مدة التواجد: $durationText",
                "✅ Left $safeLocation at $leftAt — total time on-site: $durationText"
            )
        }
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

/**
 * Schedules a zero-network, battery-friendly WorkManager trigger at 00:05 AM on the next shoot day
 * so today's venue geofences arm automatically even if the user never opens the app and has no widget.
 */
object VenueGeofenceArmScheduler {
    const val UNIQUE_WORK_NAME = "farouk_daily_venue_geofence_arm"

    fun scheduleNextArm(
        context: Context,
        bookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val appCtx = context.applicationContext ?: context
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(appCtx) ||
            !LocationTrackingPrefs.hasFullGeofencePermission(appCtx)
        ) {
            cancel(appCtx)
            return
        }
        val delayMillis = LocationSessionEngine.computeNextGeofenceArmDelayMillis(bookings, nowMillis)
        if (delayMillis == null) {
            cancel(appCtx)
            return
        }
        val req = OneTimeWorkRequestBuilder<VenueGeofenceArmWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build()
        runCatching {
            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }

    fun cancel(context: Context) {
        val appCtx = context.applicationContext ?: context
        runCatching {
            WorkManager.getInstance(appCtx).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

class VenueGeofenceArmWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        LocationGeofenceManager.rearmGeofencesFromCache(applicationContext)
        if (LocationTrackingPrefs.loadPendingLocationUpdates(applicationContext).isNotEmpty()) {
            runCatching { LocationSessionSyncScheduler.enqueueDrain(applicationContext) }
        }
        return Result.success()
    }
}
