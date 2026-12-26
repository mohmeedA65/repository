package com.example.importing

import com.example.data.StudioArabicSearch

/** The booking details a column can hold. */
enum class ImportField(val label: ImportText) {
    RECEIPT(ImportText("رقم الإيصال", "Receipt number")),
    CLIENT_NAME(ImportText("اسم العميل", "Client name")),
    PHONE(ImportText("التليفون", "Phone")),
    PHONE2(ImportText("تليفون تاني", "Second phone")),
    OCCASION(ImportText("المناسبة", "Occasion")),
    PACKAGE(ImportText("الباقة", "Package")),
    DATE(ImportText("تاريخ التصوير", "Shoot date")),
    TIME(ImportText("الوقت", "Time")),
    LOCATION(ImportText("المكان", "Place")),
    TOTAL(ImportText("الإجمالي", "Total")),
    DEPOSIT(ImportText("المدفوع", "Paid")),
    REMAINING(ImportText("المتبقي", "Remaining")),
    PHOTOGRAPHER(ImportText("المصور", "Photographer")),
    PHOTOGRAPHER_FEE(ImportText("أجر المصور", "Photographer fee")),
    PRINT_COST(ImportText("تكلفة الطباعة", "Printing cost")),
    PAYMENT_METHOD(ImportText("طريقة الدفع", "Payment method")),
    STATUS(ImportText("الحالة", "Status")),
    DELIVERY_DATE(ImportText("ميعاد التسليم", "Delivery date")),
    DELIVERY_STAGE(ImportText("مرحلة التسليم", "Delivery stage")),
    NOTES(ImportText("ملاحظات", "Notes")),
    /** Anything the app has no place for: kept in the order's notes under its own heading. */
    EXTRA_TO_NOTES(ImportText("يتكتب في الملاحظات", "Goes to notes")),
    /** Row counters and figures the app works out by itself. */
    SKIP(ImportText("مش هيتاخد", "Not imported"))
}

data class ImportColumn(val index: Int, val header: String, val field: ImportField, val sample: String)

/** One block of rows under one heading row. A sheet can hold several. */
data class ImportTable(
    val id: String,
    val sheet: String,
    val headerRow: Int,
    val columns: List<ImportColumn>,
    val rows: List<ImportRow>
) {
    val looksLikeOrders: Boolean get() = columns.any { it.field == ImportField.CLIENT_NAME }
    fun columnOf(field: ImportField): ImportColumn? = columns.firstOrNull { it.field == field }
}

