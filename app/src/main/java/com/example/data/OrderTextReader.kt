package com.example.data

import com.example.data.OrderWords.MoneyKind
import java.util.Calendar

/** Something the person should look at before saving, in the order they are shown. */
enum class OrderTextWarning {
    NO_NAME, NO_PHONE, BAD_PHONE, NO_DATE, BAD_DATE, PAST_DATE, YEAR_GUESSED, DAY_GUESSED, WEEKDAY_MISMATCH, SECOND_DATE,
    TIME_UNCLEAR, SEVERAL_PACKAGES, MONEY_GUESSED, MONEY_MISMATCH, MONEY_UNCLEAR
}

/** What the studio already knows, so its own packages, places and prices are recognised. */
data class OrderTextMemory(
    /** Name and price of each saved package. */
    val packages: List<Pair<String, Double>> = emptyList(),
    val places: List<String> = emptyList(),
    val clientNames: List<String> = emptyList(),
    /** Prices of earlier orders: one amount far below all of them is a deposit. */
    val prices: List<Double> = emptyList()
) {
    companion object {
        fun of(bookings: List<Booking>, packages: List<StudioPackage>) = OrderTextMemory(
            packages = packages.map { it.name to it.price },
            places = bookings.map { it.location }.distinct(),
            clientNames = bookings.map { it.clientName },
            prices = bookings.map { it.totalAmount }
        )
    }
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
    /** What is left to pay, as written or worked out from the other two. */
    val remaining: Double? = null,
    val payment: PaymentMethod? = null,
    /** Everything that has no field of its own. Nothing the client wrote is dropped silently. */
    val notes: List<String> = emptyList(),
    val warnings: List<OrderTextWarning> = emptyList()
) {
    val hasDate: Boolean get() = day > 0
    val isEmpty: Boolean
        get() = clientName.isEmpty() && phones.isEmpty() && !hasDate && hour == null && packageName.isEmpty() &&
            occasion.isEmpty() && location.isEmpty() && total == null && deposit == null && remaining == null &&
            payment == null && notes.isEmpty()
}

/**
 * Sorts a client's details, written in any order, into the fields of an order. It runs on the phone:
 * nothing the client wrote is sent anywhere.
 *
 * web/src/lib/orderText.ts is the same reader for the iPhone version. Both are tested with
 * order_text_cases.json, so change them together.
 *
 * First every line gives up what has a shape of its own: links, dates, phones, times. Then the amounts
 * of the whole message are matched with their names (price, deposit, remaining). What is left is words.
 */
class OrderTextReader private constructor(private val memory: OrderTextMemory, private val today: Triple<Int, Int, Int>) {
    private enum class Kind { NAME, PHONE, DATE, SHOOT, VENUE, ADDRESS, PLACE, PACKAGE, OCCASION, NOTE }
    private enum class RunType { FREE, PLACE, PACKAGE, OCCASION }
    private class Label(val kind: Kind, val anywhere: Boolean, val words: String)
    private class Found(val kind: Kind, val start: Int, val end: Int)
    private class Place(val kind: Kind, var text: String, val tail: String)
    private class Contact(val phone: String, var who: String)
    private class Line(var text: String, var hasDate: Boolean, val phones: List<Contact>)
    /** A note, or a name that becomes one when another is chosen. */
    private class Note(val text: String, val isName: Boolean)
    /** [tail] is a name written right after a place. */
    private class Run(val type: RunType, var text: String, var tail: String = "") {
        val whole get() = listOf(text, tail).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private val savedPackages = memory.packages.filter { it.first.isNotBlank() }
    private val names: Set<String> = HashSet(OrderWords.FIRST_NAMES).apply {
        for (client in memory.clientNames) {
            for (w in fold(tidy(client)).split(' ').take(2)) {
                if (w.length >= 3 && w.all { it.isLetter() } && w !in OrderWords.NOT_NAMES && w !in OrderWords.SESSION_WORDS &&
                    w !in OrderWords.STOPS && !isPlaceType(w) && !isArea(w)
                ) add(w)
            }
        }
    }
    private val knownPlaces: List<String> = (
        memory.places.map { trimEdges(fold(tidy(it))) }.filter { p ->
            val list = p.split(' ')
            when {
                list.size > 6 || p.isEmpty() || !p.all { it.isLetter() || it == ' ' } -> false
                list.all { isNameWord(it) || it in OrderWords.STOPS || it in OrderWords.NOT_NAMES } -> false
                else -> list.size > 1 ||
                    (p.length >= 4 && p !in OrderWords.SESSION_WORDS && occasionOf(p).isEmpty() && (!isPlaceType(p) || isArea(p)))
            }
        } + OrderWords.LANDMARKS
        ).sortedByDescending { it.length }

    /** What each one-character place stands for, as the client wrote it. */
    private val known = ArrayList<String>()

    private var name = ""
    private val contacts = ArrayList<Contact>()
    private var date: Triple<Int, Int, Int>? = null
    private var time: Pair<Int, Int>? = null
    private var payment: PaymentMethod? = null
    private var weekday: Int? = null
    private var packageText = ""
    private var occasion = ""
    private val places = ArrayList<Place>()
    private val links = ArrayList<String>()
    private val notes = ArrayList<Note>()
    private val warnings = HashSet<OrderTextWarning>()

    /** A label alone on its line names the line after it. */
    private var pending: Pair<Kind, String>? = null
    private var openPlace: Place? = null

    private var line = ""
    private var folded = ""
    private var lineHasDate = false

    private fun isNameWord(f: String) = f in names || (f.length > 3 && f[0] == 'و' && f.substring(1) in names)
    private fun expand(text: String) = if (text.none { isKnown(it) }) text else buildString {
        for (ch in text) if (isKnown(ch)) append(known.getOrElse(ch.code - KNOWN) { "" }) else append(ch)
    }
    private fun note(text: String) { notes += Note(text, false) }

    private fun setLine(text: String) {
        line = text
        folded = fold(text)
    }

    private fun cut(start: Int, end: Int, mark: Char) = setLine(line.substring(0, start) + " $mark " + line.substring(end))

    // ---- the message, line by line ----

    private fun read(raw: String): OrderTextResult {
        val lines = ArrayList<Line>()
        for (rawLine in raw.take(4000).replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            setLine(tidy(CHAT_PREFIX.replaceFirst(tidy(rawLine), "")))
            if (line.isEmpty()) continue
            lineHasDate = false
            while (true) {
                val link = LINK.find(line) ?: break
                links += link.value
                cut(link.range.first, link.range.last + 1, SOFT)
            }
            while (true) {
                val m = HOUR_WORD.find(folded) ?: break
                val at = m.range.first + m.groupValues[1].length
                val word = m.groupValues[2].ifEmpty { m.groupValues[3] }
                setLine(line.substring(0, at) + OrderWords.NUMBER_WORDS.getValue(word) + line.substring(at + word.length))
            }
            takeDate()
            val phones = takePhones()
            takeTime()
            takePayment()
            lines += Line(line, lineHasDate, phones)
        }
        for (l in lines) {
            if (date != null || OrderTextWarning.BAD_DATE in warnings) break
            setLine(l.text)
            lineHasDate = false
            takeNearDate()
            l.text = line
            l.hasDate = lineHasDate
        }

        val items = moneyItemsOf(lines.map { fold(it.text) })
        val prices = memory.prices.filter { it > 0 }
        val money = MoneyPlanner(items) { amount -> prices.size >= 10 && prices.count { it <= amount } < prices.size * 0.02 }.plan()
        for (i in items.indices.reversed()) {
            if (i !in money.used) continue
            val item = items[i]
            val next = items.getOrNull(i + 1)
            val joinsNext = i + 1 in money.used && next != null && next.line == item.line && next.gapIsPlain && next.gapBreaks == 0
            setLine(lines[item.line].text)
            // Small words between a name and its amount go with them.
            val gapEnd = if (joinsNext) line.indexOf(SOFT, item.end) else -1
            cut(item.start, if (gapEnd >= 0) gapEnd else item.end, SOFT)
            lines[item.line].text = line
        }

        for (l in lines) {
            setLine(l.text)
            lineHasDate = l.hasDate
            if (LONG_NUMBER.containsMatchIn(folded)) warnings += OrderTextWarning.BAD_PHONE
            markKnownPlaces()
            val segments = line.split(PHONE)
            val namesFirst = l.phones.isNotEmpty() && trimEdges(segments[0]).isNotEmpty()
            val lineOpenPlace = openPlace
            openPlace = null
            segments.forEachIndexed { index, segment ->
                val owner = l.phones.getOrNull(if (namesFirst) index else index - 1)
                segment.split(SOFT).forEach { readPart(it, owner, lineOpenPlace, l.phones.getOrNull(index - 1)) }
            }
        }
        return finish(money)
    }

    // ---- pieces with a shape of their own ----

    private fun clearOfDigits(start: Int, end: Int): Boolean {
        val before = folded.getOrNull(start - 1)
        val after = folded.getOrNull(end)
        val beforeOk = before == null || if (folded[start].isAsciiDigit()) !before.isAsciiDigit() && before !in "/.:-+" else !before.isLetter()
        val afterOk = after == null || !(after.isAsciiDigit() || (after in "/:" && folded.getOrNull(end + 1).isAsciiDigit()))
        return beforeOk && afterOk
    }

    private fun isBeforeToday(d: Triple<Int, Int, Int>) = dayNumber(d) < dayNumber(today)

