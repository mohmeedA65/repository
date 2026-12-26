package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.i18n.receiptLabel
import com.example.data.LocalStudioPermissions
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DeliveryStage
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioAmber
import com.example.ui.theme.StudioAmberContainer
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioCrimsonContainer
import com.example.ui.theme.StudioDarkAmber
import com.example.ui.theme.StudioDarkAmberContainer
import com.example.ui.theme.StudioDarkCrimson
import com.example.ui.theme.StudioDarkCrimsonContainer
import com.example.ui.theme.StudioDarkEmerald
import com.example.ui.theme.StudioDarkEmeraldContainer
import com.example.ui.theme.StudioDarkGoldContainer
import com.example.ui.theme.StudioDarkIndigo
import com.example.ui.theme.StudioDarkIndigoContainer
import com.example.ui.theme.StudioDarkOnGoldContainer
import com.example.ui.theme.StudioEmerald
import com.example.ui.theme.StudioEmeraldContainer
import com.example.ui.theme.StudioGoldContainer
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIndigoContainer
import com.example.ui.theme.StudioOnGoldContainer

@Composable
fun bookingStatusColors(
    status: BookingStatus,
    darkTheme: Boolean = LocalStudioTheme.current.isDark
): Pair<Color, Color> {
    val themeExtras = LocalStudioTheme.current
    return if (darkTheme) {
        when (status) {
            BookingStatus.PENDING -> StudioDarkAmberContainer to StudioDarkAmber
            BookingStatus.CONFIRMED -> themeExtras.accentContainer to themeExtras.onAccentContainer
            BookingStatus.IN_PROGRESS -> StudioDarkIndigoContainer to StudioDarkIndigo
            BookingStatus.COMPLETED -> StudioDarkEmeraldContainer to StudioDarkEmerald
            BookingStatus.CANCELLED -> StudioDarkCrimsonContainer to StudioDarkCrimson
        }
    } else {
        when (status) {
            BookingStatus.PENDING -> StudioAmberContainer to StudioAmber
            BookingStatus.CONFIRMED -> themeExtras.accentContainer to themeExtras.onAccentContainer
            BookingStatus.IN_PROGRESS -> StudioIndigoContainer to StudioIndigo
            BookingStatus.COMPLETED -> StudioEmeraldContainer to StudioEmerald
            BookingStatus.CANCELLED -> StudioCrimsonContainer to StudioCrimson
        }
    }
}

@Composable
fun followUpPriorityColors(
    priority: FollowUpPriority,
    darkTheme: Boolean = LocalStudioTheme.current.isDark
): Pair<Color, Color> = if (darkTheme) {
    when (priority) {
        FollowUpPriority.HIGH -> StudioDarkCrimsonContainer to StudioDarkCrimson
        FollowUpPriority.MEDIUM -> StudioDarkAmberContainer to StudioDarkAmber
        FollowUpPriority.LOW -> StudioDarkEmeraldContainer to StudioDarkEmerald
    }
} else {
    when (priority) {
        FollowUpPriority.HIGH -> StudioCrimsonContainer to StudioCrimson
        FollowUpPriority.MEDIUM -> StudioAmberContainer to StudioAmber
        FollowUpPriority.LOW -> StudioEmeraldContainer to StudioEmerald
    }
}

@Composable
fun followUpStageColors(
    stage: FollowUpStage,
    darkTheme: Boolean = LocalStudioTheme.current.isDark
): Pair<Color, Color> {
    val themeExtras = LocalStudioTheme.current
    return if (darkTheme) {
        when (stage) {
            FollowUpStage.PRE_BOOKING -> StudioDarkIndigoContainer to StudioDarkIndigo
            FollowUpStage.DEPOSIT_REMINDER -> StudioDarkAmberContainer to StudioDarkAmber
            FollowUpStage.BEFORE_EVENT -> themeExtras.accentContainer to themeExtras.onAccentContainer
            FollowUpStage.POST_DELIVERY -> StudioDarkEmeraldContainer to StudioDarkEmerald
        }
    } else {
        when (stage) {
            FollowUpStage.PRE_BOOKING -> StudioIndigoContainer to StudioIndigo
            FollowUpStage.DEPOSIT_REMINDER -> StudioAmberContainer to StudioAmber
            FollowUpStage.BEFORE_EVENT -> themeExtras.accentContainer to themeExtras.onAccentContainer
            FollowUpStage.POST_DELIVERY -> StudioEmeraldContainer to StudioEmerald
        }
    }
}

