package com.example.importing

import com.example.data.StudioArabicSearch
import com.example.data.StudioDigits
import com.example.data.StudioPhoneUtils
import com.example.ui.i18n.AppLocalization
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone

/** A message in both languages, so the logic never depends on the language of the moment. */
data class ImportText(val ar: String, val en: String) {
    fun localized(): String = AppLocalization.tr(ar, en)
}

/** What a cell says: nothing, something readable, or something the app refuses to guess. */
sealed interface CellRead<out T> {
    data object Blank : CellRead<Nothing>
    data class Value<T>(val value: T) : CellRead<T>
    data class Bad(val reason: ImportText) : CellRead<Nothing>
}

fun <T> CellRead<T>.valueOrNull(): T? = (this as? CellRead.Value<T>)?.value

internal object ImportCellText {
    private val INVISIBLE = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val SPACES = Regex("[\\s\\u00A0\\u202F\\u2007]+")
    private val PLACEHOLDERS = setOf("-", "--", "---", "—", "–", "_", ".", "nan", "null", "undefined", "n/a", "لا يوجد", "لايوجد", "مفيش")

    /** Latin digits, no invisible marks, single spaces. The words themselves are never changed. */
    fun clean(raw: String): String =
        SPACES.replace(INVISIBLE.replace(StudioDigits.normalizeToLatin(raw), ""), " ").trim()

    /** Like [clean], but for free text: the digits stay the way they were written. */
    fun tidy(raw: String): String = SPACES.replace(INVISIBLE.replace(raw, ""), " ").trim()

    /** Like [tidy], but keeps the line breaks of a note. */
    fun tidyLines(raw: String): String =
        raw.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { tidy(it) }.filter { it.isNotEmpty() }.joinToString("\n")

    fun isBlankOrPlaceholder(cleaned: String): Boolean = cleaned.isEmpty() || cleaned.lowercase() in PLACEHOLDERS

    fun isExcelError(cleaned: String): Boolean =
        cleaned.startsWith("#") && cleaned.length > 1 && (cleaned.endsWith("!") || cleaned.endsWith("?") || cleaned.uppercase() == "#N/A")

    fun excelError(raw: String) = ImportText("الخلية فيها خطأ من Excel ($raw)", "The cell has an Excel error ($raw)")
}

/** Reads amounts. Anything that can be read two ways is refused, never rounded to a guess. */
object ImportMoney {
    const val MAX = 100_000_000.0

    private val CURRENCY = Regex("(جنيها|جنيه|جنية|ج\\s*\\.\\s*م\\.?|egp|l\\.?e\\.?|usd|sar|aed|ريال|درهم|دولار|[£$€])", RegexOption.IGNORE_CASE)
    private val PLAIN = Regex("""\d+""")
    private val SPACED = Regex("""[1-9]\d{0,2}( \d{3})+([.,]\d{1,2})?""")
    private val COMMA_GROUPS = Regex("""[1-9]\d{0,2}(,\d{3})+(\.\d{1,2})?""")
    private val DOT_GROUPS = Regex("""[1-9]\d{0,2}(\.\d{3}){2,}(,\d{1,2})?|[1-9]\d{0,2}\.\d{3},\d{1,2}""")
    private val DECIMAL = Regex("""\d+[.,]\d{1,2}""")
    private val LONG_DECIMAL = Regex("""\d+\.\d{4,}|\d{4,}\.\d{3}|0\.\d+""")
    private val DOT_THREE = Regex("""\d{1,3}[.,]\d{3}""")

