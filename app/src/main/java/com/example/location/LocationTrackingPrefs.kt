package com.example.location

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.data.Booking
import com.example.data.LocationSession
import com.example.data.StudioLocalSnapshotCache
import com.example.update.StudioDeviceIdentity
import com.example.widget.WidgetBackgroundRefreshScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

data class ArmedGeofenceMeta(
    val bookingId: String,
    val workspaceOwnerId: String,
    val clientName: String,
    val location: String,
    val lat: Double,
    val lng: Double,
    val radiusMeters: Int
)

data class PendingLocationSessionUpdate(
    val workspaceOwnerId: String,
    val bookingId: String,
    val memberKey: String,
    val session: LocationSession
)

enum class GeofenceArmStatus {
    IDLE,
    ARMED,
    NO_TODAY_VENUES,
    DISABLED,
    MISSING_FINE_PERMISSION,
    MISSING_BACKGROUND_PERMISSION,
    GPS_OFF,
    ERROR
}

data class GeofenceRuntimeSnapshot(
    val status: GeofenceArmStatus = GeofenceArmStatus.IDLE,
    val armedBookingIds: Set<String> = emptySet(),
    val armedAtMillis: Long = 0L,
    val errorCode: Int = 0,
    val errorDetail: String = ""
)

data class LocalVenuePin(
    val bookingId: String,
    val locationText: String = "",
    val lat: Double,
    val lng: Double,
    val radiusMeters: Int = 250,
    val isManualPin: Boolean = false,
    val savedAtMillis: Long = 0L
)

data class LocalLocationOverlay(
    val pins: Map<String, LocalVenuePin> = emptyMap(),
    val sessions: Map<String, Map<String, LocationSession>> = emptyMap()
)

object LocationTrackingPrefs {
    private const val PREFS_NAME = "farouk_location_tracking_prefs"
    private const val KEY_AUTO_TRACKING_ENABLED = "auto_tracking_enabled"
    private const val KEY_MEMBER_NAME = "member_display_name"
    private const val KEY_ACTIVE_WORKSPACE_OWNER_ID = "active_workspace_owner_id"
    private const val KEY_ARMED_FINGERPRINT = "armed_geofences_fingerprint"
    private const val KEY_ARMED_META_JSON = "armed_geofences_meta_json"
    private const val KEY_ARMED_AT_MILLIS = "armed_geofences_at_millis"
    private const val KEY_ARM_STATUS = "geofence_arm_status"
    private const val KEY_ARM_ERROR_CODE = "geofence_arm_error_code"
    private const val KEY_ARM_ERROR_DETAIL = "geofence_arm_error_detail"
    private const val KEY_CLOUD_RULES_PENDING = "cloud_rules_sync_pending"
    private const val KEY_LOCAL_PINS_PREFIX = "local_venue_pins_"
    private const val KEY_LOCAL_SESSIONS_PREFIX = "local_location_sessions_"
    private const val KEY_PENDING_SESSIONS_JSON = "pending_location_sessions_json"
    private const val KEY_FAILED_GEOCODE_PREFIX = "failed_geocode_"
    private const val FAILED_GEOCODE_TTL_MILLIS = 30L * 60L * 1000L

    private val lock = Any()

