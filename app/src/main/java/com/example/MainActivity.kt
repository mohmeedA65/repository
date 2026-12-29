package com.example

import android.Manifest
import android.content.Intent
import android.content.Context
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AdRecords
import com.example.ui.screens.BusinessAccess
import com.example.auth.StudioOwnership
import com.example.auth.StudioOwnershipProbe
import com.example.auth.signOutGoogle
import com.example.data.StoredRecords
import com.example.data.inPlainWords
import com.example.data.clearStudioStateOnDevice
import com.example.data.StudioAccessLinkCodec
import com.example.data.SharedWorkspaceAccess
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioRepository
import com.example.data.StudioRole
import com.example.data.StudioPermissions
import com.example.data.LocalStudioPermissions
import com.example.data.UiState
import com.example.location.LocationTrackingPrefs
import com.example.notifications.SessionReminderScheduler
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.GoogleSheetsSyncScheduler
import com.example.ui.BookingFilter
import com.example.ui.BookingListLogic
import com.example.ui.StudioViewModel
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.components.semanticEmeraldColor
import com.example.update.AppUpdateCheckScheduler
import com.example.update.AppUpdateInstallBus
import com.example.update.AppUpdateInstallEvent
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.PendingUpdateAlert
import com.example.widget.NextSessionWidgetUpdater
import com.example.widget.WidgetBackgroundRefreshScheduler
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BookingDetailScreen
import com.example.ui.screens.BookingEditorScreen
import com.example.ui.screens.BookingsClientsScreen
import com.example.ui.screens.BookingsViewMode
import com.example.ui.screens.FollowUpQueueScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.NotLinkedNotice
import com.example.ui.screens.PhotographerAccountScreen
import com.example.ui.screens.PhotographerHomeScreen
import com.example.ui.screens.photographerBanners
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
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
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

    fun displayLabel(language: AppLanguage, role: StudioRole = StudioRole.OWNER): String {
        if (role == StudioRole.PHOTOGRAPHER) {
            when (this) {
                HOME -> return if (language.isEnglish) "My orders" else "أوردراتي"
                SETTINGS -> return if (language.isEnglish) "Account" else "حسابي"
                else -> Unit
            }
        }
        return if (language.isEnglish) englishLabel else label
    }

    /** A photographer's app has two tabs only: their orders and their account. */
    fun isVisibleFor(permissions: StudioPermissions): Boolean = when (this) {
        FOLLOW_UPS -> permissions.canUseFollowUps
        BOOKINGS -> !permissions.seesOnlyAssignedBookings
        else -> true
    }
}

private enum class StudioOverlayMode { NONE, EDIT, CREATE, DETAIL }

class MainActivity : ComponentActivity() {
    private val notificationBookingIdFlow = MutableStateFlow<String?>(null)
    private val notificationUpdateEventFlow = MutableStateFlow<Pair<Long, PendingUpdateAlert?>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLocalization.load(this)
        SessionReminderScheduler.ensureChannel(this)
        AppUpdateManager.ensureUpdateNotificationChannel(this)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                AppUpdateInstallBus.events.collect { event ->
                    if (event is AppUpdateInstallEvent.ConfirmationRequired) {
                        runCatching { startActivity(event.confirmIntent) }
                    }
                }
            }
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
                        pendingUpdateNotificationFlow = notificationUpdateEventFlow.asStateFlow(),
                        onConsumeUpdateNotification = { notificationUpdateEventFlow.value = null },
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
                            val appCtx = applicationContext
                            lifecycleScope.launch(Dispatchers.IO) {
                                NextSessionWidgetUpdater.pushUpdates(appCtx)
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppUpdateInstallBus.isForegroundActivityActive = true
    }

    override fun onPause() {
        AppUpdateInstallBus.isForegroundActivityActive = false
        super.onPause()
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
        if (intent?.getBooleanExtra(AppUpdateManager.EXTRA_OPEN_APP_UPDATE, false) == true) {
            val parsedAlert = AppUpdateManager.parseAlertFromIntent(this, intent)
            if (parsedAlert != null) {
                notificationUpdateEventFlow.value = System.currentTimeMillis() to parsedAlert
            }
            intent.removeExtra(AppUpdateManager.EXTRA_OPEN_APP_UPDATE)
            intent.removeExtra(AppUpdateManager.EXTRA_INTERNAL_INTENT_TOKEN)
        }
    }
}

