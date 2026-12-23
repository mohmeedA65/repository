package com.example

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.CrewAssignment
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.ExpenseCategory
import com.example.data.LocationSession
import com.example.data.MoneyInsights
import com.example.data.MoneyTipAction
import com.example.data.StudioExpense
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar

class MoneyInsightsTest {
    private val now = at(2026, 12, 23, 14)

    @Before
    fun arabic() {
        AppLocalization.setLanguage(AppLanguage.ARABIC)
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int = 18): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, 0) }.timeInMillis

    private fun shoot(
        id: String, millis: Long, place: String = "", price: Double = 5000.0, paid: Double = price,
        status: BookingStatus = BookingStatus.CONFIRMED, pack: String = "", fee: Double = 0.0, pin: Pair<Double, Double>? = null
    ) = Booking(
        id = id, clientName = "عميل $id", sessionDateMillis = millis, location = place, totalAmount = price, depositAmount = paid,
        status = status.name, packageName = pack, photographerFee = fee, photographerName = if (fee > 0) "كريم" else "",
        venueLat = pin?.first, venueLng = pin?.second
    )

    private fun cost(title: String, amount: Double, millis: Long, category: ExpenseCategory = ExpenseCategory.RENT) =
        StudioExpense(id = title + millis, title = title, amount = amount, dateMillis = millis, category = category.name)

    // --- Places ---

    @Test
    fun `places are ranked by visits and spelling differences are one place`() {
        val places = MoneyInsights.topPlaces(
            listOf(
                shoot("1", at(2026, 5, 1), "قاعة الماسة", price = 4000.0),
                shoot("2", at(2026, 6, 1), "الماسه", price = 6000.0),
                shoot("3", at(2026, 7, 1), "قاعة الماسة https://maps.app.goo.gl/abc", price = 8000.0),
                shoot("4", at(2026, 8, 1), "حديقة الأزهر", price = 30000.0),
                shoot("5", at(2026, 9, 1), "", price = 1000.0)
            ),
            now
        )
        assertEquals(listOf("قاعة الماسة", "حديقة الأزهر"), places.map { it.name })
        assertEquals(3, places[0].visits)
        assertEquals(18000.0, places[0].income, 0.001)
        assertEquals(6000.0, places[0].averageIncome, 0.001)
        assertEquals(at(2026, 7, 1), places[0].lastVisitMillis)
    }

    @Test
    fun `only places already visited count`() {
        val places = MoneyInsights.topPlaces(
            listOf(
                shoot("done", at(2026, 12, 1), "المعادي"),
                shoot("coming", at(2026, 12, 30), "المعادي"),
                shoot("cancelled", at(2026, 11, 1), "المعادي", status = BookingStatus.CANCELLED),
                shoot("no date", 0L, "المعادي"),
                shoot("old", at(2024, 1, 1), "الهرم")
            ),
            now
        )
        assertEquals(listOf("المعادي" to 1, "الهرم" to 1), places.map { it.name to it.visits }.sortedByDescending { it.first == "المعادي" })
        assertEquals(1, MoneyInsights.topPlaces(listOf(shoot("old", at(2024, 1, 1), "الهرم"), shoot("n", at(2026, 12, 1), "المعادي")), now, at(2026, 1, 1)).size)
    }

    @Test
    fun `an order with only a map pin joins the named place at that spot`() {
        val places = MoneyInsights.topPlaces(
            listOf(
                shoot("1", at(2026, 5, 1), "قاعة اللؤلؤة", pin = 30.0500 to 31.2300),
                shoot("2", at(2026, 6, 1), "https://maps.app.goo.gl/xyz", pin = 30.0505 to 31.2303),
                shoot("3", at(2026, 7, 1), "", pin = 30.2000 to 31.5000)
            ),
            now
        )
        assertEquals(listOf("قاعة اللؤلؤة" to 2, "مكان على الخريطة" to 1), places.map { it.name to it.visits })
        assertEquals("30.0505,31.2303", places[0].mapQuery)
    }

    @Test
    fun `two halls pinned at the same wrong spot stay two places`() {
        val studio = 30.0500 to 31.2300
        val places = MoneyInsights.topPlaces(
            listOf(shoot("1", at(2026, 5, 1), "قاعة النيل", pin = studio), shoot("2", at(2026, 6, 1), "قاعة الماسة", pin = studio)), now
        )
        assertEquals(2, places.size)
    }

    @Test
    fun `time on site is averaged over shoots that recorded it`() {
        fun timed(id: String, minutes: Long) = shoot(id, at(2026, 6, 1), "المعادي")
            .copy(locationSessions = mapOf("k" to LocationSession(memberName = "كريم", totalMinutes = minutes)))
        val place = MoneyInsights.topPlaces(listOf(timed("1", 120), timed("2", 240), shoot("3", at(2026, 6, 2), "المعادي")), now).single()
        assertEquals(180, place.averageMinutes)
    }

    // --- This month ---

    @Test
    fun `a bill of the last two months that is missing now is expected again`() {
        val expenses = listOf(
            cost("إيجار شهر 10", 3000.0, at(2026, 10, 1)),
            cost("ايجار نوفمبر", 3500.0, at(2026, 11, 1)),
            cost("فواتير كهرباء", 400.0, at(2026, 11, 5)),
            cost("إنترنت", 300.0, at(2026, 10, 3)), cost("إنترنت", 300.0, at(2026, 11, 3)), cost("إنترنت", 300.0, at(2026, 12, 3))
        ) + (1..4).flatMap { listOf(cost("بنزين", 100.0, at(2026, 10, it)), cost("بنزين", 100.0, at(2026, 11, it))) }
        val bill = MoneyInsights.missingRecurringExpenses(expenses, now).single()
        assertEquals("ايجار", bill.title)
        assertEquals(3500.0, bill.amount, 0.001)
    }

    @Test
    fun `the month outlook takes off bills still to come and compares with the usual profit`() {
        val bookings = listOf(
            shoot("oct", at(2026, 10, 10), price = 13000.0), shoot("nov", at(2026, 11, 10), price = 13000.0),
            shoot("dec", at(2026, 12, 10), price = 10000.0, paid = 8000.0), shoot("soon", at(2026, 12, 28), price = 8000.0, paid = 1000.0)
        )
        val rent = listOf(cost("إيجار", 3000.0, at(2026, 10, 1)), cost("إيجار", 3000.0, at(2026, 11, 1)))
        val outlook = MoneyInsights.monthOutlook(bookings, rent, now)
        assertEquals(15000.0, outlook.expectedProfit, 0.001)
        assertEquals(10000.0, outlook.usualProfit!!, 0.001)
        assertEquals(50, outlook.differenceFromUsualPercent())
        assertEquals(1, outlook.upcomingShoots)
        assertEquals(9000.0, outlook.stillToCollect, 0.001)
        assertNull("one month is not a habit", MoneyInsights.monthOutlook(bookings.drop(1), rent, now).usualProfit)
    }

    @Test
    fun `a bill typed another way is still the same bill`() {
        val typedDifferently = listOf(cost("إيجار شهر 10", 4000.0, at(2026, 10, 3)), cost("إيجار الاستوديو", 4000.0, at(2026, 11, 3)))
        assertEquals("إيجار الاستوديو", MoneyInsights.missingRecurringExpenses(typedDifferently, now).single().title)
        val ads = listOf(at(2026, 10, 2), at(2026, 11, 2)).map { cost("إعلان فيسبوك", 600.0, it, ExpenseCategory.ADS) }
        assertTrue(MoneyInsights.missingRecurringExpenses(ads + cost("إعلان ممول", 900.0, at(2026, 12, 2), ExpenseCategory.ADS), now).isEmpty())
        val bills = listOf(10, 11).flatMap {
            listOf(cost("فاتورة الكهرباء", 300.0, at(2026, it, 5)), cost("فاتورة النت", 200.0, at(2026, it, 6)))
        }
        assertEquals("two bills stay two", 2, MoneyInsights.missingRecurringExpenses(bills, now).size)
    }

    @Test
    fun `counts read naturally in Arabic`() {
        val texts = listOf(1, 2, 4, 25).map { MoneyInsights.arabicCount(it, "تصوير واحد", "تصويرين", "تصويرات") }
        assertEquals(listOf("تصوير واحد", "تصويرين", "4 تصويرات", "25 تصوير"), texts)
    }

    // --- Suggestions ---

    @Test
    fun `suggestions need enough orders behind them`() {
        assertTrue(MoneyInsights.tips(listOf(shoot("1", at(2026, 12, 1), "المعادي")), emptyList(), emptyList(), "ج.م", now).isEmpty())
        assertTrue(MoneyInsights.tips(emptyList(), emptyList(), emptyList(), "ج.م", now).isEmpty())
    }

    @Test
    fun `suggestions come from the studio's own numbers`() {
        // Fridays all year at one place, a rich and a plain package, and one order that earns almost nothing.
        val fridays = (0 until 14).map { at(2026, 9, 4) - it * 7L * 86_400_000L }
        val orders = fridays.mapIndexed { i, day ->
            shoot("f$i", day, "قاعة الماسة", price = if (i % 2 == 0) 12000.0 else 4000.0, pack = if (i % 2 == 0) "زفاف كامل" else "سيشن")
        } + shoot("thin", at(2026, 12, 26), price = 2000.0, fee = 1800.0)
        val expenses = listOf(
            cost("إيجار", 3000.0, at(2026, 10, 1)), cost("إيجار", 3000.0, at(2026, 11, 1)),
            cost("إعلان فيسبوك", 500.0, at(2026, 10, 2), ExpenseCategory.ADS), cost("إعلان انستجرام", 700.0, at(2026, 11, 2), ExpenseCategory.ADS),
            cost("إعلان", 2000.0, at(2026, 12, 2), ExpenseCategory.ADS)
        )
        val tips = MoneyInsights.tips(orders, expenses, emptyList(), "ج.م", now).associateBy { it.id }
        assertEquals(setOf("recurring_إيجار", "low_margin", "expense_jump", "busy_day", "best_package", "partner_place"), tips.keys)
        assertEquals(MoneyTipAction.OpenBooking("thin"), tips.getValue("low_margin").action)
        assertTrue(tips.getValue("busy_day").title.contains("الجمعة"))
        assertTrue(tips.getValue("best_package").title.contains("زفاف كامل"))
        assertTrue(tips.getValue("partner_place").title.contains("14 مرة"))
        assertTrue(tips.getValue("expense_jump").title.contains("إعلانات"))
    }

    @Test
    fun `a bill usually paid later in the month is not chased early`() {
        val rent = listOf(cost("إيجار", 3000.0, at(2026, 10, 25)), cost("إيجار", 3000.0, at(2026, 11, 25)))
        assertTrue(MoneyInsights.tips(emptyList(), rent, emptyList(), "ج.م", at(2026, 12, 10)).isEmpty())
        assertFalse(MoneyInsights.tips(emptyList(), rent, emptyList(), "ج.م", at(2026, 12, 26)).isEmpty())
    }

    @Test
    fun `late balances are finished shoots with money left, oldest first`() {
        val late = MoneyInsights.lateClientBalances(
            listOf(
                shoot("new", at(2026, 12, 20), paid = 1000.0), shoot("old", at(2026, 3, 1), paid = 0.0),
                shoot("today", at(2026, 12, 23, 10), paid = 0.0), shoot("coming", at(2027, 1, 1), paid = 0.0),
                shoot("settled", at(2026, 5, 1)), shoot("off", at(2026, 5, 1), paid = 0.0, status = BookingStatus.CANCELLED)
            ),
            now
        )
        assertEquals(listOf("old", "new"), late.map { it.id })
    }

    // --- Team accounts ---

    @Test
    fun `team accounts count orders sent to members and names typed on orders together`() {
        val crewOrder = shoot("a", at(2026, 12, 1)).copy(crewFees = mapOf("karim@x.com" to 1500.0, "sara@x.com" to 1000.0))
        val typed = shoot("b", at(2026, 12, 2), fee = 700.0)
        val single = shoot("c", at(2026, 12, 3), fee = 900.0).copy(photographerPaid = true)
        val copies = mapOf(
            "a" to listOf(
                CrewAssignment(id = "a1", bookingId = "a", memberEmail = "karim@x.com", memberName = "كريم", fee = 1500.0, feePaid = true),
                CrewAssignment(id = "a2", bookingId = "a", memberEmail = "sara@x.com", memberName = "سارة", fee = 1000.0, collectedAmount = 3000.0)
            ),
            "c" to listOf(CrewAssignment(id = "c1", bookingId = "c", memberEmail = "karim@x.com", memberName = "كريم", fee = 900.0))
        )
        val accounts = ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(listOf(crewOrder, typed, single), copies).associateBy { it.photographerName }
        val karim = accounts.getValue("كريم")
        assertEquals(3, karim.bookingCount)
        assertEquals(2400.0, karim.paidFees, 0.001)
        assertEquals(700.0, karim.unpaidFees, 0.001)
        assertEquals(listOf("b"), karim.unpaidBookingIds)
        assertEquals(setOf("a1", "c1"), karim.paidAssignmentIds.toSet())
        assertEquals("the order's own mark is undone too", listOf("c"), karim.paidBookingIds)
        val sara = accounts.getValue("سارة")
        assertEquals(listOf("a2"), sara.unpaidAssignmentIds)
        assertTrue("fees set per member are not marked on the order", sara.unpaidBookingIds.isEmpty())
        assertEquals(3000.0, sara.cashHeld, 0.001)
        assertEquals(1500.0, ExpenseAndTeamAnalytics.paidCrewCost(crewOrder, copies.getValue("a")), 0.001)
        assertEquals(900.0, ExpenseAndTeamAnalytics.paidCrewCost(single, copies.getValue("c")), 0.001)
        assertEquals(0.0, ExpenseAndTeamAnalytics.paidCrewCost(typed, emptyList()), 0.001)
    }
}
