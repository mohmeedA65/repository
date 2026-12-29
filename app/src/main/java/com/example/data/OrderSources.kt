package com.example.data

import androidx.compose.runtime.Immutable
import com.example.ui.i18n.AppLanguage

/** Where the client of an order came from. Without it nobody can say what an ad really brought. */
enum class SourceKind(val arabicLabel: String, val englishLabel: String) {
    AD("إعلان", "An ad"),
    REFERRAL("ترشيح من حد", "A friend told them"),
    RETURNING("عميل قديم", "Came before"),
    PAGE("الصفحة من غير إعلان", "Our page"),
    OTHER("طريقة تانية", "Another way");

    fun label(language: AppLanguage): String = if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String?): SourceKind? = entries.find { it.name == raw }
    }
}

/** Kept in users/{owner}/order_sources/{bookingId}. Same record as orderSources.ts on the iPhone. */
@Immutable
data class OrderSource(
    val bookingId: String,
    val kind: SourceKind,
    /** The campaign's name as the ads report writes it; empty when only "from an ad" is known. */
    val campaign: String = "",
    val updatedAtMillis: Long = 0L
)

/** An answer this phone still has to send. No kind takes the answer away. */
@Immutable
data class WaitingSource(val bookingId: String, val kind: SourceKind?, val campaign: String, val updatedAtMillis: Long)

object OrderSources {
    const val MAX_CAMPAIGN = 160

    fun read(bookingId: String, kind: String?, campaign: String?, updatedAtMillis: Long): OrderSource? {
        val known = SourceKind.fromRaw(kind) ?: return null
        val name = if (known == SourceKind.AD) campaign.orEmpty().trim().take(MAX_CAMPAIGN) else ""
        return OrderSource(bookingId, known, name, updatedAtMillis)
    }

    /** What the server has, with what this phone still has to send laid over it. */
    fun merge(server: List<OrderSource>, waiting: List<WaitingSource>): List<OrderSource> {
        val all = server.associateByTo(LinkedHashMap()) { it.bookingId }
        for (w in waiting) {
            if (w.kind == null) all.remove(w.bookingId) else all[w.bookingId] = OrderSource(w.bookingId, w.kind, w.campaign, w.updatedAtMillis)
        }
        return all.values.toList()
    }

    /** Waiting answers that are still news: another phone may have written a later one. */
    fun stillWaiting(server: List<OrderSource>, waiting: List<WaitingSource>): List<WaitingSource> {
        val written = server.associate { it.bookingId to it.updatedAtMillis }
        return waiting.filter { (written[it.bookingId] ?: 0L) <= it.updatedAtMillis }
    }
}
