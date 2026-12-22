package com.example.location

import android.content.Context
import android.util.Log
import com.example.data.BookingStatus
import com.example.data.LocationSession
import com.example.data.StudioLocalSnapshotCache
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Where the phone was, and when it was there. */
data class PresenceFix(
    val lat: Double,
    val lng: Double,
    val accuracyMeters: Float,
    val atMillis: Long
)

/**
 * What is known about one open check-in. Kept on disk, so a check that runs after the app was
 * killed still knows when the phone was first seen away from the venue.
 */
data class PresenceWatch(
    val segmentStartMillis: Long,
    /**
     * False only for a check-in made by hand that no position has confirmed yet. If the venue's pin
     * is wrong, the phone looks far away from the first minute, and that must not end the check-in.
     */
    val seenInside: Boolean = true,
    val lastInsideAtMillis: Long = 0L,
    val outsideSinceMillis: Long = 0L,
    val outsideFixes: Int = 0
)

enum class PresenceVerdict { INSIDE, UNSURE, MAYBE_LEFT, LEFT }

data class PresenceStep(
    val watch: PresenceWatch,
    val verdict: PresenceVerdict,
    val leftAtMillis: Long = 0L
)

/** Decides from the phone's positions whether its owner left the shoot, and when. */
object ShootPresenceLogic {
    /** One wrong position must not end a shoot, so leaving needs a second one that agrees. */
    const val CONFIRM_FIXES = 2

    /** Seen outside and nothing since then says otherwise: accept it without a second position. */
    const val ACCEPT_UNCONFIRMED_AFTER_MILLIS = 5L * 60L * 1000L

    /** When the phone was not seen for this long before it was found away, the time is a guess. */
    const val UNCERTAIN_GAP_MILLIS = 30L * 60L * 1000L

    /** Photographers often come hours before the booked time to prepare. */
    const val ARRIVAL_LEAD_MILLIS = 4L * 60L * 60L * 1000L

    fun step(
        watch: PresenceWatch,
        fix: PresenceFix,
        venueLat: Double,
        venueLng: Double,
        radiusMeters: Int,
        confirmFixes: Int = CONFIRM_FIXES
    ): PresenceStep {
        // A position from before the arrival, or older than one already used, says nothing new.
        if (fix.atMillis < watch.segmentStartMillis || fix.atMillis < watch.lastInsideAtMillis) {
            return PresenceStep(watch, PresenceVerdict.UNSURE)
        }
        if (fix.accuracyMeters > LocationSessionEngine.MAX_TRUSTED_PROXIMITY_ACCURACY_METERS) {
            return PresenceStep(watch, PresenceVerdict.UNSURE)
        }
        val action = LocationSessionEngine.evaluateProximity(
            venueLat = venueLat,
            venueLng = venueLng,
            venueRadiusMeters = radiusMeters,
            deviceLat = fix.lat,
            deviceLng = fix.lng,
            accuracyMeters = fix.accuracyMeters,
            isCurrentlyOnSite = true
        ).action
        if (action != ProximityAction.EXIT) {
            return PresenceStep(
                watch.copy(seenInside = true, lastInsideAtMillis = fix.atMillis, outsideSinceMillis = 0L, outsideFixes = 0),
                PresenceVerdict.INSIDE
            )
        }
        if (!watch.seenInside) return PresenceStep(watch, PresenceVerdict.UNSURE)

        val since = if (watch.outsideSinceMillis > 0L) minOf(watch.outsideSinceMillis, fix.atMillis) else fix.atMillis
        val next = watch.copy(outsideSinceMillis = since, outsideFixes = watch.outsideFixes + 1)
        return if (next.outsideFixes >= confirmFixes) {
            PresenceStep(next, PresenceVerdict.LEFT, leftAtMillis = since)
        } else {
            PresenceStep(next, PresenceVerdict.MAYBE_LEFT)
        }
    }

    /** Google's own "left the area" event counts as the first position outside. */
    fun noteLeftEvent(watch: PresenceWatch, atMillis: Long): PresenceWatch =
        if (!watch.seenInside || watch.outsideSinceMillis > 0L || atMillis < watch.segmentStartMillis) {
            watch
        } else {
            watch.copy(outsideSinceMillis = atMillis, outsideFixes = watch.outsideFixes + 1)
        }

    /** The leaving time to accept when no second position came, or null to keep waiting. */
    fun acceptUnconfirmed(watch: PresenceWatch, nowMillis: Long): Long? =
        watch.outsideSinceMillis.takeIf { it > 0L && nowMillis - it >= ACCEPT_UNCONFIRMED_AFTER_MILLIS }

