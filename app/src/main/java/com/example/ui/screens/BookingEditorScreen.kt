package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingConflictDetector
import com.example.data.BookingStatus
import com.example.data.ClientCrmAggregator
import com.example.data.DeliveryStage
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.PaymentMethod
import com.example.data.ReceiptExtra
import com.example.data.ReceiptExtrasCodec
import com.example.data.ReceiptPricingCalculator
import com.example.data.ReceiptTheme
import com.example.data.ReminderOption
import com.example.data.StudioDigits
import com.example.data.StudioPackage
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.components.EditorialReceiptCard
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioAmber
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

private val OCCASION_PRESETS = listOf("زفاف", "خطوبة", "كتب كتاب", "تخرج", "بورتريه", "منتجات")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingEditorScreen(
    existingBooking: Booking?,
    existingBookings: List<Booking>,
    generatedSerial: String,
    packages: List<StudioPackage>,
    profile: StudioProfile,
    isSaving: Boolean,
    onSave: (Booking, Boolean) -> Unit,
    onCancel: (() -> Unit)? = null,
    prefillClientName: String = "",
    prefillClientPhone: String = "",
    prefillDateMillis: Long? = null,
    modifier: Modifier = Modifier
) {
    if (onCancel != null) {
        BackHandler { onCancel() }
    }

    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()

    val isEdit = existingBooking != null && existingBooking.id.isNotBlank()
    val editorKey = existingBooking?.id?.ifBlank { generatedSerial } ?: "$generatedSerial:${prefillDateMillis ?: 0L}:$prefillClientName"

    val defaultCal = remember(editorKey, prefillDateMillis) {
        Calendar.getInstance().apply {
            when {
                existingBooking != null && existingBooking.sessionDateMillis > 0L -> {
                    timeInMillis = existingBooking.sessionDateMillis
                }
                prefillDateMillis != null && prefillDateMillis > 0L -> {
                    timeInMillis = prefillDateMillis
                    if (get(Calendar.HOUR_OF_DAY) == 0 && get(Calendar.MINUTE) == 0) {
                        set(Calendar.HOUR_OF_DAY, 16)
                        set(Calendar.MINUTE, 0)
                    }
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                else -> {
                    add(Calendar.DAY_OF_YEAR, 2)
                    set(Calendar.HOUR_OF_DAY, 16)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            }
        }
    }

    var receiptNumber by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.receiptNumber?.ifBlank { generatedSerial } ?: generatedSerial)
    }
    var clientName by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.clientName ?: prefillClientName)
    }
    val initialPhones = remember(editorKey) {
        StudioPhoneUtils.splitBookingPhones(
            existingBooking?.clientPhone ?: prefillClientPhone,
            existingBooking?.clientPhone2.orEmpty()
        )
    }
    var clientPhone by rememberSaveable(editorKey) {
        mutableStateOf(
            initialPhones.first.ifBlank {
                StudioDigits.normalizeToLatin(existingBooking?.clientPhone ?: prefillClientPhone).trim()
            }
        )
    }
    var clientPhone2 by rememberSaveable(editorKey) {
        mutableStateOf(
            initialPhones.second.ifBlank {
                StudioDigits.normalizeToLatin(existingBooking?.clientPhone2.orEmpty()).trim()
            }
        )
    }
    var occasionType by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.occasionType ?: "")
    }
    var packageName by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.packageName ?: "") }
    var location by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.location ?: "") }
    var deliveryDate by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.deliveryDate ?: "") }
    var selectedPackageDeliveryDays by rememberSaveable(editorKey) { mutableIntStateOf(0) }
    var selectedPackageDurationHours by rememberSaveable(editorKey) {
        val matchedPkgDuration = existingBooking?.packageName?.trim()?.let { pkgName ->
            packages.firstOrNull { it.name.equals(pkgName, ignoreCase = true) }?.durationHours
        }
        mutableStateOf(matchedPkgDuration?.takeIf { it > 0.0 } ?: 2.0)
    }
    var lastPresetPrintCost by rememberSaveable(editorKey) { mutableStateOf("") }
    var lastPresetNotes by rememberSaveable(editorKey) { mutableStateOf("") }

    var extrasRaw by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.extrasSummary ?: "")
    }
    val extras = remember(extrasRaw) { ReceiptExtrasCodec.parse(extrasRaw) }
    var newExtraLabel by rememberSaveable(editorKey) { mutableStateOf("") }
    var newExtraPriceText by rememberSaveable(editorKey) { mutableStateOf("") }

    var baseAmountText by rememberSaveable(editorKey) {
        val base = existingBooking?.baseAmount() ?: 0.0
        mutableStateOf(if (base > 0.0) GoogleSheetsSyncClient.formatNumericString(base) else "")
    }
    var depositText by rememberSaveable(editorKey) {
        mutableStateOf(
            if (existingBooking != null && existingBooking.depositAmount > 0.0) {
                GoogleSheetsSyncClient.formatNumericString(existingBooking.depositAmount)
            } else ""
        )
    }
    var photographerName by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.photographerName ?: "")
    }
    var printCostText by rememberSaveable(editorKey) {
        mutableStateOf(
            if (existingBooking != null && existingBooking.printCost > 0.0) {
                GoogleSheetsSyncClient.formatNumericString(existingBooking.printCost)
            } else ""
        )
    }
    var photographerFeeText by rememberSaveable(editorKey) {
        mutableStateOf(
            if (existingBooking != null && existingBooking.photographerFee > 0.0) {
                GoogleSheetsSyncClient.formatNumericString(existingBooking.photographerFee)
            } else ""
        )
    }
    var paymentMethod by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.paymentMethodEnum() ?: PaymentMethod.CASH)
    }
    var reminderMinutes by rememberSaveable(editorKey) {
        mutableLongStateOf(existingBooking?.reminderMinutesBefore ?: profile.defaultReminderMinutes)
    }
    var notes by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.notes ?: "") }
    var autoCreateFollowUp by rememberSaveable(editorKey) { mutableStateOf(!isEdit) }
    var selectedDateMillis by rememberSaveable(editorKey) { mutableLongStateOf(defaultCal.timeInMillis) }
    var selectedHour by rememberSaveable(editorKey) { mutableIntStateOf(defaultCal.get(Calendar.HOUR_OF_DAY)) }
    var selectedMinute by rememberSaveable(editorKey) { mutableIntStateOf(defaultCal.get(Calendar.MINUTE)) }
    var hasExplicitTime by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.hasExplicitTime ?: true) }

    var showAdvancedOptions by rememberSaveable(editorKey) {
        mutableStateOf(
            existingBooking != null && (
                existingBooking.extrasList().isNotEmpty() ||
                    existingBooking.printCost > 0.0 ||
                    existingBooking.photographerFee > 0.0 ||
                    existingBooking.notes.isNotBlank() ||
                    existingBooking.deliveryDate.isNotBlank()
                )
        )
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    var showDeliveryDatePicker by rememberSaveable { mutableStateOf(false) }
    var showLivePreview by rememberSaveable { mutableStateOf(false) }
    var previewTheme by rememberSaveable(profile.receiptTheme) { mutableStateOf(profile.receiptThemeEnum()) }
    var showConflictConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    val combinedSessionMillis = remember(selectedDateMillis, selectedHour, selectedMinute) {
        Calendar.getInstance().apply {
            timeInMillis = selectedDateMillis
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val conflictWindowMillis = remember(selectedPackageDurationHours) {
        (selectedPackageDurationHours.coerceAtLeast(1.0) * 3_600_000.0).toLong()
    }
    val conflicts = remember(combinedSessionMillis, hasExplicitTime, conflictWindowMillis, existingBookings, existingBooking?.id) {
        BookingConflictDetector.findConflicts(
            targetSessionMillis = combinedSessionMillis,
            existingBookings = existingBookings,
            excludeBookingId = existingBooking?.id.orEmpty(),
            targetHasExplicitTime = hasExplicitTime,
            conflictWindowMillis = conflictWindowMillis
        )
    }
    val photographerConflicts = remember(combinedSessionMillis, photographerName, hasExplicitTime, conflictWindowMillis, existingBookings, existingBooking?.id) {
        BookingConflictDetector.findPhotographerConflicts(
            targetSessionMillis = combinedSessionMillis,
            photographerName = photographerName,
            existingBookings = existingBookings,
            excludeBookingId = existingBooking?.id.orEmpty(),
            targetHasExplicitTime = hasExplicitTime,
            conflictWindowMillis = conflictWindowMillis
        )
    }
    val suggestedFreeSlots = remember(
        combinedSessionMillis,
        conflicts,
        photographerConflicts,
        selectedPackageDurationHours,
        photographerName,
        existingBookings,
        existingBooking?.id
    ) {
        if (conflicts.isEmpty() && photographerConflicts.isEmpty()) {
            emptyList()
        } else {
            BookingConflictDetector.suggestAvailableSlotsOnDay(
                dayMillis = combinedSessionMillis,
                existingBookings = existingBookings,
                excludeBookingId = existingBooking?.id.orEmpty(),
                slotDurationHours = selectedPackageDurationHours.roundToInt().coerceIn(1, 8),
                maxSuggestions = 4,
                photographerName = photographerName
            )
        }
    }

    val parsedBase = StudioDigits.parseNumberOrZero(baseAmountText)
    val parsedDeposit = StudioDigits.parseNumberOrZero(depositText)
    val parsedPrintCost = StudioDigits.parseNumberOrZero(printCostText)
    val parsedPhotoFee = StudioDigits.parseNumberOrZero(photographerFeeText)
    val liveExtras = remember(extras, newExtraLabel, newExtraPriceText) {
        val pendingLabel = newExtraLabel.trim()
        if (pendingLabel.isNotBlank()) {
            extras + ReceiptExtra(pendingLabel, StudioDigits.parseNumberOrZero(newExtraPriceText))
        } else {
            extras
        }
    }
    val financials = ReceiptPricingCalculator.calculate(
        baseAmount = parsedBase,
        extras = liveExtras,
        depositAmount = parsedDeposit,
        printCost = parsedPrintCost,
        photographerFee = parsedPhotoFee
    )
    val isOverpaid = financials.finalTotal > 0.0 && parsedDeposit > financials.finalTotal
    val currency = profile.currency.ifBlank { "ج.م" }

    fun buildBookingForSave(): Booking {
        val pendingLabel = newExtraLabel.trim()
        val finalExtras = if (pendingLabel.isNotBlank()) {
            extras + ReceiptExtra(pendingLabel, StudioDigits.parseNumberOrZero(newExtraPriceText))
        } else {
            extras
        }
        val finalFin = ReceiptPricingCalculator.calculate(
            baseAmount = parsedBase,
            extras = finalExtras,
            depositAmount = parsedDeposit,
            printCost = parsedPrintCost,
            photographerFee = parsedPhotoFee
        )
        val resolvedStatus = when {
            existingBooking == null ->
                if (finalFin.depositAmount > 0.0) BookingStatus.CONFIRMED.name else BookingStatus.PENDING.name
            existingBooking.statusEnum() == BookingStatus.PENDING && finalFin.depositAmount > 0.0 ->
                BookingStatus.CONFIRMED.name
            else -> existingBooking.status
        }
        val (splitPhone1, splitPhone2) = StudioPhoneUtils.splitBookingPhones(clientPhone, clientPhone2)
        val safePhone1 = splitPhone1.ifBlank { StudioDigits.normalizeToLatin(clientPhone).trim() }
        val safePhone2 = splitPhone2.ifBlank {
            if (splitPhone1.isNotBlank()) "" else StudioDigits.normalizeToLatin(clientPhone2).trim()
        }
        return Booking(
            id = existingBooking?.id ?: "",
            userId = existingBooking?.userId ?: profile.userId,
            receiptNumber = receiptNumber.ifBlank { generatedSerial },
            clientName = clientName.trim(),
            clientPhone = safePhone1,
            clientPhone2 = safePhone2,
            occasionType = occasionType.trim(),
            packageName = packageName.trim(),
            sessionDateMillis = combinedSessionMillis,
            hasExplicitTime = hasExplicitTime,
            deliveryDate = StudioDigits.normalizeToLatin(deliveryDate).trim(),
            location = location.trim(),
            totalAmount = finalFin.finalTotal,
            depositAmount = finalFin.depositAmount,
            extrasSummary = ReceiptExtrasCodec.serialize(finalExtras),
            extrasTotal = finalFin.extrasTotal,
            photographerName = photographerName.trim(),
            printCost = finalFin.printCost,
            photographerFee = finalFin.photographerFee,
            paymentMethod = paymentMethod.name,
            status = resolvedStatus,
            reminderMinutesBefore = reminderMinutes,
            notes = notes.trim(),
            followUpNote = existingBooking?.followUpNote ?: "",
            followUpDone = existingBooking?.followUpDone ?: false,
            deliveryStage = existingBooking?.deliveryStage ?: DeliveryStage.NOT_STARTED.name,
            galleryLink = existingBooking?.galleryLink ?: "",
            paymentHistory = existingBooking?.paymentHistory ?: "",
            photographerPaid = existingBooking?.photographerPaid ?: false,
            pendingSync = true,
            syncedToSheet = false
        )
    }

    val draftBooking = remember(
        existingBooking,
        receiptNumber,
        generatedSerial,
        clientName,
        clientPhone,
        clientPhone2,
        occasionType,
        packageName,
        combinedSessionMillis,
        hasExplicitTime,
        deliveryDate,
        location,
        parsedBase,
        parsedDeposit,
        parsedPrintCost,
        parsedPhotoFee,
        liveExtras,
        photographerName,
        paymentMethod,
        reminderMinutes,
        notes
    ) {
        buildBookingForSave()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onCancel != null) {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("editor_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                }
                Column {
                    Text(
                        text = if (isEdit) "تعديل الحجز" else "حجز جديد",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "إيصال #${draftBooking.receiptNumber}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        color = studioTheme.accent
                    )
                }
            }

            OutlinedButton(
                onClick = { showLivePreview = !showLivePreview },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("toggle_receipt_preview_button")
            ) {
                Icon(Icons.Outlined.Visibility, contentDescription = "معاينة الإيصال", modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (showLivePreview) "إخفاء" else "معاينة")
            }
        }

        // Optional Live Receipt Preview
        if (showLivePreview) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReceiptTheme.entries.forEach { themeOpt ->
                    FilterChip(
                        selected = previewTheme == themeOpt,
                        onClick = { previewTheme = themeOpt },
                        label = { Text(themeOpt.arabicLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
                        ),
                        modifier = Modifier.testTag("preview_theme_${themeOpt.name.lowercase()}")
                    )
                }
            }
            EditorialReceiptCard(
                booking = draftBooking,
                profile = profile,
                onShareImage = {},
                onShareWhatsApp = {},
                showShareActions = false,
                overrideTheme = previewTheme
            )
        }

        // Double-Booking & Photographer Conflict Warning + Smart Free Slots
        if (conflicts.isNotEmpty() || photographerConflicts.isNotEmpty()) {
            val firstConflict = conflicts.firstOrNull()
            val firstPhotoConflict = photographerConflicts.firstOrNull()
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("booking_conflict_warning_banner"),
                shape = RoundedCornerShape(16.dp),
                color = crimson.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, crimson.copy(alpha = 0.55f))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = "تعارض موعد", tint = crimson, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (firstConflict != null) "تنبيه: يوجد تعارض في الموعد المختار" else "تنبيه: جدول المصور مشغول في هذا الموعد",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = crimson
                            )
                            if (firstConflict != null) {
                                Text(
                                    text = "يوجد حجز آخر للعميل \"${firstConflict.clientName}\" الساعة ${ReceiptGenerator.formatSessionTime(firstConflict.sessionDateMillis)}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = crimson
                                )
                            }
                            if (firstPhotoConflict != null) {
                                val whenText = if (firstPhotoConflict.hasExplicitTime) {
                                    "الساعة ${ReceiptGenerator.formatSessionTime(firstPhotoConflict.sessionDateMillis)}"
                                } else {
                                    "في نفس اليوم"
                                }
                                Text(
                                    text = "المصور ${photographerName.trim()} مرتبط بحجز أ/ \"${firstPhotoConflict.clientName}\" ($whenText).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = crimson
                                )
                            }
                        }
                    }
                    if (suggestedFreeSlots.isNotEmpty()) {
                        Text(
                            text = "أوقات متاحة مقترحة في نفس اليوم (اضغط للتطبيق):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(suggestedFreeSlots) { slotMillis ->
                                val slotCal = Calendar.getInstance().apply { timeInMillis = slotMillis }
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        selectedHour = slotCal.get(Calendar.HOUR_OF_DAY)
                                        selectedMinute = slotCal.get(Calendar.MINUTE)
                                        hasExplicitTime = true
                                    },
                                    label = { Text(ReceiptGenerator.formatSessionTime(slotMillis)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // SECTION 1: بيانات العميل
        SectionFormCard(title = "1. بيانات العميل") {
            OutlinedTextField(
                value = clientName,
                onValueChange = { clientName = it.take(100); validationError = null },
                label = { Text("اسم العميل *") },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("client_name_input")
            )
            OutlinedTextField(
                value = clientPhone,
                onValueChange = { rawInput ->
                    val normalized = StudioDigits.normalizeToLatin(rawInput)
                    if ((normalized.contains('/') || normalized.contains('،')) && clientPhone2.isBlank()) {
                        val (p1, p2) = StudioPhoneUtils.splitBookingPhones(normalized)
                        if (p1.isNotBlank() && p2.isNotBlank()) {
                            clientPhone = p1.take(30)
                            clientPhone2 = p2.take(30)
                            return@OutlinedTextField
                        }
                    }
                    clientPhone = normalized.take(30)
                },
                label = { Text("رقم الهاتف 1 / واتساب") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("client_phone_input")
            )
            OutlinedTextField(
                value = clientPhone2,
                onValueChange = { clientPhone2 = StudioDigits.normalizeToLatin(it).take(30) },
                label = { Text("رقم هاتف بديل (هاتف 2)") },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("client_phone2_input")
            )
            if (!isEdit && existingBookings.isNotEmpty()) {
                val clientSuggestions = remember(clientName, clientPhone, existingBookings) {
                    val query = clientName.ifBlank { clientPhone }.trim()
                    if (query.isBlank()) {
                        emptyList()
                    } else {
                        ClientCrmAggregator.suggestClients(query, existingBookings, limit = 5)
                            .filterNot { it.name == clientName.trim() && it.phone == clientPhone.trim() }
                    }
                }
                if (clientSuggestions.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "عملاء مسجلون سابقاً (اضغط للتعبئة السريعة):",
                            style = MaterialTheme.typography.labelSmall,
                            color = studioTheme.accent
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(clientSuggestions, key = { it.key }) { suggestion ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        clientName = suggestion.name
                                        if (suggestion.phone.isNotBlank()) clientPhone = suggestion.phone
                                        if (suggestion.phone2.isNotBlank() && clientPhone2.isBlank()) {
                                            clientPhone2 = suggestion.phone2
                                        }
                                        validationError = null
                                    },
                                    label = {
                                        Text(
                                            text = buildString {
                                                append(suggestion.name)
                                                if (suggestion.phone.isNotBlank()) append(" • ${suggestion.phone}")
                                            },
                                            maxLines = 1
                                        )
                                    },
                                    modifier = Modifier.testTag("client_suggestion_${suggestion.key}")
                                )
                            }
                        }
                    }
                }
                val matchedExistingClient = remember(clientName, clientPhone, existingBookings) {
                    ClientCrmAggregator.findMatchingClient(clientName, clientPhone, existingBookings)
                }
                if (matchedExistingClient != null && matchedExistingClient.bookingCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = studioTheme.accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "عميل عائد (${matchedExistingClient.bookingCount} حجوزات سابقة • إجمالي مدفوع ${ReceiptGenerator.formatMoney(matchedExistingClient.totalPaid, currency)})",
                            style = MaterialTheme.typography.labelSmall,
                            color = studioTheme.accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // SECTION 2: تفاصيل الباقة والموعد
        SectionFormCard(title = "2. تفاصيل الباقة والموعد") {
            if (packages.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(packages, key = { it.id }) { pkg ->
                        val isPicked = packageName == pkg.name
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(
                                1.dp,
                                if (isPicked) studioTheme.accent else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    packageName = pkg.name
                                    if (pkg.category.isNotBlank()) occasionType = pkg.category
                                    if (pkg.price > 0.0) {
                                        baseAmountText = GoogleSheetsSyncClient.formatNumericString(pkg.price)
                                    }
                                    val newPresetPrint = if (pkg.defaultPrintCost > 0.0) {
                                        GoogleSheetsSyncClient.formatNumericString(pkg.defaultPrintCost)
                                    } else {
                                        ""
                                    }
                                    if (printCostText.isBlank() || printCostText == lastPresetPrintCost) {
                                        printCostText = newPresetPrint
                                    }
                                    lastPresetPrintCost = newPresetPrint

                                    selectedPackageDeliveryDays = pkg.deliveryDays
                                    selectedPackageDurationHours = pkg.durationHours.takeIf { it > 0.0 } ?: 2.0
                                    if (pkg.deliveryDays > 0) {
                                        deliveryDate = ReceiptPricingCalculator.computeDeliveryDateIso(
                                            combinedSessionMillis,
                                            pkg.deliveryDays
                                        )
                                    }
                                    if (notes.isBlank() || notes == lastPresetNotes) {
                                        notes = pkg.deliverables
                                    }
                                    lastPresetNotes = pkg.deliverables
                                }
                                .testTag("preset_package_${pkg.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = pkg.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = ReceiptGenerator.formatMoney(pkg.price, currency),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = studioTheme.accent
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = packageName,
                onValueChange = { packageName = it.take(120); validationError = null },
                label = { Text("اسم الباقة / تفاصيل العرض *") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("package_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp).testTag("pick_date_button")
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = ReceiptGenerator.formatSessionShortDate(combinedSessionMillis), maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp).testTag("pick_time_button")
                ) {
                    Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasExplicitTime) ReceiptGenerator.formatSessionTime(combinedSessionMillis) else "تحديد وقت",
                        maxLines = 1
                    )
                }
            }

            OutlinedTextField(
                value = location,
                onValueChange = { location = it.take(200) },
                label = { Text("مكان التصوير / القاعة") },
                leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("session_location_input")
            )
            if (existingBookings.isNotEmpty()) {
                val locationSuggestions = remember(existingBookings, location) {
                    ExpenseAndTeamAnalytics.suggestLocations(existingBookings, location, limit = 5)
                        .filterNot { it.equals(location.trim(), ignoreCase = true) }
                }
                if (locationSuggestions.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(locationSuggestions) { locSuggestion ->
                            FilterChip(
                                selected = false,
                                onClick = { location = locSuggestion },
                                label = { Text(locSuggestion, maxLines = 1) }
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(16.dp))
                Text(
                    text = "التذكير قبل السيشن:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ReminderOption.entries) { option ->
                    FilterChip(
                        selected = reminderMinutes == option.minutes,
                        onClick = { reminderMinutes = option.minutes },
                        label = { Text(option.arabicLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
                        ),
                        modifier = Modifier.testTag("reminder_option_${option.minutes}")
                    )
                }
            }
        }

        // SECTION 3: الدفع والعربون
        SectionFormCard(title = "3. الدفع والعربون") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = baseAmountText,
                    onValueChange = { input ->
                        baseAmountText = StudioDigits.sanitizeDecimalInput(input, maxLength = 10)
                    },
                    label = { Text("السعر ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("total_amount_input")
                )
                OutlinedTextField(
                    value = depositText,
                    onValueChange = { input ->
                        depositText = StudioDigits.sanitizeDecimalInput(input, maxLength = 10)
                    },
                    label = { Text("العربون ($currency)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("deposit_amount_input")
                )
            }

            if (isOverpaid) {
                Surface(
                    color = amber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("overpaid_warning_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = amber, modifier = Modifier.size(18.dp))
                        Text(
                            text = "تنبيه: مبلغ العربون (${ReceiptGenerator.formatMoney(parsedDeposit, currency)}) أكبر من إجمالي الحجز (${ReceiptGenerator.formatMoney(financials.finalTotal, currency)}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = amber
                        )
                    }
                }
            }

            if (financials.finalTotal > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { depositText = GoogleSheetsSyncClient.formatNumericString(financials.finalTotal * 0.5) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("quick_deposit_50_button")
                    ) { Text("عربون 50%") }
                    OutlinedButton(
                        onClick = { depositText = GoogleSheetsSyncClient.formatNumericString(financials.finalTotal) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).testTag("quick_deposit_100_button")
                    ) { Text("مدفوع 100%") }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (financials.extrasTotal > 0.0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("الإجمالي النهائي (شامل الإضافات):", style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = ReceiptGenerator.formatMoney(financials.finalTotal, currency),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "المبلغ المتبقي:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ReceiptGenerator.formatMoney(financials.remaining, currency),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (financials.remaining <= 0.0) emerald else amber
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PaymentMethod.entries) { method ->
                    FilterChip(
                        selected = paymentMethod == method,
                        onClick = { paymentMethod = method },
                        label = { Text(method.arabicLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
                        ),
                        modifier = Modifier.testTag("payment_method_${method.name.lowercase()}")
                    )
                }
            }
        }

        // Collapsible Optional Details Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvancedOptions = !showAdvancedOptions }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("toggle_advanced_booking_options"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "خيارات إضافية (اختياري)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "تاريخ التسليم، إضافات، ملاحظات الإيصال، هاتف بديل، تكاليف الإدارة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showAdvancedOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = "عرض الخيارات الإضافية",
                        tint = studioTheme.accent
                    )
                }

                AnimatedVisibility(visible = showAdvancedOptions) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(OCCASION_PRESETS) { preset ->
                                FilterChip(
                                    selected = occasionType == preset,
                                    onClick = { occasionType = preset },
                                    label = { Text(preset) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = studioTheme.accent,
                                        selectedLabelColor = studioTheme.onAccent
                                    )
                                )
                            }
                        }

                        // Delivery Date Picker Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showDeliveryDatePicker = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("pick_delivery_date_button")
                            ) {
                                Icon(Icons.Outlined.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (deliveryDate.isBlank()) "اختيار تاريخ التسليم" else "التسليم: $deliveryDate",
                                    maxLines = 1
                                )
                            }
                            if (deliveryDate.isNotBlank()) {
                                IconButton(
                                    onClick = {
                                        deliveryDate = ""
                                        selectedPackageDeliveryDays = 0
                                    },
                                    modifier = Modifier.testTag("clear_delivery_date_button")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "مسح تاريخ التسليم")
                                }
                            }
                        }

                        // Extras Builder
                        Text(
                            text = "إضافات على الباقة (ألبوم، فيديو ريلز...)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        extras.forEachIndexed { idx, ex ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${ex.label} — ${ReceiptGenerator.formatMoney(ex.price, currency)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val updated = extras.toMutableList().apply { removeAt(idx) }
                                            extrasRaw = ReceiptExtrasCodec.serialize(updated)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "حذف الإضافة", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newExtraLabel,
                                onValueChange = { newExtraLabel = it.take(60) },
                                label = { Text("الإضافة") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = newExtraPriceText,
                                onValueChange = { newExtraPriceText = StudioDigits.sanitizeDecimalInput(it, maxLength = 8) },
                                label = { Text("السعر") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(0.9f)
                            )
                            IconButton(
                                onClick = {
                                    val lbl = newExtraLabel.trim()
                                    val prc = StudioDigits.parseNumberOrZero(newExtraPriceText)
                                    if (lbl.isNotBlank()) {
                                        extrasRaw = ReceiptExtrasCodec.serialize(extras + ReceiptExtra(lbl, prc))
                                        newExtraLabel = ""
                                        newExtraPriceText = ""
                                    }
                                },
                                modifier = Modifier.testTag("add_extra_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "إضافة بند", tint = studioTheme.accent)
                            }
                        }

                        // Internal Management Costs
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = "تكاليف الإدارة والأرباح (لا تظهر في إيصال العميل)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = photographerName,
                            onValueChange = { photographerName = it.take(100) },
                            label = { Text("اسم المصور المسؤول") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (existingBookings.isNotEmpty()) {
                            val photoSuggestions = remember(existingBookings, photographerName) {
                                ExpenseAndTeamAnalytics.suggestPhotographers(existingBookings, photographerName, limit = 5)
                                    .filterNot { it.equals(photographerName.trim(), ignoreCase = true) }
                            }
                            if (photoSuggestions.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(photoSuggestions) { photo ->
                                        FilterChip(
                                            selected = false,
                                            onClick = { photographerName = photo },
                                            label = { Text(photo, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = printCostText,
                                onValueChange = { printCostText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                                label = { Text("الطباعة ($currency)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = photographerFeeText,
                                onValueChange = { photographerFeeText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                                label = { Text("أجر المصور ($currency)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = emerald.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("صافي الربح (${financials.profitMarginPercent}%):", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = ReceiptGenerator.formatMoney(financials.netProfit, currency),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (financials.netProfit >= 0.0) emerald else crimson
                                )
                            }
                        }

                        if (!isEdit) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = autoCreateFollowUp,
                                    onCheckedChange = { autoCreateFollowUp = it },
                                    colors = CheckboxDefaults.colors(checkedColor = studioTheme.accent),
                                    modifier = Modifier.testTag("auto_followup_checkbox")
                                )
                                Text(
                                    text = "إضافة مهمة متابعة تلقائية في تبويب المتابعة",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it.take(1000) },
                            label = { Text("ملاحظات تظهر في الإيصال") },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().testTag("booking_notes_input")
                        )
                    }
                }
            }
        }

        if (validationError != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = validationError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Primary Save & Generate Receipt CTA
        Button(
            onClick = {
                val bookingToSave = buildBookingForSave()
                when {
                    clientName.isBlank() -> validationError = "يرجى إدخال اسم العميل"
                    packageName.isBlank() -> validationError = "يرجى إدخال اسم الباقة أو تفاصيل العرض"
                    bookingToSave.totalAmount <= 0.0 -> validationError = "يرجى إدخال السعر الإجمالي (أكبر من صفر)"
                    conflicts.isNotEmpty() || photographerConflicts.isNotEmpty() -> showConflictConfirmDialog = true
                    else -> {
                        validationError = null
                        onSave(bookingToSave, autoCreateFollowUp)
                    }
                }
            },
            enabled = !isSaving,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = studioTheme.accent,
                contentColor = studioTheme.onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("save_booking_receipt_button")
        ) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = studioTheme.onAccent,
                    strokeWidth = 2.5.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("جاري الحفظ...", fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isEdit) "حفظ التعديلات" else "حفظ الحجز وإصدار الإيصال",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(36.dp))
    }

    if (showConflictConfirmDialog && (conflicts.isNotEmpty() || photographerConflicts.isNotEmpty())) {
        val conflict = conflicts.firstOrNull()
        val photoConflict = photographerConflicts.firstOrNull()
        val dialogMessage = buildString {
            if (conflict != null) {
                append("يوجد حجز آخر في نفس التوقيت للعميل \"${conflict.clientName}\" الساعة ${ReceiptGenerator.formatSessionTime(conflict.sessionDateMillis)}. ")
            }
            if (photoConflict != null) {
                val whenStr = if (photoConflict.hasExplicitTime) {
                    "الساعة ${ReceiptGenerator.formatSessionTime(photoConflict.sessionDateMillis)}"
                } else {
                    "في نفس اليوم"
                }
                append("المصور ${photographerName.trim()} مرتبط بحجز أ/ \"${photoConflict.clientName}\" ($whenStr). ")
            }
            append("هل تريد الحفظ رغم التعارض أم تعديل الموعد؟")
        }
        AlertDialog(
            onDismissRequest = { showConflictConfirmDialog = false },
            title = { Text(if (conflict != null) "تعارض في موعد الحجز" else "تنبيه تعارض جدول المصور") },
            text = { Text(dialogMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        showConflictConfirmDialog = false
                        onSave(buildBookingForSave(), autoCreateFollowUp)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioAmber)
                ) { Text("حفظ رغم التعارض", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showConflictConfirmDialog = false }) { Text("تعديل الموعد") }
            }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = localMillisToUtcMidnight(selectedDateMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = utcMillis
                            }
                            val localCal = Calendar.getInstance().apply {
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, selectedHour)
                                set(Calendar.MINUTE, selectedMinute)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }
                            selectedDateMillis = localCal.timeInMillis
                            val existingDeliveryMillis = ExpenseAndTeamAnalytics.parseDeliveryDateMillis(deliveryDate)
                            val sessionDayStart = BookingAutoLifecycleLogic.startOfTodayMillis(localCal.timeInMillis)
                            if (selectedPackageDeliveryDays > 0) {
                                deliveryDate = ReceiptPricingCalculator.computeDeliveryDateIso(
                                    localCal.timeInMillis,
                                    selectedPackageDeliveryDays
                                )
                            } else if (existingDeliveryMillis != null && existingDeliveryMillis < sessionDayStart) {
                                deliveryDate = ReceiptPricingCalculator.computeDeliveryDateIso(
                                    localCal.timeInMillis,
                                    7
                                )
                            }
                        }
                        showDatePicker = false
                    }
                ) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("إلغاء") } }
        ) { DatePicker(state = datePickerState) }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = selectedHour,
            initialMinute = selectedMinute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("اختيار توقيت السيشن") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedHour = timePickerState.hour
                        selectedMinute = timePickerState.minute
                        hasExplicitTime = true
                        showTimePicker = false
                    }
                ) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("إلغاء") } }
        )
    }

    if (showDeliveryDatePicker) {
        val initialDeliveryMillis = remember(deliveryDate, combinedSessionMillis) {
            val parsedExisting = ExpenseAndTeamAnalytics.parseDeliveryDateMillis(deliveryDate)
            val baseMillis = parsedExisting ?: BookingAutoLifecycleLogic.addLocalDays(combinedSessionMillis, 14)
            localMillisToUtcMidnight(baseMillis)
        }
        val state = rememberDatePickerState(initialSelectedDateMillis = initialDeliveryMillis)
        DatePickerDialog(
            onDismissRequest = { showDeliveryDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { utcMillis ->
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = utcMillis
                            }
                            val localMillis = Calendar.getInstance().apply {
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, 12)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            deliveryDate = ReceiptGenerator.formatSessionIsoDate(localMillis)
                            selectedPackageDeliveryDays = 0
                        }
                        showDeliveryDatePicker = false
                    }
                ) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { showDeliveryDatePicker = false }) { Text("إلغاء") } }
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun SectionFormCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}
