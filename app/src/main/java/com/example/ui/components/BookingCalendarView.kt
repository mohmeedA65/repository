package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingCalendarLogic
import com.example.data.CalendarDayCell
import com.example.data.MonthCalendarData
import com.example.data.MonthOverviewTile
import com.example.data.YearCalendarSummary
import com.example.receipt.ReceiptGenerator
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian

enum class CalendarZoomMode(val arabicLabel: String) {
    MONTHLY("شهري"),
    YEARLY("سنوي")
}

@Composable
fun BookingCalendarSection(
    bookings: List<Booking>,
    currency: String,
    displayedYear: Int,
    displayedMonthZeroBased: Int,
    selectedDayOfMonth: Int,
    zoomMode: CalendarZoomMode,
    onZoomModeChange: (CalendarZoomMode) -> Unit,
    onMonthChange: (year: Int, monthZeroBased: Int) -> Unit,
    onDaySelect: (dayOfMonth: Int) -> Unit,
    onJumpToToday: () -> Unit,
    onBookingClick: (String) -> Unit,
    onCreateBookingForDate: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val todayMillis = remember { System.currentTimeMillis() }
    val monthData = remember(bookings, displayedYear, displayedMonthZeroBased) {
        BookingCalendarLogic.buildMonthGrid(
            year = displayedYear,
            monthZeroBased = displayedMonthZeroBased,
            bookings = bookings,
            todayMillis = todayMillis
        )
    }
    val yearSummary = remember(bookings, displayedYear) {
        BookingCalendarLogic.buildYearlySummary(displayedYear, bookings)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Calendar Navigation & Zoom Toolbar
        CalendarToolbar(
            displayedYear = displayedYear,
            displayedMonthZeroBased = displayedMonthZeroBased,
            zoomMode = zoomMode,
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

            // Selected Day Details Panel
            val selectedCell = monthData.days.getOrNull(selectedDayOfMonth - 1) ?: monthData.days.first()
            SelectedDayDetailsCard(
                dayCell = selectedCell,
                currency = currency,
                onBookingClick = onBookingClick,
                onCreateBookingForDate = onCreateBookingForDate
            )
        } else {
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
    onZoomModeChange: (CalendarZoomMode) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onJumpToToday: () -> Unit
) {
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
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = if (zoomMode == CalendarZoomMode.MONTHLY) "الشهر السابق" else "السنة السابقة",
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
                            "${BookingCalendarLogic.arabicMonthName(displayedMonthZeroBased)} $displayedYear"
                        } else {
                            "سنة $displayedYear"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (zoomMode == CalendarZoomMode.MONTHLY) "اضغط للعرض السنوي" else "نظرة شاملة لـ 12 شهراً",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onNext,
                    modifier = Modifier.size(48.dp).testTag("calendar_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ChevronLeft,
                        contentDescription = if (zoomMode == CalendarZoomMode.MONTHLY) "الشهر التالي" else "السنة التالية",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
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
                                    .background(if (selected) StudioGold else Color.Transparent)
                                    .clickable { onZoomModeChange(mode) }
                                    .testTag("calendar_zoom_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.arabicLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) StudioObsidian else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioGold.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onJumpToToday)
                        .testTag("calendar_today_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Today,
                            contentDescription = "اليوم",
                            tint = StudioGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "اليوم",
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
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CalendarKpiTile(
            label = "حجوزات الشهر",
            value = "${kpis.activeBookingsCount}",
            sublabel = "${kpis.uniqueBookedDays}/${kpis.totalDaysInMonth} يوم محجوز",
            accent = StudioGold,
            modifier = Modifier.weight(1f)
        )
        CalendarKpiTile(
            label = "إيراد الشهر",
            value = BookingCalendarLogic.formatCompactAmount(kpis.revenue),
            sublabel = currency,
            accent = emerald,
            modifier = Modifier.weight(1f)
        )
        CalendarKpiTile(
            label = "المتبقي",
            value = BookingCalendarLogic.formatCompactAmount(kpis.remaining),
            sublabel = if (kpis.remaining > 0.0) currency else "مسدد ✓",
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
    val crimson = semanticCrimsonColor()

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
            // Weekday headers (RTL Saturday -> Friday)
            Row(modifier = Modifier.fillMaxWidth()) {
                BookingCalendarLogic.ARABIC_WEEKDAYS_SAT_FIRST.forEach { dayName ->
                    Text(
                        text = dayName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    week.forEach { cell ->
                        if (cell == null) {
                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                        } else {
                            val isSelected = cell.dayOfMonth == selectedDayOfMonth
                            val hasActive = cell.activeBookingsCount > 0
                            val bgColor = when {
                                isSelected -> StudioGold
                                cell.hasConflict -> crimson.copy(alpha = 0.14f)
                                hasActive -> StudioGold.copy(alpha = 0.14f)
                                else -> Color.Transparent
                            }
                            val borderColor = when {
                                isSelected -> StudioGold
                                cell.isToday -> StudioGold
                                cell.hasConflict -> crimson.copy(alpha = 0.55f)
                                hasActive -> StudioGold.copy(alpha = 0.35f)
                                else -> Color.Transparent
                            }
                            val textColor = when {
                                isSelected -> StudioObsidian
                                cell.isToday -> StudioGold
                                else -> MaterialTheme.colorScheme.onSurface
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bgColor)
                                    .then(
                                        if (borderColor != Color.Transparent) {
                                            Modifier.border(
                                                width = if (cell.isToday || isSelected) 1.5.dp else 1.dp,
                                                color = borderColor,
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable { onDaySelect(cell.dayOfMonth) }
                                    .testTag("calendar_day_${cell.dayOfMonth}"),
                                contentAlignment = Alignment.Center
                            ) {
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
                                            if (cell.hasConflict) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) StudioObsidian else crimson)
                                                )
                                            }
                                            if (cell.hasConfirmed) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) StudioObsidian else emerald)
                                                )
                                            }
                                            if (cell.hasPending) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) StudioObsidian else amber)
                                                )
                                            }
                                            if (cell.hasCompleted) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(5.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) StudioObsidian else indigo)
                                                )
                                            }
                                            if (cell.activeBookingsCount > 1) {
                                                Text(
                                                    text = "×${cell.activeBookingsCount}",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 9.sp,
                                                    lineHeight = 10.sp,
                                                    color = if (isSelected) StudioObsidian else StudioGold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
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
                LegendDot("مؤكد", emerald)
                LegendDot("عربون", amber)
                LegendDot("مكتمل", indigo)
                LegendDot("تعارض", crimson)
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
    onBookingClick: (String) -> Unit,
    onCreateBookingForDate: (Long) -> Unit
) {
    val crimson = semanticCrimsonColor()
    val formattedDate = remember(dayCell.startOfDayMillis) {
        ReceiptGenerator.formatSessionDate(dayCell.startOfDayMillis)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (dayCell.isToday) "اليوم · $formattedDate" else formattedDate,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (dayCell.bookings.isEmpty()) {
                            "يوم متاح بالكامل — لا توجد جلسات مسجلة"
                        } else {
                            "${dayCell.activeBookingsCount} حجز نشط في هذا اليوم"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    onClick = { onCreateBookingForDate(dayCell.startOfDayMillis) },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StudioGold,
                        contentColor = StudioObsidian
                    ),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("calendar_add_booking_day_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("حجز في هذا اليوم", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                }
            }

            if (dayCell.hasConflict) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = crimson.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, crimson.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = crimson, modifier = Modifier.size(16.dp))
                        Text(
                            text = "تنبيه: يوجد تقارب أقل من ساعتين بين حجزين في هذا اليوم",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = crimson
                        )
                    }
                }
            }

            if (dayCell.bookings.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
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
                            tint = StudioGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "لا توجد جلسات مجدولة لهذا اليوم. اضغط «حجز في هذا اليوم» لحجز الموعد مباشرة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                dayCell.bookings.forEach { booking ->
                    BookingListCard(
                        booking = booking,
                        currency = currency,
                        onClick = { onBookingClick(booking.id) },
                        modifier = Modifier.testTag("calendar_day_booking_${booking.id}")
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
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val rows = remember(summary.months) { summary.months.chunked(3) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Year Summary Hero Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = StudioObsidian,
            border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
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
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, tint = StudioGold, modifier = Modifier.size(20.dp))
                        Text(
                            text = "ملخص سنة ${summary.year}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = StudioGold.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = "${summary.totalUniqueBookedDays}/${summary.totalDaysInYear} يوم",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = StudioGold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    YearHeroMetric("الحجوزات", "${summary.totalBookings}", Color.White, Modifier.weight(1f))
                    YearHeroMetric("الإيرادات", BookingCalendarLogic.formatCompactAmount(summary.totalRevenue) + " $currency", StudioGold, Modifier.weight(1.2f))
                    YearHeroMetric("المتبقي", BookingCalendarLogic.formatCompactAmount(summary.totalRemaining) + " $currency", if (summary.totalRemaining > 0.0) amber else emerald, Modifier.weight(1.2f))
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
    val amber = semanticAmberColor()
    val emerald = semanticEmeraldColor()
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
            color = if (isHighlighted) StudioGold else MaterialTheme.colorScheme.outline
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
                    text = tile.arabicName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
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
                text = if (tile.activeBookingsCount > 0) "${tile.activeBookingsCount} حجز" else "لا حجوزات",
                style = MaterialTheme.typography.labelSmall,
                color = if (tile.activeBookingsCount > 0) StudioGold else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (tile.activeBookingsCount > 0) FontWeight.Bold else FontWeight.Normal
            )

            Text(
                text = "${tile.uniqueBookedDays}/${tile.totalDaysInMonth} يوم",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )

            if (tile.revenue > 0.0) {
                Text(
                    text = "${BookingCalendarLogic.formatCompactAmount(tile.revenue)} $currency",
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
                color = if (tile.activeBookingsCount > 0) StudioGold else MaterialTheme.colorScheme.outline,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }
    }
}
