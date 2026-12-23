package com.example.update

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.ConnectedDevice
import com.example.data.WorkspaceSyncState
import com.example.notifications.SessionReminderScheduler
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

@Immutable
data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releaseNotes: String = "",
    val publishedAtMillis: Long = 0L,
    val source: String = "github",
    val sha256: String = "",
    val signingCertSha256: String = "",
    val sizeBytes: Long = 0L
)

enum class ApkInstallResult {
    LAUNCHED,
    ALREADY_RUNNING,
    NEEDS_INSTALL_PERMISSION,
    SIGNATURE_CONFLICT,
    VERSION_DOWNGRADE,
    FAILED
}

@Immutable
data class PendingUpdateAlert(
    val update: AppUpdateInfo,
    val senderDeviceName: String = "",
    val syncNonce: Long = 0L
)

@Immutable
data class AppUpdateUiState(
    val isChecking: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = 0,
    val downloadedApkPath: String? = null,
    val downloadedVersionCode: Int? = null,
    val statusMessage: String? = null,
    val lastCheckedAtMillis: Long = 0L
) {
    fun isDownloadedApkCurrent(): Boolean =
        !downloadedApkPath.isNullOrBlank() &&
            availableUpdate != null &&
            downloadedVersionCode == availableUpdate.versionCode
}

object StudioDeviceIdentity {
    private const val PREFS_NAME = "farouk_studio_device_identity"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
    private const val KEY_PENDING_APK_PATH = "pending_apk_path"
    private const val KEY_PENDING_APK_VERSION_CODE = "pending_apk_version_code"
    private const val KEY_LAST_NOTIFIED_VERSION_CODE = "last_notified_update_version_code"
    private const val KEY_LAST_NOTIFIED_NONCE = "last_notified_update_nonce"
    private const val KEY_INTERNAL_INTENT_TOKEN = "internal_intent_token"
    private const val KEY_AUTO_DOWNLOAD_UPDATES = "auto_download_updates"
    private const val KEY_LAST_PROMPTED_UPDATE_CODE = "last_prompted_update_version_code"
    private const val KEY_LAST_NOTIFIED_AT_MS = "last_notified_update_at_ms"
    private const val KEY_LAST_PROMPTED_AT_MS = "last_prompted_update_at_ms"
    const val AUTO_NUDGE_INTERVAL_MILLIS = 24L * 60L * 60L * 1000L
    private val INTERNAL_TOKEN_REGEX = Regex("^[a-f0-9]{48}$")

    fun getOrCreateDeviceId(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim().orEmpty()
        if (existing.isNotEmpty() && existing.matches(Regex("^[a-zA-Z0-9_\\-]{6,64}$"))) {
            return existing
        }
        val generated = "dev_" + UUID.randomUUID().toString().replace("-", "").take(16)
        prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
        return generated
    }

    fun getDeviceDisplayName(context: Context? = null): String {
        val manufacturer = (Build.MANUFACTURER ?: "").trim()
        val model = (Build.MODEL ?: "").trim()
        val hardware = when {
            manufacturer.isEmpty() && model.isEmpty() -> "Android Phone"
            model.isEmpty() -> manufacturer
            manufacturer.isEmpty() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "${manufacturer.replaceFirstChar { it.titlecase(Locale.US) }} $model"
        }.trim()
        val friendly = if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            runCatching {
                val appCtx = context.applicationContext ?: context
                Settings.Global.getString(appCtx.contentResolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()?.trim().orEmpty()
        } else {
            ""
        }
        val combined = when {
            friendly.isEmpty() -> hardware
            friendly.equals(hardware, ignoreCase = true) || friendly.equals(model, ignoreCase = true) -> hardware
            hardware == "Android Phone" -> friendly
            model.isNotEmpty() && friendly.contains(model, ignoreCase = true) -> friendly
            else -> "$friendly ($hardware)"
        }
        return combined.take(100)
    }

    fun getLastUpdateCheckMillis(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)
    }

