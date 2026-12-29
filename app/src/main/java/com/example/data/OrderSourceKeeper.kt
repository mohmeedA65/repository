package com.example.data

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** What the database last said about where clients came from. */
data class StoredSources(
    val list: List<OrderSource> = emptyList(),
    /** false while only this phone's own copy is known. */
    val fromServer: Boolean = false,
    /** The database's rules do not take these answers (yet). */
    val refused: Boolean = false
)

@Immutable
data class ClientSources(
    val list: List<OrderSource> = emptyList(),
    /** false: the answers stay on this phone until the database takes them. */
    val shared: Boolean = true
) {
    fun of(bookingId: String): OrderSource? = list.find { it.bookingId == bookingId }
}

enum class SendResult { SAVED, REFUSED, FAILED }

/** Where answers wait until the database has them. */
interface WaitingSources {
    fun load(): List<WaitingSource>
    fun save(list: List<WaitingSource>)
}

/** Where the client of each order came from. An answer is kept on this phone until the database has it. */
class OrderSourceKeeper(
    private val scope: CoroutineScope,
    server: Flow<StoredSources>,
    private val store: WaitingSources,
    private val send: suspend (WaitingSource) -> SendResult,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val stored = MutableStateFlow(StoredSources())
    private val waiting = MutableStateFlow(store.load())

    val sources: StateFlow<ClientSources> = combine(stored, waiting, ::shown)
        .stateIn(scope, SharingStarted.Eagerly, shown(stored.value, waiting.value))

    init {
        scope.launch { server.collect { stored.value = it } }
        // One at a time, and only once the server itself has answered.
        scope.launch {
            combine(stored, waiting) { now, list -> now to list }.collect { (now, list) ->
                if (now.fromServer && !now.refused && list.isNotEmpty()) sendNext(now.list, list)
            }
        }
    }

    private fun shown(now: StoredSources, list: List<WaitingSource>) = ClientSources(OrderSources.merge(now.list, list), !now.refused)

    private suspend fun sendNext(server: List<OrderSource>, list: List<WaitingSource>) {
        val news = OrderSources.stillWaiting(server, list)
        if (news.size < list.size) {
            keep { OrderSources.stillWaiting(server, it) }
            return
        }
        val next = news.first()
        when (send(next)) {
            SendResult.SAVED -> keep { all -> all.filterNot { it == next } }
            SendResult.REFUSED -> stored.update { it.copy(refused = true) }
            SendResult.FAILED -> Unit
        }
    }

    private fun keep(change: (List<WaitingSource>) -> List<WaitingSource>) {
        waiting.update(change)
        store.save(waiting.value)
    }

    /** No kind takes the answer away. */
    fun set(bookingId: String, kind: SourceKind?, campaign: String = "") {
        if (bookingId.isBlank()) return
        // Always later than the answer it replaces, even when this phone's clock is behind.
        val before = stored.value.list.find { it.bookingId == bookingId }?.updatedAtMillis ?: 0L
        val answer = WaitingSource(
            bookingId = bookingId,
            kind = kind,
            campaign = if (kind == SourceKind.AD) campaign.trim().take(OrderSources.MAX_CAMPAIGN) else "",
            updatedAtMillis = maxOf(clock(), before + 1)
        )
        keep { all -> all.filterNot { it.bookingId == bookingId } + answer }
    }
}

/** On the phone, apart for each studio this person works in. */
class WaitingSourcesOnPhone(context: Context, ownerUid: String) : WaitingSources {
    private val prefs = (context.applicationContext ?: context).getSharedPreferences("farouk_order_sources", Context.MODE_PRIVATE)
    private val key = "waiting_$ownerUid"

    override fun load(): List<WaitingSource> = runCatching {
        val all = JSONArray(prefs.getString(key, "[]"))
        (0 until all.length()).mapNotNull { i ->
            val o = all.getJSONObject(i)
            val id = o.optString("bookingId")
            if (id.isBlank()) null
            else WaitingSource(id, SourceKind.fromRaw(o.optString("kind")), o.optString("campaign"), o.optLong("updatedAtMillis"))
        }
    }.getOrDefault(emptyList())

    override fun save(list: List<WaitingSource>) {
        val all = JSONArray()
        list.forEach {
            all.put(JSONObject().put("bookingId", it.bookingId).put("kind", it.kind?.name.orEmpty()).put("campaign", it.campaign).put("updatedAtMillis", it.updatedAtMillis))
        }
        prefs.edit().putString(key, all.toString()).apply()
    }
}
