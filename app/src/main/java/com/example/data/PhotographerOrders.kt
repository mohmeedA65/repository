package com.example.data

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

/** What a photographer's home shows: what they are owed, the orders ahead, and the ones behind. */
data class PhotographerOrdersSummary(
    /** Fees for their live orders that the admin has not marked paid yet. */
    val owed: Double,
    val paid: Double,
    /** Orders they have not confirmed receiving yet. */
    val newCount: Int,
    /** Not finished and not before today, soonest first. */
    val upcoming: List<CrewAssignment>,
    /** Finished, cancelled, or from an earlier day, newest first. */
    val past: List<CrewAssignment>,
    /** Cash they took from clients and have not handed to the admin yet. */
    val cashHeld: Double = 0.0
) {
    val next: CrewAssignment? get() = upcoming.firstOrNull()
}

object PhotographerOrders {

    fun summarize(
        assignments: Collection<CrewAssignment>,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): PhotographerOrdersSummary {
        val live = assignments.filterNot { it.isCancelled() }
        val startOfToday = startOfDay(nowMillis, timeZone)
        val (upcoming, past) = assignments.partition { order ->
            !order.isCancelled() &&
                order.statusEnum() != CrewAssignmentStatus.DONE &&
                (order.sessionDateMillis <= 0L || order.sessionDateMillis >= startOfToday)
        }
        return PhotographerOrdersSummary(
            owed = live.filter { !it.feePaid }.sumOf { it.fee },
            paid = live.filter { it.feePaid }.sumOf { it.fee },
            newCount = live.count { it.statusEnum() == CrewAssignmentStatus.ASSIGNED },
            upcoming = upcoming.sortedWith(
                compareBy<CrewAssignment> { if (it.sessionDateMillis <= 0L) Long.MAX_VALUE else it.sessionDateMillis }
                    .thenBy { it.bookingId }
            ),
            past = past.sortedWith(compareByDescending<CrewAssignment> { it.sessionDateMillis }.thenBy { it.bookingId }),
            cashHeld = live.sumOf { it.cashToHandOver() }
        )
    }

    /** Calendar days from today to the shoot's day: 0 today, 1 tomorrow, negative when it has passed. */
    fun daysUntil(sessionMillis: Long, nowMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): Int {
        val diff = startOfDay(sessionMillis, timeZone) - startOfDay(nowMillis, timeZone)
        // Rounded so a daylight-saving day of 23 or 25 hours still counts as one day.
        return (diff / DAY_MILLIS.toDouble()).roundToInt()
    }

    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

    private fun startOfDay(millis: Long, timeZone: TimeZone): Long =
        Calendar.getInstance(timeZone).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
}
