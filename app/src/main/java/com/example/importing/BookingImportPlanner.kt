package com.example.importing

import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.DeliveryStage
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentMethod
import com.example.data.StudioArabicSearch
import com.example.data.StudioMember
import com.example.data.StudioPhoneUtils
import com.example.data.StudioRepository
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs

enum class RowState {
    /** Everything needed is there and readable. */
    READY,
    /** Can be imported, but something is missing or needs a look; only on the person's word. */
    REVIEW,
    /** Something in the row can't be read; it is never imported. */
    ERROR,
    /** The same order is already in the app or higher up in the file. */
    DUPLICATE,
    /** Already in the app with the same details; nothing to do. */
    SAME,
    /** Totals and headings, not orders. */
    NOT_ORDER
}

enum class RowAction { SKIP, ADD, UPDATE }

data class RowProblem(val blocks: Boolean, val text: ImportText)

data class FieldChange(val field: ImportField, val before: String, val after: String)

data class PlannedRow(
    val key: String,
    val sheet: String,
    val number: Int,
    val title: String,
    val state: RowState,
    val problems: List<RowProblem> = emptyList(),
    /** What a new order from this row would hold. */
    val booking: Booking? = null,
    /** The order in the app this row matches, and why. */
    val existing: Booking? = null,
    val sameAsRow: Int? = null,
    val duplicateReason: ImportText? = null,
    val changes: List<FieldChange> = emptyList(),
    /** The matched order with only this row's readable, different values applied. */
    val updated: Booking? = null,
    val photographerEmail: String? = null
) {
    val allowed: List<RowAction>
        get() = when (state) {
            RowState.READY, RowState.REVIEW -> listOf(RowAction.ADD, RowAction.SKIP)
            RowState.DUPLICATE -> listOfNotNull(RowAction.UPDATE.takeIf { updated != null }, RowAction.SKIP, RowAction.ADD.takeIf { booking != null })
            else -> listOf(RowAction.SKIP)
        }

    /** Nothing that touches an existing order, or that is incomplete, happens without being chosen. */
    val defaultAction: RowAction get() = if (state == RowState.READY) RowAction.ADD else RowAction.SKIP
}

data class ImportPlan(val rows: List<PlannedRow>, val dateOrder: DateOrder?, val ambiguousDates: Int, val dateOrderFromFile: Boolean) {
    fun count(state: RowState): Int = rows.count { it.state == state }
}

/**
 * Turns the rows of a file into a list the person can check before anything is saved. Pure: it
 * reads the file's values and the current orders, and writes nothing.
 */
object BookingImportPlanner {
    private val TOTAL_WORDS = setOf("الاجمالي", "اجمالي", "المجموع", "مجموع", "الاجمالي الكلي", "total", "totals", "grand total", "sum", "subtotal")
    private const val SMALL_AMOUNT = 100.0

    fun plan(
        tables: List<ImportTable>,
        existing: List<Booking>,
        members: List<StudioMember>,
        chosenDateOrder: DateOrder?,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        deletedReceipts: Collection<String> = emptyList()
    ): ImportPlan {
        val deleted = deletedReceipts.mapTo(HashSet()) { StudioRepository.normalizeReceiptKey(it) }
        val orders = tables.filter { it.looksLikeOrders }
        val proven = ImportColumns.provenDateOrder(orders)
        val order = chosenDateOrder ?: proven
        val index = ExistingIndex(existing, timeZone)
        val seen = SeenInFile()
        val memberIndex = MemberIndex(members)
        val rows = orders.flatMap { table ->
            table.rows.map { row -> planRow(table, row, order, index, seen, memberIndex, deleted, nowMillis, timeZone) }
        }
        return ImportPlan(rows, order, ImportColumns.ambiguousDates(orders), dateOrderFromFile = proven != null)
    }