    /** A day without a year is the next one coming. */
    private fun upcoming(day: Int, month: Int): Triple<Int, Int, Int>? {
        val thisYear = real(today.first, month, day)
        if (thisYear != null && !isBeforeToday(thisYear)) return thisYear
        return real(today.first + 1, month, day)
    }

    private fun takeDate() {
        for ((shape, regex) in DATE_SHAPES.withIndex()) {
            for (m in regex.findAll(folded).toList()) {
                val start = m.range.first
                val end = m.range.last + 1
                if (!clearOfDigits(start, end)) continue
                val g = m.groupValues
                val guessed = shape >= 5 || ((shape == 2 || shape == 3) && g[3].isEmpty())
                val found: Triple<Int, Int, Int>? = when (shape) {
                    0 -> real(g[1].toInt(), g[2].toInt(), g[3].toInt())
                    1 -> dayFirst(if (g[3].length == 2) 2000 + g[3].toInt() else g[3].toInt(), g[1].toInt(), g[2].toInt())
                    2 -> {
                        val day = g[1].toInt()
                        if (guessed && day == 6 && g[2] == "اكتوبر" && OCTOBER_CITY.containsMatchIn(folded.substring(0, start))) continue
                        if (guessed) upcoming(day, monthNumber(g[2])) else real(g[3].toInt(), monthNumber(g[2]), day)
                    }
                    3 -> if (guessed) upcoming(g[2].toInt(), monthNumber(g[1])) else real(g[3].toInt(), monthNumber(g[1]), g[2].toInt())
                    4 -> dayFirst(g[3].toInt(), g[1].toInt(), g[2].toInt())
                    6 -> {
                        if (DAY_WORD_NEXT.containsMatchIn(folded.substring(end))) continue
                        upcoming(g[1].toInt(), g[2].toInt()) ?: upcoming(g[2].toInt(), g[1].toInt())
                    }
                    else -> upcoming(g[1].toInt(), g[2].toInt())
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

    /** "Tomorrow", "next Friday", "the 15th": only when the message has no written date. */
    private fun takeNearDate() {
        val near = NEAR_DAY.find(folded)
        val next = if (near != null) null else NEXT_WEEKDAY.find(folded)
        val only = if (near != null || next != null) null else DAY_ONLY.find(folded)
        val m = near ?: next ?: only ?: return
        val g = m.groupValues
        val found: Triple<Int, Int, Int>? = when {
            near != null -> plusDays(today, if (g[1] in TODAY_WORDS) 0 else if (g[1].startsWith("بعد")) 2 else 1)
            next != null -> {
                val wanted = WEEKDAYS.first { it.first == g[1].ifEmpty { g[2] } }.second
                plusDays(today, (wanted - weekdayOf(today) + 6) % 7 + 1)
            }
            else -> {
                val day = g[1].toInt()
                val later = if (g[2].isNotEmpty() || day < today.third) 1 else 0
                if (today.second + later > 12) real(today.first + 1, 1, day) else real(today.first, today.second + later, day)
            }
        }
        if (found == null) return
        date = found
        warnings += OrderTextWarning.DAY_GUESSED
        lineHasDate = true
        cut(m.range.first, m.range.last + 1, SOFT)
    }

    private fun takePhones(): List<Contact> {
        val found = ArrayList<Contact>()
        var from = 0
        while (from <= folded.length) {
            val m = PHONE_SHAPE.find(folded, from) ?: break
            val start = m.range.first
            val end = m.range.last + 1
            val before = folded.getOrNull(start - 1)
            if (before.isAsciiDigit() || before == '+' || folded.getOrNull(end).isAsciiDigit()) {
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
        for (m in TIME_RANGE.findAll(folded).toList()) {
            val end = m.range.last + 1
            if (!clearOfDigits(m.range.first, end)) continue
            val g = m.groupValues
            val startHour = g[1].toInt()
            val endHour = g[4].toInt()
            if (startHour !in 1..23 || endHour !in 1..23) continue
            val said = g[3].ifEmpty {
                // "5 to 10 pm" starts in the evening; "10 to 2 pm" does not say.
                if (startHour <= 12 && endHour <= 12 && startHour % 12 < endHour % 12) g[6] else ""
            }
            val read = clock(startHour, g[2].toIntOrNull() ?: 0, said)
            if (read != null) time = read else warnings += OrderTextWarning.TIME_UNCLEAR
            note("الوقت: ${trimEdges(line.substring(m.range.first, end))}")
            cut(m.range.first, end, SOFT)
            return
        }
        for (regex in TIME_SHAPES) {
            for (m in regex.findAll(folded).toList()) {
                val start = m.range.first
                val end = m.range.last + 1
                if (!clearOfDigits(start, end)) continue
                val g = m.groupValues
                val hour = g[1].toInt()
                val minute = when (g[3]) {
                    "" -> g[2].toIntOrNull() ?: 0
                    "ربع" -> 15
                    "تلت" -> 20
                    else -> 30
                }
                if (hour > 23 || minute > 59) continue
                val apart = if (g[4].isNotEmpty()) null else PART_OF_DAY.find(folded)
                val read = clock(hour, minute, g[4].ifEmpty { apart?.groupValues?.get(1).orEmpty() })
                if (read != null) {
                    time = read
                } else {
                    warnings += OrderTextWarning.TIME_UNCLEAR
                    note("الوقت: ${trimEdges(line.substring(start, end))}")
                }
                if (read != null && apart != null && hour in 1..12) {
                    // Same length, so the hour stays where it was found.
                    setLine(line.replaceRange(apart.range, SOFT.toString().repeat(apart.value.length)))
                }
                cut(start, end, SOFT)
                return
            }
        }
    }

    private fun takePayment() {
        for ((method, list) in OrderWords.PAYMENTS) {
            for (phrase in list) {
                val at = folded.indexOf(phrase)
                if (payment != null || at < 0 || folded.getOrNull(at - 1).isWord() || folded.getOrNull(at + phrase.length).isWord()) continue
                payment = method
                cut(at, at + phrase.length, SOFT)
            }
        }
        // "1000 insta" is InstaPay; the word alone may be the page they came from.
        val short = if (payment != null) null else AMOUNT_BY_INSTA.find(folded)
        if (short != null) {
            payment = PaymentMethod.INSTAPAY
            val end = short.range.last + 1
            cut(end - INSTA.length, end, SOFT)
        }
    }

    private fun markKnownPlaces() {
        for (phrase in knownPlaces) {
            var at = folded.indexOf(phrase)
            while (at >= 0) {
                if (!folded.getOrNull(at - 1).isWord() && !folded.getOrNull(at + phrase.length).isWord() && known.size <= KNOWN_END - KNOWN) {
                    known += line.substring(at, at + phrase.length)
                    cut(at, at + phrase.length, (KNOWN + known.size - 1).toChar())
                }
                at = folded.indexOf(phrase, at + 1)
            }
        }
    }

    // ---- words ----

    private fun dropFillers(text: String, besidePhone: Boolean): String {
        val list = ArrayList(wordsOf(text))
        if (DAY_LENGTH.matchesAt(fold(list.takeLast(2).joinToString(" ")), 0)) return trimEdges(list.joinToString(" "))
        fun filler(w: String): Boolean {
            val f = bare(w)
            return (f.isEmpty() && !isKnown(w[0])) || f in OrderWords.FILLERS ||
                (lineHasDate && (f == "يوم" || WEEKDAYS.any { it.first == f })) || (besidePhone && f in OrderWords.PHONE_WORDS)
        }
        while (list.isNotEmpty() && filler(list[0]) && !DAY_LENGTH.matchesAt(fold(list.joinToString(" ")), 0)) list.removeAt(0)
        while (list.isNotEmpty() && filler(list[list.size - 1])) list.removeAt(list.size - 1)
        return trimEdges(list.joinToString(" "))
    }

    private fun isNameLike(f: String): Boolean {
        val list = f.split(' ')
        return list.size <= 5 &&
            list.all { w ->
                w.any { it.isLetter() } && w.all { it.isLetter() || it in "/.'-" } && w !in OrderWords.NOT_NAMES && w !in OrderWords.STOPS
            } && !(list.size == 1 && (isPlaceType(list[0]) || list[0] in OrderWords.SESSION_WORDS))
    }

    /** Splits words with nothing between them into places, packages, occasions and the rest. */
    private fun runsOf(text: String): List<Run> = RunSplitter(wordsOf(text.replace("+", " + "))).split()

    private inner class RunSplitter(private val list: List<String>) {
        private val f = list.map { bare(it) }
        private val count = list.size
        private val runs = ArrayList<Run>()
        private val free = ArrayList<Int>()

        private fun joined(from: Int, to: Int) = list.subList(from, maxOf(from, to)).joinToString(" ")
        private fun foldedPart(from: Int, to: Int) = f.subList(from, minOf(to, count)).joinToString(" ")
        private fun pushFree() {
            if (free.isNotEmpty()) runs += Run(RunType.FREE, free.joinToString(" ") { list[it] })
            free.clear()
        }
        private fun isPair(i: Int) = i >= 0 && i + 1 < count && "${f[i]} ${f[i + 1]}" in OrderWords.AREA_PAIRS
        private fun isAreaAt(i: Int) = isPair(i) || (isArea(f[i]) && !isNameWord(f[i]))
        private fun startsPackage(i: Int) = f[i] in OrderWords.SESSION_WORDS || DAY_LENGTH.matchesAt(foldedPart(i, i + 2), 0) ||
            (f[i] in OrderWords.PACKAGE_START && !(i > 0 && isPlaceType(f[i - 1])))
        private fun isNamePart(i: Int) = i > 0 && (f[i - 1] == "عبد" || f[i - 1] == "ابو" || f[i - 1] == "ام")

        /** How many words of an occasion start here. */
        private fun occasionAt(i: Int): Int {
            for ((phrase, _) in OrderWords.OCCASIONS) {
                val size = phrase.count { it == ' ' } + 1
                val here = foldedPart(i, i + size)
                if (here != phrase && here != "ال$phrase") continue
                if (phrase !in OrderWords.NAME_OCCASIONS || here != phrase) return size
                // Farah and Hannah are also names.
                val afterName = i > 0 && isNameWord(f[i - 1])
                if (i == count - 1 && (i == 0 || (i > 1 && afterName) || !afterName)) return size
            }
            return 0
        }

        fun split(): List<Run> {
            var i = 0
            while (i < count) {
                i = when {
                    isNamePart(i) -> { free += i; i + 1 }
                    isKnown(list[i][0]) || isKnown(trimEdges(list[i]).firstOrNull()) -> takeKnownPlace(i)
                    startsPackage(i) -> takePackage(i)
                    occasionAt(i) > 0 -> takeOccasion(i)
                    else -> takePlaceOrFree(i)
                }
            }
            pushFree()
            // "Nile Crystal, Maadi Corniche" is one place.
            val result = ArrayList<Run>()
            for (run in runs) {
                val last = result.lastOrNull()
                if (last?.type == RunType.PLACE && last.tail.isEmpty() && run.type == RunType.PLACE &&
                    noArticle(bare(run.text.split(' ')[0])) in ADDRESS_STARTS
                ) {
                    last.text += " ${run.text}"
                    last.tail = run.tail
                } else {
                    result += run
                }
            }
            return result
        }

        private fun takeKnownPlace(i: Int): Int {
            pushFree()
            var end = i + 1
            while (end < count) {
                end += when {
                    isPair(end) -> 2
                    isAreaAt(end) || f[end] == "باشا" -> 1
                    f[end] in OrderWords.PLACE_LEAD && end + 1 < count && isAreaAt(end + 1) -> 2
                    else -> break
                }
            }
            runs += Run(RunType.PLACE, joined(i, end))
            return end
        }

        private fun takePackage(i: Int): Int {
            pushFree()
            var end = i + 1
            while (end < count) {
                val w = if (f[end].length > 3 && f[end][0] == 'و') f[end].substring(1) else f[end]
                val joins = f[end - 1] == "+" || list[end - 1] == "+" || w != f[end]
                if (isKnown(list[end][0]) || f[end] in OrderWords.STOPS) break
                val more = list[end] == "+" || w.trimStart { it.isAsciiDigit() } in OrderWords.PACKAGE_MORE ||
                    (w.isNotEmpty() && w.all { it.isAsciiDigit() }) || (f[end] == "و" && end + 1 < count)
                val hall = isPlaceType(w) &&
                    (joins || end == count - 1 || f[end + 1] in OrderWords.STOPS || list[end + 1] == "+")
                val event = occasionAt(end)
                end += when {
                    more || hall || (joins && !isNameWord(w)) -> 1
                    event > 0 -> event
                    isPlaceType(w) || isAreaAt(end) || isNameWord(w) || f[end] in OrderWords.FILLERS -> break
                    else -> 1
                }
            }
            var last = minOf(end, count)
            end = last
            while (last > i + 1 && (list[last - 1] == "+" || f[last - 1] == "و" || (f[last - 1] == "يوم" && f[last - 2] in OrderWords.SESSION_WORDS))) last--
            runs += Run(RunType.PACKAGE, joined(i, last))
            return end
        }

        private fun takeOccasion(i: Int): Int {
            while (free.isNotEmpty() && f[free.last()] in EVENT_WORDS) free.removeAt(free.size - 1)
            pushFree()
            val size = occasionAt(i)
            runs += Run(RunType.OCCASION, occasionOf(foldedPart(i, i + size)))
            return i + size
        }

        private fun takePlaceOrFree(i: Int): Int {
            val area = isAreaAt(i) || (f[i] == "لوكيشن" && free.isNotEmpty() && !isNameWord(f[free.last()]))
            val type = isPlaceType(f[i]) && !isNameWord(f[i])
            val isLatin = f[i].firstOrNull() in 'a'..'z'
            val nextStops = i + 1 >= count || f[i + 1] in OrderWords.STOPS || list[i + 1] == "+"
            if (!area && !(type && !(nextStops && !(free.isNotEmpty() && isLatin)))) {
                free += i
                return i + 1
            }
            var start = i
            if (area || isLatin) {
                // The words before an area belong to it, unless they are a person's name.
                while (free.isNotEmpty()) {
                    val at = free.last()
                    val w = f[at]
                    val before = if (free.size > 1) f[free[free.size - 2]] else ""
                    if (isNameWord(w) || w in OrderWords.STOPS || w in OrderWords.NOT_NAMES || w in OrderWords.GREETINGS) break
                    if (before.isNotEmpty() && isNameWord(before) && (w.startsWith("ال") || free.size == 2)) break
                    free.removeAt(free.size - 1)
                    start = at
                }
            }
            pushFree()
            var end = if (isPair(i)) i + 2 else i + 1
            while (end < count && f[end] !in OrderWords.STOPS && !isKnown(list[end][0]) && !startsPackage(end) && occasionAt(end) == 0) end++
            // Two names or more at the end may be the client, when nobody else is named.
            var cutAt = end
            while (cutAt > start + (if (area) 1 else 2) && isNameWord(f[cutAt - 1]) && !isPair(cutAt - 2)) cutAt--
            val beforeTail = f[cutAt - 1]
            val hasTail = end - cutAt >= 2 && beforeTail !in OrderWords.PLACE_TITLES &&
                (isArea(beforeTail) || isPair(cutAt - 2) || !isPlaceType(beforeTail))
            runs += Run(RunType.PLACE, joined(start, if (hasTail) cutAt else end), if (hasTail) joined(cutAt, end) else "")
            return end
        }
    }

    private fun labelsIn(text: String): List<Found> {
        val found = ArrayList<Found>()
        val firstWord = text.indexOfFirst { it.isLetterOrDigit() }
        var i = 0
        while (i < text.length) {
            val hit = if (text.getOrNull(i - 1).isWord()) null else LABELS.firstOrNull { isLabelAt(text, i, it, firstWord) }
            if (hit == null) {
                i++
                continue
            }
            found += Found(hit.kind, i, i + hit.words.length)
            if (hit.kind == Kind.NOTE) break
            i += hit.words.length
        }
        return found
    }

    private fun isLabelAt(text: String, at: Int, l: Label, firstWord: Int): Boolean {
        val end = at + l.words.length
        if (!(l.anywhere || at == firstWord) || !text.startsWith(l.words, at) || text.getOrNull(end).isWord()) return false
        val before = text.substring(0, at).trimEnd().split(' ').last()
        // "level location nasr city" is the name of a place; "location: ..." is a label.
        if (l.words == "لوكيشن" && before.firstOrNull().isWord() && text.getOrNull(end) != ':') return false
        if (l.words in SPOKEN_OF && at != firstWord) return before !in OrderWords.PHONE_WORDS && NAME_NEXT.matchesAt(text.substring(end), 0)
        return true
    }

    private fun addPlace(kind: Kind, text: String, tail: String) {
        val place = Place(kind, trimEdges(text), trimEdges(tail))
        places += place
        openPlace = place
    }

    private fun isSavedPackage(text: String) = savedPackages.any { fold(it.first.trim()) == fold(text) }

    private fun assign(kind: Kind, text: String, said: String, owner: Contact?) {
        pending = null
        // "The groom: Karim, gold package": the name ends at the comma.
        val comma = if (kind == Kind.NAME) PIECES.find(text)?.range?.first ?: -1 else -1
        if (comma > 0) {
            assign(kind, trimEdges(text.substring(0, comma)), said, owner)
            plain(trimEdges(text.substring(comma + 1)), owner, null)
            return
        }
        if (kind == Kind.NAME && runsOf(text).firstOrNull()?.type == RunType.PACKAGE) {
            plain(text, owner, null)
            return
        }
        when (kind) {
            Kind.NOTE -> note(text)
            Kind.DATE, Kind.PHONE -> plain(text, owner, null)
            Kind.NAME -> {
                val couple = AND_SPOUSE.replaceFirst(text, " و")
                val runs = runsOf(couple)
                val isSplit = runs.size > 1 && runs[0].type == RunType.FREE && isNameLike(fold(runs[0].text))
                val list = ArrayList((if (isSplit) runs[0].text else couple).split(' '))
                while (list.size > 1 && bare(list.last()) in OrderWords.PHONE_WORDS) list.removeAt(list.size - 1)
                val value = trimEdges(list.joinToString(" "))
                if (name.isEmpty()) name = value else note("$said: $value")
                if (isSplit) runs.drop(1).forEach { take(it, owner) }
            }
            Kind.PACKAGE -> assignPackage(text, owner)
            Kind.OCCASION -> {
                val runs = runsOf(text)
                val split = splitAtPlace(runs)
                val value = if (split > 0 && runs.take(split).all { it.type == RunType.OCCASION }) runs[0].text else text
                if (occasion.isEmpty()) occasion = value else if (fold(occasion) != fold(value)) note("$said: $value")
                if (value != text && split > 0) runs.drop(split).forEach { take(it, owner) }
            }
            else -> assignPlace(kind, text, owner)
        }
    }

    private fun splitAtPlace(runs: List<Run>): Int = (1 until runs.size).firstOrNull { runs[it].type == RunType.PLACE } ?: -1

    private fun assignPackage(text: String, owner: Contact?) {
        val list = ArrayList(text.split(' '))
        while (list.isNotEmpty() && fold(list[0]) in OrderWords.PACKAGE_LEAD && !DAY_LENGTH.matchesAt(fold(list.joinToString(" ")), 0)) list.removeAt(0)
        val value = trimEdges(list.joinToString(" "))
        if (value.isEmpty()) return
        if (packageText.isNotEmpty()) {
            plain(value, owner, null)
            return
        }
        val runs = if (isSavedPackage(value)) emptyList() else runsOf(value)
        val split = if (runs.firstOrNull()?.type == RunType.PACKAGE) 1 else splitAtPlace(runs)
        packageText = if (split > 0) runs.take(split).joinToString(" ") { it.whole } else value
        if (split > 0) runs.drop(split).forEach { take(it, owner) }
    }

    private fun assignPlace(kind: Kind, text: String, owner: Contact?) {
        val list = wordsOf(text)
        val value = trimEdges((if (list.size > 1 && fold(list[0]) in OrderWords.PLACE_LEAD) list.drop(1) else list).joinToString(" "))
        val runs = ArrayList(runsOf(value))
        val first = runs.firstOrNull()
        fun isOther(r: Run) = r.type == RunType.PACKAGE || r.type == RunType.OCCASION ||
            (isKnown(first?.text?.firstOrNull()) && r.type == RunType.FREE && fold(r.text).split(' ').count { isNameWord(it) } >= 2)
        if (first?.type == RunType.PLACE && runs.size > 1 && isOther(runs[1])) {
            addPlace(kind, first.text, first.tail)
            val place = openPlace
            runs.drop(1).forEach { take(it, owner) }
            openPlace = place
        } else if (first?.type == RunType.PLACE && runs.size == 1) {
            addPlace(kind, first.text, first.tail)
        } else {
            // An unknown place: an occasion or a client written after it is not part of it.
            while (runs.size > 1 && (runs.last().type == RunType.OCCASION || runs.last().type == RunType.PACKAGE)) take(runs.removeAt(runs.size - 1), owner)
            val all = wordsOf(runs.joinToString(" ") { it.whole })
            var cutAt = all.size
            while (cutAt > 1 && isNameWord(bare(all[cutAt - 1]))) cutAt--
            val hasTail = all.size - cutAt >= 2 && !isNameWord(bare(all[0])) && bare(all[cutAt - 1]) !in OrderWords.PLACE_TITLES
            addPlace(
                kind, all.take(if (hasTail) cutAt else all.size).joinToString(" "), if (hasTail) all.drop(cutAt).joinToString(" ") else ""
            )
        }
    }

    private fun take(run: Run, owner: Contact?) {
        when (run.type) {
            RunType.PLACE -> {
                val text = dropFillers(run.text, false)
                val same = places.firstOrNull { fold(expand(it.text)) == fold(expand(text)) }
                if (same != null) openPlace = same else addPlace(Kind.PLACE, text, run.tail)
            }
            RunType.PACKAGE ->
                if (packageText.isEmpty()) packageText = run.text else if (fold(packageText) != fold(run.text)) note(run.text)
            RunType.OCCASION ->
                if (occasion.isEmpty()) occasion = run.text else if (fold(occasion) != fold(run.text)) note(run.text)
            RunType.FREE -> takeFree(run.text, owner)
        }
    }

    private fun takeFree(raw: String, owner: Contact?) {
        val text = dropFillers(raw, owner != null)
        if (text.isEmpty()) return
        val list = wordsOf(text)
        val f = list.map { bare(it) }
        if (f.all { it in OrderWords.GREETINGS }) return
        if (f.size == 1 && f[0] in OrderWords.CASH) {
            if (payment == null) payment = PaymentMethod.CASH
            return
        }
        var from = 0
        var to = list.size
        if (f.any { isNameWord(it) }) {
            while (from < to && (f[from] in OrderWords.NOT_NAMES || f[from] in OrderWords.FILLERS)) from++
            while (to > from && !isNameWord(f[to - 1]) && (f[to - 1] in OrderWords.NOT_NAMES || f[to - 1] in OrderWords.FILLERS)) to--
        }
        var value = trimEdges(list.subList(from, to).joinToString(" "))
        var rest = ""
        if (!isNameLike(fold(value))) {
            // A name with something else behind it.
            var size = 0
            while (from + size < to && isNameWord(f[from + size])) size++
            if (size < 2) {
                note(text)
                return
            }
            value = trimEdges(list.subList(from, from + size).joinToString(" "))
            rest = trimEdges(list.subList(from + size, to).joinToString(" "))
        }
        if (owner != null && owner.who.isEmpty()) owner.who = value else notes += Note(value, true)
        if (rest.isNotEmpty()) note(rest)
    }

    private fun plain(text: String, owner: Contact?, lineOpenPlace: Place?) {
        pending?.let { (kind, said) ->
            assign(kind, text, said, owner)
            return
        }
        for (piece in text.split(PIECES)) {
            val value = dropFillers(trimEdges(piece), owner != null)
            if (value.isEmpty()) continue
            val list = wordsOf(fold(value))
            if (list.all { bare(it) in OrderWords.GREETINGS }) continue
            // "The rest on the day": said about money, but with no amount to put anywhere.
            if (list.any { w -> moneyLabelAt(w, 0)?.second == w.length }) {
                note(value)
                continue
            }
            if (packageText.isEmpty() && isSavedPackage(value)) {
                packageText = value
                continue
            }
            // Another date than the order's own: its words stay beside it.
            if (OTHER_DATE.containsMatchIn(value)) {
                note(value)
                continue
            }
            val runs = runsOf(value)
            val isAddress = runs.size == 1 && runs[0].type == RunType.PLACE && noArticle(list[0]) in ADDRESS_STARTS
            if (lineOpenPlace != null && isAddress && owner == null && !lineHasDate) {
                lineOpenPlace.text += " ${runs[0].whole}"
                openPlace = lineOpenPlace
                continue
            }
            val stops = list.count { it in OrderWords.STOPS }
            if (stops < 2 && !(list.size > 9 && stops > 0)) {
                runs.forEach { take(it, owner) }
                continue
            }
            // Someone telling a story: what is clear goes to its field, and the words stay together in the notes.
            runs.filter { it.type != RunType.FREE }.forEach { take(it, owner) }
            note(value)
        }
    }

    /** [phoneBefore]: "010... the groom" says whose number that is, and does not start the next line. */
    private fun readPart(part: String, owner: Contact?, lineOpenPlace: Place?, phoneBefore: Contact?) {
        if (trimEdges(part).isEmpty()) return
        val labels = labelsIn(fold(part))
        fun isPlain(l: Found) = l.kind == Kind.DATE || l.kind == Kind.PHONE
        fun saidOf(l: Found) = trimEdges(part.substring(l.start, l.end))
        val before = trimEdges(part.substring(0, labels.firstOrNull()?.start ?: part.length))
        val last = labels.lastOrNull()
        val namesNextLine = labels.size == 1 && labels[0].kind in PLACE_KINDS && fold(before).split(' ').all { isNameWord(it) }
        if (last != null && before.isNotEmpty() && trimEdges(part.substring(last.end)).isEmpty() && !isPlain(last) && !namesNextLine) {
            // The labels came after their values.
            labels.forEachIndexed { i, l ->
                val value = trimEdges(part.substring(if (i > 0) labels[i - 1].end else 0, l.start))
                if (value.isNotEmpty()) {
                    if (isPlain(l)) plain(value, owner, null) else assign(l.kind, value, saidOf(l), owner)
                }
            }
            return
        }
        if (before.isNotEmpty()) plain(before, owner, lineOpenPlace)
        labels.forEachIndexed { i, l ->
            val value = trimEdges(part.substring(l.end, labels.getOrNull(i + 1)?.start ?: part.length))
            val isAfterPhone = i == 0 && before.isEmpty() && l.kind == Kind.NAME && !part.substring(l.end).trimStart().startsWith(':')
            when {
                // "010... the groom / gold package": what follows is not the groom's name.
                value.isNotEmpty() && isAfterPhone && phoneBefore != null && !isNameWord(fold(value).substringBefore(' ')) -> {
                    if (phoneBefore.who.isEmpty()) phoneBefore.who = saidOf(l)
                    plain(value, owner, null)
                }
                value.isNotEmpty() -> if (isPlain(l)) plain(value, owner, null) else assign(l.kind, value, saidOf(l), owner)
                l.kind == Kind.NAME && (owner ?: phoneBefore) != null -> (owner ?: phoneBefore)?.let { if (it.who.isEmpty()) it.who = saidOf(l) }
                !isPlain(l) -> pending = l.kind to saidOf(l)
            }
        }
    }

    // ---- putting it together ----

    private fun finish(money: MoneyPlan): OrderTextResult {
        fun nameWords(text: String) = minOf(2, fold(text).split(' ').count { isNameWord(it) })
        val nameIsSaid = name.isNotEmpty()
        if (!nameIsSaid) {
            val people = notes.filter { it.isName }.map { it.text to it } +
                contacts.filter { it.who.isNotEmpty() }.take(1).map { it.who to null }
            // The first of the best.
            people.maxByOrNull { nameWords(it.first) }?.let { (text, from) ->
                name = text
                if (from != null) notes.remove(from)
            }
        }
        for (place in places) {
            if (place.tail.isEmpty()) continue
            if (name.isNotEmpty() && (nameIsSaid || nameWords(name) > 0)) {
                place.text += " ${place.tail}"
            } else {
                if (name.isNotEmpty()) note(name)
                name = place.tail
            }
        }

        val mine = " ${fold(name)} "
        fun isOther(c: Contact) = c.who.isNotEmpty() && !mine.startsWith(" ${fold(c.who)} ")
        val ordered = (contacts.filter { !isOther(it) } + contacts.filter { isOther(it) }).distinctBy { StudioPhoneUtils.comparisonKey(it.phone) }
        val phoneNotes = ordered.mapIndexedNotNull { i, c ->
            if (isOther(c)) "${c.who}: ${c.phone}" else if (i >= 2) "رقم تاني: ${c.phone}" else null
        }

        // "The palace: ..." names nothing by itself.
        fun isOnlyType(p: Place) = ' ' !in p.text && isPlaceType(fold(p.text))
        if (places.any { !isOnlyType(it) }) places.removeAll { isOnlyType(it) }
        val main = PLACE_KINDS_BEST_FIRST.firstNotNullOfOrNull { k -> places.firstOrNull { it.kind == k } }
        val placeNotes = places.filter { it !== main }.map {
            val said = when (it.kind) {
                Kind.VENUE -> "القاعة"
                Kind.ADDRESS -> "العنوان"
                Kind.SHOOT -> "مكان التصوير"
                else -> "مكان"
            }
            "$said: ${it.text}"
        }

        val saved = savedPackage()
        if (occasion.isEmpty() && packageText.isNotEmpty()) occasion = occasionOf(expand(packageText))

        // The price of a saved package says what a lone amount is.
        var total = money.total
        var deposit = money.deposit
        var remaining = money.remaining
        var guessed = money.guessed
        if (saved != null && saved.second > 0) {
            val price = saved.second
            val lone = total ?: deposit
            if (guessed && listOfNotNull(total, deposit, remaining).size == 1 && lone != null) {
                if (lone == price) guessed = false
                total = if (lone <= price * 0.6) null else lone
                deposit = if (lone <= price * 0.6) lone else null
            }
            if (total == null) {
                val paid = deposit
                val rest = remaining
                if (paid != null && paid <= price) {
                    total = price
                    remaining = price - paid
                } else if (rest != null && rest < price) {
                    total = price
                    deposit = price - rest
                }
            }
        }
        if (guessed) warnings += OrderTextWarning.MONEY_GUESSED
        val t = total
        val d = deposit
        val r = remaining
        if (t != null && d != null && (d > t || (r != null && t != d + r))) {
            warnings += OrderTextWarning.MONEY_MISMATCH
        } else if (money.unclear) {
            warnings += OrderTextWarning.MONEY_UNCLEAR
        }

        // The form works out what is left from the price, so without one it is kept as a note.
        if (t == null && d == null && r != null) note("المتبقي: ${r.toLong()}")

        val day = date
        if (name.isEmpty()) warnings += OrderTextWarning.NO_NAME
        if (contacts.isEmpty()) warnings += OrderTextWarning.NO_PHONE
        if (day == null) warnings += OrderTextWarning.NO_DATE
        if (day != null && isBeforeToday(day)) warnings += OrderTextWarning.PAST_DATE
        if (day != null && weekday != null && weekdayOf(day) != weekday) warnings += OrderTextWarning.WEEKDAY_MISMATCH

        return OrderTextResult(
            clientName = expand(name).take(100),
            phones = ordered.take(2).map { it.phone },
            year = day?.first ?: 0, month = day?.second ?: 0, day = day?.third ?: 0,
            hour = time?.first, minute = time?.second,
            packageName = (saved?.first ?: expand(packageText)).take(120),
            packageIsSaved = saved != null,
            occasion = expand(occasion).take(80),
            location = expand(main?.text ?: links.firstOrNull() ?: "").replace(SPACES, " ").take(200),
            total = total, deposit = deposit, remaining = remaining, payment = payment,
            notes = (placeNotes + phoneNotes + (if (main != null) links else links.drop(1)) + notes.map { it.text }).map { expand(it).replace(SPACES, " ") },
            warnings = warnings.sorted()
        )
    }

    /** The one saved package these words mean; with several, the person picks. */
    private fun savedPackage(): Pair<String, Double>? {
        if (packageText.isEmpty()) return null
        val wanted = packageKey(expand(packageText))
        val same = savedPackages.filter { packageKey(it.first) == wanted }
        if (same.size == 1) return same[0]
        val asked = OrderWords.words(wanted)
        val close = savedPackages.filter {
            val theirs = OrderWords.words(packageKey(it.first))
            theirs.isNotEmpty() && (theirs.containsAll(asked) || asked.containsAll(theirs))
        }
        if (close.size > 1) warnings += OrderTextWarning.SEVERAL_PACKAGES
        return close.singleOrNull()
    }

    // ---- money ----

    private class MoneyItem(
        /** Null for an amount. */
        val label: MoneyKind?,
        val value: Double,
        val isPercent: Boolean,
        /** Looks like money without a name beside it. */
        val isMoney: Boolean,
        val line: Int,
        val start: Int,
        var end: Int,
        var colon: Boolean
    ) {
        /** Between the item before and this one. */
        var gapWords = 0
        var gapBreaks = 0
        var gapIsPlain = true
    }

    private class MoneyPlan(
        val total: Double?, val deposit: Double?, val remaining: Double?, val guessed: Boolean, val unclear: Boolean,
        val taken: Set<Double>, val used: Set<Int> = emptySet(), val score: Double = 0.0
    )

    private fun moneyItemsOf(lines: List<String>): List<MoneyItem> {
        val items = ArrayList<MoneyItem>()
        var gapWords = 0
        var gapBreaks = 0
        var gapIsPlain = true
        var lastWord = ""
        var isCounted = false
        fun put(item: MoneyItem) {
            val last = items.lastOrNull()
            if (item.label != null && last?.label == item.label && gapIsPlain && gapBreaks == 0 && last.line == item.line) {
                // "I paid a deposit of": two words for one thing.
                last.end = item.end
                last.colon = item.colon
            } else {
                item.gapWords = gapWords
                item.gapBreaks = gapBreaks
                item.gapIsPlain = gapIsPlain
                items += item
            }
            gapWords = 0
            gapBreaks = 0
            gapIsPlain = true
            lastWord = ""
        }
        lines.forEachIndexed { line, text ->
            var i = 0
            while (i < text.length) {
                val ch = text[i]
                if (text.getOrNull(i - 1).isWord() || !(ch.isLetter() || ch.isAsciiDigit())) {
                    if (ch == PHONE || ch == SOFT || ch in ",;|+" || (ch == '-' && text.getOrNull(i - 1) == ' ')) gapBreaks++
                    i++
                    continue
                }
                val joined = if (ch.isAsciiDigit()) JOINED_DIGITS.matchAt(text, i) else null
                val m = AMOUNT.matchAt(text, i)
                if (joined != null && !(m != null && m.value.trim().length >= joined.value.length)) {
                    i += joined.value.length
                    gapWords++
                    gapIsPlain = false
                    lastWord = ""
                    continue
                }
                val share = HALF_OF_IT.matchAt(text, i)
                if (share != null && items.lastOrNull()?.label == MoneyKind.DEPOSIT && gapIsPlain && !text.getOrNull(share.range.last + 1).isWord()) {
                    val end = share.range.last + 1
                    put(MoneyItem(null, if (share.value.startsWith("نص")) 50.0 else 100.0, true, false, line, i, end, false))
                    i = end
                    continue
                }
                val after = if (m == null) null else text.getOrNull(m.range.last + 1)
                if (m != null && !after.isAsciiDigit() && (ch.isAsciiDigit() || !after.isWord())) {
                    val g = m.groupValues
                    val end = m.range.last + 1
                    val value = amountOf(g)
                    val isPercent = g[12].trim() == "%"
                    val said = g[12].isNotEmpty() || g[2].isNotEmpty() || g[1].isEmpty()
                    val next = text.substring(end).trimStart().takeWhile { it.isLetter() }
                    val isCode = g[1].isNotEmpty() && ((g[1].length > 1 && g[1][0] == '0' && g[1][1].isAsciiDigit()) || g[1].length > 9)
                    if (isCode || (lastWord in OrderWords.BEFORE_NOT_MONEY && !isCounted) || next in OrderWords.AFTER_NOT_MONEY || (value < 20 && !said)) {
                        gapWords++
                        gapIsPlain = false
                        lastWord = "NUMBER"
                    } else {
                        val isMoney = !isPercent && (said || (value >= 100 && value % 50 == 0.0)) && value <= 1_000_000
                        put(MoneyItem(null, value, isPercent, isMoney, line, i, end, false))
                    }
                    i = end
                    continue
                }
                val hit = if (ch.isLetter()) moneyLabelAt(text, i) else null
                if (hit != null) {
                    val colon = text.substring(hit.second).trimStart().firstOrNull().let { it == ':' || it == '=' }
                    put(MoneyItem(hit.first, 0.0, false, false, line, i, hit.second, colon))
                    i = hit.second
                    continue
                }
                var end = i
                while (end < text.length && (text[end].isLetter() || text[end].isAsciiDigit())) end++
                val word = text.substring(i, end).trimStart { it.isAsciiDigit() }
                isCounted = word in OrderWords.COUNTED && (lastWord == "NUMBER" || ch.isAsciiDigit())
                lastWord = word
                if (lastWord !in OrderWords.MONEY_GAP) {
                    gapWords++
                    gapIsPlain = false
                }
                i = end
            }
            gapBreaks += 2
        }
        return items
    }

    /** Tries every way of putting the names beside the amounts and keeps the one whose sums make the most sense. */
    private class MoneyPlanner(private val items: List<MoneyItem>, private val isUsuallyDeposit: (Double) -> Boolean) {
        private val labels = items.indices.filter { items[it].label != null }.take(6)
        private var best: MoneyPlan? = null

        fun plan(): MoneyPlan {
            tryFrom(0, emptyList(), 0.0)
            return best!!
        }

        /** Index of an amount and how well it fits. */
        private fun options(at: Int): List<Pair<Int, Double>> {
            val found = ArrayList<Pair<Int, Double>>()
            fun add(index: Int, score: Int, gap: MoneyItem) {
                val amount = items.getOrNull(index)
                if (amount == null || amount.label != null || gap.gapWords > 4) return
                if (amount.isPercent && items[at].label != MoneyKind.DEPOSIT) return
                found += index to score - gap.gapWords * 2 - gap.gapBreaks * 1.5 - (if (amount.isMoney || amount.isPercent) 0 else 5)
            }
            items.getOrNull(at + 1)?.let { add(at + 1, if (items[at].colon) 13 else 10, it) }
            add(at - 1, if (items[at].colon) 5 else 9, items[at])
            // "price and deposit: 5000 and 1000", and the other way round.
            var from = at
            var to = at
            while (items.getOrNull(from - 1)?.label != null) from--
            while (items.getOrNull(to + 1)?.label != null) to++
            val size = to - from + 1
            if (size > 1) {
                fun allAmounts(first: Int) = (first until first + size).all { items.getOrNull(it)?.let { x -> x.label == null } == true }
                if (allAmounts(to + 1)) add(to + 1 + at - from, 9, items[to + 1])
                if (allAmounts(from - size)) add(at - size, 8, items[from])
            }
            return found
        }

        private fun tryFrom(k: Int, chosen: List<Pair<Int, Int>>, score: Double) {
            if (k < labels.size) {
                tryFrom(k + 1, chosen, score)
                for ((index, points) in options(labels[k])) {
                    val kind = items[labels[k]].label
                    val clash = chosen.any { (l, a) ->
                        a == index || (items[l].label == kind && (items[a].value != items[index].value || items[a].isPercent != items[index].isPercent))
                    }
                    if (!clash) tryFrom(k + 1, chosen + (labels[k] to index), score + points)
                }
                return
            }
            val named = HashMap<MoneyKind, Double>()
            var percent: Double? = null
            for ((l, a) in chosen) {
                if (items[a].isPercent) percent = items[a].value else named[items[l].label!!] = items[a].value
            }
            val used = HashSet<Int>()
            chosen.forEach { (l, a) -> used += l; used += a }
            val looseAt = items.indices.filter { it !in used && items[it].isMoney }
            val result = settle(named, percent, looseAt.map { items[it].value }, isUsuallyDeposit)
            val total = result.total
            val deposit = result.deposit
            var points = score
            if (total != null && ((deposit ?: 0.0) > total || (result.remaining ?: 0.0) > total)) points -= 20
            if (named.size == 3) {
                points += if (named[MoneyKind.TOTAL] == named.getValue(MoneyKind.DEPOSIT) + named.getValue(MoneyKind.REMAINING)) 8 else -6
            }
            if (total != null && deposit != null && deposit > total * 0.6) points -= 1
            if (result.guessed) points -= 1
            looseAt.forEach { if (items[it].value in result.taken) used += it else points -= 3 }
            if (best.let { it == null || points > it.score }) {
                best = MoneyPlan(result.total, result.deposit, result.remaining, result.guessed, result.unclear, result.taken, used, points)
            }
        }
    }

    companion object {
        /** [now] only decides which year a day without one belongs to, and what is already past. */
        fun read(text: String, memory: OrderTextMemory = OrderTextMemory(), now: Calendar = Calendar.getInstance()): OrderTextResult =
            OrderTextReader(memory, Triple(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH))).read(text)

        /** Gives the amounts that have no name a place beside those that have one. */
        private fun settle(named: Map<MoneyKind, Double>, percent: Double?, loose: List<Double>, isUsuallyDeposit: (Double) -> Boolean): MoneyPlan {
            var total = named[MoneyKind.TOTAL]
            var deposit = named[MoneyKind.DEPOSIT]
            var remaining = named[MoneyKind.REMAINING]
            var guessed = false
            var unclear = false
            fun isKnownAmount(v: Double) = v == total || v == deposit || v == remaining
            val left = loose.distinct().filter { !isKnownAmount(it) }.sortedDescending()
            val taken = loose.filterTo(HashSet()) { isKnownAmount(it) }
            val a = left.getOrNull(0)
            val b = left.getOrNull(1)

            if (a != null) {
                val price = total
                val paid = deposit
                val rest = remaining
                if (price == null && paid == null && rest == null) {
                    guessed = percent == null || left.size > 1
                    if (left.size == 1 && percent == null && isUsuallyDeposit(a)) deposit = a else total = a
                    taken += a
                    if (left.size == 2) {
                        // Two amounts: the price, and a deposit - or, when it is more than half, what is left.
                        if (b!! > a / 2) remaining = b else deposit = b
                        taken += b
                    } else if (left.size == 3 && a == b!! + left[2]) {
                        deposit = left[2]
                        taken += b
                        taken += left[2]
                    } else if (left.size > 2) {
                        unclear = true
                    }
                } else if (price != null && paid == null && rest == null) {
                    if (left.size == 1 && a < price) {
                        if (a > price / 2) remaining = a else deposit = a
                        guessed = true
                        taken += a
                    } else if (left.size == 2 && a + b!! == price) {
                        deposit = b
                        guessed = true
                        taken += a
                        taken += b
                    } else {
                        unclear = true
                    }
                } else if (price == null && (paid == null || rest == null)) {
                    val said = paid ?: rest!!
                    val whole = left.firstOrNull { it - said in left }
                    if (whole != null) {
                        total = whole
                        taken += whole
                        taken += whole - said
                    } else if (a > said) {
                        total = a
                        taken += a
                    } else if (paid == null) {
                        deposit = a
                        taken += a
                    }
                }
            }
            val price = total
            if (percent != null && deposit == null && price != null) deposit = Math.round(price * percent / 100).toDouble()
            val paid = deposit
            val rest = remaining
            if (price == null && paid != null && rest != null) total = paid + rest
            else if (paid == null && price != null && rest != null && price > rest) deposit = price - rest
            else if (rest == null && price != null && paid != null && price >= paid) remaining = price - paid
            loose.filterTo(taken) { isKnownAmount(it) }
            if (loose.any { it !in taken }) unclear = true
            if (named.size == 3 && named[MoneyKind.TOTAL] != (deposit ?: 0.0) + (remaining ?: 0.0)) unclear = true
            return MoneyPlan(total, deposit, remaining, guessed, unclear, taken)
        }

        /** Null when it could be morning or evening: twelve hours wrong is worse than a field left to fill in. */
        private fun clock(hour: Int, minute: Int, marker: String): Pair<Int, Int>? = when {
            minute > 59 -> null
            hour == 0 || hour > 12 -> hour to minute
            marker.isEmpty() -> if (hour == 12) hour to minute else null
            marker in MORNING -> (if (hour == 12) 0 else hour) to minute
            marker in NOON && hour in 10..11 -> hour to minute
            marker in NIGHT && (hour == 12 || hour < 5) -> null
            else -> (if (hour == 12) 12 else hour + 12) to minute
        }

        private fun real(year: Int, month: Int, day: Int): Triple<Int, Int, Int>? {
            if (year !in 2000..2100 || month !in 1..12 || day < 1) return null
            val days = when (month) {
                2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
                4, 6, 9, 11 -> 30
                else -> 31
            }
            return if (day <= days) Triple(year, month, day) else null
        }

        private fun dayNumber(d: Triple<Int, Int, Int>) = d.first * 10_000 + d.second * 100 + d.third
        private fun calendarOf(d: Triple<Int, Int, Int>) = Calendar.getInstance().apply { clear(); set(d.first, d.second - 1, d.third, 12, 0) }
        /** Sunday is 0. */
        private fun weekdayOf(d: Triple<Int, Int, Int>) = calendarOf(d).get(Calendar.DAY_OF_WEEK) - 1
        private fun plusDays(d: Triple<Int, Int, Int>, days: Int) = calendarOf(d).run {
            add(Calendar.DAY_OF_MONTH, days)
            Triple(get(Calendar.YEAR), get(Calendar.MONTH) + 1, get(Calendar.DAY_OF_MONTH))
        }

        private const val PHONE = '\u0001'
        private const val SOFT = '\u0002'

        /** Each place the studio knows is one character while the text is read, so its words are never taken for something else. */
        private const val KNOWN = 0xE000
        private const val KNOWN_END = 0xF8FF
        private fun isKnown(ch: Char?) = ch != null && ch.code in KNOWN..KNOWN_END

        private fun Char?.isAsciiDigit() = this != null && this in '0'..'9'
        private fun Char?.isWord() = this != null && this.isLetter()

        private fun isDropped(ch: Char) = when (ch.code) {
            in 0x200B..0x200F, in 0x202A..0x202E, in 0x2066..0x2069, 0xFEFF, in KNOWN..KNOWN_END, 0x0640, in 0x064B..0x065F, 0x0670,
            '*'.code, PHONE.code, SOFT.code -> true
            else -> false
        }
        private const val INSTA = "انستا"
        private val AMOUNT_BY_INSTA = Regex("\\d (?:جنيه |ج )?انستا(?!\\p{L})")
        private val BLANKS = Regex("[ \\t\\u00A0\\u202F\\u2007]+")
        private val SPACES = Regex(" {2,}")
        /** The star in an album of 30*80, not the ones around bold text. */
        private val SIZE = Regex("(\\d)[*xX](?=\\d{1,3}(?!\\d))")
        private fun tidy(raw: String) = SIZE.replace(StudioDigits.normalizeToLatin(raw), "$1×").filterNot { isDropped(it) }.replace(BLANKS, " ").trim()

        /** For comparing only. One character in, one character out, so positions stay the same. */
        private fun fold(text: String) = buildString(text.length) {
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
        private fun bare(w: String) = fold(trimEdges(w))
        private fun wordsOf(text: String) = text.split(' ').filter { it.isNotEmpty() }
        private fun noArticle(f: String) = f.removePrefix("ال")
        private fun isPlaceType(f: String) = f in OrderWords.PLACE_TYPES || noArticle(f) in OrderWords.PLACE_TYPES
        private fun isArea(f: String) = f in OrderWords.AREAS || noArticle(f) in OrderWords.AREAS

        private fun hasWords(text: String, phrase: String): Boolean {
            var i = text.indexOf(phrase)
            while (i >= 0) {
                if (!text.getOrNull(i - 1).isWord() && !text.getOrNull(i + phrase.length).isWord()) return true
                i = text.indexOf(phrase, i + 1)
            }
            return false
        }

        /** A name that is also an occasion only counts when it stands alone. */
        private fun occasionOf(text: String): String {
            val f = fold(text)
            return OrderWords.OCCASIONS.firstOrNull { (w, _) ->
                if (w in OrderWords.NAME_OCCASIONS) f == w || f == "ال$w" else hasWords(f, w) || hasWords(f, "ال$w")
            }?.second.orEmpty()
        }

        private val CHAT_PREFIX = Regex("^\\[[^\\]]*\\d{1,2}:\\d{2}[^\\]]*\\]\\s*[^:]{1,40}:\\s*")
        private val LINK = Regex("(?:https?://|maps\\.app\\.goo\\.gl/)\\S+", RegexOption.IGNORE_CASE)
        /** Not the comma inside 3,000. */
        private val PIECES = Regex(",(?!\\d{3}(?!\\d))|[;|]| - ")
        private val OTHER_DATE = Regex("\\d[/.-]\\d{1,2}[/.-]\\d")
        private val LONG_NUMBER = Regex("\\d(?:[ -]?\\d){6,}")
        private val PHONE_SHAPE = Regex(
            "(?:(?:\\+|00)?20[ -]?)?0?1[0125](?:[ -]?\\d){8}|(?:\\+|00)\\d(?:[ -]?\\d){7,13}|0[2-9]\\d?[ -]?\\d{7,8}"
        )

        private val MONTHS = listOf(
            "يناير" to 1, "فبراير" to 2, "مارس" to 3, "ابريل" to 4, "مايو" to 5, "يونيو" to 6, "يونيه" to 6, "يوليو" to 7, "يوليه" to 7,
            "اغسطس" to 8, "سبتمبر" to 9, "اكتوبر" to 10, "نوفمبر" to 11, "ديسمبر" to 12,
            "january" to 1, "february" to 2, "march" to 3, "april" to 4, "june" to 6, "july" to 7, "august" to 8, "september" to 9,
            "october" to 10, "november" to 11, "december" to 12, "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
            "jul" to 7, "aug" to 8, "sept" to 9, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12
        )
        private fun monthNumber(word: String) = MONTHS.firstOrNull { it.first == word }?.second ?: 0
        private val MONTH = MONTHS.joinToString("|") { it.first }
        private const val START = "(?<![a-z\\u0621-\\u064a])"
        private const val NOT_LETTER = "(?![a-z\\u0621-\\u064a])"
        private const val SEP = "\\s*[/\\-.\\\\]\\s*"
        private val DATE_SHAPES = listOf(
            "(\\d{4})$SEP(\\d{1,2})$SEP(\\d{1,2})",
            "(\\d{1,2})$SEP(\\d{1,2})$SEP(\\d{4}|\\d{2})",
            "(\\d{1,2})\\s*(?:من\\s+)?(?:شهر\\s+)?($MONTH)$NOT_LETTER(?:[\\s,]*(\\d{4}))?",
            "($MONTH)\\s*(\\d{1,2})(?:[\\s,]+(\\d{4}))?",
            "(\\d{1,2}) (\\d{1,2}) (20\\d{2})",
            "(\\d{1,2})\\s*(?:من\\s+)?شهر\\s*(\\d{1,2})",
            "(\\d{1,2})\\s*/\\s*(\\d{1,2})",
            "(?:يوم|بتاريخ|التاريخ|تاريخ|date)\\s*:?\\s*(\\d{1,2})[-.](\\d{1,2})"
        ).map { Regex(it) }
        private val DAY_WORD_NEXT = Regex("^\\s*(?:يوم|day)")
        /** The city called 6th of October is not a date. */
        private val OCTOBER_CITY = Regex("(?:مدينه|حدايق|كمبوند)\\s*$")
        private val WEEKDAYS = listOf(
            "الاحد" to 0, "الاثنين" to 1, "الاتنين" to 1, "الثلاثاء" to 2, "التلات" to 2, "الاربعاء" to 3, "الاربع" to 3, "الخميس" to 4,
            "الجمعه" to 5, "السبت" to 6, "sunday" to 0, "monday" to 1, "tuesday" to 2, "wednesday" to 3, "thursday" to 4, "friday" to 5,
            "saturday" to 6
        )
        private val WEEKDAY = WEEKDAYS.joinToString("|") { it.first }
        private val NEXT_WEEKDAY = Regex(
            "$START(?:يوم\\s+)?($WEEKDAY)\\s+(?:الجايه|الجاي|اللي جاي|اللي جايه|القادمه|القادم|دي|ده)$NOT_LETTER|$START(?:next|this)\\s+($WEEKDAY)$NOT_LETTER"
        )
        private val NEAR_DAY = Regex("$START(بعد بكره|بعد بكرا|بكره|بكرا|النهارده|انهارده|tomorrow|today)$NOT_LETTER")
        private val TODAY_WORDS = setOf("النهارده", "انهارده", "today")
        private val DAY_ONLY = Regex(
            "$START(?:يوم|بتاريخ)\\s+(\\d{1,2})(?![\\d/:.%-])(?!\\s*(?:$MONTH|شهر|ساعه|ساعات|يوم))(?:\\s+(?:الشهر\\s+)?(الجاي|القادم))?"
        )

        private val MORNING = setOf("ص", "صباحا", "الصبح", "am")
        private val NOON = setOf("الظهر", "ظهرا")
        private val NIGHT = setOf("بالليل", "بليل", "ليلا")
        private const val MARKER = "صباحا|الصبح|ص|مساءا|مساء|الظهر|ظهرا|العصر|عصرا|المغرب|بالليل|بليل|ليلا|م|am|pm"
        private const val CLOCK_WORD = "(?:الساعه|ساعه|time)"
        private const val CLOCK = "(\\d{1,2})(?::(\\d{2}))?"
        private const val PART_HOUR = "(?:\\s*و\\s*(نص|نصف|ربع|تلت)$NOT_LETTER)?"
        private val TIME_RANGE = Regex(
            "(?:من\\s*)?(?:$CLOCK_WORD\\s*)?$CLOCK(?:\\s*($MARKER)$NOT_LETTER)?\\s*(?:-|الي|لحد|حتي|لـ|ل|to)\\s*(?:$CLOCK_WORD\\s*)?$CLOCK\\s*($MARKER)$NOT_LETTER"
        )
        private val TIME_SHAPES = listOf(
            "$CLOCK_WORD\\s*:?\\s*$CLOCK$PART_HOUR(?:\\s*($MARKER)$NOT_LETTER)?",
            "$CLOCK$PART_HOUR\\s*($MARKER)$NOT_LETTER",
            "(\\d{1,2}):(\\d{2})()()"
        ).map { Regex(it) }
        private val NUMBER_WORD = OrderWords.NUMBER_WORDS.keys.joinToString("|")
        private val HUNDRED_WORD = OrderWords.HUNDRED_WORDS.keys.joinToString("|")
        private val THOUSAND_WORD = OrderWords.THOUSAND_WORDS.keys.joinToString("|")
        /** An hour written in words, next to something that says it is an hour. */
        private val HOUR_WORD = Regex(
            "$START(?:($CLOCK_WORD\\s+)($NUMBER_WORD)$NOT_LETTER|($NUMBER_WORD)(?=$PART_HOUR\\s+(?:الصبح|صباحا|مساء|مساءا|الظهر|العصر|المغرب|بالليل)$NOT_LETTER))"
        )
        /** Said somewhere else in the line than beside the hour. */
        private val PART_OF_DAY = Regex("$START(الصبح|صباحا|الظهر|العصر|المغرب|مساء|مساءا|بالليل)$NOT_LETTER(?!\\s*(?:الخير|النور|الفل))")
        /** "The bride Nora and the groom Karim". */
        private val AND_SPOUSE = Regex("\\s+و(?:العريس|العروس[ةه])\\s+(?=\\p{L})")

        private fun labels(kind: Kind, anywhere: Boolean, vararg words: String) = words.map { Label(kind, anywhere, it) }
        private val LABELS = listOf(
            labels(Kind.NAME, true, "الاسم", "اسم العميل", "اسم العميله", "اسم العروسه", "اسم العريس", "حجز باسم", "client name", "العروسه", "العريس"),
            labels(Kind.NAME, false, "العميل", "العميله", "name", "اسم", "باسم"),
            labels(
                Kind.PHONE, false, "رقم التليفون", "رقم الموبايل", "رقم الواتساب", "رقم الواتس", "ارقام التليفون", "رقم تاني", "رقم اخر", "الرقم",
                "رقم", "الموبايل", "موبايل", "التليفون", "تليفون", "الواتساب", "الواتس", "واتساب", "واتس", "phone", "mobile", "whatsapp", "tel"
            ),
            labels(Kind.DATE, true, "التاريخ", "تاريخ التصوير", "ميعاد التصوير", "بتاريخ", "date"),
            labels(Kind.DATE, false, "تاريخ", "يوم التصوير", "الميعاد", "ميعاد", "الموعد", "موعد"),
            labels(
                Kind.SHOOT, true, "مكان التصوير", "مكان السيشن", "مكان الفوتوسيشن", "لوكيشن التصوير", "لوكيشن السيشن", "اللوكيشن", "لوكيشن",
                "location"
            ),
            labels(Kind.SHOOT, true, "التصوير في", "السيشن في", "هنتصور في"),
            labels(
                Kind.VENUE, true, "مكان القاعه", "اسم القاعه", "عنوان القاعه", "مكان الفرح", "مكان الزفاف", "مكان الخطوبه", "مكان الحفله", "venue"
            ),
            labels(Kind.VENUE, false, "القاعه", "الفرح في", "الخطوبه في", "الحفله في"),
            labels(Kind.ADDRESS, true, "العنوان", "address"),
            labels(Kind.ADDRESS, false, "عنوان"),
            labels(Kind.PLACE, true, "المكان"),
            labels(Kind.PLACE, false, "مكان"),
            labels(
                Kind.PACKAGE, true, "هحجز", "هنحجز", "عايز احجز", "عايزه احجز", "عاوز احجز", "عاوزه احجز", "حابه احجز", "حابب احجز", "نوع الحجز",
                "نوع الباقه", "اسم الباقه", "الباقه", "الباكدج", "package"
            ),
            labels(Kind.PACKAGE, false, "الحجز", "حجز", "باقه", "باكدج", "العرض"),
            labels(Kind.OCCASION, true, "نوع المناسبه", "المناسبه", "occasion"),
            labels(Kind.NOTE, true, "ملاحظات", "ملاحظه", "ملحوظه", "notes")
        ).flatten().sortedByDescending { it.words.length }
        /** A line that starts like this carries on the address above it. */
        private val ADDRESS_STARTS = OrderWords.words("شارع حي مدينه ميدان كورنيش عماره منطقه طريق برج street")
        /** The bride and groom are also spoken about ("the groom's number"), so these need a name after them. */
        private val SPOKEN_OF = OrderWords.words("العروسه العريس")
        private val NAME_NEXT = Regex("\\s*:?\\s*\\p{L}")
        private val EVENT_WORDS = OrderWords.words("حفله يوم ليله مناسبه")
        private val PLACE_KINDS = setOf(Kind.SHOOT, Kind.VENUE, Kind.ADDRESS, Kind.PLACE)
        private val PLACE_KINDS_BEST_FIRST = listOf(Kind.SHOOT, Kind.PLACE, Kind.VENUE, Kind.ADDRESS)

        private const val HALF = "(?:half|هاف|نصف|نص)\\s*-?\\s*(?:day|داي|يوم)$NOT_LETTER"
        private const val FULL = "(?:full|فول)\\s*-?\\s*(?:day|داي|يوم)$NOT_LETTER|يوم كامل|اليوم كامل"
        private val HALF_DAY = Regex(HALF)
        private val FULL_DAY = Regex(FULL)
        private val DAY_LENGTH = Regex("(?:$HALF|$FULL)")
        private val NOT_IN_KEY = Regex("[^a-z0-9\\u0621-\\u064a]+")
        private fun packageKey(text: String) =
            fold(tidy(text)).replace(HALF_DAY, " halfday ").replace(FULL_DAY, " fullday ").replace(NOT_IN_KEY, " ").trim()

        private const val NUMBER = "(?:\\d{1,3}(?:,\\d{3})+(?!\\d)|\\d{1,3}\\.000(?!\\d)|\\d+(?:\\.\\d+)?)"
        private val AND_PART = "(?:\\s*و\\s*(?:($HUNDRED_WORD|نص|نصف|ربع)|(\\d{3}))(?![\\da-z\\u0621-\\u064a]))?"
        private val AMOUNT = Regex(
            "(?:($NUMBER)(?:\\s*((?:الاف|تلاف|الف|k))$NOT_LETTER$AND_PART)?|($NUMBER_WORD)\\s+(?:الاف|تلاف|الف)$NOT_LETTER$AND_PART" +
                "|($THOUSAND_WORD)$NOT_LETTER(?!\\s*(?:مبروك|شكر|سلامه|هنا))$AND_PART|($HUNDRED_WORD)$NOT_LETTER)" +
                "(\\s*(?:جنيها|جنيه|جم|ج\\.م|ج|egp|le|l\\.e)$NOT_LETTER|\\s*%)?"
        )
        /** Digits joined by a slash, colon or dash are a date, a time or a code. */
        private val JOINED_DIGITS = Regex("\\d{1,4}(?:\\s?[/:.×\\\\]\\s?\\d{1,4})+|\\d{1,2}-\\d{1,2}(?!\\d)")
        private val HALF_OF_IT = Regex(
            "(?:نص|نصف)\\s+(?:المبلغ|السعر|الحساب|التمن)|(?:المبلغ|الحساب|السعر)\\s+(?:كله|كامل|بالكامل)|كل\\s+(?:المبلغ|الحساب)|كامل\\s+(?:المبلغ|الحساب)|بالكامل"
        )
        private val THOUSANDS_WITH_DOT = Regex("\\d{1,3}\\.000")

        private fun partOf(word: String, digits: String): Double = when {
            digits.isNotEmpty() -> digits.toDouble()
            word.isEmpty() -> 0.0
            word == "ربع" -> 250.0
            else -> (OrderWords.HUNDRED_WORDS[word] ?: 500).toDouble()
        }

        private fun amountOf(g: List<String>): Double = when {
            // Some write five thousand as 5.000.
            THOUSANDS_WITH_DOT.matches(g[1]) -> g[1].replace(".", "").toDouble()
            g[1].isNotEmpty() -> g[1].replace(",", "").toDouble() * (if (g[2].isEmpty()) 1 else 1000) + partOf(g[3], g[4])
            g[5].isNotEmpty() -> OrderWords.NUMBER_WORDS.getValue(g[5]) * 1000 + partOf(g[6], g[7])
            g[8].isNotEmpty() -> OrderWords.THOUSAND_WORDS.getValue(g[8]) + partOf(g[9], g[10])
            else -> OrderWords.HUNDRED_WORDS.getValue(g[11]).toDouble()
        }

        /** One letter wrong, missing, added, or two swapped. */
        private fun almost(a: String, b: String): Boolean {
            if (kotlin.math.abs(a.length - b.length) > 1) return false
            var i = 0
            while (i < a.length && i < b.length && a[i] == b[i]) i++
            if (a.length == b.length) {
                return a.drop(i + 1) == b.drop(i + 1) || (i + 1 < a.length && a[i] == b[i + 1] && a[i + 1] == b[i] && a.drop(i + 2) == b.drop(i + 2))
            }
            return if (a.length > b.length) a.drop(i + 1) == b.drop(i) else a.drop(i) == b.drop(i + 1)
        }

        private val HELD_LETTER = Regex("(.)\\1{2,}")

        /** What the name of an amount means and where it ends. */
        private fun moneyLabelAt(text: String, at: Int): Pair<MoneyKind, Int>? {
            // "and the rest": the و is joined to the word.
            for (start in if (text.getOrNull(at) == 'و') listOf(at, at + 1) else listOf(at)) {
                var best: Pair<MoneyKind, Int>? = null
                for ((kind, list) in OrderWords.MONEY_LABELS) {
                    for (w in list) {
                        val end = start + w.length
                        if (text.startsWith(w, start) && !text.getOrNull(end).isWord() && end > (best?.second ?: 0)) best = kind to end
                    }
                }
                if (best != null) return best
                var end = start
                while (text.getOrNull(end).isWord()) end++
                // A letter held down on the keyboard counts once.
                val word = text.substring(start, end).replace(HELD_LETTER, "$1")
                if (word.length < 5) continue
                for ((kind, list) in OrderWords.MONEY_TYPOS) if (list.any { almost(word, it) }) return kind to end
            }
            return null
        }
    }
}
