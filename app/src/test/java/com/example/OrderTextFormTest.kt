package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.example.data.Booking
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.ui.screens.BookingEditorScreen
import com.example.ui.theme.FaroukStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/** A client's message goes into the fields of a new order, and what is saved is what it said. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class OrderTextFormTest {
    @get:Rule
    val compose = createComposeRule()

    private var saved: Booking? = null

    private fun show(existing: Booking? = null) = compose.setContent {
        FaroukStudioTheme {
            BookingEditorScreen(
                existingBooking = existing,
                existingBookings = emptyList(),
                generatedSerial = "FS-1",
                packages = listOf(StudioPackage(id = "p1", name = "Half Day", price = 4000.0, deliverables = "50 صورة")),
                profile = StudioProfile(userId = "owner"),
                isSaving = false,
                onSave = { booking, _ -> saved = booking }
            )
        }
    }

    @Test
    fun `the message fills the order, once, however often it is sorted`() {
        show()
        compose.onNodeWithTag("order_text_input").performTextInput(
            "سارة أحمد علي\n01000000001\n01000000002 كريم\n11/1/2099التاريخ\nمكان التصوير قصر الامير طاز\nهحجز half day\n" +
                "مكان القاعه فندق اكوا هاوس\nعربون 1000"
        )
        repeat(2) { compose.onNodeWithTag("order_text_sort_button").performScrollTo().performClick() }
        compose.waitForIdle()
        compose.onNodeWithTag("save_booking_receipt_button").performClick()
        compose.waitForIdle()

        val b = saved!!
        assertEquals("سارة أحمد علي", b.clientName)
        assertEquals("01000000001", b.clientPhone)
        assertEquals("01000000002", b.clientPhone2)
        assertEquals("Half Day", b.packageName)
        assertEquals("قصر الامير طاز", b.location)
        assertEquals(4000.0, b.totalAmount, 0.0)
        assertEquals(1000.0, b.depositAmount, 0.0)
        assertEquals("50 صورة\nالقاعة: فندق اكوا هاوس\nكريم: 01000000002", b.notes)
        assertFalse(b.hasExplicitTime)
        val day = Calendar.getInstance().apply { timeInMillis = b.sessionDateMillis }
        assertEquals(listOf(2099, Calendar.JANUARY, 11, 12), listOf(Calendar.YEAR, Calendar.MONTH, Calendar.DAY_OF_MONTH, Calendar.HOUR_OF_DAY).map { day.get(it) })
    }

    @Test
    fun `an order that already exists is not offered this`() {
        show(Booking(id = "b1", userId = "owner", receiptNumber = "FS-1", clientName = "منى", packageName = "سيشن", sessionDateMillis = 4_000_000_000_000L))
        assertEquals(0, compose.onAllNodesWithTag("order_text_input").fetchSemanticsNodes().size)
    }
}
