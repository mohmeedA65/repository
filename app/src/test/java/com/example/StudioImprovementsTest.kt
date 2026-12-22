package com.example

import com.example.data.AppInviteText
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DayScheduleText
import com.example.data.DeliveryStage
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.PendingDeliveries
import com.example.data.StudioProfile
import com.example.data.WhatsAppTemplates
import com.example.ui.BookingFilter
import com.example.ui.BookingListLogic
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioImprovementsTest {
    private fun at(day: Int, hour: Int = 18, month: Int = Calendar.DECEMBER): Long =
        Calendar.getInstance().apply { clear(); set(2026, month, day, hour, 0, 0) }.timeInMillis

    private val now = at(22, 9)

    private fun reminder(sessionMillis: Long): String = WhatsAppTemplates
        .buildForBooking(Booking(id = "b", clientName = "ندى", sessionDateMillis = sessionMillis), StudioProfile(), now)
        .first { it.id == "reminder_24h" }.message

    @Test
    fun `team cost is the members' fees when set, otherwise the single fee`() {
        val single = Booking(totalAmount = 5000.0, photographerFee = 700.0, printCost = 300.0)
        assertEquals(700.0, single.crewCost(), 0.0)
        assertEquals(4000.0, single.financials().netProfit, 0.0)

        val team = single.copy(crewFees = mapOf("a@x.com" to 900.0, "b@x.com" to 600.0))
        assertEquals(1500.0, team.crewCost(), 0.0)
        assertEquals(3200.0, team.financials().netProfit, 0.0)
        assertEquals(700.0, single.copy(crewFees = mapOf("a@x.com" to 0.0)).crewCost(), 0.0)
    }

    @Test
    fun `month report counts the members' fees`() {
        val booking = Booking(
            id = "b", totalAmount = 5000.0, crewFees = mapOf("a@x.com" to 900.0),
            status = BookingStatus.CONFIRMED.name, sessionDateMillis = at(20)
        )
        val report = ExpenseAndTeamAnalytics.computeFinancialReport(listOf(booking), emptyList(), 2026, Calendar.DECEMBER)
        assertEquals(900.0, report.photographerFees, 0.0)
    }

    @Test
    fun `reminder names the real day`() {
        assertTrue(reminder(at(22)).contains("اليوم بإذن الله"))
        assertTrue(reminder(at(23)).contains("غداً بإذن الله"))
        assertTrue(reminder(at(24)).contains("بعد غد بإذن الله"))
        assertFalse(reminder(at(29)).contains("غد"))
        assertTrue(reminder(0L).contains("نود تحديد موعد"))
    }

    @Test
    fun `day schedule lists only that day's live shoots and never prices`() {
        val list = listOf(
            Booking(id = "1", clientName = "ندى", sessionDateMillis = at(22, 20), totalAmount = 98765.0, location = "القاهرة", assignedEmails = listOf("k@x.com")),
            Booking(id = "2", clientName = "سارة", sessionDateMillis = at(22, 14), depositAmount = 98765.0),
            Booking(id = "3", clientName = "منى", sessionDateMillis = at(22, 12), hasExplicitTime = false),
            Booking(id = "4", clientName = "ملغي", sessionDateMillis = at(22), status = BookingStatus.CANCELLED.name),
            Booking(id = "5", clientName = "بكرة", sessionDateMillis = at(23))
        )
        assertEquals(listOf("2", "1", "3"), DayScheduleText.forDay(list, now).map { it.id })
        val text = DayScheduleText.build(list, now) { "كريم" }
        assertTrue(text.contains("الفريق: كريم"))
        assertTrue(text.contains("الوقت لسه ما اتحددش: منى"))
        assertFalse(text.contains("98765") || text.contains("98,765") || text.contains("ملغي"))
        assertEquals("", DayScheduleText.build(list, at(25)) { it })
    }

    @Test
    fun `delivery backlog skips delivered, future, cancelled and very old untracked orders`() {
        fun order(day: Long, stage: DeliveryStage = DeliveryStage.NOT_STARTED, status: BookingStatus = BookingStatus.COMPLETED) =
            Booking(sessionDateMillis = day, deliveryStage = stage.name, status = status.name)
        assertTrue(PendingDeliveries.isPending(order(at(10)), now))
        assertTrue(PendingDeliveries.isPending(order(at(1, month = Calendar.JUNE), DeliveryStage.EDITING), now))
        assertFalse(PendingDeliveries.isPending(order(at(1, month = Calendar.JUNE)), now))
        assertFalse(PendingDeliveries.isPending(order(at(10), DeliveryStage.DELIVERED), now))
        assertFalse(PendingDeliveries.isPending(order(at(28), status = BookingStatus.CONFIRMED), now))
        assertFalse(PendingDeliveries.isPending(order(at(10), status = BookingStatus.CANCELLED), now))
        assertEquals(1, BookingListLogic.filterAndSort(listOf(order(at(10)), order(0L)), "", BookingFilter.TO_DELIVER, now).size)
    }

    @Test
    fun `app invite has both links and the member's own gmail`() {
        val text = AppInviteText.build("karim@example.com")
        assertTrue(text.contains(AppInviteText.ANDROID_URL) && text.contains(AppInviteText.IPHONE_URL))
        assertTrue(text.contains("karim@example.com"))
    }

    @Test
    fun teamPeopleShowsEachPersonOnceWithOnlyTheirOwnShoot() {
        val now = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 12) }.timeInMillis
        fun device(id: String, email: String, name: String, seen: Long) = com.example.data.ConnectedDevice(
            deviceId = id, deviceName = "Phone $id", memberName = name, userEmail = email, lastSeenAtMillis = seen
        )
        val bookings = listOf(
            Booking(id = "b1", clientName = "Nada", sessionDateMillis = now + 60_000, status = "CONFIRMED", assignedEmails = listOf("Karim@test.com"))
        )
        val statuses = com.example.location.TeamPresenceResolver.buildDeviceStatuses(
            connectedDevices = listOf(
                device("a1", "owner@test.com", "Mohamed", now),
                device("a2", "owner@test.com", "Mohamed", now - 900_000),
                device("k1", "karim@test.com", "K", now - 900_000)
            ),
            bookings = bookings, localDeviceId = "a1", nowMillis = now
        )
        val people = com.example.location.TeamPeople.build(
            statuses,
            listOf(
                com.example.data.StudioMember(memberEmail = "karim@test.com", label = "Karim Samy"),
                com.example.data.StudioMember(memberEmail = "sara@test.com", label = "Sara Ali"),
                com.example.data.StudioMember(memberEmail = "old@test.com", label = "Old", active = false)
            ),
            bookings, now
        )
        assertEquals(listOf("Mohamed", "Karim Samy", "Sara Ali"), people.map { it.name })
        assertEquals(listOf(2, 1, 0), people.map { it.devices.size })
        assertEquals(listOf(null, "b1", null), people.map { it.nextToday?.id })
        assertTrue(people.first().isMe)
        assertEquals("KS", com.example.location.TeamPeople.initials("Karim Samy"))
        assertEquals("ك", com.example.location.TeamPeople.initials("كريم سامي"))
    }
}
