@file:OptIn(ExperimentalFoundationApi::class)

package com.example.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdBudgetKind
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.Booking
import com.example.data.Business
import com.example.data.BusinessAdvice
import com.example.data.BusinessAdvisor
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.BusinessWords
import com.example.data.CampaignResult
import com.example.data.DataSource
import com.example.data.DayRange
import com.example.data.OrderFacts
import com.example.data.SlotResult
import com.example.data.StudioDigits
import com.example.data.StudioExpense
import com.example.data.Verdict
import com.example.ui.components.ChoiceChip
import com.example.ui.components.ClientSourceField
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.StudioCrimson
import kotlinx.coroutines.launch

private enum class Span { MONTH, LAST, QUARTER, ALL }

/** The week as it is printed here: Saturday first. */
private val WEEK = listOf(6, 0, 1, 2, 3, 4, 5)
private const val ENOUGH_BOOKINGS = 35

/** What the ads really brought: the best days, the cost of a client, and each campaign on its own. */
@Composable
internal fun AdsTab(
    data: Business,
    expenses: List<StudioExpense>,
    access: BusinessAccess,
    t: BusinessWords,
    /** Opened from "fill them in now": start at the orders without a source. */
    toUntagged: Boolean,
    onOpenBooking: (Booking) -> Unit
) {
    val thisMonth = BusinessDays.monthOfDay(data.today)
    val adsUntil = remember(data) { BusinessAdvice.dataGaps(data).adsUntil }
    var span by rememberSaveable {
        mutableStateOf(if (adsUntil != null && adsUntil < BusinessDays.firstDayOf(thisMonth - 2)) Span.ALL else Span.QUARTER)
    }
    val range = when (span) {
        Span.MONTH -> BusinessDays.monthRange(thisMonth)
        Span.LAST -> BusinessDays.monthRange(thisMonth - 1)
        Span.QUARTER -> BusinessDays.monthRange(thisMonth - 2, 3)
        Span.ALL -> BusinessDays.ALL
    }
    val untaggedCard = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(toUntagged) { if (toUntagged) untaggedCard.bringIntoView() }

    MoneyCard(modifier = Modifier.testTag("ads_reports")) {
        if (adsUntil == null) {
            CardTitle(
                t.say("لسه مفيش تقارير إعلانات", "No ads reports yet"),
                t.say(
                    "استورد تقرير الحملات من Ads Manager (ملف Excel أو CSV)، وهيظهر هنا أحسن أيام الإعلان وتكلفة الرسالة والحجز والعائد من كل حملة.",
                    "Import your campaigns report from Ads Manager (an Excel or CSV file). The best ad days, the cost of a message and a booking, and what each campaign returned will show here."
                )
            )
        } else {
            Text(t.say("التقارير المستوردة لحد ${t.day(adsUntil)}", "Reports imported up to ${t.day(adsUntil)}"), style = MaterialTheme.typography.bodyMedium)
        }
        if (access.adImport != null) {
            BigButton(t.say("استورد تقرير الحملات", "Import a campaigns report"), Icons.Outlined.UploadFile, main = adsUntil == null, tag = "import_ads") { access.adImport.start() }
        }
    }

    if (adsUntil != null) {
        SmartWeek(data, t)
        Hours(data, t)
    }
    BookingWeek(data, t)

    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Span.MONTH to t.say("الشهر ده", "This month"),
            Span.LAST to t.say("الشهر اللي فات", "Last month"),
            Span.QUARTER to t.say("آخر 3 شهور", "Last 3 months"),
            Span.ALL to t.say("من الأول", "All time")
        ).forEach { (value, label) ->
            ChoiceChip(label, span == value, onClick = { span = value }, modifier = Modifier.testTag("ads_span_${value.name.lowercase()}"))
        }
    }
    Funnel(data, t, range) { scope.launch { untaggedCard.bringIntoView() } }
    Campaigns(data, t, range, access)
    Column(modifier = Modifier.bringIntoViewRequester(untaggedCard)) { Untagged(data, t, access, expenses, onOpenBooking) }
    Muted(t.say("القسم ده بيحلل وينصح بس. أي تغيير في الحملات بتعمله بنفسك من Ads Manager.", "This section only analyses and advises. You change campaigns yourself in Ads Manager."))
}

