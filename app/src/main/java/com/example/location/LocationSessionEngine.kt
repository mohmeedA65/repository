package com.example.location

import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.LocationSession
import java.util.Locale
import kotlin.math.roundToLong

object LocationSessionEngine {
    /**
     * If a photographer exits and re-enters within 2 minutes, treat the gap as GPS drift
     * and continue counting seamlessly without losing those seconds.
     */
    const val DRIFT_SMOOTHING_WINDOW_MILLIS = 2L * 60L * 1000L
    const val MAX_SINGLE_SEGMENT_MILLIS = 18L * 60L * 60L * 1000L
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
     * active (CONFIRMED / IN_PROGRESS) for today or upcoming days, non-blank location, missing coords.
     */
    fun isEligibleForAutoGeocode(
        booking: Booking,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (booking.id.isBlank() || booking.location.isBlank()) return false
        if (booking.hasResolvedVenueCoordinates()) return false
        val status = booking.statusEnum()
        if (status != BookingStatus.CONFIRMED && status != BookingStatus.IN_PROGRESS) return false
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        return booking.sessionDateMillis >= todayStart
    }

    /**
     * Bookings eligible for arming live Android Geofences right now:
     * today's confirmed or in-progress bookings with resolved coordinates.
     */
    fun isEligibleForTodayGeofence(
        booking: Booking,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (booking.id.isBlank() || !booking.hasResolvedVenueCoordinates()) return false
        val status = booking.statusEnum()
        if (status != BookingStatus.CONFIRMED && status != BookingStatus.IN_PROGRESS) return false
        return BookingAutoLifecycleLogic.isSameLocalDay(booking.sessionDateMillis, nowMillis)
    }
}
