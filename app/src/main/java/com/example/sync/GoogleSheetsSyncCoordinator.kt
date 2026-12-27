package com.example.sync

import android.content.Context
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.PendingSheetDeletion
import com.example.data.ReceiptPricingCalculator
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class WorkspaceSheetSyncReport(
    val autoCompletedCount: Int = 0,
    val deletionsDrainedCount: Int = 0,
    val pushedCount: Int = 0,
    val pushedFailedCount: Int = 0,
    val pulledImportedCount: Int = 0,
    val pulledUpdatedCount: Int = 0,
    val fetchSuccess: Boolean = false,
    val fetchMessage: String = "",
    val fetchedRowCount: Int = 0,
    val nextReceiptId: Long? = null,
    /** Set when the sheet was read but its rows could not be saved. */
    val mergeError: String? = null,
    /** Null when the sheet was not compared this time, so an older list still stands. */
    val issues: List<SheetIssue>? = null,
    val updatedBookings: List<Booking> = emptyList()
)

/**
 * Single process-wide coordinator for bidirectional Google Sheets sync across StudioViewModel,
 * GoogleSheetsPeriodicSyncWorker, and StudioBackgroundWidgetWorker.
 *
 * Guarantees serialized execution via [syncMutex], unified pendingSync || !syncedToSheet rules,
 * cloud + local deletion outbox draining, and reopened-booking preservation.
 */
object GoogleSheetsSyncCoordinator {
    val syncMutex = Mutex()

