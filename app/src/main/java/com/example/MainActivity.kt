package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import kotlinx.coroutines.flow.onEach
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
        handleIncomingIntent(intent)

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

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            appLanguage = appLanguage,
            onLanguageChange = onLanguageChange
        )
    } else {
        val uid = user.uid
        val userEmail = user.email
        val appContext = LocalContext.current.applicationContext
        val cachedSharedAccess = remember(uid) {
            StudioLocalSnapshotCache.loadSharedWorkspace(appContext, uid)
        }
        val sharedAccessFlow = remember(uid, userEmail) {
            val databaseId = appContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            StudioRepository(db).observeSharedWorkspaceAccess(userEmail)
                .onEach { access ->
                    StudioLocalSnapshotCache.saveSharedWorkspace(appContext, uid, access)
                }
        }
        val sharedAccess: SharedWorkspaceAccess? by sharedAccessFlow.collectAsStateWithLifecycle(
            initialValue = cachedSharedAccess
        )
        val workspaceOwnerId = sharedAccess?.ownerUid?.takeIf { it.isNotBlank() } ?: uid
        val isSharedWorkspace = workspaceOwnerId != uid

        key(uid, workspaceOwnerId) {
            AuthenticatedStudioShell(
                signedInUserId = uid,
                workspaceOwnerId = workspaceOwnerId,
                isSharedWorkspace = isSharedWorkspace,
                sharedOwnerEmail = sharedAccess?.ownerEmail,
                sharedStudioName = sharedAccess?.studioName,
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
        key = "${signedInUserId}_$workspaceOwnerId",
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
    val studioPulse by viewModel.studioPulseState.collectAsStateWithLifecycle()
    val smartPriorityItems by viewModel.smartPriorityItemsState.collectAsStateWithLifecycle()
    val aggregatedClients by viewModel.aggregatedClientsState.collectAsStateWithLifecycle()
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
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasNotifPermission = SessionReminderScheduler.hasNotificationPermission(context)
        viewModel.onAppResumed()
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

    // Keep local WorkManager reminders and Home Screen Widget synchronized off the UI thread
    LaunchedEffect(allBookings, studioProfile.studioName, studioProfile.currency, appLanguage, workspaceOwnerId) {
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

    // Keep continuous 15-minute background widget & cloud auto-refresh scheduled (even without Google Sheets)
    LaunchedEffect(workspaceOwnerId) {
        withContext(Dispatchers.IO) {
            WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(
                context = context,
                workspaceOwnerId = workspaceOwnerId
            )
        }
    }

    // Immediately flush latest orders to the Home Screen Widget when leaving the app
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        NextSessionWidgetUpdater.updateFromBookings(
            context = context,
            bookings = allBookings,
            studioName = studioProfile.studioName,
            currency = studioProfile.currency,
            workspaceOwnerId = workspaceOwnerId
        )
        WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(
            context = context,
            workspaceOwnerId = workspaceOwnerId
        )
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
    LaunchedEffect(bookingsState, activeDetailBookingId) {
        val targetId = activeDetailBookingId
        if (targetId != null && bookingsState is UiState.Success && allBookings.none { it.id == targetId }) {
            activeDetailBookingId = null
        }
    }
    var isCreatingBooking by rememberSaveable { mutableStateOf(false) }
    var editingBookingId by rememberSaveable { mutableStateOf<String?>(null) }
    var freshReceiptSerial by rememberSaveable { mutableStateOf(viewModel.generateReceiptNumber()) }
    var prefillDateMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var prefillClientName by rememberSaveable { mutableStateOf("") }
    var prefillClientPhone by rememberSaveable { mutableStateOf("") }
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
    }

    val openNewBookingEditor: () -> Unit = {
        clearEditorPrefills()
        freshReceiptSerial = viewModel.generateReceiptNumber()
        editingBookingId = null
        activeDetailBookingId = null
        isCreatingBooking = true
    }

    val openNewBookingForDate: (Long) -> Unit = { dateMillis ->
        clearEditorPrefills()
        prefillDateMillis = dateMillis
        freshReceiptSerial = viewModel.generateReceiptNumber()
        editingBookingId = null
        activeDetailBookingId = null
        isCreatingBooking = true
    }

    val openNewBookingForClient: (String, String) -> Unit = { name, phone ->
        clearEditorPrefills()
        prefillClientName = name
        prefillClientPhone = phone
        freshReceiptSerial = viewModel.generateReceiptNumber()
        editingBookingId = null
        activeDetailBookingId = null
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
                            allExpenses = allExpenses,
                            precomputedPulse = studioPulse,
                            clockMillis = clockMillis,
                            hasNotificationPermission = hasNotifPermission,
                            isRefreshingFromSheet = isRefreshingFromSheet,
                            onRefreshFromSheets = { viewModel.refreshFromGoogleSheets(true) },
                            onRequestNotificationPermission = requestNotifications,
                            onCreateNewBooking = openNewBookingEditor,
                            onOpenBooking = { booking ->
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
                                activeDetailBookingId = bookingId
                            },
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
                                activeDetailBookingId = bookingId
                            },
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
                                activeDetailBookingId = bookingId
                            },
                            onCreateBookingForClient = openNewBookingForClient,
                            onSaveExpense = { expense -> viewModel.saveExpense(expense) },
                            onDeleteExpense = { expense -> viewModel.deleteExpense(expense) },
                            onMarkPhotographerPaid = { bookingIds, name ->
                                viewModel.markPhotographerPaid(bookingIds, name)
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
                                SessionReminderScheduler.cancelAllScheduledReminders(context)
                                GoogleSheetsSyncScheduler.cancelPeriodicSync(context)
                                NextSessionWidgetUpdater.clearOnSignOut(context)
                                StudioLocalSnapshotCache.clearAll(context)
                                signOutGoogle(credentialManager, scope)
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
                                prefillDateMillis = prefillDateMillis,
                                onSave = { newBooking, autoFollowUp ->
                                    viewModel.createBooking(newBooking, autoFollowUp) { createdId ->
                                        isCreatingBooking = false
                                        clearEditorPrefills()
                                        freshReceiptSerial = viewModel.generateReceiptNumber()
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
                                val linkedTasks = remember(allTasks, detailBooking.id) {
                                    allTasks.filter { it.bookingId == detailBooking.id }
                                }
                                BookingDetailScreen(
                                    booking = detailBooking,
                                    linkedTasks = linkedTasks,
                                    profile = studioProfile,
                                    isSyncingSheets = isSyncingSheets,
                                    isSaving = isSaving,
                                    onSyncPendingNow = { viewModel.refreshFromGoogleSheets(true) },
                                    onBack = { activeDetailBookingId = null },
                                    onEditBooking = { bookingToEdit ->
                                        editingBookingId = bookingToEdit.id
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
                                        SessionReminderScheduler.cancelReminder(context, booking.id)
                                        viewModel.deleteBooking(booking) {
                                            activeDetailBookingId = null
                                        }
                                    },
                                    onShareFeedback = { msg -> viewModel.emitMessage(msg) },
                                    modifier = constrainedModifier
                                )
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
