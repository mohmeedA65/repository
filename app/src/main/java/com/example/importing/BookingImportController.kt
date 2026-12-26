package com.example.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.Booking
import com.example.data.StudioMember
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

data class ImportDraft(
    val fileName: String,
    val tables: List<ImportTable>,
    val plan: ImportPlan,
    val chosenDateOrder: DateOrder? = null,
    val actions: Map<String, RowAction> = emptyMap(),
    val sendToTeam: Boolean = false,
    /** Set when orders changed in the app while the list was being checked. */
    val changedMeanwhile: Boolean = false
) {
    fun actionOf(row: PlannedRow): RowAction = actions[row.key]?.takeIf { it in row.allowed } ?: row.defaultAction
    val adding: Int get() = plan.rows.count { actionOf(it) == RowAction.ADD }
    val updating: Int get() = plan.rows.count { actionOf(it) == RowAction.UPDATE }
}

sealed interface ImportState {
    data object Idle : ImportState
    data class Reading(val fileName: String) : ImportState
    data class Checking(val draft: ImportDraft, val busy: Boolean = false, val error: ImportText? = null) : ImportState
    data class Saving(val saved: Int, val total: Int, val waitingForInternet: Boolean = false) : ImportState
    data class Finished(val added: Int, val updated: Int, val skipped: Int, val draft: ImportDraft) : ImportState
    data class Failed(val text: ImportText) : ImportState
}

