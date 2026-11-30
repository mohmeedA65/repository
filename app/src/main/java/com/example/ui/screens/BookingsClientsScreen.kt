package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.BookingStatus
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.ui.BookingFilter
import com.example.ui.BookingListLogic
import com.example.ui.components.BookingListCard
import com.example.ui.components.CalendarZoomMode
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
    onCreateBooking: () -> Unit,
    onCreateBookingForDate: (Long) -> Unit = { onCreateBooking() },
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

    LaunchedEffect(requestedViewMode) {
        if (requestedViewMode != null) {
            viewMode = requestedViewMode
            onConsumeRequestedViewMode()
        }
    }

    val todayStartMillis = remember(clockMillis) {
        BookingAutoLifecycleLogic.startOfTodayMillis(clockMillis)
    }
    val calendarBookings = remember(bookings, calendarConfirmedOnly, viewMode) {
        if (viewMode != BookingsViewMode.CALENDAR) {
            emptyList()
        } else if (calendarConfirmedOnly) {
            bookings.filter { it.statusEnum() == BookingStatus.CONFIRMED }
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
                monthFilter = monthPair
            )
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefreshFromSheet,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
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
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BookingsViewMode.entries.forEach { mode ->
                                val selected = viewMode == mode
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) studioTheme.accent else Color.Transparent)
                                        .clickable { viewMode = mode }
                                        .testTag("bookings_mode_${mode.name.lowercase()}"),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (mode == BookingsViewMode.CALENDAR) {
                                            Icons.Outlined.CalendarMonth
                                        } else {
                                            Icons.Outlined.FormatListBulleted
                                        },
                                        contentDescription = null,
                                        tint = if (selected) studioTheme.onAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = mode.displayLabel(appLanguage),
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
            }

            // Loading / Error States
            when (bookingsState) {
                is UiState.Loading -> {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = studioTheme.accent)
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = bookingsState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp)
                            )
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
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("bookings_search_input")
                                )

                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(
                                        items = BookingFilter.entries,
                                        key = { it.name },
                                        contentType = { "filter_chip" }
                                    ) { filter ->
                                        FilterChip(
                                            selected = selectedFilter == filter,
                                            onClick = { onFilterChange(filter) },
                                            label = { Text(filter.displayLabel(appLanguage)) },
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
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                                            contentDescription = null,
                                            tint = studioTheme.accent,
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Text(
                                            text = when {
                                                bookings.isEmpty() -> tr("لا توجد حجوزات مسجلة بعد", "No bookings recorded yet")
                                                selectedFilter == BookingFilter.CONFIRMED && searchQuery.isBlank() ->
                                                    tr("لا توجد حجوزات مؤكدة حالياً", "No confirmed bookings right now")
                                                else -> tr("لا توجد نتائج مطابقة للبحث", "No matching bookings found")
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (selectedFilter == BookingFilter.CONFIRMED && bookings.isNotEmpty() && searchQuery.isBlank()) {
                                            OutlinedButton(
                                                onClick = { onFilterChange(BookingFilter.ALL) },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(tr("عرض جميع الحجوزات (${bookings.size})", "Show All Bookings (${bookings.size})"))
                                            }
                                        }
                                        if (filterListByCalendarMonth) {
                                            OutlinedButton(
                                                onClick = { filterListByCalendarMonth = false },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text(tr("عرض جميع الشهور", "Show All Months"))
                                            }
                                        }
                                        Button(
                                            onClick = onCreateBooking,
                                            shape = RoundedCornerShape(14.dp),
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
