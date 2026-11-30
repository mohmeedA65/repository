package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.BookingConflictDetector
import com.example.data.BookingStatus
import com.example.data.CalendarDayCell
import com.example.data.MonthCalendarData
import com.example.data.MonthOverviewTile
import com.example.data.StudioProfile
import com.example.data.YearCalendarSummary
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedCurrency
import com.example.ui.i18n.tr
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioDarkAmber
import com.example.ui.theme.StudioDarkEmerald

enum class CalendarZoomMode(val arabicLabel: String, val englishLabel: String) {
    MONTHLY("شهري", "Monthly"),
    YEARLY("سنوي", "Yearly");

    fun displayLabel(language: AppLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel
}

private val CalendarDayCellShape = RoundedCornerShape(12.dp)
private val CalendarPillShape = RoundedCornerShape(999.dp)

fun LazyListScope.bookingCalendarItems(
    displayedYear: Int,
    displayedMonthZeroBased: Int,
    selectedDayOfMonth: Int,
    zoomMode: CalendarZoomMode,
    monthData: MonthCalendarData?,
    yearSummary: YearCalendarSummary?,
    currency: String,
    profile: StudioProfile,
    confirmedOnly: Boolean,
    onToggleConfirmedOnly: (() -> Unit)?,
    onZoomModeChange: (CalendarZoomMode) -> Unit,
    onMonthChange: (year: Int, monthZeroBased: Int) -> Unit,
    onDaySelect: (dayOfMonth: Int) -> Unit,
    onJumpToToday: () -> Unit,
    onBookingClick: (String) -> Unit,
    onCreateBookingForDate: (Long) -> Unit
) {
    item(key = "cal_toolbar", contentType = "cal_toolbar") {
        CalendarToolbar(
            displayedYear = displayedYear,
            displayedMonthZeroBased = displayedMonthZeroBased,
            zoomMode = zoomMode,
            confirmedOnly = confirmedOnly,
            onToggleConfirmedOnly = onToggleConfirmedOnly,
            onZoomModeChange = onZoomModeChange,
            onPrev = {
                if (zoomMode == CalendarZoomMode.MONTHLY) {
                    if (displayedMonthZeroBased == 0) {
                        onMonthChange(displayedYear - 1, 11)
                    } else {
                        onMonthChange(displayedYear, displayedMonthZeroBased - 1)
                    }
                } else {
                    onMonthChange(displayedYear - 1, displayedMonthZeroBased)
                }
            },
            onNext = {
                if (zoomMode == CalendarZoomMode.MONTHLY) {
                    if (displayedMonthZeroBased == 11) {
                        onMonthChange(displayedYear + 1, 0)
                    } else {
                        onMonthChange(displayedYear, displayedMonthZeroBased + 1)
                    }
                } else {
                    onMonthChange(displayedYear + 1, displayedMonthZeroBased)
                }
            },
            onJumpToToday = onJumpToToday
        )
    }

    if (zoomMode == CalendarZoomMode.MONTHLY && monthData != null) {
        item(key = "cal_kpis", contentType = "cal_kpis") {
            MonthKpisStrip(
                monthData = monthData,
                currency = currency
            )
        }
        item(key = "cal_grid", contentType = "cal_grid") {
            MonthlyGridCard(
                monthData = monthData,
                selectedDayOfMonth = selectedDayOfMonth.coerceIn(1, monthData.days.size),
                onDaySelect = onDaySelect
            )
        }
        item(key = "cal_day_details", contentType = "cal_day_details") {
            val selectedCell = monthData.days.getOrNull(selectedDayOfMonth - 1) ?: monthData.days.first()
            SelectedDayDetailsCard(
                dayCell = selectedCell,
                currency = currency,
                profile = profile,
                confirmedOnly = confirmedOnly,
                onBookingClick = onBookingClick,
                onCreateBookingForDate = onCreateBookingForDate
            )
        }
    } else if (yearSummary != null) {
        item(key = "cal_yearly", contentType = "cal_yearly") {
            YearlyOverviewSection(
                summary = yearSummary,
                currency = currency,
                currentMonthZeroBased = displayedMonthZeroBased,
                onSelectMonth = { targetMonth ->
                    onMonthChange(displayedYear, targetMonth)
                    onZoomModeChange(CalendarZoomMode.MONTHLY)
                }
            )
        }
    }
}

@Composable
fun BookingCalendarSection(
    bookings: List<Booking>,
    currency: String,
    displayedYear: Int,
    displayedMonthZeroBased: Int,
    selectedDayOfMonth: Int,
    zoomMode: CalendarZoomMode,
    clockMillis: Long = System.currentTimeMillis(),
    profile: StudioProfile = StudioProfile(),
    confirmedOnly: Boolean = false,
    onToggleConfirmedOnly: (() -> Unit)? = null,
    onZoomModeChange: (CalendarZoomMode) -> Unit,
    onMonthChange: (year: Int, monthZeroBased: Int) -> Unit,
    onDaySelect: (dayOfMonth: Int) -> Unit,
    onJumpToToday: () -> Unit,
    onBookingClick: (String) -> Unit,
    onCreateBookingForDate: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val calendarBookings = remember(bookings, confirmedOnly) {
        if (confirmedOnly) bookings.filter { it.statusEnum() == BookingStatus.CONFIRMED } else bookings
    }
    val todayStart = remember(clockMillis) { BookingAutoLifecycleLogic.startOfTodayMillis(clockMillis) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Calendar Navigation, Zoom & Filter Toolbar
        CalendarToolbar(
            displayedYear = displayedYear,
            displayedMonthZeroBased = displayedMonthZeroBased,
            zoomMode = zoomMode,
            confirmedOnly = confirmedOnly,
            onToggleConfirmedOnly = onToggleConfirmedOnly,
            onZoomModeChange = onZoomModeChange,
            onPrev = {
                if (zoomMode == CalendarZoomMode.MONTHLY) {
                    if (displayedMonthZeroBased == 0) {
                        onMonthChange(displayedYear - 1, 11)
                    } else {
                        onMonthChange(displayedYear, displayedMonthZeroBased - 1)
                    }
                } else {
                    onMonthChange(displayedYear - 1, displayedMonthZeroBased)
                }
            },
            onNext = {
                if (zoomMode == CalendarZoomMode.MONTHLY) {
                    if (displayedMonthZeroBased == 11) {
                        onMonthChange(displayedYear + 1, 0)
                    } else {
                        onMonthChange(displayedYear, displayedMonthZeroBased + 1)
                    }
                } else {
                    onMonthChange(displayedYear + 1, displayedMonthZeroBased)
                }
            },
            onJumpToToday = onJumpToToday
        )

        if (zoomMode == CalendarZoomMode.MONTHLY) {
            val monthData = remember(calendarBookings, displayedYear, displayedMonthZeroBased, todayStart) {
                BookingCalendarLogic.buildMonthGrid(
                    year = displayedYear,
                    monthZeroBased = displayedMonthZeroBased,
                    bookings = calendarBookings,
                    todayMillis = todayStart
                )
            }

            // Month KPIs Strip
            MonthKpisStrip(
                monthData = monthData,
                currency = currency
            )

            // RTL Saturday -> Friday Monthly Grid
            MonthlyGridCard(
                monthData = monthData,
                selectedDayOfMonth = selectedDayOfMonth.coerceIn(1, monthData.days.size),
                onDaySelect = onDaySelect
            )

            // Professional Selected Day Details Timeline
            val selectedCell = monthData.days.getOrNull(selectedDayOfMonth - 1) ?: monthData.days.first()
            SelectedDayDetailsCard(
                dayCell = selectedCell,
                currency = currency,
                profile = profile,
                confirmedOnly = confirmedOnly,
                onBookingClick = onBookingClick,
                onCreateBookingForDate = onCreateBookingForDate
            )
        } else {
            val yearSummary = remember(calendarBookings, displayedYear) {
                BookingCalendarLogic.buildYearlySummary(displayedYear, calendarBookings)
            }

            // Yearly Summary + 12-Month Grid
            YearlyOverviewSection(
                summary = yearSummary,
                currency = currency,
                currentMonthZeroBased = displayedMonthZeroBased,
                onSelectMonth = { targetMonth ->
                    onMonthChange(displayedYear, targetMonth)
                    onZoomModeChange(CalendarZoomMode.MONTHLY)
                }
            )
        }
    }
}

@Composable
private fun CalendarToolbar(
    displayedYear: Int,
    displayedMonthZeroBased: Int,
    zoomMode: CalendarZoomMode,
    confirmedOnly: Boolean,
    onToggleConfirmedOnly: (() -> Unit)?,
    onZoomModeChange: (CalendarZoomMode) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onJumpToToday: () -> Unit
) {
    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onPrev,
                    modifier = Modifier.size(48.dp).testTag("calendar_prev_button")
                ) {
                    Icon(
                        imageVector = if (appLanguage.isEnglish) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight,
                        contentDescription = if (zoomMode == CalendarZoomMode.MONTHLY) {
                            tr("الشهر السابق", "Previous Month")
                        } else {
                            tr("السنة السابقة", "Previous Year")
                        },
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = zoomMode == CalendarZoomMode.MONTHLY) {
                            onZoomModeChange(CalendarZoomMode.YEARLY)
                        }
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("calendar_title_zoom_toggle")
                ) {
                    Text(
                        text = if (zoomMode == CalendarZoomMode.MONTHLY) {
                            "${BookingCalendarLogic.monthName(displayedMonthZeroBased)} $displayedYear"
                        } else {
                            tr("سنة $displayedYear", "Year $displayedYear")
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (zoomMode == CalendarZoomMode.MONTHLY) {
                            tr("اضغط للعرض السنوي", "Tap for yearly overview")
                        } else {
                            tr("نظرة شاملة لـ 12 شهراً", "12-month overview")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onNext,
                    modifier = Modifier.size(48.dp).testTag("calendar_next_button")
                ) {
                    Icon(
                        imageVector = if (appLanguage.isEnglish) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                        contentDescription = if (zoomMode == CalendarZoomMode.MONTHLY) {
                            tr("الشهر التالي", "Next Month")
                        } else {
                            tr("السنة التالية", "Next Year")
                        },
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Monthly / Yearly toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        CalendarZoomMode.entries.forEach { mode ->
                            val selected = zoomMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) studioTheme.accent else Color.Transparent)
                                    .clickable { onZoomModeChange(mode) }
                                    .testTag("calendar_zoom_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.displayLabel(appLanguage),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) studioTheme.onAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (onToggleConfirmedOnly != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (confirmedOnly) studioTheme.accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (confirmedOnly) studioTheme.accent else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onToggleConfirmedOnly)
                            .testTag("calendar_confirmed_only_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = tr("المؤكدة فقط", "Confirmed Only"),
                                tint = if (confirmedOnly) studioTheme.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = tr("المؤكدة", "Confirmed"),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (confirmedOnly) FontWeight.Bold else FontWeight.Medium,
                                color = if (confirmedOnly) studioTheme.accent else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = studioTheme.accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onJumpToToday)
                        .testTag("calendar_today_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Today,
                            contentDescription = tr("اليوم", "Today"),
                            tint = studioTheme.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = tr("اليوم", "Today"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthKpisStrip(
    monthData: MonthCalendarData,
    currency: String
) {
    val kpis = monthData.kpis
    val displayCurrency = localizedCurrency(currency)
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val accent = LocalStudioTheme.current.accent

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CalendarKpiTile(
            label = tr("حجوزات الشهر", "Month Bookings"),
            value = "${kpis.activeBookingsCount}",
            sublabel = tr(
                "${kpis.uniqueBookedDays}/${kpis.totalDaysInMonth} يوم محجوز",
                "${kpis.uniqueBookedDays}/${kpis.totalDaysInMonth} days booked"
            ),
            accent = accent,
            modifier = Modifier.weight(1f)
        )
        CalendarKpiTile(
            label = tr("إيراد الشهر", "Month Revenue"),
            value = BookingCalendarLogic.formatCompactAmount(kpis.revenue),
            sublabel = displayCurrency,
            accent = emerald,
            modifier = Modifier.weight(1f)
        )
        CalendarKpiTile(
            label = tr("المتبقي", "Balance Due"),
            value = BookingCalendarLogic.formatCompactAmount(kpis.remaining),
            sublabel = if (kpis.remaining > 0.0) displayCurrency else tr("مسدد ✓", "Settled ✓"),
            accent = if (kpis.remaining > 0.0) amber else emerald,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CalendarKpiTile(
    label: String,
    value: String,
    sublabel: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = accent,
                maxLines = 1
            )
            Text(
                text = sublabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MonthlyGridCard(
    monthData: MonthCalendarData,
    selectedDayOfMonth: Int,
    onDaySelect: (Int) -> Unit
) {
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val indigo = semanticIndigoColor()
    val studioTheme = LocalStudioTheme.current

    // Build flat list of nullable cells (leading blanks + days + trailing blanks to complete rows of 7)
    val paddedCells: List<CalendarDayCell?> = remember(monthData) {
        val list = mutableListOf<CalendarDayCell?>()
        repeat(monthData.leadingBlanks) { list.add(null) }
        list.addAll(monthData.days)
        while (list.size % 7 != 0) list.add(null)
        list
    }
    val weeks = remember(paddedCells) { paddedCells.chunked(7) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Weekday headers (Saturday -> Friday)
            val weekdays = BookingCalendarLogic.weekdaysSatFirst()
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdays.forEachIndexed { idx, dayName ->
                    val isWeekend = idx == 0 || idx == 6
                    Text(
                        text = dayName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isWeekend) studioTheme.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            weeks.forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    week.forEachIndexed { colIdx, cell ->
                        if (cell == null) {
                            Spacer(modifier = Modifier.weight(1f).height(50.dp))
                        } else {
                            CalendarDayCellTile(
                                cell = cell,
                                isSelected = cell.dayOfMonth == selectedDayOfMonth,
                                isWeekendCol = colIdx == 0 || colIdx == 6,
                                accent = studioTheme.accent,
                                onAccent = studioTheme.onAccent,
                                emerald = emerald,
                                amber = amber,
                                indigo = indigo,
                                onDaySelect = onDaySelect,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Legend row
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LegendDot(tr("مؤكد", "Confirmed"), emerald)
                LegendDot(tr("عربون", "Pending"), amber)
                LegendDot(tr("مكتمل", "Completed"), indigo)
            }
        }
    }
}

@Composable
private fun CalendarDayCellTile(
    cell: CalendarDayCell,
    isSelected: Boolean,
    isWeekendCol: Boolean,
    accent: Color,
    onAccent: Color,
    emerald: Color,
    amber: Color,
    indigo: Color,
    onDaySelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasActive = cell.activeBookingsCount > 0
    val bgColor = when {
        isSelected -> accent
        hasActive -> accent.copy(alpha = 0.14f)
        isWeekendCol -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        else -> Color.Transparent
    }
    val borderColor = when {
        isSelected -> accent
        cell.isToday -> accent
        hasActive -> accent.copy(alpha = 0.38f)
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> onAccent
        cell.isToday -> accent
        else -> MaterialTheme.colorScheme.onSurface
    }
    val onSelectThisDay = remember(cell.dayOfMonth, onDaySelect) {
        { onDaySelect(cell.dayOfMonth) }
    }

    Box(
        modifier = modifier
            .height(50.dp)
            .clip(CalendarDayCellShape)
            .background(bgColor)
            .then(
                if (borderColor != Color.Transparent) {
                    Modifier.border(
                        width = if (cell.isToday || isSelected) 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = CalendarDayCellShape
                    )
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onSelectThisDay)
            .testTag("calendar_day_${cell.dayOfMonth}"),
        contentAlignment = Alignment.Center
    ) {
        if (cell.activeBookingsCount > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .clip(CalendarPillShape)
                    .background(if (isSelected) onAccent.copy(alpha = 0.18f) else accent.copy(alpha = 0.2f))
                    .padding(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text(
                    text = "${cell.activeBookingsCount}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    color = if (isSelected) onAccent else accent
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = cell.dayOfMonth.toString(),
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = if (isSelected || cell.isToday || hasActive) FontWeight.Bold else FontWeight.Medium,
                fontSize = 13.sp,
                color = textColor
            )
            if (hasActive) {
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (cell.hasConfirmed) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) onAccent else emerald)
                        )
                    }
                    if (cell.hasPending) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) onAccent else amber)
                        )
                    }
                    if (cell.hasCompleted) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) onAccent else indigo)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SelectedDayDetailsCard(
    dayCell: CalendarDayCell,
    currency: String,
    profile: StudioProfile,
    confirmedOnly: Boolean,
    onBookingClick: (String) -> Unit,
    onCreateBookingForDate: (Long) -> Unit
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val crimson = semanticCrimsonColor()
    val emerald = semanticEmeraldColor()
    val studioTheme = LocalStudioTheme.current
    var phonePickerRequest by remember { mutableStateOf<PhonePickerRequest?>(null) }
    val formattedDate = remember(dayCell.startOfDayMillis, appLanguage) {
        ReceiptGenerator.formatSessionDate(dayCell.startOfDayMillis)
    }
    val visibleBookings = remember(dayCell.bookings, dayCell.activeBookingsCount) {
        if (dayCell.activeBookingsCount > 0) {
            dayCell.bookings.filter { it.statusEnum() != BookingStatus.CANCELLED }
        } else {
            dayCell.bookings
        }
    }
    val dayRevenue = remember(visibleBookings) {
        visibleBookings.filter { it.statusEnum() != BookingStatus.CANCELLED }.sumOf { it.totalAmount }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Editorial Day Agenda Header
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Editorial Date Number Badge
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(colors = listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                            .border(1.dp, studioTheme.heroAccent.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${dayCell.dayOfMonth}",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp,
                                lineHeight = 20.sp,
                                color = studioTheme.heroAccent
                            )
                            Text(
                                text = BookingCalendarLogic.monthName(dayCell.monthZeroBased).let {
                                    if (appLanguage.isEnglish) it.take(3) else it
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 1
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (dayCell.isToday) {
                                tr("جدول اليوم • $formattedDate", "Today's Schedule • $formattedDate")
                            } else {
                                formattedDate
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val hasCancelledOnly = dayCell.activeBookingsCount == 0 && visibleBookings.isNotEmpty()
                            val statusLabel = when {
                                visibleBookings.isEmpty() && confirmedOnly -> tr("لا توجد حجوزات مؤكدة", "No confirmed bookings")
                                hasCancelledOnly -> tr("حجوزات ملغاة فقط", "Cancelled only")
                                dayCell.activeBookingsCount == 0 -> tr("متاح بالكامل", "Fully Available")
                                dayCell.activeBookingsCount == 1 -> tr("جلسة واحدة", "1 Session")
                                else -> tr("${dayCell.activeBookingsCount} جلسات", "${dayCell.activeBookingsCount} Sessions")
                            }
                            val badgeColor = when {
                                hasCancelledOnly -> crimson
                                dayCell.activeBookingsCount > 0 -> studioTheme.accent
                                else -> emerald
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = badgeColor.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (dayRevenue > 0.0) {
                                Text(
                                    text = ReceiptGenerator.formatMoney(dayRevenue, currency),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = emerald
                                )
                            }
                        }
                    }

                    Button(
                        onClick = { onCreateBookingForDate(dayCell.startOfDayMillis) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = studioTheme.accent,
                            contentColor = studioTheme.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.heightIn(min = 42.dp).testTag("calendar_add_booking_day_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("حجز", "Book"), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (dayCell.activeBookingsCount > 0) {
                val freeSlots = remember(dayCell.startOfDayMillis, dayCell.bookings) {
                    BookingConflictDetector.suggestAvailableSlotsOnDay(
                        dayMillis = dayCell.startOfDayMillis,
                        existingBookings = dayCell.bookings,
                        maxSuggestions = 4
                    )
                }
                if (freeSlots.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr(
                                "أوقات متاحة للحجز في هذا اليوم (اضغط لاختيار الموعد):",
                                "Available slots on this day (tap to book):"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            freeSlots.forEach { slotMillis ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = studioTheme.accent.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.45f)),
                                    modifier = Modifier.clickable { onCreateBookingForDate(slotMillis) }
                                ) {
                                    val rawSlot = ReceiptGenerator.formatSessionTime(slotMillis)
                                    Text(
                                        text = if (appLanguage.isEnglish) rawSlot else rawSlot.replace("AM", "ص").replace("PM", "م"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = studioTheme.accent,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (visibleBookings.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.EventAvailable,
                            contentDescription = null,
                            tint = studioTheme.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = if (confirmedOnly) {
                                tr(
                                    "لا توجد حجوزات مؤكدة في هذا اليوم. يمكنك إلغاء فلتر المؤكدة أو إضافة حجز جديد.",
                                    "No confirmed bookings on this day. Clear the Confirmed filter or add a new booking."
                                )
                            } else {
                                tr(
                                    "لا توجد جلسات مجدولة لهذا اليوم. اضغط «+ حجز» لحجز الموعد مباشرة.",
                                    "No sessions scheduled for this day. Tap \"+ Book\" to schedule one."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    visibleBookings.forEachIndexed { idx, booking ->
                        val bookingPhones = remember(booking.clientPhone, booking.clientPhone2) {
                            booking.resolvedPhones()
                        }
                        CalendarAgendaBookingCard(
                            booking = booking,
                            currency = currency,
                            hasPhone = bookingPhones.isNotEmpty(),
                            isLastItem = idx == visibleBookings.lastIndex,
                            onClick = { onBookingClick(booking.id) },
                            onWhatsApp = {
                                dispatchPhoneAction(
                                    context = context,
                                    clientName = booking.clientName,
                                    phones = bookingPhones,
                                    whatsappMessage = ""
                                ) { phonePickerRequest = it }
                            },
                            onCall = {
                                dispatchPhoneAction(
                                    context = context,
                                    clientName = booking.clientName,
                                    phones = bookingPhones
                                ) { phonePickerRequest = it }
                            },
                            modifier = Modifier.testTag("calendar_day_booking_${booking.id}")
                        )
                    }
                }
            }
        }
    }

    phonePickerRequest?.let { req ->
        PhoneActionPickerDialog(
            request = req,
            onSelectPhone = { chosen ->
                phonePickerRequest = null
                val waMsg = req.whatsappMessage
                if (waMsg != null) {
                    ReceiptGenerator.openWhatsAppDirect(context, chosen, waMsg)
                } else {
                    ReceiptGenerator.dialClient(context, chosen)
                }
            },
            onDismiss = { phonePickerRequest = null }
        )
    }
}

@Composable
private fun CalendarAgendaBookingCard(
    booking: Booking,
    currency: String,
    hasPhone: Boolean,
    isLastItem: Boolean,
    onClick: () -> Unit,
    onWhatsApp: () -> Unit,
    onCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val indigo = semanticIndigoColor()
    val crimson = semanticCrimsonColor()
    val connectorColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val status = booking.statusEnum()
    val remaining = booking.remainingAmount()

    val nodeColor = when (status) {
        BookingStatus.CONFIRMED -> studioTheme.accent
        BookingStatus.IN_PROGRESS -> indigo
        BookingStatus.PENDING -> amber
        BookingStatus.COMPLETED -> emerald
        BookingStatus.CANCELLED -> crimson
    }
    val timeLabel = remember(booking.sessionDateMillis, booking.hasExplicitTime, appLanguage) {
        if (booking.hasExplicitTime && booking.sessionDateMillis > 0L) {
            val raw = ReceiptGenerator.formatSessionTime(booking.sessionDateMillis)
            if (appLanguage.isEnglish) raw else raw.replace("AM", "ص").replace("PM", "م")
        } else {
            AppLocalization.tr("اليوم", "All Day")
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!isLastItem) {
                    Modifier.drawBehind {
                        val centerX = if (layoutDirection == LayoutDirection.Rtl) {
                            size.width - 24.dp.toPx()
                        } else {
                            24.dp.toPx()
                        }
                        val startY = 42.dp.toPx()
                        if (size.height > startY) {
                            drawLine(
                                color = connectorColor,
                                start = Offset(centerX, startY),
                                end = Offset(centerX, size.height),
                                strokeWidth = 2.dp.toPx()
                            )
                        }
                    }
                } else {
                    Modifier
                }
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Right RTL Timeline Column (Time label + Glowing node)
        Column(
            modifier = Modifier
                .width(48.dp)
                .padding(top = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = timeLabel,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = nodeColor,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(nodeColor)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }

        // Pro Agenda Card
        Surface(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onClick),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header: Client Name + Serial + Status
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = booking.clientName.ifBlank { tr("عميل", "Client") },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = "#${booking.receiptNumber}",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = studioTheme.accent
                        )
                    }
                    BookingStatusBadge(status = status)
                }

                // Package + Location + Photographer metadata
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val defaultSession = tr("جلسة تصوير", "Photo Session")
                    Text(
                        text = buildString {
                            append(booking.packageName.ifBlank { booking.occasionType.ifBlank { defaultSession } })
                            if (booking.occasionType.isNotBlank() && !booking.packageName.contains(booking.occasionType)) {
                                append(" • ${booking.occasionType}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (booking.location.isNotBlank() || booking.photographerName.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (booking.location.isNotBlank()) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { ReceiptGenerator.openLocationInGoogleMaps(context, booking.location) }
                                        .padding(vertical = 2.dp, horizontal = 2.dp)
                                        .testTag("calendar_maps_${booking.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LocationOn,
                                        contentDescription = tr("فتح الموقع على خرائط جوجل", "Open location in Google Maps"),
                                        tint = studioTheme.accent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = booking.location,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = studioTheme.accent,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (booking.photographerName.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CameraAlt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = booking.photographerName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Financial Progress Strip
                if (booking.totalAmount > 0.0 && status != BookingStatus.CANCELLED) {
                    LinearProgressIndicator(
                        progress = { booking.paymentProgress() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = if (remaining <= 0.0) emerald else studioTheme.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr(
                                "المدفوع: ${ReceiptGenerator.formatMoney(booking.depositAmount, currency)}",
                                "Paid: ${ReceiptGenerator.formatMoney(booking.depositAmount, currency)}"
                            ),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = if (remaining <= 0.0) {
                                tr("مدفوع بالكامل ✓", "Paid in Full ✓")
                            } else {
                                tr(
                                    "المتبقي: ${ReceiptGenerator.formatMoney(remaining, currency)}",
                                    "Balance: ${ReceiptGenerator.formatMoney(remaining, currency)}"
                                )
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (remaining <= 0.0) emerald else amber,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // 1-Tap Agenda Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickActionPill(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        label = tr("واتساب", "WhatsApp"),
                        tint = emerald,
                        onClick = onWhatsApp,
                        tag = "calendar_whatsapp_${booking.id}",
                        horizontalPadding = 6.dp,
                        modifier = Modifier.weight(1f)
                    )
                    if (hasPhone) {
                        QuickActionPill(
                            icon = Icons.Filled.Call,
                            label = tr("اتصال", "Call"),
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = onCall,
                            tag = "calendar_call_${booking.id}",
                            horizontalPadding = 6.dp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    QuickActionPill(
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        label = tr("الإيصال", "Receipt"),
                        tint = studioTheme.accent,
                        onClick = onClick,
                        tag = "calendar_receipt_${booking.id}",
                        horizontalPadding = 6.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun YearlyOverviewSection(
    summary: YearCalendarSummary,
    currency: String,
    currentMonthZeroBased: Int,
    onSelectMonth: (Int) -> Unit
) {
    val displayCurrency = localizedCurrency(currency)
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val studioTheme = LocalStudioTheme.current
    val rows = remember(summary.months) { summary.months.chunked(3) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Year Summary Hero Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = studioTheme.heroStart,
            border = BorderStroke(1.dp, studioTheme.heroAccent.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(colors = listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = studioTheme.heroAccent, modifier = Modifier.size(20.dp))
                        Text(
                            text = tr("ملخص سنة ${summary.year}", "${summary.year} Overview"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = studioTheme.heroAccent.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = tr(
                                "${summary.totalUniqueBookedDays}/${summary.totalDaysInYear} يوم",
                                "${summary.totalUniqueBookedDays}/${summary.totalDaysInYear} days"
                            ),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = studioTheme.heroAccent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    YearHeroMetric(tr("الحجوزات", "Bookings"), "${summary.totalBookings}", Color.White, Modifier.weight(1f))
                    YearHeroMetric(
                        tr("الإيرادات", "Revenue"),
                        "${BookingCalendarLogic.formatCompactAmount(summary.totalRevenue)} $displayCurrency",
                        studioTheme.heroAccent,
                        Modifier.weight(1.2f)
                    )
                    YearHeroMetric(
                        tr("المتبقي", "Balance"),
                        "${BookingCalendarLogic.formatCompactAmount(summary.totalRemaining)} $displayCurrency",
                        if (summary.totalRemaining > 0.0) StudioDarkAmber else StudioDarkEmerald,
                        Modifier.weight(1.2f)
                    )
                }
            }
        }

        // 12-Month 3x4 Grid
        rows.forEach { monthRow ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                monthRow.forEach { tile ->
                    YearlyMonthTileCard(
                        tile = tile,
                        currency = currency,
                        isHighlighted = tile.monthZeroBased == currentMonthZeroBased,
                        onClick = { onSelectMonth(tile.monthZeroBased) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun YearHeroMetric(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8B2A6))
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun YearlyMonthTileCard(
    tile: MonthOverviewTile,
    currency: String,
    isHighlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayCurrency = localizedCurrency(currency)
    val amber = semanticAmberColor()
    val emerald = semanticEmeraldColor()
    val accent = LocalStudioTheme.current.accent
    val occupancy = (tile.uniqueBookedDays.toFloat() / tile.totalDaysInMonth.coerceAtLeast(1)).coerceIn(0f, 1f)

    Surface(
        modifier = modifier
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("yearly_month_tile_${tile.monthZeroBased}"),
        shape = RoundedCornerShape(16.dp),
        color = if (tile.activeBookingsCount > 0) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        border = BorderStroke(
            width = if (isHighlighted) 1.5.dp else 1.dp,
            color = if (isHighlighted) accent else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = BookingCalendarLogic.monthName(tile.monthZeroBased),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tile.hasRemaining) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(amber)
                    )
                }
            }

            Text(
                text = if (tile.activeBookingsCount > 0) {
                    tr("${tile.activeBookingsCount} حجز", "${tile.activeBookingsCount} booked")
                } else {
                    tr("لا حجوزات", "None")
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (tile.activeBookingsCount > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (tile.activeBookingsCount > 0) FontWeight.Bold else FontWeight.Normal
            )

            Text(
                text = tr(
                    "${tile.uniqueBookedDays}/${tile.totalDaysInMonth} يوم",
                    "${tile.uniqueBookedDays}/${tile.totalDaysInMonth} days"
                ),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            if (tile.revenue > 0.0) {
                Text(
                    text = "${BookingCalendarLogic.formatCompactAmount(tile.revenue)} $displayCurrency",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = emerald,
                    maxLines = 1
                )
            } else {
                Text(
                    text = "—",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { occupancy },
                color = if (tile.activeBookingsCount > 0) accent else MaterialTheme.colorScheme.outline,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }
    }
}
