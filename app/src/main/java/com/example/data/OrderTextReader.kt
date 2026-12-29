package com.example.data

import java.util.Calendar

/** Something the person should look at before saving. */
enum class OrderTextWarning {
    NO_NAME, NO_PHONE, BAD_PHONE, NO_DATE, BAD_DATE, PAST_DATE, YEAR_GUESSED, WEEKDAY_MISMATCH, SECOND_DATE,
    TIME_UNCLEAR, SEVERAL_PACKAGES
}

/** What a client's message says, sorted into the fields of an order. Blank or null means it was not there. */
data class OrderTextResult(
    val clientName: String = "",
    val phones: List<String> = emptyList(),
    val year: Int = 0,
    val month: Int = 0,
    val day: Int = 0,
    val hour: Int? = null,
    val minute: Int? = null,
    val packageName: String = "",
    /** True when [packageName] is exactly one of the studio's saved packages. */
    val packageIsSaved: Boolean = false,
    val occasion: String = "",
    val location: String = "",
    val total: Double? = null,
    val deposit: Double? = null,
    /** Everything that has no field of its own. Nothing the client wrote is dropped silently. */
    val notes: List<String> = emptyList(),
    val warnings: List<OrderTextWarning> = emptyList()
) {
    val hasDate: Boolean get() = day > 0
    val isEmpty: Boolean
        get() = clientName.isEmpty() && phones.isEmpty() && !hasDate && hour == null && packageName.isEmpty() &&
            occasion.isEmpty() && location.isEmpty() && total == null && deposit == null && notes.isEmpty()
}

/**
 * Sorts a client's details, written in any order, into the fields of an order.
 *
 * web/src/lib/orderText.ts is the same reader for the iPhone version. Both are tested with
 * order_text_cases.json, so change them together.
 */
class OrderTextReader private constructor(private val savedPackages: List<String>, private val today: Triple<Int, Int, Int>) {
    private enum class Kind { NAME, PHONE, DATE, SHOOT, VENUE, ADDRESS, PLACE, PACKAGE, OCCASION, NOTE }
    private class Label(val kind: Kind, val anywhere: Boolean, val words: String)
    private class Found(val label: Label, val start: Int, val end: Int)
    private class Place(val kind: Kind, var text: String)
    private class Contact(val phone: String, var who: String)

    private var name = ""
    private val contacts = ArrayList<Contact>()
    private var date: Triple<Int, Int, Int>? = null
    private var time: Pair<Int, Int>? = null
    private var packageText = ""
    private var occasion = ""
    private val places = ArrayList<Place>()
    private var total: Double? = null
    private var deposit: Double? = null
    private val links = ArrayList<String>()
    private val notes = ArrayList<String>()
    private val warnings = LinkedHashSet<OrderTextWarning>()

    /** A label alone on its line names the line after it. */
    private var pending: Found? = null
    private var pendingText = ""
    private var openPlace: Place? = null
    private var weekday: Int? = null

    private var line = ""
    private var folded = ""
    private var lineHasDate = false

    private fun setLine(text: String) {
        line = text
        folded = fold(text)
    }

    private fun cut(start: Int, end: Int, mark: Char) = setLine(line.substring(0, start) + " $mark " + line.substring(end))

    private fun read(raw: String): OrderTextResult {
        raw.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { readLine(it) }
        return finish()
    }

    private fun readLine(raw: String) {
        setLine(tidy(CHAT_PREFIX.replaceFirst(tidy(raw), "")))
        if (line.isEmpty()) return
        lineHasDate = false
        while (true) {
            val link = LINK.find(line) ?: break
            links += link.value
            cut(link.range.first, link.range.last + 1, SOFT)
        }
        takeDate()
        val linePhones = takePhones()
        takeTime()
        takeMoney()
        if (LONG_NUMBER.containsMatchIn(folded)) warnings += OrderTextWarning.BAD_PHONE

        val segments = line.split(PHONE)
        val namesFirst = linePhones.isNotEmpty() && trimEdges(segments[0]).isNotEmpty()
        val lineOpenPlace = openPlace
        openPlace = null
        segments.forEachIndexed { index, segment ->
            val owner = linePhones.getOrNull(if (namesFirst) index else index - 1)
            segment.split(SOFT).forEach { readPart(it, owner, lineOpenPlace) }
        }
    }

    // ---- pieces with a shape of their own ----

