package com.example.importing

import androidx.compose.runtime.Immutable
import com.example.data.AdBudgetKind
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.AdRecords.cents
import com.example.data.AdSlot
import com.example.data.BusinessDays
import com.example.data.BusinessWords
import com.example.data.DayRange
import com.example.data.StudioArabicSearch
import com.example.data.StudioDigits

enum class AdColumn { CAMPAIGN, AD_SET, DAY, FROM, TO, HOUR, SPEND, MESSAGES, RESULTS, RESULT_KIND, BUDGET, BUDGET_KIND }

/** [number] is the row as the file shows it. */
@Immutable
data class AdSheetRow(val number: Int, val cells: List<String>)

@Immutable
data class AdSheet(val headers: List<String>, val rows: List<AdSheetRow>)

@Immutable
data class AdProblem(
    val code: Code,
    val row: Int = 0,
    val text: String = "",
    val from: String = "",
    val to: String = "",
    val campaign: String = ""
) {
    enum class Code {
        NO_CAMPAIGN, NO_SPEND, NO_DATES, NO_ROWS,
        /** A total over more than one month: the report has to be split by day. */
        MANY_MONTHS,
        BAD_DATE, BAD_AMOUNT, OVERLAP
    }
}

@Immutable
data class AdReport(
    val records: List<AdRecord> = emptyList(),
    /** First and last day, "2026-12-01". */
    val from: String = "",
    val to: String = "",
    val spend: Double = 0.0,
    val messages: Double? = null,
    val byDay: Boolean = false,
    val byHour: Boolean = false,
    val problems: List<AdProblem> = emptyList()
)

/**
 * Reads a campaign report exported from Meta Ads Manager. Same rules as adReport.ts on the iPhone.
 * Nothing is guessed: a column that is not recognised is chosen by the person, and a value or a period
 * that can be read two ways stops the import instead of putting a wrong number in the profit.
 */
object AdReportReader {
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val SPEND_HEADING = Regex("""^(amount spent|spend)\b""")
    private val STARTS = Regex("""^reporting starts?$""")
    private val ENDS = Regex("""^reporting ends?$""")
    private val MESSAGING = Regex("""messaging[_ ]conversations?[_ ]started""", RegexOption.IGNORE_CASE)
    private val CURRENCY = Regex("""\(\s*([A-Za-z]{3})\s*\)""")
    private val POUND = Regex("""ج\s*\.?\s*م""")
    private val CLOCK = Regex("""[T ][0-9]{1,2}:[0-9]{2}(:[0-9]{2})?.*$""")
    private val YEAR_FIRST = Regex("""^([0-9]{4})[/.\-]([0-9]{1,2})[/.\-]([0-9]{1,2})$""")
    private val NUMERIC = Regex("""^([0-9]{1,2})[/.\-]([0-9]{1,2})[/.\-]([0-9]{4})$""")
    private val BETWEEN = Regex("""\s+(?:-|–|—|to|الى|إلى)\s+""")
    private val NOT_NUMBER = Regex("""[^0-9.,\-]""")
    private val THOUSANDS = Regex("""^[0-9]{1,3}(,[0-9]{3})+(\.[0-9]+)?$""")
    private val DECIMAL_COMMA = Regex("""^[0-9]+,[0-9]{1,2}$""")
    private val PLAIN = Regex("""^([0-9]*\.?[0-9]+|[0-9]+\.)$""")
    private val HOUR = Regex("""^([0-9]{1,2})\s*[:.]""")
    private val ALL_DAYS = Regex("""^(all|الكل)$""", RegexOption.IGNORE_CASE)
    private val TOTAL_EN = Regex("""^results from [0-9]+""")
    private val TOTAL_AR = Regex("""^(ال)?نتايج من [0-9]+""")
    private val CODE = Regex("""^[A-Z]{3}$""")
    private val CURRENCY_NAMES = mapOf(
        "ج.م" to "EGP", "جم" to "EGP", "جنيه" to "EGP", "ر.س" to "SAR", "ريال" to "SAR", "د.إ" to "AED",
        "درهم" to "AED", "د.ك" to "KWD", "ر.ق" to "QAR", "$" to "USD", "€" to "EUR"
    )

