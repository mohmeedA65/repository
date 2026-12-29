package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AdRecord
import com.example.data.Booking
import com.example.data.Business
import com.example.data.BusinessAdvice
import com.example.data.BusinessAlert
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.BusinessNow
import com.example.data.BusinessWords
import com.example.data.ClientSources
import com.example.data.DataSource
import com.example.data.DayRange
import com.example.data.ExpenseCategory
import com.example.data.GroupBy
import com.example.data.MonthResult
import com.example.data.ProfitReport
import com.example.data.SourceKind
import com.example.data.StudioExpense
import com.example.data.UiState
import com.example.importing.AdImportController
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import kotlin.math.abs

/** What the AI Business Intelligence section works with: the numbers, and what it may change. */
class BusinessAccess(
    val state: UiState<BusinessNow>,
    val sources: ClientSources,
    val adImport: AdImportController?,
    val onSource: (bookingId: String, kind: SourceKind?, campaign: String) -> Unit,
    val onSaveAds: (records: List<AdRecord>, onSaved: () -> Unit) -> Unit,
    val onDeleteAds: (records: List<AdRecord>) -> Unit
)

internal enum class BusinessTab(val ar: String, val en: String) {
    PROFIT("الأرباح", "Profit"), ADS("الإعلانات", "Ads"), FORECAST("التوقعات", "Forecast"), ADVISOR("المستشار", "Advisor")
}

/** The studio's numbers read for the admin: profit, ads, what is coming, and questions answered from them. */
@Composable
internal fun BusinessScreen(
    access: BusinessAccess,
    expenses: List<StudioExpense>,
    currency: String,
    isTabActiveProvider: () -> Boolean,
    onOpenBooking: (Booking) -> Unit,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val language = LocalAppLanguage.current
    var tab by rememberSaveable { mutableStateOf(BusinessTab.PROFIT) }
    var toUntagged by rememberSaveable { mutableStateOf(false) }
    val now = (access.state as? UiState.Success)?.data

    if (access.adImport != null && now != null) {
        val t = remember(now.data.today, currency, language) { BusinessWords(now.data.today, currency, language) }
        if (AdImportScreen(access.adImport, expenses, t, isTabActiveProvider, onFeedback, modifier)) return
    }

    val scroll = rememberScrollState()
    LaunchedEffect(tab) { if (!toUntagged) scroll.scrollTo(0) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            SubScreenTopBar(title = "AI Business Intelligence", onBack = onBack)
            Muted(tr("محسوب على موبايلك من أرقام الاستوديو نفسها", "Worked out on this phone, from your own numbers"), Modifier.padding(start = 12.dp))
        }
        when {
            access.state is UiState.Error -> MoneyCard { Text(access.state.message, color = semanticCrimsonColor()) }
            now == null -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("business_loading"))
            else -> {
                val data = now.data
                val t = remember(data.today, currency, language) { BusinessWords(data.today, currency, language) }
                MoneySegments(
                    options = BusinessTab.entries.map { it to tr(it.ar, it.en) },
                    selected = tab,
                    tagPrefix = "business_tab",
                    main = true,
                    onSelect = {
                        tab = it
                        toUntagged = false
                    }
                )
                when (tab) {
                    BusinessTab.PROFIT -> {
                        Alerts(now.alerts, t)
                        ProfitTab(data, t) {
                            toUntagged = true
                            tab = BusinessTab.ADS
                        }
                    }
                    BusinessTab.ADS -> AdsTab(data, expenses, access, t, toUntagged, onOpenBooking)
                    BusinessTab.FORECAST -> ForecastTab(data, t)
                    BusinessTab.ADVISOR -> AdvisorTab(data, t)
                }
            }
        }
    }
}

private fun iconOf(alert: BusinessAlert): ImageVector = when (alert) {
    is BusinessAlert.Uncollected -> Icons.Outlined.AccountBalanceWallet
    is BusinessAlert.ExpensesUp -> Icons.AutoMirrored.Outlined.TrendingUp
    is BusinessAlert.MessageCostUp -> Icons.AutoMirrored.Outlined.Chat
    is BusinessAlert.CancelledUp -> Icons.Outlined.Cancel
    is BusinessAlert.CampaignWaste -> Icons.Outlined.Campaign
    is BusinessAlert.BookingsDown, is BusinessAlert.ConversionDown, is BusinessAlert.PackageDown -> Icons.AutoMirrored.Outlined.TrendingDown
}