    private fun takeDate() {
        for ((shape, regex) in DATE_SHAPES.withIndex()) {
            for (m in regex.findAll(folded)) {
                val start = m.range.first
                val end = m.range.last + 1
                if (!clearOfDigits(start, end)) continue
                val g = m.groupValues
                var guessed = false
                val found: Triple<Int, Int, Int>? = when (shape) {
                    0 -> real(g[1].toInt(), g[2].toInt(), g[3].toInt())
                    1 -> {
                        val y = g[3].toInt().let { if (g[3].length == 2) 2000 + it else it }
                        dayFirst(y, g[1].toInt(), g[2].toInt())
                    }
                    2 -> monthNumber(g[2])?.let { mo -> if (g[3].isEmpty()) { guessed = true; upcoming(g[1].toInt(), mo) } else real(g[3].toInt(), mo, g[1].toInt()) }
                    3 -> monthNumber(g[1])?.let { mo -> if (g[3].isEmpty()) { guessed = true; upcoming(g[2].toInt(), mo) } else real(g[3].toInt(), mo, g[2].toInt()) }
                    4 -> { guessed = true; upcoming(g[1].toInt(), g[2].toInt()) }
                    else -> {
                        guessed = true
                        if (DAY_WORD_NEXT.containsMatchIn(folded.substring(end))) continue
                        upcoming(g[1].toInt(), g[2].toInt()) ?: upcoming(g[2].toInt(), g[1].toInt())
                    }
                }
                if (found == null) {
                    if (shape < 2) warnings += OrderTextWarning.BAD_DATE
                    continue
                }
                if (date != null) {
                    if (date != found) warnings += OrderTextWarning.SECOND_DATE
                    return
                }
                date = found
                if (guessed) warnings += OrderTextWarning.YEAR_GUESSED
                lineHasDate = true
                weekday = WEEKDAYS.firstOrNull { hasWords(folded, it.first) }?.second
                cut(start, end, SOFT)
                return
            }
        }
    }

    private fun dayFirst(year: Int, a: Int, b: Int) = if (b > 12) real(year, a, b) else real(year, b, a)

    private fun real(year: Int, month: Int, day: Int): Triple<Int, Int, Int>? {
        if (year !in 2000..2100 || month !in 1..12 || day < 1) return null
        val days = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return if (day <= days) Triple(year, month, day) else null
    }

    /** A day without a year is the next one coming. */
    private fun upcoming(day: Int, month: Int): Triple<Int, Int, Int>? {
        val thisYear = real(today.first, month, day)
        if (thisYear != null && !isBeforeToday(thisYear)) return thisYear
        return real(today.first + 1, month, day)
    }

    private fun isBeforeToday(d: Triple<Int, Int, Int>) =
        d.first * 10_000 + d.second * 100 + d.third < today.first * 10_000 + today.second * 100 + today.third

    private fun takePhones(): List<Contact> {
        val found = ArrayList<Contact>()
        var from = 0
        while (true) {
            val m = PHONE_SHAPE.find(folded, from) ?: break
            val start = m.range.first
            val end = m.range.last + 1
            val before = folded.getOrNull(start - 1)
            if ((before != null && (before.isAsciiDigit() || before == '+')) || folded.getOrNull(end)?.isAsciiDigit() == true) {
                from = start + 1
                continue
            }
            found += Contact(StudioPhoneUtils.cleanSinglePhone(m.value), "")
            cut(start, end, PHONE)
            from = start + 3
        }
        contacts += found
        return found
    }

    private fun takeTime() {
        if (time != null) return
        for (m in TIME_RANGE.findAll(folded)) {
            val end = m.range.last + 1
            if (!clearOfDigits(m.range.first, end)) continue
            val g = m.groupValues
            val startHour = g[1].toInt()
            val endHour = g[4].toInt()
            if (startHour !in 1..23 || endHour !in 1..23) continue
            val said = g[3].ifEmpty {
                // "5 to 10 pm" starts in the evening; "10 to 2 pm" does not say.
                if (startHour in 1..12 && endHour in 1..12 && startHour % 12 < endHour % 12) g[6] else ""
            }
            val read = clock(startHour, g[2].toIntOrNull() ?: 0, said)
            if (read != null) time = read else warnings += OrderTextWarning.TIME_UNCLEAR
            notes += "الوقت: ${trimEdges(line.substring(m.range.first, end))}"
            cut(m.range.first, end, SOFT)
            return
        }
        for (regex in TIME_SHAPES) {
            for (m in regex.findAll(folded)) {
                val end = m.range.last + 1
                if (!clearOfDigits(m.range.first, end)) continue
                val g = m.groupValues
                val hour = g[1].toInt()
                val minute = when (g[3]) {
                    "" -> g[2].toIntOrNull() ?: 0
                    "ربع" -> 15
                    "تلت" -> 20
                    else -> 30
                }
                if (hour > 23 || minute > 59) continue
                val read = clock(hour, minute, g[4])
                if (read != null) {
                    time = read
                } else {
                    warnings += OrderTextWarning.TIME_UNCLEAR
                    notes += "الوقت: ${trimEdges(line.substring(m.range.first, end))}"
                }
                cut(m.range.first, end, SOFT)
                return
            }
        }
    }

