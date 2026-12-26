package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.ownDirection
import com.example.ui.i18n.receiptLabel
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.data.FollowUpTask
import com.example.data.SmartCtaType
import com.example.data.SmartPriorityItem
import com.example.data.StudioDigits
import com.example.data.StudioIntelligenceEngine
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.data.WhatsAppTemplates
import com.example.receipt.ReceiptGenerator
import com.example.ui.FollowUpFilter
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.components.PhoneActionPickerDialog
import com.example.ui.components.PhonePickerRequest
import com.example.ui.components.QuickActionPill
import com.example.ui.components.StudioEmptyStateCard
import com.example.ui.components.StudioLoadingSkeleton
import com.example.ui.components.StudioSegmentOption
import com.example.ui.components.StudioSegmentedControl
import com.example.ui.components.dispatchPhoneAction
import com.example.ui.components.followUpPriorityColors
import com.example.ui.components.followUpStageColors
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioEmerald
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

enum class FollowUpSubTab(val label: String, val englishLabel: String) {
    AUTO_PRIORITY("الأولوية", "Priority"),
    MY_TASKS("مهامي", "My Tasks");

    fun displayLabel(language: AppLanguage): String =
        if (language.isEnglish) englishLabel else label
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
    onOpenBookingFinanceById: (String) -> Unit = onOpenBookingById,
    onRetry: () -> Unit = {},
    precomputedPriorityItems: List<SmartPriorityItem>? = null,
    clockMillis: Long = System.currentTimeMillis(),
    requestedSubTab: FollowUpSubTab? = null,
    onConsumeRequestedSubTab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val appLanguage = LocalAppLanguage.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val crimson = semanticCrimsonColor()
    val studioTheme = LocalStudioTheme.current

    var activeSubTab by rememberSaveable { mutableStateOf(FollowUpSubTab.AUTO_PRIORITY) }
    var editingTaskId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTaskSheet by rememberSaveable { mutableStateOf(false) }
    var phonePickerRequest by remember { mutableStateOf<PhonePickerRequest?>(null) }
    val bookingsById = remember(bookings, activeSubTab) {
        if (activeSubTab == FollowUpSubTab.MY_TASKS) bookings.associateBy { it.id } else emptyMap()
    }

    LaunchedEffect(requestedSubTab) {
        if (requestedSubTab != null) {
            activeSubTab = requestedSubTab
            onConsumeRequestedSubTab()
        }
    }

    val nowMillis = clockMillis

    val allTasks = (followUpsState as? UiState.Success)?.data.orEmpty()
    val editingTask = remember(allTasks, editingTaskId) {
        editingTaskId?.let { id -> allTasks.firstOrNull { it.id == id } }
    }
    val todayStartMillis = remember(nowMillis) {
        BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
    }
    val overdueCount = remember(allTasks, nowMillis) { allTasks.count { it.isOverdue(nowMillis) } }
    val openTasksCount = remember(allTasks) { allTasks.count { !it.done } }

    val smartPriorityItems = precomputedPriorityItems ?: remember(bookings, todayStartMillis, appLanguage) {
        StudioIntelligenceEngine.prioritizeFollowUps(bookings, nowMillis)
    }
    val prioritizedBookings = remember(smartPriorityItems) {
        smartPriorityItems.map { it.booking }
    }

