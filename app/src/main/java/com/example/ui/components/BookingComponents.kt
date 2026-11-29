package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DeliveryStage
import com.example.data.FollowUpPriority
import com.example.data.FollowUpStage
import com.example.receipt.ReceiptGenerator
import com.example.ui.theme.JetBrainsMonoFontFamily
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
import com.example.ui.theme.StudioGold
import com.example.ui.theme.StudioGoldContainer
import com.example.ui.theme.StudioIndigo
import com.example.ui.theme.StudioIndigoContainer
import com.example.ui.theme.StudioOnGoldContainer

@Composable
fun bookingStatusColors(
    status: BookingStatus,
    darkTheme: Boolean = isSystemInDarkTheme()
): Pair<Color, Color> = if (darkTheme) {
    when (status) {
        BookingStatus.PENDING -> StudioDarkAmberContainer to StudioDarkAmber
        BookingStatus.CONFIRMED -> StudioDarkGoldContainer to StudioDarkOnGoldContainer
        BookingStatus.IN_PROGRESS -> StudioDarkIndigoContainer to StudioDarkIndigo
        BookingStatus.COMPLETED -> StudioDarkEmeraldContainer to StudioDarkEmerald
        BookingStatus.CANCELLED -> StudioDarkCrimsonContainer to StudioDarkCrimson
    }
} else {
    when (status) {
        BookingStatus.PENDING -> StudioAmberContainer to StudioAmber
        BookingStatus.CONFIRMED -> StudioGoldContainer to StudioOnGoldContainer
        BookingStatus.IN_PROGRESS -> StudioIndigoContainer to StudioIndigo
        BookingStatus.COMPLETED -> StudioEmeraldContainer to StudioEmerald
        BookingStatus.CANCELLED -> StudioCrimsonContainer to StudioCrimson
    }
}

@Composable
fun followUpPriorityColors(
    priority: FollowUpPriority,
    darkTheme: Boolean = isSystemInDarkTheme()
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
    darkTheme: Boolean = isSystemInDarkTheme()
): Pair<Color, Color> = if (darkTheme) {
    when (stage) {
        FollowUpStage.PRE_BOOKING -> StudioDarkIndigoContainer to StudioDarkIndigo
        FollowUpStage.DEPOSIT_REMINDER -> StudioDarkAmberContainer to StudioDarkAmber
        FollowUpStage.BEFORE_EVENT -> StudioDarkGoldContainer to StudioDarkOnGoldContainer
        FollowUpStage.POST_DELIVERY -> StudioDarkEmeraldContainer to StudioDarkEmerald
    }
} else {
    when (stage) {
        FollowUpStage.PRE_BOOKING -> StudioIndigoContainer to StudioIndigo
        FollowUpStage.DEPOSIT_REMINDER -> StudioAmberContainer to StudioAmber
        FollowUpStage.BEFORE_EVENT -> StudioGoldContainer to StudioOnGoldContainer
        FollowUpStage.POST_DELIVERY -> StudioEmeraldContainer to StudioEmerald
    }
}

@Composable
fun deliveryStageColors(
    stage: DeliveryStage,
    darkTheme: Boolean = isSystemInDarkTheme()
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
fun semanticIndigoColor(darkTheme: Boolean = isSystemInDarkTheme()): Color =
    if (darkTheme) StudioDarkIndigo else StudioIndigo

@Composable
fun semanticEmeraldColor(darkTheme: Boolean = isSystemInDarkTheme()): Color =
    if (darkTheme) StudioDarkEmerald else StudioEmerald

@Composable
fun semanticAmberColor(darkTheme: Boolean = isSystemInDarkTheme()): Color =
    if (darkTheme) StudioDarkAmber else StudioAmber

@Composable
fun semanticCrimsonColor(darkTheme: Boolean = isSystemInDarkTheme()): Color =
    if (darkTheme) StudioDarkCrimson else StudioCrimson

@Composable
fun BookingStatusBadge(
    status: BookingStatus,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = bookingStatusColors(status)
    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Text(
            text = status.arabicLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    val status = booking.statusEnum()
    val deliveryStage = booking.deliveryStageEnum()
    val remaining = booking.remainingAmount()
    val dateLabel = if (booking.sessionDateMillis > 0L) {
        if (booking.hasExplicitTime) {
            "${ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)} • ${ReceiptGenerator.formatSessionTime(booking.sessionDateMillis)}"
        } else {
            ReceiptGenerator.formatSessionShortDate(booking.sessionDateMillis)
        }
    } else {
        "بدون تاريخ محدد"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (status == BookingStatus.CANCELLED) {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.outline
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        text = booking.clientName.ifBlank { "عميل" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "#${booking.receiptNumber}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = StudioGold
                    )
                }
                BookingStatusBadge(status = status)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        append(booking.packageName.ifBlank { booking.occasionType.ifBlank { "حجز تصوير" } })
                        if (booking.occasionType.isNotBlank() && !booking.packageName.contains(booking.occasionType)) {
                            append(" • ${booking.occasionType}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (status != BookingStatus.CANCELLED && deliveryStage != DeliveryStage.NOT_STARTED) {
                    Spacer(modifier = Modifier.width(6.dp))
                    DeliveryStageBadge(stage = deliveryStage)
                }
            }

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
                        tint = StudioGold,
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
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = booking.location,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (booking.totalAmount > 0.0 && status != BookingStatus.CANCELLED) {
                LinearProgressIndicator(
                    progress = { booking.paymentProgress() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = if (remaining <= 0.0) emerald else StudioGold,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الإجمالي: ${ReceiptGenerator.formatMoney(booking.totalAmount, currency)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (remaining <= 0.0) {
                            "مدفوع بالكامل ✓"
                        } else {
                            "متبقي: ${ReceiptGenerator.formatMoney(remaining, currency)}"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (remaining <= 0.0) emerald else amber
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
    modifier: Modifier = Modifier
) {
    val bgAlpha = if (isSystemInDarkTheme()) 0.20f else 0.11f
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = bgAlpha),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                fontWeight = FontWeight.Bold,
                color = tint
            )
        }
    }
}
