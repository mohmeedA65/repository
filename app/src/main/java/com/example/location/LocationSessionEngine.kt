package com.example.location

import androidx.compose.runtime.Immutable
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.ConnectedDevice
import com.example.data.LocationSession
import java.util.Locale
import kotlin.math.roundToLong

enum class ProximityAction {
    NONE,
    ENTER,
    EXIT
}

data class ProximityCheckResult(
    val action: ProximityAction,
    val distanceMeters: Double,
    val radiusMeters: Int
)

object LocationSessionEngine {
    /**
     * If a photographer exits and re-enters within 2 minutes, treat the gap as GPS drift
     * and continue counting seamlessly without losing those seconds.
     */
    const val DRIFT_SMOOTHING_WINDOW_MILLIS = 2L * 60L * 1000L
    const val MAX_SINGLE_SEGMENT_MILLIS = 18L * 60L * 60L * 1000L
    const val MIDNIGHT_CARRYOVER_WINDOW_MILLIS = 12L * 60L * 60L * 1000L
    const val MAX_TRUSTED_PROXIMITY_ACCURACY_METERS = 350f
    const val EXIT_HYSTERESIS_METERS = 150.0
    private const val MIN_SEGMENT_DURATION_MILLIS = 30_000L

    private val INVALID_KEY_CHARS_REGEX = Regex("[^a-zA-Z0-9_\\-]")

    fun sanitizeMemberKey(raw: String): String {
        val cleaned = INVALID_KEY_CHARS_REGEX.replace(raw.trim(), "_").take(64)
        return cleaned.ifBlank { "device_local" }
    }

    /**
     * Records a Geofence ENTER (or manual arrival) for [deviceId] / [memberName].
     * - Duplicate ENTER while already on-site is a safe no-op (only refreshes memberName if blank).
     * - Re-entry within [DRIFT_SMOOTHING_WINDOW_MILLIS] after a recent EXIT bridges the GPS drift
     *   seamlessly so no duration is dropped.
     * - Later same-day re-entry keeps the original [LocationSession.checkInMillis] (first arrival)
     *   and accumulates on top of [LocationSession.totalMinutes].
     */
    fun applyEnter(
        existing: LocationSession?,
        deviceId: String,
        memberName: String,
        nowMillis: Long
    ): LocationSession {
        val safeId = sanitizeMemberKey(deviceId)
        val safeName = memberName.trim().ifBlank { existing?.memberName.orEmpty().ifBlank { "مصور" } }.take(80)
        val safeNow = nowMillis.coerceAtLeast(1L)

        if (existing != null && existing.isOnSite && existing.effectiveSegmentStartMillis() > 0L) {
            return existing.copy(
                deviceId = safeId,
                memberName = safeName,
                lastUpdatedMillis = safeNow
            )
        }

        val isSameLocalDay = existing != null &&
            existing.checkInMillis > 0L &&
            BookingAutoLifecycleLogic.isSameLocalDay(existing.checkInMillis, safeNow)

        if (existing != null && isSameLocalDay) {
            val gapSinceExit = if (existing.checkOutMillis > 0L) safeNow - existing.checkOutMillis else Long.MAX_VALUE
            val isDriftReEntry = gapSinceExit in 0L..DRIFT_SMOOTHING_WINDOW_MILLIS
            val nextSegmentStart = if (isDriftReEntry) existing.checkOutMillis else safeNow
            return existing.copy(
                deviceId = safeId,
                memberName = safeName,
                checkInMillis = existing.checkInMillis,
                checkOutMillis = if (isDriftReEntry) 0L else existing.checkOutMillis,
                totalMinutes = existing.totalMinutes.coerceAtLeast(0L),
                isOnSite = true,
                segmentStartMillis = nextSegmentStart,
                lastUpdatedMillis = safeNow
            )
        }

        return LocationSession(
            deviceId = safeId,
            memberName = safeName,
            checkInMillis = safeNow,
            checkOutMillis = 0L,
            totalMinutes = 0L,
            isOnSite = true,
            segmentStartMillis = safeNow,
            lastUpdatedMillis = safeNow
        )
    }