@Composable
private fun Alerts(alerts: List<BusinessAlert>, t: BusinessWords) {
    MoneyCard(modifier = Modifier.testTag("business_alerts")) {
        if (alerts.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = semanticEmeraldColor(), modifier = Modifier.size(20.dp))
                Text(t.say("مفيش حاجة غير طبيعية في أرقامك دلوقتي.", "Nothing unusual in your numbers right now."), style = MaterialTheme.typography.bodyMedium)
            }
            return@MoneyCard
        }
        CardTitle(t.say("محتاج تشوف (${alerts.size})", "Needs a look (${alerts.size})"))
        Expandable(alerts, first = 3) { alert ->
            val words = t.alert(alert)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(iconOf(alert), contentDescription = null, tint = linkColor(), modifier = Modifier.padding(top = 2.dp).size(20.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(words.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Muted(words.detail)
                    SourceLine(words.source)
                }
            }
        }
    }
}

internal enum class BusinessScope { MONTH, YEAR, ALL }

@Composable
private fun ProfitTab(data: Business, t: BusinessWords, onTagOrders: () -> Unit) {
    val thisMonth = BusinessDays.monthOfDay(data.today)
    var scope by rememberSaveable { mutableStateOf(BusinessScope.MONTH) }
    var month by rememberSaveable { mutableIntStateOf(thisMonth) }
    val year = month / 12
    val range = when (scope) {
        BusinessScope.MONTH -> BusinessDays.monthRange(month)
        BusinessScope.YEAR -> BusinessDays.monthRange(year * 12, 12)
        BusinessScope.ALL -> BusinessDays.ALL
    }
    val r = remember(data, range) { BusinessInsights.profitReport(data, range) }

    MoneySegments(
        options = listOf(
            BusinessScope.MONTH to t.say("شهر", "Month"),
            BusinessScope.YEAR to t.say("سنة", "Year"),
            BusinessScope.ALL to t.say("من الأول", "All time")
        ),
        selected = scope,
        tagPrefix = "business_scope",
        onSelect = { scope = it }
    )
    if (scope != BusinessScope.ALL) {
        val step = if (scope == BusinessScope.YEAR) 12 else 1
        val english = t.language.isEnglish
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { month -= step }, modifier = Modifier.size(48.dp).testTag("business_earlier")) {
                Icon(if (english) Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight, contentDescription = t.say("اللي قبله", "Earlier"))
            }
            Text(
                text = if (scope == BusinessScope.YEAR) t.say("سنة $year", "$year") else t.month(month),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("business_period")
            )
            IconButton(onClick = { month += step }, modifier = Modifier.size(48.dp).testTag("business_later")) {
                Icon(if (english) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft, contentDescription = t.say("اللي بعده", "Later"))
            }
        }
    }
    NetProfit(data, t, r, range, scope, month)
    MoneyInHand(t, r, range)
    OneOrder(t, r, range)
    TwelveMonths(
        data = data,
        t = t,
        last = if (scope == BusinessScope.YEAR) year * 12 + 11 else if (month > thisMonth || month < thisMonth - 11) month else thisMonth,
        selected = month.takeIf { scope == BusinessScope.MONTH },
        onSelect = {
            scope = BusinessScope.MONTH
            month = it
        }
    )
    if (scope != BusinessScope.ALL) Versus(data, t, scope, month)
    Ranking(data, t, range)
    Gaps(data, t, onTagOrders)
}

