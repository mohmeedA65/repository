package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.BuildConfig
import com.example.data.LocalStudioPermissions
import com.example.data.Booking
import com.example.data.ClientCrmAggregator
import com.example.data.ClientProfileSummary
import com.example.data.ConnectedDevice
import com.example.data.StudioExpense
import com.example.data.StudioMember
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.data.WorkspaceSyncState
import com.example.location.GeofenceRuntimeSnapshot
import com.example.receipt.ReceiptGenerator
import com.example.sync.SheetSyncResult
import com.example.ui.StudioKpis
import com.example.ui.components.LiveConnectedTeamCard
import com.example.ui.components.StudioDesignTokens
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.widget.WidgetBackgroundRefreshScheduler

enum class SettingsSection {
    HUB,
    CLIENTS,
    ANALYTICS,
    APPEARANCE,
    PACKAGES,
    BRANDING,
    TEAM_ACCESS,
    SHEETS,
    NOTIFICATIONS_ACCOUNT
}

@Composable
fun StudioManagementScreen(
    bookings: List<Booking>,
    expenses: List<StudioExpense>,
    packagesState: UiState<List<StudioPackage>>,
    profile: StudioProfile,
    kpis: StudioKpis,
    userEmail: String?,
    precomputedClients: List<ClientProfileSummary>? = null,
    isTabActive: Boolean = true,
    isTabActiveProvider: (() -> Boolean)? = null,
    clockMillis: Long = System.currentTimeMillis(),
    hasNotificationPermission: Boolean,
    isSyncingSheets: Boolean,
    sheetsTestResult: SheetSyncResult?,
    accessCodeStatus: SheetSyncResult? = null,
    studioMembers: List<StudioMember> = emptyList(),
    connectedDevices: List<ConnectedDevice> = emptyList(),
    localDeviceId: String = "",
    localDeviceName: String = "",
    workspaceSyncState: WorkspaceSyncState? = null,
    appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    isSharedWorkspace: Boolean = false,
    sharedOwnerEmail: String? = null,
    sharedStudioName: String? = null,
    isSaving: Boolean = false,
    themeStyle: AppThemeStyle = AppThemeStyle.OBSIDIAN_GOLD,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    onThemeStyleChange: (AppThemeStyle) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.ARABIC,
    onLanguageChange: (AppLanguage) -> Unit = {},
    requestedSection: SettingsSection? = null,
    crewAssignmentsByBooking: Map<String, List<com.example.data.CrewAssignment>> = emptyMap(),
    autoOpenAddExpense: Boolean = false,
    onConsumeNavigationRequest: () -> Unit = {},
    onBookingClick: (String) -> Unit = {},
    onCreateBookingForClient: (String, String) -> Unit = { _, _ -> },
    onSaveExpense: (StudioExpense) -> Unit = {},
    onDeleteExpense: (StudioExpense) -> Unit = {},
    onMarkPhotographerPaid: (List<String>, String, Boolean) -> Unit = { _, _, _ -> },
    onFeedback: (String) -> Unit = {},
    onSavePackage: (StudioPackage) -> Unit,
    onDeletePackage: (String) -> Unit,
    onAddStarterPackages: () -> Unit,
    onSaveProfile: (StudioProfile) -> Unit,
    onSaveAndTestGoogleSheets: (String, String) -> Unit,
    onSyncPendingNow: () -> Unit,
    onApplyAccessCode: (String, () -> Unit) -> Unit = { _, _ -> },
    onGrantMemberAccess: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onRevokeMemberAccess: (String) -> Unit = {},
    onChangeMemberRole: (String, com.example.data.StudioRole) -> Unit = { _, _ -> },
    onSetMemberActive: (String, Boolean) -> Unit = { _, _ -> },
    onLeaveSharedWorkspace: () -> Unit = {},
    onTriggerUnifiedSync: () -> Unit = {},
    onCheckAppUpdate: () -> Unit = {},
    onDownloadAndInstallUpdate: () -> Unit = {},
    onBroadcastAppUpdate: (String, Int, String, String, () -> Unit) -> Unit = { _, _, _, _, _ -> },
    onRemoveConnectedDevice: (String) -> Unit = {},
    onEnsureTeamLinkToken: () -> Unit = {},
    isLocationAutoTrackingEnabled: Boolean = true,
    deviceMemberName: String = "",
    hasForegroundLocationPermission: Boolean = false,
    hasBackgroundLocationPermission: Boolean = false,
    isDeviceLocationEnabled: Boolean = true,
    geofenceRuntime: GeofenceRuntimeSnapshot = GeofenceRuntimeSnapshot(),
    cloudLocationRulesPending: Boolean = false,
    livePresenceError: String? = null,
    onToggleLocationAutoTracking: (Boolean) -> Unit = {},
    onSaveDeviceMemberName: (String) -> Unit = {},
    onRequestLocationPermissions: () -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    onSendTestNotification: () -> Unit,
    onSignOut: () -> Unit,
    onRetryCloudSync: () -> Unit = {},
    onPingLiveTeam: () -> Unit = onRetryCloudSync,
    modifier: Modifier = Modifier
) {
    var activeSection by rememberSaveable { mutableStateOf(SettingsSection.HUB) }
    var pendingAutoOpenExpense by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(requestedSection, autoOpenAddExpense) {
        if (requestedSection != null) {
            activeSection = requestedSection
            if (autoOpenAddExpense) {
                pendingAutoOpenExpense = true
            }
            onConsumeNavigationRequest()
        }
    }

    val resolvedTabActiveProvider = isTabActiveProvider ?: { isTabActive }
    ScopedTabBackHandler(
        isTabActiveProvider = resolvedTabActiveProvider,
        hasBackTarget = activeSection != SettingsSection.HUB,
        onBack = { activeSection = SettingsSection.HUB }
    )

    val packages = (packagesState as? UiState.Success)?.data.orEmpty()
    val currency = profile.currency.ifBlank { "ج.م" }
    val allClients = precomputedClients ?: remember(bookings) { ClientCrmAggregator.aggregateClients(bookings) }
    val clientsCount = allClients.size
    val vipClientsCount = remember(allClients) { allClients.count { it.isVip } }
    val outdatedDevicesCount = remember(connectedDevices, localDeviceId, appUpdateState.availableUpdate, workspaceSyncState) {
        val refCode = maxOf(
            BuildConfig.VERSION_CODE,
            appUpdateState.availableUpdate?.versionCode ?: 0,
            workspaceSyncState?.latestAppVersionCode ?: 0
        )
        AppUpdateManager.countOutdatedConnectedDevices(
            devices = connectedDevices,
            localDeviceId = localDeviceId,
            referenceVersionCode = refCode
        )
    }

    val permissions = LocalStudioPermissions.current
    val allowedSection = when (activeSection) {
        SettingsSection.CLIENTS -> permissions.canSeeClientsDirectory
        SettingsSection.ANALYTICS -> permissions.canSeeProfitAndExpenses
        SettingsSection.PACKAGES, SettingsSection.BRANDING, SettingsSection.SHEETS -> permissions.canEditStudioSettings
        else -> true
    }
    AnimatedContent(
        targetState = if (allowedSection) activeSection else SettingsSection.HUB,
        transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(80)) },
        label = "management_section_transition"
    ) { section ->
        when (section) {
            SettingsSection.HUB -> {
                SettingsHubList(
                    profile = profile,
                    themeStyle = themeStyle,
                    themeMode = themeMode,
                    appLanguage = appLanguage,
                    onLanguageChange = onLanguageChange,
                    packagesCount = packages.size,
                    clientsCount = clientsCount,
                    vipClientsCount = vipClientsCount,
                    expensesCount = expenses.size,
                    kpis = kpis,
                    currency = currency,
                    hasNotificationPermission = hasNotificationPermission,
                    userEmail = userEmail,
                    studioMembersCount = studioMembers.size,
                    connectedDevicesCount = connectedDevices.size,
                    outdatedDevicesCount = outdatedDevicesCount,
                    hasAvailableUpdate = appUpdateState.availableUpdate != null,
                    isSharedWorkspace = isSharedWorkspace,
                    sharedOwnerEmail = sharedOwnerEmail,
                    bookings = bookings,
                    connectedDevices = connectedDevices,
                    localDeviceId = localDeviceId,
                    localMemberName = deviceMemberName,
                    localDeviceName = localDeviceName,
                    cloudLocationRulesPending = cloudLocationRulesPending,
                    livePresenceError = livePresenceError,
                    clockMillis = clockMillis,
                    onOpenBooking = { booking -> onBookingClick(booking.id) },
                    onRetryCloudSync = onRetryCloudSync,
                    onPingLiveTeam = onPingLiveTeam,
                    onSelectSection = { activeSection = it },
                    modifier = modifier
                )
            }

            SettingsSection.APPEARANCE -> {
                AppearanceThemeSubScreen(
                    profile = profile,
                    themeStyle = themeStyle,
                    themeMode = themeMode,
                    onThemeStyleChange = onThemeStyleChange,
                    onThemeModeChange = onThemeModeChange,
                    appLanguage = appLanguage,
                    onLanguageChange = onLanguageChange,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.CLIENTS -> {
                ClientsCrmSubScreen(
                    allClients = allClients,
                    profile = profile,
                    isTabActive = isTabActive,
                    isTabActiveProvider = resolvedTabActiveProvider,
                    onBookingClick = onBookingClick,
                    onCreateBookingForClient = onCreateBookingForClient,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.ANALYTICS -> {
                AnalyticsExpensesSubScreen(
                    bookings = bookings,
                    expenses = expenses,
                    profile = profile,
                    clockMillis = clockMillis,
                    crewAssignmentsByBooking = crewAssignmentsByBooking,
                    autoOpenAddExpense = pendingAutoOpenExpense,
                    onConsumeAutoOpenExpense = { pendingAutoOpenExpense = false },
                    onSaveExpense = onSaveExpense,
                    onDeleteExpense = onDeleteExpense,
                    onMarkPhotographerPaid = onMarkPhotographerPaid,
                    onFeedback = onFeedback,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.PACKAGES -> {
                PackagesSubScreen(
                    packages = packages,
                    currency = currency,
                    isSaving = isSaving,
                    onSavePackage = onSavePackage,
                    onDeletePackage = onDeletePackage,
                    onAddStarterPackages = onAddStarterPackages,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.BRANDING -> {
                BrandingReceiptSubScreen(
                    profile = profile,
                    onSaveProfile = onSaveProfile,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.TEAM_ACCESS -> {
                TeamAccessSubScreen(
                    profile = profile,
                    userEmail = userEmail,
                    studioMembers = studioMembers,
                    isSharedWorkspace = isSharedWorkspace,
                    sharedOwnerEmail = sharedOwnerEmail,
                    sharedStudioName = sharedStudioName,
                    isBusy = isSaving || isSyncingSheets,
                    accessCodeStatus = accessCodeStatus,
                    connectedDevices = connectedDevices,
                    localDeviceId = localDeviceId,
                    workspaceSyncState = workspaceSyncState,
                    appUpdateState = appUpdateState,
                    onTriggerUnifiedSync = onTriggerUnifiedSync,
                    onCheckAppUpdate = onCheckAppUpdate,
                    onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
                    onBroadcastAppUpdate = onBroadcastAppUpdate,
                    onRemoveConnectedDevice = onRemoveConnectedDevice,
                    onApplyAccessCode = onApplyAccessCode,
                    onGrantMemberAccess = onGrantMemberAccess,
                    onRevokeMemberAccess = onRevokeMemberAccess,
                    onChangeMemberRole = onChangeMemberRole,
                    onSetMemberActive = onSetMemberActive,
                    onLeaveSharedWorkspace = {
                        onLeaveSharedWorkspace()
                        activeSection = SettingsSection.HUB
                    },
                    onEnsureTeamLinkToken = onEnsureTeamLinkToken,
                    bookings = bookings,
                    localMemberName = deviceMemberName,
                    localDeviceName = localDeviceName,
                    clockMillis = clockMillis,
                    cloudLocationRulesPending = cloudLocationRulesPending,
                    livePresenceError = livePresenceError,
                    onOpenBooking = onBookingClick,
                    onRetryCloudSync = onRetryCloudSync,
                    onPingLiveTeam = onPingLiveTeam,
                    onOpenSheetsSettings = { activeSection = SettingsSection.SHEETS },
                    onFeedback = onFeedback,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.SHEETS -> {
                GoogleSheetsSubScreen(
                    profile = profile,
                    pendingSyncCount = kpis.pendingSheetsSyncCount,
                    isSyncingSheets = isSyncingSheets,
                    sheetsTestResult = sheetsTestResult,
                    onSaveAndTest = onSaveAndTestGoogleSheets,
                    onSyncNow = onSyncPendingNow,
                    onFeedback = onFeedback,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.NOTIFICATIONS_ACCOUNT -> {
                NotificationsAccountSubScreen(
                    userEmail = userEmail,
                    hasNotificationPermission = hasNotificationPermission,
                    studioName = profile.studioName,
                    isLocationAutoTrackingEnabled = isLocationAutoTrackingEnabled,
                    deviceMemberName = deviceMemberName,
                    hasForegroundLocationPermission = hasForegroundLocationPermission,
                    hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                    isDeviceLocationEnabled = isDeviceLocationEnabled,
                    geofenceRuntime = geofenceRuntime,
                    cloudLocationRulesPending = cloudLocationRulesPending,
                    onToggleLocationAutoTracking = onToggleLocationAutoTracking,
                    onSaveDeviceMemberName = onSaveDeviceMemberName,
                    onRequestLocationPermissions = onRequestLocationPermissions,
                    onOpenLocationSettings = onOpenLocationSettings,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onSendTestNotification = onSendTestNotification,
                    onSignOut = onSignOut,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }
        }
    }
}

@Composable
internal fun ScopedTabBackHandler(
    isTabActiveProvider: () -> Boolean,
    hasBackTarget: Boolean,
    onBack: () -> Unit
) {
    BackHandler(enabled = hasBackTarget && isTabActiveProvider(), onBack = onBack)
}

@Composable
private fun SettingsHubList(
    profile: StudioProfile,
    themeStyle: AppThemeStyle,
    themeMode: AppThemeMode,
    appLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    packagesCount: Int,
    clientsCount: Int,
    vipClientsCount: Int,
    expensesCount: Int,
    kpis: StudioKpis,
    currency: String,
    hasNotificationPermission: Boolean,
    userEmail: String?,
    studioMembersCount: Int,
    connectedDevicesCount: Int = 0,
    outdatedDevicesCount: Int = 0,
    hasAvailableUpdate: Boolean = false,
    isSharedWorkspace: Boolean,
    sharedOwnerEmail: String? = null,
    bookings: List<Booking> = emptyList(),
    connectedDevices: List<ConnectedDevice> = emptyList(),
    localDeviceId: String = "",
    localMemberName: String = "",
    localDeviceName: String = "",
    cloudLocationRulesPending: Boolean = false,
    livePresenceError: String? = null,
    clockMillis: Long = System.currentTimeMillis(),
    onOpenBooking: (Booking) -> Unit = {},
    onRetryCloudSync: () -> Unit = {},
    onPingLiveTeam: () -> Unit = onRetryCloudSync,
    onSelectSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier
) {
    val permissions = LocalStudioPermissions.current
    val context = LocalContext.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val indigo = semanticIndigoColor()
    val studioTheme = LocalStudioTheme.current
    val studioAccent = studioTheme.accent
    var ignoringBatteryOpt by remember {
        mutableStateOf(WidgetBackgroundRefreshScheduler.isIgnoringBatteryOptimizations(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        ignoringBatteryOpt = WidgetBackgroundRefreshScheduler.isIgnoringBatteryOptimizations(context)
    }

    val crmStat = if (vipClientsCount > 0) {
        tr("$clientsCount عميل • $vipClientsCount VIP", "$clientsCount clients • $vipClientsCount VIP")
    } else {
        tr("$clientsCount عميل مسجل", "$clientsCount clients")
    }
    val profitStat = ReceiptGenerator.formatMoney(kpis.realNetProfit, currency)
    val packagesStat = if (packagesCount > 0) {
        tr("$packagesCount باقة جاهزة", "$packagesCount packages")
    } else {
        tr("أضف باقاتك", "Add packages")
    }
    val brandingStat = profile.receiptThemeEnum().displayLabel(appLanguage)
    val teamSubtitle = when {
        hasAvailableUpdate -> tr(
            "تحديث موحّد جديد متاح للتطبيق! • $connectedDevicesCount جهاز متصل",
            "New unified app update ready! • $connectedDevicesCount device(s)"
        )
        !isSharedWorkspace && outdatedDevicesCount > 0 -> tr(
            "$outdatedDevicesCount جهاز بإصدار أقدم • اضغط لإرسال إشعار تحديث 🔔",
            "$outdatedDevicesCount older device(s) • Tap to send update alert 🔔"
        )
        isSharedWorkspace -> tr("متصل باستوديو مشترك ومزامنة موحّدة ✓", "Connected to shared studio & unified sync ✓")
        connectedDevicesCount > 1 -> tr(
            "$connectedDevicesCount أجهزة متصلة بمزامنة موحّدة ✓",
            "$connectedDevicesCount connected devices on unified sync ✓"
        )
        studioMembersCount > 0 -> tr(
            "$studioMembersCount حساب مصرح له • مزامنة وتحديث موحّد",
            "$studioMembersCount authorized accounts • unified sync & updates"
        )
        else -> tr(
            "ربط الأجهزة، التحديث الموحّد، وفحص إصدار التطبيق",
            "Link devices, unified sync & app updates"
        )
    }
    val sheetsLabel = when {
        profile.googleSheetsUrl.isBlank() -> tr("الشيت غير مربوط", "Sheets unlinked")
        kpis.pendingSheetsSyncCount > 0 -> tr("${kpis.pendingSheetsSyncCount} بانتظار الرفع", "${kpis.pendingSheetsSyncCount} pending")
        else -> tr("الشيت متزامن ✓", "Sheets synced ✓")
    }
    val bgLabel = if (ignoringBatteryOpt) {
        tr("الخلفية والويدجت مفعّلة ✓", "Background active ✓")
    } else {
        tr("اضغط للسماح بالخلفية", "Tap to allow background")
    }
    val syncAndBgSummary = "$sheetsLabel • $bgLabel"
    val notifSummary = if (hasNotificationPermission) {
        tr(
            "التنبيهات مفعّلة ✓ • ${userEmail ?: "حساب Google"}",
            "Reminders enabled ✓ • ${userEmail ?: "Google Account"}"
        )
    } else {
        tr("إذن الإشعارات غير مفعّل • اضغط للتفعيل", "Notification permission disabled • Tap to enable")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Clean Studio Header + Compact AR/EN Language Toggle Pill
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = tr("مركز الاستوديو", "Studio Hub"),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = profile.studioName.ifBlank { tr("استوديو فاروق", "Farouk Studio") },
                        style = MaterialTheme.typography.bodySmall,
                        color = studioAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                // Compact inline AR/EN toggle (eliminates duplicate full card while keeping 1-tap switching)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = StudioDesignTokens.CardBorderAlpha)),
                    modifier = Modifier.testTag("settings_hub_language_card")
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = appLanguage == lang
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) studioAccent else Color.Transparent)
                                    .clickable { onLanguageChange(lang) }
                                    .testTag("hub_language_${lang.code}")
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (lang == AppLanguage.ARABIC) "عربي" else "EN",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) studioTheme.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        // Connected Studio Devices & Live Photographers Attendance
        if (permissions.canSeeClientsDirectory || permissions.canEditStudioSettings) item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioSectionHeader(title = tr("أدوات العمل اليومية", "Studio Workspace"))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (permissions.canSeeClientsDirectory) WorkspaceGridTile(
                        icon = Icons.Outlined.PeopleOutline,
                        iconTint = indigo,
                        title = tr("دليل العملاء", "Clients CRM"),
                        statText = crmStat,
                        tag = "settings_hub_clients",
                        onClick = { onSelectSection(SettingsSection.CLIENTS) },
                        modifier = Modifier.weight(1f)
                    )
                    if (permissions.canSeeProfitAndExpenses) WorkspaceGridTile(
                        icon = Icons.Outlined.BarChart,
                        iconTint = emerald,
                        title = tr("التقارير والأرباح", "Analytics"),
                        statText = profitStat,
                        subtitleHint = if (expensesCount > 0) tr("$expensesCount مصروف", "$expensesCount expenses") else tr("صافي الربح", "Net profit"),
                        tag = "settings_hub_analytics",
                        onClick = { onSelectSection(SettingsSection.ANALYTICS) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (permissions.canEditStudioSettings) WorkspaceGridTile(
                        icon = Icons.Outlined.CameraAlt,
                        iconTint = studioAccent,
                        title = tr("باقات التصوير", "Packages"),
                        statText = packagesStat,
                        tag = "settings_hub_packages",
                        onClick = { onSelectSection(SettingsSection.PACKAGES) },
                        modifier = Modifier.weight(1f)
                    )
                    if (permissions.canEditStudioSettings) WorkspaceGridTile(
                        icon = Icons.Outlined.Storefront,
                        iconTint = studioAccent,
                        title = tr("هوية الإيصال", "Receipt Brand"),
                        statText = brandingStat,
                        tag = "settings_hub_branding",
                        onClick = { onSelectSection(SettingsSection.BRANDING) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Section 2: 4 Consolidated System & App Settings (Zero Scattering)
        item(key = "management_live_team_devices", contentType = "team_devices") {
            LiveConnectedTeamCard(
                connectedDevices = connectedDevices,
                bookings = bookings,
                localDeviceId = localDeviceId,
                localMemberName = localMemberName,
                cloudLocationRulesPending = cloudLocationRulesPending,
                clockMillis = clockMillis,
                localUserEmail = userEmail.orEmpty(),
                localDeviceModelName = localDeviceName,
                isSharedWorkspace = isSharedWorkspace,
                sharedOwnerEmail = sharedOwnerEmail,
                livePresenceError = livePresenceError,
                onOpenBooking = onOpenBooking,
                onOpenTeamDevices = { onSelectSection(SettingsSection.TEAM_ACCESS) },
                onRetryCloudSync = onRetryCloudSync,
                onPingLiveTeam = onPingLiveTeam
            )
        }

        // Section 1: 2x2 Quick Studio Workspace Grid (Daily Business Tools), filtered by role
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("إعدادات التطبيق والنظام", "App & System Settings"))
                SettingsHubGroupCard {
                    SettingsHubRow(
                        icon = Icons.Outlined.Palette,
                        iconTint = studioAccent,
                        title = tr("المظهر والثيم واللغة", "Theme, Appearance & Language"),
                        subtitle = "${themeStyle.displayName(appLanguage)} • ${themeMode.displayLabel(appLanguage)}",
                        tag = "settings_hub_appearance",
                        onClick = { onSelectSection(SettingsSection.APPEARANCE) }
                    )
                    if (permissions.canEditStudioSettings) SettingsHubDivider()
                    if (permissions.canEditStudioSettings) SettingsHubRow(
                        icon = Icons.Outlined.CloudSync,
                        iconTint = if (!ignoringBatteryOpt || kpis.pendingSheetsSyncCount > 0) amber else emerald,
                        title = tr("المزامنة والخلفية والويدجت", "Sync, Background & Widget"),
                        subtitle = syncAndBgSummary,
                        tag = "settings_hub_sheets",
                        onClick = { onSelectSection(SettingsSection.SHEETS) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.GroupAdd,
                        iconTint = when {
                            hasAvailableUpdate || (!isSharedWorkspace && outdatedDevicesCount > 0) -> amber
                            isSharedWorkspace || studioMembersCount > 0 -> emerald
                            else -> indigo
                        },
                        title = tr("صلاحيات الأجهزة والفريق", "Devices & Team Access"),
                        subtitle = teamSubtitle,
                        tag = "settings_hub_team_access",
                        onClick = { onSelectSection(SettingsSection.TEAM_ACCESS) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.NotificationsActive,
                        iconTint = if (hasNotificationPermission) emerald else amber,
                        title = tr("الإشعارات والحساب", "Notifications & Account"),
                        subtitle = notifSummary,
                        tag = "settings_hub_notifications",
                        onClick = { onSelectSection(SettingsSection.NOTIFICATIONS_ACCOUNT) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkspaceGridTile(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    statText: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleHint: String? = null
) {
    Surface(
        modifier = modifier
            .heightIn(min = 114.dp)
            .clip(RoundedCornerShape(StudioDesignTokens.CardRadius))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = StudioDesignTokens.CardBorderAlpha))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statText,
                    fontFamily = MoneyFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = iconTint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitleHint.isNullOrBlank()) {
                    Text(
                        text = subtitleHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsHubGroupCard(
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsHubDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)
    )
}

@Composable
private fun SettingsHubRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    val appLanguage = LocalAppLanguage.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag(tag)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (appLanguage.isEnglish) {
                Icons.AutoMirrored.Filled.KeyboardArrowRight
            } else {
                Icons.AutoMirrored.Filled.KeyboardArrowLeft
            },
            contentDescription = tr("فتح", "Open"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier.size(20.dp)
        )
    }
}