@Composable
fun AppContent(
    pendingNotificationBookingIdFlow: StateFlow<String?> = MutableStateFlow(null),
    onConsumeNotificationBookingId: () -> Unit = {},
    pendingUpdateNotificationFlow: StateFlow<Pair<Long, PendingUpdateAlert?>?> = MutableStateFlow(null),
    onConsumeUpdateNotification: () -> Unit = {},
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
                StoredRecords.forget()
            }
            // Tag crash reports with the Firebase uid (an opaque id, never the email) so a
            // crash can be matched to the account that hit it.
            runCatching { FirebaseCrashlytics.getInstance().setUserId(nextUser?.uid.orEmpty()) }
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
        var sharedAccessRetryEpoch by remember(uid) { mutableIntStateOf(0) }
        var sharedAccessResumeCount by remember(uid) { mutableIntStateOf(0) }
        // Until the first answer arrives, a new photographer could flash the wrong screen.
        var sharedAccessLoaded by remember(uid, sessionEpoch) { mutableStateOf(cachedSharedAccess != null) }
        var accessWaitElapsed by remember(uid, sessionEpoch) { mutableStateOf(false) }
        LaunchedEffect(uid, sessionEpoch) {
            kotlinx.coroutines.delay(8_000L)
            accessWaitElapsed = true
        }
        val sharedAccessFlow = remember(uid, userEmail, sessionEpoch, sharedAccessRetryEpoch) {
            val databaseId = appContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            StudioRepository(db).observeSharedWorkspaceAccess(userEmail).onEach { sharedAccessLoaded = true }
        }
        // Only the studio's own account gets the admin app; anyone else who signs in is a photographer.
        val ownershipFlow = remember(uid, sessionEpoch) {
            val db = FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
            StudioOwnershipProbe.observe(appContext, db, uid)
        }
        val ownership by ownershipFlow.collectAsStateWithLifecycle(
            initialValue = remember(uid) { StudioOwnershipProbe.initial(appContext, uid) }
        )
        val accessFromCloud: SharedWorkspaceAccess? by sharedAccessFlow.collectAsStateWithLifecycle(
            initialValue = cachedSharedAccess
        )
        // The admin can suspend a member: they then get a "suspended" screen, not the studio.
        val suspendedAccess = accessFromCloud?.takeIf { !it.active && it.accepted != false }
        val rawSharedAccess = accessFromCloud?.takeIf { it.active }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            if (sharedAccessResumeCount > 0 && rawSharedAccess == null) {
                sharedAccessRetryEpoch += 1
            }
            sharedAccessResumeCount += 1
        }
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
        // The owner sets the role; a change rebuilds the shell so listeners match what the rules allow.
        val memberRole = if (isSharedWorkspace) StudioRole.fromStored(activeSharedAccess?.role) else StudioRole.OWNER

        val signOutFromAnyScreen: () -> Unit = {
            clearStudioStateInBackground(appContext)
            signOutGoogle(
                context = appContext,
                credentialManager = androidx.credentials.CredentialManager.create(appContext),
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            )
            sessionEpoch += 1
        }

        if (suspendedAccess != null) {
            // A suspended member must stop getting this studio's reminders, venue alerts and widget.
            LaunchedEffect(uid, suspendedAccess.ownerEmail) { clearStudioStateInBackground(appContext) }
            SuspendedMemberScreen(
                studioName = suspendedAccess.studioName,
                ownerEmail = suspendedAccess.ownerEmail,
                onSignOut = signOutFromAnyScreen
            )
        } else if (activeSharedAccess == null && ownership != StudioOwnership.OWNER) {
            if (ownership == StudioOwnership.CHECKING || (!sharedAccessLoaded && !accessWaitElapsed)) {
                StudioLoadingScreen()
            } else {
                NotLinkedPhotographerScreen(
                    signedInUid = uid,
                    userEmail = userEmail.orEmpty(),
                    onJoined = {
                        inviteAcceptanceVersion += 1
                        sharedAccessRetryEpoch += 1
                    },
                    onSignOut = signOutFromAnyScreen,
                    appLanguage = appLanguage,
                    onLanguageChange = onLanguageChange
                )
            }
        } else key(uid, workspaceOwnerId, sessionEpoch, memberRole) {
            AuthenticatedStudioShell(
                signedInUserId = uid,
                workspaceOwnerId = workspaceOwnerId,
                memberRole = memberRole,
                sessionEpoch = sessionEpoch,
                onForceReloadSession = { sessionEpoch += 1 },
                isSharedWorkspace = isSharedWorkspace,
                sharedOwnerEmail = activeSharedAccess?.ownerEmail,
                sharedStudioName = activeSharedAccess?.studioName,
                userEmail = userEmail,
                pendingNotificationBookingIdFlow = pendingNotificationBookingIdFlow,
                onConsumeNotificationBookingId = onConsumeNotificationBookingId,
                pendingUpdateNotificationFlow = pendingUpdateNotificationFlow,
                onConsumeUpdateNotification = onConsumeUpdateNotification,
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
private fun SuspendedMemberScreen(studioName: String, ownerEmail: String, onSignOut: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp)
            .testTag("suspended_member_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = tr("حسابك موقوف مؤقتًا", "Your account is suspended"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = tr(
                    "مدير ${studioName.ifBlank { "الاستوديو" }} وقّف حسابك، فمش هتقدر تشوف الأوردرات لحد ما يرجّعه.${if (ownerEmail.isNotBlank()) "\nكلّمه على: $ownerEmail" else ""}",
                    "The manager of ${studioName.ifBlank { "the studio" }} suspended your account, so orders are hidden until they turn it back on.${if (ownerEmail.isNotBlank()) "\nContact: $ownerEmail" else ""}"
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            OutlinedButton(onClick = onSignOut, modifier = Modifier.testTag("suspended_sign_out")) {
                Text(tr("تسجيل الخروج", "Sign out"))
            }
        }
    }
}