    /** Null when it could be morning or evening: twelve hours wrong is worse than a field left to fill in. */
    private fun clock(hour: Int, minute: Int, marker: String): Pair<Int, Int>? = when {
        minute !in 0..59 -> null
        hour == 0 || hour in 13..23 -> hour to minute
        marker.isEmpty() -> if (hour == 12) 12 to minute else null
        marker in MORNING -> (if (hour == 12) 0 else hour) to minute
        marker in NOON && hour in 10..11 -> hour to minute
        marker in NIGHT && (hour == 12 || hour < 5) -> null
        else -> (if (hour == 12) 12 else hour + 12) to minute
    }

    private fun takeMoney() {
        if (deposit == null) deposit = takeAmount(DEPOSIT_AFTER, 1) ?: takeAmount(DEPOSIT_BEFORE, 1)
        if (total == null) total = takeAmount(TOTAL, 1)
    }

    private fun takeAmount(regex: Regex, group: Int): Double? {
        for (m in regex.findAll(folded)) {
            val end = m.range.last + 1
            if (folded.getOrNull(end)?.isAsciiDigit() == true) continue
            if (folded.getOrNull(m.range.first - 1).let { it != null && (it.isLetter() || it.isAsciiDigit()) }) continue
            val number = m.groupValues[group].replace(",", "").toDoubleOrNull() ?: continue
            val amount = if (m.groupValues[group + 1].isEmpty()) number else number * 1000
            if (amount <= 0.0 || amount > 100_000_000.0) continue
            cut(m.range.first, end, SOFT)
            return amount
        }
        return null
    }

    private fun clearOfDigits(start: Int, end: Int): Boolean {
        val before = folded.getOrNull(start - 1)
        val after = folded.getOrNull(end)
        val beforeOk = before == null || if (folded[start].isAsciiDigit()) !(before.isAsciiDigit() || before in "/.:-+") else !before.isLetter()
        val afterOk = after == null || !(after.isAsciiDigit() || (after in "/:" && folded.getOrNull(end + 1)?.isAsciiDigit() == true))
        return beforeOk && afterOk
    }

    // ---- words ----

    private fun readPart(part: String, owner: Contact?, lineOpenPlace: Place?) {
        if (trimEdges(part).isEmpty()) return
        val foldedPart = fold(part)
        val labels = labelsIn(foldedPart)
        val before = trimEdges(part.substring(0, labels.firstOrNull()?.start ?: part.length))
        if (labels.size == 1 && before.isNotEmpty() && trimEdges(part.substring(labels[0].end)).isEmpty() &&
            labels[0].label.kind != Kind.DATE && labels[0].label.kind != Kind.PHONE
        ) {
            // The label came after its value.
            assign(labels[0].label.kind, before, trimEdges(part.substring(labels[0].start, labels[0].end)), owner)
            return
        }
        if (before.isNotEmpty()) plain(before, owner, lineOpenPlace)
        labels.forEachIndexed { i, found ->
            val value = trimEdges(part.substring(found.end, labels.getOrNull(i + 1)?.start ?: part.length))
            val said = trimEdges(part.substring(found.start, found.end))
            when {
                value.isEmpty() -> if (found.label.kind != Kind.DATE && found.label.kind != Kind.PHONE) {
                    pending = found
                    pendingText = said
                }
                found.label.kind == Kind.DATE || found.label.kind == Kind.PHONE -> plain(value, owner, null)
                else -> assign(found.label.kind, value, said, owner)
            }
        }
    }

