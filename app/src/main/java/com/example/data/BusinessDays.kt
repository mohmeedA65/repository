package com.example.data

import androidx.compose.runtime.Immutable
import java.util.Calendar
import java.util.TimeZone

/** Both days included. */
@Immutable
data class DayRange(val from: Int, val to: Int) {
    val isAll: Boolean get() = this == BusinessDays.ALL

    /** A day nobody recorded belongs only to the whole history. */
    operator fun contains(day: Int?): Boolean = if (day == null) isAll else day in from..to
}

/** Days as plain numbers on the phone's own calendar, so a period can be compared without hours or time zones. */
object BusinessDays {
    private const val DAY = 86_400_000L
    val ALL = DayRange(-1_000_000, 1_000_000)

    /** Days since 1 January 1970. */
    fun dayOf(millis: Long): Int = (millis + TimeZone.getDefault().getOffset(millis)).floorDiv(DAY).toInt()

    /** Noon of that day, for showing its date. */
    fun noonOf(day: Int): Long {
        val month = monthOfDay(day)
        return Calendar.getInstance().apply {
            clear()
            set(month.floorDiv(12), month.mod(12), day - firstDayOf(month) + 1, 12, 0, 0)
        }.timeInMillis
    }

    /** 0 is Sunday. */
    fun weekdayOf(day: Int): Int = (day + 4).mod(7)

    /** year * 12 + month, January is 0. */
    fun monthOfDay(day: Int): Int {
        // Years counted from 1 March, so the leap day is the last day of a year.
        val shifted = day + 719_468
        val era = shifted.floorDiv(146_097)
        val dayOfEra = shifted.mod(146_097)
        val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
        val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
        val monthFromMarch = (5 * dayOfYear + 2) / 153
        return (era * 400 + yearOfEra) * 12 + monthFromMarch + 2
    }

    fun firstDayOf(month: Int): Int {
        val fromMarch = month - 2
        val year = fromMarch.floorDiv(12)
        val yearOfEra = year.mod(400)
        val dayOfYear = (153 * fromMarch.mod(12) + 2) / 5
        return year.floorDiv(400) * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
    }

    fun daysInMonth(month: Int): Int = firstDayOf(month + 1) - firstDayOf(month)
    fun dayOfMonth(day: Int): Int = day - firstDayOf(monthOfDay(day)) + 1

    fun monthRange(month: Int, count: Int = 1): DayRange = DayRange(firstDayOf(month), firstDayOf(month + count) - 1)

    /** The last [days] days with today, or the same stretch ending [before] days ago. */
    fun lastDays(today: Int, days: Int, before: Int = 0): DayRange = DayRange(today - before - days + 1, today - before)
}
