package com.example.ui.screens

import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AssistChip
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.sync.SheetSyncResult
import com.example.ui.components.PersonBadge
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.TeamPeopleCard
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
    var newMemberRole by rememberSaveable { mutableStateOf(StudioRole.PHOTOGRAPHER) }
    // A waiting update must not be hidden
    var showAdvanced by rememberSaveable { mutableStateOf(appUpdateState.availableUpdate != null) }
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
        item { SubScreenTopBar(title = tr("الفريق والصلاحيات", "Team and access"), onBack = onBack) }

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

        // Adding people and choosing what each one sees (owner only)
        if (!isSharedWorkspace) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = tr("إضافة حد للفريق", "Add someone to the team"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = memberLabelInput,
                            onValueChange = { memberLabelInput = it.take(80) },
                            label = { Text(tr("الاسم", "Name")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("member_label_input")
                        )
                        OutlinedTextField(
                            value = memberEmailInput,
                            onValueChange = { memberEmailInput = it.take(160) },
                            label = { Text(tr("حساب Gmail", "Gmail account")) },
                            placeholder = { Text("example@gmail.com") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("member_email_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StudioRole.assignable.sortedByDescending { it == StudioRole.PHOTOGRAPHER }.forEach { option ->
                                FilterChip(
                                    selected = newMemberRole == option,
                                    onClick = { newMemberRole = option },
                                    label = { Text(option.label(), fontWeight = FontWeight.Bold) },
                                    modifier = Modifier.testTag("new_member_role_${option.raw}")
                                )
                            }
                        }
                        Text(
                            text = newMemberRole.description(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = {
                                val email = memberEmailInput.trim()
                                val role = newMemberRole
                                onGrantMemberAccess(email, memberLabelInput) {
                                    // Everyone joins as a photographer first, so a failure leaves the smaller access
                                    if (role != StudioRole.PHOTOGRAPHER) onChangeMemberRole(email, role)
                                    memberEmailInput = ""
                                    memberLabelInput = ""
                                    newMemberRole = StudioRole.PHOTOGRAPHER
                                }
                            },
                            enabled = !isBusy && memberEmailInput.isNotBlank(),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = studioTheme.accent,
                                contentColor = studioTheme.onAccent
                            ),
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("grant_member_access_button")
                        ) {
                            Icon(Icons.Outlined.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("ضيف للفريق", "Add to the team"), fontWeight = FontWeight.Bold)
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
                        title = tr("أعضاء الفريق (${studioMembers.size})", "Team members (${studioMembers.size})"),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(studioMembers, key = { it.memberEmail.ifBlank { it.id } }) { member ->
                    val memberName = member.label.ifBlank { member.memberEmail.substringBefore("@") }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(13.dp),
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                PersonBadge(memberName, online = false)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = memberName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = member.memberEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (member.active) tr("الحساب شغال", "Account active")
                                        else tr("الحساب موقوف", "Account suspended"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (member.active) emerald else crimson,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Switch(
                                    checked = member.active,
                                    onCheckedChange = { onSetMemberActive(member.memberEmail, it) },
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("member_active_${member.memberEmail}")
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                                AssistChip(
                                    onClick = { pendingRoleMember = member },
                                    label = {
                                        Text(
                                            text = tr("الدور: ", "Role: ") + StudioRole.fromStored(member.role).label(),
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
                                Spacer(modifier = Modifier.weight(1f))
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

        // Everyone in the studio and their phones
        item {
            TeamPeopleCard(
                connectedDevices = connectedDevices,
                members = studioMembers,
                bookings = bookings,
                localDeviceId = localDeviceId,
                localMemberName = localMemberName,
                localUserEmail = userEmail.orEmpty(),
                localDeviceModelName = localDeviceName,
                clockMillis = clockMillis,
                connectionPaused = cloudLocationRulesPending,
                connectionProblem = livePresenceError,
                latestVersionCode = latestKnownCode,
                onOpenBooking = { onOpenBooking(it.id) },
                onRefresh = onPingLiveTeam,
                onRemoveDevice = if (isSharedWorkspace) null else onRemoveConnectedDevice
            )
        }

        item {
            Surface(
                onClick = { showAdvanced = !showAdvanced },
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().testTag("team_advanced_toggle")
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("إعدادات متقدمة", "Advanced settings"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (outdatedDevicesCount > 0 && !isSharedWorkspace) {
                                tr("تحديث التطبيق والإضافة بكود. أجهزة محتاجة تحديث: $outdatedDevicesCount", "App updates and adding with a code. Phones that need the update: $outdatedDevicesCount")
                            } else {
                                tr("تحديث التطبيق والبيانات، والإضافة بكود", "App and data updates, and adding with a code")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.rotate(if (showAdvanced) 180f else 0f)
                    )
                }
            }
        }

        if (showAdvanced) {
        // Card 0: Unified Real-Time Sync + Unified App Update Control Center
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("تحديث التطبيق والبيانات", "App and data updates"))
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
                                        text = tr("نسخة التطبيق على الموبايل ده", "App version on this phone"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = tr(
                                            "${BuildConfig.VERSION_NAME}",
                                            "${BuildConfig.VERSION_NAME}"
                                        ),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        val lastSyncAt = workspaceSyncState?.lastSyncAtMillis ?: 0L
                        val lastSyncBy = workspaceSyncState?.triggeredByDeviceName.orEmpty()
                        Text(
                            text = if (lastSyncAt > 0L) {
                                val formatted = formatDeviceTimestamp(lastSyncAt)
                                if (lastSyncBy.isNotBlank()) {
                                    tr(
                                        "آخر تحديث للبيانات $formatted من $lastSyncBy",
                                        "Last unified update: $formatted (via $lastSyncBy)"
                                    )
                                } else {
                                    tr("آخر تحديث للبيانات $formatted", "Last unified update: $formatted")
                                }
                            } else {
                                tr(
                                    "أي تعديل بيوصل لكل الموبايلات لوحده. لو حاجة اتأخرت، دوس «حدّث البيانات».",
                                    "Every change reaches all phones by itself. If something is late, tap Refresh data."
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
                                    text = tr("حدّث البيانات", "Refresh data"),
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
                                    text = tr("نسخة جديدة؟", "New version?"),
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
                                            "فيه نسخة جديدة: ${available.versionName}",
                                            "New version: ${available.versionName}"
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
                                                    "جهاز واحد لسه على نسخة قديمة",
                                                    "1 connected device is on an older version than yours (v${BuildConfig.VERSION_NAME})"
                                                )
                                            } else {
                                                tr(
                                                    "$outdatedDevicesCount أجهزة لسه على نسخة قديمة",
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
                                            "ابعت تنبيه بالتحديث ($outdatedDevicesCount)",
                                            "Notify Older Devices of Update ($outdatedDevicesCount)"
                                        )
                                    } else {
                                        tr(
                                            "ابعت تنبيه بالتحديث",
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

        // Card 1: Instant Access Code via Google Sheets (works immediately with zero Firebase edits)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("الإضافة بكود", "Add with a code"))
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
                                text = tr("ابعت كود بدل ما تكتب الإيميل", "Send a code instead of typing the email"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    Text(
                        text = tr(
                            "الدخول على الموبايل التاني بيبقى بحساب Gmail بتاع صاحبه، وبعدها يتلصق الكود هنا. الدور بيبدأ مصور، وتقدر تغيّره من أعضاء الفريق.",
                            "Sign in on the other phone with its own Gmail account, then paste the access code. They join as a photographer; change their role under team members."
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
                                        "الكود لسه بيتجهز.",
                                        "The code is being prepared."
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
                                            tr("جهّز الكود دلوقتي", "Prepare the code now")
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
                        text = tr("وصلك كود على الموبايل ده؟", "Received an access code on this phone?"),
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
                        Text(tr("ادخل الاستوديو", "Join the studio"), fontWeight = FontWeight.Bold)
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