    private fun labelsIn(text: String): List<Found> {
        val found = ArrayList<Found>()
        val firstWord = text.indexOfFirst { it.isLetterOrDigit() }
        var i = 0
        while (i < text.length) {
            val label = if (i > 0 && text[i - 1].isLetter()) null else LABELS.firstOrNull { l ->
                (l.anywhere || i == firstWord) && text.startsWith(l.words, i) && text.getOrNull(i + l.words.length)?.isLetter() != true
            }
            if (label == null) {
                i++
                continue
            }
            found += Found(label, i, i + label.words.length)
            if (label.kind == Kind.NOTE) break
            i += label.words.length
        }
        return found
    }

    private fun assign(kind: Kind, raw: String, said: String, owner: Contact?) {
        pending = null
        when (kind) {
            Kind.NAME -> when {
                name.isEmpty() -> name = raw
                else -> notes += "$said: $raw"
            }
            Kind.SHOOT, Kind.VENUE, Kind.ADDRESS, Kind.PLACE -> {
                val words = raw.split(' ')
                val value = trimEdges(if (words.size > 1 && fold(words[0]) in PLACE_LEAD) words.drop(1).joinToString(" ") else raw)
                val place = Place(kind, value)
                places += place
                openPlace = place
            }
            Kind.PACKAGE -> choosePackage(raw, owner)
            Kind.OCCASION -> if (occasion.isEmpty()) occasion = occasionOf(raw) ?: raw else notes += "$said: $raw"
            Kind.NOTE -> notes += raw
            Kind.DATE, Kind.PHONE -> plain(raw, owner, null)
        }
    }

    private fun choosePackage(raw: String, owner: Contact?) {
        var words = raw.split(' ')
        while (words.isNotEmpty() && fold(words[0]) in PACKAGE_LEAD) words = words.drop(1)
        val value = trimEdges(words.joinToString(" "))
        when {
            value.isEmpty() -> Unit
            packageText.isEmpty() -> packageText = value
            else -> plain(value, owner, null)
        }
    }

    private fun plain(raw: String, owner: Contact?, lineOpenPlace: Place?) {
        val waiting = pending
        if (waiting != null) {
            assign(waiting.label.kind, raw, pendingText, owner)
            return
        }
        for (piece in raw.split(PIECES)) {
            val text = dropFillers(trimEdges(piece), owner != null)
            if (text.isEmpty()) continue
            val f = fold(text)
            val isPlace = f.split(' ').any { it in PLACE_WORDS || it.removePrefix("ال") in PLACE_WORDS }
            val occasionHere = OCCASIONS.firstOrNull { (words, _) -> f == words || f == "ال$words" || f == "حفله $words" }?.second
            when {
                lineOpenPlace != null && isPlace && owner == null && !lineHasDate -> {
                    lineOpenPlace.text += " $text"
                    openPlace = lineOpenPlace
                }
                packageText.isEmpty() && (DAY_LENGTH.containsMatchIn(f) || savedPackages.any { fold(it) == f }) -> packageText = text
                occasionHere != null && occasion.isEmpty() -> occasion = occasionHere
                packageText.isEmpty() && f.split(' ').first() in SESSION_WORDS -> packageText = text
                isPlace -> {
                    val place = Place(Kind.PLACE, text)
                    places += place
                    openPlace = place
                }
                owner != null && owner.who.isEmpty() && isNameLike(f) -> owner.who = text
                name.isEmpty() && isNameLike(f) -> name = text
                else -> notes += text
            }
        }
    }

    private fun isNameLike(f: String): Boolean {
        val words = f.split(' ')
        return words.size <= 5 && words.all { w -> w.any { it.isLetter() } && w.all { it.isLetter() || it in "/.'-" } && w !in NOT_NAMES }
    }

    private fun dropFillers(text: String, besidePhone: Boolean): String {
        if (DAY_LENGTH.containsMatchIn(fold(text))) return text
        var words = text.split(' ')
        fun filler(w: String): Boolean {
            val f = fold(trimEdges(w))
            return f.isEmpty() || f in FILLERS || (lineHasDate && (f == "يوم" || WEEKDAYS.any { it.first == f })) || (besidePhone && f in PHONE_WORDS)
        }
        while (words.isNotEmpty() && filler(words.first())) words = words.drop(1)
        while (words.isNotEmpty() && filler(words.last())) words = words.dropLast(1)
        return trimEdges(words.joinToString(" "))
    }