@Composable
private fun AuthenticatedStudioShell(
    signedInUserId: String,
    workspaceOwnerId: String,
    memberRole: StudioRole,
    sessionEpoch: Int,
    onForceReloadSession: () -> Unit,
    isSharedWorkspace: Boolean,
    sharedOwnerEmail: String?,
    sharedStudioName: String?,
    userEmail: String?,
    pendingNotificationBookingIdFlow: StateFlow<String?>,
    onConsumeNotificationBookingId: () -> Unit,
    pendingUpdateNotificationFlow: StateFlow<Pair<Long, PendingUpdateAlert?>?>,
    onConsumeUpdateNotification: () -> Unit,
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
        key = "${signedInUserId}_${workspaceOwnerId}_${sessionEpoch}_${memberRole.raw}",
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
                    appContext = app.applicationContext,
                    memberRole = memberRole,
                    memberEmail = userEmail
                )
            }
        }
    )

    // Collect ONLY shell-level flows here; tab-specific flows are isolated inside each tab host
    // so typing in search, toggling filters, or receiving device/expense updates never recomposes other tabs.
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val kpis by viewModel.kpisState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val pendingUpdateAlert by viewModel.pendingUpdateAlert.collectAsStateWithLifecycle()
    val pendingNotificationBookingId by pendingNotificationBookingIdFlow.collectAsStateWithLifecycle()
    val pendingUpdateNotification by pendingUpdateNotificationFlow.collectAsStateWithLifecycle()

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
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        viewModel.onAppStopped()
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

    // Keep local reminders and Home Screen Widget synchronized ONLY when bookings are loaded
    // (never wiping the widget or cancelling reminders during UiState.Loading or UiState.Error).
    val isBookingsLoaded = bookingsState is UiState.Success || bookingsState is UiState.Empty
    LaunchedEffect(isBookingsLoaded, allBookings, studioProfile.studioName, studioProfile.currency, appLanguage, workspaceOwnerId) {
        if (!isBookingsLoaded) return@LaunchedEffect
        delay(250L)
        withContext(Dispatchers.IO) {
            NextSessionWidgetUpdater.updateFromBookings(
                context = context,
                bookings = allBookings,
                studioName = studioProfile.studioName,
                currency = studioProfile.currency,
                workspaceOwnerId = workspaceOwnerId
            )
            SessionReminderScheduler.syncReminders(context, allBookings, studioProfile.currency)
        }
    }

    // The background run every 15 minutes: orders, reminders, venue areas and an open check-in
    LaunchedEffect(workspaceOwnerId) {
        withContext(Dispatchers.IO) {
            AppUpdateCheckScheduler.schedulePeriodicCheck(
                context = context,
                workspaceOwnerId = workspaceOwnerId
            )
            WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(
                context = context,
                workspaceOwnerId = workspaceOwnerId
            )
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
    // Mount secondary tabs lazily on first visit (keeps startup instant and avoids composing unused screens)
    var visitedTabs by remember {
        val initialTab = Snapshot.withoutReadObservation { currentTabState.value }
        mutableStateOf(setOf(StudioTab.HOME, initialTab))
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

    // Handle app-update notification tap (opens the in-app Update Alert dialog immediately)
    LaunchedEffect(pendingUpdateNotification) {
        val payload = pendingUpdateNotification ?: return@LaunchedEffect
        viewModel.onUpdateNotificationTapped(payload.second)
        onConsumeUpdateNotification()
    }

    LaunchedEffect(editingBookingId) { if (editingBookingId == null) viewModel.onEditorClosed() }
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
        if (memberRole.permissions.canCreateAndEditBookings) {
            clearEditorPrefills()
            freshReceiptSerial = viewModel.generateReceiptNumber()
            editingBookingId = null
            activeDetailBookingId = null
            activeDetailOpenFinance = false
            isCreatingBooking = true
        }
    }

    val openNewBookingForDate: (Long) -> Unit = { dateMillis ->
        if (memberRole.permissions.canCreateAndEditBookings) {
            clearEditorPrefills()
            prefillDateMillis = dateMillis
            freshReceiptSerial = viewModel.generateReceiptNumber()
            editingBookingId = null
            activeDetailBookingId = null
            activeDetailOpenFinance = false
            isCreatingBooking = true
        }
    }

    val openNewBookingForClient: (String, String) -> Unit = { name, phone ->
        if (memberRole.permissions.canCreateAndEditBookings) {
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
    }

    val selectTab: (StudioTab) -> Unit = { requested ->
        val target = requested.takeIf { it.isVisibleFor(memberRole.permissions) } ?: StudioTab.HOME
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
    val constrainedModifier = remember { Modifier.widthIn(max = 720.dp) }
    val overlayMode = when {
        editingBooking != null -> StudioOverlayMode.EDIT
        isCreatingBooking -> StudioOverlayMode.CREATE
        activeDetailBooking != null -> StudioOverlayMode.DETAIL
        else -> StudioOverlayMode.NONE
    }

    val performSignOut: () -> Unit = {
        val appCtx = context.applicationContext ?: context
        clearStudioStateInBackground(appCtx)
        signOutGoogle(
            context = appCtx,
            credentialManager = credentialManager,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        )
        onForceReloadSession()
    }

    CompositionLocalProvider(LocalStudioPermissions provides memberRole.permissions) {
    Box(modifier = Modifier.fillMaxSize()) {
        // Base Scaffold stays mounted with its NavigationBar/Rail intact even when an overlay opens,
        // preventing innerPadding relayout cascades across underlying tabs on open/back transitions.
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (!useNavigationRail) {
                    StudioBottomNavigationBar(
                        currentTabProvider = { currentTabState.value },
                        overdueFollowUps = kpis.overdueFollowUps,
                        onSelectTab = selectTab,
                        onCreateBooking = openNewBookingEditor
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useNavigationRail) {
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
                    // Visited tabs remain warm in composition (preserving LazyList scroll state)
                    // while skipping measure & draw completely when hidden or covered by an overlay.
                    if (StudioTab.HOME in visitedTabs) {
                        Box(
                            modifier = Modifier
                                .tabVisibility { !isSubScreenOpen && currentTabState.value == StudioTab.HOME }
                                .fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            if (memberRole == StudioRole.PHOTOGRAPHER) {
                                PhotographerHomeHost(
                                    viewModel = viewModel,
                                    studioName = sharedStudioName?.takeIf { it.isNotBlank() } ?: studioProfile.studioName,
                                    hasNotificationPermission = hasNotifPermission,
                                    onRequestNotificationPermission = requestNotifications,
                                    hasLocationPermission = hasForegroundLocationPermission &&
                                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || hasBackgroundLocationPermission),
                                    onRequestLocationPermissions = requestLocationPermissions,
                                    onOpenOrder = { bookingId ->
                                        activeDetailOpenFinance = false
                                        activeDetailBookingId = bookingId
                                    },
                                    modifier = constrainedModifier
                                )
                            } else HomeTabHost(
                                viewModel = viewModel,
                                hasNotificationPermission = hasNotifPermission,
                                onRetry = onForceReloadSession,
                                onRequestNotificationPermission = requestNotifications,
                                onCreateNewBooking = openNewBookingEditor,
                                onOpenBooking = { booking ->
                                    activeDetailOpenFinance = false
                                    activeDetailBookingId = booking.id
                                },
                                onOpenFiltered = { filter ->
                                    viewModel.setFilter(filter)
                                    requestedBookingsViewMode = BookingsViewMode.LIST
                                    selectTab(StudioTab.BOOKINGS)
                                },
                                onOpenAllBookings = {
                                    viewModel.setFilter(BookingFilter.ALL)
                                    requestedBookingsViewMode = BookingsViewMode.LIST
                                    selectTab(StudioTab.BOOKINGS)
                                },
                                onOpenSettingsSection = { section, openExpense ->
                                    requestedManagementSection = section
                                    autoOpenAddExpense = openExpense
                                    selectTab(StudioTab.SETTINGS)
                                },
                                onOpenFollowUpsTab = { selectTab(StudioTab.FOLLOW_UPS) },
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
                            BookingsTabHost(
                                viewModel = viewModel,
                                requestedViewMode = requestedBookingsViewMode,
                                onConsumeRequestedViewMode = { requestedBookingsViewMode = null },
                                onBookingClick = { bookingId ->
                                    activeDetailOpenFinance = false
                                    activeDetailBookingId = bookingId
                                },
                                onRetry = onForceReloadSession,
                                onCreateBooking = openNewBookingEditor,
                                onCreateBookingForDate = openNewBookingForDate,
                                modifier = constrainedModifier
                            )
                        }
                    }

                    if (StudioTab.FOLLOW_UPS in visitedTabs) {
                        Box(
                            modifier = Modifier
                                .tabVisibility { !isSubScreenOpen && currentTabState.value == StudioTab.FOLLOW_UPS }
                                .fillMaxSize(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            FollowUpsTabHost(
                                viewModel = viewModel,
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
                            if (memberRole == StudioRole.PHOTOGRAPHER) {
                                val myAssignments by viewModel.myAssignments.collectAsStateWithLifecycle()
                                PhotographerAccountScreen(
                                    displayName = photographerDisplayName(myAssignments.values.firstOrNull()?.memberName, userEmail),
                                    email = userEmail.orEmpty(),
                                    studioName = sharedStudioName?.takeIf { it.isNotBlank() } ?: studioProfile.studioName,
                                    versionName = BuildConfig.VERSION_NAME,
                                    appLanguage = appLanguage,
                                    onLanguageChange = onLanguageChange,
                                    themeMode = themeMode,
                                    onThemeModeChange = onThemeModeChange,
                                    hasLocationPermission = hasForegroundLocationPermission &&
                                        (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || hasBackgroundLocationPermission),
                                    isDeviceLocationEnabled = isDeviceLocationEnabled,
                                    onRequestLocationPermissions = requestLocationPermissions,
                                    onOpenLocationSettings = { LocationTrackingPrefs.openDeviceLocationSettings(context) },
                                    hasNotificationPermission = hasNotifPermission,
                                    onRequestNotificationPermission = requestNotifications,
                                    appUpdateState = appUpdateState,
                                    onCheckForUpdate = { viewModel.checkForAppUpdate(manual = true) },
                                    onInstallUpdate = { viewModel.downloadAndInstallAppUpdate() },
                                    onSignOut = performSignOut,
                                    modifier = constrainedModifier
                                )
                            } else SettingsTabHost(
                                viewModel = viewModel,
                                userEmail = userEmail,
                                isTabActiveProvider = { !isSubScreenOpen && currentTabState.value == StudioTab.SETTINGS },
                                hasNotificationPermission = hasNotifPermission,
                                hasForegroundLocationPermission = hasForegroundLocationPermission,
                                hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                                isDeviceLocationEnabled = isDeviceLocationEnabled,
                                isSharedWorkspace = isSharedWorkspace,
                                sharedOwnerEmail = sharedOwnerEmail,
                                sharedStudioName = sharedStudioName,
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
                                onRequestLocationPermissions = requestLocationPermissions,
                                onOpenLocationSettings = { LocationTrackingPrefs.openDeviceLocationSettings(context) },
                                onRequestNotificationPermission = requestNotifications,
                                onForceReloadSession = onForceReloadSession,
                                onSignOut = performSignOut,
                                modifier = constrainedModifier
                            )
                        }
                    }
                }
            }
        }

        // Full-screen opaque overlay rendered cleanly above Scaffold so opening/closing
        // Booking Detail or Editor never unmounts BottomBar or triggers tab relayouts.
        AnimatedContent(
            targetState = overlayMode,
            transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(80)) },
            label = "studio_overlay_transition",
            modifier = Modifier.fillMaxSize()
        ) { mode ->
            if (mode != StudioOverlayMode.NONE) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .imePadding(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        OverlaySubScreenHost(
                            mode = mode,
                            viewModel = viewModel,
                            editingBooking = editingBooking,
                            activeDetailBooking = activeDetailBooking,
                            activeDetailOpenFinance = activeDetailOpenFinance,
                            freshReceiptSerial = freshReceiptSerial,
                            prefillClientName = prefillClientName,
                            prefillClientPhone = prefillClientPhone,
                            prefillClientPhone2 = prefillClientPhone2,
                            prefillDateMillis = prefillDateMillis,
                            hasForegroundLocationPermission = hasForegroundLocationPermission,
                            hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                            isDeviceLocationEnabled = isDeviceLocationEnabled,
                            onRequestLocationPermissions = requestLocationPermissions,
                            onOpenLocationSettings = { LocationTrackingPrefs.openDeviceLocationSettings(context) },
                            onFinishEdit = { updatedId ->
                                editingBookingId = null
                                activeDetailBookingId = updatedId
                            },
                            onCancelEdit = { editingBookingId = null },
                            onFinishCreate = { createdId ->
                                isCreatingBooking = false
                                clearEditorPrefills()
                                freshReceiptSerial = viewModel.generateReceiptNumber()
                                activeDetailOpenFinance = false
                                activeDetailBookingId = createdId
                                selectTab(StudioTab.BOOKINGS)
                            },
                            onCancelCreate = {
                                isCreatingBooking = false
                                clearEditorPrefills()
                            },
                            onCloseDetail = {
                                activeDetailBookingId = null
                                activeDetailOpenFinance = false
                            },
                            onStartEdit = { bookingToEdit ->
                                editingBookingId = bookingToEdit.id
                            },
                            onDuplicateBooking = openNewBookingForClient,
                            onOpenTeamDevices = {
                                editingBookingId = null
                                isCreatingBooking = false
                                activeDetailBookingId = null
                                requestedManagementSection = SettingsSection.TEAM_ACCESS
                                autoOpenAddExpense = false
                                selectTab(StudioTab.SETTINGS)
                            },
                            modifier = constrainedModifier
                        )
                    }
                }
            }
        }

        // Unified Snackbar layer rendered above both main tabs and full-screen overlays
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = if (!useNavigationRail && !isSubScreenOpen) 96.dp else 8.dp)
        )
    }

    // Live in-app update dialog when an older version receives an update alert or taps the notification
    pendingUpdateAlert?.let { alert ->
        UpdateAvailableAlertDialog(
            alert = alert,
            appUpdateState = appUpdateState,
            onDownloadAndInstall = { viewModel.downloadAndInstallAppUpdate() },
            onOpenUpdateCenter = {
                viewModel.dismissPendingUpdateAlert()
                editingBookingId = null
                isCreatingBooking = false
                activeDetailBookingId = null
                requestedManagementSection = SettingsSection.TEAM_ACCESS
                autoOpenAddExpense = false
                selectTab(StudioTab.SETTINGS)
            },
            onDismiss = { viewModel.dismissPendingUpdateAlert() }
        )
    }
    }
}

