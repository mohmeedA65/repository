package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.ReceiptPricingCalculator
import com.example.data.ReceiptTheme
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.receipt.ReceiptGenerator
import com.example.ui.theme.JetBrainsMonoFontFamily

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
        border = Color(0xFF18181B),
        text = Color(0xFF111111),
        muted = Color(0xFF52525B),
        divider = Color(0xFF111111),
        sectionLine = Color(0xFFE4E4E7),
        titleBg = Color(0xFF09090B),
        titleText = Color(0xFFFFFFFF),
        fieldBorder = Color(0xFFA1A1AA),
        highlightBg = Color(0xFFF0F0F2),
        notesBg = Color(0xFFFAFAFA),
        notesBorder = Color(0xFFE4E4E7),
        accent = Color(0xFF09090B),
        qrBg = Color(0xFFFFFFFF),
        qrFg = Color(0xFF09090B)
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
    overrideTheme: ReceiptTheme? = null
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
    val qrMatrix = remember(profile.qrUrl) {
        ReceiptGenerator.generateQrMatrix(profile.qrUrl)
    }
    val eventCombined = remember(booking.sessionDateMillis, booking.hasExplicitTime) {
        ReceiptGenerator.formatEventDateTime(booking)
    }
    val (clientPhone1, clientPhone2) = remember(booking.clientPhone, booking.clientPhone2) {
        StudioPhoneUtils.splitBookingPhones(booking.clientPhone, booking.clientPhone2)
    }
    val receiptStatusLabel = when {
        booking.statusEnum() == BookingStatus.CANCELLED -> "ملغي"
        fin.remaining <= 0.0 && fin.finalTotal > 0.0 -> "مدفوع بالكامل ✓"
        fin.depositAmount > 0.0 -> "مؤكد (عربون)"
        else -> "بانتظار العربون"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Exact ReceiptPaper.tsx paper frame
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("editorial_receipt_card"),
            shape = RoundedCornerShape(8.dp),
            colors = CardDefaults.cardColors(containerColor = s.bg),
            border = BorderStroke(1.5.dp, s.border),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // ==================== ZONE 1: HEADER ====================
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Start (Right in RTL): Real Scannable QR Code (hidden if qrUrl is blank)
                        if (qrMatrix != null) {
                            Box(
                                modifier = Modifier
                                    .background(s.qrBg)
                                    .padding(2.dp)
                            ) {
                                Canvas(modifier = Modifier.size(62.dp)) {
                                    val rows = qrMatrix.size
                                    val cols = qrMatrix.firstOrNull()?.size ?: rows
                                    val cellW = size.width / cols
                                    val cellH = size.height / rows
                                    for (r in 0 until rows) {
                                        for (c in 0 until cols) {
                                            if (qrMatrix[r][c]) {
                                                drawRect(
                                                    color = s.qrFg,
                                                    topLeft = Offset(c * cellW, r * cellH),
                                                    size = Size(cellW + 0.5f, cellH + 0.5f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Center: Studio Name + Solid Filled Camera Icon + Subtitle
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = profile.studioName.ifBlank { "استوديو فاروق" },
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = s.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Filled.PhotoCamera,
                                    contentDescription = "شعار الاستوديو",
                                    tint = s.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = profile.studioEnglishName.ifBlank { "Mohamed Farouk Studio" },
                                style = MaterialTheme.typography.labelSmall,
                                color = s.muted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // End (Left in RTL): Stacked compact studio phones
                        val p1 = profile.studioPhone.trim()
                        val p2 = profile.studioPhone2.trim()
                        if (p1.isNotBlank() || p2.isNotBlank()) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (p1.isNotBlank()) {
                                        Text(
                                            text = p1,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = s.text,
                                            maxLines = 1
                                        )
                                    }
                                    if (p2.isNotBlank()) {
                                        Text(
                                            text = p2,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = s.text,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 2.dp, color = s.divider)
                }

                // ==================== ZONE 2: STACKED META ROW ====================
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    StackedMetaCell(
                        label = "رقم الإيصال",
                        value = booking.receiptNumber.ifBlank { "---" },
                        s = s,
                        alignEnd = false
                    )
                    StackedMetaCell(
                        label = "تاريخ الإصدار",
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
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "إيصال حجز",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = s.titleText,
                            modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)
                        )
                    }
                }

                // ==================== ZONE 4: CLIENT NAME + 2-COLUMN DETAILS + FULL-WIDTH OFFER & LOCATION ====================
                ReceiptDottedRow("اسم العميل", booking.clientName, s, maxLines = 2)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Right Column (RTL)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ReceiptDottedRow("رقم الهاتف 1", clientPhone1, s, isLtrMono = true)
                        ReceiptDottedRow("رقم الهاتف 2", clientPhone2, s, isLtrMono = true)
                        ReceiptDottedRow("المصور", booking.photographerName.trim(), s, maxLines = 2)
                        ReceiptDottedRow("طريقة الدفع", booking.paymentMethodEnum().arabicLabel, s)
                        if (booking.deliveryDate.isNotBlank()) {
                            ReceiptDottedRow("تاريخ التسليم", booking.deliveryDate, s, isLtrMono = true)
                        } else {
                            ReceiptDottedRow("حالة الحجز", receiptStatusLabel, s)
                        }
                    }

                    // Left Column (RTL)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ReceiptDottedRow("نوع المناسبة", booking.occasionType.ifBlank { "جلسة تصوير" }, s)
                        ReceiptDottedRow("تاريخ المناسبة", eventCombined, s, isLtrMono = true)
                        ReceiptDottedRow(
                            "إجمالي المبلغ",
                            "${ReceiptGenerator.formatNumberLatin(fin.finalTotal)} $currency",
                            s,
                            isLtrMono = true
                        )
                        ReceiptDottedRow(
                            "العربون",
                            "${ReceiptGenerator.formatNumberLatin(fin.depositAmount)} $currency",
                            s,
                            isLtrMono = true
                        )

                        // Highlighted Remaining Balance Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "المتبقي",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = s.text,
                                modifier = Modifier.width(66.dp),
                                maxLines = 1
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .background(s.highlightBg)
                            ) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = "${ReceiptGenerator.formatNumberLatin(fin.remaining)} $currency",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                        color = s.text,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                                HorizontalDivider(thickness = 2.dp, color = s.divider)
                            }
                        }
                    }
                }

                // ==================== ZONE 5: FULL-WIDTH OFFER & LOCATION ROWS ====================
                ReceiptDottedRow("تفاصيل العرض", booking.packageName, s, maxLines = 4)
                ReceiptDottedRow("مكان التصوير", booking.location, s, maxLines = 3)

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
                    shape = RoundedCornerShape(12.dp),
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
                            text = "ملاحظات هامة",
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
                                contentDescription = "مشاركة كصورة",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مشاركة كصورة", maxLines = 1)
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
                            contentDescription = "إرسال واتساب",
                            tint = waEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("مشاركة واتساب", color = waEmerald, maxLines = 1)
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
                            contentDescription = "حفظ الإيصال في المعرض",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isExporting) "جاري تجهيز الإيصال..." else "حفظ الإيصال في المعرض",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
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
        modifier = Modifier.width(106.dp)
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
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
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
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = s.text,
            modifier = Modifier.width(66.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Column(modifier = Modifier.weight(1f)) {
            if (isLtrMono) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = value.ifBlank { " " },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = s.text,
                        textAlign = TextAlign.End,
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
            strokeWidth = 2.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 6f), 0f)
        )
    }
}