@Composable
internal fun BigButton(text: String, icon: ImageVector, main: Boolean, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    val studioTheme = LocalStudioTheme.current
    val shape = RoundedCornerShape(14.dp)
    val modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
    val inside: @Composable () -> Unit = {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.Bold)
    }
    if (main) {
        Button(
            onClick = onClick, enabled = enabled, shape = shape, modifier = modifier,
            colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent)
        ) { inside() }
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, shape = shape, modifier = modifier) { inside() }
    }
}

private fun iconOf(verdict: Verdict): ImageVector = when (verdict) {
    Verdict.GOOD -> Icons.Filled.ArrowUpward
    Verdict.NORMAL -> Icons.Filled.DragHandle
    Verdict.WEAK -> Icons.Filled.ArrowDownward
    Verdict.TEST -> Icons.Outlined.Science
}

@Composable
private fun colorOf(verdict: Verdict): Color = when (verdict) {
    Verdict.GOOD -> semanticEmeraldColor()
    Verdict.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
    Verdict.WEAK -> semanticAmberColor()
    Verdict.TEST -> semanticIndigoColor()
}

@Composable
private fun SlotRow(name: String, slot: SlotResult, reason: String, t: BusinessWords) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            StatePill(t.verdict(slot.verdict), colorOf(slot.verdict), iconOf(slot.verdict))
        }
        Muted(reason + (slot.confidence?.let { " ${t.confidence(it)}." } ?: ""))
    }
}

/** The next seven days, each judged by the messages the same money brought on that weekday before. */
@Composable
private fun SmartWeek(data: Business, t: BusinessWords) {
    val week = remember(data) { BusinessInsights.weekdayReport(data) }
    val answer = remember(data, t) { BusinessAdvisor(data, t).days() }
    val title = t.say("تقويم الإعلانات الذكي", "Smart ads calendar")
    if (week == null || !week.enough) {
        AnalysisCard(title = title, hint = t.sentence(answer.title), source = answer.source, tag = "ads_week") { DotLines(answer.lines, t) }
        return
    }
    val next = (1..7).map { data.today + it }
    fun slotOf(day: Int) = week.slots.first { it.slot == BusinessDays.weekdayOf(day) }
    AnalysisCard(title = title, hint = t.sentence(answer.title), tag = "ads_week") {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            next.forEach { day ->
                val verdict = slotOf(day).verdict
                val told = verdict == Verdict.GOOD || verdict == Verdict.WEAK
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (told) colorOf(verdict).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant)
                        .padding(vertical = 8.dp)
                        .semantics(mergeDescendants = true) { contentDescription = "${t.weekday(BusinessDays.weekdayOf(day))} ${t.day(day, false)}: ${t.verdict(verdict)}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(shortWeekday(BusinessDays.weekdayOf(day), t), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    Text(
                        t.day(day, false).substringBefore(' '),
                        fontFamily = MoneyFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = if (told) colorOf(verdict) else MaterialTheme.colorScheme.onSurface
                    )
                    Icon(iconOf(verdict), contentDescription = null, tint = colorOf(verdict), modifier = Modifier.size(14.dp))
                }
            }
        }
        next.forEach { day ->
            val slot = slotOf(day)
            SlotRow("${t.weekday(slot.slot)} ${t.day(day, false)}", slot, t.dayReason(slot), t)
        }
        SourceLine(
            t.say("التصنيف بيقارن كام رسالة بتيجي لنفس الفلوس، مش عدد الرسايل لوحده. ", "Days are compared by the messages the same money brings, not by messages alone. ") +
                t.source(week.range, DataSource.ADS)
        )
    }
}

@Composable
private fun Hours(data: Business, t: BusinessWords) {
    val report = remember(data) { BusinessInsights.hourReport(data) }
    val answer = remember(data, t) { BusinessAdvisor(data, t).hours() }
    AnalysisCard(title = t.say("أحسن وقت في اليوم", "Best time of day"), hint = t.sentence(answer.title), source = answer.source, tag = "ads_hours") {
        if (report != null && report.enough) {
            report.slots.forEach { slot ->
                SlotRow(t.say("من ${t.dayPart(slot.slot)}", t.sentence(t.dayPart(slot.slot))), slot, t.dayReason(slot, hours = true), t)
            }
        } else {
            DotLines(answer.lines, t)
        }
    }
}