@Composable
fun deliveryStageColors(
    stage: DeliveryStage,
    darkTheme: Boolean = LocalStudioTheme.current.isDark
): Pair<Color, Color> = if (darkTheme) {
    when (stage) {
        DeliveryStage.NOT_STARTED -> StudioDarkAmberContainer to StudioDarkAmber
        DeliveryStage.EDITING -> StudioDarkIndigoContainer to StudioDarkIndigo
        DeliveryStage.PRINTING -> StudioDarkGoldContainer to StudioDarkOnGoldContainer
        DeliveryStage.READY -> StudioDarkEmeraldContainer to StudioDarkEmerald
        DeliveryStage.DELIVERED -> StudioDarkEmeraldContainer to StudioDarkEmerald
    }
} else {
    when (stage) {
        DeliveryStage.NOT_STARTED -> StudioAmberContainer to StudioAmber
        DeliveryStage.EDITING -> StudioIndigoContainer to StudioIndigo
        DeliveryStage.PRINTING -> StudioGoldContainer to StudioOnGoldContainer
        DeliveryStage.READY -> StudioEmeraldContainer to StudioEmerald
        DeliveryStage.DELIVERED -> StudioEmeraldContainer to StudioEmerald
    }
}

@Composable
fun semanticIndigoColor(darkTheme: Boolean = LocalStudioTheme.current.isDark): Color =
    if (darkTheme) StudioDarkIndigo else StudioIndigo

@Composable
fun semanticEmeraldColor(darkTheme: Boolean = LocalStudioTheme.current.isDark): Color =
    if (darkTheme) StudioDarkEmerald else StudioEmerald

@Composable
fun semanticAmberColor(darkTheme: Boolean = LocalStudioTheme.current.isDark): Color =
    if (darkTheme) StudioDarkAmber else StudioAmber

@Composable
fun semanticCrimsonColor(darkTheme: Boolean = LocalStudioTheme.current.isDark): Color =
    if (darkTheme) StudioDarkCrimson else StudioCrimson

@Composable
fun StudioSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTag: String? = null
) {
    val studioTheme = LocalStudioTheme.current
    // Plain gold is too pale to read on the light background.
    val accent = if (studioTheme.isDark) studioTheme.accent else MaterialTheme.colorScheme.secondary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .then(if (actionTag != null) Modifier.testTag(actionTag) else Modifier)
            )
        }
    }
}