    /** Whether the phone was unseen for so long before [leftAtMillis] that a person should check it. */
    fun isUncertain(watch: PresenceWatch, leftAtMillis: Long): Boolean =
        leftAtMillis - maxOf(watch.lastInsideAtMillis, watch.segmentStartMillis) > UNCERTAIN_GAP_MILLIS

    /** Whether an arrival at a shoot booked for [sessionDateMillis] is worth looking for now. */
    fun isArrivalExpected(sessionDateMillis: Long, hasExplicitTime: Boolean, nowMillis: Long): Boolean =
        !hasExplicitTime ||
            nowMillis in (sessionDateMillis - ARRIVAL_LEAD_MILLIS)..
            (sessionDateMillis + LocationSessionEngine.MIDNIGHT_CARRYOVER_WINDOW_MILLIS)
}

/** An open check-in made by this phone at a venue whose place is known. */
data class PresenceTarget(
    val workspaceOwnerId: String,
    val bookingId: String,
    val venueLat: Double,
    val venueLng: Double,
    val radiusMeters: Int,
    val location: String,
    val clientName: String,
    val session: LocationSession
)

/**
 * Records arrivals and departures found while the app is closed. The geofence, the on-site service,
 * the periodic check and the check on opening all go through here, so the same departure is never
 * recorded twice and an earlier time is never replaced by a later one.
 */
object ShootPresenceRecorder {
    private const val TAG = "ShootPresence"
    private const val PREFS_NAME = "farouk_shoot_presence_prefs"
    private const val PUSH_TIMEOUT_MILLIS = 3_500L

    private val recordMutex = Mutex()
    private val storeLock = Any()
    private val _changes = MutableStateFlow(0L)

    /** Grows whenever a check-in of this phone changes, so the open screens and the service reload. */
    val changes: StateFlow<Long> = _changes.asStateFlow()

    fun notifyChanged() = _changes.update { it + 1L }

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadWatch(context: Context, bookingId: String, session: LocationSession): PresenceWatch {
        val start = session.effectiveSegmentStartMillis()
        val stored = synchronized(storeLock) {
            val raw = prefs(context).getString(bookingId, null) ?: return@synchronized null
            runCatching {
                val o = JSONObject(raw)
                PresenceWatch(
                    segmentStartMillis = o.optLong("start"),
                    seenInside = o.optBoolean("seenInside", true),
                    lastInsideAtMillis = o.optLong("lastInside"),
                    outsideSinceMillis = o.optLong("outsideSince"),
                    outsideFixes = o.optInt("outsideFixes")
                )
            }.getOrNull()
        }
        return stored?.takeIf { it.segmentStartMillis == start } ?: PresenceWatch(segmentStartMillis = start)
    }

    fun saveWatch(context: Context, bookingId: String, watch: PresenceWatch) = synchronized(storeLock) {
        val raw = JSONObject()
            .put("start", watch.segmentStartMillis)
            .put("seenInside", watch.seenInside)
            .put("lastInside", watch.lastInsideAtMillis)
            .put("outsideSince", watch.outsideSinceMillis)
            .put("outsideFixes", watch.outsideFixes)
            .toString()
        prefs(context).edit().putString(bookingId, raw).apply()
    }

    private fun clearWatch(context: Context, bookingId: String) = synchronized(storeLock) {
        prefs(context).edit().remove(bookingId).apply()
    }

    fun clearAll(context: Context) {
        synchronized(storeLock) { prefs(context).edit().clear().apply() }
        notifyChanged()
    }

    /** This phone's open check-ins that a position can be compared with. */
    fun openTargets(context: Context, nowMillis: Long = System.currentTimeMillis()): List<PresenceTarget> {
        val ownerId = LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(context)
        if (ownerId.isBlank()) return emptyList()
        val memberKey = LocationTrackingPrefs.getMemberKey(context)
        return LocationTrackingPrefs.applyLocalOverlay(
            bookings = StudioLocalSnapshotCache.load(context, ownerId)?.bookings.orEmpty(),
            overlay = LocationTrackingPrefs.loadLocalOverlay(context, ownerId)
        ).mapNotNull { booking ->
            val session = booking.locationSessions[memberKey]?.takeIf { it.isOnSite } ?: return@mapNotNull null
            if (booking.statusEnum() == BookingStatus.CANCELLED || !booking.hasResolvedVenueCoordinates()) return@mapNotNull null
            if (nowMillis - session.effectiveSegmentStartMillis() > LocationSessionEngine.MAX_SINGLE_SEGMENT_MILLIS) {
                return@mapNotNull null
            }
            PresenceTarget(
                workspaceOwnerId = ownerId,
                bookingId = booking.id,
                venueLat = booking.venueLat ?: return@mapNotNull null,
                venueLng = booking.venueLng ?: return@mapNotNull null,
                radiusMeters = booking.venueRadiusMeters,
                location = booking.location.trim(),
                clientName = booking.clientName.trim(),
                session = session
            )
        }
    }