    fun parse(raw: Any?): CellRead<Double> {
        if (raw is Number) return ofNumber(raw.toDouble(), raw.toString())
        val text = ImportCellText.clean(raw?.toString().orEmpty())
        if (ImportCellText.isBlankOrPlaceholder(text)) return CellRead.Blank
        if (ImportCellText.isExcelError(text)) return CellRead.Bad(ImportCellText.excelError(text))
        val t = CURRENCY.replace(text, " ").trim().replace(Regex(" +"), " ")
        if (t.startsWith("-") || t.endsWith("-") || (t.startsWith("(") && t.endsWith(")"))) return negative(text)
        val plain = when {
            PLAIN.matches(t) -> t
            SPACED.matches(t) -> t.replace(" ", "").replace(',', '.')
            COMMA_GROUPS.matches(t) -> t.replace(",", "")
            DOT_GROUPS.matches(t) -> t.replace(".", "").replace(',', '.')
            DECIMAL.matches(t) -> t.replace(',', '.')
            LONG_DECIMAL.matches(t) -> t
            DOT_THREE.matches(t) -> return CellRead.Bad(
                ImportText("المبلغ «$text» ممكن يتقري بطريقتين، اكتبه من غير نقط", "“$text” can be read two ways; write it without dots")
            )
            else -> return CellRead.Bad(ImportText("«$text» مش مبلغ واضح", "“$text” is not a clear amount"))
        }
        val number = plain.toDoubleOrNull()
            ?: return CellRead.Bad(ImportText("«$text» مش مبلغ واضح", "“$text” is not a clear amount"))
        return ofNumber(number, text)
    }

    private fun ofNumber(number: Double, shown: String): CellRead<Double> = when {
        number.isNaN() || number.isInfinite() ->
            CellRead.Bad(ImportText("«$shown» مش مبلغ واضح", "“$shown” is not a clear amount"))
        number < 0.0 -> negative(shown)
        number > MAX -> CellRead.Bad(ImportText("المبلغ «$shown» كبير بشكل مش طبيعي", "The amount “$shown” is too large"))
        else -> CellRead.Value(BigDecimal.valueOf(number).setScale(2, RoundingMode.HALF_UP).toDouble())
    }

    private fun negative(shown: String) =
        CellRead.Bad(ImportText("المبلغ «$shown» بالسالب", "The amount “$shown” is negative"))
}

/** Reads one or more phone numbers from a cell, putting back the zero Excel removes. */
object ImportPhones {
    private val SPLIT = Regex("""\s*[/\\|,;\n\r]+\s*|\s+-\s+|\s+و\s*(?=[0+])""")
    private val SCIENTIFIC = Regex("""(\d)(?:\.(\d+))?E\+?(\d{1,2})""", RegexOption.IGNORE_CASE)
    private val TRAILING_ZERO_DECIMAL = Regex("""(\d+)\.0+""")
    private val TWO_MOBILES = Regex("""(?<!\d)(01\d{9})\s*(01\d{9})(?!\d)""")

    fun parse(raw: String): CellRead<List<String>> {
        // The split needs the line breaks, so they are kept until after it.
        val keepsLines = raw.replace("\r\n", "\n").replace('\r', '\n').replace("\n", " / ")
        val text = ImportCellText.clean(keepsLines)
        if (ImportCellText.isBlankOrPlaceholder(text)) return CellRead.Blank
        if (ImportCellText.isExcelError(text)) return CellRead.Bad(ImportCellText.excelError(text))
        val spaced = TWO_MOBILES.replace(text, "$1 / $2")
        val phones = ArrayList<String>()
        for (part in SPLIT.split(spaced)) {
            if (part.isBlank()) continue
            val one = single(part) ?: return CellRead.Bad(
                ImportText("رقم التليفون «$part» ناقص أو مش واضح", "The phone “$part” is incomplete or unclear")
            )
            if (phones.none { StudioPhoneUtils.comparisonKey(it) == StudioPhoneUtils.comparisonKey(one) }) phones += one
        }
        return if (phones.isEmpty()) CellRead.Blank else CellRead.Value(phones)
    }

