package com.example.data

import androidx.compose.runtime.Immutable
import com.example.data.BusinessDays.lastDays
import com.example.data.BusinessDays.monthOfDay
import com.example.data.BusinessDays.monthRange
import com.example.data.BusinessDays.weekdayOf

@Immutable
data class Answer(
    /** The answer itself, in one line. */
    val title: String,
    /** The numbers and the reasons behind it. */
    val lines: List<String>,
    /** The period and where the numbers come from; empty when there were none. */
    val source: String
)

@Immutable
data class Question(val ar: String, val en: String)

/** Which subject and which period a question is about. */
object BusinessQuestions {
    /** Shown as buttons above the question box. */
    val ALL = listOf(
        Question("أحسن أيام للإعلان الأسبوع الجاي؟", "Best days for ads next week?"),
        Question("أزوّد ميزانية الإعلانات ولا أقللها؟", "Should I raise or cut the ads budget?"),
        Question("أكتر باكدج بيكسّبني إيه؟", "Which package earns the most?"),
        Question("ليه الحجوزات قلّت؟", "Why did bookings go down?"),
        Question("العميل الجديد بيكلفني كام؟", "What does a new client cost me?"),
        Question("أركّز على أنهي مناسبات في الإعلانات؟", "Which occasions should my ads focus on?"),
        Question("أنهي حملات رسايلها كتير وحجوزاتها قليلة؟", "Which campaigns bring messages but few bookings?"),
        Question("أجرّب ميزانية كام الأسبوع الجاي؟", "What budget should I test next week?"),
        Question("أزوّد صافي الربح إزاي؟", "How can I grow my net profit?"),
        Question("المتوقع الشهر الجاي إيه؟", "What do you expect next month?"),
        Question("أحسن وقت في اليوم للإعلان؟", "What is the best time of day for ads?"),
        Question("مين عليه فلوس؟", "Who still owes me?")
    )

    enum class Subject {
        WHY_FEWER, TEST_BUDGET, BUDGET, HOURS, DAYS, CAMPAIGNS, CLIENT_COST, PACKAGE, SEASON, OCCASION, MORE_PROFIT, FORECAST,
        BALANCES, CANCELLED, SOURCES, EXPENSES, INCOME, AVERAGE, PROFIT, BOOKINGS, ADS
    }

    private fun rule(subject: Subject, vararg groups: List<String>) = subject to groups.toList()

    private val ADS_WORDS = listOf("اعلان", "حمله", "حملات", "ads", " ad ", "campaign")

    /** Every group of words must have one in the question. The first subject that fits is the one. */
    private val SUBJECTS = listOf(
        rule(Subject.WHY_FEWER, listOf("ليه", "لماذا", "سبب", "why"), listOf("حجوز", "حجز", "اوردر", "شغل", "booking", "order")),
        rule(Subject.TEST_BUDGET, listOf("ميزاني", "budget"), listOf("اختبار", "تختبر", "جرب", "تنصح", "اسبوع", "test", "try", "week")),
        rule(Subject.BUDGET, listOf("ميزاني", "budget")),
        rule(Subject.BUDGET, listOf("ازود", "ازيد", "اقلل", "اوقف", "raise", "increase", "cut", "stop"), ADS_WORDS),
        rule(Subject.HOURS, listOf("ساعه", "ساعات", "وقت", "اوقات", "hour", "time of"), ADS_WORDS + listOf("رسايل", "message")),
        rule(Subject.DAYS, listOf(" يوم ", "ايام", "day"), ADS_WORDS + listOf("رسايل", "انزل", "message", "post")),
        rule(Subject.CAMPAIGNS, listOf("حمله", "حملات", "campaign")),
        rule(Subject.WHY_FEWER, listOf("قلت", "قليل", "نزلت", "انخفض", "زادت", "fewer", "went down", "drop"), listOf("الحجوزات", "الاوردرات", "الشغل", "booking", "order")),
        rule(Subject.CLIENT_COST, listOf("تكلف", "يكلف", "بكام", "cost"), listOf("عميل", "عملاء", "زبون", "حجز", "رسال", "client", "customer", "booking", "message")),
        rule(Subject.PACKAGE, listOf("باكدج", "باكيدج", "بكج", "باقه", "باقات", "package")),
        rule(Subject.SEASON, listOf("موسم", "مواسم", "زحمه", "ذروه", "season", "busy", "busiest")),
        rule(Subject.OCCASION, listOf("مناسب", "occasion", "event")),
        rule(
            Subject.MORE_PROFIT,
            listOf("ازود", "ازيد", "زياده", "ازاي", "كيف", "increase", "grow", "raise", "improve", "how can", "how do i", "how to"),
            listOf("ربح", "ارباح", "مكسب", "اكسب", "دخل", "profit", "income", "earn")
        ),
        rule(Subject.FORECAST, listOf("توقع", "الجاي", "القادم", "forecast", "expect", "next month")),
        rule(Subject.BALANCES, listOf("مستحق", "باقي", "عليه", "عليهم", "متاخر", "ديون", "مدفعش", "owe", "unpaid", "balance")),
        rule(Subject.CANCELLED, listOf("لغاء", "اتلغ", "ملغ", "لغو", "cancel")),
        rule(Subject.SOURCES, listOf("منين", "مصدر", "مصادر", "where", "find me", "found", "come from")),
        rule(Subject.EXPENSES, listOf("مصاريف", "مصروف", "صرفت", "نفقات", "expens", "spend", "spent")),
        rule(Subject.INCOME, listOf("ايراد", "دخل", "حصلت", "اتحصل", "التحصيل", "المحصل", "collected", "revenue", "income")),
        rule(Subject.AVERAGE, listOf("متوسط", "average")),
        rule(Subject.PROFIT, listOf("ربح", "ارباح", "كسبت", "مكسب", "profit", "earn", "made")),
        rule(Subject.BOOKINGS, listOf("حجوز", "حجز", "اوردر", "booking", "order")),
        rule(Subject.ADS, ADS_WORDS + listOf("رسايل", "رساله", "message"))
    )

    /** With the letters an Arabic word can carry in front: "بديسمبر", "لمارس". */
    private val MONTH_NAMES = listOf(
        """[ وفبل](يناير) | january """, """[ وفبل](فبراير) | february """,
        """[ وفبل](مارس) | (in|of|last) march | march 20""", """[ وفبل](ابريل) | april """,
        """[ وفبل](مايو) | (in|of|last) may | may 20""", """[ وفبل](يونيو|يونيه) | june """,
        """[ وفبل](يوليو|يوليه) | july """, """[ وفبل](اغسطس) | august """, """[ وفبل](سبتمبر) | september """,
        """[ وفبل](اكتوبر) | october """, """[ وفبل](نوفمبر) | november """, """[ وفبل](ديسمبر) | december """
    ).map(::Regex)

    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val YEAR = Regex(""" (20[0-9][0-9]) """)
    private val LAST = Regex(""" (?:اخر|last) ([0-9]{1,3}) (شهور|شهر|اشهر|months?|يوم|ايام|days?|سنين|سنوات|years?) """)

