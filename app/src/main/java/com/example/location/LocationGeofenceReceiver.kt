package com.example.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.LocationSession
import com.example.data.StudioLocalSnapshotCache
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.concurrent.TimeUnit

class LocationGeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val appCtx = context.applicationContext ?: context
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(appCtx)) return

        val geofencingEvent = GeofencingEvent.fromIntent(intent) ?: return
        if (geofencingEvent.hasError()) {
            Log.w(TAG, "GeofencingEvent error code=${geofencingEvent.errorCode}")
            return
        }
        val transition = geofencingEvent.geofenceTransition
        if (transition != Geofence.GEOFENCE_TRANSITION_ENTER &&
            transition != Geofence.GEOFENCE_TRANSITION_EXIT
        ) {
            return
        }
        val triggering = geofencingEvent.triggeringGeofences.orEmpty()
        if (triggering.isEmpty()) return

        val pendingResult = goAsync()
        val nowMillis = System.currentTimeMillis()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                handleTransitions(
                    context = appCtx,
                    transition = transition,
                    requestIds = triggering.mapNotNull { it.requestId },
                    nowMillis = nowMillis
                )
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private suspend fun handleTransitions(
        context: Context,
        transition: Int,
        requestIds: List<String>,
        nowMillis: Long
    ) {
        val memberKey = LocationTrackingPrefs.getMemberKey(context)
        val memberName = LocationTrackingPrefs.getMemberDisplayName(context)
        val fallbackOwnerId = LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(context)

        for (requestId in requestIds) {
            val bookingId = LocationGeofenceManager.extractBookingIdFromRequestId(requestId)
            if (bookingId.isBlank()) continue

            val meta = LocationTrackingPrefs.loadArmedGeofenceMeta(context, bookingId)
            // CRITICAL: Always write into the linked shared studio workspace path (NOT only local UID)
            val workspaceOwnerId = meta?.workspaceOwnerId?.takeIf { it.isNotBlank() }
                ?: fallbackOwnerId
            if (workspaceOwnerId.isBlank()) continue

            val cachedBooking = StudioLocalSnapshotCache.load(context, workspaceOwnerId)
                ?.bookings
                ?.firstOrNull { it.id == bookingId }
            val pendingSession = LocationTrackingPrefs.findPendingSession(
                context = context,
                workspaceOwnerId = workspaceOwnerId,
                bookingId = bookingId,
                memberKey = memberKey
            )
            val localStoredSession = LocationTrackingPrefs.findLocalSession(
                context = context,
                workspaceOwnerId = workspaceOwnerId,
                bookingId = bookingId,
                memberKey = memberKey
            )
            val cachedSession = cachedBooking?.locationSessions?.get(memberKey)
            val existingSession = listOfNotNull(pendingSession, localStoredSession, cachedSession)
                .maxByOrNull { it.lastUpdatedMillis }

            val wasOnSite = existingSession?.isOnSite == true
            val updatedSession = if (transition == Geofence.GEOFENCE_TRANSITION_ENTER) {
                LocationSessionEngine.applyEnter(
                    existing = existingSession,
                    deviceId = memberKey,
                    memberName = memberName,
                    nowMillis = nowMillis
                )
            } else {
                LocationSessionEngine.applyExit(
                    existing = existingSession,
                    deviceId = memberKey,
                    memberName = memberName,
                    nowMillis = nowMillis
                )
            }

            // Ignore no-op transitions (duplicate ENTER while already on-site, or spurious EXIT while never checked in)
            val isMeaningfulChange = if (transition == Geofence.GEOFENCE_TRANSITION_ENTER) {
                !wasOnSite && updatedSession.isOnSite
            } else {
                wasOnSite && !updatedSession.isOnSite
            }
            if (!isMeaningfulChange) {
                continue
            }

            // 1. Update durable local store, local snapshot & offline queue immediately
            LocationTrackingPrefs.saveLocalLocationSession(
                context = context,
                workspaceOwnerId = workspaceOwnerId,
                bookingId = bookingId,
                memberKey = memberKey,
                session = updatedSession
            )
            StudioLocalSnapshotCache.updateCachedBookingLocationSession(
                context = context,
                workspaceOwnerId = workspaceOwnerId,
                bookingId = bookingId,
                memberKey = memberKey,
                session = updatedSession
            )
            LocationTrackingPrefs.enqueuePendingLocationUpdate(
                context = context,
                update = PendingLocationSessionUpdate(
                    workspaceOwnerId = workspaceOwnerId,
                    bookingId = bookingId,
                    memberKey = memberKey,
                    session = updatedSession
                )
            )

            // 2. Show immediate user notification on genuine arrival/departure
            val locationLabel = meta?.location?.takeIf { it.isNotBlank() }
                ?: cachedBooking?.location.orEmpty()
            val clientLabel = meta?.clientName?.takeIf { it.isNotBlank() }
                ?: cachedBooking?.clientName.orEmpty()
            if (transition == Geofence.GEOFENCE_TRANSITION_ENTER) {
                LocationGeofenceManager.postArrivalNotification(
                    context = context,
                    bookingId = bookingId,
                    locationName = locationLabel,
                    clientName = clientLabel
                )
            } else {
                LocationGeofenceManager.postDepartureNotification(
                    context = context,
                    bookingId = bookingId,
                    locationName = locationLabel,
                    totalMinutes = updatedSession.totalMinutes
                )
            }

            // 3. Push immediately to shared Firestore workspace; fall back to WorkManager if offline
            val synced = LocationSessionFirestoreSync.pushSessionUpdate(
                context = context,
                workspaceOwnerId = workspaceOwnerId,
                bookingId = bookingId,
                memberKey = memberKey,
                session = updatedSession
            )
            if (synced) {
                LocationTrackingPrefs.removePendingLocationUpdate(
                    context = context,
                    workspaceOwnerId = workspaceOwnerId,
                    bookingId = bookingId,
                    memberKey = memberKey
                )
            } else {
                LocationSessionSyncScheduler.enqueueDrain(context)
            }
        }
    }

    private companion object {
        const val TAG = "LocationGeofenceRcv"
    }
}

