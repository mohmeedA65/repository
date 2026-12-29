package com.example

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.data.Booking
import com.example.data.StudioArabicSearch
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.receipt.ReceiptGenerator
import com.example.ui.BookingSearchIndex
import com.example.ui.screens.BookingEditorScreen
import com.example.ui.theme.FaroukStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The occasion is the person's own words: anything can be written, and nothing changes it but them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class OccasionFieldTest {
    @get:Rule
    val compose = createComposeRule()

    private var saved: Booking? = null
    private val order = Booking(
        id = "b1", userId = "owner", receiptNumber = "FS-1", clientName = "منى حسن", clientPhone = "01000000003",
        occasionType = "حفلة حنة", packageName = "سيشن", totalAmount = 3000.0, sessionDateMillis = 4_000_000_000_000L
    )

    private fun show(existing: Booking? = null) = compose.setContent {
        FaroukStudioTheme {
            BookingEditorScreen(
                existingBooking = existing,
                existingBookings = emptyList(),
                generatedSerial = "FS-1",
                packages = listOf(
                    StudioPackage(id = "gold", name = "Gold", category = "زفاف", price = 4000.0),
                    StudioPackage(id = "ring", name = "Ring", category = "خطوبة", price = 2000.0)
                ),
                profile = StudioProfile(userId = "owner"),
                isSaving = false,
                onSave = { booking, _ -> saved = booking }
            )
        }
    }

    private fun occasion() = compose.onNodeWithTag("occasion_input").performScrollTo()
    private fun pick(id: String) = compose.onNodeWithTag("preset_package_$id").performScrollTo().performClick()
    private fun save(): Booking {
        compose.onNodeWithTag("save_booking_receipt_button").performClick()
        compose.waitForIdle()
        return saved!!
    }

    @Test
    fun `an occasion nobody wrote before is saved as it is, in Arabic and English`() {
        show()
        compose.onNodeWithTag("client_name_input").performTextInput("منى حسن")
        pick("gold")
        occasion().performTextClearance()
        occasion().performTextInput("حنة + Henna night في البيت")
        assertEquals("حنة + Henna night في البيت", save().occasionType)
    }

    @Test
    fun `choosing another package never replaces what was written`() {
        show()
        compose.onNodeWithTag("client_name_input").performTextInput("منى حسن")
        pick("gold")
        occasion().assertTextContains("زفاف")
        pick("ring")
        occasion().assertTextContains("خطوبة")
        occasion().performTextClearance()
        occasion().performTextInput("عيد ميلاد لارا")
        pick("gold")
        assertEquals("عيد ميلاد لارا", save().occasionType)
    }

    @Test
    fun `an old order keeps its occasion until the person changes it`() {
        show(order)
        occasion().assertTextContains("حفلة حنة")
        pick("ring")
        occasion().assertTextContains("حفلة حنة")
        occasion().performTextClearance()
        occasion().performTextInput("Graduation party")
        assertEquals("Graduation party", save().occasionType)
    }

    @Test
    fun `the occasion can be left empty and is never longer than the database takes`() {
        show(order)
        occasion().performTextClearance()
        assertEquals("", save().occasionType)
        occasion().performTextInput("م".repeat(200))
        assertEquals("م".repeat(80), save().occasionType)
    }

    @Test
    fun `the search and the shared receipt carry it`() {
        val index = BookingSearchIndex(listOf(order))
        assertTrue(index.matches(order, StudioArabicSearch.normalize("حفله حنه")))
        assertTrue(ReceiptGenerator.buildWhatsAppConfirmationMessage(order, StudioProfile()).contains("نوع المناسبة: حفلة حنة"))
    }
}
