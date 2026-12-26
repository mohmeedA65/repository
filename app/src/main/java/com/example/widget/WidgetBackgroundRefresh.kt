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
import com.example.data.SharedWorkspaceAccess
import com.example.data.StudioAccessChange
import com.example.data.clearStudioStateOnDevice
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentPlanner
import com.example.data.StudioAccessLinkCodec
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import com.example.data.StudioRole
import com.example.location.LocationGeofenceManager
import com.example.location.LocationSessionSyncScheduler
import com.example.location.LocationTrackingPrefs
import com.example.location.ShootPresenceRecorder
import com.example.location.ShootPresenceService
import com.example.notifications.CrewOrderNews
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
import com.google.firebase.firestore.FieldPath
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

    /** Without a widget nobody is looking at the orders every 15 minutes, so read them hourly. */
    private const val CLOUD_INTERVAL_WITHOUT_WIDGET_MILLIS = 55L * 60L * 1000L

    const val KEY_WORKSPACE_OWNER_ID = "workspace_owner_id"
    const val KEY_FORCE_SHEETS_SYNC = "force_sheets_sync"

    private const val PREFS_NAME = "farouk_widget_bg_refresh_prefs"
    private const val KEY_SAVED_OWNER_ID = "saved_workspace_owner_id"
    private const val KEY_LAST_REFRESH_MILLIS = "last_refresh_millis"
    private const val KEY_LAST_REFRESH_SUMMARY = "last_refresh_summary"
    private const val KEY_LAST_CLOUD_REFRESH_MILLIS = "last_cloud_refresh_millis"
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

    /**
     * A photographer has only a few orders to read and is told about new ones, so theirs are read
     * on every run. The admin's whole list is read that often only for the widget.
     */
    fun isCloudRefreshDue(context: Context, isPhotographer: Boolean, hasWidget: Boolean, nowMillis: Long): Boolean {
        if (isPhotographer || hasWidget) return true
        val last = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getLong(KEY_LAST_CLOUD_REFRESH_MILLIS, 0L)
        return nowMillis - last !in 0L until CLOUD_INTERVAL_WITHOUT_WIDGET_MILLIS
    }

    fun recordCloudRefresh(context: Context, nowMillis: Long) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_CLOUD_REFRESH_MILLIS, nowMillis)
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

    override suspend fun doWork(): Result = refresh(mayRestart = true)

    /** @param mayRestart whether a role change found on the way may start the run again, once. */
    private suspend fun refresh(mayRestart: Boolean): Result {
        AppLocalization.load(applicationContext)
        val nowMillis = System.currentTimeMillis()
        val forceSheetsSync = inputData.getBoolean(WidgetBackgroundRefreshScheduler.KEY_FORCE_SHEETS_SYNC, false)

        val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (signedInUid == null) {
            NextSessionWidgetUpdater.pushUpdates(applicationContext, nowMillis, reloadFromCache = false)
            return Result.success()
        }

        // Always prefer active shared workspace over stale WorkManager inputData
        val sharedAccess = StudioLocalSnapshotCache.loadSharedWorkspace(applicationContext, signedInUid)
        val isPhotographer = sharedAccess != null && StudioRole.fromStored(sharedAccess.role) == StudioRole.PHOTOGRAPHER
        val workspaceOwnerId = sharedAccess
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

        val isCloudDue = forceSheetsSync || WidgetBackgroundRefreshScheduler.isCloudRefreshDue(
            context = applicationContext,
            isPhotographer = isPhotographer,
            hasWidget = NextSessionWidgetUpdater.hasInstalledWidgets(applicationContext),
            nowMillis = nowMillis
        )
        if (isCloudDue && isPhotographer && GoogleSheetsSyncClient.isNetworkAvailable(applicationContext)) {
            try {
                val active = loadMyActiveOrders(workspaceOwnerId)
                val current = active + loadMyClosedOrders(workspaceOwnerId, noLongerActive(finalBookings, active))
                CrewOrderNews.notify(applicationContext, CrewOrderNews.changes(cached?.bookings, current, nowMillis))
                val currentIds = current.mapTo(HashSet()) { it.id }
                finalBookings = (current + finalBookings.filter { it.id !in currentIds && !it.statusEnum().isEditable })
                    .sortedBy { it.sessionDateMillis }
                StudioLocalSnapshotCache.saveBookingsAndProfile(
                    context = applicationContext,
                    workspaceOwnerId = workspaceOwnerId,
                    bookings = finalBookings,
                    profile = effectiveProfile
                )
                syncedFromCloud = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                when (applyAccessChange(e, signedInUid, workspaceOwnerId, sharedAccess?.role)) {
                    StudioAccessChange.REMOVED -> return Result.success()
                    // Again with the new role, which also replaces the old role's reminders, venue alerts and widget.
                    StudioAccessChange.ROLE_CHANGED -> if (mayRestart) return refresh(mayRestart = false)
                    StudioAccessChange.NONE -> Unit
                }
                Log.w(TAG, "Background orders refresh fell back to local cache", e)
            }
        } else if (isCloudDue && GoogleSheetsSyncClient.isNetworkAvailable(applicationContext)) {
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
                    // Open here but no longer open in the cloud: finished or cancelled on another phone, or deleted.
                    val closedElsewhere = noLongerActive(finalBookings, cloudBookings).map { it.id }.chunked(10).flatMap { ids ->
                        bookingsCol.whereIn(FieldPath.documentId(), ids).get(Source.SERVER).await()
                            .toObjects(Booking::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
                    finalBookings = (cloudBookings + closedElsewhere + preservedInactive)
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
            } catch (e: Exception) {
                when (applyAccessChange(e, signedInUid, workspaceOwnerId, sharedAccess?.role)) {
                    StudioAccessChange.REMOVED -> return Result.success()
                    // Again with the new role, which also replaces the old role's reminders, venue alerts and widget.
                    StudioAccessChange.ROLE_CHANGED -> if (mayRestart) return refresh(mayRestart = false)
                    StudioAccessChange.NONE -> Unit
                }
                Log.w(TAG, "Background widget cloud sync fell back to local cache", e)
            }
        }
        if (syncedFromCloud) WidgetBackgroundRefreshScheduler.recordCloudRefresh(applicationContext, nowMillis)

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
        try {
            ShootPresenceRecorder.checkInBackground(applicationContext) {
                try {
                    setForeground(ShootPresenceService.positionCheckForegroundInfo(applicationContext))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Allowed only with the battery limits off; without that, use the position Android gives.
                    Log.i(TAG, "Position check stays in the background", e)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Background shoot check failed", e)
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
            !isCloudDue -> AppLocalization.tr(
                "التذكيرات ومواعيد النهارده محدّثة ✓",
                "Reminders and today's shoots are up to date ✓"
            )
            else -> AppLocalization.tr(
                "تم التحديث من النسخة المحلية (بدون إنترنت)",
                "Refreshed from local cache (offline)"
            )
        }
        WidgetBackgroundRefreshScheduler.recordRefreshResult(applicationContext, summary, nowMillis)
        return Result.success()
    }

    /** The photographer's own copies of their orders: the rules keep the bookings themselves admin-only. */
    private suspend fun loadMyActiveOrders(workspaceOwnerId: String): List<Booking> {
        val email = StudioAccessLinkCodec.normalizeEmail(Firebase.auth.currentUser?.email.orEmpty())
        return firestore().collection("users").document(workspaceOwnerId).collection("assignments")
            .whereEqualTo("memberEmail", email)
            .whereIn(
                "bookingStatus",
                listOf(BookingStatus.PENDING.name, BookingStatus.CONFIRMED.name, BookingStatus.IN_PROGRESS.name)
            )
            .get(Source.SERVER).await()
            .toObjects(CrewAssignment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .map { it.toMemberBooking() }
    }

    private fun noLongerActive(known: List<Booking>, active: List<Booking>): List<Booking> {
        val activeIds = active.mapTo(HashSet()) { it.id }
        return known.filter { it.id !in activeIds && it.statusEnum().isEditable }
    }

    /** Of the orders that left the active list, those still theirs: the admin finished them, not cancelled or took them away. */
    private suspend fun loadMyClosedOrders(workspaceOwnerId: String, candidates: List<Booking>): List<Booking> {
        val email = StudioAccessLinkCodec.normalizeEmail(Firebase.auth.currentUser?.email.orEmpty())
        val copies = firestore().collection("users").document(workspaceOwnerId).collection("assignments")
        return candidates.mapNotNull { order ->
            val copy = try {
                copies.document(CrewAssignmentPlanner.assignmentId(order.id, email)).get(Source.SERVER).await()
            } catch (e: FirebaseFirestoreException) {
                // The rules refuse a copy that no longer exists.
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
                null
            }
            copy?.toObject(CrewAssignment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.toMemberBooking()
                ?.takeIf { it.statusEnum() != BookingStatus.CANCELLED }
        }
    }

    private fun firestore(): FirebaseFirestore =
        FirebaseFirestore.getInstance(applicationContext.getString(R.string.firestore_database_id))

    /**
     * A refused read asks the server what this person may do now, and removes from the phone what
     * they may no longer see. A read this role was never allowed, or an expired sign-in, is
     * refused the same way and changes nothing.
     */
    private suspend fun applyAccessChange(
        error: Exception,
        signedInUid: String,
        workspaceOwnerId: String,
        savedRole: String?
    ): StudioAccessChange {
        val refused = (error as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
        if (!refused || workspaceOwnerId == signedInUid) return StudioAccessChange.NONE
        val email = StudioAccessLinkCodec.normalizeEmail(Firebase.auth.currentUser?.email.orEmpty())
        if (email.isBlank()) return StudioAccessChange.NONE
        val access = try {
            firestore().collection("studio_access").document(email).get(Source.SERVER).await()
                .toObject(SharedWorkspaceAccess::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not tell whether this phone is still on the team", e)
            return StudioAccessChange.NONE
        }
        val change = StudioAccessChange.of(savedRole, access, workspaceOwnerId)
        when (change) {
            StudioAccessChange.REMOVED -> clearStudioStateOnDevice(applicationContext)
            StudioAccessChange.ROLE_CHANGED -> {
                StudioLocalSnapshotCache.clearWorkspaceSnapshot(applicationContext, workspaceOwnerId)
                StudioLocalSnapshotCache.saveSharedWorkspace(applicationContext, signedInUid, access)
            }
            StudioAccessChange.NONE -> Unit
        }
        Log.i(TAG, "Read refused, access change: $change")
        return change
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
                }
                // A phone that was signed out has no studio saved and nothing to refresh.
                if (WidgetBackgroundRefreshScheduler.loadSavedWorkspaceOwnerId(appCtx).isNotBlank()) {
                    WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(appCtx)
                    WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(appCtx, forceSheetsSync = false)
                }
                // Restarting the phone or updating the app in the middle of a shoot ends the on-site service.
                runCatching { ShootPresenceService.start(appCtx, appVisible = false) }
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
