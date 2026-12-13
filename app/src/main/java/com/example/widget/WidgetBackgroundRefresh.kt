package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import com.example.location.LocationGeofenceManager
import com.example.location.LocationSessionSyncScheduler
import com.example.location.LocationTrackingPrefs
import com.example.notifications.SessionReminderScheduler
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.GoogleSheetsSyncCoordinator
import com.example.sync.GoogleSheetsSyncScheduler
import com.example.ui.i18n.AppLocalization
import com.example.update.AppUpdateCheckScheduler
import com.example.update.StudioDeviceIdentity
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

const val ACTION_REFRESH_WIDGET = "com.example.widget.ACTION_REFRESH_WIDGET"
const val ACTION_SCHEDULED_REFRESH = "com.example.widget.ACTION_SCHEDULED_REFRESH"
const val EXTRA_WIDGET_INTERNAL_TOKEN = "com.example.widget.EXTRA_INTERNAL_TOKEN"

data class WidgetBackgroundStatus(
    val lastRefreshMillis: Long = 0L,
    val lastSummary: String = "",
    val ignoringBatteryOptimizations: Boolean = false
)

object WidgetBackgroundRefreshScheduler {
    const val UNIQUE_PERIODIC_WORK = "farouk_studio_widget_auto_refresh"
    const val UNIQUE_TRANSITION_WORK = "farouk_studio_widget_transition_refresh"
    const val UNIQUE_IMMEDIATE_WORK = "farouk_studio_widget_immediate_refresh"
    const val DEFAULT_PERIODIC_INTERVAL_MINUTES = 15L
    const val MIN_BACKGROUND_SHEETS_INTERVAL_MILLIS = 15L * 60L * 1000L

    const val KEY_WORKSPACE_OWNER_ID = "workspace_owner_id"
    const val KEY_FORCE_SHEETS_SYNC = "force_sheets_sync"

    private const val PREFS_NAME = "farouk_widget_bg_refresh_prefs"
    private const val KEY_SAVED_OWNER_ID = "saved_workspace_owner_id"
    private const val KEY_LAST_REFRESH_MILLIS = "last_refresh_millis"
    private const val KEY_LAST_REFRESH_SUMMARY = "last_refresh_summary"
    private const val ALARM_REQUEST_CODE = 774201