/** The name a photographer is greeted by: what the admin called them, else their Google name. */
private fun photographerDisplayName(memberName: String?, email: String?): String =
    memberName?.trim()?.takeIf { it.isNotEmpty() }
        ?: Firebase.auth.currentUser?.displayName?.trim()?.takeIf { it.isNotEmpty() }
        ?: email?.substringBefore('@')?.takeIf { it.isNotBlank() }
        ?: AppLocalization.tr("مصور", "Photographer")

@Composable
private fun PhotographerHomeHost(
    viewModel: StudioViewModel,
    studioName: String,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    hasLocationPermission: Boolean,
    onRequestLocationPermissions: () -> Unit,
    onOpenOrder: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val myAssignments by viewModel.myAssignments.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val clockMillis by viewModel.clockMillis.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val displayName = remember(myAssignments) {
        photographerDisplayName(myAssignments.values.firstOrNull()?.memberName, Firebase.auth.currentUser?.email)
    }
    val context = LocalContext.current
    var isBackgroundAllowed by remember { mutableStateOf(WidgetBackgroundRefreshScheduler.isIgnoringBatteryOptimizations(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isBackgroundAllowed = WidgetBackgroundRefreshScheduler.isIgnoringBatteryOptimizations(context)
    }
    PhotographerHomeScreen(
        displayName = displayName,
        studioName = studioName,
        assignments = myAssignments.values,
        currency = studioProfile.currency.ifBlank { "ج.م" },
        nowMillis = clockMillis,
        onOpenOrder = onOpenOrder,
        onMark = { bookingId, status -> viewModel.markMyAssignment(bookingId, status) },
        onRecordCollection = { bookingId, amount -> viewModel.recordMyClientCollection(bookingId, amount) },
        banners = {
            photographerBanners(
                appUpdateState = appUpdateState,
                onUpdate = { viewModel.downloadAndInstallAppUpdate() },
                needsLocation = !hasLocationPermission,
                onEnableLocation = onRequestLocationPermissions,
                needsNotifications = !hasNotificationPermission,
                onEnableNotifications = onRequestNotificationPermission,
                needsBackground = !isBackgroundAllowed,
                onAllowBackground = { WidgetBackgroundRefreshScheduler.openBatteryOptimizationSettings(context) }
            )
        },
        modifier = modifier
    )
}

/**
 * Someone who signed in but is not on the team: the photographer app with no orders yet, and how
 * to get added. Never the admin's studio screens.
 */
@Composable
private fun NotLinkedPhotographerScreen(
    signedInUid: String,
    userEmail: String,
    onJoined: () -> Unit,
    onSignOut: () -> Unit,
    appLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isJoining by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val displayName = remember(userEmail) { photographerDisplayName(null, userEmail) }
    val nowMillis = remember { System.currentTimeMillis() }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            PhotographerHomeScreen(
                displayName = displayName,
                studioName = context.getString(R.string.app_name),
                assignments = emptyList(),
                currency = "ج.م",
                nowMillis = nowMillis,
                onOpenOrder = {},
                onMark = { _, _ -> },
                notLinked = NotLinkedNotice(
                    email = userEmail,
                    onShareEmail = {
                        val text = AppLocalization.tr(
                            "أنا $displayName، ضيفني على فريق الاستوديو في التطبيق بالإيميل ده:\n$userEmail",
                            "This is $displayName. Please add me to the studio team in the app with this email:\n$userEmail"
                        )
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_TEXT, text)
                        runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
                    },
                    onCopyEmail = {
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("email", userEmail))
                        android.widget.Toast.makeText(context, AppLocalization.tr("اتنسخ الإيميل ✓", "Email copied ✓"), android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onJoinWithCode = { rawCode ->
                        val payload = StudioAccessLinkCodec.decode(rawCode)
                        if (payload == null || payload.ownerUid.isBlank() || payload.teamLinkToken.length < 16 || payload.ownerUid == signedInUid) {
                            android.widget.Toast.makeText(
                                context,
                                AppLocalization.tr("الكود ده مش صحيح. انسخ كود الدعوة كله من الرسالة.", "That code is not valid. Copy the whole invite code."),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        } else {
                            isJoining = true
                            scope.launch {
                                val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                                val result = StudioRepository(db).joinWorkspaceViaTeamLinkToken(
                                    ownerUid = payload.ownerUid,
                                    ownerEmail = payload.ownerEmail,
                                    studioName = payload.studioName,
                                    teamLinkToken = payload.teamLinkToken,
                                    memberLabel = displayName
                                )
                                isJoining = false
                                result.onSuccess { access ->
                                    val appCtx = context.applicationContext
                                    StudioLocalSnapshotCache.saveSharedWorkspace(appCtx, signedInUid, access)
                                    StudioLocalSnapshotCache.markSharedWorkspaceAccepted(appCtx, signedInUid, access.ownerUid, true)
                                    WidgetBackgroundRefreshScheduler.saveWorkspaceOwnerId(appCtx, access.ownerUid)
                                    onJoined()
                                }.onFailure { err ->
                                    android.widget.Toast.makeText(
                                        context,
                                        err.inPlainWords("تعذر الانضمام للفريق", "Could not join the team"),
                                        android.widget.Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                        }
                    },
                    isJoining = isJoining
                ),
                headerAction = {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("not_linked_menu")) {
                            Icon(Icons.Filled.Settings, contentDescription = AppLocalization.tr("الحساب", "Account"), tint = Color.White)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (appLanguage.isEnglish) "العربية" else "English") },
                                onClick = {
                                    menuOpen = false
                                    onLanguageChange(if (appLanguage.isEnglish) AppLanguage.ARABIC else AppLanguage.ENGLISH)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(AppLocalization.tr("تسجيل الخروج", "Sign out")) },
                                onClick = {
                                    menuOpen = false
                                    onSignOut()
                                },
                                modifier = Modifier.testTag("not_linked_sign_out")
                            )
                        }
                    }
                },
                modifier = Modifier.widthIn(max = 720.dp)
            )
        }
    }
}

