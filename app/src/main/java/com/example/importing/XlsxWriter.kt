package com.example.importing

import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed interface OutCell {
    data class Text(val value: String) : OutCell
    data class Number(val value: Double) : OutCell
    /** Noon-based or timed moment, written as a real Excel date. */
    data class Moment(val millis: Long, val withTime: Boolean) : OutCell
    data object Empty : OutCell
}

data class OutSheet(val name: String, val headers: List<String>, val rows: List<List<OutCell>>, val widths: List<Int> = emptyList())

/**
 * Writes a plain .xlsx. Phones and receipt numbers go in as text, so Excel keeps their leading
 * zeros, and text can never run as a formula.
 */
object XlsxWriter {
    private const val STYLE_TEXT = 1
    private const val STYLE_HEADER = 2
    private const val STYLE_DATE = 3
    private const val STYLE_DATE_TIME = 4
    private const val STYLE_MONEY = 5
    private const val MAX_CELL_TEXT = 32_000

    fun write(sheets: List<OutSheet>, rightToLeft: Boolean, timeZone: TimeZone = TimeZone.getDefault()): ByteArray {
        require(sheets.isNotEmpty())
        val names = uniqueNames(sheets.map { it.name })
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun part(path: String, xml: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            part("[Content_Types].xml", buildString {
                append(HEAD).append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
                sheets.indices.forEach { append("<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>") }
                append("</Types>")
            })
            part("_rels/.rels", "$HEAD<Relationships xmlns=\"$REL\"><Relationship Id=\"rId1\" Type=\"$OFFICE_REL/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
            part("xl/workbook.xml", buildString {
                append(HEAD).append("<workbook xmlns=\"$MAIN\" xmlns:r=\"$OFFICE_REL\"><sheets>")
                names.forEachIndexed { i, name -> append("<sheet name=\"${escape(name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>") }
                append("</sheets></workbook>")
            })
            part("xl/_rels/workbook.xml.rels", buildString {
                append(HEAD).append("<Relationships xmlns=\"$REL\">")
                sheets.indices.forEach { append("<Relationship Id=\"rId${it + 1}\" Type=\"$OFFICE_REL/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>") }
                append("<Relationship Id=\"rId${sheets.size + 1}\" Type=\"$OFFICE_REL/styles\" Target=\"styles.xml\"/></Relationships>")
            })
            part("xl/styles.xml", STYLES)
            sheets.forEachIndexed { i, sheet -> part("xl/worksheets/sheet${i + 1}.xml", sheetXml(sheet, rightToLeft, timeZone)) }
        }
        return out.toByteArray()
    }

    private fun sheetXml(sheet: OutSheet, rightToLeft: Boolean, timeZone: TimeZone): String = buildString {
        append(HEAD).append("<worksheet xmlns=\"$MAIN\"><sheetViews><sheetView workbookViewId=\"0\"")
        if (rightToLeft) append(" rightToLeft=\"1\"")
        append("><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
        if (sheet.widths.isNotEmpty()) {
            append("<cols>")
            sheet.widths.forEachIndexed { i, w -> append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>") }
            append("</cols>")
        }
        append("<sheetData><row r=\"1\">")
        sheet.headers.forEachIndexed { c, h -> text(ref(c, 1), h, STYLE_HEADER) }
        append("</row>")
        sheet.rows.forEachIndexed { r, cells ->
            val n = r + 2
            append("<row r=\"$n\">")
            cells.forEachIndexed { c, cell ->
                when (cell) {
                    is OutCell.Text -> if (cell.value.isNotEmpty()) text(ref(c, n), cell.value, STYLE_TEXT)
                    is OutCell.Number -> append("<c r=\"${ref(c, n)}\" s=\"$STYLE_MONEY\"><v>${plain(cell.value)}</v></c>")
                    is OutCell.Moment -> append("<c r=\"${ref(c, n)}\" s=\"${if (cell.withTime) STYLE_DATE_TIME else STYLE_DATE}\"><v>${plain(serial(cell, timeZone))}</v></c>")
                    OutCell.Empty -> Unit
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun StringBuilder.text(ref: String, value: String, style: Int) {
        append("<c r=\"$ref\" s=\"$style\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${escape(value.take(MAX_CELL_TEXT))}</t></is></c>")
    }

    private fun serial(cell: OutCell.Moment, timeZone: TimeZone): Double {
        val local = Calendar.getInstance(timeZone).apply { timeInMillis = cell.millis }
        val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
        }
        val days = Math.floorDiv(day.timeInMillis, 86_400_000L) + 25_569L
        val minutes = if (cell.withTime) local.get(Calendar.HOUR_OF_DAY) * 60 + local.get(Calendar.MINUTE) else 0
        // Excel writes midnight and "no time" the same way, so a shoot at midnight goes in one second later.
        return if (cell.withTime && minutes == 0) days + 1 / 86_400.0 else days + minutes / 1440.0
    }

    private fun plain(value: Double): String = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

    private fun ref(column: Int, row: Int): String {
        var n = column + 1
        val letters = StringBuilder()
        while (n > 0) {
            letters.insert(0, 'A' + (n - 1) % 26)
            n = (n - 1) / 26
        }
        return "$letters$row"
    }

    /** Excel refuses names over 31 characters, repeated names, and these symbols. */
    private fun uniqueNames(names: List<String>): List<String> {
        val used = HashSet<String>()
        return names.map { raw ->
            val clean = raw.replace(Regex("[\\[\\]:*?/\\\\']"), " ").trim().ifBlank { "Sheet" }.take(28)
            var name = clean
            var n = 2
            while (!used.add(name.lowercase())) name = "$clean ${n++}"
            name
        }
    }

    private fun escape(raw: String): String = buildString(raw.length + 16) {
        for (ch in raw) {
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                // Control characters make Excel call the whole file damaged.
                ch < ' ' && ch != '\n' && ch != '\t' && ch != '\r' -> Unit
                ch == '\uFFFE' || ch == '\uFFFF' -> Unit
                else -> append(ch)
            }
        }
    }

    private const val HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val OFFICE_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    private const val STYLES = HEAD +
        "<styleSheet xmlns=\"$MAIN\">" +
        "<numFmts count=\"2\"><numFmt numFmtId=\"164\" formatCode=\"dd/mm/yyyy\"/><numFmt numFmtId=\"165\" formatCode=\"dd/mm/yyyy\\ hh:mm\"/></numFmts>" +
        "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>" +
        "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFF1E7D0\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
        "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"6\">" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"49\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "<xf numFmtId=\"49\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/>" +
        "<xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "<xf numFmtId=\"165\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "<xf numFmtId=\"4\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/>" +
        "</cellXfs></styleSheet>"
}
