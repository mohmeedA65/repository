package com.example

import com.example.data.StoredRecords
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Date

/** One value of the wrong kind in one record costs only that value, never the list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StoredRecordsTest {

    @Test
    fun `an order keeps everything that can still be read`() {
        val made = Timestamp(Date(1_700_000_000_000L))
        val order = StoredRecords.bookingFromFields(
            "b1",
            mapOf(
                "receiptNumber" to "FS-1", "clientName" to "منى", "clientPhone" to "01012345678", "totalAmount" to "5000.5",
                "depositAmount" to 1000L, "sessionDateMillis" to 1_800_000_000_000L, "status" to "PENDING",
                "updatedAt" to 1_700_000_000_000L, "createdAt" to made, "venueLat" to Double.NaN, "notes" to null,
                "assignedEmails" to listOf("k@x.com"), "crewFees" to mapOf("k@x.com" to 300L),
                "locationSessions" to mapOf(
                    "good" to mapOf("memberName" to "كريم", "checkInMillis" to 5L, "isOnSite" to true),
                    "broken" to "x"
                )
            )
        )
        assertEquals("b1", order.id)
        assertEquals("منى", order.clientName)
        assertEquals(5000.5, order.totalAmount, 0.0)
        assertEquals(1000.0, order.depositAmount, 0.0)
        assertEquals(1_800_000_000_000L, order.sessionDateMillis)
        assertEquals("PENDING", order.status)
        assertEquals(made, order.createdAt)
        assertNull(order.updatedAt)
        assertNull(order.venueLat)
        assertEquals(mapOf("k@x.com" to 300.0), order.crewFees)
        assertEquals(setOf("good"), order.locationSessions.keys)
    }

    @Test
    fun `a repair sends only the broken values, never a payment that another phone may have changed`() {
        val session = mapOf("memberName" to "كريم", "checkInMillis" to 5L, "isOnSite" to true)
        val clean = mapOf(
            "clientName" to "منى", "totalAmount" to 5000.5, "depositAmount" to 1000.0, "paymentHistory" to "", "status" to "PENDING",
            "crewFees" to mapOf("k@x.com" to 300.0), "assignedEmails" to listOf("k@x.com"), "hasExplicitTime" to true
        )
        val stored = mapOf(
            "clientName" to "منى", "totalAmount" to "5000.5", "depositAmount" to 1000L, "paymentHistory" to "", "status" to "CONFIRMED",
            "crewFees" to mapOf("k@x.com" to 300L), "assignedEmails" to listOf("k@x.com"), "hasExplicitTime" to null,
            "locationSessions" to mapOf("good" to session, "broken" to "x", "half-1" to session + ("checkInMillis" to "5"))
        )
        val sessions = mapOf("good" to session, "half-1" to session)
        val repairs = StoredRecords.repairsOf(stored, clean, sessions)
        assertEquals(setOf("totalAmount", "locationSessions.broken", "locationSessions.half-1"), repairs.keys)
        assertEquals(5000.5, repairs["totalAmount"])
        assertEquals(session, repairs["locationSessions.half-1"])

        assertEquals(mapOf("locationSessions" to sessions), StoredRecords.repairsOf(mapOf("locationSessions" to "x"), clean, sessions))
        assertTrue("an order that can be read needs nothing", StoredRecords.repairs("users/o/bookings/b1", clean, sessions).isEmpty())
    }

    @Test
    fun `a photographer's copy keeps its own numbers`() {
        val copy = StoredRecords.assignmentFromFields(
            "b1_k",
            mapOf(
                "ownerUid" to "o", "bookingId" to "b1", "memberEmail" to "k@x.com", "clientName" to "منى", "fee" to 300L,
                "clientDue" to 4000.5, "collectedAmount" to "250", "status" to "DONE", "locationSessions" to "broken"
            )
        )
        assertEquals("b1_k", copy.id)
        assertEquals("b1", copy.bookingId)
        assertEquals(300.0, copy.fee, 0.0)
        assertEquals(4000.5, copy.clientDue, 0.0)
        assertEquals(250.0, copy.cashToHandOver(), 0.0)
        assertEquals("DONE", copy.status)
        assertTrue(copy.locationSessions.isEmpty())
    }
}
