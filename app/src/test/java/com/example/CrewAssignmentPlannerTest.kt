package com.example

import com.example.data.Booking
import com.example.data.asSeenByMember
import com.example.data.BookingStatus
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentOp
import com.example.data.CrewAssignmentPlanner
import com.example.data.CrewAssignmentStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrewAssignmentPlannerTest {

    private val owner = "owner_uid"
    private val ahmed = "ahmed@gmail.com"
    private val sara = "sara@gmail.com"

    private fun booking(
        id: String = "b1",
        crew: List<String> = listOf(ahmed),
        fees: Map<String, Double> = mapOf(ahmed to 1500.0),
        date: Long = 1_800_000_000_000L,
        status: BookingStatus = BookingStatus.CONFIRMED
    ) = Booking(
        id = id,
        userId = owner,
        receiptNumber = "FS-1",
        clientName = "أحمد علي",
        clientPhone = "01001234567",
        occasionType = "زفاف",
        packageName = "باقة ذهبية",
        sessionDateMillis = date,
        location = "قاعة الماسة",
        totalAmount = 20_000.0,
        depositAmount = 5_000.0,
        photographerFee = 900.0,
        status = status.name,
        assignedEmails = crew,
        crewFees = fees,
        crewNote = "الزفة والكوشة"
    )

    /** What the member's copy looks like after the planner's create ran. */
    private fun created(b: Booking, email: String, names: Map<String, String> = emptyMap()): CrewAssignment {
        val op = CrewAssignmentPlanner.plan(owner, listOf(b), emptyList(), names)
            .filterIsInstance<CrewAssignmentOp.Create>()
            .first { it.fields["memberEmail"] == email }
        val f = op.fields
        return CrewAssignment(
            id = op.assignmentId,
            ownerUid = f["ownerUid"] as String,
            bookingId = f["bookingId"] as String,
            memberEmail = f["memberEmail"] as String,
            memberName = f["memberName"] as String,
            receiptNumber = f["receiptNumber"] as String,
            clientName = f["clientName"] as String,
            clientPhone = f["clientPhone"] as String,
            clientPhone2 = f["clientPhone2"] as String,
            occasionType = f["occasionType"] as String,
            packageName = f["packageName"] as String,
            sessionDateMillis = f["sessionDateMillis"] as Long,
            hasExplicitTime = f["hasExplicitTime"] as Boolean,
            location = f["location"] as String,
            venueLat = f["venueLat"] as Double?,
            venueLng = f["venueLng"] as Double?,
            venueRadiusMeters = f["venueRadiusMeters"] as Int,
            crewNote = f["crewNote"] as String,
            reminderMinutesBefore = f["reminderMinutesBefore"] as Long,
            bookingStatus = f["bookingStatus"] as String,
            fee = f["fee"] as Double,
            clientDue = f["clientDue"] as Double,
            orderTotal = f["orderTotal"] as Double,
            orderPaid = f["orderPaid"] as Double,
            clientNotes = f["clientNotes"] as String
        )
    }

    @Test
    fun clientBalance_goesToTheFirstPersonOnTheOrder_only() {
        val b = booking(crew = listOf(ahmed, sara), fees = mapOf(ahmed to 1500.0, sara to 800.0))
        val byEmail = CrewAssignmentPlanner.plan(owner, listOf(b), emptyList(), emptyMap())
            .filterIsInstance<CrewAssignmentOp.Create>().associateBy { it.fields["memberEmail"] }
        assertEquals(15_000.0, byEmail[ahmed]!!.fields["clientDue"])
        assertEquals(0.0, byEmail[sara]!!.fields["clientDue"])

        // When the client pays more, the photographer's copy follows.
        val existing = created(b, ahmed)
        val paidMore = b.copy(depositAmount = 14_000.0)
        val update = CrewAssignmentPlanner.plan(owner, listOf(paidMore), listOf(existing), emptyMap())
            .filterIsInstance<CrewAssignmentOp.Update>().single { it.assignmentId == existing.id }
        assertEquals(mapOf<String, Any?>("clientDue" to 6_000.0, "orderPaid" to 14_000.0), update.changedFields)

        // A cancelled order has nothing to collect.
        val cancelled = CrewAssignmentPlanner.plan(owner, listOf(b.copy(status = BookingStatus.CANCELLED.name)), emptyList(), emptyMap())
            .filterIsInstance<CrewAssignmentOp.Create>().first { it.fields["memberEmail"] == ahmed }
        assertEquals(0.0, cancelled.fields["clientDue"])
    }

    @Test
    fun newOrder_createsOneCopyPerMember_withTheirFeeAndTheOrdersMoney_butNoOtherFees() {
        val b = booking(crew = listOf(ahmed, sara), fees = mapOf(ahmed to 1500.0, sara to 800.0))
        val ops = CrewAssignmentPlanner.plan(owner, listOf(b), emptyList(), mapOf(ahmed to "أحمد", sara to "سارة"))
        assertEquals(2, ops.size)
        val byEmail = ops.filterIsInstance<CrewAssignmentOp.Create>().associateBy { it.fields["memberEmail"] }
        assertEquals(1500.0, byEmail[ahmed]!!.fields["fee"])
        assertEquals(800.0, byEmail[sara]!!.fields["fee"])
        assertEquals("أحمد", byEmail[ahmed]!!.fields["memberName"])
        for (op in byEmail.values) {
            assertEquals(20_000.0, op.fields["orderTotal"])
            assertEquals(5_000.0, op.fields["orderPaid"])
            assertFalse(op.fields.containsKey("crewFees"))
            assertFalse(op.fields.containsKey("paymentHistory"))
            assertFalse(op.fields.containsKey("status"))
            assertFalse(op.fields.containsKey("feePaid"))
        }
    }

    @Test
    fun unchangedOrder_writesNothing() {
        val b = booking()
        val existing = created(b, ahmed)
        assertTrue(CrewAssignmentPlanner.plan(owner, listOf(b), listOf(existing), emptyMap()).isEmpty())
    }

    @Test
    fun changedDateOrFee_updatesOnlyThoseFields_andKeepsMemberProgress() {
        val b = booking()
        val existing = created(b, ahmed).copy(status = CrewAssignmentStatus.ACCEPTED.name, feePaid = true)
        val moved = booking(date = b.sessionDateMillis + 86_400_000L, fees = mapOf(ahmed to 2000.0))
        val ops = CrewAssignmentPlanner.plan(owner, listOf(moved), listOf(existing), emptyMap())
        assertEquals(1, ops.size)
        val update = ops.single() as CrewAssignmentOp.Update
        assertEquals(setOf("sessionDateMillis", "fee"), update.changedFields.keys)
    }

    @Test
    fun cancellingOrder_tellsTheMember() {
        val b = booking()
        val existing = created(b, ahmed)
        val ops = CrewAssignmentPlanner.plan(owner, listOf(booking(status = BookingStatus.CANCELLED)), listOf(existing), emptyMap())
        val update = ops.single() as CrewAssignmentOp.Update
        assertEquals(mapOf<String, Any?>("bookingStatus" to "CANCELLED", "clientDue" to 0.0), update.changedFields)
    }

    @Test
    fun memberTakenOff_losesTheirCopy_deletedBooking_isCheckedFirst() {
        val b = booking(crew = listOf(ahmed, sara), fees = emptyMap())
        val a = created(b, ahmed)
        val s = created(b, sara)
        val onlyAhmed = booking(crew = listOf(ahmed), fees = emptyMap())
        val removed = CrewAssignmentPlanner.plan(owner, listOf(onlyAhmed), listOf(a, s), emptyMap())
        assertTrue(removed.any { it is CrewAssignmentOp.Delete && it.assignmentId == s.id })

        val gone = CrewAssignmentPlanner.plan(owner, emptyList(), listOf(a), emptyMap())
        assertEquals(listOf(CrewAssignmentOp.DeleteIfBookingGone(a.id, "b1")), gone)
    }

    @Test
    fun singlePhotographer_withoutPerMemberFee_usesTheBookingPhotographerFee() {
        val b = booking(fees = emptyMap())
        val op = CrewAssignmentPlanner.plan(owner, listOf(b), emptyList(), emptyMap()).single() as CrewAssignmentOp.Create
        assertEquals(900.0, op.fields["fee"])
        val two = booking(crew = listOf(ahmed, sara), fees = emptyMap())
        val ops = CrewAssignmentPlanner.plan(owner, listOf(two), emptyList(), emptyMap()).filterIsInstance<CrewAssignmentOp.Create>()
        assertTrue(ops.all { it.fields["fee"] == 0.0 })
    }

    @Test
    fun removedMember_holdingClientCash_keepsTheirCopyUntilTheAdminReceivesIt() {
        val copy = created(booking(), ahmed)
        val holding = copy.copy(collectedAmount = 6_000.0)
        val unassigned = booking().copy(assignedEmails = listOf(sara))
        val ops = CrewAssignmentPlanner.plan(owner, listOf(unassigned), listOf(holding), emptyMap())
        assertTrue(ops.none { it is CrewAssignmentOp.Delete && it.assignmentId == holding.id })
        val strip = ops.filterIsInstance<CrewAssignmentOp.Update>().single { it.assignmentId == holding.id }
        assertEquals(BookingStatus.CANCELLED.name, strip.changedFields["bookingStatus"])
        assertEquals("", strip.changedFields["clientPhone"])
        assertEquals("", strip.changedFields["location"])
        val handedOver = holding.copy(cashHandedOver = true)
        val ops2 = CrewAssignmentPlanner.plan(owner, listOf(unassigned), listOf(handedOver), emptyMap())
        assertTrue(ops2.any { it is CrewAssignmentOp.Delete && it.assignmentId == holding.id })
    }

    @Test
    fun assignmentId_isStableAndMatchesTheWebApp() {
        // Same value is asserted in web/src/lib/__tests__/crew.test.ts
        assertEquals("b1__ahmed_gmail_com_0440ca27", CrewAssignmentPlanner.assignmentId("b1", "Ahmed@Gmail.com"))
        assertTrue(CrewAssignmentPlanner.assignmentId("b1", "a.b@x.com") != CrewAssignmentPlanner.assignmentId("b1", "a_b@x.com"))
    }

    @Test
    fun memberBooking_carriesTheOrdersMoney_soRemindersShowTheBalance() {
        val copy = created(booking(), ahmed).copy(status = CrewAssignmentStatus.DONE.name)
        val asBooking = copy.toMemberBooking()
        assertEquals(20_000.0, asBooking.totalAmount, 0.0)
        assertEquals(5_000.0, asBooking.depositAmount, 0.0)
        assertEquals(BookingStatus.COMPLETED.name, asBooking.status)
        assertEquals(listOf(ahmed), asBooking.assignedEmails)
        assertEquals(booking().notes, asBooking.notes)
        assertEquals("الزفة والكوشة", asBooking.crewNote)
    }

    @Test
    fun `a photographer's receipt has the order's real amounts and none of the studio's own`() {
        val order = Booking(
            id = "b1", totalAmount = 7000.0, depositAmount = 3000.0, printCost = 400.0, photographerFee = 1000.0,
            paymentHistory = "1|3000|CASH|", notes = "على الإيصال", crewNote = "صور العيلة", followUpNote = "x",
            assignedEmails = listOf("k@x.com", "s@x.com"), crewFees = mapOf("k@x.com" to 600.0, "s@x.com" to 400.0)
        ).asSeenByMember("k@x.com")
        assertEquals(7000.0, order.totalAmount, 0.0)
        assertEquals(4000.0, order.remainingAmount(), 0.0)
        assertEquals(0.0, order.printCost + order.photographerFee, 0.0)
        assertEquals("", order.paymentHistory + order.followUpNote)
        assertEquals("على الإيصال", order.notes)
        assertEquals(listOf("k@x.com"), order.assignedEmails)
        assertEquals(mapOf("k@x.com" to 600.0), order.crewFees)
    }
}
