package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutGoogle
import com.example.data.SharedWorkspaceAccess
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioRepository
import com.example.data.UiState
import com.example.location.LocationGeofenceManager
import com.example.location.LocationTrackingPrefs
import com.example.notifications.SessionReminderScheduler
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.GoogleSheetsSyncScheduler
import com.example.ui.BookingFilter
import com.example.ui.StudioViewModel
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.widget.NextSessionWidgetUpdater
import com.example.widget.WidgetBackgroundRefreshScheduler
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BookingDetailScreen
import com.example.ui.screens.BookingEditorScreen
import com.example.ui.screens.BookingsClientsScreen
import com.example.ui.screens.BookingsViewMode
import com.example.ui.screens.FollowUpQueueScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.SettingsSection
import com.example.ui.screens.StudioManagementScreen
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.AppThemeStyle
import com.example.ui.theme.FaroukStudioTheme
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioThemePrefs
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class StudioTab(
    val label: String,
    val englishLabel: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("الرئيسية", "Home", Icons.Filled.Home, Icons.Outlined.Home),
    BOOKINGS("الحجوزات", "Bookings", Icons.Filled.CalendarMonth, Icons.Outlined.CalendarMonth),
    FOLLOW_UPS("المتابعة", "Follow-Up", Icons.Filled.TaskAlt, Icons.Outlined.TaskAlt),
    SETTINGS("الإدارة", "Studio", Icons.Filled.Settings, Icons.Outlined.Settings);

    fun displayLabel(language: AppLanguage): String =
        if (language.isEnglish) englishLabel else label
}

private enum class StudioOverlayMode { NONE, EDIT, CREATE, DETAIL }

class MainActivity : ComponentActivity() {
    private val notificationBookingIdFlow = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLocalization.load(this)
        SessionReminderScheduler.ensureChannel(this)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            var themeStyle by remember { mutableStateOf(StudioThemePrefs.loadStyle(this)) }
            var themeMode by remember { mutableStateOf(StudioThemePrefs.loadMode(this)) }
            var appLanguage by remember { mutableStateOf(AppLocalization.load(this)) }
            val isSystemDark = isSystemInDarkTheme()
            val useDarkTheme = when (themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemDark
            }
            DisposableEffect(useDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (useDarkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)
                        )
                    }
                )
                onDispose {}
            }
            FaroukStudioTheme(themeStyle = themeStyle, themeMode = themeMode) {
                val layoutDir = if (appLanguage.isEnglish) LayoutDirection.Ltr else LayoutDirection.Rtl
                CompositionLocalProvider(
                    LocalAppLanguage provides appLanguage,
                    LocalLayoutDirection provides layoutDir
                ) {
                    AppContent(
                        pendingNotificationBookingIdFlow = notificationBookingIdFlow.asStateFlow(),
                        onConsumeNotificationBookingId = { notificationBookingIdFlow.value = null },
                        themeStyle = themeStyle,
                        themeMode = themeMode,
                        appLanguage = appLanguage,
                        onThemeStyleChange = { updated ->
                            themeStyle = updated
                            StudioThemePrefs.saveStyle(this, updated)
                        },
                        onThemeModeChange = { updated ->
                            themeMode = updated
                            StudioThemePrefs.saveMode(this, updated)
                        },
                        onLanguageChange = { updated ->
                            appLanguage = updated
                            AppLocalization.save(this, updated)
                            NextSessionWidgetUpdater.pushUpdates(this)
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val bookingId = intent?.getStringExtra(SessionReminderScheduler.EXTRA_BOOKING_ID)
        if (!bookingId.isNullOrBlank()) {
            notificationBookingIdFlow.value = bookingId
            intent.removeExtra(SessionReminderScheduler.EXTRA_BOOKING_ID)
        }
    }
}

@Composable
fun AppContent(
    pendingNotificationBookingIdFlow: StateFlow<String?> = MutableStateFlow(null),
    onConsumeNotificationBookingId: () -> Unit = {},
    themeStyle: AppThemeStyle = AppThemeStyle.OBSIDIAN_GOLD,
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    appLanguage: AppLanguage = AppLanguage.ARABIC,
    onThemeStyleChange: (AppThemeStyle) -> Unit = {},
    onThemeModeChange: (AppThemeMode) -> Unit = {},
    onLanguageChange: (AppLanguage) -> Unit = {}
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var sessionEpoch by rememberSaveable { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            val nextUser = auth.currentUser
            if (nextUser?.uid != currentUser?.uid) {
                sessionEpoch += 1
            }
            currentUser = nextUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                sessionEpoch += 1
                currentUser = Firebase.auth.currentUser
            },
            appLanguage = appLanguage,
            onLanguageChange = onLanguageChange
        )
    } else {
        val uid = user.uid
        val userEmail = user.email
        val appContext = LocalContext.current.applicationContext
        val inviteScope = rememberCoroutineScope()
        val cachedSharedAccess = remember(uid) {
            StudioLocalSnapshotCache.loadSharedWorkspace(appContext, uid)
        }
        val sharedAccessFlow = remember(uid, userEmail, sessionEpoch) {
            val databaseId = appContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            StudioRepository(db).observeSharedWorkspaceAccess(userEmail)
        }
        val rawSharedAccess: SharedWorkspaceAccess? by sharedAccessFlow.collectAsStateWithLifecycle(
            initialValue = cachedSharedAccess
        )
        var inviteAcceptanceVersion by remember(uid) { mutableIntStateOf(0) }
        val isInviteAccepted = remember(rawSharedAccess, uid, inviteAcceptanceVersion) {
            val access = rawSharedAccess ?: return@remember false
            access.accepted == true ||
                StudioLocalSnapshotCache.isSharedWorkspaceAccepted(appContext, uid, access.ownerUid)
        }
        val activeSharedAccess = rawSharedAccess?.takeIf { isInviteAccepted }
        val pendingWorkspaceInvite = rawSharedAccess?.takeIf { !isInviteAccepted }

        LaunchedEffect(activeSharedAccess, uid) {
            StudioLocalSnapshotCache.saveSharedWorkspace(appContext, uid, activeSharedAccess)
        }

        if (pendingWorkspaceInvite != null) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(tr("دعوة للانضمام إلى استوديو مشترك", "Shared Studio Invitation")) },
                text = {
                    val studioTitle = pendingWorkspaceInvite.studioName.ifBlank { tr("استوديو تصوير", "Photo Studio") }
                    Text(
                        tr(
                            "دعاك ${pendingWorkspaceInvite.ownerEmail.ifBlank { "صاحب استوديو" }} للانضمام إلى \"$studioTitle\". هل توافق على ربط حسابك بهذا الاستوديو؟",
                            "${pendingWorkspaceInvite.ownerEmail.ifBlank { "A studio owner" }} invited you to join \"$studioTitle\". Do you want to switch to this shared workspace?"
                        )
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            StudioLocalSnapshotCache.markSharedWorkspaceAccepted(appContext, uid, pendingWorkspaceInvite.ownerUid, true)
                            inviteAcceptanceVersion += 1
                            inviteScope.launch {
                                val databaseId = appContext.getString(R.string.firestore_database_id)
                                val db = FirebaseFirestore.getInstance(databaseId)
                                StudioRepository(db).acceptSharedWorkspaceInvite()
                            }
                        }
                    ) {
                        Text(tr("قبول والانضمام", "Accept & Join"))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            inviteScope.launch {
                                val databaseId = appContext.getString(R.string.firestore_database_id)
                                val db = FirebaseFirestore.getInstance(databaseId)
                                StudioRepository(db).leaveSharedWorkspace(ownerUid = pendingWorkspaceInvite.ownerUid)
                            }
                        }
                    ) {
                        Text(tr("رفض", "Decline"))
                    }
                }
            )
        }

        val workspaceOwnerId = activeSharedAccess?.ownerUid?.takeIf { it.isNotBlank() } ?: uid
        val isSharedWorkspace = workspaceOwnerId != uid

        key(uid, workspaceOwnerId, sessionEpoch) {
            AuthenticatedStudioShell(
                signedInUserId = uid,
                workspaceOwnerId = workspaceOwnerId,
                sessionEpoch = sessionEpoch,
                onForceReloadSession = { sessionEpoch += 1 },
                isSharedWorkspace = isSharedWorkspace,
                sharedOwnerEmail = activeSharedAccess?.ownerEmail,
                sharedStudioName = activeSharedAccess?.studioName,
                userEmail = userEmail,
                pendingNotificationBookingIdFlow = pendingNotificationBookingIdFlow,
                onConsumeNotificationBookingId = onConsumeNotificationBookingId,
                themeStyle = themeStyle,
                themeMode = themeMode,
                appLanguage = appLanguage,
                onThemeStyleChange = onThemeStyleChange,
                onThemeModeChange = onThemeModeChange,
                onLanguageChange = onLanguageChange
            )
        }
    }
}

