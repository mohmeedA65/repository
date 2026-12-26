package com.example.data

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import com.example.ui.i18n.AppLocalization
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/** Where a team member is with one order they were sent. */
enum class CrewAssignmentStatus(val arabicLabel: String, val englishLabel: String) {
    ASSIGNED("جديد، لسه ما استلمش", "New, not received yet"),
    ACCEPTED("اتبعتله الأوردر", "Sent to them"),
    DONE("خلّص التصوير", "Done");

    fun label(): String = AppLocalization.tr(arabicLabel, englishLabel)

    companion object {
        fun fromRaw(raw: String?): CrewAssignmentStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ASSIGNED
    }
}

/**
 * One team member's copy of one order, at `users/{owner}/assignments/{id}`.
 *
 * The admin's app writes it from the booking (see [CrewAssignmentPlanner]): the client's details, the
 * order's price, what was paid and the notes, plus the member's own fee. The booking itself (other
 * members' fees, payment history, studio costs) stays admin-only.
 */
@Keep
@Immutable
@IgnoreExtraProperties
data class CrewAssignment(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val bookingId: String = "",
    val memberEmail: String = "",
    val memberName: String = "",
    val receiptNumber: String = "",
    val clientName: String = "",
    val clientPhone: String = "",
    val clientPhone2: String = "",
    val occasionType: String = "",
    val packageName: String = "",
    val sessionDateMillis: Long = 0L,
    val hasExplicitTime: Boolean = true,
    val location: String = "",
    val venueLat: Double? = null,
    val venueLng: Double? = null,
    val venueRadiusMeters: Int = 250,
    val crewNote: String = "",
    val reminderMinutesBefore: Long = 1440L,
    val bookingStatus: String = BookingStatus.CONFIRMED.name,
    val fee: Double = 0.0,
    val feePaid: Boolean = false,
    val status: String = CrewAssignmentStatus.ASSIGNED.name,
    val acceptedAtMillis: Long = 0L,
    val doneAtMillis: Long = 0L,
    val locationSessions: Map<String, LocationSession> = emptyMap(),
    /** What the client still owes on the order, for the member who collects it (the first on the order). */
    val clientDue: Double = 0.0,
    /** The order's price and what the client paid so far, so the photographer knows the money. */
    val orderTotal: Double = 0.0,
    val orderPaid: Double = 0.0,
    /** The order's notes, as the admin wrote them. */
    val clientNotes: String = "",
    /** What the member says they took from the client, and when. */
    val collectedAmount: Double = 0.0,
    val collectedAtMillis: Long = 0L,
    /** The admin has received that cash from the member. */
    val cashHandedOver: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /** Cash this member is holding for the studio: collected but not handed over yet. */
    fun cashToHandOver(): Double = if (cashHandedOver) 0.0 else collectedAmount.coerceAtLeast(0.0)

    /** Orders sent before "sent = received" still say ASSIGNED; they count as received. */
    fun statusEnum(): CrewAssignmentStatus =
        CrewAssignmentStatus.fromRaw(status).let { if (it == CrewAssignmentStatus.ASSIGNED) CrewAssignmentStatus.ACCEPTED else it }

    /** What the client still owes on the whole order. */
    fun orderRemaining(): Double = (orderTotal - orderPaid).coerceAtLeast(0.0)
    fun isCancelled(): Boolean = BookingStatus.fromRaw(bookingStatus) == BookingStatus.CANCELLED

    /**
     * The member's screens are built for bookings, so a member sees each assignment as a booking,
     * with the order's total and paid amounts, for the receipt and what the client still owes.
     */
    fun toMemberBooking(): Booking = Booking(
        id = bookingId,
        userId = ownerUid,
        receiptNumber = receiptNumber,
        clientName = clientName,
        clientPhone = clientPhone,
        clientPhone2 = clientPhone2,
        occasionType = occasionType,
        packageName = packageName.ifBlank { occasionType },
        sessionDateMillis = sessionDateMillis,
        hasExplicitTime = hasExplicitTime,
        location = location,
        photographerName = memberName,
        status = when {
            isCancelled() -> BookingStatus.CANCELLED.name
            statusEnum() == CrewAssignmentStatus.DONE -> BookingStatus.COMPLETED.name
            else -> BookingStatus.fromRaw(bookingStatus).let {
                if (it == BookingStatus.COMPLETED) BookingStatus.CONFIRMED.name else it.name
            }
        },
        reminderMinutesBefore = reminderMinutesBefore,
        // So the photographer's reminder and widget show what the client still owes.
        totalAmount = orderTotal,
        depositAmount = orderPaid,
        // The receipt prints this; what the studio asks of the member stays in crewNote.
        notes = clientNotes,
        crewNote = crewNote,
        venueLat = venueLat,
        venueLng = venueLng,
        venueRadiusMeters = venueRadiusMeters,
        locationSessions = locationSessions,
        assignedEmails = listOf(memberEmail),
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}

/**
 * An order as a photographer may see it: its total and what was paid, but not what the studio spends
 * or plans for itself, nor who else is on it and for how much.
 */
fun Booking.asSeenByMember(email: String?): Booking = copy(
    extrasSummary = "",
    extrasTotal = 0.0,
    printCost = 0.0,
    photographerFee = 0.0,
    paymentHistory = "",
    followUpNote = "",
    assignedEmails = assignedEmails.filter { it == email },
    crewFees = crewFees.filterKeys { it == email }
)

/** A write the admin's app makes so every member's copy matches the bookings. */
sealed class CrewAssignmentOp {
    abstract val assignmentId: String

    data class Create(override val assignmentId: String, val fields: Map<String, Any?>) : CrewAssignmentOp()
    data class Update(override val assignmentId: String, val changedFields: Map<String, Any?>) : CrewAssignmentOp()

    /** The booking is gone from the list; the repository checks the server before deleting. */
    data class DeleteIfBookingGone(override val assignmentId: String, val bookingId: String) : CrewAssignmentOp()

    /** The member was taken off the order. */
    data class Delete(override val assignmentId: String) : CrewAssignmentOp()
}

object CrewAssignmentPlanner {

    /** Stable id shared with the web app: `{bookingId}__{email letters}_{fnv32 of email}`. */
    fun assignmentId(bookingId: String, memberEmail: String): String {
        val email = memberEmail.trim().lowercase()
        val readable = email.map { if (it in 'a'..'z' || it in '0'..'9') it else '_' }.joinToString("").take(40)
        return "${bookingId.take(60)}__${readable}_${fnv1a32Hex(email)}"
    }

    fun fnv1a32Hex(text: String): String {
        var hash = 0x811c9dc5.toInt()
        for (byte in text.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (byte.toInt() and 0xff)
            hash *= 0x01000193
        }
        return "%08x".format(hash)
    }

    /**
     * The member's fee for this order: what the admin typed for them, or, for an order with one
     * photographer and no per-member fee yet, the booking's photographer fee.
     */
    fun feeFor(booking: Booking, email: String, crewCount: Int): Double {
        val explicit = booking.crewFees.entries.firstOrNull { it.key.equals(email, ignoreCase = true) }?.value
        val fee = explicit ?: if (crewCount == 1) booking.photographerFee else 0.0
        return fee.coerceIn(0.0, 100_000_000.0)
    }

    /** The fields the admin owns on a member's copy (never status, check-ins or paid flag). */
    fun adminFields(
        ownerUid: String,
        booking: Booking,
        email: String,
        memberName: String,
        crewCount: Int,
        collectsFromClient: Boolean = crewCount == 1
    ): Map<String, Any?> {
        val due = if (collectsFromClient && BookingStatus.fromRaw(booking.status) != BookingStatus.CANCELLED) {
            booking.remainingAmount().coerceIn(0.0, 100_000_000.0)
        } else {
            0.0
        }
        val (phone1, phone2) = StudioPhoneUtils.splitBookingPhones(booking.clientPhone, booking.clientPhone2)
        val hasVenue = booking.hasResolvedVenueCoordinates()
        return linkedMapOf(
            "ownerUid" to ownerUid,
            "bookingId" to booking.id,
            "memberEmail" to email,
            "memberName" to memberName.trim().take(100),
            "receiptNumber" to booking.receiptNumber.trim().take(40),
            "clientName" to booking.clientName.trim().take(100).ifBlank { "-" },
            "clientPhone" to phone1.take(30),
            "clientPhone2" to phone2.take(30),
            "occasionType" to booking.occasionType.trim().take(80),
            "packageName" to booking.packageName.trim().take(120),
            "sessionDateMillis" to booking.sessionDateMillis.coerceAtLeast(0L),
            "hasExplicitTime" to booking.hasExplicitTime,
            "location" to booking.location.trim().take(200),
            "venueLat" to if (hasVenue) booking.venueLat else null,
            "venueLng" to if (hasVenue) booking.venueLng else null,
            "venueRadiusMeters" to booking.venueRadiusMeters.coerceIn(50, 5000),
            "crewNote" to booking.crewNote.trim().take(1000),
            "reminderMinutesBefore" to booking.reminderMinutesBefore.coerceIn(0L, 43_200L),
            "bookingStatus" to BookingStatus.fromRaw(booking.status).name,
            "fee" to feeFor(booking, email, crewCount),
            "clientDue" to due,
            "orderTotal" to booking.totalAmount.coerceIn(0.0, 100_000_000.0),
            "orderPaid" to booking.depositAmount.coerceIn(0.0, 100_000_000.0),
            "clientNotes" to booking.notes.trim().take(2000)
        )
    }

    private fun currentValue(a: CrewAssignment, key: String): Any? = when (key) {
        "ownerUid" -> a.ownerUid
        "bookingId" -> a.bookingId
        "memberEmail" -> a.memberEmail
        "memberName" -> a.memberName
        "receiptNumber" -> a.receiptNumber
        "clientName" -> a.clientName
        "clientPhone" -> a.clientPhone
        "clientPhone2" -> a.clientPhone2
        "occasionType" -> a.occasionType
        "packageName" -> a.packageName
        "sessionDateMillis" -> a.sessionDateMillis
        "hasExplicitTime" -> a.hasExplicitTime
        "location" -> a.location
        "venueLat" -> a.venueLat
        "venueLng" -> a.venueLng
        "venueRadiusMeters" -> a.venueRadiusMeters
        "crewNote" -> a.crewNote
        "reminderMinutesBefore" -> a.reminderMinutesBefore
        "bookingStatus" -> a.bookingStatus
        "fee" -> a.fee
        "clientDue" -> a.clientDue
        "orderTotal" -> a.orderTotal
        "orderPaid" -> a.orderPaid
        "clientNotes" -> a.clientNotes
        else -> null
    }

    private fun sameValue(current: Any?, wanted: Any?): Boolean {
        if (current is Number && wanted is Number) return kotlin.math.abs(current.toDouble() - wanted.toDouble()) < 0.005
        return current == wanted
    }

    /**
     * Works out the writes that make the assignments match the bookings: a copy for every member
     * on every order, updated when the order changes, and removed when the member is taken off.
     */
    fun plan(
        ownerUid: String,
        bookings: List<Booking>,
        existing: List<CrewAssignment>,
        memberNames: Map<String, String>
    ): List<CrewAssignmentOp> {
        val ops = mutableListOf<CrewAssignmentOp>()
        val existingById = existing.associateBy { it.id }
        val wantedIds = HashSet<String>()
        val bookingIds = bookings.mapTo(HashSet()) { it.id }

        for (booking in bookings) {
            if (booking.id.isBlank()) continue
            val crew = booking.assignedEmails
                .map { it.trim().lowercase() }
                .filter { it.contains('@') }
                .distinct()
                .take(10)
            for (email in crew) {
                val id = assignmentId(booking.id, email)
                wantedIds += id
                val name = memberNames[email]?.takeIf { it.isNotBlank() } ?: email.substringBefore('@')
                // The first person on the order collects what the client still owes.
                val fields = adminFields(ownerUid, booking, email, name, crew.size, collectsFromClient = email == crew.first())
                val current = existingById[id]
                if (current == null) {
                    ops += CrewAssignmentOp.Create(id, fields)
                } else {
                    val changed = fields.filter { (key, value) -> !sameValue(currentValue(current, key), value) }
                    if (changed.isNotEmpty()) ops += CrewAssignmentOp.Update(id, changed)
                }
            }
        }
        for (assignment in existing) {
            if (assignment.id in wantedIds) continue
            // Taken off the order while still holding the client's money: keep the copy until the
            // admin receives it, or the record of that cash would be lost. It no longer carries the
            // client's contact details or the venue, and reads as cancelled so the member's phone
            // stops reminding and tracking it.
            if (assignment.bookingId in bookingIds && assignment.cashToHandOver() > 0.0) {
                val stripped = mapOf<String, Any?>(
                    "bookingStatus" to BookingStatus.CANCELLED.name,
                    "clientPhone" to "", "clientPhone2" to "", "location" to "",
                    "venueLat" to null, "venueLng" to null, "crewNote" to "", "clientNotes" to ""
                )
                val changed = stripped.filter { (key, value) -> !sameValue(currentValue(assignment, key), value) }
                if (changed.isNotEmpty()) ops += CrewAssignmentOp.Update(assignment.id, changed)
                continue
            }
            ops += if (assignment.bookingId in bookingIds) {
                CrewAssignmentOp.Delete(assignment.id)
            } else {
                CrewAssignmentOp.DeleteIfBookingGone(assignment.id, assignment.bookingId)
            }
        }
        return ops
    }
}
