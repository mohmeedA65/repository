package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization.tr
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.LocalStudioTheme
import com.example.update.AppUpdateUiState

/** A photographer's account tab: who they are, what the app needs from the phone, and sign out. */
@Composable
fun PhotographerAccountScreen(
    displayName: String,
    email: String,
    studioName: String,
    versionName: String,
    appLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    themeMode: AppThemeMode,
    onThemeModeChange: (AppThemeMode) -> Unit,
    hasLocationPermission: Boolean,
    isDeviceLocationEnabled: Boolean,
    onRequestLocationPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    appUpdateState: AppUpdateUiState,
    onCheckForUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalStudioTheme.current.accent
    val ok = Color(0xFF1E9E6A)
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("photographer_account"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            AccountSection(Icons.Outlined.AccountCircle, accent, tr("حسابي", "My account")) {
                Text(displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text(email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(tr("مصور في $studioName", "Photographer at $studioName"), style = MaterialTheme.typography.bodyMedium, color = LocalStudioTheme.current.accentText, fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            AccountSection(Icons.Outlined.LocationOn, if (hasLocationPermission && isDeviceLocationEnabled) ok else accent, tr("تسجيل الوصول للوكيشن", "Venue check-in")) {
                Text(
                    when {
                        !hasLocationPermission -> tr("مقفول: وصولك مش هيتسجل لوحده.", "Off: your arrival is not recorded automatically.")
                        !isDeviceLocationEnabled -> tr("الموقع مقفول من الموبايل.", "Location is off on this phone.")
                        else -> tr("شغال ✓ وصولك للوكيشن بيتسجل لوحده.", "On ✓ your arrival at the venue is recorded automatically.")
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!hasLocationPermission) {
                    Button(onClick = onRequestLocationPermissions, modifier = Modifier.testTag("photographer_enable_location")) { Text(tr("تفعيل", "Enable")) }
                } else if (!isDeviceLocationEnabled) {
                    OutlinedButton(onClick = onOpenLocationSettings) { Text(tr("افتح إعدادات الموقع", "Open location settings")) }
                }
            }
        }
        item {
            AccountSection(Icons.Outlined.Notifications, if (hasNotificationPermission) ok else accent, tr("الإشعارات", "Notifications")) {
                Text(
                    if (hasNotificationPermission) tr("شغالة ✓ هيوصلك تذكير قبل كل تصوير.", "On ✓ you get a reminder before each shoot.")
                    else tr("مقفولة: مش هيوصلك تذكير قبل التصوير.", "Off: no reminders before shoots."),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (!hasNotificationPermission) {
                    Button(onClick = onRequestNotificationPermission) { Text(tr("تفعيل", "Enable")) }
                }
            }
        }
        item {
            AccountSection(Icons.Outlined.Palette, accent, tr("الشكل واللغة", "Look and language")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { language ->
                        FilterChip(
                            selected = language == appLanguage,
                            onClick = { onLanguageChange(language) },
                            label = { Text(if (language.isEnglish) "English" else "العربية") }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = mode == themeMode,
                            onClick = { onThemeModeChange(mode) },
                            label = { Text(mode.displayLabel(appLanguage)) }
                        )
                    }
                }
            }
        }
        item {
            AccountSection(Icons.Outlined.SystemUpdate, accent, tr("التطبيق", "App")) {
                val update = appUpdateState.availableUpdate
                Text(tr("الإصدار الحالي: $versionName", "Current version: $versionName"), style = MaterialTheme.typography.bodyMedium)
                when {
                    update != null -> {
                        Text(tr("فيه إصدار جديد: ${update.versionName}", "New version: ${update.versionName}"), fontWeight = FontWeight.Bold, color = ok)
                        Button(onClick = onInstallUpdate, enabled = !appUpdateState.isDownloading) {
                            Text(if (appUpdateState.isDownloadedApkCurrent()) tr("تثبيت", "Install") else tr("تحديث", "Update"))
                        }
                        if (appUpdateState.isDownloading) {
                            LinearProgressIndicator(progress = { (appUpdateState.downloadProgress / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    else -> {
                        appUpdateState.statusMessage?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedButton(onClick = onCheckForUpdate, enabled = !appUpdateState.isChecking) {
                            Text(if (appUpdateState.isChecking) tr("بيدوّر على تحديث...", "Checking...") else tr("دوّر على تحديث", "Check for updates"))
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("photographer_sign_out")
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("تسجيل الخروج", "Sign out"), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AccountSection(icon: ImageVector, tint: Color, title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            content()
        }
    }
}
