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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Widgets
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material.icons.outlined.Insights
import com.example.data.MoneyInsights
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
import com.example.data.StudioRole
import com.example.data.UiState
import com.example.data.WorkspaceSyncState
import com.example.importing.BookingImportController
import com.example.location.GeofenceRuntimeSnapshot
import com.example.receipt.ReceiptGenerator
import com.example.sync.SheetIssue
import com.example.sync.SheetSyncResult
import com.example.ui.StudioKpis
import com.example.location.DeviceVenuePresenceState
import com.example.location.TeamPeople
import com.example.location.TeamPresenceResolver
import com.example.ui.components.StudioDesignTokens
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.LocalStudioTheme
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.widget.WidgetBackgroundRefreshScheduler

enum class SettingsSection {
    HUB,
    CLIENTS,
    ANALYTICS,
    BUSINESS,
    APPEARANCE,
    PACKAGES,
    BRANDING,
    TEAM_ACCESS,
    SHEETS,
    EXCEL,
    // Kept under its old name: a phone can restore it from before the update.
    NOTIFICATIONS_ACCOUNT,
    SHOOT_TIME,
    BACKGROUND_WIDGET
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
    sheetIssues: List<SheetIssue> = emptyList(),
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
    onMarkPhotographerPaid: (List<String>, List<String>, String, Boolean) -> Unit = { _, _, _, _ -> },
    onFeedback: (String) -> Unit = {},
    onSavePackage: (StudioPackage) -> Unit,
    onDeletePackage: (String) -> Unit,
    onAddStarterPackages: () -> Unit,
    onSaveProfile: (StudioProfile) -> Unit,
    onSaveAndTestGoogleSheets: (String, String) -> Unit,
    onSyncPendingNow: () -> Unit,
    bookingImport: BookingImportController? = null,
    business: BusinessAccess? = null,
    onApplyAccessCode: (String, () -> Unit) -> Unit = { _, _ -> },
    onGrantMemberAccess: (String, String, StudioRole, () -> Unit) -> Unit = { _, _, _, _ -> },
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
    // Held here so coming back from a page returns to the same place in the list.
    val hubListState = rememberLazyListState()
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
        SettingsSection.ANALYTICS, SettingsSection.BUSINESS -> permissions.canSeeProfitAndExpenses
        SettingsSection.PACKAGES, SettingsSection.BRANDING, SettingsSection.SHEETS, SettingsSection.EXCEL -> permissions.canEditStudioSettings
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
                    packagesCount = packages.size,
                    clientsCount = clientsCount,
                    vipClientsCount = vipClientsCount,
                    kpis = kpis,
                    currency = currency,
                    hasNotificationPermission = hasNotificationPermission,
                    shootTimeOn = isLocationAutoTrackingEnabled,
                    shootTimeReady = hasForegroundLocationPermission && hasBackgroundLocationPermission && isDeviceLocationEnabled,
                    userEmail = userEmail,
                    outdatedDevicesCount = outdatedDevicesCount,
                    hasAvailableUpdate = appUpdateState.availableUpdate != null,
                    isSharedWorkspace = isSharedWorkspace,
                    bookings = bookings,
                    connectedDevices = connectedDevices,
                    studioMembers = studioMembers,
                    localDeviceId = localDeviceId,
                    localMemberName = deviceMemberName,
                    localDeviceName = localDeviceName,
                    clockMillis = clockMillis,
                    businessAlerts = business?.let { (it.state as? UiState.Success)?.data?.alerts?.size ?: 0 },
                    listState = hubListState,
                    onSelectSection = { activeSection = it },
                    onSignOut = onSignOut,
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
                    onBookingClick = onBookingClick,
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
                    sheetIssues = sheetIssues,
                    onSaveAndTest = onSaveAndTestGoogleSheets,
                    onSyncNow = onSyncPendingNow,
                    onFeedback = onFeedback,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.BUSINESS -> business?.let { access ->
                BusinessScreen(
                    access = access,
                    expenses = expenses,
                    currency = currency,
                    isTabActiveProvider = resolvedTabActiveProvider,
                    onOpenBooking = { onBookingClick(it.id) },
                    onFeedback = onFeedback,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.EXCEL -> bookingImport?.let { controller ->
                ExcelImportSubScreen(
                    controller = controller,
                    bookings = bookings,
                    expenses = expenses,
                    currency = currency,
                    isTabActiveProvider = resolvedTabActiveProvider,
                    onFeedback = onFeedback,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.NOTIFICATIONS_ACCOUNT -> {
                NotificationsSubScreen(
                    hasNotificationPermission = hasNotificationPermission,
                    studioName = profile.studioName,
                    onRequestNotificationPermission = onRequestNotificationPermission,
                    onSendTestNotification = onSendTestNotification,
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.SHOOT_TIME -> {
                ShootTimeTrackingSubScreen(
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
                    onBack = { activeSection = SettingsSection.HUB },
                    modifier = modifier
                )
            }

            SettingsSection.BACKGROUND_WIDGET -> {
                BackgroundWidgetSubScreen(
                    onFeedback = onFeedback,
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

private class HubRow(
    val section: SettingsSection,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
    val tag: String,
    /** Something here is off or waiting for the person. */
    val needsAttention: Boolean = false
)

/** Four groups, one subject per row: the work, the team, this phone, the account. */
@Composable
private fun SettingsHubList(
    profile: StudioProfile,
    themeStyle: AppThemeStyle,
    themeMode: AppThemeMode,
    packagesCount: Int,
    clientsCount: Int,
    vipClientsCount: Int,
    kpis: StudioKpis,
    currency: String,
    hasNotificationPermission: Boolean,
    shootTimeOn: Boolean,
    shootTimeReady: Boolean,
    userEmail: String?,
    outdatedDevicesCount: Int,
    hasAvailableUpdate: Boolean,
    isSharedWorkspace: Boolean,
    bookings: List<Booking>,
    connectedDevices: List<ConnectedDevice>,
    studioMembers: List<StudioMember>,
    localDeviceId: String,
    localMemberName: String,
    localDeviceName: String,
    clockMillis: Long,
    /** Things the analysis found, null when this person has no analysis. */
    businessAlerts: Int?,
    listState: LazyListState,
    onSelectSection: (SettingsSection) -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val permissions = LocalStudioPermissions.current
    val appLanguage = LocalAppLanguage.current
    val context = LocalContext.current
    var backgroundAllowed by remember {
        mutableStateOf(WidgetBackgroundRefreshScheduler.isIgnoringBatteryOptimizations(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        backgroundAllowed = WidgetBackgroundRefreshScheduler.isIgnoringBatteryOptimizations(context)
    }
    val people = remember(
        connectedDevices, studioMembers, bookings, localDeviceId, localMemberName, userEmail, localDeviceName, clockMillis
    ) {
        TeamPeople.build(
            statuses = TeamPresenceResolver.buildDeviceStatuses(
                connectedDevices = connectedDevices,
                bookings = bookings,
                localDeviceId = localDeviceId,
                localMemberName = localMemberName,
                nowMillis = clockMillis,
                includeLocalFallback = true,
                localUserEmail = userEmail.orEmpty(),
                localDeviceModelName = localDeviceName
            ),
            members = studioMembers,
            bookings = bookings,
            nowMillis = clockMillis
        )
    }
    val onSite = people.filter { it.presence == DeviceVenuePresenceState.ON_SITE_NOW }
    val teamNeedsUpdate = !isSharedWorkspace && outdatedDevicesCount > 0

    val work = buildList {
        if (permissions.canSeeClientsDirectory) add(
            HubRow(
                section = SettingsSection.CLIENTS,
                icon = Icons.Outlined.PeopleOutline,
                title = tr("العملاء", "Clients"),
                subtitle = if (vipClientsCount > 0) {
                    tr("$clientsCount عميل، منهم $vipClientsCount VIP", "$clientsCount clients, $vipClientsCount VIP")
                } else {
                    tr("$clientsCount عميل", "$clientsCount clients")
                },
                tag = "settings_hub_clients"
            )
        )
        if (permissions.canSeeProfitAndExpenses) add(
            HubRow(
                section = SettingsSection.ANALYTICS,
                icon = Icons.Outlined.BarChart,
                title = tr("الفلوس والمصاريف", "Money and expenses"),
                subtitle = ReceiptGenerator.formatMoney(kpis.realNetProfit, currency).let {
                    tr("صافي الربح $it", "Net profit $it")
                },
                tag = "settings_hub_analytics"
            )
        )
        if (permissions.canSeeProfitAndExpenses && businessAlerts != null) add(
            HubRow(
                section = SettingsSection.BUSINESS,
                icon = Icons.Outlined.Insights,
                title = "AI Business Intelligence",
                subtitle = if (businessAlerts == 0) {
                    tr("الأرباح وأحسن أيام الإعلان والتوقعات", "Profit, best ad days, forecast, advice")
                } else {
                    tr(
                        "محتاج تشوف ${MoneyInsights.arabicCount(businessAlerts, "حاجة واحدة", "حاجتين", "حاجات")}",
                        if (businessAlerts == 1) "One thing needs a look" else "$businessAlerts things need a look"
                    )
                },
                tag = "settings_hub_business"
            )
        )
        if (permissions.canEditStudioSettings) {
            add(
                HubRow(
                    section = SettingsSection.PACKAGES,
                    icon = Icons.Outlined.CameraAlt,
                    title = tr("الباقات والأسعار", "Packages and prices"),
                    subtitle = if (packagesCount > 0) {
                        tr("$packagesCount باقة", "$packagesCount packages")
                    } else {
                        tr("لسه مفيش باقات، ضيف أول واحدة", "No packages yet, add the first one")
                    },
                    tag = "settings_hub_packages"
                )
            )
            add(
                HubRow(
                    section = SettingsSection.BRANDING,
                    icon = Icons.Outlined.Storefront,
                    title = tr("بيانات الاستوديو والإيصال", "Studio details and receipt"),
                    subtitle = tr("الاسم والتليفون وشكل الإيصال وشروطه", "Name, phone, receipt style and terms"),
                    tag = "settings_hub_branding"
                )
            )
            add(
                HubRow(
                    section = SettingsSection.SHEETS,
                    icon = Icons.Outlined.CloudSync,
                    title = tr("مزامنة Google Sheets", "Google Sheets sync"),
                    subtitle = when {
                        profile.googleSheetsUrl.isBlank() -> tr("مش مربوط", "Not linked")
                        kpis.pendingSheetsSyncCount > 0 -> tr(
                            "${kpis.pendingSheetsSyncCount} حجز لسه ما اترفعش",
                            "${kpis.pendingSheetsSyncCount} bookings not uploaded yet"
                        )
                        else -> tr("كله مرفوع", "Everything is uploaded")
                    },
                    tag = "settings_hub_sheets",
                    needsAttention = profile.googleSheetsUrl.isNotBlank() && kpis.pendingSheetsSyncCount > 0
                )
            )
            add(
                HubRow(
                    section = SettingsSection.EXCEL,
                    icon = Icons.Outlined.UploadFile,
                    title = tr("استيراد وتصدير Excel", "Excel import and export"),
                    subtitle = tr("هات أوردرات من ملف أو نزّل نسخة", "Bring orders from a file or get a copy"),
                    tag = "settings_hub_excel"
                )
            )
        }
    }
    val team = listOf(
        HubRow(
            section = SettingsSection.TEAM_ACCESS,
            icon = Icons.Outlined.GroupAdd,
            title = tr("الفريق والصلاحيات", "Team and access"),
            subtitle = when {
                hasAvailableUpdate -> tr("في تحديث جديد للتطبيق", "A new app update is ready")
                onSite.size == 1 -> tr("${onSite[0].name} في التصوير دلوقتي", "${onSite[0].name} is at a shoot now")
                onSite.size > 1 -> tr("${onSite.size} في التصوير دلوقتي", "${onSite.size} are at a shoot now")
                teamNeedsUpdate -> tr("$outdatedDevicesCount جهاز محتاج تحديث", "$outdatedDevicesCount phones need the update")
                else -> tr("${people.size} في الفريق", "${people.size} in the team")
            },
            tag = "settings_hub_team_access",
            needsAttention = hasAvailableUpdate || (onSite.isEmpty() && teamNeedsUpdate)
        )
    )
    val phone = listOf(
        HubRow(
            section = SettingsSection.NOTIFICATIONS_ACCOUNT,
            icon = Icons.Outlined.NotificationsActive,
            title = tr("التنبيهات", "Notifications"),
            subtitle = if (hasNotificationPermission) {
                tr("شغالة قبل كل سيشن", "On before every session")
            } else {
                tr("مقفولة، ادخل فعّلها", "Off, open to turn on")
            },
            tag = "settings_hub_notifications",
            needsAttention = !hasNotificationPermission
        ),
        HubRow(
            section = SettingsSection.SHOOT_TIME,
            icon = Icons.Outlined.GpsFixed,
            title = tr("تسجيل وقت التصوير", "Shoot time tracking"),
            subtitle = when {
                !shootTimeOn -> tr("مقفول", "Off")
                shootTimeReady -> tr("بيسجل الوصول والانصراف لوحده", "Records arrival and leaving by itself")
                else -> tr("محتاج إذن الموقع", "Needs location permission")
            },
            tag = "settings_hub_shoot_time",
            needsAttention = shootTimeOn && !shootTimeReady
        ),
        HubRow(
            section = SettingsSection.BACKGROUND_WIDGET,
            icon = Icons.Outlined.Widgets,
            title = tr("الخلفية والويدجت", "Background and widget"),
            subtitle = if (backgroundAllowed) {
                tr("بيتحدّث والتطبيق مقفول", "Updates while the app is closed")
            } else {
                tr("محتاج إذن علشان يتحدّث لوحده", "Needs permission to update by itself")
            },
            tag = "settings_hub_background",
            needsAttention = !backgroundAllowed
        ),
        HubRow(
            section = SettingsSection.APPEARANCE,
            icon = Icons.Outlined.Palette,
            title = tr("الشكل واللغة", "Look and language"),
            subtitle = "${themeStyle.displayName(appLanguage)}، ${themeMode.displayLabel(appLanguage)}".let {
                if (appLanguage.isEnglish) it.replace("،", ",") else it
            },
            tag = "settings_hub_appearance"
        )
    )

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr("الإدارة", "Manage"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = profile.studioName.ifBlank { tr("استوديو فاروق", "Farouk Studio") },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (work.isNotEmpty()) item(key = "work") {
            SettingsHubGroup(tr("الشغل", "The work"), work, onSelectSection)
        }
        item(key = "team") { SettingsHubGroup(tr("الفريق", "Team"), team, onSelectSection) }
        item(key = "phone") { SettingsHubGroup(tr("الموبايل ده", "This phone"), phone, onSelectSection) }
        item(key = "account") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("الحساب", "Account"))
                AccountCard(userEmail = userEmail, onSignOut = onSignOut)
            }
        }
    }
}

@Composable
private fun SettingsHubGroup(title: String, rows: List<HubRow>, onSelectSection: (SettingsSection) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioSectionHeader(title = title)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = StudioDesignTokens.CardBorderAlpha))
        ) {
            Column {
                rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(
                        // Starts under the text, so the icons read as one column.
                        modifier = Modifier.padding(start = 66.dp, end = 14.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                    )
                    SettingsHubRow(row) { onSelectSection(row.section) }
                }
            }
        }
    }
}

@Composable
private fun SettingsHubRow(row: HubRow, onClick: () -> Unit) {
    val theme = LocalStudioTheme.current
    val amber = semanticAmberColor()
    val tint = when {
        row.needsAttention -> amber
        theme.isDark -> theme.accent
        else -> MaterialTheme.colorScheme.secondary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(row.tag)
            .heightIn(min = 66.dp)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(row.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = row.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (row.needsAttention) amber else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (LocalAppLanguage.current.isEnglish) {
                Icons.AutoMirrored.Filled.KeyboardArrowRight
            } else {
                Icons.AutoMirrored.Filled.KeyboardArrowLeft
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            modifier = Modifier.size(20.dp)
        )
    }
}
