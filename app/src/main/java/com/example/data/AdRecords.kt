package com.example.data

import androidx.compose.runtime.Immutable
import com.example.ui.i18n.AppLanguage
import java.math.BigDecimal
import kotlin.math.abs

@Immutable
data class AdSlot(
    /** Day of the month (1 to 31), or hour of the day (0 to 23). */
    val at: Int,
    val spend: Double,
    /** null: the report did not say. */
    val messages: Double?
)

enum class AdBudgetKind { DAILY, LIFETIME }

@Immutable
data class AdRecord(
    val id: String,
    val campaign: String,
    /** year * 12 + month, January is 0. */
    val month: Int,
    val spend: Double,
    val messages: Double?,
    /** Clients who were really interested, counted by the studio. */
    val interested: Double?,
    val budget: Double?,
    val budgetKind: AdBudgetKind?,
    /** Days of the month the report covers, one bit for each day. */
    val covered: Int,
    val days: List<AdSlot>,
    val hours: List<AdSlot>,
    val hoursCovered: Int,
    /** The studio already wrote this cost by hand, so it adds nothing to the expenses. */
    val recordedByHand: Boolean
)

@Immutable
data class AdImport(
    /** What to keep, each joined with what an older report said. */
    val records: List<AdRecord>,
    /** Campaigns that share some days with an older report in a way nobody can take apart. */
    val conflicts: List<String>,
    /** How many were there before. */
    val updated: Int
)

/**
 * One campaign's results in one month, kept as that month's advertising expense, so the cost of an ad is
 * one number in one place and can never be counted twice. Same record as adRecords.ts on the iPhone.
 */
object AdRecords {
    private const val MARK = "ads1|"
    private const val NOTE_START = "من تقرير الإعلانات "
    private const val MAX_NOTE = 1000
    private val ID = Regex("""^ad_([0-9]{4})([0-9]{2})_""")

    fun cents(value: Double): Double = Math.round(value * 100) / 100.0
    private fun text(value: Double): String = BigDecimal(cents(value).toString()).stripTrailingZeros().toPlainString()

    fun campaignKey(name: String): String = StudioArabicSearch.normalize(name)

    private fun hash(value: String, seed: Int): String {
        var h = seed
        for (ch in value) {
            h = (h xor (ch.code and 0xff)) * 0x01000193
            h = (h xor (ch.code shr 8)) * 0x01000193
        }
        return h.toUInt().toString(36)
    }

    /** The same campaign and month always give the same document, so a report imported again replaces itself. */
    fun idOf(month: Int, campaign: String): String {
        val key = campaignKey(campaign)
        val whenText = "${month / 12}${(month % 12 + 1).toString().padStart(2, '0')}"
        return "ad_${whenText}_${hash(key, 0x811c9dc5.toInt())}${hash(key, 0x1234567)}"
    }

    fun isAdRecord(e: StudioExpense): Boolean =
        e.category == ExpenseCategory.ADS.name && e.id.startsWith("ad_") && MARK in e.note

    // --- The days a report covers ---

    fun daysMask(from: Int, to: Int): Int {
        var mask = 0
        for (day in maxOf(1, from)..minOf(31, to)) mask = mask or (1 shl (day - 1))
        return mask
    }

    fun hasDay(mask: Int, day: Int): Boolean = (mask ushr (day - 1)) and 1 == 1
    fun daysOf(mask: Int): List<Int> = (1..31).filter { hasDay(mask, it) }

    private fun writeMask(mask: Int): String {
        val parts = mutableListOf<String>()
        var day = 1
        while (day <= 31) {
            if (hasDay(mask, day)) {
                val from = day
                while (day < 31 && hasDay(mask, day + 1)) day++
                parts += if (from == day) "$day" else "$from-$day"
            }
            day++
        }
        return parts.joinToString(",")
    }

