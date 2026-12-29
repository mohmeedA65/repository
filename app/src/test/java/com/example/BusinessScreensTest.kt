package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.Booking
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.BusinessNow
import com.example.data.BusinessWords
import com.example.data.ClientSources
import com.example.data.ExpenseCategory
import com.example.data.OrderSource
import com.example.data.SourceKind
import com.example.data.StudioExpense
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.data.UiState
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.ui.i18n.LocalAppLanguage
import com.example.ui.screens.AnalyticsExpensesSubScreen
import com.example.ui.screens.BookingEditorScreen
import com.example.ui.screens.BusinessAccess
import com.example.ui.screens.BusinessScreen
import com.example.ui.screens.ClientSourceChoice
import com.example.ui.theme.FaroukStudioTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The AI Business Intelligence section on screen, with the invented studios whose numbers are known. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class BusinessScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private var studio by mutableStateOf(0)
    private var language by mutableStateOf(AppLanguage.ARABIC)
    private val answers = mutableListOf<Triple<String, SourceKind?, String>>()
    private val savedAds = mutableListOf<AdRecord>()
    private val deletedAds = mutableListOf<AdRecord>()

    @After
    fun arabicAgain() = AppLocalization.setLanguage(AppLanguage.ARABIC)

    private fun show(first: Int = 0) {
        studio = first
        compose.setContent {
            CompositionLocalProvider(LocalAppLanguage provides language) {
                FaroukStudioTheme {
                    key(studio) {
                        val raw = InventedStudios.all[studio]
                        val data = InventedStudios.facts(raw)
                        BusinessScreen(
                            access = BusinessAccess(
                                state = UiState.Success(BusinessNow(data, BusinessInsights.alerts(data))),
                                sources = ClientSources(data.orders.mapNotNull { it.source }),
                                adImport = null,
                                onSource = { id, kind, campaign -> answers += Triple(id, kind, campaign) },
                                onSaveAds = { records, done -> savedAds += records; done() },
                                onDeleteAds = { deletedAds += it }
                            ),
                            expenses = InventedStudios.expenses(raw),
                            currency = "ج.م",
                            isTabActiveProvider = { true },
                            onOpenBooking = {},
                            onFeedback = {},
                            onBack = {}
                        )
                    }
                }
            }
        }
    }

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun openEverythingFor(chosen: AppLanguage) {
        AppLocalization.setLanguage(chosen)
        language = chosen
        show()
        for (i in InventedStudios.all.indices) {
            studio = i
            compose.waitForIdle()
            val data = InventedStudios.facts(InventedStudios.all[i])
            val t = BusinessWords(data.today, "ج.م", chosen)
            val month = BusinessDays.monthRange(BusinessDays.monthOfDay(data.today))
            compose.onNodeWithTag("business_net_profit").assertTextEquals(t.sentence(t.profit(BusinessInsights.profitReport(data, month).netProfit)))
            tap("business_scope_all")
            compose.onNodeWithTag("business_net_profit").assertTextEquals(t.sentence(t.profit(BusinessInsights.profitReport(data, BusinessDays.ALL).netProfit)))
            tap("business_scope_year")
            tap("business_earlier")
            tap("business_months_toggle")
            tap("business_tab_ads")
            compose.onNodeWithTag("ads_funnel").assertExists()
            tap("ads_span_all")
            tap("business_tab_forecast")
            compose.onNodeWithTag("forecast_seasons").assertExists()
            tap("season_wedding")
            tap("business_tab_advisor")
            compose.onNodeWithTag("advisor_input").performTextInput(t.say("كيف أستطيع زيادة صافي الربح؟", "How can I raise the net profit?"))
            tap("advisor_send")
            assertEquals(1, compose.onAllNodesWithTag("advisor_answer").fetchSemanticsNodes().size)
        }
    }

    @Test
    fun `every tab opens with the right profit for every studio, in Arabic`() = openEverythingFor(AppLanguage.ARABIC)

    @Test
    fun `every tab opens with the right profit for every studio, in English`() = openEverythingFor(AppLanguage.ENGLISH)

    @Test
    fun `an order without a source is answered from the ads tab`() {
        show(8)
        tap("business_tag_orders")
        compose.onNodeWithTag("untagged_orders").assertExists()
        compose.onAllNodesWithTag("source_REFERRAL").onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(SourceKind.REFERRAL, answers.single().second)
    }

    @Test
    fun `interested clients are written on the report, and deleting asks first`() {
        show(0)
        tap("business_tab_ads")
        tap("ads_span_all")
        compose.onAllNodesWithTag("write_interested").onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("interested_0").performScrollTo().performTextClearance()
        compose.onNodeWithTag("interested_0").performTextInput("٧")
        tap("save_interested")
        assertEquals(7.0, savedAds.single().interested!!, 0.0)

        compose.onAllNodesWithTag("delete_campaign").onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(deletedAds.isEmpty())
        compose.onNodeWithTag("confirm_delete_campaign").performClick()
        compose.waitForIdle()
        assertEquals(1, deletedAds.map { AdRecords.campaignKey(it.campaign) }.toSet().size)
    }

    // --- The order form ---

    private var choice: ClientSourceChoice? = null
    private var saves = 0

    private fun form(source: OrderSource?, campaigns: List<String>) = compose.setContent {
        FaroukStudioTheme {
            BookingEditorScreen(
                existingBooking = Booking(
                    id = "b1", userId = "owner", receiptNumber = "FS-1", clientName = "منى", clientPhone = "01000000003",
                    occasionType = "حنة", packageName = "سيشن", totalAmount = 3000.0, sessionDateMillis = 4_000_000_000_000L
                ),
                existingBookings = emptyList(),
                generatedSerial = "FS-1",
                packages = listOf(StudioPackage(id = "gold", name = "Gold", price = 4000.0)),
                profile = StudioProfile(userId = "owner"),
                isSaving = false,
                clientSource = source,
                campaigns = campaigns,
                onSaveWithSource = { _, _, chosen -> choice = chosen; saves++ }
            )
        }
    }

    private fun saveForm() {
        compose.onNodeWithTag("save_booking_receipt_button").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `the order form keeps an answer that was not touched`() {
        form(OrderSource("b1", SourceKind.AD, "حملة قديمة"), emptyList())
        compose.onNodeWithTag("source_AD").performScrollTo().assertIsSelected()
        saveForm()
        assertEquals(1, saves)
        assertNull(choice)
    }

    @Test
    fun `the order form saves a chosen campaign and can take an answer away`() {
        form(null, listOf("حملة العيد", "سيشن"))
        tap("source_AD")
        tap("source_campaign")
        compose.onNodeWithText("حملة العيد").performClick()
        compose.waitForIdle()
        saveForm()
        assertEquals(SourceKind.AD, choice!!.kind)
        assertEquals("حملة العيد", choice!!.campaign)
        tap("source_AD")
        saveForm()
        assertNull(choice)
    }

    @Test
    fun `taking a saved answer away is a change`() {
        form(OrderSource("b1", SourceKind.PAGE), emptyList())
        tap("source_PAGE")
        saveForm()
        assertNotNull(choice)
        assertNull(choice!!.kind)
    }

    // --- The expenses list ---

    private val month = BusinessDays.monthOfDay(BusinessDays.dayOf(System.currentTimeMillis()))
    private val report = AdRecords.expense(
        AdRecord(
            id = AdRecords.idOf(month, "حملة"), campaign = "حملة", month = month, spend = 500.0, messages = 10.0, interested = null, budget = null,
            budgetKind = null, covered = 1, days = emptyList(), hours = emptyList(), hoursCovered = 0, recordedByHand = false
        )
    )

    // Asked about in a dialog with text fields, which this test tool can not wait for; the dialog is looked at on a phone.
    @Test
    fun `only ads newly put in a month whose reports count a cost are asked about`() {
        val ad = StudioExpense(title = "بوست", category = ExpenseCategory.ADS.name, amount = 90.0, dateMillis = report.dateMillis)
        val monthBefore = BusinessDays.noonOf(BusinessDays.firstDayOf(month - 1))
        val all = listOf(report)
        assertTrue(AdRecords.mayCountTwice(null, ad, all))
        assertTrue(AdRecords.mayCountTwice(ad.copy(category = ExpenseCategory.OTHER.name), ad, all))
        assertTrue(AdRecords.mayCountTwice(ad.copy(dateMillis = monthBefore), ad, all))
        assertFalse(AdRecords.mayCountTwice(ad, ad.copy(amount = 95.0), all))
        assertFalse(AdRecords.mayCountTwice(null, ad.copy(category = ExpenseCategory.OTHER.name), all))
        assertFalse(AdRecords.mayCountTwice(null, ad.copy(dateMillis = monthBefore), all))
        assertFalse(AdRecords.mayCountTwice(null, ad, emptyList()))
    }

    @Test
    fun `a report in the expenses list is readable and has no edit button`() {
        val now = System.currentTimeMillis()
        val written = StudioExpense(id = "e1", title = "تصميم", category = ExpenseCategory.OTHER.name, amount = 200.0, dateMillis = now)
        compose.setContent {
            FaroukStudioTheme {
                AnalyticsExpensesSubScreen(
                    bookings = emptyList(), expenses = listOf(report, written), profile = StudioProfile(userId = "owner"), clockMillis = now,
                    onSaveExpense = {}, onDeleteExpense = {}, onMarkPhotographerPaid = { _, _, _, _ -> }, onFeedback = {}, onBack = {}
                )
            }
        }
        tap("money_tab_expenses")
        compose.onNodeWithText("تصميم").assertExists()
        assertEquals(1, compose.onAllNodes(hasContentDescription("تعديل المصروف")).fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodes(hasContentDescription("حذف المصروف")).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("m=", substring = true).fetchSemanticsNodes().size)
    }
}