    fun plain(question: String): String = " ${StudioArabicSearch.normalize(question).replace(NOT_WORD, " ").trim()} "

    fun subjectOf(question: String): Subject? {
        val q = plain(question)
        return SUBJECTS.firstOrNull { (_, groups) -> groups.all { words -> words.any { it in q } } }?.first
    }

    /** The period the question names, or null when it names none. */
    fun periodIn(question: String, today: Int): DayRange? {
        val q = plain(question)
        fun has(vararg words: String) = words.any { it in q }
        val month = monthOfDay(today)
        val year = month / 12
        val named = YEAR.find(q)?.groupValues?.get(1)?.toInt()
        val monthNamed = MONTH_NAMES.indexOfFirst { it.containsMatchIn(q) }
        if (monthNamed >= 0) {
            val latest = if (year * 12 + monthNamed <= month) year else year - 1
            return monthRange((named ?: latest) * 12 + monthNamed)
        }
        LAST.find(q)?.let { m ->
            val count = m.groupValues[1].toInt().coerceAtLeast(1)
            val unit = m.groupValues[2]
            return when {
                unit.startsWith("ش") || unit == "اشهر" || unit.startsWith("month") -> monthRange(month - count + 1, count)
                unit.startsWith("س") || unit.startsWith("year") -> lastDays(today, count * 365)
                else -> lastDays(today, count)
            }
        }
        return when {
            has("السنه اللي فاتت", "السنه الماضيه", "السنه السابقه", "العام الماضي", "العام السابق", "last year") -> monthRange((year - 1) * 12, 12)
            has("السنه دي", "السنادي", "هذه السنه", "السنه الحاليه", "هذا العام", "العام الحالي", "this year") -> monthRange(year * 12, 12)
            has("الشهر اللي فات", "الشهر الماضي", "الشهر السابق", "last month") -> monthRange(month - 1)
            has("الشهر ده", "الشهر دا", "هذا الشهر", "الشهر الحالي", "this month") -> monthRange(month)
            has(" اخر شهر ") -> lastDays(today, 30)
            has(" اخر سنه ", "last 12 months") -> lastDays(today, 365)
            has("الاسبوع ده", "هذا الاسبوع", "الاسبوع اللي فات", "الاسبوع الماضي", "اخر اسبوع", "this week", "last week") -> lastDays(today, 7)
            has("النهارده", "انهارده", "today") -> lastDays(today, 1)
            has("من الاول", "من البدايه", "من اول", "all time", "since the start") -> BusinessDays.ALL
            else -> named?.let { monthRange(it * 12, 12) }
        }
    }
}

/**
 * Answers questions about the studio from its own numbers, on the phone itself: nothing is sent anywhere.
 * It reads which subject and which period the question is about, then says what the numbers say, or that
 * they are not enough. Same rules and sentences as businessAdvisor.ts on the iPhone.
 */
class BusinessAdvisor(private val data: Business, private val t: BusinessWords) {
    fun answer(question: String): Answer {
        val found = find(question)
        return found.copy(title = t.sentence(found.title), lines = found.lines.map(t::sentence))
    }

    private fun find(question: String): Answer {
        val asked = BusinessQuestions.periodIn(question, data.today)
        val current = monthOfDay(data.today)
        val month = asked ?: monthRange(current)
        val year = asked ?: BusinessAdvice.lastYear(data)
        val quarter = asked ?: monthRange(current - 2, 3)
        return when (BusinessQuestions.subjectOf(question)) {
            BusinessQuestions.Subject.WHY_FEWER -> whyFewer()
            BusinessQuestions.Subject.BOOKINGS -> newBookings(month)
            BusinessQuestions.Subject.TEST_BUDGET -> budgetToTest()
            BusinessQuestions.Subject.BUDGET -> budget()
            BusinessQuestions.Subject.HOURS -> hours()
            BusinessQuestions.Subject.DAYS -> days()
            BusinessQuestions.Subject.CAMPAIGNS -> campaigns(quarter)
            BusinessQuestions.Subject.CLIENT_COST -> clientCost()
            BusinessQuestions.Subject.PACKAGE -> groups(year, GroupBy.PACKAGE)
            BusinessQuestions.Subject.OCCASION -> groups(year, GroupBy.OCCASION)
            BusinessQuestions.Subject.SEASON -> {
                val q = BusinessQuestions.plain(question)
                season(
                    when {
                        listOf("فرح", "افراح", "زفاف", "wedding").any { it in q } -> SeasonKind.WEDDING
                        listOf("خطوب", "engagement").any { it in q } -> SeasonKind.ENGAGEMENT
                        else -> SeasonKind.ALL
                    }
                )
            }
            BusinessQuestions.Subject.MORE_PROFIT -> moreProfit()
            BusinessQuestions.Subject.FORECAST -> forecast()
            BusinessQuestions.Subject.BALANCES -> balances()
            BusinessQuestions.Subject.CANCELLED -> cancelled(month)
            BusinessQuestions.Subject.SOURCES -> sources(quarter)
            BusinessQuestions.Subject.EXPENSES -> expenses(month)
            BusinessQuestions.Subject.INCOME -> income(month)
            BusinessQuestions.Subject.AVERAGE -> averages(year)
            BusinessQuestions.Subject.PROFIT -> profit(month)
            BusinessQuestions.Subject.ADS -> ads(quarter)
            null -> Answer(
                t.say("مش متأكد إني فهمت السؤال", "I'm not sure I understood"),
                listOf(
                    t.say(
                        "بجاوب من أرقام الاستوديو بس: الأرباح، المصاريف، المستحقات، الباكدجات، المناسبات، الإعلانات، الإلغاءات والتوقعات.",
                        "I answer only from the studio's numbers: profit, expenses, unpaid balances, packages, occasions, ads, cancellations and what to expect."
                    ),
                    t.say("جرّب سؤال من اللي فوق.", "Try one of the questions above.")
                ),
                ""
            )
        }
    }

    // --- Ads ---

    private fun slots(report: SlotReport, verdict: Verdict): List<SlotResult> =
        report.slots.filter { it.verdict == verdict }.sortedByDescending { it.ratio ?: 0.0 }

