package com.example

import com.example.InventedStudios.objects
import com.example.data.AdRecord
import com.example.data.Business
import com.example.data.BusinessAdvice
import com.example.data.BusinessAdvisor
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.BusinessQuestions
import com.example.data.BusinessWords
import com.example.data.DayRange
import com.example.ui.i18n.AppLanguage
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The iPhone app says the same sentences: its test writes business_words.json. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BusinessAdvisorTest {
    @Test
    fun alertsDaysAndAnswersAreTheSameAsOnTheIPhone() {
        val studios = InventedStudios.all.associateBy { it.getString("title") }
        val told = JSONArray(InventedStudios.text("business_words.json")).objects()
        assertEquals(27, told.size)
        assertEquals(12, told.count { it.has("only") })
        for (w in told) {
            val studio = studios.getValue(w.getString("title"))
            val data = InventedStudios.facts(if (w.has("only")) InventedStudios.alone(studio, w.getString("only")) else studio)
            val language = if (w.getString("lang") == "en") AppLanguage.ENGLISH else AppLanguage.ARABIC
            val t = BusinessWords(data.today, "ج.م", language)
            val advisor = BusinessAdvisor(data, t)
            fun same(what: String, actual: Any?, wanted: Any?) =
                assertNull("${w.getString("title")} ${w.optString("only")} (${language.code}), $what", InventedStudios.difference(InventedStudios.plain(actual), wanted))
            same("alerts", BusinessInsights.alerts(data).map(t::alert), w.get("alerts"))
            same("gaps", t.gaps(BusinessAdvice.dataGaps(data)), w.get("gaps"))
            same("the line under the net profit", changes(data, t), w.get("changes"))
            for (a in w.getJSONArray("answers").objects()) {
                val question = a.getString("question")
                same(question, InventedStudios.fields(advisor.answer(question)) + ("question" to question), a)
            }
            if (w.has("only")) continue
            same("days", BusinessInsights.weekdayReport(data)?.slots?.map { listOf(t.weekday(it.slot), t.verdict(it.verdict), t.dayReason(it)) }, w.opt("days"))
            same("hours", BusinessInsights.hourReport(data)?.slots?.map { listOf(t.dayPart(it.slot), t.verdict(it.verdict), t.dayReason(it, hours = true)) }, w.opt("hours"))
        }
    }

    /** The line under the net profit, for this month and the last one, this year and the last one. */
    private fun changes(data: Business, t: BusinessWords): List<String?> {
        val month = BusinessDays.monthOfDay(data.today)
        val year = month / 12
        return listOf(month, month - 1).map { m -> BusinessInsights.compareMonths(data, m, m - 1)?.let { t.change(it, BusinessDays.monthRange(m)) } } +
            listOf(year, year - 1).map { y -> BusinessInsights.compareYears(data, y)?.let { t.change(it, BusinessDays.monthRange(y * 12, 12)) } }
    }

    @Test
    fun theMoneyInHandIsNotCalledALoss() {
        val (ar, en) = listOf(AppLanguage.ARABIC, AppLanguage.ENGLISH).map { BusinessWords(20816, "ج.م", it) }
        assertEquals(listOf("ناقص 1,866 ج.م", "1,866 ج.م", "short by 1,866 EGP", "1,866 EGP"), listOf(ar.inHand(-1866.0), ar.inHand(1866.0), en.inHand(-1866.0), en.inHand(1866.0)))
    }

    @Test
    fun reportsAreCountedInProperWordsAndDeletingThemSaysWhatReallyChanges() {
        val ar = BusinessWords(20816, "ج.م", AppLanguage.ARABIC)
        val en = BusinessWords(20816, "ج.م", AppLanguage.ENGLISH)
        assertEquals(listOf("تقرير حملة", "تقريرين حملات", "5 تقارير حملات", "12 تقرير حملة"), listOf(1, 2, 5, 12).map(ar::reports))
        assertEquals(listOf("1 campaign report", "2 campaign reports"), listOf(1, 2).map(en::reports))
        assertEquals(
            listOf("متسجل قبل كده، وهيتحدّث مش هيتكرر.", "واحد منهم متسجل قبل كده وهيتحدّث، مش هيتكرر.", "3 منهم متسجلين قبل كده وهيتحدّثوا، مش هيتكرروا."),
            listOf(ar.alreadySaved(1, 1), ar.alreadySaved(1, 4), ar.alreadySaved(3, 4))
        )
        fun report(spend: Double, byHand: Boolean) = AdRecord("ad_1", "x", 24323, spend, null, null, null, null, 0, emptyList(), emptyList(), 0, byHand)
        val campaign = "الحملة نفسها على فيسبوك مش هتتأثر."
        assertEquals("صرفها (1,861 ج.م) هيتشال من المصاريف. $campaign", ar.deletingReports(listOf(report(1861.0, false), report(300.0, true))))
        assertEquals("مصاريفك مش هتتغير، عشان صرفها مكتوب بإيدك. $campaign", ar.deletingReports(listOf(report(1861.0, true))))
        assertEquals(campaign, ar.deletingReports(listOf(report(0.0, false))))
    }

    // The owner's own nine examples, as he wrote them, and the buttons that ask the same.
    private val his = listOf(
        "ما أفضل الأيام للإعلان الأسبوع القادم؟", "هل أزيد ميزانية الإعلانات أم أقللها؟", "ما أكثر باكدج يحقق أرباحًا؟", "لماذا قلت الحجوزات هذا الشهر؟",
        "ما متوسط تكلفة الحصول على عميل جديد؟", "ما أفضل نوع مناسبات أركز عليه في الإعلانات؟", "ما الحملات التي تحقق رسائل كثيرة ولكن حجوزات قليلة؟",
        "ما الميزانية التي تنصح باختبارها في الأسبوع القادم؟", "كيف أستطيع زيادة صافي الربح؟"
    )
    private val subjects = listOf(
        "DAYS", "BUDGET", "PACKAGE", "WHY_FEWER", "CLIENT_COST", "OCCASION", "CAMPAIGNS", "TEST_BUDGET", "MORE_PROFIT", "FORECAST", "HOURS", "BALANCES"
    )

    private fun subject(question: String) = BusinessQuestions.subjectOf(question)?.name

    @Test
    fun understandsHisQuestionsTheButtonsAndOtherWaysToAsk() {
        assertEquals(subjects.take(9), his.map(::subject))
        assertEquals(subjects, BusinessQuestions.ALL.map { subject(it.ar) })
        assertEquals(subjects, BusinessQuestions.ALL.map { subject(it.en) })
        val asked = listOf(
            "إمتى أعمل إعلان؟ أنهي يوم أحسن" to "DAYS", "أفضل أوقات اليوم لبدء الحملات" to "HOURS", "الرسالة بكام؟" to "CLIENT_COST", "كسبت كام في ديسمبر" to "PROFIT",
            "الحجوزات قلت ليه" to "WHY_FEWER", "الشغل قليل اليومين دول" to "WHY_FEWER", "ازاي اكسب اكتر" to "MORE_PROFIT", "أوقف الإعلانات؟" to "BUDGET",
            "How much profit did I make?" to "PROFIT", "العملاء عليهم كام" to "BALANCES", "كام أوردر ملغي" to "CANCELLED", "صرفت كام الشهر ده" to "EXPENSES",
            "دخل كام النهارده" to "INCOME", "ازيك" to null, "" to null
        )
        assertEquals(asked, asked.map { it.first to subject(it.first) })
    }

    @Test
    fun readsThePeriodInTheQuestion() {
        val today = BusinessDays.firstDayOf(2026 * 12 + 11) + 28
        fun month(y: Int, m: Int, count: Int = 1) = BusinessDays.monthRange(y * 12 + m - 1, count)
        fun last(n: Int) = DayRange(today - n + 1, today)
        val cases = listOf(
            "كسبت كام الشهر ده" to month(2026, 12), "الإيرادات الشهر اللي فات" to month(2026, 11), "صافي الربح السنة دي" to month(2026, 1, 12),
            "أرباح السنة اللي فاتت" to month(2025, 1, 12), "الربح في مارس" to month(2026, 3), "الربح في مارس 2025" to month(2025, 3), "مصاريف لديسمبر" to month(2026, 12),
            "أرباح 2025" to month(2025, 1, 12), "المصاريف آخر 3 شهور" to month(2026, 10, 3), "الحجوزات في آخر ١٠ أيام" to last(10), "profit last 6 months" to month(2026, 7, 6),
            "expenses in May" to month(2026, 5), "may I see my profit" to null, "الأرباح" to null, "دخل كام النهارده" to last(1)
        )
        assertEquals(cases, cases.map { it.first to BusinessQuestions.periodIn(it.first, today) })
    }
}
