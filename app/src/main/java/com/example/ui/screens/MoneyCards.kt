package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Booking
import com.example.data.BookingCalendarLogic
import com.example.data.InsightSeverity
import com.example.data.MoneyInsights
import com.example.data.MoneyTip
import com.example.data.MoneyTipAction
import com.example.data.MonthOutlook
import com.example.data.PhotographerOrders
import com.example.data.PhotographerPayoutSummary
import com.example.data.PlaceStats
import com.example.data.RecurringExpense
import com.example.data.StudioFinancialReport
import com.example.receipt.ReceiptGenerator
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.StudioDarkCrimson
import com.example.ui.theme.StudioDarkEmerald
import com.example.ui.theme.StudioEmerald
import kotlin.math.abs

@Composable
internal fun MoneyCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
internal fun <T : Enum<T>> MoneySegments(
    options: List<Pair<T, String>>,
    selected: T,
    tagPrefix: String,
    /** The page's own tabs are gold; choices inside a tab are quieter. */
    main: Boolean = false,
    onSelect: (T) -> Unit
) {
    val studioTheme = LocalStudioTheme.current
    val selectedColor = when {
        main -> studioTheme.accent
        studioTheme.isDark -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surface
    }
    val selectedInk = if (main) studioTheme.onAccent else MaterialTheme.colorScheme.onSurface
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) selectedColor else Color.Transparent)
                        .clickable { onSelect(value) }
                        .testTag("${tagPrefix}_${value.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) selectedInk else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/** Plain gold is too pale to read on the light background. */
@Composable
internal fun linkColor(): Color =
    LocalStudioTheme.current.let { if (it.isDark) it.accent else MaterialTheme.colorScheme.secondary }

@Composable
internal fun CardTitle(text: String, note: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (note != null) {
            Text(text = note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The period's profit. For the current month it also says where the month is heading. */
@Composable
internal fun ProfitCard(
    report: StudioFinancialReport,
    cashProfit: Double,
    outlook: MonthOutlook?,
    periodLabel: String,
    currency: String
) {
    val studioTheme = LocalStudioTheme.current
    val soft = Color(0xFFD1CCC2)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = studioTheme.heroStart,
        border = BorderStroke(1.dp, studioTheme.heroAccent.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(colors = listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = tr("صافي الربح في $periodLabel", "Net profit, $periodLabel"),
                style = MaterialTheme.typography.labelLarge,
                color = soft
            )
            Text(
                text = ReceiptGenerator.formatMoney(report.realNetProfit, currency),
                fontFamily = MoneyFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                color = if (report.realNetProfit >= 0.0) StudioDarkEmerald else StudioDarkCrimson
            )
            outlook?.differenceFromUsualPercent()?.let { percent ->
                Text(
                    text = when {
                        percent >= 5 -> tr("الشهر ده هيقفل أعلى من متوسط آخر 3 شهور بـ $percent%", "Heading $percent% above your last 3 months")
                        percent <= -5 -> tr("الشهر ده هيقفل أقل من متوسط آخر 3 شهور بـ ${abs(percent)}%", "Heading ${abs(percent)}% below your last 3 months")
                        else -> tr("الشهر ده هيقفل زي متوسط آخر 3 شهور", "Heading for about your last 3 months' average")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = studioTheme.heroAccent
                )
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            ProfitLine(tr("الفلوس اللي معاك فعلاً", "Cash you really have"), ReceiptGenerator.formatMoney(cashProfit, currency), soft)
            if (outlook != null) {
                if (outlook.missingExpenses.isNotEmpty()) {
                    ProfitLine(
                        tr("المتوقع لما الشهر يقفل", "Expected when the month ends"),
                        ReceiptGenerator.formatMoney(outlook.expectedProfit, currency),
                        soft
                    )
                    Text(
                        text = tr(
                            "محسوب فيه ${ReceiptGenerator.formatMoney(outlook.missingTotal, currency)} مصاريف بتتكرر كل شهر ولسه ما اتسجلتش.",
                            "Counts ${ReceiptGenerator.formatMoney(outlook.missingTotal, currency)} of monthly bills not recorded yet."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = soft
                    )
                }
                if (outlook.upcomingShoots > 0) {
                    val shoots = MoneyInsights.arabicCount(outlook.upcomingShoots, "تصوير واحد", "تصويرين", "تصويرات")
                    Text(
                        text = tr(
                            "الربح شامل $shoots لسه جاي الشهر ده.",
                            "Includes ${outlook.upcomingShoots} shoot(s) still to come this month."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = soft
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfitLine(label: String, value: String, labelColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = labelColor, modifier = Modifier.weight(1f))
        Text(text = value, fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
    }
}

@Composable
internal fun MoneyTipsCard(tips: List<MoneyTip>, onAction: (MoneyTipAction) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val shown = if (showAll) tips else tips.take(3)
    MoneyCard(modifier = Modifier.testTag("money_tips_card")) {
        CardTitle(tr("اقتراحات من أرقامك", "Suggestions from your numbers"))
        shown.forEach { tip ->
            val color = when (tip.tone) {
                InsightSeverity.CRITICAL -> semanticCrimsonColor()
                InsightSeverity.WARNING -> semanticAmberColor()
                InsightSeverity.OPPORTUNITY, InsightSeverity.POSITIVE -> semanticEmeraldColor()
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(modifier = Modifier.padding(top = 6.dp).size(9.dp).background(color, CircleShape))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = tip.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = tip.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    tip.action?.let { action ->
                        TextButton(
                            onClick = { onAction(action) },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 40.dp).testTag("money_tip_${tip.id}")
                        ) {
                            Text(
                                when (action) {
                                    is MoneyTipAction.OpenBooking -> tr("افتح الحجز", "Open the booking")
                                    is MoneyTipAction.RecordExpense -> tr("سجّله دلوقتي", "Record it now")
                                    MoneyTipAction.ShowPlaces -> tr("شوف كل الأماكن", "See all places")
                                    MoneyTipAction.ShowTeam -> tr("شوف حسابات المصورين", "See the team's accounts")
                                },
                                fontWeight = FontWeight.Bold,
                                color = linkColor()
                            )
                        }
                    }
                }
            }
        }
        if (tips.size > 3) {
            ShowAllButton(showAll, tips.size) { showAll = !showAll }
        }
    }
}

@Composable
internal fun ShowAllButton(showAll: Boolean, count: Int, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
        Text(if (showAll) tr("اعرض أقل", "Show less") else tr("اعرض الكل ($count)", "Show all ($count)"))
    }
}

/** Clients whose shoot is over and who still owe money, from every month. */
@Composable
internal fun LateBalancesCard(
    bookings: List<Booking>,
    currency: String,
    nowMillis: Long,
    onOpen: (Booking) -> Unit,
    onRemind: (Booking) -> Unit
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val total = remember(bookings) { bookings.sumOf { it.remainingAmount() } }
    MoneyCard(modifier = Modifier.testTag("late_balances_card")) {
        CardTitle(
            tr("مين عليه فلوس بعد التصوير", "Who still owes after the shoot"),
            tr("${ReceiptGenerator.formatMoney(total, currency)} من كل الشهور، الأقدم الأول", "${ReceiptGenerator.formatMoney(total, currency)} from every month, oldest first")
        )
        (if (showAll) bookings else bookings.take(4)).forEach { booking ->
            val days = -PhotographerOrders.daysUntil(booking.sessionDateMillis, nowMillis)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { onOpen(booking) }.padding(vertical = 4.dp)
                ) {
                    Text(
                        text = booking.clientName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr(
                            "التصوير من ${MoneyInsights.arabicCount(days, "يوم", "يومين", "أيام")}",
                            "Shoot was $days day(s) ago"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = ReceiptGenerator.formatMoney(booking.remainingAmount(), currency),
                    fontFamily = MoneyFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1
                )
                if (booking.primaryPhone().isNotBlank()) {
                    IconButton(onClick = { onRemind(booking) }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Chat,
                            contentDescription = tr("ابعت تذكير واتساب لـ ${booking.clientName}", "Send ${booking.clientName} a WhatsApp reminder"),
                            tint = semanticEmeraldColor(),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        if (bookings.size > 4) {
            ShowAllButton(showAll, bookings.size) { showAll = !showAll }
        }
    }
}

/** Booked income per month. Tapping a month shows that month on the page. */
@Composable
internal fun MonthlyIncomeCard(months: List<Pair<Int, Double>>, selected: Int?, onSelect: (Int) -> Unit) {
    val studioTheme = LocalStudioTheme.current
    val language = LocalAppLanguage.current
    val top = months.maxOf { it.second }.coerceAtLeast(1.0)
    MoneyCard {
        CardTitle(
            tr("الدخل في آخر 6 شهور", "Income in the last 6 months"),
            tr("دوس على أي شهر تشوف تفاصيله", "Tap a month to see its details")
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(150.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            months.forEach { (month, income) ->
                val isSelected = month == selected
                val name = BookingCalendarLogic.monthName(month % 12, language)
                val amount = BookingCalendarLogic.formatCompactAmount(income)
                val ink = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(150.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(month) }
                        .semantics { contentDescription = "$name ${month / 12}: $amount" }
                        .testTag("income_month_${month % 12}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (income > 0.0) {
                        Text(text = amount, fontFamily = MoneyFontFamily, fontSize = 11.sp, color = ink, maxLines = 1)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .widthIn(max = 24.dp)
                            .fillMaxWidth(0.6f)
                            .height((96f * (income / top).toFloat()).coerceAtLeast(2f).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(if (isSelected || selected == null) studioTheme.accent else studioTheme.accent.copy(alpha = 0.4f))
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = name,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = ink,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private enum class PlaceSpan { YEAR, ALL }

private enum class PlaceOrder { VISITS, INCOME }

@Composable
internal fun PlacesCard(bookings: List<Booking>, nowMillis: Long, currency: String, onOpenMap: (PlaceStats) -> Unit) {
    var span by rememberSaveable { mutableStateOf(PlaceSpan.ALL) }
    var order by rememberSaveable { mutableStateOf(PlaceOrder.VISITS) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    val language = LocalAppLanguage.current
    val hour = nowMillis / 3_600_000L
    val places = remember(bookings, span, hour, language) {
        val since = if (span == PlaceSpan.YEAR) nowMillis - 365L * 86_400_000L else 0L
        MoneyInsights.topPlaces(bookings, nowMillis, since)
    }
    val ranked = remember(places, order) {
        if (order == PlaceOrder.INCOME) places.sortedByDescending { it.income } else places
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MoneySegments(
            options = listOf(
                PlaceSpan.ALL to tr("من أول ما بدأت", "All time"),
                PlaceSpan.YEAR to tr("آخر 12 شهر", "Last 12 months")
            ),
            selected = span,
            tagPrefix = "place_span",
            onSelect = { span = it }
        )
        if (ranked.isEmpty()) {
            MoneyCard {
                Text(
                    text = tr(
                        "لسه مفيش أماكن هنا. اكتب مكان التصوير في الحجز، وأول ما ميعاده يعدي هيظهر في القايمة.",
                        "No places yet. Write the shoot's place on the booking; it shows here once the shoot's time has passed."
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Column
        }
        MoneySegments(
            options = listOf(
                PlaceOrder.VISITS to tr("الأكتر زيارة", "Most visited"),
                PlaceOrder.INCOME to tr("الأكتر دخل", "Most income")
            ),
            selected = order,
            tagPrefix = "place_order",
            onSelect = { order = it }
        )
        MoneyCard(modifier = Modifier.testTag("top_places_card")) {
            CardTitle(
                tr("أكتر الأماكن اللي صورت فيها", "Places you shoot at most"),
                tr(
                    "${MoneyInsights.arabicCount(places.size, "مكان واحد", "مكانين", "أماكن")} في ${MoneyInsights.arabicCount(places.sumOf { it.visits }, "تصوير واحد", "تصويرين", "تصويرات")}",
                    "${places.size} place(s) over ${places.sumOf { it.visits }} shoot(s)"
                )
            )
            val top = ranked.first().let { if (order == PlaceOrder.INCOME) it.income else it.visits.toDouble() }.coerceAtLeast(1.0)
            (if (showAll) ranked else ranked.take(8)).forEach { place ->
                PlaceRow(place, order, top, currency) { onOpenMap(place) }
            }
            if (ranked.size > 8) {
                ShowAllButton(showAll, ranked.size) { showAll = !showAll }
            }
        }
    }
}

@Composable
private fun PlaceRow(place: PlaceStats, order: PlaceOrder, top: Double, currency: String, onOpenMap: () -> Unit) {
    val studioTheme = LocalStudioTheme.current
    val visits = MoneyInsights.visitsText(place.visits)
    val income = ReceiptGenerator.formatMoney(place.income, currency)
    val share = ((if (order == PlaceOrder.INCOME) place.income else place.visits.toDouble()) / top).toFloat().coerceIn(0.02f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = place.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (order == PlaceOrder.INCOME) income else visits,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(modifier = Modifier.fillMaxWidth(share).height(6.dp).clip(CircleShape).background(studioTheme.accent))
            }
            val facts = buildList {
                add(if (order == PlaceOrder.INCOME) visits else income)
                if (place.visits > 1) {
                    val average = ReceiptGenerator.formatMoney(place.averageIncome, currency)
                    add(tr("متوسط الحجز $average", "$average per booking"))
                }
                if (place.averageMinutes > 0) {
                    val time = "${place.averageMinutes / 60}:${(place.averageMinutes % 60).toString().padStart(2, '0')}"
                    add(tr("متوسط الوقت $time ساعة", "$time h on average"))
                }
                add(tr("آخر مرة ${ReceiptGenerator.formatSessionDate(place.lastVisitMillis)}", "last on ${ReceiptGenerator.formatSessionDate(place.lastVisitMillis)}"))
            }
            Text(
                text = facts.joinToString(tr("، ", ", ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onOpenMap, modifier = Modifier.size(44.dp)) {
            Icon(
                Icons.Outlined.LocationOn,
                contentDescription = tr("افتح ${place.name} على الخريطة", "Open ${place.name} on the map"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun UsualBillsCard(bills: List<RecurringExpense>, currency: String, onRecord: (RecurringExpense) -> Unit) {
    MoneyCard(modifier = Modifier.testTag("usual_bills_card"), borderColor = semanticAmberColor().copy(alpha = 0.45f)) {
        CardTitle(
            tr("بتتكرر كل شهر ولسه ما اتسجلتش", "Monthly bills not recorded yet"),
            tr("المبلغ من الشهر اللي فات، وتقدر تغيّره قبل الحفظ", "Last month's amount; you can change it before saving")
        )
        bills.forEach { bill ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bill.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = ReceiptGenerator.formatMoney(bill.amount, currency),
                        fontFamily = MoneyFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = { onRecord(bill) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(tr("سجّله", "Record"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
internal fun TeamAccountCard(
    account: PhotographerPayoutSummary,
    currency: String,
    onSettle: () -> Unit,
    onReopen: () -> Unit,
    onOpenCashOrder: () -> Unit
) {
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()
    fun money(amount: Double) = ReceiptGenerator.formatMoney(amount, currency)
    MoneyCard(borderColor = if (account.unpaidFees > 0.0 || account.cashHeld > 0.0) amber.copy(alpha = 0.45f) else emerald.copy(alpha = 0.4f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = account.photographerName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = tr(
                        "${MoneyInsights.arabicCount(account.bookingCount, "تصوير واحد", "تصويرين", "تصويرات")}، أجره ${money(account.totalFees)}",
                        "${account.bookingCount} shoot(s), ${money(account.totalFees)} in fees"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (account.unpaidFees > 0.0) {
                Button(
                    onClick = onSettle,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = StudioEmerald, contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 44.dp).testTag("settle_photographer_${account.photographerName}")
                ) {
                    Text(tr("دفعتله", "Paid"), fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            } else if (account.paidFees > 0.0) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = emerald, modifier = Modifier.size(18.dp))
                TextButton(
                    onClick = onReopen,
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.heightIn(min = 44.dp).testTag("reopen_photographer_${account.photographerName}")
                ) {
                    Text(tr("إلغاء الدفع", "Undo"), maxLines = 1, softWrap = false)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(tr("اتدفعله ${money(account.paidFees)}", "Paid ${money(account.paidFees)}"), style = MaterialTheme.typography.labelMedium)
            Text(
                text = tr("باقيله ${money(account.unpaidFees)}", "Owed ${money(account.unpaidFees)}"),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (account.unpaidFees > 0.0) amber else emerald
            )
        }
        if (account.cashHeld > 0.0) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = tr("معاه ${money(account.cashHeld)} من العملاء لسه ما سلمهاش", "Holding ${money(account.cashHeld)} of clients' cash"),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenCashOrder, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(tr("افتح الحجز", "Open the booking"), fontWeight = FontWeight.Bold, color = linkColor())
                }
            }
        }
    }
}
