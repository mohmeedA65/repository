package com.example

import com.example.data.BookingStatus
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentStatus
import com.example.data.PhotographerOrders
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotographerOrdersTest {
    private val cairo = TimeZone.getTimeZone("Africa/Cairo")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 19): Long =
        Calendar.getInstance(cairo).apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    private val now = at(2026, 12, 17, 15)

    private fun order(
        id: String,
        date: Long,
        fee: Double = 1000.0,
        paid: Boolean = false,
        status: CrewAssignmentStatus = CrewAssignmentStatus.ASSIGNED,
        cancelled: Boolean = false
    ) = CrewAssignment(
        id = "${id}__x",
        bookingId = id,
        sessionDateMillis = date,
        fee = fee,
        feePaid = paid,
        status = status.name,
        bookingStatus = if (cancelled) BookingStatus.CANCELLED.name else BookingStatus.CONFIRMED.name
    )

    @Test
    fun `cash held is what they collected and did not hand over yet`() {
        val summary = PhotographerOrders.summarize(
            listOf(
                order("a", at(2026, 12, 10)).copy(collectedAmount = 6000.0),
                order("b", at(2026, 12, 11)).copy(collectedAmount = 3000.0, cashHandedOver = true),
                order("c", at(2026, 12, 12)).copy(clientDue = 4000.0)
            ),
            now,
            cairo
        )
        assertEquals(6000.0, summary.cashHeld, 0.0)
    }

    @Test
    fun `owed counts unpaid live orders only`() {
        val summary = PhotographerOrders.summarize(
            listOf(
                order("a", at(2026, 12, 18), fee = 1500.0),
                order("b", at(2026, 12, 10), fee = 700.0, status = CrewAssignmentStatus.DONE),
                order("c", at(2026, 12, 5), fee = 650.0, paid = true, status = CrewAssignmentStatus.DONE),
                order("d", at(2026, 12, 20), fee = 900.0, cancelled = true)
            ),
            now,
            cairo
        )
        assertEquals(2200.0, summary.owed, 0.001)
        assertEquals(650.0, summary.paid, 0.001)
        // Sending an order is receiving it, so nothing waits to be confirmed.
        assertEquals(0, summary.newCount)
    }

    @Test
    fun `upcoming is soonest first, from today on, and not finished`() {
        val summary = PhotographerOrders.summarize(
            listOf(
                order("later", at(2026, 12, 25)),
                order("today", at(2026, 12, 17, 9), status = CrewAssignmentStatus.ACCEPTED),
                order("doneToday", at(2026, 12, 17, 11), status = CrewAssignmentStatus.DONE),
                order("yesterday", at(2026, 12, 16)),
                order("tomorrow", at(2026, 12, 18))
            ),
            now,
            cairo
        )
        assertEquals(listOf("today", "tomorrow", "later"), summary.upcoming.map { it.bookingId })
        assertEquals("today", summary.next?.bookingId)
        assertEquals(listOf("doneToday", "yesterday"), summary.past.map { it.bookingId })
    }

    @Test
    fun `no orders means nothing next`() {
        val summary = PhotographerOrders.summarize(emptyList(), now, cairo)
        assertNull(summary.next)
        assertEquals(0.0, summary.owed, 0.0)
    }

    @Test
    fun `days until counts calendar days`() {
        assertEquals(0, PhotographerOrders.daysUntil(at(2026, 12, 17, 23), now, cairo))
        assertEquals(1, PhotographerOrders.daysUntil(at(2026, 12, 18, 1), now, cairo))
        assertEquals(8, PhotographerOrders.daysUntil(at(2026, 12, 25), now, cairo))
        assertEquals(-1, PhotographerOrders.daysUntil(at(2026, 12, 16, 23), now, cairo))
    }
}