    // ---- putting it together ----

    private fun finish(): OrderTextResult {
        if (name.isEmpty()) {
            contacts.firstOrNull { it.who.isNotEmpty() }?.let { name = it.who }
        }
        val mine = fold(name)
        fun isOther(c: Contact) = c.who.isNotEmpty() && !" $mine ".startsWith(" ${fold(c.who)} ")
        val ordered = contacts.sortedBy { if (isOther(it)) 1 else 0 }
            .distinctBy { StudioPhoneUtils.comparisonKey(it.phone) }
        val phoneNotes = ordered.mapIndexedNotNull { i, c ->
            when {
                isOther(c) -> "${c.who}: ${c.phone}"
                i >= 2 -> "رقم تاني: ${c.phone}"
                else -> null
            }
        }

        val order = listOf(Kind.SHOOT, Kind.PLACE, Kind.VENUE, Kind.ADDRESS)
        val main = places.minByOrNull { order.indexOf(it.kind) }
        val placeNotes = places.filter { it !== main }.map {
            when (it.kind) {
                Kind.VENUE -> "القاعة: ${it.text}"
                Kind.ADDRESS -> "العنوان: ${it.text}"
                Kind.SHOOT -> "مكان التصوير: ${it.text}"
                else -> "مكان: ${it.text}"
            }
        }
        val location = main?.text ?: links.firstOrNull().orEmpty()
        val linkNotes = if (main == null) links.drop(1) else links

        val saved = savedPackage(packageText)
        if (occasion.isEmpty() && packageText.isNotEmpty()) occasion = occasionOf(packageText).orEmpty()

        val d = date
        if (name.isEmpty()) warnings += OrderTextWarning.NO_NAME
        if (contacts.isEmpty()) warnings += OrderTextWarning.NO_PHONE
        if (d == null) warnings += OrderTextWarning.NO_DATE
        if (d != null && isBeforeToday(d)) warnings += OrderTextWarning.PAST_DATE
        if (d != null && weekday != null && weekdayOf(d) != weekday) warnings += OrderTextWarning.WEEKDAY_MISMATCH

        return OrderTextResult(
            clientName = name.take(100),
            phones = ordered.take(2).map { it.phone },
            year = d?.first ?: 0, month = d?.second ?: 0, day = d?.third ?: 0,
            hour = time?.first, minute = time?.second,
            packageName = (saved ?: packageText).take(120),
            packageIsSaved = saved != null,
            occasion = occasion.take(60),
            location = location.take(200),
            total = total, deposit = deposit,
            notes = placeNotes + phoneNotes + linkNotes + notes,
            warnings = OrderTextWarning.entries.filter { it in warnings }
        )
    }

    /** The one saved package these words mean; with several, the person picks. */
    private fun savedPackage(text: String): String? {
        if (text.isEmpty()) return null
        val wanted = packageKey(text)
        savedPackages.filter { packageKey(it) == wanted }.let { if (it.size == 1) return it[0] }
        val words = wanted.split(' ').toSet()
        val close = savedPackages.filter { p ->
            val theirs = packageKey(p).split(' ').filter { it.isNotEmpty() }.toSet()
            theirs.isNotEmpty() && (theirs.containsAll(words) || words.containsAll(theirs))
        }
        if (close.size > 1) warnings += OrderTextWarning.SEVERAL_PACKAGES
        return close.singleOrNull()
    }

    companion object {
        private const val PHONE = '\u0001'
        private const val SOFT = '\u0002'

        fun read(text: String, savedPackages: List<String> = emptyList(), now: Calendar = Calendar.getInstance()): OrderTextResult =
            OrderTextReader(
                savedPackages.filter { it.isNotBlank() },
                Triple(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH))
            ).read(text.take(4000))

        private val DROPPED = Regex("[\\u0001\\u0002\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF\\u0640\\u064B-\\u065F\\u0670*]")
        private val SPACES = Regex("[ \\t\\u00A0\\u202F\\u2007]+")
        private fun tidy(raw: String) = SPACES.replace(DROPPED.replace(StudioDigits.normalizeToLatin(raw), ""), " ").trim()

        /** For comparing only. One character in, one character out, so positions stay the same. */
        private fun fold(text: String): String = buildString(text.length) {
            for (ch in text) append(
                when (ch) {
                    'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                    'ة' -> 'ه'
                    'ى', 'ئ' -> 'ي'
                    'ؤ' -> 'و'
                    in 'A'..'Z' -> ch + 32
                    else -> ch
                }
            )
        }