    private fun planRow(
        table: ImportTable,
        row: ImportRow,
        order: DateOrder?,
        index: ExistingIndex,
        seen: SeenInFile,
        members: MemberIndex,
        deleted: Set<String>,
        nowMillis: Long,
        timeZone: TimeZone
    ): PlannedRow {
        val problems = ArrayList<RowProblem>()
        fun block(text: ImportText) { problems += RowProblem(true, text) }
        fun review(text: ImportText) { problems += RowProblem(false, text) }
        fun blockIn(field: ImportField, why: ImportText) =
            block(ImportText("${field.label.ar}: ${why.ar}", "${field.label.en}: ${why.en}"))

        fun cell(field: ImportField): ImportCell? = table.columnOf(field)?.let { row.cells[it.index] }
        fun text(field: ImportField, max: Int): String {
            val c = cell(field) ?: return ""
            if (c.kind == CellKind.ERROR || ImportCellText.isExcelError(c.text)) {
                blockIn(field, ImportCellText.excelError(c.text))
                return ""
            }
            val value = if (field == ImportField.NOTES) ImportCellText.tidyLines(c.text) else ImportCellText.tidy(c.text)
            if (ImportCellText.isBlankOrPlaceholder(value)) return ""
            if (value.length > max) review(
                ImportText("${field.label.ar} أطول من $max حرف، والزيادة هتتشال", "${field.label.en} is longer than $max characters; the rest will be cut")
            )
            return value.take(max).trim()
        }
        fun money(field: ImportField): Double? {
            val c = cell(field) ?: return null
            if (c.kind == CellKind.DATE || c.kind == CellKind.TIME) {
                blockIn(field, ImportText("الخلية متسجلة في Excel كتاريخ (${c.text})", "The cell is stored in Excel as a date (${c.text})"))
                return null
            }
            return when (val read = if (c.kind == CellKind.NUMBER) ImportMoney.parse(c.number) else ImportMoney.parse(c.text)) {
                is CellRead.Value -> read.value
                is CellRead.Bad -> { blockIn(field, read.reason); null }
                CellRead.Blank -> null
            }
        }

        val key = "${table.id}!${row.number}"
        val name = text(ImportField.CLIENT_NAME, 100)
        val rawReceipt = text(ImportField.RECEIPT, 40)
        val nameKey = StudioArabicSearch.normalize(name)
        if (nameKey in TOTAL_WORDS || StudioArabicSearch.normalize(rawReceipt) in TOTAL_WORDS ||
            (name.isEmpty() && row.cells.values.any { StudioArabicSearch.normalize(it.text) in TOTAL_WORDS })
        ) {
            return PlannedRow(key, table.sheet, row.number, name.ifEmpty { "—" }, RowState.NOT_ORDER)
        }

        // Dates: Excel's own dates are certain; written ones may need the person's answer first.
        var date: ReadDate? = null
        cell(ImportField.DATE)?.let { c ->
            when {
                c.kind == CellKind.DATE -> date = c.date
                c.kind == CellKind.NUMBER && c.number != null && ImportDates.isLikelySerial(c.number) -> {
                    date = ImportDates.fromExcelSerial(c.number)
                    date?.let {
                        review(ImportText("التاريخ متسجل في الملف كرقم، واتقرا ${it.display()}. اتأكد منه.", "The date is stored as a number and was read as ${it.display()}. Check it."))
                    }
                }
                else -> when (val read = ImportDates.parse(c.text, order)) {
                    is DateRead.Value -> date = read.date
                    is DateRead.Ambiguous -> blockIn(
                        ImportField.DATE,
                        ImportText("«${c.text}» ممكن يكون ${read.dayFirst.display()} أو ${read.monthFirst.display()}. اختار ترتيب التاريخ من فوق.", "“${c.text}” could be ${read.dayFirst.display()} or ${read.monthFirst.display()}. Pick the date order above.")
                    )
                    is DateRead.Bad -> blockIn(ImportField.DATE, read.reason)
                    DateRead.Blank -> Unit
                }
            }
        }
        var time: Pair<Int, Int>? = date?.takeIf { it.hasTime }?.let { it.hour!! to (it.minute ?: 0) }
        var timeForNotes = ""
        cell(ImportField.TIME)?.let { c ->
            val read = if (c.kind == CellKind.TIME || (c.kind == CellKind.NUMBER && c.number != null && c.number > 0.0 && c.number < 1.0)) {
                val minutes = Math.round(c.number!! * 1440.0).toInt() % 1440
                CellRead.Value(minutes / 60 to minutes % 60)
            } else {
                ImportDates.parseTime(c.text)
            }
            when (read) {
                is CellRead.Value -> time = read.value
                is CellRead.Bad -> {
                    review(ImportText("الوقت: ${read.reason.ar} هيتكتب في الملاحظات.", "Time: ${read.reason.en} It will go to the notes."))
                    timeForNotes = c.text
                }
                CellRead.Blank -> Unit
            }
        }
        val sessionMillis = date?.copy(hour = time?.first, minute = time?.second)?.toMillis(timeZone) ?: 0L

        val leftovers = ArrayList<String>()
        val phones = LinkedHashMap<String, String>()
        for (field in listOf(ImportField.PHONE, ImportField.PHONE2)) {
            val c = cell(field) ?: continue
            when (val read = ImportPhones.parse(c.text)) {
                is CellRead.Value -> read.value.forEach { phones.putIfAbsent(StudioPhoneUtils.comparisonKey(it), it) }
                is CellRead.Bad -> {
                    review(ImportText("${read.reason.ar}. هيتكتب في الملاحظات.", "${read.reason.en}. It will go to the notes."))
                    leftovers += "${field.label.ar}: ${c.text}"
                }
                CellRead.Blank -> Unit
            }
        }
        val phoneList = phones.values.toList()
        phoneList.drop(2).takeIf { it.isNotEmpty() }?.let { leftovers += "تليفونات تانية: ${it.joinToString(" / ")}" }

        val written = money(ImportField.TOTAL)
        val deposit = money(ImportField.DEPOSIT)
        val remaining = money(ImportField.REMAINING)
        val printCost = money(ImportField.PRINT_COST)
        val fee = money(ImportField.PHOTOGRAPHER_FEE)
        val total = written ?: if (deposit != null && remaining != null) deposit + remaining else null
        if (written != null && deposit != null && remaining != null && abs(written - deposit - remaining) > 0.5) {
            review(
                ImportText(
                    "الحساب مش راكب: الإجمالي ${amount(written)} والمدفوع ${amount(deposit)} والمتبقي ${amount(remaining)}. المتبقي هيتحسب من الإجمالي والمدفوع.",
                    "The sums don't add up: total ${amount(written)}, paid ${amount(deposit)}, remaining ${amount(remaining)}. Remaining is worked out from total and paid."
                )
            )
        }
        if (total != null && deposit != null && deposit > total + 0.005) {
            review(ImportText("المدفوع (${amount(deposit)}) أكبر من الإجمالي (${amount(total)})", "Paid (${amount(deposit)}) is more than the total (${amount(total)})"))
        }
        if (total != null && total > 0.0 && total < SMALL_AMOUNT) {
            review(ImportText("الإجمالي ${amount(total)} بس، اتأكد منه", "The total is only ${amount(total)}; check it"))
        }

        val photographerText = text(ImportField.PHOTOGRAPHER, 100)
        val member = members.find(photographerText)
        val statusText = text(ImportField.STATUS, 60)
        val status = statusOf(statusText, sessionMillis, deposit ?: 0.0, nowMillis)
        if (statusText.isNotEmpty() && readStatus(statusText) == null) leftovers += "الحالة: $statusText"
        val methodText = text(ImportField.PAYMENT_METHOD, 60)
        val method = readMethod(methodText)
        if (methodText.isNotEmpty() && method == null) leftovers += "طريقة الدفع: $methodText"
        val stageText = text(ImportField.DELIVERY_STAGE, 60)
        val stage = readStage(stageText)
        if (stageText.isNotEmpty() && stage == null) leftovers += "مرحلة التسليم: $stageText"
        if (timeForNotes.isNotEmpty()) leftovers += "الوقت: $timeForNotes"

        for (column in table.columns.filter { it.field == ImportField.EXTRA_TO_NOTES }) {
            val c = row.cells[column.index] ?: continue
            if (ImportCellText.isBlankOrPlaceholder(ImportCellText.clean(c.text))) continue
            leftovers += if (column.header.isBlank()) ImportCellText.tidy(c.text) else "${ImportCellText.tidy(column.header)}: ${ImportCellText.tidy(c.text)}"
        }
        val notes = (listOf(text(ImportField.NOTES, 1000)) + leftovers).filter { it.isNotBlank() }.joinToString("\n")
        if (notes.length > 1000) review(ImportText("الملاحظات أطول من 1000 حرف، والزيادة هتتشال", "The notes are longer than 1000 characters; the rest will be cut"))

        if (name.isEmpty() && problems.none { it.blocks && it.text.ar.startsWith(ImportField.CLIENT_NAME.label.ar) }) {
            block(ImportText("اسم العميل ناقص", "The client name is missing"))
        }
        if (date == null && problems.none { it.blocks && it.text.ar.startsWith(ImportField.DATE.label.ar) }) {
            review(ImportText("تاريخ التصوير ناقص", "The shoot date is missing"))
        }
        if (phoneList.isEmpty() && leftovers.none { it.startsWith(ImportField.PHONE.label.ar) }) {
            review(ImportText("التليفون ناقص", "The phone is missing"))
        }
        if (total == null && problems.none { it.blocks && it.text.ar.startsWith(ImportField.TOTAL.label.ar) }) {
            review(ImportText("المبلغ ناقص", "The amount is missing"))
        }

        if (rawReceipt.isNotEmpty() && StudioRepository.normalizeReceiptKey(rawReceipt) in deleted) {
            review(ImportText("الأوردر ده اتمسح من التطبيق قبل كده", "This order was deleted from the app before"))
        }

        val occasion = text(ImportField.OCCASION, 80)
        val packageName = text(ImportField.PACKAGE, 120)
        val location = text(ImportField.LOCATION, 200)
        val deliveryDate = cell(ImportField.DELIVERY_DATE)?.let { c -> c.date?.display() ?: text(ImportField.DELIVERY_DATE, 40) }.orEmpty()
        val title = name.ifEmpty { rawReceipt.ifEmpty { phoneList.firstOrNull() ?: "—" } }
        if (problems.any { it.blocks }) return PlannedRow(key, table.sheet, row.number, title, RowState.ERROR, problems)

        val fresh = Booking(
            receiptNumber = rawReceipt,
            clientName = name,
            clientPhone = phoneList.getOrElse(0) { "" },
            clientPhone2 = phoneList.getOrElse(1) { "" },
            occasionType = occasion,
            packageName = packageName.ifEmpty { occasion.ifEmpty { "جلسة تصوير" } },
            sessionDateMillis = sessionMillis,
            hasExplicitTime = time != null && date != null,
            deliveryDate = deliveryDate,
            location = location,
            totalAmount = total ?: 0.0,
            depositAmount = deposit ?: 0.0,
            photographerName = photographerText,
            printCost = printCost ?: 0.0,
            photographerFee = fee ?: 0.0,
            paymentMethod = (method ?: PaymentMethod.CASH).name,
            status = status.name,
            deliveryStage = (stage ?: DeliveryStage.NOT_STARTED).name,
            notes = notes.take(1000)
        )
        val dayKey = dayOf(sessionMillis, timeZone)
        val base = PlannedRow(
            key = key, sheet = table.sheet, number = row.number, title = title, state = RowState.READY,
            problems = problems, booking = fresh, photographerEmail = member
        )
        val match = index.find(rawReceipt, nameKey, phoneList, dayKey)
        val twin = seen.findAndAdd(row.number, table.sheet, rawReceipt, nameKey, phoneList, dayKey)
        if (twin != null) {
            return base.copy(
                state = RowState.DUPLICATE,
                sameAsRow = twin.row,
                duplicateReason = if (twin.sheet == table.sheet) {
                    ImportText("${twin.why.ar} زي الصف ${twin.row}", "${twin.why.en} as row ${twin.row}")
                } else {
                    ImportText("${twin.why.ar} زي الصف ${twin.row} في «${twin.sheet}»", "${twin.why.en} as row ${twin.row} in “${twin.sheet}”")
                }
            )
        }
        if (match == null) return base.copy(state = if (problems.isEmpty()) RowState.READY else RowState.REVIEW)

        if (match.otherClient) return base.copy(state = RowState.DUPLICATE, existing = match.booking, duplicateReason = match.why)
        val filled = Filled(
            name = name, phones = phoneList, occasion = occasion, packageName = packageName, millis = sessionMillis, hasTime = fresh.hasExplicitTime,
            location = location, total = total, deposit = deposit, printCost = printCost, fee = fee, photographer = photographerText,
            deliveryDate = deliveryDate, notes = notes, method = method
        )
        val (updated, changes) = merge(match.booking, filled, timeZone, nowMillis)
        if (changes.isEmpty()) return base.copy(state = RowState.SAME, existing = match.booking, duplicateReason = match.why)
        val editable = match.booking.statusEnum().isEditable
        return base.copy(
            state = RowState.DUPLICATE,
            existing = match.booking,
            duplicateReason = match.why,
            changes = changes,
            updated = updated.takeIf { editable },
            problems = if (editable) problems else problems + RowProblem(
                false,
                ImportText("الأوردر ده متقفل (${match.booking.statusEnum().arabicLabel})، افتحه الأول لو عايز تعدّله", "This order is closed (${match.booking.statusEnum().englishLabel}); reopen it first to change it")
            )
        )
    }

