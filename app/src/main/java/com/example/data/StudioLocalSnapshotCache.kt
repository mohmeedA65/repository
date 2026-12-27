package com.example.data

import android.content.Context
import android.util.Log
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date

data class StudioCachedSnapshot(
    val savedAtMillis: Long = 0L,
    val bookings: List<Booking>? = null,
    val followUps: List<FollowUpTask>? = null,
    val packages: List<StudioPackage>? = null,
    val expenses: List<StudioExpense>? = null,
    val profile: StudioProfile? = null
)

data class PendingSheetDeletion(
    val receiptNumber: String,
    val clientName: String = "",
    val occasionType: String = "",
    val sessionDateMillis: Long = 0L
)

object StudioLocalSnapshotCache {
    private const val TAG = "StudioSnapshotCache"
    private const val PREFS_NAME = "farouk_studio_instant_cache_prefs"
    private const val REOPENED_PREFS_NAME = "studio_reopened_bookings_prefs"
    private const val REOPENED_KEY_PREFIX = "reopened_"
    private const val SNAPSHOT_FILE_PREFIX = "studio_snapshot_v1_"
    private const val SNAPSHOT_FILE_SUFFIX = ".json"

    private const val KEY_SHEET_SYNC_PREFIX = "sheet_sync_ts_"
    private const val KEY_PENDING_DELETIONS_PREFIX = "pending_sheet_deletions_"
    private const val KEY_SHARED_UID_PREFIX = "shared_owner_uid_"
    private const val KEY_SHARED_OWNER_EMAIL_PREFIX = "shared_owner_email_"
    private const val KEY_SHARED_MEMBER_EMAIL_PREFIX = "shared_member_email_"
    private const val KEY_SHARED_STUDIO_NAME_PREFIX = "shared_studio_name_"
    private const val KEY_SHARED_ROLE_PREFIX = "shared_role_"
    private const val KEY_SHARED_ACTIVE_PREFIX = "shared_active_"
    private const val KEY_ACCEPTED_WORKSPACES_PREFIX = "accepted_workspaces_"

    private val ioLock = Any()

    private fun safeKey(raw: String): String {
        val clean = raw.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return clean.ifBlank { "default" }
    }

    private fun snapshotFile(context: Context, workspaceOwnerId: String): File {
        val appCtx = context.applicationContext ?: context
        return File(appCtx.filesDir, "$SNAPSHOT_FILE_PREFIX${safeKey(workspaceOwnerId)}$SNAPSHOT_FILE_SUFFIX")
    }

