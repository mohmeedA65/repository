package com.example.ui.screens

import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AssistChip
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.LocalStudioPermissions
import com.example.data.Booking
import com.example.data.ConnectedDevice
import com.example.data.StudioAccessLinkCodec
import com.example.data.AppInviteText
import com.example.data.StudioMember
import com.example.ui.components.shareStudioText
import com.example.data.StudioRole
import com.example.data.StudioProfile
import com.example.data.WorkspaceSyncState
import com.example.location.DeviceVenuePresenceState
import com.example.location.LocationSessionEngine
import com.example.location.TeamPresenceResolver
import com.example.sync.SheetSyncResult
import com.example.ui.components.LiveSessionTimerText
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.formatLocalizedClock
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun TeamAccessSubScreen(
    profile: StudioProfile,
    userEmail: String?,
    studioMembers: List<StudioMember>,
    isSharedWorkspace: Boolean,
    sharedOwnerEmail: String?,
    sharedStudioName: String?,
    isBusy: Boolean,
    accessCodeStatus: SheetSyncResult? = null,
    connectedDevices: List<ConnectedDevice> = emptyList(),
    localDeviceId: String = "",
    workspaceSyncState: WorkspaceSyncState? = null,
    appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    onTriggerUnifiedSync: () -> Unit = {},
    onCheckAppUpdate: () -> Unit = {},
    onDownloadAndInstallUpdate: () -> Unit = {},
    onBroadcastAppUpdate: (String, Int, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    onRemoveConnectedDevice: (String) -> Unit = {},
    onApplyAccessCode: (String, () -> Unit) -> Unit,
    onGrantMemberAccess: (String, String, () -> Unit) -> Unit,
    onRevokeMemberAccess: (String) -> Unit,
    onChangeMemberRole: (String, StudioRole) -> Unit = { _, _ -> },
    onSetMemberActive: (String, Boolean) -> Unit = { _, _ -> },
    onLeaveSharedWorkspace: () -> Unit,
    onEnsureTeamLinkToken: () -> Unit = {},
    bookings: List<Booking> = emptyList(),
    localMemberName: String = "",
    localDeviceName: String = "",
    clockMillis: Long = System.currentTimeMillis(),
    cloudLocationRulesPending: Boolean = false,
    livePresenceError: String? = null,
    onOpenBooking: (String) -> Unit = {},
    onRetryCloudSync: () -> Unit = {},
    onPingLiveTeam: () -> Unit = onRetryCloudSync,
    onOpenSheetsSettings: () -> Unit,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()

    val indigo = semanticIndigoColor()

    var codeInput by rememberSaveable { mutableStateOf("") }
    var memberEmailInput by rememberSaveable { mutableStateOf("") }
    var memberLabelInput by rememberSaveable { mutableStateOf("") }
    var pendingRevokeEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRoleMember by remember { mutableStateOf<StudioMember?>(null) }
    var showLeaveConfirm by rememberSaveable { mutableStateOf(false) }
    var showBroadcastDialog by rememberSaveable { mutableStateOf(false) }
    var showAdvancedBroadcastFields by rememberSaveable { mutableStateOf(false) }
    var broadcastVersionName by rememberSaveable { mutableStateOf("") }
    var broadcastVersionCodeText by rememberSaveable { mutableStateOf("") }
    var broadcastApkUrl by rememberSaveable { mutableStateOf("") }
    var broadcastNotes by rememberSaveable { mutableStateOf("") }

    val latestKnownCode = maxOf(
        BuildConfig.VERSION_CODE,
        appUpdateState.availableUpdate?.versionCode ?: 0,
        workspaceSyncState?.latestAppVersionCode ?: 0
    )
    val outdatedDevicesCount = remember(connectedDevices, localDeviceId, latestKnownCode) {
        AppUpdateManager.countOutdatedConnectedDevices(
            devices = connectedDevices,
            localDeviceId = localDeviceId,
            referenceVersionCode = latestKnownCode
        )
    }

    LaunchedEffect(isSharedWorkspace, profile.teamLinkToken) {
        if (!isSharedWorkspace && profile.teamLinkToken.trim().length < 16) {
            onEnsureTeamLinkToken()
        }
    }

    val hasCloudLinkToken = profile.userId.isNotBlank() && profile.teamLinkToken.trim().length >= 16
    val shareableAccessCode = remember(profile, userEmail) {
        if (profile.googleSheetsUrl.isNotBlank() ||
            (profile.userId.isNotBlank() && profile.teamLinkToken.trim().length >= 16)
        ) {
            StudioAccessLinkCodec.encode(
                profile = profile,
                ownerEmail = userEmail.orEmpty(),
                ownerUid = profile.userId,
                teamLinkToken = profile.teamLinkToken
            )
        } else {
            ""
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("صلاحيات الأجهزة والتحديث الموحّد", "Devices & Unified Updates"), onBack = onBack) }

        // Card 0: Unified Real-Time Sync + Unified App Update Control Center
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("التحديث والمزامنة الموحّدة", "Unified Sync & App Updates"))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SystemUpdate,
                                    contentDescription = null,
                                    tint = studioTheme.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = tr("مركز التحديث الموحّد للأجهزة", "Unified Device Update Center"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = tr(
                                            "الإصدار الحالي: v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})",
                                            "Installed: v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})"
                                        ),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = emerald.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = tr("مزامنة فورية ✓", "Live Sync ✓"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = emerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        val lastSyncAt = workspaceSyncState?.lastSyncAtMillis ?: 0L
                        val lastSyncBy = workspaceSyncState?.triggeredByDeviceName.orEmpty()
                        Text(
                            text = if (lastSyncAt > 0L) {
                                val formatted = formatDeviceTimestamp(lastSyncAt)
                                if (lastSyncBy.isNotBlank()) {
                                    tr(
                                        "آخر تحديث موحّد: $formatted (عبر $lastSyncBy)",
                                        "Last unified update: $formatted (via $lastSyncBy)"
                                    )
                                } else {
                                    tr("آخر تحديث موحّد: $formatted", "Last unified update: $formatted")
                                }
                            } else {
                                tr(
                                    "أي تعديل على البيانات أو ضغط «مزامنة موحّدة» ينعكس تلقائياً على جميع الهواتف المتصلة والويدجت.",
                                    "Any data edit or Unified Sync tap automatically refreshes all connected phones and widgets."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onTriggerUnifiedSync,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = studioTheme.accent,
                                    contentColor = studioTheme.onAccent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("unified_sync_all_devices_button")
                            ) {
                                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = tr("مزامنة موحّدة", "Unified Sync"),
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(
                                onClick = onCheckAppUpdate,
                                enabled = !appUpdateState.isChecking && !appUpdateState.isDownloading,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("check_app_update_button")
                            ) {
                                if (appUpdateState.isChecking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(15.dp),
                                        strokeWidth = 2.dp,
                                        color = studioTheme.accent
                                    )
                                } else {
                                    Icon(
                                        Icons.Outlined.Download,
                                        contentDescription = null,
                                        tint = studioTheme.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = tr("فحص التحديث", "Check Update"),
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        val available = appUpdateState.availableUpdate
                        if (available != null) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = emerald.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tr(
                                            "تحديث موحّد جديد متاح: v${available.versionName} (بناء #${available.versionCode})",
                                            "New unified update available: v${available.versionName} (build #${available.versionCode})"
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = emerald
                                    )
                                    if (available.releaseNotes.isNotBlank()) {
                                        Text(
                                            text = available.releaseNotes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (appUpdateState.isDownloading) {
                                        LinearProgressIndicator(
                                            progress = { (appUpdateState.downloadProgress / 100f).coerceIn(0f, 1f) },
                                            color = emerald,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            text = tr(
                                                "جاري التحميل... ${appUpdateState.downloadProgress}%",
                                                "Downloading... ${appUpdateState.downloadProgress}%"
                                            ),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = emerald
                                        )
                                    }
                                    Button(
                                        onClick = onDownloadAndInstallUpdate,
                                        enabled = !appUpdateState.isDownloading,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = emerald,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .testTag("download_install_update_button")
                                    ) {
                                        Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (appUpdateState.isDownloadedApkCurrent()) {
                                                tr("تثبيت التحديث الآن", "Install Update Now")
                                            } else {
                                                tr("تحميل وتثبيت التحديث الآن", "Download & Install Update")
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        } else if (!appUpdateState.statusMessage.isNullOrBlank()) {
                            Text(
                                text = appUpdateState.statusMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = emerald,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (!isSharedWorkspace) {
                            if (outdatedDevicesCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = amber.copy(alpha = 0.13f),
                                    border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.NotificationsActive,
                                            contentDescription = null,
                                            tint = amber,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (outdatedDevicesCount == 1) {
                                                tr(
                                                    "يوجد جهاز واحد على إصدار أقدم من جهازك (v${BuildConfig.VERSION_NAME})",
                                                    "1 connected device is on an older version than yours (v${BuildConfig.VERSION_NAME})"
                                                )
                                            } else {
                                                tr(
                                                    "يوجد $outdatedDevicesCount أجهزة على إصدار أقدم من جهازك (v${BuildConfig.VERSION_NAME})",
                                                    "$outdatedDevicesCount connected devices are on older versions than yours (v${BuildConfig.VERSION_NAME})"
                                                )
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            val openUpdateAlertDialog: () -> Unit = {
                                val defaultCode = latestKnownCode
                                val defaultVersionName = when {
                                    BuildConfig.VERSION_CODE >= defaultCode -> BuildConfig.VERSION_NAME
                                    appUpdateState.availableUpdate?.versionCode == defaultCode ->
                                        appUpdateState.availableUpdate.versionName
                                    workspaceSyncState?.latestAppVersionCode == defaultCode &&
                                        !workspaceSyncState.latestAppVersionName.isNullOrBlank() ->
                                        workspaceSyncState.latestAppVersionName
                                    else -> BuildConfig.VERSION_NAME
                                }
                                broadcastVersionName = defaultVersionName
                                broadcastVersionCodeText = defaultCode.toString()
                                broadcastApkUrl = AppUpdateManager.resolveBroadcastApkUrl(
                                    workspaceSyncState = workspaceSyncState,
                                    availableUpdate = appUpdateState.availableUpdate
                                )
                                broadcastNotes = workspaceSyncState?.updateNotes
                                    ?.takeIf { it.isNotBlank() }
                                    ?: AppLocalization.tr(
                                        "في تحديث جديد متاح لتطبيق استوديو فاروق (v$defaultVersionName) — اضغط للتحديث الآن.",
                                        "A new Farouk Studio update (v$defaultVersionName) is available — tap to update now."
                                    )
                                showAdvancedBroadcastFields = false
                                showBroadcastDialog = true
                            }

                            Button(
                                onClick = openUpdateAlertDialog,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (outdatedDevicesCount > 0) amber else MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = if (outdatedDevicesCount > 0) (if (studioTheme.isDark) Color(0xFF17171A) else Color.White) else MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .testTag("open_broadcast_update_button")
                            ) {
                                Icon(Icons.Outlined.Campaign, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (outdatedDevicesCount > 0) {
                                        tr(
                                            "إرسال إشعار تحديث للإصدارات الأقدم ($outdatedDevicesCount)",
                                            "Notify Older Devices of Update ($outdatedDevicesCount)"
                                        )
                                    } else {
                                        tr(
                                            "إرسال إشعار تحديث للإصدارات الأقدم",
                                            "Send Update Alert to Older Versions"
                                        )
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Card 0B: Connected Devices Live Registry
        item {
            val presenceByKey = remember(
                connectedDevices,
                bookings,
                localDeviceId,
                localMemberName,
                userEmail,
                localDeviceName,
                clockMillis
            ) {
                TeamPresenceResolver.buildDeviceStatuses(
                    connectedDevices = connectedDevices,
                    bookings = bookings,
                    localDeviceId = localDeviceId,
                    localMemberName = localMemberName,
                    nowMillis = clockMillis,
                    includeLocalFallback = true,
                    localUserEmail = userEmail.orEmpty(),
                    localDeviceModelName = localDeviceName
                ).associateBy { it.deviceKey }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioSectionHeader(
                        title = tr(
                            "الأجهزة المتصلة بالاستوديو (${connectedDevices.size})",
                            "Connected Studio Devices (${connectedDevices.size})"
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onPingLiveTeam,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.55f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp).testTag("team_access_ping_live_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = emerald,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("تحديث لحظي", "Live Ping"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = emerald
                        )
                    }
                }
                val cleanRoomOwner = sharedOwnerEmail?.trim().orEmpty()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = if (!cloudLocationRulesPending && livePresenceError == null) {
                        emerald.copy(alpha = 0.08f)
                    } else {
                        amber.copy(alpha = 0.09f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (!cloudLocationRulesPending && livePresenceError == null) {
                            emerald.copy(alpha = 0.3f)
                        } else {
                            amber.copy(alpha = 0.4f)
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (!cloudLocationRulesPending && livePresenceError == null) {
                                Icons.Outlined.CloudDone
                            } else {
                                Icons.Outlined.CloudOff
                            },
                            contentDescription = null,
                            tint = if (!cloudLocationRulesPending && livePresenceError == null) emerald else amber,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when {
                                !cloudLocationRulesPending && livePresenceError == null && isSharedWorkspace ->
                                    tr(
                                        "متصل بالغرفة السحابية المشتركة (${cleanRoomOwner.ifBlank { sharedStudioName.orEmpty() }})",
                                        "Connected to Shared Cloud Room (${cleanRoomOwner.ifBlank { sharedStudioName.orEmpty() }})"
                                    )
                                !cloudLocationRulesPending && livePresenceError == null ->
                                    tr(
                                        "غرفة السيرفر اللحظي نشطة — كل الأجهزة المربوطة هنا ترى بعضها لحظياً",
                                        "Live cloud server room active — all linked devices here see each other in real time"
                                    )
                                else -> livePresenceError ?: tr(
                                    "تحقق من اتصال السحابة أو قواعد Firebase",
                                    "Check cloud connection or Firebase rules"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (cloudLocationRulesPending) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = amber.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, amber.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = amber, modifier = Modifier.size(18.dp))
                                Text(
                                    text = tr(
                                        "مزامنة الأجهزة وسجلات اللوكيشن متوقفة حالياً لأن قواعد Firebase القديمة مفعّلة — انشر ملف firestore.rules في Firebase Console لتظهر كل الأجهزة والعدادات للجميع.",
                                        "Cross-device registry & venue timers are paused because legacy Firebase rules are active — publish firestore.rules in Firebase Console so every device sees all devices & timers."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            OutlinedButton(
                                onClick = onRetryCloudSync,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, amber),
                                modifier = Modifier.fillMaxWidth().height(38.dp)
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, tint = amber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("إعادة فحص السحابة والاتصال الآن", "Retry Cloud Sync Now"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = amber
                                )
                            }
                        }
                    }
                }
                if (connectedDevices.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Outlined.Devices, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(20.dp))
                            Text(
                                text = tr(
                                    "ستظهر هنا كل الهواتف المتصلة وإصدار التطبيق على كل جهاز ووقت آخر مزامنة تلقائياً بمجرد تفعيل قواعد السحابة.",
                                    "All linked phones, their installed app version, and last sync time appear here automatically once cloud rules are active."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        connectedDevices.forEach { device ->
                            val isCurrent = device.deviceId == localDeviceId
                            val isUpToDate = device.isWebApp() || device.appVersionCode >= latestKnownCode
                            val presence = presenceByKey[LocationSessionEngine.sanitizeMemberKey(device.deviceId)]
                            val primaryName = device.memberName.trim()
                                .ifBlank { presence?.photographerName?.trim().orEmpty() }
                                .ifBlank { device.deviceName.ifBlank { "Android" } }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        presence?.presenceState == DeviceVenuePresenceState.ON_SITE_NOW -> emerald.copy(alpha = 0.65f)
                                        isCurrent -> studioTheme.accent.copy(alpha = 0.6f)
                                        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.PhoneAndroid,
                                            contentDescription = null,
                                            tint = if (presence?.presenceState == DeviceVenuePresenceState.ON_SITE_NOW) {
                                                emerald
                                            } else if (isUpToDate) {
                                                studioTheme.accent
                                            } else {
                                                amber
                                            },
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = primaryName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (isCurrent) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = studioTheme.accent.copy(alpha = 0.16f)
                                                    ) {
                                                        Text(
                                                            text = tr("جهازك", "Your device"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = studioTheme.accent,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (device.deviceName.isNotBlank()) {
                                                Text(
                                                    text = "📱 ${device.deviceName}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (device.userEmail.isNotBlank()) {
                                                Text(
                                                    text = "✉️ ${device.userEmail}",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            val lastTime = formatDeviceTimestamp(
                                                maxOf(
                                                    device.updatedAt?.toDate()?.time ?: 0L,
                                                    device.lastSeenAtMillis,
                                                    device.lastSyncedAtMillis
                                                )
                                            )
                                            val seenRelative = TeamPresenceResolver.formatRelativeSeenLabel(
                                                lastSeenMillis = presence?.lastSeenAtMillis
                                                    ?: maxOf(device.lastSeenAtMillis, device.lastSyncedAtMillis),
                                                nowMillis = clockMillis,
                                                isEnglish = appLanguage.isEnglish
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                val isOnline = presence?.isOnlineNow == true || isCurrent
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (isOnline) {
                                                        emerald.copy(alpha = 0.14f)
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceVariant
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (isOnline) {
                                                            tr("🟢 متصل الآن", "🟢 Online now")
                                                        } else {
                                                            val offSuffix = seenRelative.ifBlank { lastTime }
                                                            tr("⚫ غير متصل • $offSuffix", "⚫ Offline • $offSuffix")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (isOnline) emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = if (isUpToDate) {
                                                    tr(
                                                        "إصدار v${device.appVersionName} (محدّث ✓) • $lastTime",
                                                        "v${device.appVersionName} (Up to date ✓) • $lastTime"
                                                    )
                                                } else {
                                                    tr(
                                                        "إصدار v${device.appVersionName} (بحاجة لتحديث) • $lastTime",
                                                        "v${device.appVersionName} (Update needed) • $lastTime"
                                                    )
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isUpToDate) emerald else amber,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        if (!isCurrent && !isSharedWorkspace) {
                                            IconButton(onClick = { onRemoveConnectedDevice(device.deviceId) }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = tr("إزالة الجهاز", "Remove device"),
                                                    tint = crimson
                                                )
                                            }
                                        }
                                    }

                                    // Live venue attendance strip for this connected device
                                    val activeBooking = presence?.activeBooking
                                    val activeSession = presence?.activeSession
                                    when (presence?.presenceState) {
                                        DeviceVenuePresenceState.ON_SITE_NOW if activeBooking != null && activeSession != null -> {
                                            val arrivalClock = if (activeSession.checkInMillis > 0L) {
                                                formatLocalizedClock(activeSession.checkInMillis, appLanguage.isEnglish)
                                            } else {
                                                "—"
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(11.dp),
                                                color = emerald.copy(alpha = 0.11f),
                                                border = BorderStroke(1.dp, emerald.copy(alpha = 0.4f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .clickable { onOpenBooking(activeBooking.id) }
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = tr(
                                                                "🟢 باللوكيشن الآن • ${activeBooking.location.ifBlank { activeBooking.clientName }}",
                                                                "🟢 On-site now • ${activeBooking.location.ifBlank { activeBooking.clientName }}"
                                                            ),
                                                            style = MaterialTheme.typography.labelMedium,
                                                            fontWeight = FontWeight.Bold,
                                                            color = emerald,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                        Text(
                                                            text = tr(
                                                                "وقت الوصول: $arrivalClock • ${activeBooking.clientName}",
                                                                "Arrival: $arrivalClock • ${activeBooking.clientName}"
                                                            ),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    LiveSessionTimerText(
                                                        session = activeSession,
                                                        isEnglish = appLanguage.isEnglish,
                                                        fontSize = 14.sp,
                                                        color = emerald
                                                    )
                                                }
                                            }
                                        }
                                        DeviceVenuePresenceState.COMPLETED_TODAY if activeBooking != null && activeSession != null -> {
                                            val arrivalClock = if (activeSession.checkInMillis > 0L) {
                                                formatLocalizedClock(activeSession.checkInMillis, appLanguage.isEnglish)
                                            } else {
                                                "—"
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(11.dp),
                                                color = indigo.copy(alpha = 0.08f),
                                                border = BorderStroke(1.dp, indigo.copy(alpha = 0.3f)),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .clickable { onOpenBooking(activeBooking.id) }
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = tr(
                                                            "✅ أنهى اللوكيشن اليوم • ${activeBooking.location.ifBlank { activeBooking.clientName }} (وصول $arrivalClock)",
                                                            "✅ Completed today • ${activeBooking.location.ifBlank { activeBooking.clientName }} (In $arrivalClock)"
                                                        ),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    LiveSessionTimerText(
                                                        session = activeSession,
                                                        isEnglish = appLanguage.isEnglish,
                                                        fontSize = 12.sp,
                                                        color = indigo
                                                    )
                                                }
                                            }
                                        }
                                        else -> {
                                            val nextVenue = presence?.nextTodayBooking?.location?.trim()
                                                ?.takeIf { it.isNotEmpty() }
                                            Surface(
                                                shape = RoundedCornerShape(11.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = if (nextVenue != null) {
                                                            tr(
                                                                "⚪ لم يصل للوكيشن بعد • $nextVenue",
                                                                "⚪ Not at venue yet • $nextVenue"
                                                            )
                                                        } else {
                                                            tr(
                                                                "⚪ خارج اللوكيشن حالياً",
                                                                "⚪ Not at a shoot venue right now"
                                                            )
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Text(
                                                        text = if (device.autoTrackingEnabled) {
                                                            tr("تتبع GPS مفعّل", "GPS Active")
                                                        } else {
                                                            tr("تتبع GPS متوقف", "GPS Off")
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (device.autoTrackingEnabled) emerald else amber
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isSharedWorkspace) {
            item {
                val myRole = LocalStudioPermissions.current.role
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = emerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = emerald)
                            Text(
                                text = tr(
                                    "أنت في استوديو مشترك • دورك: ${myRole.label()}",
                                    "Connected to a shared studio • Your role: ${myRole.label()}"
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = emerald
                            )
                        }
                        Text(
                            text = if (appLanguage.isEnglish) {
                                buildString {
                                    append("Studio: ${(sharedStudioName ?: profile.studioName).ifBlank { "Farouk Studio" }}")
                                    if (!sharedOwnerEmail.isNullOrBlank()) {
                                        append("\nOwner account: $sharedOwnerEmail")
                                    }
                                    append("\nYour account (${userEmail ?: "Gmail"}): ${myRole.description()}")
                                }
                            } else {
                                buildString {
                                    append("الاستوديو: ${(sharedStudioName ?: profile.studioName).ifBlank { "استوديو فاروق" }}")
                                    if (!sharedOwnerEmail.isNullOrBlank()) {
                                        append("\nحساب المالك: $sharedOwnerEmail")
                                    }
                                    append("\nحسابك (${userEmail ?: "Gmail"}): ${myRole.description()}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedButton(
                            onClick = { showLeaveConfirm = true },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, crimson),
                            modifier = Modifier.fillMaxWidth().height(44.dp).testTag("leave_shared_workspace_button")
                        ) {
                            Text(tr("مغادرة الاستوديو المشترك", "Leave Shared Studio"), color = crimson, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Card 1: Instant Access Code via Google Sheets (works immediately with zero Firebase edits)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("الربط السريع بالكود", "Instant Link Code"))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.Link, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(20.dp))
                            Text(
                                text = tr("ربط هاتف آخر فورياً (بدون مشاركة حسابك)", "Link Another Phone Instantly"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    Text(
                        text = tr(
                            "يسجّل الهاتف الآخر بحساب Gmail الخاص به، ثم ينسخ ويلصق كود الصلاحية. بيدخل كمصور، وتقدر تغيّر دوره من قائمة الفريق تحت.",
                            "Sign in on the other phone with its own Gmail account, then paste the access code. They join as a photographer; change their role in the team list below."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (shareableAccessCode.isBlank()) {
                        Surface(
                            color = amber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "جاري تجهيز كود الربط السحابي — أو يمكنك ربط Google Sheets من الإعدادات.",
                                        "Preparing cloud Team Link Code — or connect Google Sheets in settings."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = amber,
                                    fontWeight = FontWeight.SemiBold
                                )
                                OutlinedButton(
                                    onClick = {
                                        if (!isSharedWorkspace) onEnsureTeamLinkToken() else onOpenSheetsSettings()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, amber),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = amber, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (!isSharedWorkspace) {
                                            tr("توليد كود الربط السحابي الآن", "Generate Cloud Link Code Now")
                                        } else {
                                            tr("فتح إعدادات Google Sheets", "Open Google Sheets Settings")
                                        },
                                        color = amber,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    } else {
                        if (hasCloudLinkToken) {
                            Surface(
                                color = emerald.copy(alpha = 0.11f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr(
                                        "✓ الكود يربط الجهاز الآخر بمساحة Firestore المشتركة مباشرة (مزامنة لحظية + تتبع لوكيشن GPS للفريق)",
                                        "✓ Code links the other phone directly into your shared Firestore workspace (live sync + team GPS tracking)"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = emerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Farouk Studio Access Code", shareableAccessCode))
                                    onFeedback(AppLocalization.tr("تم نسخ كود الصلاحية ✓ أرسله للهاتف الآخر", "Access code copied ✓ Send it to the other phone"))
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                modifier = Modifier.weight(1f).height(46.dp).testTag("copy_access_code_button")
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("نسخ الكود", "Copy Code"), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = {
                                    val shareMsg = StudioAccessLinkCodec.buildShareMessage(
                                        code = shareableAccessCode,
                                        studioName = profile.studioName
                                    )
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareMsg)
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(sendIntent, AppLocalization.tr("إرسال دعوة الربط", "Send Link Invitation"))
                                        )
                                    }.onFailure {
                                        onFeedback(AppLocalization.tr("تعذر فتح نافذة المشاركة", "Unable to open share dialog"))
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = studioTheme.accent,
                                    contentColor = studioTheme.onAccent
                                ),
                                modifier = Modifier.weight(1f).height(46.dp).testTag("share_access_code_button")
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(tr("إرسال الدعوة", "Send Invite"), maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    )

                    Text(
                        text = tr("هل وصلك كود صلاحية على هذا الهاتف؟", "Received an access code on this phone?"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.take(4000) },
                        label = { Text(tr("الصق كود الصلاحية أو رابط Google Sheets هنا", "Paste access code or Google Sheets URL here")) },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("paste_access_code_input")
                    )
                    if (accessCodeStatus != null) {
                        val statusAccent = if (accessCodeStatus.success) emerald else crimson
                        Surface(
                            color = statusAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, statusAccent.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("access_code_status_banner")
                        ) {
                            Text(
                                text = accessCodeStatus.message,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = statusAccent,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onApplyAccessCode(codeInput) {
                                codeInput = ""
                            }
                        },
                        enabled = !isBusy && codeInput.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = emerald,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("apply_access_code_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(tr("تفعيل الربط وجلب البيانات الآن", "Activate Link & Sync Data Now"), fontWeight = FontWeight.Bold)
                    }
                    }
                }
            }
        }

        // Card 2: Direct Real-Time Gmail Sharing via Firestore (Owner only)
        if (!isSharedWorkspace) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioSectionHeader(title = tr("الصلاحية المباشرة عبر Gmail", "Direct Gmail Access"))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(15.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.GroupAdd, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(20.dp))
                                Text(
                                    text = tr("منح صلاحية مباشرة عبر Gmail (مزامنة لحظية)", "Grant Direct Gmail Access (Real-Time)"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        Text(
                            text = tr(
                                "أضف إيميل Gmail الشخصي للهاتف الآخر ليفتح نفس حسابات ومصروفات وإعدادات الاستوديو لحظياً دون استخدام حسابك. يمكنك سحب الصلاحية في أي وقت.",
                                "Add the other phone's personal Gmail address to access the same bookings, expenses, and studio settings in real time without sharing your account. You can revoke access anytime."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = memberEmailInput,
                            onValueChange = { memberEmailInput = it.take(160) },
                            label = { Text(tr("بريد Gmail للهاتف الآخر (example@gmail.com)", "Other phone's Gmail (example@gmail.com)")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("member_email_input")
                        )

                        OutlinedTextField(
                            value = memberLabelInput,
                            onValueChange = { memberLabelInput = it.take(80) },
                            label = { Text(tr("الاسم أو الوصف (اختياري — مثال: هاتف المساعد)", "Name or label (optional — e.g. Assistant's phone)")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("member_label_input")
                        )

                        Button(
                            onClick = {
                                onGrantMemberAccess(memberEmailInput, memberLabelInput) {
                                    memberEmailInput = ""
                                    memberLabelInput = ""
                                }
                            },
                            enabled = !isBusy && memberEmailInput.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = studioTheme.accent,
                                contentColor = studioTheme.onAccent
                            ),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("grant_member_access_button")
                        ) {
                            Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("إضافة للفريق (كمصور)", "Add to team (as photographer)"), fontWeight = FontWeight.Bold)
                        }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        if (!shareStudioText(context, AppInviteText.build())) {
                            onFeedback(AppLocalization.tr("تعذر فتح نافذة المشاركة", "Unable to open share dialog"))
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("share_app_button")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("ابعت لينك التطبيق (أندرويد وآيفون)", "Send the app link (Android and iPhone)"), fontWeight = FontWeight.Bold)
                }
            }

            if (studioMembers.isNotEmpty()) {
                item {
                    StudioSectionHeader(
                        title = tr("الحسابات المصرح لها (${studioMembers.size})", "Authorized Accounts (${studioMembers.size})"),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(studioMembers, key = { it.memberEmail.ifBlank { it.id } }) { member ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = member.label.ifBlank { member.memberEmail },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (member.label.isNotBlank()) {
                                    Text(
                                        text = member.memberEmail,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                val memberRole = StudioRole.fromStored(member.role)
                                AssistChip(
                                    onClick = { pendingRoleMember = member },
                                    label = {
                                        Text(
                                            text = tr("الدور: ", "Role: ") + memberRole.label(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = tr("تغيير الدور", "Change role"),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    modifier = Modifier.testTag("member_role_${member.memberEmail}")
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (member.active) tr("الحساب شغال", "Account active")
                                        else tr("الحساب موقوف", "Account suspended"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (member.active) MaterialTheme.colorScheme.onSurfaceVariant else crimson,
                                        fontWeight = if (member.active) FontWeight.Normal else FontWeight.Bold,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = member.active,
                                        onCheckedChange = { onSetMemberActive(member.memberEmail, it) },
                                        enabled = !isBusy,
                                        modifier = Modifier.testTag("member_active_${member.memberEmail}")
                                    )
                                }
                            }
                            IconButton(
                                onClick = { shareStudioText(context, AppInviteText.build(member.memberEmail)) },
                                modifier = Modifier.testTag("share_app_${member.memberEmail}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Share,
                                    contentDescription = tr("ابعتله لينك التطبيق", "Send them the app link"),
                                    tint = studioTheme.accent
                                )
                            }
                            IconButton(
                                onClick = { pendingRevokeEmail = member.memberEmail },
                                modifier = Modifier.testTag("revoke_member_${member.memberEmail}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = tr("إلغاء الصلاحية", "Revoke access"),
                                    tint = crimson
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRoleMember?.let { member ->
        val currentRole = StudioRole.fromStored(member.role)
        AlertDialog(
            onDismissRequest = { pendingRoleMember = null },
            title = { Text(tr("دور ", "Role for ") + member.label.ifBlank { member.memberEmail }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioRole.assignable.forEach { option ->
                        val selected = option == currentRole
                        Surface(
                            onClick = {
                                pendingRoleMember = null
                                if (!selected) onChangeMemberRole(member.memberEmail, option)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) emerald.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) emerald.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("role_option_${option.raw}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = option.label() + if (selected) " ✓" else "",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = option.description(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingRoleMember = null }) { Text(tr("إغلاق", "Close")) }
            }
        )
    }

    pendingRevokeEmail?.let { targetEmail ->
        AlertDialog(
            onDismissRequest = { pendingRevokeEmail = null },
            title = { Text(tr("سحب صلاحية الحساب", "Revoke Account Access")) },
            text = {
                Text(
                    tr(
                        "هل تريد إلغاء وصول حساب $targetEmail لبيانات الاستوديو؟ سيتم إيقاف صلاحيته في السحابة فوراً.",
                        "Revoke studio data access for $targetEmail? Their cloud permissions will stop immediately."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRevokeEmail = null
                        onRevokeMemberAccess(targetEmail)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("إلغاء الصلاحية", "Revoke Access"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRevokeEmail = null }) { Text(tr("تراجع", "Cancel")) }
            }
        )
    }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text(tr("مغادرة الاستوديو المشترك", "Leave Shared Studio")) },
            text = { Text(tr("سيعود التطبيق لعرض بيانات حسابك الشخصي فقط.", "The app will return to displaying only your personal account data.")) },
            confirmButton = {
                Button(
                    onClick = {
                        showLeaveConfirm = false
                        onLeaveSharedWorkspace()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("مغادرة الآن", "Leave Now"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) { Text(tr("تراجع", "Cancel")) }
            }
        )
    }

    if (showBroadcastDialog) {
        AlertDialog(
            onDismissRequest = { showBroadcastDialog = false },
            title = {
                Text(
                    tr(
                        "إرسال إشعار تحديث للإصدارات الأقدم",
                        "Send Update Notification to Older Versions"
                    )
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = tr(
                            "سيصل إشعار فوري + نافذة تحديث لكل هاتف يعمل على إصدار أقدم من v$broadcastVersionName (بناء #$broadcastVersionCodeText) لتحميل التحديث بضغطة واحدة.",
                            "Every phone running an older version than v$broadcastVersionName (build #$broadcastVersionCodeText) will receive an instant notification & update popup."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = broadcastNotes,
                        onValueChange = { broadcastNotes = it.take(400) },
                        label = { Text(tr("رسالة الإشعار للأجهزة الأقدم", "Notification message for older devices")) },
                        minLines = 2,
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("broadcast_notes_input")
                    )
                    TextButton(
                        onClick = { showAdvancedBroadcastFields = !showAdvancedBroadcastFields },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (showAdvancedBroadcastFields) {
                                Icons.Outlined.ExpandLess
                            } else {
                                Icons.Outlined.ExpandMore
                            },
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr(
                                "خيارات متقدمة (رقم الإصدار ورابط الـ APK)",
                                "Advanced (Version & APK Link)"
                            ),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (showAdvancedBroadcastFields) {
                        OutlinedTextField(
                            value = broadcastVersionName,
                            onValueChange = { broadcastVersionName = it.take(30) },
                            label = { Text(tr("رقم الإصدار (مثال: 2.0.58)", "Version Name (e.g. 2.0.58)")) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = broadcastVersionCodeText,
                            onValueChange = { broadcastVersionCodeText = it.filter { ch -> ch.isDigit() }.take(7) },
                            label = { Text(tr("رقم البناء (Version Code)", "Build Version Code")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("broadcast_version_code_input")
                        )
                        OutlinedTextField(
                            value = broadcastApkUrl,
                            onValueChange = { broadcastApkUrl = it.take(500) },
                            label = { Text(tr("رابط ملف الـ APK الرسمي (GitHub Releases)", "Official APK URL (GitHub Releases)")) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                val parsedCode = broadcastVersionCodeText.toIntOrNull()?.coerceIn(1, 1_000_000)
                Button(
                    onClick = {
                        val effectiveCode = parsedCode ?: BuildConfig.VERSION_CODE
                        val effectiveUrl = broadcastApkUrl.trim().ifBlank { AppUpdateManager.DEFAULT_LATEST_APK_URL }
                        onBroadcastAppUpdate(
                            broadcastVersionName,
                            effectiveCode,
                            effectiveUrl,
                            broadcastNotes
                        ) {
                            showBroadcastDialog = false
                        }
                    },
                    enabled = parsedCode != null && !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = studioTheme.accent,
                        contentColor = studioTheme.onAccent
                    ),
                    modifier = Modifier.testTag("confirm_broadcast_update_button")
                ) {
                    Text(tr("إرسال الإشعار الآن", "Send Alert Now"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBroadcastDialog = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}

private fun formatDeviceTimestamp(millis: Long): String {
    if (millis <= 0L) return AppLocalization.tr("الآن", "Just now")
    val diffMinutes = ((System.currentTimeMillis() - millis) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMinutes < 2L -> AppLocalization.tr("متصل الآن", "Active now")
        diffMinutes < 60L -> AppLocalization.tr("منذ $diffMinutes د", "${diffMinutes}m ago")
        diffMinutes < 24L * 60L -> AppLocalization.tr("منذ ${diffMinutes / 60L} س", "${diffMinutes / 60L}h ago")
        else -> SimpleDateFormat("dd/MM hh:mm a", Locale.US).format(Date(millis))
    }
}