/** The days clients really booked on, and what a client cost on each of them once there are enough. */
@Composable
private fun BookingWeek(data: Business, t: BusinessWords) {
    val days = remember(data) { BusinessInsights.bookingDays(data) }
    val paidBack = remember(data) { BusinessInsights.adWeekdays(data) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    if (days.total == 0) return
    val best = days.best
    val shown = selected ?: best
    val real = realColor()
    val from = if (days.adTotal > 0) arrayOf(DataSource.ORDERS, DataSource.ADS, DataSource.CAME_FROM) else arrayOf(DataSource.ORDERS)
    AnalysisCard(
        title = t.say("أيام الحجز الفعلي", "Days clients really book"),
        hint = when {
            best != null -> t.say("أكتر يوم بيتحجز فيه: ${t.weekday(best)}", "Most clients book on ${t.weekday(best)}")
            days.total < ENOUGH_BOOKINGS -> t.say("العدد لسه قليل للحكم: ${t.bookings(days.total)} من $ENOUGH_BOOKINGS محتاجهم.", "Still few to judge by: ${days.total} of the $ENOUGH_BOOKINGS bookings needed.")
            else -> t.say("مفيش يوم سابق الباقي بشكل واضح", "No day is clearly ahead of the rest")
        },
        source = t.source(DayRange(days.from, days.to), *from),
        tag = "booking_days"
    ) {
        ChartKey(
            KeyItem(real, if (shown == null) t.say("حجوزات دفعت عربون", "Bookings with a deposit") else t.weekday(shown), shown?.let { t.bookings(days.counts[it]) })
        )
        ColumnChart(
            columns = WEEK.map { ColumnOf(it, shortWeekday(it, t), "${t.weekday(it)}: ${t.bookings(days.counts[it])}", days.counts[it].toDouble() to real) },
            selected = shown,
            onSelect = { selected = it },
            tick = t::number,
            height = 88.dp,
            tag = "weekday"
        )
        if (paidBack != null) {
            NumberTable(
                headers = listOf(t.say("من الإعلانات", "From ads"), t.say("العميل بـ", "Cost each"), t.say("العائد", "ROAS")),
                rows = WEEK.map { slot ->
                    val day = paidBack[slot]
                    RowOf(
                        t.weekday(slot),
                        listOf(
                            CellOf("${day.bookings}"),
                            CellOf(BusinessInsights.costPerBooking(day.spend, day.bookings)?.let(t::money) ?: "-"),
                            CellOf(BusinessInsights.roas(day.spend, day.value)?.let(t::number) ?: "-")
                        )
                    )
                },
                tag = "ad_weekdays"
            )
            Muted(t.say("ده يوم الحجز نفسه، والعميل ممكن يكون شاف الإعلان قبله بأيام.", "This is the day of the booking itself; the client may have seen the ad days before."))
        } else if (data.ads.isNotEmpty()) {
            val need = BusinessInsights.ENOUGH_AD_BOOKINGS
            Muted(
                if (days.adTotal < need) {
                    t.say(
                        "عشان أقارن تكلفة العميل والعائد بين الأيام محتاج $need حجز من الإعلانات، وعندي ${days.adTotal}.",
                        "To compare the cost of a client and the return between days I need $need bookings from ads; I have ${days.adTotal}."
                    )
                } else {
                    t.say("عشان أقارن تكلفة العميل والعائد بين الأيام، استورد تقارير كل الحملات مقسومة بالأيام.", "To compare the cost of a client and the return between days, import every campaign split by day.")
                }
            )
        }
    }
}

/** A message is only a question. What counts is who was really interested, then who paid a deposit. */
@Composable
private fun Funnel(data: Business, t: BusinessWords, range: DayRange, onTagOrders: () -> Unit) {
    val s = remember(data, range) { BusinessInsights.adsSummary(data, range) }
    val known = s.sourcesKnown()
    AnalysisCard(
        title = t.say("من الرسالة للحجز", "From a message to a booking"),
        source = t.source(range, DataSource.EXPENSES, DataSource.ADS, DataSource.CAME_FROM),
        tag = "ads_funnel"
    ) {
        if (s.spend <= 0 && s.reported <= 0) {
            Muted(t.say("مفيش صرف إعلانات متسجل في الفترة دي.", "No ads spending is recorded in this period."))
            return@AnalysisCard
        }
        val steps = listOf(
            Triple(t.say("رسايل (استفسار بس)", "Messages (only asking)"), s.messages, plannedColor()),
            Triple(t.say("مهتمين فعلاً", "Really interested"), s.interested, plannedColor()),
            Triple(t.say("حجزوا ودفعوا عربون", "Booked and paid a deposit"), if (known) s.fromAds.toDouble() else null, realColor())
        )
        val top = maxOf(1.0, steps.maxOf { it.second ?: 0.0 })
        steps.forEach { (name, count, color) ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(if (count == null) t.say("مش معروف", "Not known") else plain(count), fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                if (count != null && count > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth((count / top).coerceIn(0.015, 1.0).toFloat())
                            .height(14.dp)
                            .clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp))
                            .background(color)
                    )
                }
            }
        }
        val each = BusinessInsights.costPerMessage(s.messagesSpend, s.messages)
        val booking = if (known) BusinessInsights.costPerBooking(s.spend, s.fromAds) else null
        val back = if (known) BusinessInsights.roas(s.spend, s.fromAdsValue) else null
        Figures(
            listOfNotNull(
                FigureOf(t.say("صرف الإعلانات", "Spent on ads"), t.money(s.spend)),
                each?.let { FigureOf(t.say("تكلفة الرسالة", "Cost of a message"), t.money(it)) }
            ) + if (!known) emptyList() else listOf(
                FigureOf(t.say("تكلفة الحجز", "Cost of a booking"), booking?.let(t::money) ?: t.say("مفيش حجوزات", "No bookings")),
                FigureOf(t.say("العائد على الإنفاق (ROAS)", "Return on spend (ROAS)"), back?.let(t::number) ?: "-", t.say("قيمة الحجوزات ÷ الصرف", "value booked ÷ spent")),
                FigureOf(t.say("قيمة حجوزات الإعلانات", "Value booked from ads"), t.money(s.fromAdsValue)),
                FigureOf(
                    t.say("الربح بعد التكاليف", "Profit after costs"),
                    t.profit(s.fromAdsProfit - s.spend),
                    t.say("بعد المصور والطباعة والإعلان", "after the team, printing and the ads"),
                    bad = s.fromAdsProfit < s.spend
                )
            )
        )
        val reports = data.ads.filter { BusinessDays.firstDayOf(it.month) in range }
        val written = reports.count { it.interested != null }
        if (written > 0 && written < reports.size) {
            Muted(t.say("المهتمين مكتوبين في $written بس من ${reports.size} تقارير حملات.", "Interested clients are written for only $written of ${reports.size} campaign reports."))
        }
        if (!known && s.bookings > 0) {
            Column {
                Muted(
                    t.say(
                        "${s.bookings - s.withSource} من ${t.bookings(s.bookings)} مش مكتوب العميل فيهم جه منين، فمش هحسب للإعلانات حجوزات من عندي.",
                        "${s.bookings - s.withSource} of ${t.bookings(s.bookings)} do not say how the client found you, so I will not guess what ads brought."
                    )
                )
                LinkButton(t.say("اكتبهم دلوقتي", "Fill them in now"), onClick = onTagOrders)
            }
        }
        if (known && s.withoutCampaign > 0) {
            Muted(t.sentence(t.say("${t.bookings(s.withoutCampaign)} من إعلان مش مكتوب أنهي حملة.", "${t.bookings(s.withoutCampaign)} came from an ad with no campaign chosen.")))
        }
    }
}

