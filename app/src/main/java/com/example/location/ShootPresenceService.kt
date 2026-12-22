package com.example.location

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import com.example.MainActivity
import com.example.R
import com.example.notifications.SessionReminderScheduler
import com.example.ui.i18n.AppLocalization
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the app alive from arrival until the photographer leaves the shoot, so the leaving time is
 * recorded when it happens and not when the app is next opened. Android shows its notification for
 * as long as it runs, and it stops itself once no check-in of this phone is open.
 *
 * It asks for the position once a minute from Wi-Fi and cell towers, which costs little battery,
 * and from the satellites every few minutes, because many phones and halls get nothing usable from
 * the first. It searches closely only at the start and when the phone seems to have left.
 */
class ShootPresenceService : Service() {
    private enum class Pace { SEARCHING, STEADY }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val work = Mutex()
    private lateinit var client: FusedLocationProviderClient

    private var targets: List<PresenceTarget> = emptyList()
    private var pace: Pace? = null
    private var paceSinceMillis = 0L
    private var latestStartId = 0

    private inner class FixCallback : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val fixes = result.locations.map {
                PresenceFix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else 0f, it.takenAtMillis())
            }
            scope.launch { work.withLock { fixes.sortedBy { it.atMillis }.forEach { onFix(it) } } }
        }
    }

    private val callback = FixCallback()
    private val satelliteCallback = FixCallback()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLocalization.load(this)
        client = LocationServices.getFusedLocationProviderClient(this)
        scope.launch {
            ShootPresenceRecorder.changes.drop(1).collect { work.withLock { reload() } }
        }
        scope.launch {
            while (isActive) {
                delay(TICK_MILLIS)
                work.withLock { onTick() }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        val shown = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(targets),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            )
        }.onFailure { Log.w(TAG, "Android refused the on-site service", it) }.isSuccess
        if (!shown) {
            stopSelf()
            return START_NOT_STICKY
        }
        isRunning = true
        val checkOut = intent?.action == ACTION_CHECK_OUT
        scope.launch {
            work.withLock {
                if (checkOut) {
                    val now = System.currentTimeMillis()
                    ShootPresenceRecorder.openTargets(this@ShootPresenceService).forEach {
                        ShootPresenceRecorder.recordDeparture(this@ShootPresenceService, it.workspaceOwnerId, it.bookingId, now)
                    }
                }
                reload()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        stopLocationUpdates()
        scope.cancel()
        super.onDestroy()
    }

    /** Reads the open check-ins again; with none left there is nothing to stay alive for. */
    private suspend fun reload() {
        targets = if (LocationTrackingPrefs.isAutoTrackingEnabled(this)) {
            ShootPresenceRecorder.openTargets(this)
        } else {
            emptyList()
        }
        if (targets.isEmpty()) {
            stopWatching()
            return
        }
        refreshNotification()
        val mayHaveLeft = targets.any { ShootPresenceRecorder.loadWatch(this, it.bookingId, it.session).outsideSinceMillis > 0L }
        if (pace == null) {
            startSatelliteChecks()
            setPace(Pace.SEARCHING)
        } else if (mayHaveLeft && pace == Pace.STEADY) {
            setPace(Pace.SEARCHING)
        }
    }

    private suspend fun stopWatching() = withContext(Dispatchers.Main) {
        stopLocationUpdates()
        pace = null
        // A start that arrived meanwhile keeps the service: only the last one may stop it.
        if (stopSelfResult(latestStartId)) {
            isRunning = false
            ServiceCompat.stopForeground(this@ShootPresenceService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private suspend fun onFix(fix: PresenceFix) {
        val verdicts = targets.map { ShootPresenceRecorder.applyFix(this, it, fix) }
        when {
            PresenceVerdict.LEFT in verdicts -> reload()
            PresenceVerdict.MAYBE_LEFT in verdicts -> setPace(Pace.SEARCHING)
            PresenceVerdict.INSIDE in verdicts -> setPace(Pace.STEADY)
            // A sleeping phone skips ticks, but a position always wakes it.
            else -> onTick()
        }
    }

    private suspend fun onTick() {
        if (targets.isEmpty()) return
        val now = System.currentTimeMillis()
        for (target in targets) {
            val watch = ShootPresenceRecorder.loadWatch(this, target.bookingId, target.session)
            ShootPresenceLogic.acceptUnconfirmed(watch, now)?.let {
                ShootPresenceRecorder.recordDeparture(this, target.workspaceOwnerId, target.bookingId, it)
            }
        }
        if (pace == Pace.SEARCHING && now - paceSinceMillis >= MAX_SEARCH_MILLIS) setPace(Pace.STEADY)
    }

    @SuppressLint("MissingPermission")
    private fun startSatelliteChecks() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, SATELLITE_CHECK_MILLIS)
            .setMinUpdateIntervalMillis(SATELLITE_CHECK_MILLIS / 2)
            .build()
        runCatching { client.requestLocationUpdates(request, satelliteCallback, Looper.getMainLooper()) }
            .onFailure { Log.w(TAG, "Satellite checks refused", it) }
    }

    private fun stopLocationUpdates() {
        runCatching { client.removeLocationUpdates(callback) }
        runCatching { client.removeLocationUpdates(satelliteCallback) }
    }

    @SuppressLint("MissingPermission")
    private fun setPace(next: Pace) {
        if (next == pace) return
        val request = when (next) {
            Pace.SEARCHING -> LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L)
                .setMinUpdateIntervalMillis(5_000L)
                .setDurationMillis(MAX_SEARCH_MILLIS)
            Pace.STEADY -> LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000L)
                .setMinUpdateIntervalMillis(20_000L)
        }.build()
        // The same callback replaces its earlier request.
        runCatching { client.requestLocationUpdates(request, callback, Looper.getMainLooper()) }
            .onSuccess {
                pace = next
                paceSinceMillis = System.currentTimeMillis()
            }
            .onFailure { Log.w(TAG, "Location updates refused", it) }
    }

    private fun refreshNotification() {
        runCatching {
            @SuppressLint("MissingPermission")
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(targets))
        }
    }

    private fun buildNotification(open: List<PresenceTarget>): Notification {
        ensureChannel(this)
        val first = open.firstOrNull()
        val place = first?.location?.ifBlank { first.clientName }.orEmpty()
        val title = if (place.isBlank()) {
            AppLocalization.tr("بنسجل وقت التصوير", "Recording shoot time")
        } else {
            AppLocalization.tr("أنت في التصوير: $place", "At the shoot: $place")
        }
        val text = if (LocationTrackingPrefs.isDeviceLocationEnabled(this)) {
            AppLocalization.tr("وقت الخروج هيتسجل لوحده لما تمشي", "Your leaving time is recorded when you go")
        } else {
            AppLocalization.tr("شغّل الموقع (GPS) عشان وقت الخروج يتسجل", "Turn on location so your leaving time is recorded")
        }
        val openApp = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                first?.let { putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, it.bookingId) }
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (first != null) {
            builder
                .setUsesChronometer(true)
                .setWhen(System.currentTimeMillis() - first.session.liveElapsedMillis())
                .setShowWhen(true)
                .addAction(
                    0,
                    AppLocalization.tr("أنا مشيت دلوقتي", "I left now"),
                    PendingIntent.getService(
                        this,
                        NOTIFICATION_ID + 1,
                        Intent(this, ShootPresenceService::class.java).setAction(ACTION_CHECK_OUT),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
        }
        return builder.build()
    }

    companion object {
        private const val TAG = "ShootPresenceService"
        private const val CHANNEL_ID = "farouk_studio_on_site"
        private const val NOTIFICATION_ID = 299_001
        private const val POSITION_CHECK_NOTIFICATION_ID = 299_003
        private const val ACTION_CHECK_OUT = "com.example.action.SHOOT_CHECK_OUT"
        private const val TICK_MILLIS = 60_000L
        private const val MAX_SEARCH_MILLIS = 90_000L
        private const val SATELLITE_CHECK_MILLIS = 3L * 60L * 1000L

        @Volatile
        private var isRunning = false

        /**
         * Starts watching if this phone has an open check-in. With the app closed, Android allows
         * it only after a geofence event, a restart of the phone or an app update, or when the
         * battery limits are off, and always needs "Allow all the time".
         *
         * @return true when the service is running or was started.
         */
        fun start(context: Context, appVisible: Boolean): Boolean {
            val appCtx = context.applicationContext ?: context
            if (!LocationTrackingPrefs.isAutoTrackingEnabled(appCtx) ||
                !LocationTrackingPrefs.hasFineLocationPermission(appCtx) ||
                (!appVisible && !LocationTrackingPrefs.hasBackgroundLocationPermission(appCtx))
            ) {
                return false
            }
            if (isRunning) return true
            if (ShootPresenceRecorder.openTargets(appCtx).isEmpty()) return false
            return runCatching {
                ContextCompat.startForegroundService(appCtx, Intent(appCtx, ShootPresenceService::class.java))
            }.onFailure { Log.w(TAG, "On-site service could not start now", it) }.isSuccess
        }

        /** Shown for the few seconds the background check needs the position. */
        fun positionCheckForegroundInfo(context: Context): ForegroundInfo {
            ensureChannel(context)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_studio_reminder)
                .setContentTitle(AppLocalization.tr("بنشوف لو وصلت مكان التصوير", "Checking if you are at the shoot"))
                .setSilent(true)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(POSITION_CHECK_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                ForegroundInfo(POSITION_CHECK_NOTIFICATION_ID, notification)
            }
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    AppLocalization.tr("أثناء التصوير", "During a shoot"),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = AppLocalization.tr(
                        "بيظهر وانت في مكان التصوير لحد ما وقت الخروج يتسجل",
                        "Shown while you are at a shoot, until your leaving time is recorded"
                    )
                    setShowBadge(false)
                }
            )
        }
    }
}
