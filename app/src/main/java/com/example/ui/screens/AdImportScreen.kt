@file:OptIn(ExperimentalLayoutApi::class)

package com.example.ui.screens

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BusinessInsights
import com.example.data.BusinessWords
import com.example.data.DayRange
import com.example.data.StudioExpense
import com.example.importing.AdColumn
import com.example.importing.AdImportCheck
import com.example.importing.AdImportController
import com.example.importing.AdImportState
import com.example.importing.AdReportReader
import com.example.ui.components.ChoiceChip
import com.example.ui.components.DropdownField
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.MoneyFontFamily

/**
 * Brings in a campaigns report from Ads Manager: choose the file, check what was read, then save.
 * Takes the whole page while it is open and returns true.
 */
@Composable
internal fun AdImportScreen(
    controller: AdImportController,
    expenses: List<StudioExpense>,
    t: BusinessWords,
    isTabActiveProvider: () -> Boolean,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
): Boolean {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) controller.pick(context, uri) }
    if (!state.open) return false
    BackHandler(enabled = isTabActiveProvider()) { controller.close() }
    val check = remember(state.sheet, state.columns, state.choosing, state.rateText, state.sameAds, expenses, t) {
        AdImportCheck.of(state, expenses, t.currency, t.today)
    }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SubScreenTopBar(title = t.say("استيراد تقرير الحملات", "Import a campaigns report"), onBack = controller::close)
        if (state.fileName.isNotEmpty()) Muted(state.fileName)
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { MoneyCard { Text(t.say(it.ar, it.en), color = semanticCrimsonColor()) } }
        if (check == null) ExportSteps(t) else CheckedReport(state, check, controller, t)
        BigButton(
            text = if (state.sheet == null) t.say("اختار الملف", "Choose the file") else t.say("اختار ملف تاني", "Choose another file"),
            icon = Icons.Outlined.UploadFile,
            main = state.sheet == null,
            enabled = !state.busy,
            tag = "import_file"
        ) {
            runCatching { picker.launch(EXCEL_TYPES) }.onFailure { onFeedback(t.say("مفيش برنامج ملفات على الموبايل", "There is no files app on this phone")) }
        }
        Muted(t.say("الملف بيتقرا على موبايلك بس ومش بيتبعت لأي حد.", "The file is read on this phone only and is not sent to anyone."))
    }
    return true
}

@Composable
private fun CheckedReport(state: AdImportState, check: AdImportCheck, controller: AdImportController, t: BusinessWords) {
    val report = check.report
    if (report.problems.isNotEmpty()) {
        AnalysisCard(title = t.say("الملف محتاج تعديل قبل ما يتسجل", "The file needs a fix before it can be saved"), tag = "import_problems") {
            Expandable(report.problems, first = 4) { Text(AdReportReader.problemText(it, t), style = MaterialTheme.typography.bodyMedium) }
        }
    }
    if (check.showColumns) Columns(state, check, controller, t)
    if (!check.good) return
    if (check.foreign || check.written.isEmpty()) Currency(state, check, controller, t)
    if (check.rate > 0) Preview(state, check, controller, t)

    if (check.typed.isNotEmpty()) {
        AnalysisCard(
            title = t.say(
                "في إعلانات متسجلة بإيدك في نفس الشهور: ${t.money(check.typed.sumOf { it.amount })}",
                "You already wrote down ${t.money(check.typed.sumOf { it.amount })} of ads in these months"
            ),
            hint = t.say("هي نفس الحملات دي؟ محتاج أعرف عشان الصرف مايتحسبش مرتين.", "Are they the same campaigns? I need to know so the cost is not counted twice."),
            tag = "import_same_ads"
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(t.say("أيوه، نفس الإعلانات", "Yes, the same ads"), state.sameAds == true, { controller.setSameAds(true) }, Modifier.testTag("same_ads_yes"))
                ChoiceChip(t.say("لأ، إعلانات تانية", "No, other ads"), state.sameAds == false, { controller.setSameAds(false) }, Modifier.testTag("same_ads_no"))
            }
            when (state.sameAds) {
                true -> Muted(t.say("المصاريف هتفضل زي ما كتبتها، والتقرير هيتستخدم في التحليل بس.", "The expenses stay as you wrote them, and the report is used for the analysis only."))
                false -> Muted(t.say("صرف التقرير هيتضاف على اللي كتبته.", "The report's cost is added to what you wrote."))
                null -> Unit
            }
        }
    }
    val plan = check.plan ?: return
    if (plan.conflicts.isNotEmpty()) {
        AnalysisCard(
            title = t.say("مش هتتسجل: ${t.list(plan.conflicts.map { "«$it»" })}", "Will not be saved: ${t.list(plan.conflicts.map { "\"$it\"" })}"),
            hint = t.say(
                "ليها تقرير أقدم مشترك معاه في كام يوم، ومش هعرف أفصلهم. صدّر الشهر كله من أوله، وهياخد مكان القديم.",
                "An older report shares some of the same days and they can not be told apart. Export the whole month from its first day, and it will replace the old one."
            ),
            tag = "import_conflicts"
        ) {}
    }
    val studioTheme = LocalStudioTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = { controller.confirm(plan.records) },
            enabled = check.ready && !state.busy,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent),
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("import_save")
        ) { Text(t.say("سجّل (${plan.records.size})", "Save (${plan.records.size})"), fontWeight = FontWeight.Bold) }
        if (plan.updated > 0) {
            Muted(t.say("${plan.updated} منهم متسجل قبل كده وهيتحدّث، مش هيتكرر.", "${plan.updated} of them are already there and will be updated, not repeated."))
        }
    }
}

