package com.example

import com.example.data.OrderSource
import com.example.data.OrderSourceKeeper
import com.example.data.SendResult
import com.example.data.SourceKind
import com.example.data.StoredSources
import com.example.data.WaitingSource
import com.example.data.WaitingSources
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An answer about where a client came from is never lost, and never overwrites a later one. */
@OptIn(ExperimentalCoroutinesApi::class)
class OrderSourceKeeperTest {
    private class Phone(var list: List<WaitingSource> = emptyList()) : WaitingSources {
        override fun load() = list
        override fun save(list: List<WaitingSource>) { this.list = list }
    }

    private val server = MutableStateFlow(StoredSources())
    private val phone = Phone()
    private val sent = mutableListOf<WaitingSource>()
    private var answer = SendResult.SAVED
    private var now = 1000L

    private fun TestScope.keeper() = OrderSourceKeeper(backgroundScope, server, phone, { sent += it; answer }, { now })

    @Test
    fun `an answer waits on the phone until the server has spoken, then is sent once`() = runTest(UnconfinedTestDispatcher()) {
        val keeper = keeper()
        keeper.set("o1", SourceKind.AD, " حملة العيد ")
        assertEquals("حملة العيد", keeper.sources.value.of("o1")?.campaign)
        assertEquals(1, phone.list.size)
        assertTrue(sent.isEmpty())

        server.value = StoredSources(fromServer = true)
        assertEquals(listOf("o1"), sent.map { it.bookingId })
        assertTrue(phone.list.isEmpty())
    }

    @Test
    fun `a database that refuses is asked once and the answer stays on the phone`() = runTest(UnconfinedTestDispatcher()) {
        answer = SendResult.REFUSED
        val keeper = keeper()
        server.value = StoredSources(fromServer = true)
        keeper.set("o1", SourceKind.REFERRAL)
        keeper.set("o2", SourceKind.PAGE)
        assertEquals(1, sent.size)
        assertFalse(keeper.sources.value.shared)
        assertEquals(SourceKind.REFERRAL, keeper.sources.value.of("o1")?.kind)
        assertEquals(listOf("o1", "o2"), phone.list.map { it.bookingId })
    }

    @Test
    fun `answers kept from the last time are sent after opening again`() = runTest(UnconfinedTestDispatcher()) {
        phone.list = listOf(WaitingSource("o1", SourceKind.OTHER, "", 500), WaitingSource("o2", SourceKind.PAGE, "", 600))
        keeper()
        server.value = StoredSources(fromServer = true)
        assertEquals(setOf("o1", "o2"), sent.map { it.bookingId }.toSet())
        assertTrue(phone.list.isEmpty())
    }

    @Test
    fun `an older waiting answer gives way to a later one from another phone`() = runTest(UnconfinedTestDispatcher()) {
        phone.list = listOf(WaitingSource("o1", SourceKind.OTHER, "", 500))
        val keeper = keeper()
        server.value = StoredSources(listOf(OrderSource("o1", SourceKind.RETURNING, "", 900)), fromServer = true)
        assertTrue(sent.isEmpty())
        assertTrue(phone.list.isEmpty())
        assertEquals(SourceKind.RETURNING, keeper.sources.value.of("o1")?.kind)
    }

    @Test
    fun `changing and taking away work even when this phone's clock is behind`() = runTest(UnconfinedTestDispatcher()) {
        server.value = StoredSources(listOf(OrderSource("o1", SourceKind.AD, "أ", 5000)), fromServer = true)
        answer = SendResult.FAILED
        val keeper = keeper()
        keeper.set("o1", SourceKind.PAGE, "أ")
        assertEquals(SourceKind.PAGE, keeper.sources.value.of("o1")?.kind)
        assertEquals("", keeper.sources.value.of("o1")?.campaign)
        keeper.set("o1", null)
        assertNull(keeper.sources.value.of("o1"))
        assertNull(sent.last().kind)
        assertTrue(sent.last().updatedAtMillis > 5000)
    }
}