@Composable
private fun NetProfit(data: Business, t: BusinessWords, r: ProfitReport, range: DayRange, scope: BusinessScope, month: Int) {
    val c = remember(data, scope, month) {
        when (scope) {
            BusinessScope.MONTH -> BusinessInsights.compareMonths(data, month, month - 1)
            BusinessScope.YEAR -> BusinessInsights.compareYears(data, month / 12)
            BusinessScope.ALL -> null
        }
    }
    val change = c?.let {
        val difference = it.now.netProfit - it.then.netProfit
        val before = if (scope == BusinessScope.MONTH) t.monthName((month - 1).mod(12)) else "${month / 12 - 1}"
        val part = if (it.range != range) t.say(" لحد نفس اليوم", " up to the same day") else ""
        when {
            abs(difference) < 1 -> t.say("زي $before$part", "The same as $before$part")
            difference > 0 -> t.say("أعلى من $before بـ ${t.money(difference)}$part", "${t.money(difference)} above $before$part")
            else -> t.say("أقل من $before بـ ${t.money(-difference)}$part", "${t.money(-difference)} below $before$part")
        }
    }
    fun share(amount: Double) = if (r.booked > 0) amount / r.booked else null
    val kinds = remember(data, range) { BusinessInsights.expensesByCategory(data, range).filter { it.category != ExpenseCategory.ADS.name }.take(3) }
    MoneyCard(modifier = Modifier.testTag("business_profit")) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Muted(t.say("صافي الربح", "Net profit"))
            Text(
                text = t.profit(r.netProfit),
                fontFamily = MoneyFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                color = if (r.netProfit < 0) semanticCrimsonColor() else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("business_net_profit")
            )
            if (change != null) Text(change, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        }
        Part(t.say("المحجوز (سعر الأوردرات)", "Booked (price of the orders)"), t.money(r.booked), null, strong = true)
        Part(t.say("أجور المصورين والفريق", "Photographers and team"), t.money(r.crew), share(r.crew))
        Part(t.say("طباعة الأوردرات", "Printing for orders"), t.money(r.printing), share(r.printing))
        Part(t.say("الإعلانات", "Ads"), t.money(r.ads), share(r.ads))
        Part(
            name = t.say("مصاريف الاستوديو", "Studio expenses"),
            value = t.money(r.otherExpenses),
            share = share(r.otherExpenses),
            hint = kinds.takeIf { it.isNotEmpty() }?.joinToString(t.say("، ", ", ")) { "${t.category(it.category)} ${t.money(it.amount)}" }
        )
        Part(
            name = t.say("اللي فضل: صافي الربح", "What is left: net profit"),
            value = t.profit(r.netProfit),
            share = if (r.booked > 0) maxOf(0.0, r.netProfit / r.booked) else null,
            color = semanticEmeraldColor(),
            strong = true
        )
        SourceLine(
            (if (r.booked > 0) t.say("طول كل خط هو نصيبه من المحجوز. ", "Each line shows its share of what was booked. ") else "") +
                t.source(range, DataSource.ORDERS, DataSource.EXPENSES)
        )
    }
}

/** A booked price is not money yet: what was collected, what clients still owe, and what is really left in hand. */
@Composable
private fun MoneyInHand(t: BusinessWords, r: ProfitReport, range: DayRange) {
    AnalysisCard(
        title = t.say("المحجوز غير اللي اتحصّل", "Booked is not collected"),
        hint = t.say("العربون فلوس دخلت من سعر الأوردر، والباقي لسه عند العميل.", "A deposit is money in out of the price; the rest is still with the client."),
        source = t.source(range, DataSource.ORDERS, DataSource.EXPENSES),
        tag = "business_cash"
    ) {
        ShareBar(if (r.booked > 0) r.collected / r.booked else 0.0, realColor(), 8.dp)
        Fact(t.say("اتحصّل من المحجوز", "Collected of the booked"), t.money(r.collected))
        Fact(t.say("باقي عند العملاء", "Still with clients"), t.money(r.remaining), bad = r.remaining > 0)
        if (!range.isAll) Fact(t.say("دخل بتاريخ الدفع", "Came in, by payment date"), t.money(r.received))
        Fact(t.say("الفلوس اللي معاك فعلاً", "Really in your hand"), t.profit(r.cashProfit), bad = r.cashProfit < 0)
        Muted(
            t.say(
                "«معاك فعلاً» = اللي اتحصّل، ناقص اللي اندفع للمصورين والطباعة والإعلانات والمصاريف.",
                "\"In your hand\" is what was collected less what was paid to the team, printing, ads and expenses."
            )
        )
    }
}