    /** "2026-12-01" as the number of its day. */
    fun isoDay(iso: String): Int {
        val (year, month, day) = iso.split('-').map { it.toInt() }
        return BusinessDays.firstDayOf(year * 12 + month - 1) + day - 1
    }

    fun isoOf(day: Int): String {
        val month = BusinessDays.monthOfDay(day)
        return iso(Day(month.floorDiv(12), month.mod(12) + 1, BusinessDays.dayOfMonth(day)))
    }

    /** What stopped the import and what to do about it. */
    fun problemText(p: AdProblem, words: BusinessWords): String = when (p.code) {
        AdProblem.Code.NO_CAMPAIGN -> words.say("مش لاقي عمود اسم الحملة. اختاره تحت.", "The campaign name column was not found. Choose it below.")
        AdProblem.Code.NO_SPEND -> words.say("مش لاقي عمود المبلغ اللي اتصرف (Amount spent). اختاره تحت.", "The amount spent column was not found. Choose it below.")
        AdProblem.Code.NO_DATES -> words.say(
            "مش لاقي تاريخ في الملف. اختار عمود اليوم تحت، أو صدّر التقرير تاني مقسوم بالأيام.",
            "The file has no dates. Choose the day column below, or export the report again split by day."
        )
        AdProblem.Code.NO_ROWS -> words.say("مفيش حملات صرفت فلوس في الملف ده.", "No campaign in this file spent anything.")
        AdProblem.Code.MANY_MONTHS -> {
            val period = words.period(DayRange(isoDay(p.from), isoDay(p.to)))
            words.say(
                "الملف ده فيه مجموع أكتر من شهر ($period)، فمش هعرف كل شهر صرف كام. صدّره تاني مقسوم بالأيام.",
                "This file adds up more than one month ($period), so the cost of each month is not known. Export it again split by day."
            )
        }
        AdProblem.Code.BAD_DATE -> words.say("صف ${p.row}: مش قادر أقرا التاريخ «${p.text}».", "Row ${p.row}: the date \"${p.text}\" can't be read.")
        AdProblem.Code.BAD_AMOUNT -> words.say("صف ${p.row}: مش قادر أقرا الرقم «${p.text}».", "Row ${p.row}: the number \"${p.text}\" can't be read.")
        AdProblem.Code.OVERLAP -> words.say(
            "حملة «${p.campaign}» متكررة على نفس الأيام جوه الملف. صدّره تاني مقسوم بالأيام.",
            "\"${p.campaign}\" appears twice for the same days in the file. Export it again split by day."
        )
    }

    /** The code of the studio's own currency: "ج.م" is EGP. Empty when it is written in a way that does not say. */
    fun currencyCode(currency: String): String {
        val text = currency.trim().uppercase()
        if (CODE.matches(text)) return text
        return CURRENCY_NAMES[text] ?: CURRENCY_NAMES[text.removeSuffix(".")] ?: ""
    }

    private fun headingKey(raw: String): String = StudioArabicSearch.normalize(raw).replace(NOT_WORD, " ").trim()
    private fun has(key: String, vararg words: String) = words.any { it in key }

