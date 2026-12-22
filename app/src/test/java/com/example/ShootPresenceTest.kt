package com.example

import com.example.data.Booking
import com.example.location.PresenceFix
import com.example.location.PresenceVerdict
import com.example.location.PresenceWatch
import com.example.location.ShootPresenceLogic
import com.example.notifications.CrewOrderChange
import com.example.notifications.CrewOrderNews
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShootPresenceTest {
    private val lat = 30.0459
    private val lng = 31.2326
    private val arrived = 1_800_000_000_000L
    private val min = 60_000L
    private val watch = PresenceWatch(segmentStartMillis = arrived, lastInsideAtMillis = arrived)

    private fun at(minutes: Double, away: Boolean, accuracy: Float = 20f) =
        PresenceFix(if (away) 30.0700 else lat, lng, accuracy, arrived + (minutes * min).toLong())

    private fun PresenceWatch.see(fix: PresenceFix, confirm: Int = 2) =
        ShootPresenceLogic.step(this, fix, lat, lng, 250, confirm)

    @Test
    fun leavingIsRecordedAtTheFirstPositionOutsideOnceASecondAgrees() {
        val inside = watch.see(at(60.0, away = false))
        assertEquals(PresenceVerdict.INSIDE, inside.verdict)
        val first = inside.watch.see(at(61.0, away = true))
        assertEquals(PresenceVerdict.MAYBE_LEFT, first.verdict)
        val second = first.watch.see(at(61.2, away = true))
        assertEquals(PresenceVerdict.LEFT, second.verdict)
        assertEquals(arrived + 61 * min, second.leftAtMillis)
    }

    @Test
    fun oneWrongPositionDoesNotEndTheShoot() {
        val jump = watch.see(at(10.0, away = true))
        val back = jump.watch.see(at(10.3, away = false))
        assertEquals(PresenceVerdict.INSIDE, back.verdict)
        assertEquals(0L, back.watch.outsideSinceMillis)
        assertEquals(PresenceVerdict.MAYBE_LEFT, back.watch.see(at(20.0, away = true)).verdict)
    }

    @Test
    fun aRoughOrOldPositionSaysNothing() {
        assertEquals(PresenceVerdict.UNSURE, watch.see(at(5.0, away = true, accuracy = 900f)).verdict)
        // Home, from before the arrival: the last known position the phone hands out when it has no new one.
        assertEquals(PresenceVerdict.UNSURE, watch.see(at(-90.0, away = true), confirm = 1).verdict)
    }

    @Test
    fun aCheckInMadeByHandAtAWronglyPinnedVenueStaysOpen() {
        val byHand = PresenceWatch(segmentStartMillis = arrived, seenInside = false)
        var state = byHand
        repeat(5) { state = state.see(at(it + 1.0, away = true)).also { s -> assertEquals(PresenceVerdict.UNSURE, s.verdict) }.watch }
        assertEquals(byHand, ShootPresenceLogic.noteLeftEvent(byHand, arrived + min))
        // Once a position puts them at the venue, leaving is recorded as usual.
        val confirmed = state.see(at(10.0, away = false)).watch
        assertEquals(PresenceVerdict.LEFT, confirmed.see(at(11.0, away = true)).watch.see(at(12.0, away = true)).verdict)
    }

    @Test
    fun aLateCheckKeepsTheTimeOfTheEarlierLeftEvent() {
        val noted = ShootPresenceLogic.noteLeftEvent(watch, arrived + 120 * min)
        // The app is opened three hours later, at home.
        val opened = noted.see(at(300.0, away = true), confirm = 1)
        assertEquals(PresenceVerdict.LEFT, opened.verdict)
        assertEquals(arrived + 120 * min, opened.leftAtMillis)
    }

    @Test
    fun anUnconfirmedDepartureIsAcceptedAfterAFewMinutes() {
        val noted = ShootPresenceLogic.noteLeftEvent(watch, arrived + 30 * min)
        assertNull(ShootPresenceLogic.acceptUnconfirmed(noted, arrived + 33 * min))
        assertEquals(arrived + 30 * min, ShootPresenceLogic.acceptUnconfirmed(noted, arrived + 36 * min))
        assertNull(ShootPresenceLogic.acceptUnconfirmed(watch, arrived + 36 * min))
    }

    @Test
    fun aTimeGuessedAfterALongSilenceIsMarkedForReview() {
        assertFalse(ShootPresenceLogic.isUncertain(watch.copy(lastInsideAtMillis = arrived + 200 * min), arrived + 202 * min))
        assertTrue(ShootPresenceLogic.isUncertain(watch, arrived + 200 * min))
    }

    @Test
    fun arrivalIsLookedForAroundTheBookedTimeOnly() {
        val hour = 60 * min
        assertTrue(ShootPresenceLogic.isArrivalExpected(arrived, hasExplicitTime = true, nowMillis = arrived - 3 * hour))
        assertFalse(ShootPresenceLogic.isArrivalExpected(arrived, hasExplicitTime = true, nowMillis = arrived - 6 * hour))
        assertFalse(ShootPresenceLogic.isArrivalExpected(arrived, hasExplicitTime = true, nowMillis = arrived + 13 * hour))
        assertTrue(ShootPresenceLogic.isArrivalExpected(arrived, hasExplicitTime = false, nowMillis = arrived - 10 * hour))
    }

    @Test
    fun aPhotographerIsToldOnlyWhatChangedAhead() {
        val day = 24 * 60 * min
        fun order(id: String, date: Long, place: String = "قاعة", status: String = "CONFIRMED") =
            Booking(id = id, clientName = id, sessionDateMillis = date, location = place, status = status)
        val before = listOf(
            order("same", arrived + day), order("moved", arrived + day), order("place", arrived + day),
            order("gone", arrived + 2 * day), order("old", arrived - 5 * day), order("done", arrived + day, status = "COMPLETED"),
            order("finishedToday", arrived)
        )
        val after = listOf(
            order("same", arrived + day), order("moved", arrived + 3 * day), order("place", arrived + day, "المعادي"),
            order("new", arrived + day), order("newButPast", arrived - 5 * day),
            order("finishedToday", arrived, status = "COMPLETED")
        )
        val changes = CrewOrderNews.changes(before, after, arrived).associate { it.second.id to it.first }
        assertEquals(
            mapOf(
                "moved" to CrewOrderChange.MOVED, "place" to CrewOrderChange.MOVED,
                "new" to CrewOrderChange.NEW, "gone" to CrewOrderChange.GONE
            ),
            changes
        )
        assertTrue(CrewOrderNews.changes(null, after, arrived).isEmpty())
    }
}
