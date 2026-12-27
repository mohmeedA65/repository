package com.example

import com.example.data.Booking
import com.example.data.StudioProfile
import com.example.sync.GoogleSheetsSyncClient
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The sheet password stays out of links once the studio's script can take it inside the request. */
class SheetScriptTest {
    private val url = "https://script.google.com/macros/s/abc/exec"
    private val studio = StudioProfile(googleSheetsUrl = url, googleSheetsSecret = "pa\"ss")
    private val free = Booking(id = "b1", receiptNumber = "FS-1", clientName = "منى", totalAmount = 0.0)
    private val sent = mutableListOf<Request>()

    @Before
    fun forgetScripts() = GoogleSheetsSyncClient.newScripts.clear()

    private fun body(request: Request) = Buffer().also { request.body?.writeTo(it) }.readUtf8()

    private fun client(answer: (Request) -> String) = GoogleSheetsSyncClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            sent += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(answer(chain.request()).toResponseBody("text/plain".toMediaType())).build()
        }.build()
    )

    private fun newScript(request: Request) = body(request).let {
        when {
            "\"hello\"" in it -> """{"api":2}"""
            "\"all\"" in it -> """{"api":2,"nextReceiptId":5,"bookings":[{"receiptId":"FS-1","clientName":"منى","totalAmount":0,"deposit":0}]}"""
            "\"delete\"" in it -> "Deleted"
            else -> "Success"
        }
    }

    @Test
    fun `the newer script gets the password inside the request and keeps a zero order`() = runBlocking {
        val client = client(::newScript)
        assertTrue(client.syncBooking(url, free, studio).success)
        assertEquals(1, client.fetchAllBookings(url, "u", studio.googleSheetsSecret).rowCount)
        assertTrue(client.deleteBooking(url, "FS-1", profile = studio).success)
        assertEquals("asked once", 4, sent.size)
        sent.forEach {
            assertEquals(url, it.url.toString())
            assertEquals("POST", it.method)
            assertTrue(body(it), body(it).endsWith(",\"token\":\"pa\\\"ss\"}"))
        }
    }

    @Test
    fun `the older script works as before and never sees a zero order`() = runBlocking {
        val client = client { if (it.method == "GET") """{"nextReceiptId":5,"bookings":[]}""" else "Error: Missing Data" }
        assertFalse(client.syncBooking(url, free, studio).success)
        assertEquals("only the question went out", 1, sent.size)
        assertTrue(client.fetchAllBookings(url, "u", "pass").success)
        assertEquals("pass", sent.last().url.queryParameter("token"))
    }

    @Test
    fun `a wrong password or a web page never puts the password in a link`() = runBlocking {
        val wrong = client { if ("\"hello\"" in body(it)) """{"api":2}""" else "Error: Unauthorized" }
        assertFalse(wrong.fetchAllBookings(url, "u", "wrong").success)
        assertFalse(wrong.syncBooking(url, free.copy(totalAmount = 5.0), studio).success)
        GoogleSheetsSyncClient.newScripts.clear()
        val page = client { "<html>Sign in</html>" }
        assertFalse(page.fetchAllBookings(url, "u", "pass").success)
        assertTrue(GoogleSheetsSyncClient.newScripts.isEmpty())
        assertTrue(sent.all { it.url.toString() == url && it.header("X-Studio-Token") == null })
    }

    @Test
    fun `no internet never puts the password in a link`() = runBlocking {
        val client = client { throw IOException("offline") }
        assertFalse(client.fetchAllBookings(url, "u", "pass").success)
        assertFalse(client.syncBooking(url, free.copy(totalAmount = 5.0), studio).success)
        assertTrue(sent.all { it.url.toString() == url })
    }
}