    /** What a heading means, in English or Arabic, or null. */
    fun columnOf(heading: String): AdColumn? {
        val key = headingKey(heading)
        return when {
            key in setOf("campaign name", "campaign", "اسم الحمله", "الحمله", "اسم الحمله الاعلانيه", "الحمله الاعلانيه") -> AdColumn.CAMPAIGN
            key in setOf("ad set name", "اسم المجموعه الاعلانيه", "اسم مجموعه الاعلانات") -> AdColumn.AD_SET
            has(key, "budget type", "نوع الميزانيه", "نوع ميزانيه") -> AdColumn.BUDGET_KIND
            key in setOf("campaign budget", "ad set budget", "budget", "الميزانيه", "ميزانيه الحمله", "ميزانيه المجموعه الاعلانيه") -> AdColumn.BUDGET
            key.startsWith("time of day") || key == "hour" || key == "الساعه" || (has(key, "وقت", "توقيت") && has(key, "اليوم")) -> AdColumn.HOUR
            key in setOf("day", "date", "week", "month", "اليوم", "التاريخ", "الاسبوع", "الشهر") -> AdColumn.DAY
            STARTS.matches(key) || (has(key, "بدء", "بدايه") && has(key, "تقرير", "التقارير")) -> AdColumn.FROM
            ENDS.matches(key) || (has(key, "نهايه", "انتهاء") && has(key, "تقرير", "التقارير")) -> AdColumn.TO
            SPEND_HEADING.containsMatchIn(key) || (has(key, "المبلغ") && has(key, "انفاق", "منفق", "صرف")) -> AdColumn.SPEND
            !(key.startsWith("cost") || has(key, "تكلفه")) &&
                ("messaging conversations started" in key || (has(key, "محادث") && has(key, "بدا", "بدء", "بدو"))) -> AdColumn.MESSAGES
            key in setOf("results", "النتايج") -> AdColumn.RESULTS
            key in setOf("result indicator", "result type", "نوع النتيجه", "موشر النتيجه", "موشر النتايج") -> AdColumn.RESULT_KIND
            else -> null
        }
    }

    private fun isMessagingKind(value: String) = MESSAGING.containsMatchIn(value) || "محادث" in headingKey(value)

    /** The headings and the rows under them. Some files have a title above the headings. */
    fun sheetOf(grid: List<List<String>>): AdSheet {
        val top = grid.take(15)
        var at = top.indexOfFirst { row -> row.count { columnOf(it) != null } >= 2 }
        if (at < 0) at = top.indexOfFirst { row -> row.count { it.isNotBlank() } >= 3 }.coerceAtLeast(0)
        return AdSheet(
            headers = grid.getOrNull(at).orEmpty().map { it.trim() },
            rows = grid.mapIndexed { i, cells -> AdSheetRow(i + 1, cells.map { it.trim() }) }
                .drop(at + 1)
                .filter { row -> row.cells.any { it.isNotEmpty() } }
        )
    }

    /** The columns this file names clearly. Messages come from "Results" only when the file says what a result is. */
    fun guessColumns(sheet: AdSheet): Map<AdColumn, Int> {
        val columns = LinkedHashMap<AdColumn, Int>()
        sheet.headers.forEachIndexed { i, heading ->
            val column = columnOf(heading)
            if (column != null && column !in columns) columns[column] = i
        }
        val results = columns[AdColumn.RESULTS]
        val kind = columns[AdColumn.RESULT_KIND]
        if (AdColumn.MESSAGES !in columns && results != null && kind != null &&
            sheet.rows.any { isMessagingKind(it.cells.getOrNull(kind).orEmpty()) }
        ) columns[AdColumn.MESSAGES] = results
        return columns
    }

    /** "Amount spent (USD)" is USD. Empty when the heading does not say. */
    fun currencyOf(heading: String): String =
        CURRENCY.find(heading)?.groupValues?.get(1)?.uppercase() ?: if (POUND.containsMatchIn(heading)) "EGP" else ""

    private data class Day(val year: Int, val month: Int, val day: Int) {
        val monthIndex: Int get() = year * 12 + month - 1
        val isReal: Boolean get() = year in 2004..2100 && month in 1..12 && day in 1..BusinessDays.daysInMonth(monthIndex)
    }

    private fun two(n: Int) = n.toString().padStart(2, '0')
    private fun iso(d: Day) = "${d.year}-${two(d.month)}-${two(d.day)}"

