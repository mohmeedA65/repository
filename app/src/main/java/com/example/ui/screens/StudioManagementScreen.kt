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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.Storefront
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.LocalStudioTheme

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
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val indigo = semanticIndigoColor()
    val studioAccent = LocalStudioTheme.current.accent

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "الإدارة والإعدادات",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = profile.studioName.ifBlank { "استوديو فاروق" },
                    style = MaterialTheme.typography.bodySmall,
                    color = studioAccent
                )
            }
        }

        item {
            SettingsHubCard(
                icon = Icons.Outlined.Palette,
                iconTint = studioAccent,
                title = "ثيم ومظهر التطبيق",
                subtitle = "${themeStyle.arabicName} • وضع الإضاءة: ${themeMode.arabicLabel}",
                tag = "settings_hub_appearance",
                onClick = { onSelectSection(SettingsSection.APPEARANCE) }
            )
        }

        item {
            val crmSubtitle = buildString {
                append("$clientsCount عميل مسجل")
                if (vipClientsCount > 0) append(" • $vipClientsCount عميل VIP متكرر")
            }
            SettingsHubCard(
                icon = Icons.Outlined.PeopleOutline,
                iconTint = indigo,
                title = "دليل العملاء (CRM)",
                subtitle = crmSubtitle,
                tag = "settings_hub_clients",
                onClick = { onSelectSection(SettingsSection.CLIENTS) }
            )
        }

        item {
            val reportSubtitle = buildString {
                append("صافي الربح الحقيقي: ${ReceiptGenerator.formatMoney(kpis.realNetProfit, currency)}")
                if (expensesCount > 0) append(" • $expensesCount مصروف تشغيلي")
            }
            SettingsHubCard(
                icon = Icons.Outlined.BarChart,
                iconTint = emerald,
                title = "التقارير والمصروفات",
                subtitle = reportSubtitle,
                tag = "settings_hub_analytics",
                onClick = { onSelectSection(SettingsSection.ANALYTICS) }
            )
        }

        item {
            SettingsHubCard(
                icon = Icons.Outlined.CameraAlt,
                iconTint = studioAccent,
                title = "باقات التصوير والأسعار",
                subtitle = if (packagesCount > 0) "$packagesCount باقة جاهزة لإصدار الإيصالات سريعاً" else "أضف باقاتك الخاصة أو استخدم الباقات الجاهزة",
                tag = "settings_hub_packages",
                onClick = { onSelectSection(SettingsSection.PACKAGES) }
            )
        }

        item {
            SettingsHubCard(
                icon = Icons.Outlined.Storefront,
                iconTint = studioAccent,
                title = "هوية الاستوديو وتصميم الإيصال",
                subtitle = "التصميم: ${profile.receiptThemeEnum().arabicLabel} • معاينة حية للإيصال والشروط",
                tag = "settings_hub_branding",
                onClick = { onSelectSection(SettingsSection.BRANDING) }
            )
        }

        item {
            val teamSubtitle = when {
                isSharedWorkspace -> "متصل باستوديو مشترك بصلاحية كاملة ✓"
                studioMembersCount > 0 -> "$studioMembersCount حساب مصرح له • أو اربط بكود فوري"
                else -> "اسمح لهاتف آخر بمتابعة وإدارة الاستوديو بحسابه الشخصي"
            }
            SettingsHubCard(
                icon = Icons.Outlined.GroupAdd,
                iconTint = if (isSharedWorkspace || studioMembersCount > 0) emerald else indigo,
                title = "صلاحيات الأجهزة والفريق",
                subtitle = teamSubtitle,
                tag = "settings_hub_team_access",
                onClick = { onSelectSection(SettingsSection.TEAM_ACCESS) }
            )
        }

        item {
            val sheetsSummary = when {
                profile.googleSheetsUrl.isBlank() -> "غير مربوط — أضف رابط Google Apps Script"
                kpis.pendingSheetsSyncCount > 0 -> "مربوط • ${kpis.pendingSheetsSyncCount} حجز بانتظار المزامنة"
                else -> "مربوط ومتزامن مع Google Sheets ✓"
            }
            SettingsHubCard(
                icon = Icons.Outlined.CloudSync,
                iconTint = if (profile.googleSheetsUrl.isBlank() || kpis.pendingSheetsSyncCount > 0) amber else emerald,
                title = "مزامنة Google Sheets",
                subtitle = sheetsSummary,
                tag = "settings_hub_sheets",
                onClick = { onSelectSection(SettingsSection.SHEETS) }
            )
        }

        item {
            val notifSummary = if (hasNotificationPermission) {
                "التنبيهات مفعّلة ✓ • ${userEmail ?: "حساب Google"}"
            } else {
                "إذن الإشعارات غير مفعّل • اضغط للتفعيل"
            }
            SettingsHubCard(
                icon = Icons.Outlined.NotificationsActive,
                iconTint = if (hasNotificationPermission) emerald else amber,
                title = "الإشعارات والحساب",
                subtitle = notifSummary,
                tag = "settings_hub_notifications",
                onClick = { onSelectSection(SettingsSection.NOTIFICATIONS_ACCOUNT) }
            )
        }

        item { Spacer(modifier = Modifier.height(64.dp)) }
    }
}

@Composable
private fun SettingsHubCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag(tag),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(iconTint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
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
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "فتح",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
