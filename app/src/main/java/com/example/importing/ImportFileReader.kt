package com.example.importing

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

enum class CellKind { TEXT, NUMBER, DATE, TIME, ERROR }

/** One filled cell. [text] is what a person reads in the file; [date] is set when Excel itself says it is a date. */
data class ImportCell(
    val text: String,
    val kind: CellKind = CellKind.TEXT,
    val number: Double? = null,
    val date: ReadDate? = null
)

/** [number] is the row number as Excel shows it. Only filled cells are kept. */
data class ImportRow(val number: Int, val cells: Map<Int, ImportCell>)

data class ImportSheet(val name: String, val rows: List<ImportRow>)

data class ImportWorkbook(val sheets: List<ImportSheet>)

/** The file can't be read; [text] says why in words the user can act on. */
class ImportFileException(val text: ImportText, cause: Throwable? = null) : Exception(text.en, cause)

object ImportFileReader {
    const val MAX_FILE_BYTES = 20 * 1024 * 1024
    const val MAX_ROWS = 20_000

    fun read(fileName: String, bytes: ByteArray): ImportWorkbook {
        if (bytes.isEmpty()) fail("الملف فاضي", "The file is empty")
        if (bytes.size > MAX_FILE_BYTES) fail("الملف أكبر من 20 ميجا", "The file is larger than 20 MB")
        val workbook = when {
            startsWith(bytes, 0x50, 0x4B) -> XlsxReader.read(bytes)
            // Old Excel files and Excel files locked with a password both start like this.
            startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0) -> fail(
                "الملف ده Excel قديم (xls) أو عليه باسورد. افتحه في Excel واحفظه باسم جديد من نوع xlsx من غير باسورد.",
                "This is an old Excel file (xls) or it has a password. Open it in Excel and save it as xlsx without a password."
            )
            startsWith(bytes, 0x25, 0x50, 0x44, 0x46) || startsWith(bytes, 0x89, 0x50) || startsWith(bytes, 0xFF, 0xD8) ->
                fail("الملف ده مش جدول Excel. اختار ملف xlsx أو csv.", "This is not a spreadsheet. Choose an xlsx or csv file.")
            else -> CsvReader.read(fileName, bytes)
        }
        if (workbook.sheets.all { it.rows.isEmpty() }) fail("الملف مفيهوش بيانات", "The file has no data")
        return workbook
    }

    private fun startsWith(bytes: ByteArray, vararg magic: Int): Boolean =
        bytes.size >= magic.size && magic.indices.all { (bytes[it].toInt() and 0xFF) == magic[it] }

    internal fun fail(ar: String, en: String, cause: Throwable? = null): Nothing =
        throw ImportFileException(ImportText(ar, en), cause)

    internal fun tooManyRows(): Nothing =
        fail("الملف فيه أكتر من $MAX_ROWS صف. قسّمه على أكتر من ملف.", "The file has more than $MAX_ROWS rows. Split it into smaller files.")
}

internal object CsvReader {
    fun read(fileName: String, bytes: ByteArray): ImportWorkbook {
        val text = decode(bytes)
        if (text.any { it == '\u0000' }) {
            ImportFileReader.fail("الملف ده مش جدول Excel. اختار ملف xlsx أو csv.", "This is not a spreadsheet. Choose an xlsx or csv file.")
        }
        val rows = parse(text, detectSeparator(text)).mapNotNull { (number, cells) ->
            val filled = LinkedHashMap<Int, ImportCell>()
            cells.forEachIndexed { i, raw ->
                // Our own export writes '=... with a quote so Excel never runs it as a formula.
                val value = if (raw.length > 1 && raw[0] == '\'' && raw[1] in "=+-@") raw.drop(1) else raw
                if (value.isNotBlank()) filled[i] = ImportCell(value.trim())
            }
            if (filled.isEmpty()) null else ImportRow(number, filled)
        }
        return ImportWorkbook(listOf(ImportSheet(fileName.substringBeforeLast('.').ifBlank { "CSV" }, rows)))
    }