@Composable
private fun Campaigns(data: Business, t: BusinessWords, range: DayRange, access: BusinessAccess) {
    val all = remember(data, range) { BusinessInsights.campaignResults(data, range) }
    if (all.isEmpty()) return
    val known = remember(data, range) { BusinessInsights.adsSummary(data, range).sourcesKnown() }
    AnalysisCard(
        title = t.say("الحملات (${all.size})", "Campaigns (${all.size})"),
        hint = if (known) null else t.say("حجوزات كل حملة وربحها بيظهروا لما تكتب العميل جه منين.", "Each campaign's bookings and profit show once you write how clients found you."),
        source = t.source(range, DataSource.ADS, DataSource.CAME_FROM),
        tag = "ads_campaigns"
    ) {
        Expandable(all, first = 3) { c ->
            key(c.key) {
                val records = remember(data, range, c.key) {
                    data.ads.filter { AdRecords.campaignKey(it.campaign) == c.key && BusinessDays.firstDayOf(it.month) in range }.sortedBy { it.month }
                }
                Campaign(c, known, records, t, access)
            }
        }
    }
}

@Composable
private fun Campaign(c: CampaignResult, known: Boolean, records: List<AdRecord>, t: BusinessWords, access: BusinessAccess) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val each = BusinessInsights.costPerMessage(c.spend, c.messages)
    val booking = BusinessInsights.costPerBooking(c.spend, c.bookings)
    val back = BusinessInsights.roas(c.spend, c.value)
    // Without a source on most orders "no bookings" would only mean that nobody wrote it down.
    val told = known || c.bookings > 0
    val facts = listOfNotNull(
        if (c.from != null && c.to != null) t.period(DayRange(c.from, c.to)) else null,
        c.budget?.let {
            t.say(
                "الميزانية ${t.money(it)}" + when (c.budgetKind) { AdBudgetKind.DAILY -> " في اليوم"; AdBudgetKind.LIFETIME -> " للحملة كلها"; null -> "" },
                "budget ${t.money(it)}" + when (c.budgetKind) { AdBudgetKind.DAILY -> " a day"; AdBudgetKind.LIFETIME -> " in all"; null -> "" }
            )
        }
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(c.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (facts.isNotEmpty()) Muted(t.sentence(facts.joinToString(t.say("، ", ", "))))
        }
        Figures(
            listOfNotNull(
                FigureOf(t.say("صرفت", "Spent"), t.money(c.spend)),
                c.messages?.let { m -> FigureOf(t.say("رسايل", "Messages"), plain(m), each?.let { t.say("الواحدة بـ ${t.money(it)}", "${t.money(it)} each") }) },
                c.interested?.let { FigureOf(t.say("مهتمين فعلاً", "Really interested"), plain(it)) }
            ) + if (!told) emptyList() else listOf(
                FigureOf(t.say("حجزوا ودفعوا عربون", "Booked with a deposit"), "${c.bookings}", booking?.let { t.say("الحجز بـ ${t.money(it)}", "${t.money(it)} each") }),
                FigureOf(t.say("قيمة الحجوزات", "Value booked"), t.money(c.value), t.say("اتحصّل ${t.money(c.collected)}", "${t.money(c.collected)} collected")),
                FigureOf(t.say("الربح بعد التكاليف", "Profit after costs"), t.profit(c.profit), back?.let { "ROAS ${t.number(it)}" }, bad = c.profit < 0)
            )
        )
        if (editing) {
            Interested(records, t, access) { editing = false }
        } else if (records.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { editing = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.heightIn(min = 44.dp).testTag("write_interested")) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(t.say("اكتب عدد المهتمين", "Write how many were interested"))
                }
                IconButton(onClick = { deleting = true }, modifier = Modifier.size(44.dp).testTag("delete_campaign")) {
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = t.say("امسح تقارير ${c.name}", "Delete the reports of ${c.name}"),
                        tint = semanticCrimsonColor(),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(t.say("تمسح تقارير «${c.name}»؟", "Delete the reports of \"${c.name}\"?")) },
            text = {
                Text(t.say("صرفها (${t.money(c.spend)}) هيتشال من المصاريف. الحملة نفسها على فيسبوك مش هتتأثر.", "Its cost (${t.money(c.spend)}) leaves the expenses. The campaign itself on Facebook is not touched."))
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleting = false
                        access.onDeleteAds(records)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StudioCrimson, contentColor = Color.White),
                    modifier = Modifier.testTag("confirm_delete_campaign")
                ) { Text(t.say("امسح التقارير", "Delete the reports")) }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(t.say("رجوع", "Go back")) } }
        )
    }
}

