package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.data.Booking
import com.example.data.BookingStatus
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
        PendingPayment(path, "me", "منى", amount, PaymentMethod.INSTAPAY.name, "", at, markPendingSync = true)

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