    fun loadReopenedBookingIds(context: Context, workspaceOwnerId: String): Set<String> {
        if (workspaceOwnerId.isBlank()) return emptySet()
        val appCtx = context.applicationContext ?: context
        return appCtx.getSharedPreferences(REOPENED_PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet("$REOPENED_KEY_PREFIX$workspaceOwnerId", emptySet())
            .orEmpty()
            .filter { it.isNotBlank() }
            .toSet()
    }

    fun saveReopenedBookingIds(context: Context, workspaceOwnerId: String, ids: Set<String>) {
        if (workspaceOwnerId.isBlank()) return
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(REOPENED_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet("$REOPENED_KEY_PREFIX$workspaceOwnerId", ids.filter { it.isNotBlank() }.toSet())
            .apply()
    }

    private fun sheetSyncKey(workspaceOwnerId: String, sheetsUrl: String): String {
        val normUrl = sheetsUrl.trim()
        val urlHash = Integer.toHexString(normUrl.hashCode())
        return "$KEY_SHEET_SYNC_PREFIX${safeKey(workspaceOwnerId)}_$urlHash"
    }

    fun load(context: Context, workspaceOwnerId: String): StudioCachedSnapshot? {
        if (workspaceOwnerId.isBlank()) return null
        return synchronized(ioLock) {
            runCatching {
                val file = snapshotFile(context, workspaceOwnerId)
                if (!file.exists() || !file.isFile) return@synchronized null
                val raw = file.readText(Charsets.UTF_8)
                if (raw.isBlank()) return@synchronized null
                val root = JSONObject(raw)
                StudioCachedSnapshot(
                    savedAtMillis = root.optLong("savedAtMillis", 0L),
                    bookings = root.optJSONArray("bookings")?.let { parseBookings(it) },
                    followUps = root.optJSONArray("followUps")?.let { parseFollowUps(it) },
                    packages = root.optJSONArray("packages")?.let { parsePackages(it) },
                    expenses = root.optJSONArray("expenses")?.let { parseExpenses(it) },
                    profile = root.optJSONObject("profile")?.let { parseProfile(it, workspaceOwnerId) }
                )
            }.onFailure { err ->
                Log.w(TAG, "Failed to read local studio snapshot", err)
            }.getOrNull()
        }
    }

    fun save(context: Context, workspaceOwnerId: String, snapshot: StudioCachedSnapshot) {
        if (workspaceOwnerId.isBlank()) return
        synchronized(ioLock) {
            saveInternal(context, workspaceOwnerId, snapshot)
        }
    }

    fun saveBookingsAndProfile(
        context: Context,
        workspaceOwnerId: String,
        bookings: List<Booking>,
        profile: StudioProfile
    ) {
        if (workspaceOwnerId.isBlank()) return
        synchronized(ioLock) {
            val existing = runCatching {
                val file = snapshotFile(context, workspaceOwnerId)
                if (file.exists() && file.isFile) {
                    val root = JSONObject(file.readText(Charsets.UTF_8))
                    // Only deserialize preserved collections; bookings & profile are replaced below
                    StudioCachedSnapshot(
                        savedAtMillis = root.optLong("savedAtMillis", 0L),
                        bookings = null,
                        followUps = root.optJSONArray("followUps")?.let { parseFollowUps(it) },
                        packages = root.optJSONArray("packages")?.let { parsePackages(it) },
                        expenses = root.optJSONArray("expenses")?.let { parseExpenses(it) },
                        profile = null
                    )
                } else {
                    null
                }
            }.getOrNull()

            val merged = StudioCachedSnapshot(
                savedAtMillis = System.currentTimeMillis(),
                bookings = bookings,
                followUps = existing?.followUps,
                packages = existing?.packages,
                expenses = existing?.expenses,
                profile = profile
            )
            saveInternal(context, workspaceOwnerId, merged)
        }
    }

    fun updateCachedBookingLocationSession(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String,
        session: LocationSession
    ) {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank() || memberKey.isBlank()) return
        synchronized(ioLock) {
            val existing = load(context, workspaceOwnerId) ?: return
            val existingBookings = existing.bookings ?: return
            var changed = false
            val updatedBookings = existingBookings.map { booking ->
                if (booking.id == bookingId) {
                    changed = true
                    booking.copy(locationSessions = booking.locationSessions + (memberKey to session))
                } else {
                    booking
                }
            }
            if (changed) {
                saveInternal(
                    context,
                    workspaceOwnerId,
                    existing.copy(savedAtMillis = System.currentTimeMillis(), bookings = updatedBookings)
                )
            }
        }
    }

    fun updateCachedBookingVenueCoordinates(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        venueLat: Double,
        venueLng: Double,
        venueRadiusMeters: Int
    ) {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank()) return
        synchronized(ioLock) {
            val existing = load(context, workspaceOwnerId) ?: return
            val existingBookings = existing.bookings ?: return
            var changed = false
            val updatedBookings = existingBookings.map { booking ->
                if (booking.id == bookingId) {
                    changed = true
                    booking.copy(
                        venueLat = venueLat,
                        venueLng = venueLng,
                        venueRadiusMeters = venueRadiusMeters
                    )
                } else {
                    booking
                }
            }
            if (changed) {
                saveInternal(
                    context,
                    workspaceOwnerId,
                    existing.copy(savedAtMillis = System.currentTimeMillis(), bookings = updatedBookings)
                )
            }
        }
    }