    private class Filled(
        val name: String, val phones: List<String>, val occasion: String, val packageName: String, val millis: Long, val hasTime: Boolean,
        val location: String, val total: Double?, val deposit: Double?, val printCost: Double?, val fee: Double?, val photographer: String,
        val deliveryDate: String, val notes: String, val method: PaymentMethod?
    )

    /** Only what the file really says, and only where it differs. An empty cell changes nothing. */
    private fun merge(old: Booking, row: Filled, timeZone: TimeZone, nowMillis: Long): Pair<Booking, List<FieldChange>> {
        val changes = ArrayList<FieldChange>()
        var b = old
        fun differs(a: String, c: String) = c.isNotEmpty() && StudioArabicSearch.normalize(a) != StudioArabicSearch.normalize(c)
        if (differs(old.clientName, row.name)) {
            changes += FieldChange(ImportField.CLIENT_NAME, old.clientName, row.name); b = b.copy(clientName = row.name)
        }
        val oldKeys = old.resolvedPhones().map { StudioPhoneUtils.comparisonKey(it) }
        val newPhones = row.phones.filter { StudioPhoneUtils.comparisonKey(it) !in oldKeys }
        if (newPhones.isNotEmpty()) {
            val all = if (row.phones.size >= 2) row.phones.take(2) else (row.phones + old.resolvedPhones()).distinctBy { StudioPhoneUtils.comparisonKey(it) }.take(2)
            changes += FieldChange(ImportField.PHONE, old.resolvedPhones().joinToString(" / "), all.joinToString(" / "))
            b = b.copy(clientPhone = all[0], clientPhone2 = all.getOrElse(1) { "" })
        }
        if (differs(old.occasionType, row.occasion)) {
            changes += FieldChange(ImportField.OCCASION, old.occasionType, row.occasion); b = b.copy(occasionType = row.occasion)
        }
        if (differs(old.packageName, row.packageName)) {
            changes += FieldChange(ImportField.PACKAGE, old.packageName, row.packageName); b = b.copy(packageName = row.packageName)
        }
        if (row.millis > 0L) {
            val sameDay = dayOf(old.sessionDateMillis, timeZone) == dayOf(row.millis, timeZone)
            val newTime = row.hasTime && (!old.hasExplicitTime || abs(old.sessionDateMillis - row.millis) >= 60_000L)
            if (!sameDay || newTime) {
                val millis = if (!row.hasTime && old.hasExplicitTime) moveDayKeepingTime(old.sessionDateMillis, row.millis, timeZone) else row.millis
                val hasTime = row.hasTime || old.hasExplicitTime
                changes += FieldChange(ImportField.DATE, dateText(old.sessionDateMillis, old.hasExplicitTime), dateText(millis, hasTime))
                b = b.copy(sessionDateMillis = millis, hasExplicitTime = hasTime)
            }
        }
        if (differs(old.location, row.location)) {
            changes += FieldChange(ImportField.LOCATION, old.location, row.location); b = b.copy(location = row.location)
        }
        fun moneyDiffers(a: Double, c: Double?) = c != null && abs(a - c) > 0.005
        if (moneyDiffers(old.totalAmount, row.total)) {
            changes += FieldChange(ImportField.TOTAL, amount(old.totalAmount), amount(row.total!!)); b = b.copy(totalAmount = row.total)
        }
        if (moneyDiffers(old.depositAmount, row.deposit)) {
            changes += FieldChange(ImportField.DEPOSIT, amount(old.depositAmount), amount(row.deposit!!))
            b = b.copy(
                depositAmount = row.deposit,
                paymentHistory = PaymentHistoryCodec.reconcileForDepositChange(
                    old.paymentHistory, old.depositAmount, row.deposit, (row.method ?: old.paymentMethodEnum()).name, b.totalAmount, nowMillis
                )
            )
        }
        if (moneyDiffers(old.printCost, row.printCost)) {
            changes += FieldChange(ImportField.PRINT_COST, amount(old.printCost), amount(row.printCost!!)); b = b.copy(printCost = row.printCost)
        }
        // Fees set per team member are the real ones; one figure in a file can't be split between them.
        if (old.crewFees.values.none { it > 0.0 } && moneyDiffers(old.photographerFee, row.fee)) {
            changes += FieldChange(ImportField.PHOTOGRAPHER_FEE, amount(old.photographerFee), amount(row.fee!!)); b = b.copy(photographerFee = row.fee)
        }
        if (old.assignedEmails.isEmpty() && differs(old.photographerName, row.photographer)) {
            changes += FieldChange(ImportField.PHOTOGRAPHER, old.photographerName, row.photographer); b = b.copy(photographerName = row.photographer)
        }
        if (differs(old.deliveryDate, row.deliveryDate)) {
            changes += FieldChange(ImportField.DELIVERY_DATE, old.deliveryDate, row.deliveryDate); b = b.copy(deliveryDate = row.deliveryDate)
        }
        if (row.notes.isNotEmpty() && !ImportCellText.tidy(old.notes).contains(ImportCellText.tidy(row.notes))) {
            val joined = if (old.notes.isBlank()) row.notes else "${old.notes.trim()}\n${row.notes}"
            if (joined.length <= 1000) {
                changes += FieldChange(ImportField.NOTES, old.notes, joined); b = b.copy(notes = joined)
            }
        }
        return b to changes
    }

