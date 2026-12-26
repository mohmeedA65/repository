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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.ReceiptTheme
import com.example.data.ReminderOption
import com.example.data.StudioDigits
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.location.GeofenceArmStatus
import com.example.location.GeofenceRuntimeSnapshot
import com.example.notifications.SessionReminderScheduler
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.sync.GoogleSheetsSyncScheduler
import com.example.sync.SheetIssue
import com.example.sync.SheetSyncResult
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
import com.example.ui.theme.StudioCrimson
import com.example.widget.NextSessionWidgetUpdater
import com.example.widget.WidgetBackgroundRefreshScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun SubScreenTopBar(
    title: String,
    onBack: () -> Unit,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("settings_subscreen_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("رجوع", "Back"))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        action?.invoke()
    }
}

@Composable
internal fun PackagesSubScreen(
    packages: List<StudioPackage>,
    currency: String,
    isSaving: Boolean = false,
    onSavePackage: (StudioPackage) -> Unit,
    onDeletePackage: (String) -> Unit,
    onAddStarterPackages: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
    val crimson = semanticCrimsonColor()
    var editingPackageId by rememberSaveable { mutableStateOf<String?>(null) }
    var showPackageDialog by rememberSaveable { mutableStateOf(false) }
    var deletingPackageId by rememberSaveable { mutableStateOf<String?>(null) }

    val editingPackage = remember(packages, editingPackageId) {
        editingPackageId?.let { id -> packages.firstOrNull { it.id == id } }
    }
    val packageToDelete = remember(packages, deletingPackageId) {
        deletingPackageId?.let { id -> packages.firstOrNull { it.id == id } }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SubScreenTopBar(
                title = tr("الباقات والأسعار", "Packages and prices"),
                onBack = onBack,
                action = {
                    Button(
                        onClick = {
                            editingPackageId = null
                            showPackageDialog = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = studioTheme.accent,
                            contentColor = studioTheme.onAccent
                        ),
                        modifier = Modifier.heightIn(min = 40.dp).testTag("add_package_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(tr("باقة جديدة", "New Package"), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            )
        }

        if (packages.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = tr(
                                "أضف باقاتك الخاصة لتسريع كتابة إيصالات الحجز وحساب تكلفة الطباعة والتسليم تلقائياً.",
                                "Add your custom packages to speed up booking creation and auto-fill print costs and delivery dates."
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onAddStarterPackages,
                            enabled = !isSaving,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier.testTag("add_starter_packages_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(tr("إضافة 4 باقات تصوير افتراضية", "Add 4 Starter Packages"))
                        }
                    }
                }
            }
        } else {
            item {
                StudioSectionHeader(
                    title = tr("الباقات المتاحة (${packages.size})", "Available Packages (${packages.size})")
                )
            }
            items(packages, key = { it.id }) { pkg ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = pkg.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(ReceiptGenerator.formatMoney(pkg.price, currency))
                                    if (pkg.defaultPrintCost > 0.0) {
                                        append(
                                            if (appLanguage.isEnglish) {
                                                " • Print ${ReceiptGenerator.formatNumberLatin(pkg.defaultPrintCost)}"
                                            } else {
                                                " • طباعة ${ReceiptGenerator.formatNumberLatin(pkg.defaultPrintCost)}"
                                            }
                                        )
                                    }
                                    if (pkg.deliveryDays > 0) {
                                        append(
                                            if (appLanguage.isEnglish) {
                                                " • Delivery ${pkg.deliveryDays}d"
                                            } else {
                                                " • تسليم ${pkg.deliveryDays} يوم"
                                            }
                                        )
                                    }
                                    if (pkg.durationHours > 0.0) {
                                        val hrs = GoogleSheetsSyncClient.formatNumericString(pkg.durationHours)
                                        append(
                                            if (appLanguage.isEnglish) {
                                                " • ${hrs}h"
                                            } else {
                                                " • $hrs س"
                                            }
                                        )
                                    }
                                },
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = LocalStudioTheme.current.accentText
                            )
                            if (pkg.deliverables.isNotBlank()) {
                                Text(
                                    text = pkg.deliverables,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    editingPackageId = pkg.id
                                    showPackageDialog = true
                                },
                                modifier = Modifier.size(38.dp).testTag("edit_package_${pkg.id}")
                            ) {
                                Icon(Icons.Filled.Edit, contentDescription = tr("تعديل الباقة", "Edit package"), modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { deletingPackageId = pkg.id },
                                modifier = Modifier.size(38.dp).testTag("delete_package_${pkg.id}")
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = tr("حذف الباقة", "Delete package"), tint = crimson, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPackageDialog) {
        PackageEditorDialog(
            initial = editingPackage,
            currency = currency,
            onDismiss = {
                showPackageDialog = false
                editingPackageId = null
            },
            onConfirm = { pkg ->
                showPackageDialog = false
                editingPackageId = null
                onSavePackage(pkg)
            }
        )
    }

    packageToDelete?.let { pkg ->
        AlertDialog(
            onDismissRequest = { deletingPackageId = null },
            title = { Text(tr("حذف الباقة", "Delete Package")) },
            text = {
                Text(
                    tr(
                        "هل تريد حذف باقة \"${pkg.name}\" نهائياً؟ لن تتأثر الحجوزات السابقة المسجلة بها.",
                        "Permanently delete package \"${pkg.name}\"? Existing bookings using it won't be affected."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePackage(pkg.id)
                        deletingPackageId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("حذف", "Delete"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { deletingPackageId = null }) { Text(tr("إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun PackageEditorDialog(
    initial: StudioPackage?,
    currency: String,
    onDismiss: () -> Unit,
    onConfirm: (StudioPackage) -> Unit
) {
    val displayCurrency = localizedCurrency(currency)
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var category by rememberSaveable(initial?.id) { mutableStateOf(initial?.category ?: "") }
    var priceText by rememberSaveable(initial?.id) {
        mutableStateOf(
            initial?.price?.takeIf { it > 0.0 }?.let { GoogleSheetsSyncClient.formatNumericString(it) } ?: ""
        )
    }
    var printCostText by rememberSaveable(initial?.id) {
        mutableStateOf(
            initial?.defaultPrintCost?.takeIf { it > 0.0 }?.let { GoogleSheetsSyncClient.formatNumericString(it) } ?: ""
        )
    }
    var deliveryDaysText by rememberSaveable(initial?.id) { mutableStateOf((initial?.deliveryDays ?: 14).toString()) }
    var hoursText by rememberSaveable(initial?.id) {
        mutableStateOf(
            initial?.durationHours?.takeIf { it > 0.0 }?.let { GoogleSheetsSyncClient.formatNumericString(it) } ?: "2"
        )
    }
    var deliverables by rememberSaveable(initial?.id) { mutableStateOf(initial?.deliverables ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("إضافة باقة تصوير جديدة", "Add New Package") else tr("تعديل الباقة", "Edit Package")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text(tr("اسم الباقة *", "Package Name *")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pkg_dialog_name_input")
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it.take(60) },
                    label = { Text(tr("نوع المناسبة (زفاف، خطوبة، تخرج...)", "Occasion Type (Wedding, Engagement...)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                        label = { Text(tr("السعر ($displayCurrency)", "Price ($displayCurrency)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("pkg_dialog_price_input")
                    )
                    OutlinedTextField(
                        value = printCostText,
                        onValueChange = { printCostText = StudioDigits.sanitizeDecimalInput(it, maxLength = 10) },
                        label = { Text(tr("تكلفة الطباعة", "Print Cost")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = deliveryDaysText,
                        onValueChange = { deliveryDaysText = StudioDigits.normalizeToLatin(it).filter { c -> c.isDigit() }.take(3) },
                        label = { Text(tr("أيام التسليم", "Delivery Days")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = hoursText,
                        onValueChange = { hoursText = StudioDigits.sanitizeDecimalInput(it, maxLength = 5) },
                        label = { Text(tr("الساعات", "Hours")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = deliverables,
                    onValueChange = { deliverables = it.take(500) },
                    label = { Text(tr("المشمولات (عدد الصور، الألبوم...)", "Deliverables (photos count, album...)")) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(
                            StudioPackage(
                                id = initial?.id ?: "",
                                userId = initial?.userId ?: "",
                                name = name.trim(),
                                category = category.trim(),
                                price = StudioDigits.parseNumberOrZero(priceText),
                                defaultPrintCost = StudioDigits.parseNumberOrZero(printCostText),
                                deliveryDays = deliveryDaysText.toIntOrNull() ?: 14,
                                durationHours = StudioDigits.parseNumberOrZero(hoursText).coerceAtLeast(0.5),
                                deliverables = deliverables.trim()
                            )
                        )
                    }
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("pkg_dialog_save_button")
            ) { Text(tr("حفظ الباقة", "Save Package")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء", "Cancel")) }
        }
    )
}

@Composable
internal fun BrandingReceiptSubScreen(
    profile: StudioProfile,
    onSaveProfile: (StudioProfile) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studioTheme = LocalStudioTheme.current
    val appLanguage = LocalAppLanguage.current
    var studioName by rememberSaveable(profile.studioName) { mutableStateOf(profile.studioName) }
    var studioEnglishName by rememberSaveable(profile.studioEnglishName) { mutableStateOf(profile.studioEnglishName) }
    var studioPhone by rememberSaveable(profile.studioPhone) { mutableStateOf(profile.studioPhone) }
    var studioPhone2 by rememberSaveable(profile.studioPhone2) { mutableStateOf(profile.studioPhone2) }
    var studioAddress by rememberSaveable(profile.studioAddress) { mutableStateOf(profile.studioAddress) }
    var qrUrl by rememberSaveable(profile.qrUrl) { mutableStateOf(profile.qrUrl) }
    var receiptTheme by rememberSaveable(profile.receiptTheme) { mutableStateOf(profile.receiptThemeEnum()) }
    var studioCurrency by rememberSaveable(profile.currency) { mutableStateOf(profile.currency) }
    var receiptTerms by rememberSaveable(profile.receiptTerms) { mutableStateOf(profile.receiptTerms) }
    var defaultReminderMinutes by rememberSaveable(profile.defaultReminderMinutes) {
        mutableLongStateOf(profile.defaultReminderMinutes)
    }

    val previewProfile = profile.copy(
        studioName = studioName,
        studioEnglishName = studioEnglishName,
        studioPhone = studioPhone,
        studioPhone2 = studioPhone2,
        studioAddress = studioAddress,
        qrUrl = qrUrl,
        receiptTheme = receiptTheme.name,
        currency = studioCurrency,
        receiptTerms = receiptTerms,
        defaultReminderMinutes = defaultReminderMinutes
    )
    val samplePreviewBooking = remember {
        Booking(
            receiptNumber = "1001",
            clientName = "عميل تجريبي",
            clientPhone = "01000000000",
            occasionType = "زفاف",
            packageName = "باقة الزفاف الملكية",
            sessionDateMillis = System.currentTimeMillis() + 86_400_000L * 5,
            location = "قصر البارون",
            totalAmount = 6000.0,
            depositAmount = 2000.0,
            status = BookingStatus.CONFIRMED.name
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("بيانات الاستوديو والإيصال", "Studio details and receipt"), onBack = onBack) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("بيانات الاستوديو وتصميم الإيصال", "Studio Profile & Receipt Theme"))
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
                        Text(
                            text = tr("تصميم ورقة الإيصال", "Receipt Paper Theme"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReceiptTheme.entries.forEach { opt ->
                                FilterChip(
                                    selected = receiptTheme == opt,
                                    onClick = { receiptTheme = opt },
                                    label = { Text(opt.displayLabel(appLanguage), maxLines = 1, softWrap = false) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = studioTheme.accent,
                                        selectedLabelColor = studioTheme.onAccent
                                    ),
                                    modifier = Modifier.testTag("settings_theme_${opt.name.lowercase()}")
                                )
                            }
                        }

                    OutlinedTextField(
                        value = studioName,
                        onValueChange = { studioName = it.take(100) },
                        label = { Text(tr("اسم الاستوديو (بالعربية)", "Studio Name (Arabic)")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("studio_name_input")
                    )
                    OutlinedTextField(
                        value = studioEnglishName,
                        onValueChange = { studioEnglishName = it.take(100) },
                        label = { Text(tr("الاسم الإنجليزي / الوصف أسفل العنوان", "English Name / Subtitle")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = studioPhone,
                            onValueChange = { studioPhone = StudioDigits.normalizeToLatin(it).take(30) },
                            label = { Text(tr("هاتف 1", "Phone 1")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = studioPhone2,
                            onValueChange = { studioPhone2 = StudioDigits.normalizeToLatin(it).take(30) },
                            label = { Text(tr("هاتف 2", "Phone 2")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = studioAddress,
                            onValueChange = { studioAddress = it.take(200) },
                            label = { Text(tr("عنوان الاستوديو", "Studio Address")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = studioCurrency,
                            onValueChange = { studioCurrency = it.take(15) },
                            label = { Text(tr("العملة", "Currency")) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = qrUrl,
                        onValueChange = { qrUrl = it.take(300) },
                        label = { Text(tr("رابط QR Code الحقيقي (صفحة فيسبوك / موقع)", "QR Code URL (Facebook page / Website)")) },
                        supportingText = { Text(tr("اتركه فارغاً لإخفاء رمز QR من الإيصال.", "Leave empty to hide QR code on receipts.")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = receiptTerms,
                        onValueChange = { receiptTerms = it.take(1000) },
                        label = { Text(tr("ملاحظات هامة وشروط الحجز (كل سطر نقطة)", "Important Notes & Booking Terms (one per line)")) },
                        minLines = 3,
                        maxLines = 5,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = tr("التذكير الافتراضي قبل كل سيشن جديد:", "Default Reminder for New Bookings:"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReminderOption.entries) { option ->
                            FilterChip(
                                selected = defaultReminderMinutes == option.minutes,
                                onClick = { defaultReminderMinutes = option.minutes },
                                label = { Text(option.displayLabel(appLanguage)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = studioTheme.accent,
                                    selectedLabelColor = studioTheme.onAccent
                                ),
                                modifier = Modifier.testTag("settings_default_reminder_${option.minutes}")
                            )
                        }
                    }
                    Button(
                        onClick = { onSaveProfile(previewProfile) },
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = studioTheme.accent,
                            contentColor = studioTheme.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_studio_profile_button")
                    ) {
                        Text(tr("حفظ إعدادات الاستوديو", "Save Studio Settings"), fontWeight = FontWeight.Bold)
                    }
                    }
                }
            }
        }

        item {
            StudioSectionHeader(
                title = tr("معاينة حية لورقة الإيصال", "Live Receipt Preview"),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        item {
            EditorialReceiptCard(
                booking = samplePreviewBooking,
                profile = previewProfile,
                onShareImage = {},
                onShareWhatsApp = {},
                showShareActions = false,
                overrideTheme = receiptTheme
            )
        }
    }
}

@Composable
internal fun GoogleSheetsSubScreen(
    profile: StudioProfile,
    pendingSyncCount: Int,
    isSyncingSheets: Boolean,
    sheetsTestResult: SheetSyncResult?,
    sheetIssues: List<SheetIssue> = emptyList(),
    onSaveAndTest: (String, String) -> Unit,
    onSyncNow: () -> Unit,
    onFeedback: (String) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val studioTheme = LocalStudioTheme.current
    val crimson = semanticCrimsonColor()
    val context = LocalContext.current
    var googleSheetsUrl by rememberSaveable(profile.googleSheetsUrl) { mutableStateOf(profile.googleSheetsUrl) }
    var googleSheetsSecret by rememberSaveable(profile.googleSheetsSecret) { mutableStateOf(profile.googleSheetsSecret) }
    var syncStatus by remember(profile.googleSheetsUrl) { mutableStateOf(GoogleSheetsSyncScheduler.loadStatus(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        syncStatus = GoogleSheetsSyncScheduler.loadStatus(context)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("مزامنة Google Sheets", "Google Sheets sync"), onBack = onBack) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(20.dp))
                                Text(
                                    text = tr("رابط تطبيق Google Apps Script", "Google Apps Script Web App URL"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (pendingSyncCount > 0) {
                                Surface(
                                    color = amber.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = tr("$pendingSyncCount بانتظار الرفع", "$pendingSyncCount pending"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = amber,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                    Text(
                        text = tr(
                            "أدخل رابط Web App المنشور من Google Apps Script لجلب حجوزاتك المسجلة ومزامنة أي حجز أو تعديل جديد تلقائياً بدون تكرار صفوف.",
                            "Enter your deployed Google Apps Script Web App URL to import existing bookings and automatically sync changes without duplicate rows."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = googleSheetsUrl,
                        onValueChange = { googleSheetsUrl = it.take(500) },
                        label = { Text(tr("رابط Web App (https://script.google.com/.../exec)", "Web App URL (https://script.google.com/.../exec)")) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("google_sheets_url_input")
                    )

                    OutlinedTextField(
                        value = googleSheetsSecret,
                        onValueChange = { googleSheetsSecret = it.take(200) },
                        label = { Text(tr("رمز الحماية السري (اختياري — Token)", "Secret Access Token (optional)")) },
                        supportingText = {
                            Text(
                                tr(
                                    "يُرسل تلقائياً في الترويسة والرابط إذا كان السكربت يتحقق منه.",
                                    "Sent automatically in headers and query params if your script validates it."
                                )
                            )
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().testTag("google_sheets_secret_input")
                    )

                    if (sheetsTestResult != null) {
                        val bannerAccent = if (sheetsTestResult.success) emerald else crimson
                        Surface(
                            color = bannerAccent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, bannerAccent.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = sheetsTestResult.message,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = bannerAccent,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    val hasUnsavedSheetsChanges =
                        googleSheetsUrl.trim() != profile.googleSheetsUrl.trim() ||
                            googleSheetsSecret.trim() != profile.googleSheetsSecret.trim()

                    // Exactly 2 clear actions: Save & Test + Sync Now
                    Button(
                        onClick = { onSaveAndTest(googleSheetsUrl.trim(), googleSheetsSecret.trim()) },
                        enabled = !isSyncingSheets,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = studioTheme.accent,
                            contentColor = studioTheme.onAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("test_google_sheets_button")
                    ) {
                        if (isSyncingSheets) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = studioTheme.onAccent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(tr("حفظ واختبار الاتصال", "Save & Test Connection"), fontWeight = FontWeight.Bold)
                    }

                    if (hasUnsavedSheetsChanges) {
                        Text(
                            text = tr(
                                "لديك تعديلات غير محفوظة على الرابط أو الرمز السري — اضغط «حفظ واختبار الاتصال» أولاً.",
                                "Unsaved URL or secret changes — tap \"Save & Test Connection\" first."
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = amber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !isSyncingSheets && profile.googleSheetsUrl.isNotBlank() && !hasUnsavedSheetsChanges,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, emerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sync_sheets_now_button")
                    ) {
                        Icon(Icons.Outlined.Sync, contentDescription = null, tint = emerald, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("مزامنة الآن (جلب ورفع)", "Sync Now (Pull & Push)"), color = emerald, fontWeight = FontWeight.Bold)
                    }
                    }
                }
            }
        }

        if (sheetIssues.isNotEmpty()) item { SheetIssuesCard(sheetIssues) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioSectionHeader(title = tr("المزامنة التلقائية", "Background Automation"))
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = tr("المزامنة التلقائية في الخلفية", "Automatic Background Sync"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (syncStatus.enabled) {
                                    if (syncStatus.intervalHours <= 1L) {
                                        tr(
                                            "تُحدّث الحجوزات المعلقة والويدجت تلقائياً في الخلفية كل ساعة (والويدجت كل 15 دقيقة) عند توفر الإنترنت ✓",
                                            "Automatically syncs pending bookings every hour & refreshes widget every 15 minutes ✓"
                                        )
                                    } else {
                                        tr(
                                            "تُحدّث الحجوزات المعلقة والويدجت تلقائياً كل ${syncStatus.intervalHours} ساعات عند توفر الإنترنت ✓",
                                            "Automatically syncs pending bookings & widget every ${syncStatus.intervalHours} hours when online ✓"
                                        )
                                    }
                                } else {
                                    tr(
                                        "معطّلة — تتم المزامنة فقط عند فتح التطبيق أو الضغط على مزامنة الآن",
                                        "Off — syncs only when opening the app or tapping Sync Now"
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (syncStatus.enabled) emerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = syncStatus.enabled,
                            onCheckedChange = { enabled ->
                                GoogleSheetsSyncScheduler.setBackgroundSyncEnabled(context, enabled)
                                val ownerId = profile.userId.ifBlank {
                                    Firebase.auth.currentUser?.uid.orEmpty()
                                }
                                val activeSheetsUrl = profile.googleSheetsUrl.trim().ifBlank { googleSheetsUrl.trim() }
                                if (enabled && ownerId.isNotBlank() && activeSheetsUrl.isNotBlank()) {
                                    GoogleSheetsSyncScheduler.schedulePeriodicSync(
                                        context = context,
                                        workspaceOwnerId = ownerId,
                                        sheetsUrl = activeSheetsUrl,
                                        sheetsSecret = profile.googleSheetsSecret.trim()
                                    )
                                } else {
                                    GoogleSheetsSyncScheduler.cancelPeriodicSync(context)
                                }
                                syncStatus = GoogleSheetsSyncScheduler.loadStatus(context)
                            },
                            modifier = Modifier.testTag("periodic_sync_switch")
                        )
                    }

                    if (syncStatus.lastSyncMillis > 0L) {
                        val lastTimeText = remember(syncStatus.lastSyncMillis) {
                            SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US)
                                .format(Date(syncStatus.lastSyncMillis))
                        }
                        val statusColor = if (syncStatus.lastSyncSuccess) emerald else amber
                        Surface(
                            color = statusColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = tr("آخر مزامنة خلفية: $lastTimeText", "Last background sync: $lastTimeText"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor
                                )
                                if (syncStatus.lastSummary.isNotBlank()) {
                                    Text(
                                        text = syncStatus.lastSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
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
}

/** Rows the last sync could not take as they are, with the row's number and what to fix. */
@Composable
private fun SheetIssuesCard(issues: List<SheetIssue>) {
    val amber = semanticAmberColor()
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) issues else issues.take(4)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioSectionHeader(title = tr("صفوف محتاجة مراجعة في الشيت (${issues.size})", "Sheet rows to check (${issues.size})"))
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("sheet_issues_card"),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, amber.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = tr("صلّحها في الشيت وبعدها اضغط «مزامنة الآن». بيانات التطبيق ما اتغيرتش بسببها.", "Fix them in the sheet, then tap “Sync Now”. They changed nothing in the app."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                shown.forEach { issue ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tr("صف ${issue.rowNumber}", "Row ${issue.rowNumber}") + if (issue.clientName.isBlank()) "" else " · ${issue.clientName}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tr(issue.text.ar, issue.text.en),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (issues.size > 4) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(if (showAll) tr("عرض أقل", "Show less") else tr("عرض الكل (${issues.size})", "Show all (${issues.size})"))
                    }
                }
            }
        }
    }
}

/** Lets the app work while closed: orders, widget, reminders and the time at a shoot. */
@Composable
internal fun BackgroundWidgetSubScreen(
    onFeedback: (String) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val studioTheme = LocalStudioTheme.current
    val context = LocalContext.current
    var bgStatus by remember { mutableStateOf(WidgetBackgroundRefreshScheduler.loadStatus(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        bgStatus = WidgetBackgroundRefreshScheduler.loadStatus(context)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("الخلفية والويدجت", "Background and widget"), onBack = onBack) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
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
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.Sync, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(20.dp))
                                Text(
                                    text = tr("شغل التطبيق وهو مقفول", "Working while closed"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val statusColor = if (bgStatus.ignoringBatteryOptimizations) emerald else amber
                            Surface(
                                color = statusColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (bgStatus.ignoringBatteryOptimizations) {
                                        tr("مسموح ✓", "Unrestricted ✓")
                                    } else {
                                        tr("مقيّد بالبطارية", "Restricted")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = if (bgStatus.ignoringBatteryOptimizations) {
                                tr(
                                    "التطبيق شغال وهو مقفول ✓. بيحدّث الأوردرات والويدجت، ويبعت التذكيرات، ويسجل الوصول والخروج من مكان التصوير من غير ما تفتحه.",
                                    "The app works while closed ✓. It updates orders and the widget, sends reminders, and records arriving at and leaving a shoot without opening it."
                                )
                            } else {
                                tr(
                                    "الموبايل ممكن يوقف التطبيق علشان يوفر البطارية، فالتذكيرات وتسجيل الخروج من مكان التصوير يتأخروا. اضغط «اسمح بالخلفية». ولو موبايلك شاومي أو أوبو أو ريلمي أو فيفو، شغّل كمان «التشغيل التلقائي» من إعدادات التطبيق.",
                                    "The phone may stop the app to save battery, which delays reminders and recording when you leave a shoot. Tap \"Allow\". On Xiaomi, Oppo, Realme or Vivo phones, also turn on Autostart in the app's settings."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (bgStatus.lastRefreshMillis > 0L) {
                            val lastBgText = remember(bgStatus.lastRefreshMillis) {
                                SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.US)
                                    .format(Date(bgStatus.lastRefreshMillis))
                            }
                            Surface(
                                color = emerald.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = tr("آخر مرة اشتغل في الخلفية: $lastBgText", "Last background run: $lastBgText"),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = emerald
                                    )
                                    if (bgStatus.lastSummary.isNotBlank()) {
                                        Text(
                                            text = bgStatus.lastSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    WidgetBackgroundRefreshScheduler.openBatteryOptimizationSettings(context)
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (bgStatus.ignoringBatteryOptimizations) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        studioTheme.accent
                                    },
                                    contentColor = if (bgStatus.ignoringBatteryOptimizations) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        studioTheme.onAccent
                                    }
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("settings_allow_background_button")
                            ) {
                                Text(
                                    text = if (bgStatus.ignoringBatteryOptimizations) {
                                        tr("إعدادات البطارية", "Battery settings")
                                    } else {
                                        tr("اسمح بالخلفية", "Allow")
                                    },
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    NextSessionWidgetUpdater.pushUpdates(context)
                                    WidgetBackgroundRefreshScheduler.schedulePeriodicRefresh(context)
                                    WidgetBackgroundRefreshScheduler.enqueueImmediateRefresh(context, forceSheetsSync = true)
                                    bgStatus = WidgetBackgroundRefreshScheduler.loadStatus(context)
                                    onFeedback(
                                        AppLocalization.tr(
                                            "جاري تحديث الويدجت والأوردرات في الخلفية ✓",
                                            "Refreshing widget & orders in background ✓"
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("settings_refresh_widget_now_button")
                            ) {
                                Text(
                                    text = tr("حدّث دلوقتي", "Refresh now"),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Records arrival and leaving at the shoot, and the name shown for this phone. */
@Composable
internal fun ShootTimeTrackingSubScreen(
    isLocationAutoTrackingEnabled: Boolean = true,
    deviceMemberName: String = "",
    hasForegroundLocationPermission: Boolean = false,
    hasBackgroundLocationPermission: Boolean = false,
    isDeviceLocationEnabled: Boolean = true,
    geofenceRuntime: GeofenceRuntimeSnapshot = GeofenceRuntimeSnapshot(),
    cloudLocationRulesPending: Boolean = false,
    onToggleLocationAutoTracking: (Boolean) -> Unit = {},
    onSaveDeviceMemberName: (String) -> Unit = {},
    onRequestLocationPermissions: () -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val crimson = semanticCrimsonColor()
    var memberNameDraft by rememberSaveable(deviceMemberName) { mutableStateOf(deviceMemberName) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("تسجيل وقت التصوير", "Shoot time tracking"), onBack = onBack) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.GpsFixed,
                                    contentDescription = null,
                                    tint = if (isLocationAutoTrackingEnabled && hasForegroundLocationPermission && hasBackgroundLocationPermission) {
                                        emerald
                                    } else {
                                        studioTheme.accent
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = tr(
                                            "تفعيل تتبع اللوكيشن التلقائي على هذا الجهاز",
                                            "Auto-track Shoot Venues on This Device"
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = tr(
                                            "بيسجل الوصول والخروج من مكان التصوير لوحده حتى والتطبيق مقفول. طول ما انت هناك هتلاقي إشعار ثابت، وبيختفي لما تمشي.",
                                            "Records arriving at and leaving the shoot by itself, even with the app closed. A notification stays while you are there and goes when you leave."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Switch(
                                checked = isLocationAutoTrackingEnabled,
                                onCheckedChange = onToggleLocationAutoTracking,
                                modifier = Modifier.testTag("settings_location_tracking_switch")
                            )
                        }

                        // Editable photographer / member name for this device
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = memberNameDraft,
                                onValueChange = { memberNameDraft = it.take(80) },
                                label = {
                                    Text(tr("اسم المصور على هذا الجهاز", "Photographer Name on This Device"))
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_member_name_input")
                            )
                            Button(
                                onClick = { onSaveDeviceMemberName(memberNameDraft) },
                                enabled = memberNameDraft.trim().isNotEmpty() && memberNameDraft.trim() != deviceMemberName.trim(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = studioTheme.accent,
                                    contentColor = studioTheme.onAccent
                                ),
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("settings_save_member_name_button")
                            ) {
                                Text(tr("حفظ", "Save"), fontWeight = FontWeight.Bold)
                            }
                        }

                        // 2-step permission status pills
                        val fullReady = hasForegroundLocationPermission && hasBackgroundLocationPermission
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = (if (fullReady) emerald else amber).copy(alpha = 0.11f),
                            border = BorderStroke(1.dp, (if (fullReady) emerald else amber).copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (fullReady) {
                                        tr(
                                            "حالة أذونات الموقع: مكتملة (السماح طوال الوقت) ✓",
                                            "Location Permissions: Ready (Allow all the time) ✓"
                                        )
                                    } else if (hasForegroundLocationPermission) {
                                        tr(
                                            "الخطوة 1/2 مكتملة ✓ — يرجى تفعيل «السماح طوال الوقت» للعمل في الخلفية",
                                            "Step 1/2 Granted ✓ — Enable \"Allow all the time\" for background geofencing"
                                        )
                                    } else {
                                        tr(
                                            "مطلوب إذن الموقع (خطوتان: أثناء الاستخدام ثم طوال الوقت)",
                                            "Location permission needed (2 steps: Foreground, then Allow all the time)"
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (fullReady) emerald else amber
                                )
                                if (!fullReady) {
                                    Button(
                                        onClick = onRequestLocationPermissions,
                                        shape = RoundedCornerShape(11.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = studioTheme.accent,
                                            contentColor = studioTheme.onAccent
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                            .testTag("settings_enable_location_permissions_button")
                                    ) {
                                        Text(
                                            text = if (!hasForegroundLocationPermission) {
                                                tr("تفعيل إذن الموقع (الخطوة 1)", "Grant Location Permission (Step 1)")
                                            } else {
                                                tr("تفعيل «السماح طوال الوقت» (الخطوة 2)", "Enable \"Allow All the Time\" (Step 2)")
                                            },
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (isLocationAutoTrackingEnabled && !isDeviceLocationEnabled) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = amber.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tr(
                                            "خدمة الموقع (GPS) مغلقة على الهاتف — شغّلها ليعمل التتبع التلقائي للوكيشن.",
                                            "Device GPS location is turned off — enable it for automatic venue tracking."
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = amber
                                    )
                                    OutlinedButton(
                                        onClick = onOpenLocationSettings,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, amber),
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) {
                                        Text(
                                            text = tr("فتح إعدادات الموقع (GPS)", "Open GPS Settings"),
                                            color = amber,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        if (isLocationAutoTrackingEnabled && fullReady && isDeviceLocationEnabled) {
                            val isError = geofenceRuntime.status == GeofenceArmStatus.ERROR
                            val statusColor = if (isError) amber else emerald
                            val summaryText = when (geofenceRuntime.status) {
                                GeofenceArmStatus.ARMED -> tr(
                                    "النطاقات الجغرافية النشطة اليوم: ${geofenceRuntime.armedBookingIds.size} حجز ✓",
                                    "Active armed geofences today: ${geofenceRuntime.armedBookingIds.size} booking(s) ✓"
                                )
                                GeofenceArmStatus.ERROR -> geofenceRuntime.errorDetail.ifBlank {
                                    tr(
                                        "تعذر تفعيل النطاق الجغرافي (رمز ${geofenceRuntime.errorCode})",
                                        "Failed to register geofence (code ${geofenceRuntime.errorCode})"
                                    )
                                }
                                else -> tr(
                                    "النظام جاهز — سيُفعّل النطاق تلقائياً عند وجود حجز اليوم بإحداثيات محددة ✓",
                                    "System ready — auto-arms automatically on days with pinned bookings ✓"
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = statusColor.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(11.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = summaryText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor
                                    )
                                    if (isError) {
                                        OutlinedButton(
                                            onClick = onOpenLocationSettings,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, amber),
                                            modifier = Modifier.fillMaxWidth().height(40.dp)
                                        ) {
                                            Text(
                                                text = tr("فتح إعدادات دقة الموقع (GPS)", "Open Location Accuracy Settings"),
                                                color = amber,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (cloudLocationRulesPending) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = studioTheme.accent.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = tr(
                                        "ملاحظة: تسجيل الوقت والإحداثيات يعمل ويُحفظ محلياً على هذا الجهاز ✓. لمزامنة أوقات اللوكيشن بين أجهزة الفريق، انشر أحدث قواعد firestore.rules في Firebase Console.",
                                        "Note: Venue pins & time logs are saved locally on this device ✓. To sync time logs across team phones, publish the latest firestore.rules in Firebase Console."
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(11.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun NotificationsSubScreen(
    hasNotificationPermission: Boolean,
    studioName: String = "",
    onRequestNotificationPermission: () -> Unit,
    onSendTestNotification: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    var callStyleEnabled by remember {
        mutableStateOf(SessionReminderScheduler.isCallStyleAlertsEnabled(context))
    }
    var canUseFullScreen by remember {
        mutableStateOf(SessionReminderScheduler.canUseFullScreenIntent(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        callStyleEnabled = SessionReminderScheduler.isCallStyleAlertsEnabled(context)
        canUseFullScreen = SessionReminderScheduler.canUseFullScreenIntent(context)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("التنبيهات", "Notifications"), onBack = onBack) }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(20.dp))
                            Text(tr("تذكيرات مواعيد السيشن", "Session Reminders"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            text = if (hasNotificationPermission) {
                                tr(
                                    "التنبيهات المحلية مفعّلة ✓. يتم إرسال تذكير واحد دقيق قبل موعد كل سيشن نشط حسب التوقيت المختار.",
                                    "Local reminders enabled ✓. One timely alert is scheduled before each active session based on your chosen lead time."
                                )
                            } else {
                                tr(
                                    "يرجى منح إذن الإشعارات ليصلك تنبيه تلقائي قبل اقتراب موعد كل سيشن.",
                                    "Please grant notification permission to receive automatic reminders before upcoming sessions."
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!hasNotificationPermission) {
                                Button(
                                    onClick = onRequestNotificationPermission,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f).height(46.dp).testTag("settings_enable_notif_button")
                                ) {
                                    Text(tr("منح الإذن", "Grant Permission"), maxLines = 1, softWrap = false)
                                }
                            }
                            OutlinedButton(
                                onClick = onSendTestNotification,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                modifier = Modifier.weight(1f).height(46.dp).testTag("send_test_notification_button")
                            ) {
                                Text(tr("تجربة إشعار الآن", "Send Test Alert"), maxLines = 1, softWrap = false)
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr(
                                        "تنبيه الأوردر بنافذة منبثقة كالمكالمة",
                                        "Incoming-Call Style Order Alerts"
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = tr(
                                        "يفتح شاشة منبثقة كاملة برنين وتأكيد «تمام، عارف» أو إغلاق أو غفوة ساعة.",
                                        "Opens a full-screen ringing popup with Got It ✓, Dismiss, and Snooze 1h."
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = callStyleEnabled,
                                onCheckedChange = { enabled ->
                                    callStyleEnabled = enabled
                                    SessionReminderScheduler.setCallStyleAlertsEnabled(context, enabled)
                                },
                                modifier = Modifier.testTag("settings_call_style_alerts_switch")
                            )
                        }

                        if (callStyleEnabled && !canUseFullScreen) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = amber.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, amber.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = tr(
                                            "على Android 14+ يلزم السماح بظهور التنبيه بملء الشاشة والشاشة مقفلة.",
                                            "On Android 14+, enable Full-Screen Notifications so the popup wakes over lock screen."
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = amber
                                    )
                                    OutlinedButton(
                                        onClick = { SessionReminderScheduler.openFullScreenIntentSettings(context) },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, amber),
                                        modifier = Modifier.fillMaxWidth().height(42.dp)
                                    ) {
                                        Text(
                                            text = tr("تفعيل إذن ملء الشاشة (Android 14+)", "Enable Full-Screen Intent"),
                                            color = amber,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = { SessionReminderScheduler.sendTestCallStyleAlert(context, studioName) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = studioTheme.accent,
                                contentColor = studioTheme.onAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("send_test_call_alert_button")
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("تجربة تنبيه المكالمة الآن", "Test Call-Style Alert Now"),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The signed-in account and the way out of it. */
@Composable
internal fun AccountCard(userEmail: String?, onSignOut: () -> Unit) {
    val crimson = semanticCrimsonColor()
    var showSignOutConfirm by rememberSaveable { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("حساب Google", "Google account"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = userEmail ?: tr("متصل", "Connected"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = { showSignOutConfirm = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, crimson.copy(alpha = 0.7f)),
                modifier = Modifier.testTag("sign_out_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Logout,
                    contentDescription = tr("تسجيل الخروج", "Sign out"),
                    tint = crimson,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("خروج", "Sign Out"), color = crimson, maxLines = 1, softWrap = false)
            }
        }
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text(tr("تأكيد تسجيل الخروج", "Confirm Sign Out")) },
            text = {
                Text(
                    tr(
                        "هل أنت متأكد من تسجيل الخروج من حساب الاستوديو؟ ستبقى جميع بياناتك محفوظة بأمان في السحابة.",
                        "Are you sure you want to sign out? All your studio data stays safely backed up in the cloud."
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson)
                ) { Text(tr("تسجيل الخروج", "Sign Out"), color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text(tr("تراجع", "Cancel")) }
            }
        )
    }
}