    private fun saveInternal(
        context: Context,
        workspaceOwnerId: String,
        snapshot: StudioCachedSnapshot
    ) {
        runCatching {
            val target = snapshotFile(context, workspaceOwnerId)
            val parent = target.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val root = JSONObject().apply {
                put("savedAtMillis", if (snapshot.savedAtMillis > 0L) snapshot.savedAtMillis else System.currentTimeMillis())
                snapshot.bookings?.let { put("bookings", serializeBookings(it)) }
                snapshot.followUps?.let { put("followUps", serializeFollowUps(it)) }
                snapshot.packages?.let { put("packages", serializePackages(it)) }
                snapshot.expenses?.let { put("expenses", serializeExpenses(it)) }
                snapshot.profile?.let { put("profile", serializeProfile(it)) }
            }
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (target.exists() && !tmp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            } else if (!target.exists() && !tmp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to write local studio snapshot", err)
        }
    }

    fun loadSharedWorkspace(context: Context, signedInUid: String): SharedWorkspaceAccess? {
        if (signedInUid.isBlank()) return null
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val ownerUid = prefs.getString("$KEY_SHARED_UID_PREFIX$signedInUid", null)?.trim().orEmpty()
        val active = prefs.getBoolean("$KEY_SHARED_ACTIVE_PREFIX$signedInUid", false)
        if (!active || ownerUid.isBlank() || ownerUid == signedInUid) return null
        return SharedWorkspaceAccess(
            ownerUid = ownerUid,
            ownerEmail = prefs.getString("$KEY_SHARED_OWNER_EMAIL_PREFIX$signedInUid", "").orEmpty(),
            memberEmail = prefs.getString("$KEY_SHARED_MEMBER_EMAIL_PREFIX$signedInUid", "").orEmpty(),
            studioName = prefs.getString("$KEY_SHARED_STUDIO_NAME_PREFIX$signedInUid", "").orEmpty(),
            role = prefs.getString("$KEY_SHARED_ROLE_PREFIX$signedInUid", "FULL_ACCESS").orEmpty(),
            active = true
        )
    }

    fun saveSharedWorkspace(
        context: Context,
        signedInUid: String,
        access: SharedWorkspaceAccess?
    ) {
        if (signedInUid.isBlank()) return
        val appCtx = context.applicationContext ?: context
        val editor = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (access == null || !access.active || access.ownerUid.isBlank() || access.ownerUid == signedInUid) {
            editor.remove("$KEY_SHARED_UID_PREFIX$signedInUid")
            editor.remove("$KEY_SHARED_OWNER_EMAIL_PREFIX$signedInUid")
            editor.remove("$KEY_SHARED_MEMBER_EMAIL_PREFIX$signedInUid")
            editor.remove("$KEY_SHARED_STUDIO_NAME_PREFIX$signedInUid")
            editor.remove("$KEY_SHARED_ROLE_PREFIX$signedInUid")
            editor.remove("$KEY_SHARED_ACTIVE_PREFIX$signedInUid")
        } else {
            editor.putString("$KEY_SHARED_UID_PREFIX$signedInUid", access.ownerUid)
            editor.putString("$KEY_SHARED_OWNER_EMAIL_PREFIX$signedInUid", access.ownerEmail)
            editor.putString("$KEY_SHARED_MEMBER_EMAIL_PREFIX$signedInUid", access.memberEmail)
            editor.putString("$KEY_SHARED_STUDIO_NAME_PREFIX$signedInUid", access.studioName)
            editor.putString("$KEY_SHARED_ROLE_PREFIX$signedInUid", access.role)
            editor.putBoolean("$KEY_SHARED_ACTIVE_PREFIX$signedInUid", true)
        }
        editor.apply()
    }

    fun getLastSheetSyncMillis(
        context: Context,
        workspaceOwnerId: String,
        sheetsUrl: String
    ): Long {
        if (workspaceOwnerId.isBlank() || sheetsUrl.isBlank()) return 0L
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(sheetSyncKey(workspaceOwnerId, sheetsUrl), 0L)
    }

    fun recordSheetSyncMillis(
        context: Context,
        workspaceOwnerId: String,
        sheetsUrl: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (workspaceOwnerId.isBlank() || sheetsUrl.isBlank()) return
        val appCtx = context.applicationContext ?: context
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(sheetSyncKey(workspaceOwnerId, sheetsUrl), nowMillis)
            .apply()
    }

    private fun pendingDeletionsKey(workspaceOwnerId: String): String =
        "$KEY_PENDING_DELETIONS_PREFIX${safeKey(workspaceOwnerId)}"

    fun loadPendingSheetDeletions(
        context: Context,
        workspaceOwnerId: String
    ): List<PendingSheetDeletion> {
        if (workspaceOwnerId.isBlank()) return emptyList()
        val appCtx = context.applicationContext ?: context
        return synchronized(ioLock) {
            runCatching {
                val raw = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(pendingDeletionsKey(workspaceOwnerId), null)
                    ?.trim()
                    .orEmpty()
                if (raw.isEmpty()) return@synchronized emptyList()
                val arr = JSONArray(raw)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val receiptNo = StudioDigits.normalizeToLatin(o.optString("receiptNumber", "")).trim()
                        if (receiptNo.isNotEmpty()) {
                            add(
                                PendingSheetDeletion(
                                    receiptNumber = receiptNo,
                                    clientName = o.optString("clientName", "").trim(),
                                    occasionType = o.optString("occasionType", "").trim(),
                                    sessionDateMillis = o.optLong("sessionDateMillis", 0L)
                                )
                            )
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
    }

    fun enqueuePendingSheetDeletion(
        context: Context,
        workspaceOwnerId: String,
        deletion: PendingSheetDeletion
    ) {
        val normReceipt = StudioDigits.normalizeToLatin(deletion.receiptNumber).trim()
        if (workspaceOwnerId.isBlank() || normReceipt.isEmpty()) return
        val appCtx = context.applicationContext ?: context
        synchronized(ioLock) {
            val current = loadPendingSheetDeletions(appCtx, workspaceOwnerId)
                .filterNot { StudioDigits.normalizeToLatin(it.receiptNumber).trim() == normReceipt }
            val updated = (current + deletion.copy(receiptNumber = normReceipt)).takeLast(200)
            savePendingSheetDeletionsLocked(appCtx, workspaceOwnerId, updated)
        }
    }

    fun removePendingSheetDeletion(
        context: Context,
        workspaceOwnerId: String,
        receiptNumber: String
    ) {
        val normReceipt = StudioDigits.normalizeToLatin(receiptNumber).trim()
        if (workspaceOwnerId.isBlank() || normReceipt.isEmpty()) return
        val appCtx = context.applicationContext ?: context
        synchronized(ioLock) {
            val current = loadPendingSheetDeletions(appCtx, workspaceOwnerId)
            val updated = current.filterNot { StudioDigits.normalizeToLatin(it.receiptNumber).trim() == normReceipt }
            savePendingSheetDeletionsLocked(appCtx, workspaceOwnerId, updated)
        }
    }

    private fun savePendingSheetDeletionsLocked(
        appCtx: Context,
        workspaceOwnerId: String,
        list: List<PendingSheetDeletion>
    ) {
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (list.isEmpty()) {
            prefs.edit().remove(pendingDeletionsKey(workspaceOwnerId)).apply()
            return
        }
        val arr = JSONArray().apply {
            list.forEach { item ->
                put(
                    JSONObject().apply {
                        put("receiptNumber", item.receiptNumber)
                        put("clientName", item.clientName)
                        put("occasionType", item.occasionType)
                        put("sessionDateMillis", item.sessionDateMillis)
                    }
                )
            }
        }
        prefs.edit().putString(pendingDeletionsKey(workspaceOwnerId), arr.toString()).apply()
    }

    fun isSharedWorkspaceAccepted(context: Context, signedInUid: String, ownerUid: String): Boolean {
        if (signedInUid.isBlank() || ownerUid.isBlank()) return false
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedAccepted = prefs.getStringSet("$KEY_ACCEPTED_WORKSPACES_PREFIX${safeKey(signedInUid)}", emptySet()).orEmpty()
        if (ownerUid in savedAccepted) return true
        // Backward compatibility: an already-active locally cached shared workspace stays accepted
        val cachedOwner = prefs.getString("$KEY_SHARED_UID_PREFIX$signedInUid", null)
        val cachedActive = prefs.getBoolean("$KEY_SHARED_ACTIVE_PREFIX$signedInUid", false)
        return cachedActive && cachedOwner == ownerUid
    }

    fun markSharedWorkspaceAccepted(context: Context, signedInUid: String, ownerUid: String, accepted: Boolean = true) {
        if (signedInUid.isBlank() || ownerUid.isBlank()) return
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = "$KEY_ACCEPTED_WORKSPACES_PREFIX${safeKey(signedInUid)}"
        val current = prefs.getStringSet(key, emptySet()).orEmpty().toMutableSet()
        if (accepted) current.add(ownerUid) else current.remove(ownerUid)
        prefs.edit().putStringSet(key, current).apply()
    }

    fun clearWorkspaceSnapshot(context: Context, workspaceOwnerId: String) {
        if (workspaceOwnerId.isBlank()) return
        val appCtx = context.applicationContext ?: context
        synchronized(ioLock) {
            runCatching { snapshotFile(appCtx, workspaceOwnerId).delete() }
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(pendingDeletionsKey(workspaceOwnerId))
                .apply()
            appCtx.getSharedPreferences(REOPENED_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove("$REOPENED_KEY_PREFIX$workspaceOwnerId")
                .apply()
        }
    }

    fun clearAll(context: Context) {
        val appCtx = context.applicationContext ?: context
        synchronized(ioLock) {
            runCatching {
                appCtx.filesDir.listFiles()?.forEach { file ->
                    if (file.name.startsWith(SNAPSHOT_FILE_PREFIX)) {
                        file.delete()
                    }
                }
            }.onFailure { err ->
                Log.w(TAG, "Failed to delete cached snapshot files", err)
            }
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
            appCtx.getSharedPreferences(REOPENED_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
    }

    private fun timestampToMillis(ts: Timestamp?): Long = ts?.toDate()?.time ?: 0L

    private fun millisToTimestamp(ms: Long): Timestamp? = if (ms > 0L) Timestamp(Date(ms)) else null

    private fun serializeBookings(list: List<Booking>): JSONArray = JSONArray().apply {
        list.forEach { b ->
            put(
                JSONObject().apply {
                    put("id", b.id)
                    put("userId", b.userId)
                    put("receiptNumber", b.receiptNumber)
                    put("clientName", b.clientName)
                    put("clientPhone", b.clientPhone)
                    put("clientPhone2", b.clientPhone2)
                    put("occasionType", b.occasionType)
                    put("packageName", b.packageName)
                    put("sessionDateMillis", b.sessionDateMillis)
                    put("hasExplicitTime", b.hasExplicitTime)
                    put("deliveryDate", b.deliveryDate)
                    put("location", b.location)
                    put("totalAmount", b.totalAmount)
                    put("depositAmount", b.depositAmount)
                    put("extrasSummary", b.extrasSummary)
                    put("extrasTotal", b.extrasTotal)
                    put("photographerName", b.photographerName)
                    put("printCost", b.printCost)
                    put("photographerFee", b.photographerFee)
                    put("paymentMethod", b.paymentMethod)
                    put("status", b.status)
                    put("reminderMinutesBefore", b.reminderMinutesBefore)
                    put("notes", b.notes)
                    put("followUpNote", b.followUpNote)
                    put("followUpDone", b.followUpDone)
                    put("pendingSync", b.pendingSync)
                    put("syncedToSheet", b.syncedToSheet)
                    put("deliveryStage", b.deliveryStage)
                    put("galleryLink", b.galleryLink)
                    put("paymentHistory", b.paymentHistory)
                    put("photographerPaid", b.photographerPaid)
                    if (b.assignedEmails.isNotEmpty()) put("assignedEmails", JSONArray(b.assignedEmails))
                    if (b.crewFees.isNotEmpty()) put("crewFees", JSONObject(b.crewFees))
                    if (b.crewNote.isNotBlank()) put("crewNote", b.crewNote)
                    if (b.venueLat != null) put("venueLat", b.venueLat)
                    if (b.venueLng != null) put("venueLng", b.venueLng)
                    put("venueRadiusMeters", b.venueRadiusMeters)
                    if (b.locationSessions.isNotEmpty()) {
                        put("locationSessions", serializeLocationSessions(b.locationSessions))
                    }
                    put("createdAtMs", timestampToMillis(b.createdAt))
                    put("updatedAtMs", timestampToMillis(b.updatedAt))
                }
            )
        }
    }

    internal fun parseBookings(arr: JSONArray): List<Booking> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                Booking(
                    id = o.optString("id", ""),
                    userId = o.optString("userId", ""),
                    receiptNumber = o.optString("receiptNumber", ""),
                    clientName = o.optString("clientName", ""),
                    clientPhone = o.optString("clientPhone", ""),
                    clientPhone2 = o.optString("clientPhone2", ""),
                    occasionType = o.optString("occasionType", ""),
                    packageName = o.optString("packageName", ""),
                    sessionDateMillis = o.optLong("sessionDateMillis", 0L),
                    hasExplicitTime = o.optBoolean("hasExplicitTime", true),
                    deliveryDate = o.optString("deliveryDate", ""),
                    location = o.optString("location", ""),
                    totalAmount = o.optDouble("totalAmount", 0.0),
                    depositAmount = o.optDouble("depositAmount", 0.0),
                    extrasSummary = o.optString("extrasSummary", ""),
                    extrasTotal = o.optDouble("extrasTotal", 0.0),
                    photographerName = o.optString("photographerName", ""),
                    printCost = o.optDouble("printCost", 0.0),
                    photographerFee = o.optDouble("photographerFee", 0.0),
                    paymentMethod = o.optString("paymentMethod", PaymentMethod.CASH.name),
                    status = o.optString("status", BookingStatus.CONFIRMED.name),
                    reminderMinutesBefore = o.optLong("reminderMinutesBefore", 1440L),
                    notes = o.optString("notes", ""),
                    followUpNote = o.optString("followUpNote", ""),
                    followUpDone = o.optBoolean("followUpDone", false),
                    pendingSync = o.optBoolean("pendingSync", false),
                    syncedToSheet = o.optBoolean("syncedToSheet", false),
                    deliveryStage = o.optString("deliveryStage", DeliveryStage.NOT_STARTED.name),
                    galleryLink = o.optString("galleryLink", ""),
                    paymentHistory = o.optString("paymentHistory", ""),
                    photographerPaid = o.optBoolean("photographerPaid", false),
                    venueLat = if (o.has("venueLat") && !o.isNull("venueLat")) o.optDouble("venueLat").takeIf { !it.isNaN() } else null,
                    venueLng = if (o.has("venueLng") && !o.isNull("venueLng")) o.optDouble("venueLng").takeIf { !it.isNaN() } else null,
                    venueRadiusMeters = o.optInt("venueRadiusMeters", 250).coerceIn(50, 5000),
                    locationSessions = parseLocationSessions(o.optJSONObject("locationSessions")),
                    assignedEmails = o.optJSONArray("assignedEmails")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(),
                    crewFees = o.optJSONObject("crewFees")?.let { fees ->
                        fees.keys().asSequence().associateWith { fees.optDouble(it, 0.0) }
                    }.orEmpty(),
                    crewNote = o.optString("crewNote", ""),
                    createdAt = millisToTimestamp(o.optLong("createdAtMs", 0L)),
                    updatedAt = millisToTimestamp(o.optLong("updatedAtMs", 0L))
                )
            )
        }
    }

    private fun serializeFollowUps(list: List<FollowUpTask>): JSONArray = JSONArray().apply {
        list.forEach { t ->
            put(
                JSONObject().apply {
                    put("id", t.id)
                    put("userId", t.userId)
                    put("bookingId", t.bookingId)
                    put("clientName", t.clientName)
                    put("clientPhone", t.clientPhone)
                    put("dueDateMillis", t.dueDateMillis)
                    put("stage", t.stage)
                    put("priority", t.priority)
                    put("done", t.done)
                    put("note", t.note)
                    put("createdAtMs", timestampToMillis(t.createdAt))
                    put("updatedAtMs", timestampToMillis(t.updatedAt))
                }
            )
        }
    }

    internal fun parseFollowUps(arr: JSONArray): List<FollowUpTask> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                FollowUpTask(
                    id = o.optString("id", ""),
                    userId = o.optString("userId", ""),
                    bookingId = o.optString("bookingId", ""),
                    clientName = o.optString("clientName", ""),
                    clientPhone = o.optString("clientPhone", ""),
                    dueDateMillis = o.optLong("dueDateMillis", 0L),
                    stage = o.optString("stage", FollowUpStage.BEFORE_EVENT.name),
                    priority = o.optString("priority", FollowUpPriority.MEDIUM.name),
                    done = o.optBoolean("done", false),
                    note = o.optString("note", ""),
                    createdAt = millisToTimestamp(o.optLong("createdAtMs", 0L)),
                    updatedAt = millisToTimestamp(o.optLong("updatedAtMs", 0L))
                )
            )
        }
    }

    private fun serializePackages(list: List<StudioPackage>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("userId", p.userId)
                    put("name", p.name)
                    put("category", p.category)
                    put("price", p.price)
                    put("defaultPrintCost", p.defaultPrintCost)
                    put("deliveryDays", p.deliveryDays)
                    put("durationHours", p.durationHours)
                    put("deliverables", p.deliverables)
                    put("createdAtMs", timestampToMillis(p.createdAt))
                    put("updatedAtMs", timestampToMillis(p.updatedAt))
                }
            )
        }
    }

    internal fun parsePackages(arr: JSONArray): List<StudioPackage> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                StudioPackage(
                    id = o.optString("id", ""),
                    userId = o.optString("userId", ""),
                    name = o.optString("name", ""),
                    category = o.optString("category", ""),
                    price = o.optDouble("price", 0.0),
                    defaultPrintCost = o.optDouble("defaultPrintCost", 0.0),
                    deliveryDays = o.optInt("deliveryDays", 14),
                    durationHours = o.optDouble("durationHours", 2.0),
                    deliverables = o.optString("deliverables", ""),
                    createdAt = millisToTimestamp(o.optLong("createdAtMs", 0L)),
                    updatedAt = millisToTimestamp(o.optLong("updatedAtMs", 0L))
                )
            )
        }
    }

    private fun serializeExpenses(list: List<StudioExpense>): JSONArray = JSONArray().apply {
        list.forEach { e ->
            put(
                JSONObject().apply {
                    put("id", e.id)
                    put("userId", e.userId)
                    put("title", e.title)
                    put("category", e.category)
                    put("amount", e.amount)
                    put("dateMillis", e.dateMillis)
                    put("note", e.note)
                    put("createdAtMs", timestampToMillis(e.createdAt))
                    put("updatedAtMs", timestampToMillis(e.updatedAt))
                }
            )
        }
    }

    internal fun parseExpenses(arr: JSONArray): List<StudioExpense> = buildList(arr.length()) {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                StudioExpense(
                    id = o.optString("id", ""),
                    userId = o.optString("userId", ""),
                    title = o.optString("title", ""),
                    category = o.optString("category", ExpenseCategory.OTHER.name),
                    amount = o.optDouble("amount", 0.0),
                    dateMillis = o.optLong("dateMillis", 0L),
                    note = o.optString("note", ""),
                    createdAt = millisToTimestamp(o.optLong("createdAtMs", 0L)),
                    updatedAt = millisToTimestamp(o.optLong("updatedAtMs", 0L))
                )
            )
        }
    }

    private fun serializeProfile(p: StudioProfile): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("userId", p.userId)
        put("studioName", p.studioName)
        put("studioEnglishName", p.studioEnglishName)
        put("studioPhone", p.studioPhone)
        put("studioPhone2", p.studioPhone2)
        put("studioAddress", p.studioAddress)
        put("qrUrl", p.qrUrl)
        put("googleSheetsUrl", p.googleSheetsUrl)
        put("googleSheetsSecret", p.googleSheetsSecret)
        put("deletedReceiptNumbers", JSONArray().apply {
            p.deletedReceiptNumbers.forEach { put(it) }
        })
        put("receiptTheme", p.receiptTheme)
        put("currency", p.currency)
        put("receiptTerms", p.receiptTerms)
        put("defaultReminderMinutes", p.defaultReminderMinutes)
        put("teamLinkToken", p.teamLinkToken)
        put("secretsPrivate", p.secretsPrivate)
        put("createdAtMs", timestampToMillis(p.createdAt))
        put("updatedAtMs", timestampToMillis(p.updatedAt))
    }

    private fun parseProfile(o: JSONObject, fallbackUserId: String): StudioProfile {
        val deletedArr = o.optJSONArray("deletedReceiptNumbers")
        val deletedList = buildList {
            if (deletedArr != null) {
                for (i in 0 until deletedArr.length()) {
                    val item = deletedArr.optString(i, "").trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }
        return StudioProfile(
            id = o.optString("id", ""),
            userId = o.optString("userId", fallbackUserId),
            studioName = o.optString("studioName", "استوديو فاروق"),
            studioEnglishName = o.optString("studioEnglishName", DEFAULT_STUDIO_BRAND_SUBTITLE),
            studioPhone = o.optString("studioPhone", DEFAULT_STUDIO_PHONE_1),
            studioPhone2 = o.optString("studioPhone2", DEFAULT_STUDIO_PHONE_2),
            studioAddress = o.optString("studioAddress", ""),
            qrUrl = o.optString("qrUrl", DEFAULT_STUDIO_QR_URL),
            googleSheetsUrl = o.optString("googleSheetsUrl", DEFAULT_GOOGLE_SHEETS_URL),
            googleSheetsSecret = o.optString("googleSheetsSecret", ""),
            deletedReceiptNumbers = deletedList,
            receiptTheme = o.optString("receiptTheme", ReceiptTheme.CLASSIC.name),
            currency = o.optString("currency", "ج.م"),
            receiptTerms = o.optString("receiptTerms", DEFAULT_RECEIPT_TERMS),
            defaultReminderMinutes = o.optLong("defaultReminderMinutes", 1440L),
            teamLinkToken = o.optString("teamLinkToken", ""),
            secretsPrivate = o.optBoolean("secretsPrivate", false),
            createdAt = millisToTimestamp(o.optLong("createdAtMs", 0L)),
            updatedAt = millisToTimestamp(o.optLong("updatedAtMs", 0L))
        )
    }

    private fun serializeLocationSessions(sessions: Map<String, LocationSession>): JSONObject =
        JSONObject().apply {
            sessions.forEach { (key, session) ->
                if (key.isNotBlank()) {
                    put(
                        key,
                        JSONObject().apply {
                            put("deviceId", session.deviceId)
                            put("memberName", session.memberName)
                            put("checkInMillis", session.checkInMillis)
                            put("checkOutMillis", session.checkOutMillis)
                            put("totalMinutes", session.totalMinutes)
                            put("isOnSite", session.isOnSite)
                            put("segmentStartMillis", session.segmentStartMillis)
                            put("lastUpdatedMillis", session.lastUpdatedMillis)
                        }
                    )
                }
            }
        }

    private fun parseLocationSessions(obj: JSONObject?): Map<String, LocationSession> {
        if (obj == null) return emptyMap()
        val result = LinkedHashMap<String, LocationSession>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()?.trim().orEmpty()
            if (key.isEmpty()) continue
            val item = obj.optJSONObject(key) ?: continue
            result[key] = LocationSession(
                deviceId = item.optString("deviceId", key),
                memberName = item.optString("memberName", ""),
                checkInMillis = item.optLong("checkInMillis", 0L).coerceAtLeast(0L),
                checkOutMillis = item.optLong("checkOutMillis", 0L).coerceAtLeast(0L),
                totalMinutes = item.optLong("totalMinutes", 0L).coerceAtLeast(0L),
                isOnSite = item.optBoolean("isOnSite", false),
                segmentStartMillis = item.optLong("segmentStartMillis", 0L).coerceAtLeast(0L),
                lastUpdatedMillis = item.optLong("lastUpdatedMillis", 0L).coerceAtLeast(0L)
            )
        }
        return result
    }
}
