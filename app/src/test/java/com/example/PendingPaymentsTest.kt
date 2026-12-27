package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.PaidAmountChangedException
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentMethod
import com.example.data.PendingPayment
import com.example.data.PendingPayments
import com.example.data.withPayment
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A payment is recorded once, whatever the internet does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PendingPaymentsTest {
    private val order = Booking(id = "b1", clientName = "منى", totalAmount = 5000.0, depositAmount = 1000.0, status = "PENDING", paymentHistory = "100|1000|CASH|عربون")
    private val path = "users/o/bookings/b1"

    private fun payment(at: Long, amount: Double = 500.0) =
        PendingPayment(path, "me", "منى", amount, PaymentMethod.INSTAPAY.name, "", at, markPendingSync = true, id = "p$at-$amount")

    private fun correction(at: Long, seen: Double, wanted: Double, id: String = "c$at") =
        PendingPayment(path, "me", "منى", wanted, PaymentMethod.CASH.name, "", at, markPendingSync = true, id = id, seenDeposit = seen)

    @Test
    fun `two phones paying in the same millisecond are two payments`() {
        val first = order.withPayment(payment(200))!!
        val both = first.withPayment(payment(200, 70.0))!!
        assertEquals(1570.0, both.depositAmount, 0.0)
        assertNull(both.withPayment(payment(200)))
        assertNull(both.withPayment(payment(200, 70.0)))
    }

    @Test
    fun `a payment sent by an older app version is still recognised`() {
        val withoutId = order.copy(depositAmount = 1500.0, paymentHistory = order.paymentHistory + ";200|500|INSTAPAY|دفعة")
        assertNull(withoutId.withPayment(payment(200)))
    }

    @Test
    fun `an amount typed offline is used only if nobody changed it meanwhile`() {
        val typed = correction(200, seen = 1000.0, wanted = 1500.0)
        val saved = order.withPayment(typed)!!
        assertEquals(1500.0, saved.depositAmount, 0.0)
        assertTrue(saved.paymentHistory, "كان 1000" in saved.paymentHistory)
        assertNull("a second try changes nothing", saved.withPayment(typed))
        val otherPhone = order.withPayment(payment(150, 300.0))!!
        val asked = assertThrows(PaidAmountChangedException::class.java) { otherPhone.withPayment(typed) }
        assertEquals(1300.0, asked.cloudDeposit, 0.0)
        assertEquals(listOf(otherPhone), PendingPayments.addTo(listOf(otherPhone), "users/o/bookings", listOf(typed)))
    }

    @Test
    fun `an amount that needs a choice survives closing the app, and belongs to one account`() {
        val typed = PendingPayments.add(correction(200, 1000.0, 0.0))
        PendingPayments.askAbout(typed, 1300.0)
        PendingPayments.load(ApplicationProvider.getApplicationContext())
        val review = PendingPayments.toReview("me").single()
        assertEquals(1300.0, review.cloudDeposit!!, 0.0)
        assertEquals(0.0, review.amount, 0.0)
        assertEquals(emptyList<PendingPayment>(), PendingPayments.toReview("someone else"))
        assertEquals(emptyList<PendingPayment>(), PendingPayments.waiting(path))
        PendingPayments.add(correction(400, 1300.0, 1200.0))
        assertEquals("typing a new amount answers the question", emptyList<PendingPayment>(), PendingPayments.toReview("me"))
    }

    @Test
    fun `typing twice without internet is one change from what the cloud had`() {
        PendingPayments.add(correction(200, 1000.0, 1500.0))
        PendingPayments.add(correction(300, 1500.0, 1200.0))
        val only = PendingPayments.waiting(path).single()
        assertEquals(1000.0, only.seenDeposit!!, 0.0)
        assertEquals(1200.0, order.withPayment(only)!!.depositAmount, 0.0)
    }

    @Test
    fun `a very long list of payments still adds up`() {
        val paid = (1..90).fold(order.copy(totalAmount = 100_000.0)) { b, i -> b.withPayment(payment(1000L + i, 10.5).copy(note = "ملاحظة طويلة ".repeat(6)))!! }
        val records = PaymentHistoryCodec.parse(paid.paymentHistory)
        assertEquals(1000 + 90 * 10.5, paid.depositAmount, 0.001)
        assertEquals(paid.depositAmount, records.sumOf { it.amount }, 0.001)
        assertTrue(records.size <= 40 && paid.paymentHistory.length <= 4000)
    }

    @Before
    fun start() = PendingPayments.load(ApplicationProvider.getApplicationContext())

    @After
    fun clear() = PendingPayments.all.value.toList().forEach(PendingPayments::remove)

    @Test
    fun `payments from two phones without internet both reach the order`() {
        val afterFirst = order.withPayment(payment(200))!!
        val afterBoth = afterFirst.withPayment(payment(300, 250.5))!!
        assertEquals(1750.5, afterBoth.depositAmount, 0.0)
        assertEquals(listOf(1000.0, 500.0, 250.5), PaymentHistoryCodec.parse(afterBoth.paymentHistory).map { it.amount })
        assertEquals(BookingStatus.CONFIRMED, afterBoth.statusEnum())
    }

    @Test
    fun `sending the same payment again changes nothing`() {
        val paid = order.withPayment(payment(200))!!
        assertNull(paid.withPayment(payment(200)))
    }

    @Test
    fun `a payment shows on its own order at once, and never twice`() {
        val other = order.copy(id = "b2")
        val shown = PendingPayments.addTo(listOf(order, other), "users/o/bookings", listOf(payment(200)))
        assertEquals(1500.0, shown[0].depositAmount, 0.0)
        assertSame(other, shown[1])
        assertEquals(shown, PendingPayments.addTo(shown, "users/o/bookings", listOf(payment(200))))
        val refused = listOf(payment(200).copy(refused = true))
        assertEquals(1000.0, PendingPayments.addTo(listOf(order), "users/o/bookings", refused)[0].depositAmount, 0.0)
    }

    @Test
    fun `a waiting payment is still there after the app is closed`() {
        val first = PendingPayments.add(payment(200))
        val second = PendingPayments.add(payment(200, 70.25))
        assertTrue("two payments are never mistaken for one", first.atMillis != second.atMillis)
        PendingPayments.load(ApplicationProvider.getApplicationContext())
        assertEquals(listOf(first, second), PendingPayments.waiting(path))
        PendingPayments.refuse(first)
        assertEquals(listOf(second), PendingPayments.take(path))
        assertEquals(listOf(first.copy(refused = true)), PendingPayments.all.value)
        PendingPayments.restore(listOf(second))
        assertEquals(listOf(second), PendingPayments.waiting(path))
    }

    @Test
    fun `a cancelled order takes no payment`() {
        assertThrows(IllegalArgumentException::class.java) { order.copy(status = "CANCELLED").withPayment(payment(200)) }
        assertTrue(PendingPayments.decode("broken").isEmpty())
    }

    @Test
    fun `a refused payment is only told to the account that recorded it`() {
        val mine = PendingPayments.add(payment(200))
        PendingPayments.refuse(mine)
        assertTrue(PendingPayments.refusedFor("someone else").isEmpty())
        assertTrue(PendingPayments.refusedFor("").isEmpty())
        assertEquals(listOf(mine.copy(refused = true)), PendingPayments.refusedFor("me"))
    }
}
