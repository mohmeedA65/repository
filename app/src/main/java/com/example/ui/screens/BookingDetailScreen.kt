package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Sync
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DeliveryStage
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.data.FollowUpTask
import com.example.data.PaymentMethod
import com.example.data.ReminderOption
import com.example.data.StudioDigits
import com.example.data.StudioProfile
import com.example.receipt.InstalledWhatsAppApp
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.components.DeliveryWorkflowCard
import com.example.ui.components.EditorialReceiptCard
import com.example.ui.components.PaymentHistoryCard
import com.example.ui.components.PhoneActionPickerDialog
import com.example.ui.components.PhonePickerRequest
import com.example.ui.components.WhatsAppTemplatesSheet
import com.example.ui.components.WhatsAppVariantPickerDialog
import com.example.ui.components.addBookingToPhoneCalendar
import com.example.ui.components.dispatchPhoneAction
import com.example.ui.components.followUpStageColors
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioEmerald
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingDetailScreen(
    booking: Booking,
    linkedTasks: List<FollowUpTask>,
    profile: StudioProfile,
    isSyncingSheets: Boolean = false,
    isSaving: Boolean = false,
    onSyncPendingNow: () -> Unit = {},
    onBack: () -> Unit,
    onEditBooking: (Booking) -> Unit,
    onRecordPayment: (Booking, Double, PaymentMethod?) -> Unit,
    onUpdateDelivery: (Booking, DeliveryStage, String) -> Unit = { _, _, _ -> },
    onReopenBooking: (Booking) -> Unit,
    onAddFollowUpTask: (FollowUpTask) -> Unit,
    onToggleFollowUpTask: (FollowUpTask, Boolean) -> Unit,
    onDeleteFollowUpTask: (FollowUpTask) -> Unit,
    onUpdateStatus: (Booking, BookingStatus) -> Unit,
    onUpdateReminder: (String, Long) -> Unit,
    onDeleteBooking: (Booking) -> Unit,
    onShareFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status = booking.statusEnum()
    val isEditable = status.isEditable
    val canCollectPayment = status != BookingStatus.CANCELLED && booking.remainingAmount() > 0.0
    val currency = profile.currency.ifBlank { "ج.م" }

    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    val indigo = semanticIndigoColor()

    var isExportingReceipt by remember { mutableStateOf(false) }
    var showPaymentDialog by rememberSaveable { mutableStateOf(false) }
    var showCompleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showReopenConfirm by rememberSaveable { mutableStateOf(false) }
    var showCancelConfirm by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showAddTaskDialog by rememberSaveable { mutableStateOf(false) }
    var showWhatsAppTemplates by rememberSaveable { mutableStateOf(false) }
    var phonePickerRequest by remember { mutableStateOf<PhonePickerRequest?>(null) }
    var pendingWhatsAppVariants by remember { mutableStateOf<List<InstalledWhatsAppApp>?>(null) }
    val resolvedPhones = remember(booking.clientPhone, booking.clientPhone2) {
        booking.resolvedPhones()
    }

    val launchWhatsAppShare: (String?) -> Unit = { targetPkg ->
        if (!isExportingReceipt) {
            isExportingReceipt = true
            scope.launch {
                val ok = ReceiptGenerator.shareReceiptToWhatsAppAsync(
                    context = context,
                    booking = booking,
                    profile = profile,
                    targetPackage = targetPkg
                )
                isExportingReceipt = false
                if (!ok) onShareFeedback("تعذر فتح واتساب لمشاركة الإيصال")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Action Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("detail_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                }
                Text(
                    text = "إيصال ومتابعة العميل",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            Row {
                if (resolvedPhones.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            dispatchPhoneAction(
                                context = context,
                                clientName = booking.clientName,
                                phones = resolvedPhones
                            ) { phonePickerRequest = it }
                        },
                        modifier = Modifier.testTag("detail_call_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = "اتصال بالعميل", tint = emerald)
                    }
                }
                if (isEditable) {
                    IconButton(
                        onClick = { onEditBooking(booking) },
                        modifier = Modifier.testTag("detail_edit_button")
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "تعديل الحجز")
                    }
                }
                IconButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.testTag("detail_delete_button")
                ) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "حذف الحجز", tint = crimson)
                }
            }
        }

        // Official ReceiptPaper Card with Async HD Share PNG, WhatsApp & Save to Gallery
        EditorialReceiptCard(
            booking = booking,
            profile = profile,
            isExporting = isExportingReceipt,
            onShareImage = {
                if (!isExportingReceipt) {
                    isExportingReceipt = true
                    scope.launch {
                        val ok = ReceiptGenerator.shareReceiptImageAsync(context, booking, profile)
                        isExportingReceipt = false
                        if (!ok) onShareFeedback("تعذر تجهيز صورة الإيصال للمشاركة")
                    }
                }
            },
            onShareWhatsApp = {
                if (!isExportingReceipt) {
                    val installedWa = ReceiptGenerator.getInstalledWhatsAppApps(context)
                    if (installedWa.size >= 2) {
                        pendingWhatsAppVariants = installedWa
                    } else {
                        launchWhatsAppShare(installedWa.firstOrNull()?.packageName)
                    }
                }
            },
            onSaveToGallery = {
                if (!isExportingReceipt) {
                    isExportingReceipt = true
                    scope.launch {
                        val res = ReceiptGenerator.saveReceiptToGalleryAsync(context, booking, profile)
                        isExportingReceipt = false
                        onShareFeedback(
                            res.getOrElse { "تعذر حفظ الإيصال: ${it.message ?: "خطأ غير متوقع"}" }
                        )
                    }
                }
            }
        )

        // Quick Client Tools Row: WhatsApp Templates + Add to Phone Calendar (zero permissions)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { showWhatsAppTemplates = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, emerald),
                modifier = Modifier.weight(1f).height(48.dp).testTag("detail_wa_templates_button")
            ) {
                Icon(Icons.Outlined.Chat, contentDescription = null, tint = emerald, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("قوالب واتساب", color = emerald, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = {
                    val ok = addBookingToPhoneCalendar(context, booking, profile)
                    if (!ok) onShareFeedback("لم يتم العثور على تطبيق تقويم على الهاتف")
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, studioTheme.accent),
                modifier = Modifier.weight(1f).height(48.dp).testTag("detail_add_phone_calendar_button")
            ) {
                Icon(Icons.Outlined.Event, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("تقويم الهاتف", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (booking.location.isNotBlank()) {
            OutlinedButton(
                onClick = {
                    val ok = ReceiptGenerator.openLocationInGoogleMaps(context, booking.location)
                    if (!ok) onShareFeedback("تعذر فتح الموقع على خرائط جوجل")
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, indigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("detail_open_maps_button")
            ) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = indigo, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "خرائط جوجل: ${booking.location.trim()}",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Google Sheets Sync Status Strip (shown when Sheets is configured or booking has synced history)
        if (profile.googleSheetsUrl.isNotBlank() || booking.syncedToSheet) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = if (booking.syncedToSheet && !booking.pendingSync) {
                    emerald.copy(alpha = 0.12f)
                } else {
                    amber.copy(alpha = 0.14f)
                },
                border = BorderStroke(
                    1.dp,
                    if (booking.syncedToSheet && !booking.pendingSync) {
                        emerald.copy(alpha = 0.4f)
                    } else {
                        amber.copy(alpha = 0.45f)
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (booking.syncedToSheet && !booking.pendingSync) {
                                Icons.Outlined.CloudDone
                            } else {
                                Icons.Outlined.CloudOff
                            },
                            contentDescription = null,
                            tint = if (booking.syncedToSheet && !booking.pendingSync) emerald else amber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (booking.syncedToSheet && !booking.pendingSync) {
                                "متزامن مع Google Sheets ✓"
                            } else {
                                "محفوظ في Firestore • بانتظار المزامنة مع Google Sheets"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (booking.syncedToSheet && !booking.pendingSync) emerald else amber
                        )
                    }
                    if (booking.pendingSync || !booking.syncedToSheet) {
                        TextButton(
                            onClick = onSyncPendingNow,
                            enabled = !isSyncingSheets,
                            modifier = Modifier.testTag("detail_sync_now_button")
                        ) {
                            Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isSyncingSheets) "جاري..." else "مزامنة الآن")
                        }
                    }
                }
            }
        }

        // Quick Financial Settlement Card (Available for BOTH active AND COMPLETED bookings with balance due)
        if (canCollectPayment) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = amber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, amber.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "تحصيل دفعة أو المتبقي",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "المتبقي حالياً: ${ReceiptGenerator.formatMoney(booking.remainingAmount(), currency)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = amber
                        )
                    }
                    Button(
                        onClick = { showPaymentDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald),
                        modifier = Modifier.testTag("record_payment_button")
                    ) {
                        Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تسجيل دفع", color = Color.White)
                    }
                }
            }
        }

        // Payment History Card
        PaymentHistoryCard(booking = booking, currency = currency)

        // Post-Production Editing & Delivery Workflow Stepper Card
        if (status != BookingStatus.CANCELLED) {
            DeliveryWorkflowCard(
                booking = booking,
                onUpdateDelivery = { stage, link -> onUpdateDelivery(booking, stage, link) },
                onSendGalleryWhatsApp = { link ->
                    val studio = profile.studioName.ifBlank { "استوديو فاروق" }
                    val msg = "أهلاً أ/ ${booking.clientName} 🎉📸\nصورك من $studio أصبحت جاهزة للتحميل بأعلى جودة:\n$link\nنتمنى أن تنال إعجابك 🤍"
                    dispatchPhoneAction(
                        context = context,
                        clientName = booking.clientName,
                        phones = resolvedPhones,
                        whatsappMessage = msg
                    ) { phonePickerRequest = it }
                }
            )
        }

        // Session Reminder Card (for active bookings)
        if (isEditable) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.NotificationsActive,
                            contentDescription = null,
                            tint = studioTheme.accent,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "تذكير قبل موعد السيشن",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReminderOption.entries) { option ->
                            FilterChip(
                                selected = booking.reminderMinutesBefore == option.minutes,
                                onClick = { onUpdateReminder(booking.id, option.minutes) },
                                label = { Text(option.arabicLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = studioTheme.accent,
                                    selectedLabelColor = studioTheme.onAccent
                                ),
                                modifier = Modifier.testTag("detail_reminder_${option.minutes}")
                            )
                        }
                    }
                }
            }
        }

        // Unified Follow-Up Tasks Card (Single source of truth synced with Follow-Up tab)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "مهام متابعة هذا الحجز (${linkedTasks.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (status != BookingStatus.CANCELLED) {
                        TextButton(
                            onClick = { showAddTaskDialog = true },
                            modifier = Modifier.testTag("detail_schedule_followup_button")
                        ) {
                            Icon(Icons.Outlined.AddTask, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("إضافة مهمة")
                        }
                    }
                }

                if (booking.followUpNote.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "ملاحظة مسجلة: ${booking.followUpNote}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (status == BookingStatus.CANCELLED) {
                    Text(
                        text = "تم إلغاء هذا الحجز وإغلاقه. يمكنك حذفه أو الاحتفاظ بالإيصال في الأرشيف.",
                        style = MaterialTheme.typography.bodySmall,
                        color = crimson
                    )
                } else if (linkedTasks.isEmpty()) {
                    Text(
                        text = "لا توجد مهام متابعة مرتبطة بهذا الحجز حالياً. أضف مهمة لتأكيد الموعد أو تسليم الصور.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    linkedTasks.forEach { task ->
                        val stage = task.stageEnum()
                        val (stageBg, stageFg) = followUpStageColors(stage)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = task.done,
                                    onCheckedChange = { checked -> onToggleFollowUpTask(task, checked) },
                                    colors = CheckboxDefaults.colors(checkedColor = StudioEmerald),
                                    modifier = Modifier.testTag("detail_task_checkbox_${task.id}")
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.note.ifBlank { stage.arabicLabel },
                                        style = MaterialTheme.typography.bodyMedium,
                                        textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(color = stageBg, shape = RoundedCornerShape(6.dp)) {
                                            Text(
                                                text = stage.arabicLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = stageFg,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = ReceiptGenerator.formatSessionShortDate(task.dueDateMillis),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteFollowUpTask(task) },
                                    modifier = Modifier.testTag("detail_task_delete_${task.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "حذف المهمة",
                                        tint = crimson,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Lifecycle Status Controls (Active + Reopen Completed)
        if (isEditable) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "تحديث حالة السيشن",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (status != BookingStatus.IN_PROGRESS) {
                        OutlinedButton(
                            onClick = { onUpdateStatus(booking, BookingStatus.IN_PROGRESS) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, indigo),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("mark_in_progress_button")
                        ) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = indigo, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("بدء تنفيذ السيشن الآن (جاري التنفيذ)", color = indigo)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { showCompleteConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mark_completed_button")
                        ) {
                            Text("إكمال السيشن ✓", color = Color.White)
                        }
                        OutlinedButton(
                            onClick = { showCancelConfirm = true },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, crimson),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mark_cancelled_button")
                        ) {
                            Text("إلغاء الحجز", color = crimson)
                        }
                    }
                }
            }
        } else if (status == BookingStatus.COMPLETED) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "الحجز مكتمل ✓",
                        style = MaterialTheme.typography.titleMedium,
                        color = emerald
                    )
                    Text(
                        text = "يمكنك تسجيل أي دفعات متبقية أعلاه، أو إعادة فتح الحجز لتعديل بياناته أو موعده.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { showReopenConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, studioTheme.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reopen_completed_booking_button")
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إعادة فتح الحجز (جاري التنفيذ)", color = studioTheme.accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(36.dp))
    }

    if (showPaymentDialog) {
        var amountInput by rememberSaveable(booking.id, booking.depositAmount, showPaymentDialog) {
            mutableStateOf(GoogleSheetsSyncClient.formatNumericString(booking.remainingAmount()))
        }
        var selectedMethod by rememberSaveable(booking.id, showPaymentDialog) {
            mutableStateOf(booking.paymentMethodEnum())
        }
        val remainingNow = booking.remainingAmount()
        val parsedAmount = StudioDigits.parseNumberOrZero(amountInput)
        val isOverpayment = parsedAmount > remainingNow + 0.01 && remainingNow >= 0.0
        AlertDialog(
            onDismissRequest = { showPaymentDialog = false },
            title = { Text("تسجيل دفعة جديدة") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "المبلغ المتبقي حالياً: ${ReceiptGenerator.formatMoney(remainingNow, currency)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (remainingNow > 0.0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = kotlin.math.abs(parsedAmount - remainingNow / 2.0) < 0.01,
                                onClick = {
                                    amountInput = GoogleSheetsSyncClient.formatNumericString(remainingNow / 2.0)
                                },
                                label = { Text("50% (${ReceiptGenerator.formatNumberLatin(remainingNow / 2.0)})") }
                            )
                            FilterChip(
                                selected = kotlin.math.abs(parsedAmount - remainingNow) < 0.01,
                                onClick = {
                                    amountInput = GoogleSheetsSyncClient.formatNumericString(remainingNow)
                                },
                                label = { Text("سداد كامل المتبقي") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                        label = { Text("المبلغ المدفوع الآن ($currency)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("payment_dialog_amount_input")
                    )
                    if (isOverpayment) {
                        Text(
                            text = "تنبيه: المبلغ المدخل أكبر من المتبقي المستحق على العميل.",
                            style = MaterialTheme.typography.labelSmall,
                            color = amber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text("طريقة الدفع:", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PaymentMethod.entries) { method ->
                            FilterChip(
                                selected = selectedMethod == method,
                                onClick = { selectedMethod = method },
                                label = { Text(method.arabicLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = studioTheme.accent,
                                    selectedLabelColor = studioTheme.onAccent
                                )
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (parsedAmount > 0.0) {
                            onRecordPayment(booking, parsedAmount, selectedMethod)
                        }
                        showPaymentDialog = false
                    },
                    enabled = parsedAmount > 0.0 && !isSaving,
                    modifier = Modifier.testTag("confirm_payment_dialog_button")
                ) { Text("تأكيد الدفع") }
            },
            dismissButton = {
                TextButton(onClick = { showPaymentDialog = false }) { Text("إلغاء") }
            }
        )
    }

    if (showWhatsAppTemplates) {
        WhatsAppTemplatesSheet(
            booking = booking,
            profile = profile,
            onDismiss = { showWhatsAppTemplates = false },
            onSelectTemplate = { tpl ->
                showWhatsAppTemplates = false
                dispatchPhoneAction(
                    context = context,
                    clientName = booking.clientName,
                    phones = resolvedPhones,
                    whatsappMessage = tpl.message
                ) { phonePickerRequest = it }
            }
        )
    }

    if (showAddTaskDialog) {
        var taskNote by rememberSaveable(booking.id, showAddTaskDialog) { mutableStateOf("") }
        var taskStage by rememberSaveable(booking.id, showAddTaskDialog) {
            mutableStateOf(
                when {
                    status == BookingStatus.COMPLETED -> FollowUpStage.POST_DELIVERY
                    booking.remainingAmount() > 0.0 && booking.depositAmount <= 0.0 -> FollowUpStage.DEPOSIT_REMINDER
                    else -> FollowUpStage.BEFORE_EVENT
                }
            )
        }
        var taskPriority by rememberSaveable(booking.id, showAddTaskDialog) { mutableStateOf(FollowUpPriority.HIGH) }
        var taskDueMillis by rememberSaveable(booking.id, showAddTaskDialog) {
            mutableLongStateOf(System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
        }
        var showTaskDatePicker by rememberSaveable { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddTaskDialog = false },
            title = { Text("إضافة مهمة متابعة للحجز") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(FollowUpStage.entries) { stageOpt ->
                            FilterChip(
                                selected = taskStage == stageOpt,
                                onClick = { taskStage = stageOpt },
                                label = { Text(stageOpt.arabicLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = studioTheme.accent,
                                    selectedLabelColor = studioTheme.onAccent
                                )
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FollowUpPriority.entries.forEach { prio ->
                            FilterChip(
                                selected = taskPriority == prio,
                                onClick = { taskPriority = prio },
                                label = { Text(prio.arabicLabel) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = studioTheme.accent,
                                    selectedLabelColor = studioTheme.onAccent
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showTaskDatePicker = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تاريخ المتابعة: ${ReceiptGenerator.formatSessionDate(taskDueMillis)}")
                    }
                    OutlinedTextField(
                        value = taskNote,
                        onValueChange = { taskNote = it.take(400) },
                        label = { Text("تفاصيل المهمة (مثال: تأكيد اللوكيشن / تسليم الألبوم)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth().testTag("detail_add_task_note_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddFollowUpTask(
                            FollowUpTask(
                                bookingId = booking.id,
                                clientName = booking.clientName,
                                clientPhone = booking.clientPhone,
                                dueDateMillis = taskDueMillis,
                                stage = taskStage.name,
                                priority = taskPriority.name,
                                done = false,
                                note = taskNote.trim().ifBlank { "متابعة حجز ${booking.packageName} (#${booking.receiptNumber})" }
                            )
                        )
                        showAddTaskDialog = false
                    },
                    modifier = Modifier.testTag("detail_add_task_confirm_button")
                ) { Text("حفظ المهمة") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTaskDialog = false }) { Text("إلغاء") }
            }
        )

        if (showTaskDatePicker) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = localMillisToUtcMidnight(taskDueMillis)
            )
            DatePickerDialog(
                onDismissRequest = { showTaskDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { utcMillis ->
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = utcMillis
                            }
                            taskDueMillis = Calendar.getInstance().apply {
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, 12)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                        }
                        showTaskDatePicker = false
                    }) { Text("تأكيد") }
                },
                dismissButton = { TextButton(onClick = { showTaskDatePicker = false }) { Text("إلغاء") } }
            ) { DatePicker(state = state) }
        }
    }

    if (showCompleteConfirm) {
        val rem = booking.remainingAmount()
        AlertDialog(
            onDismissRequest = { showCompleteConfirm = false },
            title = { Text("تأكيد إكمال السيشن") },
            text = {
                Text(
                    if (rem > 0.0) {
                        "تنبيه: ما زال هناك مبلغ متبقي قدره ${ReceiptGenerator.formatMoney(rem, currency)} على هذا الحجز. يمكنك إكمال السيشن الآن وتسجيل الدفع لاحقاً عند الاستلام."
                    } else {
                        "هل تريد تحويل حالة حجز ${booking.clientName} إلى مكتمل؟"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCompleteConfirm = false
                        onUpdateStatus(booking, BookingStatus.COMPLETED)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald)
                ) { Text("نعم، إكمال السيشن", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showCompleteConfirm = false }) { Text("تراجع") }
            }
        )
    }

    if (showReopenConfirm) {
        AlertDialog(
            onDismissRequest = { showReopenConfirm = false },
            title = { Text("إعادة فتح الحجز") },
            text = { Text("سيتم تحويل الحجز إلى \"جاري التنفيذ\" لتتمكن من تعديل تفاصيله أو جدوله.") },
            confirmButton = {
                Button(
                    onClick = {
                        showReopenConfirm = false
                        onReopenBooking(booking)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent)
                ) { Text("إعادة فتح", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showReopenConfirm = false }) { Text("إلغاء") }
            }
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text("تأكيد إلغاء الحجز") },
            text = { Text("هل أنت متأكد من إلغاء حجز ${booking.clientName}؟ سيتم إيقاف تنبيه موعد السيشن وإغلاق تعديل الحجز.") },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelConfirm = false
                        onUpdateStatus(booking, BookingStatus.CANCELLED)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text("نعم، إلغاء الحجز", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text("تراجع") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف الحجز نهائياً") },
            text = { Text("هل تريد حذف سجل الحجز والإيصال #${booking.receiptNumber} وجميع مهام المتابعة المرتبطة به نهائياً؟") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteBooking(booking)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text("حذف نهائي", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("إلغاء") }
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

    pendingWhatsAppVariants?.let { apps ->
        WhatsAppVariantPickerDialog(
            apps = apps,
            onSelectApp = { selected ->
                pendingWhatsAppVariants = null
                launchWhatsAppShare(selected.packageName)
            },
            onDismiss = { pendingWhatsAppVariants = null }
        )
    }
}