@Composable
private fun Columns(state: AdImportState, check: AdImportCheck, controller: AdImportController, t: BusinessWords) {
    val headers = state.sheet?.headers.orEmpty().mapIndexedNotNull { i, h -> if (h.isBlank()) null else i to h }
    AnalysisCard(
        title = t.say("الأعمدة", "Columns"),
        hint = if (check.noMessages) {
            t.say(
                "مش لاقي عمود الرسايل. اختاره لو موجود، أو كمّل من غيره: هيتحسب الصرف بس، من غير تكلفة الرسالة وأحسن الأيام.",
                "The messages column was not found. Choose it if it is there, or go on without it: only the spending will count, with no cost per message or best days."
            )
        } else {
            null
        },
        tag = "import_columns"
    ) {
        listOf(
            AdColumn.CAMPAIGN to t.say("اسم الحملة", "Campaign name"),
            AdColumn.SPEND to t.say("المبلغ اللي اتصرف", "Amount spent"),
            AdColumn.DAY to t.say("اليوم", "Day"),
            AdColumn.MESSAGES to t.say("الرسايل (محادثات بدأت)", "Messages (conversations started)"),
            AdColumn.HOUR to t.say("الساعة", "Time of day"),
            AdColumn.BUDGET to t.say("الميزانية", "Budget")
        ).forEach { (column, name) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Muted(name)
                DropdownField(
                    empty = t.say("مش موجود في الملف", "Not in the file"),
                    options = headers,
                    selected = state.columns[column],
                    tag = "column_${column.name}",
                    onSelect = { controller.choose(column, it) }
                )
            }
        }
    }
}

@Composable
private fun Currency(state: AdImportState, check: AdImportCheck, controller: AdImportController, t: BusinessWords) {
    AnalysisCard(
        title = if (check.foreign) t.say("التقرير بعملة ${check.written}", "The report is in ${check.written}")
        else t.say("التقرير مش كاتب عملته، فهحسبه ${t.currency}", "The report does not say its currency, so I read it as ${t.currency}"),
        tag = "import_currency"
    ) {
        Text(
            if (check.foreign) t.say("1 ${check.written} بكام ${t.currency}؟", "1 ${check.written} is how many ${t.currency}?")
            else t.say("لو بعملة تانية، اكتب الواحد منها بكام ${t.currency}", "If it is another currency, write what one of it is in ${t.currency}"),
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = state.rateText,
            onValueChange = controller::setRate,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("import_rate")
        )
        if (check.foreign) Muted(t.say("اكتب السعر اللي اتخصم منك فعلاً في الفترة دي.", "Write the rate you were really charged in this period."))
    }
}

@Composable
private fun Preview(state: AdImportState, check: AdImportCheck, controller: AdImportController, t: BusinessWords) {
    val report = check.report
    val each = BusinessInsights.costPerMessage(report.records.filter { it.messages != null }.sumOf { it.spend }, report.messages)
    AnalysisCard(
        title = t.say("اللي اتقرا من الملف", "What the file says"),
        hint = t.sentence(t.period(DayRange(AdReportReader.isoDay(report.from), AdReportReader.isoDay(report.to)))),
        tag = "import_preview"
    ) {
        Figures(
            listOf(
                FigureOf(t.say("الصرف", "Spent"), t.money(report.spend)),
                FigureOf(
                    t.say("الرسايل", "Messages"),
                    report.messages?.let(::plain) ?: t.say("مش في الملف", "Not in the file"),
                    each?.let { t.say("الواحدة بـ ${t.money(it)}", "${t.money(it)} each") }
                )
            )
        )
        Expandable(report.records, first = 4) { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(r.campaign, style = MaterialTheme.typography.bodyMedium)
                    Muted(t.month(r.month))
                }
                Text(t.money(r.spend), fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        if (!report.byDay) {
            Muted(
                t.say(
                    "التقرير ده مش مقسوم بالأيام، فمش هيقول أحسن يوم للإعلان. لو عايز كده صدّره تاني ومعاه Breakdown بالأيام.",
                    "This report is not split by day, so it can not say which day is best. For that, export it again with a breakdown by day."
                )
            )
        }
        if (!state.choosing && !check.noMessages) LinkButton(t.say("راجع الأعمدة", "Check the columns"), onClick = controller::checkColumns)
    }
}

@Composable
private fun ExportSteps(t: BusinessWords) {
    AnalysisCard(title = t.say("إزاي تطلع التقرير من Ads Manager", "How to get the report from Ads Manager"), tag = "import_steps") {
        listOf(
            t.say("افتح Ads Manager من الكمبيوتر، على تبويب الحملات (Campaigns)، واختار الفترة.", "Open Ads Manager on a computer, on the Campaigns tab, and choose the dates."),
            t.say("من Breakdown اختار By time وبعدين Day، عشان نعرف أحسن الأيام.", "Under Breakdown choose By time, then Day, so the best days can be found."),
            t.say("من Columns اختار Customize columns، وضيف Messaging conversations started وBudget.", "Under Columns choose Customize columns, and add Messaging conversations started and Budget."),
            t.say("دوس Export، واختار \u200E.csv أو \u200E.xlsx، وابعت الملف لموبايلك.", "Press Export, choose .csv or .xlsx, and send the file to your phone.")
        ).forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${i + 1}", fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, color = linkColor())
                Text(step, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
        Muted(t.say("عشان أحسن ساعات اليوم: صدّر ملف تاني، ومن Breakdown اختار Time of day بدل Day.", "For the best time of day, export a second file with Time of day under Breakdown instead of Day."))
    }
}