        private const val EDGES = " :;,.-–—_/\\|()[]=•\u0001\u0002"
        private fun trimEdges(text: String) = text.trim { it in EDGES }
        private fun Char.isAsciiDigit() = this in '0'..'9'
        private fun hasWords(text: String, words: String): Boolean {
            var i = text.indexOf(words)
            while (i >= 0) {
                if (text.getOrNull(i - 1)?.isLetter() != true && text.getOrNull(i + words.length)?.isLetter() != true) return true
                i = text.indexOf(words, i + 1)
            }
            return false
        }

        private val CHAT_PREFIX = Regex("""^\[[^\]]*\d{1,2}:\d{2}[^\]]*\]\s*[^:]{1,40}:\s*""")
        private val LINK = Regex("""(?:https?://|maps\.app\.goo\.gl/)\S+""", RegexOption.IGNORE_CASE)
        private val PIECES = Regex("""[,;|]| - """)
        private val LONG_NUMBER = Regex("""\d(?:[ -]?\d){6,}""")
        private val PHONE_SHAPE = Regex("""(?:(?:\+|00)?20[ -]?)?0?1[0125](?:[ -]?\d){8}|(?:\+|00)\d(?:[ -]?\d){7,13}|0[2-9]\d?[ -]?\d{7,8}""")

        private val MONTHS: List<Pair<String, Int>> = listOf(
            "يناير" to 1, "فبراير" to 2, "مارس" to 3, "ابريل" to 4, "مايو" to 5, "يونيو" to 6, "يونيه" to 6, "يوليو" to 7,
            "يوليه" to 7, "اغسطس" to 8, "سبتمبر" to 9, "اكتوبر" to 10, "نوفمبر" to 11, "ديسمبر" to 12,
            "january" to 1, "february" to 2, "march" to 3, "april" to 4, "june" to 6, "july" to 7, "august" to 8,
            "september" to 9, "october" to 10, "november" to 11, "december" to 12, "jan" to 1, "feb" to 2, "mar" to 3,
            "apr" to 4, "may" to 5, "jun" to 6, "jul" to 7, "aug" to 8, "sept" to 9, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12
        )
        private fun monthNumber(word: String) = MONTHS.firstOrNull { it.first == word }?.second
        private val MONTH = MONTHS.joinToString("|") { it.first }
        private const val NOT_LETTER = "(?![a-z\\u0621-\\u064a])"
        private const val SEP = """\s*[/\-.\\]\s*"""
        private val DATE_SHAPES = listOf(
            Regex("""(\d{4})$SEP(\d{1,2})$SEP(\d{1,2})"""),
            Regex("""(\d{1,2})$SEP(\d{1,2})$SEP(\d{4}|\d{2})"""),
            Regex("""(\d{1,2})\s*(?:من\s+)?(?:شهر\s+)?($MONTH)$NOT_LETTER(?:[\s,]*(\d{4}))?"""),
            Regex("""($MONTH)\s*(\d{1,2})(?:[\s,]+(\d{4}))?"""),
            Regex("""(\d{1,2})\s*(?:من\s+)?شهر\s*(\d{1,2})"""),
            Regex("""(\d{1,2})\s*/\s*(\d{1,2})""")
        )
        private val DAY_WORD_NEXT = Regex("""^\s*(?:يوم|day)""")
        private val WEEKDAYS: List<Pair<String, Int>> = listOf(
            "الاحد" to 0, "الاثنين" to 1, "الاتنين" to 1, "الثلاثاء" to 2, "التلات" to 2, "الاربعاء" to 3, "الاربع" to 3,
            "الخميس" to 4, "الجمعه" to 5, "السبت" to 6, "sunday" to 0, "monday" to 1, "tuesday" to 2, "wednesday" to 3,
            "thursday" to 4, "friday" to 5, "saturday" to 6
        )

