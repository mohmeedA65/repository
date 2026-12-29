package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Booking
import com.example.data.StudioExpense
import com.example.importing.BookingExcelFiles
import com.example.importing.BookingImportController
import com.example.importing.DateOrder
import com.example.importing.ImportDraft
import com.example.importing.ImportField
import com.example.importing.ImportState
import com.example.importing.ImportTable
import com.example.importing.ImportText
import com.example.importing.PlannedRow
import com.example.importing.RowAction
import com.example.importing.RowState
import com.example.importing.label
import com.example.importing.shareExcelFile
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.components.StudioDesignTokens
import com.example.ui.components.StudioEmptyStateCard
import com.example.ui.components.StudioInlineStatusBanner
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticCrimsonColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.tr
import com.example.ui.theme.LocalStudioTheme
import kotlinx.coroutines.launch

internal val EXCEL_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "text/csv", "text/comma-separated-values", "application/csv", "text/tab-separated-values", "text/plain",
    // Some file managers don't know what an .xlsx is.
    "application/octet-stream", "application/zip"
)

@Composable
private fun ImportText.shown(): String = tr(ar, en)

@Composable
internal fun ExcelImportSubScreen(
    controller: BookingImportController,
    bookings: List<Booking>,
    expenses: List<StudioExpense>,
    currency: String,
    isTabActiveProvider: () -> Boolean,
    onFeedback: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by controller.state.collectAsState()
    var askToLeave by rememberSaveable { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) controller.open(context, uri)
    }
    val pick = {
        runCatching { picker.launch(EXCEL_TYPES) }
            .onFailure { onFeedback(AppLocalization.tr("مفيش برنامج ملفات على الموبايل", "There is no files app on this phone")) }
        Unit
    }
    val leave = {
        when (state) {
            is ImportState.Checking -> askToLeave = true
            else -> {
                controller.close()
                onBack()
            }
        }
    }
    fun share(prefix: String, build: () -> ByteArray) {
        if (sharing) return
        sharing = true
        scope.launch {
            val ok = shareExcelFile(context, prefix, build)
            sharing = false
            if (!ok) onFeedback(AppLocalization.tr("ماقدرناش نعمل الملف، جرّب تاني", "The file couldn't be made, try again"))
        }
    }
    BackHandler(enabled = state is ImportState.Checking && isTabActiveProvider(), onBack = leave)

    when (val s = state) {
        is ImportState.Checking -> CheckingList(
            state = s, currency = currency, controller = controller, onBack = leave,
            onReport = { share("import_check") { BookingExcelFiles.problems(s.draft.plan) } }, modifier = modifier
        )
        else -> LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SubScreenTopBar(title = tr("استيراد وتصدير Excel", "Excel import and export"), onBack = leave) }
            when (s) {
                is ImportState.Reading -> item {
                    BusyCard(tr("بنقرا الملف وبنقارنه بالأوردرات الموجودة", "Reading the file and comparing it with your orders"), s.fileName)
                }
                is ImportState.Saving -> item { SavingCard(s) }
                is ImportState.Finished -> item {
                    FinishedCard(
                        s,
                        onReport = { share("import_check") { BookingExcelFiles.problems(s.draft.plan) } },
                        onDone = { controller.close(); onBack() }
                    )
                }
                else -> {
                    if (s is ImportState.Failed) item {
                        StudioInlineStatusBanner(Icons.Outlined.ErrorOutline, s.text.shown(), semanticCrimsonColor())
                    }
                    item { StartCard(onPick = pick) }
                    item {
                        ExportCard(count = bookings.size, busy = sharing) {
                            share("farouk_studio_orders") { BookingExcelFiles.export(bookings, expenses) }
                        }
                    }
                }
            }
        }
    }

    if (askToLeave) AlertDialog(
        onDismissRequest = { askToLeave = false },
        title = { Text(tr("تلغي الاستيراد؟", "Cancel the import?")) },
        text = { Text(tr("مفيش أي أوردر اتحفظ لسه. الملف بتاعك مش هيتغير.", "No order has been saved yet. Your file stays as it is.")) },
        confirmButton = {
            TextButton(onClick = { askToLeave = false; controller.close() }, modifier = Modifier.testTag("import_cancel_confirm")) {
                Text(tr("إلغاء الاستيراد", "Cancel import"), color = semanticCrimsonColor())
            }
        },
        dismissButton = { TextButton(onClick = { askToLeave = false }) { Text(tr("كمّل المراجعة", "Keep checking")) } }
    )
}