    /**
     * Records a Geofence EXIT (or manual departure) for [deviceId] / [memberName].
     * - Duplicate EXIT while already off-site is a safe no-op.
     * - Accumulates the completed segment into [LocationSession.totalMinutes].
     */
    fun applyExit(
        existing: LocationSession?,
        deviceId: String,
        memberName: String,
        nowMillis: Long
    ): LocationSession {
        val safeId = sanitizeMemberKey(deviceId)
        val safeName = memberName.trim().ifBlank { existing?.memberName.orEmpty().ifBlank { "مصور" } }.take(80)
        val safeNow = nowMillis.coerceAtLeast(1L)

        if (existing == null) {
            return LocationSession(
                deviceId = safeId,
                memberName = safeName,
                checkInMillis = 0L,
                checkOutMillis = safeNow,
                totalMinutes = 0L,
                isOnSite = false,
                segmentStartMillis = 0L,
                lastUpdatedMillis = safeNow
            )
        }

        if (!existing.isOnSite) {
            return existing.copy(
                deviceId = safeId,
                memberName = safeName,
                lastUpdatedMillis = safeNow
            )
        }

        val segStart = existing.effectiveSegmentStartMillis()
        val deltaMillis = if (segStart > 0L && safeNow > segStart) {
            (safeNow - segStart).coerceAtMost(MAX_SINGLE_SEGMENT_MILLIS)
        } else {
            0L
        }
        val addedMinutes = when {
            deltaMillis < MIN_SEGMENT_DURATION_MILLIS -> 0L
            else -> (deltaMillis / 60_000.0).roundToLong().coerceAtLeast(1L)
        }
        val newTotalMinutes = (existing.totalMinutes.coerceAtLeast(0L) + addedMinutes)
            .coerceAtMost(24L * 60L)

        return existing.copy(
            deviceId = safeId,
            memberName = safeName,
            checkInMillis = if (existing.checkInMillis > 0L) existing.checkInMillis else segStart,
            checkOutMillis = safeNow,
            totalMinutes = newTotalMinutes,
            isOnSite = false,
            segmentStartMillis = 0L,
            lastUpdatedMillis = safeNow
        )
    }

    fun applyManualOverride(
        existing: LocationSession?,
        deviceId: String,
        memberName: String,
        checkInMillis: Long,
        checkOutMillis: Long,
        totalMinutes: Long,
        isOnSite: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): LocationSession {
        val safeId = sanitizeMemberKey(deviceId)
        val safeName = memberName.trim().ifBlank { existing?.memberName.orEmpty().ifBlank { "مصور" } }.take(80)
        val safeIn = checkInMillis.coerceAtLeast(0L)
        val safeOut = if (isOnSite) 0L else checkOutMillis.coerceAtLeast(0L)
        val computedTotal = when {
            totalMinutes >= 0L -> totalMinutes
            safeIn > 0L && safeOut > safeIn -> ((safeOut - safeIn) / 60_000.0).roundToLong().coerceAtLeast(0L)
            else -> 0L
        }.coerceAtMost(24L * 60L)
        return LocationSession(
            deviceId = safeId,
            memberName = safeName,
            checkInMillis = safeIn,
            checkOutMillis = safeOut,
            totalMinutes = computedTotal,
            isOnSite = isOnSite,
            segmentStartMillis = if (isOnSite) (if (safeIn > 0L) safeIn else nowMillis) else 0L,
            lastUpdatedMillis = nowMillis.coerceAtLeast(1L)
        )
    }

    fun computeLiveElapsedMillis(
        session: LocationSession,
        nowMillis: Long = System.currentTimeMillis()
    ): Long = session.liveElapsedMillis(nowMillis)