@Composable
private fun OneOrder(t: BusinessWords, r: ProfitReport, range: DayRange) {
    AnalysisCard(title = t.say("الأوردر الواحد", "One order"), source = t.source(range, DataSource.ORDERS, DataSource.EXPENSES), tag = "business_averages") {
        Figures(
            listOf(
                FigureOf(t.say("متوسط قيمة الحجز", "Average booking"), t.money(r.averageOrder)),
                FigureOf(t.say("متوسط ربح الأوردر", "Average profit"), t.profit(r.averageProfit), t.say("بعد المصور والطباعة", "after the team and printing")),
                FigureOf(
                    t.say("الأوردرات", "Orders"),
                    "${r.orders}",
                    if (r.cancelled > 0) t.say(if (r.cancelled == 1) "واتلغى واحد، مش محسوب" else "واتلغى ${r.cancelled}، مش محسوبين", "${r.cancelled} cancelled, not counted") else null
                ),
                FigureOf(
                    t.say("الصافي من كل أوردر", "Net per order"),
                    if (r.orders > 0) t.profit(r.netProfit / r.orders) else t.money(0.0),
                    t.say("بعد الإعلانات والمصاريف كمان", "after ads and expenses too"),
                    bad = r.netProfit < 0
                )
            )
        )
    }
}

@Composable
private fun TwelveMonths(data: Business, t: BusinessWords, last: Int, selected: Int?, onSelect: (Int) -> Unit) {
    val months = remember(data, last) { BusinessInsights.monthResults(data, last, 12) }
    var table by rememberSaveable { mutableStateOf(false) }
    val chosen = months.find { it.month == selected }
    val (planned, real) = plannedColor() to realColor()
    val (emerald, crimson) = semanticEmeraldColor() to semanticCrimsonColor()
    fun spoken(m: MonthResult) = t.say(
        "${t.month(m.month)}: محجوز ${t.money(m.booked)}، دخل ${t.money(m.received)}، صافي الربح ${t.profit(m.netProfit)}",
        "${t.month(m.month)}: booked ${t.money(m.booked)}, came in ${t.money(m.received)}, net profit ${t.profit(m.netProfit)}"
    )
    AnalysisCard(
        title = t.say("شهر بشهر", "Month by month"),
        hint = if (chosen != null) t.month(chosen.month) else t.say("دوس على أي شهر تشوف أرقامه", "Tap a month to see its numbers"),
        source = t.source(BusinessDays.monthRange(last - 11, 12), DataSource.ORDERS, DataSource.EXPENSES),
        tag = "business_months"
    ) {
        ChartKey(
            KeyItem(planned, t.say("محجوز", "Booked"), chosen?.let { t.money(it.booked) }),
            KeyItem(real, t.say("دخل فعلاً", "Came in"), chosen?.let { t.money(it.received) })
        )
        ColumnChart(
            columns = months.map { ColumnOf(it.month, shortMonth(it.month, t), spoken(it), it.booked to planned, it.received to real) },
            selected = selected,
            onSelect = onSelect,
            tick = { shortMoney(it, t) },
            tag = "month"
        )
        ChartKey(KeyItem(if (chosen != null && chosen.netProfit < 0) crimson else emerald, t.say("صافي الربح", "Net profit"), chosen?.let { t.profit(it.netProfit) }))
        ColumnChart(
            columns = months.map { ColumnOf(it.month, shortMonth(it.month, t), spoken(it), it.netProfit to if (it.netProfit < 0) crimson else emerald) },
            selected = selected,
            onSelect = onSelect,
            tick = { shortMoney(it, t) },
            height = 92.dp,
            tag = "month_profit"
        )
        LinkButton(
            if (table) t.say("اخفي الجدول", "Hide the table") else t.say("شوف الأرقام في جدول", "See the numbers in a table"),
            Modifier.testTag("business_months_toggle")
        ) { table = !table }
        if (table) {
            NumberTable(
                headers = listOf(t.say("محجوز", "Booked"), t.say("دخل", "Came in"), t.say("الصافي", "Net")),
                rows = months.reversed().map {
                    RowOf(t.month(it.month), listOf(CellOf(plain(it.booked)), CellOf(plain(it.received)), CellOf(plain(it.netProfit), crimson.takeIf { _ -> it.netProfit < 0 }, ltr = true)))
                },
                tag = "business_months_table"
            )
        }
    }
}

