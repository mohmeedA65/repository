package com.example

import com.example.data.AdBudgetKind
import com.example.data.AdRecord
import com.example.data.AdRecords
import com.example.data.AdSlot
import com.example.data.Booking
import com.example.data.Business
import com.example.data.BusinessDays
import com.example.data.BusinessInsights
import com.example.data.CrewAssignment
import com.example.data.DayRange
import com.example.data.OrderSource
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentRecord
import com.example.data.SourceKind
import com.example.data.StudioExpense
import com.example.importing.AdReportReader
import com.google.firebase.Timestamp
import java.lang.reflect.Modifier
import java.util.Calendar
import java.util.Date
import kotlin.math.abs
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

/** The invented studios of business_cases.json as the app's own records, and a way to compare results with them. */
internal object InventedStudios {
    fun text(file: String): String = javaClass.classLoader!!.getResourceAsStream(file)!!.use { it.readBytes().toString(Charsets.UTF_8) }
    val all: List<JSONObject> by lazy { JSONArray(text("business_cases.json")).objects() }

    fun JSONArray.items(): List<Any?> = (0 until length()).map { if (isNull(it)) null else get(it) }
    fun JSONArray.objects(): List<JSONObject> = items().map { it as JSONObject }
    private fun number(value: Any?): Double? = (value as Number?)?.toDouble()

    fun millis(text: String, hour: Int = 15): Long {
        if (text.isEmpty()) return 0L
        val p = text.split('-', 'T', ':').map { it.toInt() }
        return Calendar.getInstance().apply {
            clear()
            set(p[0], p[1] - 1, p[2], p.getOrNull(3) ?: hour, p.getOrNull(4) ?: 0, p.getOrNull(5) ?: 0)
        }.timeInMillis
    }

    fun month(text: String): Int = text.take(4).toInt() * 12 + text.substring(5, 7).toInt() - 1
    fun ym(month: Int): String = "${month / 12}-${(month % 12 + 1).toString().padStart(2, '0')}"
    fun iso(day: Int): String = AdReportReader.isoOf(day)
    fun span(r: DayRange): List<String> = listOf(iso(r.from), iso(r.to))
    fun range(value: Any?): DayRange =
        if (value !is JSONArray) BusinessDays.ALL else DayRange(AdReportReader.isoDay(value.getString(0)), AdReportReader.isoDay(value.getString(1)))

    private fun mask(text: String): Int = text.split(',').filter { it.isNotEmpty() }.fold(0) { all, part ->
        val ends = part.split('-').map { it.toInt() }
        all or AdRecords.daysMask(ends.first(), ends.last())
    }

    private fun slots(list: JSONArray): List<AdSlot> = list.items().map {
        val (at, spend, messages) = (it as JSONArray).items()
        AdSlot((at as Number).toInt(), number(spend)!!, number(messages))
    }

    fun record(o: JSONObject): AdRecord = AdRecord(
        id = o.getString("id"), campaign = o.getString("campaign"), month = month(o.getString("month")), spend = o.getDouble("spend"),
        messages = number(o.opt("messages").takeIf { it != JSONObject.NULL }),
        interested = number(o.opt("interested").takeIf { it != JSONObject.NULL }),
        budget = number(o.opt("budget").takeIf { it != JSONObject.NULL }),
        budgetKind = AdBudgetKind.entries.find { it.name == o.getString("budgetKind") },
        covered = mask(o.getString("covered")), days = slots(o.getJSONArray("days")), hours = slots(o.getJSONArray("hours")),
        hoursCovered = mask(o.getString("hoursCovered")), recordedByHand = o.getBoolean("recordedByHand")
    )

