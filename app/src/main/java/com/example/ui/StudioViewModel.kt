package com.example.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.BusinessInsights
import com.example.data.BusinessNow
import com.example.data.ClientSources
import com.example.data.OrderSourceKeeper
import com.example.data.SourceKind
import com.example.data.WaitingSourcesOnPhone
import com.example.data.BookingEditMerge
import com.example.data.BookingEditOutcome
import com.example.data.asSeenByMember
import com.example.data.inPlainWords
import com.example.data.Booking
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentPlanner
import com.example.data.CrewAssignmentStatus
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.ClientCrmAggregator
import com.example.data.ClientProfileSummary
import com.example.data.ConnectedDevice
import com.example.data.DeliveryStage
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.data.FollowUpTask
import com.example.data.LocationSession
import com.example.data.MoneyInsights
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentMethod
import com.example.data.PaymentRecord
import com.example.data.PendingSheetDeletion
import com.example.data.SmartPriorityItem
import com.example.data.StoredRecords
import com.example.data.StudioArabicSearch
import com.example.data.StudioAccessLinkCodec
import com.example.data.StudioRole
import com.example.data.StudioPermissions
import com.example.data.StudioCachedSnapshot
import com.example.data.StudioDigits
import com.example.data.StudioExpense
import com.example.data.StudioIntelligenceEngine
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioMember
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import com.example.data.PendingDeliveries
import com.example.data.PaymentEntry
import com.example.data.PendingPayment
import com.example.data.PendingPayments
import com.example.data.UiState
import com.example.data.WorkspaceSyncState
import com.example.location.EgyptVenueResolver
import com.example.location.GeofenceRuntimeSnapshot
import com.example.location.LocalLocationOverlay
import com.example.location.LocationGeofenceManager
import com.example.location.LocationSessionEngine
import com.example.location.LocationSessionSyncScheduler
import com.example.location.LocationTrackingPrefs
import com.example.location.PendingLocationSessionUpdate
import com.example.location.PresenceFix
import com.example.location.PresenceVerdict
import com.example.location.ProximityAction
import com.example.location.ShootPresenceRecorder
import com.example.location.ShootPresenceService
import com.example.receipt.ReceiptGenerator
import com.example.location.TeamPresenceResolver
import com.example.notifications.SessionReminderScheduler
import com.example.importing.AdImportController
import com.example.importing.BookingImportController
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.GoogleSheetsSyncCoordinator
import com.example.sync.SheetIssue
import com.example.sync.SheetSyncResult
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.update.ApkInstallResult
import com.example.update.AppUpdateInfo
import com.example.update.AppUpdateInstallBus
import com.example.update.AppUpdateInstallEvent
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.PendingUpdateAlert
import com.example.update.StudioDeviceIdentity
import com.example.update.formatInstallFailureMessage
import com.example.widget.NextSessionWidgetUpdater
import com.example.widget.WidgetBackgroundRefreshScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Collections
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class BookingFilter(val arabicLabel: String, val englishLabel: String) {
    ALL("الكل", "All"),
    CONFIRMED("المؤكدة", "Confirmed"),
    UPCOMING("قادم", "Upcoming"),
    PENDING("بانتظار العربون", "Pending"),
    IN_PROGRESS("جاري التنفيذ", "In Progress"),
    BALANCE_DUE("عليه متبقي", "Balance Due"),
    TO_DELIVER("مستني التسليم", "To Deliver"),
    COMPLETED("مكتمل", "Completed"),
    CANCELLED("ملغي", "Cancelled");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel
}

enum class FollowUpFilter(val arabicLabel: String, val englishLabel: String) {
    OPEN("قيد المتابعة", "Open"),
    OVERDUE("متأخرة", "Overdue"),
    ALL("الكل", "All"),
    DONE("مكتملة", "Done");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel
}

/** Each order's searchable words, prepared once: doing it again for every letter typed is slow with thousands of orders. */
class BookingSearchIndex(private val bookings: List<Booking>) {
    private val words by lazy {
        java.util.IdentityHashMap<Booking, String>(bookings.size * 2).apply {
            bookings.forEach { put(it, wordsOf(it)) }
        }
    }

    fun matches(booking: Booking, normalizedQuery: String): Boolean =
        normalizedQuery.isEmpty() || (words[booking] ?: wordsOf(booking)).contains(normalizedQuery)

    // A line break between the fields: a normalized query never holds one, so it can't match across two fields.
    private fun wordsOf(booking: Booking): String = listOf(
        booking.clientName,
        booking.clientPhone,
        booking.clientPhone2,
        booking.receiptNumber,
        booking.packageName,
        booking.occasionType,
        booking.location,
        booking.photographerName
    ).joinToString("\n") { StudioArabicSearch.normalize(it) }
}

object BookingListLogic {
    /** Other orders that carry this order's receipt number. */
    fun sameReceipt(booking: Booking, bookings: List<Booking>): List<Booking> {
        val key = StudioRepository.normalizeReceiptKey(booking.receiptNumber)
        return if (key.isBlank()) emptyList() else bookings.filter {
            it.id != booking.id && StudioRepository.normalizeReceiptKey(it.receiptNumber) == key
        }
    }

    fun filterAndSort(
        bookings: List<Booking>,
        searchQuery: String,
        selectedFilter: BookingFilter,
        nowMillis: Long = System.currentTimeMillis(),
        monthFilter: Pair<Int, Int>? = null,
        searchIndex: BookingSearchIndex = BookingSearchIndex(bookings)
    ): List<Booking> {
        val normQuery = StudioArabicSearch.normalize(searchQuery)
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val cal = if (monthFilter != null) Calendar.getInstance() else null
        val deliveries = PendingDeliveries(nowMillis)
        val filtered = bookings.filter { booking ->
            val matchesMonth = if (cal == null || monthFilter == null) {
                true
            } else if (booking.sessionDateMillis <= 0L) {
                false
            } else {
                cal.timeInMillis = booking.sessionDateMillis
                cal.get(Calendar.YEAR) == monthFilter.first && cal.get(Calendar.MONTH) == monthFilter.second
            }

            val matchesQuery = searchIndex.matches(booking, normQuery)

            val status = booking.statusEnum()
            val matchesFilter = when (selectedFilter) {
                BookingFilter.ALL -> true
                BookingFilter.CONFIRMED -> status == BookingStatus.CONFIRMED
                BookingFilter.UPCOMING -> status.isEditable &&
                    booking.sessionDateMillis >= todayStart
                BookingFilter.PENDING -> status == BookingStatus.PENDING
                BookingFilter.IN_PROGRESS -> status == BookingStatus.IN_PROGRESS
                BookingFilter.BALANCE_DUE -> status != BookingStatus.CANCELLED &&
                    booking.remainingAmount() > 0.0
                BookingFilter.TO_DELIVER -> deliveries.isPending(booking)
                BookingFilter.COMPLETED -> status == BookingStatus.COMPLETED
                BookingFilter.CANCELLED -> status == BookingStatus.CANCELLED
            }
            matchesMonth && matchesQuery && matchesFilter
        }
        return if (
            selectedFilter == BookingFilter.UPCOMING ||
            selectedFilter == BookingFilter.CONFIRMED ||
            selectedFilter == BookingFilter.PENDING ||
            selectedFilter == BookingFilter.IN_PROGRESS
        ) {
            filtered.sortedBy { if (it.sessionDateMillis > 0L) it.sessionDateMillis else Long.MAX_VALUE }
        } else {
            filtered.sortedByDescending { it.sessionDateMillis }
        }
    }
}