    /** Applies one position to an open check-in and records the departure when it proves one. */
    suspend fun applyFix(
        context: Context,
        target: PresenceTarget,
        fix: PresenceFix,
        confirmFixes: Int = ShootPresenceLogic.CONFIRM_FIXES
    ): PresenceVerdict {
        val before = loadWatch(context, target.bookingId, target.session)
        val step = ShootPresenceLogic.step(
            before, fix, target.venueLat, target.venueLng, target.radiusMeters, confirmFixes
        )
        if (step.watch != before) saveWatch(context, target.bookingId, step.watch)
        if (step.verdict == PresenceVerdict.LEFT) {
            recordDeparture(context, target.workspaceOwnerId, target.bookingId, step.leftAtMillis)
        }
        return step.verdict
    }

    /** @return true when this is a new arrival, not a repeat of one already open. */
    suspend fun recordArrival(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        atMillis: Long
    ): Boolean = record(context, workspaceOwnerId, bookingId, atMillis, isArrival = true)

    /** @return true when an open check-in was closed. */
    suspend fun recordDeparture(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        atMillis: Long
    ): Boolean = record(context, workspaceOwnerId, bookingId, atMillis, isArrival = false)

    private suspend fun record(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        atMillis: Long,
        isArrival: Boolean
    ): Boolean {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank()) return false
        val memberKey = LocationTrackingPrefs.getMemberKey(context)
        val memberName = LocationTrackingPrefs.getMemberDisplayName(context)
        var uncertain = false
        var leftAt = 0L

        val updated = recordMutex.withLock {
            val existing = currentSession(context, workspaceOwnerId, bookingId, memberKey)
            val wasOnSite = existing?.isOnSite == true
            if (wasOnSite == isArrival) return false
            val now = System.currentTimeMillis()
            val session = if (isArrival) {
                LocationSessionEngine.applyEnter(existing, memberKey, memberName, atMillis.coerceAtMost(now))
            } else {
                val start = existing!!.effectiveSegmentStartMillis()
                leftAt = atMillis.coerceIn(start.coerceAtMost(now), now)
                uncertain = ShootPresenceLogic.isUncertain(loadWatch(context, bookingId, existing), leftAt)
                LocationSessionEngine.applyExit(existing, memberKey, memberName, leftAt)
            }.copy(
                // The event may be minutes old, but the record is new: other phones keep the newest one.
                lastUpdatedMillis = maxOf(now, (existing?.lastUpdatedMillis ?: 0L) + 1L)
            )
            LocationTrackingPrefs.saveLocalLocationSession(context, workspaceOwnerId, bookingId, memberKey, session)
            StudioLocalSnapshotCache.updateCachedBookingLocationSession(context, workspaceOwnerId, bookingId, memberKey, session)
            LocationTrackingPrefs.enqueuePendingLocationUpdate(
                context,
                PendingLocationSessionUpdate(workspaceOwnerId, bookingId, memberKey, session)
            )
            if (isArrival) {
                saveWatch(
                    context,
                    bookingId,
                    PresenceWatch(
                        segmentStartMillis = session.effectiveSegmentStartMillis(),
                        lastInsideAtMillis = atMillis.coerceAtMost(now)
                    )
                )
            } else {
                clearWatch(context, bookingId)
            }
            session
        }
        notifyChanged()

        val meta = LocationTrackingPrefs.loadArmedGeofenceMeta(context, bookingId)
        val cached = StudioLocalSnapshotCache.load(context, workspaceOwnerId)?.bookings?.firstOrNull { it.id == bookingId }
        val place = meta?.location?.takeIf { it.isNotBlank() } ?: cached?.location.orEmpty()
        if (isArrival) {
            LocationGeofenceManager.postArrivalNotification(
                context = context,
                bookingId = bookingId,
                locationName = place,
                clientName = meta?.clientName?.takeIf { it.isNotBlank() } ?: cached?.clientName.orEmpty()
            )
        } else {
            LocationGeofenceManager.postDepartureNotification(
                context = context,
                bookingId = bookingId,
                locationName = place,
                totalMinutes = updated.totalMinutes,
                leftAtMillis = leftAt,
                needsReview = uncertain
            )
        }

