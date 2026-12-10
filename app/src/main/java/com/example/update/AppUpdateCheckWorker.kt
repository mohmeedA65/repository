package com.example.update

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BuildConfig
import com.example.R
import com.example.data.StudioLocalSnapshotCache
import com.example.data.WorkspaceSyncState
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.i18n.AppLocalization
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * Lightweight background scheduler that checks Firestore `sync_state/live` (1 small doc read/hr)
 * and periodically GitHub `update-manifest.json` so phones on older app versions receive a real
 * high-priority Android notification even while the app is completely closed.
 */
object AppUpdateCheckScheduler {
    const val UNIQUE_PERIODIC_WORK = "farouk_studio_app_update_check"
    const val KEY_WORKSPACE_OWNER_ID = "workspace_owner_id"
    const val DEFAULT_INTERVAL_HOURS = 1L

    private const val PREFS_NAME = "farouk_studio_update_check_prefs"
    private const val KEY_SAVED_OWNER_ID = "saved_workspace_owner_id"

    fun saveWorkspaceOwnerId(context: Context, workspaceOwnerId: String?) {
        val clean = workspaceOwnerId?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SAVED_OWNER_ID, clean)
                .apply()
        }
    }

    fun loadSavedWorkspaceOwnerId(context: Context): String {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_OWNER_ID, "")
            .orEmpty()
            .trim()
    }

    fun buildPeriodicCheckRequest(
        workspaceOwnerId: String? = null,
        intervalHours: Long = DEFAULT_INTERVAL_HOURS
    ): PeriodicWorkRequest {
        val safeHours = intervalHours.coerceIn(1L, 12L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val input = Data.Builder()
            .putString(KEY_WORKSPACE_OWNER_ID, workspaceOwnerId?.trim().orEmpty())
            .build()
        return PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(safeHours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.MINUTES)
            .addTag(UNIQUE_PERIODIC_WORK)
            .build()
    }

    fun schedulePeriodicCheck(
        context: Context,
        workspaceOwnerId: String? = null
    ) {
        val appContext = context.applicationContext ?: context
        val previousOwner = loadSavedWorkspaceOwnerId(appContext)
        val effectiveOwner = workspaceOwnerId?.trim().orEmpty().ifBlank { previousOwner }
        if (effectiveOwner.isNotBlank()) {
            saveWorkspaceOwnerId(appContext, effectiveOwner)
        }
        val request = buildPeriodicCheckRequest(workspaceOwnerId = effectiveOwner)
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

    fun cancel(context: Context) {
        val appContext = context.applicationContext ?: context
        runCatching {
            WorkManager.getInstance(appContext).cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        }
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_SAVED_OWNER_ID)
            .apply()
    }

    /**
     * Checks `users/{workspaceOwnerId}/sync_state/live` (and optionally GitHub manifest when due)
     * and posts a deduplicated high-priority notification if a newer build is available.
     */
    suspend fun checkAndNotifyBackgroundUpdate(
        context: Context,
        db: FirebaseFirestore,
        workspaceOwnerId: String,
        allowGitHubCheck: Boolean = true,
        nowMillis: Long = System.currentTimeMillis(),
        allowPreDownload: Boolean = true
    ): Boolean {
        val appCtx = context.applicationContext ?: context
        val syncDocRef = db.collection("users").document(workspaceOwnerId)
            .collection("sync_state").document("live")
        val syncState = runCatching {
            val snap = runCatching { syncDocRef.get(Source.SERVER).await() }
                .getOrElse { syncDocRef.get().await() }
            if (snap.exists()) {
                snap.toObject(
                    WorkspaceSyncState::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else {
                null
            }
        }.getOrNull()

        val ownerUpdate = AppUpdateManager.fromWorkspaceSyncState(syncState)
        val lastGitHubCheck = StudioDeviceIdentity.getLastUpdateCheckMillis(appCtx)
        val shouldHitGitHub = allowGitHubCheck &&
            (nowMillis - lastGitHubCheck >= AppUpdateManager.AUTO_CHECK_INTERVAL_MILLIS)

        val bestUpdate = if (shouldHitGitHub) {
            StudioDeviceIdentity.setLastUpdateCheckMillis(appCtx, nowMillis)
            AppUpdateManager.fetchLatestUpdate(
                currentVersionCode = BuildConfig.VERSION_CODE,
                workspaceSyncState = syncState
            )
        } else {
            AppUpdateManager.selectNewestUpdate(
                currentVersionCode = BuildConfig.VERSION_CODE,
                candidates = listOf(ownerUpdate)
            )
        }

        if (bestUpdate == null) return false

        var isReady = AppUpdateManager.findReadyDownloadedApk(appCtx, bestUpdate.versionCode) != null
        if (!isReady &&
            allowPreDownload &&
            bestUpdate.versionCode > BuildConfig.VERSION_CODE &&
            StudioDeviceIdentity.isAutoDownloadUpdatesEnabled(appCtx)
        ) {
            isReady = AppUpdateManager.preDownloadUpdateIfNeeded(appCtx, bestUpdate).isSuccess
        }

        val localDeviceId = StudioDeviceIdentity.getOrCreateDeviceId(appCtx)
        val fromOtherDevice = syncState != null &&
            syncState.triggeredByDeviceId.isNotBlank() &&
            syncState.triggeredByDeviceId != localDeviceId
        val senderName = if (bestUpdate.source == "studio_owner" && fromOtherDevice) {
            syncState.triggeredByDeviceName
        } else {
            ""
        }
        val effectiveNonce = if (bestUpdate.source == "studio_owner") {
            syncState?.syncNonce ?: 0L
        } else {
            0L
        }

        return AppUpdateManager.postUpdateAvailableNotification(
            context = appCtx,
            update = bestUpdate,
            senderDeviceName = senderName,
            syncNonce = effectiveNonce,
            isPreDownloaded = isReady
        )
    }
}

class AppUpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        AppLocalization.load(applicationContext)
        if (!GoogleSheetsSyncClient.isNetworkAvailable(applicationContext)) {
            return Result.success()
        }
        val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: return Result.success()

        val workspaceOwnerId = StudioLocalSnapshotCache.loadSharedWorkspace(applicationContext, signedInUid)
            ?.ownerUid
            ?.takeIf { it.isNotBlank() }
            ?: inputData.getString(AppUpdateCheckScheduler.KEY_WORKSPACE_OWNER_ID)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            ?: AppUpdateCheckScheduler.loadSavedWorkspaceOwnerId(applicationContext)
                .takeIf { it.isNotBlank() }
            ?: signedInUid

        AppUpdateCheckScheduler.saveWorkspaceOwnerId(applicationContext, workspaceOwnerId)

        return try {
            val databaseId = applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            AppUpdateCheckScheduler.checkAndNotifyBackgroundUpdate(
                context = applicationContext,
                db = db,
                workspaceOwnerId = workspaceOwnerId,
                allowGitHubCheck = true
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Background app update check failed", e)
            Result.success()
        }
    }

    private companion object {
        const val TAG = "AppUpdateCheckWorker"
    }
}