@Composable
private fun StudioLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun HomeTabHost(
    viewModel: StudioViewModel,
    hasNotificationPermission: Boolean,
    onRetry: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onCreateNewBooking: () -> Unit,
    onOpenBooking: (com.example.data.Booking) -> Unit,
    onOpenFiltered: (BookingFilter) -> Unit,
    onOpenAllBookings: () -> Unit,
    onOpenSettingsSection: (SettingsSection, Boolean) -> Unit,
    onOpenFollowUpsTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val kpis by viewModel.kpisState.collectAsStateWithLifecycle()
    val clockMillis by viewModel.clockMillis.collectAsStateWithLifecycle()
    val isRefreshingFromSheet by viewModel.isRefreshingFromSheet.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val teamMembers by viewModel.studioMembers.collectAsStateWithLifecycle()

    val paidAmountsToReview by viewModel.paidAmountsToReview.collectAsStateWithLifecycle()
    HomeDashboardScreen(
        bookingsState = bookingsState,
        profile = studioProfile,
        kpis = kpis,
        clockMillis = clockMillis,
        hasNotificationPermission = hasNotificationPermission,
        isRefreshingFromSheet = isRefreshingFromSheet,
        onRefreshFromSheets = { viewModel.refreshFromGoogleSheets(true) },
        onRetry = onRetry,
        onRequestNotificationPermission = onRequestNotificationPermission,
        onCreateNewBooking = onCreateNewBooking,
        onOpenBooking = onOpenBooking,
        onOpenFiltered = onOpenFiltered,
        onOpenAllBookings = onOpenAllBookings,
        onOpenSettings = { onOpenSettingsSection(SettingsSection.SHEETS, false) },
        onOpenFollowUpsTab = onOpenFollowUpsTab,
        onOpenAppearance = { onOpenSettingsSection(SettingsSection.APPEARANCE, false) },
        onQuickAddExpense = { onOpenSettingsSection(SettingsSection.ANALYTICS, true) },
        onOpenClients = { onOpenSettingsSection(SettingsSection.CLIENTS, false) },
        onOpenAnalytics = { onOpenSettingsSection(SettingsSection.ANALYTICS, false) },
        appUpdateState = appUpdateState,
        onDownloadAndInstallUpdate = { viewModel.downloadAndInstallAppUpdate() },
        onOpenTeamDevices = { onOpenSettingsSection(SettingsSection.TEAM_ACCESS, false) },
        memberNames = teamMembers.associate { it.memberEmail.trim().lowercase() to it.label.trim() },
        paidAmountsToReview = paidAmountsToReview,
        modifier = modifier
    )
}