    private fun prefs(context: Context) =
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAutoTrackingEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_TRACKING_ENABLED, true)

    fun setAutoTrackingEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_TRACKING_ENABLED, enabled).apply()
    }

    fun getCustomMemberName(context: Context): String =
        prefs(context).getString(KEY_MEMBER_NAME, null)?.trim().orEmpty()

    fun getMemberDisplayName(
        context: Context,
        fallbackName: String = ""
    ): String {
        val custom = getCustomMemberName(context)
        if (custom.isNotEmpty()) return custom.take(80)
        val firebaseUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val googleName = firebaseUser?.displayName?.trim().orEmpty()
        if (googleName.isNotEmpty()) return googleName.take(80)
        val cleanFallback = fallbackName.trim()
        if (cleanFallback.isNotEmpty()) return cleanFallback.take(80)
        val emailPrefix = firebaseUser?.email?.substringBefore("@")?.trim().orEmpty()
        if (emailPrefix.isNotEmpty()) return emailPrefix.take(80)
        return StudioDeviceIdentity.getDeviceDisplayName(context).take(80)
    }

    fun setMemberDisplayName(context: Context, name: String) {
        val clean = name.trim().take(80)
        prefs(context).edit().putString(KEY_MEMBER_NAME, clean).apply()
    }

    /**
     * Stable Firestore-safe map key per device so two phones (whether on different Gmails
     * or the same Gmail) never overwrite each other's timer under `locationSessions.<key>`.
     */
    fun getMemberKey(context: Context): String =
        LocationSessionEngine.sanitizeMemberKey(StudioDeviceIdentity.getOrCreateDeviceId(context))

    fun hasForegroundLocationPermission(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        val fine = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasFineLocationPermission(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        return ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasBackgroundLocationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return hasForegroundLocationPermission(context)
        val appCtx = context.applicationContext ?: context
        return ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasFullGeofencePermission(context: Context): Boolean =
        hasFineLocationPermission(context) && hasBackgroundLocationPermission(context)

    fun isDeviceLocationEnabled(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        return runCatching {
            val lm = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                ?: return@runCatching true
            LocationManagerCompat.isLocationEnabled(lm)
        }.getOrDefault(true)
    }

    fun openDeviceLocationSettings(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { appCtx.startActivity(intent); true }.getOrDefault(false)
    }

    fun openAppLocationPermissionSettings(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${appCtx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { appCtx.startActivity(intent); true }.getOrDefault(false)
    }

    fun saveActiveWorkspaceOwnerId(context: Context, workspaceOwnerId: String?) {
        val clean = workspaceOwnerId?.trim().orEmpty()
        if (clean.isNotEmpty()) {
            prefs(context).edit().putString(KEY_ACTIVE_WORKSPACE_OWNER_ID, clean).apply()
        }
    }

    /**
     * CRITICAL: Resolves the active studio workspace owner UID (linked shared workspace
     * via Direct Gmail Access or Team Link Code first, then persisted location workspace owner,
     * then widget workspace owner, falling back to signed-in UID).
     */
    fun resolveActiveWorkspaceOwnerId(context: Context): String {
        val appCtx = context.applicationContext ?: context
        val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
            ?.trim()
            .orEmpty()
        if (signedInUid.isNotEmpty()) {
            val sharedOwner = StudioLocalSnapshotCache.loadSharedWorkspace(appCtx, signedInUid)
                ?.ownerUid
                ?.trim()
                .orEmpty()
            if (sharedOwner.isNotEmpty()) return sharedOwner
        }
        val persistedLocationOwner = prefs(appCtx)
            .getString(KEY_ACTIVE_WORKSPACE_OWNER_ID, "")
            .orEmpty()
            .trim()
        if (persistedLocationOwner.isNotEmpty()) return persistedLocationOwner
        val savedOwner = WidgetBackgroundRefreshScheduler.loadSavedWorkspaceOwnerId(appCtx).trim()
        if (savedOwner.isNotEmpty()) return savedOwner
        return signedInUid
    }

    fun getArmedFingerprint(context: Context): String =
        prefs(context).getString(KEY_ARMED_FINGERPRINT, "").orEmpty()

    fun getArmedAtMillis(context: Context): Long =
        prefs(context).getLong(KEY_ARMED_AT_MILLIS, 0L)

    fun saveRuntimeStatus(
        context: Context,
        status: GeofenceArmStatus,
        errorCode: Int = 0,
        errorDetail: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            val editor = prefs(context).edit()
                .putString(KEY_ARM_STATUS, status.name)
                .putInt(KEY_ARM_ERROR_CODE, errorCode)
                .putString(KEY_ARM_ERROR_DETAIL, errorDetail.take(240))
            if (status != GeofenceArmStatus.ARMED) {
                editor.remove(KEY_ARMED_FINGERPRINT)
                editor.remove(KEY_ARMED_META_JSON)
                editor.remove(KEY_ARMED_AT_MILLIS)
            } else {
                editor.putLong(KEY_ARMED_AT_MILLIS, nowMillis)
            }
            editor.apply()
        }
    }

    fun loadRuntimeSnapshot(context: Context): GeofenceRuntimeSnapshot = synchronized(lock) {
        val p = prefs(context)
        val rawStatus = p.getString(KEY_ARM_STATUS, GeofenceArmStatus.IDLE.name).orEmpty()
        val status = GeofenceArmStatus.entries.firstOrNull { it.name == rawStatus } ?: GeofenceArmStatus.IDLE
        val armedIds = if (status == GeofenceArmStatus.ARMED) {
            loadAllArmedGeofences(context).mapTo(LinkedHashSet()) { it.bookingId }
        } else {
            emptySet()
        }
        GeofenceRuntimeSnapshot(
            status = status,
            armedBookingIds = armedIds,
            armedAtMillis = p.getLong(KEY_ARMED_AT_MILLIS, 0L),
            errorCode = p.getInt(KEY_ARM_ERROR_CODE, 0),
            errorDetail = p.getString(KEY_ARM_ERROR_DETAIL, "").orEmpty()
        )
    }

    fun saveArmedGeofences(
        context: Context,
        fingerprint: String,
        metaList: List<ArmedGeofenceMeta>,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        synchronized(lock) {
            val arr = JSONArray().apply {
                metaList.forEach { m ->
                    put(
                        JSONObject().apply {
                            put("bookingId", m.bookingId)
                            put("workspaceOwnerId", m.workspaceOwnerId)
                            put("clientName", m.clientName)
                            put("location", m.location)
                            put("lat", m.lat)
                            put("lng", m.lng)
                            put("radiusMeters", m.radiusMeters)
                        }
                    )
                }
            }
            prefs(context).edit()
                .putString(KEY_ARMED_FINGERPRINT, fingerprint)
                .putString(KEY_ARMED_META_JSON, arr.toString())
                .putLong(KEY_ARMED_AT_MILLIS, nowMillis)
                .putString(KEY_ARM_STATUS, GeofenceArmStatus.ARMED.name)
                .putInt(KEY_ARM_ERROR_CODE, 0)
                .remove(KEY_ARM_ERROR_DETAIL)
                .apply()
        }
    }

    fun loadArmedGeofenceMeta(context: Context, bookingId: String): ArmedGeofenceMeta? {
        if (bookingId.isBlank()) return null
        return loadAllArmedGeofences(context).firstOrNull { it.bookingId == bookingId }
    }

    fun loadAllArmedGeofences(context: Context): List<ArmedGeofenceMeta> = synchronized(lock) {
        val raw = prefs(context).getString(KEY_ARMED_META_JSON, null)?.trim().orEmpty()
        if (raw.isEmpty()) return@synchronized emptyList()
        runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("bookingId", "").trim()
                    if (id.isEmpty()) continue
                    add(
                        ArmedGeofenceMeta(
                            bookingId = id,
                            workspaceOwnerId = o.optString("workspaceOwnerId", "").trim(),
                            clientName = o.optString("clientName", "").trim(),
                            location = o.optString("location", "").trim(),
                            lat = o.optDouble("lat", 0.0),
                            lng = o.optDouble("lng", 0.0),
                            radiusMeters = o.optInt("radiusMeters", 250)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun clearArmedGeofences(context: Context) {
        synchronized(lock) {
            prefs(context).edit()
                .remove(KEY_ARMED_FINGERPRINT)
                .remove(KEY_ARMED_META_JSON)
                .remove(KEY_ARMED_AT_MILLIS)
                .apply()
        }
    }

    fun wasGeocodeRecentlyFailed(
        context: Context,
        locationText: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val key = "$KEY_FAILED_GEOCODE_PREFIX${locationText.trim().lowercase().hashCode()}"
        val failedAt = prefs(context).getLong(key, 0L)
        return failedAt > 0L && (nowMillis - failedAt) in 0L..FAILED_GEOCODE_TTL_MILLIS
    }

    fun markGeocodeFailed(
        context: Context,
        locationText: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val key = "$KEY_FAILED_GEOCODE_PREFIX${locationText.trim().lowercase().hashCode()}"
        prefs(context).edit().putLong(key, nowMillis).apply()
    }

    fun clearGeocodeFailure(context: Context, locationText: String) {
        val key = "$KEY_FAILED_GEOCODE_PREFIX${locationText.trim().lowercase().hashCode()}"
        prefs(context).edit().remove(key).apply()
    }

    fun enqueuePendingLocationUpdate(context: Context, update: PendingLocationSessionUpdate) {
        if (update.workspaceOwnerId.isBlank() || update.bookingId.isBlank() || update.memberKey.isBlank()) return
        synchronized(lock) {
            val current = loadPendingLocationUpdatesLocked(context)
                .filterNot {
                    it.workspaceOwnerId == update.workspaceOwnerId &&
                        it.bookingId == update.bookingId &&
                        it.memberKey == update.memberKey
                }
            val updated = (current + update).takeLast(100)
            savePendingLocationUpdatesLocked(context, updated)
        }
    }

    fun loadPendingLocationUpdates(context: Context): List<PendingLocationSessionUpdate> =
        synchronized(lock) { loadPendingLocationUpdatesLocked(context) }

    fun findPendingSession(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String
    ): LocationSession? = synchronized(lock) {
        loadPendingLocationUpdatesLocked(context).firstOrNull {
            it.workspaceOwnerId == workspaceOwnerId &&
                it.bookingId == bookingId &&
                it.memberKey == memberKey
        }?.session
    }

    fun removePendingLocationUpdate(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String
    ) {
        synchronized(lock) {
            val updated = loadPendingLocationUpdatesLocked(context).filterNot {
                it.workspaceOwnerId == workspaceOwnerId &&
                    it.bookingId == bookingId &&
                    it.memberKey == memberKey
            }
            savePendingLocationUpdatesLocked(context, updated)
        }
    }

    fun isCloudRulesSyncNeeded(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CLOUD_RULES_PENDING, false)

    fun setCloudRulesSyncNeeded(context: Context, needed: Boolean) {
        prefs(context).edit().putBoolean(KEY_CLOUD_RULES_PENDING, needed).apply()
    }

    private fun workspaceKeySuffix(workspaceOwnerId: String): String =
        workspaceOwnerId.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }

    fun saveLocalVenuePin(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        locationText: String,
        lat: Double,
        lng: Double,
        radiusMeters: Int,
        isManualPin: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank()) return
        if (!EgyptVenueResolver.isValidCoordinates(lat, lng)) return
        synchronized(lock) {
            val map = loadLocalPinsLocked(context, workspaceOwnerId).toMutableMap()
            map[bookingId] = LocalVenuePin(
                bookingId = bookingId,
                locationText = locationText.trim().take(200),
                lat = lat,
                lng = lng,
                radiusMeters = radiusMeters.coerceIn(50, 5000),
                isManualPin = isManualPin,
                savedAtMillis = nowMillis
            )
            val trimmed = if (map.size > 250) {
                map.values.sortedByDescending { it.savedAtMillis }.take(250).associateBy { it.bookingId }
            } else {
                map
            }
            saveLocalPinsLocked(context, workspaceOwnerId, trimmed)
        }
    }

    fun clearLocalVenuePin(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String
    ) {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank()) return
        synchronized(lock) {
            val map = loadLocalPinsLocked(context, workspaceOwnerId).toMutableMap()
            if (map.remove(bookingId) != null) {
                saveLocalPinsLocked(context, workspaceOwnerId, map)
            }
        }
    }

    fun saveLocalLocationSession(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String,
        session: LocationSession
    ) {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank() || memberKey.isBlank()) return
        val safeKey = LocationSessionEngine.sanitizeMemberKey(memberKey)
        synchronized(lock) {
            val all = loadLocalSessionsLocked(context, workspaceOwnerId).toMutableMap()
            val bookingSessions = (all[bookingId] ?: emptyMap()).toMutableMap()
            bookingSessions[safeKey] = session
            all[bookingId] = bookingSessions
            val trimmed = if (all.size > 250) {
                all.entries
                    .sortedByDescending { entry -> entry.value.values.maxOfOrNull { it.lastUpdatedMillis } ?: 0L }
                    .take(250)
                    .associate { it.key to it.value }
            } else {
                all
            }
            saveLocalSessionsLocked(context, workspaceOwnerId, trimmed)
        }
    }

    fun findLocalSession(
        context: Context,
        workspaceOwnerId: String,
        bookingId: String,
        memberKey: String
    ): LocationSession? {
        if (workspaceOwnerId.isBlank() || bookingId.isBlank() || memberKey.isBlank()) return null
        val safeKey = LocationSessionEngine.sanitizeMemberKey(memberKey)
        return synchronized(lock) {
            loadLocalSessionsLocked(context, workspaceOwnerId)[bookingId]?.get(safeKey)
        }
    }

    fun loadLocalOverlay(context: Context, workspaceOwnerId: String): LocalLocationOverlay {
        if (workspaceOwnerId.isBlank()) return LocalLocationOverlay()
        return synchronized(lock) {
            LocalLocationOverlay(
                pins = loadLocalPinsLocked(context, workspaceOwnerId),
                sessions = loadLocalSessionsLocked(context, workspaceOwnerId)
            )
        }
    }

    /**
     * Merges durable local venue pins & local check-in/out sessions over Firestore bookings so
     * time tracking and venue coordinates work seamlessly even offline or before updated
     * firestore.rules are deployed to Firebase, while preferring newer remote cloud updates.
     */
    fun applyLocalOverlay(
        bookings: List<Booking>,
        overlay: LocalLocationOverlay
    ): List<Booking> {
        if (overlay.pins.isEmpty() && overlay.sessions.isEmpty()) return bookings
        return bookings.map { booking ->
            val pin = overlay.pins[booking.id]
            val localSessions = overlay.sessions[booking.id]
            if (pin == null && localSessions.isNullOrEmpty()) {
                return@map booking
            }

            var nextLat = booking.venueLat
            var nextLng = booking.venueLng
            var nextRadius = booking.venueRadiusMeters
            if (!booking.hasResolvedVenueCoordinates() && pin != null) {
                val matchesLocation = pin.isManualPin ||
                    pin.locationText.isBlank() ||
                    booking.location.trim().equals(pin.locationText.trim(), ignoreCase = true)
                if (matchesLocation) {
                    nextLat = pin.lat
                    nextLng = pin.lng
                    nextRadius = pin.radiusMeters
                }
            }

            val nextSessions = if (!localSessions.isNullOrEmpty()) {
                val merged = LinkedHashMap<String, LocationSession>(booking.locationSessions)
                for ((k, localSession) in localSessions) {
                    val remote = merged[k]
                    if (remote == null || localSession.lastUpdatedMillis >= remote.lastUpdatedMillis) {
                        merged[k] = localSession
                    }
                }
                merged
            } else {
                booking.locationSessions
            }

            if (nextLat != booking.venueLat ||
                nextLng != booking.venueLng ||
                nextRadius != booking.venueRadiusMeters ||
                nextSessions != booking.locationSessions
            ) {
                booking.copy(
                    venueLat = nextLat,
                    venueLng = nextLng,
                    venueRadiusMeters = nextRadius,
                    locationSessions = nextSessions
                )
            } else {
                booking
            }
        }
    }

    private fun loadLocalPinsLocked(context: Context, workspaceOwnerId: String): Map<String, LocalVenuePin> {
        val key = "$KEY_LOCAL_PINS_PREFIX${workspaceKeySuffix(workspaceOwnerId)}"
        val raw = prefs(context).getString(key, null)?.trim().orEmpty()
        if (raw.isEmpty()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = LinkedHashMap<String, LocalVenuePin>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val bookingId = keys.next()?.trim().orEmpty()
                if (bookingId.isEmpty()) continue
                val o = root.optJSONObject(bookingId) ?: continue
                val lat = o.optDouble("lat", Double.NaN)
                val lng = o.optDouble("lng", Double.NaN)
                if (!EgyptVenueResolver.isValidCoordinates(lat, lng)) continue
                result[bookingId] = LocalVenuePin(
                    bookingId = bookingId,
                    locationText = o.optString("locationText", ""),
                    lat = lat,
                    lng = lng,
                    radiusMeters = o.optInt("radiusMeters", 250).coerceIn(50, 5000),
                    isManualPin = o.optBoolean("isManualPin", false),
                    savedAtMillis = o.optLong("savedAtMillis", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun saveLocalPinsLocked(
        context: Context,
        workspaceOwnerId: String,
        pins: Map<String, LocalVenuePin>
    ) {
        val key = "$KEY_LOCAL_PINS_PREFIX${workspaceKeySuffix(workspaceOwnerId)}"
        if (pins.isEmpty()) {
            prefs(context).edit().remove(key).apply()
            return
        }
        val root = JSONObject()
        pins.forEach { (bookingId, pin) ->
            root.put(
                bookingId,
                JSONObject().apply {
                    put("locationText", pin.locationText)
                    put("lat", pin.lat)
                    put("lng", pin.lng)
                    put("radiusMeters", pin.radiusMeters)
                    put("isManualPin", pin.isManualPin)
                    put("savedAtMillis", pin.savedAtMillis)
                }
            )
        }
        prefs(context).edit().putString(key, root.toString()).apply()
    }

    private fun loadLocalSessionsLocked(
        context: Context,
        workspaceOwnerId: String
    ): Map<String, Map<String, LocationSession>> {
        val key = "$KEY_LOCAL_SESSIONS_PREFIX${workspaceKeySuffix(workspaceOwnerId)}"
        val raw = prefs(context).getString(key, null)?.trim().orEmpty()
        if (raw.isEmpty()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = LinkedHashMap<String, Map<String, LocationSession>>()
            val bookingKeys = root.keys()
            while (bookingKeys.hasNext()) {
                val bookingId = bookingKeys.next()?.trim().orEmpty()
                if (bookingId.isEmpty()) continue
                val membersObj = root.optJSONObject(bookingId) ?: continue
                val membersMap = LinkedHashMap<String, LocationSession>()
                val memberKeys = membersObj.keys()
                while (memberKeys.hasNext()) {
                    val mk = memberKeys.next()?.trim().orEmpty()
                    if (mk.isEmpty()) continue
                    val s = membersObj.optJSONObject(mk) ?: continue
                    membersMap[mk] = LocationSession(
                        deviceId = s.optString("deviceId", mk),
                        memberName = s.optString("memberName", ""),
                        checkInMillis = s.optLong("checkInMillis", 0L).coerceAtLeast(0L),
                        checkOutMillis = s.optLong("checkOutMillis", 0L).coerceAtLeast(0L),
                        totalMinutes = s.optLong("totalMinutes", 0L).coerceAtLeast(0L),
                        isOnSite = s.optBoolean("isOnSite", false),
                        segmentStartMillis = s.optLong("segmentStartMillis", 0L).coerceAtLeast(0L),
                        lastUpdatedMillis = s.optLong("lastUpdatedMillis", 0L).coerceAtLeast(0L)
                    )
                }
                if (membersMap.isNotEmpty()) {
                    result[bookingId] = membersMap
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun saveLocalSessionsLocked(
        context: Context,
        workspaceOwnerId: String,
        sessions: Map<String, Map<String, LocationSession>>
    ) {
        val key = "$KEY_LOCAL_SESSIONS_PREFIX${workspaceKeySuffix(workspaceOwnerId)}"
        if (sessions.isEmpty()) {
            prefs(context).edit().remove(key).apply()
            return
        }
        val root = JSONObject()
        sessions.forEach { (bookingId, membersMap) ->
            val membersObj = JSONObject()
            membersMap.forEach { (mk, session) ->
                membersObj.put(
                    mk,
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
            root.put(bookingId, membersObj)
        }
        prefs(context).edit().putString(key, root.toString()).apply()
    }

    fun clearOnSignOut(context: Context) {
        synchronized(lock) {
            val p = prefs(context)
            val editor = p.edit()
                .remove(KEY_ACTIVE_WORKSPACE_OWNER_ID)
                .remove(KEY_ARMED_FINGERPRINT)
                .remove(KEY_ARMED_META_JSON)
                .remove(KEY_ARMED_AT_MILLIS)
                .remove(KEY_ARM_STATUS)
                .remove(KEY_ARM_ERROR_CODE)
                .remove(KEY_ARM_ERROR_DETAIL)
                .remove(KEY_CLOUD_RULES_PENDING)
                .remove(KEY_PENDING_SESSIONS_JSON)
            p.all.keys.forEach { k ->
                if (k.startsWith(KEY_LOCAL_PINS_PREFIX) || k.startsWith(KEY_LOCAL_SESSIONS_PREFIX)) {
                    editor.remove(k)
                }
            }
            editor.apply()
        }
    }

    private fun loadPendingLocationUpdatesLocked(context: Context): List<PendingLocationSessionUpdate> {
        val raw = prefs(context).getString(KEY_PENDING_SESSIONS_JSON, null)?.trim().orEmpty()
        if (raw.isEmpty()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ownerId = o.optString("workspaceOwnerId", "").trim()
                    val bookingId = o.optString("bookingId", "").trim()
                    val memberKey = o.optString("memberKey", "").trim()
                    val s = o.optJSONObject("session") ?: continue
                    if (ownerId.isEmpty() || bookingId.isEmpty() || memberKey.isEmpty()) continue
                    add(
                        PendingLocationSessionUpdate(
                            workspaceOwnerId = ownerId,
                            bookingId = bookingId,
                            memberKey = memberKey,
                            session = LocationSession(
                                deviceId = s.optString("deviceId", memberKey),
                                memberName = s.optString("memberName", ""),
                                checkInMillis = s.optLong("checkInMillis", 0L),
                                checkOutMillis = s.optLong("checkOutMillis", 0L),
                                totalMinutes = s.optLong("totalMinutes", 0L),
                                isOnSite = s.optBoolean("isOnSite", false),
                                segmentStartMillis = s.optLong("segmentStartMillis", 0L),
                                lastUpdatedMillis = s.optLong("lastUpdatedMillis", 0L)
                            )
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun savePendingLocationUpdatesLocked(
        context: Context,
        list: List<PendingLocationSessionUpdate>
    ) {
        if (list.isEmpty()) {
            prefs(context).edit().remove(KEY_PENDING_SESSIONS_JSON).apply()
            return
        }
        val arr = JSONArray().apply {
            list.forEach { item ->
                put(
                    JSONObject().apply {
                        put("workspaceOwnerId", item.workspaceOwnerId)
                        put("bookingId", item.bookingId)
                        put("memberKey", item.memberKey)
                        put(
                            "session",
                            JSONObject().apply {
                                put("deviceId", item.session.deviceId)
                                put("memberName", item.session.memberName)
                                put("checkInMillis", item.session.checkInMillis)
                                put("checkOutMillis", item.session.checkOutMillis)
                                put("totalMinutes", item.session.totalMinutes)
                                put("isOnSite", item.session.isOnSite)
                                put("segmentStartMillis", item.session.segmentStartMillis)
                                put("lastUpdatedMillis", item.session.lastUpdatedMillis)
                            }
                        )
                    }
                )
            }
        }
        prefs(context).edit().putString(KEY_PENDING_SESSIONS_JSON, arr.toString()).apply()
    }
}
