package com.example.importing

import android.content.Context
import android.net.Uri
import com.example.data.AdImport
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.StudioDigits
import com.example.data.StudioExpense
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One campaigns report on its way in: what the person chose so far. */
data class AdImportState(
    val open: Boolean = false,
    val busy: Boolean = false,
    val fileName: String = "",
    val sheet: AdSheet? = null,
    val columns: Map<AdColumn, Int> = emptyMap(),
    val choosing: Boolean = false,
    val rateText: String = "",
    /** Are the ads typed by hand in these months the same campaigns? null until answered. */
    val sameAds: Boolean? = null,
    val error: ImportText? = null
)

/** What a report would do, worked out from the file, the choices made and the expenses already there. */
data class AdImportCheck(
    /** The currency the report is written in, empty when it does not say. */
    val written: String,
    val foreign: Boolean,
    val rate: Double,
    val report: AdReport,
    val typed: List<StudioExpense>,
    val plan: AdImport?,
    val noMessages: Boolean,
    val showColumns: Boolean,
    val ready: Boolean
) {
    val good: Boolean get() = report.problems.isEmpty()

    companion object {
        fun of(state: AdImportState, expenses: List<StudioExpense>, currency: String, today: Int): AdImportCheck? {
            val sheet = state.sheet ?: return null
            val written = state.columns[AdColumn.SPEND]?.let { AdReportReader.currencyOf(sheet.headers.getOrElse(it) { "" }) }.orEmpty()
            val foreign = written.isNotEmpty() && written != AdReportReader.currencyCode(currency)
            val rate = if (foreign || state.rateText.isNotBlank()) StudioDigits.parseNumberOrZero(state.rateText) else 1.0
            val report = AdReportReader.read(sheet, state.columns, if (rate > 0) rate else 1.0, AdReportReader.isoOf(today))
            val good = report.problems.isEmpty()
            val typed = if (good) AdRecords.typedByHand(report.records.map { it.month }.toSet(), expenses) else emptyList()
            val plan = if (good) AdRecords.planImport(report.records, expenses, state.sameAds == true) else null
            val noMessages = good && AdColumn.MESSAGES !in state.columns
            return AdImportCheck(
                written = written,
                foreign = foreign,
                rate = rate,
                report = report,
                typed = typed,
                plan = plan,
                noMessages = noMessages,
                showColumns = state.choosing || noMessages || report.problems.any { it.code in MISSING_COLUMN },
                ready = plan != null && plan.records.isNotEmpty() && rate > 0 && (typed.isEmpty() || state.sameAds != null)
            )
        }

        private val MISSING_COLUMN = setOf(AdProblem.Code.NO_CAMPAIGN, AdProblem.Code.NO_SPEND, AdProblem.Code.NO_DATES)
    }
}

/** Reads a campaigns report on the phone and saves it only after the person checked it. */
class AdImportController(
    private val scope: CoroutineScope,
    private val save: suspend (List<AdRecord>) -> Boolean
) {
    private val _state = MutableStateFlow(AdImportState())
    val state: StateFlow<AdImportState> = _state.asStateFlow()
    private var job: Job? = null

    fun start() {
        _state.value = AdImportState(open = true)
    }

    /** A save already on its way is not interrupted. */
    fun close() {
        if (_state.value.busy && _state.value.sheet != null) return
        job?.cancel()
        _state.value = AdImportState()
    }

    fun pick(context: Context, uri: Uri) {
        val app = context.applicationContext
        read {
            val name = withContext(Dispatchers.IO) { PickedFile.name(app, uri) }
            name to withContext(Dispatchers.IO) { PickedFile.bytes(app, uri) }
        }
    }

    internal fun read(file: suspend () -> Pair<String, ByteArray>) {
        job?.cancel()
        _state.value = AdImportState(open = true, busy = true)
        job = scope.launch {
            _state.value = try {
                val (name, bytes) = file()
                val sheet = withContext(Dispatchers.Default) { AdReportReader.sheetOf(gridOf(ImportFileReader.read(name, bytes))) }
                AdImportState(open = true, fileName = name, sheet = sheet, columns = AdReportReader.guessColumns(sheet))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportFileException) {
                AdImportState(open = true, error = e.text)
            } catch (_: OutOfMemoryError) {
                AdImportState(open = true, error = ImportText("الملف كبير على الموبايل ده. صدّر فترة أقصر.", "The file is too big for this phone. Export a shorter period."))
            } catch (_: Exception) {
                AdImportState(open = true, error = ImportText("مقدرتش أفتح الملف. جرّب تصدّره تاني من نوع CSV.", "The file could not be opened. Try exporting it again as CSV."))
            }
        }
    }

    fun choose(column: AdColumn, at: Int?) = _state.update {
        it.copy(choosing = true, columns = if (at == null) it.columns - column else it.columns + (column to at))
    }

    fun checkColumns() = _state.update { it.copy(choosing = true) }
    fun setRate(text: String) = _state.update { it.copy(rateText = StudioDigits.sanitizeDecimalInput(text, maxLength = 10)) }
    fun setSameAds(same: Boolean) = _state.update { it.copy(sameAds = same) }

    fun confirm(records: List<AdRecord>) {
        if (_state.value.busy || records.isEmpty()) return
        _state.update { it.copy(busy = true) }
        job = scope.launch {
            val saved = try {
                save(records)
            } finally {
                _state.update { it.copy(busy = false) }
            }
            if (saved) _state.value = AdImportState()
        }
    }

    companion object {
        /** The fullest sheet as plain text, each row at the number the file shows. */
        internal fun gridOf(book: ImportWorkbook): List<List<String>> {
            val rows = book.sheets.maxByOrNull { it.rows.size }?.rows.orEmpty()
            fun cells(row: ImportRow) = List((row.cells.keys.maxOrNull() ?: -1) + 1) { i -> row.cells[i]?.let(::textOf).orEmpty() }
            val last = rows.maxOfOrNull { it.number } ?: 0
            if (last > ImportFileReader.MAX_ROWS * 2) return rows.map(::cells)
            val byNumber = rows.associateBy { it.number }
            return (1..last).map { n -> byNumber[n]?.let(::cells).orEmpty() }
        }

        private fun textOf(cell: ImportCell): String {
            val date = cell.date?.takeIf { cell.kind == CellKind.DATE } ?: return cell.text
            fun two(n: Int) = n.toString().padStart(2, '0')
            return "${date.year}-${two(date.month)}-${two(date.day)}"
        }
    }
}
