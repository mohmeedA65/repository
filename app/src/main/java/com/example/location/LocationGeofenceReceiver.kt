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
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

class LocationGeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val appCtx = context.applicationContext ?: context
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(appCtx)) return

        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            // Google dropped the venue areas, usually because location was turned off. Forgetting
            // that they were armed makes the next background check register them again.
            Log.w(TAG, "GeofencingEvent error code=${event.errorCode}")
            LocationTrackingPrefs.saveRuntimeStatus(
                context = appCtx,
                status = GeofenceArmStatus.ERROR,
                errorCode = event.errorCode,
                errorDetail = LocationGeofenceManager.formatGeofenceApiError(event.errorCode)
            )
            return
        }
        val isArrival = when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> true
            Geofence.GEOFENCE_TRANSITION_EXIT -> false
            else -> return
        }
        val bookingIds = event.triggeringGeofences.orEmpty()
            .map { LocationGeofenceManager.extractBookingIdFromRequestId(it.requestId) }
            .filter { it.isNotBlank() }
        if (bookingIds.isEmpty()) return

        // Events can arrive minutes late; the position that caused them says when it happened.
        val now = System.currentTimeMillis()
        val atMillis = event.triggeringLocation?.takenAtMillis()?.takeIf { now - it <= MAX_EVENT_AGE_MILLIS } ?: now
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(RECEIVER_BUDGET_MILLIS) {
                    if (isArrival) onArrival(appCtx, bookingIds, atMillis) else onDeparture(appCtx, bookingIds, atMillis)
                }
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private suspend fun onArrival(context: Context, bookingIds: List<String>, atMillis: Long) {
        for (bookingId in bookingIds) {
            ShootPresenceRecorder.recordArrival(context, ownerIdFor(context, bookingId), bookingId, atMillis)
        }
        ShootPresenceService.start(context, appVisible = false)
    }

    /**
     * The phone may only have drifted over the edge of the area, so when the on-site service can
     * run it confirms the departure. The time kept is this event's.
     */
    private suspend fun onDeparture(context: Context, bookingIds: List<String>, atMillis: Long) {
        val open = ShootPresenceRecorder.openTargets(context).associateBy { it.bookingId }
        for (bookingId in bookingIds) {
            val target = open[bookingId] ?: continue
            val watch = ShootPresenceRecorder.loadWatch(context, bookingId, target.session)
            ShootPresenceRecorder.saveWatch(context, bookingId, ShootPresenceLogic.noteLeftEvent(watch, atMillis))
        }
        // Makes a service that is already running look closely now, not at its next check.
        ShootPresenceRecorder.notifyChanged()
        if (ShootPresenceService.start(context, appVisible = false)) return
        for (bookingId in bookingIds) {
            ShootPresenceRecorder.recordDeparture(context, ownerIdFor(context, bookingId), bookingId, atMillis)
        }
    }

    /** Always the studio the order belongs to, which for a team member is not their own account. */
    private fun ownerIdFor(context: Context, bookingId: String): String =
        LocationTrackingPrefs.loadArmedGeofenceMeta(context, bookingId)?.workspaceOwnerId?.takeIf { it.isNotBlank() }
            ?: LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(context)

    private companion object {
        const val TAG = "LocationGeofenceRcv"
        const val RECEIVER_BUDGET_MILLIS = 8_000L
        const val MAX_EVENT_AGE_MILLIS = 30L * 60L * 1000L
    }
}

object LocationSessionFirestoreSync {
    private const val TAG = "LocationSessionSync"
    const val DEFAULT_PUSH_TIMEOUT_MILLIS = 12_000L

    suspend fun pushSessionUpdate(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String,
        session: LocationSession,
        timeoutMillis: Long = DEFAULT_PUSH_TIMEOUT_MILLIS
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
            val completed = withTimeoutOrNull(timeoutMillis) {
                docRef.update(
                    mapOf(
                        "locationSessions.$safeKey" to session.toFirestoreMap(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                // A team member's app reads their check-in back from their own copy of the order.
                val email = signedIn.email.orEmpty().trim().lowercase()
                if (signedIn.uid != workspaceOwnerId && email.contains('@')) {
                    runCatching {
                        db.collection("users").document(workspaceOwnerId)
                            .collection("assignments")
                            .document(com.example.data.CrewAssignmentPlanner.assignmentId(bookingId, email))
                            .update(
                                mapOf(
                                    "locationSessions.$safeKey" to session.toFirestoreMap(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            ).await()
                    }
                }
                true
            } ?: false
            if (!completed) {
                Log.w(TAG, "Firestore locationSessions sync timed out after ${timeoutMillis}ms; will retry via WorkManager")
                return false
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
