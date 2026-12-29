package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TaskAlt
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
import androidx.compose.runtime.LaunchedEffect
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
import com.example.contacts.SaveToContactsButton
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentStatus
import com.example.ui.components.CrewStatusCard
import com.example.ui.components.UnassignedCrewCard
import com.example.ui.components.MyAssignmentCard
import com.example.data.LocalStudioPermissions
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.ConnectedDevice
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.data.FollowUpTask
import com.example.data.PaymentEntry
import com.example.data.PaymentMethod
import com.example.data.PendingPayment
import com.example.data.ReminderOption
import com.example.data.StudioDigits
import com.example.data.StudioProfile
import com.example.location.GeofenceRuntimeSnapshot
import com.example.receipt.InstalledWhatsAppApp
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.components.BookingStatusBadge
import com.example.ui.components.EditorialReceiptCard
import com.example.ui.components.PaidAmountReviewCard
import com.example.ui.components.PaymentHistoryCard
import com.example.ui.components.PaymentLedgerCard
import com.example.ui.components.PhoneActionPickerDialog
import com.example.ui.components.PhonePickerRequest
import com.example.ui.components.StudioDesignTokens
import com.example.ui.components.StudioInlineStatusBanner
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.StudioSegmentOption
import com.example.ui.components.StudioSegmentedControl
import com.example.ui.components.VenueLocationTrackingCard
import com.example.ui.components.WhatsAppTemplatesSheet
import com.example.ui.components.WhatsAppVariantPickerDialog
import com.example.ui.components.addBookingToPhoneCalendar
import com.example.ui.components.dispatchPhoneAction
import com.example.ui.components.followUpStageColors
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedCurrency
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioEmerald
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

