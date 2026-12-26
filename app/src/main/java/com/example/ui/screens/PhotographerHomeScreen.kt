package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentStatus
import com.example.data.PhotographerOrders
import com.example.receipt.ReceiptGenerator
import com.example.ui.components.ClientCollectionSection
import com.example.ui.components.OrderMoneyAndNotes
import com.example.ui.components.StatusPill
import com.example.ui.i18n.AppLocalization.tr
import com.example.ui.theme.LocalStudioTheme
import com.example.update.AppUpdateUiState
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.platform.LocalContext
import com.example.data.WhatsAppTemplates
import com.example.ui.i18n.AppLocalization
import java.net.URLEncoder

/** Shown to someone who signed in but is not on a studio's team yet. */
class NotLinkedNotice(
    val email: String,
    val onShareEmail: () -> Unit,
    val onCopyEmail: () -> Unit,
    /** Null when this screen cannot join with an invite code. */
    val onJoinWithCode: ((String) -> Unit)?,
    val isJoining: Boolean
)

/**
 * The photographer's own app: only the orders the admin sent them, what is still owed to them,
 * and what is coming up next. No studio prices, no other bookings, no admin tools.
 */
@Composable
fun PhotographerHomeScreen(
    displayName: String,
    studioName: String,
    assignments: Collection<CrewAssignment>,
    currency: String,
    nowMillis: Long,
    onOpenOrder: (String) -> Unit,
    onMark: (String, CrewAssignmentStatus) -> Unit,
    modifier: Modifier = Modifier,
    onRecordCollection: (String, Double) -> Unit = { _, _ -> },
    notLinked: NotLinkedNotice? = null,
    headerAction: @Composable () -> Unit = {},
    banners: LazyListScope.() -> Unit = {}
) {
    val studioTheme = LocalStudioTheme.current
    val accent = studioTheme.accent
    val summary = remember(assignments, nowMillis / 60_000L) { PhotographerOrders.summarize(assignments, nowMillis) }
    var showAllPast by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("photographer_home"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "ph_header") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                    .padding(18.dp)
            ) {
                Column(modifier = Modifier.padding(end = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        tr("أهلاً، $displayName", "Hi, $displayName"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(studioName, style = MaterialTheme.typography.titleSmall, color = studioTheme.heroAccent, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.14f)) {
                        Text(
                            tr("حساب مصور", "Photographer account"),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Box(modifier = Modifier.align(Alignment.TopEnd)) { headerAction() }
            }
        }

        banners()

        if (notLinked != null) {
            item(key = "ph_not_linked") { NotLinkedCard(notLinked, accent) }
        }

        item(key = "ph_summary") { EarningsSummaryCard(summary.owed, summary.paid, summary.upcoming.size, summary.newCount, currency, accent, summary.cashHeld) }

        val next = summary.next
        if (next != null) {
            item(key = "ph_next_title") { SectionTitle(tr("الأوردر الجاي", "Next order")) }
            item(key = "ph_next_${next.id}") {
                PhotographerOrderCard(next, currency, nowMillis, accent, highlighted = true, onOpen = { onOpenOrder(next.bookingId) }, onMark = { onMark(next.bookingId, it) }, photographerName = displayName, studioName = studioName, onRecordCollection = { onRecordCollection(next.bookingId, it) })
            }
        }
        val laterOrders = summary.upcoming.drop(1)
        if (laterOrders.isNotEmpty()) {
            item(key = "ph_upcoming_title") { SectionTitle(tr("الأوردرات القادمة (${laterOrders.size})", "Coming up (${laterOrders.size})")) }
            items(laterOrders, key = { "ph_up_${it.id}" }) { order ->
                PhotographerOrderCard(order, currency, nowMillis, accent, highlighted = false, onOpen = { onOpenOrder(order.bookingId) }, onMark = { onMark(order.bookingId, it) }, photographerName = displayName, studioName = studioName, onRecordCollection = { onRecordCollection(order.bookingId, it) })
            }
        }
        if (summary.upcoming.isEmpty() && notLinked == null) {
            item(key = "ph_empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = accent, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(tr("مفيش أوردرات جاية دلوقتي", "No upcoming orders right now"), fontWeight = FontWeight.Bold)
                        Text(
                            tr("أول ما الأدمن يبعتلك أوردر هيظهر هنا على طول.", "As soon as the admin sends you an order it shows up here."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (summary.past.isNotEmpty()) {
            item(key = "ph_past_title") { SectionTitle(tr("أوردرات سابقة (${summary.past.size})", "Past orders (${summary.past.size})")) }
            val shownPast = if (showAllPast) summary.past else summary.past.take(PAST_PREVIEW)
            items(shownPast, key = { "ph_past_${it.id}" }) { order ->
                PastOrderRow(order, currency, accent, onOpen = { onOpenOrder(order.bookingId) }, onRecordCollection = { onRecordCollection(order.bookingId, it) })
            }
            if (summary.past.size > PAST_PREVIEW) {
                item(key = "ph_past_toggle") {
                    TextButton(onClick = { showAllPast = !showAllPast }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (showAllPast) tr("عرض أقل", "Show less") else tr("عرض الكل", "Show all"))
                    }
                }
            }
        }
    }
}

private const val PAST_PREVIEW = 5

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun EarningsSummaryCard(owed: Double, paid: Double, upcomingCount: Int, newCount: Int, currency: String, accent: Color, cashHeld: Double = 0.0) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().testTag("photographer_summary")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("المتبقي ليك", "Still owed to you"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                ReceiptGenerator.formatMoney(owed, currency),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.testTag("photographer_owed")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(tr("اتقبض", "Paid"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(ReceiptGenerator.formatMoney(paid, currency), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(tr("أوردرات جاية", "Coming up"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("$upcomingCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            if (cashHeld > 0.0) {
                Text(
                    tr(
                        "معاك للأدمن ${ReceiptGenerator.formatMoney(cashHeld, currency)} من العملاء",
                        "Holding ${ReceiptGenerator.formatMoney(cashHeld, currency)} from clients for the admin"
                    ),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("photographer_cash_held")
                )
            }
            if (newCount > 0) {
                Text(
                    tr("عندك $newCount أوردر جديد محتاج تأكد إنك استلمته", "$newCount new order(s) to confirm"),
                    color = LocalStudioTheme.current.accentText,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private fun dayLabel(sessionMillis: Long, nowMillis: Long): String {
    if (sessionMillis <= 0L) return tr("لسه الميعاد ما اتحددش", "Date not set yet")
    val date = ReceiptGenerator.formatSessionShortDate(sessionMillis)
    return when (val days = PhotographerOrders.daysUntil(sessionMillis, nowMillis)) {
        0 -> tr("النهارده • $date", "Today • $date")
        1 -> tr("بكرة • $date", "Tomorrow • $date")
        in 2..10 -> tr("بعد $days أيام • $date", "In $days days • $date")
        else -> date
    }
}

private fun mapsUrl(order: CrewAssignment): String? {
    val lat = order.venueLat
    val lng = order.venueLng
    val query = when {
        lat != null && lng != null -> "$lat,$lng"
        order.location.isNotBlank() -> order.location
        else -> return null
    }
    return "https://www.google.com/maps/search/?api=1&query=" + URLEncoder.encode(query, "UTF-8")
}

private fun addOrderToPhoneCalendar(context: Context, order: CrewAssignment) {
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, order.sessionDateMillis)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, order.sessionDateMillis + 2L * 60L * 60L * 1000L)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, !order.hasExplicitTime)
        .putExtra(CalendarContract.Events.TITLE, AppLocalization.tr("تصوير ${order.clientName}", "Shoot: ${order.clientName}"))
        .putExtra(CalendarContract.Events.EVENT_LOCATION, order.location)
        .putExtra(CalendarContract.Events.DESCRIPTION, order.crewNote)
    runCatching { context.startActivity(intent) }.onFailure {
        Toast.makeText(context, AppLocalization.tr("مفيش تطبيق تقويم على الموبايل", "No calendar app on this phone"), Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun PhotographerOrderCard(
    order: CrewAssignment,
    currency: String,
    nowMillis: Long,
    accent: Color,
    highlighted: Boolean,
    onOpen: () -> Unit,
    onMark: (CrewAssignmentStatus) -> Unit,
    photographerName: String,
    studioName: String,
    onRecordCollection: (Double) -> Unit = {}
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val studioTheme = LocalStudioTheme.current
    val status = order.statusEnum()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, if (highlighted) accent.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .testTag("photographer_order_${order.bookingId}")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        order.clientName.ifBlank { tr("عميل", "Client") },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val kind = listOf(order.occasionType, order.packageName).filter { it.isNotBlank() }.joinToString(" • ")
                    if (kind.isNotBlank()) {
                        Text(kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // Said to the photographer, not about them
                StatusPill(
                    status,
                    if (studioTheme.isDark) accent else MaterialTheme.colorScheme.secondary,
                    when (status) {
                        CrewAssignmentStatus.ASSIGNED -> tr("جديد", "New")
                        CrewAssignmentStatus.ACCEPTED -> tr("مستنيك", "To shoot")
                        CrewAssignmentStatus.DONE -> tr("خلصته", "Finished")
                    }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp), tint = accent)
                Spacer(Modifier.width(6.dp))
                val time = if (order.hasExplicitTime && order.sessionDateMillis > 0L) " • " + ReceiptGenerator.formatSessionTime(order.sessionDateMillis) else ""
                Text(dayLabel(order.sessionDateMillis, nowMillis) + time, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            if (order.location.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp), tint = accent)
                    Spacer(Modifier.width(6.dp))
                    Text(order.location, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("أجرك:", "Your fee:"), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(6.dp))
                Text(ReceiptGenerator.formatMoney(order.fee, currency), fontWeight = FontWeight.ExtraBold, modifier = Modifier.testTag("photographer_order_fee"))
                Spacer(Modifier.width(6.dp))
                Text(
                    if (order.feePaid) tr("(اتقبض ✓)", "(paid ✓)") else tr("(لسه ما اتقبضش)", "(not paid yet)"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (order.crewNote.isNotBlank()) {
                Text(tr("المطلوب منك: ${order.crewNote}", "What to do: ${order.crewNote}"), style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val maps = mapsUrl(order)
                if (maps != null) {
                    OutlinedButton(onClick = { runCatching { uriHandler.openUri(maps) } }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("الخريطة", "Map"), maxLines = 1)
                    }
                }
                val phone = order.clientPhone.ifBlank { order.clientPhone2 }.filter { it.isDigit() || it == '+' }
                if (phone.isNotBlank()) {
                    OutlinedButton(onClick = { runCatching { uriHandler.openUri("tel:$phone") } }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("اتصال", "Call"), maxLines = 1)
                    }
                }
            }
            if (status != CrewAssignmentStatus.DONE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val clientPhone = order.clientPhone.ifBlank { order.clientPhone2 }
                if (clientPhone.isNotBlank()) Box(Modifier.weight(1f)) {
                    var menuOpen by remember { mutableStateOf(false) }
                    val messages = remember(order, photographerName, studioName) { WhatsAppTemplates.buildForPhotographer(order, photographerName, studioName) }
                    OutlinedButton(onClick = { menuOpen = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().testTag("photographer_message_client")) {
                        Icon(Icons.AutoMirrored.Outlined.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("رسالة للعميل", "Message"), maxLines = 1)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        listOf(
                            tr("تأكيد الميعاد", "Confirm the time"),
                            tr("طلب اللوكيشن", "Ask for the location"),
                            tr("أنا في الطريق", "I'm on my way"),
                            tr("أنا وصلت", "I've arrived")
                        ).forEachIndexed { index, label ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    menuOpen = false
                                    ReceiptGenerator.openWhatsAppDirect(context, clientPhone, messages[index])
                                }
                            )
                        }
                    }
                }
                if (order.sessionDateMillis > 0L) {
                    OutlinedButton(onClick = { addOrderToPhoneCalendar(context, order) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f).testTag("photographer_add_calendar")) {
                        Icon(Icons.Outlined.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("ضيفه للتقويم", "Calendar"), maxLines = 1)
                    }
                }
            }
            OrderMoneyAndNotes(order, currency)
            ClientCollectionSection(order, currency, accent, onRecordCollection)
            when (status) {
                CrewAssignmentStatus.ASSIGNED -> Button(
                    onClick = { onMark(CrewAssignmentStatus.ACCEPTED) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("photographer_mark_accepted")
                ) { Text(tr("استلمت الأوردر", "I received this order"), fontWeight = FontWeight.Bold) }
                CrewAssignmentStatus.ACCEPTED -> Button(
                    onClick = { onMark(CrewAssignmentStatus.DONE) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E9E6A)),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("photographer_mark_done")
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(tr("خلصت التصوير", "I finished the shoot"), fontWeight = FontWeight.Bold, color = Color.White)
                }
                CrewAssignmentStatus.DONE -> Unit
            }
            Text(
                tr("اضغط على الأوردر للتفاصيل وتسجيل الوصول", "Tap for details and venue check-in"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PastOrderRow(order: CrewAssignment, currency: String, accent: Color, onOpen: () -> Unit, onRecordCollection: (Double) -> Unit = {}) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onOpen)
    ) {
      Column {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(order.clientName.ifBlank { tr("عميل", "Client") }, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (order.isCancelled()) tr("اتلغى", "Cancelled") else ReceiptGenerator.formatSessionShortDate(order.sessionDateMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (order.isCancelled()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(ReceiptGenerator.formatMoney(order.fee, currency), fontWeight = FontWeight.Bold)
                Text(
                    if (order.feePaid) tr("اتقبض ✓", "Paid ✓") else tr("لسه ليك", "Owed"),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (order.feePaid) Color(0xFF1E9E6A) else LocalStudioTheme.current.accentText,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        // After the shoot is when the client pays, so the collect button lives here too.
        if (!order.cashHandedOver && (order.clientDue > 0.0 || order.collectedAmount > 0.0)) {
            ClientCollectionSection(
                order,
                currency,
                accent,
                onRecordCollection,
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            )
        }
      }
    }
}

@Composable
private fun NotLinkedCard(notice: NotLinkedNotice, accent: Color) {
    var code by rememberSaveable { mutableStateOf("") }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, accent.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().testTag("photographer_not_linked")
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("لسه ما اتضافتش لفريق الاستوديو", "You are not on the studio team yet"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
            Text(
                tr(
                    "ابعت الإيميل ده لصاحب الاستوديو علشان يضيفك. أول ما يضيفك هتظهرلك رسالة توافق عليها، وبعدها أوردراتك والمتبقي ليك هيظهروا هنا.",
                    "Send this email to the studio owner so they can add you. Once they do, accept the invitation and your orders and earnings show up here."
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Surface(shape = RoundedCornerShape(14.dp), color = accent.copy(alpha = 0.10f), modifier = Modifier.fillMaxWidth()) {
                Text(notice.email, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp).testTag("photographer_not_linked_email"))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = notice.onShareEmail, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("ابعته للأدمن", "Send to admin"), maxLines = 1)
                }
                OutlinedButton(onClick = notice.onCopyEmail, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("نسخ", "Copy"), maxLines = 1)
                }
            }
            val onJoin = notice.onJoinWithCode
            if (onJoin != null) {
                Text(tr("أو لو الأدمن بعتلك كود دعوة، الصقه هنا:", "Or paste the invite code the admin sent you:"), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    singleLine = true,
                    placeholder = { Text(tr("كود الدعوة", "Invite code")) },
                    modifier = Modifier.fillMaxWidth().testTag("photographer_invite_code")
                )
                Button(
                    onClick = { onJoin(code) },
                    enabled = code.isNotBlank() && !notice.isJoining,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("photographer_join_with_code")
                ) {
                    if (notice.isJoining) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(tr("انضم للفريق", "Join the team"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** The few prompts a photographer needs: a new app version, location for venue check-in, reminders, and working in the background. */
fun LazyListScope.photographerBanners(
    appUpdateState: AppUpdateUiState,
    onUpdate: () -> Unit,
    needsLocation: Boolean,
    onEnableLocation: () -> Unit,
    needsNotifications: Boolean,
    onEnableNotifications: () -> Unit,
    needsBackground: Boolean,
    onAllowBackground: () -> Unit
) {
    val update = appUpdateState.availableUpdate
    if (update != null) {
        item(key = "ph_update_banner") {
            val ready = appUpdateState.isDownloadedApkCurrent()
            PhotographerBanner(
                icon = Icons.Outlined.SystemUpdate,
                tint = Color(0xFF1E9E6A),
                title = tr("فيه تحديث جديد للتطبيق (v${update.versionName})", "App update available (v${update.versionName})"),
                body = if (ready) tr("التحديث اتحمّل، اضغط تثبيت.", "Downloaded, tap Install.") else tr("حدّث علشان توصلك آخر التعديلات.", "Update to get the latest changes."),
                action = if (ready) tr("تثبيت", "Install") else tr("تحديث", "Update"),
                enabled = !appUpdateState.isDownloading,
                progress = if (appUpdateState.isDownloading) appUpdateState.downloadProgress / 100f else null,
                onAction = onUpdate
            )
        }
    }
    if (needsLocation) {
        item(key = "ph_location_banner") {
            PhotographerBanner(
                icon = Icons.Outlined.LocationOn,
                tint = Color(0xFFE0A800),
                title = tr("فعّل الموقع", "Turn on location"),
                body = tr(
                    "علشان وصولك وخروجك من مكان التصوير يتسجلوا لوحدهم. اختار «السماح طوال الوقت».",
                    "So arriving at and leaving the venue are recorded for you. Choose \"Allow all the time\"."
                ),
                action = tr("تفعيل", "Enable"),
                onAction = onEnableLocation
            )
        }
    }
    if (needsNotifications) {
        item(key = "ph_notif_banner") {
            PhotographerBanner(
                icon = Icons.Outlined.Notifications,
                tint = Color(0xFFE0A800),
                title = tr("فعّل الإشعارات", "Turn on notifications"),
                body = tr("علشان يوصلك تذكير قبل معاد التصوير.", "So you get a reminder before each shoot."),
                action = tr("تفعيل", "Enable"),
                onAction = onEnableNotifications
            )
        }
    }
    if (needsBackground) {
        item(key = "ph_background_banner") {
            PhotographerBanner(
                icon = Icons.Outlined.BatteryFull,
                tint = Color(0xFFE0A800),
                title = tr("خلّي التطبيق يشتغل وهو مقفول", "Let the app work while closed"),
                body = tr("علشان الأوردرات الجديدة توصلك ووقت الخروج يتسجل من غير ما تفتحه.", "So new orders reach you and your leaving time is recorded without opening it."),
                action = tr("سماح", "Allow"),
                onAction = onAllowBackground
            )
        }
    }
}

@Composable
private fun PhotographerBanner(
    icon: ImageVector,
    tint: Color,
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    progress: Float? = null
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onAction, enabled = enabled, shape = RoundedCornerShape(14.dp)) { Text(action, fontWeight = FontWeight.Bold) }
            }
            if (progress != null) {
                LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
