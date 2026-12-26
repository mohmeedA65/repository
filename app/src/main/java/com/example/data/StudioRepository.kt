package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.location.LocationSessionEngine
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.i18n.AppLocalization
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.random.Random

data class SheetImportSummary(
    val importedCount: Int = 0,
    val updatedCount: Int = 0
)

class StudioRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val workspaceOwnerId: String? = null,
    private val isNetworkAvailable: () -> Boolean = { true }
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        isNetworkAvailable = { GoogleSheetsSyncClient.isNetworkAvailable(context.applicationContext) }
    )

    companion object {
        private const val TAG = "StudioRepository"
        private const val OFFLINE_WRITE_TIMEOUT_MS = 2_500L
        private const val IMPORT_BATCH = 400

        fun normalizeReceiptKey(receiptNumber: String): String =
            StudioDigits.normalizeToLatin(receiptNumber).trim().lowercase(Locale.US)

        fun deterministicSheetDocId(receiptNumber: String): String {
            val norm = normalizeReceiptKey(receiptNumber)
            val safe = norm.replace(Regex("[^a-zA-Z0-9_-]"), "_").trim('_').take(80)
            val hash = (norm.hashCode() and 0x7FFFFFFF).toString(36)
            return if (safe.isNotEmpty()) "sheet_${safe}_$hash" else "sheet_$hash"
        }

        fun filterImportableSheetRows(
            sheetBookings: List<Booking>,
            deletedReceiptNumbers: Collection<String>
        ): List<Booking> {
            val deletedSet = deletedReceiptNumbers.map { normalizeReceiptKey(it) }.filter { it.isNotBlank() }.toSet()
            val seen = HashSet<String>()
            return sheetBookings.filter { row ->
                val key = normalizeReceiptKey(row.receiptNumber)
                key.isNotBlank() && key !in deletedSet && seen.add(key)
            }
        }
    }

    private fun Throwable.isFirestorePermissionDenied(): Boolean =
        generateSequence(this) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .any { it.code == FirebaseFirestoreException.Code.PERMISSION_DENIED }

    private fun requireSignedInUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException(AppLocalization.tr("يجب تسجيل الدخول بحساب Google أولاً.", "Please sign in with Google first."))
    }

    private fun requireUserId(): String {
        val signedInUid = requireSignedInUserId()
        return workspaceOwnerId?.takeIf { it.isNotBlank() } ?: signedInUid
    }

    private suspend fun Task<Void>.awaitWriteOrLocalQueue(
        docPath: String,
        operation: OperationType,
        timeoutMs: Long = OFFLINE_WRITE_TIMEOUT_MS
    ) {
        if (!isNetworkAvailable()) {
            addOnFailureListener { err ->
                Log.w(TAG, "Deferred offline Firestore write failed at $docPath", err)
                runCatching { handleFirestoreError(err, operation, docPath) }
            }
            return
        }
        val confirmed = withTimeoutOrNull(timeoutMs) {
            await()
            true
        }
        if (confirmed == null) {
            Log.i(TAG, "Firestore write queued locally for $docPath; will sync automatically")
            addOnFailureListener { err ->
                Log.w(TAG, "Deferred Firestore write failed at $docPath", err)
                runCatching { handleFirestoreError(err, operation, docPath) }
            }
        }
    }

    private suspend fun documentExistsOfflineSafe(docRef: DocumentReference): Boolean {
        if (!isNetworkAvailable()) {
            return runCatching { docRef.get(Source.CACHE).await().exists() }.getOrDefault(false)
        }
        return runCatching {
            withTimeoutOrNull(OFFLINE_WRITE_TIMEOUT_MS) { docRef.get().await().exists() }
                ?: docRef.get(Source.CACHE).await().exists()
        }.getOrElse {
            runCatching { docRef.get(Source.CACHE).await().exists() }.getOrDefault(false)
        }
    }

    /**
     * Live bookings of the workspace. A photographer passes [onlyAssignedToEmail]: the rules
     * only let them query the bookings whose `assignedEmails` contains their own address.
     */
    fun observeBookings(userId: String, onlyAssignedToEmail: String? = null): Flow<List<Booking>> = callbackFlow<QuerySnapshot> {
        val uid = requireUserId()
        check(uid == userId) { AppLocalization.tr("عدم تطابق هوية المستخدم.", "User identity mismatch.") }
        val path = "users/$uid/bookings"
        val collection = db.collection("users").document(uid).collection("bookings")
        val assignedEmail = onlyAssignedToEmail?.let { StudioAccessLinkCodec.normalizeEmail(it) }
        val query = if (assignedEmail != null) {
            collection.whereArrayContains("assignedEmails", assignedEmail)
        } else {
            collection
        }
        val registration = query
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (auth.currentUser != null) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    close(error)
                    return@addSnapshotListener
                }
                if (snapshot != null) trySend(snapshot)
            }
        awaitClose { registration.remove() }
    }
        .conflate()
        // Thousands of orders take seconds to read, too long for the thread that draws the screen.
        .map { snapshot ->
            snapshot.toObjects(Booking::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.sessionDateMillis }
        }
        .flowOn(Dispatchers.Default)

    fun observeFollowUpTasks(userId: String): Flow<List<FollowUpTask>> = callbackFlow {
        val uid = requireUserId()
        check(uid == userId) { AppLocalization.tr("عدم تطابق هوية المستخدم.", "User identity mismatch.") }
        val path = "users/$uid/followups"
        val registration = db.collection("users").document(uid).collection("followups")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (auth.currentUser != null) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    close(error)
                    return@addSnapshotListener
                }
                val list = snapshot?.toObjects(
                    FollowUpTask::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.sortedWith(
                    compareBy<FollowUpTask> { it.done }
                        .thenBy { it.dueDateMillis }
                ).orEmpty()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    fun observePackages(userId: String): Flow<List<StudioPackage>> = callbackFlow {
        val uid = requireUserId()
        check(uid == userId) { AppLocalization.tr("عدم تطابق هوية المستخدم.", "User identity mismatch.") }
        val path = "users/$uid/packages"
        val registration = db.collection("users").document(uid).collection("packages")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (auth.currentUser != null) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    close(error)
                    return@addSnapshotListener
                }
                val list = snapshot?.toObjects(
                    StudioPackage::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.sortedBy { it.price }.orEmpty()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    fun observeExpenses(userId: String): Flow<List<StudioExpense>> = callbackFlow {
        val uid = requireUserId()
        check(uid == userId) { AppLocalization.tr("عدم تطابق هوية المستخدم.", "User identity mismatch.") }
        val path = "users/$uid/expenses"
        val registration = db.collection("users").document(uid).collection("expenses")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (auth.currentUser != null) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    close(error)
                    return@addSnapshotListener
                }
                val list = snapshot?.toObjects(
                    StudioExpense::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.sortedByDescending { it.dateMillis }.orEmpty()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    fun observeStudioProfile(userId: String): Flow<StudioProfile> = callbackFlow {
        val uid = requireUserId()
        check(uid == userId) { AppLocalization.tr("عدم تطابق هوية المستخدم.", "User identity mismatch.") }
        val path = "users/$uid/settings/studio"
        val registration = db.collection("users").document(uid)
            .collection("settings").document("studio")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (auth.currentUser != null) {
                        handleFirestoreError(error, OperationType.GET, path)
                    }
                    close(error)
                    return@addSnapshotListener
                }
                val profile = if (snapshot != null && snapshot.exists()) {
                    snapshot.toObject(
                        StudioProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: StudioProfile(userId = uid)
                } else {
                    StudioProfile(userId = uid)
                }
                trySend(profile)
            }
        awaitClose { registration.remove() }
    }

    fun generateReceiptNumber(existingReceiptNumbers: Collection<String> = emptyList()): String {
        val yearShort = Calendar.getInstance().get(Calendar.YEAR) % 100
        val existingNorm = existingReceiptNumbers.mapTo(HashSet()) { normalizeReceiptKey(it) }
        repeat(24) {
            val suffix = Random.nextInt(100_000, 999_999)
            val candidate = "FS-$yearShort$suffix"
            if (normalizeReceiptKey(candidate) !in existingNorm) {
                return candidate
            }
        }
        val tsTail = (System.currentTimeMillis() % 1_000_000L).toString().padStart(6, '0')
        return "FS-$yearShort$tsTail"
    }

    suspend fun createBooking(booking: Booking): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings"
        return try {
            val uid = requireUserId()
            val cleanClientName = booking.clientName.trim().take(100)
            val cleanPackageName = booking.packageName.trim().take(120)
            require(cleanClientName.isNotEmpty()) { AppLocalization.tr("يرجى إدخال اسم العميل", "Please enter the client name") }
            require(cleanPackageName.isNotEmpty()) { AppLocalization.tr("يرجى إدخال نوع السيشن أو الباقة", "Please enter the session type or package") }

            val docRef = db.collection("users").document(uid).collection("bookings").document()
            docPath = docRef.path

            val payload = newBookingFields(booking, uid)
            val hasExtendedLocationFields = payload.containsKey("venueLat") ||
                payload.containsKey("locationSessions") ||
                payload.containsKey("assignedEmails") ||
                payload.containsKey("crewNote")
            try {
                docRef.set(payload).awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
            } catch (e: Exception) {
                if (hasExtendedLocationFields && e.isFirestorePermissionDenied()) {
                    // Older deployed rules do not know these fields yet
                    val compatPayload = payload.toMutableMap().apply {
                        remove("venueLat")
                        remove("venueLng")
                        remove("venueRadiusMeters")
                        remove("locationSessions")
                        remove("assignedEmails")
                        remove("crewFees")
                        remove("crewNote")
                    }
                    docRef.set(compatPayload).awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
                } else {
                    throw e
                }
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    /** Every field of a new order, cleaned the way the rules expect. */
    private fun newBookingFields(booking: Booking, uid: String): MutableMap<String, Any> {
        val receiptNo = booking.receiptNumber.trim().ifBlank { generateReceiptNumber() }.take(40)
        val total = booking.totalAmount.coerceIn(0.0, 100_000_000.0)
        val deposit = booking.depositAmount.coerceIn(0.0, 100_000_000.0)
        val extrasTotal = booking.extrasTotal.coerceIn(0.0, 100_000_000.0)
        val printCost = booking.printCost.coerceIn(0.0, 100_000_000.0)
        val photographerFee = booking.photographerFee.coerceIn(0.0, 100_000_000.0)
        val reminder = booking.reminderMinutesBefore.coerceIn(0L, 43_200L)
        val paymentMethod = PaymentMethod.fromRaw(booking.paymentMethod).name
        val status = BookingStatus.fromRaw(booking.status).name
        val (cleanPhone1, cleanPhone2) = StudioPhoneUtils.splitBookingPhones(
            booking.clientPhone,
            booking.clientPhone2
        )

        val payload = mutableMapOf<String, Any>(
            "userId" to uid,
            "receiptNumber" to receiptNo,
            "clientName" to booking.clientName.trim().take(100),
            "clientPhone" to cleanPhone1.take(30),
            "clientPhone2" to cleanPhone2.take(30),
            "occasionType" to booking.occasionType.trim().take(80),
            "packageName" to booking.packageName.trim().take(120),
            "sessionDateMillis" to booking.sessionDateMillis.coerceAtLeast(0L),
            "hasExplicitTime" to booking.hasExplicitTime,
            "deliveryDate" to booking.deliveryDate.trim().take(40),
            "location" to booking.location.trim().take(200),
            "totalAmount" to total,
            "depositAmount" to deposit,
            "extrasSummary" to booking.extrasSummary.trim().take(1000),
            "extrasTotal" to extrasTotal,
            "photographerName" to booking.photographerName.trim().take(100),
            "printCost" to printCost,
            "photographerFee" to photographerFee,
            "paymentMethod" to paymentMethod,
            "status" to status,
            "reminderMinutesBefore" to reminder,
            "notes" to booking.notes.trim().take(1000),
            "followUpNote" to booking.followUpNote.trim().take(500),
            "followUpDone" to booking.followUpDone,
            "pendingSync" to booking.pendingSync,
            "syncedToSheet" to booking.syncedToSheet,
            "deliveryStage" to DeliveryStage.fromRaw(booking.deliveryStage).name,
            "galleryLink" to booking.galleryLink.trim().take(500),
            "paymentHistory" to booking.paymentHistory.trim().take(4000),
            "photographerPaid" to booking.photographerPaid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (booking.hasResolvedVenueCoordinates()) {
            payload["venueLat"] = booking.venueLat!!
            payload["venueLng"] = booking.venueLng!!
            payload["venueRadiusMeters"] = booking.venueRadiusMeters.coerceIn(50, 5000)
        }
        if (booking.locationSessions.isNotEmpty()) {
            payload["locationSessions"] = booking.locationSessions.entries.take(25).associate { (k, v) ->
                LocationSessionEngine.sanitizeMemberKey(k) to v.toFirestoreMap()
            }
        }
        val cleanAssigned = cleanAssignedEmails(booking.assignedEmails)
        if (cleanAssigned.isNotEmpty()) {
            payload["assignedEmails"] = cleanAssigned
            val fees = cleanCrewFees(booking.crewFees, cleanAssigned)
            if (fees.isNotEmpty()) payload["crewFees"] = fees
        }
        booking.crewNote.trim().take(1000).takeIf { it.isNotEmpty() }?.let { payload["crewNote"] = it }
        return payload
    }

    /** The orders as the server has them now; never the phone's own copy. */
    suspend fun fetchBookingsFromServer(): Result<List<Booking>> = try {
        val uid = requireUserId()
        check(isNetworkAvailable()) { AppLocalization.tr("مفيش إنترنت دلوقتي", "No internet right now") }
        val snapshot = db.collection("users").document(uid).collection("bookings").get(Source.SERVER).await()
        Result.success(
            withContext(Dispatchers.Default) {
                snapshot.toObjects(Booking::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
        )
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /**
     * Saves an imported file: everything, or nothing. Up to [IMPORT_BATCH] orders go in one atomic
     * write. A bigger file needs several, so if one is refused the ones before it are taken back.
     * [onProgress] gets how many orders are saved so far.
     */
    suspend fun saveImportedBookings(
        creates: List<Booking>,
        updates: List<Pair<Booking, Booking>>,
        onProgress: (Int) -> Unit = {}
    ): Result<Unit> {
        if (creates.isEmpty() && updates.isEmpty()) return Result.success(Unit)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("bookings")
            path = col.path
            check(isNetworkAvailable()) { AppLocalization.tr("مفيش إنترنت دلوقتي", "No internet right now") }
            // Changes to orders that already exist go last, so taking the import back mostly means
            // deleting orders it created a moment ago.
            val writes: List<ImportWrite> = creates.map { b ->
                require(b.clientName.isNotBlank() && b.packageName.isNotBlank()) { "Imported order without a name" }
                ImportWrite(col.document(), newBookingFields(b, uid), undo = null)
            } + updates.map { (before, after) ->
                val old = editableFields(before)
                val changed = editableFields(after).filterTo(mutableMapOf()) { (key, value) -> old[key] != value }
                val undo = changed.keys.associateWith { old.getValue(it) } +
                    mapOf("pendingSync" to before.pendingSync, "syncedToSheet" to before.syncedToSheet)
                if (before.location.trim() != after.location.trim()) {
                    changed["venueLat"] = FieldValue.delete()
                    changed["venueLng"] = FieldValue.delete()
                }
                changed["pendingSync"] = after.pendingSync
                changed["syncedToSheet"] = after.syncedToSheet
                changed["updatedAt"] = FieldValue.serverTimestamp()
                val pin = if (before.hasResolvedVenueCoordinates()) mapOf("venueLat" to before.venueLat!!, "venueLng" to before.venueLng!!) else emptyMap()
                ImportWrite(col.document(before.id), changed, undo = undo + pin)
            }
            // All of them are handed over at once: if the internet drops or the app is closed half
            // way, the phone keeps the rest and sends it later instead of leaving half a file.
            val chunks = writes.chunked(IMPORT_BATCH)
            val commits = chunks.map { chunk ->
                val batch = db.batch()
                chunk.forEach { w -> if (w.undo == null) batch.set(w.ref, w.fields) else batch.update(w.ref, w.fields) }
                batch.commit()
            }
            val saved = ArrayList<ImportWrite>()
            var refused: Exception? = null
            commits.forEachIndexed { i, commit ->
                try {
                    commit.await()
                    saved += chunks[i]
                    if (refused == null) onProgress(saved.size)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (refused == null) refused = e
                }
            }
            refused?.let { cause ->
                for (chunk in saved.chunked(IMPORT_BATCH)) {
                    val batch = db.batch()
                    chunk.forEach { w ->
                        if (w.undo == null) batch.delete(w.ref)
                        else batch.update(w.ref, w.undo + ("updatedAt" to FieldValue.serverTimestamp()))
                    }
                    batch.commit().await()
                }
                throw cause
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /** [undo] holds an existing order's old values; null means the order is new. */
    private class ImportWrite(val ref: DocumentReference, val fields: Map<String, Any>, val undo: Map<String, Any>?)

    /** Every booking field the editor can change, cleaned the way the rules expect. */
    private fun editableFields(booking: Booking): MutableMap<String, Any> {
        val (cleanPhone1, cleanPhone2) = StudioPhoneUtils.splitBookingPhones(booking.clientPhone, booking.clientPhone2)
        val cleanAssigned = cleanAssignedEmails(booking.assignedEmails)
        return mutableMapOf(
            "receiptNumber" to booking.receiptNumber.trim().ifBlank { generateReceiptNumber() }.take(40),
            "clientName" to booking.clientName.trim().take(100),
            "clientPhone" to cleanPhone1.take(30),
            "clientPhone2" to cleanPhone2.take(30),
            "occasionType" to booking.occasionType.trim().take(80),
            "packageName" to booking.packageName.trim().take(120),
            "sessionDateMillis" to booking.sessionDateMillis.coerceAtLeast(0L),
            "hasExplicitTime" to booking.hasExplicitTime,
            "deliveryDate" to booking.deliveryDate.trim().take(40),
            "location" to booking.location.trim().take(200),
            "totalAmount" to booking.totalAmount.coerceIn(0.0, 100_000_000.0),
            "depositAmount" to booking.depositAmount.coerceIn(0.0, 100_000_000.0),
            "extrasSummary" to booking.extrasSummary.trim().take(1000),
            "extrasTotal" to booking.extrasTotal.coerceIn(0.0, 100_000_000.0),
            "photographerName" to booking.photographerName.trim().take(100),
            "printCost" to booking.printCost.coerceIn(0.0, 100_000_000.0),
            "photographerFee" to booking.photographerFee.coerceIn(0.0, 100_000_000.0),
            "paymentMethod" to PaymentMethod.fromRaw(booking.paymentMethod).name,
            "status" to BookingStatus.fromRaw(booking.status).name,
            "reminderMinutesBefore" to booking.reminderMinutesBefore.coerceIn(0L, 43_200L),
            "notes" to booking.notes.trim().take(1000),
            "followUpNote" to booking.followUpNote.trim().take(500),
            "followUpDone" to booking.followUpDone,
            "deliveryStage" to DeliveryStage.fromRaw(booking.deliveryStage).name,
            "galleryLink" to booking.galleryLink.trim().take(500),
            "paymentHistory" to booking.paymentHistory.trim().take(4000),
            "photographerPaid" to booking.photographerPaid,
            "assignedEmails" to cleanAssigned,
            "crewFees" to cleanCrewFees(booking.crewFees, cleanAssigned),
            "crewNote" to booking.crewNote.trim().take(1000)
        )
    }

    /**
     * One member's fee for one order. The rules lock a finished order's fees but let it be reopened,
     * so there the fee goes in between a reopen and a finish. Both writes are queued together, so
     * they arrive in order.
     */
    suspend fun setCrewFee(booking: Booking, memberEmail: String, fee: Double, markPendingSync: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/${booking.id}"
        return try {
            val uid = requireUserId()
            require(booking.id.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            check(booking.statusEnum() != BookingStatus.CANCELLED) { AppLocalization.tr("الأوردر ده ملغي", "This order is cancelled") }
            val docRef = db.collection("users").document(uid).collection("bookings").document(booking.id)
            docPath = docRef.path
            val feePath = FieldPath.of("crewFees", memberEmail.trim().lowercase())
            val amount = fee.coerceIn(0.0, 100_000_000.0)
            val now = FieldValue.serverTimestamp()
            if (booking.statusEnum() == BookingStatus.COMPLETED) {
                val reopen = docRef.update("status", BookingStatus.IN_PROGRESS.name, "updatedAt", now)
                val finish = docRef.update(
                    feePath, amount,
                    "status", BookingStatus.COMPLETED.name,
                    "pendingSync", markPendingSync,
                    "syncedToSheet", false,
                    "updatedAt", now
                )
                reopen.awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                finish.awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            } else {
                docRef.update(
                    feePath, amount,
                    "pendingSync", markPendingSync,
                    "syncedToSheet", false,
                    "updatedAt", now
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Saves an edited order. With [before] (the order as it is now), only the fields that differ
     * are sent, so a payment or status recorded on another phone meanwhile is not undone.
     */
    suspend fun updateBooking(
        booking: Booking,
        clearVenueCoordinates: Boolean = false,
        before: Booking? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/${booking.id}"
        return try {
            val uid = requireUserId()
            require(booking.id.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val cleanClientName = booking.clientName.trim().take(100)
            val cleanPackageName = booking.packageName.trim().take(120)
            require(cleanClientName.isNotEmpty()) { AppLocalization.tr("يرجى إدخال اسم العميل", "Please enter the client name") }
            require(cleanPackageName.isNotEmpty()) { AppLocalization.tr("يرجى إدخال نوع السيشن أو الباقة", "Please enter the session type or package") }

            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(booking.id)
            docPath = docRef.path
            val updates = editableFields(booking)
            if (before != null) {
                val old = editableFields(before)
                updates.entries.removeAll { (key, value) -> old[key] == value }
            }
            updates["pendingSync"] = booking.pendingSync
            updates["syncedToSheet"] = booking.syncedToSheet
            updates["updatedAt"] = FieldValue.serverTimestamp()
            if (clearVenueCoordinates) {
                updates["venueLat"] = FieldValue.delete()
                updates["venueLng"] = FieldValue.delete()
            } else if (booking.hasResolvedVenueCoordinates()) {
                updates["venueLat"] = booking.venueLat!!
                updates["venueLng"] = booking.venueLng!!
                updates["venueRadiusMeters"] = booking.venueRadiusMeters.coerceIn(50, 5000)
            }
            val hasExtendedLocationFields = updates.containsKey("venueLat") ||
                updates.containsKey("venueLng") ||
                updates.containsKey("venueRadiusMeters") ||
                updates.containsKey("assignedEmails")
            try {
                docRef.update(updates).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            } catch (e: Exception) {
                if (hasExtendedLocationFields && e.isFirestorePermissionDenied()) {
                    // Older deployed rules do not know these fields yet
                    val compatUpdates = updates.toMutableMap().apply {
                        remove("venueLat")
                        remove("venueLng")
                        remove("venueRadiusMeters")
                        remove("assignedEmails")
                        remove("crewFees")
                        remove("crewNote")
                    }
                    docRef.update(compatUpdates).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                } else {
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBookingVenueCoordinates(
        bookingId: String,
        lat: Double?,
        lng: Double?,
        radiusMeters: Int
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(bookingId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>(
                "venueRadiusMeters" to radiusMeters.coerceIn(50, 5000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0) {
                updates["venueLat"] = lat
                updates["venueLng"] = lng
            } else {
                updates["venueLat"] = FieldValue.delete()
                updates["venueLng"] = FieldValue.delete()
            }
            docRef.update(updates).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Atomically updates a single device's location tracking session inside
     * `users/{workspaceOwnerId}/bookings/{bookingId}` under `locationSessions.<memberKey>`,
     * guaranteeing multi-device concurrent updates never overwrite each other.
     */
    suspend fun updateBookingLocationSession(
        bookingId: String,
        memberKey: String,
        session: LocationSession
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val safeKey = LocationSessionEngine.sanitizeMemberKey(memberKey)
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(bookingId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "locationSessions.$safeKey" to session.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            mirrorSessionToMyAssignment(uid, bookingId, safeKey, session)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Imports & updates rows pulled from Google Sheets into Firestore using deterministic
     * document IDs (for new Sheet rows) and WriteBatch, skipping deleted receipts and
     * never overwriting unsynced local edits (`pendingSync == true`).
     */
    suspend fun importSheetBookings(
        sheetBookings: List<Booking>,
        existingBookings: List<Booking>,
        deletedReceiptNumbers: Collection<String> = emptyList(),
        excludedReopenedIds: Set<String> = emptySet()
    ): Result<SheetImportSummary> {
        if (sheetBookings.isEmpty()) return Result.success(SheetImportSummary())
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("bookings")
            val freshServerBookings = if (isNetworkAvailable()) {
                runCatching {
                    colRef.get(Source.SERVER).await().toObjects(
                        Booking::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }.getOrNull()
            } else {
                null
            }
            val resolvedExisting = freshServerBookings ?: if (existingBookings.isNotEmpty()) {
                existingBookings
            } else {
                colRef.get().await().toObjects(
                    Booking::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            val existingByReceipt = resolvedExisting
                .filter { it.receiptNumber.isNotBlank() }
                .associateBy { normalizeReceiptKey(it.receiptNumber) }
                .toMutableMap()
            val existingById = resolvedExisting
                .filter { it.id.isNotBlank() }
                .associateBy { it.id }
                .toMutableMap()

            val importable = filterImportableSheetRows(sheetBookings, deletedReceiptNumbers)
            var importedCount = 0
            var updatedCount = 0

            var batch = db.batch()
            var opsInBatch = 0

            suspend fun flushIfNeeded(force: Boolean = false) {
                if (opsInBatch >= 400 || (force && opsInBatch > 0)) {
                    batch.commit().await()
                    batch = db.batch()
                    opsInBatch = 0
                }
            }

            val processedReceiptKeys = HashSet<String>(importable.size)
            for (sheetRow in importable) {
                val key = normalizeReceiptKey(sheetRow.receiptNumber)
                if (key.isNotBlank() && !processedReceiptKeys.add(key)) continue
                val detDocId = deterministicSheetDocId(sheetRow.receiptNumber)
                val existing = existingByReceipt[key] ?: existingById[detDocId]

                if (existing == null) {
                    val docRef = colRef.document(detDocId)
                    val cleanClientName = sheetRow.clientName.trim().ifBlank { "عميل #${sheetRow.receiptNumber}" }.take(100)
                    val cleanPackageName = GoogleSheetsSyncClient.extractPackageNameFromOffer(sheetRow.packageName)
                        .ifBlank { "جلسة تصوير" }
                        .take(120)
                    val payload = mapOf(
                        "userId" to uid,
                        "receiptNumber" to sheetRow.receiptNumber.trim().take(40),
                        "clientName" to cleanClientName,
                        "clientPhone" to sheetRow.clientPhone.trim().take(30),
                        "clientPhone2" to sheetRow.clientPhone2.trim().take(30),
                        "occasionType" to sheetRow.occasionType.trim().take(80),
                        "packageName" to cleanPackageName,
                        "sessionDateMillis" to sheetRow.sessionDateMillis.coerceAtLeast(0L),
                        "hasExplicitTime" to sheetRow.hasExplicitTime,
                        "deliveryDate" to sheetRow.deliveryDate.trim().take(40),
                        "location" to sheetRow.location.trim().take(200),
                        "totalAmount" to sheetRow.totalAmount.coerceIn(0.0, 100_000_000.0),
                        "depositAmount" to sheetRow.depositAmount.coerceIn(0.0, 100_000_000.0),
                        "extrasSummary" to sheetRow.extrasSummary.trim().take(1000),
                        "extrasTotal" to sheetRow.extrasTotal.coerceIn(0.0, 100_000_000.0),
                        "photographerName" to sheetRow.photographerName.trim().take(100),
                        "printCost" to sheetRow.printCost.coerceIn(0.0, 100_000_000.0),
                        "photographerFee" to sheetRow.photographerFee.coerceIn(0.0, 100_000_000.0),
                        "paymentMethod" to PaymentMethod.fromRaw(sheetRow.paymentMethod).name,
                        "status" to BookingStatus.fromRaw(sheetRow.status).name,
                        "reminderMinutesBefore" to sheetRow.reminderMinutesBefore.coerceIn(0L, 43_200L),
                        "notes" to sheetRow.notes.trim().take(1000),
                        "followUpNote" to sheetRow.followUpNote.trim().take(500),
                        "followUpDone" to sheetRow.followUpDone,
                        "pendingSync" to false,
                        "syncedToSheet" to true,
                        "deliveryStage" to DeliveryStage.fromRaw(sheetRow.deliveryStage).name,
                        "galleryLink" to sheetRow.galleryLink.trim().take(500),
                        "paymentHistory" to sheetRow.paymentHistory.trim().take(4000),
                        "photographerPaid" to sheetRow.photographerPaid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(docRef, payload)
                    opsInBatch++
                    importedCount++
                    flushIfNeeded()
                } else if (!existing.pendingSync && existing.statusEnum().isEditable && existing.id.isNotBlank()) {
                    val sameDay = isSameCalendarDay(existing.sessionDateMillis, sheetRow.sessionDateMillis)
                    val resolvedSessionMillis = if (sameDay && existing.hasExplicitTime && !sheetRow.hasExplicitTime) {
                        existing.sessionDateMillis
                    } else if (sheetRow.sessionDateMillis > 0L) {
                        sheetRow.sessionDateMillis
                    } else {
                        existing.sessionDateMillis
                    }
                    val resolvedHasExplicitTime = when {
                        sheetRow.hasExplicitTime -> true
                        sameDay && existing.hasExplicitTime -> true
                        else -> false
                    }
                    val dateChanged = sheetRow.sessionDateMillis > 0L && !sameDay
                    val timeChanged = sheetRow.hasExplicitTime && (
                        !existing.hasExplicitTime ||
                            abs(resolvedSessionMillis - existing.sessionDateMillis) >= 60_000L
                        )
                    val cleanClientName = sheetRow.clientName.trim().ifBlank { existing.clientName }.take(100)
                    val cleanPackageName = GoogleSheetsSyncClient.extractPackageNameFromOffer(
                        offer = sheetRow.packageName,
                        existingPackageName = existing.packageName
                    ).ifBlank { existing.packageName }.take(120)

                    val sheetTerminalStatus = sheetRow.statusEnum().let {
                        if (it == BookingStatus.CANCELLED || (it == BookingStatus.COMPLETED && existing.id !in excludedReopenedIds)) {
                            it
                        } else {
                            null
                        }
                    }
                    val statusChanged = sheetTerminalStatus != null && sheetTerminalStatus != existing.statusEnum()
                    val depositChanged = abs(sheetRow.depositAmount - existing.depositAmount) > 0.01
                    // The sheet only knows one total for the team, so it never overrides fees set per member.
                    val hasMemberFees = existing.crewFees.values.any { it > 0.0 }
                    val photoFeeChanged = !hasMemberFees && sheetRow.photographerFee > 0.0 &&
                        abs(sheetRow.photographerFee - existing.photographerFee) > 0.01
                    val extrasChanged = sheetRow.extrasSummary.isNotBlank() && sheetRow.extrasSummary != existing.extrasSummary

                    val hasDiff = cleanClientName != existing.clientName ||
                        sheetRow.clientPhone.trim() != existing.clientPhone ||
                        sheetRow.clientPhone2.trim() != existing.clientPhone2 ||
                        sheetRow.occasionType.trim() != existing.occasionType ||
                        cleanPackageName != existing.packageName ||
                        sheetRow.location.trim() != existing.location ||
                        abs(sheetRow.totalAmount - existing.totalAmount) > 0.01 ||
                        depositChanged ||
                        sheetRow.photographerName.trim() != existing.photographerName ||
                        abs(sheetRow.printCost - existing.printCost) > 0.01 ||
                        photoFeeChanged ||
                        extrasChanged ||
                        dateChanged ||
                        timeChanged ||
                        statusChanged

                    if (hasDiff) {
                        val docRef = colRef.document(existing.id)
                        val updates = mutableMapOf<String, Any>(
                            "clientName" to cleanClientName,
                            "clientPhone" to sheetRow.clientPhone.trim().take(30),
                            "clientPhone2" to sheetRow.clientPhone2.trim().take(30),
                            "occasionType" to sheetRow.occasionType.trim().take(80),
                            "packageName" to cleanPackageName,
                            "sessionDateMillis" to resolvedSessionMillis.coerceAtLeast(0L),
                            "hasExplicitTime" to resolvedHasExplicitTime,
                            "location" to sheetRow.location.trim().take(200),
                            "totalAmount" to sheetRow.totalAmount.coerceIn(0.0, 100_000_000.0),
                            "depositAmount" to sheetRow.depositAmount.coerceIn(0.0, 100_000_000.0),
                            "photographerName" to sheetRow.photographerName.trim().take(100),
                            "printCost" to sheetRow.printCost.coerceIn(0.0, 100_000_000.0),
                            "pendingSync" to false,
                            "syncedToSheet" to true,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                        if (photoFeeChanged) {
                            updates["photographerFee"] = sheetRow.photographerFee.coerceIn(0.0, 100_000_000.0)
                        }
                        if (extrasChanged) {
                            updates["extrasSummary"] = sheetRow.extrasSummary.trim().take(1000)
                            updates["extrasTotal"] = sheetRow.extrasTotal.coerceIn(0.0, 100_000_000.0)
                        }
                        if (depositChanged) {
                            updates["paymentHistory"] = PaymentHistoryCodec.reconcileForDepositChange(
                                existingHistoryRaw = existing.paymentHistory,
                                previousDeposit = existing.depositAmount,
                                newDeposit = sheetRow.depositAmount,
                                paymentMethod = existing.paymentMethod,
                                totalAmount = sheetRow.totalAmount.coerceAtLeast(existing.totalAmount)
                            ).trim().take(4000)
                        }
                        if (sheetRow.location.trim() != existing.location.trim()) {
                            updates["venueLat"] = FieldValue.delete()
                            updates["venueLng"] = FieldValue.delete()
                        }
                        if (statusChanged) {
                            updates["status"] = sheetTerminalStatus.name
                        }
                        batch.update(docRef, updates)
                        opsInBatch++
                        updatedCount++
                        flushIfNeeded()
                    }
                } else if (!existing.pendingSync && existing.statusEnum() == BookingStatus.COMPLETED && existing.id.isNotBlank()) {
                    if (abs(sheetRow.depositAmount - existing.depositAmount) > 0.01) {
                        val docRef = colRef.document(existing.id)
                        val updatedHistory = PaymentHistoryCodec.reconcileForDepositChange(
                            existingHistoryRaw = existing.paymentHistory,
                            previousDeposit = existing.depositAmount,
                            newDeposit = sheetRow.depositAmount,
                            paymentMethod = existing.paymentMethod,
                            totalAmount = existing.totalAmount
                        ).trim().take(4000)
                        batch.update(
                            docRef,
                            mapOf(
                                "depositAmount" to sheetRow.depositAmount.coerceIn(0.0, 100_000_000.0),
                                "paymentHistory" to updatedHistory,
                                "pendingSync" to false,
                                "syncedToSheet" to true,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        opsInBatch++
                        updatedCount++
                        flushIfNeeded()
                    }
                }
            }
            flushIfNeeded(force = true)
            Result.success(SheetImportSummary(importedCount = importedCount, updatedCount = updatedCount))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                OperationType.WRITE,
                "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings"
            )
            Result.failure(e)
        }
    }

    private fun isSameCalendarDay(millisA: Long, millisB: Long): Boolean {
        if (millisA <= 0L || millisB <= 0L) return millisA == millisB
        val calA = Calendar.getInstance().apply { timeInMillis = millisA }
        val calB = Calendar.getInstance().apply { timeInMillis = millisB }
        return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
            calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
    }

    suspend fun updateBookingSyncState(
        bookingId: String,
        pendingSync: Boolean,
        syncedToSheet: Boolean
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(bookingId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "pendingSync" to pendingSync,
                    "syncedToSheet" to syncedToSheet,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Atomically applies a payment delta inside a Firestore transaction when online,
     * preventing concurrent devices from overwriting each other's deposits or payment history.
     * Falls back to an offline-queued write ONLY when disconnected before starting a transaction,
     * so a slow in-flight transaction can never race against a fallback update and double-charge.
     */
    suspend fun recordPaymentAtomic(
        booking: Booking,
        addedAmount: Double,
        paymentMethod: PaymentMethod? = null,
        note: String = "",
        markPendingSync: Boolean = true
    ): Result<Booking> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/${booking.id}"
        return try {
            val uid = requireUserId()
            require(booking.id.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(booking.id)
            docPath = docRef.path

            fun buildPayload(source: Booking, mutation: AtomicPaymentMutation): Map<String, Any> {
                val payload = mutableMapOf<String, Any>(
                    "depositAmount" to mutation.newDepositAmount,
                    "paymentHistory" to mutation.updatedHistory,
                    "pendingSync" to markPendingSync,
                    "syncedToSheet" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (source.statusEnum() != BookingStatus.COMPLETED) {
                    payload["status"] = mutation.newStatus.name
                }
                if (paymentMethod != null) {
                    payload["paymentMethod"] = paymentMethod.name
                }
                return payload
            }

            if (isNetworkAvailable()) {
                val txBooking = withTimeout(15_000L) {
                    db.runTransaction { tx ->
                        val snap = tx.get(docRef)
                        val live = snap.toObject(Booking::class.java) ?: booking
                        val mutation = PaymentHistoryCodec.applyPaymentDelta(
                            currentDeposit = live.depositAmount,
                            totalAmount = live.totalAmount,
                            currentStatus = live.statusEnum(),
                            currentPaymentMethod = live.paymentMethod,
                            currentHistory = live.paymentHistory,
                            createdAtMillis = live.createdAt?.toDate()?.time ?: 0L,
                            sessionDateMillis = live.sessionDateMillis,
                            addedAmount = addedAmount,
                            paymentMethod = paymentMethod,
                            note = note
                        )
                        tx.update(docRef, buildPayload(live, mutation))
                        live.copy(
                            id = live.id.ifBlank { booking.id },
                            depositAmount = mutation.newDepositAmount,
                            paymentMethod = mutation.effectiveMethod.name,
                            paymentHistory = mutation.updatedHistory,
                            status = if (live.statusEnum() == BookingStatus.COMPLETED) live.status else mutation.newStatus.name,
                            pendingSync = markPendingSync,
                            syncedToSheet = false
                        )
                    }.await()
                }
                return Result.success(txBooking)
            }

            val fallbackMutation = PaymentHistoryCodec.applyPaymentDelta(
                currentDeposit = booking.depositAmount,
                totalAmount = booking.totalAmount,
                currentStatus = booking.statusEnum(),
                currentPaymentMethod = booking.paymentMethod,
                currentHistory = booking.paymentHistory,
                createdAtMillis = booking.createdAt?.toDate()?.time ?: 0L,
                sessionDateMillis = booking.sessionDateMillis,
                addedAmount = addedAmount,
                paymentMethod = paymentMethod,
                note = note
            )
            docRef.update(buildPayload(booking, fallbackMutation))
                .awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(
                booking.copy(
                    depositAmount = fallbackMutation.newDepositAmount,
                    paymentMethod = fallbackMutation.effectiveMethod.name,
                    paymentHistory = fallbackMutation.updatedHistory,
                    status = if (booking.statusEnum() == BookingStatus.COMPLETED) booking.status else fallbackMutation.newStatus.name,
                    pendingSync = markPendingSync,
                    syncedToSheet = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBookingDelivery(
        bookingId: String,
        stage: DeliveryStage,
        galleryLink: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(bookingId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "deliveryStage" to stage.name,
                    "galleryLink" to galleryLink.trim().take(500),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** Marks fees paid (or not), on the orders themselves and on the members' copies of orders. */
    suspend fun markPhotographerPaid(
        bookingIds: List<String>,
        paid: Boolean = true,
        assignmentIds: List<String> = emptyList()
    ): Result<Unit> {
        val cleanIds = bookingIds.distinct().filter { it.isNotBlank() }
        val cleanCopies = assignmentIds.distinct().filter { it.isNotBlank() }
        if (cleanIds.isEmpty() && cleanCopies.isEmpty()) return Result.success(Unit)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            var batch = db.batch()
            var ops = 0
            val changes = cleanIds.map { userRef.collection("bookings").document(it) to "photographerPaid" } +
                cleanCopies.map { userRef.collection("assignments").document(it) to "feePaid" }
            for ((docRef, field) in changes) {
                docPath = docRef.path
                batch.update(docRef, mapOf(field to paid, "updatedAt" to FieldValue.serverTimestamp()))
                ops++
                if (ops >= 400) {
                    batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                    batch = db.batch()
                    ops = 0
                }
            }
            if (ops > 0) batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun autoCompletePastBookings(
        bookingIds: List<String>,
        markPendingSync: Boolean = false
    ): Result<Int> {
        val cleanIds = bookingIds.distinct().filter { it.isNotBlank() }
        if (cleanIds.isEmpty()) return Result.success(0)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("bookings")
            var batch = db.batch()
            var ops = 0
            for (id in cleanIds) {
                val docRef = colRef.document(id)
                docPath = docRef.path
                val updateMap = mutableMapOf<String, Any>(
                    "status" to BookingStatus.COMPLETED.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (markPendingSync) {
                    updateMap["pendingSync"] = true
                    updateMap["syncedToSheet"] = false
                }
                batch.update(docRef, updateMap)
                ops++
                if (ops >= 400) {
                    batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                    batch = db.batch()
                    ops = 0
                }
            }
            if (ops > 0) batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(cleanIds.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- OPERATING EXPENSES CRUD ---

    suspend fun saveExpense(expense: StudioExpense): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses"
        return try {
            val uid = requireUserId()
            val cleanTitle = expense.title.trim().take(160)
            require(cleanTitle.isNotEmpty()) { AppLocalization.tr("يرجى إدخال عنوان المصروف", "Please enter the expense title") }
            val safeAmount = expense.amount.coerceIn(0.0, 100_000_000.0)
            val safeDate = if (expense.dateMillis > 0L) expense.dateMillis else System.currentTimeMillis()
            val safeCategory = ExpenseCategory.fromRaw(expense.category).name
            val colRef = db.collection("users").document(uid).collection("expenses")

            if (expense.id.isBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "category" to safeCategory,
                        "amount" to safeAmount,
                        "dateMillis" to safeDate,
                        "note" to expense.note.trim().take(1000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
                Result.success(docRef.id)
            } else {
                val docRef = colRef.document(expense.id)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "title" to cleanTitle,
                        "category" to safeCategory,
                        "amount" to safeAmount,
                        "dateMillis" to safeDate,
                        "note" to expense.note.trim().take(1000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                Result.success(expense.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(expenseId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            require(expenseId.isNotBlank()) { AppLocalization.tr("معرف المصروف غير صالح", "Invalid expense ID") }
            val docRef = db.collection("users").document(uid)
                .collection("expenses").document(expenseId)
            docPath = docRef.path
            docRef.delete().awaitWriteOrLocalQueue(docPath, OperationType.DELETE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBookingStatus(
        bookingId: String,
        status: BookingStatus,
        markPendingSync: Boolean = true
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(bookingId)
            docPath = docRef.path
            val payload = mutableMapOf<String, Any>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (markPendingSync) {
                payload["pendingSync"] = true
                payload["syncedToSheet"] = false
            } else {
                payload["pendingSync"] = false
            }
            docRef.update(payload).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateBookingReminder(
        bookingId: String,
        reminderMinutesBefore: Long
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val docRef = db.collection("users").document(uid)
                .collection("bookings").document(bookingId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "reminderMinutesBefore" to reminderMinutesBefore.coerceIn(0L, 43_200L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBooking(
        bookingId: String,
        linkedFollowUpIds: List<String> = emptyList()
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/bookings/$bookingId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank()) { AppLocalization.tr("معرف الحجز غير صالح", "Invalid booking ID") }
            val userDoc = db.collection("users").document(uid)
            val bookingRef = userDoc.collection("bookings").document(bookingId)
            docPath = bookingRef.path

            val batch = db.batch()
            batch.delete(bookingRef)
            linkedFollowUpIds.distinct().filter { it.isNotBlank() }.take(400).forEach { taskId ->
                batch.delete(userDoc.collection("followups").document(taskId))
            }
            batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.DELETE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- CREW ASSIGNMENTS (each member's copy of an order, without the client's price) ---

    /**
     * A team member cannot read the booking, so their own check-in is also kept on their copy of
     * the order, which is where their app reads it back. Not an error for the admin (no copy).
     */
    private suspend fun mirrorSessionToMyAssignment(ownerUid: String, bookingId: String, safeKey: String, session: LocationSession) {
        val signedIn = auth.currentUser ?: return
        val email = StudioAccessLinkCodec.normalizeEmail(signedIn.email.orEmpty())
        if (signedIn.uid == ownerUid || !StudioAccessLinkCodec.isValidEmail(email)) return
        val path = "users/$ownerUid/assignments/${CrewAssignmentPlanner.assignmentId(bookingId, email)}"
        runCatching {
            db.document(path).update(
                mapOf(
                    "locationSessions.$safeKey" to session.toFirestoreMap(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(path, OperationType.UPDATE)
        }
    }

    /**
     * All assignments (admin side), or only the ones sent to [onlyForEmail] (a team member). The
     * Firestore rules only allow a member's query when it asks for their own email.
     */
    fun observeCrewAssignments(userId: String, onlyForEmail: String? = null): Flow<List<CrewAssignment>> = callbackFlow<QuerySnapshot> {
        val uid = requireUserId()
        check(uid == userId) { AppLocalization.tr("عدم تطابق هوية المستخدم.", "User identity mismatch.") }
        val path = "users/$uid/assignments"
        val collection = db.collection("users").document(uid).collection("assignments")
        val email = onlyForEmail?.let { StudioAccessLinkCodec.normalizeEmail(it) }
        val query = if (email != null) collection.whereEqualTo("memberEmail", email) else collection
        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                // Never an empty list: the phone would save that as "no orders" and lose them.
                if (auth.currentUser != null) handleFirestoreError(error, OperationType.LIST, path)
                close(error)
                return@addSnapshotListener
            }
            if (snapshot != null) trySend(snapshot)
        }
        awaitClose { registration.remove() }
    }
        .conflate()
        .map { snapshot ->
            snapshot.toObjects(CrewAssignment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.sessionDateMillis }
        }
        .flowOn(Dispatchers.Default)

    /** Applies the planner's writes; returns how many documents changed. */
    suspend fun applyCrewAssignmentOps(ops: List<CrewAssignmentOp>): Result<Int> {
        if (ops.isEmpty()) return Result.success(0)
        return try {
            val uid = requireUserId()
            val collection = db.collection("users").document(uid).collection("assignments")
            val bookings = db.collection("users").document(uid).collection("bookings")
            var changed = 0
            for (chunk in ops.chunked(200)) {
                val batch = db.batch()
                var inBatch = 0
                for (op in chunk) {
                    val ref = collection.document(op.assignmentId)
                    when (op) {
                        is CrewAssignmentOp.Create -> {
                            batch.set(
                                ref,
                                op.fields + mapOf(
                                    // Sending the order to the photographer is receiving it.
                                    "status" to CrewAssignmentStatus.ACCEPTED.name,
                                    "acceptedAtMillis" to System.currentTimeMillis(),
                                    "feePaid" to false,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            inBatch++
                        }
                        is CrewAssignmentOp.Update -> {
                            batch.update(ref, op.changedFields + ("updatedAt" to FieldValue.serverTimestamp()))
                            inBatch++
                        }
                        is CrewAssignmentOp.Delete -> {
                            batch.delete(ref)
                            inBatch++
                        }
                        is CrewAssignmentOp.DeleteIfBookingGone -> {
                            // A booking list can be briefly incomplete (cache, slow network): only
                            // delete when the server confirms the booking no longer exists.
                            val gone = runCatching {
                                !bookings.document(op.bookingId).get(Source.SERVER).await().exists()
                            }.getOrDefault(false)
                            if (gone) {
                                batch.delete(ref)
                                inBatch++
                            }
                        }
                    }
                }
                if (inBatch > 0) {
                    batch.commit().awaitWriteOrLocalQueue("users/$uid/assignments", OperationType.WRITE)
                    changed += inBatch
                }
            }
            Result.success(changed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Crew assignment sync failed", e)
            Result.failure(e)
        }
    }

    /** A team member marks their own order as received or done. */
    suspend fun updateMyCrewAssignmentStatus(assignmentId: String, status: CrewAssignmentStatus): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
        val docPath = "users/$uid/assignments/$assignmentId"
        return try {
            val now = System.currentTimeMillis()
            val updates = mutableMapOf<String, Any>(
                "status" to status.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            when (status) {
                CrewAssignmentStatus.ACCEPTED -> updates["acceptedAtMillis"] = now
                CrewAssignmentStatus.DONE -> updates["doneAtMillis"] = now
                CrewAssignmentStatus.ASSIGNED -> Unit
            }
            db.document(docPath).update(updates).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** A team member records what they took from the client for their order (0 clears it). */
    suspend fun recordMyClientCollection(assignmentId: String, amount: Double): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
        val docPath = "users/$uid/assignments/$assignmentId"
        val clean = amount.coerceIn(0.0, 100_000_000.0)
        return try {
            db.document(docPath).update(
                mapOf(
                    "collectedAmount" to clean,
                    "collectedAtMillis" to if (clean > 0.0) System.currentTimeMillis() else 0L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** The member changed the collected amount after the admin saw it. */
    class CashAmountChangedException(val currentAmount: Double) : Exception("Collected amount changed")

    /**
     * Admin: took the cash a member collected for one order. In one transaction it re-reads the
     * member's copy, takes the amount from there (not from the screen), adds it to the order as a
     * cash payment and marks the copy handed over, so a double tap or an edit in between can't
     * record it twice or record the wrong amount. Returns the amount recorded.
     */
    suspend fun receiveCrewCashAtomic(
        bookingId: String,
        assignmentId: String,
        expectedAmount: Double,
        note: (memberLabel: String) -> String,
        markPendingSync: Boolean
    ): Result<Double> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/assignments/$assignmentId"
        return try {
            val uid = requireUserId()
            require(bookingId.isNotBlank() && assignmentId.isNotBlank())
            if (!isNetworkAvailable()) {
                return Result.failure(
                    IllegalStateException(AppLocalization.tr("محتاج إنترنت علشان تسجّل استلام الفلوس", "You need internet to record this"))
                )
            }
            val bookingRef = db.collection("users").document(uid).collection("bookings").document(bookingId)
            val assignmentRef = db.collection("users").document(uid).collection("assignments").document(assignmentId)
            docPath = assignmentRef.path
            val recorded = withTimeout(15_000L) {
                db.runTransaction { tx ->
                    val assignment = tx.get(assignmentRef).toObject(CrewAssignment::class.java)
                        ?: throw IllegalStateException("assignment missing")
                    val live = tx.get(bookingRef).toObject(Booking::class.java)
                        ?: throw IllegalStateException("booking missing")
                    check(assignment.bookingId == bookingId) { "order mismatch" }
                    val amount = assignment.cashToHandOver()
                    if (amount <= 0.0) return@runTransaction 0.0
                    // The member changed the amount after the admin saw it: ask the admin again.
                    if (kotlin.math.abs(amount - expectedAmount) >= 0.005) throw CashAmountChangedException(amount)
                    val mutation = PaymentHistoryCodec.applyPaymentDelta(
                        currentDeposit = live.depositAmount,
                        totalAmount = live.totalAmount,
                        currentStatus = live.statusEnum(),
                        currentPaymentMethod = live.paymentMethod,
                        currentHistory = live.paymentHistory,
                        createdAtMillis = live.createdAt?.toDate()?.time ?: 0L,
                        sessionDateMillis = live.sessionDateMillis,
                        addedAmount = amount,
                        paymentMethod = PaymentMethod.CASH,
                        note = note(assignment.memberName.ifBlank { assignment.memberEmail })
                    )
                    val payload = mutableMapOf<String, Any>(
                        "depositAmount" to mutation.newDepositAmount,
                        "paymentHistory" to mutation.updatedHistory,
                        "paymentMethod" to PaymentMethod.CASH.name,
                        "pendingSync" to markPendingSync,
                        "syncedToSheet" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (live.statusEnum() != BookingStatus.COMPLETED) payload["status"] = mutation.newStatus.name
                    tx.update(bookingRef, payload)
                    tx.update(assignmentRef, mapOf("cashHandedOver" to true, "updatedAt" to FieldValue.serverTimestamp()))
                    amount
                }.await()
            }
            Result.success(recorded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** Admin: marks a member's fee for one order as paid (or not). */
    suspend fun setCrewAssignmentFeePaid(assignmentId: String, paid: Boolean): Result<Unit> {
        val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
        val docPath = "users/$uid/assignments/$assignmentId"
        return try {
            db.document(docPath)
                .update(mapOf("feePaid" to paid, "updatedAt" to FieldValue.serverTimestamp()))
                .awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- FOLLOW-UP TASKS CRUD ---

    suspend fun saveFollowUpTask(task: FollowUpTask): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/followups"
        return try {
            val uid = requireUserId()
            val cleanClientName = task.clientName.trim().take(100)
            require(cleanClientName.isNotEmpty()) { AppLocalization.tr("يرجى إدخال اسم العميل للمتابعة", "Please enter the client name for follow-up") }

            val colRef = db.collection("users").document(uid).collection("followups")
            val stage = FollowUpStage.fromRaw(task.stage).name
            val priority = FollowUpPriority.fromRaw(task.priority).name

            if (task.id.isBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "bookingId" to task.bookingId.trim().take(128),
                        "clientName" to cleanClientName,
                        "clientPhone" to task.clientPhone.trim().take(30),
                        "dueDateMillis" to task.dueDateMillis.coerceAtLeast(0L),
                        "stage" to stage,
                        "priority" to priority,
                        "done" to task.done,
                        "note" to task.note.trim().take(500),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
                Result.success(docRef.id)
            } else {
                val docRef = colRef.document(task.id)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "bookingId" to task.bookingId.trim().take(128),
                        "clientName" to cleanClientName,
                        "clientPhone" to task.clientPhone.trim().take(30),
                        "dueDateMillis" to task.dueDateMillis.coerceAtLeast(0L),
                        "stage" to stage,
                        "priority" to priority,
                        "done" to task.done,
                        "note" to task.note.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                Result.success(task.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleFollowUpTaskDone(taskId: String, done: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/followups/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { AppLocalization.tr("معرف مهمة المتابعة غير صالح", "Invalid follow-up task ID") }
            val docRef = db.collection("users").document(uid)
                .collection("followups").document(taskId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "done" to done,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markFollowUpTasksDone(taskIds: List<String>): Result<Unit> {
        val cleanIds = taskIds.distinct().filter { it.isNotBlank() }
        if (cleanIds.isEmpty()) return Result.success(Unit)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/followups"
        return try {
            val uid = requireUserId()
            val colRef = db.collection("users").document(uid).collection("followups")
            var batch = db.batch()
            var ops = 0
            for (taskId in cleanIds) {
                val docRef = colRef.document(taskId)
                docPath = docRef.path
                batch.update(
                    docRef,
                    mapOf(
                        "done" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                ops++
                if (ops >= 400) {
                    batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                    batch = db.batch()
                    ops = 0
                }
            }
            if (ops > 0) batch.commit().awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteFollowUpTask(taskId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/followups/$taskId"
        return try {
            val uid = requireUserId()
            require(taskId.isNotBlank()) { AppLocalization.tr("معرف مهمة المتابعة غير صالح", "Invalid follow-up task ID") }
            val docRef = db.collection("users").document(uid)
                .collection("followups").document(taskId)
            docPath = docRef.path
            docRef.delete().awaitWriteOrLocalQueue(docPath, OperationType.DELETE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // --- PACKAGES & STUDIO PROFILE ---

    suspend fun savePackage(pkg: StudioPackage): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/packages"
        return try {
            val uid = requireUserId()
            val cleanName = pkg.name.trim().take(100)
            require(cleanName.isNotEmpty()) { AppLocalization.tr("يرجى إدخال اسم الباقة", "Please enter the package name") }

            val colRef = db.collection("users").document(uid).collection("packages")
            if (pkg.id.isBlank()) {
                val docRef = colRef.document()
                docPath = docRef.path
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to cleanName,
                        "category" to pkg.category.trim().take(60),
                        "price" to pkg.price.coerceIn(0.0, 100_000_000.0),
                        "defaultPrintCost" to pkg.defaultPrintCost.coerceIn(0.0, 100_000_000.0),
                        "deliveryDays" to pkg.deliveryDays.coerceIn(0, 365),
                        "durationHours" to pkg.durationHours.coerceIn(0.0, 720.0),
                        "deliverables" to pkg.deliverables.trim().take(500),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
            } else {
                val docRef = colRef.document(pkg.id)
                docPath = docRef.path
                docRef.update(
                    mapOf(
                        "name" to cleanName,
                        "category" to pkg.category.trim().take(60),
                        "price" to pkg.price.coerceIn(0.0, 100_000_000.0),
                        "defaultPrintCost" to pkg.defaultPrintCost.coerceIn(0.0, 100_000_000.0),
                        "deliveryDays" to pkg.deliveryDays.coerceIn(0, 365),
                        "durationHours" to pkg.durationHours.coerceIn(0.0, 720.0),
                        "deliverables" to pkg.deliverables.trim().take(500),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePackage(packageId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/packages/$packageId"
        return try {
            val uid = requireUserId()
            require(packageId.isNotBlank()) { AppLocalization.tr("معرف الباقة غير صالح", "Invalid package ID") }
            val docRef = db.collection("users").document(uid)
                .collection("packages").document(packageId)
            docPath = docRef.path
            docRef.delete().awaitWriteOrLocalQueue(docPath, OperationType.DELETE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveStudioProfile(profile: StudioProfile): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/studio"
        return try {
            val uid = requireUserId()
            val cleanName = profile.studioName.trim().ifBlank { "استوديو فاروق" }.take(100)
            val cleanCurrency = profile.currency.trim().ifBlank { "ج.م" }.take(15)
            val cleanTheme = ReceiptTheme.fromRaw(profile.receiptTheme).name
            val cleanDeleted = profile.deletedReceiptNumbers
                .map { normalizeReceiptKey(it) }
                .filter { it.isNotBlank() }
                .distinct()
                .takeLast(500)
            val docRef = db.collection("users").document(uid)
                .collection("settings").document("studio")
            docPath = docRef.path

            val updatePayload = mapOf(
                "studioName" to cleanName,
                "studioEnglishName" to profile.studioEnglishName.trim().take(100),
                "studioPhone" to profile.studioPhone.trim().take(30),
                "studioPhone2" to profile.studioPhone2.trim().take(30),
                "studioAddress" to profile.studioAddress.trim().take(200),
                "qrUrl" to profile.qrUrl.trim().take(300),
                "googleSheetsUrl" to profile.googleSheetsUrl.trim().take(500),
                "googleSheetsSecret" to profile.googleSheetsSecret.trim().take(200),
                "deletedReceiptNumbers" to cleanDeleted,
                "receiptTheme" to cleanTheme,
                "currency" to cleanCurrency,
                "receiptTerms" to profile.receiptTerms.trim().take(1000),
                "defaultReminderMinutes" to profile.defaultReminderMinutes.coerceIn(0L, 43_200L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val initialToken = profile.teamLinkToken.trim().take(128).ifBlank {
                if (auth.currentUser?.uid == uid) UUID.randomUUID().toString().replace("-", "") else ""
            }
            val createPayload = updatePayload + buildMap {
                put("userId", uid)
                if (initialToken.isNotBlank()) {
                    put("teamLinkToken", initialToken)
                }
                put("createdAt", FieldValue.serverTimestamp())
            }

            val exists = profile.createdAt != null || documentExistsOfflineSafe(docRef)
            if (exists) {
                docRef.update(updatePayload).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            } else {
                try {
                    docRef.set(createPayload).awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
                } catch (e: Exception) {
                    if (createPayload.containsKey("teamLinkToken") && e.isFirestorePermissionDenied()) {
                        docRef.set(createPayload - "teamLinkToken")
                            .awaitWriteOrLocalQueue(docPath, OperationType.CREATE)
                    } else {
                        throw e
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Ensures the studio owner's profile has a cryptographically random `teamLinkToken`
     * so Team Link Codes (`FAROUK-STUDIO-V1:...`) can securely link team phones directly
     * into the shared Firestore workspace.
     */
    suspend fun ensureTeamLinkToken(
        profile: StudioProfile,
        forceRotate: Boolean = false
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/studio"
        return try {
            val signedInUid = requireSignedInUserId()
            val uid = requireUserId()
            if (uid != signedInUid) {
                return Result.success(profile.teamLinkToken.trim())
            }
            val existingToken = profile.teamLinkToken.trim()
            if (!forceRotate && existingToken.length >= 16) {
                return Result.success(existingToken)
            }
            val newToken = UUID.randomUUID().toString().replace("-", "")
            val docRef = db.collection("users").document(uid)
                .collection("settings").document("studio")
            docPath = docRef.path
            val exists = profile.createdAt != null || documentExistsOfflineSafe(docRef)
            if (exists) {
                docRef.update(
                    mapOf(
                        "teamLinkToken" to newToken,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            } else {
                val saveRes = saveStudioProfile(profile.copy(userId = uid, teamLinkToken = newToken))
                if (saveRes.isFailure) {
                    return Result.failure(
                        saveRes.exceptionOrNull() ?: IllegalStateException("Failed to initialize studio profile")
                    )
                }
            }
            Result.success(newToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateGoogleSheetsConfig(
        url: String,
        secret: String,
        fallbackProfile: StudioProfile
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/studio"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("settings").document("studio")
            docPath = docRef.path
            val cleanUrl = url.trim().take(500)
            val cleanSecret = secret.trim().take(200)
            val exists = fallbackProfile.createdAt != null || documentExistsOfflineSafe(docRef)
            if (exists) {
                docRef.update(
                    mapOf(
                        "googleSheetsUrl" to cleanUrl,
                        "googleSheetsSecret" to cleanSecret,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                Result.success(Unit)
            } else {
                saveStudioProfile(
                    fallbackProfile.copy(
                        googleSheetsUrl = cleanUrl,
                        googleSheetsSecret = cleanSecret
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordDeletedReceiptNumber(
        currentProfile: StudioProfile,
        receiptNumber: String
    ): Result<Unit> {
        val norm = normalizeReceiptKey(receiptNumber)
        if (norm.isBlank()) return Result.success(Unit)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/studio"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("settings").document("studio")
            docPath = docRef.path
            val merged = (currentProfile.deletedReceiptNumbers.map { normalizeReceiptKey(it) } + norm)
                .filter { it.isNotBlank() }
                .distinct()
                .takeLast(500)
            val exists = currentProfile.createdAt != null || documentExistsOfflineSafe(docRef)
            if (exists) {
                if (currentProfile.deletedReceiptNumbers.size >= 490) {
                    docRef.update(
                        mapOf(
                            "deletedReceiptNumbers" to merged,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                } else {
                    docRef.update(
                        mapOf(
                            "deletedReceiptNumbers" to FieldValue.arrayUnion(norm),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
                }
                Result.success(Unit)
            } else {
                saveStudioProfile(currentProfile.copy(deletedReceiptNumbers = merged))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun removeDeletedReceiptNumber(
        currentProfile: StudioProfile,
        receiptNumber: String
    ): Result<Unit> {
        val norm = normalizeReceiptKey(receiptNumber)
        if (norm.isBlank()) return Result.success(Unit)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/settings/studio"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("settings").document("studio")
            docPath = docRef.path
            if (documentExistsOfflineSafe(docRef)) {
                docRef.update(
                    mapOf(
                        "deletedReceiptNumbers" to FieldValue.arrayRemove(norm),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).awaitWriteOrLocalQueue(docPath, OperationType.UPDATE)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    /** Orders that came back on purpose may follow the sheet again. */
    suspend fun removeDeletedReceiptNumbers(receiptNumbers: Collection<String>): Result<Unit> = try {
        val keys = receiptNumbers.map { normalizeReceiptKey(it) }.filter { it.isNotBlank() }.distinct()
        val docRef = db.collection("users").document(requireUserId()).collection("settings").document("studio")
        for (chunk in keys.chunked(200)) {
            docRef.update(
                mapOf("deletedReceiptNumbers" to FieldValue.arrayRemove(*chunk.toTypedArray()), "updatedAt" to FieldValue.serverTimestamp())
            ).awaitWriteOrLocalQueue(docRef.path, OperationType.UPDATE)
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun addStarterPackages(): Result<Unit> {
        val starters = listOf(
            StudioPackage(
                name = "باقة الزفاف الملكية",
                category = "زفاف",
                price = 12000.0,
                defaultPrintCost = 1800.0,
                deliveryDays = 21,
                durationHours = 8.0,
                deliverables = "تغطية كاملة لليوم + 200 صورة معدلة + فوتوبوك فاخر + تابلوه 50×70"
            ),
            StudioPackage(
                name = "سيشن خطوبة أوت دور",
                category = "خطوبة",
                price = 4500.0,
                defaultPrintCost = 650.0,
                deliveryDays = 14,
                durationHours = 3.0,
                deliverables = "80 صورة معدلة بألوان سينمائية + ريلز قصير"
            ),
            StudioPackage(
                name = "سيشن كتب كتاب",
                category = "كتب كتاب",
                price = 3500.0,
                defaultPrintCost = 450.0,
                deliveryDays = 7,
                durationHours = 2.5,
                deliverables = "65 صورة معدلة + تسليم سريع خلال أسبوع"
            ),
            StudioPackage(
                name = "سيشن تخرج أو بورتريه",
                category = "تخرج",
                price = 1800.0,
                defaultPrintCost = 200.0,
                deliveryDays = 5,
                durationHours = 1.5,
                deliverables = "35 صورة احترافية معدلة + نسخة عالية الجودة"
            )
        )
        for (pkg in starters) {
            val res = savePackage(pkg)
            if (res.isFailure) return res
        }
        return Result.success(Unit)
    }

    // --- MULTI-DEVICE TEAM & WORKSPACE ACCESS ---

    private fun cleanAssignedEmails(raw: List<String>): List<String> =
        raw.map { StudioAccessLinkCodec.normalizeEmail(it) }
            .filter { StudioAccessLinkCodec.isValidEmail(it) }
            .distinct()
            .take(10)

    /** Fees only for people actually on the order; keys are the normalized emails. */
    private fun cleanCrewFees(raw: Map<String, Double>, crew: List<String>): Map<String, Double> =
        raw.mapKeys { StudioAccessLinkCodec.normalizeEmail(it.key) }
            .filterKeys { it in crew }
            .mapValues { it.value.coerceIn(0.0, 100_000_000.0) }

    /**
     * Owner only: changes a member's role on both the rules' source of truth
     * (`users/{owner}/members/{email}`) and the member app's copy (`studio_access/{email}`).
     */
    suspend fun updateStudioMemberRole(memberEmailRaw: String, role: StudioRole): Result<Unit> {
        return try {
            val signedInUser = auth.currentUser
                ?: throw IllegalStateException(AppLocalization.tr("يجب تسجيل الدخول بحساب Google أولاً.", "Please sign in with Google first."))
            val ownerUid = signedInUser.uid
            if (requireUserId() != ownerUid) {
                return Result.failure(
                    IllegalStateException(
                        AppLocalization.tr("فقط صاحب الحساب الأساسي يمكنه تغيير أدوار الفريق.", "Only the primary account owner can change team roles.")
                    )
                )
            }
            require(role in StudioRole.assignable) { "Invalid role" }
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmailRaw)
            require(StudioAccessLinkCodec.isValidEmail(cleanEmail)) {
                AppLocalization.tr("البريد الإلكتروني غير صالح.", "Invalid email address.")
            }
            val memberRef = db.collection("users").document(ownerUid).collection("members").document(cleanEmail)
            val accessRef = db.collection("studio_access").document(cleanEmail)
            val accessSnap = runCatching { accessRef.get().await() }.getOrNull()
            val ownerEmail = StudioAccessLinkCodec.normalizeEmail(signedInUser.email.orEmpty()).take(160)
            db.batch().apply {
                update(memberRef, mapOf("role" to role.raw, "updatedAt" to FieldValue.serverTimestamp()))
                if (accessSnap != null && accessSnap.exists() && accessSnap.getString("ownerUid") == ownerUid) {
                    update(
                        accessRef,
                        mapOf(
                            "role" to role.raw,
                            "ownerEmail" to ownerEmail,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            handleFirestoreError(e, OperationType.UPDATE, "users/members/role")
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Result.failure(
                    IllegalStateException(
                        AppLocalization.tr(
                            "لازم تنشر ملف firestore.rules الجديد على Firebase الأول عشان الأدوار تشتغل.",
                            "Deploy the new firestore.rules to Firebase first so roles can be saved."
                        )
                    )
                )
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeSharedWorkspaceAccess(memberEmail: String?): Flow<SharedWorkspaceAccess?> = callbackFlow {
        val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmail.orEmpty())
        if (!StudioAccessLinkCodec.isValidEmail(cleanEmail)) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val registration = db.collection("studio_access").document(cleanEmail)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        error.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                    ) {
                        trySend(null)
                        close()
                    }
                    return@addSnapshotListener
                }
                val access = if (snapshot != null && snapshot.exists()) {
                    snapshot.toObject(
                        SharedWorkspaceAccess::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
                val signedInUid = auth.currentUser?.uid
                // A suspended member's access (active = false) is passed on too, so the app can
                // say the account is suspended instead of opening an empty studio.
                val resolved = access?.takeIf {
                    it.ownerUid.isNotBlank() && it.ownerUid != signedInUid
                }
                trySend(resolved)
            }
        awaitClose { registration.remove() }
    }

    /** The team list. Managers can read it too, to assign photographers to bookings. */
    fun observeStudioMembers(ownerUid: String, readableByMember: Boolean = false): Flow<List<StudioMember>> = callbackFlow {
        if (auth.currentUser?.uid != ownerUid && !readableByMember) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = db.collection("users").document(ownerUid).collection("members")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        error.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                    ) {
                        trySend(emptyList())
                        close()
                    }
                    return@addSnapshotListener
                }
                val members = snapshot?.toObjects(
                    StudioMember::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.sortedBy { it.memberEmail }.orEmpty()
                trySend(members)
            }
        awaitClose { registration.remove() }
    }

    suspend fun grantStudioMemberAccess(
        memberEmailRaw: String,
        label: String,
        studioName: String,
        role: StudioRole? = null
    ): Result<StudioRole> {
        return try {
            val signedInUser = auth.currentUser
                ?: throw IllegalStateException(AppLocalization.tr("يجب تسجيل الدخول بحساب Google أولاً.", "Please sign in with Google first."))
            val ownerUid = signedInUser.uid
            if (requireUserId() != ownerUid) {
                return Result.failure(
                    IllegalStateException(
                        AppLocalization.tr("فقط صاحب الحساب الأساسي يمكنه إدارة صلاحيات الأعضاء.", "Only the primary account owner can manage team access.")
                    )
                )
            }
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmailRaw)
            require(StudioAccessLinkCodec.isValidEmail(cleanEmail)) {
                AppLocalization.tr("يرجى إدخال بريد Gmail صحيح.", "Please enter a valid Gmail address.")
            }
            val ownerEmail = StudioAccessLinkCodec.normalizeEmail(signedInUser.email.orEmpty())
            if (cleanEmail == ownerEmail) {
                return Result.failure(
                    IllegalStateException(AppLocalization.tr("هذا هو حسابك الحالي بالفعل.", "This is already your current account."))
                )
            }
            val cleanLabel = label.trim().take(80)
            val cleanStudio = studioName.trim().ifBlank { "استوديو فاروق" }.take(100)

            val memberRef = db.collection("users").document(ownerUid)
                .collection("members").document(cleanEmail)
            val accessRef = db.collection("studio_access").document(cleanEmail)

            val existingMember = runCatching {
                memberRef.get().await().takeIf { it.exists() }
            }.getOrNull()
            val existingMemberCreatedAt = existingMember?.getTimestamp("createdAt")
            val existingAccessCreatedAt = runCatching {
                accessRef.get().await().takeIf {
                    it.exists() && it.getString("ownerUid") == ownerUid
                }?.getTimestamp("createdAt")
            }.getOrNull()

            // A new person starts as a photographer; adding someone again keeps the role they had.
            val chosenRole = role?.takeIf { it in StudioRole.assignable }
                ?: existingMember?.let { StudioRole.fromStored(it.getString("role")) }
                ?: StudioRole.PHOTOGRAPHER
            fun memberPayload(roleRaw: String) = mapOf(
                "ownerUid" to ownerUid,
                "ownerEmail" to ownerEmail.take(160),
                "memberEmail" to cleanEmail,
                "label" to cleanLabel,
                "role" to roleRaw,
                "active" to true,
                "createdAt" to (existingMemberCreatedAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            fun accessPayload(roleRaw: String) = mapOf(
                "ownerUid" to ownerUid,
                "ownerEmail" to ownerEmail.take(160),
                "memberEmail" to cleanEmail,
                "studioName" to cleanStudio,
                "role" to roleRaw,
                "active" to true,
                "createdAt" to (existingAccessCreatedAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            suspend fun commitGrant(roleRaw: String) {
                db.batch().apply {
                    set(memberRef, memberPayload(roleRaw))
                    set(accessRef, accessPayload(roleRaw))
                }.commit().await()
            }

            // Never fall back to a wider role than the one chosen
            commitGrant(chosenRole.raw)
            Result.success(chosenRole)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Result.failure(
                    IllegalStateException(
                        AppLocalization.tr(
                            "لتفعيل المشاركة اللحظية المباشرة عبر Gmail يرجى نشر ملف firestore.rules المحدّث في Firebase Console. ويمكنك استخدام كود الربط الفوري أعلاه الآن بدون أي إعدادات.",
                            "To enable live Gmail sharing, deploy the updated firestore.rules in Firebase Console. You can use the instant access code above right now with no setup."
                        )
                    )
                )
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Owner only: suspends a member (they keep their record and their orders, but the rules stop
     * all their reads and writes at once) or turns them back on.
     */
    suspend fun setStudioMemberActive(memberEmailRaw: String, active: Boolean): Result<Unit> {
        return try {
            val signedInUser = auth.currentUser
                ?: throw IllegalStateException(AppLocalization.tr("يجب تسجيل الدخول بحساب Google أولاً.", "Please sign in with Google first."))
            val ownerUid = signedInUser.uid
            if (requireUserId() != ownerUid) {
                return Result.failure(
                    IllegalStateException(
                        AppLocalization.tr("فقط صاحب الحساب الأساسي يمكنه إيقاف الأعضاء.", "Only the primary account owner can suspend members.")
                    )
                )
            }
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmailRaw)
            require(StudioAccessLinkCodec.isValidEmail(cleanEmail)) {
                AppLocalization.tr("البريد الإلكتروني غير صالح.", "Invalid email address.")
            }
            val memberRef = db.collection("users").document(ownerUid).collection("members").document(cleanEmail)
            val accessRef = db.collection("studio_access").document(cleanEmail)
            val accessSnap = runCatching { accessRef.get().await() }.getOrNull()
            val ownerEmail = StudioAccessLinkCodec.normalizeEmail(signedInUser.email.orEmpty()).take(160)
            db.batch().apply {
                update(memberRef, mapOf("active" to active, "updatedAt" to FieldValue.serverTimestamp()))
                if (accessSnap != null && accessSnap.exists() && accessSnap.getString("ownerUid") == ownerUid) {
                    update(
                        accessRef,
                        mapOf("active" to active, "ownerEmail" to ownerEmail, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/members/active")
            Result.failure(e)
        }
    }

    suspend fun revokeStudioMemberAccess(memberEmailRaw: String): Result<Unit> {
        return try {
            val ownerUid = requireSignedInUserId()
            if (requireUserId() != ownerUid) {
                return Result.failure(
                    IllegalStateException(
                        AppLocalization.tr("فقط صاحب الحساب الأساسي يمكنه إلغاء صلاحيات الأعضاء.", "Only the primary account owner can revoke member access.")
                    )
                )
            }
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmailRaw)
            require(StudioAccessLinkCodec.isValidEmail(cleanEmail)) {
                AppLocalization.tr("البريد الإلكتروني غير صالح.", "Invalid email address.")
            }
            val memberRef = db.collection("users").document(ownerUid)
                .collection("members").document(cleanEmail)
            val accessRef = db.collection("studio_access").document(cleanEmail)

            memberRef.delete().await()
            runCatching {
                val accessSnap = accessRef.get().await()
                if (accessSnap.exists() && accessSnap.getString("ownerUid") == ownerUid) {
                    accessRef.delete().await()
                }
            }
            // Rotate the team join token: a removed member still holds the old Team Link Code
            // and could otherwise re-join on their own straight away. Members already in the
            // team are unaffected; only not-yet-used link codes stop working.
            runCatching {
                db.collection("users").document(ownerUid)
                    .collection("settings").document("studio")
                    .update(
                        mapOf(
                            "teamLinkToken" to UUID.randomUUID().toString().replace("-", ""),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun joinWorkspaceViaTeamLinkToken(
        ownerUid: String,
        ownerEmail: String,
        studioName: String,
        teamLinkToken: String,
        memberLabel: String
    ): Result<SharedWorkspaceAccess> {
        return try {
            val signedInUser = auth.currentUser
                ?: throw IllegalStateException(
                    AppLocalization.tr("يجب تسجيل الدخول بحساب Google أولاً.", "Please sign in with Google first.")
                )
            val cleanOwnerUid = ownerUid.trim().take(128)
            val cleanToken = teamLinkToken.trim().take(128)
            require(cleanOwnerUid.isNotBlank() && cleanToken.length >= 16) {
                AppLocalization.tr("كود الربط لا يحتوي على صلاحية سحابية صالحة.", "Link code does not include a valid workspace token.")
            }
            if (cleanOwnerUid == signedInUser.uid) {
                return Result.failure(
                    IllegalStateException(
                        AppLocalization.tr("هذا الكود يخص حساب الاستوديو الحالي بالفعل.", "This link code belongs to your current account.")
                    )
                )
            }
            val cleanMemberEmail = StudioAccessLinkCodec.normalizeEmail(signedInUser.email.orEmpty())
            require(StudioAccessLinkCodec.isValidEmail(cleanMemberEmail)) {
                AppLocalization.tr("تعذر تحديد بريد Gmail للحساب الحالي.", "Unable to determine current account Gmail.")
            }
            val cleanOwnerEmail = StudioAccessLinkCodec.normalizeEmail(ownerEmail).take(160)
            val cleanStudio = studioName.trim().ifBlank { "استوديو فاروق" }.take(100)
            val cleanLabel = memberLabel.trim()
                .ifBlank { signedInUser.displayName?.trim().orEmpty() }
                .ifBlank { cleanMemberEmail.substringBefore("@") }
                .take(80)

            val memberRef = db.collection("users").document(cleanOwnerUid)
                .collection("members").document(cleanMemberEmail)
            val accessRef = db.collection("studio_access").document(cleanMemberEmail)

            val existingMemberSnap = runCatching {
                memberRef.get().await().takeIf { it.exists() }
            }.getOrNull()
            val existingMemberCreatedAt = existingMemberSnap?.getTimestamp("createdAt")
            val existingAccessCreatedAt = runCatching {
                accessRef.get().await().takeIf {
                    it.exists() && it.getString("ownerUid") == cleanOwnerUid
                }?.getTimestamp("createdAt")
            }.getOrNull()

            // Someone joining with the team link comes in as a photographer; re-using the link
            // keeps whatever role the owner already gave them (the rules enforce both).
            val joinRole = existingMemberSnap?.getString("role")
                ?.let { StudioRole.fromStored(it).raw }
                ?: StudioRole.PHOTOGRAPHER.raw

            fun memberPayload(role: String) = mapOf(
                "ownerUid" to cleanOwnerUid,
                "ownerEmail" to cleanOwnerEmail,
                "memberEmail" to cleanMemberEmail,
                "label" to cleanLabel,
                "role" to role,
                "active" to true,
                "linkToken" to cleanToken,
                "createdAt" to (existingMemberCreatedAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            fun accessPayload(role: String) = mapOf(
                "ownerUid" to cleanOwnerUid,
                "ownerEmail" to cleanOwnerEmail,
                "memberEmail" to cleanMemberEmail,
                "studioName" to cleanStudio,
                "role" to role,
                "active" to true,
                "accepted" to true,
                "linkToken" to cleanToken,
                "createdAt" to (existingAccessCreatedAt ?: FieldValue.serverTimestamp()),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            suspend fun commitJoin(role: String) {
                db.batch().apply {
                    set(memberRef, memberPayload(role))
                    set(accessRef, accessPayload(role))
                }.commit().await()
            }

            var grantedRole = joinRole
            try {
                commitJoin(joinRole)
            } catch (e: FirebaseFirestoreException) {
                // Rules from before team roles only accept FULL_ACCESS. The new rules never
                // accept FULL_ACCESS through a link, so this retry cannot raise anyone's role.
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    joinRole != StudioRole.FULL_ACCESS.raw
                ) {
                    grantedRole = StudioRole.FULL_ACCESS.raw
                    commitJoin(grantedRole)
                } else {
                    throw e
                }
            }

            Result.success(
                SharedWorkspaceAccess(
                    ownerUid = cleanOwnerUid,
                    ownerEmail = cleanOwnerEmail,
                    memberEmail = cleanMemberEmail,
                    studioName = cleanStudio,
                    role = grantedRole,
                    active = true,
                    accepted = true
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                Result.failure(
                    IllegalStateException(
                        AppLocalization.tr(
                            "تعذر الانضمام لمساحة الاستوديو بالكود؛ تأكد من نشر firestore.rules المحدّث وتحديث كود الربط من جهاز المالك.",
                            "Could not join studio workspace with this code; ensure updated firestore.rules are deployed and copy a fresh link code from the owner device."
                        )
                    )
                )
            } else {
                Result.failure(e)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun acceptSharedWorkspaceInvite(): Result<Unit> {
        return try {
            val signedInEmail = StudioAccessLinkCodec.normalizeEmail(auth.currentUser?.email.orEmpty())
            require(StudioAccessLinkCodec.isValidEmail(signedInEmail)) {
                AppLocalization.tr("تعذر تحديد البريد الإلكتروني للحساب الحالي.", "Unable to determine current account email.")
            }
            db.collection("studio_access").document(signedInEmail)
                .update(
                    mapOf(
                        "accepted" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun leaveSharedWorkspace(ownerUid: String = ""): Result<Unit> {
        return try {
            val signedInEmail = StudioAccessLinkCodec.normalizeEmail(auth.currentUser?.email.orEmpty())
            require(StudioAccessLinkCodec.isValidEmail(signedInEmail)) {
                AppLocalization.tr("تعذر تحديد البريد الإلكتروني للحساب الحالي.", "Unable to determine current account email.")
            }
            val accessRef = db.collection("studio_access").document(signedInEmail)
            val resolvedOwnerUid = ownerUid.trim().ifBlank {
                runCatching { accessRef.get().await().getString("ownerUid").orEmpty() }.getOrDefault("")
            }
            if (resolvedOwnerUid.isNotBlank() && resolvedOwnerUid != auth.currentUser?.uid) {
                runCatching {
                    db.collection("users").document(resolvedOwnerUid)
                        .collection("members").document(signedInEmail)
                        .delete()
                        .await()
                }
            }
            runCatching { accessRef.delete().await() }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- CLOUD SHEET DELETION OUTBOX (CROSS-DEVICE SYNC) ---

    suspend fun enqueueCloudSheetDeletion(deletion: PendingSheetDeletion): Result<Unit> {
        val normReceipt = normalizeReceiptKey(deletion.receiptNumber)
        if (normReceipt.isBlank()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val docId = "del_" + normReceipt.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80)
            val docRef = db.collection("users").document(uid).collection("sheet_outbox").document(docId)
            docRef.set(
                mapOf(
                    "receiptNumber" to deletion.receiptNumber.trim().take(40),
                    "clientName" to deletion.clientName.trim().take(100),
                    "occasionType" to deletion.occasionType.trim().take(80),
                    "sessionDateMillis" to deletion.sessionDateMillis.coerceAtLeast(0L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).awaitWriteOrLocalQueue(docRef.path, OperationType.WRITE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadCloudSheetDeletions(): List<PendingSheetDeletion> {
        return try {
            val uid = requireUserId()
            val snap = db.collection("users").document(uid).collection("sheet_outbox").get().await()
            snap.documents.mapNotNull { doc ->
                val receipt = doc.getString("receiptNumber").orEmpty().trim()
                if (receipt.isBlank()) null else PendingSheetDeletion(
                    receiptNumber = receipt,
                    clientName = doc.getString("clientName").orEmpty(),
                    occasionType = doc.getString("occasionType").orEmpty(),
                    sessionDateMillis = doc.getLong("sessionDateMillis") ?: 0L
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun removeCloudSheetDeletion(receiptNumber: String) {
        val normReceipt = normalizeReceiptKey(receiptNumber)
        if (normReceipt.isBlank()) return
        runCatching {
            val uid = requireUserId()
            val docId = "del_" + normReceipt.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(80)
            db.collection("users").document(uid).collection("sheet_outbox").document(docId)
                .delete()
                .awaitWriteOrLocalQueue("users/$uid/sheet_outbox/$docId", OperationType.DELETE)
        }
    }

    // --- CONNECTED DEVICES & UNIFIED CROSS-DEVICE SYNC / UPDATE STATE ---

    fun observeConnectedDevices(
        userId: String,
        onPermissionDenied: () -> Unit = {}
    ): Flow<List<ConnectedDevice>> = callbackFlow {
        val uid = requireUserId()
        if (uid != userId) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = db.collection("users").document(uid).collection("devices")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        onPermissionDenied()
                        trySend(emptyList())
                        close()
                    } else if (error.code == FirebaseFirestoreException.Code.UNAUTHENTICATED) {
                        trySend(emptyList())
                        close()
                    }
                    return@addSnapshotListener
                }
                val devices = snapshot?.toObjects(
                    ConnectedDevice::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.sortedByDescending {
                    maxOf(
                        it.updatedAt?.toDate()?.time ?: 0L,
                        it.lastSeenAtMillis,
                        it.lastSyncedAtMillis
                    )
                }.orEmpty()
                trySend(devices)
            }
        awaitClose { registration.remove() }
    }

    suspend fun upsertDeviceHeartbeat(
        deviceId: String,
        deviceName: String,
        appVersionName: String,
        appVersionCode: Int,
        lastSyncedAtMillis: Long = 0L,
        memberName: String = "",
        autoTrackingEnabled: Boolean = true
    ): Result<Unit> {
        val cleanId = deviceId.trim().take(128)
        if (cleanId.isEmpty()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val email = StudioAccessLinkCodec.normalizeEmail(auth.currentUser?.email.orEmpty()).take(160)
            val docRef = db.collection("users").document(uid).collection("devices").document(cleanId)
            val effectiveSyncMillis = if (lastSyncedAtMillis > 0L) lastSyncedAtMillis else now
            val basePayload = mapOf(
                "deviceId" to cleanId,
                "deviceName" to deviceName.trim().ifBlank { "Android Phone" }.take(120),
                "userEmail" to email,
                "appVersionName" to appVersionName.trim().ifBlank { "1.0" }.take(40),
                "appVersionCode" to appVersionCode.coerceAtLeast(0),
                "lastSyncedAtMillis" to effectiveSyncMillis,
                "lastSeenAtMillis" to now,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val extendedPayload = basePayload + mapOf(
                "memberName" to memberName.trim().take(100),
                "autoTrackingEnabled" to autoTrackingEnabled
            )
            try {
                docRef.set(extendedPayload).awaitWriteOrLocalQueue(
                    docPath = docRef.path,
                    operation = OperationType.WRITE,
                    timeoutMs = 8_000L
                )
            } catch (e: Exception) {
                if (e.isFirestorePermissionDenied()) {
                    docRef.set(basePayload).awaitWriteOrLocalQueue(
                        docPath = docRef.path,
                        operation = OperationType.WRITE,
                        timeoutMs = 8_000L
                    )
                } else {
                    throw e
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeConnectedDevice(deviceId: String): Result<Unit> {
        val cleanId = deviceId.trim().take(128)
        if (cleanId.isEmpty()) return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("devices").document(cleanId)
            docRef.delete().awaitWriteOrLocalQueue(docRef.path, OperationType.DELETE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun observeWorkspaceSyncState(userId: String): Flow<WorkspaceSyncState?> = callbackFlow {
        val uid = requireUserId()
        if (uid != userId) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val registration = db.collection("users").document(uid)
            .collection("sync_state").document("live")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        error.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
                    ) {
                        trySend(null)
                        close()
                    }
                    return@addSnapshotListener
                }
                val state = if (snapshot != null && snapshot.exists()) {
                    snapshot.toObject(
                        WorkspaceSyncState::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                } else {
                    null
                }
                trySend(state)
            }
        awaitClose { registration.remove() }
    }

    suspend fun publishWorkspaceSyncState(
        currentState: WorkspaceSyncState?,
        triggeredByDeviceId: String,
        triggeredByDeviceName: String,
        incrementNonce: Boolean = true,
        latestAppVersionCode: Int? = null,
        latestAppVersionName: String? = null,
        latestApkUrl: String? = null,
        updateNotes: String? = null
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val isOwner = auth.currentUser?.uid == uid
            val now = System.currentTimeMillis()
            val docRef = db.collection("users").document(uid)
                .collection("sync_state").document("live")
            val nextNonce = if (incrementNonce) {
                maxOf((currentState?.syncNonce ?: 0L) + 1L, now)
            } else {
                currentState?.syncNonce ?: 0L
            }
            val wantsReleaseUpdate = latestAppVersionCode != null ||
                latestAppVersionName != null ||
                latestApkUrl != null ||
                updateNotes != null

            val exists = currentState != null || documentExistsOfflineSafe(docRef)
            if (exists && (!isOwner || !wantsReleaseUpdate)) {
                val pulseOnly = mapOf(
                    "syncNonce" to nextNonce,
                    "triggeredByDeviceId" to triggeredByDeviceId.trim().take(128),
                    "triggeredByDeviceName" to triggeredByDeviceName.trim().take(120),
                    "lastSyncAtMillis" to now,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(pulseOnly).awaitWriteOrLocalQueue(docRef.path, OperationType.UPDATE)
                return Result.success(Unit)
            }

            val resolvedCode = if (isOwner) {
                (latestAppVersionCode ?: currentState?.latestAppVersionCode ?: 0).coerceIn(0, 1_000_000)
            } else {
                0
            }
            val resolvedName = if (isOwner) {
                (latestAppVersionName ?: currentState?.latestAppVersionName.orEmpty()).trim().take(40)
            } else {
                ""
            }
            val resolvedUrl = if (isOwner) {
                (latestApkUrl ?: currentState?.latestApkUrl.orEmpty()).trim().take(500)
            } else {
                ""
            }
            val resolvedNotes = if (isOwner) {
                (updateNotes ?: currentState?.updateNotes.orEmpty()).trim().take(1000)
            } else {
                ""
            }
            val payload = mapOf(
                "syncNonce" to nextNonce,
                "triggeredByDeviceId" to triggeredByDeviceId.trim().take(128),
                "triggeredByDeviceName" to triggeredByDeviceName.trim().take(120),
                "lastSyncAtMillis" to now,
                "latestAppVersionCode" to resolvedCode,
                "latestAppVersionName" to resolvedName,
                "latestApkUrl" to resolvedUrl,
                "updateNotes" to resolvedNotes,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).awaitWriteOrLocalQueue(docRef.path, OperationType.WRITE)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
