package com.example.data

import androidx.compose.runtime.Immutable
import com.example.data.BusinessDays.lastDays
import com.example.data.BusinessDays.monthOfDay
import com.example.data.BusinessDays.monthRange
import com.example.ui.i18n.AppLanguage
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/** Where the numbers of an analysis come from. */
enum class DataSource(val ar: String, val en: String) {
    ORDERS("الأوردرات", "orders"),
    EXPENSES("المصاريف المسجلة", "recorded expenses"),
    ADS("تقارير الإعلانات", "ads reports"),
    CAME_FROM("«العميل جه منين؟»", "\"How did they find you?\"")
}

@Immutable
data class AlertText(val title: String, val detail: String, val source: String)

/**
 * The analysis in words. Every sentence is made from the numbers of [BusinessInsights] and [BusinessAdvice].
 * businessWords.ts on the iPhone says exactly the same; both are checked against business_words.json.
 */
class BusinessWords(val today: Int, val currency: String, val language: AppLanguage) {
    private val format = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))

    fun say(ar: String, en: String): String = if (language.isEnglish) en else ar

    /** A sentence of its own: English starts it with a capital letter. */
    fun sentence(text: String): String = if (language.isEnglish) text.replaceFirstChar { it.uppercaseChar() } else text

    // --- Numbers ---

    private fun tenth(n: Double) = Math.round(n * 10) / 10.0

    /** Whole pounds, except small amounts like the price of a message. */
    fun money(amount: Double): String {
        val rounded = if (abs(amount) >= 100) Math.round(amount).toDouble() else tenth(amount)
        val label = if (language.isEnglish && currency == "ج.م") "EGP" else currency.ifEmpty { say("ج.م", "EGP") }
        // Adding zero turns "-0" into "0".
        return "${format.format(rounded + 0.0)} $label"
    }

    /** A profit, or the loss it is when it is below zero. */
    fun profit(amount: Double): String =
        if (amount < 0) say("خسارة ${money(-amount)}", "a loss of ${money(-amount)}") else money(amount)

    /** Money really in hand. Below zero, more was paid out than came in, which is not a loss yet. */
    fun inHand(amount: Double): String =
        if (amount < 0) say("ناقص ${money(-amount)}", "short by ${money(-amount)}") else money(amount)

    fun number(n: Double): String = tenth(n).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
    fun percent(n: Double): String = "${Math.round(n)}%"

    /** "ولا حجز", "حجز واحد", "حجزين", "7 حجوزات", "1,087 حجز". */
    private fun count(n: Int, one: String, two: String, few: String, en: String): String {
        val digits = format.format(n.toLong())
        if (language.isEnglish) return if (n == 0) "no ${en}s" else "$digits $en${if (n == 1) "" else "s"}"
        return if (n == 0) "ولا ${one.removeSuffix(" واحد")}" else MoneyInsights.arabicCount(n, one, two, few).replaceFirst(n.toString(), digits)
    }

    /** The word that goes with one of something, or with more: "اتصور" and "اتصوروا". */
    fun agree(n: Int, one: String, more: String): String = if (n == 1) one else more

    fun orders(n: Int): String = count(n, "أوردر واحد", "أوردرين", "أوردرات", "order")
    fun bookings(n: Int): String = count(n, "حجز واحد", "حجزين", "حجوزات", "booking")

    /** "6 من 8 حجوزات", or "حجز واحد" when it is the only one. */
    fun bookingsOf(n: Int, all: Int): String =
        if (all == 1) bookings(1) else say("$n من ${bookings(all)}", "$n of ${bookings(all)}")

    fun messages(n: Double): String = count(Math.round(n).toInt(), "رسالة", "رسالتين", "رسايل", "message")
    fun reports(n: Int): String = count(n, "تقرير حملة", "تقريرين حملات", "تقارير حملات", "campaign report")

    /** Of the reports about to be saved, those that are there already. */
    fun alreadySaved(n: Int, all: Int): String = when {
        all == 1 -> say("متسجل قبل كده، وهيتحدّث مش هيتكرر.", "Already there: it will be updated, not repeated.")
        n == 1 -> say("واحد منهم متسجل قبل كده وهيتحدّث، مش هيتكرر.", "1 of them is already there and will be updated, not repeated.")
        else -> say("$n منهم متسجلين قبل كده وهيتحدّثوا، مش هيتكرروا.", "$n of them are already there and will be updated, not repeated.")
    }

    /** What deleting these reports changes: a cost the studio wrote by hand stays where it is. */
    fun deletingReports(records: List<AdRecord>): String {
        val counted = records.sumOf { if (it.recordedByHand) 0.0 else it.spend }
        val expenses = when {
            counted > 0 -> say("صرفها (${money(counted)}) هيتشال من المصاريف. ", "Its cost (${money(counted)}) leaves the expenses. ")
            records.any { it.recordedByHand } -> say("مصاريفك مش هتتغير، عشان صرفها مكتوب بإيدك. ", "Your expenses stay as they are: you wrote its cost by hand. ")
            else -> ""
        }
        return expenses + say("الحملة نفسها على فيسبوك مش هتتأثر.", "The campaign itself on Facebook is not touched.")
    }

    /** What the records do not say, and what that does to the numbers. */
    fun gaps(g: DataGaps): List<String> {
        val until = g.adsUntil
        return listOfNotNull(
            if (g.withoutPrice > 0) say("${orders(g.withoutPrice)} من غير سعر: الربح الحقيقي أعلى من اللي ظاهر.", "${orders(g.withoutPrice)} without a price: the real profit is higher than shown.") else null,
            if (g.withoutCrew > 0) say("${orders(g.withoutCrew)} ${agree(g.withoutCrew, "اتصور", "اتصوروا")} من غير أجر مصور مكتوب: الربح ممكن يكون أقل.", "${orders(g.withoutCrew)} already shot with no team cost: the profit may be lower.") else null,
            if (g.withoutBookedDay > 0) say("${orders(g.withoutBookedDay)} من غير يوم حجز معروف، فمش ${agree(g.withoutBookedDay, "محسوب", "محسوبين")} في أيام الحجز.", "${orders(g.withoutBookedDay)} with no booking day, so left out of the booking days.") else null,
            when {
                until == null -> say("مفيش تقارير إعلانات مستوردة: أيام الإعلان وتكلفة العميل مش هتتحسب.", "No ads reports yet: ad days and the cost of a client can not be worked out.")
                until < today - 14 -> say("آخر تقرير إعلانات لحد ${day(until)}. استورد الجديد.", "The ads reports stop on ${day(until)}. Import the new one.")
                else -> null
            }
        )
    }

    /** Recent bookings that do not say where the client came from. */
    fun untold(n: Int): String =
        say("${bookings(n)} في آخر 90 يوم مش مكتوب العميل جه منين.", "${bookings(n)} in the last 90 days ${agree(n, "does", "do")} not say how the client found you.")

    fun days(n: Int): String = count(n, "يوم واحد", "يومين", "أيام", "day")

    fun list(items: List<String>): String =
        if (items.size < 2) items.joinToString("") else say(items.joinToString(" و"), "${items.dropLast(1).joinToString(", ")} and ${items.last()}")

    // --- Dates ---

    fun weekday(slot: Int): String = if (language.isEnglish) WEEKDAYS_EN[slot] else WEEKDAYS_AR[slot]
    fun weekdays(slots: List<Int>): String = list(slots.map(::weekday))

    /** "يوم الجمعة" or "أيام الجمعة والسبت". */
    fun onDays(slots: List<Int>): String = say("${if (slots.size == 1) "يوم" else "أيام"} ${weekdays(slots)}", weekdays(slots))
    fun dayPart(slot: Int): String = if (language.isEnglish) DAY_PARTS_EN[slot] else DAY_PARTS_AR[slot]
    fun monthName(monthOfYear: Int): String = BookingCalendarLogic.monthName(monthOfYear, language)
    fun month(month: Int): String = "${monthName(month % 12)} ${month / 12}"

    fun day(day: Int, withYear: Boolean = true): String {
        val month = monthOfDay(day)
        return "${BusinessDays.dayOfMonth(day)} ${if (withYear) month(month) else monthName(month % 12)}"
    }

    /** "ديسمبر 2026", "سنة 2026" or "من 1 أكتوبر لـ 29 ديسمبر 2026". Days still to come are left out. */
    fun period(range: DayRange): String {
        if (range.from == BusinessDays.ALL.from) return say("من أول أوردر مسجل", "since the first order")
        val from = monthOfDay(range.from)
        if (range == monthRange(from)) return month(from)
        if (from % 12 == 0 && range == monthRange(from, 12)) return say("سنة ${from / 12}", "the year ${from / 12}")
        val end = if (range.from <= today) minOf(range.to, today) else range.to
        if (end == range.from) return day(end)
        val start = if (monthOfDay(end) == from) BusinessDays.dayOfMonth(range.from).toString() else day(range.from, monthOfDay(end) / 12 != from / 12)
        return say("من $start لـ ${day(end)}", "$start to ${day(end)}")
    }

    /** The period inside a sentence: "في نوفمبر 2026", "في سنة 2025", "من 1 لـ 29 نوفمبر 2026". */
    fun during(range: DayRange): String {
        val text = period(range)
        if (language.isEnglish) return if (" to " in text) "from $text" else "in $text"
        return if (text.startsWith("من ")) text else "في $text"
    }

    /** The net profit of [range] against the month or the year before. When only some of its days are compared, they are named. */
    fun change(c: Comparison, range: DayRange): String {
        val from = monthOfDay(c.before.from)
        val before = if (monthOfDay(c.range.from) - from == 12) "${from / 12}" else monthName(from % 12)
        val some = c.range.from != range.from
        val than = if (some) say("نفس الأيام في $before", "the same days of $before") else before
        val by = c.now.netProfit - c.then.netProfit
        val text = when {
            abs(by) < 1 -> say("زي $than", "the same as $than")
            by > 0 -> say("أعلى من $than بـ ${money(by)}", "${money(by)} above $than")
            else -> say("أقل من $than بـ ${money(-by)}", "${money(-by)} below $than")
        }
        if (some) return "${period(c.range)}: $text"
        return sentence(text) + if (c.range.to == range.to) "" else say(" لحد نفس اليوم", " up to the same day")
    }

    /** The line under every analysis: which days it covers and what it was worked out from. */
    fun source(range: DayRange, vararg from: DataSource): String {
        val data = list(from.map { say(it.ar, it.en) })
        return say("الفترة: ${period(range)}. المصدر: $data.", "Period: ${period(range)}. Source: $data.")
    }

    fun category(category: String): String =
        if (category == ExpenseCategory.ADS.name) say("إعلانات", "Ads") else ExpenseCategory.fromRaw(category).displayLabel(language)

    /** "مصاريف الإعلانات", "المصاريف الأخرى". */
    private fun expensesOf(category: String): String {
        val name = category(category)
        return say(if (category == ExpenseCategory.OTHER.name) "المصاريف الأخرى" else "مصاريف ال$name", "$name spending")
    }

    // --- How a day or an hour does ---

    fun verdict(verdict: Verdict): String = when (verdict) {
        Verdict.GOOD -> say("أداء متوقع مرتفع", "Expected to do well")
        Verdict.WEAK -> say("الأفضل تقلل فيه", "Better to spend less")
        Verdict.NORMAL -> say("أداء متوسط", "Average")
        Verdict.TEST -> say("يحتاج اختبار", "Needs testing")
    }

    fun confidence(confidence: Confidence): String = when (confidence) {
        Confidence.HIGH -> say("ثقة عالية", "High confidence")
        Confidence.MEDIUM -> say("ثقة متوسطة", "Medium confidence")
        Confidence.LOW -> say("ثقة ضعيفة", "Low confidence")
    }

    /** Why a day, or a part of the day, got its place: what the same money brings then against the rest. */
    fun dayReason(slot: SlotResult, hours: Boolean = false): String {
        if (slot.ratio == null) {
            return if (slot.times == 0) say("الإعلانات ما اشتغلتش فيه لسه.", "No ads ran on it yet.")
            else say("الإعلانات اشتغلت فيه ${days(slot.times)} بس.", "Ads ran on only ${days(slot.times)} like it.")
        }
        val each = if (slot.messages <= 0) "" else money(slot.spend / slot.messages).let { say(" الرسالة بـ $it.", " A message costs $it.") }
        if (slot.verdict == Verdict.NORMAL) {
            return (if (hours) say("قريب من باقي الأوقات.", "Close to the other times.") else say("قريب من باقي الأيام.", "Close to the other days.")) + each
        }
        val percent = percent(abs(slot.ratio - 1) * 100)
        val difference = if (slot.ratio > 1) say("رسايل أكتر بـ $percent لنفس الفلوس.", "$percent more messages for the same money.")
        else say("رسايل أقل بـ $percent لنفس الفلوس.", "$percent fewer messages for the same money.")
        return difference + each
    }

    // --- What is coming ---

    /** "من 7 لـ 9 أوردرات". */
    fun ordersBetween(from: Double, to: Double): String {
        val low = Math.round(from).toInt()
        val high = Math.round(to).toInt()
        if (low == high) return orders(high)
        return say("من $low لـ $high ${if (high <= 10) "أوردرات" else "أوردر"}", "$low to $high orders")
    }

    fun forecastConfidence(confidence: Confidence): String {
        val level = when (confidence) {
            Confidence.HIGH -> "عالي"
            Confidence.MEDIUM -> "متوسط"
            Confidence.LOW -> "ضعيف"
        }
        return say("مستوى الثقة في التوقع: $level.", "${confidence(confidence)} in this forecast.")
    }

    /** How likely next month is to be calmer than a usual one. */
    fun decline(chance: Confidence, averageOrders: Double): String {
        val usual = orders(Math.round(averageOrders).toInt())
        return when (chance) {
            Confidence.LOW -> say("مفيش علامة على شهر أهدى من المعتاد ($usual في الشهر).", "No sign of a calmer month than usual ($usual a month).")
            Confidence.HIGH -> say("غالباً هيكون أهدى من المعتاد ($usual في الشهر).", "It will probably be calmer than usual ($usual a month).")
            Confidence.MEDIUM -> say("ممكن يكون أهدى من المعتاد ($usual في الشهر).", "It may be calmer than usual ($usual a month).")
        }
    }

    // --- Alerts ---

    fun alert(a: BusinessAlert): AlertText {
        val thisMonth = monthRange(monthOfDay(today))
        return when (a) {
            is BusinessAlert.Uncollected -> {
                val oldest = day(a.oldest)
                AlertText(
                    say("ليك ${money(a.total)} عند العملاء", "Clients owe you ${money(a.total)}"),
                    say(
                        "متبقية على ${orders(a.count)} بعد التصوير، ${if (a.count == 1) "من" else "أقدمهم من"} $oldest.",
                        "Left on ${orders(a.count)} after the shoot, ${if (a.count == 1) "from" else "the oldest from"} $oldest."
                    ),
                    source(BusinessDays.ALL, DataSource.ORDERS)
                )
            }
            is BusinessAlert.ExpensesUp -> AlertText(
                if (a.category != null) say("${expensesOf(a.category)} أعلى من المعتاد", "${expensesOf(a.category)} is above usual")
                else say("مصاريف الشهر ده أعلى من المعتاد", "This month's expenses are above usual"),
                say("وصلت ${money(a.now)}، والمعتاد ${money(a.usual)} في الشهر.", "They reached ${money(a.now)}; a usual month is ${money(a.usual)}."),
                source(thisMonth, DataSource.EXPENSES)
            )
            is BusinessAlert.BookingsDown -> AlertText(
                say("الحجوزات الجديدة قلّت", "Fewer new bookings"),
                sentence(say("${bookings(a.now)} في آخر 30 يوم، والمعتاد حوالي ${Math.round(a.usual)}.", "${bookings(a.now)} in the last 30 days; about ${Math.round(a.usual)} is usual.")),
                source(lastDays(today, 30), DataSource.ORDERS)
            )
            is BusinessAlert.MessageCostUp -> AlertText(
                say("الرسالة من الإعلانات بقت أغلى", "Messages from ads cost more"),
                say("بقت بـ ${money(a.now)}، وكانت بـ ${money(a.usual)}.", "Now ${money(a.now)} each, up from ${money(a.usual)}."),
                source(DayRange(a.from, a.to), DataSource.ADS)
            )
            is BusinessAlert.ConversionDown -> AlertText(
                say("الرسايل بتتحول لحجوزات أقل", "Fewer messages turn into bookings"),
                say("من كل 100 رسالة حجز ${number(a.now)}، والمعتاد ${number(a.usual)}.", "${number(a.now)} of every 100 messages booked; ${number(a.usual)} is usual."),
                source(monthRange(a.month), DataSource.ADS, if (a.onlyAds) DataSource.CAME_FROM else DataSource.ORDERS)
            )
            is BusinessAlert.PackageDown -> AlertText(
                say("ربح «${a.name}» نزل", "\"${a.name}\" earns less"),
                say("بتسيبلك ${money(a.now)} في الأوردر، وكانت ${money(a.usual)}.", "It leaves ${money(a.now)} an order, down from ${money(a.usual)}."),
                source(lastDays(today, 90), DataSource.ORDERS)
            )
            is BusinessAlert.CancelledUp -> AlertText(
                say("الإلغاءات زادت الشهر ده", "More cancellations this month"),
                say(
                    "اتلغى ${orders(a.count)}، يعني ${percent(a.now)} من أوردرات الشهر، والمعتاد ${percent(a.usual)}.",
                    "${orders(a.count)} cancelled, ${percent(a.now)} of the month's orders; ${percent(a.usual)} is usual."
                ),
                source(thisMonth, DataSource.ORDERS)
            )
            is BusinessAlert.CampaignWaste -> wasteAlert(a)
        }
    }

    private fun wasteAlert(a: BusinessAlert.CampaignWaste): AlertText {
        val range = monthRange(monthOfDay(today) - 1, 2)
        val spent = money(a.spend)
        val usual = money(a.usual)
        return when (a.reason) {
            WasteReason.NO_MESSAGES -> AlertText(
                say("«${a.name}» بتصرف من غير رسايل", "\"${a.name}\" spends and brings no messages"),
                say("صرفت $spent من غير ولا رسالة، والرسالة في باقي الحملات بـ $usual.", "It spent $spent without one message; elsewhere a message costs $usual."),
                source(range, DataSource.ADS)
            )
            WasteReason.EXPENSIVE -> AlertText(
                say("رسايل «${a.name}» غالية", "Messages from \"${a.name}\" are expensive"),
                say("الرسالة فيها بـ ${money(a.now)}، وفي باقي الحملات بـ $usual. صرفت $spent.", "${money(a.now)} each against $usual elsewhere. It spent $spent."),
                source(range, DataSource.ADS)
            )
            WasteReason.NO_BOOKINGS -> AlertText(
                say("«${a.name}» ما جابتش ولا حجز", "\"${a.name}\" brought no booking"),
                say("صرفت $spent، والحجز من الإعلانات بيكلف حوالي $usual.", "It spent $spent; a booking from ads costs about $usual."),
                source(range, DataSource.ADS, DataSource.CAME_FROM)
            )
        }
    }

    // --- Reasons and steps ---

    fun reason(r: TrendReason): String {
        val now = money(r.now)
        val usual = money(r.usual)
        return when (r.type) {
            TrendCause.SEASON -> percent((1 - r.now / r.usual) * 100).let {
                say("الموسم: الناس دلوقتي بتحجز لشهور أهدى بـ $it من اللي قبلها.", "Season: people now book for months that are usually $it calmer than the ones before.")
            }
            TrendCause.SPEND -> say("الإعلانات: صرفت $now في 30 يوم بدل $usual.", "Ads: you spent $now in 30 days instead of $usual.")
            TrendCause.MESSAGE_COST -> say("الرسالة بقت أغلى: $now بدل $usual.", "Messages cost more: $now instead of $usual.")
            TrendCause.MESSAGES -> say(
                "الرسايل أقل: ${Math.round(r.now)} بدل ${Math.round(r.usual)} في 30 يوم.",
                "Fewer messages: ${Math.round(r.now)} instead of ${Math.round(r.usual)} in 30 days."
            )
            TrendCause.CONVERSION -> say(
                "من كل 100 رسالة بيحجز ${number(r.now)} بدل ${number(r.usual)}: راجع سرعة الرد والأسعار.",
                "${number(r.now)} of every 100 messages book instead of ${number(r.usual)}: check how fast you reply, and your prices."
            )
            TrendCause.PRICE -> say("السعر: متوسط الحجز بقى $now بدل $usual.", "Price: the average booking is now $now instead of $usual.")
            TrendCause.CANCELLED -> {
                val off = bookings(Math.round(r.now).toInt())
                if (r.usual < 0.5) say("الإلغاءات: اتلغى $off من الجداد، وده نادر عندك.", "Cancellations: $off of the new ones, which is rare for you.")
                else say("الإلغاءات: اتلغى $off من الجداد، والمعتاد حوالي ${Math.round(r.usual)}.", "Cancellations: $off of the new ones; about ${Math.round(r.usual)} is usual.")
            }
        }
    }

    fun step(s: ProfitStep): String = when (s) {
        is ProfitStep.Collect -> say("حصّل ${money(s.total)} متبقية على ${orders(s.count)} بعد التصوير.", "Collect the ${money(s.total)} left on ${orders(s.count)} already shot.")
        is ProfitStep.AdsBudget -> {
            val cost = money(s.cost ?: 0.0)
            val leaves = money(s.leaves)
            val spent = money(s.spend)
            when {
                s.verdict == BudgetVerdict.RAISE -> say("زوّد ميزانية الإعلانات بالتدريج: الحجز منها بيكلفك $cost وبيسيبلك $leaves.", "Raise the ads budget step by step: a booking from ads costs $cost and leaves $leaves.")
                s.cost == null -> say("قلّل ميزانية الإعلانات: صرفت $spent في 3 شهور ومفيش ولا حجز مكتوب إنه منها.", "Cut the ads budget: $spent in 3 months and no booking says it came from an ad.")
                else -> say("قلّل ميزانية الإعلانات: الحجز منها بيكلفك $cost وبيسيبلك $leaves بس.", "Cut the ads budget: a booking from ads costs $cost and leaves only $leaves.")
            }
        }
        is ProfitStep.StopCampaign -> {
            val spent = money(s.spend)
            when (s.reason) {
                WasteReason.EXPENSIVE -> say("راجع حملة «${s.name}»: الرسالة فيها بـ ${money(s.now)}، وفي باقي الحملات بـ ${money(s.usual)}.", "Review \"${s.name}\": a message costs ${money(s.now)} against ${money(s.usual)} elsewhere.")
                WasteReason.NO_MESSAGES -> say("راجع حملة «${s.name}» أو وقّفها: صرفت $spent في آخر شهرين من غير ولا رسالة.", "Review or stop \"${s.name}\": it spent $spent in two months without one message.")
                WasteReason.NO_BOOKINGS -> say("راجع حملة «${s.name}» أو وقّفها: صرفت $spent في آخر شهرين وما جابتش ولا حجز.", "Review or stop \"${s.name}\": it spent $spent in two months and brought no booking.")
            }
        }
        is ProfitStep.CutExpenses -> say("راجع ${expensesOf(s.category)}: أعلى من المعتاد بـ ${money(s.over)} الشهر ده.", "Check ${expensesOf(s.category).lowercase(Locale.US)}: ${money(s.over)} above usual this month.")
        is ProfitStep.PushPackage -> say("ركّز على «${s.name}»: بتسيبلك ${money(s.profit)} في الأوردر، والمتوسط ${money(s.usual)}.", "Push \"${s.name}\": it leaves ${money(s.profit)} an order against ${money(s.usual)} on average.")
        is ProfitStep.LowMargin -> say(
            "راجع سعر «${s.name}» أو تكلفتها: من كل 100 بيفضلك ${Math.round(s.keeps)}، والمتوسط ${Math.round(s.usual)}.",
            "Review the price or cost of \"${s.name}\": you keep ${Math.round(s.keeps)} of every 100 against ${Math.round(s.usual)} on average."
        )
        is ProfitStep.MoveDays -> {
            val weak = onDays(s.weak)
            if (s.good.isEmpty()) say("قلل إعلانات $weak: الرسايل فيها أقل لنفس الفلوس.", "Spend less on $weak: the same money brings fewer messages.")
            else say("انقل جزء من ميزانية $weak ل${onDays(s.good)}: نفس الفلوس بتجيب رسايل أكتر.", "Move part of the budget from $weak to ${onDays(s.good)}: the same money brings more messages.")
        }
        is ProfitStep.TagOrders -> say("اكتب «العميل جه منين؟» في ${bookings(s.count)}، عشان نعرف الإعلان بيجيب كام حجز.", "Fill in \"How did they find you?\" on ${bookings(s.count)}, to know what ads really bring.")
        is ProfitStep.AddPrices -> say("اكتب السعر في ${orders(s.count)}، عشان الربح يطلع مظبوط.", "Add the price to ${orders(s.count)}, so the profit is right.")
    }

    private companion object {
        val WEEKDAYS_AR = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
        val WEEKDAYS_EN = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
        val DAY_PARTS_AR = listOf("12 بالليل لـ 4 الفجر", "4 الفجر لـ 8 الصبح", "8 الصبح لـ 12 الضهر", "12 الضهر لـ 4 العصر", "4 العصر لـ 8 بالليل", "8 لـ 12 بالليل")
        val DAY_PARTS_EN = listOf("midnight to 4 am", "4 am to 8 am", "8 am to noon", "noon to 4 pm", "4 pm to 8 pm", "8 pm to midnight")
    }
}
