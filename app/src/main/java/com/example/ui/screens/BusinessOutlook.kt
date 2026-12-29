@file:OptIn(ExperimentalLayoutApi::class)

package com.example.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.Answer
import com.example.data.Business
import com.example.data.BusinessAdvisor
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.BusinessQuestions
import com.example.data.BusinessWords
import com.example.data.Confidence
import com.example.data.DataSource
import com.example.data.DayRange
import com.example.data.Forecast
import com.example.data.ForecastMethod
import com.example.data.SeasonKind
import com.example.ui.components.ChoiceChip
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.components.semanticIndigoColor
import com.example.ui.theme.LocalStudioTheme

/** What next month will probably bring, how close the same guess was before, and the busy seasons. */
@Composable
internal fun ForecastTab(data: Business, t: BusinessWords) {
    val f = remember(data) { BusinessInsights.forecastNextMonth(data) }
    val advisor = remember(data, t) { BusinessAdvisor(data, t) }
    val answer = remember(advisor) { advisor.forecast() }
    if (f == null) {
        AnswerCard(answer, t)
    } else {
        NextMonth(f, t, answer)
        PastGuesses(f, t)
    }
    Seasons(data, t, advisor)
}

@Composable
private fun NextMonth(f: Forecast, t: BusinessWords, answer: Answer) {
    fun between(low: String, high: String) = if (low == high) low else t.say("من $low لـ $high", "$low to $high")
    val track = MaterialTheme.colorScheme.surfaceVariant
    val expected = plannedColor().copy(alpha = 0.45f).compositeOver(track)
    val real = realColor()
    val ink = MaterialTheme.colorScheme.onSurface
    MoneyCard(modifier = Modifier.testTag("forecast_next")) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Muted(t.say("المتوقع في ${t.month(f.month)}", "Expected in ${t.month(f.month)}"), Modifier.weight(1f))
            StatePill(
                t.confidence(f.confidence),
                when (f.confidence) {
                    Confidence.HIGH -> semanticEmeraldColor()
                    Confidence.MEDIUM -> semanticIndigoColor()
                    Confidence.LOW -> semanticAmberColor()
                }
            )
        }
        Text(t.ordersBetween(f.low, f.high), fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
        val size = maxOf(f.high, f.averageOrders, f.bookedOrders.toDouble(), 1.0) * 1.08
        Box(
            Modifier.fillMaxWidth().height(24.dp).drawBehind {
                val top = 4.dp.toPx()
                val tall = 16.dp.toPx()
                val round = CornerRadius(4.dp.toPx())
                // Orders grow from the side people start reading.
                fun bar(from: Double, to: Double, color: Color, atLeast: Float) {
                    val start = (from / size).toFloat() * this.size.width
                    val wide = maxOf(atLeast, ((to - from) / size).toFloat() * this.size.width)
                    val x = if (layoutDirection == LayoutDirection.Rtl) this.size.width - start - wide else start
                    drawRoundRect(color, Offset(x, top), Size(wide, tall), round)
                }
                bar(0.0, size, track, 0f)
                bar(f.low, f.high, expected, 4.dp.toPx())
                if (f.bookedOrders > 0) bar(0.0, f.bookedOrders.toDouble(), real, 0f)
                val usual = (f.averageOrders / size).toFloat() * this.size.width
                val x = if (layoutDirection == LayoutDirection.Rtl) this.size.width - usual else usual
                drawRect(ink, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), this.size.height))
            }
        )
        ChartKey(
            KeyItem(real, t.say("محجوز فعلاً", "Already booked"), "${f.bookedOrders}"),
            KeyItem(expected, t.say("المتوقع", "Expected"), between("${Math.round(f.low)}", "${Math.round(f.high)}")),
            KeyItem(ink, t.say("الشهر العادي", "A usual month"), "${Math.round(f.averageOrders)}")
        )
        Fact(t.say("الإيرادات", "Revenue"), between(t.money(f.revenueLow), t.money(f.revenueHigh)))
        Fact(t.say("صافي الربح", "Net profit"), between(t.profit(f.profitLow), t.profit(f.profitHigh)), bad = f.profit < 0)
        Fact(t.say("محجوز فعلاً", "Already booked"), t.money(f.bookedValue))
        Text(t.decline(f.decline, f.averageOrders), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        Muted(
            (if (f.method == ForecastMethod.PACE) {
                t.say(
                    "الحساب: المحجوز دلوقتي، وفوقه اللي بيتحجز عادةً في الوقت ده، من ${f.basedOn} شهور فاتت.",
                    "How: what is booked now, plus what usually still gets booked at this point, from ${f.basedOn} past months."
                )
            } else {
                t.say("الحساب: متوسط ${f.basedOn} شهور فاتت مع الموسم.", "How: the average of ${f.basedOn} past months, with the season.")
            }) + " " + t.say("مصاريف الشهر محسوبة ${t.money(f.monthlyExpenses)} زي المعتاد.", "Monthly expenses are taken as the usual ${t.money(f.monthlyExpenses)}.")
        )
        SourceLine(answer.source)
    }
}

