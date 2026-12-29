package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.Booking
import com.example.data.ReceiptPricingCalculator
import com.example.data.ReceiptTheme
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.receipt.InstalledWhatsAppApp
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ComposeReceiptColors(
    val bg: Color,
    val border: Color,
    val text: Color,
    val muted: Color,
    val divider: Color,
    val sectionLine: Color,
    val titleBg: Color,
    val titleText: Color,
    val fieldBorder: Color,
    val highlightBg: Color,
    val notesBg: Color,
    val notesBorder: Color,
    val accent: Color,
    val qrBg: Color,
    val qrFg: Color
)

private fun receiptColorsFor(theme: ReceiptTheme): ComposeReceiptColors = when (theme) {
    ReceiptTheme.CLASSIC -> ComposeReceiptColors(
        bg = Color(0xFFFFFFFF),
        border = Color(0xFFD4D4D8),
        text = Color(0xFF000000),
        muted = Color(0xFF52525B),
        divider = Color(0xFF000000),
        sectionLine = Color(0xFFE5E5EA),
        titleBg = Color(0xFF000000),
        titleText = Color(0xFFFFFFFF),
        fieldBorder = Color(0xFF8E8E93),
        highlightBg = Color(0xFFEFEFEF),
        notesBg = Color(0xFFF8F8FA),
        notesBorder = Color(0xFFEAEAEF),
        accent = Color(0xFF000000),
        qrBg = Color(0xFFFFFFFF),
        qrFg = Color(0xFF000000)
    )
    ReceiptTheme.EDITORIAL -> ComposeReceiptColors(
        bg = Color(0xFFFCFAF5),
        border = Color(0xFF3F3426),
        text = Color(0xFF1F1A14),
        muted = Color(0xFF6B5C49),
        divider = Color(0xFF3F3426),
        sectionLine = Color(0xFFE5DCCB),
        titleBg = Color(0xFF78350F),
        titleText = Color(0xFFFEF3C7),
        fieldBorder = Color(0xFFA89478),
        highlightBg = Color(0xFFF2EAD9),
        notesBg = Color(0xFFF7F3EA),
        notesBorder = Color(0xFFDDD0B8),
        accent = Color(0xFF78350F),
        qrBg = Color(0xFFFCFAF5),
        qrFg = Color(0xFF1F1A14)
    )
}