    fun days(): Answer {
        val week = BusinessInsights.weekdayReport(data) ?: return Answer(
            t.say("مفيش بيانات تقول أحسن يوم للإعلانات", "Nothing yet says which day is best for ads"),
            listOf(
                t.say(
                    "استورد تقرير الحملات من Ads Manager مقسوم بالأيام، وهقولك أحسن الأيام من أرقامك.",
                    "Import your campaigns report from Ads Manager split by day, and I will tell you from your own numbers."
                )
            ),
            ""
        )
        val source = t.source(week.range, DataSource.ADS)
        if (!week.enough) {
            return Answer(
                t.say("البيانات غير كافية عشان أحدد أحسن يوم", "Not enough data to name the best day"),
                listOf(
                    t.say("عندي إعلانات في ${t.days(week.days)} جابت ${t.messages(week.messages)}.", "I have ads on ${t.days(week.days)} that brought ${t.messages(week.messages)}."),
                    t.say(
                        "محتاج 21 يوم و60 رسالة على الأقل. كمّل إعلاناتك واستورد التقرير الجديد.",
                        "I need at least 21 days and 60 messages. Keep your ads running and import the new report."
                    )
                ),
                source
            )
        }
        val good = slots(week, Verdict.GOOD)
        val weak = slots(week, Verdict.WEAK).reversed()
        val test = slots(week, Verdict.TEST)
        val lines = (good + weak).map { s ->
            "${t.weekday(s.slot)}: ${t.dayReason(s)}" + if (s.confidence == null) "" else " ${t.confidence(s.confidence)}."
        }.toMutableList()
        if (good.isNotEmpty()) {
            val next = (1..7).map { data.today + it }.filter { day -> good.any { it.slot == weekdayOf(day) } }
            val dates = t.list(next.map { "${t.weekday(weekdayOf(it))} ${t.day(it, false)}" })
            lines += t.say("الأسبوع الجاي: $dates.", "Next week: $dates.")
        } else if (weak.isEmpty()) {
            lines += t.say("وزّع الميزانية بالتساوي: الفرق بين الأيام ممكن يكون صدفة.", "Spread the budget evenly: the difference between days could be chance.")
        }
        if (test.isNotEmpty()) {
            val names = t.weekdays(test.map { it.slot })
            lines += t.say("لسه محتاجين اختبار: $names.", "Still need testing: $names.")
        }
        val booked = BusinessInsights.bookingDays(data)
        if (booked.best != null) {
            val count = booked.counts[booked.best]
            lines += t.say(
                "أكتر يوم العملاء بيحجزوا فيه: ${t.weekday(booked.best)} ($count من ${booked.total}).",
                "The day most clients book on: ${t.weekday(booked.best)} ($count of ${booked.total})."
            )
        }
        val names = t.weekdays(good.map { it.slot })
        return Answer(
            if (good.isEmpty()) t.say("مفيش يوم أحسن من الباقي بشكل واضح", "No day is clearly better than the rest")
            else t.say("أحسن ${if (good.size == 1) "يوم" else "أيام"} للإعلان: $names", "Best ${if (good.size == 1) "day" else "days"} for ads: $names"),
            lines,
            source
        )
    }

    fun hours(): Answer {
        val report = BusinessInsights.hourReport(data) ?: return Answer(
            t.say("مفيش بيانات تقول أحسن وقت في اليوم", "Nothing yet says which time of day is best"),
            listOf(
                t.say(
                    "استورد تقرير حملات مقسوم بالساعات (Time of day)، وهقولك أحسن وقت من أرقامك.",
                    "Import a campaigns report split by time of day, and I will tell you from your own numbers."
                )
            ),
            ""
        )
        val source = t.source(report.range, DataSource.ADS)
        if (!report.enough) {
            val told = t.messages(report.messages)
            return Answer(
                t.say("البيانات غير كافية عشان أحدد أحسن وقت", "Not enough data to name the best time"),
                listOf(t.say("عندي $told مقسومين بالساعات، ومحتاج 100 على الأقل.", "I have $told split by hour and need at least 100.")),
                source
            )
        }
        val good = slots(report, Verdict.GOOD)
        val weak = slots(report, Verdict.WEAK).reversed()
        return Answer(
            if (good.isEmpty()) t.say("مفيش وقت أحسن من الباقي بشكل واضح", "No time of day is clearly better")
            else t.say("أحسن وقت للإعلان: من ${t.dayPart(good[0].slot)}", "Best time for ads: ${t.dayPart(good[0].slot)}"),
            (good + weak).map { "${t.say("من ", "")}${t.dayPart(it.slot)}: ${t.dayReason(it, hours = true)}" }
                .ifEmpty { listOf(t.say("الفرق بين الأوقات ممكن يكون صدفة.", "The difference between times could be chance.")) },
            source
        )
    }

    private fun untold(n: Int, all: Int): String = t.say(
        "${t.bookingsOf(n, all)} مش مكتوب ${t.agree(n, "فيه", "فيهم")} العميل جه منين.",
        "${t.bookingsOf(n, all)} ${t.agree(n, "does", "do")} not say how the client found you."
    )

    /** What one booking leaves after its own costs. */
    private fun leaves(profit: Double): String =
        if (profit < 0) t.say("الحجز بيخسّرك ${t.money(-profit)} بعد المصور والطباعة.", "A booking loses ${t.money(-profit)} after the team and printing.")
        else t.say("الحجز بيسيبلك ${t.money(profit)} بعد المصور والطباعة.", "A booking leaves ${t.money(profit)} after the team and printing.")

    fun budget(): Answer {
        val b = BusinessAdvice.budgetAdvice(data)
        val source = t.source(b.range, DataSource.ORDERS, DataSource.EXPENSES, DataSource.ADS)
        val cost = t.money(b.cost ?: 0.0)
        val spent = t.money(b.spend)
        val leaves = leaves(b.orderProfit)
        return when (b.verdict) {
            BudgetVerdict.NO_ADS -> Answer(
                t.say("مفيش صرف إعلانات متسجل في آخر 3 شهور", "No ads spending is recorded in the last 3 months"),
                listOf(t.say("استورد تقرير الحملات، وهقولك الإعلانات بتكسّبك ولا لأ.", "Import your campaigns report and I will tell you whether ads pay off.")),
                source
            )
            BudgetVerdict.FEW -> Answer(
                t.say("البيانات غير كافية عشان أحكم على الميزانية", "Not enough data to judge the budget"),
                listOf(
                    t.say(
                        "صرفت $spent و${if (b.bookings == 0) "ماجالكش" else "جالك"} ${t.bookings(b.bookings)}${if (b.onlyAds) " من الإعلانات" else ""}، ومحتاج 10 على الأقل.",
                        "You spent $spent and got ${t.bookings(b.bookings)}${if (b.onlyAds) " from ads" else ""}; I need at least 10."
                    ),
                    t.say("خلّي الميزانية زي ما هي دلوقتي.", "Keep the budget as it is for now.")
                ),
                source
            )
            BudgetVerdict.TAG -> Answer(
                t.say("محتاج أعرف العملاء جم منين الأول", "I need to know where clients came from first"),
                listOf(
                    untold(b.sold - b.withSource, b.sold),
                    t.say("لو كلهم من الإعلانات يبقى الحجز كلفك $cost، ولو جزء منهم بس يبقى أكتر.", "If ads brought them all, a booking cost $cost; if only some, it cost more."),
                    leaves
                ),
                source
            )
            BudgetVerdict.RAISE, BudgetVerdict.KEEP, BudgetVerdict.LOWER -> {
                val lines = mutableListOf(
                    when {
                        b.bookings == 0 -> t.say("صرفت $spent ومفيش ولا حجز مكتوب إنه من الإعلانات.", "You spent $spent and no booking says it came from an ad.")
                        b.onlyAds -> t.say("الحجز من الإعلانات بيكلفك $cost ($spent على ${t.bookings(b.bookings)}).", "A booking from ads costs you $cost ($spent over ${t.bookings(b.bookings)}).")
                        else -> t.say("حتى لو كل حجوزاتك من الإعلانات، الحجز بيكلفك $cost.", "Even if ads brought every booking, each one costs $cost.")
                    },
                    leaves
                )
                val test = BusinessAdvice.testBudget(data)
                if (b.verdict == BudgetVerdict.KEEP) {
                    lines += t.say("الزيادة مش مضمونة: حسّن الحملات والأيام الضعيفة الأول.", "More spending is not a safe bet: improve the weak campaigns and days first.")
                } else {
                    if (test != null) lines += t.say("ابدأ بـ ${t.money(test.suggested)} في الأسبوع بدل ${t.money(test.weekly)}.", "Start with ${t.money(test.suggested)} a week instead of ${t.money(test.weekly)}.")
                    lines += t.say("راجع تكلفة الحجز بعد أسبوعين قبل أي تغيير تاني.", "Check the cost of a booking after two weeks before changing it again.")
                }
                Answer(
                    when (b.verdict) {
                        BudgetVerdict.RAISE -> t.say("زوّد ميزانية الإعلانات بالتدريج", "Raise the ads budget step by step")
                        BudgetVerdict.KEEP -> t.say("خلّي ميزانية الإعلانات زي ما هي", "Keep the ads budget as it is")
                        else -> t.say("قلّل ميزانية الإعلانات", "Cut the ads budget")
                    },
                    lines,
                    source
                )
            }
        }
    }

