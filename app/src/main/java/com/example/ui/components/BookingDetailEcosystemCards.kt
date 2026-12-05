package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DeliveryStage
import com.example.data.PaymentRecord
import com.example.data.StudioProfile
import com.example.data.WhatsAppTemplateItem
import com.example.data.WhatsAppTemplates
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DeliveryWorkflowCard(
    booking: Booking,
    onUpdateDelivery: (DeliveryStage, String) -> Unit,
    onSendGalleryWhatsApp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val appLanguage = LocalAppLanguage.current
    val currentStage = booking.deliveryStageEnum()
    val nextStage = currentStage.nextStage()
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val indigo = semanticIndigoColor()
    val canEditDelivery = booking.statusEnum() != BookingStatus.CANCELLED

    var galleryLinkInput by rememberSaveable(booking.id, booking.galleryLink) {
        mutableStateOf(booking.galleryLink)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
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
                    Icon(Icons.Outlined.AutoFixHigh, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(19.dp))
                    Text(
                        text = tr("مراحل المونتاج والتسليم", "Editing & Delivery"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DeliveryStageBadge(stage = currentStage)
            }

            // 5-Step Visual Stepper
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Top
            ) {
                DeliveryStage.entries.forEach { stage ->
                    val reached = currentStage.stepIndex >= stage.stepIndex
                    val isCurrent = currentStage == stage
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = canEditDelivery) {
                                onUpdateDelivery(stage, galleryLinkInput.trim())
                            }
                            .padding(vertical = 4.dp)
                            .testTag("delivery_step_${stage.name.lowercase()}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        stage == DeliveryStage.DELIVERED && reached -> emerald
                                        isCurrent -> studioTheme.accent
                                        reached -> indigo
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if ((reached && !isCurrent) || (stage == DeliveryStage.DELIVERED && reached)) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = stage.displayLabel(appLanguage),
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            } else {
                                Text(
                                    text = "${stage.stepIndex + 1}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = if (isCurrent) studioTheme.onAccent else if (reached) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = stage.displayLabel(appLanguage),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = if (isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (booking.deliveryDate.isNotBlank()) {
                Text(
                    text = tr("موعد التسليم المتفق عليه: ${booking.deliveryDate}", "Agreed delivery date: ${booking.deliveryDate}"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (canEditDelivery && nextStage != null) {
                Button(
                    onClick = { onUpdateDelivery(nextStage, galleryLinkInput.trim()) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (nextStage == DeliveryStage.DELIVERED) emerald else studioTheme.accent,
                        contentColor = if (nextStage == DeliveryStage.DELIVERED) Color.White else studioTheme.onAccent
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("advance_delivery_stage_button")
                ) {
                    Text(
                        text = tr(
                            "نقل للمرحلة التالية: ${nextStage.arabicLabel}",
                            "Advance to: ${nextStage.englishLabel}"
                        ),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            OutlinedTextField(
                value = galleryLinkInput,
                onValueChange = { galleryLinkInput = it.take(500) },
                enabled = canEditDelivery,
                label = { Text(tr("رابط الصور (Google Drive / جاليري)", "Gallery Link (Google Drive / Album)")) },
                placeholder = { Text("https://drive.google.com/...") },
                leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("gallery_link_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canEditDelivery && galleryLinkInput.trim() != booking.galleryLink.trim()) {
                    OutlinedButton(
                        onClick = { onUpdateDelivery(currentStage, galleryLinkInput.trim()) },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                        modifier = Modifier.weight(1f).height(46.dp).testTag("save_gallery_link_button")
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("حفظ الرابط", "Save Link"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
                if (galleryLinkInput.isNotBlank()) {
                    Button(
                        onClick = {
                            if (galleryLinkInput.trim() != booking.galleryLink.trim() && canEditDelivery) {
                                onUpdateDelivery(currentStage, galleryLinkInput.trim())
                            }
                            onSendGalleryWhatsApp(galleryLinkInput.trim())
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = emerald, contentColor = Color.White),
                        modifier = Modifier.weight(1f).height(46.dp).testTag("send_gallery_whatsapp_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("إرسال الرابط واتساب", "Send via WhatsApp"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun DeliveryStageBadge(
    stage: DeliveryStage,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = deliveryStageColors(stage)
    val appLanguage = LocalAppLanguage.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Text(
            text = stage.displayLabel(appLanguage),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun PaymentHistoryCard(
    booking: Booking,
    currency: String,
    modifier: Modifier = Modifier
) {
    val appLanguage = LocalAppLanguage.current
    val records = remember(booking.paymentHistory, booking.depositAmount, booking.paymentMethod, appLanguage) {
        val parsed = booking.paymentRecords()
        if (parsed.isNotEmpty()) {
            parsed.sortedByDescending { it.dateMillis }
        } else if (booking.depositAmount > 0.0) {
            listOf(
                PaymentRecord(
                    amount = booking.depositAmount,
                    method = booking.paymentMethod,
                    dateMillis = booking.createdAt?.toDate()?.time ?: booking.sessionDateMillis,
                    note = AppLocalization.tr("الدفعة المسجلة", "Recorded Payment")
                )
            )
        } else {
            emptyList()
        }
    }
    if (records.isEmpty()) return

    val emerald = semanticEmeraldColor()
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.US) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Payments, contentDescription = null, tint = emerald, modifier = Modifier.size(19.dp))
                Text(
                    text = tr("سجل الدفعات (${records.size})", "Payment History (${records.size})"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            records.forEachIndexed { idx, rec ->
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = rec.note.ifBlank { tr("دفعة", "Payment") } + " · " + rec.methodEnum().displayLabel(appLanguage),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (rec.dateMillis > 0L) {
                            Text(
                                text = dateFmt.format(Date(rec.dateMillis)),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "+ " + ReceiptGenerator.formatMoney(rec.amount, currency),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = emerald,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsAppTemplatesSheet(
    booking: Booking,
    profile: StudioProfile,
    onDismiss: () -> Unit,
    onSelectTemplate: (WhatsAppTemplateItem) -> Unit
) {
    val appLanguage = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val templates = remember(booking, profile, appLanguage) {
        WhatsAppTemplates.buildSmartOrderedForBooking(booking, profile)
    }
    val recommendedId = templates.firstOrNull()?.id
    val emerald = semanticEmeraldColor()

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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, tint = emerald)
                Text(
                    text = tr("قوالب واتساب السريعة", "Quick WhatsApp Templates"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = tr(
                    "اختر الرسالة الجاهزة لإرسالها مباشرة إلى ${booking.clientName} عبر واتساب",
                    "Choose a ready-made message to send to ${booking.clientName} on WhatsApp"
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            templates.forEach { item ->
                val isRecommended = item.id == recommendedId
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isRecommended) emerald.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (isRecommended) emerald.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelectTemplate(item) }
                        .testTag("wa_template_${item.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (isRecommended) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = emerald.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = tr("مقترح الآن ✨", "Suggested ✨"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = emerald,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = item.title,
                            tint = emerald,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

/**
 * Opens the device's native Calendar app pre-filled with the session booking using zero permissions.
 */
fun addBookingToPhoneCalendar(
    context: Context,
    booking: Booking,
    profile: StudioProfile
): Boolean {
    return try {
        val startMillis = if (booking.sessionDateMillis > 0L) booking.sessionDateMillis else System.currentTimeMillis()
        val endMillis = startMillis + 2L * 60L * 60L * 1000L
        val studio = profile.studioName.ifBlank { AppLocalization.tr("استوديو فاروق", "Farouk Studio") }
        val currency = profile.currency.ifBlank { "ج.م" }
        val description = buildString {
            appendLine("${AppLocalization.tr("العميل", "Client")}: ${booking.clientName}")
            if (booking.clientPhone.isNotBlank()) appendLine("${AppLocalization.tr("الهاتف", "Phone")}: ${booking.clientPhone}")
            appendLine("${AppLocalization.tr("الباقة", "Package")}: ${booking.packageName}")
            appendLine("${AppLocalization.tr("رقم الإيصال", "Receipt No.")}: #${booking.receiptNumber}")
            appendLine("${AppLocalization.tr("المتبقي", "Remaining")}: ${ReceiptGenerator.formatMoney(booking.remainingAmount(), currency)}")
            if (booking.photographerName.isNotBlank()) appendLine("${AppLocalization.tr("المصور", "Photographer")}: ${booking.photographerName}")
            if (booking.notes.isNotBlank()) appendLine("${AppLocalization.tr("ملاحظات", "Notes")}: ${booking.notes}")
        }
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(
                CalendarContract.Events.TITLE,
                AppLocalization.tr(
                    "سيشن ${booking.clientName} — ${booking.packageName} ($studio)",
                    "${booking.clientName} Session — ${booking.packageName} ($studio)"
                )
            )
            putExtra(CalendarContract.Events.EVENT_LOCATION, booking.location)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
