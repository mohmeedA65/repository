package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.OrderTextMemory
import com.example.data.OrderTextReader
import com.example.data.OrderTextResult
import com.example.data.OrderTextWarning
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLocalization.tr
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.MoneyFontFamily
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Write or paste a client's details in any order; [onSorted] gets what was found. */
@Composable
fun OrderTextCard(
    /** Asked for only when the button is pressed: it goes through every earlier order. */
    memory: () -> OrderTextMemory,
    currency: String,
    stateKey: String,
    /** What the last sorting found, to show under the button. */
    result: OrderTextResult?,
    onSorted: (OrderTextResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var text by rememberSaveable(stateKey) { mutableStateOf("") }

    FormSection(
        title = tr("اكتب البيانات مرة واحدة", "Write it all at once"),
        subtitle = tr("بأي ترتيب، والتطبيق يوزّعها في الخانات", "In any order, and the app puts each detail in its field"),
        icon = Icons.Outlined.AutoAwesome,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = text,
                onValueChange = { text = it.take(4000) },
                placeholder = {
                    Text(
                        tr(
                            "مثال: ديبوزيت 1000 سارة أحمد 5000 قصر البارون زفاف 15/2 الساعة 5 م 010...",
                            "Example: deposit 1000 Sara Ahmed 5000 Baron Palace wedding 15/2 5 pm 010..."
                        )
                    )
                },
                minLines = 3,
                maxLines = 10,
                shape = RoundedCornerShape(16.dp),
                colors = plainFieldColors(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().testTag("order_text_input")
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        focus.clearFocus()
                        onSorted(OrderTextReader.read(text, memory()))
                    },
                    enabled = text.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("order_text_sort_button")
                ) {
                    Text(tr("رتّب البيانات", "Sort the details"), fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)?.primaryClip
                        val copied = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (copied.isNotBlank()) text = listOf(text.trim(), copied.trim()).filter { it.isNotEmpty() }.joinToString("\n").take(4000)
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("order_text_paste_button")
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("لصق", "Paste"))
                }
            }
            result?.let { SortedSummary(it, currency) }
        }
    }
}