    private fun single(part: String): String? {
        val compact = part.trim()
        SCIENTIFIC.matchEntire(compact)?.let { m ->
            // 1.01235E+09 has already lost digits; only a full one can be trusted.
            val digits = m.groupValues[1] + m.groupValues[2]
            if (digits.length < m.groupValues[3].toInt() + 1) return null
            return single(BigDecimal(compact.uppercase()).toBigInteger().toString())
        }
        TRAILING_ZERO_DECIMAL.matchEntire(compact)?.let { return single(it.groupValues[1]) }
        val phone = StudioPhoneUtils.cleanSinglePhone(compact)
        val digits = phone.filter { it.isDigit() }
        val isShortMobile = !phone.startsWith("+") && digits.startsWith("01") && digits.length != 11
        return phone.takeIf { digits.length in 7..15 && !isShortMobile }
    }
}

enum class DateOrder { DAY_FIRST, MONTH_FIRST }

data class ReadDate(val year: Int, val month: Int, val day: Int, val hour: Int? = null, val minute: Int? = null) {
    val hasTime: Boolean get() = hour != null

    /** Days without an hour sit at noon, the way the rest of the app stores them. */
    fun toMillis(timeZone: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(timeZone).apply {
            clear()
            set(year, month - 1, day, hour ?: 12, minute ?: 0, 0)
        }.timeInMillis

    fun display(): String = "%02d/%02d/%04d".format(java.util.Locale.US, day, month, year)

    companion object {
        fun isReal(year: Int, month: Int, day: Int): Boolean {
            if (month !in 1..12 || day < 1) return false
            val days = when (month) {
                2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
                4, 6, 9, 11 -> 30
                else -> 31
            }
            return day <= days
        }
    }
}

sealed interface DateRead {
    data object Blank : DateRead
    /** [provesOrder] tells which way round the file writes its dates, when this one shows it. */
    data class Value(val date: ReadDate, val provesOrder: DateOrder? = null) : DateRead
    data class Ambiguous(val dayFirst: ReadDate, val monthFirst: ReadDate) : DateRead
    data class Bad(val reason: ImportText) : DateRead
}

/** Reads dates. 04/05/2027 stays [DateRead.Ambiguous] until the file or the person says which is which. */
object ImportDates {
    private val YEARS = 2000..2100
    private val TIME = Regex(
        """(\d{1,2}):(\d{2})(?::\d{2}(?:\.\d+)?)?\s*(am|pm|صباحا|صباحً?ا?|مساءً?|مساء|ص|م)?(?=\s|$|z)""",
        RegexOption.IGNORE_CASE
    )
    private val HOUR_ONLY = Regex("""(\d{1,2})\s*(am|pm|صباحا|صباحً?ا?|مساءً?|مساء|ص|م)""", RegexOption.IGNORE_CASE)
    private val NUMERIC = Regex("""(\d{1,4})\s*[/\-.\\]\s*(\d{1,2})\s*[/\-.\\]\s*(\d{1,4})""")
    private val DAY_NAME_YEAR = Regex("""(\d{1,2})\s*[-/ ]?\s*([^\d\s\-/,.][^\d\-/,.]*?)\s*[-/ ,.]?\s*(\d{2}|\d{4})""")
    private val NAME_DAY_YEAR = Regex("""([^\d\s\-/,.][^\d\-/,.]*?)\s+(\d{1,2})\s*,?\s+(\d{4})""")
    private val WEEKDAYS = Regex(
        "(يوم\\s+)?(السبت|الاحد|الاثنين|الاتنين|الثلاثاء|التلات|الاربعاء|الاربع|الخميس|الجمعه|" +
            "saturday|sunday|monday|tuesday|wednesday|thursday|friday|(?:sat|sun|mon|tue|wed|thu|fri)(?=[\\s,]))"
    )
    private val MONTHS: Map<String, Int> = buildMap {
        fun put(month: Int, vararg names: String) = names.forEach { put(StudioArabicSearch.normalize(it), month) }
        put(1, "يناير", "كانون الثاني", "january", "jan")
        put(2, "فبراير", "شباط", "february", "feb")
        put(3, "مارس", "آذار", "march", "mar")
        put(4, "أبريل", "إبريل", "نيسان", "april", "apr")
        put(5, "مايو", "أيار", "may")
        put(6, "يونيو", "يونيه", "حزيران", "june", "jun")
        put(7, "يوليو", "يوليه", "تموز", "july", "jul")
        put(8, "أغسطس", "اغسطس", "آب", "august", "aug")
        put(9, "سبتمبر", "أيلول", "september", "sep", "sept")
        put(10, "أكتوبر", "تشرين الأول", "october", "oct")
        put(11, "نوفمبر", "تشرين الثاني", "november", "nov")
        put(12, "ديسمبر", "كانون الأول", "december", "dec")
    }