/** The same way of guessing, tried on months whose truth is known. */
@Composable
private fun PastGuesses(f: Forecast, t: BusinessWords) {
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val title = t.say("التوقع ضد اللي حصل", "Forecast against what happened")
    if (f.tests.isEmpty()) {
        AnalysisCard(title = title, tag = "forecast_tests") {
            Muted(t.say("لسه مفيش شهور كفاية أجرب التوقع عليها، فخد الرقم اللي فوق كتقدير مبدئي.", "There are not enough past months to try the forecast on yet, so take the number above as a first estimate."))
        }
        return
    }
    val chosen = f.tests.find { it.month == selected }
    val (planned, real) = plannedColor() to realColor()
    val error = f.error
    AnalysisCard(
        title = title,
        hint = if (error == null) t.say("نفس الحساب على شهور فاتت.", "The same way tried on past months.")
        else t.say("نفس الحساب على ${f.tests.size} شهور فاتت: الفرق ${t.percent(error * 100)} في المتوسط.", "The same way on ${f.tests.size} past months: ${t.percent(error * 100)} off on average."),
        source = t.source(DayRange(BusinessDays.monthRange(f.tests.first().month).from, BusinessDays.monthRange(f.tests.last().month).to), DataSource.ORDERS),
        tag = "forecast_tests"
    ) {
        ChartKey(
            KeyItem(
                planned,
                if (chosen != null) t.say("توقع ${t.monthName(chosen.month % 12)}", "Forecast for ${t.monthName(chosen.month % 12)}") else t.say("التوقع", "Forecast"),
                chosen?.let { "${Math.round(it.expected)}" }
            ),
            KeyItem(real, t.say("اللي حصل", "What happened"), chosen?.let { "${it.actual}" })
        )
        ColumnChart(
            columns = f.tests.map {
                ColumnOf(
                    it.month,
                    shortMonth(it.month, t),
                    t.say("${t.month(it.month)}: توقع ${Math.round(it.expected)}، وحصل ${it.actual}", "${t.month(it.month)}: forecast ${Math.round(it.expected)}, happened ${it.actual}"),
                    it.expected to planned, it.actual.toDouble() to real
                )
            },
            selected = selected,
            onSelect = { selected = it },
            tick = t::number,
            height = 92.dp,
            tag = "guess"
        )
    }
}

