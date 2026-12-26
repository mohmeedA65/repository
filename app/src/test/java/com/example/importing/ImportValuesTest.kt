package com.example.importing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ImportValuesTest {
    private fun money(raw: Any?) = ImportMoney.parse(raw)
    private fun date(raw: String, order: DateOrder? = null) = ImportDates.parse(raw, order)
    private fun day(raw: String, order: DateOrder? = null) = (date(raw, order) as? DateRead.Value)?.date?.display()

    @Test
    fun `amounts are read the way people write them`() {
        val expected = mapOf(
            "5000" to 5000.0, "1,500" to 1500.0, "1 500" to 1500.0, "1\u00A0500" to 1500.0, "٥٠٠٠" to 5000.0,
            "٥٬٠٠٠" to 5000.0, "5000 ج.م" to 5000.0, "5000 جنيه" to 5000.0, "EGP 2,500.50" to 2500.5,
            "1.500,50" to 1500.5, "1,234,567" to 1234567.0, "1.234.567" to 1234567.0, "2500.5" to 2500.5,
            "4999.9999999999" to 5000.0, "0" to 0.0, "12,5" to 12.5, "L.E. 300" to 300.0
        )
        expected.forEach { (raw, want) -> assertEquals(raw, want, money(raw).valueOrNull() ?: -1.0, 0.0001) }
        assertEquals(1500.0, money(1500).valueOrNull()!!, 0.0)
    }

    @Test
    fun `amounts that can be read two ways or are not amounts are refused, never guessed`() {
        listOf("5.000", "12.500", "5 آلاف", "abc", "-500", "(500)", "#REF!", "#VALUE!", "15 00", "1,50,000", "0,500", "999999999", "5000/2000")
            .forEach { assertTrue(it, money(it) is CellRead.Bad) }
        listOf("", "  ", "-", "—", null, "لا يوجد").forEach { assertTrue("$it", money(it) is CellRead.Blank) }
    }

    @Test
    fun `phones keep their leading zero and damaged ones are refused`() {
        fun phones(raw: String) = ImportPhones.parse(raw).valueOrNull()
        assertEquals(listOf("01012345678"), phones("01012345678"))
        assertEquals(listOf("01012345678"), phones("1012345678"))
        assertEquals(listOf("01012345678"), phones("1012345678.0"))
        assertEquals(listOf("01012345678"), phones("1.012345678E9"))
        assertEquals(listOf("01012345678"), phones("٠١٠١٢٣٤٥٦٧٨"))
        assertEquals(listOf("01012345678"), phones("010 1234 5678"))
        assertEquals(listOf("+201012345678"), phones("+20 101 234 5678"))
        assertEquals(listOf("01012345678", "01198765432"), phones("01012345678 / 01198765432"))
        assertEquals(listOf("01012345678", "01198765432"), phones("01012345678\n01198765432"))
        assertEquals(listOf("01012345678", "01198765432"), phones("01012345678 01198765432"))
        assertEquals(listOf("0223456789"), phones("0223456789"))
        listOf("1.01235E+09", "0101234567", "123", "#N/A", "010123456789").forEach {
            assertTrue(it, ImportPhones.parse(it) is CellRead.Bad)
        }
        assertTrue(ImportPhones.parse(" - ") is CellRead.Blank)
    }

    @Test
    fun `clear dates are read whatever their style`() {
        listOf(
            "15/08/2026", "15-08-2026", "15.8.2026", "2026-08-15", "2026/8/15", "15/08/26", "١٥/٠٨/٢٠٢٦",
            "15 أغسطس 2026", "15 August 2026", "15-Aug-26", "Aug 15, 2026", "السبت 15/8/2026", "الجمعة، 15 اغسطس 2026", "08/15/2026"
        ).forEach { assertEquals(it, "15/08/2026", day(it)) }
        assertEquals("05/05/2027", day("05/05/2027"))
    }

    @Test
    fun `a date that can be read two ways is never guessed`() {
        val read = date("04/05/2027") as DateRead.Ambiguous
        assertEquals("04/05/2027", read.dayFirst.display())
        assertEquals("05/04/2027", read.monthFirst.display())
        assertEquals("04/05/2027", day("04/05/2027", DateOrder.DAY_FIRST))
        assertEquals("05/04/2027", day("04/05/2027", DateOrder.MONTH_FIRST))
        assertEquals(DateOrder.DAY_FIRST, (date("15/08/2026") as DateRead.Value).provesOrder)
        assertEquals(DateOrder.MONTH_FIRST, (date("08/15/2026") as DateRead.Value).provesOrder)
        // The day proves itself even when the rest of the file is the other way round.
        assertEquals("15/08/2026", day("15/08/2026", DateOrder.MONTH_FIRST))
    }

    @Test
    fun `impossible and unreadable dates are refused`() {
        listOf("31/02/2026", "15/15/2026", "قريبًا", "15 مايو", "15/08", "2026", "#VALUE!", "15/08/1026", "00/05/2026").forEach {
            assertTrue(it, date(it) is DateRead.Bad)
        }
        assertTrue(date("") is DateRead.Blank)
    }

    @Test
    fun `dates carry their time when it is written`() {
        val evening = (date("15/08/2026 06:30 م") as DateRead.Value).date
        assertEquals(18 to 30, evening.hour to evening.minute)
        val iso = (date("2026-08-15T18:30:00") as DateRead.Value).date
        assertEquals(18 to 30, iso.hour to iso.minute)
        val none = (date("15/08/2026") as DateRead.Value).date
        assertTrue(!none.hasTime)
        val cairo = TimeZone.getTimeZone("Africa/Cairo")
        val cal = Calendar.getInstance(cairo).apply { timeInMillis = none.toMillis(cairo) }
        assertEquals(12, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(15, cal.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun `times need morning or evening unless they are 24-hour`() {
        fun time(raw: String) = ImportDates.parseTime(raw)
        assertEquals(18 to 30, time("6:30 م").valueOrNull())
        assertEquals(18 to 30, time("18:30").valueOrNull())
        assertEquals(18 to 0, time("6 مساءً").valueOrNull())
        assertEquals(10 to 0, time("10 AM").valueOrNull())
        assertEquals(0 to 15, time("12:15 ص").valueOrNull())
        assertEquals(12 to 0, time("12:00 PM").valueOrNull())
        listOf("6:30", "بعد العصر", "25:00", "6").forEach { assertTrue(it, time(it) is CellRead.Bad) }
    }

    @Test
    fun `excel day counts become the same calendar day everywhere`() {
        assertEquals("15/08/2026", ImportDates.fromExcelSerial(46249.0)?.display())
        assertEquals("15/08/2026", ImportDates.fromExcelSerial(46249.0 - 1462.0, date1904 = true)?.display())
        val withTime = ImportDates.fromExcelSerial(46249.770833333336)!!
        assertEquals(18 to 30, withTime.hour to withTime.minute)
        assertNull(ImportDates.fromExcelSerial(5.0))
    }
}