    private fun moveDayKeepingTime(oldMillis: Long, dayMillis: Long, timeZone: TimeZone): Long {
        val old = Calendar.getInstance(timeZone).apply { timeInMillis = oldMillis }
        return Calendar.getInstance(timeZone).apply {
            timeInMillis = dayMillis
            set(Calendar.HOUR_OF_DAY, old.get(Calendar.HOUR_OF_DAY))
            set(Calendar.MINUTE, old.get(Calendar.MINUTE))
        }.timeInMillis
    }

    private fun dateText(millis: Long, hasTime: Boolean): String = when {
        millis <= 0L -> ""
        hasTime -> "${GoogleSheetsSyncClient.formatEventDateDdMmYyyy(millis)} ${ReceiptGenerator.formatSessionTime(millis)}"
        else -> GoogleSheetsSyncClient.formatEventDateDdMmYyyy(millis)
    }

    internal fun amount(value: Double): String = GoogleSheetsSyncClient.formatNumericString(value)

    private fun dayOf(millis: Long, timeZone: TimeZone): Int {
        if (millis <= 0L) return 0
        val c = Calendar.getInstance(timeZone).apply { timeInMillis = millis }
        return c.get(Calendar.YEAR) * 1000 + c.get(Calendar.DAY_OF_YEAR)
    }

