package com.example

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.ClientCrmAggregator
import com.example.data.StudioArabicSearch
import com.example.ui.BookingFilter
import com.example.ui.BookingListLogic
import com.example.ui.BookingSearchIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManyOrdersTest {
    private val day = 1_800_000_000_000L
    private fun order(id: String, receipt: String, phone: String = "01012345678", name: String = "منى", total: Double = 5000.0) = Booking(
        id = id, receiptNumber = receipt, clientName = name, clientPhone = phone, packageName = "فرح", sessionDateMillis = day,
        totalAmount = total, depositAmount = 1000.0, status = BookingStatus.CONFIRMED.name
    )

    @Test
    fun `two orders with two receipts both count, even on one day with one price`() {
        val client = ClientCrmAggregator.aggregateClients(listOf(order("a", "101"), order("b", "102"))).single()
        assertEquals(2, client.bookingCount)
        assertEquals(10_000.0, client.totalAmount, 0.0)
        assertEquals(2000.0, client.totalPaid, 0.0)
        assertTrue(client.maybeRepeated)
        // The number the app made up for a sheet row without one is not a second order.
        assertEquals(1, ClientCrmAggregator.aggregateClients(listOf(order("a", "101"), order("b", "SH-000000001"))).single().bookingCount)
    }

    @Test
    fun `one name without a phone says it may be several people`() {
        assertTrue(ClientCrmAggregator.aggregateClients(listOf(order("a", "1", phone = ""), order("b", "2", phone = ""))).single().maybeSeveralPeople)
        assertFalse(ClientCrmAggregator.aggregateClients(listOf(order("a", "1"), order("b", "2"))).single().maybeSeveralPeople)
        assertFalse(ClientCrmAggregator.aggregateClients(listOf(order("a", "1", phone = ""))).single().maybeSeveralPeople)
    }

    @Test
    fun `a receipt number on two orders is noticed`() {
        val list = listOf(order("a", "1005"), order("b", "١٠٠٥"), order("c", "1006"), order("d", ""), order("e", ""))
        assertEquals(listOf("b"), BookingListLogic.sameReceipt(list[0], list).map { it.id })
        assertTrue(BookingListLogic.sameReceipt(list[2], list).isEmpty())
        assertTrue(BookingListLogic.sameReceipt(list[3], list).isEmpty())
    }

    @Test
    fun `search words are still made the same way`() {
        assertEquals("احمد عليه موسي 123", StudioArabicSearch.normalize("  أحْمـد \n عليَة\tموسى ١٢٣ "))
        assertEquals("", StudioArabicSearch.normalize(" \u0640 "))
        assertEquals("o'neil", StudioArabicSearch.normalize("O'Neil"))
    }

    @Test
    fun `searching 5000 orders finds the right ones at once`() {
        val orders = (1..5000).map { order("b$it", "$it", "010%08d".format(it), "عميلة رقم $it", it.toDouble()).copy(location = "قاعة الماسة مدينة نصر", occasionType = "زفاف") }
        BookingListLogic.filterAndSort(orders, "x", BookingFilter.ALL) // warm up
        val t0 = System.nanoTime()
        val index = BookingSearchIndex(orders)
        val first = BookingListLogic.filterAndSort(orders, "عميله رقم 4999", BookingFilter.ALL, searchIndex = index)
        val t1 = System.nanoTime()
        "عميله رقم 4999".indices.forEach { BookingListLogic.filterAndSort(orders, "عميله رقم 4999".take(it + 1), BookingFilter.ALL, searchIndex = index) }
        val t2 = System.nanoTime()
        println("5000 orders: first search ${(t1 - t0) / 1_000_000} ms, then ${(t2 - t1) / 14_000_000} ms a letter; clients ${kotlin.system.measureTimeMillis { ClientCrmAggregator.aggregateClients(orders) }} ms")
        assertEquals(listOf("b4999"), first.map { it.id })
    }
}
