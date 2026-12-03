package com.example.sync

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
import com.example.R
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.ReceiptPricingCalculator
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import com.example.notifications.SessionReminderScheduler
import com.example.ui.i18n.AppLocalization
import com.example.widget.NextSessionWidgetUpdater
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class BackgroundSyncStatus(
    val enabled: Boolean = true,
    val intervalHours: Long = GoogleSheetsSyncScheduler.DEFAULT_INTERVAL_HOURS,
    val lastSyncMillis: Long = 0L,
    val lastSyncSuccess: Boolean = false,
    val lastSummary: String = ""
)

object GoogleSheetsSyncScheduler {
    const val UNIQUE_WORK_NAME = "farouk_studio_periodic_sheets_sync"
    const val DEFAULT_INTERVAL_HOURS = 1L
    const val KEY_WORKSPACE_OWNER_ID = "workspace_owner_id"
    const val KEY_SHEETS_URL = "sheets_url"
    const val KEY_SHEETS_SECRET = "sheets_secret"

    private const val PREFS_NAME = "farouk_periodic_sync_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_SYNC_MILLIS = "last_sync_millis"
    private const val KEY_LAST_SUCCESS = "last_sync_success"
    private const val KEY_LAST_SUMMARY = "last_sync_summary"

    fun buildPeriodicSyncRequest(
        workspaceOwnerId: String,
        sheetsUrl: String,
        sheetsSecret: String,
        intervalHours: Long = DEFAULT_INTERVAL_HOURS
    ): PeriodicWorkRequest? {
        val cleanOwner = workspaceOwnerId.trim()
        val cleanUrl = sheetsUrl.trim()
        if (cleanOwner.isEmpty() || !GoogleSheetsSyncClient.isValidAppsScriptUrl(cleanUrl)) {
            return null
        }
        val clampedHours = intervalHours.coerceIn(1L, 24L)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val input = Data.Builder()
            .putString(KEY_WORKSPACE_OWNER_ID, cleanOwner)
            .putString(KEY_SHEETS_URL, cleanUrl)
            .putString(KEY_SHEETS_SECRET, sheetsSecret.trim())
            .build()

        return PeriodicWorkRequestBuilder<GoogleSheetsPeriodicSyncWorker>(
            clampedHours, TimeUnit.HOURS,
            30L, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setInputData(input)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.MINUTES)
            .addTag(UNIQUE_WORK_NAME)
            .build()
    }

    fun isBackgroundSyncEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
    }

    fun setBackgroundSyncEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun loadStatus(context: Context): BackgroundSyncStatus {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return BackgroundSyncStatus(
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            intervalHours = DEFAULT_INTERVAL_HOURS,
            lastSyncMillis = prefs.getLong(KEY_LAST_SYNC_MILLIS, 0L),
            lastSyncSuccess = prefs.getBoolean(KEY_LAST_SUCCESS, false),
            lastSummary = prefs.getString(KEY_LAST_SUMMARY, "").orEmpty()
        )
    }

    fun recordSyncResult(
        context: Context,
        success: Boolean,
        summary: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_SYNC_MILLIS, nowMillis)
            .putBoolean(KEY_LAST_SUCCESS, success)
            .putString(KEY_LAST_SUMMARY, summary.take(240))
            .apply()
    }

    fun schedulePeriodicSync(
        context: Context,
        workspaceOwnerId: String,
        sheetsUrl: String,
        sheetsSecret: String,
        intervalHours: Long = DEFAULT_INTERVAL_HOURS
    ): Boolean {
        if (!isBackgroundSyncEnabled(context)) {
            cancelPeriodicSync(context)
            return false
        }
        val request = buildPeriodicSyncRequest(
            workspaceOwnerId = workspaceOwnerId,
            sheetsUrl = sheetsUrl,
            sheetsSecret = sheetsSecret,
            intervalHours = intervalHours
        ) ?: run {
            cancelPeriodicSync(context)
            return false
        }

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        return true
    }

    fun cancelPeriodicSync(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}

class GoogleSheetsPeriodicSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        AppLocalization.load(applicationContext)
        val signedInUser = Firebase.auth.currentUser ?: return Result.success()
        if (!GoogleSheetsSyncScheduler.isBackgroundSyncEnabled(applicationContext)) {
            return Result.success()
        }
        if (!GoogleSheetsSyncClient.isNetworkAvailable(applicationContext)) {
            return Result.retry()
        }

        val workspaceOwnerId = inputData.getString(GoogleSheetsSyncScheduler.KEY_WORKSPACE_OWNER_ID)
            ?.takeIf { it.isNotBlank() }
            ?: signedInUser.uid

        return try {
            val databaseId = applicationContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            val repository = StudioRepository(db, workspaceOwnerId = workspaceOwnerId)
            val syncClient = GoogleSheetsSyncClient()

            val profileSnap = db.collection("users").document(workspaceOwnerId)
                .collection("settings").document("studio")
                .get()
                .await()
            val storedProfile = profileSnap.toObject(
                StudioProfile::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: StudioProfile(
                userId = workspaceOwnerId,
                googleSheetsUrl = inputData.getString(GoogleSheetsSyncScheduler.KEY_SHEETS_URL).orEmpty(),
                googleSheetsSecret = inputData.getString(GoogleSheetsSyncScheduler.KEY_SHEETS_SECRET).orEmpty()
            )
            val endpointUrl = storedProfile.googleSheetsUrl.trim()
                .ifBlank { inputData.getString(GoogleSheetsSyncScheduler.KEY_SHEETS_URL).orEmpty().trim() }
            val secretToken = storedProfile.googleSheetsSecret.trim()
                .ifBlank { inputData.getString(GoogleSheetsSyncScheduler.KEY_SHEETS_SECRET).orEmpty().trim() }

            if (!GoogleSheetsSyncClient.isValidAppsScriptUrl(endpointUrl)) {
                GoogleSheetsSyncScheduler.cancelPeriodicSync(applicationContext)
                return Result.success()
            }
            val effectiveProfile = storedProfile.copy(
                googleSheetsUrl = endpointUrl,
                googleSheetsSecret = secretToken
            )

            val bookingsCol = db.collection("users").document(workspaceOwnerId).collection("bookings")
            var initialBookings = bookingsCol.get().await()
                .toObjects(Booking::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

            val autoCompleteNow = System.currentTimeMillis()
            val reopenedIds = StudioLocalSnapshotCache.loadReopenedBookingIds(
                applicationContext,
                workspaceOwnerId
            )
            val pastToComplete = BookingAutoLifecycleLogic.findPastActiveBookingsToComplete(
                bookings = initialBookings,
                nowMillis = autoCompleteNow,
                excludedBookingIds = reopenedIds
            )
            if (pastToComplete.isNotEmpty()) {
                val pastIds = pastToComplete.map { it.id }
                if (repository.autoCompletePastBookings(pastIds, markPendingSync = true).isSuccess) {
                    val pastIdSet = pastIds.toSet()
                    initialBookings = initialBookings.map { b ->
                        if (b.id in pastIdSet) {
                            b.copy(status = BookingStatus.COMPLETED.name, pendingSync = true, syncedToSheet = false)
                        } else {
                            b
                        }
                    }
                }
            }

            val pendingDeletions = StudioLocalSnapshotCache.loadPendingSheetDeletions(
                applicationContext,
                workspaceOwnerId
            )
            for (pendingDel in pendingDeletions) {
                val delRes = syncClient.deleteBooking(
                    endpointUrl = endpointUrl,
                    receiptNumber = pendingDel.receiptNumber,
                    clientName = pendingDel.clientName,
                    occasionType = pendingDel.occasionType,
                    sessionDateMillis = pendingDel.sessionDateMillis,
                    profile = effectiveProfile
                )
                if (delRes.success) {
                    StudioLocalSnapshotCache.removePendingSheetDeletion(
                        applicationContext,
                        workspaceOwnerId,
                        pendingDel.receiptNumber
                    )
                    repository.removeDeletedReceiptNumber(effectiveProfile, pendingDel.receiptNumber)
                }
            }

            var pushedOk = 0
            val pushedIds = HashSet<String>()
            val pendingToPush = initialBookings.filter { booking ->
                booking.pendingSync &&
                    booking.clientName.isNotBlank() &&
                    ReceiptPricingCalculator.calculate(booking).finalTotal > 0.0
            }
            for (booking in pendingToPush) {
                val pushRes = syncClient.syncBooking(endpointUrl, booking, effectiveProfile)
                if (pushRes.success) {
                    repository.updateBookingSyncState(booking.id, pendingSync = false, syncedToSheet = true)
                    pushedIds.add(booking.id)
                    pushedOk++
                }
            }

            val existingForMerge = initialBookings.map { b ->
                if (b.id in pushedIds) b.copy(pendingSync = false, syncedToSheet = true) else b
            }

            val fetchRes = syncClient.fetchAllBookings(endpointUrl, workspaceOwnerId, secretToken)
            var pulledCount = 0
            if (fetchRes.success) {
                val mergeRes = repository.importSheetBookings(
                    sheetBookings = fetchRes.bookings,
                    existingBookings = existingForMerge,
                    deletedReceiptNumbers = effectiveProfile.deletedReceiptNumbers
                )
                mergeRes.onSuccess { summary ->
                    pulledCount = summary.importedCount + summary.updatedCount
                }
            }

            val finalBookings = if (pushedOk > 0 || pulledCount > 0) {
                bookingsCol.get().await()
                    .toObjects(Booking::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                existingForMerge
            }

            val currency = effectiveProfile.currency.ifBlank { "ج.م" }
            val nowMillis = System.currentTimeMillis()
            StudioLocalSnapshotCache.saveBookingsAndProfile(
                context = applicationContext,
                workspaceOwnerId = workspaceOwnerId,
                bookings = finalBookings,
                profile = effectiveProfile
            )
            if (fetchRes.success) {
                StudioLocalSnapshotCache.recordSheetSyncMillis(
                    context = applicationContext,
                    workspaceOwnerId = workspaceOwnerId,
                    sheetsUrl = endpointUrl,
                    nowMillis = nowMillis
                )
            }
            SessionReminderScheduler.syncReminders(applicationContext, finalBookings, currency, nowMillis)
            NextSessionWidgetUpdater.updateFromBookings(
                context = applicationContext,
                bookings = finalBookings,
                studioName = effectiveProfile.studioName,
                currency = currency,
                nowMillis = nowMillis,
                lastSyncedAtMillis = nowMillis,
                workspaceOwnerId = workspaceOwnerId
            )

            val summaryText = when {
                !fetchRes.success -> fetchRes.message
                pushedOk > 0 && pulledCount > 0 -> AppLocalization.tr(
                    "تم رفع $pushedOk وجلب/تحديث $pulledCount حجز",
                    "Pushed $pushedOk and pulled/updated $pulledCount booking(s)"
                )
                pushedOk > 0 -> AppLocalization.tr("تم رفع $pushedOk حجز معلق", "Pushed $pushedOk pending booking(s)")
                pulledCount > 0 -> AppLocalization.tr("تم جلب/تحديث $pulledCount حجز", "Pulled/updated $pulledCount booking(s)")
                else -> AppLocalization.tr("البيانات محدّثة (${fetchRes.rowCount} حجز)", "Up to date (${fetchRes.rowCount} bookings)")
            }
            GoogleSheetsSyncScheduler.recordSyncResult(
                context = applicationContext,
                success = fetchRes.success,
                summary = summaryText,
                nowMillis = nowMillis
            )
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Background periodic sync failed (attempt=$runAttemptCount)", e)
            GoogleSheetsSyncScheduler.recordSyncResult(
                context = applicationContext,
                success = false,
                summary = e.localizedMessage ?: AppLocalization.tr("تعذرت المزامنة الخلفية", "Background sync failed")
            )
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val TAG = "SheetsPeriodicSync"
    }
}
