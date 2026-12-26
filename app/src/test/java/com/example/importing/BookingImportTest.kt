package com.example.importing

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.StudioMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BookingImportTest {
    private val now = millis(2026, 12, 26, 10)
    private val receipts = generateSequence(1) { it + 1 }.map { "FS-NEW$it" }.iterator()

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, min, 0) }.timeInMillis

    private fun csv(text: String, name: String = "orders.csv") = ImportFileReader.read(name, text.toByteArray())
    private fun tables(book: ImportWorkbook) = book.sheets.flatMap { ImportColumns.tablesOf(it) }
    private fun plan(
        book: ImportWorkbook,
        existing: List<Booking> = emptyList(),
        order: DateOrder? = null,
        members: List<StudioMember> = emptyList(),
        deleted: List<String> = emptyList()
    ) = BookingImportPlanner.plan(tables(book), existing, members, order, now, deletedReceipts = deleted)

    private fun commit(plan: ImportPlan, actions: Map<String, RowAction> = emptyMap(), taken: List<String> = emptyList(), send: Boolean = false) =
        ImportCommit.build(plan, actions, taken, send, markPendingSync = false, nowMillis = now) { receipts.next() }

    private fun existing(
        id: String = "b1", receipt: String = "1001", name: String = "منى أحمد", phone: String = "01012345678",
        day: Long = millis(2027, 5, 15), total: Double = 5000.0, deposit: Double = 1000.0, status: BookingStatus = BookingStatus.CONFIRMED
    ) = Booking(
        id = id, receiptNumber = receipt, clientName = name, clientPhone = phone, sessionDateMillis = day, hasExplicitTime = false,
        totalAmount = total, depositAmount = deposit, packageName = "فرح", status = status.name
    )

    // ---- Reading files -------------------------------------------------------------------------

    /** A raw .xlsx the way Excel lays it out: shared strings, styles, gaps, errors and merges. */
    private fun rawXlsx(sheet: String, shared: List<String> = emptyList(), date1904: Boolean = false, extra: Map<String, String> = emptyMap()): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            fun part(path: String, xml: String) { zip.putNextEntry(ZipEntry(path)); zip.write(xml.toByteArray()); zip.closeEntry() }
            part("xl/workbook.xml", "<workbook xmlns:r=\"x\"><workbookPr${if (date1904) " date1904=\"1\"" else ""}/><sheets><sheet name=\"ورقة1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>")
            part("xl/_rels/workbook.xml.rels", "<Relationships><Relationship Id=\"rId1\" Target=\"worksheets/sheet1.xml\"/></Relationships>")
            part("xl/sharedStrings.xml", "<sst>" + shared.joinToString("") { "<si><t>$it</t></si>" } + "</sst>")
            part("xl/styles.xml", "<styleSheet><numFmts><numFmt numFmtId=\"164\" formatCode=\"[\$-409]d\\-mmm\\-yy;@\"/><numFmt numFmtId=\"165\" formatCode=\"00000000000\"/><numFmt numFmtId=\"166\" formatCode=\"#,##0.00\\ &quot;ج.م.&quot;\"/></numFmts><cellStyleXfs><xf numFmtId=\"14\"/></cellStyleXfs><cellXfs><xf numFmtId=\"0\"/><xf numFmtId=\"14\"/><xf numFmtId=\"164\"/><xf numFmtId=\"165\"/><xf numFmtId=\"166\"/><xf numFmtId=\"20\"/></cellXfs></styleSheet>")
            part("xl/worksheets/sheet1.xml", sheet)
            extra.forEach { (k, v) -> part(k, v) }
        }
        return out.toByteArray()
    }

    @Test
    fun `an excel file keeps phones, dates, times, amounts and row numbers as they are`() {
        val book = ImportFileReader.read(
            "a.xlsx",
            rawXlsx(
                shared = listOf("اسم العميل", "التليفون", "تاريخ التصوير", "الوقت", "الإجمالي", "منى أحمد", "هبة علي"),
                sheet = """<worksheet><sheetData>
                    <row r="3"><c r="A3" t="s"><v>0</v></c><c r="B3" t="s"><v>1</v></c><c r="C3" t="s"><v>2</v></c><c r="D3" t="s"><v>3</v></c><c r="E3" t="s"><v>4</v></c></row>
                    <row r="5"><c r="A5" t="s"><v>5</v></c><c r="B5" s="3"><v>1012345678</v></c><c r="C5" s="1"><v>46522</v></c><c r="D5" s="5"><v>0.770833333333333</v></c><c r="E5" s="4"><v>5500.5</v></c></row>
                    <row r="9"><c r="A9" t="s"><v>6</v></c><c r="B9"><v>1.112345678E9</v></c><c r="C9" s="2"><v>46523</v></c><c r="E9" t="e"><v>#REF!</v></c></row>
                </sheetData></worksheet>"""
            )
        )
        val plan = plan(book)
        assertEquals(listOf(5, 9), plan.rows.map { it.number })
        val first = plan.rows[0]
        assertEquals(RowState.READY, first.state)
        assertEquals("01012345678", first.booking!!.clientPhone)
        assertEquals(millis(2027, 5, 15, 18, 30), first.booking!!.sessionDateMillis)
        assertTrue(first.booking!!.hasExplicitTime)
        assertEquals(5500.5, first.booking!!.totalAmount, 0.0)
        assertEquals(RowState.ERROR, plan.rows[1].state)
        assertTrue(plan.rows[1].problems.any { it.text.ar.contains("#REF!") })
    }

    private fun resource(name: String) = javaClass.getResourceAsStream("/importing/$name")!!.readBytes()

    @Test
    fun `files saved by Excel itself read exactly as they look`() {
        val plan = plan(ImportFileReader.read("excel-real.xlsx", resource("excel-real.xlsx")))
        val rows = plan.rows.associateBy { "${it.sheet}:${it.number}" }
        assertEquals(setOf("May:3", "May:5", "May:6", "June 2027:2", "June 2027:3"), rows.keys)
        with(rows.getValue("May:3")) {
            assertEquals(problems.toString(), RowState.READY, state)
            assertEquals("0007", booking!!.receiptNumber)
            assertEquals("منى أحمد", booking!!.clientName)
            assertEquals("01012345678", booking!!.clientPhone)
            assertEquals(millis(2027, 5, 4), booking!!.sessionDateMillis)
            assertEquals(12500.0, booking!!.totalAmount, 0.0)
            assertEquals(2500.5, booking!!.depositAmount, 0.0)
        }
        with(rows.getValue("May:5").booking!!) {
            assertEquals("8", receiptNumber)
            assertEquals("01112345678", clientPhone)
            assertEquals(millis(2027, 5, 15, 18, 30), sessionDateMillis)
        }
        assertEquals(RowState.NOT_ORDER, rows.getValue("May:6").state)
        with(rows.getValue("June 2027:2").booking!!) {
            assertEquals(millis(2027, 6, 2), sessionDateMillis)
            assertEquals(7000.0, totalAmount, 0.0)
            assertEquals("Nile Hall", location)
        }
        // =1/0 in the date cell
        assertEquals(RowState.ERROR, rows.getValue("June 2027:3").state)

        for (name in listOf("excel-utf8.csv", "excel-unicode.txt")) {
            val text = ImportFileReader.read(name, resource(name))
            assertEquals(name, 1, plan(text).ambiguousDates)
            val answered = plan(text, order = DateOrder.DAY_FIRST).rows
            assertEquals(name, listOf(2, 4, 5), answered.map { it.number })
            assertEquals(name, "0007", answered[0].booking!!.receiptNumber)
            assertEquals(name, 12500.0, answered[0].booking!!.totalAmount, 0.0)
            assertEquals(name, millis(2027, 5, 15), answered[1].booking!!.sessionDateMillis)
        }
        for (name in listOf("excel-old.xls", "excel-locked.xlsx")) {
            val refused = runCatching { ImportFileReader.read(name, resource(name)) }.exceptionOrNull()
            assertTrue(name, (refused as ImportFileException).text.en.contains("password"))
        }
    }

    @Test
    fun `a merged cell belongs to every row it covers`() {
        val book = ImportFileReader.read(
            "a.xlsx",
            rawXlsx(
                """<worksheet><sheetData>
                    <row r="1"><c r="A1" t="inlineStr"><is><t>التاريخ</t></is></c><c r="B1" t="inlineStr"><is><t>الاسم</t></is></c><c r="C1" t="inlineStr"><is><t>المبلغ</t></is></c></row>
                    <row r="2"><c r="A2" s="1"><v>46522</v></c><c r="B2" t="inlineStr"><is><t>منى</t></is></c><c r="C2"><v>5000</v></c></row>
                    <row r="3"><c r="A3"/><c r="B3" t="inlineStr"><is><t>هبة</t></is></c><c r="C3"><v>6000</v></c></row>
                </sheetData><mergeCells><mergeCell ref="A2:A3"/></mergeCells></worksheet>"""
            )
        )
        val rows = plan(book).rows
        assertEquals(listOf(millis(2027, 5, 15), millis(2027, 5, 15)), rows.map { it.booking!!.sessionDateMillis })
    }

    @Test
    fun `files that are not spreadsheets are refused with a reason`() {
        val cases = mapOf(
            "empty" to ByteArray(0),
            "old xls or password" to byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 1, 2),
            "pdf" to "%PDF-1.7".toByteArray(),
            "image" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47),
            "word file" to ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { it.putNextEntry(ZipEntry("word/document.xml")); it.closeEntry() } }.toByteArray(),
            "cut off" to rawXlsx("<worksheet><sheetData/></worksheet>").copyOf(300),
            "broken xml" to rawXlsx("<worksheet><sheetData><row r=\"1\"><c r=\"A1\">"),
            "doctype" to rawXlsx("<!DOCTYPE x [<!ENTITY a \"b\">]><worksheet><sheetData/></worksheet>"),
            "no rows" to rawXlsx("<worksheet><sheetData/></worksheet>"),
            "binary" to byteArrayOf(1, 0, 2, 0, 3)
        )
        for ((name, bytes) in cases) {
            try {
                ImportFileReader.read("x.xlsx", bytes)
                fail("$name was accepted")
            } catch (e: ImportFileException) {
                assertTrue(name, e.text.ar.isNotBlank() && e.text.en.isNotBlank())
            }
        }
    }

    @Test
    fun `csv files open whatever their separator and encoding`() {
        val lines = "اسم العميل;الهاتف;تاريخ الفرح;المبلغ\r\n\"منى; أحمد\";01012345678;15/05/2027;\"5,000\"\r\n"
        val encodings = listOf(
            lines.toByteArray(Charsets.UTF_8),
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + lines.toByteArray(Charsets.UTF_8),
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + lines.toByteArray(Charsets.UTF_16LE),
            lines.toByteArray(charset("windows-1256")),
            lines.replace("\"5,000\"", "5000").replace("; أحمد", " أحمد").replace(';', '\t').toByteArray()
        )
        encodings.forEachIndexed { i, bytes ->
            val row = plan(ImportFileReader.read("x.csv", bytes)).rows.single()
            assertEquals("encoding $i", RowState.READY, row.state)
            assertEquals(5000.0, row.booking!!.totalAmount, 0.0)
            assertEquals(2, row.number)
        }
        val multiline = csv("الاسم,الهاتف,التاريخ,المبلغ,ملاحظات\nمنى,01012345678,15/05/2027,5000,\"سطر\nتاني \"\"مهم\"\"\"\nهبة,01112345678,16/05/2027,6000,\n")
        assertEquals("سطر\nتاني \"مهم\"", plan(multiline).rows[0].booking!!.notes)
        assertEquals(2, plan(multiline).rows.size)
    }

    // ---- Columns -------------------------------------------------------------------------------

    @Test
    fun `different headings lead to the same details and unknown columns are kept in the notes`() {
        val book = csv(
            "كشف حجوزات مايو\n\nم,العروسة,موبايل,معاد التصوير,القاعة,السعر (ج.م),عربون,الباقي,لون الفستان\n" +
                "1,منى أحمد,01012345678,15/05/2027,قاعة اللؤلؤة,5000,1000,4000,أبيض\n"
        )
        val table = tables(book).single()
        assertEquals(3, table.headerRow)
        assertEquals(ImportField.SKIP, table.columns[0].field)
        assertEquals(ImportField.EXTRA_TO_NOTES, table.columns.last().field)
        val row = plan(book).rows.single()
        assertEquals(4, row.number)
        assertEquals(RowState.READY, row.state)
        with(row.booking!!) {
            assertEquals("منى أحمد", clientName)
            assertEquals("قاعة اللؤلؤة", location)
            assertEquals(5000.0, totalAmount, 0.0)
            assertEquals(1000.0, depositAmount, 0.0)
            assertEquals("لون الفستان: أبيض", notes)
        }
    }

    @Test
    fun `every sheet and every table in it is read`() {
        val book = ImportWorkbook(
            listOf(
                csv("الاسم,الهاتف,التاريخ,المبلغ\nمنى,01012345678,15/05/2027,5000\nالإجمالي,,,5000\n\nالاسم,الهاتف,التاريخ,المبلغ\nهبة,01112345678,16/06/2027,6000").sheets[0].copy(name = "مايو"),
                csv("المصروف,التصنيف,التاريخ,المبلغ,ملاحظات\nإيجار,إيجار,01/05/2027,3000,").sheets[0].copy(name = "مصاريف"),
                csv("Client name,Phone,Date,Total\nSara,01212345678,2027-07-20,7000").sheets[0].copy(name = "يوليو")
            )
        )
        val plan = plan(book)
        assertEquals(listOf("منى", "الإجمالي", "هبة", "Sara"), plan.rows.map { it.title })
        assertEquals(1, plan.count(RowState.NOT_ORDER))
        assertEquals(3, plan.count(RowState.READY))
        assertFalse(tables(book)[1].looksLikeOrders)
    }

    @Test
    fun `a file without headings can be mapped by hand`() {
        val book = csv("منى,01012345678,15/05/2027,5000\nهبة,01112345678,16/05/2027,6000")
        var table = tables(book).single()
        assertFalse(table.looksLikeOrders)
        assertEquals(2, table.rows.size)
        assertEquals(ImportField.PHONE, table.columns[1].field)
        table = ImportColumns.remap(table, 0, ImportField.CLIENT_NAME)
        table = ImportColumns.remap(table, 2, ImportField.DATE)
        table = ImportColumns.remap(table, 3, ImportField.TOTAL)
        val plan = BookingImportPlanner.plan(listOf(table), emptyList(), emptyList(), null, now)
        assertEquals(2, plan.count(RowState.READY))
        // One detail comes from one column only.
        assertEquals(ImportField.EXTRA_TO_NOTES, ImportColumns.remap(table, 1, ImportField.CLIENT_NAME).columns[0].field)
    }

    // ---- Dates ---------------------------------------------------------------------------------

    @Test
    fun `ambiguous dates wait for an answer unless the file itself gives it`() {
        val unclear = csv("الاسم,الهاتف,التاريخ,المبلغ\nمنى,01012345678,04/05/2027,5000")
        val asked = plan(unclear)
        assertEquals(1, asked.ambiguousDates)
        assertNull(asked.dateOrder)
        assertEquals(RowState.ERROR, asked.rows.single().state)
        assertEquals(0, commit(asked).size)
        assertEquals(millis(2027, 5, 4), plan(unclear, order = DateOrder.DAY_FIRST).rows.single().booking!!.sessionDateMillis)
        assertEquals(millis(2027, 4, 5), plan(unclear, order = DateOrder.MONTH_FIRST).rows.single().booking!!.sessionDateMillis)

        val proven = plan(csv("الاسم,الهاتف,التاريخ,المبلغ\nمنى,01012345678,04/05/2027,5000\nهبة,01112345678,25/05/2027,6000"))
        assertEquals(DateOrder.DAY_FIRST, proven.dateOrder)
        assertTrue(proven.dateOrderFromFile)
        assertEquals(millis(2027, 5, 4), proven.rows[0].booking!!.sessionDateMillis)

        // A file that mixes both ways proves nothing.
        assertNull(plan(csv("الاسم,الهاتف,التاريخ,المبلغ\nأ,01012345678,04/05/2027,5000\nب,01112345678,25/05/2027,6000\nج,01212345678,05/25/2027,6000")).dateOrder)
    }

    // ---- Missing and wrong values --------------------------------------------------------------

    @Test
    fun `incomplete rows are shown and left out, wrong rows can never be saved`() {
        val plan = plan(
            csv(
                "رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ,المدفوع,المتبقي\n" +
                    "1,منى,01012345678,15/05/2027,5000,1000,4000\n" + // fine
                    "2,هبة,,16/05/2027,6000,,\n" + // no phone
                    "3,سارة,01212345678,,7000,,\n" + // no date
                    "4,,01512345678,17/05/2027,7000,,\n" + // no name
                    "5,نور,01098765432,31/02/2027,7000,,\n" + // impossible date
                    "6,ليلى,01198765432,18/05/2027,5.000,,\n" + // unclear amount
                    "7,ريم,0109876,19/05/2027,5000,,\n" + // short phone
                    "8,دينا,01298765432,20/05/2027,5000,6000,\n" + // paid more than the price
                    "9,هنا,01598765432,21/05/2027,5000,1000,3000\n" // sums don't match
            )
        )
        assertEquals(
            listOf(
                RowState.READY, RowState.REVIEW, RowState.REVIEW, RowState.ERROR, RowState.ERROR, RowState.ERROR,
                RowState.REVIEW, RowState.REVIEW, RowState.REVIEW
            ),
            plan.rows.map { it.state }
        )
        assertTrue(plan.rows[6].booking!!.notes.contains("0109876"))
        assertEquals("", plan.rows[6].booking!!.clientPhone)
        assertEquals(listOf("1"), commit(plan).creates.map { it.receiptNumber })
        // Asking to add a row with an error changes nothing.
        val forced = commit(plan, plan.rows.associate { it.key to RowAction.ADD })
        assertEquals(6, forced.creates.size)
        assertTrue(forced.creates.none { it.clientName in listOf("", "نور", "ليلى") })
    }

    // ---- Duplicates ----------------------------------------------------------------------------

    @Test
    fun `a name on its own never makes a duplicate`() {
        val plan = plan(csv("الاسم,الهاتف,التاريخ,المبلغ\nمنى أحمد,01112345678,20/06/2027,5000"), listOf(existing()))
        assertEquals(RowState.READY, plan.rows.single().state)
        // Same name, same day, but a different phone: two different people.
        assertEquals(RowState.READY, plan(csv("الاسم,الهاتف,التاريخ,المبلغ\nمنى أحمد,01112345678,15/05/2027,5000"), listOf(existing())).rows.single().state)
    }

    @Test
    fun `the same order is recognised by receipt, or by phone and day`() {
        val same = plan(csv("رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ,المدفوع\n١٠٠١,منى احمد,1012345678,15/05/2027,5000,1000"), listOf(existing()))
        assertEquals(RowState.SAME, same.rows.single().state)

        val changed = plan(csv("الاسم,الهاتف,التاريخ,المبلغ,المدفوع,المكان\nأم منى,01012345678,15/05/2027,6000,,"), listOf(existing()))
        val row = changed.rows.single()
        assertEquals(RowState.DUPLICATE, row.state)
        assertEquals("b1", row.existing!!.id)
        assertEquals(listOf(ImportField.CLIENT_NAME, ImportField.TOTAL), row.changes.map { it.field })
        // Left alone unless the person picks something.
        assertEquals(0, commit(changed).size)
        val update = commit(changed, mapOf(row.key to RowAction.UPDATE)).updates.single()
        assertEquals(6000.0, update.after.totalAmount, 0.0)
        // The empty paid and place cells did not wipe anything.
        assertEquals(1000.0, update.after.depositAmount, 0.0)
        assertEquals("01012345678", update.after.clientPhone)
        // Or a separate order, with a number of its own.
        assertEquals("أم منى", commit(changed, mapOf(row.key to RowAction.ADD)).creates.single().clientName)
    }

    @Test
    fun `a receipt number that belongs to someone else never touches their order`() {
        val plan = plan(csv("رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ\n1001,كريم حسن,01112345678,20/06/2027,9000"), listOf(existing()))
        val row = plan.rows.single()
        assertEquals(RowState.DUPLICATE, row.state)
        assertEquals(listOf(RowAction.SKIP, RowAction.ADD), row.allowed)
        val added = commit(plan, mapOf(row.key to RowAction.ADD, "x" to RowAction.UPDATE), taken = listOf("1001"))
        assertTrue(added.updates.isEmpty())
        assertTrue(added.creates.single().receiptNumber.startsWith("FS-NEW"))
    }

    @Test
    fun `rows repeated inside the file are caught`() {
        val plan = plan(
            csv(
                "رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ\n1,منى,01012345678,15/05/2027,5000\n1,منى,01012345678,15/05/2027,5000\n" +
                    ",منى,01012345678,15/05/2027,5000\n,منى,01012345678,16/05/2027,5000"
            )
        )
        assertEquals(listOf(RowState.READY, RowState.DUPLICATE, RowState.DUPLICATE, RowState.READY), plan.rows.map { it.state })
        assertEquals(2, plan.rows[1].sameAsRow)
        val all = commit(plan, plan.rows.associate { it.key to RowAction.ADD }).creates.map { it.receiptNumber }
        assertEquals(4, all.toSet().size)
        assertEquals("1", all[0])
    }

    @Test
    fun `closed orders are never changed by a file`() {
        for (status in listOf(BookingStatus.COMPLETED, BookingStatus.CANCELLED)) {
            val plan = plan(csv("رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ\n1001,منى أحمد,01012345678,15/05/2027,9000"), listOf(existing(status = status)))
            assertFalse(RowAction.UPDATE in plan.rows.single().allowed)
            assertEquals(0, commit(plan, mapOf(plan.rows.single().key to RowAction.UPDATE)).size)
        }
    }

    @Test
    fun `an order deleted before is not brought back silently`() {
        val plan = plan(csv("رقم الإيصال,الاسم,الهاتف,التاريخ,المبلغ\n77,منى,01012345678,15/05/2027,5000"), deleted = listOf("77"))
        assertEquals(RowState.REVIEW, plan.rows.single().state)
        assertEquals(0, commit(plan).size)
    }

    // ---- What gets saved -----------------------------------------------------------------------

    @Test
    fun `photographers get the orders only when asked`() {
        val members = listOf(StudioMember(memberEmail = "Karim@test.com", label = "كريم"), StudioMember(memberEmail = "x@test.com", label = "سارة", active = false))
        val plan = plan(
            csv("الاسم,الهاتف,التاريخ,المبلغ,المصور,أجر المصور\nمنى,01012345678,15/05/2027,5000,كريم,700\nهبة,01112345678,15/05/2020,5000,كريم,700\nنور,01212345678,16/05/2027,5000,سارة,700"),
            members = members
        )
        assertEquals(listOf("karim@test.com", "karim@test.com", null), plan.rows.map { it.photographerEmail })
        assertTrue(commit(plan).creates.all { it.assignedEmails.isEmpty() && it.photographerFee == 700.0 })
        val sent = commit(plan, send = true).creates
        assertEquals(listOf("karim@test.com"), sent[0].assignedEmails)
        assertEquals(mapOf("karim@test.com" to 700.0), sent[0].crewFees)
        assertTrue("a finished order is not sent", sent[1].assignedEmails.isEmpty())
        assertEquals("كريم", sent[1].photographerName)
    }

    @Test
    fun `past orders come in finished and money keeps its date`() {
        val creates = commit(plan(csv("الاسم,الهاتف,التاريخ,المبلغ,المدفوع,الحالة\nمنى,01012345678,15/05/2025,5000,5000,\nهبة,01112345678,15/05/2027,5000,500,\nنور,01212345678,16/05/2027,5000,,\nريم,01512345678,16/05/2027,5000,,ملغي"))).creates
        assertEquals(listOf("COMPLETED", "CONFIRMED", "PENDING", "CANCELLED"), creates.map { it.status })
        assertEquals(millis(2025, 5, 15), creates[0].paymentRecords().single().dateMillis)
        assertEquals(now, creates[1].paymentRecords().single().dateMillis)
        assertTrue(creates[2].paymentRecords().isEmpty())
    }

    @Test
    fun `an exported file reads back as the same orders`() {
        val orders = listOf(
            existing().copy(clientPhone2 = "01198765432", occasionType = "خطوبة", location = "قاعة <A&B>", notes = "=1+1\nسطر تاني", photographerName = "كريم", photographerFee = 500.0, printCost = 250.5, deliveryDate = "01/06/2027"),
            existing(id = "b2", receipt = "0007", name = "هبة", phone = "+201112345678", day = millis(2027, 6, 20, 18, 30), deposit = 6000.0, total = 6000.0).copy(hasExplicitTime = true, paymentMethod = "INSTAPAY"),
            existing(id = "b3", receipt = "9", name = "قديم", phone = "01212345678", day = millis(2025, 1, 3), status = BookingStatus.COMPLETED).copy(deliveryStage = "DELIVERED")
        )
        val book = ImportFileReader.read("x.xlsx", BookingExcelFiles.export(orders, emptyList()))
        val again = plan(book, orders).rows
        assertEquals(again.joinToString { "${it.duplicateReason} ${it.changes} ${it.sameAsRow}" }, listOf(RowState.SAME, RowState.SAME, RowState.SAME), again.map { it.state })
        val back = commit(plan(book)).creates.associateBy { it.receiptNumber }
        assertEquals(setOf("1001", "0007", "9"), back.keys)
        assertEquals("01198765432", back.getValue("1001").clientPhone2)
        assertEquals("قاعة <A&B>", back.getValue("1001").location)
        assertEquals(250.5, back.getValue("1001").printCost, 0.0)
        assertEquals(millis(2027, 6, 20, 18, 30), back.getValue("0007").sessionDateMillis)
        assertEquals("INSTAPAY", back.getValue("0007").paymentMethod)
        assertEquals("DELIVERED", back.getValue("9").deliveryStage)
        assertNotNull(BookingExcelFiles.problems(plan(book, orders)))
    }

    @Test
    fun `the older csv report can be read back too`() {
        val text = com.example.data.StudioCsvExporter.buildCsvContent(listOf(existing(phone = "+201012345678")), emptyList(), "ج.م", "مايو 2027")
        val plan = plan(csv(text))
        assertEquals(1, plan.count(RowState.READY))
        assertEquals("+201012345678", plan.rows.first { it.state == RowState.READY }.booking!!.clientPhone)
    }

    @Test
    fun `a file with thousands of rows is checked quickly`() {
        val rows = (1..10_000).map { i -> listOf(OutCell.Text("$i"), OutCell.Text("عميل $i"), OutCell.Text("010%08d".format(i)), OutCell.Moment(millis(2027, 1 + i % 12, 1 + i % 28), false), OutCell.Number(5000.0)) }
        val bytes = XlsxWriter.write(listOf(OutSheet("كبير", listOf("رقم الإيصال", "الاسم", "الهاتف", "التاريخ", "المبلغ"), rows)), true, TimeZone.getDefault())
        val current = (1..5_000).map { existing(id = "e$it", receipt = "$it", name = "عميل $it", phone = "010%08d".format(it), day = millis(2027, 1 + it % 12, 1 + it % 28), deposit = 0.0) }
        val started = System.nanoTime()
        val plan = plan(ImportFileReader.read("big.xlsx", bytes), current)
        val ms = (System.nanoTime() - started) / 1_000_000
        println("10,000 rows read and checked in $ms ms")
        assertEquals(5_000, plan.count(RowState.SAME))
        assertEquals(5_000, plan.count(RowState.READY))
        assertTrue("took $ms ms", ms < 20_000)
        try {
            val tooMany = "الاسم,الهاتف\n" + (1..20_001).joinToString("\n") { "أ,1" }
            csv(tooMany)
            fail("too many rows accepted")
        } catch (e: ImportFileException) {
            assertTrue(e.text.en.contains("20000"))
        }
    }
}
