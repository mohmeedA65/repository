package com.example

import com.example.InventedStudios.objects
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
        assertEquals(15, told.size)
        for (w in told) {
            val data = InventedStudios.facts(studios.getValue(w.getString("title")))
            val language = if (w.getString("lang") == "en") AppLanguage.ENGLISH else AppLanguage.ARABIC
            val t = BusinessWords(data.today, "ج.م", language)
            val advisor = BusinessAdvisor(data, t)
            fun same(what: String, actual: Any?, wanted: Any?) =
                assertNull("${w.getString("title")} (${language.code}), $what", InventedStudios.difference(InventedStudios.plain(actual), wanted))
            same("alerts", BusinessInsights.alerts(data).map(t::alert), w.get("alerts"))
            same("days", BusinessInsights.weekdayReport(data)?.slots?.map { listOf(t.weekday(it.slot), t.verdict(it.verdict), t.dayReason(it)) }, w.opt("days"))
            same("hours", BusinessInsights.hourReport(data)?.slots?.map { listOf(t.dayPart(it.slot), t.verdict(it.verdict), t.dayReason(it, hours = true)) }, w.opt("hours"))
            for (a in w.getJSONArray("answers").objects()) {
                val question = a.getString("question")
                same(question, InventedStudios.fields(advisor.answer(question)) + ("question" to question), a)
            }
        }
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
