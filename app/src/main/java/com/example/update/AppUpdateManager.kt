package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.example.data.WorkspaceSyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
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
    val source: String = "github"
)

enum class ApkInstallResult {
    LAUNCHED,
    NEEDS_INSTALL_PERMISSION,
    FAILED
}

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

    fun getDeviceDisplayName(): String {
        val manufacturer = (Build.MANUFACTURER ?: "").trim()
        val model = (Build.MODEL ?: "").trim()
        val combined = when {
            manufacturer.isEmpty() && model.isEmpty() -> "Android Phone"
            model.isEmpty() -> manufacturer
            manufacturer.isEmpty() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "${manufacturer.replaceFirstChar { it.titlecase(Locale.US) }} $model"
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
}

object AppUpdateManager {
    const val GITHUB_OWNER = "mohmeedA65"
    const val GITHUB_REPO = "repository"
    const val UPDATE_MANIFEST_URL =
        "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases/download/latest-app/update-manifest.json"
    const val GITHUB_RELEASES_API_URL =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
    const val AUTO_CHECK_INTERVAL_MILLIS = 6L * 60L * 60L * 1000L
    private const val MIN_VALID_APK_BYTES = 50_000L

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun isValidApkDownloadUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.length < 12 || trimmed.length > 500) return false
        return trimmed.startsWith("https://", ignoreCase = true) && !trimmed.contains(" ")
    }

    fun parseUpdateManifestJson(rawJson: String): AppUpdateInfo? {
        return runCatching {
            val obj = JSONObject(rawJson.trim())
            val versionCode = obj.optInt("versionCode", 0)
            val versionName = obj.optString("versionName", "").trim()
            val apkUrl = obj.optString("apkUrl", "").trim()
            val releaseNotes = obj.optString("releaseNotes", "").trim().take(800)
            val publishedAt = obj.optLong("publishedAtMillis", 0L).coerceAtLeast(0L)
            if (versionCode <= 0 || !isValidApkDownloadUrl(apkUrl)) return null
            AppUpdateInfo(
                versionCode = versionCode,
                versionName = versionName.ifBlank { "v$versionCode" },
                apkUrl = apkUrl,
                releaseNotes = releaseNotes,
                publishedAtMillis = publishedAt,
                source = "github"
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
            .maxByOrNull { it.versionCode }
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
                .header("User-Agent", "FaroukStudio-Android")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.string()
            }
        }.getOrNull()
    }

    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        onProgress: (Int) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(isValidApkDownloadUrl(apkUrl)) { "Invalid APK URL" }
            val updatesDir = File(context.applicationContext.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old -> runCatching { old.delete() } }

            val targetFile = File(updatesDir, "FaroukStudio-update.apk")
            val request = Request.Builder()
                .url(apkUrl.trim())
                .header("User-Agent", "FaroukStudio-Android")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty APK response")
                val totalBytes = body.contentLength()
                var downloadedBytes = 0L
                var lastReportedPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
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
                if (targetFile.length() < MIN_VALID_APK_BYTES) {
                    runCatching { targetFile.delete() }
                    throw IllegalStateException("Downloaded file is not a valid APK")
                }
                onProgress(100)
                targetFile
            }
        }
    }

    fun installApk(context: Context, apkFile: File): ApkInstallResult {
        if (!apkFile.exists() || apkFile.length() < MIN_VALID_APK_BYTES) {
            return ApkInstallResult.FAILED
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(settingsIntent) }
            return ApkInstallResult.NEEDS_INSTALL_PERMISSION
        }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            ApkInstallResult.LAUNCHED
        }.getOrDefault(ApkInstallResult.FAILED)
    }
}