object LocationSessionFirestoreSync {
    private const val TAG = "LocationSessionSync"

    suspend fun pushSessionUpdate(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String,
        session: LocationSession
    ): Boolean {
        val signedIn = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return false
        if (signedIn.uid.isBlank() || workspaceOwnerId.isBlank() || bookingId.isBlank()) return false
        val safeKey = LocationSessionEngine.sanitizeMemberKey(memberKey)
        return try {
            val databaseId = context.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            val docRef = db.collection("users")
                .document(workspaceOwnerId)
                .collection("bookings")
                .document(bookingId)
            withTimeout(12_000L) {
                docRef.update(
                    mapOf(
                        "locationSessions.$safeKey" to session.toFirestoreMap(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            LocationTrackingPrefs.setCloudRulesSyncNeeded(context, false)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (fe: FirebaseFirestoreException) {
            if (fe.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                // Booking was deleted remotely — stop retrying
                return true
            }
            if (fe.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                LocationTrackingPrefs.setCloudRulesSyncNeeded(context, true)
                Log.w(TAG, "Firestore rules do not yet allow locationSessions; kept safely in local store")
                return true
            }
            Log.w(TAG, "Firestore locationSessions sync deferred (code=${fe.code})", fe)
            false
        } catch (e: Exception) {
            Log.w(TAG, "Firestore locationSessions sync failed; will retry via WorkManager", e)
            false
        }
    }
}

object LocationSessionSyncScheduler {
    private const val UNIQUE_WORK_NAME = "farouk_location_session_outbox_sync"

    fun enqueueDrain(context: Context) {
        val appCtx = context.applicationContext ?: context
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<LocationSessionSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .addTag(UNIQUE_WORK_NAME)
            .build()
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            req
        )
    }
}

class LocationSessionSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val pending = LocationTrackingPrefs.loadPendingLocationUpdates(applicationContext)
        if (pending.isEmpty()) return Result.success()
        if (runCatching { Firebase.auth.currentUser }.getOrNull() == null) {
            return Result.success()
        }

        var remainingFailures = 0
        for (item in pending) {
            val ok = LocationSessionFirestoreSync.pushSessionUpdate(
                context = applicationContext,
                workspaceOwnerId = item.workspaceOwnerId,
                bookingId = item.bookingId,
                memberKey = item.memberKey,
                session = item.session
            )
            if (ok) {
                LocationTrackingPrefs.removePendingLocationUpdate(
                    context = applicationContext,
                    workspaceOwnerId = item.workspaceOwnerId,
                    bookingId = item.bookingId,
                    memberKey = item.memberKey
                )
            } else {
                remainingFailures++
            }
        }
        return if (remainingFailures == 0 || runAttemptCount >= 6) {
            Result.success()
        } else {
            Result.retry()
        }
    }
}