    fun budgetToTest(): Answer {
        val test = BusinessAdvice.testBudget(data) ?: return Answer(
            t.say("البيانات غير كافية عشان أقترح ميزانية", "Not enough data to suggest a budget"),
            listOf(
                t.say(
                    "محتاج تقرير حملات مقسوم بالأيام فيه أسبوعين صرف على الأقل من آخر 45 يوم.",
                    "I need a campaigns report split by day, with at least two weeks of spending in the last 45 days."
                )
            ),
            ""
        )
        val b = BusinessAdvice.budgetAdvice(data)
        val lines = mutableListOf(
            t.say("أسبوعك العادي ${t.money(test.weekly)} إعلانات.", "Your usual week is ${t.money(test.weekly)} of ads."),
            when {
                b.verdict == BudgetVerdict.RAISE -> t.say("زيادة 20% بس، عشان الحجز من الإعلانات مكسّبك.", "Only 20% more, because bookings from ads pay off.")
                b.verdict != BudgetVerdict.LOWER -> t.say("نفس المبلغ، عشان لسه مفيش دليل إن الزيادة هتكسّبك.", "The same amount, because nothing shows yet that more would pay off.")
                b.bookings > 0 -> t.say("أقل بـ 20%، عشان الحجز من الإعلانات تكلفته عالية.", "20% less, because bookings from ads cost too much.")
                else -> t.say("أقل بـ 20%، عشان مفيش ولا حجز مكتوب إنه من الإعلانات.", "20% less, because no booking says it came from an ad.")
            }
        )
        BusinessInsights.weekdayReport(data)?.let { week ->
            val good = slots(week, Verdict.GOOD).map { it.slot }.sorted()
            val weak = slots(week, Verdict.WEAK).map { it.slot }.sorted()
            if (good.isNotEmpty()) lines += t.say("زوّد نصيب ${t.onDays(good)}.", "Give more of it to ${t.onDays(good)}.")
            if (weak.isNotEmpty()) lines += t.say("قلل نصيب ${t.onDays(weak)}.", "Give less of it to ${t.onDays(weak)}.")
        }
        val s = BusinessInsights.adsSummary(data, monthRange(monthOfDay(test.to)))
        val each = BusinessInsights.costPerMessage(s.messagesSpend, s.messages)
        if (each != null && b.verdict == BudgetVerdict.RAISE) {
            lines += t.say(
                "لو الرسالة عدّت ${t.money(each * 1.25)} ارجع للميزانية القديمة (دلوقتي ${t.money(each)}).",
                "If a message passes ${t.money(each * 1.25)}, go back to the old budget (now ${t.money(each)})."
            )
        }
        lines += t.say("أنا بنصح بس: التنفيذ من Ads Manager بإيدك.", "This is only advice: you change it yourself in Ads Manager.")
        return Answer(
            t.say("جرّب ${t.money(test.suggested)} الأسبوع الجاي", "Try ${t.money(test.suggested)} next week"),
            lines,
            t.source(DayRange(test.from, test.to), DataSource.ADS, DataSource.ORDERS)
        )
    }

    fun clientCost(): Answer {
        val b = BusinessAdvice.budgetAdvice(data)
        if (b.verdict == BudgetVerdict.NO_ADS) return budget()
        val s = BusinessInsights.adsSummary(data, b.range)
        val cost = t.money(b.cost ?: 0.0)
        val spent = t.money(b.spend)
        val lines = when {
            b.cost == null -> mutableListOf(t.say("صرفت $spent.", "You spent $spent."))
            b.onlyAds -> mutableListOf(t.say("صرفت $spent، و${t.bookings(b.bookings)} من الإعلانات ${t.agree(b.bookings, "دفع", "دفعوا")} عربون.", "You spent $spent, and ${t.bookings(b.bookings)} from ads paid a deposit."))
            b.sold == 1 -> mutableListOf(t.say("ده لو الحجز الوحيد جه من إعلان، ومش مكتوب مصدره.", "That is if an ad brought your only booking, which does not say how the client found you."))
            else -> mutableListOf(
                t.say("ده لو كل الحجوزات (${b.sold}) جاية من الإعلانات، فالرقم الحقيقي أعلى.", "That is if ads brought all ${b.sold} bookings, so the true cost is higher."),
                t.say(
                    "${b.sold - b.withSource} منهم مش مكتوب ${t.agree(b.sold - b.withSource, "مصدره", "مصدرهم")}.",
                    "${b.sold - b.withSource} of them ${t.agree(b.sold - b.withSource, "does", "do")} not say how the client found you."
                )
            )
        }
        val each = BusinessInsights.costPerMessage(s.messagesSpend, s.messages)
        if (each != null) lines += t.say("الرسالة بـ ${t.money(each)} (${t.messages(s.messages!!)}).", "A message costs ${t.money(each)} (${t.messages(s.messages)}).")
        if (b.sold > 0) lines += leaves(b.orderProfit)
        return Answer(
            when {
                b.cost == null -> t.say("مفيش ولا عميل مكتوب إنه جه من الإعلانات", "No client is marked as coming from an ad")
                b.onlyAds -> t.say("العميل الجديد من الإعلانات بيكلفك $cost", "A new client from ads costs you $cost")
                else -> t.say("العميل الجديد بيكلفك $cost على الأقل", "A new client costs you at least $cost")
            },
            lines,
            t.source(b.range, DataSource.ORDERS, DataSource.EXPENSES, DataSource.ADS)
        )
    }