/** Runs one import from picking the file to saving it. Nothing is written before [confirm]. */
class BookingImportController(
    private val scope: CoroutineScope,
    private val repository: StudioRepository,
    private val members: () -> List<StudioMember>,
    private val profile: () -> StudioProfile,
    private val onSaved: () -> Unit
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()
    private var job: Job? = null
    private var serverBookings: List<Booking> = emptyList()

    fun open(context: Context, uri: Uri) {
        val app = context.applicationContext
        job?.cancel()
        job = scope.launch {
            _state.value = ImportState.Reading("")
            try {
                val name = withContext(Dispatchers.IO) { displayName(app, uri) }
                _state.value = ImportState.Reading(name)
                val tables = withContext(Dispatchers.Default) {
                    ImportFileReader.read(name, withContext(Dispatchers.IO) { readBytes(app, uri) }).sheets.flatMap { ImportColumns.tablesOf(it) }
                }
                serverBookings = withTimeoutOrNull(SERVER_TIMEOUT) { repository.fetchBookingsFromServer().getOrNull() }
                    ?: throw ImportFileException(NO_INTERNET)
                _state.value = ImportState.Checking(replan(ImportDraft(name, tables, ImportPlan(emptyList(), null, 0, false))))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ImportFileException) {
                _state.value = ImportState.Failed(e.text)
            } catch (_: OutOfMemoryError) {
                _state.value = ImportState.Failed(ImportText("الملف كبير على الموبايل ده. قسّمه على أكتر من ملف.", "The file is too big for this phone. Split it into smaller files."))
            } catch (_: Exception) {
                _state.value = ImportState.Failed(ImportText("ماقدرناش نقرا الملف. افتحه في Excel واحفظه تاني وجرّب.", "The file couldn't be read. Open it in Excel, save it again and retry."))
            }
        }
    }

    private suspend fun replan(draft: ImportDraft): ImportDraft = withContext(Dispatchers.Default) {
        val plan = BookingImportPlanner.plan(
            tables = draft.tables, existing = serverBookings, members = members(), chosenDateOrder = draft.chosenDateOrder,
            nowMillis = System.currentTimeMillis(), deletedReceipts = profile().deletedReceiptNumbers
        )
        draft.copy(plan = plan)
    }

    private fun edit(change: (ImportDraft) -> ImportDraft) {
        val current = _state.value as? ImportState.Checking ?: return
        if (!current.busy) _state.value = ImportState.Checking(change(current.draft))
    }

    private fun editAndReplan(change: (ImportDraft) -> ImportDraft) {
        val current = _state.value as? ImportState.Checking ?: return
        if (current.busy) return
        val changed = change(current.draft)
        _state.value = ImportState.Checking(changed, busy = true)
        job = scope.launch { _state.value = ImportState.Checking(replan(changed)) }
    }

    fun chooseDateOrder(order: DateOrder) = editAndReplan { it.copy(chosenDateOrder = order) }

    fun mapColumn(tableId: String, column: Int, field: ImportField) = editAndReplan { d ->
        d.copy(tables = d.tables.map { if (it.id == tableId) ImportColumns.remap(it, column, field) else it })
    }

    fun choose(row: PlannedRow, action: RowAction) = edit { it.copy(actions = it.actions + (row.key to action)) }

    /** The same answer for every row of one kind. */
    fun chooseAll(state: RowState, action: RowAction) = edit { d ->
        d.copy(actions = d.actions + d.plan.rows.filter { it.state == state && action in it.allowed }.associate { it.key to action })
    }

    fun setSendToTeam(send: Boolean) = edit { it.copy(sendToTeam = send) }

    fun confirm() {
        val current = _state.value as? ImportState.Checking ?: return
        if (current.busy) return
        val draft = current.draft
        _state.value = ImportState.Checking(draft, busy = true)
        job = scope.launch {
            try {
                // Someone may have added or changed an order while the list was being checked.
                serverBookings = withTimeoutOrNull(SERVER_TIMEOUT) { repository.fetchBookingsFromServer().getOrNull() } ?: run {
                    _state.value = ImportState.Checking(draft, error = NO_INTERNET)
                    return@launch
                }
                val fresh = replan(draft)
                if (chosenWork(fresh) != chosenWork(draft)) {
                    _state.value = ImportState.Checking(fresh.copy(changedMeanwhile = true))
                    return@launch
                }
                val commit = withContext(Dispatchers.Default) {
                    ImportCommit.build(
                        plan = fresh.plan, actions = fresh.actions, takenReceipts = serverBookings.map { it.receiptNumber },
                        sendToTeam = fresh.sendToTeam, markPendingSync = profile().googleSheetsUrl.isNotBlank(),
                        nowMillis = System.currentTimeMillis(), newReceipt = { repository.generateReceiptNumber() }
                    )
                }
                if (commit.size == 0) {
                    _state.value = ImportState.Checking(fresh)
                    return@launch
                }
                _state.value = ImportState.Saving(0, commit.size)
                val slow = scope.launch {
                    kotlinx.coroutines.delay(SLOW_SAVE)
                    (_state.value as? ImportState.Saving)?.let { _state.value = it.copy(waitingForInternet = true) }
                }
                val result = repository.saveImportedBookings(commit.creates, commit.updates.map { it.before to it.after }) { saved ->
                    _state.value = ImportState.Saving(saved, commit.size)
                }
                slow.cancel()
                result.onSuccess {
                    val deleted = profile().deletedReceiptNumbers.mapTo(HashSet()) { StudioRepository.normalizeReceiptKey(it) }
                    val back = commit.creates.map { it.receiptNumber }.filter { StudioRepository.normalizeReceiptKey(it) in deleted }
                    if (back.isNotEmpty()) repository.removeDeletedReceiptNumbers(back)
                    _state.value = ImportState.Finished(commit.creates.size, commit.updates.size, fresh.plan.rows.size - commit.size, fresh)
                    onSaved()
                }.onFailure {
                    _state.value = ImportState.Checking(
                        fresh,
                        error = ImportText("الحفظ ما تمش، ومفيش ولا أوردر من الملف اتضاف. جرّب تاني.", "The save failed and no order from the file was added. Try again.")
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = ImportState.Checking(draft, error = ImportText("حصلت مشكلة قبل الحفظ، ومفيش حاجة اتضافت. جرّب تاني.", "Something went wrong before saving; nothing was added. Try again."))
            }
        }
    }

    private fun chosenWork(d: ImportDraft) = d.plan.rows.mapNotNull { row ->
        val action = d.actionOf(row)
        if (action == RowAction.SKIP) null else Triple(row.key, action, row.updated?.let { row.changes })
    }

    /** Leaves the import. A save already on its way is not interrupted. */
    fun close() {
        if (_state.value is ImportState.Saving) return
        job?.cancel()
        serverBookings = emptyList()
        _state.value = ImportState.Idle
    }

    private fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull().orEmpty().ifBlank { uri.lastPathSegment?.substringAfterLast('/').orEmpty() }

    private fun readBytes(context: Context, uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw ImportFileException(ImportText("ماقدرناش نفتح الملف", "The file couldn't be opened"))
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > ImportFileReader.MAX_FILE_BYTES) break
            }
            out.toByteArray()
        }
    }

    private companion object {
        const val SERVER_TIMEOUT = 30_000L
        const val SLOW_SAVE = 25_000L
        val NO_INTERNET = ImportText(
            "محتاجين إنترنت عشان نقارن الملف بالأوردرات الموجودة. شغّل النت وجرّب تاني.",
            "Internet is needed to compare the file with your current orders. Connect and try again."
        )
    }
}