private enum class Against { BEFORE, LAST_YEAR }

@Composable
private fun Versus(data: Business, t: BusinessWords, scope: BusinessScope, month: Int) {
    var against by rememberSaveable { mutableStateOf(Against.BEFORE) }
    val yearly = scope == BusinessScope.YEAR
    val other = if (yearly || against == Against.LAST_YEAR) month - 12 else month - 1
    val c = remember(data, yearly, month, other) { if (yearly) BusinessInsights.compareYears(data, month / 12) else BusinessInsights.compareMonths(data, month, other) }
    fun name(m: Int) = if (yearly) "${m / 12}" else if (against == Against.BEFORE) t.monthName(m.mod(12)) else t.month(m)
    val whole = if (yearly) BusinessDays.monthRange(month - month % 12, 12) else BusinessDays.monthRange(month)
    val otherWhole = if (yearly) BusinessDays.monthRange(other - other % 12, 12) else BusinessDays.monthRange(other)
    fun change(now: Double, then: Double): String {
        if (Math.round(now) == Math.round(then)) return t.say("زي بعض", "same")
        val sign = if (now > then) "+" else "-"
        if (then <= 0 || now < 0) return sign + plain(abs(now - then))
        val percent = abs(now - then) / then * 100
        return if (percent < 0.5) t.say("زي بعض", "same") else sign + t.percent(percent)
    }
    AnalysisCard(
        title = t.say("مقارنة", "Compared"),
        hint = if (c != null && c.range.to != whole.to) t.say("${t.period(c.range)}، ونفس الأيام من ${name(other)}", "${t.period(c.range)}, and the same days of ${name(other)}") else null,
        source = c?.let { t.source(DayRange(it.before.from, it.range.to), DataSource.ORDERS, DataSource.EXPENSES) },
        tag = "business_versus"
    ) {
        if (!yearly) {
            MoneySegments(
                options = listOf(
                    Against.BEFORE to t.say("بالشهر اللي قبله", "The month before"),
                    Against.LAST_YEAR to t.say("بنفس الشهر من سنة", "A year earlier")
                ),
                selected = against,
                tagPrefix = "business_against",
                onSelect = { against = it }
            )
        }
        if (c == null) {
            Muted(t.say("مفيش أوردرات مسجلة نقارن بيها ${t.during(otherWhole)}.", "No orders are recorded ${t.during(otherWhole)} to compare with."))
            return@AnalysisCard
        }
        val (emerald, crimson) = semanticEmeraldColor() to semanticCrimsonColor()
        fun row(name: String, good: Boolean, strong: Boolean = false, of: (ProfitReport) -> Double): RowOf {
            val now = of(c.now)
            val then = of(c.then)
            val color = if (!good || Math.round(now) == Math.round(then)) null else if (now > then) emerald else crimson
            return RowOf(name, listOf(CellOf(plain(now), ltr = true), CellOf(plain(then), ltr = true), CellOf(change(now, then), color, ltr = true)), strong)
        }
        NumberTable(
            headers = listOf(name(month), name(other), t.say("الفرق", "Change")),
            rows = listOf(
                row(t.say("الأوردرات", "Orders"), true) { it.orders.toDouble() },
                row(t.say("المحجوز", "Booked"), true) { it.booked },
                row(t.say("اتحصّل منه", "Collected"), true) { it.collected },
                row(t.say("أجور وطباعة", "Team, printing"), false) { it.crew + it.printing },
                row(t.say("الإعلانات", "Ads"), false) { it.ads },
                row(t.say("المصاريف", "Expenses"), false) { it.otherExpenses },
                row(t.say("صافي الربح", "Net profit"), true, strong = true) { it.netProfit }
            ),
            tag = "business_versus_table"
        )
    }
}

