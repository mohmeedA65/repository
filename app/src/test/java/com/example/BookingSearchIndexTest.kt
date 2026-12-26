package com.example

import com.example.data.Booking
import com.example.data.StudioArabicSearch
import com.example.ui.BookingSearchIndex
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookingSearchIndexTest {
    private val order = Booking(clientName = "أحمد وندى", clientPhone = "01001234567", location = "القاهرة", receiptNumber = "FS-260001")
    private val index = BookingSearchIndex(listOf(order))
    private fun finds(query: String) = index.matches(order, StudioArabicSearch.normalize(query))

    @Test
    fun `finds an order by any spelling of its fields and never across two of them`() {
        listOf("", "احمد", "أَحمد", "القاهره", "٠١٠٠١٢٣", "fs-2600").forEach { assertTrue(it, finds(it)) }
        assertFalse(finds("ندى 0100"))
        assertFalse(finds("منى"))
        assertTrue("an order that isn't in the list yet", index.matches(order.copy(clientName = "منى"), "مني"))
    }
}