/** Nobody but the studio knows who really asked for a price and a date, so it is written by hand for each month. */
@Composable
private fun Interested(records: List<AdRecord>, t: BusinessWords, access: BusinessAccess, onDone: () -> Unit) {
    var texts by rememberSaveable(records.size) { mutableStateOf(ArrayList(records.map { r -> r.interested?.let { "${Math.round(it)}" }.orEmpty() })) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Muted(t.say("المهتم فعلاً: سأل عن سعر أو ميعاد محدد، مش مجرد استفسار.", "Really interested: asked for a price or a date, not just a question."))
        records.forEachIndexed { i, r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.month(r.month), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                OutlinedTextField(
                    value = texts.getOrElse(i) { "" },
                    onValueChange = { typed ->
                        val digits = StudioDigits.normalizeToLatin(typed).filter { it.isDigit() }.take(6)
                        texts = ArrayList(texts).also { it[i] = digits }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.width(110.dp).testTag("interested_$i").semantics { contentDescription = t.month(r.month) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val studioTheme = LocalStudioTheme.current
            Button(
                onClick = {
                    val changed = records.mapIndexed { i, r -> r.copy(interested = texts.getOrElse(i) { "" }.toDoubleOrNull()) }
                        .filterIndexed { i, r -> r.interested != records[i].interested }
                    if (changed.isEmpty()) onDone() else access.onSaveAds(changed, onDone)
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent),
                modifier = Modifier.heightIn(min = 44.dp).testTag("save_interested")
            ) { Text(t.say("احفظ العدد", "Save"), fontWeight = FontWeight.Bold) }
            TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 44.dp)) { Text(t.say("رجوع", "Go back")) }
        }
    }
}

/** Orders of the last three months that do not say where the client came from, answered here in one tap each. */
@Composable
private fun Untagged(data: Business, t: BusinessWords, access: BusinessAccess, expenses: List<StudioExpense>, onOpenBooking: (Booking) -> Unit) {
    // An order answered here stays in the list, so its campaign can still be chosen or a wrong tap corrected.
    var answered by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val missing = remember(data) { BusinessAdvice.untagged(data) }
    val list = remember(data, missing, answered) {
        val waiting = missing.mapTo(HashSet()) { it.booking.id }
        (missing + data.orders.filter { it.booking.id in answered && it.booking.id !in waiting })
            .sortedWith(compareByDescending<OrderFacts> { it.booked ?: 0 }.thenByDescending { it.createdMillis })
    }
    if (list.isEmpty()) return
    val campaigns = remember(expenses) { AdRecords.campaignNames(expenses) }
    AnalysisCard(
        title = t.say("العميل جه منين؟ (${missing.size} لسه)", "How did they find you? (${missing.size} left)"),
        hint = t.say("حجوزات آخر 90 يوم. من غيرها مش هعرف الإعلان جاب كام حجز فعلاً.", "Bookings of the last 90 days. Without this nobody knows what an ad really brought."),
        tag = "untagged_orders"
    ) {
        if (!access.sources.shared) {
            Muted(
                t.say(
                    "اختياراتك محفوظة على الموبايل ده بس دلوقتي، وهتوصل لباقي الموبايلات أول ما قاعدة البيانات تقبلها.",
                    "For now your answers are kept on this phone only. They reach the other phones once the database accepts them."
                )
            )
        }
        Expandable(list, first = 4) { o ->
            key(o.booking.id) {
                val source = access.sources.of(o.booking.id)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpenBooking(o.booking) }.padding(vertical = 6.dp)) {
                        Text(o.booking.clientName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Muted(
                            listOfNotNull(
                                o.booking.occasionType.ifBlank { o.booking.packageName }.takeIf { it.isNotBlank() },
                                o.booked?.let { t.say("اتحجز ${t.day(it)}", "booked ${t.day(it)}") }
                            ).joinToString(t.say("، ", ", "))
                        )
                    }
                    ClientSourceField(
                        kind = source?.kind,
                        campaign = source?.campaign.orEmpty(),
                        campaigns = campaigns,
                        onChange = { kind, campaign ->
                            if (o.booking.id !in answered) answered = answered + o.booking.id
                            access.onSource(o.booking.id, kind, campaign)
                        }
                    )
                }
            }
        }
    }
}
