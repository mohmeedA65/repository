package com.example

import com.example.data.OrderTextMemory
import com.example.data.OrderTextReader
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale

/** The same cases as the iPhone version, so both sort a message the same way. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OrderTextReaderTest {
    private val fixture = JSONObject(
        javaClass.classLoader!!.getResourceAsStream("order_text_cases.json")!!.bufferedReader(Charsets.UTF_8).readText()
    )
    private val now = fixture.getJSONArray("today").let { t ->
        Calendar.getInstance().apply { clear(); set(t.getInt(0), t.getInt(1) - 1, t.getInt(2), 10, 0) }
    }

    private fun JSONArray?.strings() = if (this == null) emptyList() else List(length()) { getString(it) }
    private fun JSONArray?.numbers() = if (this == null) emptyList() else List(length()) { getDouble(it) }
    private fun JSONObject.amount(key: String) = if (has(key)) getDouble(key) else null

    @Test
    fun `every case is sorted as expected`() {
        val cases = fixture.getJSONArray("cases")
        assertTrue(cases.length() > 20)
        val wrong = StringBuilder()
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val prices = c.optJSONArray("packagePrices").numbers()
            val memory = OrderTextMemory(
                packages = c.optJSONArray("packages").strings().mapIndexed { n, name -> name to (prices.getOrNull(n) ?: 0.0) },
                places = c.optJSONArray("places").strings(),
                clientNames = c.optJSONArray("clientNames").strings(),
                prices = c.optJSONArray("orderPrices").numbers()
            )
            val r = OrderTextReader.read(c.getString("text"), memory, now)
            val expected = listOf(
                c.optString("name"), c.optJSONArray("phones").strings(), c.optString("date"), c.optString("time"), c.optString("package"),
                c.optBoolean("saved"), c.optString("occasion"), c.optString("location"), c.amount("total"), c.amount("deposit"),
                c.amount("remaining"), c.optString("payment"), c.optJSONArray("notes").strings(), c.optJSONArray("warnings").strings()
            )
            val actual = listOf(
                r.clientName, r.phones, if (r.hasDate) "%04d-%02d-%02d".format(Locale.US, r.year, r.month, r.day) else "",
                if (r.hour != null) "%02d:%02d".format(Locale.US, r.hour, r.minute) else "", r.packageName,
                r.packageIsSaved, r.occasion, r.location, r.total, r.deposit, r.remaining, r.payment?.name.orEmpty(), r.notes, r.warnings.map { it.name }
            )
            if (expected != actual) wrong.append("\n${c.getString("title")}\n  expected $expected\n  actual   $actual")
        }
        assertEquals("", wrong.toString())
    }

    @Test
    fun `nothing in, nothing out`() = assertTrue(OrderTextReader.read("  \n ", now = now).isEmpty)
}