    val filteredTasks = remember(allTasks, selectedFilter, nowMillis, activeSubTab) {
        if (activeSubTab != FollowUpSubTab.MY_TASKS) {
            emptyList()
        } else {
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
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header + Add Task button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("المتابعة", "Follow-Up"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (overdueCount > 0) {
                        tr(
                            "لديك $overdueCount مهام متأخرة • ${prioritizedBookings.size} حجز يحتاج متابعة",
                            "$overdueCount overdue task(s) • ${prioritizedBookings.size} priority booking(s)"
                        )
                    } else {
                        tr(
                            "${prioritizedBookings.size} حجز أولوية • $openTasksCount مهمة مفتوحة",
                            "${prioritizedBookings.size} priority • $openTasksCount open task(s)"
                        )
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (overdueCount > 0) crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = {
                    editingTaskId = null
                    showTaskSheet = true
                },
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = studioTheme.accent,
                    contentColor = studioTheme.onAccent
                ),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("add_followup_task_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = tr("مهمة جديدة", "New Task"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Clean 2-Option Segmented Toggle: الأولوية | مهامي (unified with Bookings screen)
        StudioSegmentedControl(
            options = FollowUpSubTab.entries.map { tab ->
                val count = when (tab) {
                    FollowUpSubTab.AUTO_PRIORITY -> prioritizedBookings.size
                    FollowUpSubTab.MY_TASKS -> openTasksCount
                }
                val tabLabel = tab.displayLabel(appLanguage)
                StudioSegmentOption(
                    value = tab,
                    label = if (count > 0) "$tabLabel ($count)" else tabLabel,
                    icon = if (tab == FollowUpSubTab.AUTO_PRIORITY) {
                        Icons.Outlined.Schedule
                    } else {
                        Icons.Outlined.TaskAlt
                    },
                    tag = "followup_subtab_${tab.name.lowercase()}"
                )
            },
            selectedValue = activeSubTab,
            onSelect = { activeSubTab = it },
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        if (followUpsState is UiState.Loading && prioritizedBookings.isEmpty()) {
            StudioLoadingSkeleton(
                cardCount = 3,
                modifier = Modifier.padding(16.dp)
            )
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
                                StudioEmptyStateCard(
                                    icon = Icons.Outlined.TaskAlt,
                                    title = tr(
                                        "لا توجد جلسات اليوم أو حجوزات قادمة حالياً ✓",
                                        "No sessions today or upcoming bookings right now ✓"
                                    ),
                                    subtitle = tr(
                                        "ستظهر هنا تلقائياً حجوزات اليوم والأوردرات القادمة مرتّبة حسب الأقرب لمتابعتها بسهولة.",
                                        "Today's sessions and upcoming bookings appear here automatically, sorted by urgency."
                                    )
                                )
                            }
                        } else {
                            items(
                                items = smartPriorityItems,
                                key = { "prio_${it.booking.id}" },
                                contentType = { "priority_booking_card" }
                            ) { smartItem ->
                                val booking = smartItem.booking
                                val bookingPhones = remember(booking.clientPhone, booking.clientPhone2) {
                                    booking.resolvedPhones()
                                }
                                val isUpcoming = booking.statusEnum().isEditable &&
                                    booking.sessionDateMillis >= todayStartMillis
                                PriorityBookingFollowUpCard(
                                    booking = booking,
                                    currency = currency,
                                    hasPhone = bookingPhones.isNotEmpty(),
                                    isUpcomingSoon = isUpcoming,
                                    nowMillis = nowMillis,
                                    smartReasonLabel = smartItem.reasonLabel,
                                    smartActionLabel = smartItem.suggestedActionLabel,
                                    onWhatsApp = {
                                        val smartMsg = WhatsAppTemplates.pickSmartWhatsAppMessage(
                                            booking = booking,
                                            profile = profile,
                                            nowMillis = nowMillis
                                        ).message
                                        dispatchPhoneAction(
                                            context = context,
                                            clientName = booking.clientName,
                                            phones = bookingPhones,
                                            whatsappMessage = smartMsg
                                        ) { phonePickerRequest = it }
                                    },
                                    onCall = {
                                        dispatchPhoneAction(
                                            context = context,
                                            clientName = booking.clientName,
                                            phones = bookingPhones
                                        ) { phonePickerRequest = it }
                                    },
                                    onOpenReceipt = {
                                        if (
                                            smartItem.ctaType == SmartCtaType.COLLECT_PAYMENT ||
                                            smartItem.ctaType == SmartCtaType.CONFIRM_DEPOSIT ||
                                            smartItem.ctaType == SmartCtaType.DELIVERY
                                        ) {
                                            onOpenBookingFinanceById(booking.id)
                                        } else {
                                            onOpenBookingById(booking.id)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    FollowUpSubTab.MY_TASKS -> {
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(
                                    items = FollowUpFilter.entries,
                                    key = { it.name },
                                    contentType = { "followup_filter_chip" }
                                ) { filter ->
                                    val baseLabel = filter.displayLabel(appLanguage)
                                    val label = if (filter == FollowUpFilter.OVERDUE && overdueCount > 0) {
                                        "$baseLabel ($overdueCount)"
                                    } else {
                                        baseLabel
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
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = followUpsState.message,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        OutlinedButton(
                                            onClick = onRetry,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.testTag("followups_retry_button")
                                        ) {
                                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(tr("إعادة المحاولة", "Retry"))
                                        }
                                    }
                                }
                            }
                        } else if (filteredTasks.isEmpty()) {
                            item {
                                StudioEmptyStateCard(
                                    icon = Icons.Outlined.TaskAlt,
                                    title = when (selectedFilter) {
                                        FollowUpFilter.OVERDUE -> tr("ممتاز! لا توجد مهام متأخرة", "Great! No overdue tasks")
                                        FollowUpFilter.DONE -> tr("لا توجد مهام مكتملة بعد", "No completed tasks yet")
                                        else -> tr("لا توجد مهام متابعة مضافة حالياً", "No follow-up tasks added yet")
                                    },
                                    subtitle = tr(
                                        "أضف تذكيراً سريعاً لمتابعة العربون، إرسال الصور، أو تأكيد موعد السيشن.",
                                        "Add a quick reminder for deposit collection, photo delivery, or shoot confirmation."
                                    ),
                                    actionContent = {
                                        OutlinedButton(
                                            onClick = {
                                                editingTaskId = null
                                                showTaskSheet = true
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.testTag("empty_add_followup_button")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(tr("إضافة مهمة متابعة", "Add Follow-Up Task"))
                                        }
                                    }
                                )
                            }
                        } else {
                            items(
                                items = filteredTasks,
                                key = { it.id },
                                contentType = { "followup_task_card" }
                            ) { task ->
                                val linkedBooking = bookingsById[task.bookingId]
                                val linkedPhones = linkedBooking?.resolvedPhones().orEmpty()
                                val taskPhones = linkedPhones.ifEmpty {
                                    StudioPhoneUtils.extractPhones(task.clientPhone)
                                }
                                FollowUpTaskCard(
                                    task = task,
                                    nowMillis = nowMillis,
                                    hasPhone = taskPhones.isNotEmpty(),
                                    onToggleDone = { checked ->
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onToggleDone(task, checked)
                                    },
                                    onCall = {
                                        dispatchPhoneAction(
                                            context = context,
                                            clientName = task.clientName,
                                            phones = taskPhones
                                        ) { phonePickerRequest = it }
                                    },
                                    onWhatsApp = {
                                        val waMsg = linkedBooking?.let {
                                            WhatsAppTemplates.pickSmartWhatsAppMessage(it, profile, nowMillis).message
                                        }.orEmpty()
                                        dispatchPhoneAction(
                                            context = context,
                                            clientName = task.clientName,
                                            phones = taskPhones,
                                            whatsappMessage = waMsg
                                        ) { phonePickerRequest = it }
                                    },
                                    onEdit = {
                                        editingTaskId = task.id
                                        showTaskSheet = true
                                    },
                                    onDelete = { onDeleteTask(task) },
                                    onOpenLinkedBooking = if (task.bookingId.isNotBlank() && linkedBooking != null) {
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
        val quickLinkBookings = remember(bookings, todayStartMillis) {
            val active = bookings.filter { it.statusEnum() != BookingStatus.CANCELLED }
            val upcoming = active
                .filter { it.sessionDateMillis >= todayStartMillis }
                .sortedBy { it.sessionDateMillis }
            val past = active
                .filter { it.sessionDateMillis < todayStartMillis }
                .sortedByDescending { it.sessionDateMillis }
            upcoming + past
        }
        FollowUpEditorSheet(
            initial = editingTask,
            activeBookings = quickLinkBookings,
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
private fun PriorityBookingFollowUpCard(
    booking: Booking,
    currency: String,
    hasPhone: Boolean,
    isUpcomingSoon: Boolean,
    nowMillis: Long,
    smartReasonLabel: String = "",
    smartActionLabel: String = "",
    onWhatsApp: () -> Unit,
    onCall: () -> Unit,
    onOpenReceipt: () -> Unit
) {
    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
    val remaining = booking.remainingAmount()
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val countdownText = remember(booking.sessionDateMillis, booking.hasExplicitTime, nowMillis, appLanguage) {
        BookingAutoLifecycleLogic.formatSmartCountdownArabic(
            sessionMillis = booking.sessionDateMillis,
            hasExplicitTime = booking.hasExplicitTime,
            nowMillis = nowMillis
        ).let { if (appLanguage.isEnglish) it else it.replace("AM", "ص").replace("PM", "م") }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("priority_followup_booking_${booking.id}"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isUpcomingSoon) studioTheme.accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isUpcomingSoon) {
                        Surface(
                            color = studioTheme.accent.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(13.dp))
                                Text(
                                    text = countdownText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = LocalStudioTheme.current.accentText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (remaining > 0.0) {
                        Surface(
                            color = amber.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Outlined.Payments, contentDescription = null, tint = amber, modifier = Modifier.size(13.dp))
                                Text(
                                    text = tr(
                                        "متبقي ${ReceiptGenerator.formatMoney(remaining, currency)}",
                                        "Due ${ReceiptGenerator.formatMoney(remaining, currency)}"
                                    ),
                                    fontFamily = MoneyFontFamily,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = amber,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
                Text(
                    text = receiptLabel(booking.receiptNumber),
                    fontFamily = MoneyFontFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = booking.clientName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(ownDirection(booking.packageName))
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
                if (smartReasonLabel.isNotBlank()) {
                    Text(
                        text = smartReasonLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalStudioTheme.current.accentText,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = tr("واتساب", "WhatsApp"),
                    tint = emerald,
                    onClick = onWhatsApp,
                    tag = "prio_whatsapp_${booking.id}",
                    modifier = Modifier.weight(1f)
                )
                if (hasPhone) {
                    QuickActionPill(
                        icon = Icons.Filled.Call,
                        label = tr("اتصال", "Call"),
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onCall,
                        tag = "prio_call_${booking.id}",
                        modifier = Modifier.weight(1f)
                    )
                }
                val receiptButtonLabel = if (
                    smartActionLabel.isBlank() ||
                    smartActionLabel == "رسالة ذكية" ||
                    smartActionLabel == "واتساب" ||
                    smartActionLabel == "WhatsApp"
                ) {
                    tr("الإيصال", "Receipt")
                } else {
                    smartActionLabel
                }
                QuickActionPill(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    label = receiptButtonLabel,
                    tint = studioTheme.accentText,
                    onClick = onOpenReceipt,
                    tag = "prio_receipt_${booking.id}",
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun FollowUpTaskCard(
    task: FollowUpTask,
    nowMillis: Long,
    hasPhone: Boolean,
    onToggleDone: (Boolean) -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLinkedBooking: (() -> Unit)?
) {
    val appLanguage = LocalAppLanguage.current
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
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (overdue) 1.5.dp else 1.dp,
            color = if (overdue) crimson.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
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
                IconButton(onClick = onEdit, modifier = Modifier.size(36.dp).testTag("edit_followup_${task.id}")) {
                    Icon(Icons.Outlined.Edit, contentDescription = tr("تعديل المهمة", "Edit Task"), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp).testTag("delete_followup_${task.id}")) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = tr("حذف المهمة", "Delete Task"), tint = crimson, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = stageBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = stage.displayLabel(appLanguage),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = stageFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Surface(color = prioBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = priority.displayLabel(appLanguage),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = prioFg,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (overdue) {
                    Surface(color = crimson.copy(alpha = 0.15f), shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, contentDescription = tr("متأخرة", "Overdue"), tint = crimson, modifier = Modifier.size(13.dp))
                            Text(
                                text = formatOverdueLabel(task.dueDateMillis, nowMillis),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = crimson,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else if (task.done) {
                    Surface(color = emerald.copy(alpha = 0.15f), shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = tr("تمت", "Done"), tint = emerald, modifier = Modifier.size(13.dp))
                            Text(
                                text = tr("مكتملة", "Done"),
                                style = MaterialTheme.typography.labelSmall,
                                color = emerald,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    Icons.Outlined.CalendarMonth,
                    contentDescription = null,
                    tint = if (overdue) crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${ReceiptGenerator.formatSessionShortDate(task.dueDateMillis)} • ${ReceiptGenerator.formatSessionTime(task.dueDateMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (overdue) crimson else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionPill(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = tr("واتساب", "WhatsApp"),
                    tint = emerald,
                    onClick = onWhatsApp,
                    tag = "followup_whatsapp_${task.id}",
                    modifier = Modifier.weight(1f)
                )
                if (hasPhone) {
                    QuickActionPill(
                        icon = Icons.Filled.Call,
                        label = tr("اتصال", "Call"),
                        tint = MaterialTheme.colorScheme.primary,
                        onClick = onCall,
                        tag = "followup_call_${task.id}",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (onOpenLinkedBooking != null) {
                    QuickActionPill(
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        label = tr("الحجز", "Booking"),
                        tint = LocalStudioTheme.current.accent,
                        onClick = onOpenLinkedBooking,
                        tag = "followup_open_booking_${task.id}",
                        modifier = Modifier.weight(1f)
                    )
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
    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (initial == null) tr("إضافة مهمة متابعة عميل", "Add Client Follow-Up Task") else tr("تعديل مهمة المتابعة", "Edit Follow-Up Task"),
                style = MaterialTheme.typography.titleLarge
            )

            if (activeBookings.isNotEmpty() && initial == null) {
                Text(
                    text = tr("ربط سريع بحجز حالي (اختياري):", "Quick link to an existing booking (optional):"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(activeBookings.take(10), key = { it.id }) { booking ->
                        val picked = bookingId == booking.id
                        FilterChip(
                            selected = picked,
                            onClick = {
                                if (picked) {
                                    bookingId = ""
                                } else {
                                    bookingId = booking.id
                                    clientName = booking.clientName
                                    clientPhone = booking.clientPhone
                                }
                            },
                            label = { Text("${booking.clientName} (#${booking.receiptNumber})") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = studioTheme.accent,
                                selectedLabelColor = studioTheme.onAccent
                            )
                        )
                    }
                }
            }

            OutlinedTextField(
                value = clientName,
                onValueChange = { updated ->
                    val next = updated.take(100)
                    clientName = next
                    if (bookingId.isNotBlank()) {
                        val linked = activeBookings.firstOrNull { it.id == bookingId }
                        if (linked != null && !linked.clientName.equals(next.trim(), ignoreCase = true)) {
                            bookingId = ""
                        }
                    }
                },
                label = { Text(tr("اسم العميل *", "Client Name *")) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("followup_sheet_client_input")
            )
            OutlinedTextField(
                value = clientPhone,
                onValueChange = { clientPhone = StudioDigits.normalizeToLatin(it).take(30) },
                label = { Text(tr("رقم هاتف العميل", "Client Phone")) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text(tr("مرحلة المتابعة", "Follow-Up Stage"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FollowUpStage.entries) { candidate ->
                    FilterChip(
                        selected = stage == candidate,
                        onClick = { stage = candidate },
                        label = { Text(candidate.displayLabel(appLanguage)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
                        )
                    )
                }
            }

            Text(tr("الأولوية", "Priority"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FollowUpPriority.entries.forEach { candidate ->
                    FilterChip(
                        selected = priority == candidate,
                        onClick = { priority = candidate },
                        label = { Text(candidate.displayLabel(appLanguage)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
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
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(ReceiptGenerator.formatSessionShortDate(dueMillis), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    shape = RoundedCornerShape(16.dp),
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
                label = { Text(tr("ملاحظة المتابعة", "Follow-Up Note")) },
                minLines = 2,
                shape = RoundedCornerShape(16.dp),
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
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = studioTheme.accent,
                    contentColor = studioTheme.onAccent
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("followup_sheet_save_button")
            ) {
                Text(
                    if (initial == null) tr("حفظ مهمة المتابعة", "Save Follow-Up Task") else tr("تحديث المهمة", "Update Task"),
                    fontWeight = FontWeight.Bold
                )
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
                ) { Text(tr("تأكيد", "Confirm")) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
        ) { DatePicker(state = state) }
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(initialHour = selectedHour, initialMinute = selectedMinute, is24Hour = false)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text(tr("توقيت المتابعة", "Follow-Up Time")) },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    selectedHour = state.hour
                    selectedMinute = state.minute
                    showTimePicker = false
                }) { Text(tr("تأكيد", "Confirm")) }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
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
    val diffDays = TimeUnit.MILLISECONDS.toDays((nowMillis - dueMillis).coerceAtLeast(0L)).toInt()
    return when {
        diffHours < 1L -> AppLocalization.tr("متأخرة الآن", "Overdue now")
        diffHours < 24L -> AppLocalization.tr("متأخرة $diffHours س", "Overdue ${diffHours}h")
        else -> AppLocalization.tr(
            "متأخرة ${BookingAutoLifecycleLogic.formatArabicDaysCount(diffDays)}",
            "Overdue ${BookingAutoLifecycleLogic.formatArabicDaysCount(diffDays)}"
        )
    }
}
