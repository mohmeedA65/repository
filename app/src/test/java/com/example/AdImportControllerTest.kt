package com.example

import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.ExpenseCategory
import com.example.data.StudioExpense
import com.example.importing.AdImportCheck
import com.example.importing.AdImportController
import com.example.importing.AdReportReader
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** From a file to saved reports: nothing is saved before it is checked, and no cost counts twice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdImportControllerTest {
    private val today = AdReportReader.isoDay("2026-12-29")
    private val saved = mutableListOf<AdRecord>()
    private var works = true

    private fun csv(currency: String = "EGP") = """
        Campaign name,Day,Amount spent ($currency),Messaging conversations started
        حملة العيد,2026-12-01,100,10
        حملة العيد,2026-12-02,200,10
        سيشن,2026-12-02,50,5
    """.trimIndent()

    private fun open(text: String, check: suspend (AdImportController) -> Unit) = runBlocking {
        val controller = AdImportController(this) { saved += it; works }
        controller.start()
        controller.read { "report.csv" to text.toByteArray() }
        withTimeout(10_000) { controller.state.first { !it.busy } }
        check(controller)
    }

    private fun AdImportController.check(expenses: List<StudioExpense> = emptyList()) = AdImportCheck.of(state.value, expenses, "ج.م", today)

    @Test
    fun `a good report is read, saved once checked, and closes`() = open(csv()) { c ->
        val check = c.check()!!
        assertTrue(check.ready)
        assertFalse(check.foreign)
        assertEquals(350.0, check.report.spend, 0.001)
        assertEquals(2, check.plan!!.records.size)
        assertTrue(saved.isEmpty())
        c.confirm(check.plan!!.records)
        withTimeout(10_000) { c.state.first { !it.open } }
        assertEquals(350.0, saved.sumOf { it.spend }, 0.001)
    }

    @Test
    fun `the same report again only updates what is there`() = open(csv()) { c ->
        val first = c.check()!!.plan!!.records.map(AdRecords::expense)
        val again = c.check(first)!!
        assertEquals(2, again.plan!!.updated)
        assertEquals(first.map { it.id }.toSet(), again.plan!!.records.map { it.id }.toSet())
        assertEquals(350.0, again.plan!!.records.sumOf { it.spend }, 0.001)
    }

    @Test
    fun `ads written by hand in the same month must be answered for first`() = open(csv()) { c ->
        val typed = listOf(StudioExpense(id = "x", title = "فيسبوك", category = ExpenseCategory.ADS.name, amount = 350.0, dateMillis = InventedStudios.millis("2026-12-10")))
        assertFalse(c.check(typed)!!.ready)
        c.setSameAds(true)
        val same = c.check(typed)!!
        assertTrue(same.ready)
        assertEquals(0.0, same.plan!!.records.sumOf { AdRecords.expense(it).amount }, 0.001)
        c.setSameAds(false)
        assertEquals(350.0, c.check(typed)!!.plan!!.records.sumOf { AdRecords.expense(it).amount }, 0.001)
    }

    @Test
    fun `another currency needs its rate`() = open(csv("USD")) { c ->
        assertTrue(c.check()!!.foreign)
        assertFalse(c.check()!!.ready)
        c.setRate("٥٠")
        assertTrue(c.check()!!.ready)
        assertEquals(17_500.0, c.check()!!.report.spend, 0.001)
    }

    @Test
    fun `a file that is not a report says so and saves nothing`() = open("a,b\n1,2") { c ->
        val check = c.check()
        assertTrue(c.state.value.error != null || check?.good == false)
        assertFalse(check?.ready ?: false)
    }

    @Test
    fun `a failed save keeps the report open`() = open(csv()) { c ->
        works = false
        c.confirm(c.check()!!.plan!!.records)
        withTimeout(10_000) { c.state.first { !it.busy } }
        assertNotNull(c.state.value.sheet)
        c.close()
        assertNull(c.state.value.sheet)
    }
}