@Composable
private fun PlainCard(modifier: Modifier = Modifier, border: Color? = null, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(StudioDesignTokens.CardRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, border ?: MaterialTheme.colorScheme.outline.copy(alpha = StudioDesignTokens.CardBorderAlpha)),
        content = content
    )
}

@Composable
private fun StartCard(onPick: () -> Unit) {
    StudioEmptyStateCard(
        icon = Icons.Outlined.FileUpload,
        title = tr("هات الأوردرات من ملف Excel", "Bring orders in from an Excel file"),
        subtitle = tr(
            "اختار ملف xlsx أو csv. هتشوف كل الصفوف الأول: السليم والناقص والمكرر واللي فيه خطأ، ومفيش حاجة بتتحفظ غير لما توافق.",
            "Choose an xlsx or csv file. You see every row first: ready, incomplete, duplicate or wrong, and nothing is saved until you agree."
        ),
        actionContent = {
            Button(
                onClick = onPick,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(LocalStudioTheme.current.accent, LocalStudioTheme.current.onAccent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import_pick_file")
            ) { Text(tr("اختار الملف", "Choose the file"), fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
private fun ExportCard(count: Int, busy: Boolean, onExport: () -> Unit) {
    PlainCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr("نزّل نسخة Excel من شغلك", "Get an Excel copy of your work"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                tr(
                    "كل الأوردرات والمصروفات في ملف واحد، بأرقام التليفونات والتواريخ مظبوطة. تقدر تحفظه كنسخة احتياطية وتستورده تاني.",
                    "All orders and expenses in one file, with phones and dates intact. Keep it as a backup and import it again if needed."
                ),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onExport, enabled = !busy && count > 0, shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("excel_export_all")
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    if (count > 0) tr("تنزيل $count أوردر", "Download $count orders") else tr("مفيش أوردرات لسه", "No orders yet"),
                    modifier = Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BusyCard(title: String, detail: String) {
    PlainCard {
        Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(color = LocalStudioTheme.current.accent)
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SavingCard(s: ImportState.Saving) {
    PlainCard {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("بنحفظ ${s.total} أوردر", "Saving ${s.total} orders"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (s.saved == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { s.saved / s.total.toFloat() }, modifier = Modifier.fillMaxWidth())
            Text(
                if (s.waitingForInternet) tr(
                    "النت بطيء أو فاصل. الأوردرات محفوظة على الموبايل وهتترفع لوحدها أول ما النت يرجع، ما تستوردش الملف تاني.",
                    "The internet is slow or off. The orders are kept on this phone and go up by themselves when it is back; don't import the file again."
                ) else tr("ما تقفلش التطبيق لحد ما يخلص", "Keep the app open until it finishes"),
                style = MaterialTheme.typography.bodySmall,
                color = if (s.waitingForInternet) semanticAmberColor() else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FinishedCard(s: ImportState.Finished, onReport: () -> Unit, onDone: () -> Unit) {
    PlainCard(Modifier.testTag("import_finished")) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = semanticEmeraldColor())
                Text(tr("الاستيراد خلص", "The import is done"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            CountLine(tr("اتضاف", "Added"), s.added)
            CountLine(tr("اتعدّل", "Updated"), s.updated)
            CountLine(tr("ما اتاخدش", "Left out"), s.skipped)
            if (s.skipped > 0) OutlinedButton(onClick = onReport, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(tr("تقرير الصفوف اللي ما اتاخدتش", "Report of the rows left out"))
            }
            Button(
                onClick = onDone, shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(LocalStudioTheme.current.accent, LocalStudioTheme.current.onAccent),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("import_done")
            ) { Text(tr("تمام", "Done"), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun CountLine(label: String, count: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(tr("$count أوردر", "$count"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun stateColor(state: RowState): Color = when (state) {
    RowState.READY -> semanticEmeraldColor()
    RowState.REVIEW, RowState.DUPLICATE -> semanticAmberColor()
    RowState.ERROR -> semanticCrimsonColor()
    RowState.SAME, RowState.NOT_ORDER -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun CheckingList(
    state: ImportState.Checking,
    currency: String,
    controller: BookingImportController,
    onBack: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier
) {
    val draft = state.draft
    var filter by rememberSaveable { mutableStateOf<RowState?>(null) }
    var askToSave by rememberSaveable { mutableStateOf(false) }
    val rows = remember(draft.plan, filter) { draft.plan.rows.filter { filter == null || it.state == filter } }
    val chosen = remember(draft) { draft.adding to draft.updating }
    val total = chosen.first + chosen.second

    Column(modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).testTag("import_rows"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "top") { SubScreenTopBar(title = tr("راجع قبل الحفظ", "Check before saving"), onBack = onBack) }
            item(key = "file") {
                Text(
                    tr("${draft.plan.rows.size} صف في ملف \u2068${draft.fileName}\u2069", "${draft.plan.rows.size} rows in \u2068${draft.fileName}\u2069"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            state.error?.let { item(key = "error") { StudioInlineStatusBanner(Icons.Outlined.ErrorOutline, it.shown(), semanticCrimsonColor()) } }
            if (draft.changedMeanwhile) item(key = "changed") {
                StudioInlineStatusBanner(
                    Icons.Outlined.Info,
                    tr("في أوردرات اتغيرت في التطبيق وانت بتراجع. بصّ على القايمة تاني وبعدين احفظ.", "Orders changed in the app while you were checking. Look at the list again, then save."),
                    semanticAmberColor()
                )
            }
            if (draft.plan.ambiguousDates > 0) item(key = "dates") { DateOrderCard(draft, enabled = !state.busy, onChoose = controller::chooseDateOrder) }
            items(draft.tables, key = { "table_${it.id}" }) { table ->
                ColumnsCard(table, enabled = !state.busy) { column, field -> controller.mapColumn(table.id, column, field) }
            }
            if (draft.plan.rows.any { it.photographerEmail != null }) item(key = "team") {
                TeamSwitch(draft.sendToTeam, enabled = !state.busy, onChange = controller::setSendToTeam)
            }
            if (draft.plan.rows.isEmpty()) item(key = "empty") {
                StudioInlineStatusBanner(
                    Icons.Outlined.Info,
                    tr("ماعرفناش عمود اسم العميل. افتح «الأعمدة» واختار كل عمود فيه إيه.", "The client name column wasn't recognised. Open “Columns” and pick what each one holds."),
                    semanticAmberColor()
                )
            } else {
                item(key = "filters") { StateFilters(draft, filter) { filter = it } }
                filter?.let { f -> item(key = "bulk") { BulkActions(f, enabled = !state.busy) { controller.chooseAll(f, it) } } }
                items(rows, key = { it.key }) { row ->
                    RowCard(row, draft.actionOf(row), currency, enabled = !state.busy) { controller.choose(row, it) }
                }
                if (draft.plan.rows.any { it.state != RowState.READY && it.state != RowState.SAME }) item(key = "report") {
                    TextButton(onClick = onReport, modifier = Modifier.fillMaxWidth().testTag("import_report")) {
                        Text(tr("نزّل تقرير الأخطاء والمكرر Excel", "Download the errors and duplicates as Excel"))
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onBack, shape = RoundedCornerShape(16.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(tr("إلغاء", "Cancel")) }
                Button(
                    onClick = { askToSave = true }, enabled = total > 0 && !state.busy, shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(LocalStudioTheme.current.accent, LocalStudioTheme.current.onAccent),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("import_save")
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalStudioTheme.current.onAccent)
                    else Text(if (total > 0) tr("احفظ $total أوردر", "Save $total orders") else tr("مفيش صفوف متاختارة", "No rows chosen"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (askToSave) AlertDialog(
        onDismissRequest = { askToSave = false },
        title = { Text(tr("نحفظ الأوردرات دي؟", "Save these orders?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CountLine(tr("هيتضاف", "To add"), chosen.first)
                CountLine(tr("هيتعدّل", "To update"), chosen.second)
                CountLine(tr("مش هيتاخد", "Left out"), draft.plan.rows.size - total)
            }
        },
        confirmButton = {
            TextButton(onClick = { askToSave = false; controller.confirm() }, modifier = Modifier.testTag("import_save_confirm")) { Text(tr("احفظ", "Save"), fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { askToSave = false }) { Text(tr("رجوع", "Back")) } }
    )
}

@Composable
private fun DateOrderCard(draft: ImportDraft, enabled: Boolean, onChoose: (DateOrder) -> Unit) {
    val order = draft.plan.dateOrder
    PlainCard(border = if (order == null) semanticAmberColor() else null) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr("التاريخ في الملف مكتوب إزاي؟", "How are dates written in the file?"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                when {
                    draft.plan.dateOrderFromFile && draft.chosenDateOrder == null ->
                        tr("باقي تواريخ الملف بتقول إن الترتيب كده. غيّره لو مش صح.", "The other dates in the file show this order. Change it if it's wrong.")
                    else -> tr("${draft.plan.ambiguousDates} تاريخ زي 04/05/2027 ممكن يتقري بطريقتين.", "${draft.plan.ambiguousDates} dates like 04/05/2027 can be read two ways.")
                },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(tr("يوم ثم شهر", "Day then month"), order == DateOrder.DAY_FIRST, enabled, "import_day_first") { onChoose(DateOrder.DAY_FIRST) }
                Choice(tr("شهر ثم يوم", "Month then day"), order == DateOrder.MONTH_FIRST, enabled, "import_month_first") { onChoose(DateOrder.MONTH_FIRST) }
            }
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, enabled: Boolean, tag: String, onClick: () -> Unit) {
    val theme = LocalStudioTheme.current
    FilterChip(
        selected = selected, onClick = onClick, enabled = enabled,
        label = { Text(text, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = theme.accent, selectedLabelColor = theme.onAccent),
        shape = RoundedCornerShape(12.dp), modifier = Modifier.testTag(tag)
    )
}

@Composable
private fun ColumnsCard(table: ImportTable, enabled: Boolean, onMap: (Int, ImportField) -> Unit) {
    var open by rememberSaveable(table.id) { mutableStateOf(!table.looksLikeOrders && table.columns.any { it.field == ImportField.PHONE }) }
    val toNotes = table.columns.count { it.field == ImportField.EXTRA_TO_NOTES }
    PlainCard {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.testTag("import_columns").padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("الأعمدة في «${table.sheet}»", "Columns in “${table.sheet}”"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            !table.looksLikeOrders -> tr("مش باين إنه جدول أوردرات، ومش هيتاخد", "Doesn't look like orders, so it's left out")
                            toNotes > 0 -> tr("${table.rows.size} صف، و$toNotes عمود هيتكتبوا في الملاحظات", "${table.rows.size} rows; $toNotes columns go to notes")
                            else -> tr("${table.rows.size} صف، وكل الأعمدة معروفة", "${table.rows.size} rows, every column recognised")
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = if (open) tr("إخفاء", "Hide") else tr("عرض", "Show"))
            }
            if (open) table.columns.forEach { column ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(column.header.ifBlank { tr("عمود من غير عنوان", "Column without a heading") }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (column.sample.isNotBlank()) Text(column.sample, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box {
                        TextButton(onClick = { menu = true }, enabled = enabled, modifier = Modifier.testTag("import_map_${column.index}")) {
                            Text(column.field.label.shown(), fontWeight = FontWeight.Bold)
                            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            ImportField.entries.forEach { field ->
                                DropdownMenuItem(text = { Text(field.label.shown()) }, onClick = { menu = false; if (field != column.field) onMap(column.index, field) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamSwitch(on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    PlainCard {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(tr("ابعت الأوردرات للمصورين", "Send the orders to the photographers"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    tr("لو قفلتها، اسم المصور هيتكتب في الأوردر بس ومش هيوصله حاجة.", "When off, the photographer's name is only written on the order and nothing reaches them."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = on, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.testTag("import_send_team"))
        }
    }
}

@Composable
private fun StateFilters(draft: ImportDraft, selected: RowState?, onSelect: (RowState?) -> Unit) {
    val counts = remember(draft.plan) { RowState.entries.map { it to draft.plan.count(it) }.filter { it.second > 0 } }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Choice(tr("الكل ${draft.plan.rows.size}", "All ${draft.plan.rows.size}"), selected == null, true, "import_filter_all") { onSelect(null) } }
        items(counts) { (state, count) ->
            Choice("${state.label().shown()} $count", selected == state, true, "import_filter_${state.name}") { onSelect(if (selected == state) null else state) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkActions(state: RowState, enabled: Boolean, onChoose: (RowAction) -> Unit) {
    val actions = when (state) {
        RowState.READY, RowState.REVIEW -> listOf(RowAction.ADD, RowAction.SKIP)
        RowState.DUPLICATE -> listOf(RowAction.UPDATE, RowAction.SKIP)
        else -> return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        actions.forEach { action ->
            OutlinedButton(onClick = { onChoose(action) }, enabled = enabled, shape = RoundedCornerShape(12.dp), modifier = Modifier.testTag("import_all_${action.name}")) {
                Text(
                    when (action) {
                        RowAction.ADD -> tr("ضيف كل دول", "Add all of these")
                        RowAction.UPDATE -> tr("حدّث كل دول", "Update all of these")
                        RowAction.SKIP -> tr("سيب كل دول", "Leave all of these")
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RowCard(row: PlannedRow, action: RowAction, currency: String, enabled: Boolean, onChoose: (RowAction) -> Unit) {
    val color = stateColor(row.state)
    PlainCard(Modifier.testTag("import_row_${row.number}")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    row.state.label().shown(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color,
                    modifier = Modifier.background(color.copy(alpha = 0.13f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            Text(tr("صف ${row.number} في «${row.sheet}»", "Row ${row.number} in “${row.sheet}”"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            row.booking?.let { b ->
                val details = listOfNotNull(
                    b.receiptNumber.takeIf { it.isNotBlank() }?.let { "#$it" },
                    b.sessionDateMillis.takeIf { it > 0L }?.let {
                        GoogleSheetsSyncClient.formatEventDateDdMmYyyy(it) + if (b.hasExplicitTime) " " + ReceiptGenerator.formatSessionTime(it) else ""
                    },
                    b.resolvedPhones().takeIf { it.isNotEmpty() }?.joinToString(" / "),
                    b.photographerName.takeIf { it.isNotBlank() },
                    b.location.takeIf { it.isNotBlank() }
                )
                details.forEach { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(
                    tr(
                        "الإجمالي ${ReceiptGenerator.formatMoney(b.totalAmount, currency)}، مدفوع ${ReceiptGenerator.formatMoney(b.depositAmount, currency)}",
                        "Total ${ReceiptGenerator.formatMoney(b.totalAmount, currency)}, paid ${ReceiptGenerator.formatMoney(b.depositAmount, currency)}"
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            row.duplicateReason?.takeIf { row.state != RowState.SAME }?.let { Text(it.shown(), style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.SemiBold) }
            row.problems.forEach { p ->
                Text(p.text.shown(), style = MaterialTheme.typography.bodySmall, color = if (p.blocks) semanticCrimsonColor() else semanticAmberColor(), fontWeight = FontWeight.SemiBold)
            }
            if (row.changes.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tr("لو حدّثته هيتغير:", "Updating changes:"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                row.changes.forEach { c ->
                    Text(
                        tr("${c.field.label.ar}: من «${c.before.ifBlank { "فاضي" }}» إلى «${c.after}»", "${c.field.label.en}: from “${c.before.ifBlank { "empty" }}” to “${c.after}”"),
                        style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (row.allowed.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.allowed.forEach { option ->
                    Choice(
                        when (option) {
                            RowAction.ADD -> if (row.state == RowState.DUPLICATE) tr("ضيفه كأوردر جديد", "Add as a new order") else tr("ضيفه", "Add")
                            RowAction.UPDATE -> tr("حدّث الموجود", "Update the existing")
                            RowAction.SKIP -> tr("سيبه", "Leave out")
                        },
                        selected = option == action, enabled = enabled, tag = "import_row_${row.number}_${option.name}"
                    ) { onChoose(option) }
                }
            }
        }
    }
}