    internal fun readStatus(text: String): BookingStatus? {
        val t = StudioArabicSearch.normalize(text)
        if (t.isEmpty()) return null
        BookingStatus.entries.firstOrNull {
            t == it.name.lowercase() || t == StudioArabicSearch.normalize(it.arabicLabel) || t == it.englishLabel.lowercase()
        }?.let { return it }
        return when {
            t.contains("ملغ") || t.contains("cancel") -> BookingStatus.CANCELLED
            t.contains("مكتمل") || t.contains("منته") || t.contains("انته") || t.contains("خلص") || t.contains("complet") || t.contains("finished") || t == "done" || t == "تم" || t.contains("تم التصوير") -> BookingStatus.COMPLETED
            t.contains("جاري") || t.contains("progress") -> BookingStatus.IN_PROGRESS
            t.contains("بانتظار") || t.contains("انتظار") || t.contains("معلق") || t.contains("pending") -> BookingStatus.PENDING
            t.contains("مؤكد") || t.contains("موكد") || t.contains("confirm") -> BookingStatus.CONFIRMED
            else -> null
        }
    }

    private fun statusOf(text: String, millis: Long, deposit: Double, nowMillis: Long): BookingStatus {
        val isPast = millis in 1 until BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis)
        val written = readStatus(text)
        return when {
            written != null -> written
            isPast -> BookingStatus.COMPLETED
            deposit > 0.0 -> BookingStatus.CONFIRMED
            else -> BookingStatus.PENDING
        }
    }

    private fun readMethod(text: String): PaymentMethod? {
        val t = StudioArabicSearch.normalize(text)
        if (t.isEmpty()) return null
        return when {
            t.contains("انستا") || t.contains("instapay") || t.contains("insta") -> PaymentMethod.INSTAPAY
            t.contains("فودافون") || t.contains("vodafone") -> PaymentMethod.VODAFONE_CASH
            t.contains("تحويل") || t.contains("بنك") || t.contains("bank") -> if (t.contains("بطاق")) PaymentMethod.CARD else PaymentMethod.BANK_TRANSFER
            t.contains("فيزا") || t.contains("بطاق") || t.contains("كارت") || t.contains("card") || t.contains("visa") -> PaymentMethod.CARD
            t.contains("نقد") || t.contains("كاش") || t.contains("cash") -> PaymentMethod.CASH
            else -> null
        }
    }

    private fun readStage(text: String): DeliveryStage? {
        val t = StudioArabicSearch.normalize(text)
        if (t.isEmpty()) return null
        return DeliveryStage.entries.firstOrNull {
            t == it.name.lowercase() || t == StudioArabicSearch.normalize(it.arabicLabel) || t == it.englishLabel.lowercase()
        }
    }

    private class Match(val booking: Booking, val why: ImportText, val otherClient: Boolean = false)

    /**
     * Finds the order a row is about. A receipt number decides; without one it takes the same day
     * with the same phone, or the same day with the same name when one side has no phone. A name on
     * its own never does.
     */
    private class ExistingIndex(bookings: List<Booking>, private val timeZone: TimeZone) {
        private val live = bookings.filter { it.id.isNotBlank() }
        private val byReceipt = live.filter { it.receiptNumber.isNotBlank() }.groupBy { StudioRepository.normalizeReceiptKey(it.receiptNumber) }
        private val byDay = live.filter { it.sessionDateMillis > 0L && it.statusEnum() != BookingStatus.CANCELLED }.groupBy { dayOf(it.sessionDateMillis, timeZone) }

        fun find(receipt: String, nameKey: String, phones: List<String>, day: Int): Match? {
            val phoneKeys = phones.map { StudioPhoneUtils.comparisonKey(it) }.toSet()
            fun sameName(b: Booking) = StudioArabicSearch.normalize(b.clientName) == nameKey
            fun samePhone(b: Booking) = b.resolvedPhones().any { StudioPhoneUtils.comparisonKey(it) in phoneKeys }
            if (receipt.isNotEmpty()) {
                val candidates = byReceipt[StudioRepository.normalizeReceiptKey(receipt)].orEmpty()
                candidates.firstOrNull { sameName(it) || samePhone(it) }?.let {
                    return Match(it, ImportText("نفس رقم الإيصال ($receipt) موجود في التطبيق", "Receipt number $receipt is already in the app"))
                }
                candidates.firstOrNull()?.let {
                    return Match(
                        it,
                        ImportText("رقم الإيصال $receipt مستخدم لعميل تاني (${it.clientName}). لو ضفته هياخد رقم جديد.", "Receipt number $receipt belongs to another client (${it.clientName}). If added, it gets a new number."),
                        otherClient = true
                    )
                }
            }
            if (day == 0) return null
            val sameDay = byDay[day].orEmpty()
            sameDay.firstOrNull { samePhone(it) }?.let {
                return Match(it, ImportText("نفس التليفون ونفس اليوم موجودين في التطبيق", "The same phone and day are already in the app"))
            }
            sameDay.firstOrNull { sameName(it) && (phoneKeys.isEmpty() || it.resolvedPhones().isEmpty()) }?.let {
                return Match(it, ImportText("نفس الاسم ونفس اليوم موجودين في التطبيق", "The same name and day are already in the app"))
            }
            return null
        }
    }

    private class Seen(val row: Int, val sheet: String, val why: ImportText)

    /** The same checks between the rows of the file itself. */
    private class SeenInFile {
        private val receipts = HashMap<String, Pair<Int, String>>()
        private class First(val row: Int, val sheet: String, val receipt: String, val hasPhone: Boolean)
        private val phoneDays = HashMap<String, First>()
        private val nameDays = HashMap<String, First>()

        fun findAndAdd(row: Int, sheet: String, receipt: String, nameKey: String, phones: List<String>, day: Int): Seen? {
            var found: Seen? = null
            if (receipt.isNotEmpty()) {
                val k = StudioRepository.normalizeReceiptKey(receipt)
                receipts[k]?.let { found = Seen(it.first, it.second, ImportText("نفس رقم الإيصال ($receipt)", "Same receipt number ($receipt)")) }
                receipts.putIfAbsent(k, row to sheet)
            }
            // Two receipt numbers in one file are two orders, even on one day for one client.
            fun mayRepeat(first: First) = receipt.isEmpty() || first.receipt.isEmpty()
            val here = First(row, sheet, receipt, phones.isNotEmpty())
            if (day != 0) {
                for (p in phones) {
                    val k = "$day|${StudioPhoneUtils.comparisonKey(p)}"
                    if (found == null) phoneDays[k]?.takeIf(::mayRepeat)?.let { found = Seen(it.row, it.sheet, ImportText("نفس التليفون ونفس اليوم", "Same phone and day")) }
                    phoneDays.putIfAbsent(k, here)
                }
                val k = "$day|$nameKey"
                if (found == null) nameDays[k]?.takeIf { mayRepeat(it) && (!it.hasPhone || phones.isEmpty()) }?.let {
                    found = Seen(it.row, it.sheet, ImportText("نفس الاسم ونفس اليوم", "Same name and day"))
                }
                nameDays.putIfAbsent(k, here)
            }
            return found
        }
    }

    /** A name in the file is linked to a team member only when it can be nobody else. */
    private class MemberIndex(members: List<StudioMember>) {
        private val active = members.filter { it.active && it.memberEmail.isNotBlank() }
        fun find(text: String): String? {
            if (text.isEmpty()) return null
            val t = StudioArabicSearch.normalize(text)
            return active.filter {
                it.memberEmail.trim().lowercase() == t || StudioArabicSearch.normalize(it.label) == t
            }.map { it.memberEmail.trim().lowercase() }.distinct().singleOrNull()
        }
    }
}