private enum class BookingDetailTab {
    RECEIPT,
    FINANCE_DELIVERY,
    FOLLOWUP_STATUS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingDetailScreen(
    booking: Booking,
    linkedTasks: List<FollowUpTask>,
    profile: StudioProfile,
    isSyncingSheets: Boolean = false,
    isSaving: Boolean = false,
    openFinanceInitially: Boolean = false,
    onSyncPendingNow: () -> Unit = {},
    onBack: () -> Unit,
    onEditBooking: (Booking) -> Unit,
    onDuplicateBooking: ((Booking) -> Unit)? = null,
    onRecordPayment: (Booking, Double, PaymentMethod?) -> Unit,
    paidAmountToReview: PendingPayment? = null,
    onAnswerPaidAmount: (PendingPayment, Boolean) -> Unit = { _, _ -> },
    paymentEntries: List<PaymentEntry> = emptyList(),
    /** Other orders with this receipt number, made on two phones without internet. */
    sameReceipt: List<Booking> = emptyList(),
    onGiveNewReceipt: () -> Unit = {},
    onReopenBooking: (Booking) -> Unit,
    onAddFollowUpTask: (FollowUpTask) -> Unit,
    onToggleFollowUpTask: (FollowUpTask, Boolean) -> Unit,
    onDeleteFollowUpTask: (FollowUpTask) -> Unit,
    onUpdateStatus: (Booking, BookingStatus) -> Unit,
    onUpdateReminder: (String, Long) -> Unit,
    onDeleteBooking: (Booking) -> Unit,
    onShareFeedback: (String) -> Unit,
    localMemberKey: String = "",
    isLocationAutoTrackingEnabled: Boolean = true,
    hasForegroundLocationPermission: Boolean = false,
    hasBackgroundLocationPermission: Boolean = false,
    onRequestLocationPermissions: () -> Unit = {},
    onSaveVenueCoordinates: (Booking, String, Int) -> Unit = { _, _, _ -> },
    onManualCheckIn: (Booking) -> Unit = {},
    onManualCheckOut: (Booking) -> Unit = {},
    onEditManualSession: (Booking, Long, Long, Long, Boolean) -> Unit = { _, _, _, _, _ -> },
    isDeviceLocationEnabled: Boolean = true,
    onOpenLocationSettings: () -> Unit = {},
    onUseCurrentLocation: ((Booking, Int) -> Unit)? = null,
    geofenceRuntime: GeofenceRuntimeSnapshot = GeofenceRuntimeSnapshot(),
    isCheckingProximity: Boolean = false,
    onCheckProximityNow: ((Booking) -> Unit)? = null,
    connectedDevices: List<ConnectedDevice> = emptyList(),
    cloudLocationRulesPending: Boolean = false,
    onRetryCloudSync: () -> Unit = {},
    onOpenTeamDevices: () -> Unit = {},
    myAssignment: CrewAssignment? = null,
    onMarkMyAssignment: (CrewAssignmentStatus) -> Unit = {},
    crewAssignments: List<CrewAssignment> = emptyList(),
    onSetCrewFeePaid: (String, Boolean) -> Unit = { _, _ -> },
    onRecordMyCollection: ((Double) -> Unit)? = null,
    onReceiveCrewCash: ((CrewAssignment) -> Unit)? = null,
    onSetCrewFee: ((CrewAssignment, Double) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val appLanguage = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val permissions = LocalStudioPermissions.current
    val status = booking.statusEnum()
    val isEditable = status.isEditable && permissions.canCreateAndEditBookings
    val remainingAmount = booking.remainingAmount()
    val canCollectPayment = status != BookingStatus.CANCELLED && remainingAmount > 0.0
    val currency = profile.currency.ifBlank { "ج.م" }
    val displayCurrency = localizedCurrency(currency)

    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    val indigo = semanticIndigoColor()

    var activeDetailTab by rememberSaveable(booking.id, openFinanceInitially) {
        mutableStateOf(
            if (openFinanceInitially) BookingDetailTab.FINANCE_DELIVERY else BookingDetailTab.RECEIPT
        )
    }
    var isExportingReceipt by remember { mutableStateOf(false) }
    var showPaymentDialog by rememberSaveable(booking.id, openFinanceInitially) {
        mutableStateOf(openFinanceInitially && canCollectPayment)
    }
    var showCompleteConfirm by rememberSaveable(booking.id) { mutableStateOf(false) }
    var showReopenConfirm by rememberSaveable(booking.id) { mutableStateOf(false) }
    var showCancelConfirm by rememberSaveable(booking.id) { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable(booking.id) { mutableStateOf(false) }
    var showAddTaskDialog by rememberSaveable(booking.id) { mutableStateOf(false) }
    var showWhatsAppTemplates by rememberSaveable(booking.id) { mutableStateOf(false) }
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
                if (!ok) {
                    onShareFeedback(
                        AppLocalization.tr("تعذر فتح واتساب لمشاركة الإيصال", "Could not open WhatsApp to share the receipt")
                    )
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Sticky Header: Top Action Bar + Compact Client Summary + 3 Clean Inner Tabs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Action Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("رجوع", "Back"))
                    }
                    Text(
                        text = tr("تفاصيل الحجز", "Booking Details"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                            Icon(Icons.Filled.Call, contentDescription = tr("اتصال بالعميل", "Call Client"), tint = emerald)
                        }
                    }
                    if (isEditable) {
                        IconButton(
                            onClick = { onEditBooking(booking) },
                            modifier = Modifier.testTag("detail_edit_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = tr("تعديل الحجز", "Edit Booking"))
                        }
                    }
                    if (permissions.canDeleteBookings) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("detail_delete_button")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = tr("حذف الحجز", "Delete Booking"), tint = crimson)
                        }
                    }
                }
            }

            // Compact Client & Balance Summary Strip (always visible at top)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = StudioDesignTokens.CardBorderAlpha))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = booking.clientName.ifBlank { tr("عميل", "Client") },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        BookingStatusBadge(status = status)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                append(receiptLabel(booking.receiptNumber))
                                if (booking.packageName.isNotBlank()) append(" • ${ownDirection(booking.packageName)}")
                                if (booking.sessionDateMillis > 0L) {
                                    append(" • ${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)}")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (status != BookingStatus.CANCELLED && permissions.canSeeBookingMoney) {
                            Text(
                                text = if (remainingAmount > 0.0) {
                                    tr("متبقي ${ReceiptGenerator.formatMoney(remainingAmount, currency)}", "Due ${ReceiptGenerator.formatMoney(remainingAmount, currency)}")
                                } else {
                                    tr("خالص ✓", "Paid ✓")
                                },
                                fontFamily = MoneyFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (remainingAmount > 0.0) amber else emerald,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (booking.occasionType.isNotBlank()) {
                        Text(
                            text = tr("المناسبة: ${ownDirection(booking.occasionType)}", "Occasion: ${ownDirection(booking.occasionType)}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("detail_occasion")
                        )
                    }
                }
            }

            // 3 Clean Inner Tabs: Receipt | Finance & Delivery | Follow-Up & Status
            val openLinkedTasksCount = remember(linkedTasks) { linkedTasks.count { !it.done } }
            val receiptTabLabel = tr("الإيصال", "Receipt")
            val financeTabLabel = tr("المالية", "Finance")
            val followUpTabLabel = if (openLinkedTasksCount > 0) {
                tr("المتابعة ($openLinkedTasksCount)", "Tasks ($openLinkedTasksCount)")
            } else {
                tr("المتابعة", "Status")
            }
            val detailTabOptions = remember(receiptTabLabel, financeTabLabel, followUpTabLabel) {
                listOf(
                    StudioSegmentOption(
                        value = BookingDetailTab.RECEIPT,
                        label = receiptTabLabel,
                        icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                        tag = "detail_tab_receipt"
                    ),
                    StudioSegmentOption(
                        value = BookingDetailTab.FINANCE_DELIVERY,
                        label = financeTabLabel,
                        icon = Icons.Outlined.Payments,
                        tag = "detail_tab_finance_delivery"
                    ),
                    StudioSegmentOption(
                        value = BookingDetailTab.FOLLOWUP_STATUS,
                        label = followUpTabLabel,
                        icon = Icons.Outlined.TaskAlt,
                        tag = "detail_tab_followup_status"
                    )
                )
            }
            // Photographers get one page: client, venue and check-in, without receipt or money tabs
            if (permissions.canSeeBookingMoney) {
                StudioSegmentedControl(
                    options = detailTabOptions,
                    selectedValue = activeDetailTab,
                    onSelect = { activeDetailTab = it },
                    minItemHeight = 40.dp
                )
            }
        }

        // Fast, Lazy-Composed Tab Content (only composes visible cards on frame 1)
        AnimatedContent(
            targetState = if (permissions.canSeeBookingMoney) activeDetailTab else BookingDetailTab.RECEIPT,
            transitionSpec = { fadeIn(tween(90)) togetherWith fadeOut(tween(70)) },
            label = "booking_detail_tab_content",
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { currentTab ->
            val tabListState = androidx.compose.foundation.lazy.rememberLazyListState()
            // The team cards load a moment after the receipt; without this the list stays
            // anchored on the receipt and the cards sit hidden above it.
            val hasCrewCards = myAssignment != null ||
                (permissions.canCreateAndEditBookings && crewAssignments.isNotEmpty())
            LaunchedEffect(hasCrewCards) {
                if (hasCrewCards && currentTab == BookingDetailTab.RECEIPT && tabListState.firstVisibleItemIndex <= 1) {
                    tabListState.scrollToItem(0)
                }
            }
            LazyColumn(
                state = tabListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (paidAmountToReview != null) item(key = "detail_paid_review", contentType = "paid_review") {
                    PaidAmountReviewCard(paidAmountToReview, currency, onAnswer = { onAnswerPaidAmount(paidAmountToReview, it) })
                }
                if (sameReceipt.isNotEmpty() && permissions.canCreateAndEditBookings) {
                    item(key = "detail_same_receipt", contentType = "status_banner") {
                        StudioInlineStatusBanner(
                            icon = Icons.Outlined.ErrorOutline,
                            message = tr(
                                "رقم الإيصال ده موجود كمان في أوردر «${sameReceipt.first().clientName}»",
                                "This receipt number is also on the order of “${sameReceipt.first().clientName}”"
                            ),
                            tint = semanticCrimsonColor(),
                            action = { TextButton(onClick = onGiveNewReceipt) { Text(tr("رقم جديد", "New number")) } }
                        )
                    }
                }
                when (currentTab) {
                    BookingDetailTab.RECEIPT -> {
                        if (myAssignment != null) item(key = "detail_my_assignment", contentType = "crew_card") {
                            MyAssignmentCard(
                                assignment = myAssignment,
                                currency = currency,
                                accent = studioTheme.accent,
                                onMark = onMarkMyAssignment,
                                onRecordCollection = onRecordMyCollection
                            )
                        }
                        if (permissions.canCreateAndEditBookings && crewAssignments.isNotEmpty()) {
                            item(key = "detail_crew_status", contentType = "crew_card") {
                                CrewStatusCard(
                                    assignments = crewAssignments,
                                    currency = currency,
                                    accent = studioTheme.accent,
                                    onSetFeePaid = onSetCrewFeePaid,
                                    onEditTeam = { onEditBooking(booking) },
                                    onReceiveCash = onReceiveCrewCash,
                                    onSetFee = onSetCrewFee
                                )
                            }
                        }
                        if (permissions.canCreateAndEditBookings && crewAssignments.isEmpty() &&
                            booking.assignedEmails.isEmpty() && booking.statusEnum() != BookingStatus.CANCELLED
                        ) {
                            item(key = "detail_crew_unassigned", contentType = "crew_card") {
                                UnassignedCrewCard(accent = studioTheme.accent, onAssign = { onEditBooking(booking) })
                            }
                        }
                        // Official ReceiptPaper Card with Async HD Share PNG, WhatsApp & Save to Gallery
                        // The photographer gets the order's receipt too (their copy carries the order's money).
                        if (permissions.canSeeBookingMoney || myAssignment != null) item(key = "detail_receipt_card", contentType = "receipt_card") {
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
                                            if (!ok) {
                                                onShareFeedback(
                                                    AppLocalization.tr("تعذر تجهيز صورة الإيصال للمشاركة", "Could not prepare receipt image for sharing")
                                                )
                                            }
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
                                                res.getOrElse {
                                                    AppLocalization.tr(
                                                        "تعذر حفظ الإيصال: ${it.message ?: "خطأ غير متوقع"}",
                                                        "Could not save receipt: ${it.message ?: "Unexpected error"}"
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            )
                        }

                        // Google Sheets Sync Status Strip (paired cleanly right below the receipt)
                        if (permissions.canSeeBookingMoney && (profile.googleSheetsUrl.isNotBlank() || booking.syncedToSheet)) {
                            item(key = "detail_sheets_sync", contentType = "status_banner") {
                                val synced = booking.syncedToSheet && !booking.pendingSync
                                StudioInlineStatusBanner(
                                    icon = if (synced) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff,
                                    message = if (synced) {
                                        tr("متزامن مع Google Sheets ✓", "Synced with Google Sheets ✓")
                                    } else {
                                        tr(
                                            "محفوظ في السحابة • بانتظار المزامنة مع Google Sheets",
                                            "Saved to cloud • Pending Google Sheets sync"
                                        )
                                    },
                                    tint = if (synced) emerald else amber,
                                    action = if (!synced) {
                                        {
                                            TextButton(
                                                onClick = onSyncPendingNow,
                                                enabled = !isSyncingSheets,
                                                modifier = Modifier.testTag("detail_sync_now_button")
                                            ) {
                                                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (isSyncingSheets) tr("جاري...", "Syncing...") else tr("مزامنة الآن", "Sync Now"))
                                            }
                                        }
                                    } else null
                                )
                            }
                        }

                        // Section: Quick Client Tools
                        item(key = "detail_quick_actions", contentType = "quick_actions") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                StudioSectionHeader(
                                    title = tr("إجراءات العميل السريعة", "Quick Client Actions"),
                                    modifier = Modifier.padding(top = 4.dp)
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Message templates quote prices and balances
                                    if (permissions.canSeeBookingMoney) OutlinedButton(
                                        onClick = { showWhatsAppTemplates = true },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, emerald.copy(alpha = 0.65f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.weight(1f).height(46.dp).testTag("detail_wa_templates_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = emerald, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tr("قوالب واتساب", "WhatsApp Templates"),
                                            color = emerald,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val ok = addBookingToPhoneCalendar(context, booking, profile)
                                            if (!ok) {
                                                onShareFeedback(
                                                    AppLocalization.tr("لم يتم العثور على تطبيق تقويم على الهاتف", "No calendar app found on this device")
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.65f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier.weight(1f).height(46.dp).testTag("detail_add_phone_calendar_button")
                                    ) {
                                        Icon(Icons.Outlined.Event, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(17.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tr("تقويم الهاتف", "Phone Calendar"),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (booking.location.isNotBlank() || booking.hasResolvedVenueCoordinates()) {
                                    OutlinedButton(
                                        onClick = {
                                            val ok = ReceiptGenerator.openBookingLocationInGoogleMaps(context, booking)
                                            if (!ok) {
                                                onShareFeedback(
                                                    AppLocalization.tr("تعذر فتح الموقع على خرائط جوجل", "Could not open location in Google Maps")
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, indigo.copy(alpha = 0.6f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(46.dp)
                                            .testTag("detail_open_maps_button")
                                    ) {
                                        Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = indigo, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = tr(
                                                "خرائط جوجل: ${booking.location.trim().ifBlank { tr("الموقع المحدد", "Pinned Location") }}",
                                                "Google Maps: ${booking.location.trim().ifBlank { tr("الموقع المحدد", "Pinned Location") }}"
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                SaveToContactsButton(
                                    clientName = booking.clientName,
                                    sessionDateMillis = booking.sessionDateMillis,
                                    phone1 = booking.clientPhone,
                                    phone2 = booking.clientPhone2,
                                    occasion = booking.occasionType,
                                    packageName = booking.packageName,
                                    location = booking.location,
                                    onResult = onShareFeedback
                                )
                            }
                        }

                        if (status != BookingStatus.CANCELLED || booking.hasAnyLocationActivity()) {
                            item(key = "detail_venue_location", contentType = "venue_tracking") {
                                VenueLocationTrackingCard(
                                    booking = booking,
                                    localMemberKey = localMemberKey,
                                    isAutoTrackingEnabled = isLocationAutoTrackingEnabled,
                                    hasForegroundLocationPermission = hasForegroundLocationPermission,
                                    hasBackgroundLocationPermission = hasBackgroundLocationPermission,
                                    onRequestLocationPermissions = onRequestLocationPermissions,
                                    onSaveVenueCoordinates = onSaveVenueCoordinates,
                                    onManualCheckIn = onManualCheckIn,
                                    onManualCheckOut = onManualCheckOut,
                                    onEditManualSession = onEditManualSession,
                                    isDeviceLocationEnabled = isDeviceLocationEnabled,
                                    onOpenLocationSettings = onOpenLocationSettings,
                                    onUseCurrentLocation = onUseCurrentLocation,
                                    geofenceRuntime = geofenceRuntime,
                                    isCheckingProximity = isCheckingProximity,
                                    onCheckProximityNow = onCheckProximityNow,
                                    connectedDevices = connectedDevices,
                                    cloudLocationRulesPending = cloudLocationRulesPending,
                                    onRetryCloudSync = onRetryCloudSync,
                                    onOpenTeamDevices = onOpenTeamDevices
                                )
                            }
                        }

                        if (onDuplicateBooking != null && permissions.canCreateAndEditBookings) {
                            item(key = "detail_duplicate_booking", contentType = "action_button") {
                                OutlinedButton(
                                    onClick = { onDuplicateBooking(booking) },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .testTag("detail_duplicate_booking_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tr("حجز مناسبة أخرى لنفس العميل", "Book Another Event for This Client"),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    BookingDetailTab.FINANCE_DELIVERY -> {
                        item(key = "detail_finance_payments", contentType = "finance_card") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                StudioSectionHeader(
                                    title = tr("المدفوعات والتحصيل", "Payments & Balance")
                                )

                                if (canCollectPayment) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(22.dp),
                                        color = amber.copy(alpha = 0.11f),
                                        border = BorderStroke(1.dp, amber.copy(alpha = 0.42f))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tr("تحصيل دفعة أو المتبقي", "Collect Payment / Balance"),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = tr(
                                                        "المتبقي حالياً: ${ReceiptGenerator.formatMoney(remainingAmount, currency)}",
                                                        "Balance due: ${ReceiptGenerator.formatMoney(remainingAmount, currency)}"
                                                    ),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = amber
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    showPaymentDialog = true
                                                },
                                                shape = RoundedCornerShape(14.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald),
                                                modifier = Modifier.testTag("record_payment_button")
                                            ) {
                                                Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(17.dp), tint = Color.White)
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(tr("تسجيل دفع", "Pay"), color = Color.White, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                } else if (status != BookingStatus.CANCELLED) {
                                    StudioInlineStatusBanner(
                                        icon = Icons.Outlined.CheckCircle,
                                        message = tr("تم سداد كامل قيمة الحجز بنجاح ✓", "Booking paid in full ✓"),
                                        tint = emerald
                                    )
                                }
                            }
                        }

                        item(key = "detail_payment_history", contentType = "payment_history") {
                            PaymentHistoryCard(booking = booking, currency = currency)
                        }
                        item(key = "detail_payment_ledger", contentType = "payment_ledger") {
                            PaymentLedgerCard(paymentEntries, booking.depositAmount, currency)
                        }
                    }

                    BookingDetailTab.FOLLOWUP_STATUS -> {
                        item(key = "detail_reminder_section", contentType = "reminder_card") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                StudioSectionHeader(
                                    title = tr("التذكير ومهام المتابعة", "Reminder & Follow-Up")
                                )

                                if (isEditable) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                                                    text = tr("تذكير قبل موعد السيشن", "Session Reminder"),
                                                    style = MaterialTheme.typography.titleMedium
                                                )
                                            }
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(ReminderOption.entries) { option ->
                                                    FilterChip(
                                                        selected = booking.reminderMinutesBefore == option.minutes,
                                                        onClick = { onUpdateReminder(booking.id, option.minutes) },
                                                        label = { Text(option.displayLabel(appLanguage)) },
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
                            }
                        }

                        // Unified Follow-Up Tasks Card
                        item(key = "detail_tasks_card", contentType = "tasks_card") {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                                            text = tr("مهام متابعة هذا الحجز (${linkedTasks.size})", "Booking Follow-Up Tasks (${linkedTasks.size})"),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        if (status != BookingStatus.CANCELLED) {
                                            TextButton(
                                                onClick = { showAddTaskDialog = true },
                                                modifier = Modifier.testTag("detail_schedule_followup_button")
                                            ) {
                                                Icon(Icons.Outlined.AddTask, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(tr("إضافة مهمة", "Add Task"))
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
                                                text = tr("ملاحظة مسجلة: ${booking.followUpNote}", "Saved note: ${booking.followUpNote}"),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }

                                    if (status == BookingStatus.CANCELLED) {
                                        Text(
                                            text = tr(
                                                "تم إلغاء هذا الحجز وإغلاقه. يمكنك حذفه أو الاحتفاظ بالإيصال في الأرشيف.",
                                                "This booking is cancelled and closed. You may delete it or keep the receipt archived."
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = crimson
                                        )
                                    } else if (linkedTasks.isEmpty()) {
                                        Text(
                                            text = tr(
                                                "لا توجد مهام متابعة مرتبطة بهذا الحجز حالياً. أضف مهمة لتأكيد الموعد أو تسليم الصور.",
                                                "No follow-up tasks linked yet. Add one to confirm the shoot or track album delivery."
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        linkedTasks.forEach { task ->
                                            val stage = task.stageEnum()
                                            val (stageBg, stageFg) = followUpStageColors(stage)
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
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
                                                        onCheckedChange = { checked ->
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onToggleFollowUpTask(task, checked)
                                                        },
                                                        colors = CheckboxDefaults.colors(checkedColor = StudioEmerald),
                                                        modifier = Modifier.testTag("detail_task_checkbox_${task.id}")
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = task.note.ifBlank { stage.displayLabel(appLanguage) },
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
                                                                    text = stage.displayLabel(appLanguage),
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
                                                            contentDescription = tr("حذف المهمة", "Delete Task"),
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
                        }

                        // Lifecycle Status Controls
                        item(key = "detail_lifecycle_controls", contentType = "lifecycle_card") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                StudioSectionHeader(
                                    title = tr("حالة السيشن", "Session Lifecycle"),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                                if (isEditable) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = tr("تحديث حالة السيشن", "Update Booking Status"),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            if (status != BookingStatus.IN_PROGRESS) {
                                                OutlinedButton(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onUpdateStatus(booking, BookingStatus.IN_PROGRESS)
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    border = BorderStroke(1.dp, indigo),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(48.dp)
                                                        .testTag("mark_in_progress_button")
                                                ) {
                                                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, tint = indigo, modifier = Modifier.size(18.dp))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(tr("بدء تنفيذ السيشن الآن (جاري التنفيذ)", "Start Session (In Progress)"), color = indigo)
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        showCompleteConfirm = true
                                                    },
                                                    shape = RoundedCornerShape(14.dp),
                                                    colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("mark_completed_button")
                                                ) {
                                                    Text(tr("إكمال السيشن ✓", "Complete ✓"), color = Color.White)
                                                }
                                                OutlinedButton(
                                                    onClick = { showCancelConfirm = true },
                                                    shape = RoundedCornerShape(14.dp),
                                                    border = BorderStroke(1.dp, crimson),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("mark_cancelled_button")
                                                ) {
                                                    Text(tr("إلغاء الحجز", "Cancel"), color = crimson)
                                                }
                                            }
                                        }
                                    }
                                } else if (status == BookingStatus.COMPLETED) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(22.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Text(
                                                text = tr("الحجز مكتمل ✓", "Booking Completed ✓"),
                                                style = MaterialTheme.typography.titleMedium,
                                                color = emerald
                                            )
                                            Text(
                                                text = tr(
                                                    "يمكنك تسجيل أي دفعات متبقية من تبويب «المال والتسليم»، أو إعادة فتح الحجز لتعديل بياناته أو موعده.",
                                                    "You can record remaining payments under Finance, or reopen this booking to edit details."
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            OutlinedButton(
                                                onClick = { showReopenConfirm = true },
                                                shape = RoundedCornerShape(14.dp),
                                                border = BorderStroke(1.dp, studioTheme.accent),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("reopen_completed_booking_button")
                                            ) {
                                                Icon(Icons.Filled.Replay, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(tr("إعادة فتح الحجز (جاري التنفيذ)", "Reopen Booking (In Progress)"), color = LocalStudioTheme.current.accentText, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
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
            title = { Text(tr("تسجيل دفعة جديدة", "Record New Payment")) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = tr(
                            "المبلغ المتبقي حالياً: ${ReceiptGenerator.formatMoney(remainingNow, currency)}",
                            "Current balance due: ${ReceiptGenerator.formatMoney(remainingNow, currency)}"
                        ),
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
                                label = { Text(tr("سداد كامل المتبقي", "Pay Full Balance")) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { amountInput = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                        label = { Text(tr("المبلغ المدفوع الآن ($displayCurrency)", "Amount Paid Now ($displayCurrency)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("payment_dialog_amount_input")
                    )
                    if (isOverpayment) {
                        Text(
                            text = tr(
                                "تنبيه: المبلغ المدخل أكبر من المتبقي المستحق على العميل.",
                                "Warning: Entered amount exceeds the client's remaining balance."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = amber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(tr("طريقة الدفع:", "Payment Method:"), style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(PaymentMethod.entries) { method ->
                            FilterChip(
                                selected = selectedMethod == method,
                                onClick = { selectedMethod = method },
                                label = { Text(method.displayLabel(appLanguage)) },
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
                ) { Text(tr("تأكيد الدفع", "Confirm Payment")) }
            },
            dismissButton = {
                TextButton(onClick = { showPaymentDialog = false }) { Text(tr("إلغاء", "Cancel")) }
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
            title = { Text(tr("إضافة مهمة متابعة للحجز", "Add Booking Follow-Up Task")) },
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
                                label = { Text(stageOpt.displayLabel(appLanguage)) },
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
                                label = { Text(prio.displayLabel(appLanguage)) },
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
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Outlined.Event, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            tr(
                                "تاريخ المتابعة: ${ReceiptGenerator.formatSessionDate(taskDueMillis)}",
                                "Due Date: ${ReceiptGenerator.formatSessionDate(taskDueMillis)}"
                            )
                        )
                    }
                    OutlinedTextField(
                        value = taskNote,
                        onValueChange = { taskNote = it.take(400) },
                        label = {
                            Text(
                                tr(
                                    "تفاصيل المهمة (مثال: تأكيد اللوكيشن / تسليم الألبوم)",
                                    "Task details (e.g. Confirm location / Deliver album)"
                                )
                            )
                        },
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
                                note = taskNote.trim().ifBlank {
                                    AppLocalization.tr(
                                        "متابعة حجز ${booking.packageName} (#${booking.receiptNumber})",
                                        "Follow up on ${booking.packageName} (#${booking.receiptNumber})"
                                    )
                                }
                            )
                        )
                        showAddTaskDialog = false
                    },
                    modifier = Modifier.testTag("detail_add_task_confirm_button")
                ) { Text(tr("حفظ المهمة", "Save Task")) }
            },
            dismissButton = {
                TextButton(onClick = { showAddTaskDialog = false }) { Text(tr("إلغاء", "Cancel")) }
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
                    }) { Text(tr("تأكيد", "Confirm")) }
                },
                dismissButton = { TextButton(onClick = { showTaskDatePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
            ) { DatePicker(state = state) }
        }
    }

    if (showCompleteConfirm) {
        val rem = booking.remainingAmount()
        AlertDialog(
            onDismissRequest = { showCompleteConfirm = false },
            title = { Text(tr("تأكيد إكمال السيشن", "Complete Session")) },
            text = {
                Text(
                    if (rem > 0.0) {
                        val remStr = ReceiptGenerator.formatMoney(rem, currency)
                        tr(
                            "تنبيه: ما زال هناك مبلغ متبقي قدره $remStr على هذا الحجز. يمكنك إكمال السيشن الآن وتسجيل الدفع لاحقاً عند الاستلام.",
                            "Note: $remStr is still unpaid on this booking. You can mark it completed now and collect the balance later."
                        )
                    } else {
                        tr(
                            "هل تريد تحويل حالة حجز ${booking.clientName} إلى مكتمل؟",
                            "Mark ${booking.clientName}'s booking as Completed?"
                        )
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
                ) { Text(tr("نعم، إكمال السيشن", "Yes, Complete"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showCompleteConfirm = false }) { Text(tr("تراجع", "Cancel")) }
            }
        )
    }

    if (showReopenConfirm) {
        AlertDialog(
            onDismissRequest = { showReopenConfirm = false },
            title = { Text(tr("إعادة فتح الحجز", "Reopen Booking")) },
            text = {
                Text(
                    tr(
                        "سيتم تحويل الحجز إلى \"جاري التنفيذ\" لتتمكن من تعديل تفاصيله أو جدوله.",
                        "This booking will be moved back to \"In Progress\" so you can edit its details or schedule."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReopenConfirm = false
                        onReopenBooking(booking)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent)
                ) { Text(tr("إعادة فتح", "Reopen"), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showReopenConfirm = false }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }

    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            title = { Text(tr("تأكيد إلغاء الحجز", "Cancel Booking")) },
            text = {
                Text(
                    tr(
                        "هل أنت متأكد من إلغاء حجز ${booking.clientName}؟ سيتم إيقاف تنبيه موعد السيشن وإغلاق تعديل الحجز.",
                        "Are you sure you want to cancel ${booking.clientName}'s booking? Reminders will be cancelled and editing will be locked."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelConfirm = false
                        onUpdateStatus(booking, BookingStatus.CANCELLED)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("نعم، إلغاء الحجز", "Yes, Cancel Booking"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showCancelConfirm = false }) { Text(tr("تراجع", "Back")) }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(tr("حذف الحجز نهائياً", "Delete Booking Permanently")) },
            text = {
                Text(
                    tr(
                        "هل تريد حذف سجل الحجز والإيصال #${booking.receiptNumber} وجميع مهام المتابعة المرتبطة به نهائياً؟",
                        "Permanently delete booking & receipt #${booking.receiptNumber} along with all linked follow-up tasks?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteBooking(booking)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("حذف نهائي", "Delete Permanently"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(tr("إلغاء", "Cancel")) }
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