@Composable
private fun Ranking(data: Business, t: BusinessWords, range: DayRange) {
    var by by rememberSaveable { mutableStateOf(GroupBy.PACKAGE) }
    val groups = remember(data, range, by) { BusinessInsights.groupProfits(data, range, by) }
    val top = maxOf(1.0, groups.maxOfOrNull { it.profit } ?: 0.0)
    AnalysisCard(
        title = t.say("بتكسب من إيه أكتر؟", "What earns the most?"),
        hint = t.say("الربح هنا بعد المصور والطباعة، وقبل الإعلانات والمصاريف.", "Profit here is after the team and printing, before ads and expenses."),
        source = t.source(range, DataSource.ORDERS),
        tag = "business_ranking"
    ) {
        MoneySegments(
            options = listOf(GroupBy.PACKAGE to t.say("الباكدجات", "Packages"), GroupBy.OCCASION to t.say("المناسبات", "Occasions")),
            selected = by,
            tagPrefix = "business_by",
            onSelect = { by = it }
        )
        if (groups.isEmpty()) Muted(t.say("مفيش أوردرات ليها سعر في الفترة دي.", "No priced orders in this period."))
        Expandable(groups, first = 5) { g ->
            Part(
                name = t.say(g.ar, g.en),
                value = t.profit(g.profit),
                share = maxOf(0.0, g.profit) / top,
                hint = t.say("${t.orders(g.orders)}، متوسط الربح ${t.profit(g.averageProfit)}", "${t.orders(g.orders)}, ${t.profit(g.averageProfit)} on average") +
                    if (g.orders < BusinessInsights.ENOUGH_ORDERS) t.say(". عدد قليل للحكم", ". Too few to judge by") else ""
            )
        }
    }
}

/** What is not written down, and so makes the analysis less exact. */
@Composable
private fun Gaps(data: Business, t: BusinessWords, onTagOrders: () -> Unit) {
    val g = remember(data) { BusinessAdvice.dataGaps(data) }
    val until = g.adsUntil
    val missing = listOfNotNull(
        if (g.withoutPrice > 0) t.say("${t.orders(g.withoutPrice)} من غير سعر: الربح الحقيقي أعلى من اللي ظاهر.", "${t.orders(g.withoutPrice)} without a price: the real profit is higher than shown.") else null,
        if (g.withoutCrew > 0) t.say("${t.orders(g.withoutCrew)} اتصوروا من غير أجر مصور مكتوب: الربح ممكن يكون أقل.", "${t.orders(g.withoutCrew)} already shot with no team cost: the profit may be lower.") else null,
        if (g.withoutBookedDay > 0) t.say("${t.orders(g.withoutBookedDay)} مش معروف اتحجزوا يوم إيه: مش داخلين في أيام الحجز.", "${t.orders(g.withoutBookedDay)} do not say which day they were booked: left out of the booking days.") else null,
        when {
            until == null -> t.say("مفيش تقارير إعلانات مستوردة: أيام الإعلان وتكلفة العميل مش هتتحسب.", "No ads reports yet: ad days and the cost of a client can not be worked out.")
            until < data.today - 14 -> t.say("آخر تقرير إعلانات لحد ${t.day(until)}. استورد الجديد.", "The ads reports stop on ${t.day(until)}. Import the new one.")
            else -> null
        }
    )
    if (missing.isEmpty() && g.withoutSource == 0) return
    AnalysisCard(
        title = t.say("عشان التحليل يبقى أدق", "To make this more exact"),
        source = t.source(BusinessAdvice.lastYear(data), DataSource.ORDERS, DataSource.ADS),
        tag = "business_gaps"
    ) {
        DotLines(missing, t)
        if (g.withoutSource > 0) {
            DotLine {
                Text(
                    t.sentence(t.say("${t.bookings(g.withoutSource)} في آخر 90 يوم مش مكتوب العميل جه منين.", "${t.bookings(g.withoutSource)} in the last 90 days do not say how the client found you.")),
                    style = MaterialTheme.typography.bodyMedium
                )
                LinkButton(t.say("اكتبهم دلوقتي", "Fill them in now"), Modifier.testTag("business_tag_orders"), onTagOrders)
            }
        }
    }
}