    private fun campaignLine(c: CampaignResult, sourcesKnown: Boolean): String {
        val each = BusinessInsights.costPerMessage(c.spend, c.messages)
        val told = when {
            each != null -> t.say("${t.messages(c.messages!!)} بـ ${t.money(each)} للواحدة", "${t.messages(c.messages)} at ${t.money(each)} each")
            c.messages == 0.0 -> t.say("من غير ولا رسالة", "no messages")
            else -> t.say("رسايلها مش في التقرير", "its messages are not in the report")
        }
        val booked = when {
            c.bookings > 0 -> t.say("، و${t.bookings(c.bookings)}", ", ${t.bookings(c.bookings)}")
            // Nobody can say that it brought none while most orders do not say where they came from.
            sourcesKnown -> t.say("، وما جابتش ولا حجز", ", no bookings")
            else -> ""
        }
        return t.say("«${c.name}»: صرفت ${t.money(c.spend)}، $told$booked.", "\"${c.name}\": spent ${t.money(c.spend)}, $told$booked.")
    }

    fun campaigns(range: DayRange): Answer {
        val all = BusinessInsights.campaignResults(data, range).filter { it.spend > 0 }
        if (all.isEmpty()) {
            return Answer(
                t.say("مفيش حملات متسجلة في الفترة دي", "No campaigns are recorded in this period"),
                listOf(t.say("استورد تقرير الحملات من Ads Manager.", "Import your campaigns report from Ads Manager.")),
                t.source(range, DataSource.ADS)
            )
        }
        val source = t.source(range, DataSource.ADS, DataSource.CAME_FROM)
        val s = BusinessInsights.adsSummary(data, range)
        if (!s.sourcesKnown()) {
            val why = if (s.bookings == 0) t.say("مفيش حجوزات مدفوع عربونها في الفترة دي.", "No bookings with a deposit in this period.")
            else untold(s.bookings - s.withSource, s.bookings)
            return Answer(
                t.say("لسه مقدرش أربط الحملات بالحجوزات", "I can't link campaigns to bookings yet"),
                listOf(why) + all.take(3).map { campaignLine(it, false) },
                source
            )
        }
        val chatty = BusinessAdvice.chattyCampaigns(data, range)
        val names = t.list(chatty.map { t.say("«${it.name}»", "\"${it.name}\"") })
        return Answer(
            if (chatty.isEmpty()) t.say("مفيش حملة واضح إنها بتجيب رسايل من غير حجوزات", "No campaign clearly brings messages without bookings")
            else t.say("رسايل كتير وحجوزات قليلة: $names", "Many messages, few bookings: $names"),
            (chatty + all.filter { c -> chatty.none { it.key == c.key } }).take(4).map { campaignLine(it, true) },
            source
        )
    }

    fun ads(range: DayRange): Answer {
        val s = BusinessInsights.adsSummary(data, range)
        if (s.spend <= 0) return budget().copy(source = t.source(range, DataSource.EXPENSES, DataSource.ADS))
        val lines = mutableListOf<String>()
        val each = BusinessInsights.costPerMessage(s.messagesSpend, s.messages)
        if (each != null) lines += t.say("جابت ${t.messages(s.messages!!)}، الواحدة بـ ${t.money(each)}.", "They brought ${t.messages(s.messages)} at ${t.money(each)} each.")
        if (s.interested != null) lines += t.say("المهتمين فعلاً منهم: ${t.number(s.interested)}.", "Really interested: ${t.number(s.interested)}.")
        if (s.sourcesKnown()) {
            val value = t.money(s.fromAdsValue)
            lines += t.say("${t.bookings(s.fromAds)} من الإعلانات ${t.agree(s.fromAds, "دفع", "دفعوا")} عربون، بقيمة $value.", "${t.bookings(s.fromAds)} from ads paid a deposit, worth $value.")
            BusinessInsights.roas(s.spend, s.fromAdsValue)?.let { back ->
                val spent = t.money(100.0)
                val returned = t.money(back * 100)
                lines += t.say("كل $spent صرفتهم رجعوا حجوزات بـ $returned (ROAS ${t.number(back)}).", "Every $spent spent came back as $returned of bookings (ROAS ${t.number(back)}).")
            }
        } else if (s.bookings == 0) {
            lines += t.say("مفيش حجوزات مدفوع عربونها في الفترة دي.", "No bookings with a deposit in this period.")
        } else {
            val untold = s.bookings - s.withSource
            lines += t.say(
                "${t.bookingsOf(untold, s.bookings)} مش مكتوب ${t.agree(untold, "مصدره", "مصدرهم")}، فمقدرش أحسب العائد.",
                "${t.bookingsOf(untold, s.bookings)} ${t.agree(untold, "has", "have")} no source, so the return is not known."
            )
        }
        return Answer(
            t.say("صرفت ${t.money(s.spend)} على الإعلانات", "You spent ${t.money(s.spend)} on ads"),
            lines,
            t.source(range, DataSource.EXPENSES, DataSource.ADS, DataSource.CAME_FROM)
        )
    }

    fun sources(range: DayRange): Answer {
        val mix = BusinessInsights.sourceMix(data, range)
        val known = mix.filter { it.kind != null }
        val unknown = mix.firstOrNull { it.kind == null }?.bookings ?: 0
        val source = t.source(range, DataSource.CAME_FROM)
        if (known.isEmpty()) {
            return Answer(
                t.say("محدش كتب العملاء جم منين لسه", "Nobody wrote down how clients found you yet"),
                listOf(
                    t.say(
                        "اختار «العميل جه منين؟» في الأوردرات، وهقولك أكتر مصدر بيجيب حجوزات.",
                        "Choose \"How did they find you?\" on your orders, and I will tell you what brings the most bookings."
                    )
                ),
                source
            )
        }
        fun name(m: SourceShare) = m.kind!!.label(t.language)
        val lines = known.map { t.say("${name(it)}: ${t.bookings(it.bookings)} بـ ${t.money(it.value)}.", "${name(it)}: ${t.bookings(it.bookings)} worth ${t.money(it.value)}.") }.toMutableList()
        if (unknown > 0) lines += t.say("مش مكتوب ${t.agree(unknown, "مصدره", "مصدرهم")}: ${t.bookings(unknown)}.", "Source not written: ${t.bookings(unknown)}.")
        return Answer(t.say("أكتر حجوزاتك جاية من: ${name(known[0])}", "Most of your bookings come from: ${name(known[0])}"), lines, source)
    }

    // --- Bookings ---

