package com.example

import com.example.contacts.ContactAccountChoice
import com.example.contacts.ContactAccountPicker
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactAccountPickerTest {

    @Test
    fun `no Google account keeps the contact on the phone`() {
        assertEquals(ContactAccountChoice.DeviceOnly, ContactAccountPicker.pick(emptyList(), null, null))
    }

    @Test
    fun `a single Google account is used without asking`() {
        assertEquals(
            ContactAccountChoice.Google("studio@gmail.com"),
            ContactAccountPicker.pick(listOf("studio@gmail.com", "Studio@Gmail.com"), null, null)
        )
    }

    @Test
    fun `the phone default Google account wins over asking`() {
        assertEquals(
            ContactAccountChoice.Google("work@gmail.com"),
            ContactAccountPicker.pick(listOf("me@gmail.com", "work@gmail.com"), "WORK@gmail.com", null)
        )
    }

    @Test
    fun `the account picked before in the app wins, while it is still on the phone`() {
        val accounts = listOf("me@gmail.com", "work@gmail.com")
        assertEquals(ContactAccountChoice.Google("me@gmail.com"), ContactAccountPicker.pick(accounts, "work@gmail.com", "me@gmail.com"))
        assertEquals(
            ContactAccountChoice.AskUser(accounts),
            ContactAccountPicker.pick(accounts, null, "removed@gmail.com")
        )
    }
}