@Composable
private fun AuthenticatedStudioShell(
    signedInUserId: String,
    workspaceOwnerId: String,
    sessionEpoch: Int,
    onForceReloadSession: () -> Unit,
    isSharedWorkspace: Boolean,
    sharedOwnerEmail: String?,
    sharedStudioName: String?,
    userEmail: String?,
    pendingNotificationBookingIdFlow: StateFlow<String?>,
    onConsumeNotificationBookingId: () -> Unit,
    themeStyle: AppThemeStyle,
    themeMode: AppThemeMode,
    appLanguage: AppLanguage,
    onThemeStyleChange: (AppThemeStyle) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StudioViewModel = viewModel(
        key = "${signedInUserId}_${workspaceOwnerId}_$sessionEpoch",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StudioViewModel(
                    repository = StudioRepository(
                        db = db,
                        workspaceOwnerId = workspaceOwnerId,
                        isNetworkAvailable = { GoogleSheetsSyncClient.isNetworkAvailable(app) }
                    ),
                    currentUserId = workspaceOwnerId,
                    appContext = app.applicationContext
                )
            }
        }
    )

    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val followUpsState by viewModel.followUpsState.collectAsStateWithLifecycle()
    val packagesState by viewModel.packagesState.collectAsStateWithLifecycle()
    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val studioMembers by viewModel.studioMembers.collectAsStateWithLifecycle()
    val connectedDevices by viewModel.connectedDevices.collectAsStateWithLifecycle()
    val workspaceSyncState by viewModel.workspaceSyncState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val followUpFilter by viewModel.followUpFilter.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isSyncingSheets by viewModel.isSyncingSheets.collectAsStateWithLifecycle()
    val isRefreshingFromSheet by viewModel.isRefreshingFromSheet.collectAsStateWithLifecycle()
    val sheetsTestResult by viewModel.sheetsTestResult.collectAsStateWithLifecycle()
    val accessCodeStatus by viewModel.accessCodeStatus.collectAsStateWithLifecycle()
    val clockMillis by viewModel.clockMillis.collectAsStateWithLifecycle()
    val kpis by viewModel.kpisState.collectAsStateWithLifecycle()
    val smartPriorityItems by viewModel.smartPriorityItemsState.collectAsStateWithLifecycle()
    val aggregatedClients by viewModel.aggregatedClientsState.collectAsStateWithLifecycle()
    val isLocationAutoTrackingEnabled by viewModel.locationAutoTrackingEnabled.collectAsStateWithLifecycle()
    val deviceMemberName by viewModel.deviceMemberName.collectAsStateWithLifecycle()
    val geofenceRuntime by viewModel.geofenceRuntime.collectAsStateWithLifecycle()
    val cloudLocationRulesPending by viewModel.cloudLocationRulesPending.collectAsStateWithLifecycle()
    val isCheckingProximity by viewModel.isCheckingProximity.collectAsStateWithLifecycle()
    val pendingNotificationBookingId by pendingNotificationBookingIdFlow.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                event.onAction?.invoke()
            }
        }
    }

    var hasNotifPermission by remember {
        mutableStateOf(SessionReminderScheduler.hasNotificationPermission(context))
    }
    var hasForegroundLocationPermission by remember {
        mutableStateOf(LocationTrackingPrefs.hasFineLocationPermission(context))
    }
    var hasBackgroundLocationPermission by remember {
        mutableStateOf(LocationTrackingPrefs.hasBackgroundLocationPermission(context))
    }
    var isDeviceLocationEnabled by remember {
        mutableStateOf(LocationTrackingPrefs.isDeviceLocationEnabled(context))
    }
    var showBackgroundLocationRationale by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasNotifPermission = SessionReminderScheduler.hasNotificationPermission(context)
        hasForegroundLocationPermission = LocationTrackingPrefs.hasFineLocationPermission(context)
        hasBackgroundLocationPermission = LocationTrackingPrefs.hasBackgroundLocationPermission(context)
        isDeviceLocationEnabled = LocationTrackingPrefs.isDeviceLocationEnabled(context)
        viewModel.onAppResumed()
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasForegroundLocationPermission = LocationTrackingPrefs.hasFineLocationPermission(context)
        hasBackgroundLocationPermission = granted || LocationTrackingPrefs.hasBackgroundLocationPermission(context)
        if (hasBackgroundLocationPermission) {
            viewModel.triggerVenueGeofenceRefresh(forceReRegister = true, checkProximity = true)
            viewModel.emitMessage(
                AppLocalization.tr(
                    "تم تفعيل تتبع اللوكيشن التلقائي في الخلفية بنجاح ✓",
                    "Automatic background venue GPS tracking enabled ✓"
                )
            )
        } else {
            viewModel.emitMessageWithAction(
                message = AppLocalization.tr(
                    "اختر «السماح طوال الوقت» من إعدادات أذونات الموقع ليتم التسجيل التلقائي والهاتف مغلق.",
                    "Select \"Allow all the time\" in Location permissions so arrival/departure tracks automatically."
                ),
                actionLabel = AppLocalization.tr("إعدادات التطبيق", "App Settings"),
                onAction = { LocationTrackingPrefs.openAppLocationPermissionSettings(context) }
            )
        }
    }

    val foregroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        hasForegroundLocationPermission = LocationTrackingPrefs.hasFineLocationPermission(context)
        hasBackgroundLocationPermission = LocationTrackingPrefs.hasBackgroundLocationPermission(context)
        if (hasForegroundLocationPermission) {
            viewModel.triggerVenueGeofenceRefresh(forceReRegister = true, checkProximity = true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundLocationPermission) {
                showBackgroundLocationRationale = true
            } else {
                viewModel.emitMessage(
                    AppLocalization.tr(
                        "تم تفعيل تتبع اللوكيشن التلقائي بنجاح ✓",
                        "Automatic venue GPS tracking enabled ✓"
                    )
                )
            }
        } else {
            viewModel.emitMessage(
                AppLocalization.tr(
                    "يرجى منح إذن الموقع الدقيق (Fine Location) لتفعيل تتبع اللوكيشن التلقائي.",
                    "Please grant Precise Location permission to enable automatic venue tracking."
                )
            )
        }
    }

    val requestLocationPermissions: () -> Unit = {
        val hasFine = LocationTrackingPrefs.hasFineLocationPermission(context)
        val hasBg = LocationTrackingPrefs.hasBackgroundLocationPermission(context)
        hasForegroundLocationPermission = hasFine
        hasBackgroundLocationPermission = hasBg
        when {
            !hasFine -> {
                foregroundLocationLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBg -> {
                showBackgroundLocationRationale = true
            }
            else -> {
                viewModel.triggerVenueGeofenceRefresh(forceReRegister = true, checkProximity = true)
                viewModel.emitMessage(
                    AppLocalization.tr(
                        "تتبع اللوكيشن التلقائي مفعّل وجاهز ✓",
                        "Automatic venue GPS tracking is enabled and ready ✓"
                    )
                )
            }
        }
    }

    if (showBackgroundLocationRationale) {
        AlertDialog(
            onDismissRequest = { showBackgroundLocationRationale = false },
            title = {
                Text(tr("تفعيل التتبع التلقائي طوال الوقت", "Enable \"Allow All the Time\""))
            },
            text = {
                Text(
                    tr(
                        "حتى يبدأ حساب وقت التصوير تلقائياً بمجرد وصولك لمكان التصوير ويتوقف تلقائياً عند المغادرة دون فتح التطبيق، يرجى اختيار «السماح طوال الوقت» في الشاشة التالية.",
                        "So shoot venue arrival and departure time tracks automatically without opening the app, please choose \"Allow all the time\" on the next screen."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBackgroundLocationRationale = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }
                    }
                ) {
                    Text(tr("متابعة للإذن", "Continue"))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showBackgroundLocationRationale = false
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                ) {
                    Text(tr("إعدادات التطبيق", "App Settings"))
                }
            }
        )
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted || SessionReminderScheduler.hasNotificationPermission(context)
        viewModel.emitMessage(
            if (hasNotifPermission) {
                AppLocalization.tr("تم تفعيل تنبيهات مواعيد السيشن بنجاح ✓", "Session reminders enabled ✓")
            } else {
                AppLocalization.tr(
                    "تم رفض إذن الإشعارات؛ يمكنك تفعيله لاحقاً من إعدادات الهاتف.",
                    "Notification permission denied. You can enable it later in phone settings."
                )
            }
        )
    }

    val requestNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            hasNotifPermission = SessionReminderScheduler.hasNotificationPermission(context)
            viewModel.emitMessage(AppLocalization.tr("تنبيهات مواعيد السيشن مفعّلة ✓", "Session reminders are enabled ✓"))
        }
    }

    LaunchedEffect(appLanguage) {
        viewModel.onLanguageChanged()
    }

    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val allTasks = (followUpsState as? UiState.Success)?.data.orEmpty()
    val allPackages = (packagesState as? UiState.Success)?.data.orEmpty()
    val allExpenses = (expensesState as? UiState.Success)?.data.orEmpty()

    // Keep local reminders and Home Screen Widget synchronized ONLY when bookings are loaded
    // (never wiping the widget or cancelling reminders during UiState.Loading or UiState.Error).
    val isBookingsLoaded = bookingsState is UiState.Success || bookingsState is UiState.Empty
    LaunchedEffect(isBookingsLoaded, allBookings, studioProfile.studioName, studioProfile.currency, appLanguage, workspaceOwnerId) {
        if (!isBookingsLoaded) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            NextSessionWidgetUpdater.updateFromBookings(
                context = context,
                bookings = allBookings,
                studioName = studioProfile.studioName,
                currency = studioProfile.currency,
                workspaceOwnerId = workspaceOwnerId
            )
        }
        delay(250L)
        withContext(Dispatchers.IO) {
            SessionReminderScheduler.syncReminders(context, allBookings, studioProfile.currency)
        }
    }

    // Only schedule 15-minute background widget refresh if a home-screen widget is actually installed
    LaunchedEffect(workspaceOwnerId) {
        withContext(Dispatchers.IO) {
            if (NextSessionWidgetUpdater.hasInstalledWidgets(context)) {
                WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(
                    context = context,
                    workspaceOwnerId = workspaceOwnerId
                )
            } else {
                WidgetBackgroundRefreshScheduler.cancelAll(context)
            }
        }
    }

    // Flush latest loaded bookings to the Home Screen Widget off the Main thread when leaving the app
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (!isBookingsLoaded) return@LifecycleEventEffect
        val bookingsSnapshot = allBookings
        val studioNameSnapshot = studioProfile.studioName
        val currencySnapshot = studioProfile.currency
        scope.launch(Dispatchers.IO) {
            NextSessionWidgetUpdater.updateFromBookings(
                context = context,
                bookings = bookingsSnapshot,
                studioName = studioNameSnapshot,
                currency = currencySnapshot,
                workspaceOwnerId = workspaceOwnerId
            )
            if (NextSessionWidgetUpdater.hasInstalledWidgets(context)) {
                WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(
                    context = context,
                    workspaceOwnerId = workspaceOwnerId
                )
            }
        }
    }

    // Keep WorkManager periodic Google Sheets background sync scheduled when configured
    LaunchedEffect(workspaceOwnerId, studioProfile.googleSheetsUrl, studioProfile.googleSheetsSecret) {
        withContext(Dispatchers.IO) {
            GoogleSheetsSyncScheduler.schedulePeriodicSync(
                context = context,
                workspaceOwnerId = workspaceOwnerId,
                sheetsUrl = studioProfile.googleSheetsUrl,
                sheetsSecret = studioProfile.googleSheetsSecret
            )
        }
    }

    val currentTabState = rememberSaveable { mutableStateOf(StudioTab.HOME) }
    var visitedTabs by remember {
        val initialTab = Snapshot.withoutReadObservation { currentTabState.value }
        mutableStateOf(setOf(StudioTab.HOME, initialTab))
    }
    LaunchedEffect(Unit) {
        delay(300L)
        if (StudioTab.BOOKINGS !in visitedTabs) visitedTabs = visitedTabs + StudioTab.BOOKINGS
        delay(300L)
        if (StudioTab.FOLLOW_UPS !in visitedTabs) visitedTabs = visitedTabs + StudioTab.FOLLOW_UPS
        delay(300L)
        if (StudioTab.SETTINGS !in visitedTabs) visitedTabs = visitedTabs + StudioTab.SETTINGS
    }
    var activeDetailBookingId by rememberSaveable { mutableStateOf<String?>(null) }
    var activeDetailOpenFinance by rememberSaveable { mutableStateOf(false) }
    var seenActiveDetailBookingId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(bookingsState, activeDetailBookingId) {
        val targetId = activeDetailBookingId
        if (targetId == null) {
            seenActiveDetailBookingId = null
            return@LaunchedEffect
        }
        if (allBookings.any { it.id == targetId }) {
            seenActiveDetailBookingId = targetId
        } else if (bookingsState is UiState.Success || bookingsState is UiState.Empty) {
            // If we already observed this booking and it vanished, close immediately (deleted);
            // otherwise wait briefly for Firestore's live snapshot after cold-launch notification tap / createBooking.
            if (seenActiveDetailBookingId == targetId) {
                activeDetailBookingId = null
                activeDetailOpenFinance = false
            } else {
                delay(4_000L)
                if (activeDetailBookingId == targetId && allBookings.none { it.id == targetId }) {
                    activeDetailBookingId = null
                    activeDetailOpenFinance = false
                }
            }
        }
    }
    var isCreatingBooking by rememberSaveable { mutableStateOf(false) }
    var editingBookingId by rememberSaveable { mutableStateOf<String?>(null) }
    var freshReceiptSerial by rememberSaveable { mutableStateOf(viewModel.generateReceiptNumber()) }
    var prefillDateMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillClientName by rememberSaveable { mutableStateOf("") }
    var prefillClientPhone by rememberSaveable { mutableStateOf("") }
    var prefillClientPhone2 by rememberSaveable { mutableStateOf("") }
    var requestedManagementSection by rememberSaveable { mutableStateOf<SettingsSection?>(null) }
    var autoOpenAddExpense by rememberSaveable { mutableStateOf(false) }
    var requestedBookingsViewMode by rememberSaveable { mutableStateOf<BookingsViewMode?>(null) }
    var currentBookingsViewMode by rememberSaveable { mutableStateOf(BookingsViewMode.CALENDAR) }
    val haptic = LocalHapticFeedback.current

    // Handle notification tap both on cold launch and via singleTop onNewIntent
    LaunchedEffect(pendingNotificationBookingId) {
        val targetId = pendingNotificationBookingId
        if (!targetId.isNullOrBlank()) {
            editingBookingId = null
            isCreatingBooking = false
            activeDetailBookingId = targetId
            onConsumeNotificationBookingId()
        }
    }

    val editingBooking = remember(allBookings, editingBookingId) {
        editingBookingId?.let { id -> allBookings.firstOrNull { it.id == id } }
    }
    val activeDetailBooking = remember(allBookings, activeDetailBookingId) {
        activeDetailBookingId?.let { id -> allBookings.firstOrNull { it.id == id } }
    }

    val isSubScreenOpen = editingBooking != null ||
        isCreatingBooking ||
        activeDetailBooking != null

    val clearEditorPrefills: () -> Unit = {
        prefillDateMillis = null
        prefillClientName = ""
        prefillClientPhone = ""
        prefillClientPhone2 = ""
    }

    val openNewBookingEditor: () -> Unit = {
        clearEditorPrefills()
        freshReceiptSerial = viewModel.generateReceiptNumber()
        editingBookingId = null
        activeDetailBookingId = null
        activeDetailOpenFinance = false
        isCreatingBooking = true
    }

    val openNewBookingForDate: (Long) -> Unit = { dateMillis ->
        clearEditorPrefills()
        prefillDateMillis = dateMillis
        freshReceiptSerial = viewModel.generateReceiptNumber()
        editingBookingId = null
        activeDetailBookingId = null
        activeDetailOpenFinance = false
        isCreatingBooking = true
    }

    val openNewBookingForClient: (String, String) -> Unit = { name, phone ->
        clearEditorPrefills()
        prefillClientName = name
        val split = com.example.data.StudioPhoneUtils.splitBookingPhones(phone)
        prefillClientPhone = split.first
        prefillClientPhone2 = split.second
        freshReceiptSerial = viewModel.generateReceiptNumber()
        editingBookingId = null
        activeDetailBookingId = null
        activeDetailOpenFinance = false
        isCreatingBooking = true
    }

    val selectTab: (StudioTab) -> Unit = { target ->
        if (target != currentTabState.value) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        if (target !in visitedTabs) {
            visitedTabs = visitedTabs + target
        }
        if (target == StudioTab.SETTINGS && currentTabState.value == StudioTab.SETTINGS) {
            requestedManagementSection = SettingsSection.HUB
            autoOpenAddExpense = false
        }
        currentTabState.value = target
    }

    val useNavigationRail = LocalConfiguration.current.screenWidthDp >= 600

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!useNavigationRail && !isSubScreenOpen) {
                StudioBottomNavigationBar(
                    currentTabProvider = { currentTabState.value },
                    overdueFollowUps = kpis.overdueFollowUps,
                    onSelectTab = selectTab
                )
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            if (useNavigationRail && !isSubScreenOpen) {
                StudioSideNavigationRail(
                    currentTabProvider = { currentTabState.value },
                    overdueFollowUps = kpis.overdueFollowUps,
                    onSelectTab = selectTab
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                val constrainedModifier = Modifier.widthIn(max = 720.dp)

                // Persistent tabs kept measured in-place and toggled solely in the placement
                // phase so switching bottom bar tabs triggers zero recomposition or LazyColumn relayout.
                if (StudioTab.HOME in visitedTabs) {
                    Box(
                        modifier = Modifier
                            .tabVisibility { !isSubScreenOpen && currentTabState.value == StudioTab.HOME }
                            .fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        HomeDashboardScreen(
                            bookingsState = bookingsState,
                            profile = studioProfile,
                            kpis = kpis,
                            clockMillis = clockMillis,
                            hasNotificationPermission = hasNotifPermission,
                            isRefreshingFromSheet = isRefreshingFromSheet,
                            onRefreshFromSheets = { viewModel.refreshFromGoogleSheets(true) },
                            onRetry = onForceReloadSession,
                            onRequestNotificationPermission = requestNotifications,
                            onCreateNewBooking = openNewBookingEditor,
                            onOpenBooking = { booking ->
                                activeDetailOpenFinance = false
                                activeDetailBookingId = booking.id
                            },
                            onOpenCalendarTab = {
                                requestedBookingsViewMode = BookingsViewMode.CALENDAR
                                selectTab(StudioTab.BOOKINGS)
                            },
                            onOpenBalanceDueBookings = {
                                viewModel.setFilter(BookingFilter.BALANCE_DUE)
                                requestedBookingsViewMode = BookingsViewMode.LIST
                                selectTab(StudioTab.BOOKINGS)
                            },
                            onOpenAllBookings = {
                                viewModel.setFilter(BookingFilter.ALL)
                                requestedBookingsViewMode = BookingsViewMode.LIST
                                selectTab(StudioTab.BOOKINGS)
                            },
                            onOpenSettings = {
                                requestedManagementSection = SettingsSection.SHEETS
                                autoOpenAddExpense = false
                                selectTab(StudioTab.SETTINGS)
                            },
                            onOpenFollowUpsTab = {
                                selectTab(StudioTab.FOLLOW_UPS)
                            },
                            onOpenAppearance = {
                                requestedManagementSection = SettingsSection.APPEARANCE
                                autoOpenAddExpense = false
                                selectTab(StudioTab.SETTINGS)
                            },
                            onQuickAddExpense = {
                                requestedManagementSection = SettingsSection.ANALYTICS
                                autoOpenAddExpense = true
                                selectTab(StudioTab.SETTINGS)
                            },
                            onOpenClients = {
                                requestedManagementSection = SettingsSection.CLIENTS
                                autoOpenAddExpense = false
                                selectTab(StudioTab.SETTINGS)
                            },
                            onOpenAnalytics = {
                                requestedManagementSection = SettingsSection.ANALYTICS
                                autoOpenAddExpense = false
                                selectTab(StudioTab.SETTINGS)
                            },
                            appUpdateState = appUpdateState,
                            onDownloadAndInstallUpdate = { viewModel.downloadAndInstallAppUpdate() },
                            onOpenTeamDevices = {
                                requestedManagementSection = SettingsSection.TEAM_ACCESS
                                autoOpenAddExpense = false
                                selectTab(StudioTab.SETTINGS)
                            },
                            modifier = constrainedModifier
                        )
                    }
                }

                if (StudioTab.BOOKINGS in visitedTabs) {
                    Box(
                        modifier = Modifier
                            .tabVisibility { !isSubScreenOpen && currentTabState.value == StudioTab.BOOKINGS }
                            .fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        BookingsClientsScreen(
                            bookingsState = bookingsState,
                            profile = studioProfile,
                            searchQuery = searchQuery,
                            selectedFilter = selectedFilter,
                            clockMillis = clockMillis,
                            isRefreshing = isRefreshingFromSheet,
                            requestedViewMode = requestedBookingsViewMode,
                            onConsumeRequestedViewMode = { requestedBookingsViewMode = null },
                            onRefreshFromSheet = { viewModel.refreshFromGoogleSheets(true) },
                            onSearchQueryChange = viewModel::setSearchQuery,
                            onFilterChange = viewModel::setFilter,
                            onBookingClick = { bookingId ->
                                activeDetailOpenFinance = false
                                activeDetailBookingId = bookingId
                            },
                            onRetry = onForceReloadSession,
                            onCreateBooking = openNewBookingEditor,
                            onCreateBookingForDate = openNewBookingForDate,
                            onViewModeChanged = { currentBookingsViewMode = it },
                            modifier = constrainedModifier
                        )
                        val studioTheme = LocalStudioTheme.current
                        val newBookingLabel = tr("حجز جديد", "New Booking")
                        androidx.compose.animation.AnimatedVisibility(
                            visible = currentBookingsViewMode == BookingsViewMode.LIST,
                            enter = fadeIn(tween(160)) + scaleIn(tween(160), initialScale = 0.88f),
                            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.88f),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp)
                        ) {
                            ExtendedFloatingActionButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    openNewBookingEditor()
                                },
                                icon = { Icon(Icons.Filled.Add, contentDescription = newBookingLabel) },
                                text = { Text(newBookingLabel) },
                                containerColor = studioTheme.accent,
                                contentColor = studioTheme.onAccent,
                                modifier = Modifier.testTag("fab_new_booking")
                            )
                        }
                    }
                }

                if (StudioTab.FOLLOW_UPS in visitedTabs) {
                    Box(
                        modifier = Modifier
                            .tabVisibility { !isSubScreenOpen && currentTabState.value == StudioTab.FOLLOW_UPS }
                            .fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        FollowUpQueueScreen(
                            followUpsState = followUpsState,
                            bookings = allBookings,
                            profile = studioProfile,
                            selectedFilter = followUpFilter,
                            precomputedPriorityItems = smartPriorityItems,
                            clockMillis = clockMillis,
                            onFilterSelect = viewModel::setFollowUpFilter,
                            onToggleDone = { task, done ->
                                viewModel.toggleFollowUpTaskDone(task, done)
                            },
                            onSaveTask = { task ->
                                viewModel.saveFollowUpTask(task)
                            },
                            onDeleteTask = { task ->
                                viewModel.deleteFollowUpTask(task)
                            },
                            onOpenBookingById = { bookingId ->
                                activeDetailOpenFinance = false
                                activeDetailBookingId = bookingId
                            },
                            onOpenBookingFinanceById = { bookingId ->
                                activeDetailOpenFinance = true
                                activeDetailBookingId = bookingId
                            },
                            onRetry = onForceReloadSession,
                            modifier = constrainedModifier
                        )
                    }
                }

                if (StudioTab.SETTINGS in visitedTabs) {
                    Box(
                        modifier = Modifier
                            .tabVisibility { !isSubScreenOpen && currentTabState.value == StudioTab.SETTINGS }
                            .fillMaxSize(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        StudioManagementScreen(
                            bookings = allBookings,
                            expenses = allExpenses,
                            packagesState = packagesState,
                            profile = studioProfile,
                            kpis = kpis,
                            userEmail = userEmail,
                            precomputedClients = aggregatedClients,
                            isTabActiveProvider = { !isSubScreenOpen && currentTabState.value == StudioTab.SETTINGS },
                            clockMillis = clockMillis,
                            hasNotificationPermission = hasNotifPermission,
                            isSyncingSheets = isSyncingSheets || isRefreshingFromSheet,
                            sheetsTestResult = sheetsTestResult,
                            accessCodeStatus = accessCodeStatus,
                            studioMembers = studioMembers,
                            connectedDevices = connectedDevices,
                            localDeviceId = viewModel.localDeviceId,
                            workspaceSyncState = workspaceSyncState,
                            appUpdateState = appUpdateState,
                            isSharedWorkspace = isSharedWorkspace,
                            sharedOwnerEmail = sharedOwnerEmail,
                            sharedStudioName = sharedStudioName,
                            isSaving = isSaving,
                            themeStyle = themeStyle,
                            themeMode = themeMode,
                            appLanguage = appLanguage,
                            onThemeStyleChange = onThemeStyleChange,
                            onThemeModeChange = onThemeModeChange,
                            onLanguageChange = onLanguageChange,
                            requestedSection = requestedManagementSection,
                            autoOpenAddExpense = autoOpenAddExpense,
                            onConsumeNavigationRequest = {
                                requestedManagementSection = null
                                autoOpenAddExpense = false
                            },
                            onBookingClick = { bookingId ->
                                activeDetailOpenFinance = false
                                activeDetailBookingId = bookingId
                            },
                            onCreateBookingForClient = openNewBookingForClient,
                            onSaveExpense = { expense -> viewModel.saveExpense(expense) },
                            onDeleteExpense = { expense -> viewModel.deleteExpense(expense) },
                            onMarkPhotographerPaid = { bookingIds, name, paid ->
                                viewModel.markPhotographerPaid(bookingIds, name, paid)
                            },
                            onFeedback = { msg -> viewModel.emitMessage(msg) },
                            onSavePackage = { pkg -> viewModel.savePackage(pkg) },
                            onDeletePackage = { id -> viewModel.deletePackage(id) },
                            onAddStarterPackages = { viewModel.addStarterPackages() },
                            onSaveProfile = { updated -> viewModel.saveStudioProfile(updated) },
                            onSaveAndTestGoogleSheets = { url, secret ->
                                viewModel.saveAndTestGoogleSheets(url, secret)
                            },
                            onSyncPendingNow = { viewModel.refreshFromGoogleSheets(true) },
                            onApplyAccessCode = { code, onDone ->
                                viewModel.applyStudioAccessCode(code, onDone)
                            },
                            onGrantMemberAccess = { email, label, onDone ->
                                viewModel.grantStudioMemberAccess(email, label, onDone)
                            },
                            onRevokeMemberAccess = { email ->
                                viewModel.revokeStudioMemberAccess(email)
                            },
                            onLeaveSharedWorkspace = { viewModel.leaveSharedWorkspace() },
                            onTriggerUnifiedSync = { viewModel.triggerUnifiedSyncAcrossDevices() },
                            onCheckAppUpdate = { viewModel.checkForAppUpdate(manual = true) },
                            onDownloadAndInstallUpdate = { viewModel.downloadAndInstallAppUpdate() },
                            onBroadcastAppUpdate = { versionName, versionCode, apkUrl, notes, onDone ->
                                viewModel.broadcastUnifiedAppUpdate(versionName, versionCode, apkUrl, notes, onDone)
                            },
                            onRemoveConnectedDevice = { deviceId ->
                                viewModel.removeConnectedDevice(deviceId)
                            },
                            onEnsureTeamLinkToken = {
                                viewModel.ensureTeamLinkToken()
                            },
                            isLocationAutoTrackingEnabled = isLocationAutoTrackingEnabled,
                            deviceMemberName = deviceMemberName,
                            hasForegroundLocationPermission = hasForegroundLocationPermission,
                            hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                            isDeviceLocationEnabled = isDeviceLocationEnabled,
                            geofenceRuntime = geofenceRuntime,
                            cloudLocationRulesPending = cloudLocationRulesPending,
                            onToggleLocationAutoTracking = { enabled ->
                                viewModel.setLocationAutoTrackingEnabled(enabled)
                            },
                            onSaveDeviceMemberName = { name ->
                                viewModel.setDeviceMemberName(name)
                            },
                            onRequestLocationPermissions = requestLocationPermissions,
                            onOpenLocationSettings = { LocationTrackingPrefs.openDeviceLocationSettings(context) },
                            onRequestNotificationPermission = requestNotifications,
                            onSendTestNotification = {
                                if (!hasNotifPermission) {
                                    requestNotifications()
                                } else {
                                    val sent = SessionReminderScheduler.sendTestNotification(
                                        context,
                                        studioProfile.studioName
                                    )
                                    viewModel.emitMessage(
                                        if (sent) AppLocalization.tr("تم إرسال إشعار تذكير تجريبي ✓", "Test reminder notification sent ✓")
                                        else AppLocalization.tr("تعذر إرسال الإشعار التجريبي", "Failed to send test notification")
                                    )
                                }
                            },
                            onSignOut = {
                                scope.launch(Dispatchers.IO) {
                                    LocationGeofenceManager.disarmAllGeofences(context)
                                    LocationTrackingPrefs.clearOnSignOut(context)
                                }
                                signOutGoogle(credentialManager, scope)
                                SessionReminderScheduler.cancelAllScheduledReminders(context)
                                GoogleSheetsSyncScheduler.cancelPeriodicSync(context)
                                NextSessionWidgetUpdater.clearOnSignOut(context)
                                StudioLocalSnapshotCache.clearAll(context)
                                onForceReloadSession()
                            },
                            modifier = constrainedModifier
                        )
                    }
                }

                // Overlay sub-screens mounted on demand with smooth transitions while keeping underlying tabs warm
                val overlayMode = when {
                    editingBooking != null -> StudioOverlayMode.EDIT
                    isCreatingBooking -> StudioOverlayMode.CREATE
                    activeDetailBooking != null -> StudioOverlayMode.DETAIL
                    else -> StudioOverlayMode.NONE
                }
                AnimatedContent(
                    targetState = overlayMode,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 18 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically(tween(140)) { it / 24 })
                    },
                    label = "studio_overlay_transition"
                ) { mode ->
                    when (mode) {
                        StudioOverlayMode.EDIT -> {
                            editingBooking?.let { bookingToEdit ->
                                BookingEditorScreen(
                                    existingBooking = bookingToEdit,
                                    existingBookings = allBookings,
                                    generatedSerial = bookingToEdit.receiptNumber,
                                    packages = allPackages,
                                    profile = studioProfile,
                                    isSaving = isSaving,
                                    onSave = { updated, _ ->
                                        viewModel.updateBooking(updated) {
                                            editingBookingId = null
                                            activeDetailBookingId = updated.id
                                        }
                                    },
                                    onCancel = { editingBookingId = null },
                                    modifier = constrainedModifier
                                )
                            }
                        }

                        StudioOverlayMode.CREATE -> {
                            BookingEditorScreen(
                                existingBooking = null,
                                existingBookings = allBookings,
                                generatedSerial = freshReceiptSerial,
                                packages = allPackages,
                                profile = studioProfile,
                                isSaving = isSaving,
                                prefillClientName = prefillClientName,
                                prefillClientPhone = prefillClientPhone,
                                prefillClientPhone2 = prefillClientPhone2,
                                prefillDateMillis = prefillDateMillis,
                                onSave = { newBooking, autoFollowUp ->
                                    viewModel.createBooking(newBooking, autoFollowUp) { createdId ->
                                        isCreatingBooking = false
                                        clearEditorPrefills()
                                        freshReceiptSerial = viewModel.generateReceiptNumber()
                                        activeDetailOpenFinance = false
                                        activeDetailBookingId = createdId
                                        selectTab(StudioTab.BOOKINGS)
                                    }
                                },
                                onCancel = {
                                    isCreatingBooking = false
                                    clearEditorPrefills()
                                },
                                modifier = constrainedModifier
                            )
                        }

                        StudioOverlayMode.DETAIL -> {
                            activeDetailBooking?.let { detailBooking ->
                                key(detailBooking.id) {
                                    val linkedTasks = remember(allTasks, detailBooking.id) {
                                        allTasks.filter { it.bookingId == detailBooking.id }
                                    }
                                    BookingDetailScreen(
                                        booking = detailBooking,
                                        linkedTasks = linkedTasks,
                                        profile = studioProfile,
                                        isSyncingSheets = isSyncingSheets,
                                        isSaving = isSaving,
                                        openFinanceInitially = activeDetailOpenFinance,
                                        onSyncPendingNow = { viewModel.refreshFromGoogleSheets(true) },
                                        onBack = {
                                            activeDetailBookingId = null
                                            activeDetailOpenFinance = false
                                        },
                                        onEditBooking = { bookingToEdit ->
                                            editingBookingId = bookingToEdit.id
                                        },
                                        onDuplicateBooking = { sourceBooking ->
                                            openNewBookingForClient(
                                                sourceBooking.clientName,
                                                com.example.data.StudioPhoneUtils.formatSheetPhoneColumn(
                                                    sourceBooking.clientPhone,
                                                    sourceBooking.clientPhone2
                                                )
                                            )
                                        },
                                        onRecordPayment = { booking, added, method ->
                                            viewModel.recordPayment(booking, added, method)
                                        },
                                        onUpdateDelivery = { booking, stage, link ->
                                            viewModel.updateBookingDelivery(booking, stage, link)
                                        },
                                        onReopenBooking = { booking ->
                                            viewModel.reopenCompletedBooking(booking)
                                        },
                                        onAddFollowUpTask = { task ->
                                            viewModel.saveFollowUpTask(task)
                                        },
                                        onToggleFollowUpTask = { task, done ->
                                            viewModel.toggleFollowUpTaskDone(task, done)
                                        },
                                        onDeleteFollowUpTask = { task ->
                                            viewModel.deleteFollowUpTask(task)
                                        },
                                        onUpdateStatus = { booking, status ->
                                            viewModel.updateBookingStatus(booking, status)
                                        },
                                        onUpdateReminder = { id, minutes ->
                                            viewModel.updateBookingReminder(id, minutes)
                                        },
                                        onDeleteBooking = { booking ->
                                            viewModel.deleteBooking(booking) {
                                                activeDetailBookingId = null
                                                activeDetailOpenFinance = false
                                            }
                                        },
                                        onShareFeedback = { msg -> viewModel.emitMessage(msg) },
                                        localMemberKey = viewModel.locationMemberKey,
                                        isLocationAutoTrackingEnabled = isLocationAutoTrackingEnabled,
                                        hasForegroundLocationPermission = hasForegroundLocationPermission,
                                        hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                                        onRequestLocationPermissions = requestLocationPermissions,
                                        onSaveVenueCoordinates = { targetBooking, rawInput, radius ->
                                            viewModel.setBookingVenueCoordinatesFromInput(targetBooking, rawInput, radius)
                                        },
                                        onManualCheckIn = { targetBooking ->
                                            viewModel.manualLocationCheckIn(targetBooking)
                                        },
                                        onManualCheckOut = { targetBooking ->
                                            viewModel.manualLocationCheckOut(targetBooking)
                                        },
                                        onEditManualSession = { targetBooking, totalMin, checkIn, checkOut, onSite ->
                                            viewModel.editManualLocationSession(
                                                booking = targetBooking,
                                                totalMinutes = totalMin,
                                                checkInMillis = checkIn,
                                                checkOutMillis = checkOut,
                                                isOnSite = onSite
                                            )
                                        },
                                        isDeviceLocationEnabled = isDeviceLocationEnabled,
                                        onOpenLocationSettings = { LocationTrackingPrefs.openDeviceLocationSettings(context) },
                                        onUseCurrentLocation = { targetBooking, radius ->
                                            viewModel.useCurrentLocationForBookingVenue(targetBooking, radius)
                                        },
                                        geofenceRuntime = geofenceRuntime,
                                        isCheckingProximity = isCheckingProximity,
                                        onCheckProximityNow = { targetBooking ->
                                            viewModel.checkCurrentProximityForBooking(targetBooking)
                                        },
                                        modifier = constrainedModifier
                                    )
                                }
                            }
                        }

                        StudioOverlayMode.NONE -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioBottomNavigationBar(
    currentTabProvider: () -> StudioTab,
    overdueFollowUps: Int,
    onSelectTab: (StudioTab) -> Unit
) {
    val activeTab = currentTabProvider()
    val appLanguage = LocalAppLanguage.current
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        StudioTab.entries.forEach { tab ->
            val selected = activeTab == tab
            val tabLabel = tab.displayLabel(appLanguage)
            NavigationBarItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    if (tab == StudioTab.FOLLOW_UPS && overdueFollowUps > 0) {
                        BadgedBox(
                            badge = {
                                Badge(containerColor = StudioCrimson, contentColor = Color.White) {
                                    Text("$overdueFollowUps")
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tabLabel
                            )
                        }
                    } else {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tabLabel
                        )
                    }
                },
                label = { Text(tabLabel, maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun StudioSideNavigationRail(
    currentTabProvider: () -> StudioTab,
    overdueFollowUps: Int,
    onSelectTab: (StudioTab) -> Unit
) {
    val activeTab = currentTabProvider()
    val appLanguage = LocalAppLanguage.current
    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
        StudioTab.entries.forEach { tab ->
            val selected = activeTab == tab
            val tabLabel = tab.displayLabel(appLanguage)
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectTab(tab) },
                icon = {
                    if (tab == StudioTab.FOLLOW_UPS && overdueFollowUps > 0) {
                        BadgedBox(
                            badge = {
                                Badge(containerColor = StudioCrimson, contentColor = Color.White) {
                                    Text("$overdueFollowUps")
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tabLabel
                            )
                        }
                    } else {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tabLabel
                        )
                    }
                },
                label = { Text(tabLabel) },
                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
            )
        }
    }
}

private fun Modifier.tabVisibility(isVisible: () -> Boolean): Modifier =
    this.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            if (isVisible()) {
                placeable.placeRelative(0, 0, zIndex = 1f)
            }
        }
    }
