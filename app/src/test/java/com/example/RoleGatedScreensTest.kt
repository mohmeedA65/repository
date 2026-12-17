package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.LocalStudioPermissions
import com.example.data.StudioProfile
import com.example.data.StudioRole
import com.example.ui.screens.BookingDetailScreen
import com.example.ui.theme.FaroukStudioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The booking screen a photographer opens must not offer money, edits or deletes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoleGatedScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val booking = Booking(
        id = "b1",
        userId = "owner",
        receiptNumber = "FS-1",
        clientName = "Test Client",
        clientPhone = "01000000000",
        packageName = "Wedding",
        sessionDateMillis = System.currentTimeMillis() + 86_400_000L,
        location = "Venue Hall",
        totalAmount = 5000.0,
        depositAmount = 1000.0,
        status = BookingStatus.CONFIRMED.name,
        assignedEmails = listOf("photo@gmail.com")
    )

    private fun showDetail(role: StudioRole) {
        compose.setContent {
            FaroukStudioTheme {
                CompositionLocalProvider(LocalStudioPermissions provides role.permissions) {
                    BookingDetailScreen(
                        booking = booking,
                        linkedTasks = emptyList(),
                        profile = StudioProfile(userId = "owner"),
                        onBack = {},
                        onEditBooking = {},
                        onRecordPayment = { _, _, _ -> },
                        onReopenBooking = {},
                        onAddFollowUpTask = {},
                        onToggleFollowUpTask = { _, _ -> },
                        onDeleteFollowUpTask = {},
                        onUpdateStatus = { _, _ -> },
                        onUpdateReminder = { _, _ -> },
                        onDeleteBooking = {},
                        onShareFeedback = {}
                    )
                }
            }
        }
    }

    @Test
    fun photographer_detail_hasNoMoneyEditOrDelete() {
        showDetail(StudioRole.PHOTOGRAPHER)
        compose.onNodeWithTag("detail_call_button").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("detail_edit_button").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithTag("detail_delete_button").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithTag("detail_tab_finance_delivery").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("4,000", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("4000", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun manager_detail_hasMoneyAndEdit_butNoDelete() {
        showDetail(StudioRole.MANAGER)
        compose.onNodeWithTag("detail_edit_button").assertIsDisplayed()
        compose.onNodeWithTag("detail_tab_finance_delivery").assertIsDisplayed()
        assertEquals(0, compose.onAllNodesWithTag("detail_delete_button").fetchSemanticsNodes().size)
    }

    @Test
    fun owner_detail_hasEverything() {
        showDetail(StudioRole.OWNER)
        compose.onNodeWithTag("detail_edit_button").assertIsDisplayed()
        compose.onNodeWithTag("detail_delete_button").assertIsDisplayed()
        compose.onNodeWithTag("detail_tab_finance_delivery").assertIsDisplayed()
        // The same balance the photographer test looks for is really on screen for the owner
        val balanceNodes = compose.onAllNodesWithText("4,000", substring = true).fetchSemanticsNodes().size +
            compose.onAllNodesWithText("4000", substring = true).fetchSemanticsNodes().size
        assertTrue("owner should see the remaining balance", balanceNodes > 0)
    }
}
