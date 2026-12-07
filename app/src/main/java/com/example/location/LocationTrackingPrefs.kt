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
        val cleanFallback = fallbackName.trim()
        if (cleanFallback.isNotEmpty()) return cleanFallback.take(80)
        val firebaseUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val googleName = firebaseUser?.displayName?.trim().orEmpty()
        if (googleName.isNotEmpty()) return googleName.take(80)
        val emailPrefix = firebaseUser?.email?.substringBefore("@")?.trim().orEmpty()
        if (emailPrefix.isNotEmpty()) return emailPrefix.take(80)
        return StudioDeviceIdentity.getDeviceDisplayName().take(80)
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

    fun clearOnSignOut(context: Context) {
        synchronized(lock) {
            prefs(context).edit()
                .remove(KEY_ACTIVE_WORKSPACE_OWNER_ID)
                .remove(KEY_ARMED_FINGERPRINT)
                .remove(KEY_ARMED_META_JSON)
                .remove(KEY_ARMED_AT_MILLIS)
                .remove(KEY_ARM_STATUS)
                .remove(KEY_ARM_ERROR_CODE)
                .remove(KEY_ARM_ERROR_DETAIL)
                .remove(KEY_PENDING_SESSIONS_JSON)
                .apply()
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