@Composable
private fun Seasons(data: Business, t: BusinessWords, advisor: BusinessAdvisor) {
    var kind by rememberSaveable { mutableStateOf(SeasonKind.ALL) }
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    val report = remember(data, kind) { BusinessInsights.seasonReport(data, kind) }
    val answer = remember(advisor, kind) { advisor.season(kind) }
    val shown = selected ?: (BusinessDays.monthOfDay(data.today) % 12)
    AnalysisCard(title = t.say("مواسم الشغل", "Busy seasons"), source = answer.source, tag = "forecast_seasons") {
        MoneySegments(
            options = listOf(
                SeasonKind.ALL to t.say("الكل", "All"),
                SeasonKind.WEDDING to t.say("الأفراح", "Weddings"),
                SeasonKind.ENGAGEMENT to t.say("الخطوبة", "Engagements")
            ),
            selected = kind,
            tagPrefix = "season",
            onSelect = { kind = it }
        )
        Text(t.sentence(answer.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
        if (report != null) {
            val busy = realColor()
            val other = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f).compositeOver(MaterialTheme.colorScheme.surfaceVariant)
            ChartKey(KeyItem(busy, t.say("موسم واضح", "Clearly busy")), KeyItem(other, t.say("باقي الشهور", "Other months")))
            ColumnChart(
                columns = report.index.mapIndexed { m, value ->
                    ColumnOf(
                        m,
                        shortMonth(m, t),
                        t.say("${t.monthName(m)}: ${t.percent(value * 100)} من الشهر العادي", "${t.monthName(m)}: ${t.percent(value * 100)} of a usual month"),
                        value * 100 to if (m in report.high) busy else other
                    )
                },
                selected = shown,
                onSelect = { selected = it },
                tick = t::percent,
                height = 92.dp,
                tag = "season_month"
            )
            Muted(
                t.say(
                    "${t.monthName(shown)} بيجيله ${t.percent(report.index[shown] * 100)} من شغل الشهر العادي (100%).",
                    "${t.monthName(shown)} gets ${t.percent(report.index[shown] * 100)} of the work of a usual month (100%)."
                )
            )
        }
        DotLines(answer.lines, t)
    }
}

@Composable
private fun AnswerCard(answer: Answer, t: BusinessWords, question: String? = null) {
    MoneyCard(modifier = Modifier.testTag("advisor_answer")) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (question != null) Muted(question)
            Text(t.sentence(answer.title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        DotLines(answer.lines, t)
        if (answer.source.isNotEmpty()) SourceLine(answer.source)
    }
}

/** Questions answered from the studio's own numbers, with the reasons, the period and the source. */
@Composable
internal fun AdvisorTab(data: Business, t: BusinessWords) {
    var asked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var text by rememberSaveable { mutableStateOf("") }
    val advisor = remember(data, t) { BusinessAdvisor(data, t) }
    val focus = LocalFocusManager.current
    val studioTheme = LocalStudioTheme.current
    fun ask(question: String) {
        val clean = question.trim()
        if (clean.isEmpty()) return
        asked = (listOf(clean) + (asked - clean)).take(20)
        text = ""
        focus.clearFocus()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(200) },
            placeholder = { Text(t.say("اسأل عن أرقام الاستوديو", "Ask about the studio's numbers")) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { ask(text) }),
            modifier = Modifier.weight(1f).testTag("advisor_input")
        )
        FilledIconButton(
            onClick = { ask(text) },
            enabled = text.isNotBlank(),
            shape = RoundedCornerShape(16.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent),
            modifier = Modifier.size(52.dp).testTag("advisor_send")
        ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = t.say("اسأل", "Ask"), modifier = Modifier.size(20.dp)) }
    }
    val questions: @Composable () -> Unit = {
        BusinessQuestions.ALL.forEach { q -> ChoiceChip(t.say(q.ar, q.en), selected = false, onClick = { ask(t.say(q.ar, q.en)) }) }
    }
    if (asked.isEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { questions() }
    } else {
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { questions() }
    }
    asked.forEach { question ->
        key(question) { AnswerCard(remember(advisor, question) { advisor.answer(question) }, t, question) }
    }
    Muted(
        t.say(
            "الإجابات بتتحسب على موبايلك من أرقام الاستوديو، ومفيش بيانات عملاء بتتبعت لأي خدمة برّه.",
            "Answers are worked out on this phone from the studio's numbers. No client details are sent to any outside service."
        )
    )
}
