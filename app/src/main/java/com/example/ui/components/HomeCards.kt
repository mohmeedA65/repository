package com.example.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** One day of the home week strip. */
data class WeekDay(val startMillis: Long, val sessions: Int)

/** Opens the phone's share sheet with plain text. */
fun shareStudioText(context: Context, text: String, title: String? = null): Boolean = runCatching {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}.isSuccess

/** The coming week as a strip of film: one frame per day, a dot for every shoot. */
@Composable
fun WeekFilmStrip(
    days: List<WeekDay>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val studioTheme = LocalStudioTheme.current
    val locale = if (com.example.ui.i18n.LocalAppLanguage.current.isEnglish) Locale.ENGLISH else Locale("ar")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.42f))
            .drawBehind {
                // Sprocket holes along both edges
                val hole = Size(8.dp.toPx(), 5.dp.toPx())
                val step = 18.dp.toPx()
                var x = 5.dp.toPx()
                while (x < size.width) {
                    drawRect(Color.White.copy(alpha = 0.2f), Offset(x, 6.dp.toPx()), hole)
                    drawRect(Color.White.copy(alpha = 0.2f), Offset(x, size.height - 11.dp.toPx()), hole)
                    x += step
                }
            }
            .padding(horizontal = 10.dp, vertical = 17.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        days.forEachIndexed { index, day ->
            val picked = index == selectedIndex
            val ink = if (picked) Color(0xFF17171A) else Color(0xFFF7F6F3)
            val name = if (index == 0) tr("اليوم", "Today") else SimpleDateFormat("EEE", locale).format(Date(day.startMillis))
            val number = Calendar.getInstance().apply { timeInMillis = day.startMillis }.get(Calendar.DAY_OF_MONTH)
            val spoken = tr("$name $number، ${day.sessions} تصوير", "$name $number, ${day.sessions} shoots")
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 66.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        when {
                            picked -> studioTheme.heroAccent
                            day.sessions > 0 -> Color.White.copy(alpha = 0.17f)
                            else -> Color.White.copy(alpha = 0.07f)
                        }
                    )
                    .clickable(role = Role.Tab) { onSelect(index) }
                    .semantics { selected = picked; contentDescription = spoken }
                    .testTag("home_week_day_$index")
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
            ) {
                Text(name, color = ink.copy(alpha = 0.8f), fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelSmall)
                Text("$number", color = ink, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.heightIn(min = 5.dp)) {
                    repeat(day.sessions.coerceAtMost(3)) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (picked) ink else studioTheme.heroAccent))
                    }
                }
            }
        }
    }
}

/** Something on the home that is waiting for the studio. */
class HomeTask(
    val key: String,
    val icon: ImageVector,
    val title: String,
    val detail: String,
    val onClick: () -> Unit
)

@Composable
fun HomeTasksCard(tasks: List<HomeTask>, modifier: Modifier = Modifier) {
    val studioTheme = LocalStudioTheme.current
    Surface(
        shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            tasks.forEachIndexed { index, task ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = task.onClick)
                        .testTag("home_task_${task.key}")
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(studioTheme.accentContainer),
                        contentAlignment = Alignment.Center
                    ) { Icon(task.icon, contentDescription = null, tint = studioTheme.onAccentContainer, modifier = Modifier.size(20.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(task.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** This month's bookings: how much of their total is already in. */
@Composable
fun MonthMoneyCard(collected: Double, total: Double, bookings: Int, currency: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val emerald = semanticEmeraldColor()
    val share = if (total > 0.0) (collected / total).coerceIn(0.0, 1.0) else 0.0
    Surface(
        shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(StudioDesignTokens.CardRadius))
            .clickable(onClick = onClick)
            .testTag("home_month_money")
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("اتحصّل", "Collected"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ReceiptGenerator.formatMoney(collected, currency), style = MaterialTheme.typography.displayMedium, modifier = Modifier.weight(1f), maxLines = 1)
                Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = emerald)
            }
            LinearProgressIndicator(
                progress = { share.toFloat() },
                color = emerald,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                drawStopIndicator = {},
                gapSize = 0.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Row {
                Text(
                    tr("من ${ReceiptGenerator.formatMoney(total, currency)}", "of ${ReceiptGenerator.formatMoney(total, currency)}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(tr("$bookings حجز", "$bookings bookings"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