    suspend fun syncWorkspace(
        context: Context?,
        workspaceOwnerId: String,
        repository: StudioRepository,
        syncClient: GoogleSheetsSyncClient,
        profile: StudioProfile,
        initialBookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis()
    ): WorkspaceSheetSyncReport = syncMutex.withLock {
        val endpointUrl = profile.googleSheetsUrl.trim()
        val secretToken = profile.googleSheetsSecret.trim()
        if (!GoogleSheetsSyncClient.isValidAppsScriptUrl(endpointUrl)) {
            return@withLock WorkspaceSheetSyncReport(
                fetchSuccess = false,
                updatedBookings = initialBookings
            )
        }

        val reopenedIds = if (context != null) {
            StudioLocalSnapshotCache.loadReopenedBookingIds(context, workspaceOwnerId)
        } else {
            emptySet()
        }

        // 1. Auto-complete past active bookings while respecting manually reopened IDs
        var workingBookings = initialBookings
        var autoCompletedCount = 0
        val pastToComplete = BookingAutoLifecycleLogic.findPastActiveBookingsToComplete(
            bookings = workingBookings,
            nowMillis = nowMillis,
            excludedBookingIds = reopenedIds
        )
        if (pastToComplete.isNotEmpty()) {
            val pastIds = pastToComplete.map { it.id }
            if (repository.autoCompletePastBookings(pastIds, markPendingSync = true).isSuccess) {
                autoCompletedCount = pastIds.size
                val pastIdSet = pastIds.toSet()
                workingBookings = workingBookings.map { b ->
                    if (b.id in pastIdSet) {
                        b.copy(status = BookingStatus.COMPLETED.name, pendingSync = true, syncedToSheet = false)
                    } else {
                        b
                    }
                }
            }
        }

        // 2. Drain merged local + cloud sheet deletion outbox
        val localDeletions = if (context != null) {
            StudioLocalSnapshotCache.loadPendingSheetDeletions(context, workspaceOwnerId)
        } else {
            emptyList()
        }
        val cloudDeletions = repository.loadCloudSheetDeletions()
        val mergedDeletions = LinkedHashMap<String, PendingSheetDeletion>().apply {
            (localDeletions + cloudDeletions).forEach { del ->
                val norm = StudioRepository.normalizeReceiptKey(del.receiptNumber)
                if (norm.isNotBlank()) putIfAbsent(norm, del)
            }
        }.values.toList()

        var deletionsDrained = 0
        for (pendingDel in mergedDeletions) {
            val delRes = syncClient.deleteBooking(
                endpointUrl = endpointUrl,
                receiptNumber = pendingDel.receiptNumber,
                clientName = pendingDel.clientName,
                occasionType = pendingDel.occasionType,
                sessionDateMillis = pendingDel.sessionDateMillis,
                profile = profile
            )
            if (delRes.success) {
                deletionsDrained++
                if (context != null) {
                    StudioLocalSnapshotCache.removePendingSheetDeletion(
                        context,
                        workspaceOwnerId,
                        pendingDel.receiptNumber
                    )
                }
                repository.removeCloudSheetDeletion(pendingDel.receiptNumber)
                repository.removeDeletedReceiptNumber(profile, pendingDel.receiptNumber)
            }
        }

        // 3. Push unsynced bookings (unified pendingSync || !syncedToSheet rule)
        // Also clear stuck pendingSync on zero-amount complimentary bookings so badges don't stick forever.
        // The older script refuses them; the newer one keeps them like any other order.
        val takesZero = syncClient.isNewScript(endpointUrl, secretToken) == true
        val zeroAmountPending = if (takesZero) emptyList() else workingBookings.filter { b ->
            b.id.isNotBlank() && b.pendingSync && ReceiptPricingCalculator.calculate(b).finalTotal <= 0.0
        }
        for (z in zeroAmountPending) {
            repository.updateBookingSyncState(z.id, pendingSync = false, syncedToSheet = false)
        }

        // One receipt is one row in the sheet, so two orders sharing it would take turns erasing each other there.
        // The order's screen asks to give one of them a new number.
        val shared = workingBookings.groupingBy { StudioRepository.normalizeReceiptKey(it.receiptNumber) }.eachCount()
            .filterValues { it > 1 }.keys - ""
        val pendingToPush = workingBookings.filter { b ->
            b.id.isNotBlank() &&
                StudioRepository.normalizeReceiptKey(b.receiptNumber) !in shared &&
                (b.pendingSync || !b.syncedToSheet) &&
                b.clientName.isNotBlank() &&
                (takesZero || ReceiptPricingCalculator.calculate(b).finalTotal > 0.0)
        }
        var pushedOk = 0
        var pushedFailed = 0
        val pushedIds = HashSet<String>()
        for (booking in pendingToPush) {
            val pushRes = syncClient.syncBooking(endpointUrl, booking, profile)
            if (pushRes.success) {
                // Not marked (offline by now, or edited meanwhile): it simply goes up again next time.
                if (repository.markBookingSentToSheet(booking).getOrDefault(false)) pushedIds.add(booking.id)
                pushedOk++
            } else {
                pushedFailed++
                if (!booking.pendingSync) {
                    repository.updateBookingSyncState(booking.id, pendingSync = true, syncedToSheet = false)
                }
            }
        }

        val zeroPendingIds = zeroAmountPending.mapTo(HashSet()) { it.id }
        val existingForMerge = workingBookings.map { b ->
            when {
                b.id in pushedIds -> b.copy(pendingSync = false, syncedToSheet = true)
                b.id in zeroPendingIds -> b.copy(pendingSync = false)
                else -> b
            }
        }

        // 4. Pull from Google Sheets. The list from before the pull goes along, so an order edited meanwhile is left alone.
        val fetchRes = syncClient.fetchAllBookings(endpointUrl, workspaceOwnerId, secretToken)
        var importedCount = 0
        var updatedCount = 0
        var mergeError: String? = null
        var issues: List<SheetIssue>? = null
        if (fetchRes.success) {
            val effectiveDeletedReceipts = (profile.deletedReceiptNumbers + mergedDeletions.map { it.receiptNumber }).distinct()
            repository.importSheetBookings(
                rows = fetchRes.rows,
                seenBookings = existingForMerge,
                deletedReceiptNumbers = effectiveDeletedReceipts,
                excludedReopenedIds = reopenedIds
            ).onSuccess { summary ->
                importedCount = summary.importedCount
                updatedCount = summary.updatedCount
                issues = summary.issues
                if (context != null) {
                    StudioLocalSnapshotCache.recordSheetSyncMillis(
                        context = context,
                        workspaceOwnerId = workspaceOwnerId,
                        sheetsUrl = endpointUrl,
                        nowMillis = System.currentTimeMillis()
                    )
                }
            }.onFailure {
                mergeError = AppLocalization.tr(
                    "الشيت اتقرا بس الأوردرات ما اتحفظتش. بياناتك زي ما هي، جرّب تاني بعد شوية.",
                    "The sheet was read but the orders could not be saved. Nothing changed; try again shortly."
                )
            }
        }

        WorkspaceSheetSyncReport(
            autoCompletedCount = autoCompletedCount,
            deletionsDrainedCount = deletionsDrained,
            pushedCount = pushedOk,
            pushedFailedCount = pushedFailed,
            pulledImportedCount = importedCount,
            pulledUpdatedCount = updatedCount,
            fetchSuccess = fetchRes.success,
            fetchMessage = mergeError ?: fetchRes.message,
            mergeError = mergeError,
            issues = issues,
            fetchedRowCount = fetchRes.rowCount,
            nextReceiptId = fetchRes.nextReceiptId,
            updatedBookings = existingForMerge
        )
    }
}