object ImportColumns {
    /** Best names first: when two columns could be the same detail, the earlier name wins. */
    private val NAMES: List<Pair<ImportField, List<String>>> = listOf(
        ImportField.PHOTOGRAPHER_FEE to listOf("أجر المصور", "حساب المصور", "فلوس المصور", "تكلفة المصور", "photographer fee", "photographerfee"),
        ImportField.PRINT_COST to listOf("تكلفة الطباعة", "تكاليف الطباعة", "مصاريف الطباعة", "الطباعة", "طباعة", "print cost", "printcost", "printing cost", "printing"),
        ImportField.DELIVERY_DATE to listOf("تاريخ التسليم", "ميعاد التسليم", "موعد التسليم", "معاد التسليم", "delivery date"),
        ImportField.DELIVERY_STAGE to listOf("مرحلة التسليم", "حالة التسليم", "delivery stage"),
        ImportField.PAYMENT_METHOD to listOf("طريقة الدفع", "وسيلة الدفع", "payment method", "paid by"),
        ImportField.RECEIPT to listOf(
            "رقم الإيصال", "رقم الوصل", "الإيصال", "رقم الأوردر", "رقم الاوردر", "رقم الحجز", "رقم الطلب", "رقم الفاتورة", "كود الحجز", "كود الأوردر",
            "receipt number", "receipt no", "receipt id", "receiptid", "receipt", "order number", "order no", "order id", "booking number", "booking id", "invoice number", "invoice"
        ),
        ImportField.PHONE2 to listOf(
            "رقم تاني", "تليفون تاني", "تليفون 2", "هاتف 2", "موبايل 2", "رقم آخر", "هاتف آخر", "تليفون آخر", "هاتف إضافي", "الهاتف 2", "التليفون 2", "الموبايل 2", "رقم الهاتف 2",
            "phone 2", "phone2", "second phone", "secondary phone", "secondaryphone", "other phone", "mobile 2"
        ),
        ImportField.PHONE to listOf(
            "رقم التليفون", "رقم الهاتف", "رقم الموبايل", "رقم المحمول", "رقم العميل", "التليفون", "تليفون", "التلفون", "تلفون", "الهاتف", "هاتف", "الموبايل", "موبايل",
            "المحمول", "واتساب", "الواتساب", "الواتس", "رقم الواتس", "الهاتف 1", "phone number", "phone 1", "phone", "mobile number", "mobile", "telephone", "tel", "whatsapp", "contact"
        ),
        ImportField.PHOTOGRAPHER to listOf(
            "المصور", "اسم المصور", "مصور", "الفوتوغرافر", "العضو المسؤول", "المسؤول", "العضو", "المصورين", "photographer name", "photographer", "assigned to", "team member", "member"
        ),
        ImportField.CLIENT_NAME to listOf(
            "اسم العميل", "العميل", "اسم الزبون", "الزبون", "اسم العروسين", "العروسين", "اسم العروسة", "العروسة", "اسم العريس", "العريس", "الاسم", "اسم",
            "client name", "clientname", "client", "customer name", "customer", "full name", "bride and groom", "bride", "groom", "name"
        ),
        ImportField.DATE to listOf(
            "تاريخ التصوير", "تاريخ السيشن", "تاريخ المناسبة", "تاريخ الفرح", "تاريخ الحفلة", "تاريخ الأوردر", "ميعاد التصوير", "موعد التصوير", "معاد التصوير", "يوم التصوير",
            "event date", "eventdate", "session date", "shoot date", "wedding date", "التاريخ", "تاريخ", "الميعاد", "الموعد", "المعاد", "date", "تاريخ الحجز", "booking date"
        ),
        ImportField.TIME to listOf("وقت التصوير", "الوقت", "وقت", "الساعة", "ساعة التصوير", "event time", "eventtime", "session time", "sessiontime", "time"),
        ImportField.LOCATION to listOf(
            "مكان التصوير", "المكان", "مكان", "اللوكيشن", "لوكيشن", "الموقع", "القاعة", "قاعة", "العنوان", "location", "venue", "place", "hall", "address"
        ),
        ImportField.REMAINING to listOf("المتبقي", "الباقي", "باقي", "متبقي", "المبلغ المتبقي", "باقي الحساب", "remaining", "balance", "amount due", "due"),
        ImportField.DEPOSIT to listOf(
            "العربون", "عربون", "المدفوع", "المبلغ المدفوع", "المقدم", "مقدم", "المحصل", "الواصل", "deposit", "paid amount", "amount paid", "paid", "advance", "down payment"
        ),
        ImportField.TOTAL to listOf(
            "الإجمالي", "إجمالي المبلغ", "المبلغ الإجمالي", "إجمالي", "المبلغ الكلي", "المبلغ", "السعر", "سعر الباقة", "القيمة", "الحساب", "grand total", "total amount", "totalamount", "total", "price", "amount"
        ),
        ImportField.STATUS to listOf("الحالة", "حالة الحجز", "حالة الأوردر", "status", "booking status"),
        ImportField.PACKAGE to listOf(
            "الباقة", "باقة", "الباكدج", "الباكيدج", "البكدج", "باكدج", "العرض", "نوع السيشن", "السيشن", "الخدمة", "package name", "package", "offer", "session type", "service"
        ),
        ImportField.OCCASION to listOf("المناسبة", "مناسبة", "نوع المناسبة", "نوع الحفلة", "النوع", "occasion", "event type", "event", "type"),
        ImportField.NOTES to listOf("ملاحظات", "الملاحظات", "ملاحظة", "ملحوظة", "ملحوظات", "تفاصيل", "notes", "note", "comments", "comment", "details"),
        ImportField.SKIP to listOf("م", "مسلسل", "#", "ت", "serial", "no", "s/n", "صافي الربح", "صافي ربح الحجز", "الربح", "net profit", "netprofit", "profit", "تم دفع المصور")
    )

    private val BY_NAME: Map<String, Pair<ImportField, Int>> = buildMap {
        for ((field, names) in NAMES) names.forEachIndexed { rank, name -> putIfAbsent(key(name), field to rank) }
    }

    /** "الإجمالي (ج.م):" and "الاجمالي" are the same heading. */
    internal fun key(header: String): String {
        val noUnit = header.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        return StudioArabicSearch.normalize(ImportCellText.clean(noUnit))
            .replace(Regex("[:*_\\-.،,؟?]+"), " ").replace(Regex(" +"), " ").trim()
            .ifEmpty { ImportCellText.clean(header) }
    }

    private fun known(header: String): Pair<ImportField, Int>? = BY_NAME[key(header)]

    private fun isHeaderRow(row: ImportRow): Boolean {
        val texts = row.cells.values
        if (texts.any { it.kind == CellKind.NUMBER || it.kind == CellKind.DATE }) return false
        val fields = texts.mapNotNull { known(it.text)?.first }.filter { it != ImportField.SKIP }.toSet()
        return fields.size >= 3 || (fields.size == 2 && ImportField.CLIENT_NAME in fields)
    }