    private fun readDay(raw: String, dayFirst: Boolean?): Day? {
        val value = StudioDigits.normalizeToLatin(raw).trim().replace(CLOCK, "")
        YEAR_FIRST.find(value)?.let { m ->
            val (year, month, day) = m.groupValues.drop(1).map { it.toInt() }
            return Day(year, month, day).takeIf { it.isReal }
        }
        val (a, b, year) = NUMERIC.find(value)?.groupValues?.drop(1)?.map { it.toInt() } ?: return null
        val first = if (a > 12) true else if (b > 12) false else if (a == b) true else dayFirst
        return when (first) {
            null -> null
            true -> Day(year, b, a)
            false -> Day(year, a, b)
        }?.takeIf { it.isReal }
    }

    /** One day, or a week or month written as "2026-12-01 - 2026-12-31". */
    private fun readSpan(raw: String, dayFirst: Boolean?): Pair<Day, Day>? {
        val parts = raw.split(BETWEEN)
        if (parts.size > 2) return null
        val from = readDay(parts[0], dayFirst) ?: return null
        val to = (if (parts.size == 2) readDay(parts[1], dayFirst) else from) ?: return null
        return if (iso(from) <= iso(to)) from to to else null
    }

    /** 03/04/2026 can be March or April. The other dates in the same file usually prove which comes first. */
    private fun dayComesFirst(values: List<String>): Boolean? {
        var first = false
        var second = false
        for (part in values.flatMap { StudioDigits.normalizeToLatin(it).split(BETWEEN) }) {
            val m = NUMERIC.find(part.trim()) ?: continue
            if (m.groupValues[1].toInt() > 12) first = true
            if (m.groupValues[2].toInt() > 12) second = true
        }
        return if (first == second) null else first
    }

    /** A number as Ads Manager writes it: "1234.5", or "1,234.50" after someone saved the file in Excel. null: not a number. */
    fun readNumber(raw: String): Double? {
        val value = StudioDigits.normalizeToLatin(raw).replace(NOT_NUMBER, "")
        if (value.none { it in '0'..'9' } || '-' in value) return null
        val plain = when {
            THOUSANDS.matches(value) -> value.replace(",", "")
            DECIMAL_COMMA.matches(value) -> value.replace(',', '.')
            else -> value
        }
        return if (PLAIN.matches(plain)) plain.toDoubleOrNull() else null
    }

    private fun isNothing(raw: String) = raw.trim().lowercase() in setOf("", "-", "–", "—", "n/a", "null")
    private fun isTotal(name: String): Boolean {
        val key = headingKey(name)
        return key in setOf("total", "totals", "grand total", "الاجمالي", "اجمالي", "المجموع") ||
            TOTAL_EN.containsMatchIn(key) || TOTAL_AR.containsMatchIn(key)
    }
    private fun readHour(raw: String): Int? =
        HOUR.find(StudioDigits.normalizeToLatin(raw).trim())?.groupValues?.get(1)?.toInt()?.takeIf { it <= 23 }

    private class Row(
        val name: String, val adSet: String, val from: Day, val to: Day, val hour: Int?, val spend: Double,
        val messages: Double?, val budget: Double?, val budgetKind: AdBudgetKind?
    )

    private fun add(a: Double?, b: Double?) = if (a == null || b == null) null else a + b