    fun newBookings(range: DayRange): Answer {
        val sold = BusinessInsights.soldIn(data, range)
        val orders = BusinessInsights.profitReport(data, range).orders
        val lines = mutableListOf<String>()
        if (sold.isNotEmpty()) {
            val worth = t.money(sold.sumOf { it.price })
            lines += t.say("قيمتهم $worth، والعميل فيهم دافع عربون.", "They are worth $worth, each with a deposit paid.")
        }
        lines += if (orders == 0) t.say("ومفيش تصوير في نفس الفترة.", "There are no shoots in the same period either.")
        else t.say("التصوير في نفس الفترة: ${t.orders(orders)}.", "Shoots in the same period: ${t.orders(orders)}.")
        val trend = BusinessAdvice.bookingsTrend(data)
        if (trend.change != TrendChange.FEW) {
            lines += t.say(
                "آخر 30 يوم: ${t.bookings(trend.now)}، والمعتاد حوالي ${Math.round(trend.usual)}.",
                "Last 30 days: ${t.bookings(trend.now)}; about ${Math.round(trend.usual)} is usual."
            )
        }
        return Answer(
            if (sold.isEmpty()) t.say("مفيش حجوزات جديدة في الفترة دي", "No new bookings in this period")
            else t.say("جالك ${t.bookings(sold.size)}", "You got ${t.bookings(sold.size)}"),
            lines,
            t.source(range, DataSource.ORDERS)
        )
    }

    fun whyFewer(): Answer {
        val trend = BusinessAdvice.bookingsTrend(data)
        val source = t.source(DayRange(trend.before.from, trend.range.to), DataSource.ORDERS, DataSource.ADS)
        val now = t.bookings(trend.now)
        val usual = Math.round(trend.usual)
        val numbers = t.say("$now في آخر 30 يوم، والمعتاد حوالي $usual.", "$now in the last 30 days; about $usual is usual.")
        return when (trend.change) {
            TrendChange.FEW -> Answer(
                t.say("البيانات غير كافية عشان أقارن الحجوزات", "Not enough data to compare bookings"),
                listOf(
                    t.say("${if (trend.now == 0) "ماجالكش" else "جالك"} $now في آخر 30 يوم.", "You got $now in the last 30 days."),
                    t.say("محتاج 4 شهور فيهم 3 حجوزات في الشهر على الأقل، ومعروف اتحجزوا إمتى.", "I need 4 months with at least 3 bookings each, and the day each was booked.")
                ),
                source
            )
            TrendChange.UP -> Answer(t.say("الحجوزات زادت، ما قلّتش", "Bookings went up, not down"), listOf(numbers), source)
            TrendChange.SAME -> Answer(t.say("الحجوزات ما قلّتش، زي المعتاد", "Bookings did not fall, they are as usual"), listOf(numbers), source)
            TrendChange.DOWN -> {
                val lines = (listOf(numbers) + trend.reasons.map(t::reason)).toMutableList()
                if (!trend.clear) lines += t.say("الفرق صغير، وممكن يكون صدفة.", "The difference is small and could be chance.")
                if (trend.reasons.isEmpty()) lines += t.say("مفيش سبب واضح في الأرقام اللي عندي.", "The numbers I have do not show a clear reason.")
                Answer(t.say("الحجوزات قلّت فعلاً", "Bookings really went down"), lines, source)
            }
        }
    }

    fun cancelled(range: DayRange): Answer {
        val r = BusinessInsights.profitReport(data, range)
        val source = t.source(range, DataSource.ORDERS)
        if (r.cancelled == 0) {
            val going = if (r.orders == 0) emptyList() else listOf(t.say("عندك ${t.orders(r.orders)} ${t.agree(r.orders, "شغال", "شغالين")}.", "You have ${t.orders(r.orders)} going ahead."))
            return Answer(t.say("مفيش أوردرات اتلغت في الفترة دي", "No orders were cancelled in this period"), going, source)
        }
        val all = r.orders + r.cancelled
        val share = t.percent(r.cancelled * 100.0 / all)
        val lines = mutableListOf(t.say("ده $share من ${t.orders(all)}.", "That is $share of ${t.orders(all)}."))
        if (r.cancelledPaid > 0) {
            val paid = t.money(r.cancelledPaid)
            lines += t.say("كان مدفوع ${t.agree(r.cancelled, "فيه", "فيهم")} $paid، ومش محسوبين في الأرباح.", "$paid had been paid on ${t.agree(r.cancelled, "it", "them")}; it is not counted in the profit.")
        }
        return Answer(t.say("اتلغى ${t.orders(r.cancelled)}", "${t.orders(r.cancelled)} cancelled"), lines, source)
    }

    fun balances(): Answer {
        val late = data.orders
            .filter { it.live && it.left > 0 && it.shoot != null && it.shoot < data.today }
            .sortedWith(compareByDescending<OrderFacts> { it.left }.thenBy { it.shoot })
        val source = t.source(BusinessDays.ALL, DataSource.ORDERS)
        if (late.isEmpty()) return Answer(t.say("مفيش حد عليه فلوس بعد التصوير", "Nobody owes you after their shoot"), emptyList(), source)
        val total = t.money(late.sumOf { it.left })
        return Answer(
            t.say("ليك $total على ${t.orders(late.size)} ${t.agree(late.size, "اتصور", "اتصوروا")}", "You are owed $total on ${t.orders(late.size)} already shot"),
            late.take(5).map { t.say("${it.booking.clientName}: ${t.money(it.left)} (تصوير ${t.day(it.shoot!!)}).", "${it.booking.clientName}: ${t.money(it.left)} (shot on ${t.day(it.shoot)}).") },
            source
        )
    }

    // --- Money ---

    private class Part(val name: String, val now: Double, val then: Double, val harm: Double)

    private fun versus(range: DayRange): List<String> {
        val month = monthOfDay(range.from)
        val c = when {
            range == monthRange(month) -> BusinessInsights.compareMonths(data, month, month - 1)
            month % 12 == 0 && range == monthRange(month, 12) -> BusinessInsights.compareYears(data, month / 12)
            else -> null
        } ?: return emptyList()
        val now = c.now
        val then = c.then
        val was = t.profit(then.netProfit)
        // The other year may only have some of these months on record: then the same months are compared, and named.
        val lines = mutableListOf(
            if (c.range.from == range.from) t.say("كان $was ${t.during(c.before)}.", "It was $was ${t.during(c.before)}.")
            else t.say("${t.period(c.range)}: ${t.profit(now.netProfit)}، وكان $was ${t.during(c.before)}.", "${t.period(c.range)}: ${t.profit(now.netProfit)}, against $was ${t.during(c.before)}.")
        )
        if (now.netProfit < then.netProfit) {
            val direct = now.crew + now.printing
            val directThen = then.crew + then.printing
            // The part that moved the profit down the most.
            val main = listOf(
                Part(t.say("الحجوزات أقل", "less booked"), now.booked, then.booked, then.booked - now.booked),
                Part(t.say("أجور وطباعة أكتر", "more on the team and printing"), direct, directThen, direct - then.crew - then.printing),
                Part(t.say("إعلانات أكتر", "more on ads"), now.ads, then.ads, now.ads - then.ads),
                Part(t.say("مصاريف أكتر", "more expenses"), now.otherExpenses, then.otherExpenses, now.otherExpenses - then.otherExpenses)
            ).maxBy { it.harm }
            lines += t.say(
                "أكبر سبب للفرق: ${main.name} (${t.money(main.now)} بدل ${t.money(main.then)}).",
                "Main reason: ${main.name} (${t.money(main.now)} instead of ${t.money(main.then)})."
            )
        }
        return lines
    }