    fun formatLiveTimerHms(elapsedMillis: Long): String {
        val totalSeconds = (elapsedMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun formatDurationLocalized(totalMinutes: Long, isEnglish: Boolean): String {
        val safeMinutes = totalMinutes.coerceAtLeast(0L)
        val hours = safeMinutes / 60L
        val mins = safeMinutes % 60L
        return if (isEnglish) {
            when {
                hours > 0L && mins > 0L -> "${hours}h ${mins}m"
                hours > 0L -> "${hours}h"
                else -> "${mins}m"
            }
        } else {
            when {
                hours > 0L && mins > 0L -> "$hours ساعة و$mins دقيقة"
                hours == 1L -> "ساعة واحدة"
                hours == 2L -> "ساعتان"
                hours in 3L..10L -> "$hours ساعات"
                hours > 10L -> "$hours ساعة"
                mins == 1L -> "دقيقة واحدة"
                mins == 2L -> "دقيقتان"
                mins in 3L..10L -> "$mins دقائق"
                else -> "$mins دقيقة"
            }
        }
    }

    /**
     * Bookings eligible for background location-to-coordinates auto-resolution:
     * any editable booking (PENDING / CONFIRMED / IN_PROGRESS) for today or upcoming days,
     * with non-blank location and missing coordinates.
     */
    fun isEligibleForAutoGeocode(
        booking: Booking,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (booking.id.isBlank() || booking.location.isBlank()) return false
        if (booking.hasResolvedVenueCoordinates()) return false
        if (!booking.statusEnum().isEditable) return false
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        return booking.sessionDateMillis >= todayStart
    }

    /**
     * Bookings eligible for arming live Android Geofences right now:
     * - Today's PENDING / CONFIRMED / IN_PROGRESS bookings with resolved coordinates
     * - Late-night shoots that started within the last 12 hours (midnight carryover)
     * - Any non-cancelled booking that currently has an active on-site session (so EXIT still fires after midnight)
     */
    /**
     * Whether this phone's user should be auto checked in to [booking]. An order that is assigned
     * to specific people only counts arrivals for them, so two orders at the same venue don't
     * both start timing when one photographer arrives. Unassigned orders count anyone, as before.
     */
    fun isAutoCheckInFor(booking: Booking, signedInEmail: String?): Boolean {
        val assigned = booking.assignedEmails.map { it.trim().lowercase() }.filter { it.isNotBlank() }
        if (assigned.isEmpty()) return true
        val me = signedInEmail?.trim()?.lowercase().orEmpty()
        return me.isNotBlank() && me in assigned
    }

    fun isEligibleForTodayGeofence(
        booking: Booking,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (booking.id.isBlank() || !booking.hasResolvedVenueCoordinates()) return false
        val status = booking.statusEnum()
        if (status == BookingStatus.CANCELLED) return false
        if (booking.activeOnSiteSessions().isNotEmpty()) return true
        if (!status.isEditable) return false
        if (BookingAutoLifecycleLogic.isSameLocalDay(booking.sessionDateMillis, nowMillis)) return true
        val elapsedSinceStart = nowMillis - booking.sessionDateMillis
        return booking.sessionDateMillis > 0L && elapsedSinceStart in 0L..MIDNIGHT_CARRYOVER_WINDOW_MILLIS
    }

    /**
     * Evaluates a direct GPS fix against a booking's venue pin with accuracy-aware enter tolerance
     * and 150m exit hysteresis to prevent GPS indoor drift false exits.
     */
    fun evaluateProximityAction(
        booking: Booking,
        deviceLat: Double,
        deviceLng: Double,
        accuracyMeters: Float = 0f,
        isCurrentlyOnSite: Boolean
    ): ProximityCheckResult? {
        if (!booking.hasResolvedVenueCoordinates()) return null
        return evaluateProximity(
            venueLat = booking.venueLat ?: return null,
            venueLng = booking.venueLng ?: return null,
            venueRadiusMeters = booking.venueRadiusMeters,
            deviceLat = deviceLat,
            deviceLng = deviceLng,
            accuracyMeters = accuracyMeters,
            isCurrentlyOnSite = isCurrentlyOnSite
        )
    }

    fun evaluateProximity(
        venueLat: Double,
        venueLng: Double,
        venueRadiusMeters: Int,
        deviceLat: Double,
        deviceLng: Double,
        accuracyMeters: Float,
        isCurrentlyOnSite: Boolean
    ): ProximityCheckResult {
        val safeRadius = venueRadiusMeters.coerceIn(100, 2000)
        val distance = EgyptVenueResolver.distanceMetersBetween(deviceLat, deviceLng, venueLat, venueLng)
        if (accuracyMeters > MAX_TRUSTED_PROXIMITY_ACCURACY_METERS) {
            return ProximityCheckResult(ProximityAction.NONE, distance, safeRadius)
        }
        val effectiveAccuracy = accuracyMeters.coerceIn(0f, 150f).toDouble()
        val enterThreshold = safeRadius + (effectiveAccuracy * 0.5).coerceAtMost(75.0)
        val exitThreshold = safeRadius + maxOf(EXIT_HYSTERESIS_METERS, effectiveAccuracy)
        val action = when {
            !isCurrentlyOnSite && distance <= enterThreshold -> ProximityAction.ENTER
            isCurrentlyOnSite && distance >= exitThreshold -> ProximityAction.EXIT
            else -> ProximityAction.NONE
        }
        return ProximityCheckResult(
            action = action,
            distanceMeters = distance,
            radiusMeters = safeRadius
        )
    }

    /**
     * Computes delay until 00:05 AM local time on the next calendar day when geofences need
     * arming (next upcoming booking day) or rollover disarming (tomorrow if today has active geofences).
     */
    fun computeNextGeofenceArmDelayMillis(
        bookings: List<Booking>,
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val tomorrowStart = BookingAutoLifecycleLogic.addLocalDays(todayStart, 1)
        val hasTodayEligible = bookings.any { isEligibleForTodayGeofence(it, nowMillis) }
        val earliestFutureDayStart = bookings
            .asSequence()
            .filter {
                it.id.isNotBlank() &&
                    it.hasResolvedVenueCoordinates() &&
                    it.statusEnum().isEditable &&
                    it.sessionDateMillis >= tomorrowStart
            }
            .map { BookingAutoLifecycleLogic.startOfTodayMillis(it.sessionDateMillis) }
            .minOrNull()

        val targetDayStart = when {
            hasTodayEligible && earliestFutureDayStart != null -> minOf(tomorrowStart, earliestFutureDayStart)
            hasTodayEligible -> tomorrowStart
            earliestFutureDayStart != null -> earliestFutureDayStart
            else -> return null
        }
        val targetTriggerMillis = targetDayStart + 5L * 60L * 1000L // 00:05 AM local time
        return (targetTriggerMillis - nowMillis).coerceAtLeast(60_000L)
    }

    fun formatDistanceLocalized(distanceMeters: Double, isEnglish: Boolean): String {
        val safe = distanceMeters.coerceAtLeast(0.0)
        return if (safe < 1000.0) {
            val meters = safe.roundToLong()
            if (isEnglish) "${meters}m" else "${meters} م"
        } else {
            val km = String.format(Locale.US, "%.1f", safe / 1000.0)
            if (isEnglish) "${km} km" else "$km كم"
        }
    }
}

enum class DeviceVenuePresenceState {
    ON_SITE_NOW,
    COMPLETED_TODAY,
    NOT_AT_VENUE_YET
}

@Immutable
data class DeviceLivePresenceStatus(
    val deviceKey: String,
    val deviceId: String,
    val photographerName: String,
    val deviceModelName: String,
    val userEmail: String,
    val isThisDevice: Boolean,
    val presenceState: DeviceVenuePresenceState,
    val activeBooking: Booking? = null,
    val activeSession: LocationSession? = null,
    val nextTodayBooking: Booking? = null,
    val appVersionName: String = "",
    val appVersionCode: Int = 0,
    val lastSeenAtMillis: Long = 0L,
    val lastSyncedAtMillis: Long = 0L,
    val autoTrackingEnabled: Boolean = true,
    val isOnlineNow: Boolean = false
)

object TeamPresenceResolver {
    const val ONLINE_THRESHOLD_MILLIS = 90_000L

    fun buildDeviceStatuses(
        connectedDevices: List<ConnectedDevice>,
        bookings: List<Booking>,
        localDeviceId: String,
        localMemberName: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        includeLocalFallback: Boolean = false,
        localUserEmail: String = "",
        localDeviceModelName: String = ""
    ): List<DeviceLivePresenceStatus> {
        val localKey = if (localDeviceId.isNotBlank()) {
            LocationSessionEngine.sanitizeMemberKey(localDeviceId)
        } else {
            ""
        }

        val devicesByKey = LinkedHashMap<String, ConnectedDevice>()
        for (device in connectedDevices) {
            if (device.deviceId.isBlank()) continue
            val key = LocationSessionEngine.sanitizeMemberKey(device.deviceId)
            val prev = devicesByKey[key]
            val currentTs = maxOf(device.lastSeenAtMillis, device.lastSyncedAtMillis)
            val prevTs = prev?.let { maxOf(it.lastSeenAtMillis, it.lastSyncedAtMillis) } ?: -1L
            if (prev == null || currentTs >= prevTs) {
                devicesByKey[key] = device
            }
        }

        val nonCancelledBookings = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED }
        val todayEligibleBookings = nonCancelledBookings
            .filter { booking ->
                LocationSessionEngine.isEligibleForTodayGeofence(booking, nowMillis) ||
                    (booking.sessionDateMillis > 0L &&
                        BookingAutoLifecycleLogic.isSameLocalDay(booking.sessionDateMillis, nowMillis))
            }
            .sortedBy { if (it.sessionDateMillis > 0L) it.sessionDateMillis else Long.MAX_VALUE }
        val nextTodayBooking = todayEligibleBookings.firstOrNull { it.statusEnum().isEditable }

        val activeByKey = LinkedHashMap<String, Pair<Booking, LocationSession>>()
        val completedTodayByKey = LinkedHashMap<String, Pair<Booking, LocationSession>>()

        for (booking in nonCancelledBookings) {
            if (booking.locationSessions.isEmpty()) continue
            for ((rawKey, session) in booking.locationSessions) {
                val key = LocationSessionEngine.sanitizeMemberKey(rawKey)
                if (session.isOnSite) {
                    val prev = activeByKey[key]
                    if (prev == null || session.lastUpdatedMillis >= prev.second.lastUpdatedMillis) {
                        activeByKey[key] = booking to session
                    }
                } else {
                    val hasActivity = session.checkInMillis > 0L ||
                        session.checkOutMillis > 0L ||
                        session.totalMinutes > 0L
                    val isRelevantToday =
                        BookingAutoLifecycleLogic.isSameLocalDay(booking.sessionDateMillis, nowMillis) ||
                            (session.lastUpdatedMillis > 0L &&
                                BookingAutoLifecycleLogic.isSameLocalDay(session.lastUpdatedMillis, nowMillis)) ||
                            (session.checkInMillis > 0L &&
                                BookingAutoLifecycleLogic.isSameLocalDay(session.checkInMillis, nowMillis))
                    if (hasActivity && isRelevantToday) {
                        val prev = completedTodayByKey[key]
                        if (prev == null || session.lastUpdatedMillis >= prev.second.lastUpdatedMillis) {
                            completedTodayByKey[key] = booking to session
                        }
                    }
                }
            }
        }

        val allKeys = LinkedHashSet<String>().apply {
            addAll(devicesByKey.keys)
            addAll(activeByKey.keys)
            addAll(completedTodayByKey.keys)
            if (includeLocalFallback && localKey.isNotBlank()) {
                add(localKey)
            }
        }

        val statuses = allKeys.map { key ->
            val device = devicesByKey[key]
            val activePair = activeByKey[key]
            val completedPair = completedTodayByKey[key]
            val isThisDevice = localKey.isNotBlank() && key == localKey

            val presenceState = when {
                activePair != null -> DeviceVenuePresenceState.ON_SITE_NOW
                completedPair != null -> DeviceVenuePresenceState.COMPLETED_TODAY
                else -> DeviceVenuePresenceState.NOT_AT_VENUE_YET
            }
            val focusPair = activePair ?: completedPair

            val resolvedPhotographerName = listOfNotNull(
                focusPair?.second?.memberName?.trim()?.takeIf { it.isNotEmpty() },
                device?.memberName?.trim()?.takeIf { it.isNotEmpty() },
                if (isThisDevice) localMemberName.trim().takeIf { it.isNotEmpty() } else null,
                device?.deviceName?.trim()?.takeIf { it.isNotEmpty() },
                device?.userEmail?.substringBefore("@")?.trim()?.takeIf { it.isNotEmpty() }
            ).firstOrNull() ?: "مصور"

            val serverUpdatedMillis = device?.updatedAt?.toDate()?.time ?: 0L
            val lastSeen = maxOf(
                serverUpdatedMillis,
                device?.lastSeenAtMillis ?: 0L,
                device?.lastSyncedAtMillis ?: 0L,
                activePair?.second?.lastUpdatedMillis ?: 0L,
                completedPair?.second?.lastUpdatedMillis ?: 0L
            )
            val isOnlineNow = isThisDevice ||
                (lastSeen > 0L && (nowMillis - lastSeen) <= ONLINE_THRESHOLD_MILLIS)

            DeviceLivePresenceStatus(
                deviceKey = key,
                deviceId = device?.deviceId?.ifBlank { key } ?: key,
                photographerName = resolvedPhotographerName,
                deviceModelName = device?.deviceName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: if (isThisDevice) localDeviceModelName.trim() else "",
                userEmail = device?.userEmail?.trim()?.takeIf { it.isNotEmpty() }
                    ?: if (isThisDevice) localUserEmail.trim() else "",
                isThisDevice = isThisDevice,
                presenceState = presenceState,
                activeBooking = focusPair?.first,
                activeSession = focusPair?.second,
                nextTodayBooking = nextTodayBooking,
                appVersionName = device?.appVersionName.orEmpty().trim(),
                appVersionCode = device?.appVersionCode ?: 0,
                lastSeenAtMillis = lastSeen,
                lastSyncedAtMillis = device?.lastSyncedAtMillis ?: 0L,
                autoTrackingEnabled = device?.autoTrackingEnabled ?: true,
                isOnlineNow = isOnlineNow
            )
        }

        return statuses.sortedWith(
            compareBy<DeviceLivePresenceStatus> { it.presenceState.ordinal }
                .thenBy { status ->
                    if (status.presenceState == DeviceVenuePresenceState.ON_SITE_NOW) {
                        val checkIn = status.activeSession?.checkInMillis ?: 0L
                        if (checkIn > 0L) checkIn else Long.MAX_VALUE
                    } else {
                        0L
                    }
                }
                .thenByDescending { status ->
                    if (status.presenceState == DeviceVenuePresenceState.NOT_AT_VENUE_YET && status.isOnlineNow) {
                        1
                    } else {
                        0
                    }
                }
                .thenByDescending { status ->
                    if (status.presenceState == DeviceVenuePresenceState.NOT_AT_VENUE_YET && status.isThisDevice) {
                        1
                    } else {
                        0
                    }
                }
                .thenByDescending { it.lastSeenAtMillis }
                .thenBy { it.photographerName }
        )
    }

    fun notYetArrivedDevicesForBooking(
        booking: Booking,
        connectedDevices: List<ConnectedDevice>
    ): List<ConnectedDevice> {
        if (connectedDevices.isEmpty()) return emptyList()
        val arrivedKeys = booking.locationSessions.entries
            .filter { (_, session) ->
                session.isOnSite ||
                    session.checkInMillis > 0L ||
                    session.checkOutMillis > 0L ||
                    session.totalMinutes > 0L
            }
            .mapTo(HashSet()) { (rawKey, _) -> LocationSessionEngine.sanitizeMemberKey(rawKey) }

        val assigned = booking.assignedEmails
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .toSet()
        // People who already arrived on another device are not waiting either.
        val arrivedEmails = connectedDevices
            .filter { LocationSessionEngine.sanitizeMemberKey(it.deviceId) in arrivedKeys }
            .mapNotNull { it.userEmail.trim().lowercase().takeIf(String::isNotBlank) }
            .toSet()

        return connectedDevices
            .filter { it.deviceId.isNotBlank() && LocationSessionEngine.sanitizeMemberKey(it.deviceId) !in arrivedKeys }
            .filter { device ->
                val email = device.userEmail.trim().lowercase()
                // Once the order is assigned, only the people on it are expected at the venue.
                (assigned.isEmpty() || email in assigned) && email !in arrivedEmails
            }
            .sortedByDescending { maxOf(it.lastSeenAtMillis, it.lastSyncedAtMillis) }
            // One row per person: the same account on two phones (or a reinstalled
            // iPhone web app) shows once, with its most recent device.
            .distinctBy { device -> device.userEmail.trim().lowercase().ifBlank { device.deviceId } }
    }

    fun formatRelativeSeenLabel(
        lastSeenMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        isEnglish: Boolean = false
    ): String {
        if (lastSeenMillis <= 0L) return ""
        val diffMillis = (nowMillis - lastSeenMillis).coerceAtLeast(0L)
        if (diffMillis < ONLINE_THRESHOLD_MILLIS) {
            return if (isEnglish) "Active now" else "متصل الآن"
        }
        val diffMins = diffMillis / 60_000L
        return when {
            diffMins < 60L -> if (isEnglish) "${diffMins}m ago" else "منذ $diffMins د"
            diffMins < 24L * 60L -> {
                val hours = (diffMins / 60L).coerceAtLeast(1L)
                if (isEnglish) "${hours}h ago" else "منذ $hours س"
            }
            else -> {
                val days = (diffMins / (24L * 60L)).coerceAtLeast(1L)
                if (isEnglish) "${days}d ago" else "منذ $days ي"
            }
        }
    }
}
