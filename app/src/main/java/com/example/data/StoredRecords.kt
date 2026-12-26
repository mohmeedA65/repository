package com.example.data

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.QuerySnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads what the cloud holds, one record at a time.
 *
 * Firestore's own list reader gives up on the whole list when a single record has one value of the wrong
 * kind, so one damaged order used to leave every phone with no orders at all. Here only that value is lost,
 * and [damaged] names the record so the person can check it.
 */
internal object StoredRecords {
    private const val TAG = "StoredRecords"
    private val _damaged = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Record path to the client's name (or title) of everything that could not be read as it should. */
    val damaged: StateFlow<Map<String, String>> = _damaged.asStateFlow()

    fun bookings(snapshot: QuerySnapshot): List<Booking> = snapshot.documents.mapNotNull(::booking)

    fun booking(doc: DocumentSnapshot): Booking? = read(doc, Booking::clientName, ::bookingFromFields)

    fun assignments(snapshot: QuerySnapshot): List<CrewAssignment> = snapshot.documents.mapNotNull(::assignment)

    fun assignment(doc: DocumentSnapshot): CrewAssignment? = read(doc, CrewAssignment::clientName, ::assignmentFromFields)

    fun followUps(snapshot: QuerySnapshot): List<FollowUpTask> =
        snapshot.documents.mapNotNull { doc -> read(doc, FollowUpTask::clientName) { id, f -> StudioLocalSnapshotCache.parseFollowUps(listOfOne(id, f)).first() } }

    fun packages(snapshot: QuerySnapshot): List<StudioPackage> =
        snapshot.documents.mapNotNull { doc -> read(doc, StudioPackage::name) { id, f -> StudioLocalSnapshotCache.parsePackages(listOfOne(id, f)).first() } }

    fun expenses(snapshot: QuerySnapshot): List<StudioExpense> =
        snapshot.documents.mapNotNull { doc -> read(doc, StudioExpense::title) { id, f -> StudioLocalSnapshotCache.parseExpenses(listOfOne(id, f)).first() } }

    /** For lists nobody edits by hand: a record that cannot be read is left out, and the rest still show. */
    inline fun <reified T : Any> readable(snapshot: QuerySnapshot): List<T> = snapshot.documents.mapNotNull { doc ->
        runCatching { doc.toObject(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .onFailure { Log.w("StoredRecords", "Left out a record that cannot be read: ${doc.reference.path}", it) }
            .getOrNull()
    }

    private inline fun <reified T : Any> read(doc: DocumentSnapshot, name: (T) -> String, rescue: (String, Map<String, Any?>) -> T): T? {
        if (!doc.exists()) return null
        val path = doc.reference.path
        val failure = try {
            val value = doc.toObject(T::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (path in _damaged.value) _damaged.update { it - path }
            return value
        } catch (e: RuntimeException) {
            e
        }
        Log.w(TAG, "A stored record has a value of the wrong kind: $path", failure)
        val rescued = runCatching { rescue(doc.id, doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).orEmpty()) }.getOrNull()
        val label = rescued?.let(name).orEmpty()
        if (_damaged.value[path] != label) _damaged.update { it + (path to label) }
        return rescued
    }

    fun bookingFromFields(id: String, fields: Map<String, Any?>): Booking =
        StudioLocalSnapshotCache.parseBookings(listOfOne(id, fields)).first()

    fun assignmentFromFields(id: String, fields: Map<String, Any?>): CrewAssignment {
        val o = asJson(id, fields)
        val asOrder = StudioLocalSnapshotCache.parseBookings(JSONArray().put(o)).first()
        return CrewAssignment(
            id = id,
            ownerUid = o.optString("ownerUid", ""),
            bookingId = o.optString("bookingId", ""),
            memberEmail = o.optString("memberEmail", ""),
            memberName = o.optString("memberName", ""),
            receiptNumber = asOrder.receiptNumber,
            clientName = asOrder.clientName,
            clientPhone = asOrder.clientPhone,
            clientPhone2 = asOrder.clientPhone2,
            occasionType = asOrder.occasionType,
            packageName = asOrder.packageName,
            sessionDateMillis = asOrder.sessionDateMillis,
            hasExplicitTime = asOrder.hasExplicitTime,
            location = asOrder.location,
            venueLat = asOrder.venueLat,
            venueLng = asOrder.venueLng,
            venueRadiusMeters = asOrder.venueRadiusMeters,
            crewNote = asOrder.crewNote,
            reminderMinutesBefore = asOrder.reminderMinutesBefore,
            bookingStatus = o.optString("bookingStatus", BookingStatus.CONFIRMED.name),
            fee = o.optDouble("fee", 0.0),
            feePaid = o.optBoolean("feePaid", false),
            status = o.optString("status", CrewAssignmentStatus.ASSIGNED.name),
            acceptedAtMillis = o.optLong("acceptedAtMillis", 0L),
            doneAtMillis = o.optLong("doneAtMillis", 0L),
            locationSessions = asOrder.locationSessions,
            clientDue = o.optDouble("clientDue", 0.0),
            orderTotal = o.optDouble("orderTotal", 0.0),
            orderPaid = o.optDouble("orderPaid", 0.0),
            clientNotes = o.optString("clientNotes", ""),
            collectedAmount = o.optDouble("collectedAmount", 0.0),
            collectedAtMillis = o.optLong("collectedAtMillis", 0L),
            cashHandedOver = o.optBoolean("cashHandedOver", false),
            createdAt = asOrder.createdAt,
            updatedAt = asOrder.updatedAt
        )
    }

    private fun listOfOne(id: String, fields: Map<String, Any?>): JSONArray = JSONArray().put(asJson(id, fields))

    /** The shape the phone's own copy is kept in, where every value is read with a fallback. */
    private fun asJson(id: String, fields: Map<String, Any?>): JSONObject = JSONObject().apply {
        fields.forEach { (key, value) ->
            when (value) {
                null -> Unit
                is Timestamp -> put("${key}Ms", value.toDate().time)
                is Number -> if (value.toDouble().isFinite()) put(key, value)
                else -> put(key, JSONObject.wrap(value))
            }
        }
        put("id", id)
    }
}