    private fun readMask(raw: String): Int = raw.split(',').fold(0) { mask, part ->
        val ends = part.split('-').map { it.trim().toIntOrNull() }
        val from = ends[0] ?: 0
        if (from >= 1) mask or daysMask(from, ends.getOrNull(1) ?: from) else mask
    }

    // --- Saved as text in the expense's note ---

    private fun writeSlots(slots: List<AdSlot>, short: Boolean): String = slots.joinToString(",") { s ->
        val spend = if (short) Math.round(s.spend).toString() else text(s.spend)
        "${s.at}:$spend" + if (s.messages == null) "" else ":${Math.round(s.messages)}"
    }

    private fun amount(raw: String?): Double? = raw?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

    private fun readSlots(raw: String, range: IntRange): List<AdSlot> = raw.split(',').mapNotNull { part ->
        val fields = part.split(':')
        val at = fields[0].trim().toIntOrNull()?.takeIf { it in range } ?: return@mapNotNull null
        val spend = amount(fields.getOrNull(1)) ?: return@mapNotNull null
        AdSlot(at, spend, amount(fields.getOrNull(2)))
    }.sortedBy { it.at }

    fun note(r: AdRecord): String {
        fun write(short: Boolean, withHours: Boolean): String {
            val fields = mutableListOf("s=${text(r.spend)}")
            r.messages?.let { fields += "m=${Math.round(it)}" }
            r.interested?.let { fields += "i=${Math.round(it)}" }
            r.budget?.let { fields += "b=${text(it)}" + if (r.budgetKind == null) "" else ":${r.budgetKind.name[0]}" }
            fields += "c=${writeMask(r.covered)}"
            if (r.days.isNotEmpty()) fields += "d=${writeSlots(r.days, false)}"
            if (withHours && r.hours.isNotEmpty()) {
                fields += "h=${writeSlots(r.hours, short)}"
                fields += "hc=${writeMask(r.hoursCovered)}"
            }
            if (r.recordedByHand) fields += "x=1"
            return NOTE_START + MARK + fields.joinToString("|")
        }
        // The database keeps at most 1000 letters. The daily numbers matter most, so the hours give way first.
        return write(short = false, withHours = true).takeIf { it.length <= MAX_NOTE }
            ?: write(short = true, withHours = true).takeIf { it.length <= MAX_NOTE }
            ?: write(short = true, withHours = false).take(MAX_NOTE)
    }

    private fun monthOf(millis: Long): Int = BusinessDays.monthOfDay(BusinessDays.dayOf(millis))

    /** The campaign behind an expense, or null when it is an ordinary expense. */
    fun read(e: StudioExpense): AdRecord? {
        if (!isAdRecord(e) || e.dateMillis <= 0) return null
        val fields = e.note.substringAfter(MARK).split('|').associate { it.substringBefore('=') to it.substringAfter('=', "").trim() }
        val budget = fields["b"].orEmpty().split(':')
        val id = ID.find(e.id)?.groupValues
        val idMonth = id?.get(2)?.toInt()?.takeIf { it in 1..12 }
        return AdRecord(
            id = e.id,
            campaign = e.title,
            month = if (id != null && idMonth != null) id[1].toInt() * 12 + idMonth - 1 else monthOf(e.dateMillis),
            spend = amount(fields["s"]) ?: e.amount,
            messages = amount(fields["m"]),
            interested = amount(fields["i"]),
            budget = amount(budget[0]),
            budgetKind = when (budget.getOrNull(1)) {
                "D" -> AdBudgetKind.DAILY
                "L" -> AdBudgetKind.LIFETIME
                else -> null
            },
            covered = readMask(fields["c"].orEmpty()),
            days = readSlots(fields["d"].orEmpty(), 1..31),
            hours = readSlots(fields["h"].orEmpty(), 0..23),
            hoursCovered = readMask(fields["hc"].orEmpty()),
            recordedByHand = fields["x"] == "1"
        )
    }

