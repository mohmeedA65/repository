package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Sync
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.data.Booking
import com.example.data.ClientCrmAggregator
import com.example.data.ClientProfileSummary
import com.example.data.StudioExpense
import com.example.data.StudioMember
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.receipt.ReceiptGenerator
import com.example.sync.SheetSyncResult
import com.example.ui.StudioKpis
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.LocalStudioTheme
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
    autoOpenAddExpense: Boolean = false,
    onConsumeNavigationRequest: () -> Unit = {},
    onBookingClick: (String) -> Unit = {},
    onCreateBookingForClient: (String, String) -> Unit = { _, _ -> },
    onSaveExpense: (StudioExpense) -> Unit = {},
    onDeleteExpense: (StudioExpense) -> Unit = {},
    onMarkPhotographerPaid: (List<String>, String) -> Unit = { _, _ -> },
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
    onLeaveSharedWorkspace: () -> Unit = {},
    onRequestNotificationPermission: () -> Unit,
    onSendTestNotification: () -> Unit,
    onSignOut: () -> Unit,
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

    when (activeSection) {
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
                isSharedWorkspace = isSharedWorkspace,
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
                onApplyAccessCode = onApplyAccessCode,
                onGrantMemberAccess = onGrantMemberAccess,
                onRevokeMemberAccess = onRevokeMemberAccess,
                onLeaveSharedWorkspace = {
                    onLeaveSharedWorkspace()
                    activeSection = SettingsSection.HUB
                },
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
                onBack = { activeSection = SettingsSection.HUB },
                modifier = modifier
            )
        }

        SettingsSection.NOTIFICATIONS_ACCOUNT -> {
            NotificationsAccountSubScreen(
                userEmail = userEmail,
                hasNotificationPermission = hasNotificationPermission,
                onRequestNotificationPermission = onRequestNotificationPermission,
                onSendTestNotification = onSendTestNotification,
                onFeedback = onFeedback,
                onSignOut = onSignOut,
                onBack = { activeSection = SettingsSection.HUB },
                modifier = modifier
            )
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
    isSharedWorkspace: Boolean,
    onSelectSection: (SettingsSection) -> Unit,
    modifier: Modifier = Modifier
) {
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

    val crmSubtitle = if (appLanguage.isEnglish) {
        buildString {
            append("$clientsCount registered clients")
            if (vipClientsCount > 0) append(" • $vipClientsCount repeat VIP")
        }
    } else {
        buildString {
            append("$clientsCount عميل مسجل")
            if (vipClientsCount > 0) append(" • $vipClientsCount عميل VIP متكرر")
        }
    }
    val reportSubtitle = if (appLanguage.isEnglish) {
        buildString {
            append("Real net profit: ${ReceiptGenerator.formatMoney(kpis.realNetProfit, currency)}")
            if (expensesCount > 0) append(" • $expensesCount operating expenses")
        }
    } else {
        buildString {
            append("صافي الربح الحقيقي: ${ReceiptGenerator.formatMoney(kpis.realNetProfit, currency)}")
            if (expensesCount > 0) append(" • $expensesCount مصروف تشغيلي")
        }
    }
    val packagesSubtitle = if (packagesCount > 0) {
        tr("$packagesCount باقة جاهزة لإصدار الإيصالات سريعاً", "$packagesCount packages ready for quick receipts")
    } else {
        tr("أضف باقاتك الخاصة أو استخدم الباقات الجاهزة", "Add custom packages or load starter presets")
    }
    val teamSubtitle = when {
        isSharedWorkspace -> tr("متصل باستوديو مشترك بصلاحية كاملة ✓", "Connected to shared studio with full access ✓")
        studioMembersCount > 0 -> tr(
            "$studioMembersCount حساب مصرح له • أو اربط بكود فوري",
            "$studioMembersCount authorized accounts • or link with instant code"
        )
        else -> tr(
            "اسمح لهاتف آخر بمتابعة وإدارة الاستوديو بحسابه الشخصي",
            "Allow another phone to manage the studio using its own account"
        )
    }
    val sheetsSummary = when {
        profile.googleSheetsUrl.isBlank() -> tr("غير مربوط — أضف رابط Google Apps Script", "Not linked — add Google Apps Script URL")
        kpis.pendingSheetsSyncCount > 0 -> tr(
            "مربوط • ${kpis.pendingSheetsSyncCount} حجز بانتظار المزامنة",
            "Connected • ${kpis.pendingSheetsSyncCount} bookings pending sync"
        )
        else -> tr("مربوط ومتزامن مع Google Sheets ✓", "Connected & synced with Google Sheets ✓")
    }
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
        item {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = tr("الإدارة والإعدادات", "Management & Settings"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = profile.studioName.ifBlank { tr("استوديو فاروق", "Farouk Studio") },
                    style = MaterialTheme.typography.bodySmall,
                    color = studioAccent
                )
            }
        }

        // Section 1: Studio Business (CRM, Analytics, Packages)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("إدارة العمل", "Studio Business"))
                SettingsHubGroupCard {
                    SettingsHubRow(
                        icon = Icons.Outlined.PeopleOutline,
                        iconTint = indigo,
                        title = tr("دليل العملاء (CRM)", "Clients Directory (CRM)"),
                        subtitle = crmSubtitle,
                        tag = "settings_hub_clients",
                        onClick = { onSelectSection(SettingsSection.CLIENTS) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.BarChart,
                        iconTint = emerald,
                        title = tr("التقارير والمصروفات", "Analytics & Expenses"),
                        subtitle = reportSubtitle,
                        tag = "settings_hub_analytics",
                        onClick = { onSelectSection(SettingsSection.ANALYTICS) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.CameraAlt,
                        iconTint = studioAccent,
                        title = tr("باقات التصوير والأسعار", "Photography Packages & Pricing"),
                        subtitle = packagesSubtitle,
                        tag = "settings_hub_packages",
                        onClick = { onSelectSection(SettingsSection.PACKAGES) }
                    )
                }
            }
        }

        // Section 2: Appearance & Brand Identity (Language, Theme, Studio Branding)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("المظهر والهوية", "Appearance & Identity"))
                SettingsHubGroupCard {
                    // Inline App Language Selector Row (AR / EN)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 13.dp)
                            .testTag("settings_hub_language_card"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(studioAccent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Language,
                                    contentDescription = tr("لغة التطبيق", "App Language"),
                                    tint = studioAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = tr("لغة التطبيق", "App Language"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "العربية أو الإنجليزية • تبقى صورة الإيصال للعميل بالعربية",
                                        "Arabic or English • Client receipts stay in Arabic"
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                AppLanguage.entries.forEach { lang ->
                                    val selected = appLanguage == lang
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 38.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (selected) studioAccent else Color.Transparent)
                                            .clickable { onLanguageChange(lang) }
                                            .testTag("hub_language_${lang.code}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = lang.nativeLabel,
                                            style = MaterialTheme.typography.labelLarge,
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

                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.Palette,
                        iconTint = studioAccent,
                        title = tr("ثيم ومظهر التطبيق", "Theme & Appearance"),
                        subtitle = "${themeStyle.displayName(appLanguage)} • ${tr("وضع الإضاءة", "Mode")}: ${themeMode.displayLabel(appLanguage)}",
                        tag = "settings_hub_appearance",
                        onClick = { onSelectSection(SettingsSection.APPEARANCE) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.Storefront,
                        iconTint = studioAccent,
                        title = tr("هوية الاستوديو وتصميم الإيصال", "Studio Identity & Receipt Design"),
                        subtitle = tr(
                            "التصميم: ${profile.receiptThemeEnum().displayLabel(appLanguage)} • معاينة حية للإيصال والشروط",
                            "Style: ${profile.receiptThemeEnum().displayLabel(appLanguage)} • Live receipt preview & terms"
                        ),
                        tag = "settings_hub_branding",
                        onClick = { onSelectSection(SettingsSection.BRANDING) }
                    )
                }
            }
        }

        // Section 3: Team, Cloud Sync & Account
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("الفريق والمزامنة والحساب", "Team, Sync & Account"))
                SettingsHubGroupCard {
                    SettingsHubRow(
                        icon = Icons.Outlined.GroupAdd,
                        iconTint = if (isSharedWorkspace || studioMembersCount > 0) emerald else indigo,
                        title = tr("صلاحيات الأجهزة والفريق", "Devices & Team Access"),
                        subtitle = teamSubtitle,
                        tag = "settings_hub_team_access",
                        onClick = { onSelectSection(SettingsSection.TEAM_ACCESS) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.CloudSync,
                        iconTint = if (profile.googleSheetsUrl.isBlank() || kpis.pendingSheetsSyncCount > 0) amber else emerald,
                        title = tr("مزامنة Google Sheets", "Google Sheets Sync"),
                        subtitle = sheetsSummary,
                        tag = "settings_hub_sheets",
                        onClick = { onSelectSection(SettingsSection.SHEETS) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.Sync,
                        iconTint = if (ignoringBatteryOpt) emerald else amber,
                        title = tr("السماح بالعمل في الخلفية والويدجت", "Allow Background & Widget Sync"),
                        subtitle = if (ignoringBatteryOpt) {
                            tr(
                                "مسموح بالعمل في الخلفية دائماً ✓ • اضغط لإعدادات البطارية",
                                "Unrestricted background running ✓ • Tap for battery settings"
                            )
                        } else {
                            tr(
                                "مقيّد بتوفير البطارية — اضغط للسماح بتحديث الويدجت تلقائياً",
                                "Battery restricted — tap to allow automatic widget updates"
                            )
                        },
                        tag = "settings_hub_background_run",
                        onClick = { WidgetBackgroundRefreshScheduler.openBatteryOptimizationSettings(context) }
                    )
                    SettingsHubDivider()
                    SettingsHubRow(
                        icon = Icons.Outlined.NotificationsActive,
                        iconTint = if (hasNotificationPermission) emerald else amber,
                        title = tr("الإشعارات والويدجت والحساب", "Notifications, Widget & Account"),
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
private fun SettingsHubGroupCard(
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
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