    /**
     * The campaigns in the file, one record for each campaign and month. [rate] turns the account's currency
     * into the studio's. Days after [today] ("2026-12-29") are left out: they have no results yet.
     */
    fun read(sheet: AdSheet, columns: Map<AdColumn, Int>, rate: Double, today: String): AdReport {
        fun stop(problem: AdProblem) = AdReport(problems = listOf(problem))
        if (AdColumn.CAMPAIGN !in columns) return stop(AdProblem(AdProblem.Code.NO_CAMPAIGN))
        if (AdColumn.SPEND !in columns) return stop(AdProblem(AdProblem.Code.NO_SPEND))
        if (AdColumn.DAY !in columns && (AdColumn.FROM !in columns || AdColumn.TO !in columns)) return stop(AdProblem(AdProblem.Code.NO_DATES))

        fun AdSheetRow.cell(column: AdColumn): String = columns[column]?.let { cells.getOrNull(it) }.orEmpty()
        val named = sheet.rows.filter { it.cell(AdColumn.CAMPAIGN).isNotEmpty() && !isTotal(it.cell(AdColumn.CAMPAIGN)) }
        val dayFirst = dayComesFirst(named.flatMap { listOf(it.cell(AdColumn.DAY), it.cell(AdColumn.FROM), it.cell(AdColumn.TO)) })
        // With a breakdown the file may also hold each campaign's own total: the row whose day or hour is empty.
        val splitByDay = named.any { readSpan(it.cell(AdColumn.DAY), dayFirst) != null }
        val splitByHour = named.any { readHour(it.cell(AdColumn.HOUR)) != null }
        val fromResults = AdColumn.RESULT_KIND in columns && columns[AdColumn.MESSAGES] == columns[AdColumn.RESULTS]

        val problems = mutableListOf<AdProblem>()
        val rows = mutableListOf<Row>()
        var fileFrom = ""
        var fileTo = ""
        for (line in named) {
            val dayText = line.cell(AdColumn.DAY)
            val hour = readHour(line.cell(AdColumn.HOUR))
            if (splitByDay && (isNothing(dayText) || ALL_DAYS.matches(dayText))) continue
            if (splitByHour && hour == null) continue

            val wholeFrom = readDay(line.cell(AdColumn.FROM), dayFirst)
            val wholeTo = readDay(line.cell(AdColumn.TO), dayFirst)
            val span = when {
                splitByDay -> readSpan(dayText, dayFirst)
                wholeFrom != null && wholeTo != null && iso(wholeFrom) <= iso(wholeTo) -> wholeFrom to wholeTo
                else -> null
            }
            if (span == null) {
                val text = if (splitByDay || AdColumn.FROM !in columns) dayText else "${line.cell(AdColumn.FROM)} - ${line.cell(AdColumn.TO)}"
                problems += AdProblem(AdProblem.Code.BAD_DATE, row = line.number, text = text)
                continue
            }
            val spendText = line.cell(AdColumn.SPEND)
            val spend = if (isNothing(spendText)) 0.0 else readNumber(spendText)
            val kind = if (fromResults) line.cell(AdColumn.RESULT_KIND) else ""
            val counts = AdColumn.MESSAGES in columns && (kind.isEmpty() || isMessagingKind(kind))
            val messagesText = line.cell(AdColumn.MESSAGES)
            val messages = if (!counts) null else if (isNothing(messagesText)) 0.0 else readNumber(messagesText)
            if (spend == null || (counts && messages == null)) {
                problems += AdProblem(AdProblem.Code.BAD_AMOUNT, row = line.number, text = if (spend == null) spendText else messagesText)
                continue
            }
            val (from, to) = span
            if (from.monthIndex != to.monthIndex) {
                return AdReport(problems = problems + AdProblem(AdProblem.Code.MANY_MONTHS, from = iso(from), to = iso(to)))
            }
            val budgetKind = headingKey(line.cell(AdColumn.BUDGET_KIND))
            rows += Row(
                name = line.cell(AdColumn.CAMPAIGN), adSet = line.cell(AdColumn.AD_SET), from = from, to = to, hour = hour,
                spend = spend * rate, messages = messages, budget = readNumber(line.cell(AdColumn.BUDGET)),
                budgetKind = when {
                    has(budgetKind, "daily", "يومي") -> AdBudgetKind.DAILY
                    has(budgetKind, "lifetime", "مدي", "كامل", "اجمالي") -> AdBudgetKind.LIFETIME
                    else -> null
                }
            )
            val starts = if (splitByDay && wholeFrom != null) minOf(iso(wholeFrom), iso(from)) else iso(from)
            val ends = if (splitByDay && wholeTo != null) maxOf(iso(wholeTo), iso(to)) else iso(to)
            if (fileFrom.isEmpty() || starts < fileFrom) fileFrom = starts
            if (fileTo.isEmpty() || ends > fileTo) fileTo = ends
        }
        if (problems.isNotEmpty()) return AdReport(problems = problems)
        if (rows.isEmpty()) return stop(AdProblem(AdProblem.Code.NO_ROWS))
        if (fileTo > today && fileFrom <= today) fileTo = today

        /** The file's days that fall in this month. */
        fun fileDays(month: Int): Int {
            val whole = BusinessDays.monthRange(month)
            val first = maxOf(isoDay(fileFrom), whole.from) - whole.from + 1
            val last = minOf(isoDay(fileTo), whole.to) - whole.from + 1
            return AdRecords.daysMask(first, last)
        }
        val budgetIsPerSet = has(headingKey(columns[AdColumn.BUDGET]?.let { sheet.headers.getOrNull(it) }.orEmpty()), "ad set", "مجموعه")

        val records = mutableListOf<AdRecord>()
        for (list in rows.groupBy { it.from.monthIndex to AdRecords.campaignKey(it.name) }.values) {
            val month = list[0].from.monthIndex
            val daily = list.all { it.from == it.to }
            var covered = 0
            if (!daily) {
                for (mask in list.map { AdRecords.daysMask(it.from.day, it.to.day) }.distinct()) {
                    if (covered and mask != 0) return stop(AdProblem(AdProblem.Code.OVERLAP, campaign = list[0].name))
                    covered = covered or mask
                }
            }
            fun slots(keyOf: (Row) -> Int?): List<AdSlot> = list.filter { keyOf(it) != null }.groupBy { keyOf(it)!! }
                .map { (at, same) -> AdSlot(at, cents(same.sumOf { it.spend }), same.fold(0.0 as Double?) { t, r -> add(t, r.messages) }) }
                .filter { it.spend > 0 || (it.messages ?: 0.0) > 0 }
                .sortedBy { it.at }

            val days = if (daily) slots { it.from.day } else emptyList()
            val hours = slots { it.hour }
            val spend = cents(if (daily) days.sumOf { it.spend } else list.sumOf { it.spend })
            val messages = if (!daily) list.fold(0.0 as Double?) { t, r -> add(t, r.messages) }
            else if (days.isNotEmpty() && days.all { it.messages != null }) AdRecords.sumMessages(days) else null
            if (spend <= 0 && (messages ?: 0.0) <= 0) continue
            val budgets = LinkedHashMap<String, Double>()
            for (r in list) if (r.budget != null && r.budget > 0) budgets[if (budgetIsPerSet) r.adSet else ""] = r.budget
            if (daily) covered = fileDays(month)
            records += AdRecord(
                id = AdRecords.idOf(month, list[0].name),
                campaign = list[0].name.trim().take(160),
                month = month, spend = spend, messages = messages, interested = null,
                budget = if (budgets.isEmpty()) null else cents(budgets.values.sum() * rate),
                budgetKind = list.firstNotNullOfOrNull { it.budgetKind },
                covered = covered, days = days, hours = hours, hoursCovered = if (hours.isEmpty()) 0 else covered,
                recordedByHand = false
            )
        }
        if (records.isEmpty()) return stop(AdProblem(AdProblem.Code.NO_ROWS))
        return AdReport(
            records = records.sortedWith(compareBy<AdRecord> { it.month }.thenByDescending { it.spend }),
            from = fileFrom,
            to = fileTo,
            spend = cents(records.sumOf { it.spend }),
            // Campaigns that are not after messages have none to show, and must not hide the others.
            messages = records.mapNotNull { it.messages }.takeIf { it.isNotEmpty() }?.sum(),
            byDay = records.any { it.days.isNotEmpty() },
            byHour = records.any { it.hours.isNotEmpty() }
        )
    }
}