    fun setLastUpdateCheckMillis(context: Context, millis: Long) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_UPDATE_CHECK_MS, millis)
            .apply()
    }

    fun savePendingDownloadedApk(context: Context, apkPath: String, versionCode: Int) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_APK_PATH, apkPath)
            .putInt(KEY_PENDING_APK_VERSION_CODE, versionCode)
            .apply()
    }

    fun loadPendingDownloadedApk(context: Context): Pair<String, Int>? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val path = prefs.getString(KEY_PENDING_APK_PATH, null)?.trim().orEmpty()
        val code = prefs.getInt(KEY_PENDING_APK_VERSION_CODE, 0)
        if (path.isEmpty() || code <= 0) return null
        val file = File(path)
        return if (file.exists() && file.length() >= 50_000L) (path to code) else null
    }

    fun clearPendingDownloadedApk(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_APK_PATH)
            .remove(KEY_PENDING_APK_VERSION_CODE)
            .apply()
    }

    fun getLastNotifiedUpdateVersionCode(context: Context): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_LAST_NOTIFIED_VERSION_CODE, 0)
    }

    fun getLastNotifiedUpdateNonce(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_NOTIFIED_NONCE, 0L)
    }

    fun recordNotifiedUpdate(context: Context, versionCode: Int, syncNonce: Long = 0L) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prevCode = prefs.getInt(KEY_LAST_NOTIFIED_VERSION_CODE, 0)
        val prevNonce = prefs.getLong(KEY_LAST_NOTIFIED_NONCE, 0L)
        prefs.edit()
            .putInt(KEY_LAST_NOTIFIED_VERSION_CODE, maxOf(prevCode, versionCode))
            .putLong(KEY_LAST_NOTIFIED_AT_MS, System.currentTimeMillis())
            .putLong(KEY_LAST_NOTIFIED_NONCE, maxOf(prevNonce, syncNonce.coerceAtLeast(0L)))
            .apply()
    }

    fun clearNotifiedUpdateState(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_NOTIFIED_VERSION_CODE)
            .remove(KEY_LAST_NOTIFIED_NONCE)
            .remove(KEY_LAST_PROMPTED_UPDATE_CODE)
            .remove(KEY_LAST_NOTIFIED_AT_MS)
            .remove(KEY_LAST_PROMPTED_AT_MS)
            .apply()
    }

    fun isAutoDownloadUpdatesEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_DOWNLOAD_UPDATES, true)
    }

    fun setAutoDownloadUpdatesEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_DOWNLOAD_UPDATES, enabled)
            .apply()
    }

    fun getLastPromptedUpdateVersionCode(context: Context): Int {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_LAST_PROMPTED_UPDATE_CODE, 0)
    }

    /** Whether the app may bring up a newer version by itself: once per version, and once a day at most. */
    fun mayPromptForUpdate(context: Context, versionCode: Int, nowMillis: Long = System.currentTimeMillis()): Boolean =
        getLastPromptedUpdateVersionCode(context) < versionCode &&
            isDayPassed(context, KEY_LAST_PROMPTED_AT_MS, nowMillis)

    fun mayNotifyOfUpdate(context: Context, nowMillis: Long = System.currentTimeMillis()): Boolean =
        isDayPassed(context, KEY_LAST_NOTIFIED_AT_MS, nowMillis)

    private fun isDayPassed(context: Context, key: String, nowMillis: Long): Boolean {
        val last = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getLong(key, 0L)
        return nowMillis - last !in 0L until AUTO_NUDGE_INTERVAL_MILLIS
    }

    fun recordPromptedUpdateVersionCode(context: Context, versionCode: Int) {
        if (versionCode <= 0) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prev = prefs.getInt(KEY_LAST_PROMPTED_UPDATE_CODE, 0)
        prefs.edit()
            .putInt(KEY_LAST_PROMPTED_UPDATE_CODE, maxOf(prev, versionCode))
            .putLong(KEY_LAST_PROMPTED_AT_MS, System.currentTimeMillis())
            .apply()
    }

    @Synchronized
    fun getOrCreateInternalIntentToken(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_INTERNAL_INTENT_TOKEN, null)?.trim().orEmpty()
        if (INTERNAL_TOKEN_REGEX.matches(existing)) {
            return existing
        }
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val generated = bytes.joinToString("") { "%02x".format(Locale.US, it) }
        prefs.edit().putString(KEY_INTERNAL_INTENT_TOKEN, generated).apply()
        return generated
    }

    fun isValidInternalIntentToken(context: Context, candidate: String?): Boolean {
        val cleanCandidate = candidate?.trim().orEmpty()
        if (cleanCandidate.isEmpty()) return false
        val expected = getOrCreateInternalIntentToken(context)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            cleanCandidate.toByteArray(Charsets.UTF_8)
        )
    }
}