    fun bookings(studio: JSONObject): List<Booking> = studio.getJSONArray("orders").items().map { raw ->
        val o = (raw as JSONArray).items()
        val created = millis(o[2] as String)
        Booking(
            id = o[0] as String, clientName = "عميل ${o[0]}", sessionDateMillis = millis(o[1] as String), status = o[3] as String,
            createdAt = if (created > 0) Timestamp(Date(created)) else null,
            totalAmount = number(o[4])!!, depositAmount = number(o[5])!!, photographerFee = number(o[6])!!, printCost = number(o[7])!!,
            packageName = o[8] as String, occasionType = o[9] as String,
            paymentHistory = PaymentHistoryCodec.serialize((o[10] as JSONArray).items().map {
                val (at, amount, note) = (it as JSONArray).items()
                PaymentRecord(amount = number(amount)!!, dateMillis = millis(at as String), note = note as String)
            }),
            photographerPaid = o[12] as Boolean
        )
    }

    fun expenses(studio: JSONObject): List<StudioExpense> =
        studio.getJSONArray("expenses").objects().mapIndexed { i, e ->
            StudioExpense(id = "e$i", title = "x", category = e.getString("category"), amount = e.getDouble("amount"), dateMillis = millis(e.getString("date")))
        } + studio.getJSONArray("ads").objects().map { AdRecords.expense(record(it)) }

    /** The same studio with this order alone. */
    fun alone(studio: JSONObject, id: String): JSONObject = JSONObject(studio.toString())
        .put("orders", JSONArray(studio.getJSONArray("orders").items().filter { (it as JSONArray).getString(0) == id }))
        .put("assignments", JSONArray(studio.getJSONArray("assignments").objects().filter { it.getString("order") == id }))

    fun facts(studio: JSONObject): Business = BusinessInsights.facts(
        bookings = bookings(studio),
        expenses = expenses(studio),
        assignments = studio.getJSONArray("assignments").objects().map {
            CrewAssignment(bookingId = it.getString("order"), fee = it.getDouble("fee"), feePaid = it.getBoolean("paid"))
        },
        sources = studio.getJSONArray("orders").items().mapNotNull { raw ->
            val o = (raw as JSONArray).items()
            val source = o[11] as JSONArray? ?: return@mapNotNull null
            OrderSource(o[0] as String, SourceKind.valueOf(source.getString(0)), source.getString(1))
        },
        nowMillis = millis(studio.getString("today"))
    )

    // --- Comparing ---

    /** A result as plain maps, lists, numbers and names, like the file has it. */
    fun plain(value: Any?): Any? = when (value) {
        null, is String, is Boolean, is Number -> value
        is Enum<*> -> value.name
        is DayRange -> span(value)
        is List<*> -> value.map(::plain)
        is Map<*, *> -> value.entries.associate { it.key.toString() to plain(it.value) }
        else -> value.javaClass.declaredFields.filterNot { Modifier.isStatic(it.modifiers) || it.isSynthetic }.associate {
            it.isAccessible = true
            it.name to plain(it.get(value))
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun fields(value: Any?): Map<String, Any?> = plain(value) as Map<String, Any?>

    /** The first thing that differs, or null. Numbers may be a rounding step apart. */
    fun difference(actual: Any?, expected: Any?, at: String = ""): String? {
        val wanted = if (expected == JSONObject.NULL) null else expected
        val differs = "$at: $actual instead of $wanted"
        return when {
            wanted is Number && actual is Number ->
                differs.takeIf { abs(actual.toDouble() - wanted.toDouble()) > 1e-6 * max(1.0, abs(wanted.toDouble())) }
            wanted is JSONArray && actual is List<*> ->
                if (actual.size != wanted.length()) differs
                else actual.indices.firstNotNullOfOrNull { difference(actual[it], wanted.opt(it), "$at[$it]") }
            wanted is JSONObject && actual is Map<*, *> -> {
                val names = wanted.keys().asSequence().toSet()
                if (names != actual.keys) "$at: has ${actual.keys} instead of $names"
                else names.firstNotNullOfOrNull { difference(actual[it], wanted.opt(it), "$at.$it") }
            }
            // The file writes "not known" as an empty name.
            wanted == "" && actual == null -> null
            else -> differs.takeIf { actual != wanted }
        }
    }
}