@Composable
private fun SortedSummary(r: OrderTextResult, currency: String) {
    val amber = semanticAmberColor()
    if (r.isEmpty) {
        Text(tr("مفيش بيانات اتعرفت في الكلام ده.", "No details were found in this text."), color = amber)
        return
    }
    val rows = buildList {
        fun put(label: String, value: String) { if (value.isNotBlank()) add(label to value) }
        put(tr("الاسم", "Name"), r.clientName)
        // Kept left to right, so two numbers never swap places on an Arabic screen.
        put(tr("الأرقام", "Numbers"), r.phones.joinToString("\n") { "\u2066$it\u2069" })
        put(tr("التاريخ", "Date"), if (r.hasDate) dayText(r) else "")
        put(tr("الوقت", "Time"), if (r.hour != null) timeText(r) else "")
        put(tr("الباقة", "Package"), r.packageName)
        put(tr("المناسبة", "Occasion"), r.occasion)
        put(tr("المكان", "Place"), r.location)
        put(tr("طريقة الدفع", "Payment"), r.payment?.displayLabel(LocalAppLanguage.current).orEmpty())
        put(tr("في الملاحظات", "In the notes"), r.notes.joinToString("\n"))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("order_text_summary")) {
        Text(
            tr("اتوزعت في الخانات تحت، راجعها قبل الحفظ:", "Placed in the fields below. Check them before saving:"),
            style = MaterialTheme.typography.labelLarge
        )
        val amounts = listOf(tr("السعر", "Price") to r.total, tr("العربون", "Deposit") to r.deposit, tr("المتبقي", "Remaining") to r.remaining)
        if (amounts.any { it.second != null }) {
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                amounts.forEach { (label, amount) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp), color = LocalStudioTheme.current.accent.copy(alpha = 0.12f),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                amount?.let { ReceiptGenerator.formatMoney(it, currency) } ?: "—",
                                fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        rows.forEach { (label, value) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Text(
                    label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(88.dp)
                )
                Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
        if (r.packageName.isBlank()) {
            Text(
                tr("الباقة مش مكتوبة، اختارها أو اكتبها تحت.", "No package was written. Pick it or type it below."),
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = amber
            )
        }
        r.warnings.forEach { Text(warningText(it), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = amber) }
    }
}

private fun calendarOf(r: OrderTextResult): Calendar = Calendar.getInstance().apply {
    clear()
    if (r.hasDate) set(r.year, r.month - 1, r.day)
    set(Calendar.HOUR_OF_DAY, r.hour ?: 12)
    set(Calendar.MINUTE, r.minute ?: 0)
}

/** The weekday and the month's name, so a day and month read the wrong way round are easy to see. */
private fun dayText(r: OrderTextResult): String =
    SimpleDateFormat("EEEE d MMMM yyyy", Locale.forLanguageTag(tr("ar-EG-u-nu-latn", "en-US"))).format(calendarOf(r).time)

private fun timeText(r: OrderTextResult): String =
    SimpleDateFormat("h:mm a", Locale.forLanguageTag(tr("ar-EG-u-nu-latn", "en-US"))).format(calendarOf(r).time)

private fun warningText(w: OrderTextWarning): String = when (w) {
    OrderTextWarning.NO_NAME -> tr("الاسم مش موجود، اكتبه تحت.", "No name found. Type it below.")
    OrderTextWarning.NO_PHONE -> tr("مفيش رقم تليفون صحيح.", "No valid phone number.")
    OrderTextWarning.BAD_PHONE -> tr("فيه رقم ناقص أو زايد، اتساب في الملاحظات.", "A number has missing or extra digits. It was left in the notes.")
    OrderTextWarning.NO_DATE -> tr("مفيش تاريخ واضح، اختاره تحت.", "No clear date. Pick it below.")
    OrderTextWarning.BAD_DATE -> tr("فيه تاريخ مش موجود في التقويم.", "One date does not exist in the calendar.")
    OrderTextWarning.PAST_DATE -> tr("التاريخ ده عدّى.", "This date has passed.")
    OrderTextWarning.YEAR_GUESSED -> tr("السنة مش مكتوبة، اتحسبت أقرب مرة جاية.", "No year was written, so the next one coming was used.")
    OrderTextWarning.DAY_GUESSED -> tr("اليوم اتحسب من كلام زي «بكره» أو «الجمعة الجاية»، راجع التاريخ.", "The day was worked out from words like \"tomorrow\". Check the date.")
    OrderTextWarning.WEEKDAY_MISMATCH -> tr("اليوم المكتوب مش ماشي مع التاريخ.", "The weekday does not fit the date.")
    OrderTextWarning.SECOND_DATE -> tr("فيه تاريخين: الأول اتاخد، والتاني في الملاحظات.", "There are two dates: the first was used, the other is in the notes.")
    OrderTextWarning.TIME_UNCLEAR -> tr("الوقت مش واضح صباحًا ولا مساءً، اختاره تحت.", "The time could be morning or evening. Pick it below.")
    OrderTextWarning.SEVERAL_PACKAGES -> tr("فيه أكتر من باقة بالاسم ده، اختار الصح تحت.", "Several packages fit this name. Pick the right one below.")
    OrderTextWarning.MONEY_GUESSED -> tr("المبالغ مش مكتوب جنبها كلها هي إيه، فراجع السعر والعربون.", "Not every amount says what it is. Check the price and the deposit.")
    OrderTextWarning.MONEY_MISMATCH -> tr("السعر مش بيساوي العربون + المتبقي، راجع المبالغ.", "The price is not the deposit plus the remaining. Check the amounts.")
    OrderTextWarning.MONEY_UNCLEAR -> tr("فيه مبلغ زيادة مش واضح هو إيه، اتساب في الملاحظات.", "One more amount is not clear. It was left in the notes.")
}
