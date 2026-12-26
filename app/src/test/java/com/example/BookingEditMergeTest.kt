package com.example

import com.example.data.Booking
import com.example.data.BookingEditMerge
import com.example.data.BookingEditOutcome
import com.example.data.inPlainWords
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookingEditMergeTest {

    private val opened = Booking(
        id = "a", receiptNumber = "FS-1", clientName = "منى", clientPhone = "01012345678 / 01112345678",
        sessionDateMillis = 1_800_000_012_345L, location = "قاعة النور", totalAmount = 5000.0, depositAmount = 1000.0,
        status = "CONFIRMED", assignedEmails = listOf("k@x.com"), crewFees = mapOf("k@x.com" to 300.0)
    )

    private fun saved(edited: Booking, live: Booking): Booking =
        (BookingEditMerge.merge(opened, edited, live) as BookingEditOutcome.Save).booking

    @Test
    fun `another phone's changes stay when this one changed something else`() {
        val live = opened.copy(depositAmount = 2500.0, paymentHistory = "p", location = "قاعة الياسمين", status = "IN_PROGRESS", notes = "كلمها")
        val result = saved(opened.copy(clientName = "منى علي"), live)
        assertEquals(live.copy(clientName = "منى علي"), result)
    }

    @Test
    fun `the editor writing the same thing another way is not a change`() {
        val live = opened.copy(clientPhone = "01099999999", sessionDateMillis = 1_800_600_000_000L, crewFees = mapOf("k@x.com" to 500.0))
        val rewritten = opened.copy(
            clientPhone = "01012345678", clientPhone2 = "01112345678",
            sessionDateMillis = opened.sessionDateMillis / 60_000L * 60_000L, clientName = "منى "
        )
        assertEquals(live, saved(rewritten, live))
    }

    @Test
    fun `two people changing the paid amount are asked, then the second save counts`() {
        val live = opened.copy(depositAmount = 2500.0, clientName = "منى حسن")
        val edited = opened.copy(depositAmount = 3000.0)
        val asked = BookingEditMerge.merge(opened, edited, live)
        assertTrue((asked as BookingEditOutcome.Ask).message.contains("2500"))
        val again = BookingEditMerge.merge(BookingEditMerge.afterAsking(opened, live), edited, live)
        val result = (again as BookingEditOutcome.Save).booking
        assertEquals(3000.0, result.depositAmount, 0.0)
        assertEquals("منى حسن", result.clientName)
    }

    @Test
    fun `an order finished on another phone is not edited`() {
        assertTrue(BookingEditMerge.merge(opened, opened.copy(notes = "x"), opened.copy(status = "COMPLETED")) is BookingEditOutcome.Ask)
    }

    @Test
    fun `a library's English text never reaches the person`() {
        AppLocalization.setLanguage(AppLanguage.ARABIC)
        val offline = RuntimeException("wrapped", java.net.UnknownHostException("Unable to resolve host"))
        assertTrue(offline.inPlainWords("تعذر الحفظ", "Could not save").contains("النت"))
        assertEquals("تعذر الحفظ", RuntimeException("PERSISTENCE null pointer").inPlainWords("تعذر الحفظ", "Could not save"))
        assertEquals("يرجى إدخال اسم العميل", IllegalArgumentException("يرجى إدخال اسم العميل").inPlainWords("تعذر الحفظ", "Could not save"))
        assertFalse(IllegalStateException("Task is already complete").inPlainWords("تعذر الحفظ", "x").contains("Task"))
    }
}
