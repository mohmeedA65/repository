package com.example.ui

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.data.Booking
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
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentMethod
import com.example.data.PaymentRecord
import com.example.data.PendingSheetDeletion
import com.example.data.SmartPriorityItem
import com.example.data.StudioArabicSearch
import com.example.data.StudioAccessLinkCodec
import com.example.data.StudioCachedSnapshot
import com.example.data.StudioDigits
import com.example.data.StudioExpense
import com.example.data.StudioIntelligenceEngine
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioMember
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.data.StudioPulseSummary
import com.example.data.StudioRepository
import com.example.data.UiState
import com.example.data.WorkspaceSyncState
import com.example.notifications.SessionReminderScheduler
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.SheetSyncResult
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.update.ApkInstallResult
import com.example.update.AppUpdateInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.StudioDeviceIdentity
import com.example.widget.NextSessionWidgetUpdater
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

enum class BookingFilter(val arabicLabel: String, val englishLabel: String) {
    ALL("الكل", "All"),
    CONFIRMED("المؤكدة", "Confirmed"),
    UPCOMING("قادم", "Upcoming"),
    PENDING("بانتظار العربون", "Pending"),
    IN_PROGRESS("جاري التنفيذ", "In Progress"),
    BALANCE_DUE("عليه متبقي", "Balance Due"),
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

object BookingListLogic {
    fun filterAndSort(
        bookings: List<Booking>,
        searchQuery: String,
        selectedFilter: BookingFilter,
        nowMillis: Long = System.currentTimeMillis(),
        monthFilter: Pair<Int, Int>? = null
    ): List<Booking> {
        val normQuery = StudioArabicSearch.normalize(searchQuery)
        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val cal = if (monthFilter != null) Calendar.getInstance() else null
        val filtered = bookings.filter { booking ->
            val matchesMonth = if (cal == null || monthFilter == null) {
                true
            } else if (booking.sessionDateMillis <= 0L) {
                false
            } else {
                cal.timeInMillis = booking.sessionDateMillis
                cal.get(Calendar.YEAR) == monthFilter.first && cal.get(Calendar.MONTH) == monthFilter.second
            }

            val matchesQuery = StudioArabicSearch.containsAny(
                normQuery,
                booking.clientName,
                booking.clientPhone,
                booking.clientPhone2,
                booking.receiptNumber,
                booking.packageName,
                booking.occasionType,
                booking.location,
                booking.photographerName
            )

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
    private val sheetsSyncClient: GoogleSheetsSyncClient = GoogleSheetsSyncClient()
) : ViewModel() {

    private val syncMutex = Mutex()

    private val initialSnapshot: StudioCachedSnapshot? = appContext?.let { ctx ->
        StudioLocalSnapshotCache.load(ctx, currentUserId)
    }

    val bookingsState: StateFlow<UiState<List<Booking>>> = repository.observeBookings(currentUserId)
        .map<List<Booking>, UiState<List<Booking>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing bookings", rootError)
            emit(UiState.Error(rootError.message ?: AppLocalization.tr("تعذر تحميل الحجوزات", "Failed to load bookings")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.bookings?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: UiState.Loading
        )

    val followUpsState: StateFlow<UiState<List<FollowUpTask>>> = repository.observeFollowUpTasks(currentUserId)
        .map<List<FollowUpTask>, UiState<List<FollowUpTask>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing follow-up tasks", rootError)
            emit(UiState.Error(rootError.message ?: AppLocalization.tr("تعذر تحميل مهام المتابعة", "Failed to load follow-up tasks")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.followUps?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: UiState.Loading
        )

    val packagesState: StateFlow<UiState<List<StudioPackage>>> = repository.observePackages(currentUserId)
        .map<List<StudioPackage>, UiState<List<StudioPackage>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing packages", rootError)
            emit(UiState.Error(rootError.message ?: AppLocalization.tr("تعذر تحميل الباقات", "Failed to load packages")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.packages?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: UiState.Loading
        )

    val expensesState: StateFlow<UiState<List<StudioExpense>>> = repository.observeExpenses(currentUserId)
        .map<List<StudioExpense>, UiState<List<StudioExpense>>> { list ->
            if (list.isEmpty()) UiState.Empty else UiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing expenses", rootError)
            emit(UiState.Error(rootError.message ?: AppLocalization.tr("تعذر تحميل المصروفات", "Failed to load expenses")))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.expenses?.let {
                if (it.isEmpty()) UiState.Empty else UiState.Success(it)
            } ?: UiState.Loading
        )

    val studioProfile: StateFlow<StudioProfile> = repository.observeStudioProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing studio profile", firestoreError ?: error)
            emit(initialSnapshot?.profile ?: StudioProfile(userId = currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = initialSnapshot?.profile ?: StudioProfile(userId = currentUserId)
        )

    val studioMembers: StateFlow<List<StudioMember>> = repository.observeStudioMembers(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val localDeviceId: String = appContext?.let { StudioDeviceIdentity.getOrCreateDeviceId(it) } ?: "local_device"
    val localDeviceName: String = StudioDeviceIdentity.getDeviceDisplayName()

    val connectedDevices: StateFlow<List<ConnectedDevice>> = repository.observeConnectedDevices(currentUserId)
        .catch { emit(emptyList()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val workspaceSyncState: StateFlow<WorkspaceSyncState?> = repository.observeWorkspaceSyncState(currentUserId)
        .catch { emit(null) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    private val _appUpdateState = MutableStateFlow(AppUpdateUiState())
    val appUpdateState: StateFlow<AppUpdateUiState> = _appUpdateState.asStateFlow()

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

    private val allTasksFlow: Flow<List<FollowUpTask>> = followUpsState
        .map { (it as? UiState.Success)?.data.orEmpty() }
        .distinctUntilChanged()

    private val allExpensesFlow: Flow<List<StudioExpense>> = expensesState
        .map { (it as? UiState.Success)?.data.orEmpty() }
        .distinctUntilChanged()

    private val dayAnchorMillisFlow: Flow<Long> = clockMillis
        .map { BookingAutoLifecycleLogic.startOfTodayMillis(it) }
        .distinctUntilChanged()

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

    private val dayAndCurrencyFlow: Flow<Triple<Long, String, Int>> = combine(
        dayAnchorMillisFlow,
        currencyFlow,
        _languageVersion
    ) { dayStart, currency, langVersion -> Triple(dayStart, currency, langVersion) }
        .distinctUntilChanged()

    val studioPulseState: StateFlow<StudioPulseSummary> = combine(
        allBookingsFlow,
        allExpensesFlow,
        dayAndCurrencyFlow,
        smartPriorityItemsState,
        aggregatedClientsState
    ) { bookings, expenses, (dayStart, currency, _), priorities, clients ->
        val now = maxOf(dayStart, _clockMillis.value)
        StudioIntelligenceEngine.computePulse(
            bookings = bookings,
            expenses = expenses,
            currency = currency,
            nowMillis = now,
            precomputedPriorities = priorities,
            precomputedClients = clients
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = StudioPulseSummary(
                todayCount = 0,
                upcoming7DaysCount = 0,
                unconfirmedCount = 0,
                overdueDeliveryCount = 0,
                unpaidBalanceCount = 0,
                totalOverdueReceivables = 0.0,
                readinessPercent = 100,
                dailyGoalText = AppLocalization.tr(
                    "الجدول هادئ حالياً — وقت ممتاز لمتابعة العملاء القدامى",
                    "Schedule is clear right now — great time to reconnect with past clients"
                ),
                topPriority = null,
                insights = emptyList()
            )
        )

    private val _snackbarEvents = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    @Volatile
    private var lastSyncedSheetConfig: Pair<String, String>? = null

    @Volatile
    private var lastDirtyFlushAtMillis: Long = 0L

    @Volatile
    private var lastAutoPullAtMillis: Long = System.currentTimeMillis()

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
        val prefs = ctx.getSharedPreferences(REOPENED_PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getStringSet("$REOPENED_KEY_PREFIX$currentUserId", emptySet()).orEmpty()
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
        appContext?.getSharedPreferences(REOPENED_PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putStringSet("$REOPENED_KEY_PREFIX$currentUserId", snapshot)
            ?.apply()
    }

    init {
        loadPersistedReopenedIds()

        appContext?.let { ctx ->
            viewModelScope.launch {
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
                        is UiState.Success -> bookingsSt.data
                        is UiState.Empty -> emptyList()
                        else -> initialSnapshot?.bookings
                    }
                    val followUpsList = when (followUpsSt) {
                        is UiState.Success -> followUpsSt.data
                        is UiState.Empty -> emptyList()
                        else -> initialSnapshot?.followUps
                    }
                    val packagesList = when (packagesSt) {
                        is UiState.Success -> packagesSt.data
                        is UiState.Empty -> emptyList()
                        else -> initialSnapshot?.packages
                    }
                    val expensesList = when (expensesSt) {
                        is UiState.Success -> expensesSt.data
                        is UiState.Empty -> emptyList()
                        else -> initialSnapshot?.expenses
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

                    val result = repository.autoCompletePastBookings(ids)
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

        // Connected devices heartbeat, cross-device unified sync listener, and automatic update check
        if (appContext != null) {
            registerCurrentDeviceHeartbeat(synced = false)

            viewModelScope.launch {
                workspaceSyncState.collect { state ->
                    if (state == null) return@collect

                    val ownerUpdate = AppUpdateManager.fromWorkspaceSyncState(state)
                    if (ownerUpdate != null && ownerUpdate.versionCode > BuildConfig.VERSION_CODE) {
                        val currentAvail = _appUpdateState.value.availableUpdate
                        if (currentAvail == null || ownerUpdate.versionCode > currentAvail.versionCode) {
                            _appUpdateState.value = _appUpdateState.value.copy(
                                availableUpdate = ownerUpdate
                            )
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
                        val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                        NextSessionWidgetUpdater.updateFromState(
                            context = appContext,
                            bookings = currentList,
                            profile = studioProfile.value,
                            nowMillis = System.currentTimeMillis()
                        )
                        if (studioProfile.value.googleSheetsUrl.isNotBlank()) {
                            refreshFromGoogleSheets(manualTrigger = false)
                        }
                        registerCurrentDeviceHeartbeat(synced = true)
                        emitMessage(
                            AppLocalization.tr(
                                "تم استلام تحديث موحّد من $sourceName ✓",
                                "Received unified update from $sourceName ✓"
                            )
                        )
                    }
                }
            }

            viewModelScope.launch {
                val lastCheck = StudioDeviceIdentity.getLastUpdateCheckMillis(appContext)
                if (System.currentTimeMillis() - lastCheck >= AppUpdateManager.AUTO_CHECK_INTERVAL_MILLIS) {
                    checkForAppUpdate(manual = false)
                }
            }
        }
    }

    fun onAppResumed() {
        val now = System.currentTimeMillis()
        _clockMillis.value = now
        if (appContext != null) {
            registerCurrentDeviceHeartbeat(synced = false)
        }
        val sheetsUrl = studioProfile.value.googleSheetsUrl.trim()
        if (sheetsUrl.isBlank()) return
        val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
        val hasDirtyBookings = currentList.any {
            (it.pendingSync || !it.syncedToSheet) &&
                it.totalAmount > 0.0 &&
                it.clientName.isNotBlank()
        }
        if (hasDirtyBookings) {
            if (now - lastDirtyFlushAtMillis >= 15_000L) {
                lastDirtyFlushAtMillis = now
                refreshFromGoogleSheets(manualTrigger = false)
            }
        } else {
            val lastPull = maxOf(lastAutoPullAtMillis, getLastSheetSyncMillis(sheetsUrl))
            if (now - lastPull >= AUTO_SHEET_SYNC_INTERVAL_MS) {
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
            else -> repository.generateReceiptNumber()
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
        val pendingSyncCount = if (sheetsConfigured) bookings.count { it.pendingSync } else 0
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
                repository.updateBookingSyncState(booking.id, pendingSync = false, syncedToSheet = true)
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
            val fetchResult = sheetsSyncClient.fetchAllBookings(endpointUrl, currentUserId, secretToken)
            if (fetchResult.success) {
                fetchResult.nextReceiptId?.let { nextId ->
                    _nextReceiptIdFromSheet.value = nextId
                }
                val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                val deleted = studioProfile.value.deletedReceiptNumbers
                val mergeRes = repository.importSheetBookings(fetchResult.bookings, currentList, deleted)
                if (mergeRes.isFailure) {
                    val errMsg = mergeRes.exceptionOrNull()?.localizedMessage
                        ?: AppLocalization.tr("تعذر حفظ بيانات Google Sheets في السحابة", "Failed to save Google Sheets data to cloud")
                    if (manualTrigger) {
                        _sheetsTestResult.value = SheetSyncResult(false, errMsg, fetchResult.httpCode)
                        emitMessage(AppLocalization.tr("تعذر استيراد الحجوزات: $errMsg", "Failed to import bookings: $errMsg"))
                    }
                    return false
                }
                recordSheetSyncNow(endpointUrl)
                val summary = mergeRes.getOrThrow()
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
                    emitMessage(msg)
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
                return@launch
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
                return@launch
            }

            syncMutex.withLock {
                val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                val toPush = currentList.filter {
                    (it.pendingSync || !it.syncedToSheet) &&
                        it.totalAmount > 0.0 &&
                        it.clientName.isNotBlank()
                }
                val pendingDeletions = appContext?.let {
                    StudioLocalSnapshotCache.loadPendingSheetDeletions(it, currentUserId)
                }.orEmpty()
                val showSyncingState = manualTrigger || toPush.isNotEmpty() || pendingDeletions.isNotEmpty()
                if (showSyncingState) {
                    _isSyncingSheets.value = true
                }
                if (manualTrigger) {
                    _isRefreshingFromSheet.value = true
                }
                try {
                    var deletedOk = 0
                    var deleteError: String? = null
                    for (pendingDel in pendingDeletions) {
                        val delRes = sheetsSyncClient.deleteBooking(
                            endpointUrl = sheetsUrl,
                            receiptNumber = pendingDel.receiptNumber,
                            clientName = pendingDel.clientName,
                            occasionType = pendingDel.occasionType,
                            sessionDateMillis = pendingDel.sessionDateMillis,
                            profile = profile
                        )
                        if (delRes.success) {
                            appContext?.let {
                                StudioLocalSnapshotCache.removePendingSheetDeletion(
                                    it,
                                    currentUserId,
                                    pendingDel.receiptNumber
                                )
                            }
                            repository.removeDeletedReceiptNumber(studioProfile.value, pendingDel.receiptNumber)
                            deletedOk++
                        } else {
                            deleteError = delRes.message
                        }
                    }

                    var pushedOk = 0
                    var pushError: String? = null
                    for (booking in toPush) {
                        val res = sheetsSyncClient.syncBooking(sheetsUrl, booking, profile)
                        if (res.success) {
                            repository.updateBookingSyncState(booking.id, pendingSync = false, syncedToSheet = true)
                            pushedOk++
                        } else {
                            repository.updateBookingSyncState(booking.id, pendingSync = true, syncedToSheet = false)
                            pushError = res.message
                        }
                    }

                    val fetchResult = sheetsSyncClient.fetchAllBookings(
                        endpointUrl = sheetsUrl,
                        userId = currentUserId,
                        secretToken = profile.googleSheetsSecret
                    )
                    var pulledNew = 0
                    var pulledUpdated = 0
                    var importError: String? = null
                    if (fetchResult.success) {
                        fetchResult.nextReceiptId?.let { nextId ->
                            _nextReceiptIdFromSheet.value = nextId
                        }
                        val latestList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                        val mergeRes = repository.importSheetBookings(
                            sheetBookings = fetchResult.bookings,
                            existingBookings = latestList,
                            deletedReceiptNumbers = studioProfile.value.deletedReceiptNumbers
                        )
                        if (mergeRes.isFailure) {
                            importError = mergeRes.exceptionOrNull()?.localizedMessage
                                ?: AppLocalization.tr("تعذر حفظ الحجوزات المستوردة في Firestore", "Failed to save imported bookings to Firestore")
                        } else {
                            val summary = mergeRes.getOrThrow()
                            pulledNew = summary.importedCount
                            pulledUpdated = summary.updatedCount
                        }
                    }

                    val combinedWriteError = pushError ?: deleteError
                    if (!fetchResult.success) {
                        val err = combinedWriteError ?: fetchResult.message
                        _sheetsTestResult.value = SheetSyncResult(false, err, fetchResult.httpCode)
                        if (manualTrigger) emitMessage(err)
                    } else if (importError != null) {
                        _sheetsTestResult.value = SheetSyncResult(false, importError, fetchResult.httpCode)
                        if (manualTrigger) emitMessage(importError)
                    } else if (combinedWriteError != null) {
                        _sheetsTestResult.value = SheetSyncResult(false, combinedWriteError)
                        if (manualTrigger) {
                            emitMessage(
                                AppLocalization.tr(
                                    "تم الجلب من الشيت، وتعذر مزامنة بعض التغييرات: $combinedWriteError",
                                    "Pulled from Sheet, but some changes failed to sync: $combinedWriteError"
                                )
                            )
                        }
                    } else {
                        recordSheetSyncNow(sheetsUrl)
                        val summaryText = when {
                            deletedOk > 0 && pushedOk == 0 && pulledNew == 0 && pulledUpdated == 0 ->
                                AppLocalization.tr(
                                    "تم حذف $deletedOk إيصال معلق من Google Sheets والتقويم ✓",
                                    "Removed $deletedOk pending deleted receipt(s) from Google Sheets & Calendar ✓"
                                )
                            pushedOk > 0 && (pulledNew > 0 || pulledUpdated > 0) ->
                                AppLocalization.tr(
                                    "تم رفع $pushedOk حجز وجلب/تحديث ${pulledNew + pulledUpdated} حجز من Google Sheets ✓",
                                    "Pushed $pushedOk and synced ${pulledNew + pulledUpdated} booking(s) with Google Sheets ✓"
                                )
                            pushedOk > 0 -> AppLocalization.tr(
                                "تمت مزامنة $pushedOk حجز مع Google Sheets ✓",
                                "Synced $pushedOk booking(s) to Google Sheets ✓"
                            )
                            pulledNew > 0 && pulledUpdated > 0 ->
                                AppLocalization.tr(
                                    "تم جلب $pulledNew حجز وتحديث $pulledUpdated حجز من Google Sheets ✓",
                                    "Imported $pulledNew and updated $pulledUpdated booking(s) from Google Sheets ✓"
                                )
                            pulledNew > 0 -> AppLocalization.tr(
                                "تم جلب $pulledNew حجز جديد من Google Sheets ✓",
                                "Imported $pulledNew new booking(s) from Google Sheets ✓"
                            )
                            pulledUpdated > 0 -> AppLocalization.tr(
                                "تم تحديث $pulledUpdated حجز من Google Sheets ✓",
                                "Updated $pulledUpdated booking(s) from Google Sheets ✓"
                            )
                            else -> AppLocalization.tr(
                                "البيانات محدثة بالكامل (${fetchResult.rowCount} حجز في الشيت) ✓",
                                "Up to date (${fetchResult.rowCount} bookings in Sheet) ✓"
                            )
                        }
                        _sheetsTestResult.value = SheetSyncResult(true, summaryText, fetchResult.httpCode)
                        if (manualTrigger) emitMessage(summaryText)
                    }
                } finally {
                    if (showSyncingState) {
                        _isSyncingSheets.value = false
                    }
                    if (manualTrigger) {
                        _isRefreshingFromSheet.value = false
                    }
                }
            }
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
                val errMsg = saveRes.exceptionOrNull()?.localizedMessage
                    ?: AppLocalization.tr("تعذر حفظ إعدادات Google Sheets", "Failed to save Google Sheets settings")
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
                    val fetchRes = sheetsSyncClient.fetchAllBookings(trimmedUrl, currentUserId, trimmedSecret)
                    if (fetchRes.success) {
                        fetchRes.nextReceiptId?.let { nextId ->
                            _nextReceiptIdFromSheet.value = nextId
                        }
                        if (fetchRes.bookings.isNotEmpty()) {
                            val currentList = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                            val mergeRes = repository.importSheetBookings(
                                sheetBookings = fetchRes.bookings,
                                existingBookings = currentList,
                                deletedReceiptNumbers = studioProfile.value.deletedReceiptNumbers
                            )
                            if (mergeRes.isFailure) {
                                val errMsg = mergeRes.exceptionOrNull()?.localizedMessage
                                    ?: AppLocalization.tr(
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
        booking: Booking,
        autoCreateFollowUp: Boolean = true,
        onCreated: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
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
                emitMessage(err.message ?: AppLocalization.tr("حدث خطأ أثناء حفظ الحجز", "Failed to save booking"))
            }
        }
    }

    fun updateBooking(booking: Booking, onUpdated: () -> Unit = {}) {
        viewModelScope.launch {
            val hasSheets = studioProfile.value.googleSheetsUrl.isNotBlank()
            val existing = (bookingsState.value as? UiState.Success)?.data?.firstOrNull { it.id == booking.id }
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
            val pendingBooking = booking.copy(
                status = promotedStatus,
                paymentHistory = reconciledHistory,
                pendingSync = hasSheets,
                syncedToSheet = false
            )
            val result = withSavingState {
                val res = repository.updateBooking(pendingBooking)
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
            result.onSuccess {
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
                        val syncRes = syncBookingToSheetIfConfigured(pendingBooking)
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر تحديث الحجز", "Failed to update booking"))
            }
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
            val currentStatus = booking.statusEnum()
            val updatedDeposit = (booking.depositAmount + addedAmount).coerceAtLeast(0.0)
            val updatedStatus = if (currentStatus == BookingStatus.PENDING && updatedDeposit > 0.0) {
                BookingStatus.CONFIRMED
            } else {
                currentStatus
            }
            val effectiveMethod = paymentMethod ?: booking.paymentMethodEnum()
            val entryNote = note.trim().ifBlank {
                if (updatedDeposit >= booking.totalAmount && booking.totalAmount > 0.0) {
                    AppLocalization.tr("سداد المتبقي", "Remaining balance paid")
                } else {
                    AppLocalization.tr("دفعة جديدة", "New payment")
                }
            }
            val baseHistory = if (booking.paymentHistory.isBlank() && booking.depositAmount > 0.0) {
                PaymentHistoryCodec.serialize(
                    listOf(
                        PaymentRecord(
                            amount = booking.depositAmount,
                            method = booking.paymentMethod,
                            dateMillis = booking.createdAt?.toDate()?.time ?: booking.sessionDateMillis,
                            note = AppLocalization.tr("دفعة سابقة", "Previous payment")
                        )
                    )
                )
            } else {
                booking.paymentHistory
            }
            val updatedHistory = PaymentHistoryCodec.append(
                baseHistory,
                PaymentRecord(
                    amount = addedAmount,
                    method = effectiveMethod.name,
                    dateMillis = System.currentTimeMillis(),
                    note = entryNote
                )
            )
            val result = withSavingState {
                repository.recordPayment(
                    bookingId = booking.id,
                    newDepositAmount = updatedDeposit,
                    newStatus = updatedStatus,
                    paymentMethod = paymentMethod,
                    paymentHistory = updatedHistory,
                    isCompletedBooking = currentStatus == BookingStatus.COMPLETED,
                    markPendingSync = hasSheets
                )
            }
            result.onSuccess {
                val updated = booking.copy(
                    depositAmount = updatedDeposit,
                    paymentMethod = effectiveMethod.name,
                    paymentHistory = updatedHistory,
                    status = updatedStatus.name,
                    pendingSync = hasSheets,
                    syncedToSheet = false
                )
                if (booking.id.isNotBlank() && updated.remainingAmount() <= 0.0) {
                    autoCloseLinkedFollowUps(
                        bookingIds = listOf(booking.id),
                        triggerStatus = null,
                        balanceCleared = true
                    )
                }
                emitMessage(AppLocalization.tr("تم تسجيل الدفعة وتحديث الإيصال ✓", "Payment recorded and receipt updated ✓"))
                if (hasSheets) {
                    viewModelScope.launch {
                        syncBookingToSheetIfConfigured(updated, notifyError = false)
                    }
                }
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر تسجيل الدفعة", "Failed to record payment"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر تحديث حالة التسليم", "Failed to update delivery status"))
            }
        }
    }

    fun markPhotographerPaid(
        bookingIds: List<String>,
        photographerName: String,
        paid: Boolean = true
    ) {
        if (bookingIds.isEmpty()) return
        viewModelScope.launch {
            val result = repository.markPhotographerPaid(bookingIds, paid)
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر تحديث حساب المصور", "Failed to update photographer payout"))
            }
        }
    }

    fun saveExpense(expense: StudioExpense, onSaved: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withSavingState { repository.saveExpense(expense) }
            result.onSuccess {
                emitMessage(
                    if (expense.id.isBlank()) {
                        AppLocalization.tr("تم تسجيل المصروف بنجاح ✓", "Expense added ✓")
                    } else {
                        AppLocalization.tr("تم تحديث المصروف ✓", "Expense updated ✓")
                    }
                )
                onSaved()
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر حفظ المصروف", "Failed to save expense"))
            }
        }
    }

    fun deleteExpense(expense: StudioExpense) {
        viewModelScope.launch {
            val result = repository.deleteExpense(expense.id)
            result.onSuccess {
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = AppLocalization.tr("تم حذف المصروف \"${expense.title}\"", "Deleted expense \"${expense.title}\""),
                        actionLabel = AppLocalization.tr("تراجع", "Undo"),
                        onAction = {
                            viewModelScope.launch {
                                repository.saveExpense(expense.copy(id = ""))
                            }
                        }
                    )
                )
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر حذف المصروف", "Failed to delete expense"))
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
                if (hasSheets) {
                    syncBookingToSheetIfConfigured(
                        booking.copy(status = newStatus.name, pendingSync = true, syncedToSheet = false),
                        notifyError = false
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
                                        syncBookingToSheetIfConfigured(
                                            booking.copy(status = previousStatus.name),
                                            notifyError = false
                                        )
                                    }
                                }
                            }
                        } else null
                    )
                )
            }.onFailure { err ->
                if (booking.id.isNotBlank() && previousStatus == BookingStatus.COMPLETED && newStatus.isEditable) {
                    markManuallyReopened(booking.id, false)
                }
                emitMessage(err.message ?: AppLocalization.tr("تعذر تغيير حالة الحجز", "Failed to change booking status"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر تحديث التنبيه", "Failed to update reminder"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر حذف الحجز", "Failed to delete booking"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر حفظ مهمة المتابعة", "Failed to save follow-up task"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر تحديث حالة المتابعة", "Failed to update follow-up status"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر حذف المهمة", "Failed to delete task"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر حفظ الباقة", "Failed to save package"))
            }
        }
    }

    fun deletePackage(packageId: String) {
        viewModelScope.launch {
            val result = repository.deletePackage(packageId)
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم حذف الباقة", "Package deleted"))
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر حذف الباقة", "Failed to delete package"))
            }
        }
    }

    fun addStarterPackages() {
        viewModelScope.launch {
            val result = withSavingState { repository.addStarterPackages() }
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم إضافة 4 باقات تصوير افتراضية بنجاح", "Added 4 starter packages ✓"))
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر إضافة الباقات", "Failed to add packages"))
            }
        }
    }

    fun saveStudioProfile(profile: StudioProfile) {
        viewModelScope.launch {
            val result = withSavingState { repository.saveStudioProfile(profile) }
            result.onSuccess {
                emitMessage(AppLocalization.tr("تم حفظ الإعدادات بنجاح ✓", "Settings saved ✓"))
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر حفظ الإعدادات", "Failed to save settings"))
            }
        }
    }

    fun applyStudioAccessCode(rawInput: String, onLinked: () -> Unit = {}) {
        _accessCodeStatus.value = null
        val payload = StudioAccessLinkCodec.decode(rawInput)
        if (payload == null || !GoogleSheetsSyncClient.isValidAppsScriptUrl(payload.googleSheetsUrl)) {
            val msg = AppLocalization.tr(
                "كود الصلاحية غير صالح أو غير مكتمل؛ تأكد من نسخ الكود بالكامل.",
                "Invalid or incomplete access code. Make sure you copied the full code."
            )
            _accessCodeStatus.value = SheetSyncResult(false, msg)
            emitMessage(msg)
            return
        }
        viewModelScope.launch {
            val existing = studioProfile.value
            val targetConfig = payload.googleSheetsUrl to payload.googleSheetsSecret
            skipAutoFetchForConfig = targetConfig

            val merged = existing.copy(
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
            val saveRes = withSavingState { repository.saveStudioProfile(merged) }
            if (saveRes.isFailure) {
                if (skipAutoFetchForConfig == targetConfig) {
                    skipAutoFetchForConfig = null
                }
                val errMsg = saveRes.exceptionOrNull()?.localizedMessage
                    ?: AppLocalization.tr("تعذر حفظ إعدادات الربط", "Failed to save connection settings")
                val fullMsg = AppLocalization.tr("تعذر حفظ إعدادات الربط: $errMsg", "Failed to save connection settings: $errMsg")
                _accessCodeStatus.value = SheetSyncResult(false, fullMsg)
                emitMessage(fullMsg)
                return@launch
            }
            val pullOk = syncMutex.withLock {
                pullFromGoogleSheetsLocked(
                    endpointUrl = payload.googleSheetsUrl,
                    secretToken = payload.googleSheetsSecret,
                    manualTrigger = true
                )
            }
            val sheetRes = _sheetsTestResult.value
            if (pullOk) {
                _accessCodeStatus.value = SheetSyncResult(
                    success = true,
                    message = sheetRes?.message ?: AppLocalization.tr("تم تفعيل الربط وجلب البيانات بنجاح ✓", "Connected and synced data ✓"),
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
        }
    }

    fun grantStudioMemberAccess(
        memberEmail: String,
        label: String,
        onGranted: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = withSavingState {
                repository.grantStudioMemberAccess(
                    memberEmailRaw = memberEmail,
                    label = label,
                    studioName = studioProfile.value.studioName
                )
            }
            result.onSuccess {
                val cleanEmail = StudioAccessLinkCodec.normalizeEmail(memberEmail)
                emitMessage(
                    AppLocalization.tr("تم منح الصلاحية الكاملة لحساب $cleanEmail ✓", "Granted full access to $cleanEmail ✓")
                )
                onGranted()
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر منح الصلاحية", "Failed to grant access"))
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
                emitMessage(err.message ?: AppLocalization.tr("تعذر إلغاء الصلاحية", "Failed to revoke access"))
            }
        }
    }

    fun leaveSharedWorkspace(onLeft: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withSavingState { repository.leaveSharedWorkspace() }
            result.onSuccess {
                emitMessage(
                    AppLocalization.tr(
                        "تمت مغادرة الاستوديو المشترك والعودة لحسابك الشخصي",
                        "Left shared studio and returned to your personal workspace"
                    )
                )
                onLeft()
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر مغادرة الاستوديو المشترك", "Failed to leave shared studio"))
            }
        }
    }

    fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(SnackbarEvent(message = message))
    }

    // --- UNIFIED MULTI-DEVICE SYNC & IN-APP UPDATER ---

    private fun registerCurrentDeviceHeartbeat(synced: Boolean) {
        if (appContext == null) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val syncedMillis = if (synced) now else {
                connectedDevices.value.firstOrNull { it.deviceId == localDeviceId }?.lastSyncedAtMillis ?: now
            }
            repository.upsertDeviceHeartbeat(
                deviceId = localDeviceId,
                deviceName = localDeviceName,
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                lastSyncedAtMillis = syncedMillis
            )
        }
    }

    fun triggerUnifiedSyncAcrossDevices() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sheetsUrl = studioProfile.value.googleSheetsUrl.trim()
            if (sheetsUrl.isNotBlank()) {
                refreshFromGoogleSheets(manualTrigger = true)
            }
            appContext?.let { ctx ->
                val currentBookings = (bookingsState.value as? UiState.Success)?.data.orEmpty()
                NextSessionWidgetUpdater.updateFromState(
                    context = ctx,
                    bookings = currentBookings,
                    profile = studioProfile.value,
                    nowMillis = now
                )
            }
            val currentAvail = _appUpdateState.value.availableUpdate
            val publishRes = repository.publishWorkspaceSyncState(
                currentState = workspaceSyncState.value,
                triggeredByDeviceId = localDeviceId,
                triggeredByDeviceName = localDeviceName,
                incrementNonce = true,
                latestAppVersionCode = currentAvail?.versionCode,
                latestAppVersionName = currentAvail?.versionName,
                latestApkUrl = currentAvail?.apkUrl,
                updateNotes = currentAvail?.releaseNotes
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

    fun removeConnectedDevice(deviceId: String) {
        viewModelScope.launch {
            val res = repository.removeConnectedDevice(deviceId)
            res.onSuccess {
                emitMessage(AppLocalization.tr("تمت إزالة الجهاز من القائمة", "Device removed from list"))
            }.onFailure { err ->
                emitMessage(err.message ?: AppLocalization.tr("تعذر إزالة الجهاز", "Failed to remove device"))
            }
        }
    }

    fun checkForAppUpdate(manual: Boolean = true) {
        if (_appUpdateState.value.isChecking || _appUpdateState.value.isDownloading) return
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
                _appUpdateState.value = _appUpdateState.value.copy(
                    isChecking = false,
                    availableUpdate = found,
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
                }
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
                _appUpdateState.value = _appUpdateState.value.copy(
                    isChecking = false,
                    availableUpdate = null,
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

        val existingPath = state.downloadedApkPath
        if (!existingPath.isNullOrBlank()) {
            val existingFile = File(existingPath)
            if (existingFile.exists() && existingFile.length() > 50_000L) {
                handleApkInstallResult(AppUpdateManager.installApk(ctx, existingFile))
                return
            }
        }

        val update = state.availableUpdate ?: return
        viewModelScope.launch {
            _appUpdateState.value = _appUpdateState.value.copy(
                isDownloading = true,
                downloadProgress = 0,
                statusMessage = AppLocalization.tr("جاري تحميل التحديث...", "Downloading update...")
            )
            val downloadRes = AppUpdateManager.downloadApk(ctx, update.apkUrl) { pct ->
                _appUpdateState.value = _appUpdateState.value.copy(downloadProgress = pct)
            }
            downloadRes.onSuccess { apkFile ->
                _appUpdateState.value = _appUpdateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 100,
                    downloadedApkPath = apkFile.absolutePath,
                    statusMessage = AppLocalization.tr("اكتمل التحميل؛ جاري فتح التثبيت...", "Download complete; opening installer...")
                )
                handleApkInstallResult(AppUpdateManager.installApk(ctx, apkFile))
            }.onFailure { err ->
                _appUpdateState.value = _appUpdateState.value.copy(
                    isDownloading = false,
                    downloadProgress = 0,
                    statusMessage = AppLocalization.tr(
                        "تعذر تحميل التحديث: ${err.localizedMessage ?: "تحقق من الإنترنت"}",
                        "Failed to download update: ${err.localizedMessage ?: "Check connection"}"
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

    private fun handleApkInstallResult(result: ApkInstallResult) {
        when (result) {
            ApkInstallResult.LAUNCHED -> emitMessage(
                AppLocalization.tr("تم فتح شاشة تثبيت التحديث ✓", "Opened update installer ✓")
            )
            ApkInstallResult.NEEDS_INSTALL_PERMISSION -> emitMessage(
                AppLocalization.tr(
                    "فعّل «السماح بتثبيت التطبيقات من هذا المصدر» ثم اضغط تثبيت مجدداً",
                    "Enable 'Install unknown apps' for this app, then tap Install again"
                )
            )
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
        val cleanUrl = apkUrl.trim()
        if (!AppUpdateManager.isValidApkDownloadUrl(cleanUrl)) {
            emitMessage(AppLocalization.tr("يرجى إدخال رابط HTTPS صحيح لملف الـ APK", "Please enter a valid HTTPS APK URL"))
            return
        }
        val safeCode = versionCode.coerceAtLeast(BuildConfig.VERSION_CODE + 1)
        val cleanName = versionName.trim().ifBlank { "v$safeCode" }
        val cleanNotes = notes.trim().take(800)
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
                _appUpdateState.value = _appUpdateState.value.copy(
                    availableUpdate = AppUpdateInfo(
                        versionCode = safeCode,
                        versionName = cleanName,
                        apkUrl = cleanUrl,
                        releaseNotes = cleanNotes,
                        publishedAtMillis = System.currentTimeMillis(),
                        source = "studio_owner"
                    )
                )
                emitMessage(
                    AppLocalization.tr(
                        "تم نشر التحديث الموحّد ($cleanName) لجميع الأجهزة المتصلة ✓",
                        "Unified update ($cleanName) broadcast to all connected devices ✓"
                    )
                )
                onDone()
            }.onFailure { err ->
                emitMessage(
                    err.message ?: AppLocalization.tr(
                        "تعذر نشر التحديث؛ تأكد من نشر قواعد firestore.rules المحدثة",
                        "Failed to broadcast update; ensure updated firestore.rules are deployed"
                    )
                )
            }
        }
    }

    private companion object {
        const val TAG = "StudioViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val AUTO_SHEET_SYNC_INTERVAL_MS = 15L * 60L * 1000L
        const val REOPENED_PREFS_NAME = "studio_reopened_bookings_prefs"
        const val REOPENED_KEY_PREFIX = "reopened_"
    }
}