    fun profit(range: DayRange): Answer {
        val r = BusinessInsights.profitReport(data, range)
        val costs = t.list(
            listOfNotNull(
                r.crew.takeIf { it > 0 }?.let { t.say("أجور ${t.money(it)}", "${t.money(it)} for the team") },
                r.printing.takeIf { it > 0 }?.let { t.say("طباعة ${t.money(it)}", "${t.money(it)} printing") },
                r.ads.takeIf { it > 0 }?.let { t.say("إعلانات ${t.money(it)}", "${t.money(it)} ads") },
                r.otherExpenses.takeIf { it > 0 }?.let { t.say("مصاريف ${t.money(it)}", "${t.money(it)} expenses") }
            )
        )
        val lines = mutableListOf<String>()
        if (r.booked > 0) {
            val less = if (costs.isEmpty()) "" else t.say("، ناقص $costs", ", less $costs")
            lines += t.say("حجوزات بـ ${t.money(r.booked)}$less.", "${t.money(r.booked)} booked$less.")
            lines += if (r.remaining > 0) {
                t.say(
                    "اتحصّل منها فعلاً ${t.money(r.collected)}، والباقي عند العملاء ${t.money(r.remaining)}.",
                    "${t.money(r.collected)} of it is collected; clients still owe ${t.money(r.remaining)}."
                )
            } else {
                t.say("اتحصّل منها فعلاً ${t.money(r.collected)}، ومفيش باقي عند العملاء.", "${t.money(r.collected)} of it is collected; nothing is left to pay.")
            }
        } else {
            lines += t.say("مفيش أوردرات ليها سعر في الفترة دي.", "No priced orders in this period.")
            if (costs.isNotEmpty()) lines += t.say("المصروف: $costs.", "Spent: $costs.")
        }
        lines += versus(range)
        if (r.withoutPrice > 0) lines += t.say("${t.orders(r.withoutPrice)} من غير سعر، فالربح الحقيقي أعلى.", "${t.orders(r.withoutPrice)} ${t.agree(r.withoutPrice, "has", "have")} no price, so the real profit is higher.")
        if (r.withoutCrew > 0) lines += t.say("${t.orders(r.withoutCrew)} من غير أجر مصور، فالربح ممكن يكون أقل.", "${t.orders(r.withoutCrew)} ${t.agree(r.withoutCrew, "has", "have")} no team cost, so the profit may be lower.")
        val net = t.profit(r.netProfit)
        return Answer(
            if (r.netProfit < 0) t.say("طلعت $net", "It made $net") else t.say("صافي الربح $net", "Net profit is $net"),
            lines,
            t.source(range, DataSource.ORDERS, DataSource.EXPENSES)
        )
    }

    fun income(range: DayRange): Answer {
        val r = BusinessInsights.profitReport(data, range)
        return Answer(
            t.say("دخل فعلاً ${t.money(r.received)}", "${t.money(r.received)} really came in"),
            listOf(
                t.say("ده اللي العملاء دفعوه بتاريخ الدفع نفسه.", "That is what clients paid, by the day they paid."),
                if (r.booked > 0) t.say(
                    "الأوردرات اللي تصويرها في الفترة دي بـ ${t.money(r.booked)}: اتحصّل ${t.money(r.collected)} وباقي ${t.money(r.remaining)}.",
                    "Orders shot in this period are worth ${t.money(r.booked)}: ${t.money(r.collected)} collected, ${t.money(r.remaining)} left."
                ) else t.say("مفيش أوردرات ليها سعر تصويرها في الفترة دي.", "No priced orders are shot in this period.")
            ),
            t.source(range, DataSource.ORDERS)
        )
    }

    fun expenses(range: DayRange): Answer {
        val list = BusinessInsights.expensesByCategory(data, range)
        val r = BusinessInsights.profitReport(data, range)
        val lines = list.map { "${t.category(it.category)}: ${t.money(it.amount)}" }.toMutableList()
        if (r.crew + r.printing > 0) {
            lines += t.say(
                "غير أجور المصورين ${t.money(r.crew)} والطباعة ${t.money(r.printing)} اللي جوه الأوردرات.",
                "Not counting ${t.money(r.crew)} for the team and ${t.money(r.printing)} printing inside the orders."
            )
        }
        val total = t.money(list.sumOf { it.amount })
        return Answer(t.say("المصاريف $total", "Expenses are $total"), lines, t.source(range, DataSource.EXPENSES, DataSource.ORDERS))
    }

    fun averages(range: DayRange): Answer {
        val r = BusinessInsights.profitReport(data, range)
        val priced = r.orders - r.withoutPrice
        val source = t.source(range, DataSource.ORDERS)
        if (priced == 0) return Answer(t.say("مفيش أوردرات ليها سعر في الفترة دي", "No priced orders in this period"), emptyList(), source)
        return Answer(
            t.say("متوسط الحجز ${t.money(r.averageOrder)}", "The average booking is ${t.money(r.averageOrder)}"),
            listOf(
                t.say(
                    "بيسيبلك ${t.money(r.averageProfit)} في المتوسط بعد المصور والطباعة، وقبل الإعلانات والمصاريف.",
                    "It leaves ${t.money(r.averageProfit)} on average after the team and printing, before ads and expenses."
                ),
                t.say("محسوبين من ${t.orders(priced)}.", "Worked out from ${t.orders(priced)}.")
            ),
            source
        )
    }