    fun readAll(expenses: List<StudioExpense>): List<AdRecord> = expenses.mapNotNull(::read)

    /** The expense that holds this record. */
    fun expense(r: AdRecord): StudioExpense {
        val day = daysOf(r.covered).lastOrNull() ?: 1
        return StudioExpense(
            id = idOf(r.month, r.campaign),
            title = r.campaign.trim().take(160),
            category = ExpenseCategory.ADS.name,
            amount = if (r.recordedByHand) 0.0 else cents(r.spend),
            dateMillis = BusinessDays.noonOf(BusinessDays.firstDayOf(r.month) + day - 1),
            note = note(r)
        )
    }

    /** What an expense says about itself in a list: the note as typed, or a campaign's result in words. */
    fun noteText(e: StudioExpense, language: AppLanguage): String {
        val record = read(e) ?: return e.note
        val en = language.isEnglish
        val messages = record.messages?.let { Math.round(it) }
        return listOfNotNull(
            if (en) "From the ads report" else "من تقرير الإعلانات",
            messages?.let { if (en) "$it message(s)" else "$it رسالة" },
            if (!record.recordedByHand) null else if (en) "its cost is written separately" else "مصروفه متسجل لوحده"
        ).joinToString(if (en) ", " else "، ")
    }

    /** Campaign names to pick from, the newest first. */
    fun campaignNames(expenses: List<StudioExpense>): List<String> {
        val newest = LinkedHashMap<String, AdRecord>()
        for (r in readAll(expenses)) {
            val kept = newest[campaignKey(r.campaign)]
            if (kept == null || r.month > kept.month) newest[campaignKey(r.campaign)] = r
        }
        return newest.values.sortedWith(compareByDescending<AdRecord> { it.month }.thenByDescending { it.spend }).map { it.campaign }
    }

    // --- A newer report over an older one ---

    private fun sumSpend(slots: List<AdSlot>) = cents(slots.sumOf { it.spend })
    fun sumMessages(slots: List<AdSlot>): Double? = slots.mapNotNull { it.messages }.takeIf { it.isNotEmpty() }?.sum()

    /** One unknown part makes the whole unknown: a cost per message must never count spend whose messages are missing. */
    private fun plus(a: Double?, b: Double?): Double? = if (a == null || b == null) null else a + b

    /** Every pound of the total is on a day. */
    private fun fullyDaily(r: AdRecord) = r.days.isNotEmpty() && abs(sumSpend(r.days) - r.spend) < 0.05

    /**
     * The record after a new report for the same campaign and month. A report for the same days replaces what
     * was there, one for other days is added to it. Returns null when both cover some of the same days and
     * nobody can tell how much belongs to which: the whole month has to be exported again.
     */
    fun merge(old: AdRecord?, fresh: AdRecord): AdRecord? {
        if (old == null) return fresh
        val oldOnly = old.covered and fresh.covered.inv()
        val both = old.covered and fresh.covered
        val freshOnly = fresh.covered and old.covered.inv()

        var hours = fresh.hours
        var hoursCovered = fresh.hoursCovered
        if (old.hours.isNotEmpty()) {
            if (fresh.hours.isEmpty()) {
                hours = old.hours
                hoursCovered = old.hoursCovered
            } else if (old.hoursCovered and fresh.hoursCovered == 0) {
                hoursCovered = old.hoursCovered or fresh.hoursCovered
                hours = (0..23).mapNotNull { at ->
                    val a = old.hours.find { it.at == at }
                    val b = fresh.hours.find { it.at == at }
                    if (a == null || b == null) a ?: b else AdSlot(at, cents(a.spend + b.spend), plus(a.messages, b.messages))
                }
            }
        }
        val kept = fresh.copy(
            interested = fresh.interested ?: old.interested,
            budget = fresh.budget ?: old.budget,
            budgetKind = if (fresh.budget != null) fresh.budgetKind else old.budgetKind,
            hours = hours,
            hoursCovered = hoursCovered
        )

        if (oldOnly == 0) {
            // The new report covers everything the old one did. If it has no days of its own, the old days still help.
            return kept.copy(
                days = fresh.days.ifEmpty { old.days },
                messages = fresh.messages ?: if (freshOnly == 0) old.messages else null
            )
        }
        val covered = old.covered or fresh.covered
        if (both == 0) {
            return kept.copy(
                covered = covered,
                spend = cents(old.spend + fresh.spend),
                messages = plus(old.messages, fresh.messages),
                days = (old.days + fresh.days).sortedBy { it.at }
            )
        }
        if (fullyDaily(old) && fullyDaily(fresh)) {
            val days = (old.days.filterNot { hasDay(fresh.covered, it.at) } + fresh.days).sortedBy { it.at }
            return kept.copy(covered = covered, days = days, spend = sumSpend(days), messages = sumMessages(days))
        }
        // A shorter report inside a longer one says nothing new about the total.
        if (freshOnly == 0) {
            return old.copy(
                interested = kept.interested, budget = kept.budget, budgetKind = kept.budgetKind,
                hours = hours, hoursCovered = hoursCovered, recordedByHand = fresh.recordedByHand
            )
        }
        return null
    }

