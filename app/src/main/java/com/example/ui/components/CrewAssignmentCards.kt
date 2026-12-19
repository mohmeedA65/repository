package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.CrewAssignment
import com.example.data.CrewAssignmentStatus
import com.example.data.StudioDigits
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization.tr

private fun statusColor(status: CrewAssignmentStatus, accent: Color): Color = when (status) {
    CrewAssignmentStatus.ASSIGNED -> Color(0xFFE0A800)
    CrewAssignmentStatus.ACCEPTED -> accent
    CrewAssignmentStatus.DONE -> Color(0xFF1E9E6A)
}

private fun timeLabel(millis: Long): String =
    if (millis <= 0L) "" else "${ReceiptGenerator.formatSessionShortDate(millis)} ${ReceiptGenerator.formatSessionTime(millis)}"

@Composable
internal fun StatusPill(status: CrewAssignmentStatus, accent: Color) {
    val color = statusColor(status, accent)
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f))
    ) {
        Text(
            text = status.label(),
            color = color,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * The team member's own order: what they're paid for it, what to do, and the two buttons that
 * tell the admin they received it and that they finished.
 */
@Composable
fun MyAssignmentCard(
    assignment: CrewAssignment,
    currency: String,
    accent: Color,
    onMark: (CrewAssignmentStatus) -> Unit,
    modifier: Modifier = Modifier,
    onRecordCollection: ((Double) -> Unit)? = null
) {
    val status = assignment.statusEnum()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = modifier.fillMaxWidth().testTag("my_assignment_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Inventory2, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("الأوردر بتاعك", "Your order"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(status, accent)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("المبلغ المستحق لك:", "Your fee:"), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(6.dp))
                Text(
                    ReceiptGenerator.formatMoney(assignment.fee, currency),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.testTag("my_assignment_fee")
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (assignment.feePaid) tr("(اتدفع ✓)", "(paid ✓)") else tr("(لسه ما اتدفعش)", "(not paid yet)"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OrderMoneyAndNotes(assignment, currency)
            if (onRecordCollection != null) {
                ClientCollectionSection(assignment, currency, accent, onRecordCollection)
            }
            if (assignment.crewNote.isNotBlank()) {
                Text(tr("المطلوب منك:", "What to do:"), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(assignment.crewNote, style = MaterialTheme.typography.bodyMedium)
            }
            if (assignment.acceptedAtMillis > 0L) {
                Text(tr("استلمته: ${timeLabel(assignment.acceptedAtMillis)}", "Received: ${timeLabel(assignment.acceptedAtMillis)}"), style = MaterialTheme.typography.labelMedium)
            }
            if (assignment.doneAtMillis > 0L) {
                Text(tr("خلصته: ${timeLabel(assignment.doneAtMillis)}", "Done: ${timeLabel(assignment.doneAtMillis)}"), style = MaterialTheme.typography.labelMedium)
            }
            when {
                assignment.isCancelled() -> Text(
                    tr("الأوردر ده اتلغى", "This order was cancelled"),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
                status == CrewAssignmentStatus.ASSIGNED -> Button(
                    onClick = { onMark(CrewAssignmentStatus.ACCEPTED) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("mark_assignment_accepted")
                ) { Text(tr("استلمت الأوردر", "I received this order"), fontWeight = FontWeight.Bold) }
                status == CrewAssignmentStatus.ACCEPTED -> Button(
                    onClick = { onMark(CrewAssignmentStatus.DONE) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("mark_assignment_done")
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("خلصت التصوير", "I finished the shoot"), fontWeight = FontWeight.Bold)
                }
                else -> OutlinedButton(
                    onClick = { onMark(CrewAssignmentStatus.ACCEPTED) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("mark_assignment_reopen")
                ) { Text(tr("لسه ما خلصتش (رجوع)", "Not finished yet (undo)")) }
            }
        }
    }
}

/** Admin: who is on this order, what each is paid, and who received it and who finished. */
@Composable
fun CrewStatusCard(
    assignments: List<CrewAssignment>,
    currency: String,
    accent: Color,
    onSetFeePaid: (assignmentId: String, paid: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onEditTeam: (() -> Unit)? = null,
    onReceiveCash: ((CrewAssignment) -> Unit)? = null,
    onSetFee: ((CrewAssignment, Double) -> Unit)? = null
) {
    var editingFeeFor by remember { mutableStateOf<CrewAssignment?>(null) }
    editingFeeFor?.let { target ->
        var text by remember(target.id) {
            mutableStateOf(
                when {
                    target.fee <= 0.0 -> ""
                    target.fee % 1.0 == 0.0 -> target.fee.toLong().toString()
                    else -> target.fee.toString()
                }
            )
        }
        val parsed = StudioDigits.parseNumberOrZero(text)
        AlertDialog(
            onDismissRequest = { editingFeeFor = null },
            title = { Text(tr("أجر ${target.memberName.ifBlank { target.memberEmail }}", "${target.memberName.ifBlank { target.memberEmail }}'s fee")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    label = { Text(tr("الأجر للأوردر ده", "Fee for this order")) },
                    modifier = Modifier.testTag("crew_fee_input_${target.memberEmail}")
                )
            },
            confirmButton = {
                Button(
                    enabled = text.isNotBlank() && parsed in 0.0..100_000_000.0,
                    onClick = {
                        onSetFee?.invoke(target, parsed)
                        editingFeeFor = null
                    },
                    modifier = Modifier.testTag("crew_fee_save_${target.memberEmail}")
                ) { Text(tr("حفظ", "Save")) }
            },
            dismissButton = { TextButton(onClick = { editingFeeFor = null }) { Text(tr("إلغاء", "Cancel")) } }
        )
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("crew_status_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Groups, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("فريق الأوردر", "Order team"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (onEditTeam != null) {
                    TextButton(onClick = onEditTeam, modifier = Modifier.testTag("crew_edit_team")) {
                        Text(tr("تعديل الفريق", "Edit team"))
                    }
                }
            }
            assignments.sortedBy { it.memberName }.forEachIndexed { index, assignment ->
                if (index > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.testTag("crew_row_${assignment.memberEmail}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            assignment.memberName.ifBlank { assignment.memberEmail },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (assignment.statusEnum() == CrewAssignmentStatus.DONE) StatusPill(assignment.statusEnum(), accent)
                    }
                    if (assignment.acceptedAtMillis > 0L) {
                        Text(tr("اتبعتله: ${timeLabel(assignment.acceptedAtMillis)}", "Sent: ${timeLabel(assignment.acceptedAtMillis)}"), style = MaterialTheme.typography.labelMedium)
                    }
                    if (assignment.doneAtMillis > 0L) {
                        Text(tr("خلّص: ${timeLabel(assignment.doneAtMillis)}", "Done: ${timeLabel(assignment.doneAtMillis)}"), style = MaterialTheme.typography.labelMedium)
                    }
                    when {
                        assignment.collectedAmount > 0.0 && assignment.cashHandedOver -> Text(
                            tr(
                                "حصّل من العميل ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} وسلّمهالك ✓",
                                "Collected ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} and handed it over ✓"
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        assignment.collectedAmount > 0.0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                tr(
                                    "معاه ليك ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} من العميل",
                                    "Holding ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} from the client"
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                                modifier = Modifier.weight(1f)
                            )
                            if (onReceiveCash != null) {
                                Button(
                                    onClick = { onReceiveCash(assignment) },
                                    modifier = Modifier.testTag("crew_receive_cash_${assignment.memberEmail}")
                                ) { Text(tr("استلمتها منه", "Received")) }
                            }
                        }
                        assignment.clientDue > 0.0 -> Text(
                            tr(
                                "هيحصّل من العميل ${ReceiptGenerator.formatMoney(assignment.clientDue, currency)}",
                                "Will collect ${ReceiptGenerator.formatMoney(assignment.clientDue, currency)} from the client"
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            tr("أجره: ${ReceiptGenerator.formatMoney(assignment.fee, currency)}", "Fee: ${ReceiptGenerator.formatMoney(assignment.fee, currency)}"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (onSetFee != null) {
                            TextButton(
                                onClick = { editingFeeFor = assignment },
                                modifier = Modifier.testTag("crew_fee_edit_${assignment.memberEmail}")
                            ) { Text(if (assignment.fee > 0.0) tr("تعديل", "Change") else tr("حدد الأجر", "Set fee")) }
                        }
                        Spacer(Modifier.weight(1f))
                        Text(tr("اتدفع", "Paid"), style = MaterialTheme.typography.labelMedium)
                        Spacer(Modifier.width(6.dp))
                        Switch(
                            checked = assignment.feePaid,
                            onCheckedChange = { onSetFeePaid(assignment.id, it) },
                            modifier = Modifier.testTag("crew_paid_${assignment.memberEmail}")
                        )
                    }
                }
            }
        }
    }
}

/** Team member home: what they're owed and how many new orders are waiting. */
@Composable
fun MyEarningsCard(
    assignments: Collection<CrewAssignment>,
    currency: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val live = assignments.filterNot { it.isCancelled() }
    val unpaid = live.filter { !it.feePaid }.sumOf { it.fee }
    val paid = live.filter { it.feePaid }.sumOf { it.fee }
    val newCount = live.count { it.statusEnum() == CrewAssignmentStatus.ASSIGNED }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth().testTag("my_earnings_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("مستحقاتي", "My earnings"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row {
                Column(Modifier.weight(1f)) {
                    Text(tr("لسه ليك", "Still owed"), style = MaterialTheme.typography.labelMedium)
                    Text(
                        ReceiptGenerator.formatMoney(unpaid, currency),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("my_earnings_unpaid")
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(tr("اتدفع لك", "Paid to you"), style = MaterialTheme.typography.labelMedium)
                    Text(ReceiptGenerator.formatMoney(paid, currency), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                if (newCount > 0) tr("عندك $newCount أوردر جديد محتاج تستلمه", "$newCount new order(s) to receive")
                else tr("مفيش أوردرات جديدة مستنياك", "No new orders waiting"),
                style = MaterialTheme.typography.bodyMedium,
                color = if (newCount > 0) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (newCount > 0) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

/** Admin: an order nobody is on yet, with a shortcut to assign the team. */
@Composable
fun UnassignedCrewCard(
    accent: Color,
    onAssign: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("crew_unassigned_card")
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Groups, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(tr("محدش متخصص للأوردر ده", "No one is on this order yet"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    tr("خصّص المصورين وأجر كل واحد، وهيوصلهم على طول.", "Pick the crew and each one's fee; they get it right away."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onAssign, modifier = Modifier.testTag("crew_assign_button")) {
                Text(tr("تخصيص", "Assign"))
            }
        }
    }
}

/**
 * Team member: what to collect from the client for this order, and the button that records
 * what they took. The admin then marks it received when the cash is handed over.
 */
@Composable
fun ClientCollectionSection(
    assignment: CrewAssignment,
    currency: String,
    accent: Color,
    onRecord: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    if (assignment.isCancelled() || (assignment.clientDue <= 0.0 && assignment.collectedAmount <= 0.0)) return
    var showDialog by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.10f),
        modifier = modifier.fillMaxWidth().testTag("client_collection_${assignment.bookingId}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                assignment.cashHandedOver -> Text(
                    tr(
                        "استلمت ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} من العميل وسلّمتها للأدمن ✓",
                        "Collected ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} and handed it over ✓"
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
                assignment.collectedAmount > 0.0 -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            tr(
                                "استلمت ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)} من العميل",
                                "You collected ${ReceiptGenerator.formatMoney(assignment.collectedAmount, currency)}"
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr("سلّمها للأدمن", "Hand it to the admin"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { showDialog = true }, modifier = Modifier.testTag("collection_edit")) {
                        Text(tr("تعديل", "Edit"))
                    }
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Payments, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("مطلوب تحصيله من العميل:", "Collect from the client:"), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            ReceiptGenerator.formatMoney(assignment.clientDue, currency),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    OutlinedButton(
                        onClick = { showDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("collection_record")
                    ) { Text(tr("استلمت الفلوس من العميل", "I collected the money"), fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
    if (showDialog) {
        val start = if (assignment.collectedAmount > 0.0) assignment.collectedAmount else assignment.clientDue
        var text by remember { mutableStateOf(if (start % 1.0 == 0.0) start.toLong().toString() else start.toString()) }
        val amount = text.replace(",", "").trim().toDoubleOrNull()
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(tr("استلمت كام من العميل؟", "How much did you collect?")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    suffix = { Text(currency) },
                    modifier = Modifier.testTag("collection_amount")
                )
            },
            confirmButton = {
                Button(
                    enabled = amount != null && amount >= 0.0,
                    onClick = {
                        onRecord(amount ?: 0.0)
                        showDialog = false
                    },
                    modifier = Modifier.testTag("collection_save")
                ) { Text(tr("حفظ", "Save")) }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text(tr("إلغاء", "Cancel")) } }
        )
    }
}

/** The order's price, what the client paid and what is left, and the order's notes. */
@Composable
fun OrderMoneyAndNotes(order: CrewAssignment, currency: String, modifier: Modifier = Modifier) {
    if (order.orderTotal <= 0.0 && order.clientNotes.isBlank()) return
    Column(modifier = modifier.fillMaxWidth().testTag("order_money_${order.bookingId}"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (order.orderTotal > 0.0) {
            Text(
                tr(
                    "حساب الأوردر: ${ReceiptGenerator.formatMoney(order.orderTotal, currency)} • اتدفع ${ReceiptGenerator.formatMoney(order.orderPaid, currency)}",
                    "Order: ${ReceiptGenerator.formatMoney(order.orderTotal, currency)} • paid ${ReceiptGenerator.formatMoney(order.orderPaid, currency)}"
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                if (order.orderRemaining() > 0.0) {
                    tr("الباقي على العميل: ${ReceiptGenerator.formatMoney(order.orderRemaining(), currency)}", "Client still owes: ${ReceiptGenerator.formatMoney(order.orderRemaining(), currency)}")
                } else {
                    tr("العميل دفع كله ✓", "Paid in full ✓")
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (order.clientNotes.isNotBlank()) {
            Text(tr("ملاحظات: ${order.clientNotes}", "Notes: ${order.clientNotes}"), style = MaterialTheme.typography.bodySmall)
        }
    }
}