        /** Sunday is 0. */
        private fun weekdayOf(d: Triple<Int, Int, Int>): Int {
            val shift = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)
            val y = if (d.second < 3) d.first - 1 else d.first
            return (y + y / 4 - y / 100 + y / 400 + shift[d.second - 1] + d.third) % 7
        }

        private val MORNING = setOf("ص", "صباحا", "الصبح", "am")
        private val NOON = setOf("الظهر", "ظهرا")
        private val NIGHT = setOf("بالليل", "بليل", "ليلا")
        private const val MARKER = "صباحا|الصبح|ص|مساءا|مساء|الظهر|ظهرا|العصر|عصرا|المغرب|بالليل|بليل|ليلا|م|am|pm"
        private const val CLOCK_WORD = "(?:الساعه|ساعه|time)"
        private const val CLOCK = """(\d{1,2})(?::(\d{2}))?"""
        private const val PART_HOUR = """(?:\s*و\s*(نص|نصف|ربع|تلت)$NOT_LETTER)?"""
        private val TIME_RANGE = Regex(
            """(?:من\s*)?(?:$CLOCK_WORD\s*)?$CLOCK(?:\s*($MARKER)$NOT_LETTER)?\s*(?:-|الي|لحد|حتي|لـ|ل|to)\s*(?:$CLOCK_WORD\s*)?$CLOCK\s*($MARKER)$NOT_LETTER"""
        )
        private val TIME_SHAPES = listOf(
            Regex("""$CLOCK_WORD\s*:?\s*$CLOCK$PART_HOUR(?:\s*($MARKER)$NOT_LETTER)?"""),
            Regex("""$CLOCK$PART_HOUR\s*($MARKER)$NOT_LETTER"""),
            Regex("""(\d{1,2}):(\d{2})()()""")
        )

        private const val AMOUNT = """(\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?)(?:\s*(الاف|الف|k)$NOT_LETTER)?(?:\s*(?:جنيها|جنيه|جم|ج\.م|ج|egp|le)$NOT_LETTER)?"""
        private const val GAP = """[^\d\u0001\u0002]{0,15}?"""
        private const val DEPOSIT_WORD = "(?:العربون|عربون|المقدم|مقدم|ديبوزت|deposit|المدفوع|مدفوع|دفعت|دفع)"
        private val DEPOSIT_AFTER = Regex("(?:المبلغ\\s+)?$DEPOSIT_WORD$GAP$AMOUNT")
        private val DEPOSIT_BEFORE = Regex("$AMOUNT\\s*$DEPOSIT_WORD$NOT_LETTER")
        private val TOTAL = Regex("(?:الاجمالي|اجمالي|السعر|سعر|المبلغ|الاتفاق|total|price)$GAP$AMOUNT")

        private val LABELS: List<Label> = buildList {
            fun put(kind: Kind, anywhere: Boolean, vararg words: String) = words.forEach { add(Label(kind, anywhere, it)) }
            put(Kind.NAME, true, "الاسم", "اسم العميل", "اسم العميله", "اسم العروسه", "اسم العريس", "حجز باسم", "client name")
            put(Kind.NAME, false, "العميل", "العميله", "العروسه", "العريس", "name", "اسم")
            put(
                Kind.PHONE, false, "رقم التليفون", "رقم الموبايل", "رقم الواتساب", "رقم الواتس", "ارقام التليفون", "رقم تاني", "رقم اخر",
                "الرقم", "رقم", "الموبايل", "موبايل", "التليفون", "تليفون", "الواتساب", "الواتس", "واتساب", "واتس", "phone", "mobile", "whatsapp", "tel"
            )
            put(Kind.DATE, true, "التاريخ", "تاريخ التصوير", "ميعاد التصوير", "بتاريخ", "date")
            put(Kind.DATE, false, "تاريخ", "يوم التصوير", "الميعاد", "ميعاد", "الموعد", "موعد")
            put(
                Kind.SHOOT, true, "مكان التصوير", "مكان السيشن", "مكان الفوتوسيشن", "لوكيشن التصوير", "لوكيشن السيشن", "اللوكيشن", "لوكيشن",
                "location"
            )
            put(Kind.SHOOT, false, "التصوير في", "السيشن في", "هنتصور في")
            put(
                Kind.VENUE, true, "مكان القاعه", "اسم القاعه", "عنوان القاعه", "مكان الفرح", "مكان الزفاف", "مكان الخطوبه", "مكان الحفله",
                "venue"
            )
            put(Kind.VENUE, false, "القاعه", "الفرح في", "الخطوبه في", "الحفله في")
            put(Kind.ADDRESS, true, "العنوان", "address")
            put(Kind.ADDRESS, false, "عنوان")
            put(Kind.PLACE, true, "المكان")
            put(Kind.PLACE, false, "مكان")
            put(
                Kind.PACKAGE, true, "هحجز", "هنحجز", "عايز احجز", "عايزه احجز", "عاوز احجز", "عاوزه احجز", "حابه احجز", "حابب احجز",
                "نوع الحجز", "نوع الباقه", "اسم الباقه", "الباقه", "الباكدج", "package"
            )
            put(Kind.PACKAGE, false, "الحجز", "حجز", "باقه", "باكدج", "العرض")
            put(Kind.OCCASION, true, "نوع المناسبه", "المناسبه", "occasion")
            put(Kind.NOTE, true, "ملاحظات", "ملاحظه", "ملحوظه", "notes")
        }.sortedByDescending { it.words.length }

        private val OCCASIONS: List<Pair<String, String>> = listOf(
            "كتب كتاب" to "كتب كتاب", "كتب الكتاب" to "كتب كتاب", "زفاف" to "زفاف", "خطوبه" to "خطوبة", "تخرج" to "تخرج",
            "بورتريه" to "بورتريه", "wedding" to "زفاف", "engagement" to "خطوبة", "graduation" to "تخرج", "فرح" to "زفاف"
        )
        // فرح is also a name, so it only counts when it stands alone.
        private fun occasionOf(text: String): String? = fold(text).let { f ->
            OCCASIONS.firstOrNull { (w, _) -> if (w == "فرح") f == w || f == "الفرح" else hasWords(f, w) || hasWords(f, "ال$w") }?.second
        }

        private val HALF = Regex("""(?:half|هاف|نصف|نص)\s*-?\s*(?:day|داي|يوم)$NOT_LETTER""")
        private val FULL = Regex("""(?:full|فول)\s*-?\s*(?:day|داي|يوم)$NOT_LETTER|يوم كامل|اليوم كامل""")
        private val DAY_LENGTH = Regex("${HALF.pattern}|${FULL.pattern}")
        private val NOT_WORD = Regex("""[^a-z0-9\u0621-\u064a]+""")
        private fun packageKey(text: String): String =
            NOT_WORD.replace(FULL.replace(HALF.replace(fold(tidy(text)), " halfday "), " fullday "), " ").trim()

        private val PLACE_LEAD = setOf("في", "ف", "هو", "هي", "هيكون", "هتكون")
        private val PACKAGE_LEAD = setOf("هحجز", "هنحجز", "احجز", "عايز", "عايزه", "عاوز", "عاوزه", "حابه", "حابب", "باقه", "باكدج", "معاكم", "يوم")
        private val SESSION_WORDS = setOf("سيشن", "السيشن", "فوتوسيشن", "تصوير", "البوم", "session", "photosession")
        private val PHONE_WORDS = setOf(
            "رقم", "الرقم", "موبايل", "الموبايل", "تليفون", "التليفون", "واتس", "الواتس", "واتساب", "الواتساب", "و", "او", "تاني", "اخر",
            "phone", "mobile", "whatsapp", "tel"
        )
        private val FILLERS = setOf("و", "او", "في", "ف", "الموافق", "الساعه", "جنيه", "ج", "جم", "ده", "دي", "هو", "هي")
        private val NOT_NAMES = setOf(
            "السلام", "سلام", "عليكم", "صباح", "مساء", "الخير", "النور", "شكرا", "لو", "سمحت", "سمحتي", "سمحتم", "اهلا", "هاي", "الو", "عايز",
            "عايزه", "عاوز", "عاوزه", "حابه", "حابب", "ممكن", "انا", "احنا", "تمام", "ان", "شاء", "الله", "باقي", "الباقي", "مع", "من",
            "كام", "بكام", "التفاصيل", "البيانات", "بيانات", "تفاصيل", "دي", "ده", "hi", "hello", "thanks", "please", "the"
        )
        private val PLACE_WORDS = setOf(
            "قصر", "فندق", "قاعه", "شارع", "حي", "مدينه", "نادي", "كمبوند", "فيلا", "حديقه", "جنينه", "ستوديو", "كنيسه", "مسجد", "دار", "ميدان",
            "كورنيش", "برج", "عماره", "محطه", "منتجع", "قريه", "مطعم", "كافيه", "تجمع", "زمالك", "معادي", "مهندسين", "دقي", "مقطم", "عباسيه",
            "هرم", "hotel", "palace", "street", "club", "hall", "villa", "compound", "garden", "resort", "studio", "cafe", "restaurant"
        )
    }
}
