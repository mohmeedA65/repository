package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DeliveryQueueItem
import com.example.data.DeliveryStage
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.data.FollowUpTask
import com.example.data.StudioDigits
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.receipt.ReceiptGenerator
import com.example.ui.FollowUpFilter
import com.example.ui.components.DeliveryStageBadge
import com.example.ui.components.QuickActionPill
import com.example.ui.components.followUpPriorityColors
import com.example.ui.components.followUpStageColors
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioObsidian
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

enum class FollowUpSubTab(val label: String) {
    AUTO_PRIORITY("الأولوية"),
    DELIVERIES("التسليم والمونتاج"),
    MY_TASKS("مهامي")
}

@Composable
fun FollowUpQueueScreen(
    followUpsState: UiState<List<FollowUpTask>>,
    bookings: List<Booking>,
    profile: StudioProfile,
    selectedFilter: FollowUpFilter,
    onFilterSelect: (FollowUpFilter) -> Unit,
    onToggleDone: (FollowUpTask, Boolean) -> Unit,
    onSaveTask: (FollowUpTask) -> Unit,
    onDeleteTask: (FollowUpTask) -> Unit,
    onOpenBookingById: (String) -> Unit,
    onUpdateDelivery: (Booking, DeliveryStage, String) -> Unit = { _, _, _ -> },
    requestedSubTab: FollowUpSubTab? = null,
    onConsumeRequestedSubTab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val crimson = semanticCrimsonColor()

    var activeSubTab by rememberSaveable { mutableStateOf(FollowUpSubTab.AUTO_PRIORITY) }
    var editingTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTaskSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(requestedSubTab) {
        if (requestedSubTab != null) {
            activeSubTab = requestedSubTab
            onConsumeRequestedSubTab()
        }
    }

    // 1-minute ticker keeps overdue/upcoming calculations accurate without recomposing every frame
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val allTasks = (followUpsState as? UiState.Success)?.data.orEmpty()
    val editingTask = remember(allTasks, editingTaskId) {
        editingTaskId?.let { id -> allTasks.firstOrNull { it.id == id } }
    }
    val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
    val overdueCount = remember(allTasks, nowMillis) { allTasks.count { it.isOverdue(nowMillis) } }
    val pendingDeliveries = remember(bookings, nowMillis) {
        ExpenseAndTeamAnalytics.findPendingDeliveries(bookings, nowMillis)
    }

    val prioritizedBookings = remember(bookings, nowMillis) {
        bookings
            .filter { b ->
                val active = b.statusEnum() != BookingStatus.CANCELLED
                val isSoon = b.statusEnum().isEditable &&
                    b.sessionDateMillis in (nowMillis - 3_600_000L)..(nowMillis + sevenDaysMs)
                val hasBalance = b.remainingAmount() > 0.0
                active && (isSoon || hasBalance)
            }
            .sortedWith(
                compareByDescending<Booking> {
                    it.statusEnum().isEditable && it.sessionDateMillis in (nowMillis - 3_600_000L)..(nowMillis + sevenDaysMs)
                }
                    .thenBy {
                        if (it.sessionDateMillis >= nowMillis - 3_600_000L) it.sessionDateMillis else Long.MAX_VALUE
                    }
                    .thenByDescending { it.remainingAmount() }
            )
    }

    val filteredTasks = remember(allTasks, selectedFilter, nowMillis) {
        allTasks.filter { task ->
            when (selectedFilter) {
                FollowUpFilter.OPEN -> !task.done
                FollowUpFilter.OVERDUE -> task.isOverdue(nowMillis)
                FollowUpFilter.DONE -> task.done
                FollowUpFilter.ALL -> true
            }
        }.sortedWith(
            compareBy<FollowUpTask> { it.done }
                .thenByDescending { it.isOverdue(nowMillis) }
                .thenBy { it.dueDateMillis }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header + Add Task button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "المتابعة",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (overdueCount > 0) {
                        "لديك $overdueCount مهام متأخرة • ${prioritizedBookings.size} حجز يحتاج متابعة"
                    } else {
                        "${prioritizedBookings.size} حجز أولوية • ${allTasks.count { !it.done }} مهمة مفتوحة"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdueCount > 0) crimson else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = {
                    editingTaskId = null
                    showTaskSheet = true
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioGold,
                    contentColor = StudioObsidian
                ),
                modifier = Modifier.testTag("add_followup_task_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("مهمة جديدة", fontWeight = FontWeight.Bold)
            }
        }

        // 3 Clean Sub-Tabs: Priority, Editing & Deliveries, My Tasks
        TabRow(
            selectedTabIndex = activeSubTab.ordinal,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = StudioGold
        ) {
            FollowUpSubTab.entries.forEach { tab ->
                val count = when (tab) {
                    FollowUpSubTab.AUTO_PRIORITY -> prioritizedBookings.size
                    FollowUpSubTab.DELIVERIES -> pendingDeliveries.size
                    FollowUpSubTab.MY_TASKS -> allTasks.count { !it.done }
                }
                Tab(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    text = {
                        Text(
                            text = if (count > 0) "${tab.label} ($count)" else tab.label,
                            fontWeight = if (activeSubTab == tab) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("followup_subtab_${tab.name.lowercase()}")
                )
            }
        }

        if (followUpsState is UiState.Loading && prioritizedBookings.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = StudioGold)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeSubTab) {
                    FollowUpSubTab.AUTO_PRIORITY -> {
                        if (prioritizedBookings.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.TaskAlt, contentDescription = null, tint = StudioGold, modifier = Modifier.size(36.dp))
                                        Text(
                                            text = "كل المواعيد القريبة والأرصدة مستقرة حالياً ✓",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "ستظهر هنا تلقائياً الحجوزات القادمة خلال 7 أيام أو التي عليها مبلغ متبقي.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            items(prioritizedBookings, key = { "prio_${it.id}" }) { booking ->
                                val isSoon = booking.statusEnum().isEditable &&
                                    booking.sessionDateMillis in (nowMillis - 3_600_000L)..(nowMillis + sevenDaysMs)
                                PriorityBookingFollowUpCard(
                                    booking = booking,
                                    currency = currency,
                                    isUpcomingSoon = isSoon,
                                    nowMillis = nowMillis,
                                    onWhatsApp = { ReceiptGenerator.openWhatsApp(context, booking, profile) },
                                    onCall = { ReceiptGenerator.dialClient(context, booking.clientPhone) },
                                    onOpenReceipt = { onOpenBookingById(booking.id) }
                                )
                            }
                        }
                    }

                    FollowUpSubTab.DELIVERIES -> {
                        if (pendingDeliveries.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, tint = StudioGold, modifier = Modifier.size(36.dp))
                                        Text(
                                            text = "كل الجلسات مسلّمة ولا توجد أعمال معلّقة ✓",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = "ستظهر هنا الجلسات الجارية في المونتاج أو الطباعة أو الجاهزة للتسليم مع تنبيه بمواعيد الاستحقاق.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            items(pendingDeliveries, key = { "deliv_${it.booking.id}" }) { item ->
                                DeliveryQueueCard(
                                    item = item,
                                    onAdvanceStage = { nextStage ->
                                        onUpdateDelivery(item.booking, nextStage, item.booking.galleryLink)
                                    },
                                    onOpenBooking = { onOpenBookingById(item.booking.id) }
                                )
                            }
                        }
                    }

                    FollowUpSubTab.MY_TASKS -> {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(FollowUpFilter.entries) { filter ->
                                    val label = if (filter == FollowUpFilter.OVERDUE && overdueCount > 0) {
                                        "${filter.arabicLabel} ($overdueCount)"
                                    } else {
                                        filter.arabicLabel
                                    }
                                    FilterChip(
                                        selected = filter == selectedFilter,
                                        onClick = { onFilterSelect(filter) },
                                        label = { Text(label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = if (filter == FollowUpFilter.OVERDUE) StudioCrimson else MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = if (filter == FollowUpFilter.OVERDUE) Color.White else MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier.testTag("followup_filter_${filter.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (followUpsState is UiState.Error) {
                            item {
                                Text(
                                    text = followUpsState.message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        } else if (filteredTasks.isEmpty()) {
                            item {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(22.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(Icons.Outlined.TaskAlt, contentDescription = null, tint = StudioGold, modifier = Modifier.size(34.dp))
                                        Text(
                                            text = when (selectedFilter) {
                                                FollowUpFilter.OVERDUE -> "ممتاز! لا توجد مهام متأخرة"
                                                FollowUpFilter.DONE -> "لا توجد مهام مكتملة بعد"
                                                else -> "لا توجد مهام متابعة مضافة حالياً"
                                            },
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                editingTaskId = null
                                                showTaskSheet = true
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.testTag("empty_add_followup_button")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("إضافة مهمة متابعة")
                                        }
                                    }
                                }
                            }
                        } else {
                            items(filteredTasks, key = { it.id }) { task ->
                                FollowUpTaskCard(
                                    task = task,
                                    nowMillis = nowMillis,
                                    onToggleDone = { checked -> onToggleDone(task, checked) },
                                    onCall = { ReceiptGenerator.dialClient(context, task.clientPhone) },
                                    onWhatsApp = {
                                        val msg = buildFollowUpWhatsAppMessage(task, profile.studioName)
                                        ReceiptGenerator.openWhatsAppDirect(context, task.clientPhone, msg)
                                    },
                                    onEdit = {
                                        editingTaskId = task.id
                                        showTaskSheet = true
                                    },
                                    onDelete = { onDeleteTask(task) },
                                    onOpenLinkedBooking = if (task.bookingId.isNotBlank()) {
                                        { onOpenBookingById(task.bookingId) }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTaskSheet) {
        FollowUpEditorSheet(
            initial = editingTask,
            activeBookings = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED },
            onDismiss = {
                showTaskSheet = false
                editingTaskId = null
            },
            onSave = { task ->
                showTaskSheet = false
                editingTaskId = null
                activeSubTab = FollowUpSubTab.MY_TASKS
                onSaveTask(task)
            }
        )
    }
}

@Composable
private fun DeliveryQueueCard(
    item: DeliveryQueueItem,
    onAdvanceStage: (DeliveryStage) -> Unit,
    onOpenBooking: () -> Unit
) {
    val booking = item.booking
    val stage = booking.deliveryStageEnum()
    val nextStage = stage.nextStage()
    val crimson = semanticCrimsonColor()
    val amber = semanticAmberColor()

    val borderColor = when {
        item.isOverdue -> crimson.copy(alpha = 0.7f)
        item.isDueWithin3Days -> amber.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outline
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("delivery_queue_card_${booking.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (item.isOverdue) 1.5.dp else 1.dp, borderColor)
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DeliveryStageBadge(stage = stage)
                    if (item.isOverdue) {
                        Surface(color = crimson.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = crimson, modifier = Modifier.size(13.dp))
                                Text(
                                    text = "متأخر التسليم",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = crimson
                                )
                            }
                        }
                    } else if (item.isDueWithin3Days) {
                        Surface(color = amber.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                            Text(
                                text = "استحقاق قريب",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = amber,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "#${booking.receiptNumber}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = booking.clientName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(booking.packageName)
                        if (booking.deliveryDate.isNotBlank()) {
                            append(" • موعد التسليم: ${booking.deliveryDate}")
                        } else if (booking.sessionDateMillis > 0L) {
                            append(" • التصوير: ${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.isOverdue) crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (nextStage != null) {
                    Button(
                        onClick = { onAdvanceStage(nextStage) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StudioGold,
                            contentColor = StudioObsidian
                        ),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(42.dp)
                            .testTag("delivery_advance_${booking.id}")
                    ) {
                        Icon(Icons.Outlined.FastForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "المرحلة التالية: ${nextStage.arabicLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenBooking,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(0.75f)
                        .height(42.dp)
                        .testTag("delivery_open_booking_${booking.id}")
                ) {
                    Text("فتح الحجز", maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PriorityBookingFollowUpCard(
    booking: Booking,
    currency: String,
    isUpcomingSoon: Boolean,
    nowMillis: Long,
    onWhatsApp: () -> Unit,
    onCall: () -> Unit,
    onOpenReceipt: () -> Unit
) {
    val remaining = booking.remainingAmount()
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("priority_followup_booking_${booking.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isUpcomingSoon) StudioGold.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline
        )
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isUpcomingSoon) {
                        Surface(
                            color = StudioGold.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = StudioGold, modifier = Modifier.size(13.dp))
                                Text(
                                    text = formatCountdownArabic(booking.sessionDateMillis, nowMillis),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StudioGold
                                )
                            }
                        }
                    }
                    if (remaining > 0.0) {
                        Surface(
                            color = amber.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Payments, contentDescription = null, tint = amber, modifier = Modifier.size(13.dp))
                                Text(
                                    text = "متبقي ${ReceiptGenerator.formatMoney(remaining, currency)}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = amber
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "#${booking.receiptNumber}",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = booking.clientName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(booking.packageName)
                        if (booking.sessionDateMillis > 0L) {
                            append(" • ")
                            append(ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = "واتساب",
                    tint = emerald,
                    onClick = onWhatsApp,
                    tag = "prio_whatsapp_${booking.id}"
                )
                if (booking.clientPhone.isNotBlank()) {
                    QuickActionPill(
                        icon = Icons.Filled.Call,
                        label = "اتصال",
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onCall,
                        tag = "prio_call_${booking.id}"
                    )
                }
                QuickActionPill(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    label = "الإيصال",
                    tint = StudioGold,
                    onClick = onOpenReceipt,
                    tag = "prio_receipt_${booking.id}"
                )
            }
        }
    }
}

@Composable
private fun FollowUpTaskCard(
    task: FollowUpTask,
    nowMillis: Long,
    onToggleDone: (Boolean) -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLinkedBooking: (() -> Unit)?
) {
    val overdue = task.isOverdue(nowMillis)
    val stage = task.stageEnum()
    val priority = task.priorityEnum()
    val (stageBg, stageFg) = followUpStageColors(stage)
    val (prioBg, prioFg) = followUpPriorityColors(priority)
    val emerald = semanticEmeraldColor()
    val crimson = semanticCrimsonColor()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("followup_card_${task.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (overdue) 1.5.dp else 1.dp,
            color = if (overdue) crimson.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = task.done,
                    onCheckedChange = onToggleDone,
                    colors = CheckboxDefaults.colors(checkedColor = StudioEmerald),
                    modifier = Modifier.testTag("followup_checkbox_${task.id}")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.clientName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (task.note.isNotBlank()) {
                        Text(
                            text = task.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_followup_${task.id}")) {
                    Icon(Icons.Outlined.Edit, contentDescription = "تعديل المهمة", modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_followup_${task.id}")) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف المهمة", tint = crimson, modifier = Modifier.size(19.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = stageBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = stage.arabicLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = stageFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Surface(color = prioBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = priority.arabicLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = prioFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (overdue) {
                    Surface(color = crimson.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = "متأخرة", tint = crimson, modifier = Modifier.size(13.dp))
                            Text(
                                text = formatOverdueLabel(task.dueDateMillis, nowMillis),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = crimson
                            )
                        }
                    }
                } else if (task.done) {
                    Surface(color = emerald.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = "تمت", tint = emerald, modifier = Modifier.size(13.dp))
                            Text(text = "مكتملة", style = MaterialTheme.typography.labelSmall, color = emerald)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = if (overdue) crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${ReceiptGenerator.formatSessionShortDate(task.dueDateMillis)} • ${ReceiptGenerator.formatSessionTime(task.dueDateMillis)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (overdue) crimson else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (task.clientPhone.isNotBlank()) {
                        QuickActionPill(
                            icon = Icons.Filled.Call,
                            label = "اتصال",
                            tint = MaterialTheme.colorScheme.primary,
                            onClick = onCall,
                            tag = "followup_call_${task.id}"
                        )
                    }
                    QuickActionPill(
                        icon = Icons.Outlined.ChatBubbleOutline,
                        label = "واتساب",
                        tint = emerald,
                        onClick = onWhatsApp,
                        tag = "followup_whatsapp_${task.id}"
                    )
                    if (onOpenLinkedBooking != null) {
                        QuickActionPill(
                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                            label = "الحجز",
                            tint = StudioGold,
                            onClick = onOpenLinkedBooking,
                            tag = "followup_open_booking_${task.id}"
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FollowUpEditorSheet(
    initial: FollowUpTask?,
    activeBookings: List<Booking>,
    onDismiss: () -> Unit,
    onSave: (FollowUpTask) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultCal = remember(initial?.id) {
        Calendar.getInstance().apply {
            if (initial != null && initial.dueDateMillis > 0L) {
                timeInMillis = initial.dueDateMillis
            } else {
                add(Calendar.HOUR_OF_DAY, 3)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }
    }

    var bookingId by rememberSaveable(initial?.id) { mutableStateOf(initial?.bookingId ?: "") }
    var clientName by rememberSaveable(initial?.id) { mutableStateOf(initial?.clientName ?: "") }
    var clientPhone by rememberSaveable(initial?.id) { mutableStateOf(initial?.clientPhone ?: "") }
    var stage by rememberSaveable(initial?.id) { mutableStateOf(initial?.stageEnum() ?: FollowUpStage.BEFORE_EVENT) }
    var priority by rememberSaveable(initial?.id) { mutableStateOf(initial?.priorityEnum() ?: FollowUpPriority.MEDIUM) }
    var note by rememberSaveable(initial?.id) { mutableStateOf(initial?.note ?: "") }
    var selectedDateMillis by rememberSaveable(initial?.id) { mutableLongStateOf(defaultCal.timeInMillis) }
    var selectedHour by rememberSaveable(initial?.id) { mutableIntStateOf(defaultCal.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by rememberSaveable(initial?.id) { mutableIntStateOf(defaultCal.get(Calendar.MINUTE)) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    val dueMillis = remember(selectedDateMillis, selectedHour, selectedMinute) {
        Calendar.getInstance().apply {
            timeInMillis = selectedDateMillis
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initial == null) "إضافة مهمة متابعة عميل" else "تعديل مهمة المتابعة",
                style = MaterialTheme.typography.titleLarge
            )

            if (activeBookings.isNotEmpty() && initial == null) {
                Text(
                    text = "ربط سريع بحجز حالي (اختياري):",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(activeBookings.take(10), key = { it.id }) { booking ->
                        val picked = bookingId == booking.id
                        FilterChip(
                            selected = picked,
                            onClick = {
                                bookingId = booking.id
                                clientName = booking.clientName
                                clientPhone = booking.clientPhone
                            },
                            label = { Text("${booking.clientName} (#${booking.receiptNumber})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StudioGold,
                                selectedLabelColor = StudioObsidian
                            )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = clientName,
                onValueChange = { clientName = it.take(100) },
                label = { Text("اسم العميل *") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("followup_sheet_client_input")
            )
            OutlinedTextField(
                value = clientPhone,
                onValueChange = { clientPhone = StudioDigits.normalizeToLatin(it).take(30) },
                label = { Text("رقم هاتف العميل") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text("مرحلة المتابعة", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FollowUpStage.entries) { candidate ->
                    FilterChip(
                        selected = stage == candidate,
                        onClick = { stage = candidate },
                        label = { Text(candidate.arabicLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioGold,
                            selectedLabelColor = StudioObsidian
                        )
                    )
                }
            }

            Text("الأولوية", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FollowUpPriority.entries.forEach { candidate ->
                    FilterChip(
                        selected = priority == candidate,
                        onClick = { priority = candidate },
                        label = { Text(candidate.arabicLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StudioGold,
                            selectedLabelColor = StudioObsidian
                        )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(ReceiptGenerator.formatSessionShortDate(dueMillis), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(ReceiptGenerator.formatSessionTime(dueMillis), maxLines = 1)
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(500) },
                label = { Text("ملاحظة المتابعة") },
                minLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("followup_sheet_note_input")
            )

            Button(
                onClick = {
                    if (clientName.isNotBlank()) {
                        onSave(
                            FollowUpTask(
                                id = initial?.id ?: "",
                                userId = initial?.userId ?: "",
                                bookingId = bookingId,
                                clientName = clientName.trim(),
                                clientPhone = clientPhone.trim(),
                                dueDateMillis = dueMillis,
                                stage = stage.name,
                                priority = priority.name,
                                done = initial?.done ?: false,
                                note = note.trim()
                            )
                        )
                    }
                },
                enabled = clientName.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioGold,
                    contentColor = StudioObsidian
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("followup_sheet_save_button")
            ) {
                Text(if (initial == null) "حفظ مهمة المتابعة" else "تحديث المهمة", fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDatePicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = localMillisToUtcMidnight(selectedDateMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { utcMillis ->
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = utcMillis
                            }
                            selectedDateMillis = Calendar.getInstance().apply {
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, selectedHour)
                                set(Calendar.MINUTE, selectedMinute)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                        }
                        showDatePicker = false
                    }
                ) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("إلغاء") } }
        ) { DatePicker(state = state) }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = selectedHour, initialMinute = selectedMinute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("توقيت المتابعة") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    selectedHour = state.hour
                    selectedMinute = state.minute
                    showTimePicker = false
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("إلغاء") } }
        )
    }
}

internal fun localMillisToUtcMidnight(localMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = localMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

private fun formatOverdueLabel(dueMillis: Long, nowMillis: Long): String {
    val diffHours = TimeUnit.MILLISECONDS.toHours((nowMillis - dueMillis).coerceAtLeast(0L))
    val diffDays = TimeUnit.MILLISECONDS.toDays((nowMillis - dueMillis).coerceAtLeast(0L))
    return when {
        diffHours < 1L -> "متأخرة الآن"
        diffHours < 24L -> "متأخرة $diffHours س"
        diffDays == 1L -> "متأخرة يوم"
        else -> "متأخرة $diffDays أيام"
    }
}

private fun buildFollowUpWhatsAppMessage(task: FollowUpTask, studioName: String): String {
    val brand = studioName.ifBlank { "استوديو فاروق" }
    return when (task.stageEnum()) {
        FollowUpStage.DEPOSIT_REMINDER ->
            "أهلاً أ/ ${task.clientName} 👋\nمعك $brand — نود تذكيرك بتأكيد الحجز وسداد العربون لتثبيت موعد السيشن الخاص بك. في انتظار ردك ✨"
        FollowUpStage.BEFORE_EVENT ->
            "أهلاً أ/ ${task.clientName} 📸\nمعك $brand — نؤكد معك تفاصيل وموعد السيشن القادم، نتمنى لك يوماً رائعاً!"
        FollowUpStage.POST_DELIVERY ->
            "أهلاً أ/ ${task.clientName} ✨\nمعك $brand — نطمئن هل وصلتك الصور النهائية وهل كل شيء كما تمنيت؟ يسعدنا رأيك دائماً."
        FollowUpStage.PRE_BOOKING ->
            "أهلاً أ/ ${task.clientName} 👋\nمعك $brand — يسعدنا مساعدتك في اختيار باقة التصوير والموعد الأنسب لك."
    }
}