    fun groups(range: DayRange, by: GroupBy): Answer {
        val list = BusinessInsights.groupProfits(data, range, by).filter { it.orders >= BusinessInsights.ENOUGH_ORDERS }
        val source = t.source(range, DataSource.ORDERS)
        if (list.isEmpty()) {
            return Answer(
                t.say("البيانات غير كافية للمقارنة", "Not enough data to compare"),
                listOf(t.say("محتاج 3 أوردرات ليها سعر على الأقل من نفس النوع.", "I need at least 3 priced orders of the same kind.")),
                source
            )
        }
        fun name(g: GroupProfit) = if (by == GroupBy.PACKAGE) t.say("«${g.ar}»", "\"${g.en}\"") else t.say(g.ar, g.en)
        val lines = list.take(3).map { g ->
            t.say(
                "${name(g)}: ${t.money(g.profit)} من ${t.orders(g.orders)}، يعني ${t.money(g.averageProfit)} للواحد.",
                "${name(g)}: ${t.money(g.profit)} from ${t.orders(g.orders)}, ${t.money(g.averageProfit)} each."
            )
        }.toMutableList()
        val best = list.maxBy { it.averageProfit }
        if (best.key != list[0].key) {
            lines += t.say("أعلى ربح في الأوردر الواحد: ${name(best)} بـ ${t.money(best.averageProfit)}.", "The most per order: ${name(best)} at ${t.money(best.averageProfit)}.")
        }
        if (by == GroupBy.OCCASION) {
            val kind = SeasonKind.entries.find { it.name == list[0].key } ?: SeasonKind.ALL
            val high = BusinessInsights.seasonReport(data, kind)?.high.orEmpty()
            if (high.isNotEmpty()) lines += monthNames(high).let { t.say("أكتر وقت زحمة ليها: $it.", "Busiest in $it.") }
            BusinessInsights.usualLeadDays(data, kind)?.let { lead ->
                lines += t.say("العميل بيحجز قبلها بحوالي ${t.days(lead)}، فابدأ الإعلان قبلها.", "Clients book about ${t.days(lead)} ahead, so start the ads before that.")
            }
        }
        lines += t.say("الربح هنا بعد المصور والطباعة، وقبل الإعلانات والمصاريف.", "Profit here is after the team and printing, before ads and expenses.")
        return Answer(
            if (by == GroupBy.PACKAGE) t.say("أكتر باكدج كسّبك: ${name(list[0])}", "Your most profitable package: ${name(list[0])}")
            else t.say("ركّز على: ${name(list[0])}", "Focus on: ${name(list[0])}"),
            lines,
            source
        )
    }

    fun moreProfit(): Answer {
        val steps = BusinessAdvice.profitSteps(data)
        val source = t.source(BusinessAdvice.lastYear(data), DataSource.ORDERS, DataSource.EXPENSES, DataSource.ADS)
        if (steps.isEmpty()) {
            return Answer(
                t.say("مفيش فرصة واضحة في أرقامك دلوقتي", "Your numbers show no clear opening right now"),
                listOf(
                    t.say(
                        "كل ما تسجل أوردرات ومصاريف وتقارير إعلانات أكتر، هقدر أقولك أدق.",
                        "The more orders, expenses and ads reports you record, the more I can tell you."
                    )
                ),
                source
            )
        }
        return Answer(t.say("أكتر حاجات تزوّد ربحك دلوقتي", "What would add most to your profit now"), steps.take(6).map(t::step), source)
    }

    // --- What is coming ---

    fun forecast(): Answer {
        val f = BusinessInsights.forecastNextMonth(data) ?: return Answer(
            t.say("البيانات غير كافية للتوقع", "Not enough data to forecast"),
            listOf(t.say("محتاج 3 شهور شغل كاملة على الأقل متسجلة في التطبيق.", "I need at least 3 whole months of work recorded in the app.")),
            t.source(BusinessDays.ALL, DataSource.ORDERS)
        )
        val from = t.money(f.revenueLow)
        val to = t.money(f.revenueHigh)
        val profit = t.profit(f.profit)
        val lines = mutableListOf(
            t.say(
                "إيرادات من $from لـ $to، و${if (f.profit < 0) "" else "ربح "}حوالي $profit.",
                "Revenue from $from to $to, and ${if (f.profit < 0) "" else "profit "}around $profit."
            ),
            t.say("محجوز فعلاً: ${t.orders(f.bookedOrders)} بـ ${t.money(f.bookedValue)}.", "Already booked: ${t.orders(f.bookedOrders)} worth ${t.money(f.bookedValue)}."),
            if (f.method == ForecastMethod.PACE) t.say(
                "وزوّدت عليهم اللي بيتحجز عادةً من دلوقتي لحد آخر الشهر الجاي.",
                "I added what usually still gets booked from now until the end of that month."
            ) else t.say("محسوب من متوسط الشهور اللي فاتت والموسم.", "Worked out from the average of past months and the season.")
        )
        if (f.error != null) {
            val off = t.percent(f.error * 100)
            lines += t.say("جربت نفس الحساب على ${f.tests.size} شهور فاتت: الفرق $off في المتوسط.", "The same way on ${f.tests.size} past months was $off off on average.")
        }
        lines += t.forecastConfidence(f.confidence)
        if (f.decline != Confidence.LOW) lines += t.decline(f.decline, f.averageOrders)
        val expected = t.ordersBetween(f.low, f.high)
        return Answer(
            t.say("المتوقع في ${t.month(f.month)}: $expected", "Expected in ${t.month(f.month)}: $expected"),
            lines,
            t.source(BusinessAdvice.lastYear(data), DataSource.ORDERS, DataSource.EXPENSES)
        )
    }

    private fun monthNames(months: List<Int>): String = t.list(months.map(t::monthName))

    fun season(kind: SeasonKind = SeasonKind.ALL): Answer {
        val all = BusinessInsights.seasonReport(data, kind) ?: return Answer(
            t.say("البيانات غير كافية عشان أعرف المواسم", "Not enough data to see the seasons"),
            listOf(
                t.say(
                    "محتاج سنة شغل كاملة على الأقل متسجلة في التطبيق، فيها أوردرات كفاية.",
                    "I need at least one whole year of work recorded in the app, with enough orders."
                )
            ),
            t.source(BusinessDays.ALL, DataSource.ORDERS)
        )
        fun months(n: Int) = if (n == 1) t.say("شهر", "month") else t.say("شهور", "months")
        val lines = mutableListOf<String>()
        if (all.low.isNotEmpty()) lines += t.say("أهدى ${months(all.low.size)}: ${monthNames(all.low)}.", "Calmest ${months(all.low.size)}: ${monthNames(all.low)}.")
        if (kind == SeasonKind.ALL) {
            for ((other, name) in listOf(SeasonKind.WEDDING to t.say("الأفراح", "Weddings"), SeasonKind.ENGAGEMENT to t.say("الخطوبة", "Engagements"))) {
                val high = BusinessInsights.seasonReport(data, other)?.high.orEmpty()
                if (high.isNotEmpty()) lines += t.say("$name: الزحمة في ${monthNames(high)}.", "$name: busiest in ${monthNames(high)}.")
            }
        }
        BusinessInsights.usualLeadDays(data, kind)?.let { lead ->
            lines += t.say(
                "العميل بيحجز قبل التصوير بحوالي ${t.days(lead)}، فابدأ إعلانات الموسم قبله.",
                "Clients book about ${t.days(lead)} before the shoot, so start a season's ads before that."
            )
        }
        val about = when (kind) {
            SeasonKind.ALL -> ""
            SeasonKind.WEDDING -> t.say(" في الأفراح", " for weddings")
            SeasonKind.ENGAGEMENT -> t.say(" في الخطوبة", " for engagements")
        }
        return Answer(
            if (all.high.isEmpty()) t.say("الشهور قريبة من بعضها، مفيش موسم واضح", "Your months are close to each other, with no clear season")
            else t.say("أكتر ${months(all.high.size)} زحمة$about: ${monthNames(all.high)}", "Your busiest ${months(all.high.size)}$about: ${monthNames(all.high)}"),
            lines,
            t.source(monthRange(all.from, all.years * 12), DataSource.ORDERS)
        )
    }
}