@Composable
fun BookingStatusBadge(
    status: BookingStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = bookingStatusColors(status)
    val appLanguage = LocalAppLanguage.current
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        Text(
            text = status.displayLabel(appLanguage),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun BookingListCard(
    booking: Booking,
    currency: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val appLanguage = LocalAppLanguage.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val accent = LocalStudioTheme.current.accent
    val status = booking.statusEnum()
    val remaining = booking.remainingAmount()
    val dateLabel = remember(booking.sessionDateMillis, booking.hasExplicitTime, appLanguage) {
        if (booking.sessionDateMillis > 0L) {
            if (booking.hasExplicitTime) {
                "${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)} • ${ReceiptGenerator.formatSessionTime(booking.sessionDateMillis)}"
            } else {
                ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)
            }
        } else {
            if (appLanguage.isEnglish) "No date set" else "بدون تاريخ محدد"
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (status == BookingStatus.CANCELLED) {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = booking.clientName.ifBlank { tr("عميل", "Client") },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = receiptLabel(booking.receiptNumber),
                        fontFamily = MoneyFontFamily,
                        fontSize = 11.sp,
                        color = LocalStudioTheme.current.accentText
                    )
                }
                BookingStatusBadge(status = status)
            }

            if (booking.activeOnSiteSessions().isNotEmpty()) {
                LiveOnSiteBadge(booking = booking)
            }

            val defaultSessionLabel = tr("حجز تصوير", "Photo Session")
            Text(
                text = buildString {
                    append(booking.packageName.ifBlank { booking.occasionType.ifBlank { defaultSessionLabel } })
                    if (booking.occasionType.isNotBlank() && !booking.packageName.contains(booking.occasionType)) {
                        append(" • ${booking.occasionType}")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = dateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (booking.location.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { ReceiptGenerator.openBookingLocationInGoogleMaps(context, booking) }
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                            .testTag("booking_maps_${booking.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = tr("فتح الموقع على خرائط جوجل", "Open location in Google Maps"),
                            tint = accent,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = booking.location,
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalStudioTheme.current.accentText,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (booking.totalAmount > 0.0 && status != BookingStatus.CANCELLED && LocalStudioPermissions.current.canSeeBookingMoney) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                LinearProgressIndicator(
                    progress = { booking.paymentProgress() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (remaining <= 0.0) emerald else accent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr(
                            "الإجمالي: ${ReceiptGenerator.formatMoney(booking.totalAmount, currency)}",
                            "Total: ${ReceiptGenerator.formatMoney(booking.totalAmount, currency)}"
                        ),
                        fontFamily = MoneyFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (remaining <= 0.0) {
                            tr("مدفوع بالكامل ✓", "Paid in Full ✓")
                        } else {
                            tr(
                                "متبقي: ${ReceiptGenerator.formatMoney(remaining, currency)}",
                                "Balance: ${ReceiptGenerator.formatMoney(remaining, currency)}"
                            )
                        },
                        fontFamily = MoneyFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (remaining <= 0.0) emerald else amber,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
fun QuickActionPill(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 8.dp
) {
    val isDark = LocalStudioTheme.current.isDark
    val bgAlpha = if (isDark) 0.16f else 0.10f
    val borderAlpha = if (isDark) 0.28f else 0.22f
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = tint.copy(alpha = bgAlpha),
        border = BorderStroke(1.dp, tint.copy(alpha = borderAlpha)),
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

data class PhonePickerRequest(
    val clientName: String,
    val phones: List<String>,
    val whatsappMessage: String? = null
)

fun dispatchPhoneAction(
    context: Context,
    clientName: String,
    phones: List<String>,
    whatsappMessage: String? = null,
    onShowPicker: (PhonePickerRequest) -> Unit
) {
    val isWhatsApp = whatsappMessage != null
    val installedWhatsApp = if (isWhatsApp) {
        ReceiptGenerator.getInstalledWhatsAppApps(context)
    } else {
        emptyList()
    }
    when {
        phones.size >= 2 -> onShowPicker(
            PhonePickerRequest(
                clientName = clientName,
                phones = phones,
                whatsappMessage = whatsappMessage
            )
        )
        isWhatsApp && installedWhatsApp.size >= 2 -> onShowPicker(
            PhonePickerRequest(
                clientName = clientName,
                phones = phones,
                whatsappMessage = whatsappMessage
            )
        )
        isWhatsApp -> ReceiptGenerator.openWhatsAppDirect(
            context = context,
            phone = phones.firstOrNull().orEmpty(),
            message = whatsappMessage
        )
        phones.size == 1 -> ReceiptGenerator.dialClient(context, phones.first())
    }
}

@Composable
fun PhoneActionPickerDialog(
    request: PhonePickerRequest,
    onSelectPhone: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isWhatsApp = request.whatsappMessage != null
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val tint = if (isWhatsApp) emerald else studioTheme.accent
    val installedWhatsAppApps = remember(isWhatsApp) {
        if (isWhatsApp) ReceiptGenerator.getInstalledWhatsAppApps(context) else emptyList()
    }
    var chosenPhoneForWhatsApp by remember(request) {
        mutableStateOf(
            if (isWhatsApp && request.phones.size <= 1 && installedWhatsAppApps.size >= 2) {
                request.phones.firstOrNull().orEmpty()
            } else {
                null
            }
        )
    }

    val selectingWhatsAppVariant = isWhatsApp && chosenPhoneForWhatsApp != null && installedWhatsAppApps.size >= 2

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    selectingWhatsAppVariant -> tr("اختر نسخة واتساب", "Choose WhatsApp App")
                    isWhatsApp -> tr("اختر رقم للواتساب", "Choose Number for WhatsApp")
                    else -> tr("اختر رقم للاتصال", "Choose Number to Call")
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (request.clientName.isNotBlank()) {
                    Text(
                        text = request.clientName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (selectingWhatsAppVariant) {
                    val selectedPhone = chosenPhoneForWhatsApp.orEmpty()
                    if (selectedPhone.isNotBlank()) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = selectedPhone,
                                fontFamily = MoneyFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = emerald
                            )
                        }
                    }
                    Text(
                        text = tr(
                            "اختر التطبيق الذي تريد فتح المحادثة عليه:",
                            "Choose which WhatsApp app to open this chat in:"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    installedWhatsAppApps.forEach { app ->
                        OutlinedButton(
                            onClick = {
                                ReceiptGenerator.openWhatsAppDirect(
                                    context = context,
                                    phone = selectedPhone,
                                    message = request.whatsappMessage.orEmpty(),
                                    targetPackage = app.packageName
                                )
                                onDismiss()
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, emerald.copy(alpha = 0.75f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("phone_picker_wa_${app.packageName}")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = emerald,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = emerald
                            )
                        }
                    }
                } else {
                    request.phones.forEachIndexed { idx, phone ->
                        OutlinedButton(
                            onClick = {
                                if (isWhatsApp && installedWhatsAppApps.size >= 2) {
                                    chosenPhoneForWhatsApp = phone
                                } else {
                                    onSelectPhone(phone)
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, tint.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("phone_picker_option_$idx")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isWhatsApp) Icons.Outlined.ChatBubbleOutline else Icons.Filled.Call,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = tr("هاتف ${idx + 1}", "Phone ${idx + 1}"),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = phone,
                                        fontFamily = MoneyFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = tint
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = if (selectingWhatsAppVariant && request.phones.size >= 2) {
            {
                TextButton(onClick = { chosenPhoneForWhatsApp = null }) {
                    Text(tr("تغيير الرقم", "Change Number"))
                }
            }
        } else {
            null
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("إلغاء", "Cancel")) }
        }
    )
}