        val synced = LocationSessionFirestoreSync.pushSessionUpdate(
            context = context,
            workspaceOwnerId = workspaceOwnerId,
            bookingId = bookingId,
            memberKey = memberKey,
            session = updated,
            timeoutMillis = PUSH_TIMEOUT_MILLIS
        )
        if (synced) {
            LocationTrackingPrefs.removePendingLocationUpdate(context, workspaceOwnerId, bookingId, memberKey)
        } else {
            LocationSessionSyncScheduler.enqueueDrain(context)
        }
        return true
    }

    /** The newest copy of this phone's check-in: waiting to upload, saved here, or in the cached orders. */
    private fun currentSession(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String
    ): LocationSession? = listOfNotNull(
        LocationTrackingPrefs.findPendingSession(context, workspaceOwnerId, bookingId, memberKey),
        LocationTrackingPrefs.findLocalSession(context, workspaceOwnerId, bookingId, memberKey),
        StudioLocalSnapshotCache.load(context, workspaceOwnerId)
            ?.bookings?.firstOrNull { it.id == bookingId }?.locationSessions?.get(memberKey)
    ).maxByOrNull { it.lastUpdatedMillis }

    /**
     * One check with the app closed, run every 15 minutes: closes a check-in that was already left,
     * and catches an arrival that Google's geofence missed.
     *
     * @param beforePosition called right before a position is needed. Android gives an app in the
     *   background only a few positions an hour, unless it shows that it is working.
     */
    suspend fun checkInBackground(context: Context, beforePosition: suspend () -> Unit = {}) {
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(context) ||
            !LocationTrackingPrefs.hasFullGeofencePermission(context)
        ) {
            return
        }
        val now = System.currentTimeMillis()
        val open = openTargets(context, now)
        if (open.isNotEmpty()) {
            if (ShootPresenceService.start(context, appVisible = false)) return
            beforePosition()
            val fix = freshFix(context)
            for (target in open) {
                val verdict = fix?.let { applyFix(context, target, it, confirmFixes = 1) }
                if (verdict != PresenceVerdict.LEFT && verdict != PresenceVerdict.INSIDE) {
                    val leftAt = ShootPresenceLogic.acceptUnconfirmed(loadWatch(context, target.bookingId, target.session), now)
                    if (leftAt != null) recordDeparture(context, target.workspaceOwnerId, target.bookingId, leftAt)
                }
            }
            return
        }

        val ownerId = LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(context)
        if (ownerId.isBlank()) return
        val myEmail = runCatching { FirebaseAuth.getInstance().currentUser?.email }.getOrNull()
        val expected = LocationTrackingPrefs.applyLocalOverlay(
            bookings = StudioLocalSnapshotCache.load(context, ownerId)?.bookings.orEmpty(),
            overlay = LocationTrackingPrefs.loadLocalOverlay(context, ownerId)
        ).filter {
            it.statusEnum().isEditable &&
                LocationSessionEngine.isEligibleForTodayGeofence(it, now) &&
                LocationSessionEngine.isAutoCheckInFor(it, myEmail) &&
                ShootPresenceLogic.isArrivalExpected(it.sessionDateMillis, it.hasExplicitTime, now)
        }
        if (expected.isEmpty()) return
        beforePosition()
        val fix = freshFix(context)
        Log.i(TAG, "Arrival check for ${expected.size} order(s), position=${fix != null}")
        if (fix == null) return
        for (booking in expected) {
            val action = LocationSessionEngine.evaluateProximityAction(
                booking = booking,
                deviceLat = fix.lat,
                deviceLng = fix.lng,
                accuracyMeters = fix.accuracyMeters,
                isCurrentlyOnSite = false
            )?.action
            if (action == ProximityAction.ENTER && recordArrival(context, ownerId, booking.id, fix.atMillis)) {
                ShootPresenceService.start(context, appVisible = false)
            }
        }
    }

    /** The phone's position now, or null when the only one available is old. */
    suspend fun freshFix(context: Context): PresenceFix? =
        EgyptVenueResolver.fetchCurrentDeviceLocationFix(context)
            ?.takeIf { it.isFresh() }
            ?.let { PresenceFix(it.lat, it.lng, it.accuracyMeters, it.atMillis) }
}