    /**
     * Splits a sheet into its tables. Each heading row starts a table, unless it repeats the
     * headings of the one before it (a new month under the same headings).
     */
    fun tablesOf(sheet: ImportSheet): List<ImportTable> {
        if (sheet.rows.isEmpty()) return emptyList()
        val headerIndexes = sheet.rows.indices.filter { isHeaderRow(sheet.rows[it]) }
        if (headerIndexes.isEmpty()) return listOf(table(sheet, null, sheet.rows, 0))
        val tables = ArrayList<ImportTable>()
        headerIndexes.forEachIndexed { n, at ->
            val end = headerIndexes.getOrNull(n + 1) ?: sheet.rows.size
            val header = sheet.rows[at]
            val body = sheet.rows.subList(at + 1, end)
            val previous = tables.lastOrNull()
            val same = previous != null && previous.columns.filter { it.header.isNotEmpty() }.map { it.index to key(it.header) } ==
                header.cells.toSortedMap().map { it.key to key(it.value.text) }
            if (same) tables[tables.lastIndex] = previous.copy(rows = previous.rows + body) else tables += table(sheet, header, body, n)
        }
        return tables
    }

    private fun table(sheet: ImportSheet, header: ImportRow?, rows: List<ImportRow>, n: Int): ImportTable {
        val indexes = (header?.cells?.keys.orEmpty() + rows.flatMap { it.cells.keys }).toSortedSet()
        val best = HashMap<ImportField, Pair<Int, Int>>() // field -> (column, rank)
        val found = HashMap<Int, ImportField>()
        for (i in indexes) {
            val (field, rank) = header?.cells?.get(i)?.let { known(it.text) } ?: continue
            if (field == ImportField.SKIP) { found[i] = field; continue }
            val current = best[field]
            if (current == null || rank < current.second) best[field] = i to rank
        }
        best.forEach { (field, at) -> found[at.first] = field }
        // A second phone column that was also called "phone".
        val spare = indexes.filter { it !in found && header?.cells?.get(it)?.let { c -> known(c.text)?.first } == ImportField.PHONE }
        if (ImportField.PHONE2 !in best) spare.firstOrNull()?.let { found[it] = ImportField.PHONE2 }

        val columns = indexes.map { i ->
            val name = header?.cells?.get(i)?.text.orEmpty()
            val values = rows.asSequence().mapNotNull { it.cells[i] }
            val sample = values.firstOrNull()?.text.orEmpty()
            val field = found[i] ?: if (ImportField.PHONE !in best && looksLikePhones(values.take(30).toList())) {
                best[ImportField.PHONE] = i to 0
                ImportField.PHONE
            } else {
                ImportField.EXTRA_TO_NOTES
            }
            ImportColumn(i, name, field, sample.take(60))
        }
        return ImportTable("${sheet.name}#$n", sheet.name, header?.number ?: 0, columns, rows)
    }

    private fun looksLikePhones(cells: List<ImportCell>): Boolean {
        if (cells.size < 2) return false
        val phones = cells.count { cell ->
            ImportPhones.parse(cell.text).valueOrNull()?.firstOrNull()?.let { it.startsWith("01") && it.length == 11 } == true
        }
        return phones * 10 >= cells.size * 7
    }

    /** The person picked what a column holds; a detail can only come from one column. */
    fun remap(table: ImportTable, columnIndex: Int, field: ImportField): ImportTable {
        val single = field != ImportField.EXTRA_TO_NOTES && field != ImportField.SKIP
        return table.copy(columns = table.columns.map { c ->
            when {
                c.index == columnIndex -> c.copy(field = field)
                single && c.field == field -> c.copy(field = ImportField.EXTRA_TO_NOTES)
                else -> c
            }
        })
    }

    /** What the file itself shows about how it writes dates; null when it never shows it, or shows both. */
    fun provenDateOrder(tables: List<ImportTable>): DateOrder? {
        val proofs = dateTexts(tables).mapNotNull { (ImportDates.parse(it) as? DateRead.Value)?.provesOrder }.toSet()
        return proofs.singleOrNull()
    }

    fun ambiguousDates(tables: List<ImportTable>): Int =
        dateTexts(tables).count { ImportDates.parse(it) is DateRead.Ambiguous }

    private fun dateTexts(tables: List<ImportTable>): Sequence<String> = tables.asSequence()
        .filter { it.looksLikeOrders }
        .flatMap { t ->
            val col = t.columnOf(ImportField.DATE)?.index
            if (col == null) emptySequence() else t.rows.asSequence().mapNotNull { r -> r.cells[col]?.takeIf { it.kind == CellKind.TEXT }?.text }
        }
}