@Composable
fun EditorialReceiptCard(
    booking: Booking,
    profile: StudioProfile,
    onShareImage: () -> Unit,
    onShareWhatsApp: () -> Unit,
    modifier: Modifier = Modifier,
    onSaveToGallery: (() -> Unit)? = null,
    isExporting: Boolean = false,
    showShareActions: Boolean = true,
    overrideTheme: ReceiptTheme? = null,
    enableFullScreenPreview: Boolean = true
) {
    val activeTheme = overrideTheme ?: profile.receiptThemeEnum()
    val s = remember(activeTheme) { receiptColorsFor(activeTheme) }
    val currency = profile.currency.ifBlank { "ج.م" }
    val fin = remember(booking) { ReceiptPricingCalculator.calculate(booking) }
    val extras = remember(booking.extrasSummary) { booking.extrasList() }
    val termsBullets = remember(profile.receiptTerms) {
        ReceiptGenerator.parseTermsBullets(profile.receiptTerms)
    }
    val issueDate = remember(booking.createdAt) {
        ReceiptGenerator.formatIssueDate(booking.createdAt?.toDate())
    }
    val effectiveQrUrl = remember(profile.qrUrl) {
        ReceiptGenerator.resolveReceiptQrUrl(profile)
    }
    val cachedQr = remember(effectiveQrUrl) {
        ReceiptGenerator.getCachedQrMatrix(effectiveQrUrl)
    }
    val qrMatrix by produceState<Array<BooleanArray>?>(initialValue = cachedQr, key1 = effectiveQrUrl) {
        if (value == null) {
            value = withContext(Dispatchers.Default) {
                ReceiptGenerator.generateQrMatrix(effectiveQrUrl)
            }
        }
    }
    val (brandTitle, brandSubtitle) = remember(profile.studioName, profile.studioEnglishName) {
        ReceiptGenerator.resolveReceiptBrand(profile)
    }
    val (p1, p2) = remember(profile.studioPhone, profile.studioPhone2) {
        ReceiptGenerator.resolveStudioPhones(profile)
    }
    val eventCombined = remember(booking.sessionDateMillis, booking.hasExplicitTime) {
        ReceiptGenerator.formatEventDateTime(booking)
    }
    val (clientPhone1, clientPhone2) = remember(booking.clientPhone, booking.clientPhone2) {
        StudioPhoneUtils.splitBookingPhones(booking.clientPhone, booking.clientPhone2)
    }

    var showFullScreenPreview by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Exact official Mohamed Farouk Photography paper sheet (always RTL Arabic/bilingual for clients)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (enableFullScreenPreview) {
                        Modifier.clickable { showFullScreenPreview = true }
                    } else {
                        Modifier
                    }
                )
                .testTag("editorial_receipt_card"),
            shape = RoundedCornerShape(2.dp),
            colors = CardDefaults.cardColors(containerColor = s.bg),
            border = BorderStroke(1.dp, s.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // ==================== ZONE 1: HEADER ====================
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Start (Right in RTL): Real Scannable QR Code (cached single-Path draw)
                        val matrix = qrMatrix
                        if (matrix != null) {
                            Box(
                                modifier = Modifier
                                    .background(s.qrBg)
                                    .padding(2.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .drawWithCache {
                                            val rows = matrix.size
                                            val cols = matrix.firstOrNull()?.size ?: rows
                                            val cellW = size.width / cols
                                            val cellH = size.height / rows
                                            val qrPath = Path().apply {
                                                for (r in 0 until rows) {
                                                    val rowArr = matrix[r]
                                                    val top = r * cellH
                                                    val bottom = top + cellH + 0.5f
                                                    for (c in 0 until cols) {
                                                        if (rowArr[c]) {
                                                            val left = c * cellW
                                                            addRect(Rect(left, top, left + cellW + 0.5f, bottom))
                                                        }
                                                    }
                                                }
                                            }
                                            onDrawBehind {
                                                drawPath(path = qrPath, color = s.qrFg)
                                            }
                                        }
                                )
                            }
                        }

                        // Center: Studio Brand Title + Solid Camera Icon (to the right) + Subtitle
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = brandTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = s.text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Icon(
                                        imageVector = Icons.Filled.PhotoCamera,
                                        contentDescription = "شعار الاستوديو",
                                        tint = s.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = brandSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = s.muted,
                                letterSpacing = 0.6.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // End (Left in RTL): Stacked wide-tracked monospace studio phones
                        if (p1.isNotBlank() || p2.isNotBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Column(
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (p1.isNotBlank()) {
                                        Text(
                                            text = p1,
                                            fontFamily = MoneyFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp,
                                            letterSpacing = 0.7.sp,
                                            color = s.text,
                                            maxLines = 1
                                        )
                                    }
                                    if (p2.isNotBlank()) {
                                        Text(
                                            text = p2,
                                            fontFamily = MoneyFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.5.sp,
                                            letterSpacing = 0.7.sp,
                                            color = s.text,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.5.dp, color = s.divider)
                }

                // ==================== ZONE 2: STACKED META ROW ====================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    StackedMetaCell(
                        label = "رقم الإيصال:",
                        value = booking.receiptNumber.ifBlank { "---" },
                        s = s,
                        alignEnd = false
                    )
                    StackedMetaCell(
                        label = "تاريخ التحرير:",
                        value = issueDate,
                        s = s,
                        alignEnd = true
                    )
                }

                // ==================== ZONE 3: CENTERED TITLE PILL ====================
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = s.titleBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "إيصال حجز",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = s.titleText,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                        )
                    }
                }

                // ==================== ZONE 4: 2-COLUMN DETAILS GRID (Exact Template Fields) ====================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Right Column (RTL): 4 rows
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ReceiptDottedRow("اسم العميل:", booking.clientName, s, maxLines = 1)
                        ReceiptDottedRow("الهاتف (1):", clientPhone1, s, isLtrMono = true)
                        ReceiptDottedRow("الهاتف (2):", clientPhone2, s, isLtrMono = true)
                        ReceiptDottedRow("العرض:", booking.packageName, s, maxLines = 3)
                    }

                    // Left Column (RTL): 5 rows
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ReceiptDottedRow("المناسبة:", booking.occasionType.ifBlank { "جلسة تصوير" }, s, maxLines = 3)
                        ReceiptDottedRow("تاريخ المناسبة:", eventCombined, s, isLtrMono = true)
                        ReceiptDottedRow(
                            "المبلغ الكلي:",
                            "${ReceiptGenerator.formatNumberLatin(fin.finalTotal)} $currency",
                            s,
                            isLtrMono = true
                        )
                        ReceiptDottedRow(
                            "العربون:",
                            "${ReceiptGenerator.formatNumberLatin(fin.depositAmount)} $currency",
                            s,
                            isLtrMono = true
                        )

                        // Highlighted Remaining Balance Row (Row 5)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "المبلغ المتبقي:",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = s.text,
                                modifier = Modifier.width(74.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(s.highlightBg)
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "${ReceiptGenerator.formatNumberLatin(fin.remaining)} $currency",
                                        style = receiptValueStyle(),
                                        fontFamily = MoneyFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        color = s.text,
                                        textAlign = TextAlign.Right,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 5.dp)
                                    )
                                }
                                HorizontalDivider(thickness = 1.5.dp, color = s.divider)
                            }
                        }
                    }
                }

                // ==================== ZONE 5: FULL-WIDTH LOCATION ROW ====================
                ReceiptDottedRow("مكان التصوير:", booking.location, s, maxLines = 3)

                // Optional Extras & Client Notes Strip
                if (extras.isNotEmpty() || booking.notes.isNotBlank()) {
                    Surface(
                        color = s.notesBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, s.notesBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (extras.isNotEmpty()) {
                                Text(
                                    text = "الإضافات: " + extras.joinToString(" · ") {
                                        "${it.label} (${ReceiptGenerator.formatNumberLatin(it.price)})"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = s.text
                                )
                            }
                            if (booking.notes.isNotBlank()) {
                                Text(
                                    text = "ملاحظات: ${booking.notes}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = s.text
                                )
                            }
                        }
                    }
                }

                // Hairline Divider
                HorizontalDivider(thickness = 1.dp, color = s.sectionLine)

                // ==================== ZONE 6: BORDERED IMPORTANT NOTES FOOTER BOX ====================
                Surface(
                    color = s.notesBg,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, s.notesBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "ملحوظات هامة:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = s.text
                        )
                        termsBullets.forEach { bullet ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = "•",
                                    color = s.accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = bullet,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = s.text
                                )
                            }
                        }
                    }
                }

                // Optional Studio Address in Receipt Footer
                if (profile.studioAddress.isNotBlank()) {
                    Text(
                        text = "العنوان: ${profile.studioAddress.trim()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = s.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        }

        if (enableFullScreenPreview) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showFullScreenPreview = true }
                    .padding(vertical = 4.dp)
                    .testTag("open_fullscreen_receipt_hint"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.ZoomIn,
                    contentDescription = tr("عرض بملء الشاشة", "Full-Screen Preview"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("اضغط على الإيصال للعرض بملء الشاشة والتكبير HD", "Tap receipt for HD full-screen preview & zoom"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 1-Tap Share & Save Actions below the paper receipt
        if (showShareActions) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onShareImage,
                        enabled = !isExporting,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_receipt_image_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = tr("مشاركة كصورة", "Share Image"),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("مشاركة كصورة", "Share Image"), maxLines = 1)
                    }
                    val waEmerald = semanticEmeraldColor()
                    OutlinedButton(
                        onClick = onShareWhatsApp,
                        enabled = !isExporting,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("share_receipt_whatsapp_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, waEmerald)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = tr("إرسال واتساب", "Send via WhatsApp"),
                            tint = waEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("مشاركة واتساب", "WhatsApp"), color = waEmerald, maxLines = 1)
                    }
                }
                if (onSaveToGallery != null) {
                    FilledTonalButton(
                        onClick = onSaveToGallery,
                        enabled = !isExporting,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_receipt_gallery_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Download,
                            contentDescription = tr("حفظ الإيصال في المعرض", "Save Receipt to Gallery"),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isExporting) tr("جاري تجهيز الإيصال...", "Preparing receipt...")
                            else tr("حفظ الإيصال في المعرض", "Save Receipt to Gallery"),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    if (showFullScreenPreview) {
        val effectiveProfile = remember(profile, overrideTheme) {
            if (overrideTheme != null) profile.copy(receiptTheme = overrideTheme.name) else profile
        }
        FullScreenReceiptViewerDialog(
            booking = booking,
            profile = effectiveProfile,
            showShareActions = showShareActions,
            isExporting = isExporting,
            onShareImage = {
                showFullScreenPreview = false
                onShareImage()
            },
            onShareWhatsApp = {
                showFullScreenPreview = false
                onShareWhatsApp()
            },
            onSaveToGallery = onSaveToGallery?.let { saveAction ->
                {
                    showFullScreenPreview = false
                    saveAction()
                }
            },
            onDismiss = { showFullScreenPreview = false }
        )
    }
}

@Composable
fun FullScreenReceiptViewerDialog(
    booking: Booking,
    profile: StudioProfile,
    showShareActions: Boolean,
    isExporting: Boolean,
    onShareImage: () -> Unit,
    onShareWhatsApp: () -> Unit,
    onSaveToGallery: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var renderFailed by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(candidate: Offset, zoomScale: Float, size: IntSize): Offset {
        if (zoomScale <= 1.01f || size.width == 0 || size.height == 0) return Offset.Zero
        val maxX = size.width * (zoomScale - 1f) / 2f
        val maxY = size.height * (zoomScale - 1f) / 2f
        return Offset(
            x = candidate.x.coerceIn(-maxX, maxX),
            y = candidate.y.coerceIn(-maxY, maxY)
        )
    }

    LaunchedEffect(booking, profile) {
        renderFailed = false
        val newBitmap = try {
            withContext(Dispatchers.Default) {
                // Cap on-screen preview bitmap below 2048px (safely under 4096px GL_MAX_TEXTURE_SIZE);
                // do NOT manually call Bitmap.recycle() while Compose RenderThread may still draw it.
                ReceiptGenerator.renderReceiptBitmap(
                    context = context,
                    booking = booking,
                    profile = profile,
                    maxOutputHeightPx = 2048
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        renderedBitmap = newBitmap
        renderFailed = newBitmap == null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A0A0D)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar with Close & Precision Zoom Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xE6111116))
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("fullscreen_receipt_close")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = tr("إغلاق المعاينة", "Close Preview"),
                                tint = Color.White
                            )
                        }
                        Text(
                            text = tr("معاينة الإيصال HD", "HD Receipt Preview"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val nextScale = (scale - 0.5f).coerceIn(1f, 4.5f)
                                scale = nextScale
                                offset = clampOffset(offset, nextScale, viewportSize)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ZoomOut,
                                contentDescription = tr("تصغير", "Zoom Out"),
                                tint = Color.White
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    scale = 1f
                                    offset = Offset.Zero
                                }
                        ) {
                            Text(
                                text = "${(scale * 100).toInt()}%",
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val nextScale = (scale + 0.5f).coerceIn(1f, 4.5f)
                                scale = nextScale
                                offset = clampOffset(offset, nextScale, viewportSize)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ZoomIn,
                                contentDescription = tr("تكبير", "Zoom In"),
                                tint = Color.White
                            )
                        }
                    }
                }

                // Pinch-to-Zoom + Double-Tap HD Receipt Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(0.dp))
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.25f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                        offset = Offset.Zero
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4.5f)
                                scale = nextScale
                                offset = if (nextScale <= 1.01f) {
                                    Offset.Zero
                                } else {
                                    clampOffset(offset + pan, nextScale, viewportSize)
                                }
                            }
                        }
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val safeBitmap = renderedBitmap?.takeIf { !it.isRecycled }
                    when {
                        safeBitmap != null -> {
                            val imageBitmap = remember(safeBitmap) { safeBitmap.asImageBitmap() }
                            Image(
                                bitmap = imageBitmap,
                                contentDescription = tr("إيصال الحجز HD", "HD Booking Receipt"),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    }
                            )
                        }
                        renderFailed -> {
                            Text(
                                text = tr("تعذر تجهيز معاينة الإيصال HD", "Failed to render HD receipt preview"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                        else -> {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }

                // Quick Bottom Share & Save Bar
                if (showShareActions) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xE6111116))
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val waEmerald = semanticEmeraldColor()
                        OutlinedButton(
                            onClick = onShareWhatsApp,
                            enabled = !isExporting,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, waEmerald),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = waEmerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("واتساب", "WhatsApp"), color = waEmerald, maxLines = 1)
                        }
                        Button(
                            onClick = onShareImage,
                            enabled = !isExporting,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(tr("مشاركة", "Share"), maxLines = 1)
                        }
                        if (onSaveToGallery != null) {
                            FilledTonalButton(
                                onClick = onSaveToGallery,
                                enabled = !isExporting,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(46.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("حفظ", "Save"), maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun WhatsAppVariantPickerDialog(
    apps: List<InstalledWhatsAppApp>,
    onSelectApp: (InstalledWhatsAppApp) -> Unit,
    onDismiss: () -> Unit
) {
    val waEmerald = semanticEmeraldColor()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("اختر نسخة واتساب", "Choose WhatsApp App")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = tr(
                        "تم العثور على نسختين من واتساب على الهاتف؛ اختر النسخة لإرسال صورة الإيصال HD:",
                        "Two WhatsApp apps were detected. Choose which one to send the HD receipt image:"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                apps.forEach { app ->
                    OutlinedButton(
                        onClick = { onSelectApp(app) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, waEmerald),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("wa_variant_${app.packageName}")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChatBubbleOutline,
                            contentDescription = null,
                            tint = waEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = app.displayName,
                            color = waEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء", "Cancel")) }
        }
    )
}

@Composable
private fun StackedMetaCell(
    label: String,
    value: String,
    s: ComposeReceiptColors,
    alignEnd: Boolean
) {
    Column(
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
        modifier = Modifier.width(88.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = s.text
        )
        Spacer(modifier = Modifier.height(4.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                fontFamily = MoneyFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = s.text,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        DottedFieldUnderline(color = s.fieldBorder)
    }
}

/** "2,750 ج.م" reads from the right like on the picture the client gets; phone numbers and dates still read from the left. */
@Composable
private fun receiptValueStyle() = LocalTextStyle.current.copy(textDirection = TextDirection.Content)

@Composable
private fun ReceiptDottedRow(
    label: String,
    value: String,
    s: ComposeReceiptColors,
    isLtrMono: Boolean = false,
    maxLines: Int = 1
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = if (maxLines > 1) Alignment.Top else Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = s.text,
            modifier = Modifier.width(74.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Column(modifier = Modifier.weight(1f)) {
            if (isLtrMono) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = value.ifBlank { " " },
                        style = receiptValueStyle(),
                        fontFamily = MoneyFontFamily,
                        fontWeight = FontWeight.Bold,
                        // A full date with its time only fits when set a little smaller.
                        fontSize = if (maxLines == 1 && value.length > 16) 9.sp else 11.sp,
                        color = s.text,
                        textAlign = TextAlign.Right,
                        maxLines = maxLines,
                        softWrap = maxLines > 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Text(
                    text = value.ifBlank { " " },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = s.text,
                    maxLines = maxLines,
                    softWrap = maxLines > 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            DottedFieldUnderline(color = s.fieldBorder)
        }
    }
}

@Composable
private fun DottedFieldUnderline(color: Color) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
    ) {
        drawLine(
            color = color,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 5f), 0f)
        )
    }
}
