package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.PaymentEntry
import com.example.data.PaymentLedger
import com.example.data.PaymentMethod
import com.example.data.PendingPayment
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Two phones changed what the client paid. Both numbers are shown and the person picks one. */
@Composable
fun PaidAmountReviewCard(
    review: PendingPayment,
    currency: String,
    onAnswer: (keepMine: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val crimson = semanticCrimsonColor()
    fun money(value: Double) = ReceiptGenerator.formatMoney(value, currency)
    val cloud = review.cloudDeposit ?: return
    Surface(
        modifier = modifier.fillMaxWidth().testTag("paid_amount_review"),
        shape = RoundedCornerShape(20.dp),
        color = crimson.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, crimson.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = crimson, modifier = Modifier.size(20.dp))
                Text(
                    text = tr("المدفوع محتاج مراجعة", "Check the paid amount"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = tr(
                    "كان ${money(review.seenDeposit ?: 0.0)}. انت كتبت ${money(review.amount)} على الموبايل ده، وفي نفس الوقت بقى ${money(cloud)} من موبايل تاني. أنهي الصح؟",
                    "It was ${money(review.seenDeposit ?: 0.0)}. You typed ${money(review.amount)} on this phone, and meanwhile another phone made it ${money(cloud)}. Which one is right?"
                ),
                style = MaterialTheme.typography.bodyMedium
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { onAnswer(false) }, modifier = Modifier.weight(1f).testTag("keep_cloud_amount")) {
                    Text(tr("سيبه ${money(cloud)}", "Leave ${money(cloud)}"))
                }
                OutlinedButton(onClick = { onAnswer(true) }, modifier = Modifier.weight(1f).testTag("keep_my_amount")) {
                    Text(tr("خليه ${money(review.amount)}", "Make it ${money(review.amount)}"))
                }
            }
            Text(
                text = tr("لو الاتنين غلط، اكتب الرقم الصح من «تعديل».", "If both are wrong, type the right amount from “Edit”."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Every change to the paid amount, who made it and from where. Nothing here can be edited or deleted. */
@Composable
fun PaymentLedgerCard(entries: List<PaymentEntry>, paidNow: Double, currency: String, modifier: Modifier = Modifier) {
    if (entries.isEmpty()) return
    val language = LocalAppLanguage.current
    val emerald = semanticEmeraldColor()
    val crimson = semanticCrimsonColor()
    val times = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    fun money(value: Double) = ReceiptGenerator.formatMoney(value, currency)
    Surface(
        modifier = modifier.fillMaxWidth().testTag("payment_ledger"),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.History, contentDescription = null, tint = emerald, modifier = Modifier.size(19.dp))
                Text(
                    text = tr("مين غيّر المدفوع وإمتى", "Who changed the paid amount, and when"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            if (abs(entries.first().after - paidNow) >= 0.005) {
                Text(
                    text = tr(
                        "المدفوع دلوقتي ${money(paidNow)}، وآخر حركة هنا كانت ${money(entries.first().after)}. الفرق اتعمل من نسخة قديمة من التطبيق.",
                        "The paid amount is now ${money(paidNow)} but the last change here made it ${money(entries.first().after)}. An older app version made the difference."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = crimson
                )
            }
            entries.take(if (showAll) entries.size else 5).forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                val source = if (entry.source == PaymentLedger.ANDROID) tr("أندرويد", "Android") else tr("آيفون", "iPhone")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = listOf(entry.kind.label(), PaymentMethod.fromRaw(entry.method).displayLabel(language), entry.note)
                                .filter { it.isNotBlank() }.joinToString("، "),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = listOf(entry.byEmail.substringBefore('@'), source, entry.device).filter { it.isNotBlank() }.joinToString("، "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = times.format(Date(entry.atMillis)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = (if (entry.amount < 0) "- " else "+ ") + money(abs(entry.amount)),
                            fontFamily = MoneyFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (entry.amount < 0) crimson else emerald
                        )
                        Text(
                            text = tr("بقى ${money(entry.after)}", "Now ${money(entry.after)}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (!showAll && entries.size > 5) {
                TextButton(onClick = { showAll = true }) { Text(tr("اعرض الكل (${entries.size})", "Show all (${entries.size})")) }
            }
        }
    }
}
