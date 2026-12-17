package com.example

import com.example.contacts.ClientContactNaming
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ClientContactNamingTest {

    private val cairo = TimeZone.getTimeZone("Africa/Cairo")

    private fun millis(year: Int, month: Int, day: Int, hour: Int = 18): Long =
        Calendar.getInstance(cairo).apply {
            clear()
            set(year, month - 1, day, hour, 0)
        }.timeInMillis

    @Test
    fun name_isClientNameAndShootDateOnly() {
        assertEquals("أحمد علي - 20/10/2027", ClientContactNaming.displayName("أحمد علي", millis(2027, 10, 20), cairo))
        assertEquals("أحمد علي - 05/01/2028", ClientContactNaming.displayName("  أحمد   علي ", millis(2028, 1, 5), cairo))
    }

    @Test
    fun name_withoutDate_isJustTheName() {
        assertEquals("أحمد علي", ClientContactNaming.displayName("أحمد علي", 0L, cairo))
    }

    @Test
    fun lateEveningShoot_keepsItsLocalDate() {
        assertEquals("منى - 20/10/2027", ClientContactNaming.displayName("منى", millis(2027, 10, 20, hour = 23), cairo))
    }

    @Test
    fun phones_areLatinDigits_dedupedAndCapped() {
        assertEquals(listOf("01001234567"), ClientContactNaming.cleanPhones("٠١٠٠١٢٣٤٥٦٧", "01001234567"))
        assertEquals(listOf("01001234567", "+201112223334"), ClientContactNaming.cleanPhones("010 0123 4567", "+20 111 222 3334", "0122"))
        assertEquals(emptyList<String>(), ClientContactNaming.cleanPhones("", "12"))
    }

    @Test
    fun draft_neverCarriesMoney() {
        val draft = ClientContactNaming.draft(
            clientName = "أحمد علي",
            sessionDateMillis = millis(2027, 10, 20),
            phone1 = "01001234567",
            occasion = "زفاف",
            packageName = "باقة ذهبية",
            location = "قاعة الماسة"
        )
        assertEquals("زفاف • باقة ذهبية • قاعة الماسة", draft.note)
        assertFalse(draft.displayName.contains("ج.م"))
        assertFalse(draft.displayName.any { it == '$' })
    }
}