    // --- Never counting the same ads twice ---

    private fun isTypedAd(e: StudioExpense) =
        e.category == ExpenseCategory.ADS.name && !isAdRecord(e) && e.dateMillis > 0 && e.amount > 0

    /** Ads the studio wrote down itself in these months: a report may hold the same money. */
    fun typedByHand(months: Set<Int>, expenses: List<StudioExpense>): List<StudioExpense> =
        expenses.filter { isTypedAd(it) && monthOf(it.dateMillis) in months }

    /** What the reports already count as ads in the month of this day. */
    fun reportedCost(dateMillis: Long, expenses: List<StudioExpense>): Double {
        val month = monthOf(dateMillis)
        return cents(expenses.filter { isAdRecord(it) && monthOf(it.dateMillis) == month }.sumOf { it.amount })
    }

    /** Ads written by hand into a month whose reports already count a cost. [before] is the expense being changed, if any. */
    fun mayCountTwice(before: StudioExpense?, saved: StudioExpense, expenses: List<StudioExpense>): Boolean {
        val moved = before == null || before.category != saved.category || monthOf(before.dateMillis) != monthOf(saved.dateMillis)
        return moved && saved.categoryEnum() == ExpenseCategory.ADS && reportedCost(saved.dateMillis, expenses) > 0
    }

    /** [sameAds]: the ads typed by hand in these months are this report's campaigns, so only those are counted as cost. */
    fun planImport(fresh: List<AdRecord>, expenses: List<StudioExpense>, sameAds: Boolean): AdImport {
        val old = readAll(expenses).associateBy { it.id }
        val typed = typedByHand(fresh.map { it.month }.toSet(), expenses).map { monthOf(it.dateMillis) }.toSet()
        val records = mutableListOf<AdRecord>()
        val conflicts = mutableListOf<String>()
        var updated = 0
        for (r in fresh) {
            val before = old[r.id]
            val next = merge(before, r.copy(recordedByHand = sameAds && r.month in typed))
            if (next != null) records += next else conflicts += r.campaign
            if (next != null && before != null) updated++
        }
        return AdImport(records, conflicts, updated)
    }

    /** Campaigns whose cost was written by hand, in months where that expense is gone: their own cost counts again. */
    fun costsToRestore(expenses: List<StudioExpense>): List<AdRecord> {
        val typed = expenses.filter(::isTypedAd).map { monthOf(it.dateMillis) }.toSet()
        return readAll(expenses).filter { it.recordedByHand && it.month !in typed }.map { it.copy(recordedByHand = false) }
    }
}