    fun parse(raw: String, order: DateOrder? = null): DateRead {
        val shown = ImportCellText.clean(raw)
        if (ImportCellText.isBlankOrPlaceholder(shown)) return DateRead.Blank
        if (ImportCellText.isExcelError(shown)) return DateRead.Bad(ImportCellText.excelError(shown))
        var text = StudioArabicSearch.normalize(shown).lowercase()
        text = WEEKDAYS.replace(text, " ").replace("الموافق", " ").replace("الساعه", " ")
        text = Regex("""(?<=\d)t(?=\d)""").replace(text, " ")

        var time: Pair<Int, Int>? = null
        val timeMatch = TIME.find(text)
        if (timeMatch != null) {
            val read = clock(timeMatch.groupValues[1].toInt(), timeMatch.groupValues[2].toInt(), timeMatch.groupValues[3])
                ?: return unclear(shown)
            time = read
            text = text.removeRange(timeMatch.range)
        }
        text = text.trim(' ', '،', ',', '-', '·', '•', '@', 'z').replace(Regex(" +"), " ")

        NUMERIC.matchEntire(text)?.let { m -> return numeric(m.groupValues[1], m.groupValues[2], m.groupValues[3], time, order, shown) }
        DAY_NAME_YEAR.matchEntire(text)?.let { m ->
            val month = MONTHS[m.groupValues[2].trim()] ?: return unclear(shown)
            return real(year(m.groupValues[3]), month, m.groupValues[1].toInt(), time, null, shown)
        }
        NAME_DAY_YEAR.matchEntire(text)?.let { m ->
            val month = MONTHS[m.groupValues[1].trim()] ?: return unclear(shown)
            return real(year(m.groupValues[3]), month, m.groupValues[2].toInt(), time, null, shown)
        }
        return unclear(shown)
    }

    private fun numeric(a: String, b: String, c: String, time: Pair<Int, Int>?, order: DateOrder?, shown: String): DateRead {
        if (a.length == 4) return real(a.toInt(), b.toInt(), c.toIntOrNull() ?: 0, time, null, shown)
        if (a.length > 2 || (c.length != 2 && c.length != 4)) return unclear(shown)
        val first = a.toInt()
        val second = b.toInt()
        val year = year(c)
        return when {
            first > 12 && second > 12 -> unclear(shown)
            first > 12 -> real(year, second, first, time, DateOrder.DAY_FIRST, shown)
            second > 12 -> real(year, first, second, time, DateOrder.MONTH_FIRST, shown)
            first == second -> real(year, first, second, time, null, shown)
            order == DateOrder.DAY_FIRST -> real(year, second, first, time, null, shown)
            order == DateOrder.MONTH_FIRST -> real(year, first, second, time, null, shown)
            year !in YEARS || first < 1 || second < 1 -> unclear(shown)
            else -> DateRead.Ambiguous(
                dayFirst = ReadDate(year, second, first, time?.first, time?.second),
                monthFirst = ReadDate(year, first, second, time?.first, time?.second)
            )
        }
    }

    private fun year(raw: String): Int = raw.toInt().let { if (raw.length <= 2) 2000 + it else it }