data class SnackbarEvent(
    val message: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

@Immutable
data class StudioKpis(
    val totalRevenue: Double = 0.0,
    val totalCollected: Double = 0.0,
    val totalRemaining: Double = 0.0,
    val totalNetProfit: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val realNetProfit: Double = 0.0,
    val upcomingCount: Int = 0,
    val monthlyBookingsCount: Int = 0,
    val totalActiveBookings: Int = 0,
    val pendingFollowUps: Int = 0,
    val overdueFollowUps: Int = 0,
    val pendingDeliveriesCount: Int = 0,
    val urgentDeliveriesCount: Int = 0,
    val pendingSheetsSyncCount: Int = 0
)

class StudioViewModel(
    private val repository: StudioRepository,
    private val currentUserId: String,
    private val appContext: Context? = null,
    private val sheetsSyncClient: GoogleSheetsSyncClient = GoogleSheetsSyncClient(),
    val memberRole: StudioRole = StudioRole.OWNER,
    private val memberEmail: String? = null
) : ViewModel() {

    /** What this person may see and do here; the Firestore rules enforce the same split. */
    val permissions: StudioPermissions = memberRole.permissions
    private val assignedToEmail: String? = memberEmail
        ?.let { StudioAccessLinkCodec.normalizeEmail(it) }
        ?.takeIf { permissions.seesOnlyAssignedBookings }

    /**
     * Keeps a photographer's copy of the data free of what the studio spends and earns, so no screen,
     * widget, reminder or offline cache can show it. Also drops cached bookings from a wider role.
     */
    private fun List<Booking>.visibleToRole(): List<Booking> {
        if (permissions.canSeeBookingMoney) return this
        return filter { booking ->
            !permissions.seesOnlyAssignedBookings ||
                (assignedToEmail != null && assignedToEmail in booking.assignedEmails)
        }.map { it.asSeenByMember(assignedToEmail) }
    }

    /** One Excel import, from picking the file to saving it. */
    val bookingImport by lazy {
        BookingImportController(
            scope = viewModelScope,
            repository = repository,
            members = { studioMembers.value },
            profile = { studioProfile.value },
            onSaved = { if (studioProfile.value.googleSheetsUrl.isNotBlank()) refreshFromGoogleSheets(manualTrigger = false) }
        )
    }

    /** One campaigns report, from picking the file to saving it. */
    val adImport by lazy { AdImportController(viewModelScope, ::saveImportedAds) }

    private val syncMutex: Mutex
        get() = GoogleSheetsSyncCoordinator.syncMutex

    private val creatingBookingGuard = AtomicBoolean(false)
    private val addingStartersGuard = AtomicBoolean(false)
    private val autoPreDownloadInProgressCode = AtomicInteger(0)
    private val autoOwnerBroadcastChecked = AtomicBoolean(false)
    private val autoEnsureTeamTokenChecked = AtomicBoolean(false)

    private val initialSnapshot: StudioCachedSnapshot? = appContext?.let { ctx ->
        StudioLocalSnapshotCache.load(ctx, currentUserId)
    }

    private val _localLocationOverlay = MutableStateFlow(
        appContext?.let { ctx -> LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId) }
            ?: LocalLocationOverlay()
    )

    private val _cloudLocationRulesPending = MutableStateFlow(
        appContext?.let { ctx -> LocationTrackingPrefs.isCloudRulesSyncNeeded(ctx) } ?: false
    )
    val cloudLocationRulesPending: StateFlow<Boolean> = _cloudLocationRulesPending.asStateFlow()

    private val _isAppInForeground = MutableStateFlow(true)
    private val _livePresenceError = MutableStateFlow<String?>(null)
    val livePresenceError: StateFlow<String?> = _livePresenceError.asStateFlow()

    private val _latestRemoteBookings = MutableStateFlow<List<Booking>?>(null)
    private val cloudReconnectEpoch = MutableStateFlow(0)
    private val localCloudCatchUpMutex = Mutex()
    private val viewModelStartedAtMillis = System.currentTimeMillis()
    @Volatile
    private var hasSeededRemoteOnSiteSnapshot = false
    @Volatile
    private var lastRemoteOnSiteByBooking: Map<String, Set<String>> = emptyMap()
    @Volatile
    private var hasSeededConnectedDevices = false
    @Volatile
    private var knownOnlineDeviceIds: Set<String> = emptySet()
    @Volatile
    private var lastLocalCloudCatchUpAtMillis: Long = 0L

    private fun markCloudRulesPendingFromVm() {
        _cloudLocationRulesPending.value = true
        appContext?.let { ctx -> LocationTrackingPrefs.setCloudRulesSyncNeeded(ctx, true) }
    }

    /**
     * A team member's orders: their own copies (fee, client, date, place), never the bookings,
     * which the Firestore rules keep admin-only because they hold the client's price.
     */
    private val memberAssignmentsFlow: Flow<Result<List<CrewAssignment>>> =
        if (permissions.seesOnlyAssignedBookings && assignedToEmail != null) {
            repository.observeCrewAssignments(currentUserId, onlyForEmail = assignedToEmail)
                .asResults()
                .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)
        } else {
            flowOf(Result.success(emptyList()))
        }

    @Volatile
    private var crewSyncBlockedUntilMillis = 0L
    private val crewSyncMutex = Mutex()

    /** This member's copy of each order they were sent, by booking id. Empty for the admin side. */
    val myAssignments: StateFlow<Map<String, CrewAssignment>> = memberAssignmentsFlow
        .mapNotNull { it.getOrNull() }
        .map { list -> list.associateBy { it.bookingId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyMap())

    /** Admin side: every member's copy, grouped by booking, to see who received and who finished. */
    private val allAssignmentsFlow: Flow<Result<List<CrewAssignment>>> =
        if (permissions.canCreateAndEditBookings) {
            repository.observeCrewAssignments(currentUserId)
                .asResults()
                .shareIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), replay = 1)
        } else {
            flowOf(Result.success(emptyList()))
        }

    val crewAssignmentsByBooking: StateFlow<Map<String, List<CrewAssignment>>> = allAssignmentsFlow
        .mapNotNull { it.getOrNull() }
        .map { list -> list.groupBy { it.bookingId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyMap())

    /** A failed read stays a failure: read as an empty list, it would look like "no orders" and overwrite the saved ones. */
    private fun <T> Flow<T>.asResults(): Flow<Result<T>> =
        map { Result.success(it) }
            .listenAgain { error, _ -> emit(Result.failure(error)) }
            // Signing out also ends the list, with an error that isn't Firestore's. Nothing above may crash the app.
            .catch { error -> emit(Result.failure(error)) }

    /**
     * A Firestore listener ends for good after an error, which used to leave the screen as it was until the
     * app was opened again. This one reports the error and listens again, a little later each time.
     */
    private fun <T> Flow<T>.listenAgain(onError: suspend FlowCollector<T>.(error: Throwable, hadData: Boolean) -> Unit): Flow<T> = flow {
        var failures = 0
        var hadData = false
        var startedAt = 0L
        this@listenAgain
            .onStart { startedAt = SystemClock.elapsedRealtime() }
            .onEach { hadData = true }
            .retryWhen { error, _ ->
                val firestoreError = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (firestoreError == null) return@retryWhen false
                Log.w(TAG, "A live list stopped and will start again", firestoreError)
                val refused = firestoreError.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
                onError(firestoreError, hadData && !refused)
                // Data alone proves nothing: the phone's own copy arrives even when the server is about to refuse.
                if (SystemClock.elapsedRealtime() - startedAt > LISTENED_WELL_MILLIS) failures = 0
                delay(listenAgainDelayMillis(failures))
                failures++
                true
            }
            .collect { emit(it) }
    }

    /** What is on screen stays there while the list tries again, unless this account may no longer see it. */
    private fun <T> Flow<UiState<T>>.asLiveState(nameAr: String, nameEn: String): Flow<UiState<T>> =
        listenAgain { error, keepShown ->
            if (!keepShown) emit(UiState.Error(error.inPlainWords(nameAr, nameEn)))
        }.catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, nameEn, error)
            emit(UiState.Error(error.inPlainWords(nameAr, nameEn)))
        }

    val bookingsState: StateFlow<UiState<List<Booking>>> = combine(
        when {
            !permissions.seesOnlyAssignedBookings -> repository.observeBookings(currentUserId)
            assignedToEmail != null -> memberAssignmentsFlow.map { result -> result.getOrThrow().map { it.toMemberBooking() } }
            else -> flowOf(emptyList())
        },
        _localLocationOverlay
    ) { list, overlay ->
        _latestRemoteBookings.value = list
        val merged = LocationTrackingPrefs.applyLocalOverlay(list.visibleToRole(), overlay)
        if (merged.isEmpty()) UiState.Empty else UiState.Success(merged)
    }
        .asLiveState("تعذر تحميل الحجوزات", "Failed to load bookings")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.bookings?.let { cachedList ->
                val mergedInitial = LocationTrackingPrefs.applyLocalOverlay(cachedList.visibleToRole(), _localLocationOverlay.value)
                if (mergedInitial.isEmpty()) UiState.Empty else UiState.Success(mergedInitial)
            } ?: UiState.Loading
        )

    val followUpsState: StateFlow<UiState<List<FollowUpTask>>> = (
        if (permissions.canUseFollowUps) repository.observeFollowUpTasks(currentUserId) else flowOf(emptyList())
    )
        .map<List<FollowUpTask>, UiState<List<FollowUpTask>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .asLiveState("تعذر تحميل مهام المتابعة", "Failed to load follow-up tasks")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.followUps?.takeIf { permissions.canUseFollowUps }?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: if (permissions.canUseFollowUps) UiState.Loading else UiState.Empty
        )

    val packagesState: StateFlow<UiState<List<StudioPackage>>> = (
        if (permissions.canSeeBookingMoney) repository.observePackages(currentUserId) else flowOf(emptyList())
    )
        .map<List<StudioPackage>, UiState<List<StudioPackage>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .asLiveState("تعذر تحميل الباقات", "Failed to load packages")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.packages?.takeIf { permissions.canSeeBookingMoney }?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: if (permissions.canSeeBookingMoney) UiState.Loading else UiState.Empty
        )

    val expensesState: StateFlow<UiState<List<StudioExpense>>> = (
        if (permissions.canSeeProfitAndExpenses) repository.observeExpenses(currentUserId) else flowOf(emptyList())
    )
        .map<List<StudioExpense>, UiState<List<StudioExpense>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .asLiveState("تعذر تحميل المصروفات", "Failed to load expenses")
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.expenses?.takeIf { permissions.canSeeProfitAndExpenses }?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: if (permissions.canSeeProfitAndExpenses) UiState.Loading else UiState.Empty
        )

    // Photographers cannot read the studio settings doc (it holds the Sheets secret and team link token).
    val studioProfile: StateFlow<StudioProfile> = (
        if (permissions.canSeeBookingMoney) repository.observeStudioProfile(currentUserId)
        else flowOf(initialSnapshot?.profile?.copy(googleSheetsUrl = "", googleSheetsSecret = "", teamLinkToken = "")
            ?: StudioProfile(userId = currentUserId))
    )
        .listenAgain { _, keepShown -> if (!keepShown) emit(initialSnapshot?.profile ?: StudioProfile(userId = currentUserId)) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing studio profile", error)
            emit(initialSnapshot?.profile ?: StudioProfile(userId = currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.profile ?: StudioProfile(userId = currentUserId)
        )

    val studioMembers: StateFlow<List<StudioMember>> = repository.observeStudioMembers(
        ownerUid = currentUserId,
        readableByMember = permissions.canCreateAndEditBookings
    )
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val localDeviceId: String = appContext?.let { StudioDeviceIdentity.getOrCreateDeviceId(it) } ?: "local_device"
    val localDeviceName: String = StudioDeviceIdentity.getDeviceDisplayName(appContext)
    val locationMemberKey: String = appContext?.let { LocationTrackingPrefs.getMemberKey(it) }
        ?: LocationSessionEngine.sanitizeMemberKey(localDeviceId)

    private val _locationAutoTrackingEnabled = MutableStateFlow(
        appContext?.let { LocationTrackingPrefs.isAutoTrackingEnabled(it) } ?: true
    )
    val locationAutoTrackingEnabled: StateFlow<Boolean> = _locationAutoTrackingEnabled.asStateFlow()

    private val _deviceMemberName = MutableStateFlow(
        appContext?.let { LocationTrackingPrefs.getMemberDisplayName(it, localDeviceName) } ?: localDeviceName
    )
    val deviceMemberName: StateFlow<String> = _deviceMemberName.asStateFlow()

    private val _geofenceRuntime = MutableStateFlow(
        appContext?.let { LocationTrackingPrefs.loadRuntimeSnapshot(it) } ?: GeofenceRuntimeSnapshot()
    )
    val geofenceRuntime: StateFlow<GeofenceRuntimeSnapshot> = _geofenceRuntime.asStateFlow()

    private val _isCheckingProximity = MutableStateFlow(false)
    val isCheckingProximity: StateFlow<Boolean> = _isCheckingProximity.asStateFlow()

    private val inFlightGeocodeIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val venueGeofenceMutex = Mutex()
    @Volatile
    private var lastAutoProximityCheckAtMillis: Long = 0L

    @OptIn(ExperimentalCoroutinesApi::class)
    val connectedDevices: StateFlow<List<ConnectedDevice>> = cloudReconnectEpoch
        .flatMapLatest {
            repository.observeConnectedDevices(
                userId = currentUserId,
                onPermissionDenied = { markCloudRulesPendingFromVm() }
            )
        }
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = emptyList()
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val workspaceSyncState: StateFlow<WorkspaceSyncState?> = cloudReconnectEpoch
        .flatMapLatest { repository.observeWorkspaceSyncState(currentUserId) }
        .catch { emit(null) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    private val _appUpdateState = MutableStateFlow(AppUpdateUiState())
    val appUpdateState: StateFlow<AppUpdateUiState> = _appUpdateState.asStateFlow()

    private val _pendingUpdateAlert = MutableStateFlow<PendingUpdateAlert?>(null)
    val pendingUpdateAlert: StateFlow<PendingUpdateAlert?> = _pendingUpdateAlert.asStateFlow()

    fun dismissPendingUpdateAlert() {
        _pendingUpdateAlert.value = null
    }

    fun onUpdateNotificationTapped(intentAlert: PendingUpdateAlert?) {
        val resolvedUpdate = intentAlert?.update
            ?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
            ?: _appUpdateState.value.availableUpdate
            ?: AppUpdateManager.fromWorkspaceSyncState(workspaceSyncState.value)
                ?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }

        if (resolvedUpdate != null) {
            val ctx = appContext
            val sender = intentAlert?.senderDeviceName.orEmpty()
                .ifBlank { workspaceSyncState.value?.triggeredByDeviceName.orEmpty() }
            val nonce = intentAlert?.syncNonce ?: (workspaceSyncState.value?.syncNonce ?: 0L)
            viewModelScope.launch {
                val readyFile = if (ctx != null) {
                    withContext(Dispatchers.IO) {
                        AppUpdateManager.findReadyDownloadedApk(ctx, resolvedUpdate.versionCode)
                    }
                } else {
                    null
                }
                val currentState = _appUpdateState.value
                val isReady = readyFile != null
                val keepInMem = isReady || currentState.downloadedVersionCode == resolvedUpdate.versionCode
                _appUpdateState.value = currentState.copy(
                    availableUpdate = resolvedUpdate,
                    downloadedApkPath = readyFile?.absolutePath ?: if (keepInMem) currentState.downloadedApkPath else null,
                    downloadedVersionCode = if (keepInMem) resolvedUpdate.versionCode else null,
                    downloadProgress = if (isReady) 100 else if (keepInMem) currentState.downloadProgress else 0
                )
                if (readyFile != null &&
                    ctx != null &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ctx.packageManager.canRequestPackageInstalls())
                ) {
                    handleApkInstallResult(AppUpdateManager.installApkAsync(ctx, readyFile))
                } else {
                    _pendingUpdateAlert.value = PendingUpdateAlert(
                        update = resolvedUpdate,
                        senderDeviceName = sender,
                        syncNonce = nonce
                    )
                }
            }
        } else {
            checkForAppUpdate(manual = true)
        }
    }

    @Volatile
    private var lastObservedRemoteSyncNonce: Long? = null

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(BookingFilter.ALL)
    val selectedFilter: StateFlow<BookingFilter> = _selectedFilter.asStateFlow()

    private val _followUpFilter = MutableStateFlow(FollowUpFilter.OPEN)
    val followUpFilter: StateFlow<FollowUpFilter> = _followUpFilter.asStateFlow()

    private val activeSaveCount = AtomicInteger(0)
    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private suspend inline fun <T> withSavingState(crossinline block: suspend () -> T): T {
        if (activeSaveCount.incrementAndGet() > 0) {
            _isSaving.value = true
        }
        return try {
            block()
        } finally {
            if (activeSaveCount.decrementAndGet() <= 0) {
                activeSaveCount.set(0)
                _isSaving.value = false
            }
        }
    }

    private val _isSyncingSheets = MutableStateFlow(false)
    val isSyncingSheets: StateFlow<Boolean> = _isSyncingSheets.asStateFlow()

    private val _isRefreshingFromSheet = MutableStateFlow(false)
    val isRefreshingFromSheet: StateFlow<Boolean> = _isRefreshingFromSheet.asStateFlow()

    private val _sheetsTestResult = MutableStateFlow<SheetSyncResult?>(null)
    val sheetsTestResult: StateFlow<SheetSyncResult?> = _sheetsTestResult.asStateFlow()

    /** Rows of the Google Sheet the last sync could not take as they are. */
    private val _sheetIssues = MutableStateFlow<List<SheetIssue>>(emptyList())
    val sheetIssues: StateFlow<List<SheetIssue>> = _sheetIssues.asStateFlow()

    private fun withIssueCount(message: String, issues: Int): String = if (issues == 0) message else message + "\n" +
        AppLocalization.tr(
            "فيه $issues ملاحظة على صفوف في الشيت. التفاصيل في الإدارة ← مزامنة Google Sheets.",
            "$issues note(s) about rows in the sheet. See Management → Google Sheets sync."
        )

    private val _accessCodeStatus = MutableStateFlow<SheetSyncResult?>(null)
    val accessCodeStatus: StateFlow<SheetSyncResult?> = _accessCodeStatus.asStateFlow()

    private val _nextReceiptIdFromSheet = MutableStateFlow<Long?>(null)
    val nextReceiptIdFromSheet: StateFlow<Long?> = _nextReceiptIdFromSheet.asStateFlow()

    private val _clockMillis = MutableStateFlow(System.currentTimeMillis())
    val clockMillis: StateFlow<Long> = _clockMillis.asStateFlow()

    private val _languageVersion = MutableStateFlow(0)

    fun onLanguageChanged() {
        _languageVersion.value += 1
    }

    private val allBookingsFlow: Flow<List<Booking>> = bookingsState
        .map { (it as? UiState.Success)?.data.orEmpty() }
        .distinctUntilChanged()

    private val orderSourceKeeper: OrderSourceKeeper? = if (permissions.canCreateAndEditBookings && appContext != null) {
        OrderSourceKeeper(
            scope = viewModelScope,
            server = repository.observeOrderSources()
                .listenAgain { _, _ -> }
                .catch { error -> if (error is CancellationException) throw error },
            store = WaitingSourcesOnPhone(appContext, currentUserId),
            send = repository::saveOrderSource
        )
    } else {
        null
    }

    /** Where the client of each order came from, for the people who write orders. */
    val clientSources: StateFlow<ClientSources> = orderSourceKeeper?.sources ?: MutableStateFlow(ClientSources())

    fun setClientSource(bookingId: String, kind: SourceKind?, campaign: String) {
        orderSourceKeeper?.set(bookingId, kind, campaign)
    }

    private val allTasksFlow: Flow<List<FollowUpTask>> = followUpsState
        .map { (it as? UiState.Success)?.data.orEmpty() }
        .distinctUntilChanged()

    private val allExpensesFlow: Flow<List<StudioExpense>> = expensesState
        .map { (it as? UiState.Success)?.data.orEmpty() }
        .distinctUntilChanged()

    private val dayAnchorMillisFlow: Flow<Long> = clockMillis
        .map { BookingAutoLifecycleLogic.startOfTodayMillis(it) }
        .distinctUntilChanged()

    /** Everything the AI Business Intelligence section is worked out from, only for those who may see profit. */
    val businessState: StateFlow<UiState<BusinessNow>> = (
        if (!permissions.canSeeProfitAndExpenses) flowOf(UiState.Empty)
        else combine(bookingsState, expensesState, crewAssignmentsByBooking, clientSources, dayAnchorMillisFlow) { bookings, expenses, crew, sources, day ->
            // Half of the numbers would be a wrong answer, so it waits for both.
            when {
                bookings is UiState.Error -> bookings
                expenses is UiState.Error -> expenses
                bookings is UiState.Loading || expenses is UiState.Loading -> UiState.Loading
                else -> {
                    val data = BusinessInsights.facts(
                        bookings = (bookings as? UiState.Success)?.data.orEmpty(),
                        expenses = (expenses as? UiState.Success)?.data.orEmpty(),
                        assignments = crew.values.flatten(),
                        sources = sources.list,
                        nowMillis = maxOf(day, _clockMillis.value)
                    )
                    UiState.Success(BusinessNow(data, BusinessInsights.alerts(data)))
                }
            }
        }
    )
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = if (permissions.canSeeProfitAndExpenses) UiState.Loading else UiState.Empty
        )

    private val sheetsConfiguredFlow: Flow<Boolean> = studioProfile
        .map { it.googleSheetsUrl.isNotBlank() }
        .distinctUntilChanged()

    private val currencyFlow: Flow<String> = studioProfile
        .map { it.currency.ifBlank { "ج.م" } }
        .distinctUntilChanged()

    private val initialKpis: StudioKpis = initialSnapshot?.bookings?.let { cachedBookings ->
        computeKpis(
            bookings = cachedBookings,
            tasks = initialSnapshot.followUps.orEmpty(),
            expenses = initialSnapshot.expenses.orEmpty(),
            nowMillis = _clockMillis.value,
            sheetsConfigured = initialSnapshot.profile?.googleSheetsUrl?.isNotBlank() == true
        )
    } ?: StudioKpis()

    val kpisState: StateFlow<StudioKpis> = combine(
        allBookingsFlow,
        allTasksFlow,
        allExpensesFlow,
        clockMillis,
        sheetsConfiguredFlow
    ) { bookings, tasks, expenses, now, sheetsConfigured ->
        computeKpis(
            bookings = bookings,
            tasks = tasks,
            expenses = expenses,
            nowMillis = now,
            sheetsConfigured = sheetsConfigured
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialKpis
        )

    val aggregatedClientsState: StateFlow<List<ClientProfileSummary>> = allBookingsFlow
        .map { bookings -> ClientCrmAggregator.aggregateClients(bookings) }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val smartPriorityItemsState: StateFlow<List<SmartPriorityItem>> = combine(
        allBookingsFlow,
        dayAnchorMillisFlow,
        _languageVersion
    ) { bookings, dayStart, _ ->
        val now = maxOf(dayStart, _clockMillis.value)
        StudioIntelligenceEngine.prioritizeFollowUps(bookings, now)
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    private val _snackbarEvents = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    @Volatile
    private var lastSyncedSheetConfig: Pair<String, String>? = null

    @Volatile
    private var lastDirtyFlushAtMillis: Long = 0L

    @Volatile
    private var lastAutoPullAtMillis: Long = 0L

    @Volatile
    private var skipAutoFetchForConfig: Pair<String, String>? = null

    private fun getLastSheetSyncMillis(url: String): Long =
        appContext?.let { StudioLocalSnapshotCache.getLastSheetSyncMillis(it, currentUserId, url) } ?: 0L

    private fun recordSheetSyncNow(url: String) {
        val now = System.currentTimeMillis()
        lastAutoPullAtMillis = now
        appContext?.let { StudioLocalSnapshotCache.recordSheetSyncMillis(it, currentUserId, url, now) }
    }

    private val manuallyReopenedBookingIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val autoCompleteProcessedIds: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    private fun loadPersistedReopenedIds() {
        val ctx = appContext ?: return
        val saved = StudioLocalSnapshotCache.loadReopenedBookingIds(ctx, currentUserId)
        if (saved.isNotEmpty()) {
            synchronized(manuallyReopenedBookingIds) {
                manuallyReopenedBookingIds.addAll(saved)
            }
        }
    }

    private fun markManuallyReopened(bookingId: String, reopened: Boolean) {
        if (bookingId.isBlank()) return
        val snapshot: Set<String>
        synchronized(manuallyReopenedBookingIds) {
            if (reopened) {
                manuallyReopenedBookingIds.add(bookingId)
            } else {
                manuallyReopenedBookingIds.remove(bookingId)
            }
            snapshot = manuallyReopenedBookingIds.toSet()
        }
        appContext?.let { ctx ->
            StudioLocalSnapshotCache.saveReopenedBookingIds(ctx, currentUserId, snapshot)
        }
    }

    init {
        loadPersistedReopenedIds()
        startCrewAssignmentSync()
        viewModelScope.launch {
            val told = HashSet<String>()
            StoredRecords.damaged.collect { records ->
                records.filterKeys { told.add(it) }.values.firstOrNull()?.let { name ->
                    val label = name.ifBlank { AppLocalization.tr("من غير اسم", "no name") }
                    emitMessage(
                        AppLocalization.tr(
                            "«$label» فيه بيانات تالفة في السحابة. باقي بياناتك سليمة. افتحه وراجعه واحفظه من جديد",
                            "“$label” has damaged data in the cloud. Everything else is fine. Open it, check it and save it again"
                        )
                    )
                }
            }
        }
        val toldAboutReview = HashSet<String>()
        viewModelScope.launch { if (!repository.sendPendingPayments()) PendingPayments.sendWhenOnline() }
        val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
        viewModelScope.launch {
            PendingPayments.all.collect { payments ->
                PendingPayments.toReview(signedInUid, payments).filter { toldAboutReview.add(it.id) }.forEach { payment ->
                    _snackbarEvents.subscriptionCount.first { it > 0 }
                    emitMessage(
                        AppLocalization.tr(
                            "المدفوع في أوردر «${payment.clientName}» اتغيّر من موبايل تاني قبل ما تعديلك يوصل. افتح الأوردر واختار الرقم الصح",
                            "The paid amount of “${payment.clientName}” changed on another phone before your change arrived. Open the order and choose the right one"
                        )
                    )
                }
                PendingPayments.refusedFor(signedInUid, payments).forEach { payment ->
                    // Forgotten only once somebody can read it: this may be a session that was signed out of.
                    _snackbarEvents.subscriptionCount.first { it > 0 }
                    val amount = ReceiptGenerator.formatMoney(payment.amount, studioProfile.value.currency)
                    emitMessage(
                        if (payment.isCorrection) AppLocalization.tr(
                            "تعديل المدفوع لـ $amount في أوردر «${payment.clientName}» ما اتحفظش، لأن الأوردر اتمسح أو اتلغى",
                            "Changing the paid amount of “${payment.clientName}” to $amount was not saved because the order was deleted or cancelled"
                        ) else AppLocalization.tr(
                            "دفعة $amount من «${payment.clientName}» ما اتسجلتش، لأن الأوردر اتمسح أو اتلغى. راجعها",
                            "The $amount payment from “${payment.clientName}” was not recorded because the order was deleted or cancelled. Check it"
                        )
                    )
                    PendingPayments.remove(payment)
                }
            }
        }
        viewModelScope.launch {
            repository.lateWriteFailures.collect { err ->
                emitMessage(
                    err.inPlainWords(
                        "تعديل اتعمل والنت مقطوع ما اتقبلش في السحابة، فالبيانات رجعت زي ما كانت. راجعه واعمله تاني",
                        "A change made offline was not accepted by the cloud, so it was undone. Check it and make it again"
                    )
                )
            }
        }

        // Restore persisted downloaded APK metadata across Android 11+ permission restarts
        appContext?.let { ctx ->
            StudioDeviceIdentity.loadPendingDownloadedApk(ctx)?.let { (savedPath, savedCode) ->
                if (savedCode > BuildConfig.VERSION_CODE) {
                    _appUpdateState.value = _appUpdateState.value.copy(
                        downloadedApkPath = savedPath,
                        downloadedVersionCode = savedCode,
                        downloadProgress = 100
                    )
                } else {
                    StudioDeviceIdentity.clearPendingDownloadedApk(ctx)
                }
            }
        }

        viewModelScope.launch {
            AppUpdateInstallBus.events.collect { event ->
                when (event) {
                    is AppUpdateInstallEvent.InstallSucceeded -> {
                        appContext?.let { StudioDeviceIdentity.clearPendingDownloadedApk(it) }
                        _appUpdateState.value = _appUpdateState.value.copy(
                            availableUpdate = null,
                            isDownloading = false,
                            downloadProgress = 0,
                            downloadedApkPath = null,
                            downloadedVersionCode = null,
                            statusMessage = AppLocalization.tr(
                                "تم تثبيت التحديث بنجاح ✓",
                                "Update installed successfully ✓"
                            )
                        )
                        emitMessage(
                            AppLocalization.tr(
                                "تم تثبيت التحديث بنجاح ✓",
                                "Update installed successfully ✓"
                            )
                        )
                    }
                    is AppUpdateInstallEvent.InstallFailed -> {
                        if (event.isConflict) {
                            handleApkInstallResult(
                                result = ApkInstallResult.SIGNATURE_CONFLICT,
                                diagnosticDetail = event.statusMessage
                            )
                        } else if (event.isAborted) {
                            val abortMsg = formatInstallFailureMessage(event.status, event.statusMessage)
                            _appUpdateState.value = _appUpdateState.value.copy(statusMessage = abortMsg)
                            emitMessage(abortMsg)
                        } else {
                            val errMsg = formatInstallFailureMessage(event.status, event.statusMessage)
                            _appUpdateState.value = _appUpdateState.value.copy(statusMessage = errMsg)
                            val readyPath = _appUpdateState.value.downloadedApkPath
                            val availCode = _appUpdateState.value.availableUpdate?.versionCode ?: 0
                            val ctx = appContext
                            val readyFile = withContext(Dispatchers.IO) {
                                readyPath?.let { File(it) }
                                    ?.takeIf { it.exists() && it.length() >= 50_000L }
                                    ?: if (ctx != null && availCode > 0) {
                                        AppUpdateManager.findReadyDownloadedApk(ctx, availCode)
                                    } else {
                                        null
                                    }
                            }
                            if (ctx != null && readyFile != null) {
                                emitMessageWithAction(
                                    message = errMsg,
                                    actionLabel = AppLocalization.tr("المثبّت البديل", "Legacy Installer"),
                                    onAction = {
                                        viewModelScope.launch {
                                            val legacyResult = withContext(Dispatchers.IO) {
                                                AppUpdateManager.launchLegacyApkInstaller(ctx, readyFile)
                                            }
                                            handleApkInstallResult(legacyResult)
                                        }
                                    }
                                )
                            } else {
                                val fallbackUrl = _appUpdateState.value.availableUpdate?.apkUrl
                                    ?: AppUpdateManager.DEFAULT_LATEST_APK_URL
                                emitMessageWithAction(
                                    message = errMsg,
                                    actionLabel = AppLocalization.tr("فتح رابط التحميل", "Open Download Link"),
                                    onAction = {
                                        appContext?.let { c ->
                                            runCatching {
                                                val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                c.startActivity(openIntent)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                    is AppUpdateInstallEvent.ConfirmationRequired -> Unit
                }
            }
        }

        appContext?.let { ctx ->
            viewModelScope.launch {
                var lastKnownBookings: List<Booking>? = initialSnapshot?.bookings
                var lastKnownFollowUps: List<FollowUpTask>? = initialSnapshot?.followUps
                var lastKnownPackages: List<StudioPackage>? = initialSnapshot?.packages
                var lastKnownExpenses: List<StudioExpense>? = initialSnapshot?.expenses

                combine(
                    bookingsState,
                    followUpsState,
                    packagesState,
                    expensesState,
                    studioProfile
                ) { bookingsSt, followUpsSt, packagesSt, expensesSt, profile ->
                    val hasAnyLoaded = (bookingsSt is UiState.Success || bookingsSt is UiState.Empty) ||
                        (followUpsSt is UiState.Success || followUpsSt is UiState.Empty) ||
                        (packagesSt is UiState.Success || packagesSt is UiState.Empty) ||
                        (expensesSt is UiState.Success || expensesSt is UiState.Empty)
                    if (!hasAnyLoaded) return@combine null

                    val bookingsList = when (bookingsSt) {
                        is UiState.Success -> { lastKnownBookings = bookingsSt.data; bookingsSt.data }
                        is UiState.Empty -> { lastKnownBookings = emptyList(); emptyList() }
                        else -> lastKnownBookings
                    }
                    val followUpsList = when (followUpsSt) {
                        is UiState.Success -> { lastKnownFollowUps = followUpsSt.data; followUpsSt.data }
                        is UiState.Empty -> { lastKnownFollowUps = emptyList(); emptyList() }
                        else -> lastKnownFollowUps
                    }
                    val packagesList = when (packagesSt) {
                        is UiState.Success -> { lastKnownPackages = packagesSt.data; packagesSt.data }
                        is UiState.Empty -> { lastKnownPackages = emptyList(); emptyList() }
                        else -> lastKnownPackages
                    }
                    val expensesList = when (expensesSt) {
                        is UiState.Success -> { lastKnownExpenses = expensesSt.data; expensesSt.data }
                        is UiState.Empty -> { lastKnownExpenses = emptyList(); emptyList() }
                        else -> lastKnownExpenses
                    }
                    StudioCachedSnapshot(
                        savedAtMillis = System.currentTimeMillis(),
                        bookings = bookingsList,
                        followUps = followUpsList,
                        packages = packagesList,
                        expenses = expensesList,
                        profile = profile
                    )
                }
                    .collectLatest { snapshot ->
                        if (snapshot != null) {
                            delay(150L)
                            withContext(Dispatchers.IO) {
                                StudioLocalSnapshotCache.save(ctx, currentUserId, snapshot)
                                val cachedBookings = snapshot.bookings
                                val cachedProfile = snapshot.profile
                                if (cachedBookings != null) {
                                    NextSessionWidgetUpdater.updateFromBookings(
                                        context = ctx,
                                        bookings = cachedBookings,
                                        studioName = cachedProfile?.studioName.orEmpty(),
                                        currency = cachedProfile?.currency.orEmpty().ifBlank { "ج.م" },
                                        workspaceOwnerId = currentUserId
                                    )
                                }
                            }
                        }
                    }
            }
        }

        viewModelScope.launch {
            studioProfile
                .map { it.googleSheetsUrl.trim() to it.googleSheetsSecret.trim() }
                .distinctUntilChanged()
                .collect { config ->
                    val (url, secret) = config
                    if (GoogleSheetsSyncClient.isValidAppsScriptUrl(url)) {
                        bookingsState.first { it !is UiState.Loading }
                        syncMutex.withLock {
                            if (skipAutoFetchForConfig == config) {
                                skipAutoFetchForConfig = null
                                return@withLock
                            }
                            if (lastSyncedSheetConfig == config) return@withLock
                            val hasCachedBookings = (bookingsState.value as? UiState.Success)?.data?.isNotEmpty() == true
                            val lastSync = getLastSheetSyncMillis(url)
                            if (hasCachedBookings && lastSync > 0L && (System.currentTimeMillis() - lastSync) < AUTO_SHEET_SYNC_INTERVAL_MS) {
                                lastSyncedSheetConfig = config
                                return@withLock
                            }
                            val pulledOk = pullFromGoogleSheetsLocked(url, secret, manualTrigger = false)
                            if (pulledOk) {
                                lastSyncedSheetConfig = config
                            }
                        }
                    } else {
                        lastSyncedSheetConfig = null
                    }
                }
        }

        // Smart Auto-Complete Past Bookings: checks on app start, bookings updates, and after local midnight
        viewModelScope.launch {
            val dayBoundaryFlow = flow {
                while (true) {
                    val now = System.currentTimeMillis()
                    _clockMillis.value = now
                    val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(now)
                    emit(todayStart)
                    val nextMidnight = Calendar.getInstance().apply {
                        timeInMillis = todayStart
                        add(Calendar.DAY_OF_YEAR, 1)
                    }.timeInMillis
                    val waitMs = (nextMidnight - System.currentTimeMillis()).coerceAtLeast(1_000L) + 1_500L
                    delay(waitMs)
                }
            }

            combine(
                bookingsState,
                dayBoundaryFlow,
                _clockMillis.map { BookingAutoLifecycleLogic.startOfTodayMillis(it) }.distinctUntilChanged()
            ) { state, _, _ -> state }
                .collect { state ->
                    // Photographers cannot change a booking's status (the rules allow check-ins only)
                    if (!permissions.canCreateAndEditBookings) return@collect
                    val bookings = (state as? UiState.Success)?.data ?: return@collect
                    val excluded = buildSet {
                        synchronized(manuallyReopenedBookingIds) { addAll(manuallyReopenedBookingIds) }
                        synchronized(autoCompleteProcessedIds) { addAll(autoCompleteProcessedIds) }
                    }
                    val effectiveNow = maxOf(_clockMillis.value, System.currentTimeMillis())
                    val toComplete = BookingAutoLifecycleLogic.findPastActiveBookingsToComplete(
                        bookings = bookings,
                        nowMillis = effectiveNow,
                        excludedBookingIds = excluded
                    )
                    if (toComplete.isEmpty()) return@collect

                    val ids = toComplete.map { it.id }
                    autoCompleteProcessedIds.addAll(ids)
                    val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()

                    val result = repository.autoCompletePastBookings(ids, markPendingSync = hasSheets)
                    result.onSuccess { updatedCount ->
                        autoCloseLinkedFollowUps(
                            bookingIds = ids,
                            triggerStatus = BookingStatus.COMPLETED,
                            balanceCleared = false
                        )
                        appContext?.let { ctx ->
                            ids.forEach { bookingId ->
                                SessionReminderScheduler.cancelReminder(ctx, bookingId)
                            }
                        }
                        if (updatedCount > 0) {
                            val msg = if (updatedCount == 1) {
                                AppLocalization.tr("تم إنهاء حجز واحد انتهى موعده تلقائياً ✓", "1 past booking was auto-completed ✓")
                            } else {
                                AppLocalization.tr(
                                    "تم إنهاء $updatedCount حجز انتهى موعده تلقائياً ✓",
                                    "$updatedCount past bookings were auto-completed ✓"
                                )
                            }
                            emitMessage(msg)
                        }
                    }.onFailure { err ->
                        Log.w(TAG, "Auto-complete past bookings failed", err)
                        autoCompleteProcessedIds.removeAll(ids.toSet())
                    }
                }
        }

        // Connected devices live foreground heartbeat, auto teamLinkToken, cross-device unified sync, and arrival alerts
        if (appContext != null) {
            viewModelScope.launch {
                _isAppInForeground.collectLatest { foreground ->
                    if (!foreground) return@collectLatest
                    pushCurrentDeviceHeartbeat(synced = false)
                    while (true) {
                        delay(LIVE_HEARTBEAT_INTERVAL_MS)
                        _clockMillis.value = System.currentTimeMillis()
                        pushCurrentDeviceHeartbeat(synced = false)
                    }
                }
            }

            viewModelScope.launch {
                studioProfile.collect { profile ->
                    if (Firebase.auth.currentUser?.uid == currentUserId &&
                        profile.createdAt != null &&
                        autoEnsureTeamTokenChecked.compareAndSet(false, true)
                    ) {
                        if (!repository.moveSecretsToPrivate() && profile.teamLinkToken.trim().length < 16) {
                            repository.ensureTeamLinkToken(profile)
                        }
                    }
                }
            }

            viewModelScope.launch {
                connectedDevices.collect { devices ->
                    val now = System.currentTimeMillis()
                    val remoteDevices = devices.filter {
                        it.deviceId.isNotBlank() && it.deviceId != localDeviceId
                    }
                    val onlineNowIds = remoteDevices
                        .filter { device ->
                            val last = maxOf(
                                device.updatedAt?.toDate()?.time ?: 0L,
                                device.lastSeenAtMillis,
                                device.lastSyncedAtMillis
                            )
                            last > 0L && (now - last) <= TeamPresenceResolver.ONLINE_THRESHOLD_MILLIS
                        }
                        .mapTo(HashSet()) { it.deviceId }

                    if (!hasSeededConnectedDevices) {
                        if (devices.isNotEmpty() || (now - viewModelStartedAtMillis) > 4_000L) {
                            hasSeededConnectedDevices = true
                            knownOnlineDeviceIds = onlineNowIds
                        }
                        return@collect
                    }

                    val newlyOnline = remoteDevices.firstOrNull {
                        it.deviceId in onlineNowIds && it.deviceId !in knownOnlineDeviceIds
                    }
                    knownOnlineDeviceIds = onlineNowIds
                    if (newlyOnline != null) {
                        val label = newlyOnline.memberName.trim()
                            .ifBlank { newlyOnline.deviceName.trim() }
                            .ifBlank {
                                newlyOnline.userEmail.substringBefore("@").ifBlank {
                                    AppLocalization.tr("جهاز متصل", "Connected device")
                                }
                            }
                        val emailPart = newlyOnline.userEmail.trim()
                            .takeIf { it.isNotBlank() }
                            ?.let { " ($it)" }
                            .orEmpty()
                        emitMessage(
                            AppLocalization.tr(
                                "🟢 متصل الآن: $label$emailPart",
                                "🟢 Online now: $label$emailPart"
                            )
                        )
                    }
                }
            }

            viewModelScope.launch {
                workspaceSyncState.collect { state ->
                    if (state == null) return@collect

                    val ownerUpdate = AppUpdateManager.fromWorkspaceSyncState(state)
                    var handledUpdateBroadcast = false
                    if (ownerUpdate != null && ownerUpdate.versionCode > BuildConfig.VERSION_CODE) {
                        val currentState = _appUpdateState.value
                        val currentAvail = currentState.availableUpdate
                        val shouldReplace = currentAvail == null ||
                            ownerUpdate.versionCode > currentAvail.versionCode ||
                            (ownerUpdate.versionCode == currentAvail.versionCode && (
                                ownerUpdate.releaseNotes != currentAvail.releaseNotes ||
                                    ownerUpdate.apkUrl != currentAvail.apkUrl ||
                                    ownerUpdate.versionName != currentAvail.versionName
                                ))
                        if (shouldReplace) {
                            val keepDownloaded = currentState.downloadedVersionCode == ownerUpdate.versionCode &&
                                currentAvail?.apkUrl == ownerUpdate.apkUrl
                            val resolvedOwnerUpdate = if (currentAvail != null &&
                                ownerUpdate.versionCode == currentAvail.versionCode &&
                                ownerUpdate.apkUrl == currentAvail.apkUrl
                            ) {
                                ownerUpdate.copy(
                                    sha256 = ownerUpdate.sha256.ifBlank { currentAvail.sha256 },
                                    signingCertSha256 = ownerUpdate.signingCertSha256.ifBlank { currentAvail.signingCertSha256 },
                                    sizeBytes = if (ownerUpdate.sizeBytes > 0L) ownerUpdate.sizeBytes else currentAvail.sizeBytes
                                )
                            } else {
                                ownerUpdate
                            }
                            _appUpdateState.value = currentState.copy(
                                availableUpdate = resolvedOwnerUpdate,
                                downloadedApkPath = if (keepDownloaded) currentState.downloadedApkPath else null,
                                downloadedVersionCode = if (keepDownloaded) currentState.downloadedVersionCode else null,
                                downloadProgress = if (keepDownloaded) currentState.downloadProgress else 0
                            )
                        }

                        val fromOtherDevice = state.triggeredByDeviceId.isNotBlank() &&
                            state.triggeredByDeviceId != localDeviceId
                        val senderName = if (fromOtherDevice) state.triggeredByDeviceName.trim() else ""
                        val shouldAlert = AppUpdateManager.shouldNotifyForUpdate(
                            context = appContext,
                            currentVersionCode = BuildConfig.VERSION_CODE,
                            candidateVersionCode = ownerUpdate.versionCode,
                            syncNonce = state.syncNonce
                        )
                        if (shouldAlert) {
                            val isAlreadyReady = withContext(Dispatchers.IO) {
                                val ready = AppUpdateManager.findReadyDownloadedApk(appContext, ownerUpdate.versionCode) != null
                                val ok = AppUpdateManager.postUpdateAvailableNotification(
                                    context = appContext,
                                    update = ownerUpdate,
                                    senderDeviceName = senderName,
                                    syncNonce = state.syncNonce,
                                    isPreDownloaded = ready
                                )
                                if (!ok) {
                                    StudioDeviceIdentity.recordNotifiedUpdate(
                                        appContext,
                                        ownerUpdate.versionCode,
                                        state.syncNonce
                                    )
                                }
                                ready
                            }
                            if (isAlreadyReady) {
                                StudioDeviceIdentity.recordPromptedUpdateVersionCode(appContext, ownerUpdate.versionCode)
                            }
                            _pendingUpdateAlert.value = PendingUpdateAlert(
                                update = ownerUpdate,
                                senderDeviceName = senderName,
                                syncNonce = state.syncNonce
                            )
                            handledUpdateBroadcast = true
                        }
                        startSilentPreDownload(
                            update = ownerUpdate,
                            senderDeviceName = senderName,
                            syncNonce = state.syncNonce,
                            promptWhenReady = true
                        )
                    } else if (
                        BuildConfig.VERSION_CODE > state.latestAppVersionCode &&
                        Firebase.auth.currentUser?.uid == currentUserId &&
                        autoOwnerBroadcastChecked.compareAndSet(false, true)
                    ) {
                        viewModelScope.launch {
                            val ghUpdate = AppUpdateManager.fetchLatestUpdate(
                                currentVersionCode = 0,
                                workspaceSyncState = null
                            )
                            if (ghUpdate != null && ghUpdate.versionCode >= BuildConfig.VERSION_CODE) {
                                repository.publishWorkspaceSyncState(
                                    currentState = state,
                                    triggeredByDeviceId = localDeviceId,
                                    triggeredByDeviceName = localDeviceName,
                                    incrementNonce = true,
                                    latestAppVersionCode = ghUpdate.versionCode,
                                    latestAppVersionName = ghUpdate.versionName,
                                    latestApkUrl = ghUpdate.apkUrl,
                                    updateNotes = ghUpdate.releaseNotes
                                )
                            }
                        }
                    }

                    val prevNonce = lastObservedRemoteSyncNonce
                    lastObservedRemoteSyncNonce = state.syncNonce
                    if (prevNonce != null &&
                        state.syncNonce > prevNonce &&
                        state.triggeredByDeviceId.isNotBlank() &&
                        state.triggeredByDeviceId != localDeviceId
                    ) {
                        val sourceName = state.triggeredByDeviceName.ifBlank {
                            AppLocalization.tr("جهاز متصل", "connected device")
                        }
                        if (studioProfile.value.googleSheetsUrl.isNotBlank()) {
                            runGoogleSheetsSync(manualTrigger = false)
                        }
                        val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                        val profileNow = studioProfile.value
                        val syncNow = System.currentTimeMillis()
                        withContext(Dispatchers.IO) {
                            NextSessionWidgetUpdater.updateFromBookings(
                                context = appContext,
                                bookings = currentList,
                                studioName = profileNow.studioName,
                                currency = profileNow.currency.ifBlank { "ج.م" },
                                nowMillis = syncNow,
                                lastSyncedAtMillis = syncNow,
                                workspaceOwnerId = currentUserId
                            )
                        }
                        registerCurrentDeviceHeartbeat(synced = true)
                        if (!handledUpdateBroadcast) {
                            emitMessage(
                                AppLocalization.tr(
                                    "تم استلام تحديث موحّد من $sourceName ✓",
                                    "Received unified update from $sourceName ✓"
                                )
                            )
                        }
                    }
                }
            }

            viewModelScope.launch {
                val lastCheck = StudioDeviceIdentity.getLastUpdateCheckMillis(appContext)
                if (System.currentTimeMillis() - lastCheck >= AppUpdateManager.AUTO_CHECK_INTERVAL_MILLIS) {
                    checkForAppUpdate(manual = false)
                }
            }

            // Automatic zero-effort venue geocoding & GPS geofence arming
            // Uses conflate() + collect (NOT collectLatest) so saving one booking's coordinates
            // never cancels in-flight geocoding or Play Services geofence registration for other bookings.
            LocationTrackingPrefs.saveActiveWorkspaceOwnerId(appContext, currentUserId)
            viewModelScope.launch {
                // A check-in recorded in the background while a screen is open shows up at once.
                ShootPresenceRecorder.changes.drop(1).collect {
                    _localLocationOverlay.value = withContext(Dispatchers.IO) {
                        LocationTrackingPrefs.loadLocalOverlay(appContext, currentUserId)
                    }
                }
            }
            viewModelScope.launch {
                _latestRemoteBookings.collect { remoteList ->
                    if (remoteList == null) return@collect
                    handleRemoteLocationPresenceTransition(remoteList)
                    syncUnsyncedLocalLocationDataToCloud(remoteList, force = false)
                }
            }
            viewModelScope.launch {
                if (LocationTrackingPrefs.loadPendingLocationUpdates(appContext).isNotEmpty()) {
                    LocationSessionSyncScheduler.enqueueDrain(appContext)
                }
                combine(allBookingsFlow, dayAnchorMillisFlow) { bookings, _ -> bookings }
                    .distinctUntilChangedBy { list ->
                        list.map {
                            "${it.id}|${it.location.trim()}|${it.venueLat}|${it.venueLng}|${it.venueRadiusMeters}|${it.status}|${it.sessionDateMillis}|${it.activeOnSiteSessions().isNotEmpty()}"
                        }
                    }
                    .conflate()
                    .collect { bookings ->
                        delay(250L)
                        resolveAndArmVenueGeofencesLocked(bookings, forceReRegister = false)
                    }
            }
        }
    }

    fun onAppResumed() {
        _isAppInForeground.value = true
        val now = System.currentTimeMillis()
        _clockMillis.value = now
        val ctx = appContext
        if (ctx != null) {
            if (_cloudLocationRulesPending.value) {
                cloudReconnectEpoch.value += 1
            }
            registerCurrentDeviceHeartbeat(synced = false)
            viewModelScope.launch {
                val (overlay, rulesPending, autoTrack, memberName, hasPendingDeletions) = withContext(Dispatchers.IO) {
                    LocationTrackingPrefs.saveActiveWorkspaceOwnerId(ctx, currentUserId)
                    Tuple5(
                        LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId),
                        LocationTrackingPrefs.isCloudRulesSyncNeeded(ctx),
                        LocationTrackingPrefs.isAutoTrackingEnabled(ctx),
                        LocationTrackingPrefs.getMemberDisplayName(ctx, localDeviceName),
                        StudioLocalSnapshotCache.loadPendingSheetDeletions(ctx, currentUserId).isNotEmpty()
                    )
                }
                _localLocationOverlay.value = overlay
                _cloudLocationRulesPending.value = rulesPending
                _locationAutoTrackingEnabled.value = autoTrack
                _deviceMemberName.value = memberName
                _latestRemoteBookings.value?.let { remoteList ->
                    syncUnsyncedLocalLocationDataToCloud(remoteList, force = true)
                }
                triggerVenueGeofenceRefresh(forceReRegister = false, checkProximity = true)
                maybeAutoSyncSheetsOnResume(now, hasPendingDeletions)
                if ((now - StudioDeviceIdentity.getLastUpdateCheckMillis(ctx)) >= AppUpdateManager.AUTO_CHECK_INTERVAL_MILLIS) {
                    checkForAppUpdate(manual = false)
                }
            }
        } else {
            maybeAutoSyncSheetsOnResume(now, hasPendingDeletions = false)
        }
    }

    fun onAppStopped() {
        _isAppInForeground.value = false
    }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)

    private fun maybeAutoSyncSheetsOnResume(now: Long, hasPendingDeletions: Boolean) {
        val sheetsUrl = studioProfile.value.googleSheetsUrl.trim()
        if (sheetsUrl.isBlank()) return
        val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
        val hasDirtyBookings = currentList.any {
            (it.pendingSync || !it.syncedToSheet) &&
                it.totalAmount > 0.0 &&
                it.clientName.isNotBlank()
        }
        if (hasDirtyBookings || hasPendingDeletions) {
            if (now - lastDirtyFlushAtMillis >= 15_000L) {
                lastDirtyFlushAtMillis = now
                refreshFromGoogleSheets(manualTrigger = false)
            }
        } else {
            val lastPull = maxOf(lastAutoPullAtMillis, getLastSheetSyncMillis(sheetsUrl))
            if (lastPull == 0L || now - lastPull >= AUTO_SHEET_SYNC_INTERVAL_MS) {
                lastAutoPullAtMillis = now
                refreshFromGoogleSheets(manualTrigger = false)
            }
        }
    }

    private suspend fun autoCloseLinkedFollowUps(
        bookingIds: List<String>,
        triggerStatus: BookingStatus? = null,
        balanceCleared: Boolean = false
    ) {
        if (bookingIds.isEmpty()) return
        val idSet = bookingIds.toSet()
        val tasks = (followUpsState.value as? UiState.Success)?.data.orEmpty()
        val toClose = tasks.filter { task ->
            if (task.done || task.bookingId !in idSet || task.id.isBlank()) return@filter false
            val stage = task.stageEnum()
            when {
                triggerStatus == BookingStatus.CANCELLED -> true
                triggerStatus == BookingStatus.COMPLETED &&
                    (stage == FollowUpStage.PRE_BOOKING || stage == FollowUpStage.BEFORE_EVENT) -> true
                balanceCleared && stage == FollowUpStage.DEPOSIT_REMINDER -> true
                else -> false
            }
        }.map { it.id }
        if (toClose.isNotEmpty()) {
            repository.markFollowUpTasksDone(toClose)
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: BookingFilter) {
        _selectedFilter.value = filter
    }

    fun setFollowUpFilter(filter: FollowUpFilter) {
        _followUpFilter.value = filter
    }

    /** Two phones without internet gave two orders one number: this order gets its own. */
    fun giveNewReceiptNumber(booking: Booking) {
        viewModelScope.launch {
            val all = (bookingsState.value as? UiState.Success)?.data.orEmpty()
            val number = repository.unusedReceiptNumber(generateReceiptNumber())
            val shared = BookingListLogic.sameReceipt(booking, all).map { it.id }
            repository.changeReceiptNumber(booking.id, number, shared).fold(
                onSuccess = { emitMessage(AppLocalization.tr("رقم الإيصال بقى #$number ✓", "The receipt number is now #$number ✓")) },
                onFailure = {
                    emitMessage(it.inPlainWords("رقم الإيصال ما اتغيرش. لو الأوردر مكتمل، غيّر رقم الأوردر التاني", "The receipt number did not change. If this order is completed, change the other one"))
                }
            )
        }
    }

    fun generateReceiptNumber(): String {
        val currentBookings = (bookingsState.value as? UiState.Success)?.data.orEmpty()
        val existingSet = currentBookings
            .mapNotNull { StudioDigits.normalizeToLatin(it.receiptNumber).trim().toLongOrNull() }
            .toSet()
        val deletedSet = studioProfile.value.deletedReceiptNumbers
            .mapNotNull { StudioDigits.normalizeToLatin(it).trim().toLongOrNull() }
            .toSet()
        val maxLocalNumeric = existingSet.maxOrNull()
        val sheetNext = _nextReceiptIdFromSheet.value
        val candidateStr = when {
            sheetNext != null -> maxOf(sheetNext, (maxLocalNumeric ?: 0L) + 1L).toString()
            maxLocalNumeric != null -> (maxLocalNumeric + 1L).toString()
            else -> repository.generateReceiptNumber(currentBookings.map { it.receiptNumber })
        }
        var candidateNum = StudioDigits.normalizeToLatin(candidateStr).trim().toLongOrNull()
        if (candidateNum != null) {
            while (candidateNum in deletedSet || candidateNum in existingSet) {
                candidateNum++
            }
            return candidateNum.toString()
        }
        return candidateStr
    }

    fun computeKpis(
        bookings: List<Booking>,
        tasks: List<FollowUpTask>,
        expenses: List<StudioExpense> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        sheetsConfigured: Boolean = true
    ): StudioKpis {
        val now = nowMillis
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(now)
        val nowCal = Calendar.getInstance().apply { timeInMillis = now }
        val currentYear = nowCal.get(Calendar.YEAR)
        val currentMonth = nowCal.get(Calendar.MONTH)
        val tempCal = Calendar.getInstance()

        val active = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED }
        val totalRev = active.sumOf { it.totalAmount }
        val totalCollected = active.sumOf { it.depositAmount }
        val totalRem = active.sumOf { it.remainingAmount() }
        val totalNet = active.sumOf { it.financials().netProfit }
        val totalExp = expenses.sumOf { it.amount.coerceAtLeast(0.0) }
        val realNet = totalNet - totalExp
        val upcoming = active.count {
            it.statusEnum().isEditable && it.sessionDateMillis >= todayStart
        }
        val monthlyCount = active.count { b ->
            if (b.sessionDateMillis <= 0L) return@count false
            tempCal.timeInMillis = b.sessionDateMillis
            tempCal.get(Calendar.YEAR) == currentYear && tempCal.get(Calendar.MONTH) == currentMonth
        }
        val openTasks = tasks.count { !it.done }
        val overdueTasks = tasks.count { it.isOverdue(now) }
        val pendingDeliveries = ExpenseAndTeamAnalytics.findPendingDeliveries(bookings, now)
        val urgentDeliveries = pendingDeliveries.count { it.isOverdue || it.isDueWithin3Days }
        val pendingSyncCount = if (sheetsConfigured) {
            bookings.count { it.pendingSync && it.totalAmount > 0.0 && it.clientName.isNotBlank() }
        } else {
            0
        }
        return StudioKpis(
            totalRevenue = totalRev,
            totalCollected = totalCollected,
            totalRemaining = totalRem,
            totalNetProfit = totalNet,
            totalExpenses = totalExp,
            realNetProfit = realNet,
            upcomingCount = upcoming,
            monthlyBookingsCount = monthlyCount,
            totalActiveBookings = active.size,
            pendingFollowUps = openTasks,
            overdueFollowUps = overdueTasks,
            pendingDeliveriesCount = pendingDeliveries.size,
            urgentDeliveriesCount = urgentDeliveries,
            pendingSheetsSyncCount = pendingSyncCount
        )
    }

    private fun paidAmountWaits(bookingId: String) =
        PendingPayments.all.value.any { !it.refused && it.path == "users/$currentUserId/bookings/$bookingId" }

    private suspend fun syncBookingToSheetIfConfigured(
        booking: Booking,
        notifyError: Boolean = true
    ): SheetSyncResult? {
        if (booking.id.isBlank()) return null
        val profile = studioProfile.value
        val sheetsUrl = profile.googleSheetsUrl.trim()
        if (sheetsUrl.isBlank()) {
            if (booking.pendingSync) {
                repository.updateBookingSyncState(
                    booking.id,
                    pendingSync = false,
                    syncedToSheet = booking.syncedToSheet
                )
            }
            return null
        }
        val isOnline = appContext?.let { GoogleSheetsSyncClient.isNetworkAvailable(it) } ?: true
        if (!isOnline) {
            repository.updateBookingSyncState(booking.id, pendingSync = true, syncedToSheet = false)
            return SheetSyncResult(
                false,
                AppLocalization.tr("لا يوجد إنترنت — سيتم المزامنة عند عودة الاتصال", "No internet — will sync once back online")
            )
        }
        return syncMutex.withLock {
            val result = sheetsSyncClient.syncBooking(sheetsUrl, booking, profile)
            if (result.success) {
                repository.markBookingSentToSheet(booking)
            } else {
                repository.updateBookingSyncState(booking.id, pendingSync = true, syncedToSheet = false)
                if (notifyError) {
                    _sheetsTestResult.value = result
                }
            }
            result
        }
    }

    private suspend fun pullFromGoogleSheetsLocked(
        endpointUrl: String,
        secretToken: String,
        manualTrigger: Boolean
    ): Boolean {
        val isOnline = appContext?.let { GoogleSheetsSyncClient.isNetworkAvailable(it) } ?: true
        if (!isOnline) {
            if (manualTrigger) {
                emitMessage(
                    AppLocalization.tr(
                        "لا يوجد اتصال بالإنترنت حالياً لتحديث البيانات من Google Sheets",
                        "No internet connection to refresh from Google Sheets"
                    )
                )
            }
            return false
        }
        if (manualTrigger) {
            _isRefreshingFromSheet.value = true
        }
        return try {
            // Taken before the sheet is read: an order edited while it is on its way is left alone.
            val seenList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
            val fetchResult = sheetsSyncClient.fetchAllBookings(endpointUrl, currentUserId, secretToken)
            if (fetchResult.success) {
                fetchResult.nextReceiptId?.let { nextId ->
                    _nextReceiptIdFromSheet.value = nextId
                }
                val deleted = studioProfile.value.deletedReceiptNumbers
                val reopenedSnapshot = synchronized(manuallyReopenedBookingIds) { manuallyReopenedBookingIds.toSet() }
                val mergeRes = repository.importSheetBookings(fetchResult.rows, seenList, deleted, reopenedSnapshot)
                if (mergeRes.isFailure) {
                    val errMsg = mergeRes.exceptionOrNull()!!.inPlainWords("تعذر حفظ بيانات Google Sheets في السحابة", "Failed to save Google Sheets data to cloud")
                    if (manualTrigger) {
                        _sheetsTestResult.value = SheetSyncResult(false, errMsg, fetchResult.httpCode)
                        emitMessage(AppLocalization.tr("تعذر استيراد الحجوزات: $errMsg", "Failed to import bookings: $errMsg"))
                    }
                    return false
                }
                recordSheetSyncNow(endpointUrl)
                val summary = mergeRes.getOrThrow()
                _sheetIssues.value = summary.issues
                val importedCount = summary.importedCount
                val updatedCount = summary.updatedCount
                if (manualTrigger) {
                    _sheetsTestResult.value = SheetSyncResult(true, fetchResult.message, fetchResult.httpCode)
                    val msg = when {
                        importedCount > 0 && updatedCount > 0 ->
                            AppLocalization.tr(
                                "تم جلب $importedCount حجز وتحديث $updatedCount حجز من Google Sheets ✓",
                                "Imported $importedCount and updated $updatedCount booking(s) from Google Sheets ✓"
                            )
                        importedCount > 0 -> AppLocalization.tr(
                            "تم جلب $importedCount حجز جديد من Google Sheets ✓",
                            "Imported $importedCount new booking(s) from Google Sheets ✓"
                        )
                        updatedCount > 0 -> AppLocalization.tr(
                            "تم تحديث $updatedCount حجز من Google Sheets ✓",
                            "Updated $updatedCount booking(s) from Google Sheets ✓"
                        )
                        else -> AppLocalization.tr(
                            "البيانات محدثة بالكامل مع Google Sheets (${fetchResult.rowCount} حجز) ✓",
                            "Fully synced with Google Sheets (${fetchResult.rowCount} bookings) ✓"
                        )
                    }
                    emitMessage(withIssueCount(msg, summary.issues.size))
                } else if (importedCount > 0 || updatedCount > 0) {
                    val msg = if (AppLocalization.isEnglish()) {
                        val parts = buildList {
                            if (importedCount > 0) add("imported $importedCount")
                            if (updatedCount > 0) add("updated $updatedCount")
                        }.joinToString(" and ")
                        "Google Sheets sync: $parts booking(s) ✓"
                    } else {
                        val parts = buildList {
                            if (importedCount > 0) add("استيراد $importedCount")
                            if (updatedCount > 0) add("تحديث $updatedCount")
                        }.joinToString(" و")
                        "تم $parts حجز من Google Sheets ✓"
                    }
                    emitMessage(msg)
                }
                true
            } else {
                if (manualTrigger) {
                    _sheetsTestResult.value = SheetSyncResult(false, fetchResult.message, fetchResult.httpCode)
                    emitMessage(fetchResult.message)
                }
                false
            }
        } finally {
            if (manualTrigger) {
                _isRefreshingFromSheet.value = false
            }
        }
    }

    fun refreshFromGoogleSheets(manualTrigger: Boolean = true) {
        viewModelScope.launch {
            runGoogleSheetsSync(manualTrigger)
        }
    }

    private suspend fun runGoogleSheetsSync(manualTrigger: Boolean) {
        val profile = studioProfile.value
        val sheetsUrl = profile.googleSheetsUrl.trim()
        if (sheetsUrl.isBlank()) {
            if (manualTrigger) {
                emitMessage(
                    AppLocalization.tr(
                        "أدخل رابط Google Sheets من تبويب الإعدادات لتفعيل المزامنة التلقائية",
                        "Add your Google Sheets URL in Settings to enable auto-sync"
                    )
                )
            }
            return
        }
        val isOnline = appContext?.let { GoogleSheetsSyncClient.isNetworkAvailable(it) } ?: true
        if (!isOnline) {
            if (manualTrigger) {
                emitMessage(
                    AppLocalization.tr(
                        "لا يوجد اتصال بالإنترنت حالياً. بياناتك محفوظة محلياً بأمان.",
                        "No internet connection right now. Your data is safely saved locally."
                    )
                )
            }
            return
        }

        val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
        val hasLocalPending = currentList.any {
            (it.pendingSync || !it.syncedToSheet) && it.totalAmount > 0.0 && it.clientName.isNotBlank()
        } || (appContext?.let { StudioLocalSnapshotCache.loadPendingSheetDeletions(it, currentUserId).isNotEmpty() } == true)
        val showSyncingState = manualTrigger || hasLocalPending
        if (showSyncingState) _isSyncingSheets.value = true
        if (manualTrigger) _isRefreshingFromSheet.value = true

        try {
            val report = GoogleSheetsSyncCoordinator.syncWorkspace(
                context = appContext,
                workspaceOwnerId = currentUserId,
                repository = repository,
                syncClient = sheetsSyncClient,
                profile = profile,
                initialBookings = currentList,
                nowMillis = System.currentTimeMillis()
            )
            report.nextReceiptId?.let { _nextReceiptIdFromSheet.value = it }
            if (report.fetchSuccess && report.mergeError == null) {
                lastAutoPullAtMillis = System.currentTimeMillis()
            }
            report.issues?.let { _sheetIssues.value = it }
            val pushedOk = report.pushedCount
            val deletedOk = report.deletionsDrainedCount
            val pulledNew = report.pulledImportedCount
            val pulledUpdated = report.pulledUpdatedCount

            if (!report.fetchSuccess || report.mergeError != null) {
                val err = report.fetchMessage.ifBlank {
                    AppLocalization.tr("تعذرت المزامنة مع Google Sheets", "Google Sheets sync failed")
                }
                _sheetsTestResult.value = SheetSyncResult(false, err)
                if (manualTrigger) emitMessage(err)
            } else {
                val summary = if (AppLocalization.isEnglish()) {
                    val parts = buildList {
                        if (deletedOk > 0) add("deleted $deletedOk")
                        if (pushedOk > 0) add("uploaded $pushedOk")
                        if (pulledNew > 0) add("imported $pulledNew")
                        if (pulledUpdated > 0) add("updated $pulledUpdated")
                    }
                    when {
                        parts.isNotEmpty() -> "Google Sheets sync complete: ${parts.joinToString(" • ")} ✓"
                        report.pushedFailedCount > 0 -> "Synced with Google Sheets (${report.pushedFailedCount} upload(s) failed)"
                        else -> "Fully synced with Google Sheets (${report.fetchedRowCount} bookings) ✓"
                    }
                } else {
                    val parts = buildList {
                        if (deletedOk > 0) add("حذف $deletedOk")
                        if (pushedOk > 0) add("رفع $pushedOk")
                        if (pulledNew > 0) add("جلب $pulledNew")
                        if (pulledUpdated > 0) add("تحديث $pulledUpdated")
                    }
                    when {
                        parts.isNotEmpty() -> "اكتملت مزامنة Google Sheets: ${parts.joinToString(" • ")} ✓"
                        report.pushedFailedCount > 0 -> "تمت المزامنة مع فشل رفع ${report.pushedFailedCount} حجز"
                        else -> "البيانات محدثة بالكامل مع Google Sheets (${report.fetchedRowCount} حجز) ✓"
                    }
                }
                _sheetsTestResult.value = SheetSyncResult(report.pushedFailedCount == 0, summary, 200)
                if (manualTrigger || pushedOk > 0 || deletedOk > 0 || pulledNew > 0 || pulledUpdated > 0) {
                    emitMessage(if (manualTrigger) withIssueCount(summary, report.issues.orEmpty().size) else summary)
                }
            }
        } finally {
            if (showSyncingState) _isSyncingSheets.value = false
            if (manualTrigger) _isRefreshingFromSheet.value = false
        }
    }

    fun saveAndTestGoogleSheets(endpointUrl: String, secretToken: String) {
        viewModelScope.launch {
            val trimmedUrl = endpointUrl.trim()
            val trimmedSecret = secretToken.trim()
            val targetConfig = if (trimmedUrl.isNotBlank()) trimmedUrl to trimmedSecret else null
            // Suppress a duplicate background pull from the studioProfile collector for this manual save
            skipAutoFetchForConfig = targetConfig

            val saveRes = repository.updateGoogleSheetsConfig(
                url = trimmedUrl,
                secret = trimmedSecret,
                fallbackProfile = studioProfile.value
            )
            if (saveRes.isFailure) {
                skipAutoFetchForConfig = null
                val errMsg = saveRes.exceptionOrNull()!!.inPlainWords("تعذر حفظ إعدادات Google Sheets", "Failed to save Google Sheets settings")
                _sheetsTestResult.value = SheetSyncResult(false, errMsg)
                emitMessage(errMsg)
                return@launch
            }

            if (trimmedUrl.isBlank()) {
                lastSyncedSheetConfig = null
                val cleared = SheetSyncResult(
                    true,
                    AppLocalization.tr("تم حفظ الإعدادات وإيقاف ربط Google Sheets", "Settings saved and Google Sheets disconnected")
                )
                _sheetsTestResult.value = cleared
                emitMessage(cleared.message)
                return@launch
            }

            val isOnline = appContext?.let { GoogleSheetsSyncClient.isNetworkAvailable(it) } ?: true
            if (!isOnline) {
                val offlineRes = SheetSyncResult(
                    false,
                    AppLocalization.tr(
                        "تم حفظ الرابط، ولا يوجد اتصال بالإنترنت لاختباره الآن",
                        "URL saved, but no internet connection to test it right now"
                    )
                )
                _sheetsTestResult.value = offlineRes
                emitMessage(offlineRes.message)
                return@launch
            }

            syncMutex.withLock {
                _isSyncingSheets.value = true
                try {
                    val seenList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                    val fetchRes = sheetsSyncClient.fetchAllBookings(trimmedUrl, currentUserId, trimmedSecret)
                    if (fetchRes.success) {
                        fetchRes.nextReceiptId?.let { nextId ->
                            _nextReceiptIdFromSheet.value = nextId
                        }
                        if (fetchRes.rows.isNotEmpty()) {
                            val mergeRes = repository.importSheetBookings(
                                rows = fetchRes.rows,
                                seenBookings = seenList,
                                deletedReceiptNumbers = studioProfile.value.deletedReceiptNumbers,
                                excludedReopenedIds = synchronized(manuallyReopenedBookingIds) { manuallyReopenedBookingIds.toSet() }
                            )
                            mergeRes.onSuccess { _sheetIssues.value = it.issues }
                            if (mergeRes.isFailure) {
                                val errMsg = mergeRes.exceptionOrNull()!!.inPlainWords(
                                        "تم الاتصال بالشيت، ولكن تعذر حفظ الحجوزات في Firestore",
                                        "Connected to Sheet, but failed to save bookings to Firestore"
                                    )
                                val res = SheetSyncResult(false, errMsg, fetchRes.httpCode)
                                _sheetsTestResult.value = res
                                emitMessage(errMsg)
                                return@withLock
                            }
                        }
                        lastSyncedSheetConfig = targetConfig
                        recordSheetSyncNow(trimmedUrl)
                    }
                    val res = SheetSyncResult(fetchRes.success, fetchRes.message, fetchRes.httpCode)
                    _sheetsTestResult.value = res
                    emitMessage(res.message)
                } finally {
                    _isSyncingSheets.value = false
                }
            }
        }
    }

    fun createBooking(
        draft: Booking,
        autoCreateFollowUp: Boolean = true,
        onCreated: (String) -> Unit = {}
    ) {
        if (!creatingBookingGuard.compareAndSet(false, true)) return
        _isSaving.value = true
        viewModelScope.launch {
            try {
                val booking = draft.copy(receiptNumber = repository.unusedReceiptNumber(draft.receiptNumber))
                val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()
                val initialHistory = if (booking.depositAmount > 0.0 && booking.paymentHistory.isBlank()) {
                    PaymentHistoryCodec.serialize(
                        listOf(
                            PaymentRecord(
                                amount = booking.depositAmount,
                                method = booking.paymentMethod,
                                dateMillis = System.currentTimeMillis(),
                                note = if (booking.depositAmount >= booking.totalAmount && booking.totalAmount > 0.0) {
                                    AppLocalization.tr("سداد كامل عند الحجز", "Full payment on booking")
                                } else {
                                    AppLocalization.tr("عربون الحجز", "Booking deposit")
                                }
                            )
                        )
                    )
                } else {
                    booking.paymentHistory
                }
                val pendingBooking = booking.copy(
                    paymentHistory = initialHistory,
                    pendingSync = hasSheets,
                    syncedToSheet = false
                )
                val result = withSavingState {
                    val res = repository.createBooking(pendingBooking)
                    res.onSuccess { newId ->
                        if (autoCreateFollowUp) {
                            val isDepositPending = booking.depositAmount <= 0.0 && booking.totalAmount > 0.0
                            val stage = if (isDepositPending) FollowUpStage.DEPOSIT_REMINDER else FollowUpStage.BEFORE_EVENT
                            val priority = if (isDepositPending) FollowUpPriority.HIGH else FollowUpPriority.MEDIUM
                            val dueMillis = if (isDepositPending) {
                                System.currentTimeMillis() + 24L * 60L * 60L * 1000L
                            } else {
                                (booking.sessionDateMillis - 24L * 60L * 60L * 1000L)
                                    .coerceAtLeast(System.currentTimeMillis() + 3_600_000L)
                            }
                            val note = if (isDepositPending) {
                                AppLocalization.tr(
                                    "متابعة سداد العربون لتأكيد حجز ${booking.packageName}",
                                    "Follow up on deposit to confirm ${booking.packageName}"
                                )
                            } else {
                                AppLocalization.tr(
                                    "تأكيد توقيت ومكان سيشن ${booking.packageName} قبل الموعد بـ 24 ساعة",
                                    "Confirm time & location for ${booking.packageName} 24h before session"
                                )
                            }
                            repository.saveFollowUpTask(
                                FollowUpTask(
                                    bookingId = newId,
                                    clientName = booking.clientName,
                                    clientPhone = booking.clientPhone,
                                    dueDateMillis = dueMillis,
                                    stage = stage.name,
                                    priority = priority.name,
                                    done = false,
                                    note = note
                                )
                            )
                        }
                        StudioDigits.normalizeToLatin(booking.receiptNumber).trim().toLongOrNull()?.let { usedId ->
                            val currentNext = _nextReceiptIdFromSheet.value ?: 0L
                            _nextReceiptIdFromSheet.value = maxOf(currentNext, usedId + 1L)
                        }
                        if (booking.receiptNumber.isNotBlank()) {
                            repository.removeDeletedReceiptNumber(studioProfile.value, booking.receiptNumber)
                        }
                    }
                    res
                }
                result.onSuccess { newId ->
                    if (pendingBooking.hasResolvedVenueCoordinates()) {
                        appContext?.let { ctx ->
                            LocationTrackingPrefs.saveLocalVenuePin(
                                context = ctx,
                                workspaceOwnerId = currentUserId,
                                bookingId = newId,
                                locationText = pendingBooking.location,
                                lat = pendingBooking.venueLat!!,
                                lng = pendingBooking.venueLng!!,
                                radiusMeters = pendingBooking.venueRadiusMeters,
                                isManualPin = false
                            )
                            _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                        }
                    }
                    emitMessage(
                        if (hasSheets) {
                            AppLocalization.tr(
                                "تم حفظ الإيصال #${booking.receiptNumber} — جاري المزامنة مع Google Sheets...",
                                "Receipt #${booking.receiptNumber} saved — syncing with Google Sheets..."
                            )
                        } else {
                            AppLocalization.tr("تم حفظ الإيصال #${booking.receiptNumber} ✓", "Receipt #${booking.receiptNumber} saved ✓")
                        }
                    )
                    onCreated(newId)
                    if (hasSheets) {
                        viewModelScope.launch {
                            val savedWithId = pendingBooking.copy(id = newId)
                            val syncRes = syncBookingToSheetIfConfigured(savedWithId)
                            if (syncRes != null) {
                                emitMessage(
                                    if (syncRes.success) {
                                        AppLocalization.tr(
                                            "تمت مزامنة الإيصال #${booking.receiptNumber} مع Google Sheets ✓",
                                            "Receipt #${booking.receiptNumber} synced to Google Sheets ✓"
                                        )
                                    } else {
                                        AppLocalization.tr(
                                            "تم الحفظ في التطبيق، وتعذر إرساله لـ Sheets: ${syncRes.message}",
                                            "Saved in app, but failed to sync to Sheets: ${syncRes.message}"
                                        )
                                    }
                                )
                            }
                        }
                    }
                }.onFailure { err ->
                    emitMessage(err.inPlainWords("حدث خطأ أثناء حفظ الحجز", "Failed to save booking"))
                }
            } finally {
                creatingBookingGuard.set(false)
                if (activeSaveCount.get() <= 0) _isSaving.value = false
            }
        }
    }

    /** The order as it was when its editor opened, to tell the person's changes from another phone's. */
    private var openedForEdit: Booking? = null

    fun onEditorOpened(booking: Booking) {
        if (openedForEdit?.id != booking.id) openedForEdit = booking
    }

    fun onEditorClosed() {
        openedForEdit = null
    }

    fun updateBooking(edited: Booking, onUpdated: () -> Unit = {}) {
        viewModelScope.launch {
            val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()
            val existing = (bookingsState.value as? UiState.Success)?.data?.firstOrNull { it.id == edited.id }
            val opened = openedForEdit?.takeIf { it.id == edited.id }
            val booking = if (existing == null || opened == null) edited else when (val outcome = BookingEditMerge.merge(opened, edited, existing)) {
                is BookingEditOutcome.Save -> outcome.booking
                is BookingEditOutcome.Ask -> {
                    openedForEdit = BookingEditMerge.afterAsking(opened, existing)
                    emitMessage(outcome.message)
                    return@launch
                }
            }
            val reconciledHistory = PaymentHistoryCodec.reconcileForDepositChange(
                existingHistoryRaw = existing?.paymentHistory ?: booking.paymentHistory,
                previousDeposit = existing?.depositAmount ?: booking.depositAmount,
                newDeposit = booking.depositAmount,
                paymentMethod = booking.paymentMethod,
                totalAmount = booking.totalAmount
            )
            val promotedStatus = if (booking.statusEnum() == BookingStatus.PENDING && booking.depositAmount > 0.0) {
                BookingStatus.CONFIRMED.name
            } else {
                booking.status
            }
            val locationChanged = existing != null &&
                !booking.location.trim().equals(existing.location.trim(), ignoreCase = true)
            if (locationChanged && booking.location.isNotBlank()) {
                appContext?.let { LocationTrackingPrefs.clearGeocodeFailure(it, booking.location) }
            }
            val shouldClearCoords = locationChanged && !booking.hasResolvedVenueCoordinates()
            val pendingBooking = booking.copy(
                status = promotedStatus,
                paymentHistory = reconciledHistory,
                venueLat = if (shouldClearCoords) null else booking.venueLat,
                venueLng = if (shouldClearCoords) null else booking.venueLng,
                pendingSync = hasSheets,
                syncedToSheet = false
            )
            val result = withSavingState {
                val res = repository.updateBooking(pendingBooking, clearVenueCoordinates = shouldClearCoords, before = existing)
                res.onSuccess {
                    if (pendingBooking.id.isNotBlank()) {
                        val movedToTodayOrFuture = pendingBooking.sessionDateMillis >= BookingAutoLifecycleLogic.startOfTodayMillis()
                        if (movedToTodayOrFuture || !pendingBooking.statusEnum().isEditable) {
                            markManuallyReopened(pendingBooking.id, false)
                            autoCompleteProcessedIds.remove(pendingBooking.id)
                        }
                        autoCloseLinkedFollowUps(
                            bookingIds = listOf(pendingBooking.id),
                            triggerStatus = pendingBooking.statusEnum().takeIf { !it.isEditable },
                            balanceCleared = pendingBooking.remainingAmount() <= 0.0 && pendingBooking.totalAmount > 0.0
                        )
                    }
                }
                res
            }
            result.onSuccess { saved ->
                appContext?.let { ctx ->
                    if (shouldClearCoords) {
                        LocationTrackingPrefs.clearLocalVenuePin(ctx, currentUserId, pendingBooking.id)
                        _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                    } else if (pendingBooking.hasResolvedVenueCoordinates()) {
                        LocationTrackingPrefs.saveLocalVenuePin(
                            context = ctx,
                            workspaceOwnerId = currentUserId,
                            bookingId = pendingBooking.id,
                            locationText = pendingBooking.location,
                            lat = pendingBooking.venueLat!!,
                            lng = pendingBooking.venueLng!!,
                            radiusMeters = pendingBooking.venueRadiusMeters,
                            isManualPin = false
                        )
                        _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                    }
                }
                emitMessage(
                    if (hasSheets) {
                        AppLocalization.tr(
                            "تم تحديث بيانات الحجز — جاري تحديث Google Sheets...",
                            "Booking updated — syncing with Google Sheets..."
                        )
                    } else {
                        AppLocalization.tr("تم تحديث بيانات الحجز بنجاح ✓", "Booking updated ✓")
                    }
                )
                onUpdated()
                if (hasSheets) {
                    viewModelScope.launch {
                        val syncRes = if (paidAmountWaits(saved.id)) null else syncBookingToSheetIfConfigured(saved)
                        if (syncRes != null) {
                            emitMessage(
                                if (syncRes.success) {
                                    AppLocalization.tr("تم تحديث Google Sheets بنجاح ✓", "Google Sheets updated ✓")
                                } else {
                                    AppLocalization.tr(
                                        "تم التحديث محلياً، وتعذر تحديث Sheets: ${syncRes.message}",
                                        "Updated locally, but Sheets sync failed: ${syncRes.message}"
                                    )
                                }
                            )
                        }
                    }
                }
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تحديث الحجز", "Failed to update booking"))
            }
        }
    }

    /** The paid amounts this account typed that another phone changed meanwhile. */
    val paidAmountsToReview: StateFlow<List<PendingPayment>> = PendingPayments.all
        .map { PendingPayments.toReview(Firebase.auth.currentUser?.uid.orEmpty(), it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), emptyList())

    fun paymentEntries(bookingId: String): Flow<List<PaymentEntry>> =
        if (permissions.canCreateAndEditBookings) repository.observePaymentEntries(bookingId) else flowOf(emptyList())

    fun answerPaidAmount(payment: PendingPayment, keepMine: Boolean) {
        viewModelScope.launch {
            repository.answerPaidAmount(payment, keepMine)
            emitMessage(AppLocalization.tr("تمام، اتحفظ اختيارك ✓", "Your choice is saved ✓"))
        }
    }

    fun recordPayment(
        booking: Booking,
        addedAmount: Double,
        paymentMethod: PaymentMethod? = null,
        note: String = ""
    ) {
        if (addedAmount <= 0.0) return
        viewModelScope.launch {
            val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()
            val result = withSavingState {
                repository.recordPaymentAtomic(
                    booking = booking,
                    addedAmount = addedAmount,
                    paymentMethod = paymentMethod,
                    note = note,
                    markPendingSync = hasSheets
                )
            }
            result.onSuccess { (committed, waitingForInternet) ->
                if (committed.id.isNotBlank() && committed.remainingAmount() <= 0.0) {
                    autoCloseLinkedFollowUps(
                        bookingIds = listOf(committed.id),
                        triggerStatus = null,
                        balanceCleared = true
                    )
                }
                if (waitingForInternet) {
                    emitMessage(
                        AppLocalization.tr(
                            "الدفعة اتحفظت على الموبايل، وهتتبعت لوحدها أول ما النت يرجع. ماتسجلهاش تاني",
                            "The payment is saved on this phone and goes up by itself once the internet is back. Don't record it again"
                        )
                    )
                    return@onSuccess
                }
                emitMessage(AppLocalization.tr("تم تسجيل الدفعة وتحديث الإيصال ✓", "Payment recorded and receipt updated ✓"))
                if (hasSheets) {
                    viewModelScope.launch {
                        syncBookingToSheetIfConfigured(committed, notifyError = false)
                    }
                }
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تسجيل الدفعة", "Failed to record payment"))
            }
        }
    }

    fun updateBookingDelivery(
        booking: Booking,
        stage: DeliveryStage,
        galleryLink: String = booking.galleryLink
    ) {
        viewModelScope.launch {
            val result = repository.updateBookingDelivery(booking.id, stage, galleryLink)
            result.onSuccess {
                emitMessage(
                    AppLocalization.tr(
                        "تم تحديث مرحلة التسليم إلى: ${stage.arabicLabel} ✓",
                        "Delivery stage updated to: ${stage.englishLabel} ✓"
                    )
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تحديث حالة التسليم", "Failed to update delivery status"))
            }
        }
    }

    fun markPhotographerPaid(
        bookingIds: List<String>,
        photographerName: String,
        paid: Boolean = true,
        assignmentIds: List<String> = emptyList()
    ) {
        if (bookingIds.isEmpty() && assignmentIds.isEmpty()) return
        viewModelScope.launch {
            val result = repository.markPhotographerPaid(bookingIds, paid, assignmentIds)
            result.onSuccess {
                emitMessage(
                    if (paid) {
                        AppLocalization.tr(
                            "تم تسديد مستحقات المصور $photographerName ✓",
                            "Marked $photographerName payouts as paid ✓"
                        )
                    } else {
                        AppLocalization.tr(
                            "تم إعادة فتح مستحقات المصور $photographerName",
                            "Reopened $photographerName payouts"
                        )
                    }
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تحديث حساب المصور", "Failed to update photographer payout"))
            }
        }
    }

    fun saveExpense(expense: StudioExpense, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withSavingState { repository.saveExpense(expense) }
            result.onSuccess { id ->
                countReportedCosts(currentExpenses().filterNot { it.id == id } + expense.copy(id = id))
                emitMessage(
                    if (expense.id.isBlank()) {
                        AppLocalization.tr("تم تسجيل المصروف بنجاح ✓", "Expense added ✓")
                    } else {
                        AppLocalization.tr("تم تحديث المصروف ✓", "Expense updated ✓")
                    }
                )
                onSaved()
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حفظ المصروف", "Failed to save expense"))
            }
        }
    }

    private fun currentExpenses(): List<StudioExpense> = (expensesState.value as? UiState.Success)?.data.orEmpty()

    /** Once the ads written by hand are gone, the cost in that month's campaign reports counts from then on. */
    private suspend fun countReportedCosts(expenses: List<StudioExpense>): List<AdRecord> {
        val counted = AdRecords.costsToRestore(expenses)
        if (counted.isNotEmpty()) {
            repository.saveAdRecords(counted, expenses.mapTo(HashSet()) { it.id }).onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تحديث تكلفة الإعلانات", "Failed to update the ads cost"))
            }
        }
        return counted
    }

    private suspend fun saveImportedAds(records: List<AdRecord>): Boolean {
        val result = repository.saveAdRecords(records, currentExpenses().mapTo(HashSet()) { it.id })
        result.onSuccess {
            emitMessage(
                AppLocalization.tr(
                    "اتسجل ${MoneyInsights.arabicCount(records.size, "تقرير حملة", "تقريرين حملات", "تقارير حملات")} ✓",
                    if (records.size == 1) "1 campaign report saved ✓" else "${records.size} campaign reports saved ✓"
                )
            )
        }.onFailure { err ->
            emitMessage(err.inPlainWords("تعذر حفظ تقارير الحملات", "Failed to save the campaign reports"))
        }
        return result.isSuccess
    }

    /** How many clients were really interested, written by hand on reports that are already there. */
    fun saveAdRecords(records: List<AdRecord>, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            repository.saveAdRecords(records, currentExpenses().mapTo(HashSet()) { it.id })
                .onSuccess { onSaved() }
                .onFailure { err -> emitMessage(err.inPlainWords("تعذر حفظ العدد", "Failed to save the number")) }
        }
    }

    fun deleteAdRecords(records: List<AdRecord>) {
        viewModelScope.launch {
            val failure = records.map { repository.deleteExpense(it.id) }.firstNotNullOfOrNull { it.exceptionOrNull() }
            if (failure != null) {
                emitMessage(failure.inPlainWords("تعذر مسح التقارير", "Failed to delete the reports"))
                return@launch
            }
            emitMessageWithAction(AppLocalization.tr("اتمسحت التقارير", "Reports deleted"), AppLocalization.tr("تراجع", "Undo")) {
                viewModelScope.launch { repository.saveAdRecords(records, currentExpenses().mapTo(HashSet()) { it.id }) }
            }
        }
    }

    fun deleteExpense(expense: StudioExpense) {
        viewModelScope.launch {
            val result = repository.deleteExpense(expense.id)
            result.onSuccess {
                val record = AdRecords.read(expense)
                val counted = countReportedCosts(currentExpenses().filterNot { it.id == expense.id })
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = AppLocalization.tr("تم حذف المصروف \"${expense.title}\"", "Deleted expense \"${expense.title}\""),
                        actionLabel = AppLocalization.tr("تراجع", "Undo"),
                        onAction = {
                            viewModelScope.launch {
                                val known = currentExpenses().mapTo(HashSet()) { it.id }
                                // A campaign report keeps its own id, so importing it again never makes a second one.
                                if (record != null) repository.saveAdRecords(listOf(record), known)
                                else repository.saveExpense(expense.copy(id = ""))
                                if (counted.isNotEmpty()) repository.saveAdRecords(counted.map { it.copy(recordedByHand = true) }, known)
                            }
                        }
                    )
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حذف المصروف", "Failed to delete expense"))
            }
        }
    }

    fun updateBookingStatus(
        booking: Booking,
        newStatus: BookingStatus
    ) {
        val previousStatus = booking.statusEnum()
        if (previousStatus == newStatus) return
        if (booking.id.isNotBlank()) {
            if (previousStatus == BookingStatus.COMPLETED && newStatus.isEditable) {
                markManuallyReopened(booking.id, true)
                autoCompleteProcessedIds.remove(booking.id)
            } else if (!newStatus.isEditable) {
                markManuallyReopened(booking.id, false)
            }
        }
        viewModelScope.launch {
            val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()
            val result = repository.updateBookingStatus(booking.id, newStatus, markPendingSync = hasSheets)
            result.onSuccess {
                if (booking.id.isNotBlank() && !newStatus.isEditable) {
                    autoCloseLinkedFollowUps(
                        bookingIds = listOf(booking.id),
                        triggerStatus = newStatus,
                        balanceCleared = false
                    )
                }
                val canUndo = newStatus.isEditable || (previousStatus == BookingStatus.COMPLETED && newStatus == BookingStatus.IN_PROGRESS)
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = AppLocalization.tr(
                            "تم تغيير حالة ${booking.clientName} إلى: ${newStatus.arabicLabel}",
                            "Changed ${booking.clientName} status to: ${newStatus.englishLabel}"
                        ),
                        actionLabel = if (canUndo) AppLocalization.tr("تراجع", "Undo") else null,
                        onAction = if (canUndo) {
                            {
                                viewModelScope.launch {
                                    if (booking.id.isNotBlank() && !previousStatus.isEditable) {
                                        markManuallyReopened(booking.id, false)
                                    }
                                    repository.updateBookingStatus(booking.id, previousStatus, markPendingSync = hasSheets)
                                    if (hasSheets) {
                                        val liveBooking = (bookingsState.value as? UiState.Success)?.data
                                            ?.firstOrNull { it.id == booking.id } ?: booking
                                        syncBookingToSheetIfConfigured(
                                            liveBooking.copy(status = previousStatus.name),
                                            notifyError = false
                                        )
                                    }
                                }
                            }
                        } else null
                    )
                )
                if (hasSheets) {
                    viewModelScope.launch {
                        val liveBooking = (bookingsState.value as? UiState.Success)?.data
                            ?.firstOrNull { it.id == booking.id } ?: booking
                        syncBookingToSheetIfConfigured(
                            liveBooking.copy(status = newStatus.name, pendingSync = true, syncedToSheet = false),
                            notifyError = false
                        )
                    }
                }
            }.onFailure { err ->
                if (booking.id.isNotBlank() && previousStatus == BookingStatus.COMPLETED && newStatus.isEditable) {
                    markManuallyReopened(booking.id, false)
                }
                emitMessage(err.inPlainWords("تعذر تغيير حالة الحجز", "Failed to change booking status"))
            }
        }
    }

    fun reopenCompletedBooking(booking: Booking) {
        if (booking.statusEnum() != BookingStatus.COMPLETED) return
        if (booking.id.isNotBlank()) {
            markManuallyReopened(booking.id, true)
            autoCompleteProcessedIds.remove(booking.id)
        }
        updateBookingStatus(booking, BookingStatus.IN_PROGRESS)
    }

    fun updateBookingReminder(bookingId: String, reminderMinutes: Long) {
        viewModelScope.launch {
            val result = repository.updateBookingReminder(bookingId, reminderMinutes)
            result.onSuccess {
                emitMessage(
                    if (reminderMinutes > 0L) {
                        AppLocalization.tr("تم جدولة تنبيه موعد السيشن ✓", "Session reminder scheduled ✓")
                    } else {
                        AppLocalization.tr("تم إيقاف تنبيه هذا الحجز", "Reminder disabled for this booking")
                    }
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تحديث التنبيه", "Failed to update reminder"))
            }
        }
    }

    fun deleteBooking(booking: Booking, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            val linkedTasks = (followUpsState.value as? UiState.Success)?.data.orEmpty()
                .filter { it.bookingId == booking.id }
                .map { it.id }
            val result = repository.deleteBooking(booking.id, linkedTasks)
            result.onSuccess {
                if (clientSources.value.of(booking.id) != null) setClientSource(booking.id, null, "")
                markManuallyReopened(booking.id, false)
                autoCompleteProcessedIds.remove(booking.id)
                appContext?.let { ctx ->
                    SessionReminderScheduler.cancelReminder(ctx, booking.id)
                }
                val profile = studioProfile.value
                val sheetsUrl = profile.googleSheetsUrl.trim()
                val receiptNo = booking.receiptNumber.trim()
                if (receiptNo.isNotBlank()) {
                    repository.recordDeletedReceiptNumber(profile, receiptNo)
                }
                onDeleted()

                if (sheetsUrl.isNotBlank() && receiptNo.isNotBlank()) {
                    val pendingDeletion = PendingSheetDeletion(
                        receiptNumber = receiptNo,
                        clientName = booking.clientName,
                        occasionType = booking.occasionType,
                        sessionDateMillis = booking.sessionDateMillis
                    )
                    appContext?.let { ctx ->
                        StudioLocalSnapshotCache.enqueuePendingSheetDeletion(ctx, currentUserId, pendingDeletion)
                    }
                    repository.enqueueCloudSheetDeletion(pendingDeletion)
                    val isOnline = appContext?.let { GoogleSheetsSyncClient.isNetworkAvailable(it) } ?: true
                    if (!isOnline) {
                        emitMessage(
                            AppLocalization.tr(
                                "تم حذف الحجز #$receiptNo (سيُحذف من الشيت والتقويم عند عودة الإنترنت)",
                                "Deleted booking #$receiptNo (will be removed from Sheet & Calendar when online)"
                            )
                        )
                    } else {
                        viewModelScope.launch {
                            val delRes = syncMutex.withLock {
                                sheetsSyncClient.deleteBooking(
                                    endpointUrl = sheetsUrl,
                                    receiptNumber = receiptNo,
                                    clientName = booking.clientName,
                                    occasionType = booking.occasionType,
                                    sessionDateMillis = booking.sessionDateMillis,
                                    profile = profile
                                )
                            }
                            if (delRes.success) {
                                appContext?.let { ctx ->
                                    StudioLocalSnapshotCache.removePendingSheetDeletion(ctx, currentUserId, receiptNo)
                                }
                                repository.removeCloudSheetDeletion(receiptNo)
                                repository.removeDeletedReceiptNumber(studioProfile.value, receiptNo)
                                emitMessage(
                                    AppLocalization.tr(
                                        "تم حذف الحجز #$receiptNo من التطبيق وGoogle Sheets والتقويم ✓",
                                        "Deleted booking #$receiptNo from app, Google Sheets & Calendar ✓"
                                    )
                                )
                            } else {
                                _sheetsTestResult.value = delRes
                                emitMessage(delRes.message)
                            }
                        }
                    }
                } else {
                    emitMessage(AppLocalization.tr("تم حذف الحجز #$receiptNo", "Deleted booking #$receiptNo"))
                }
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حذف الحجز", "Failed to delete booking"))
            }
        }
    }

    // --- FOLLOW-UP QUEUE ACTIONS ---

    fun saveFollowUpTask(task: FollowUpTask, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withSavingState { repository.saveFollowUpTask(task) }
            result.onSuccess {
                emitMessage(
                    if (task.id.isBlank()) {
                        AppLocalization.tr("تمت إضافة مهمة المتابعة ✓", "Follow-up task added ✓")
                    } else {
                        AppLocalization.tr("تم تحديث مهمة المتابعة", "Follow-up task updated")
                    }
                )
                onSaved()
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حفظ مهمة المتابعة", "Failed to save follow-up task"))
            }
        }
    }

    fun toggleFollowUpTaskDone(task: FollowUpTask, newDone: Boolean) {
        viewModelScope.launch {
            val result = repository.toggleFollowUpTaskDone(task.id, newDone)
            result.onSuccess {
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = if (newDone) {
                            AppLocalization.tr("تم إنجاز متابعة ${task.clientName} ✓", "Completed follow-up for ${task.clientName} ✓")
                        } else {
                            AppLocalization.tr("تمت إعادة فتح مهمة المتابعة", "Follow-up task reopened")
                        },
                        actionLabel = AppLocalization.tr("تراجع", "Undo"),
                        onAction = {
                            viewModelScope.launch {
                                repository.toggleFollowUpTaskDone(task.id, !newDone)
                            }
                        }
                    )
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تحديث حالة المتابعة", "Failed to update follow-up status"))
            }
        }
    }

    fun deleteFollowUpTask(task: FollowUpTask) {
        viewModelScope.launch {
            val result = repository.deleteFollowUpTask(task.id)
            result.onSuccess {
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = AppLocalization.tr("تم حذف مهمة متابعة ${task.clientName}", "Deleted follow-up for ${task.clientName}"),
                        actionLabel = AppLocalization.tr("تراجع", "Undo"),
                        onAction = {
                            viewModelScope.launch {
                                repository.saveFollowUpTask(task.copy(id = ""))
                            }
                        }
                    )
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حذف المهمة", "Failed to delete task"))
            }
        }
    }

    // --- PACKAGES & STUDIO PROFILE ---

    fun savePackage(pkg: StudioPackage, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withSavingState { repository.savePackage(pkg) }
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم حفظ باقة \"${pkg.name}\"", "Saved package \"${pkg.name}\""))
                onSaved()
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حفظ الباقة", "Failed to save package"))
            }
        }
    }

    fun deletePackage(packageId: String) {
        viewModelScope.launch {
            val result = repository.deletePackage(packageId)
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم حذف الباقة", "Package deleted"))
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حذف الباقة", "Failed to delete package"))
            }
        }
    }

    fun addStarterPackages() {
        if (!addingStartersGuard.compareAndSet(false, true)) return
        _isSaving.value = true
        viewModelScope.launch {
            try {
                val result = withSavingState { repository.addStarterPackages() }
                result.onSuccess {
                    emitMessage(AppLocalization.tr("تم إضافة 4 باقات تصوير افتراضية بنجاح", "Added 4 starter packages ✓"))
                }.onFailure { err ->
                    emitMessage(err.inPlainWords("تعذر إضافة الباقات", "Failed to add packages"))
                }
            } finally {
                addingStartersGuard.set(false)
                if (activeSaveCount.get() <= 0) _isSaving.value = false
            }
        }
    }

    fun saveStudioProfile(profile: StudioProfile) {
        viewModelScope.launch {
            val result = withSavingState { repository.saveStudioProfile(profile, before = studioProfile.value) }
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم حفظ الإعدادات بنجاح ✓", "Settings saved ✓"))
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر حفظ الإعدادات", "Failed to save settings"))
            }
        }
    }

    fun applyStudioAccessCode(rawInput: String, onLinked: () -> Unit = {}) {
        _accessCodeStatus.value = null
        val payload = StudioAccessLinkCodec.decode(rawInput)
        val hasCloudWorkspaceToken = payload != null &&
            payload.ownerUid.isNotBlank() &&
            payload.teamLinkToken.length >= 16
        val hasValidSheetsUrl = payload != null &&
            GoogleSheetsSyncClient.isValidAppsScriptUrl(payload.googleSheetsUrl)

        if (payload == null || (!hasCloudWorkspaceToken && !hasValidSheetsUrl)) {
            val msg = AppLocalization.tr(
                "كود الصلاحية غير صالح أو غير مكتمل؛ تأكد من نسخ الكود بالكامل.",
                "Invalid or incomplete access code. Make sure you copied the full code."
            )
            _accessCodeStatus.value = SheetSyncResult(false, msg)
            emitMessage(msg)
            return
        }
        viewModelScope.launch {
            val signedInUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull().orEmpty()
            var cloudJoinFailureNote: String? = null
            if (hasCloudWorkspaceToken && signedInUid.isNotBlank() && payload.ownerUid != signedInUid) {
                val joinRes = withSavingState {
                    repository.joinWorkspaceViaTeamLinkToken(
                        ownerUid = payload.ownerUid,
                        ownerEmail = payload.ownerEmail,
                        studioName = payload.studioName,
                        teamLinkToken = payload.teamLinkToken,
                        memberLabel = _deviceMemberName.value
                    )
                }
                if (joinRes.isSuccess) {
                    val sharedAccess = joinRes.getOrNull()
                    if (sharedAccess != null && appContext != null) {
                        StudioLocalSnapshotCache.saveSharedWorkspace(appContext, signedInUid, sharedAccess)
                        StudioLocalSnapshotCache.markSharedWorkspaceAccepted(
                            context = appContext,
                            signedInUid = signedInUid,
                            ownerUid = sharedAccess.ownerUid,
                            accepted = true
                        )
                        WidgetBackgroundRefreshScheduler.saveWorkspaceOwnerId(appContext, sharedAccess.ownerUid)
                    }
                    val okMsg = AppLocalization.tr(
                        "تم ربط الجهاز بمساحة الاستوديو المشتركة بنجاح! جاري مزامنة جميع الحجوزات وتتبع اللوكيشن لحظياً ✓",
                        "Device linked to the shared studio workspace! Syncing all bookings & live GPS tracking ✓"
                    )
                    _accessCodeStatus.value = SheetSyncResult(success = true, message = okMsg, httpCode = 200)
                    emitMessage(okMsg)
                    onLinked()
                    return@launch
                } else {
                    cloudJoinFailureNote = joinRes.exceptionOrNull()?.inPlainWords("تعذر الانضمام للاستوديو", "Could not join the studio")
                    if (!hasValidSheetsUrl) {
                        val failMsg = cloudJoinFailureNote ?: AppLocalization.tr(
                            "تعذر ربط الجهاز بمساحة الاستوديو المشتركة",
                            "Failed to join the shared studio workspace"
                        )
                        _accessCodeStatus.value = SheetSyncResult(false, failMsg)
                        emitMessage(failMsg)
                        return@launch
                    }
                }
            }

            val existing = studioProfile.value
            val resolvedSecret = if (payload.isDirectUrlOnly) existing.googleSheetsSecret else payload.googleSheetsSecret
            val targetConfig = payload.googleSheetsUrl to resolvedSecret
            skipAutoFetchForConfig = targetConfig

            val merged = if (payload.isDirectUrlOnly) {
                existing.copy(googleSheetsUrl = payload.googleSheetsUrl)
            } else {
                existing.copy(
                    studioName = payload.studioName,
                    studioEnglishName = payload.studioEnglishName,
                    studioPhone = payload.studioPhone,
                    studioPhone2 = payload.studioPhone2,
                    studioAddress = payload.studioAddress,
                    qrUrl = payload.qrUrl,
                    googleSheetsUrl = payload.googleSheetsUrl,
                    googleSheetsSecret = payload.googleSheetsSecret,
                    currency = payload.currency,
                    receiptTheme = payload.receiptTheme,
                    receiptTerms = payload.receiptTerms
                )
            }
            try {
                val saveRes = withSavingState { repository.saveStudioProfile(merged, before = existing) }
                if (saveRes.isFailure) {
                    val errMsg = saveRes.exceptionOrNull()!!.inPlainWords("تعذر حفظ إعدادات الربط", "Failed to save connection settings")
                    val fullMsg = AppLocalization.tr("تعذر حفظ إعدادات الربط: $errMsg", "Failed to save connection settings: $errMsg")
                    _accessCodeStatus.value = SheetSyncResult(false, fullMsg)
                    emitMessage(fullMsg)
                    return@launch
                }
                val pullOk = syncMutex.withLock {
                    pullFromGoogleSheetsLocked(
                        endpointUrl = payload.googleSheetsUrl,
                        secretToken = resolvedSecret,
                        manualTrigger = true
                    )
                }
                val sheetRes = _sheetsTestResult.value
                if (pullOk) {
                    lastSyncedSheetConfig = targetConfig
                    val baseOk = sheetRes?.message ?: AppLocalization.tr("تم تفعيل الربط وجلب البيانات بنجاح ✓", "Connected and synced data ✓")
                    val sheetsOnlyNote = if (!hasCloudWorkspaceToken) {
                        AppLocalization.tr(
                            "تنبيه: هذا الربط لـ Google Sheets فقط ولن يُظهر الأجهزة المتصلة لحظياً — للرؤية المتبادلة استخدم نفس حساب Google أو الصلاحية المباشرة عبر Gmail.",
                            "Note: Sheets-only link does not share live connected devices — use the same Google account or direct Gmail access for live two-way visibility."
                        )
                    } else {
                        null
                    }
                    val notesJoined = listOfNotNull(cloudJoinFailureNote, sheetsOnlyNote)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    _accessCodeStatus.value = SheetSyncResult(
                        success = true,
                        message = if (notesJoined.isBlank()) baseOk else "$baseOk ($notesJoined)",
                        httpCode = sheetRes?.httpCode ?: 200
                    )
                    onLinked()
                } else {
                    _accessCodeStatus.value = SheetSyncResult(
                        success = false,
                        message = sheetRes?.message ?: AppLocalization.tr(
                            "تم حفظ الرابط لكن تعذر جلب البيانات من Google Sheets (تحقق من الإنترنت)",
                            "Link saved, but could not fetch data from Google Sheets (check internet)"
                        ),
                        httpCode = sheetRes?.httpCode ?: 0
                    )
                }
            } finally {
                if (skipAutoFetchForConfig == targetConfig) {
                    skipAutoFetchForConfig = null
                }
            }
        }
    }

    fun ensureTeamLinkToken(
        forceRotate: Boolean = false,
        onReady: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.ensureTeamLinkToken(studioProfile.value, forceRotate = forceRotate)
            res.onSuccess { token ->
                if (token.isNotBlank()) onReady(token)
            }.onFailure { err ->
                Log.w(TAG, "Unable to ensure teamLinkToken", err)
            }
        }
    }

    // --- ZERO-EFFORT GPS GEOFENCE TRACKING ---

    fun triggerVenueGeofenceRefresh(
        forceReRegister: Boolean = false,
        checkProximity: Boolean = false
    ) {
        val ctx = appContext ?: return
        viewModelScope.launch {
            if (LocationTrackingPrefs.loadPendingLocationUpdates(ctx).isNotEmpty()) {
                LocationSessionSyncScheduler.enqueueDrain(ctx)
            }
            val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
            resolveAndArmVenueGeofencesLocked(
                bookings = currentList,
                forceReRegister = forceReRegister,
                runProximityCheck = checkProximity
            )
        }
    }

    private suspend fun resolveAndArmVenueGeofencesLocked(
        bookings: List<Booking>,
        forceReRegister: Boolean,
        runProximityCheck: Boolean = false
    ) = venueGeofenceMutex.withLock {
        val ctx = appContext ?: return@withLock
        val nowMillis = System.currentTimeMillis()
        LocationTrackingPrefs.saveActiveWorkspaceOwnerId(ctx, currentUserId)
        val updatedList = bookings.toMutableList()

        val candidates = bookings.filter { b ->
            LocationSessionEngine.isEligibleForAutoGeocode(b, nowMillis) &&
                !LocationTrackingPrefs.wasGeocodeRecentlyFailed(ctx, b.location, nowMillis) &&
                inFlightGeocodeIds.add(b.id)
        }
            .sortedBy { it.sessionDateMillis }
            .let { waiting ->
                // Each one is a web lookup and a save. The nearest sessions go first and the rest wait for the next pass.
                waiting.drop(VENUE_LOOKUPS_PER_PASS).forEach { inFlightGeocodeIds.remove(it.id) }
                waiting.take(VENUE_LOOKUPS_PER_PASS)
            }

        if (candidates.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                for (booking in candidates) {
                    try {
                        val resolved = EgyptVenueResolver.resolveLocation(ctx, booking.location)
                        if (resolved != null) {
                            LocationTrackingPrefs.clearGeocodeFailure(ctx, booking.location)
                            LocationTrackingPrefs.saveLocalVenuePin(
                                context = ctx,
                                workspaceOwnerId = currentUserId,
                                bookingId = booking.id,
                                locationText = booking.location,
                                lat = resolved.lat,
                                lng = resolved.lng,
                                radiusMeters = resolved.radiusMeters,
                                isManualPin = false,
                                nowMillis = nowMillis
                            )
                            _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                            StudioLocalSnapshotCache.updateCachedBookingVenueCoordinates(
                                context = ctx,
                                workspaceOwnerId = currentUserId,
                                bookingId = booking.id,
                                venueLat = resolved.lat,
                                venueLng = resolved.lng,
                                venueRadiusMeters = resolved.radiusMeters
                            )
                            // A photographer keeps the pin on this phone only; the rules let them write check-ins, not the venue
                            if (permissions.canCreateAndEditBookings) {
                                val cloudRes = repository.updateBookingVenueCoordinates(
                                    bookingId = booking.id,
                                    lat = resolved.lat,
                                    lng = resolved.lng,
                                    radiusMeters = resolved.radiusMeters
                                )
                                handleCloudLocationSyncResult(ctx, cloudRes)
                            }
                            val idx = updatedList.indexOfFirst { it.id == booking.id }
                            if (idx >= 0) {
                                updatedList[idx] = updatedList[idx].copy(
                                    venueLat = resolved.lat,
                                    venueLng = resolved.lng,
                                    venueRadiusMeters = resolved.radiusMeters
                                )
                            }
                        } else if (GoogleSheetsSyncClient.isNetworkAvailable(ctx)) {
                            LocationTrackingPrefs.markGeocodeFailed(ctx, booking.location, nowMillis)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Log.w(TAG, "Auto-geocode failed for booking ${booking.id}", e)
                    } finally {
                        inFlightGeocodeIds.remove(booking.id)
                    }
                }
            }
        }

        withContext(Dispatchers.IO) {
            LocationGeofenceManager.armTodayGeofences(
                context = ctx,
                bookings = updatedList,
                workspaceOwnerId = currentUserId,
                nowMillis = nowMillis,
                forceReRegister = forceReRegister
            )
            _geofenceRuntime.value = LocationTrackingPrefs.loadRuntimeSnapshot(ctx)
        }

        if (runProximityCheck) {
            runAutoProximityCheckIfEligible(updatedList, force = forceReRegister)
        }
    }

    private suspend fun runAutoProximityCheckIfEligible(
        bookings: List<Booking>,
        force: Boolean = false
    ) {
        val ctx = appContext ?: return
        if (!LocationTrackingPrefs.isAutoTrackingEnabled(ctx) ||
            !LocationTrackingPrefs.hasForegroundLocationPermission(ctx) ||
            !LocationTrackingPrefs.isDeviceLocationEnabled(ctx)
        ) {
            return
        }
        val nowMillis = System.currentTimeMillis()
        if (!force && (nowMillis - lastAutoProximityCheckAtMillis) < AUTO_PROXIMITY_COOLDOWN_MS) {
            return
        }
        val myEmail = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email
        val eligibleToday = bookings.filter {
            LocationSessionEngine.isEligibleForTodayGeofence(it, nowMillis) &&
                LocationSessionEngine.isAutoCheckInFor(it, myEmail)
        }
        if (eligibleToday.isEmpty()) return

        lastAutoProximityCheckAtMillis = nowMillis
        val fix = withContext(Dispatchers.IO) {
            EgyptVenueResolver.fetchCurrentDeviceLocationFix(ctx)
        }
        if (fix == null || !fix.isFresh()) {
            keepWatchingOpenShoot(ctx)
            return
        }

        val position = PresenceFix(fix.lat, fix.lng, fix.accuracyMeters, fix.atMillis)
        val openByBooking = withContext(Dispatchers.IO) { ShootPresenceRecorder.openTargets(ctx, nowMillis) }.associateBy { it.bookingId }
        for (booking in eligibleToday) {
            val open = openByBooking[booking.id]
            if (open != null) {
                // One position is enough here: if the phone was seen away earlier, that time is the one kept.
                if (withContext(Dispatchers.IO) { ShootPresenceRecorder.applyFix(ctx, open, position, confirmFixes = 1) } != PresenceVerdict.LEFT) continue
                val session = LocationTrackingPrefs.findLocalSession(ctx, currentUserId, booking.id, locationMemberKey) ?: continue
                val formatted = LocationSessionEngine.formatDurationLocalized(session.totalMinutes, AppLocalization.isEnglish())
                val leftAt = ReceiptGenerator.formatSessionTime(session.checkOutMillis)
                emitMessage(
                    AppLocalization.tr(
                        "✅ غادرت ${booking.location.ifBlank { "اللوكيشن" }} الساعة $leftAt — مدة التواجد: $formatted",
                        "✅ Left ${booking.location.ifBlank { "venue" }} at $leftAt — total time on-site: $formatted"
                    )
                )
                continue
            }
            val action = LocationSessionEngine.evaluateProximityAction(
                booking = booking,
                deviceLat = fix.lat,
                deviceLng = fix.lng,
                accuracyMeters = fix.accuracyMeters,
                isCurrentlyOnSite = false
            )?.action
            if (action == ProximityAction.ENTER &&
                withContext(Dispatchers.IO) { ShootPresenceRecorder.recordArrival(ctx, currentUserId, booking.id, fix.atMillis) }
            ) {
                emitMessage(
                    AppLocalization.tr(
                        "📍 وصلت إلى ${booking.location.ifBlank { "اللوكيشن" }} — بدأ حساب الوقت تلقائياً ✓",
                        "📍 Arrived at ${booking.location.ifBlank { "venue" }} — timer started automatically ✓"
                    )
                )
            }
        }
        keepWatchingOpenShoot(ctx)
    }

    /** Starts the on-site service when this phone has an open check-in, so leaving is recorded with the app closed. */
    private suspend fun keepWatchingOpenShoot(ctx: Context) = withContext(Dispatchers.IO) {
        ShootPresenceService.start(ctx, appVisible = _isAppInForeground.value)
    }

    fun checkCurrentProximityForBooking(booking: Booking) {
        val ctx = appContext ?: return
        if (booking.id.isBlank() || !booking.hasResolvedVenueCoordinates()) {
            emitMessage(
                AppLocalization.tr(
                    "حدّد إحداثيات اللوكيشن أولاً لتفعيل فحص المسافة والوصول بالـ GPS.",
                    "Set the venue coordinates first to check GPS distance and arrival."
                )
            )
            return
        }
        if (!LocationTrackingPrefs.isDeviceLocationEnabled(ctx)) {
            emitMessageWithAction(
                message = AppLocalization.tr(
                    "خدمة الموقع (GPS) مغلقة على الهاتف — شغّلها أولاً.",
                    "Device GPS is turned off — enable it first."
                ),
                actionLabel = AppLocalization.tr("إعدادات GPS", "GPS Settings"),
                onAction = { LocationTrackingPrefs.openDeviceLocationSettings(ctx) }
            )
            return
        }
        if (!LocationTrackingPrefs.hasForegroundLocationPermission(ctx)) {
            emitMessage(
                AppLocalization.tr(
                    "يرجى منح إذن الموقع أولاً للتحقق من تواجدك في اللوكيشن.",
                    "Please grant location permission first to verify venue arrival."
                )
            )
            return
        }
        if (_isCheckingProximity.value) return
        viewModelScope.launch {
            _isCheckingProximity.value = true
            try {
                val fix = withContext(Dispatchers.IO) {
                    EgyptVenueResolver.fetchCurrentDeviceLocationFix(ctx)
                }
                if (fix == null || !fix.isFresh()) {
                    emitMessageWithAction(
                        message = AppLocalization.tr(
                            "تعذر التقاط إشارة GPS الآن — تأكد من تشغيل الموقع أو تحرك قرب نافذة.",
                            "Could not acquire a GPS fix right now — check GPS or move near a window."
                        ),
                        actionLabel = AppLocalization.tr("إعدادات GPS", "GPS Settings"),
                        onAction = { LocationTrackingPrefs.openDeviceLocationSettings(ctx) }
                    )
                    return@launch
                }
                val nowMillis = System.currentTimeMillis()
                val memberKey = locationMemberKey
                val memberName = _deviceMemberName.value
                val latestBooking = (bookingsState.value as? UiState.Success)?.data
                    ?.firstOrNull { it.id == booking.id } ?: booking
                val existing = latestBooking.locationSessions[memberKey]
                val isCurrentlyOnSite = existing?.isOnSite == true
                val eval = LocationSessionEngine.evaluateProximityAction(
                    booking = latestBooking,
                    deviceLat = fix.lat,
                    deviceLng = fix.lng,
                    accuracyMeters = fix.accuracyMeters,
                    isCurrentlyOnSite = isCurrentlyOnSite
                ) ?: return@launch

                val isEnglish = AppLocalization.isEnglish()
                val distanceLabel = LocationSessionEngine.formatDistanceLocalized(eval.distanceMeters, isEnglish)
                val radiusLabel = LocationSessionEngine.formatDistanceLocalized(eval.radiusMeters.toDouble(), isEnglish)

                if (fix.accuracyMeters > LocationSessionEngine.MAX_TRUSTED_PROXIMITY_ACCURACY_METERS) {
                    emitMessage(
                        AppLocalization.tr(
                            "إشارة GPS ضعيفة حالياً (دقة ${fix.accuracyMeters.toInt()}م • المسافة $distanceLabel). جرب في مكان مفتوح أو استخدم التسجيل اليدوي.",
                            "GPS accuracy is currently weak (${fix.accuracyMeters.toInt()}m • distance $distanceLabel). Try outdoors or use Manual Check-In."
                        )
                    )
                    return@launch
                }

                when (eval.action) {
                    ProximityAction.ENTER -> {
                        val updated = LocationSessionEngine.applyEnter(
                            existing = existing,
                            deviceId = memberKey,
                            memberName = memberName,
                            nowMillis = nowMillis
                        )
                        persistAndSyncLocationSession(
                            booking = latestBooking,
                            memberKey = memberKey,
                            session = updated,
                            successMessage = AppLocalization.tr(
                                "🟢 أنت داخل نطاق اللوكيشن (على بُعد $distanceLabel) — بدأ حساب الوقت ✓",
                                "🟢 Inside venue radius ($distanceLabel away) — timer started ✓"
                            )
                        )
                    }
                    ProximityAction.EXIT -> {
                        val updated = LocationSessionEngine.applyExit(
                            existing = existing,
                            deviceId = memberKey,
                            memberName = memberName,
                            nowMillis = nowMillis
                        )
                        val formatted = LocationSessionEngine.formatDurationLocalized(updated.totalMinutes, isEnglish)
                        persistAndSyncLocationSession(
                            booking = latestBooking,
                            memberKey = memberKey,
                            session = updated,
                            successMessage = AppLocalization.tr(
                                "✅ أنت خارج النطاق ($distanceLabel) — تم إيقاف العداد ($formatted)",
                                "✅ Outside venue radius ($distanceLabel) — timer stopped ($formatted)"
                            )
                        )
                    }
                    ProximityAction.NONE -> {
                        if (isCurrentlyOnSite) {
                            emitMessage(
                                AppLocalization.tr(
                                    "🟢 ما زلت داخل نطاق اللوكيشن (على بُعد $distanceLabel • النطاق $radiusLabel)",
                                    "🟢 Still inside venue radius ($distanceLabel away • radius $radiusLabel)"
                                )
                            )
                        } else {
                            emitMessage(
                                AppLocalization.tr(
                                    "📍 أنت على بُعد $distanceLabel من اللوكيشن (يبدأ تلقائياً عند الدخول داخل $radiusLabel)",
                                    "📍 You are $distanceLabel from the venue (auto-starts within $radiusLabel)"
                                )
                            )
                        }
                    }
                }
            } finally {
                _isCheckingProximity.value = false
            }
        }
    }

    private fun isFirestorePermissionDenied(err: Throwable): Boolean =
        generateSequence(err) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .any { it.code == FirebaseFirestoreException.Code.PERMISSION_DENIED }

    private fun handleCloudLocationSyncResult(ctx: Context, result: Result<Unit>) {
        result.onSuccess {
            _livePresenceError.value = null
            if (_cloudLocationRulesPending.value) {
                LocationTrackingPrefs.setCloudRulesSyncNeeded(ctx, false)
                _cloudLocationRulesPending.value = false
                cloudReconnectEpoch.value += 1
            }
        }.onFailure { err ->
            if (isFirestorePermissionDenied(err)) {
                LocationTrackingPrefs.setCloudRulesSyncNeeded(ctx, true)
                _cloudLocationRulesPending.value = true
            }
        }
    }

    private fun formatLocationSyncError(err: Throwable, fallbackAr: String, fallbackEn: String): String {
        return if (isFirestorePermissionDenied(err)) {
            AppLocalization.tr(
                "⚠️ محفوظ على هذا الجهاز فقط — لمشاركة الوصول والعداد مع كل الأجهزة المتصلة يجب نشر firestore.rules على Firebase.",
                "⚠️ Saved on this device only — publish firestore.rules in Firebase to sync across all connected devices."
            )
        } else {
            err.inPlainWords(fallbackAr, fallbackEn)
        }
    }

    private fun handleRemoteLocationPresenceTransition(remoteBookings: List<Booking>) {
        val currentMap = LinkedHashMap<String, Set<String>>(remoteBookings.size)
        val transitions = mutableListOf<String>()
        val isEnglish = AppLocalization.isEnglish()
        val recencyThreshold = viewModelStartedAtMillis - 90_000L

        for (booking in remoteBookings) {
            if (booking.id.isBlank() || booking.statusEnum() == BookingStatus.CANCELLED) continue
            val onSiteKeys = booking.locationSessions.entries
                .filter { (_, session) -> session.isOnSite }
                .mapTo(HashSet()) { (rawKey, _) -> LocationSessionEngine.sanitizeMemberKey(rawKey) }
            if (onSiteKeys.isNotEmpty()) {
                currentMap[booking.id] = onSiteKeys
            }

            if (hasSeededRemoteOnSiteSnapshot) {
                val prevOnSite = lastRemoteOnSiteByBooking[booking.id].orEmpty()
                val placeLabel = booking.location.trim().ifBlank { booking.clientName.trim() }

                for ((rawKey, session) in booking.locationSessions) {
                    val key = LocationSessionEngine.sanitizeMemberKey(rawKey)
                    if (key == locationMemberKey) continue
                    val actor = session.memberName.trim().ifBlank { AppLocalization.tr("المصور", "Photographer") }
                    if (session.isOnSite && key !in prevOnSite && session.lastUpdatedMillis >= recencyThreshold) {
                        transitions += if (isEnglish) {
                            "🟢 $actor arrived at $placeLabel — live timer started"
                        } else {
                            "🟢 وصل $actor إلى $placeLabel — العداد يعمل الآن"
                        }
                    } else if (!session.isOnSite && key in prevOnSite &&
                        (session.totalMinutes > 0L || session.checkOutMillis > 0L)
                    ) {
                        val dur = LocationSessionEngine.formatDurationLocalized(session.totalMinutes, isEnglish)
                        transitions += if (isEnglish) {
                            "✅ $actor departed from $placeLabel ($dur)"
                        } else {
                            "✅ غادر $actor موقع $placeLabel ($dur)"
                        }
                    }
                }
            }
        }

        lastRemoteOnSiteByBooking = currentMap
        if (!hasSeededRemoteOnSiteSnapshot && remoteBookings.isNotEmpty()) {
            hasSeededRemoteOnSiteSnapshot = true
        }
        transitions.firstOrNull()?.let { emitMessage(it) }
    }

    private fun syncUnsyncedLocalLocationDataToCloud(remoteBookings: List<Booking>, force: Boolean) {
        val ctx = appContext ?: return
        if (remoteBookings.isEmpty()) return
        val overlay = _localLocationOverlay.value
        if (overlay.pins.isEmpty() && overlay.sessions.isEmpty()) return

        val now = System.currentTimeMillis()
        if (!force && _cloudLocationRulesPending.value && (now - lastLocalCloudCatchUpAtMillis) < 60_000L) {
            return
        }
        if (!force && (now - lastLocalCloudCatchUpAtMillis) < 30_000L) {
            return
        }
        lastLocalCloudCatchUpAtMillis = now

        viewModelScope.launch {
            localCloudCatchUpMutex.withLock {
                syncUnsyncedLocalLocationDataToCloudLocked(ctx, remoteBookings)
            }
        }
    }

    private suspend fun syncUnsyncedLocalLocationDataToCloudLocked(
        ctx: Context,
        remoteBookings: List<Booking>
    ) {
        val overlay = _localLocationOverlay.value
        if (overlay.pins.isEmpty() && overlay.sessions.isEmpty()) return
        val remoteById = remoteBookings.associateBy { it.id }

        // A photographer's pins stay on their phone: the rules refuse them, and that must not hold back the check-ins below.
        val uploadablePins = if (permissions.canCreateAndEditBookings) overlay.pins else emptyMap()
        for ((bookingId, pin) in uploadablePins) {
            val remote = remoteById[bookingId] ?: continue
            if (remote.hasResolvedVenueCoordinates()) continue
            val res = repository.updateBookingVenueCoordinates(
                bookingId = bookingId,
                lat = pin.lat,
                lng = pin.lng,
                radiusMeters = pin.radiusMeters
            )
            handleCloudLocationSyncResult(ctx, res)
            val err = res.exceptionOrNull()
            if (err != null && isFirestorePermissionDenied(err)) {
                return
            }
        }

        for ((bookingId, perDeviceSessions) in overlay.sessions) {
            val remote = remoteById[bookingId] ?: continue
            val localSession = perDeviceSessions[locationMemberKey] ?: continue
            val remoteSession = remote.locationSessions[locationMemberKey]
            val needsUpload = remoteSession == null || localSession.lastUpdatedMillis > remoteSession.lastUpdatedMillis
            if (!needsUpload) continue
            val res = repository.updateBookingLocationSession(
                bookingId = bookingId,
                memberKey = locationMemberKey,
                session = localSession
            )
            handleCloudLocationSyncResult(ctx, res)
            if (res.isSuccess) {
                LocationTrackingPrefs.removePendingLocationUpdate(
                    context = ctx,
                    workspaceOwnerId = currentUserId,
                    bookingId = bookingId,
                    memberKey = locationMemberKey
                )
            } else {
                val err = res.exceptionOrNull()
                if (err != null && isFirestorePermissionDenied(err)) {
                    return
                }
            }
        }
    }

    fun setLocationAutoTrackingEnabled(enabled: Boolean) {
        val ctx = appContext ?: return
        LocationTrackingPrefs.setAutoTrackingEnabled(ctx, enabled)
        _locationAutoTrackingEnabled.value = enabled
        registerCurrentDeviceHeartbeat(synced = false)
        viewModelScope.launch {
            if (enabled) {
                triggerVenueGeofenceRefresh(forceReRegister = true, checkProximity = true)
                emitMessage(
                    AppLocalization.tr(
                        "تم تفعيل تتبع اللوكيشن التلقائي على هذا الجهاز ✓",
                        "Automatic venue GPS tracking enabled on this device ✓"
                    )
                )
            } else {
                withContext(Dispatchers.IO) {
                    LocationGeofenceManager.disarmAllGeofences(ctx)
                    ShootPresenceRecorder.notifyChanged()
                    _geofenceRuntime.value = LocationTrackingPrefs.loadRuntimeSnapshot(ctx)
                }
                emitMessage(
                    AppLocalization.tr(
                        "تم إيقاف تتبع اللوكيشن التلقائي على هذا الجهاز",
                        "Automatic venue GPS tracking disabled on this device"
                    )
                )
            }
        }
    }

    fun setDeviceMemberName(name: String) {
        val ctx = appContext ?: return
        LocationTrackingPrefs.setMemberDisplayName(ctx, name)
        val resolvedName = LocationTrackingPrefs.getMemberDisplayName(ctx, localDeviceName)
        _deviceMemberName.value = resolvedName
        registerCurrentDeviceHeartbeat(synced = false)

        val currentBookings = (bookingsState.value as? UiState.Success)?.data.orEmpty()
        val activeSessions = currentBookings.mapNotNull { booking ->
            val session = booking.locationSessions[locationMemberKey]
            if (session != null && session.isOnSite && session.memberName != resolvedName) {
                booking to session.copy(memberName = resolvedName, lastUpdatedMillis = System.currentTimeMillis())
            } else {
                null
            }
        }
        if (activeSessions.isNotEmpty()) {
            viewModelScope.launch {
                for ((booking, updatedSession) in activeSessions) {
                    LocationTrackingPrefs.saveLocalLocationSession(
                        context = ctx,
                        workspaceOwnerId = currentUserId,
                        bookingId = booking.id,
                        memberKey = locationMemberKey,
                        session = updatedSession
                    )
                    _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                    val res = repository.updateBookingLocationSession(
                        bookingId = booking.id,
                        memberKey = locationMemberKey,
                        session = updatedSession
                    )
                    handleCloudLocationSyncResult(ctx, res)
                }
            }
        }

        emitMessage(
            AppLocalization.tr(
                "تم حفظ اسم المصور على هذا الجهاز: $resolvedName ✓",
                "Saved photographer name for this device: $resolvedName ✓"
            )
        )
    }

    fun setBookingVenueCoordinatesFromInput(
        booking: Booking,
        rawInput: String,
        radiusMeters: Int = 250,
        onDone: (Boolean) -> Unit = {}
    ) {
        val ctx = appContext
        val cleanInput = rawInput.trim()
        if (booking.id.isBlank() || cleanInput.isBlank()) {
            emitMessage(
                AppLocalization.tr(
                    "يرجى لصق رابط خرائط جوجل أو إدخال الإحداثيات أو اسم اللوكيشن.",
                    "Please paste a Google Maps link, coordinates, or venue name."
                )
            )
            onDone(false)
            return
        }
        viewModelScope.launch {
            val safeRadius = radiusMeters.coerceIn(100, 2000)
            val resolved = withContext(Dispatchers.IO) {
                if (ctx != null) {
                    EgyptVenueResolver.resolveLocation(ctx, cleanInput, defaultRadiusMeters = safeRadius)
                } else {
                    EgyptVenueResolver.parseGoogleMapsUrlOrCoords(cleanInput, defaultRadiusMeters = safeRadius)
                        ?: EgyptVenueResolver.resolveEgyptianLandmark(cleanInput)?.copy(radiusMeters = safeRadius)
                }
            }
            if (resolved == null) {
                emitMessage(
                    AppLocalization.tr(
                        "تعذر استخراج إحداثيات من المدخل. الصق رابط Google Maps (المختصر maps.app.goo.gl أو الطويل) أو اكتب الإحداثيات مثل 30.0290, 31.2599",
                        "Could not parse coordinates. Paste a Google Maps link (short maps.app.goo.gl or full) or enter coordinates like 30.0290, 31.2599"
                    )
                )
                onDone(false)
                return@launch
            }
            if (ctx != null) {
                LocationTrackingPrefs.clearGeocodeFailure(ctx, booking.location)
                LocationTrackingPrefs.saveLocalVenuePin(
                    context = ctx,
                    workspaceOwnerId = currentUserId,
                    bookingId = booking.id,
                    locationText = booking.location,
                    lat = resolved.lat,
                    lng = resolved.lng,
                    radiusMeters = safeRadius,
                    isManualPin = true
                )
                _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                StudioLocalSnapshotCache.updateCachedBookingVenueCoordinates(
                    context = ctx,
                    workspaceOwnerId = currentUserId,
                    bookingId = booking.id,
                    venueLat = resolved.lat,
                    venueLng = resolved.lng,
                    venueRadiusMeters = safeRadius
                )
            }
            val saveRes = withSavingState {
                repository.updateBookingVenueCoordinates(
                    bookingId = booking.id,
                    lat = resolved.lat,
                    lng = resolved.lng,
                    radiusMeters = safeRadius
                )
            }
            if (ctx != null) {
                handleCloudLocationSyncResult(ctx, saveRes)
            }
            triggerVenueGeofenceRefresh(forceReRegister = true, checkProximity = true)
            saveRes.onSuccess {
                emitMessage(
                    AppLocalization.tr(
                        "تم تحديد موقع اللوكيشن ومزامنته مع كل الأجهزة (${safeRadius}م) ✓",
                        "Venue pin saved & synced across all devices (${safeRadius}m) ✓"
                    )
                )
                onDone(true)
            }.onFailure { err ->
                if (ctx != null && isFirestorePermissionDenied(err)) {
                    emitMessage(
                        AppLocalization.tr(
                            "⚠️ محفوظ على هذا الجهاز فقط (${safeRadius}م) — لمزامنته مع كل الأجهزة انشر firestore.rules في Firebase.",
                            "⚠️ Saved on this device only (${safeRadius}m) — publish firestore.rules in Firebase to sync across all devices."
                        )
                    )
                    onDone(true)
                } else {
                    emitMessage(
                        formatLocationSyncError(
                            err,
                            "تعذر حفظ إحداثيات اللوكيشن",
                            "Failed to save venue coordinates"
                        )
                    )
                    onDone(false)
                }
            }
        }
    }

    fun useCurrentLocationForBookingVenue(
        booking: Booking,
        radiusMeters: Int = 250,
        onDone: (Boolean) -> Unit = {}
    ) {
        val ctx = appContext ?: return
        if (booking.id.isBlank()) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            val safeRadius = radiusMeters.coerceIn(100, 2000)
            val coords = withContext(Dispatchers.IO) {
                EgyptVenueResolver.fetchCurrentDeviceLocation(ctx)
            }
            if (coords == null) {
                emitMessageWithAction(
                    message = AppLocalization.tr(
                        "تعذر تحديد موقعك الحالي. تأكد من تشغيل خدمة الموقع (GPS) ومنح الإذن.",
                        "Could not get your current GPS location. Ensure GPS is turned on and permission is granted."
                    ),
                    actionLabel = AppLocalization.tr("إعدادات GPS", "GPS Settings"),
                    onAction = { LocationTrackingPrefs.openDeviceLocationSettings(ctx) }
                )
                onDone(false)
                return@launch
            }
            val (lat, lng) = coords
            LocationTrackingPrefs.clearGeocodeFailure(ctx, booking.location)
            LocationTrackingPrefs.saveLocalVenuePin(
                context = ctx,
                workspaceOwnerId = currentUserId,
                bookingId = booking.id,
                locationText = booking.location,
                lat = lat,
                lng = lng,
                radiusMeters = safeRadius,
                isManualPin = true
            )
            _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
            StudioLocalSnapshotCache.updateCachedBookingVenueCoordinates(
                context = ctx,
                workspaceOwnerId = currentUserId,
                bookingId = booking.id,
                venueLat = lat,
                venueLng = lng,
                venueRadiusMeters = safeRadius
            )
            val saveRes = withSavingState {
                repository.updateBookingVenueCoordinates(
                    bookingId = booking.id,
                    lat = lat,
                    lng = lng,
                    radiusMeters = safeRadius
                )
            }
            handleCloudLocationSyncResult(ctx, saveRes)
            triggerVenueGeofenceRefresh(forceReRegister = true, checkProximity = true)
            saveRes.onSuccess {
                emitMessage(
                    AppLocalization.tr(
                        "تم حفظ موقعك الحالي ومزامنته مع كل الأجهزة (${safeRadius}م) ✓",
                        "Current GPS location saved & synced across all devices (${safeRadius}m) ✓"
                    )
                )
                onDone(true)
            }.onFailure { err ->
                if (isFirestorePermissionDenied(err)) {
                    emitMessage(
                        AppLocalization.tr(
                            "⚠️ محفوظ على هذا الجهاز فقط (${safeRadius}م) — لمزامنته مع كل الأجهزة انشر firestore.rules في Firebase.",
                            "⚠️ Saved on this device only (${safeRadius}m) — publish firestore.rules in Firebase to sync across all devices."
                        )
                    )
                    onDone(true)
                } else {
                    emitMessage(
                        formatLocationSyncError(
                            err,
                            "تعذر حفظ إحداثيات اللوكيشن",
                            "Failed to save venue coordinates"
                        )
                    )
                    onDone(false)
                }
            }
        }
    }

    fun manualLocationCheckIn(booking: Booking) {
        if (booking.id.isBlank()) return
        val nowMillis = System.currentTimeMillis()
        val memberKey = locationMemberKey
        val memberName = _deviceMemberName.value
        val existing = booking.locationSessions[memberKey]
        val updated = LocationSessionEngine.applyEnter(
            existing = existing,
            deviceId = memberKey,
            memberName = memberName,
            nowMillis = nowMillis
        )
        persistAndSyncLocationSession(
            booking = booking,
            memberKey = memberKey,
            session = updated,
            successMessage = AppLocalization.tr(
                "🟢 بدأ حساب التواجد في ${booking.location.ifBlank { "اللوكيشن" }} ($memberName)",
                "🟢 Started on-site timer at ${booking.location.ifBlank { "venue" }} ($memberName)"
            )
        )
    }

    fun manualLocationCheckOut(booking: Booking) {
        if (booking.id.isBlank()) return
        val nowMillis = System.currentTimeMillis()
        val memberKey = locationMemberKey
        val memberName = _deviceMemberName.value
        val existing = booking.locationSessions[memberKey]
        val updated = LocationSessionEngine.applyExit(
            existing = existing,
            deviceId = memberKey,
            memberName = memberName,
            nowMillis = nowMillis
        )
        val formatted = LocationSessionEngine.formatDurationLocalized(
            totalMinutes = updated.totalMinutes,
            isEnglish = AppLocalization.isEnglish()
        )
        persistAndSyncLocationSession(
            booking = booking,
            memberKey = memberKey,
            session = updated,
            successMessage = AppLocalization.tr(
                "✅ تم إنهاء التواجد — إجمالي المدة: $formatted",
                "✅ Checked out — total duration: $formatted"
            )
        )
    }

    fun editManualLocationSession(
        booking: Booking,
        totalMinutes: Long,
        checkInMillis: Long,
        checkOutMillis: Long,
        isOnSite: Boolean
    ) {
        if (booking.id.isBlank()) return
        val nowMillis = System.currentTimeMillis()
        val memberKey = locationMemberKey
        val memberName = _deviceMemberName.value
        val existing = booking.locationSessions[memberKey]
        val updated = LocationSessionEngine.applyManualOverride(
            existing = existing,
            deviceId = memberKey,
            memberName = memberName,
            totalMinutes = totalMinutes,
            checkInMillis = checkInMillis,
            checkOutMillis = checkOutMillis,
            isOnSite = isOnSite,
            nowMillis = nowMillis
        )
        persistAndSyncLocationSession(
            booking = booking,
            memberKey = memberKey,
            session = updated,
            successMessage = AppLocalization.tr(
                "تم تحديث سجل التواجد في اللوكيشن ✓",
                "Venue time log updated ✓"
            )
        )
    }

    private fun persistAndSyncLocationSession(
        booking: Booking,
        memberKey: String,
        session: LocationSession,
        successMessage: String
    ) {
        viewModelScope.launch {
            appContext?.let { ctx ->
                LocationTrackingPrefs.saveLocalLocationSession(
                    context = ctx,
                    workspaceOwnerId = currentUserId,
                    bookingId = booking.id,
                    memberKey = memberKey,
                    session = session
                )
                _localLocationOverlay.value = LocationTrackingPrefs.loadLocalOverlay(ctx, currentUserId)
                StudioLocalSnapshotCache.updateCachedBookingLocationSession(
                    context = ctx,
                    workspaceOwnerId = currentUserId,
                    bookingId = booking.id,
                    memberKey = memberKey,
                    session = session
                )
                LocationTrackingPrefs.enqueuePendingLocationUpdate(
                    context = ctx,
                    update = PendingLocationSessionUpdate(
                        workspaceOwnerId = currentUserId,
                        bookingId = booking.id,
                        memberKey = memberKey,
                        session = session
                    )
                )
                if (session.isOnSite) {
                    // Until a position confirms it, a check-in made by hand is not ended automatically.
                    val watch = ShootPresenceRecorder.loadWatch(ctx, booking.id, session)
                    if (watch.lastInsideAtMillis == 0L) {
                        ShootPresenceRecorder.saveWatch(ctx, booking.id, watch.copy(seenInside = false))
                    }
                }
                ShootPresenceRecorder.notifyChanged()
                keepWatchingOpenShoot(ctx)
            }
            val res = repository.updateBookingLocationSession(
                bookingId = booking.id,
                memberKey = memberKey,
                session = session
            )
            appContext?.let { ctx -> handleCloudLocationSyncResult(ctx, res) }
            res.onSuccess {
                appContext?.let { ctx ->
                    LocationTrackingPrefs.removePendingLocationUpdate(
                        context = ctx,
                        workspaceOwnerId = currentUserId,
                        bookingId = booking.id,
                        memberKey = memberKey
                    )
                }
                registerCurrentDeviceHeartbeat(synced = true)
                emitMessage(
                    AppLocalization.tr(
                        "$successMessage — ظاهر لكل الأجهزة ✓",
                        "$successMessage — visible on all devices ✓"
                    )
                )
            }.onFailure { err ->
                if (isFirestorePermissionDenied(err)) {
                    // Durable local session is preserved in _localLocationOverlay so it auto-syncs once rules are published
                    appContext?.let { ctx ->
                        LocationTrackingPrefs.removePendingLocationUpdate(
                            context = ctx,
                            workspaceOwnerId = currentUserId,
                            bookingId = booking.id,
                            memberKey = memberKey
                        )
                    }
                    emitMessage(
                        AppLocalization.tr(
                            "⚠️ تم التسجيل على هذا الجهاز فقط — لمشاركته مع كل الأجهزة المتصلة انشر firestore.rules في Firebase.",
                            "⚠️ Logged on this device only — publish firestore.rules in Firebase so all connected devices see it."
                        )
                    )
                } else {
                    appContext?.let { ctx -> LocationSessionSyncScheduler.enqueueDrain(ctx) }
                    emitMessage(successMessage)
                }
            }
        }
    }

    fun grantStudioMemberAccess(
        memberEmail: String,
        label: String,
        role: StudioRole,
        onGranted: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = withSavingState {
                repository.grantStudioMemberAccess(
                    memberEmailRaw = memberEmail,
                    label = label,
                    studioName = studioProfile.value.studioName,
                    role = role
                )
            }
            result.onSuccess { grantedRole ->
                val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmail)
                emitMessage(
                    AppLocalization.tr(
                        "$cleanEmail بقى في الفريق، والدور: ${grantedRole.label()} ✓",
                        "$cleanEmail is on the team as ${grantedRole.label()} ✓"
                    )
                )
                onGranted()
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر منح الصلاحية", "Failed to grant access"))
            }
        }
    }

    /**
     * Admin side: keeps every member's copy of an order in step with the bookings, whichever
     * screen, device or the iPhone app changed the booking. Writes only what differs.
     */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun startCrewAssignmentSync() {
        if (!permissions.canCreateAndEditBookings) return
        viewModelScope.launch {
            combine(
                _latestRemoteBookings.filterNotNull(),
                allAssignmentsFlow.mapNotNull { it.getOrNull() },
                studioMembers
            ) { bookings, assignments, members -> Triple(bookings, assignments, members) }
                .debounce(1_200L)
                .collectLatest { (bookings, assignments, members) ->
                    if (System.currentTimeMillis() < crewSyncBlockedUntilMillis) return@collectLatest
                    val names = members.associate { StudioAccessLinkCodec.normalizeEmail(it.memberEmail) to it.label }
                    val ops = CrewAssignmentPlanner.plan(currentUserId, bookings, assignments, names)
                    if (ops.isEmpty()) return@collectLatest
                    crewSyncMutex.withLock {
                        val result = repository.applyCrewAssignmentOps(ops)
                        val error = result.exceptionOrNull() ?: return@withLock
                        // One refused copy fails the whole batch, so send them one by one. If every one
                        // is refused, wait a few minutes instead of asking again on each change.
                        val sent = ops.count { op -> repository.applyCrewAssignmentOps(listOf(op)).isSuccess }
                        if (sent == 0 && error.isPermissionDenied()) {
                            crewSyncBlockedUntilMillis = System.currentTimeMillis() + 5 * 60_000L
                        }
                    }
                }
        }
    }

    private fun Throwable.isPermissionDenied(): Boolean =
        generateSequence(this) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .any { it.code == FirebaseFirestoreException.Code.PERMISSION_DENIED }

    /** Team member: "استلمت الأوردر" / "خلصت التصوير" on their own copy. */
    fun markMyAssignment(bookingId: String, status: CrewAssignmentStatus) {
        val assignment = myAssignments.value[bookingId] ?: return
        viewModelScope.launch {
            repository.updateMyCrewAssignmentStatus(assignment.id, status)
                .onSuccess {
                    emitMessage(
                        when (status) {
                            CrewAssignmentStatus.ACCEPTED -> AppLocalization.tr("تم: استلمت الأوردر ✓", "Marked as received ✓")
                            CrewAssignmentStatus.DONE -> AppLocalization.tr("تم: خلصت التصوير ✓", "Marked as done ✓")
                            CrewAssignmentStatus.ASSIGNED -> AppLocalization.tr("تم الرجوع للحالة الجديدة", "Moved back to new")
                        }
                    )
                }
                .onFailure { emitMessage(AppLocalization.tr("تعذر تحديث حالة الأوردر", "Could not update the order")) }
        }
    }

    /** Team member: "استلمت الفلوس من العميل" on their own copy. */
    fun recordMyClientCollection(bookingId: String, amount: Double) {
        val assignment = myAssignments.value[bookingId] ?: return
        viewModelScope.launch {
            repository.recordMyClientCollection(assignment.id, amount)
                .onSuccess {
                    emitMessage(
                        if (amount > 0.0) AppLocalization.tr("اتسجل إنك استلمت الفلوس من العميل ✓ سلّمها للأدمن", "Recorded ✓ hand it to the admin")
                        else AppLocalization.tr("اتلغى تسجيل التحصيل", "Collection cleared")
                    )
                }
                .onFailure { emitMessage(AppLocalization.tr("تعذر الحفظ، جرّب تاني", "Could not save, try again")) }
        }
    }

    /**
     * Admin: took the cash a member collected. It is added to the order as a payment (so the
     * client's balance drops) and the member's copy is marked handed over.
     */
    fun receiveCrewCash(booking: Booking, assignment: CrewAssignment) {
        if (assignment.cashToHandOver() <= 0.0) return
        // One request per copy at a time: a second tap while it runs does nothing.
        if (!cashReceiptsInFlight.add(assignment.id)) return
        viewModelScope.launch {
            try {
                withSavingState {
                    repository.receiveCrewCashAtomic(
                        bookingId = booking.id,
                        assignmentId = assignment.id,
                        expectedAmount = assignment.cashToHandOver(),
                        note = { who -> AppLocalization.tr("حصّلها $who من العميل", "Collected by $who") },
                        markPendingSync = studioProfile.value.googleSheetsUrl.isNotBlank()
                    )
                }.onSuccess { amount ->
                    emitMessage(
                        if (amount > 0.0) AppLocalization.tr("اتسجل إنك استلمت الفلوس واتخصمت من المتبقي ✓", "Cash received and added to the order ✓")
                        else AppLocalization.tr("الفلوس دي اتسجلت قبل كده", "This was already recorded")
                    )
                }.onFailure { e ->
                    if (generateSequence(e) { it.cause }.any { it is StudioRepository.CashAmountChangedException }) {
                        emitMessage(AppLocalization.tr("المصور لسه مغيّر المبلغ. راجعه ودوس تاني.", "The photographer just changed the amount. Check it and tap again."))
                        return@onFailure
                    }
                    emitMessage(
                        (e as? IllegalStateException)?.message?.takeIf { it.contains("إنترنت") || it.contains("internet") }
                            ?: AppLocalization.tr("تعذر تسجيل استلام الفلوس", "Could not record the cash")
                    )
                }
            } finally {
                cashReceiptsInFlight.remove(assignment.id)
            }
        }
    }

    private val cashReceiptsInFlight = java.util.Collections.synchronizedSet(HashSet<String>())

    /** Admin: this member's fee for this order, set from the order's team card. */
    fun setCrewFee(booking: Booking, memberEmail: String, fee: Double) {
        val latest = (bookingsState.value as? UiState.Success)?.data?.firstOrNull { it.id == booking.id } ?: booking
        val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()
        // On a finished order the save briefly reopens it; that is not a shoot to auto-finish.
        if (latest.statusEnum() == BookingStatus.COMPLETED) autoCompleteProcessedIds.add(latest.id)
        viewModelScope.launch {
            withSavingState { repository.setCrewFee(latest, memberEmail, fee, markPendingSync = hasSheets) }
                .onSuccess {
                    emitMessage(AppLocalization.tr("اتحفظ الأجر ✓", "Fee saved ✓"))
                    if (hasSheets) {
                        val fees = latest.crewFees.filterKeys { !it.equals(memberEmail, ignoreCase = true) } +
                            (memberEmail.trim().lowercase() to fee)
                        syncBookingToSheetIfConfigured(latest.copy(crewFees = fees))
                    }
                }
                .onFailure { emitMessage(AppLocalization.tr("تعذر حفظ الأجر، جرّب تاني", "Could not save the fee, try again")) }
        }
    }

    /** Admin: a member's fee for one order paid or not. */
    fun setCrewFeePaid(assignmentId: String, paid: Boolean) {
        viewModelScope.launch {
            repository.setCrewAssignmentFeePaid(assignmentId, paid)
                .onSuccess {
                    emitMessage(
                        if (paid) AppLocalization.tr("اتسجل إن أجر العضو اتدفع ✓", "Member fee marked paid ✓")
                        else AppLocalization.tr("اتلغى تسجيل الدفع", "Payment mark removed")
                    )
                }
                .onFailure { emitMessage(AppLocalization.tr("تعذر الحفظ", "Could not save")) }
        }
    }

    /** Owner: suspends a member at once (rules block all their access) or turns them back on. */
    fun setStudioMemberActive(memberEmail: String, active: Boolean) {
        viewModelScope.launch {
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmail)
            withSavingState { repository.setStudioMemberActive(cleanEmail, active) }
                .onSuccess {
                    emitMessage(
                        if (active) AppLocalization.tr("رجّعنا حساب $cleanEmail ✓", "$cleanEmail is active again ✓")
                        else AppLocalization.tr("اتوقف حساب $cleanEmail ✓ مش هيقدر يشوف أي حاجة لحد ما ترجّعه", "$cleanEmail is suspended ✓")
                    )
                }
                .onFailure { err -> emitMessage(err.inPlainWords("تعذر التنفيذ", "Failed")) }
        }
    }

    fun changeStudioMemberRole(memberEmail: String, role: StudioRole) {
        viewModelScope.launch {
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmail)
            val result = withSavingState { repository.updateStudioMemberRole(cleanEmail, role) }
            result.onSuccess {
                emitMessage(
                    AppLocalization.tr(
                        "دور $cleanEmail بقى: ${role.label()} ✓",
                        "$cleanEmail is now: ${role.label()} ✓"
                    )
                )
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر تغيير الدور", "Failed to change role"))
            }
        }
    }

    fun revokeStudioMemberAccess(memberEmail: String) {
        viewModelScope.launch {
            val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmail)
            val result = withSavingState { repository.revokeStudioMemberAccess(cleanEmail) }
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم إلغاء صلاحية $cleanEmail", "Revoked access for $cleanEmail"))
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر إلغاء الصلاحية", "Failed to revoke access"))
            }
        }
    }

    fun leaveSharedWorkspace(onLeft: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withSavingState { repository.leaveSharedWorkspace(ownerUid = currentUserId) }
            result.onSuccess {
                appContext?.let { ctx ->
                    StudioLocalSnapshotCache.clearWorkspaceSnapshot(ctx, currentUserId)
                }
                emitMessage(
                    AppLocalization.tr(
                        "تمت مغادرة الاستوديو المشترك والعودة لحسابك الشخصي",
                        "Left shared studio and returned to your personal workspace"
                    )
                )
                onLeft()
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر مغادرة الاستوديو المشترك", "Failed to leave shared studio"))
            }
        }
    }

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(SnackbarEvent(message = message))
    }

    fun emitMessageWithAction(
        message: String,
        actionLabel: String,
        onAction: () -> Unit
    ) {
        _snackbarEvents.tryEmit(
            SnackbarEvent(
                message = message,
                actionLabel = actionLabel,
                onAction = onAction
            )
        )
    }

    // --- UNIFIED MULTI-DEVICE SYNC & IN-APP UPDATER ---

    private suspend fun pushCurrentDeviceHeartbeat(synced: Boolean): Result<Unit> {
        val ctx = appContext ?: return Result.success(Unit)
        val now = System.currentTimeMillis()
        val syncedMillis = if (synced) now else {
            connectedDevices.value.firstOrNull { it.deviceId == localDeviceId }?.lastSyncedAtMillis ?: now
        }
        val res = repository.upsertDeviceHeartbeat(
            deviceId = localDeviceId,
            deviceName = localDeviceName,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            lastSyncedAtMillis = syncedMillis,
            memberName = _deviceMemberName.value,
            autoTrackingEnabled = _locationAutoTrackingEnabled.value
        )
        handleCloudLocationSyncResult(ctx, res)
        res.onSuccess {
            _livePresenceError.value = null
        }.onFailure { err ->
            _livePresenceError.value = if (isFirestorePermissionDenied(err)) {
                AppLocalization.tr(
                    "صلاحيات Firebase الحالية تمنع رؤية الأجهزة المتصلة — انشر أحدث firestore.rules.",
                    "Current Firebase rules block connected devices sync — deploy updated firestore.rules."
                )
            } else {
                err.inPlainWords(
                    "تعذر تحديث حالة الاتصال اللحظي بالخادم السحابي",
                    "Unable to reach cloud live presence server"
                )
            }
        }
        return res
    }

    private fun registerCurrentDeviceHeartbeat(synced: Boolean) {
        if (appContext == null) return
        viewModelScope.launch {
            pushCurrentDeviceHeartbeat(synced = synced)
        }
    }

    fun pingConnectedDevicesNow() {
        val now = System.currentTimeMillis()
        _clockMillis.value = now
        cloudReconnectEpoch.value += 1
        viewModelScope.launch {
            val hbRes = pushCurrentDeviceHeartbeat(synced = true)
            repository.publishWorkspaceSyncState(
                currentState = workspaceSyncState.value,
                triggeredByDeviceId = localDeviceId,
                triggeredByDeviceName = localDeviceName,
                incrementNonce = true
            )
            if (hbRes.isSuccess) {
                val totalCount = maxOf(connectedDevices.value.size, 1)
                emitMessage(
                    AppLocalization.tr(
                        "تم تحديث السيرفر اللحظي ✓ • $totalCount جهاز مسجل في هذه الغرفة",
                        "Live server pinged ✓ • $totalCount device(s) in this studio room"
                    )
                )
            } else {
                emitMessage(
                    _livePresenceError.value ?: AppLocalization.tr(
                        "تعذر الوصول للسيرفر اللحظي؛ تحقق من الاتصال بالإنترنت",
                        "Could not reach live cloud server; check internet connection"
                    )
                )
            }
        }
    }

    fun retryCloudTeamSync() {
        val ctx = appContext
        cloudReconnectEpoch.value += 1
        viewModelScope.launch {
            val hbRes = pushCurrentDeviceHeartbeat(synced = true)
            if (ctx != null) {
                val remote = _latestRemoteBookings.value.orEmpty()
                if (hbRes.isSuccess && remote.isNotEmpty()) {
                    localCloudCatchUpMutex.withLock {
                        syncUnsyncedLocalLocationDataToCloudLocked(ctx, remote)
                    }
                }
            }
            if (hbRes.isSuccess) {
                emitMessage(
                    AppLocalization.tr(
                        "تم الاتصال بالسحابة وتحديث الأجهزة المتصلة وسجلات اللوكيشن ✓",
                        "Cloud sync active — connected devices & venue logs synced ✓"
                    )
                )
            } else {
                val err = hbRes.exceptionOrNull()
                if (err != null && isFirestorePermissionDenied(err)) {
                    emitMessage(
                        AppLocalization.tr(
                            "ما زالت قواعد Firebase القديمة مفعّلة — انشر أحدث firestore.rules في Firebase Console لتظهر كل الأجهزة والعدادات للجميع.",
                            "Legacy Firebase rules are still active — publish the updated firestore.rules in Firebase Console so every device sees all devices & timers."
                        )
                    )
                } else {
                    emitMessage(
                        (err ?: IllegalStateException()).inPlainWords(
                            "تعذر إعادة الاتصال بالسحابة حالياً",
                            "Could not reconnect cloud sync right now"
                        )
                    )
                }
            }
        }
    }

    fun triggerUnifiedSyncAcrossDevices() {
        viewModelScope.launch {
            withSavingState {
                cloudReconnectEpoch.value += 1
                val sheetsUrl = studioProfile.value.googleSheetsUrl.trim()
                if (sheetsUrl.isNotBlank()) {
                    runGoogleSheetsSync(manualTrigger = true)
                }
                val now = System.currentTimeMillis()
                appContext?.let { ctx ->
                    val currentBookings = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                    val profileNow = studioProfile.value
                    NextSessionWidgetUpdater.updateFromBookings(
                        context = ctx,
                        bookings = currentBookings,
                        studioName = profileNow.studioName,
                        currency = profileNow.currency.ifBlank { "ج.م" },
                        nowMillis = now,
                        lastSyncedAtMillis = now,
                        workspaceOwnerId = currentUserId
                    )
                    _latestRemoteBookings.value?.let { remoteList ->
                        localCloudCatchUpMutex.withLock {
                            syncUnsyncedLocalLocationDataToCloudLocked(ctx, remoteList)
                        }
                    }
                }
                val publishRes = repository.publishWorkspaceSyncState(
                    currentState = workspaceSyncState.value,
                    triggeredByDeviceId = localDeviceId,
                    triggeredByDeviceName = localDeviceName,
                    incrementNonce = true
                )
                registerCurrentDeviceHeartbeat(synced = true)
                if (sheetsUrl.isBlank()) {
                    if (publishRes.isSuccess) {
                        emitMessage(
                            AppLocalization.tr(
                                "تم إرسال التحديث الموحّد لجميع الأجهزة المتصلة ✓",
                                "Unified sync broadcast sent to all connected devices ✓"
                            )
                        )
                    } else {
                        emitMessage(
                            AppLocalization.tr(
                                "تم تحديث البيانات والويدجت محلياً ✓",
                                "Local data and widget refreshed ✓"
                            )
                        )
                    }
                }
            }
        }
    }

    fun removeConnectedDevice(deviceId: String) {
        viewModelScope.launch {
            val res = repository.removeConnectedDevice(deviceId)
            res.onSuccess {
                emitMessage(AppLocalization.tr("تمت إزالة الجهاز من القائمة", "Device removed from list"))
            }.onFailure { err ->
                emitMessage(err.inPlainWords("تعذر إزالة الجهاز", "Failed to remove device"))
            }
        }
    }

    private fun startSilentPreDownload(
        update: AppUpdateInfo,
        senderDeviceName: String = "",
        syncNonce: Long = 0L,
        promptWhenReady: Boolean = true
    ) {
        val ctx = appContext ?: return
        if (update.versionCode <= BuildConfig.VERSION_CODE) return
        if (!StudioDeviceIdentity.isAutoDownloadUpdatesEnabled(ctx)) return

        viewModelScope.launch {
            val alreadyReady = withContext(Dispatchers.IO) {
                AppUpdateManager.findReadyDownloadedApk(ctx, update.versionCode)
            }
            if (alreadyReady != null) {
                _appUpdateState.value = _appUpdateState.value.copy(
                    availableUpdate = update,
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApkPath = alreadyReady.absolutePath,
                    downloadedVersionCode = update.versionCode,
                    statusMessage = AppLocalization.tr(
                        "التحديث v${update.versionName} جاهز للتثبيت الفوري ✓",
                        "Update v${update.versionName} is ready for 1-tap install ✓"
                    )
                )
                if (promptWhenReady &&
                    StudioDeviceIdentity.mayPromptForUpdate(ctx, update.versionCode)
                ) {
                    StudioDeviceIdentity.recordPromptedUpdateVersionCode(ctx, update.versionCode)
                    _pendingUpdateAlert.value = PendingUpdateAlert(
                        update = update,
                        senderDeviceName = senderDeviceName,
                        syncNonce = syncNonce
                    )
                }
                return@launch
            }

            if (!autoPreDownloadInProgressCode.compareAndSet(0, update.versionCode)) {
                return@launch
            }
            try {
                _appUpdateState.value = _appUpdateState.value.copy(
                    availableUpdate = update,
                    isDownloading = true,
                    downloadProgress = 0,
                    statusMessage = AppLocalization.tr(
                        "جاري تحميل التحديث تلقائياً في الخلفية...",
                        "Auto-downloading update in background..."
                    )
                )
                val res = AppUpdateManager.preDownloadUpdateIfNeeded(
                    context = ctx,
                    update = update
                ) { pct ->
                    _appUpdateState.value = _appUpdateState.value.copy(downloadProgress = pct)
                }
                res.onSuccess { apkFile ->
                    _appUpdateState.value = _appUpdateState.value.copy(
                        availableUpdate = update,
                        isDownloading = false,
                        downloadProgress = 100,
                        downloadedApkPath = apkFile.absolutePath,
                        downloadedVersionCode = update.versionCode,
                        statusMessage = AppLocalization.tr(
                            "تم تحميل التحديث v${update.versionName} تلقائياً وجاهز للتثبيت ✓",
                            "Update v${update.versionName} downloaded & ready to install ✓"
                        )
                    )
                    withContext(Dispatchers.IO) {
                        AppUpdateManager.postUpdateAvailableNotification(
                            context = ctx,
                            update = update,
                            senderDeviceName = senderDeviceName,
                            syncNonce = syncNonce,
                            isPreDownloaded = true,
                            force = false
                        )
                    }
                    if (promptWhenReady &&
                        StudioDeviceIdentity.mayPromptForUpdate(ctx, update.versionCode)
                    ) {
                        StudioDeviceIdentity.recordPromptedUpdateVersionCode(ctx, update.versionCode)
                        _pendingUpdateAlert.value = PendingUpdateAlert(
                            update = update,
                            senderDeviceName = senderDeviceName,
                            syncNonce = syncNonce
                        )
                    }
                }.onFailure {
                    _appUpdateState.value = _appUpdateState.value.copy(
                        isDownloading = false,
                        downloadProgress = 0
                    )
                }
            } finally {
                autoPreDownloadInProgressCode.compareAndSet(update.versionCode, 0)
            }
        }
    }

    fun checkForAppUpdate(manual: Boolean = true) {
        if (_appUpdateState.value.isChecking || _appUpdateState.value.isDownloading) return
        val isOnline = appContext?.let { GoogleSheetsSyncClient.isNetworkAvailable(it) } ?: true
        if (!isOnline) {
            if (manual) {
                val offlineMsg = AppLocalization.tr(
                    "لا يوجد اتصال بالإنترنت لفحص التحديثات حالياً",
                    "No internet connection to check for updates right now"
                )
                _appUpdateState.value = _appUpdateState.value.copy(statusMessage = offlineMsg)
                emitMessage(offlineMsg)
            }
            return
        }
        viewModelScope.launch {
            _appUpdateState.value = _appUpdateState.value.copy(
                isChecking = true,
                statusMessage = if (manual) AppLocalization.tr("جاري فحص التحديثات...", "Checking for updates...") else null
            )
            val now = System.currentTimeMillis()
            val found = AppUpdateManager.fetchLatestUpdate(
                currentVersionCode = BuildConfig.VERSION_CODE,
                workspaceSyncState = workspaceSyncState.value
            )
            appContext?.let { StudioDeviceIdentity.setLastUpdateCheckMillis(it, now) }

            if (found != null) {
                val currentState = _appUpdateState.value
                val keepDownloaded = currentState.downloadedVersionCode == found.versionCode
                if (!keepDownloaded) {
                    appContext?.let { StudioDeviceIdentity.clearPendingDownloadedApk(it) }
                }
                _appUpdateState.value = currentState.copy(
                    isChecking = false,
                    availableUpdate = found,
                    downloadedApkPath = if (keepDownloaded) currentState.downloadedApkPath else null,
                    downloadedVersionCode = if (keepDownloaded) currentState.downloadedVersionCode else null,
                    downloadProgress = if (keepDownloaded) currentState.downloadProgress else 0,
                    lastCheckedAtMillis = now,
                    statusMessage = AppLocalization.tr(
                        "يتوفر إصدار جديد ${found.versionName} (بناء #${found.versionCode})",
                        "New version ${found.versionName} (build #${found.versionCode}) is available"
                    )
                )
                if (manual) {
                    emitMessage(
                        AppLocalization.tr(
                            "تحديث جديد متاح: ${found.versionName} ✓",
                            "New update available: ${found.versionName} ✓"
                        )
                    )
                } else if (appContext?.let { StudioDeviceIdentity.isAutoDownloadUpdatesEnabled(it) } != true) {
                    appContext?.let { ctx ->
                        withContext(Dispatchers.IO) {
                            AppUpdateManager.postUpdateAvailableNotification(
                                context = ctx,
                                update = found,
                                senderDeviceName = "",
                                syncNonce = 0L
                            )
                        }
                    }
                }
                startSilentPreDownload(
                    update = found,
                    promptWhenReady = !manual
                )
                val currentRemoteCode = workspaceSyncState.value?.latestAppVersionCode ?: 0
                if (found.versionCode > currentRemoteCode) {
                    repository.publishWorkspaceSyncState(
                        currentState = workspaceSyncState.value,
                        triggeredByDeviceId = localDeviceId,
                        triggeredByDeviceName = localDeviceName,
                        incrementNonce = false,
                        latestAppVersionCode = found.versionCode,
                        latestAppVersionName = found.versionName,
                        latestApkUrl = found.apkUrl,
                        updateNotes = found.releaseNotes
                    )
                }
            } else {
                appContext?.let { StudioDeviceIdentity.clearPendingDownloadedApk(it) }
                _appUpdateState.value = _appUpdateState.value.copy(
                    isChecking = false,
                    availableUpdate = null,
                    downloadedApkPath = null,
                    downloadedVersionCode = null,
                    downloadProgress = 0,
                    lastCheckedAtMillis = now,
                    statusMessage = if (manual) {
                        AppLocalization.tr(
                            "أنت تستخدم أحدث إصدار حالياً (${BuildConfig.VERSION_NAME}) ✓",
                            "You are on the latest version (${BuildConfig.VERSION_NAME}) ✓"
                        )
                    } else null
                )
                if (manual) {
                    emitMessage(
                        AppLocalization.tr(
                            "التطبيق محدّث لأحدث إصدار (${BuildConfig.VERSION_NAME}) ✓",
                            "App is up to date (${BuildConfig.VERSION_NAME}) ✓"
                        )
                    )
                }
            }
        }
    }

    fun downloadAndInstallAppUpdate() {
        val ctx = appContext ?: return
        val state = _appUpdateState.value
        if (state.isDownloading) return

        val update = state.availableUpdate ?: return
        val existingPath = state.downloadedApkPath
        if (state.isDownloadedApkCurrent() && !existingPath.isNullOrBlank()) {
            val existingFile = File(existingPath)
            if (existingFile.exists() && existingFile.length() > 50_000L) {
                viewModelScope.launch {
                    handleApkInstallResult(AppUpdateManager.installApkAsync(ctx, existingFile))
                }
                return
            }
        }

        viewModelScope.launch {
            val existingReady = withContext(Dispatchers.IO) {
                AppUpdateManager.findReadyDownloadedApk(ctx, update.versionCode)
            }
            if (existingReady != null) {
                _appUpdateState.value = _appUpdateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApkPath = existingReady.absolutePath,
                    downloadedVersionCode = update.versionCode,
                    statusMessage = AppLocalization.tr("اكتمل التحميل؛ جاري تحضير التثبيت...", "Download complete; preparing installer...")
                )
                handleApkInstallResult(AppUpdateManager.installApkAsync(ctx, existingReady))
                return@launch
            }
            _appUpdateState.value = _appUpdateState.value.copy(
                isDownloading = true,
                downloadProgress = 0,
                downloadedApkPath = null,
                downloadedVersionCode = null,
                statusMessage = AppLocalization.tr("جاري تحميل التحديث...", "Downloading update...")
            )
            StudioDeviceIdentity.clearPendingDownloadedApk(ctx)
            val downloadRes = AppUpdateManager.preDownloadUpdateIfNeeded(
                context = ctx,
                update = update
            ) { pct ->
                _appUpdateState.value = _appUpdateState.value.copy(downloadProgress = pct)
            }
            downloadRes.onSuccess { apkFile ->
                StudioDeviceIdentity.savePendingDownloadedApk(ctx, apkFile.absolutePath, update.versionCode)
                _appUpdateState.value = _appUpdateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApkPath = apkFile.absolutePath,
                    downloadedVersionCode = update.versionCode,
                    statusMessage = AppLocalization.tr("اكتمل التحميل؛ جاري تحضير التثبيت...", "Download complete; preparing installer...")
                )
                handleApkInstallResult(AppUpdateManager.installApkAsync(ctx, apkFile))
            }.onFailure { err ->
                _appUpdateState.value = _appUpdateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 0,
                    statusMessage = AppLocalization.tr(
                        "تعذر تحميل التحديث، راجع النت وجرّب تاني",
                        "Could not download the update. Check the internet and try again"
                    )
                )
                emitMessage(
                    AppLocalization.tr(
                        "تعذر تحميل ملف التحديث، حاول مجدداً",
                        "Failed to download update APK, please retry"
                    )
                )
            }
        }
    }

    private fun handleApkInstallResult(
        result: ApkInstallResult,
        diagnosticDetail: String = ""
    ) {
        when (result) {
            ApkInstallResult.LAUNCHED -> {
                val msg = AppLocalization.tr(
                    "جاري تثبيت التحديث فوق النسخة الحالية...",
                    "Installing update over the current version..."
                )
                _appUpdateState.value = _appUpdateState.value.copy(statusMessage = msg)
                emitMessage(msg)
            }
            ApkInstallResult.ALREADY_RUNNING -> emitMessage(
                AppLocalization.tr(
                    "التحديث بيتثبت دلوقتي، استنى لحظات",
                    "The update is already installing, give it a moment"
                )
            )
            ApkInstallResult.NEEDS_INSTALL_PERMISSION -> emitMessage(
                AppLocalization.tr(
                    "فعّل «السماح بتثبيت التطبيقات من هذا المصدر» ثم اضغط تثبيت مجدداً",
                    "Enable 'Install unknown apps' for this app, then tap Install again"
                )
            )
            ApkInstallResult.VERSION_DOWNGRADE -> {
                appContext?.let { StudioDeviceIdentity.clearPendingDownloadedApk(it) }
                val downgradeMsg = AppLocalization.tr(
                    "ملف التحديث المحفوظ أقدم من نسختك الحالية. اضغط «فحص التحديث» لتحميل أحدث إصدار.",
                    "Cached APK is older than your current version. Tap 'Check Update' to fetch the latest build."
                )
                _appUpdateState.value = _appUpdateState.value.copy(
                    downloadedApkPath = null,
                    downloadedVersionCode = null,
                    downloadProgress = 0,
                    statusMessage = downgradeMsg
                )
                emitMessage(downgradeMsg)
            }
            ApkInstallResult.SIGNATURE_CONFLICT -> {
                if (diagnosticDetail.isNotBlank()) {
                    Log.w(TAG, "APK signature conflict detail: $diagnosticDetail")
                }
                val conflictMsg = AppLocalization.tr(
                    "النسخة المثبتة حالياً موقّعة بشهادة مختلفة (مثل نسخة AI Studio القديمة). احذف التطبيق القديم مرة واحدة ثم حمّل التحديث الرسمي من هنا — بياناتك محفوظة بالكامل على السحابة — وبعدها ستتحدث كل الإصدارات تلقائياً بضغطة واحدة.",
                    "Installed app uses a different signing key (e.g. AI Studio build). Uninstall the old app once (your cloud data is safe in Firebase) and install the official APK once — all future updates will install smoothly in place."
                )
                _appUpdateState.value = _appUpdateState.value.copy(statusMessage = conflictMsg)
                val fallbackUrl = _appUpdateState.value.availableUpdate?.apkUrl
                    ?: AppUpdateManager.DEFAULT_LATEST_APK_URL
                emitMessageWithAction(
                    message = AppLocalization.tr(
                        "تعارض توقيع: احذف النسخة القديمة مرة واحدة وثبّت التحديث من الرابط (بياناتك محفوظة في السحابة)",
                        "Signature mismatch: uninstall old copy once & install official APK (data is safe)"
                    ),
                    actionLabel = AppLocalization.tr("فتح رابط التحميل", "Open Download Link"),
                    onAction = {
                        appContext?.let { ctx ->
                            runCatching {
                                val openIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                ctx.startActivity(openIntent)
                            }
                        }
                    }
                )
            }
            ApkInstallResult.FAILED -> emitMessage(
                AppLocalization.tr("تعذر فتح ملف التحديث", "Could not launch update installer")
            )
        }
    }

    fun broadcastUnifiedAppUpdate(
        versionName: String,
        versionCode: Int,
        apkUrl: String,
        notes: String,
        onDone: () -> Unit = {}
    ) {
        val cleanUrl = apkUrl.trim().ifBlank { AppUpdateManager.DEFAULT_LATEST_APK_URL }
        if (!AppUpdateManager.isValidApkDownloadUrl(cleanUrl)) {
            emitMessage(
                AppLocalization.tr(
                    "يرجى إدخال رابط GitHub Releases رسمي (https://github.com/mohmeedA65/repository/releases/...)",
                    "Please enter an official GitHub Releases APK URL"
                )
            )
            return
        }
        val safeCode = versionCode.coerceIn(BuildConfig.VERSION_CODE, 1_000_000)
        val cleanName = versionName.trim().ifBlank { BuildConfig.VERSION_NAME.ifBlank { "v$safeCode" } }
        val cleanNotes = notes.trim().ifBlank {
            AppLocalization.tr(
                "يتوفر تحديث جديد للتطبيق (v$cleanName) — اضغط للتحديث الآن.",
                "A new app update (v$cleanName) is available — tap to update now."
            )
        }.take(800)
        val outdatedCount = AppUpdateManager.countOutdatedConnectedDevices(
            devices = connectedDevices.value,
            localDeviceId = localDeviceId,
            referenceVersionCode = safeCode
        )
        viewModelScope.launch {
            val res = withSavingState {
                repository.publishWorkspaceSyncState(
                    currentState = workspaceSyncState.value,
                    triggeredByDeviceId = localDeviceId,
                    triggeredByDeviceName = localDeviceName,
                    incrementNonce = true,
                    latestAppVersionCode = safeCode,
                    latestAppVersionName = cleanName,
                    latestApkUrl = cleanUrl,
                    updateNotes = cleanNotes
                )
            }
            res.onSuccess {
                appContext?.let { StudioDeviceIdentity.clearPendingDownloadedApk(it) }
                _appUpdateState.value = _appUpdateState.value.copy(
                    availableUpdate = if (safeCode > BuildConfig.VERSION_CODE) {
                        AppUpdateInfo(
                            versionCode = safeCode,
                            versionName = cleanName,
                            apkUrl = cleanUrl,
                            releaseNotes = cleanNotes,
                            publishedAtMillis = System.currentTimeMillis(),
                            source = "studio_owner"
                        )
                    } else null,
                    downloadedApkPath = null,
                    downloadedVersionCode = null,
                    downloadProgress = 0
                )
                val confirmMsg = if (outdatedCount > 0) {
                    AppLocalization.tr(
                        "تم إرسال إشعار التحديث (v$cleanName) إلى $outdatedCount جهاز بإصدار أقدم 🔔✓",
                        "Update notification (v$cleanName) sent to $outdatedCount older device(s) 🔔✓"
                    )
                } else {
                    AppLocalization.tr(
                        "تم إرسال إشعار التحديث (v$cleanName) لجميع الأجهزة ذات الإصدار الأقدم 🔔✓",
                        "Update notification (v$cleanName) broadcast to all older-version devices 🔔✓"
                    )
                }
                emitMessage(confirmMsg)
                onDone()
            }.onFailure { err ->
                emitMessage(
                    err.inPlainWords(
                        "تعذر إرسال إشعار التحديث؛ تحقق من اتصال الإنترنت أو قواعد السحابة",
                        "Failed to send update alert; check internet connection or cloud rules"
                    )
                )
            }
        }
    }

    private companion object {
        const val TAG = "StudioViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val LIVE_HEARTBEAT_INTERVAL_MS = 30_000L
        const val AUTO_SHEET_SYNC_INTERVAL_MS = 15L * 60L * 1000L
        const val AUTO_PROXIMITY_COOLDOWN_MS = 25_000L
        const val VENUE_LOOKUPS_PER_PASS = 10
        const val LISTENED_WELL_MILLIS = 2L * 60L * 1000L

        /** 5 s, 15 s, 45 s, then up to 5 minutes. */
        fun listenAgainDelayMillis(failures: Int): Long =
            (5_000L * Math.pow(3.0, failures.coerceIn(0, 6).toDouble()).toLong()).coerceAtMost(5L * 60L * 1000L)
    }
}