    fun buildPeriodicRefreshRequest(
        workspaceOwnerId: String? = null,
        intervalMinutes: Long = DEFAULT_PERIODIC_INTERVAL_MINUTES
    ): PeriodicWorkRequest {
        val clampedMinutes = intervalMinutes.coerceIn(15L, 120L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()
        val input = Data.Builder()
            .putString(KEY_WORKSPACE_OWNER_ID, workspaceOwnerId?.trim().orEmpty())
            .putBoolean(KEY_FORCE_SHEETS_SYNC, false)
            .build()
        return PeriodicWorkRequestBuilder<StudioBackgroundWidgetWorker>(
            clampedMinutes, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5L, TimeUnit.MINUTES)
            .addTag(UNIQUE_PERIODIC_WORK)
            .build()
    }

    fun buildTransitionRefreshRequest(
        delayMillis: Long,
        workspaceOwnerId: String? = null
    ): OneTimeWorkRequest {
        val safeDelay = delayMillis.coerceAtLeast(15_000L)
        val input = Data.Builder()
            .putString(KEY_WORKSPACE_OWNER_ID, workspaceOwnerId?.trim().orEmpty())
            .putBoolean(KEY_FORCE_SHEETS_SYNC, false)
            .build()
        return OneTimeWorkRequestBuilder<StudioBackgroundWidgetWorker>()
            .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
            .setInputData(input)
            .addTag(UNIQUE_TRANSITION_WORK)
            .build()
    }

    fun buildImmediateRefreshRequest(
        forceSheetsSync: Boolean = true,
        workspaceOwnerId: String? = null
    ): OneTimeWorkRequest {
        val input = Data.Builder()
            .putString(KEY_WORKSPACE_OWNER_ID, workspaceOwnerId?.trim().orEmpty())
            .putBoolean(KEY_FORCE_SHEETS_SYNC, forceSheetsSync)
            .build()
        return OneTimeWorkRequestBuilder<StudioBackgroundWidgetWorker>()
            .setInputData(input)
            .addTag(UNIQUE_IMMEDIATE_WORK)
            .build()
    }

    fun saveWorkspaceOwnerId(context: Context, workspaceOwnerId: String?) {
        val clean = workspaceOwnerId?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SAVED_OWNER_ID, clean)
                .apply()
        }
    }

    fun loadSavedWorkspaceOwnerId(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_OWNER_ID, "")
            .orEmpty()
            .trim()
    }

    fun recordRefreshResult(
        context: Context,
        summary: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_REFRESH_MILLIS, nowMillis)
            .putString(KEY_LAST_REFRESH_SUMMARY, summary.take(240))
            .apply()
    }

    fun loadStatus(context: Context): WidgetBackgroundStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return WidgetBackgroundStatus(
            lastRefreshMillis = prefs.getLong(KEY_LAST_REFRESH_MILLIS, 0L),
            lastSummary = prefs.getString(KEY_LAST_REFRESH_SUMMARY, "").orEmpty(),
            ignoringBatteryOptimizations = isIgnoringBatteryOptimizations(context)
        )
    }

    fun schedulePeriodicRefresh(
        context: Context,
        workspaceOwnerId: String? = null
    ) {
        val appContext = context.applicationContext ?: context
        val previousOwner = loadSavedWorkspaceOwnerId(appContext)
        val effectiveOwner = workspaceOwnerId?.trim().orEmpty().ifBlank { previousOwner }
        if (effectiveOwner.isNotBlank()) {
            saveWorkspaceOwnerId(appContext, effectiveOwner)
        }
        val request = buildPeriodicRefreshRequest(workspaceOwnerId = effectiveOwner)
        val policy = if (effectiveOwner.isNotBlank() && effectiveOwner != previousOwner) {
            ExistingPeriodicWorkPolicy.UPDATE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }
        runCatching {
            WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                policy,
                request
            )
        }
    }

    fun scheduleNextTransitionRefresh(
        context: Context,
        triggerAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        workspaceOwnerId: String? = null
    ) {
        val appContext = context.applicationContext ?: context
        val effectiveOwner = workspaceOwnerId?.trim().orEmpty().ifBlank { loadSavedWorkspaceOwnerId(appContext) }
        val delayMillis = (triggerAtMillis - nowMillis).coerceAtLeast(60_000L)
        val workRequest = buildTransitionRefreshRequest(delayMillis, effectiveOwner)
        runCatching {
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                UNIQUE_TRANSITION_WORK,
                ExistingWorkPolicy.REPLACE,
                workRequest
            )
        }
        runCatching {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return@runCatching
            val pi = buildScheduledAlarmPendingIntent(appContext)
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                nowMillis + delayMillis,
                pi
            )
        }
    }

    fun enqueueImmediateRefresh(
        context: Context,
        forceSheetsSync: Boolean = true,
        workspaceOwnerId: String? = null
    ) {
        val appContext = context.applicationContext ?: context
        val effectiveOwner = workspaceOwnerId?.trim().orEmpty().ifBlank { loadSavedWorkspaceOwnerId(appContext) }
        val request = buildImmediateRefreshRequest(
            forceSheetsSync = forceSheetsSync,
            workspaceOwnerId = effectiveOwner
        )
        runCatching {
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                UNIQUE_IMMEDIATE_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun cancelTransitionAlarm(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching {
            val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return@runCatching
            alarmManager.cancel(buildScheduledAlarmPendingIntent(appContext))
        }
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_TRANSITION_WORK)
        }
    }

    fun cancelAll(context: Context) {
        val appContext = context.applicationContext ?: context
        cancelTransitionAlarm(appContext)
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_IMMEDIATE_WORK)
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SAVED_OWNER_ID)
            .apply()
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        if (!isIgnoringBatteryOptimizations(context)) {
            val directIntent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(directIntent); true }.getOrDefault(false)) {
                return true
            }
        }
        val appDetailsIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(appDetailsIntent); true }.getOrDefault(false)) {
            return true
        }
        val listIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(listIntent); true }.getOrDefault(false)
    }

    private fun buildScheduledAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, NextSessionWidgetProvider::class.java).apply {
            action = ACTION_SCHEDULED_REFRESH
            putExtra(EXTRA_WIDGET_INTERNAL_TOKEN, StudioDeviceIdentity.getOrCreateInternalIntentToken(context))
        }
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class StudioBackgroundWidgetWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        AppLocalization.load(applicationContext)
        val nowMillis = System.currentTimeMillis()
        val forceSheetsSync = inputData.getBoolean(WidgetBackgroundRefreshScheduler.KEY_FORCE_SHEETS_SYNC, false)

        val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (signedInUid == null) {
            NextSessionWidgetUpdater.pushUpdates(applicationContext, nowMillis, reloadFromCache = false)
            return Result.success()
        }

        // Stop burning Firestore read quota 24/7 when no home-screen widget is installed
        if (!forceSheetsSync && !NextSessionWidgetUpdater.hasInstalledWidgets(applicationContext)) {
            WidgetBackgroundRefreshScheduler.cancelAll(applicationContext)
            return Result.success()
        }

        // Always prefer active shared workspace over stale WorkManager inputData
        val workspaceOwnerId = StudioLocalSnapshotCache.loadSharedWorkspace(applicationContext, signedInUid)
            ?.ownerUid
            ?.takeIf { it.isNotBlank() }
            ?: inputData.getString(WidgetBackgroundRefreshScheduler.KEY_WORKSPACE_OWNER_ID)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            ?: WidgetBackgroundRefreshScheduler.loadSavedWorkspaceOwnerId(applicationContext)
                .takeIf { it.isNotBlank() }
            ?: signedInUid

        WidgetBackgroundRefreshScheduler.saveWorkspaceOwnerId(applicationContext, workspaceOwnerId)

        val cached = StudioLocalSnapshotCache.load(applicationContext, workspaceOwnerId)
        var finalBookings: List<Booking> = cached?.bookings.orEmpty()
        var effectiveProfile: StudioProfile = cached?.profile ?: StudioProfile(userId = workspaceOwnerId)
        var syncedFromCloud = false
        var autoCompletedCount = 0

        if (GoogleSheetsSyncClient.isNetworkAvailable(applicationContext)) {
            try {
                val databaseId = applicationContext.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val repository = StudioRepository(db, workspaceOwnerId = workspaceOwnerId)

                val profileRef = db.collection("users").document(workspaceOwnerId)
                    .collection("settings").document("studio")
                val profileSnap = runCatching { profileRef.get(Source.SERVER).await() }
                    .getOrElse { profileRef.get().await() }
                val storedProfile = profileSnap.toObject(
                    StudioProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (storedProfile != null) {
                    effectiveProfile = storedProfile
                }

                val endpointUrl = effectiveProfile.googleSheetsUrl.trim()
                val bgSheetsEnabled = GoogleSheetsSyncScheduler.isBackgroundSyncEnabled(applicationContext)
                val lastSheetSync = if (GoogleSheetsSyncClient.isValidAppsScriptUrl(endpointUrl)) {
                    StudioLocalSnapshotCache.getLastSheetSyncMillis(applicationContext, workspaceOwnerId, endpointUrl)
                } else {
                    0L
                }
                val shouldRunSheetsSync = GoogleSheetsSyncClient.isValidAppsScriptUrl(endpointUrl) &&
                    (forceSheetsSync || (bgSheetsEnabled && (nowMillis - lastSheetSync) >= WidgetBackgroundRefreshScheduler.MIN_BACKGROUND_SHEETS_INTERVAL_MILLIS))

                val bookingsCol = db.collection("users").document(workspaceOwnerId).collection("bookings")
                // When we don't need a full Sheets sync, query ONLY active bookings to cut Firestore reads by >85%.
                val bookingsSnap = if (shouldRunSheetsSync) {
                    runCatching { bookingsCol.get(Source.SERVER).await() }
                        .getOrElse { bookingsCol.get().await() }
                } else {
                    val activeQuery = bookingsCol.whereIn(
                        "status",
                        listOf(
                            BookingStatus.PENDING.name,
                            BookingStatus.CONFIRMED.name,
                            BookingStatus.IN_PROGRESS.name
                        )
                    )
                    runCatching { activeQuery.get(Source.SERVER).await() }
                        .getOrElse { activeQuery.get().await() }
                }
                var cloudBookings = bookingsSnap.toObjects(
                    Booking::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                syncedFromCloud = true

                if (shouldRunSheetsSync) {
                    val report = GoogleSheetsSyncCoordinator.syncWorkspace(
                        context = applicationContext,
                        workspaceOwnerId = workspaceOwnerId,
                        repository = repository,
                        syncClient = GoogleSheetsSyncClient(),
                        profile = effectiveProfile,
                        initialBookings = cloudBookings,
                        nowMillis = nowMillis
                    )
                    autoCompletedCount = report.autoCompletedCount
                    cloudBookings = if (report.pushedCount > 0 || report.pulledImportedCount > 0 || report.pulledUpdatedCount > 0) {
                        bookingsCol.get().await().toObjects(
                            Booking::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        report.updatedBookings
                    }
                    finalBookings = cloudBookings
                    StudioLocalSnapshotCache.saveBookingsAndProfile(
                        context = applicationContext,
                        workspaceOwnerId = workspaceOwnerId,
                        bookings = finalBookings,
                        profile = effectiveProfile
                    )
                } else {
                    // Auto-complete past active bookings while respecting manually reopened IDs
                    val reopenedIds = StudioLocalSnapshotCache.loadReopenedBookingIds(
                        applicationContext,
                        workspaceOwnerId
                    )
                    val pastToComplete = BookingAutoLifecycleLogic.findPastActiveBookingsToComplete(
                        bookings = cloudBookings,
                        nowMillis = nowMillis,
                        excludedBookingIds = reopenedIds
                    )
                    if (pastToComplete.isNotEmpty()) {
                        val pastIds = pastToComplete.map { it.id }
                        val hasSheets = GoogleSheetsSyncClient.isValidAppsScriptUrl(endpointUrl)
                        if (repository.autoCompletePastBookings(pastIds, markPendingSync = hasSheets).isSuccess) {
                            val pastIdSet = pastIds.toSet()
                            autoCompletedCount = pastIds.size
                            cloudBookings = cloudBookings.map { b ->
                                if (b.id in pastIdSet) {
                                    b.copy(status = BookingStatus.COMPLETED.name, pendingSync = hasSheets, syncedToSheet = false)
                                } else {
                                    b
                                }
                            }
                        }
                    }
                    // Merge active cloud bookings with cached completed/cancelled history so full local cache stays intact
                    val activeById = cloudBookings.associateBy { it.id }
                    val preservedInactive = finalBookings.filter { it.id !in activeById && !it.statusEnum().isEditable }
                    finalBookings = (cloudBookings + preservedInactive)
                        .distinctBy { it.id }
                        .sortedBy { it.sessionDateMillis }
                    StudioLocalSnapshotCache.saveBookingsAndProfile(
                        context = applicationContext,
                        workspaceOwnerId = workspaceOwnerId,
                        bookings = finalBookings,
                        profile = effectiveProfile
                    )
                }

                // Also inspect workspace sync_state/live for owner-broadcast app updates
                // while we already have an active cloud session (1 lightweight doc read).
                runCatching {
                    AppUpdateCheckScheduler.checkAndNotifyBackgroundUpdate(
                        context = applicationContext,
                        db = db,
                        workspaceOwnerId = workspaceOwnerId,
                        allowGitHubCheck = false,
                        nowMillis = nowMillis
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    // Revoked shared-workspace member: immediately wipe stale confidential cache & widget
                    StudioLocalSnapshotCache.clearWorkspaceSnapshot(applicationContext, workspaceOwnerId)
                    if (workspaceOwnerId != signedInUid) {
                        StudioLocalSnapshotCache.saveSharedWorkspace(applicationContext, signedInUid, null)
                    }
                    NextSessionWidgetUpdater.clearOnSignOut(applicationContext)
                    return Result.success()
                }
                Log.w(TAG, "Background widget Firestore error fell back to local cache", e)
            } catch (e: Exception) {
                Log.w(TAG, "Background widget cloud sync fell back to local cache", e)
            }
        }

        val currency = effectiveProfile.currency.ifBlank { "ج.م" }
        runCatching {
            SessionReminderScheduler.syncReminders(applicationContext, finalBookings, currency, nowMillis)
        }
        runCatching {
            val overlay = LocationTrackingPrefs.loadLocalOverlay(applicationContext, workspaceOwnerId)
            val mergedBookings = LocationTrackingPrefs.applyLocalOverlay(finalBookings, overlay)
            LocationGeofenceManager.armTodayGeofences(
                context = applicationContext,
                bookings = mergedBookings,
                workspaceOwnerId = workspaceOwnerId,
                nowMillis = nowMillis
            )
        }
        if (LocationTrackingPrefs.loadPendingLocationUpdates(applicationContext).isNotEmpty()) {
            runCatching { LocationSessionSyncScheduler.enqueueDrain(applicationContext) }
        }
        NextSessionWidgetUpdater.updateFromBookings(
            context = applicationContext,
            bookings = finalBookings,
            studioName = effectiveProfile.studioName,
            currency = currency,
            nowMillis = nowMillis,
            lastSyncedAtMillis = nowMillis,
            workspaceOwnerId = workspaceOwnerId
        )

        val summary = when {
            autoCompletedCount > 0 -> AppLocalization.tr(
                "تم تحديث الويدجت وإكمال $autoCompletedCount أوردر منتهٍ تلقائياً ✓",
                "Widget refreshed & auto-completed $autoCompletedCount past order(s) ✓"
            )
            syncedFromCloud -> AppLocalization.tr(
                "تم التحديث السحابي التلقائي بنجاح ✓",
                "Cloud background refresh succeeded ✓"
            )
            else -> AppLocalization.tr(
                "تم التحديث من النسخة المحلية (بدون إنترنت)",
                "Refreshed from local cache (offline)"
            )
        }
        WidgetBackgroundRefreshScheduler.recordRefreshResult(applicationContext, summary, nowMillis)
        return Result.success()
    }

    private companion object {
        const val TAG = "WidgetBgWorker"
    }
}

class WidgetBootAndTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_DATE_CHANGED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val appCtx = context.applicationContext ?: context
            val pendingResult = goAsync()
            val syncWork = {
                AppLocalization.load(appCtx)
                runCatching { SessionReminderScheduler.rescheduleRemindersFromCache(appCtx) }
                if (NextSessionWidgetUpdater.hasInstalledWidgets(appCtx)) {
                    NextSessionWidgetUpdater.pushUpdates(appCtx)
                    WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(appCtx)
                    WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(appCtx, forceSheetsSync = false)
                }
                if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    runCatching {
                        StudioDeviceIdentity.clearPendingDownloadedApk(appCtx)
                        java.io.File(appCtx.cacheDir, "updates").listFiles()?.forEach { file ->
                            runCatching { file.delete() }
                        }
                    }
                }
                if (LocationTrackingPrefs.loadPendingLocationUpdates(appCtx).isNotEmpty()) {
                    runCatching { LocationSessionSyncScheduler.enqueueDrain(appCtx) }
                }
                runCatching { AppUpdateCheckScheduler.schedulePeriodicCheck(appCtx) }
            }
            if (pendingResult == null) {
                syncWork()
            } else {
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        syncWork()
                        runCatching { LocationGeofenceManager.rearmGeofencesFromCache(appCtx) }
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }
}
