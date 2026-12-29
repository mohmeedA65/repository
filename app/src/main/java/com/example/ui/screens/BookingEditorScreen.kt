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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Celebration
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.OrderSource
import com.example.data.SourceKind
import com.example.ui.components.ClientSourceField
import com.example.contacts.SaveToContactsButton
import com.example.data.OrderTextResult
import com.example.ui.components.OrderTextCard
import com.example.data.LocalStudioPermissions
import com.example.data.StudioMember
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
import com.example.location.EgyptVenueResolver
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.components.EditorialReceiptCard
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.localizedCurrency
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import java.util.Calendar
import java.util.TimeZone

/** Where the client came from, as chosen in the form. No kind takes an earlier answer away. */
class ClientSourceChoice(val kind: SourceKind?, val campaign: String)

/** The most the database takes for an occasion. */
private const val MAX_OCCASION = 80

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookingEditorScreen(
    existingBooking: Booking?,
    existingBookings: List<Booking>,
    generatedSerial: String,
    packages: List<StudioPackage>,
    profile: StudioProfile,
    isSaving: Boolean,
    onSave: (Booking, Boolean) -> Unit = { _, _ -> },
    onCancel: (() -> Unit)? = null,
    prefillClientName: String = "",
    prefillClientPhone: String = "",
    prefillClientPhone2: String = "",
    prefillDateMillis: Long? = null,
    teamMembers: List<StudioMember> = emptyList(),
    onFeedback: (String) -> Unit = {},
    clientSource: OrderSource? = null,
    campaigns: List<String> = emptyList(),
    /** Saves the order with where its client came from; null when that answer was not changed. */
    onSaveWithSource: ((Booking, Boolean, ClientSourceChoice?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
    val haptic = LocalHapticFeedback.current
    // Managers book and collect, but do not see printing costs, photographer pay or profit
    val showInternalCosts = LocalStudioPermissions.current.canSeeProfitAndExpenses
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()

    val isEdit = existingBooking != null && existingBooking.id.isNotBlank()
    val editorKey = existingBooking?.id?.ifBlank { generatedSerial } ?: "$generatedSerial:${prefillDateMillis ?: 0L}:$prefillClientName:$prefillClientPhone2"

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
    val initialPhone1Raw = existingBooking?.clientPhone ?: prefillClientPhone
    val initialPhone2Raw = existingBooking?.clientPhone2 ?: prefillClientPhone2
    val initialPhones = remember(editorKey) {
        StudioPhoneUtils.splitBookingPhones(initialPhone1Raw, initialPhone2Raw)
    }
    val initialClientPhone = remember(editorKey) {
        initialPhones.first.ifBlank {
            StudioDigits.normalizeToLatin(initialPhone1Raw).trim()
        }
    }
    val initialClientPhone2 = remember(editorKey) {
        initialPhones.second.ifBlank {
            StudioDigits.normalizeToLatin(initialPhone2Raw).trim()
        }
    }
    var clientPhone by rememberSaveable(editorKey) { mutableStateOf(initialClientPhone) }
    var clientPhone2 by rememberSaveable(editorKey) { mutableStateOf(initialClientPhone2) }
    var occasionType by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking?.occasionType ?: "")
    }
    var packageName by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.packageName ?: "") }
    var location by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.location ?: "") }
    var pastedVenueLat by rememberSaveable(editorKey) { mutableStateOf<Double?>(null) }
    var pastedVenueLng by rememberSaveable(editorKey) { mutableStateOf<Double?>(null) }
    var pastedVenueRadius by rememberSaveable(editorKey) { mutableStateOf<Int?>(null) }
    var deliveryDate by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.deliveryDate ?: "") }
    var selectedPackageDeliveryDays by rememberSaveable(editorKey) { mutableIntStateOf(0) }
    var lastPresetPrintCost by rememberSaveable(editorKey) { mutableStateOf("") }
    var lastPresetOccasion by rememberSaveable(editorKey) { mutableStateOf("") }
    var lastPresetNotes by rememberSaveable(editorKey) { mutableStateOf("") }
    var lastSortedNotes by rememberSaveable(editorKey) { mutableStateOf("") }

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
    // The paid amount when the editor opened: while it is left alone, the live amount is what is saved.
    val initialDepositText = rememberSaveable(editorKey) {
        if (existingBooking != null && existingBooking.depositAmount > 0.0) {
            GoogleSheetsSyncClient.formatNumericString(existingBooking.depositAmount)
        } else ""
    }
    var depositText by rememberSaveable(editorKey) { mutableStateOf(initialDepositText) }
    // Team members on this shoot; a photographer only sees bookings they are on
    val initialAssignedRaw = remember(editorKey) { existingBooking?.assignedEmails.orEmpty().joinToString(",") }
    var assignedRaw by rememberSaveable(editorKey) { mutableStateOf(initialAssignedRaw) }
    val assignedList = remember(assignedRaw) { assignedRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() } }
    // Each member's fee for this order, "email=amount;email=amount" so it survives rotation
    val initialCrewFeesRaw = remember(editorKey) {
        existingBooking?.crewFees.orEmpty().entries.joinToString(";") { (email, fee) ->
            "$email=${if (fee % 1.0 == 0.0) fee.toLong().toString() else fee.toString()}"
        }
    }
    var crewFeesRaw by rememberSaveable(editorKey) { mutableStateOf(initialCrewFeesRaw) }
    val crewFeeTexts = remember(crewFeesRaw) {
        crewFeesRaw.split(';').mapNotNull { part ->
            val email = part.substringBefore('=', "").trim()
            if (email.isEmpty()) null else email to part.substringAfter('=', "").trim()
        }.toMap()
    }
    fun setCrewFeeText(email: String, text: String) {
        crewFeesRaw = (crewFeeTexts + (email to text)).entries.joinToString(";") { "${it.key}=${it.value}" }
    }
    var crewNote by rememberSaveable(editorKey) { mutableStateOf(existingBooking?.crewNote ?: "") }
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

    // An order with no date yet stays without one until a day is picked here.
    var dateChosen by rememberSaveable(editorKey) {
        mutableStateOf(existingBooking == null || existingBooking.id.isBlank() || existingBooking.sessionDateMillis > 0L)
    }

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
    var showDiscardConfirm by rememberSaveable(editorKey) { mutableStateOf(false) }
    var previewTheme by rememberSaveable(profile.receiptTheme) { mutableStateOf(profile.receiptThemeEnum()) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    val initialBaseText = remember(editorKey) {
        val base = existingBooking?.baseAmount() ?: 0.0
        if (base > 0.0) GoogleSheetsSyncClient.formatNumericString(base) else ""
    }
    val initialPrintCostText = remember(editorKey) {
        if (existingBooking != null && existingBooking.printCost > 0.0) {
            GoogleSheetsSyncClient.formatNumericString(existingBooking.printCost)
        } else ""
    }
    val initialPhotoFeeText = remember(editorKey) {
        if (existingBooking != null && existingBooking.photographerFee > 0.0) {
            GoogleSheetsSyncClient.formatNumericString(existingBooking.photographerFee)
        } else ""
    }
    // The saved answer can arrive after the form opened, so it shows until the person chooses.
    var sourceTouched by rememberSaveable(editorKey) { mutableStateOf(false) }
    var typedSourceKind by rememberSaveable(editorKey) { mutableStateOf<SourceKind?>(null) }
    var typedCampaign by rememberSaveable(editorKey) { mutableStateOf("") }
    val sourceKind = if (sourceTouched) typedSourceKind else clientSource?.kind
    val sourceCampaign = if (sourceTouched) typedCampaign else clientSource?.campaign.orEmpty()
    val sourceChanged = sourceKind != clientSource?.kind || sourceCampaign != clientSource?.campaign.orEmpty()

    val hasUnsavedChanges = sourceChanged ||
        clientName != (existingBooking?.clientName ?: prefillClientName) ||
            clientPhone != initialClientPhone ||
            clientPhone2 != initialClientPhone2 ||
            occasionType != (existingBooking?.occasionType ?: "") ||
            packageName != (existingBooking?.packageName ?: "") ||
            location != (existingBooking?.location ?: "") ||
            deliveryDate != (existingBooking?.deliveryDate ?: "") ||
            extrasRaw != (existingBooking?.extrasSummary ?: "") ||
            newExtraLabel.isNotBlank() ||
            baseAmountText != initialBaseText ||
            depositText != initialDepositText ||
            photographerName != (existingBooking?.photographerName ?: "") ||
            assignedRaw != initialAssignedRaw ||
            crewFeesRaw != initialCrewFeesRaw ||
            crewNote != (existingBooking?.crewNote ?: "") ||
            printCostText != initialPrintCostText ||
            photographerFeeText != initialPhotoFeeText ||
            notes != (existingBooking?.notes ?: "") ||
            selectedDateMillis != defaultCal.timeInMillis ||
            selectedHour != defaultCal.get(Calendar.HOUR_OF_DAY) ||
            selectedMinute != defaultCal.get(Calendar.MINUTE)

    val attemptCancel: () -> Unit = {
        if (onCancel != null) {
            if (hasUnsavedChanges && !isSaving) {
                showDiscardConfirm = true
            } else {
                onCancel()
            }
        }
    }
    if (onCancel != null) {
        BackHandler { attemptCancel() }
    }

    val combinedSessionMillis = remember(selectedDateMillis, selectedHour, selectedMinute, dateChosen) {
        if (!dateChosen) 0L else Calendar.getInstance().apply {
            timeInMillis = selectedDateMillis
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val parsedBase = StudioDigits.parseNumberOrZero(baseAmountText)
    val parsedDeposit = if (existingBooking != null && depositText == initialDepositText) {
        existingBooking.depositAmount
    } else {
        StudioDigits.parseNumberOrZero(depositText)
    }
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
    // The same rule as Booking.crewCost(): the members' fees when set, otherwise the single fee.
    val crewCostNow = assignedList.sumOf { email ->
        (StudioDigits.normalizeToLatin(crewFeeTexts[email].orEmpty()).toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
    }.takeIf { it > 0.0 } ?: parsedPhotoFee
    val financials = ReceiptPricingCalculator.calculate(
        baseAmount = parsedBase,
        extras = liveExtras,
        depositAmount = parsedDeposit,
        printCost = parsedPrintCost,
        photographerFee = crewCostNow
    )
    val isOverpaid = financials.finalTotal > 0.0 && parsedDeposit > financials.finalTotal
    val currency = profile.currency.ifBlank { "ج.م" }
    val displayCurrency = localizedCurrency(currency)

    fun applyPackage(pkg: StudioPackage, sessionMillis: Long) {
        packageName = pkg.name
        // Only a value the last package put there is replaced; what the person wrote stays.
        if (pkg.category.isNotBlank() && (occasionType.isBlank() || occasionType == lastPresetOccasion)) {
            occasionType = pkg.category.take(MAX_OCCASION)
            lastPresetOccasion = occasionType
        }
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
        if (pkg.deliveryDays > 0) {
            deliveryDate = ReceiptPricingCalculator.computeDeliveryDateIso(
                sessionMillis,
                pkg.deliveryDays
            )
        }
        if (notes.isBlank() || notes == lastPresetNotes) {
            notes = pkg.deliverables
        }
        lastPresetNotes = pkg.deliverables
    }

    fun setLocation(raw: String) {
        val parsed = if (raw.length > 200 || EgyptVenueResolver.extractGoogleMapsUrl(raw) != null) {
            EgyptVenueResolver.parseGoogleMapsUrlOrCoords(raw)
        } else {
            null
        }
        if (parsed != null) {
            pastedVenueLat = parsed.lat
            pastedVenueLng = parsed.lng
            pastedVenueRadius = parsed.radiusMeters
            location = if (raw.length > 200) {
                EgyptVenueResolver.extractPlaceNameFromMapsUrl(raw)?.take(200)
                    ?: "${parsed.lat}, ${parsed.lng}"
            } else {
                raw.take(200)
            }
        } else {
            pastedVenueLat = null
            pastedVenueLng = null
            pastedVenueRadius = null
            location = raw.take(200)
        }
    }

    /** Puts what the client's message says into the fields. What it does not say stays as it was. */
    fun fillFrom(read: OrderTextResult) {
        validationError = null
        if (read.clientName.isNotEmpty()) clientName = read.clientName
        if (read.phones.isNotEmpty()) {
            clientPhone = read.phones[0]
            clientPhone2 = read.phones.getOrElse(1) { "" }
        }
        if (read.hasDate) {
            selectedDateMillis = Calendar.getInstance().apply {
                clear()
                set(read.year, read.month - 1, read.day, 12, 0, 0)
            }.timeInMillis
            dateChosen = true
        }
        val hour = read.hour
        if (hour != null) {
            selectedHour = hour
            selectedMinute = read.minute ?: 0
            hasExplicitTime = true
        } else if (read.hasDate) {
            // No made-up hour: a day without one sits at noon, as in the rest of the app.
            selectedHour = 12
            selectedMinute = 0
            hasExplicitTime = false
        }
        val sessionMillis = if (!dateChosen) 0L else Calendar.getInstance().apply {
            timeInMillis = selectedDateMillis
            set(Calendar.HOUR_OF_DAY, selectedHour)
            set(Calendar.MINUTE, selectedMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        // Sorting the same text again replaces its notes instead of adding them twice.
        if (lastSortedNotes.isNotEmpty()) notes = notes.replace(lastSortedNotes, "").trim()
        val saved = if (read.packageIsSaved) packages.firstOrNull { it.name == read.packageName } else null
        if (saved != null) applyPackage(saved, sessionMillis) else if (read.packageName.isNotEmpty()) packageName = read.packageName
        if (read.occasion.isNotEmpty()) occasionType = read.occasion
        if (read.location.isNotEmpty()) setLocation(read.location)
        read.total?.let { baseAmountText = GoogleSheetsSyncClient.formatNumericString(it) }
        read.deposit?.let { depositText = GoogleSheetsSyncClient.formatNumericString(it) }
        lastSortedNotes = read.notes.joinToString("\n")
        if (lastSortedNotes.isNotEmpty()) {
            notes = listOf(notes.trim(), lastSortedNotes).filter { it.isNotEmpty() }.joinToString("\n").take(1000)
            showAdvancedOptions = true
        }
    }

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
        val trimmedLocation = location.trim()
        val locationUnchanged = existingBooking != null &&
            trimmedLocation.equals(existingBooking.location.trim(), ignoreCase = true)
        val immediateResolved = when {
            pastedVenueLat != null && pastedVenueLng != null -> Triple(
                pastedVenueLat,
                pastedVenueLng,
                pastedVenueRadius ?: EgyptVenueResolver.inferRadiusMeters(trimmedLocation)
            )
            locationUnchanged && existingBooking.hasResolvedVenueCoordinates() -> Triple(
                existingBooking.venueLat,
                existingBooking.venueLng,
                existingBooking.venueRadiusMeters
            )
            trimmedLocation.isNotEmpty() -> {
                val quick = EgyptVenueResolver.parseGoogleMapsUrlOrCoords(trimmedLocation)
                    ?: EgyptVenueResolver.resolveEgyptianLandmark(trimmedLocation)
                if (quick != null) Triple(quick.lat, quick.lng, quick.radiusMeters) else null
            }
            else -> null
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
            location = trimmedLocation,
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
            venueLat = immediateResolved?.first,
            venueLng = immediateResolved?.second,
            venueRadiusMeters = immediateResolved?.third ?: (existingBooking?.venueRadiusMeters ?: 250),
            locationSessions = existingBooking?.locationSessions ?: emptyMap(),
            assignedEmails = assignedList,
            crewFees = assignedList.associateWith { email ->
                StudioDigits.normalizeToLatin(crewFeeTexts[email].orEmpty()).toDoubleOrNull()?.coerceIn(0.0, 100_000_000.0) ?: 0.0
            }.filterValues { it > 0.0 },
            crewNote = crewNote.trim().take(1000),
            pendingSync = true,
            syncedToSheet = false
        )
    }

    val effectiveReceiptNumber = receiptNumber.ifBlank { generatedSerial }

    val matchedPackageDurationHours = remember(packages, packageName) {
        packages.firstOrNull { it.name.equals(packageName.trim(), ignoreCase = true) }
            ?.durationHours
            ?.takeIf { it > 0.0 }
            ?: 2.0
    }
    val conflictWindowMillis = remember(matchedPackageDurationHours) {
        (matchedPackageDurationHours * 60.0 * 60.0 * 1000.0)
            .toLong()
            .coerceIn(30L * 60L * 1000L, 12L * 60L * 60L * 1000L)
    }
    val slotDurationHours = remember(matchedPackageDurationHours) {
        kotlin.math.ceil(matchedPackageDurationHours).toInt().coerceIn(1, 12)
    }

    val conflictingBookings = remember(
        existingBookings,
        combinedSessionMillis,
        existingBooking?.id,
        hasExplicitTime,
        conflictWindowMillis
    ) {
        BookingConflictDetector.findConflicts(
            targetSessionMillis = combinedSessionMillis,
            existingBookings = existingBookings,
            excludeBookingId = existingBooking?.id.orEmpty(),
            targetHasExplicitTime = hasExplicitTime,
            conflictWindowMillis = conflictWindowMillis
        )
    }
    val photographerConflicts = remember(
        existingBookings,
        combinedSessionMillis,
        photographerName,
        existingBooking?.id,
        hasExplicitTime,
        conflictWindowMillis
    ) {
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
        conflictingBookings,
        photographerConflicts,
        existingBookings,
        combinedSessionMillis,
        existingBooking?.id,
        photographerName,
        slotDurationHours
    ) {
        if (conflictingBookings.isEmpty() && photographerConflicts.isEmpty()) {
            emptyList()
        } else {
            BookingConflictDetector.suggestAvailableSlotsOnDay(
                dayMillis = combinedSessionMillis,
                existingBookings = existingBookings,
                excludeBookingId = existingBooking?.id.orEmpty(),
                slotDurationHours = slotDurationHours,
                photographerName = photographerName
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Sticky Editor Header
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (onCancel != null) {
                            IconButton(
                                onClick = attemptCancel,
                                modifier = Modifier.testTag("editor_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("رجوع", "Back"))
                            }
                        }
                        Column {
                            Text(
                                text = if (isEdit) tr("تعديل الحجز", "Edit Booking") else tr("حجز جديد", "New Booking"),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr("إيصال #$effectiveReceiptNumber", "Receipt #$effectiveReceiptNumber"),
                                fontFamily = MoneyFontFamily,
                                fontSize = 12.sp,
                                color = LocalStudioTheme.current.accentText
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showLivePreview = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("toggle_receipt_preview_button")
                    ) {
                        Icon(Icons.Outlined.Visibility, contentDescription = tr("معاينة الإيصال", "Preview receipt"), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = tr("معاينة", "Preview"),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            }
        }

        // Lazy Scrollable Form Body (composes only visible sections on frame 1 so opening New/Edit Booking is instant)
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

        // New orders only: an order that already has payments is edited field by field.
        if (!isEdit) {
            item(key = "editor_section_text", contentType = "form_section") {
                OrderTextCard(packages = packages, stateKey = editorKey, onSorted = { fillFrom(it) })
            }
        }

        // SECTION 1: بيانات العميل
        item(key = "editor_section_client", contentType = "form_section") {
        SectionFormCard(title = tr("1. بيانات العميل", "1. Client Details")) {
            OutlinedTextField(
                value = clientName,
                onValueChange = { clientName = it.take(100); validationError = null },
                label = { Text(tr("اسم العميل *", "Client Name *")) },
                leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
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
                label = { Text(tr("رقم الهاتف 1 / واتساب", "Phone 1 / WhatsApp")) },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("client_phone_input")
            )
            OutlinedTextField(
                value = clientPhone2,
                onValueChange = { clientPhone2 = StudioDigits.normalizeToLatin(it).take(30) },
                label = { Text(tr("رقم هاتف بديل (هاتف 2)", "Alternate Phone (Phone 2)")) },
                leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("client_phone2_input")
            )
            SaveToContactsButton(
                clientName = clientName,
                sessionDateMillis = combinedSessionMillis,
                phone1 = clientPhone,
                phone2 = clientPhone2,
                occasion = occasionType,
                packageName = packageName,
                location = location,
                onResult = onFeedback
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
                            text = tr("عملاء مسجلون سابقاً (اضغط للتعبئة السريعة):", "Previous clients (tap to autofill):"),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalStudioTheme.current.accentText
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
                        shape = RoundedCornerShape(14.dp),
                        color = studioTheme.accent.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = tr(
                                "عميل عائد (${matchedExistingClient.bookingCount} حجوزات سابقة • إجمالي مدفوع ${ReceiptGenerator.formatMoney(matchedExistingClient.totalPaid, currency)})",
                                "Returning client (${matchedExistingClient.bookingCount} previous bookings • Total paid ${ReceiptGenerator.formatMoney(matchedExistingClient.totalPaid, currency)})"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalStudioTheme.current.accentText,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
        }

        // SECTION 2: تفاصيل الباقة والموعد
        item(key = "editor_section_schedule", contentType = "form_section") {
        SectionFormCard(title = tr("2. تفاصيل الباقة والموعد", "2. Package & Schedule")) {
            if (packages.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(packages, key = { it.id }) { pkg ->
                        val isPicked = packageName == pkg.name
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(
                                1.dp,
                                if (isPicked) studioTheme.accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    applyPackage(pkg, combinedSessionMillis)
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
                                    fontFamily = MoneyFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = LocalStudioTheme.current.accentText
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = occasionType,
                onValueChange = { occasionType = it.take(MAX_OCCASION) },
                label = { Text(tr("المناسبة", "Occasion")) },
                placeholder = { Text(tr("اكتب المناسبة زي ما تحب", "Write any occasion")) },
                leadingIcon = { Icon(Icons.Outlined.Celebration, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("occasion_input")
            )

            OutlinedTextField(
                value = packageName,
                onValueChange = { packageName = it.take(120); validationError = null },
                label = { Text(tr("اسم الباقة / تفاصيل العرض *", "Package Name / Offer Details *")) },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("package_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("pick_date_button")
                ) {
                    Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = ReceiptGenerator.formatSessionShortDate(combinedSessionMillis),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = { showTimePicker = true },
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("pick_time_button")
                ) {
                    Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (hasExplicitTime && dateChosen) ReceiptGenerator.formatSessionTime(combinedSessionMillis) else tr("تحديد وقت", "Set Time"),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AnimatedVisibility(visible = conflictingBookings.isNotEmpty()) {
                val firstConflict = conflictingBookings.firstOrNull()
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = amber.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("booking_conflict_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = amber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (conflictingBookings.size == 1 && firstConflict != null) {
                                    tr(
                                        "تعارض محتمل مع حجز ${firstConflict.clientName} (${ReceiptGenerator.formatSessionTime(firstConflict.sessionDateMillis)})",
                                        "Time overlap with ${firstConflict.clientName} (${ReceiptGenerator.formatSessionTime(firstConflict.sessionDateMillis)})"
                                    )
                                } else {
                                    tr(
                                        "تعارض محتمل مع ${conflictingBookings.size} حجوزات في نفس الفترة",
                                        "Time overlap with ${conflictingBookings.size} bookings in this window"
                                    )
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = amber
                            )
                        }
                        if (suggestedFreeSlots.isNotEmpty() && photographerConflicts.isEmpty()) {
                            Text(
                                text = tr("أوقات متاحة مقترحة في نفس اليوم:", "Suggested open slots on this day:"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(suggestedFreeSlots) { slotMillis ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val slotCal = Calendar.getInstance().apply { timeInMillis = slotMillis }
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

            AnimatedVisibility(visible = photographerConflicts.isNotEmpty()) {
                val firstPhotoConflict = photographerConflicts.firstOrNull()
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = crimson.copy(alpha = 0.13f),
                    border = BorderStroke(1.dp, crimson.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("photographer_conflict_banner")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = crimson,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (photographerConflicts.size == 1 && firstPhotoConflict != null) {
                                    tr(
                                        "تنبيه: المصور «${photographerName.trim()}» محجوز بالفعل مع ${firstPhotoConflict.clientName} (${if (firstPhotoConflict.hasExplicitTime) ReceiptGenerator.formatSessionTime(firstPhotoConflict.sessionDateMillis) else "نفس اليوم"})",
                                        "Double-booking: Photographer \"${photographerName.trim()}\" is already booked with ${firstPhotoConflict.clientName} (${if (firstPhotoConflict.hasExplicitTime) ReceiptGenerator.formatSessionTime(firstPhotoConflict.sessionDateMillis) else "same day"})"
                                    )
                                } else {
                                    tr(
                                        "تنبيه: المصور «${photographerName.trim()}» لديه ${photographerConflicts.size} حجوزات متعارضة في نفس الفترة",
                                        "Double-booking: Photographer \"${photographerName.trim()}\" has ${photographerConflicts.size} conflicting shoots in this window"
                                    )
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = crimson
                            )
                        }
                        if (suggestedFreeSlots.isNotEmpty()) {
                            Text(
                                text = tr("أوقات متاحة لهذا المصور في نفس اليوم:", "Open slots for this photographer today:"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(suggestedFreeSlots) { slotMillis ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val slotCal = Calendar.getInstance().apply { timeInMillis = slotMillis }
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

            OutlinedTextField(
                value = location,
                onValueChange = { setLocation(it) },
                label = { Text(tr("مكان التصوير / القاعة", "Location / Venue")) },
                leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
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
                    text = tr("التذكير قبل السيشن:", "Reminder before session:"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ReminderOption.entries) { option ->
                    FilterChip(
                        selected = reminderMinutes == option.minutes,
                        onClick = { reminderMinutes = option.minutes },
                        label = { Text(option.displayLabel(appLanguage)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
                        ),
                        modifier = Modifier.testTag("reminder_option_${option.minutes}")
                    )
                }
            }
        }
        }

        // SECTION 3: الدفع والعربون
        val activeTeam = teamMembers.filter { it.active && it.memberEmail.isNotBlank() }
        if (activeTeam.isNotEmpty() || assignedList.isNotEmpty()) {
            item(key = "editor_section_team", contentType = "form_section") {
                SectionFormCard(title = tr("فريق التصوير", "Shoot Team")) {
                    Text(
                        text = tr(
                            "اختار مين من الفريق رايح الأوردر ده وحدد أجر كل واحد. العضو بيشوف الأوردرات اللي اتبعتت له بس: بيانات العميل والباقي عليه وأجره هو.",
                            "Pick who is on this order and set each person's fee. A member only sees orders sent to them: the client's details, what is left to collect, and their own fee."
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val knownEmails = activeTeam.map { it.memberEmail.lowercase() }.toSet()
                    val chipEntries = activeTeam.map { it.memberEmail.lowercase() to it.label.ifBlank { it.memberEmail.substringBefore('@') } } +
                        assignedList.filter { it !in knownEmails }.map { it to it.substringBefore('@') }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(chipEntries, key = { it.first }) { (email, name) ->
                            val selected = email in assignedList
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    val next = if (selected) assignedList - email else (assignedList + email).take(10)
                                    assignedRaw = next.joinToString(",")
                                    if (!selected && photographerName.isBlank()) photographerName = name
                                },
                                label = { Text(name, maxLines = 1) },
                                modifier = Modifier.testTag("assign_member_$email")
                            )
                        }
                    }
                    val nameByEmail = chipEntries.toMap()
                    assignedList.forEach { email ->
                        OutlinedTextField(
                            value = crewFeeTexts[email].orEmpty(),
                            onValueChange = { input -> setCrewFeeText(email, StudioDigits.sanitizeDecimalInput(input, maxLength = 9)) },
                            label = {
                                Text(
                                    tr(
                                        "أجر ${nameByEmail[email] ?: email.substringBefore('@')} ($displayCurrency)",
                                        "${nameByEmail[email] ?: email.substringBefore('@')}'s fee ($displayCurrency)"
                                    )
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("crew_fee_$email")
                        )
                    }
                    if (assignedList.isNotEmpty()) {
                        OutlinedTextField(
                            value = crewNote,
                            onValueChange = { crewNote = it.take(1000) },
                            label = { Text(tr("التفاصيل المطلوبة من الفريق", "What the team needs to do")) },
                            supportingText = {
                                Text(tr("بتظهر للعضو في الأوردر بتاعه", "Shown to the member on their order"))
                            },
                            minLines = 2,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("crew_note_input")
                        )
                    }
                }
            }
        }

        item(key = "editor_section_payment", contentType = "form_section") {
        SectionFormCard(title = tr("3. الدفع والعربون", "3. Payment & Deposit")) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = baseAmountText,
                    onValueChange = { input ->
                        baseAmountText = StudioDigits.sanitizeDecimalInput(input, maxLength = 10)
                    },
                    label = { Text(tr("السعر ($displayCurrency)", "Price ($displayCurrency)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).testTag("total_amount_input")
                )
                OutlinedTextField(
                    value = depositText,
                    onValueChange = { input ->
                        depositText = StudioDigits.sanitizeDecimalInput(input, maxLength = 10)
                    },
                    label = { Text(tr("العربون ($displayCurrency)", "Deposit ($displayCurrency)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).testTag("deposit_amount_input")
                )
            }

            if (isOverpaid) {
                Surface(
                    color = amber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, amber.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("overpaid_warning_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = amber, modifier = Modifier.size(18.dp))
                        Text(
                            text = tr(
                                "تنبيه: مبلغ العربون (${ReceiptGenerator.formatMoney(parsedDeposit, currency)}) أكبر من إجمالي الحجز (${ReceiptGenerator.formatMoney(financials.finalTotal, currency)}).",
                                "Warning: Deposit (${ReceiptGenerator.formatMoney(parsedDeposit, currency)}) exceeds booking total (${ReceiptGenerator.formatMoney(financials.finalTotal, currency)})."
                            ),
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
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(42.dp).testTag("quick_deposit_50_button")
                    ) { Text(tr("عربون 50%", "50% Deposit"), maxLines = 1, softWrap = false) }
                    OutlinedButton(
                        onClick = { depositText = GoogleSheetsSyncClient.formatNumericString(financials.finalTotal) },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.weight(1f).height(42.dp).testTag("quick_deposit_100_button")
                    ) { Text(tr("مدفوع 100%", "100% Paid"), maxLines = 1, softWrap = false) }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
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
                            Text(tr("الإجمالي النهائي (شامل الإضافات):", "Final Total (incl. extras):"), style = MaterialTheme.typography.labelSmall)
                            Text(
                                text = ReceiptGenerator.formatMoney(financials.finalTotal, currency),
                                fontFamily = MoneyFontFamily,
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
                            text = tr("المبلغ المتبقي:", "Remaining Balance:"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ReceiptGenerator.formatMoney(financials.remaining, currency),
                            fontFamily = MoneyFontFamily,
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
                        label = { Text(method.displayLabel(appLanguage)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = studioTheme.accent,
                            selectedLabelColor = studioTheme.onAccent
                        ),
                        modifier = Modifier.testTag("payment_method_${method.name.lowercase()}")
                    )
                }
            }
        }
        }

        if (onSaveWithSource != null) item(key = "editor_section_source", contentType = "form_section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr("العميل جه منين؟ (اختياري)", "How did they find you? (optional)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    ClientSourceField(
                        kind = sourceKind,
                        campaign = sourceCampaign,
                        campaigns = campaigns,
                        onChange = { kind, campaign ->
                            sourceTouched = true
                            typedSourceKind = kind
                            typedCampaign = campaign
                        }
                    )
                }
            }
        }

        // Collapsible Optional Details Card
        item(key = "editor_section_advanced", contentType = "form_section") {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                            text = tr("خيارات إضافية (اختياري)", "Additional Options (Optional)"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(
                                "تاريخ التسليم، إضافات، ملاحظات الإيصال، تكاليف الإدارة",
                                "Delivery date, extras, receipt notes, internal costs"
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = if (showAdvancedOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = tr("عرض الخيارات الإضافية", "Toggle additional options"),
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
                        // Delivery Date Picker Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { showDeliveryDatePicker = true },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("pick_delivery_date_button")
                            ) {
                                Icon(Icons.Outlined.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (deliveryDate.isBlank()) tr("اختيار تاريخ التسليم", "Select Delivery Date") else tr("التسليم: $deliveryDate", "Delivery: $deliveryDate"),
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
                                    Icon(Icons.Filled.Close, contentDescription = tr("مسح تاريخ التسليم", "Clear delivery date"))
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f))

                        // Extras Builder
                        Text(
                            text = tr("إضافات على الباقة (ألبوم، فيديو ريلز...)", "Package Add-ons (Album, Reels video...)"),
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
                                        Icon(Icons.Filled.Close, contentDescription = tr("حذف الإضافة", "Remove add-on"), modifier = Modifier.size(16.dp))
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
                                label = { Text(tr("الإضافة", "Add-on")) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = newExtraPriceText,
                                onValueChange = { newExtraPriceText = StudioDigits.sanitizeDecimalInput(it, maxLength = 8) },
                                label = { Text(tr("السعر", "Price")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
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
                                Icon(Icons.Filled.Add, contentDescription = tr("إضافة بند", "Add item"), tint = studioTheme.accent)
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.32f))

                        // Internal Management Costs
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(15.dp))
                            Text(
                                text = if (showInternalCosts) {
                                    tr("تكاليف الإدارة والأرباح (لا تظهر في إيصال العميل)", "Internal Costs & Profit (Hidden from client receipt)")
                                } else {
                                    tr("المصور المسؤول (لا يظهر في إيصال العميل)", "Assigned photographer (hidden from client receipt)")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedTextField(
                            value = photographerName,
                            onValueChange = { photographerName = it.take(100) },
                            label = { Text(tr("اسم المصور المسؤول", "Assigned Photographer")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("photographer_name_input")
                        )
                        if (photographerConflicts.isNotEmpty()) {
                            Text(
                                text = tr(
                                    "تعارض جدول: هذا المصور لديه حجز آخر متداخل في نفس الموعد",
                                    "Schedule conflict: this photographer already has an overlapping shoot"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = crimson,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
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
                        if (showInternalCosts) Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = printCostText,
                                onValueChange = { printCostText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                                label = { Text(tr("الطباعة ($displayCurrency)", "Printing ($displayCurrency)")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = photographerFeeText,
                                onValueChange = { photographerFeeText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                                label = { Text(tr("أجر المصور ($displayCurrency)", "Photographer Fee ($displayCurrency)")) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (showInternalCosts) Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = emerald.copy(alpha = 0.10f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tr("صافي الربح (${financials.profitMarginPercent}%):", "Net Profit (${financials.profitMarginPercent}%):"), style = MaterialTheme.typography.labelMedium)
                                Text(
                                    text = ReceiptGenerator.formatMoney(financials.netProfit, currency),
                                    fontFamily = MoneyFontFamily,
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
                                    text = tr("إضافة مهمة متابعة تلقائية في تبويب المتابعة", "Auto-add a follow-up task in the Follow-Up tab"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it.take(1000) },
                            label = { Text(tr("ملاحظات تظهر في الإيصال", "Notes shown on receipt")) },
                            minLines = 2,
                            maxLines = 4,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth().testTag("booking_notes_input")
                        )
                    }
                }
            }
        }
        }

            item(key = "editor_bottom_spacer", contentType = "spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        // Sticky Bottom Save Bar with Live Financial Summary
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (validationError != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = validationError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("الإجمالي:", "Total:"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ReceiptGenerator.formatMoney(financials.finalTotal, currency),
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("المتبقي:", "Remaining:"),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val isSettled = financials.finalTotal > 0.0 && financials.remaining <= 0.0
                            Text(
                                text = if (isSettled) {
                                    tr("خالص ✓", "Settled ✓")
                                } else {
                                    ReceiptGenerator.formatMoney(financials.remaining, currency)
                                },
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (isSettled) emerald else amber
                            )
                        }
                    }

                    // Primary Save & Generate Receipt CTA
                    Button(
                        onClick = {
                            val bookingToSave = buildBookingForSave()
                            when {
                                clientName.isBlank() -> validationError = AppLocalization.tr("يرجى إدخال اسم العميل", "Please enter the client name")
                                packageName.isBlank() -> validationError = AppLocalization.tr("يرجى إدخال اسم الباقة أو تفاصيل العرض", "Please enter the package name or offer details")
                                bookingToSave.totalAmount <= 0.0 -> validationError = AppLocalization.tr("يرجى إدخال السعر الإجمالي (أكبر من صفر)", "Please enter a total price greater than zero")
                                else -> {
                                    validationError = null
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (onSaveWithSource != null) {
                                        onSaveWithSource(bookingToSave, autoCreateFollowUp, if (sourceChanged) ClientSourceChoice(sourceKind, sourceCampaign) else null)
                                    } else {
                                        onSave(bookingToSave, autoCreateFollowUp)
                                    }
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
                            .height(50.dp)
                            .testTag("save_booking_receipt_button")
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = studioTheme.onAccent,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(tr("جاري الحفظ...", "Saving..."), fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isEdit) tr("حفظ التعديلات", "Save Changes") else tr("حفظ الحجز وإصدار الإيصال", "Save Booking & Issue Receipt"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showLivePreview) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showLivePreview = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr("معاينة الإيصال المباشرة", "Live Receipt Preview"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(onClick = { showLivePreview = false }) {
                        Text(tr("إغلاق", "Close"))
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReceiptTheme.entries) { themeOpt ->
                        FilterChip(
                            selected = previewTheme == themeOpt,
                            onClick = { previewTheme = themeOpt },
                            label = { Text(themeOpt.displayLabel(appLanguage)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = studioTheme.accent,
                                selectedLabelColor = studioTheme.onAccent
                            ),
                            modifier = Modifier.testTag("preview_theme_${themeOpt.name.lowercase()}")
                        )
                    }
                }
                val previewBooking = remember(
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
                EditorialReceiptCard(
                    booking = previewBooking,
                    profile = profile,
                    onShareImage = {},
                    onShareWhatsApp = {},
                    showShareActions = false,
                    overrideTheme = previewTheme
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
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
                            dateChosen = true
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
                ) { Text(tr("تأكيد", "Confirm")) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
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
            title = { Text(tr("اختيار توقيت السيشن", "Select Session Time")) },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedHour = timePickerState.hour
                        selectedMinute = timePickerState.minute
                        hasExplicitTime = true
                        showTimePicker = false
                    }
                ) { Text(tr("تأكيد", "Confirm")) }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
        )
    }

    if (showDeliveryDatePicker) {
        val initialDeliveryMillis = remember(deliveryDate, combinedSessionMillis) {
            val parsedExisting = ExpenseAndTeamAnalytics.parseDeliveryDateMillis(deliveryDate)
            val baseMillis = parsedExisting ?: BookingAutoLifecycleLogic.addLocalDays(if (dateChosen) combinedSessionMillis else System.currentTimeMillis(), 14)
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
                ) { Text(tr("تأكيد", "Confirm")) }
            },
            dismissButton = { TextButton(onClick = { showDeliveryDatePicker = false }) { Text(tr("إلغاء", "Cancel")) } }
        ) { DatePicker(state = state) }
    }

    if (showDiscardConfirm && onCancel != null) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text(tr("تجاهل التغييرات غير المحفوظة؟", "Discard unsaved changes?")) },
            text = {
                Text(
                    tr(
                        "لديك تعديلات لم يتم حفظها بعد. هل تريد الرجوع وتجاهل هذه التغييرات؟",
                        "You have unsaved edits in this booking. Are you sure you want to go back and discard them?"
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardConfirm = false
                        onCancel()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = crimson),
                    modifier = Modifier.testTag("confirm_discard_booking_button")
                ) {
                    Text(tr("تجاهل والرجوع", "Discard"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text(tr("متابعة التعديل", "Keep Editing"))
                }
            }
        )
    }
}

@Composable
private fun SectionFormCard(
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StudioSectionHeader(title = title)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content()
            }
        }
    }
}