@Composable
private fun BookingsTabHost(
    viewModel: StudioViewModel,
    requestedViewMode: BookingsViewMode?,
    onConsumeRequestedViewMode: () -> Unit,
    onBookingClick: (String) -> Unit,
    onRetry: () -> Unit,
    onCreateBooking: () -> Unit,
    onCreateBookingForDate: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val clockMillis by viewModel.clockMillis.collectAsStateWithLifecycle()
    val isRefreshingFromSheet by viewModel.isRefreshingFromSheet.collectAsStateWithLifecycle()
    var currentBookingsViewMode by rememberSaveable { mutableStateOf(BookingsViewMode.CALENDAR) }
    val haptic = LocalHapticFeedback.current
    val studioTheme = LocalStudioTheme.current
    val newBookingLabel = tr("حجز جديد", "New Booking")

    Box(modifier = Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        BookingsClientsScreen(
            bookingsState = bookingsState,
            profile = studioProfile,
            searchQuery = searchQuery,
            selectedFilter = selectedFilter,
            clockMillis = clockMillis,
            isRefreshing = isRefreshingFromSheet,
            requestedViewMode = requestedViewMode,
            onConsumeRequestedViewMode = onConsumeRequestedViewMode,
            onRefreshFromSheet = { viewModel.refreshFromGoogleSheets(true) },
            onSearchQueryChange = viewModel::setSearchQuery,
            onFilterChange = viewModel::setFilter,
            onBookingClick = onBookingClick,
            onRetry = onRetry,
            onCreateBooking = onCreateBooking,
            onCreateBookingForDate = onCreateBookingForDate,
            onViewModeChanged = { currentBookingsViewMode = it },
            modifier = modifier
        )
        androidx.compose.animation.AnimatedVisibility(
            visible = LocalConfiguration.current.screenWidthDp >= 600 &&
                currentBookingsViewMode == BookingsViewMode.LIST &&
                LocalStudioPermissions.current.canCreateAndEditBookings,
            enter = fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.90f),
            exit = fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.90f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            ExtendedFloatingActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCreateBooking()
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

@Composable
private fun FollowUpsTabHost(
    viewModel: StudioViewModel,
    onOpenBookingById: (String) -> Unit,
    onOpenBookingFinanceById: (String) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val followUpsState by viewModel.followUpsState.collectAsStateWithLifecycle()
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val followUpFilter by viewModel.followUpFilter.collectAsStateWithLifecycle()
    val smartPriorityItems by viewModel.smartPriorityItemsState.collectAsStateWithLifecycle()
    val clockMillis by viewModel.clockMillis.collectAsStateWithLifecycle()
    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()

    FollowUpQueueScreen(
        followUpsState = followUpsState,
        bookings = allBookings,
        profile = studioProfile,
        selectedFilter = followUpFilter,
        precomputedPriorityItems = smartPriorityItems,
        clockMillis = clockMillis,
        onFilterSelect = viewModel::setFollowUpFilter,
        onToggleDone = { task, done -> viewModel.toggleFollowUpTaskDone(task, done) },
        onSaveTask = { task -> viewModel.saveFollowUpTask(task) },
        onDeleteTask = { task -> viewModel.deleteFollowUpTask(task) },
        onOpenBookingById = onOpenBookingById,
        onOpenBookingFinanceById = onOpenBookingFinanceById,
        onRetry = onRetry,
        modifier = modifier
    )
}

@Composable
private fun SettingsTabHost(
    viewModel: StudioViewModel,
    userEmail: String?,
    isTabActiveProvider: () -> Boolean,
    hasNotificationPermission: Boolean,
    hasForegroundLocationPermission: Boolean,
    hasBackgroundLocationPermission: Boolean,
    isDeviceLocationEnabled: Boolean,
    isSharedWorkspace: Boolean,
    sharedOwnerEmail: String?,
    sharedStudioName: String?,
    themeStyle: AppThemeStyle,
    themeMode: AppThemeMode,
    appLanguage: AppLanguage,
    onThemeStyleChange: (AppThemeStyle) -> Unit,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    requestedSection: SettingsSection?,
    autoOpenAddExpense: Boolean,
    onConsumeNavigationRequest: () -> Unit,
    onBookingClick: (String) -> Unit,
    onCreateBookingForClient: (String, String) -> Unit,
    onRequestLocationPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onForceReloadSession: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val packagesState by viewModel.packagesState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val kpis by viewModel.kpisState.collectAsStateWithLifecycle()
    val businessState by viewModel.businessState.collectAsStateWithLifecycle()
    val clientSources by viewModel.clientSources.collectAsStateWithLifecycle()
    val aggregatedClients by viewModel.aggregatedClientsState.collectAsStateWithLifecycle()
    val clockMillis by viewModel.clockMillis.collectAsStateWithLifecycle()
    val isSyncingSheets by viewModel.isSyncingSheets.collectAsStateWithLifecycle()
    val isRefreshingFromSheet by viewModel.isRefreshingFromSheet.collectAsStateWithLifecycle()
    val sheetsTestResult by viewModel.sheetsTestResult.collectAsStateWithLifecycle()
    val sheetIssues by viewModel.sheetIssues.collectAsStateWithLifecycle()
    val accessCodeStatus by viewModel.accessCodeStatus.collectAsStateWithLifecycle()
    val studioMembers by viewModel.studioMembers.collectAsStateWithLifecycle()
    val connectedDevices by viewModel.connectedDevices.collectAsStateWithLifecycle()
    val workspaceSyncState by viewModel.workspaceSyncState.collectAsStateWithLifecycle()
    val appUpdateState by viewModel.appUpdateState.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isLocationAutoTrackingEnabled by viewModel.locationAutoTrackingEnabled.collectAsStateWithLifecycle()
    val deviceMemberName by viewModel.deviceMemberName.collectAsStateWithLifecycle()
    val geofenceRuntime by viewModel.geofenceRuntime.collectAsStateWithLifecycle()
    val cloudLocationRulesPending by viewModel.cloudLocationRulesPending.collectAsStateWithLifecycle()
    val livePresenceError by viewModel.livePresenceError.collectAsStateWithLifecycle()

    val crewAssignmentsByBooking by viewModel.crewAssignmentsByBooking.collectAsStateWithLifecycle()

    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val allExpenses = (expensesState as? UiState.Success)?.data.orEmpty()

    StudioManagementScreen(
        bookings = allBookings,
        expenses = allExpenses,
        packagesState = packagesState,
        profile = studioProfile,
        kpis = kpis,
        userEmail = userEmail,
        precomputedClients = aggregatedClients,
        isTabActiveProvider = isTabActiveProvider,
        clockMillis = clockMillis,
        hasNotificationPermission = hasNotificationPermission,
        isSyncingSheets = isSyncingSheets || isRefreshingFromSheet,
        sheetsTestResult = sheetsTestResult,
        sheetIssues = sheetIssues,
        accessCodeStatus = accessCodeStatus,
        studioMembers = studioMembers,
        connectedDevices = connectedDevices,
        localDeviceId = viewModel.localDeviceId,
        localDeviceName = viewModel.localDeviceName,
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
        crewAssignmentsByBooking = crewAssignmentsByBooking,
        requestedSection = requestedSection,
        autoOpenAddExpense = autoOpenAddExpense,
        onConsumeNavigationRequest = onConsumeNavigationRequest,
        onBookingClick = onBookingClick,
        onCreateBookingForClient = onCreateBookingForClient,
        onSaveExpense = { expense -> viewModel.saveExpense(expense) },
        onDeleteExpense = { expense -> viewModel.deleteExpense(expense) },
        onMarkPhotographerPaid = { bookingIds, assignmentIds, name, paid ->
            viewModel.markPhotographerPaid(bookingIds, name, paid, assignmentIds)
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
        bookingImport = viewModel.bookingImport,
        business = if (LocalStudioPermissions.current.canSeeProfitAndExpenses) {
            BusinessAccess(
                state = businessState,
                sources = clientSources,
                adImport = viewModel.adImport,
                onSource = viewModel::setClientSource,
                onSaveAds = viewModel::saveAdRecords,
                onDeleteAds = viewModel::deleteAdRecords
            )
        } else {
            null
        },
        onApplyAccessCode = { code, onDone ->
            viewModel.applyStudioAccessCode(code) {
                onDone()
                onForceReloadSession()
            }
        },
        onGrantMemberAccess = { email, label, role, onDone ->
            viewModel.grantStudioMemberAccess(email, label, role, onDone)
        },
        onRevokeMemberAccess = { email ->
            viewModel.revokeStudioMemberAccess(email)
        },
        onChangeMemberRole = { email, role ->
            viewModel.changeStudioMemberRole(email, role)
        },
        onSetMemberActive = { email, active ->
            viewModel.setStudioMemberActive(email, active)
        },
        onLeaveSharedWorkspace = {
            viewModel.leaveSharedWorkspace {
                onForceReloadSession()
            }
        },
        onTriggerUnifiedSync = { viewModel.triggerUnifiedSyncAcrossDevices() },
        onCheckAppUpdate = { viewModel.checkForAppUpdate(manual = true) },
        onDownloadAndInstallUpdate = { viewModel.downloadAndInstallAppUpdate() },
        onBroadcastAppUpdate = { versionName, versionCode, apkUrl, notes, onDone ->
            viewModel.broadcastUnifiedAppUpdate(versionName, versionCode, apkUrl, notes, onDone)
        },
        onRemoveConnectedDevice = { deviceId ->
            viewModel.removeConnectedDevice(deviceId)
        },
        onEnsureTeamLinkToken = { viewModel.ensureTeamLinkToken() },
        isLocationAutoTrackingEnabled = isLocationAutoTrackingEnabled,
        deviceMemberName = deviceMemberName,
        hasForegroundLocationPermission = hasForegroundLocationPermission,
        hasBackgroundLocationPermission = hasBackgroundLocationPermission,
        isDeviceLocationEnabled = isDeviceLocationEnabled,
        geofenceRuntime = geofenceRuntime,
        cloudLocationRulesPending = cloudLocationRulesPending,
        livePresenceError = livePresenceError,
        onToggleLocationAutoTracking = { enabled ->
            viewModel.setLocationAutoTrackingEnabled(enabled)
        },
        onSaveDeviceMemberName = { name ->
            viewModel.setDeviceMemberName(name)
        },
        onRequestLocationPermissions = onRequestLocationPermissions,
        onOpenLocationSettings = onOpenLocationSettings,
        onRequestNotificationPermission = onRequestNotificationPermission,
        onSendTestNotification = {
            if (!hasNotificationPermission) {
                onRequestNotificationPermission()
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
        onSignOut = onSignOut,
        onRetryCloudSync = { viewModel.retryCloudTeamSync() },
        onPingLiveTeam = { viewModel.pingConnectedDevicesNow() },
        modifier = modifier.imePadding()
    )
}

@Composable
private fun OverlaySubScreenHost(
    mode: StudioOverlayMode,
    viewModel: StudioViewModel,
    editingBooking: com.example.data.Booking?,
    activeDetailBooking: com.example.data.Booking?,
    activeDetailOpenFinance: Boolean,
    freshReceiptSerial: String,
    prefillClientName: String,
    prefillClientPhone: String,
    prefillClientPhone2: String,
    prefillDateMillis: Long?,
    hasForegroundLocationPermission: Boolean,
    hasBackgroundLocationPermission: Boolean,
    isDeviceLocationEnabled: Boolean,
    onRequestLocationPermissions: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onFinishEdit: (String) -> Unit,
    onCancelEdit: () -> Unit,
    onFinishCreate: (String) -> Unit,
    onCancelCreate: () -> Unit,
    onCloseDetail: () -> Unit,
    onStartEdit: (com.example.data.Booking) -> Unit,
    onDuplicateBooking: (String, String) -> Unit,
    onOpenTeamDevices: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val bookingsState by viewModel.bookingsState.collectAsStateWithLifecycle()
    val followUpsState by viewModel.followUpsState.collectAsStateWithLifecycle()
    val packagesState by viewModel.packagesState.collectAsStateWithLifecycle()
    val studioProfile by viewModel.studioProfile.collectAsStateWithLifecycle()
    val isSyncingSheets by viewModel.isSyncingSheets.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val isLocationAutoTrackingEnabled by viewModel.locationAutoTrackingEnabled.collectAsStateWithLifecycle()
    val geofenceRuntime by viewModel.geofenceRuntime.collectAsStateWithLifecycle()
    val isCheckingProximity by viewModel.isCheckingProximity.collectAsStateWithLifecycle()
    val connectedDevices by viewModel.connectedDevices.collectAsStateWithLifecycle()
    val cloudLocationRulesPending by viewModel.cloudLocationRulesPending.collectAsStateWithLifecycle()
    val teamMembers by viewModel.studioMembers.collectAsStateWithLifecycle()
    val myAssignments by viewModel.myAssignments.collectAsStateWithLifecycle()
    val crewAssignmentsByBooking by viewModel.crewAssignmentsByBooking.collectAsStateWithLifecycle()

    val allBookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val allTasks = (followUpsState as? UiState.Success)?.data.orEmpty()
    val allPackages = (packagesState as? UiState.Success)?.data.orEmpty()

    val clientSources by viewModel.clientSources.collectAsStateWithLifecycle()
    // Empty for whoever may not see expenses, so a manager is never shown the campaigns.
    val expensesState by viewModel.expensesState.collectAsStateWithLifecycle()
    val campaigns = remember(expensesState) { AdRecords.campaignNames((expensesState as? UiState.Success)?.data.orEmpty()) }

    val canEditBookings = LocalStudioPermissions.current.canCreateAndEditBookings
    when (mode) {
        StudioOverlayMode.EDIT -> if (canEditBookings) {
            editingBooking?.let { bookingToEdit ->
                LaunchedEffect(bookingToEdit.id) { viewModel.onEditorOpened(bookingToEdit) }
                BookingEditorScreen(
                    existingBooking = bookingToEdit,
                    existingBookings = allBookings,
                    generatedSerial = bookingToEdit.receiptNumber,
                    packages = allPackages,
                    profile = studioProfile,
                    isSaving = isSaving,
                    teamMembers = teamMembers,
                    onFeedback = { msg -> viewModel.emitMessage(msg) },
                    clientSource = clientSources.of(bookingToEdit.id),
                    campaigns = campaigns,
                    onSaveWithSource = { updated, _, source ->
                        viewModel.updateBooking(updated) {
                            source?.let { viewModel.setClientSource(updated.id, it.kind, it.campaign) }
                            onFinishEdit(updated.id)
                        }
                    },
                    onCancel = onCancelEdit,
                    modifier = modifier
                )
            }
        }

        StudioOverlayMode.CREATE -> if (canEditBookings) {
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
                teamMembers = teamMembers,
                onFeedback = { msg -> viewModel.emitMessage(msg) },
                campaigns = campaigns,
                onSaveWithSource = { newBooking, autoFollowUp, source ->
                    viewModel.createBooking(newBooking, autoFollowUp) { createdId ->
                        source?.let { viewModel.setClientSource(createdId, it.kind, it.campaign) }
                        onFinishCreate(createdId)
                    }
                },
                onCancel = onCancelCreate,
                modifier = modifier
            )
        }

        StudioOverlayMode.DETAIL -> {
            activeDetailBooking?.let { detailBooking ->
                key(detailBooking.id) {
                    val linkedTasks = remember(allTasks, detailBooking.id) {
                        allTasks.filter { it.bookingId == detailBooking.id }
                    }
                    val paidAmountsToReview by viewModel.paidAmountsToReview.collectAsStateWithLifecycle()
                    val paymentEntries by remember(detailBooking.id) { viewModel.paymentEntries(detailBooking.id) }
                        .collectAsStateWithLifecycle(emptyList())
                    BookingDetailScreen(
                        booking = detailBooking,
                        linkedTasks = linkedTasks,
                        profile = studioProfile,
                        isSyncingSheets = isSyncingSheets,
                        isSaving = isSaving,
                        openFinanceInitially = activeDetailOpenFinance,
                        onSyncPendingNow = { viewModel.refreshFromGoogleSheets(true) },
                        onBack = onCloseDetail,
                        onEditBooking = onStartEdit,
                        onDuplicateBooking = { sourceBooking ->
                            onDuplicateBooking(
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
                        paidAmountToReview = paidAmountsToReview.lastOrNull { it.path.endsWith("/bookings/${detailBooking.id}") },
                        onAnswerPaidAmount = viewModel::answerPaidAmount,
                        paymentEntries = paymentEntries,
                        sameReceipt = remember(allBookings, detailBooking) { BookingListLogic.sameReceipt(detailBooking, allBookings) },
                        onGiveNewReceipt = { viewModel.giveNewReceiptNumber(detailBooking) },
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
                                onCloseDetail()
                            }
                        },
                        onShareFeedback = { msg -> viewModel.emitMessage(msg) },
                        localMemberKey = viewModel.locationMemberKey,
                        isLocationAutoTrackingEnabled = isLocationAutoTrackingEnabled,
                        hasForegroundLocationPermission = hasForegroundLocationPermission,
                        hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                        onRequestLocationPermissions = onRequestLocationPermissions,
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
                        onOpenLocationSettings = onOpenLocationSettings,
                        onUseCurrentLocation = { targetBooking, radius ->
                            viewModel.useCurrentLocationForBookingVenue(targetBooking, radius)
                        },
                        geofenceRuntime = geofenceRuntime,
                        isCheckingProximity = isCheckingProximity,
                        onCheckProximityNow = { targetBooking ->
                            viewModel.checkCurrentProximityForBooking(targetBooking)
                        },
                        connectedDevices = connectedDevices,
                        cloudLocationRulesPending = cloudLocationRulesPending,
                        onRetryCloudSync = { viewModel.retryCloudTeamSync() },
                        onOpenTeamDevices = onOpenTeamDevices,
                        myAssignment = myAssignments[detailBooking.id],
                        onMarkMyAssignment = { status -> viewModel.markMyAssignment(detailBooking.id, status) },
                        crewAssignments = crewAssignmentsByBooking[detailBooking.id].orEmpty(),
                        onSetCrewFeePaid = { id, paid -> viewModel.setCrewFeePaid(id, paid) },
                        onRecordMyCollection = { amount -> viewModel.recordMyClientCollection(detailBooking.id, amount) },
                        onReceiveCrewCash = { assignment -> viewModel.receiveCrewCash(detailBooking, assignment) },
                        onSetCrewFee = { assignment, fee -> viewModel.setCrewFee(detailBooking, assignment.memberEmail, fee) },
                        modifier = modifier
                    )
                }
            }
        }

        StudioOverlayMode.NONE -> Unit
    }
}

@Composable
private fun UpdateAvailableAlertDialog(
    alert: PendingUpdateAlert,
    appUpdateState: AppUpdateUiState,
    onDownloadAndInstall: () -> Unit,
    onOpenUpdateCenter: () -> Unit,
    onDismiss: () -> Unit
) {
    val emerald = semanticEmeraldColor()
    val versionLabel = alert.update.versionName.ifBlank { "v${alert.update.versionCode}" }
    AlertDialog(
        onDismissRequest = { if (!appUpdateState.isDownloading) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = emerald,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = tr("تحديث جديد متاح (v$versionLabel)", "New Update Available (v$versionLabel)"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (alert.senderDeviceName.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = emerald.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                "أُرسل تنبيه التحديث من: ${alert.senderDeviceName}",
                                "Update alert sent from: ${alert.senderDeviceName}"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = emerald,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
                Text(
                    text = alert.update.releaseNotes.ifBlank {
                        tr(
                            "يتوفر إصدار أحدث من تطبيق استوديو فاروق بتحسينات ومميزات جديدة. اضغط للتحديث الآن.",
                            "A newer version of Farouk Studio is available with improvements and fixes. Tap to update now."
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (appUpdateState.isDownloading) {
                    LinearProgressIndicator(
                        progress = { (appUpdateState.downloadProgress / 100f).coerceIn(0f, 1f) },
                        color = emerald,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = tr(
                            "جاري التحميل التلقائي... ${appUpdateState.downloadProgress}%",
                            "Auto-downloading update... ${appUpdateState.downloadProgress}%"
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = emerald
                    )
                } else if (appUpdateState.isDownloadedApkCurrent()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = emerald.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                "✓ تم تحميل التحديث تلقائياً وجاهز للتثبيت بضغطة واحدة",
                                "✓ Downloaded automatically — ready for 1-tap install"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = emerald,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadAndInstall,
                enabled = !appUpdateState.isDownloading,
                colors = ButtonDefaults.buttonColors(containerColor = emerald, contentColor = Color.White),
                modifier = Modifier.testTag("update_alert_install_button")
            ) {
                Icon(Icons.Outlined.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (appUpdateState.isDownloadedApkCurrent()) {
                        tr("تثبيت الآن", "Install Now")
                    } else {
                        tr("تحميل وتثبيت الآن", "Update Now")
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onOpenUpdateCenter,
                    enabled = !appUpdateState.isDownloading
                ) {
                    Text(tr("التفاصيل", "Details"))
                }
                TextButton(
                    onClick = onDismiss,
                    enabled = !appUpdateState.isDownloading
                ) {
                    Text(tr("لاحقاً", "Later"))
                }
            }
        }
    )
}

/** A floating bar with the tabs, and the new-booking button in the middle for whoever can add one. */
@Composable
private fun StudioBottomNavigationBar(
    currentTabProvider: () -> StudioTab,
    overdueFollowUps: Int,
    onSelectTab: (StudioTab) -> Unit,
    onCreateBooking: () -> Unit
) {
    val activeTab = currentTabProvider()
    val appLanguage = LocalAppLanguage.current
    val permissions = LocalStudioPermissions.current
    val studioTheme = LocalStudioTheme.current
    val tabs = StudioTab.entries.filter { it.isVisibleFor(permissions) }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .fillMaxWidth()
    ) {
        Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { index, tab ->
                if (permissions.canCreateAndEditBookings && index == tabs.size / 2) {
                    Surface(
                        onClick = onCreateBooking,
                        shape = CircleShape,
                        color = studioTheme.accent,
                        contentColor = studioTheme.onAccent,
                        modifier = Modifier.padding(horizontal = 4.dp).size(54.dp).testTag("nav_new_booking")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, contentDescription = tr("حجز جديد", "New booking"), modifier = Modifier.size(26.dp))
                        }
                    }
                }
                val selected = activeTab == tab
                val label = tab.displayLabel(appLanguage, permissions.role)
                val ink = if (selected) studioTheme.onAccentContainer else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) studioTheme.accentContainer else Color.Transparent)
                        .selectable(selected = selected, role = Role.Tab) { onSelectTab(tab) }
                        .testTag("nav_tab_${tab.name.lowercase()}")
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    BadgedBox(
                        badge = {
                            if (tab == StudioTab.FOLLOW_UPS && overdueFollowUps > 0) {
                                Badge(containerColor = StudioCrimson, contentColor = Color.White) { Text("$overdueFollowUps") }
                            }
                        }
                    ) {
                        Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                    }
                    Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ink, maxLines = 1)
                }
            }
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
        val permissions = LocalStudioPermissions.current
        StudioTab.entries.filter { it.isVisibleFor(permissions) }.forEach { tab ->
            val selected = activeTab == tab
            val tabLabel = tab.displayLabel(appLanguage, permissions.role)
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
        if (!isVisible()) {
            return@layout layout(0, 0) {}
        }
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(0, 0, zIndex = 1f)
        }
    }

/**
 * Removes everything this phone keeps for the studio: venue alerts, reminders, background sync,
 * the widget and the cached orders. Used on every sign-out and when a member is suspended, so a
 * phone that left the studio stops getting its orders.
 */
private fun clearStudioStateInBackground(appCtx: Context) {
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { clearStudioStateOnDevice(appCtx) }
}