    private fun decode(bytes: ByteArray): String {
        fun at(i: Int) = bytes.getOrNull(i)?.toInt()?.and(0xFF)
        if (at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (at(0) == 0xFF && at(1) == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (at(0) == 0xFE && at(1) == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        return runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrElse {
            // What Excel on an Arabic Windows saves when you pick plain "CSV".
            if (Charset.isSupported("windows-1256")) String(bytes, Charset.forName("windows-1256")) else String(bytes, Charsets.UTF_8)
        }
    }

    /** The separator that appears most outside quotes in the first lines. */
    private fun detectSeparator(text: String): Char {
        if (text.startsWith("sep=", ignoreCase = true) && text.length > 4) return text[4]
        val counts = linkedMapOf(',' to 0, ';' to 0, '\t' to 0)
        var quoted = false
        var lines = 0
        for (ch in text) {
            when {
                ch == '"' -> quoted = !quoted
                quoted -> Unit
                ch == '\n' -> if (++lines >= 15) break
                counts.containsKey(ch) -> counts[ch] = counts.getValue(ch) + 1
            }
        }
        return counts.entries.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.key ?: ','
    }

    /** Rows with the line each one starts on. Quoted cells may hold separators, quotes and new lines. */
    private fun parse(text: String, separator: Char): List<Pair<Int, List<String>>> {
        val rows = ArrayList<Pair<Int, List<String>>>()
        var cells = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var rowNumber = 1
        var i = 0
        fun endRow() {
            cells.add(cell.toString())
            cell.setLength(0)
            if (cells.any { it.isNotBlank() }) {
                if (rows.size >= ImportFileReader.MAX_ROWS) ImportFileReader.tooManyRows()
                rows.add(rowNumber to cells)
            }
            cells = ArrayList()
            rowNumber++
        }
        while (i < text.length) {
            val ch = text[i]
            when {
                quoted && ch == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                quoted && ch == '"' -> quoted = false
                quoted -> cell.append(ch)
                ch == '"' && cell.isBlank() -> { cell.setLength(0); quoted = true }
                ch == separator -> { cells.add(cell.toString()); cell.setLength(0) }
                ch == '\r' -> if (text.getOrNull(i + 1) != '\n') endRow()
                ch == '\n' -> endRow()
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || cells.isNotEmpty()) endRow()
        return rows
    }
}

/** Reads .xlsx files directly: a zip of XML files. Values are taken exactly as Excel stored them. */
internal object XlsxReader {
    /** Small files can unpack to gigabytes on purpose; stop long before the phone runs out of memory. */
    private const val MAX_UNPACKED_BYTES = 150L * 1024 * 1024

    fun read(bytes: ByteArray): ImportWorkbook {
        val parts = try {
            unzip(bytes)
        } catch (e: ZipException) {
            damaged(e)
        } catch (e: java.io.EOFException) {
            damaged(e)
        } catch (e: IllegalArgumentException) {
            damaged(e)
        }
        val workbookXml = parts["xl/workbook.xml"] ?: ImportFileReader.fail(
            "الملف ده مش Excel سليم. افتحه في Excel واحفظه تاني من نوع xlsx.",
            "This is not a valid Excel file. Open it in Excel and save it again as xlsx."
        )
        try {
            val targets = parts["xl/_rels/workbook.xml.rels"]?.let { relations(it) }.orEmpty()
            val book = WorkbookHandler().also { parse(workbookXml, it) }
            val strings = parts["xl/sharedStrings.xml"]?.let { xml -> StringsHandler().also { parse(xml, it) }.strings }.orEmpty()
            val styles = parts["xl/styles.xml"]?.let { xml -> StylesHandler().also { parse(xml, it) }.formats() }.orEmpty()
            var rowsLeft = ImportFileReader.MAX_ROWS
            val sheets = book.sheets.mapNotNull { (name, relation) ->
                val target = targets[relation] ?: return@mapNotNull null
                val xml = parts[resolve(target)] ?: return@mapNotNull null
                val handler = SheetHandler(strings, styles, book.date1904, rowsLeft)
                parse(xml, handler)
                val rows = handler.rows()
                rowsLeft -= rows.size
                ImportSheet(name, rows)
            }
            return ImportWorkbook(sheets)
        } catch (e: ImportFileException) {
            throw e
        } catch (e: Exception) {
            damaged(e)
        }
    }

    private fun damaged(cause: Throwable): Nothing = ImportFileReader.fail(
        "الملف تالف أو ناقص. افتحه في Excel واحفظه تاني، وبعدين اختاره.",
        "The file is damaged or incomplete. Open it in Excel, save it again, then choose it.",
        cause
    )

    private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
        val wanted = HashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.removePrefix("/").replace('\\', '/')
                val keep = !entry.isDirectory && name.startsWith("xl/") && (name.endsWith(".xml") || name.endsWith(".rels"))
                val out = if (keep) ByteArrayOutputStream() else null
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > MAX_UNPACKED_BYTES) ImportFileReader.fail("الملف كبير أوي. قسّمه على أكتر من ملف.", "The file is too big. Split it into smaller files.")
                    out?.write(buffer, 0, n)
                }
                if (out != null) wanted[name] = out.toByteArray()
            }
        }
        return wanted
    }

    private fun resolve(target: String): String {
        if (target.startsWith("/")) return target.removePrefix("/")
        return if (target.startsWith("xl/")) target else "xl/${target.removePrefix("./")}"
    }

    private fun parse(xml: ByteArray, handler: DefaultHandler) {
        // Spreadsheets never need a DTD; refusing it closes entity-expansion and outside-file tricks.
        if (declaresDoctype(xml)) throw IllegalArgumentException("DTD in spreadsheet")
        val parser = SAXParserFactory.newInstance().newSAXParser()
        // The parser says so itself too, whatever encoding the file claims.
        parser.setProperty("http://xml.org/sax/properties/lexical-handler", object : DefaultHandler2() {
            override fun startDTD(name: String?, publicId: String?, systemId: String?) = throw SAXException("DTD in spreadsheet")
        })
        parser.parse(InputSource(ByteArrayInputStream(xml)), handler)
    }

    /** Looks through the whole part, skipping zero bytes so UTF-16 can't hide it. */
    private fun declaresDoctype(xml: ByteArray): Boolean {
        val wanted = "<!DOCTYPE"
        var matched = 0
        for (byte in xml) {
            val c = byte.toInt()
            if (c == 0) continue
            matched = when {
                c == wanted[matched].code -> matched + 1
                c == '<'.code -> 1
                else -> 0
            }
            if (matched == wanted.length) return true
        }
        return false
    }

    private fun relations(xml: ByteArray): Map<String, String> {
        val map = HashMap<String, String>()
        parse(xml, object : DefaultHandler() {
            override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
                if (qName.substringAfter(':') == "Relationship") map[a.getValue("Id").orEmpty()] = a.getValue("Target").orEmpty()
            }
        })
        return map
    }

    private class WorkbookHandler : DefaultHandler() {
        val sheets = ArrayList<Pair<String, String>>()
        var date1904 = false
        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            when (qName.substringAfter(':')) {
                "sheet" -> {
                    val relation = (0 until a.length).firstOrNull { a.getQName(it).substringAfter(':') == "id" && a.getQName(it).contains(':') }
                        ?.let { a.getValue(it) }.orEmpty()
                    sheets += a.getValue("name").orEmpty() to relation
                }
                "workbookPr" -> date1904 = a.getValue("date1904").let { it == "1" || it.equals("true", ignoreCase = true) }
            }
        }
    }

    private class StringsHandler : DefaultHandler() {
        val strings = ArrayList<String>()
        private val current = StringBuilder()
        private var inText = false
        private var inPhonetic = false
        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            when (qName.substringAfter(':')) {
                "si" -> current.setLength(0)
                "rPh" -> inPhonetic = true
                "t" -> inText = !inPhonetic
            }
        }
        override fun characters(ch: CharArray, start: Int, length: Int) { if (inText) current.append(ch, start, length) }
        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName.substringAfter(':')) {
                "t" -> inText = false
                "rPh" -> inPhonetic = false
                "si" -> strings += current.toString()
            }
        }
    }

    /** How a number looks in Excel, as far as reading it back needs. */
    data class NumberStyle(val isDate: Boolean, val isTimeOnly: Boolean, val zeroPad: Int)

    private class StylesHandler : DefaultHandler() {
        private val custom = HashMap<Int, String>()
        private val cellFormats = ArrayList<Int>()
        private var inCellXfs = false
        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            when (qName.substringAfter(':')) {
                "numFmt" -> a.getValue("numFmtId")?.toIntOrNull()?.let { custom[it] = a.getValue("formatCode").orEmpty() }
                "cellXfs" -> inCellXfs = true
                "xf" -> if (inCellXfs) cellFormats += a.getValue("numFmtId")?.toIntOrNull() ?: 0
            }
        }
        override fun endElement(uri: String?, localName: String?, qName: String) {
            if (qName.substringAfter(':') == "cellXfs") inCellXfs = false
        }
        fun formats(): List<NumberStyle> = cellFormats.map { id ->
            val code = custom[id]
            if (code != null) styleOf(code) else NumberStyle(
                isDate = id in 14..22 || id in 27..36 || id in 45..47 || id in 50..58,
                isTimeOnly = id in 18..21 || id in 45..47,
                zeroPad = 0
            )
        }
        private fun styleOf(code: String): NumberStyle {
            val first = code.substringBefore(';')
            val bare = first.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\\\."), "").replace(Regex("\\[(?![hms]+])[^]]*]", RegexOption.IGNORE_CASE), "")
            val lower = bare.lowercase()
            val hasDay = lower.contains('d') || lower.contains('y')
            val hasClock = lower.contains('h') || lower.contains("s") && lower.contains(':')
            val zeros = Regex("0{2,}").matchEntire(bare.trim())?.value?.length ?: 0
            return NumberStyle(isDate = (hasDay || hasClock || lower == "mmm" || lower == "mmmm") && lower != "general", isTimeOnly = hasClock && !hasDay, zeroPad = zeros)
        }
    }

    private class SheetHandler(
        private val strings: List<String>,
        private val styles: List<NumberStyle>,
        private val date1904: Boolean,
        private val maxRows: Int
    ) : DefaultHandler() {
        private val rows = LinkedHashMap<Int, LinkedHashMap<Int, ImportCell>>()
        private val merges = ArrayList<IntArray>()
        private var row = 0
        private var col = -1
        private var type = ""
        private var style = 0
        private var hasFormula = false
        private var collecting = false
        private var value: String? = null
        private val text = StringBuilder()

        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            when (qName.substringAfter(':')) {
                "row" -> { row = a.getValue("r")?.toIntOrNull() ?: (row + 1); col = -1 }
                "c" -> {
                    col = a.getValue("r")?.let { columnOf(it) } ?: (col + 1)
                    type = a.getValue("t").orEmpty()
                    style = a.getValue("s")?.toIntOrNull() ?: 0
                    hasFormula = false
                    value = null
                    text.setLength(0)
                }
                "v", "t" -> { collecting = true; if (qName.substringAfter(':') == "v") text.setLength(0) }
                "f" -> hasFormula = true
                "mergeCell" -> a.getValue("ref")?.let { ref -> range(ref)?.let { merges += it } }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) { if (collecting) text.append(ch, start, length) }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            when (qName.substringAfter(':')) {
                "v", "t" -> { collecting = false; value = text.toString() }
                "c" -> store()
            }
        }

        private fun store() {
            val raw = value
            val cell = when {
                raw == null || (raw.isBlank() && !hasFormula) ->
                    if (hasFormula && raw == null) ImportCell("معادلة من غير نتيجة", CellKind.ERROR) else null
                type == "s" -> strings.getOrNull(raw.trim().toIntOrNull() ?: -1)?.takeIf { it.isNotBlank() }?.let { ImportCell(it.trim()) }
                type == "e" -> ImportCell(raw.trim(), CellKind.ERROR)
                type == "str" || type == "inlineStr" -> raw.takeIf { it.isNotBlank() }?.let { ImportCell(it.trim()) }
                type == "b" -> ImportCell(if (raw.trim() == "1") "نعم" else "لا")
                type == "d" -> ImportCell(raw.trim())
                else -> number(raw.trim())
            } ?: return
            val line = rows.getOrPut(row) {
                if (rows.size >= maxRows) ImportFileReader.tooManyRows()
                LinkedHashMap()
            }
            line[col] = cell
        }

        private fun number(raw: String): ImportCell {
            val exact = raw.toBigDecimalOrNull() ?: return ImportCell(raw)
            val number = exact.toDouble()
            val look = styles.getOrNull(style)
            if (look?.isDate == true) {
                if (number >= 0.0 && number < 1.0 && look.isTimeOnly) {
                    val minutes = Math.round(number * 1440.0).toInt() % 1440
                    return ImportCell("%02d:%02d".format(java.util.Locale.US, minutes / 60, minutes % 60), CellKind.TIME, number)
                }
                val date = ImportDates.fromExcelSerial(number, date1904)
                if (date != null) return ImportCell(date.display(), CellKind.DATE, number, date)
            }
            // 1012345678 must never turn into 1.012345678E9 or 1012345678.0
            val plain = plainText(exact)
            val padded = if (look != null && look.zeroPad > 0 && plain.all { it.isDigit() }) plain.padStart(look.zeroPad, '0') else plain
            return ImportCell(padded, CellKind.NUMBER, number)
        }

        private fun plainText(exact: BigDecimal): String {
            val stripped = exact.stripTrailingZeros()
            return (if (stripped.scale() < 0) stripped.setScale(0) else stripped).toPlainString()
        }

        /** A merged cell belongs to every row it covers, so its value is read for each of them. */
        fun rows(): List<ImportRow> {
            for ((firstRow, firstCol, lastRow, lastCol) in merges.map { listOf(it[0], it[1], it[2], it[3]) }) {
                val source = rows[firstRow]?.get(firstCol) ?: continue
                if (firstCol != lastCol || lastRow - firstRow > 1000) continue
                for (r in firstRow + 1..lastRow) rows[r]?.putIfAbsent(firstCol, source)
            }
            return rows.entries.filter { it.value.isNotEmpty() }.sortedBy { it.key }.map { ImportRow(it.key, it.value) }
        }

        private fun columnOf(ref: String): Int {
            var n = 0
            for (ch in ref) {
                if (ch !in 'A'..'Z') break
                n = n * 26 + (ch - 'A' + 1)
            }
            return n - 1
        }

        private fun range(ref: String): IntArray? {
            val from = ref.substringBefore(':')
            val to = ref.substringAfter(':', from)
            val r1 = from.filter { it.isDigit() }.toIntOrNull() ?: return null
            val r2 = to.filter { it.isDigit() }.toIntOrNull() ?: return null
            return intArrayOf(r1, columnOf(from), r2, columnOf(to))
        }
    }
}