    private fun real(year: Int, month: Int, day: Int, time: Pair<Int, Int>?, proves: DateOrder?, shown: String): DateRead = when {
        !ReadDate.isReal(year, month, day) ->
            DateRead.Bad(ImportText("التاريخ «$shown» مش موجود في التقويم", "The date “$shown” does not exist"))
        year !in YEARS -> DateRead.Bad(ImportText("سنة التاريخ «$shown» مش منطقية", "The year in “$shown” looks wrong"))
        else -> DateRead.Value(ReadDate(year, month, day, time?.first, time?.second), proves)
    }

    private fun unclear(shown: String) =
        DateRead.Bad(ImportText("«$shown» مش تاريخ واضح", "“$shown” is not a clear date"))

    private fun clock(hour: Int, minute: Int, marker: String): Pair<Int, Int>? {
        if (minute !in 0..59) return null
        val m = marker.trim().lowercase()
        if (m.isEmpty()) return if (hour in 0..23) hour to minute else null
        val isPm = m == "pm" || m.startsWith("م")
        return when {
            hour in 13..23 -> if (isPm) hour to minute else null
            hour !in 1..12 -> null
            isPm -> (if (hour == 12) 12 else hour + 12) to minute
            else -> (if (hour == 12) 0 else hour) to minute
        }
    }

    /**
     * A time on its own. "6:30" without morning or evening is refused: a shoot saved twelve hours
     * away from its real time is worse than one the person fills in.
     */
    fun parseTime(raw: String): CellRead<Pair<Int, Int>> {
        val shown = ImportCellText.clean(raw)
        if (ImportCellText.isBlankOrPlaceholder(shown)) return CellRead.Blank
        if (ImportCellText.isExcelError(shown)) return CellRead.Bad(ImportCellText.excelError(shown))
        val text = shown.lowercase().replace("الساعة", " ").replace("الساعه", " ").trim()
        val bad = CellRead.Bad(ImportText("«$shown» مش وقت واضح", "“$shown” is not a clear time"))
        val withMinutes = TIME.matchEntire(text)
        if (withMinutes != null) {
            val hour = withMinutes.groupValues[1].toInt()
            val marker = withMinutes.groupValues[3]
            val read = clock(hour, withMinutes.groupValues[2].toInt(), marker) ?: return bad
            if (marker.isEmpty() && hour in 1..11) {
                return CellRead.Bad(ImportText("«$shown» صباحًا ولا مساءً؟", "“$shown”: morning or evening?"))
            }
            return CellRead.Value(read)
        }
        val hourOnly = HOUR_ONLY.matchEntire(text) ?: return bad
        return clock(hourOnly.groupValues[1].toInt(), 0, hourOnly.groupValues[2])?.let { CellRead.Value(it) } ?: bad
    }

    /** Excel keeps a date as a count of days; [date1904] is the old Mac way of counting. */
    fun fromExcelSerial(serial: Double, date1904: Boolean = false): ReadDate? {
        val days1900 = if (date1904) serial + 1462.0 else serial
        if (days1900 < 61.0 || days1900 > 80_000.0) return null
        val minutesTotal = Math.round(days1900 * 1440.0)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            add(Calendar.DAY_OF_YEAR, (minutesTotal / 1440L).toInt())
        }
        val minuteOfDay = (minutesTotal % 1440L).toInt()
        val hasTime = minuteOfDay != 0 || (days1900 - Math.floor(days1900)) in 5e-6..3e-4
        return ReadDate(
            year = cal.get(Calendar.YEAR),
            month = cal.get(Calendar.MONTH) + 1,
            day = cal.get(Calendar.DAY_OF_MONTH),
            hour = if (!hasTime) null else minuteOfDay / 60,
            minute = if (!hasTime) null else minuteOfDay % 60
        )
    }

    fun isLikelySerial(number: Double): Boolean = number in 36_526.0..73_415.0
}