object AppUpdateManager {
    const val GITHUB_OWNER = "mohmeedA65"
    const val GITHUB_REPO = "repository"
    const val DEFAULT_LATEST_APK_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/latest-app/FaroukStudio-latest.apk"
    const val UPDATE_MANIFEST_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/latest-app/update-manifest.json"
    const val GITHUB_RELEASES_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val AUTO_CHECK_INTERVAL_MILLIS = 15L * 60L * 1000L
    const val UPDATE_NOTIFICATION_CHANNEL_ID = "farouk_studio_app_updates_v1"
    const val UPDATE_AVAILABLE_NOTIFICATION_ID = 9952
    const val EXTRA_OPEN_APP_UPDATE = "extra_open_app_update"
    const val EXTRA_UPDATE_VERSION_CODE = "extra_update_version_code"
    const val EXTRA_UPDATE_VERSION_NAME = "extra_update_version_name"
    const val EXTRA_UPDATE_APK_URL = "extra_update_apk_url"
    const val EXTRA_UPDATE_NOTES = "extra_update_notes"
    const val EXTRA_UPDATE_SENDER_NAME = "extra_update_sender_name"
    const val EXTRA_UPDATE_SYNC_NONCE = "extra_update_sync_nonce"
    const val EXTRA_INTERNAL_INTENT_TOKEN = "extra_internal_intent_token"
    private const val MIN_VALID_APK_BYTES = 50_000L
    private const val UPDATE_READY_NOTIFICATION_ID = 9951
    private val downloadMutex = Mutex()
    internal val installGate = UpdateInstallGate()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    fun isValidApkDownloadUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.length < 12 || trimmed.length > 500 || trimmed.contains(" ")) return false
        val parsed = trimmed.toHttpUrlOrNull() ?: return false
        if (!parsed.scheme.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase(Locale.US)
        val path = parsed.encodedPath
        return when {
            host == "github.com" -> path.startsWith("/$GITHUB_OWNER/$GITHUB_REPO/releases/", ignoreCase = true)
            host == "objects.githubusercontent.com" || host == "release-assets.githubusercontent.com" -> true
            else -> false
        }
    }

    fun parseUpdateManifestJson(rawJson: String): AppUpdateInfo? {
        return runCatching {
            val obj = JSONObject(rawJson.trim())
            val versionCode = obj.optInt("versionCode", 0)
            val versionName = obj.optString("versionName", "").trim()
            val apkUrl = obj.optString("apkUrl", "").trim()
            val releaseNotes = obj.optString("releaseNotes", "").trim().take(800)
            val publishedAt = obj.optLong("publishedAtMillis", 0L).coerceAtLeast(0L)
            val sha256 = obj.optString("sha256", "").trim().lowercase(Locale.US)
                .takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }.orEmpty()
            val signingCertSha256 = obj.optString("signingCertSha256", "").trim().lowercase(Locale.US)
                .takeIf { it.matches(Regex("^[0-9a-f]{64}$")) }.orEmpty()
            val sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L)
            if (versionCode <= 0 || !isValidApkDownloadUrl(apkUrl)) return null
            AppUpdateInfo(
                versionCode = versionCode,
                versionName = versionName.ifBlank { "v$versionCode" },
                apkUrl = apkUrl,
                releaseNotes = releaseNotes,
                publishedAtMillis = publishedAt,
                source = "github",
                sha256 = sha256,
                signingCertSha256 = signingCertSha256,
                sizeBytes = sizeBytes
            )
        }.getOrNull()
    }

    fun parseGitHubReleaseJson(rawJson: String): AppUpdateInfo? {
        return runCatching {
            val obj = JSONObject(rawJson.trim())
            val tagName = obj.optString("tag_name", "").trim()
            val releaseName = obj.optString("name", "").trim()
            val body = obj.optString("body", "").trim().take(800)
            val assets = obj.optJSONArray("assets") ?: return null
            var apkUrl = ""
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "").trim()
                if (name.endsWith(".apk", ignoreCase = true) && isValidApkDownloadUrl(url)) {
                    apkUrl = url
                    break
                }
            }
            if (apkUrl.isBlank()) return null

            val explicitCodeMatch = Regex("""(?:versionCode|build|code)\s*[:=#-]\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find("$releaseName\n$body\n$tagName")
            val versionCode = explicitCodeMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: extractVersionCodeFromVersionText(tagName.ifBlank { releaseName })
            if (versionCode <= 0) return null

            val cleanVersionName = tagName.removePrefix("v").removePrefix("V")
                .ifBlank { releaseName.ifBlank { "v$versionCode" } }

            AppUpdateInfo(
                versionCode = versionCode,
                versionName = cleanVersionName,
                apkUrl = apkUrl,
                releaseNotes = body,
                publishedAtMillis = 0L,
                source = "github"
            )
        }.getOrNull()
    }

    fun extractVersionCodeFromVersionText(text: String): Int {
        val parts = Regex("""\d+""").findAll(text).mapNotNull { it.value.toIntOrNull() }.toList()
        return when {
            parts.isEmpty() -> 0
            parts.size == 1 -> parts[0]
            else -> parts.last()
        }
    }

    fun fromWorkspaceSyncState(syncState: WorkspaceSyncState?): AppUpdateInfo? {
        if (syncState == null) return null
        if (syncState.latestAppVersionCode <= 0) return null
        if (!isValidApkDownloadUrl(syncState.latestApkUrl)) return null
        return AppUpdateInfo(
            versionCode = syncState.latestAppVersionCode,
            versionName = syncState.latestAppVersionName.ifBlank { "v${syncState.latestAppVersionCode}" },
            apkUrl = syncState.latestApkUrl.trim(),
            releaseNotes = syncState.updateNotes.trim(),
            publishedAtMillis = syncState.lastSyncAtMillis,
            source = "studio_owner"
        )
    }

    fun selectNewestUpdate(
        currentVersionCode: Int,
        candidates: List<AppUpdateInfo?>
    ): AppUpdateInfo? {
        return candidates
            .filterNotNull()
            .filter { it.versionCode > currentVersionCode && isValidApkDownloadUrl(it.apkUrl) }
            .maxWithOrNull(
                compareBy<AppUpdateInfo> { it.versionCode }
                    .thenBy { if (it.sha256.isNotBlank()) 1 else 0 }
                    .thenBy { if (it.signingCertSha256.isNotBlank()) 1 else 0 }
                    .thenBy { if (it.sizeBytes > 0L) 1 else 0 }
            )
    }

    suspend fun fetchLatestUpdate(
        currentVersionCode: Int,
        workspaceSyncState: WorkspaceSyncState? = null
    ): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val candidates = mutableListOf<AppUpdateInfo?>()
        candidates.add(fromWorkspaceSyncState(workspaceSyncState))

        val manifestBody = executeGetText(UPDATE_MANIFEST_URL)
        val manifestInfo = manifestBody?.let { parseUpdateManifestJson(it) }
        if (manifestInfo != null) {
            candidates.add(manifestInfo)
        } else {
            val releaseBody = executeGetText(GITHUB_RELEASES_API_URL)
            val releaseInfo = releaseBody?.let { parseGitHubReleaseJson(it) }
            if (releaseInfo != null) {
                candidates.add(releaseInfo)
            }
        }
        selectNewestUpdate(currentVersionCode, candidates)
    }

    private fun executeGetText(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("User-Agent", "FaroukStudio-Android")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull()
    }

    private fun hasValidZipHeader(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                fis.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    private fun verifyApkPackageMatches(context: Context, apkFile: File): Boolean {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull() ?: return false
        return pkgInfo.packageName == context.packageName
    }

    fun getApkVersionCode(context: Context, apkFile: File): Long? {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull() ?: return null
        return PackageInfoCompat.getLongVersionCode(pkgInfo)
    }

    fun getInstalledVersionCode(context: Context): Long {
        val pm = context.packageManager
        val installedInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull()
        return installedInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
            ?: BuildConfig.VERSION_CODE.toLong()
    }

    internal fun computeSha256Hex(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(Locale.US, it) }
    }

    internal fun areSigningDigestsCompatible(
        installedDigests: Set<String>,
        candidateDigests: Set<String>
    ): Boolean {
        if (installedDigests.isEmpty() || candidateDigests.isEmpty()) return true
        return installedDigests.any { it in candidateDigests }
    }

    private fun extractSigningDigests(pkgInfo: PackageInfo): Set<String> {
        val rawSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            val current = signingInfo?.apkContentsSigners?.toList().orEmpty()
            val history = signingInfo?.signingCertificateHistory?.toList().orEmpty()
            val combined = current + history
            if (combined.isNotEmpty()) {
                combined
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures.orEmpty().toList()
            }
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures.orEmpty().toList()
        }
        return rawSignatures.mapNotNullTo(HashSet()) { sig ->
            runCatching { computeSha256Hex(sig.toByteArray()) }.getOrNull()?.takeIf { it.isNotEmpty() }
        }
    }

    fun isApkSignatureCompatibleWithInstalledApp(context: Context, apkFile: File): Boolean {
        return runCatching {
            val pm = context.packageManager
            val installedInfo = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    pm.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                    )
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                }
            }
            val candidateInfo = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                    pm.getPackageArchiveInfo(
                        apkFile.absolutePath,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                    )
                }
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                else -> {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
                }
            } ?: return true

            val installedDigests = extractSigningDigests(installedInfo)
            val candidateDigests = extractSigningDigests(candidateInfo)
            areSigningDigestsCompatible(installedDigests, candidateDigests)
        }.getOrDefault(true)
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        expectedSha256: String = "",
        expectedSizeBytes: Long = 0L,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.applicationContext.cacheDir, "updates").apply { mkdirs() }
        val partFile = File(updatesDir, "FaroukStudio-update.apk.part")
        val targetFile = File(updatesDir, "FaroukStudio-update.apk")
        var activeCall: okhttp3.Call? = null
        try {
            require(isValidApkDownloadUrl(apkUrl)) { "Untrusted or invalid APK URL" }
            updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

            val request = Request.Builder()
                .url(apkUrl.trim())
                .header("Cache-Control", "no-cache")
                .header("Pragma", "no-cache")
                .header("User-Agent", "FaroukStudio-Android")
                .get()
                .build()

            val call = httpClient.newCall(request)
            activeCall = call
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty APK response")
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastReportedPct = -1
                val digest = MessageDigest.getInstance("SHA-256")

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloadedBytes += read
                            if (totalBytes > 0L) {
                                val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct && (pct == 100 || pct - lastReportedPct >= 2)) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (partFile.length() < MIN_VALID_APK_BYTES) {
                    throw IllegalStateException("Downloaded file is too small to be a valid APK")
                }
                if (totalBytes > 0L && downloadedBytes != totalBytes) {
                    throw IllegalStateException("Incomplete APK download ($downloadedBytes / $totalBytes bytes)")
                }
                if (expectedSizeBytes > 0L && downloadedBytes != expectedSizeBytes) {
                    throw IllegalStateException("APK size mismatch ($downloadedBytes vs expected $expectedSizeBytes)")
                }
                if (!hasValidZipHeader(partFile)) {
                    throw IllegalStateException("Downloaded file is not a valid APK archive")
                }
                val cleanExpectedSha = expectedSha256.trim().lowercase(Locale.US)
                if (cleanExpectedSha.isNotEmpty()) {
                    val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualSha != cleanExpectedSha) {
                        throw IllegalStateException("APK SHA-256 checksum mismatch")
                    }
                }
                if (!verifyApkPackageMatches(context.applicationContext, partFile)) {
                    throw IllegalStateException("APK package identifier does not match this app")
                }
                val apkCode = getApkVersionCode(context.applicationContext, partFile)
                if (apkCode != null && apkCode < getInstalledVersionCode(context.applicationContext)) {
                    throw IllegalStateException("Downloaded APK version ($apkCode) is older than installed version")
                }
                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(100)
                Result.success(targetFile)
            }
        } catch (e: CancellationException) {
            runCatching { activeCall?.cancel() }
            runCatching { partFile.delete() }
            throw e
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            Result.failure(e)
        }
    }

    fun findReadyDownloadedApk(context: Context, versionCode: Int): File? {
        if (versionCode <= 0) return null
        val appCtx = context.applicationContext ?: context
        val (savedPath, savedCode) = StudioDeviceIdentity.loadPendingDownloadedApk(appCtx) ?: return null
        if (savedCode != versionCode) return null
        val file = File(savedPath)
        if (!file.exists() || file.length() < MIN_VALID_APK_BYTES || !hasValidZipHeader(file)) {
            return null
        }
        if (!verifyApkPackageMatches(appCtx, file)) {
            return null
        }
        val apkCode = getApkVersionCode(appCtx, file)
        if (apkCode != null && apkCode < getInstalledVersionCode(appCtx)) {
            return null
        }
        return file
    }

    suspend fun preDownloadUpdateIfNeeded(
        context: Context,
        update: AppUpdateInfo,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = downloadMutex.withLock {
        val appCtx = context.applicationContext ?: context
        val existing = findReadyDownloadedApk(appCtx, update.versionCode)
        if (existing != null) {
            onProgress(100)
            return@withLock Result.success(existing)
        }
        val res = downloadApk(
            context = appCtx,
            apkUrl = update.apkUrl,
            expectedSha256 = update.sha256,
            expectedSizeBytes = update.sizeBytes,
            onProgress = onProgress
        )
        res.onSuccess { file ->
            StudioDeviceIdentity.savePendingDownloadedApk(appCtx, file.absolutePath, update.versionCode)
        }
        res
    }

    private fun validateApkForInstall(context: Context, apkFile: File): ApkInstallResult? {
        if (!apkFile.exists() || apkFile.length() < MIN_VALID_APK_BYTES || !hasValidZipHeader(apkFile)) {
            return ApkInstallResult.FAILED
        }
        if (!verifyApkPackageMatches(context, apkFile)) {
            return ApkInstallResult.FAILED
        }
        val apkVersion = getApkVersionCode(context, apkFile)
        if (apkVersion != null && apkVersion < getInstalledVersionCode(context)) {
            return ApkInstallResult.VERSION_DOWNGRADE
        }
        if (!isApkSignatureCompatibleWithInstalledApp(context, apkFile)) {
            return ApkInstallResult.SIGNATURE_CONFLICT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val opened = runCatching {
                context.startActivity(settingsIntent)
                true
            }.getOrDefault(false)
            return if (opened) ApkInstallResult.NEEDS_INSTALL_PERMISSION else ApkInstallResult.FAILED
        }
        return null
    }

    suspend fun installApkAsync(context: Context, apkFile: File): ApkInstallResult =
        withContext(Dispatchers.IO) {
            installApk(context, apkFile)
        }

    fun installApk(context: Context, apkFile: File): ApkInstallResult {
        validateApkForInstall(context, apkFile)?.let { return it }
        if (!installGate.tryStart(System.currentTimeMillis())) return ApkInstallResult.ALREADY_RUNNING

        val sessionAttempt = runCatching {
            val appCtx = context.applicationContext ?: context
            val installer = appCtx.packageManager.packageInstaller
            runCatching {
                installer.mySessions.forEach { info ->
                    if (!info.isActive) {
                        runCatching { installer.abandonSession(info.sessionId) }
                    }
                }
            }
            val totalBytes = apkFile.length()
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                setAppPackageName(appCtx.packageName)
                setSize(totalBytes)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setInstallReason(PackageManager.INSTALL_REASON_USER)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setPackageSource(PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
                }
            }
            val sessionId = installer.createSession(params)
            installGate.onSessionCreated(sessionId)
            var session: PackageInstaller.Session? = null
            try {
                session = installer.openSession(sessionId)
                session.openWrite("base.apk", 0L, totalBytes).use { outStream ->
                    FileInputStream(apkFile).use { inStream ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = inStream.read(buffer)
                            if (read <= 0) break
                            outStream.write(buffer, 0, read)
                        }
                    }
                    session.fsync(outStream)
                }
                val callbackIntent = Intent(appCtx, AppUpdateInstallReceiver::class.java).apply {
                    action = AppUpdateInstallReceiver.ACTION_INSTALL_SESSION_STATUS
                    putExtra(AppUpdateInstallReceiver.EXTRA_INSTALL_SESSION_ID, sessionId)
                    putExtra(
                        AppUpdateInstallReceiver.EXTRA_INSTALL_INTERNAL_TOKEN,
                        StudioDeviceIdentity.getOrCreateInternalIntentToken(appCtx)
                    )
                }
                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusReceiver = PendingIntent.getBroadcast(
                    appCtx,
                    sessionId,
                    callbackIntent,
                    pendingFlags
                )
                session.commit(statusReceiver.intentSender)
                ApkInstallResult.LAUNCHED
            } catch (t: Throwable) {
                runCatching { session?.abandon() }
                runCatching { installer.abandonSession(sessionId) }
                throw t
            } finally {
                runCatching { session?.close() }
            }
        }
        if (sessionAttempt.isSuccess) {
            return sessionAttempt.getOrThrow()
        }
        installGate.reset()
        return launchLegacyApkInstaller(context, apkFile)
    }

    fun launchLegacyApkInstaller(context: Context, apkFile: File): ApkInstallResult {
        validateApkForInstall(context, apkFile)?.let { return it }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("APK", apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            // Post a tappable notification fallback on Android 14+ in case Background Activity Launch
            // restrictions suppress startActivity while the user briefly switched apps during download.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                context !is Activity &&
                SessionReminderScheduler.hasNotificationPermission(context)
            ) {
                SessionReminderScheduler.ensureChannel(context)
                val pi = PendingIntent.getActivity(
                    context,
                    UPDATE_READY_NOTIFICATION_ID,
                    installIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notif = NotificationCompat.Builder(context, SessionReminderScheduler.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_studio_reminder)
                    .setContentTitle(AppLocalization.tr("التحديث جاهز للتثبيت", "Update Ready to Install"))
                    .setContentText(AppLocalization.tr("اضغط لتثبيت أحدث إصدار من استوديو فاروق", "Tap to install the latest Farouk Studio update"))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build()
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    runCatching { NotificationManagerCompat.from(context).notify(UPDATE_READY_NOTIFICATION_ID, notif) }
                }
            }
            context.startActivity(installIntent)
            ApkInstallResult.LAUNCHED
        }.getOrDefault(ApkInstallResult.FAILED)
    }

    fun ensureUpdateNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val existing = manager.getNotificationChannel(UPDATE_NOTIFICATION_CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            UPDATE_NOTIFICATION_CHANNEL_ID,
            AppLocalization.tr("تحديثات التطبيق", "App Updates"),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = AppLocalization.tr(
                "تنبيهات فورية عند توفر إصدار أحدث من تطبيق استوديو فاروق",
                "Instant alerts when a newer version of Farouk Studio is available"
            )
            enableVibration(true)
            enableLights(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun resolveBroadcastApkUrl(
        workspaceSyncState: WorkspaceSyncState?,
        availableUpdate: AppUpdateInfo?
    ): String {
        val fromSync = workspaceSyncState?.latestApkUrl?.trim().orEmpty()
        if (isValidApkDownloadUrl(fromSync)) return fromSync
        val fromAvail = availableUpdate?.apkUrl?.trim().orEmpty()
        if (isValidApkDownloadUrl(fromAvail)) return fromAvail
        return DEFAULT_LATEST_APK_URL
    }

    fun countOutdatedConnectedDevices(
        devices: List<ConnectedDevice>,
        localDeviceId: String,
        referenceVersionCode: Int = BuildConfig.VERSION_CODE
    ): Int {
        if (referenceVersionCode <= 0) return 0
        return devices.count { device ->
            device.deviceId.isNotBlank() &&
                device.deviceId != localDeviceId &&
                !device.isWebApp() &&
                device.appVersionCode > 0 &&
                device.appVersionCode < referenceVersionCode
        }
    }

    fun shouldNotifyForUpdate(
        context: Context,
        currentVersionCode: Int,
        candidateVersionCode: Int,
        syncNonce: Long = 0L,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (candidateVersionCode <= currentVersionCode) return false
        val lastNotifiedCode = StudioDeviceIdentity.getLastNotifiedUpdateVersionCode(context)
        val lastNotifiedNonce = StudioDeviceIdentity.getLastNotifiedUpdateNonce(context)
        // The admin asked for this update on purpose.
        if (syncNonce > 0L && syncNonce > lastNotifiedNonce) return true
        return candidateVersionCode > lastNotifiedCode && StudioDeviceIdentity.mayNotifyOfUpdate(context, nowMillis)
    }

    fun parseAlertFromIntent(context: Context, intent: Intent?): PendingUpdateAlert? {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_APP_UPDATE, false)) return null
        if (!StudioDeviceIdentity.isValidInternalIntentToken(
                context,
                intent.getStringExtra(EXTRA_INTERNAL_INTENT_TOKEN)
            )
        ) {
            return null
        }
        val versionCode = intent.getIntExtra(EXTRA_UPDATE_VERSION_CODE, 0)
        val versionName = intent.getStringExtra(EXTRA_UPDATE_VERSION_NAME).orEmpty().trim()
        val apkUrl = intent.getStringExtra(EXTRA_UPDATE_APK_URL).orEmpty().trim()
        val notes = intent.getStringExtra(EXTRA_UPDATE_NOTES).orEmpty().trim()
        val sender = intent.getStringExtra(EXTRA_UPDATE_SENDER_NAME).orEmpty().trim()
        val nonce = intent.getLongExtra(EXTRA_UPDATE_SYNC_NONCE, 0L)
        if (versionCode <= 0 || !isValidApkDownloadUrl(apkUrl)) return null
        return PendingUpdateAlert(
            update = AppUpdateInfo(
                versionCode = versionCode,
                versionName = versionName.ifBlank { "v$versionCode" },
                apkUrl = apkUrl,
                releaseNotes = notes,
                source = if (sender.isNotBlank()) "studio_owner" else "github"
            ),
            senderDeviceName = sender,
            syncNonce = nonce
        )
    }

    fun postUpdateAvailableNotification(
        context: Context,
        update: AppUpdateInfo,
        senderDeviceName: String = "",
        syncNonce: Long = 0L,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
        force: Boolean = false,
        isPreDownloaded: Boolean = false
    ): Boolean {
        if (!force && !shouldNotifyForUpdate(context, currentVersionCode, update.versionCode, syncNonce)) {
            return false
        }
        if (update.versionCode <= currentVersionCode && !force) return false
        if (!SessionReminderScheduler.hasNotificationPermission(context)) return false

        val appCtx = context.applicationContext ?: context
        ensureUpdateNotificationChannel(appCtx)

        val cleanSender = senderDeviceName.trim()
        val cleanVersion = update.versionName.trim().ifBlank { "v${update.versionCode}" }
        val title = if (isPreDownloaded) {
            AppLocalization.tr(
                "التحديث جاهز للتثبيت الفوري (v$cleanVersion) ⚡",
                "Update Ready to Install Instantly (v$cleanVersion) ⚡"
            )
        } else {
            AppLocalization.tr(
                "تحديث جديد متاح لتطبيق استوديو فاروق (v$cleanVersion)",
                "New Farouk Studio Update Available (v$cleanVersion)"
            )
        }
        val cleanNotes = update.releaseNotes.trim()
        val body = buildString {
            if (cleanSender.isNotBlank()) {
                append(
                    AppLocalization.tr(
                        "أرسل $cleanSender تنبيه تحديث: ",
                        "$cleanSender sent an update alert: "
                    )
                )
            }
            if (cleanNotes.isNotBlank()) {
                append(cleanNotes)
                append("\n")
            }
            append(
                if (isPreDownloaded) {
                    AppLocalization.tr(
                        "تم تحميل التحديث تلقائياً في الخلفية — اضغط الآن للتثبيت مباشرة بضغطة واحدة.",
                        "Downloaded automatically in the background — tap now to install in one tap."
                    )
                } else {
                    AppLocalization.tr(
                        "اضغط لفتح التطبيق وتحميل التحديث الآن.",
                        "Tap to open the app and install the update now."
                    )
                }
            )
        }

        val tapIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_OPEN_APP_UPDATE, true)
            putExtra(EXTRA_UPDATE_VERSION_CODE, update.versionCode)
            putExtra(EXTRA_UPDATE_VERSION_NAME, cleanVersion)
            putExtra(EXTRA_UPDATE_APK_URL, update.apkUrl)
            putExtra(EXTRA_UPDATE_NOTES, cleanNotes)
            putExtra(EXTRA_UPDATE_SENDER_NAME, cleanSender)
            putExtra(EXTRA_UPDATE_SYNC_NONCE, syncNonce)
            putExtra(EXTRA_INTERNAL_INTENT_TOKEN, StudioDeviceIdentity.getOrCreateInternalIntentToken(appCtx))
        }
        val pendingIntent = PendingIntent.getActivity(
            appCtx,
            UPDATE_AVAILABLE_NOTIFICATION_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(appCtx, UPDATE_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_studio_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appCtx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        val posted = runCatching {
            NotificationManagerCompat.from(appCtx).notify(UPDATE_AVAILABLE_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)

        if (posted) {
            StudioDeviceIdentity.recordNotifiedUpdate(appCtx, update.versionCode, syncNonce)
        }
        return posted
    }
}
