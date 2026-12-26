package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.BookingStatus
import com.example.data.PendingDeliveries
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.ui.BookingFilter
import com.example.ui.BookingListLogic
import com.example.ui.BookingSearchIndex
import com.example.ui.components.BookingListCard
import com.example.ui.components.CalendarZoomMode
import com.example.ui.components.StudioEmptyStateCard
import com.example.ui.components.StudioLoadingSkeleton
import com.example.ui.components.StudioSegmentOption
import com.example.ui.components.StudioSegmentedControl
import com.example.ui.components.bookingCalendarItems
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme
import java.util.Calendar

enum class BookingsViewMode(val arabicLabel: String, val englishLabel: String) {
    CALENDAR("التقويم", "Calendar"),
    LIST("القائمة والبحث", "List & Search");

    fun displayLabel(language: AppLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingsClientsScreen(
    bookingsState: UiState<List<Booking>>,
    profile: StudioProfile,
    searchQuery: String,
    selectedFilter: BookingFilter,
    clockMillis: Long = System.currentTimeMillis(),
    isRefreshing: Boolean = false,
    requestedViewMode: BookingsViewMode? = null,
    onConsumeRequestedViewMode: () -> Unit = {},
    onRefreshFromSheet: () -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onFilterChange: (BookingFilter) -> Unit,
    onBookingClick: (String) -> Unit,
    onRetry: () -> Unit = {},
    onCreateBooking: () -> Unit,
    onCreateBookingForDate: (Long) -> Unit = { onCreateBooking() },
    onViewModeChanged: (BookingsViewMode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val appLanguage = LocalAppLanguage.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val studioTheme = LocalStudioTheme.current
    val bookings = (bookingsState as? UiState.Success)?.data.orEmpty()
    val confirmedCount = remember(bookings) { bookings.count { it.statusEnum() == BookingStatus.CONFIRMED } }

    val todayCal = remember(clockMillis) {
        Calendar.getInstance().apply { timeInMillis = clockMillis }
    }
    var viewMode by rememberSaveable { mutableStateOf(BookingsViewMode.CALENDAR) }
    var zoomMode by rememberSaveable { mutableStateOf(CalendarZoomMode.MONTHLY) }
    var displayedYear by rememberSaveable { mutableIntStateOf(todayCal.get(Calendar.YEAR)) }
    var displayedMonth by rememberSaveable { mutableIntStateOf(todayCal.get(Calendar.MONTH)) }
    var selectedDay by rememberSaveable { mutableIntStateOf(todayCal.get(Calendar.DAY_OF_MONTH)) }
    var filterListByCalendarMonth by rememberSaveable { mutableStateOf(false) }
    var calendarConfirmedOnly by rememberSaveable { mutableStateOf(false) }
    val calendarListState = rememberLazyListState()
    val bookingsListState = rememberLazyListState()

    LaunchedEffect(requestedViewMode) {
        if (requestedViewMode != null) {
            viewMode = requestedViewMode
            onConsumeRequestedViewMode()
        }
    }

    LaunchedEffect(viewMode) {
        onViewModeChanged(viewMode)
    }

    val todayStartMillis = remember(clockMillis) {
        BookingAutoLifecycleLogic.startOfTodayMillis(clockMillis)
    }
    val smartFilterOrder = remember {
        listOf(
            BookingFilter.ALL,
            BookingFilter.UPCOMING,
            BookingFilter.BALANCE_DUE,
            BookingFilter.TO_DELIVER,
            BookingFilter.CONFIRMED,
            BookingFilter.PENDING,
            BookingFilter.IN_PROGRESS,
            BookingFilter.COMPLETED,
            BookingFilter.CANCELLED
        )
    }
    val filterCounts = remember(bookings, viewMode, todayStartMillis, filterListByCalendarMonth, displayedYear, displayedMonth) {
        if (viewMode != BookingsViewMode.LIST) {
            emptyMap()
        } else {
            val cal = if (filterListByCalendarMonth) Calendar.getInstance() else null
            val deliveries = PendingDeliveries(todayStartMillis)
            var totalCount = 0
            var confirmed = 0
            var upcoming = 0
            var pending = 0
            var inProgress = 0
            var balanceDue = 0
            var toDeliver = 0
            var completed = 0
            var cancelled = 0
            for (booking in bookings) {
                if (cal != null) {
                    if (booking.sessionDateMillis <= 0L) continue
                    cal.timeInMillis = booking.sessionDateMillis
                    if (cal.get(Calendar.YEAR) != displayedYear || cal.get(Calendar.MONTH) != displayedMonth) continue
                }
                totalCount++
                val status = booking.statusEnum()
                when (status) {
                    BookingStatus.CONFIRMED -> confirmed++
                    BookingStatus.PENDING -> pending++
                    BookingStatus.IN_PROGRESS -> inProgress++
                    BookingStatus.COMPLETED -> completed++
                    BookingStatus.CANCELLED -> cancelled++
                }
                if (status.isEditable && booking.sessionDateMillis >= todayStartMillis) {
                    upcoming++
                }
                if (status != BookingStatus.CANCELLED && booking.remainingAmount() > 0.0) {
                    balanceDue++
                }
                if (deliveries.isPending(booking)) toDeliver++
            }
            mapOf(
                BookingFilter.ALL to totalCount,
                BookingFilter.CONFIRMED to confirmed,
                BookingFilter.UPCOMING to upcoming,
                BookingFilter.PENDING to pending,
                BookingFilter.IN_PROGRESS to inProgress,
                BookingFilter.BALANCE_DUE to balanceDue,
                BookingFilter.TO_DELIVER to toDeliver,
                BookingFilter.COMPLETED to completed,
                BookingFilter.CANCELLED to cancelled
            )
        }
    }
    val calendarBookings = remember(bookings, calendarConfirmedOnly, viewMode) {
        if (viewMode != BookingsViewMode.CALENDAR) {
            emptyList()
        } else if (calendarConfirmedOnly) {
            bookings.filter {
                val st = it.statusEnum()
                st == BookingStatus.CONFIRMED || st == BookingStatus.IN_PROGRESS
            }
        } else {
            bookings
        }
    }
    val monthCalendarData = remember(calendarBookings, displayedYear, displayedMonth, todayStartMillis, viewMode, zoomMode, appLanguage) {
        if (viewMode == BookingsViewMode.CALENDAR && zoomMode == CalendarZoomMode.MONTHLY) {
            BookingCalendarLogic.buildMonthGrid(
                year = displayedYear,
                monthZeroBased = displayedMonth,
                bookings = calendarBookings,
                todayMillis = todayStartMillis
            )
        } else {
            null
        }
    }
    val yearCalendarSummary = remember(calendarBookings, displayedYear, viewMode, zoomMode, appLanguage) {
        if (viewMode == BookingsViewMode.CALENDAR && zoomMode == CalendarZoomMode.YEARLY) {
            BookingCalendarLogic.buildYearlySummary(displayedYear, calendarBookings)
        } else {
            null
        }
    }
    val searchIndex = remember(bookings) { BookingSearchIndex(bookings) }
    val filteredBookings = remember(bookings, viewMode, searchQuery, selectedFilter, filterListByCalendarMonth, displayedYear, displayedMonth, todayStartMillis) {
        if (viewMode != BookingsViewMode.LIST) {
            emptyList()
        } else {
            val monthPair = if (filterListByCalendarMonth) displayedYear to displayedMonth else null
            BookingListLogic.filterAndSort(
                bookings = bookings,
                searchQuery = searchQuery,
                selectedFilter = selectedFilter,
                nowMillis = clockMillis,
                monthFilter = monthPair,
                searchIndex = searchIndex
            )
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshFromSheet,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = if (viewMode == BookingsViewMode.CALENDAR) calendarListState else bookingsListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Top Segmented Mode Toggle (Calendar vs List & Search)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = tr("الحجوزات والتقويم", "Bookings & Calendar"),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = tr(
                                    "$confirmedCount مؤكد من إجمالي ${bookings.size} حجز",
                                    "$confirmedCount confirmed of ${bookings.size} bookings"
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (profile.googleSheetsUrl.isNotBlank()) {
                            IconButton(
                                onClick = onRefreshFromSheet,
                                enabled = !isRefreshing,
                                modifier = Modifier.size(48.dp).testTag("bookings_refresh_sheets_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudSync,
                                    contentDescription = tr("مزامنة Google Sheets", "Sync Google Sheets"),
                                    tint = studioTheme.accent
                                )
                            }
                        }
                    }

                    // Clean 2-Option Segmented Toggle: التقويم | القائمة والبحث
                    StudioSegmentedControl(
                        options = BookingsViewMode.entries.map { mode ->
                            StudioSegmentOption(
                                value = mode,
                                label = mode.displayLabel(appLanguage),
                                icon = if (mode == BookingsViewMode.CALENDAR) {
                                    Icons.Outlined.CalendarMonth
                                } else {
                                    Icons.AutoMirrored.Outlined.FormatListBulleted
                                },
                                tag = "bookings_mode_${mode.name.lowercase()}"
                            )
                        },
                        selectedValue = viewMode,
                        onSelect = { viewMode = it }
                    )
                }
            }

            // Loading / Error States
            when (bookingsState) {
                is UiState.Loading -> {
                    item {
                        StudioLoadingSkeleton(cardCount = 4)
                    }
                }

                is UiState.Error -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = bookingsState.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                OutlinedButton(
                                    onClick = onRetry,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("bookings_retry_button")
                                ) {
                                    Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(tr("إعادة المحاولة", "Retry"))
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (viewMode == BookingsViewMode.CALENDAR) {
                        bookingCalendarItems(
                            displayedYear = displayedYear,
                            displayedMonthZeroBased = displayedMonth,
                            selectedDayOfMonth = selectedDay,
                            zoomMode = zoomMode,
                            monthData = monthCalendarData,
                            yearSummary = yearCalendarSummary,
                            allBookings = bookings,
                            currency = currency,
                            profile = profile,
                            confirmedOnly = calendarConfirmedOnly,
                            onToggleConfirmedOnly = { calendarConfirmedOnly = !calendarConfirmedOnly },
                            onZoomModeChange = { zoomMode = it },
                            onMonthChange = { newYear, newMonth ->
                                displayedYear = newYear
                                displayedMonth = newMonth
                                val maxDays = BookingCalendarLogic.daysInMonth(newYear, newMonth)
                                if (selectedDay > maxDays) selectedDay = maxDays
                            },
                            onDaySelect = { day -> selectedDay = day },
                            onJumpToToday = {
                                val now = Calendar.getInstance()
                                displayedYear = now.get(Calendar.YEAR)
                                displayedMonth = now.get(Calendar.MONTH)
                                selectedDay = now.get(Calendar.DAY_OF_MONTH)
                                zoomMode = CalendarZoomMode.MONTHLY
                            },
                            onBookingClick = onBookingClick,
                            onCreateBookingForDate = onCreateBookingForDate
                        )
                    } else {
                        // Search & Filter Controls
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    placeholder = {
                                        Text(
                                            tr(
                                                "ابحث بالاسم، الهاتف، رقم الإيصال، أو المكان...",
                                                "Search by name, phone, receipt #, or venue..."
                                            )
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    trailingIcon = {
                                        if (searchQuery.isNotEmpty()) {
                                            IconButton(onClick = { onSearchQueryChange("") }) {
                                                Icon(Icons.Filled.Clear, contentDescription = tr("مسح البحث", "Clear search"))
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("bookings_search_input")
                                )

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(
                                        items = smartFilterOrder,
                                        key = { it.name },
                                        contentType = { "filter_chip" }
                                    ) { filter ->
                                        val count = filterCounts[filter] ?: 0
                                        val baseLabel = filter.displayLabel(appLanguage)
                                        val chipLabel = if (count > 0 || filter == BookingFilter.ALL) {
                                            "$baseLabel ($count)"
                                        } else {
                                            baseLabel
                                        }
                                        FilterChip(
                                            selected = selectedFilter == filter,
                                            onClick = { onFilterChange(filter) },
                                            label = { Text(chipLabel) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = studioTheme.accent,
                                                selectedLabelColor = studioTheme.onAccent
                                            ),
                                            modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                                        )
                                    }
                                    item {
                                        FilterChip(
                                            selected = filterListByCalendarMonth,
                                            onClick = { filterListByCalendarMonth = !filterListByCalendarMonth },
                                            label = {
                                                Text(
                                                    "${BookingCalendarLogic.monthName(displayedMonth)} $displayedYear"
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = studioTheme.accent.copy(alpha = 0.22f),
                                                selectedLabelColor = MaterialTheme.colorScheme.onSurface
                                            ),
                                            modifier = Modifier.testTag("filter_chip_calendar_month")
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredBookings.isEmpty()) {
                            item {
                                StudioEmptyStateCard(
                                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                    title = when {
                                        bookings.isEmpty() -> tr("لا توجد حجوزات مسجلة بعد", "No bookings recorded yet")
                                        selectedFilter == BookingFilter.CONFIRMED && searchQuery.isBlank() ->
                                            tr("لا توجد حجوزات مؤكدة حالياً", "No confirmed bookings right now")
                                        else -> tr("لا توجد نتائج مطابقة للبحث", "No matching bookings found")
                                    },
                                    subtitle = if (bookings.isEmpty()) {
                                        tr(
                                            "ابدأ بتسجيل أول حجز وسيتم إصدار الإيصال وتحديث التقويم تلقائياً.",
                                            "Create your first booking to generate receipts and populate your schedule."
                                        )
                                    } else {
                                        tr(
                                            "جرّب تغيير الفلتر أو مسح كلمة البحث، أو أضف حجزاً جديداً مباشرة.",
                                            "Try adjusting your filter or search query, or add a new booking."
                                        )
                                    },
                                    actionContent = {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (searchQuery.isNotBlank()) {
                                                OutlinedButton(
                                                    onClick = { onSearchQueryChange("") },
                                                    shape = RoundedCornerShape(14.dp)
                                                ) {
                                                    Text(tr("مسح البحث", "Clear Search"))
                                                }
                                            }
                                            if (selectedFilter != BookingFilter.ALL && bookings.isNotEmpty()) {
                                                OutlinedButton(
                                                    onClick = { onFilterChange(BookingFilter.ALL) },
                                                    shape = RoundedCornerShape(14.dp)
                                                ) {
                                                    Text(tr("عرض جميع الحجوزات (${bookings.size})", "Show All Bookings (${bookings.size})"))
                                                }
                                            }
                                            if (filterListByCalendarMonth) {
                                                OutlinedButton(
                                                    onClick = { filterListByCalendarMonth = false },
                                                    shape = RoundedCornerShape(14.dp)
                                                ) {
                                                    Text(tr("عرض جميع الشهور", "Show All Months"))
                                                }
                                            }
                                            Button(
                                                onClick = onCreateBooking,
                                                shape = RoundedCornerShape(16.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = studioTheme.accent,
                                                    contentColor = studioTheme.onAccent
                                                )
                                            ) {
                                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(tr("إنشاء حجز جديد", "Create New Booking"), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                )
                            }
                        } else {
                            items(
                                items = filteredBookings,
                                key = { it.id.ifBlank { it.receiptNumber } },
                                contentType = { "booking_card" }
                            ) { booking ->
                                BookingListCard(
                                    booking = booking,
                                    currency = currency,
                                    onClick = { onBookingClick(booking.id) },
                                    modifier = Modifier.testTag("booking_list_item_${booking.id}")
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
