package com.example.data

import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.ui.i18n.AppLocalization
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue

/** Why the paid amount of an order changed. */
enum class PaymentEntryKind(private val ar: String, private val en: String) {
    OPENING("عربون عند الحجز", "Deposit when booked"),
    PAYMENT("دفعة", "Payment"),
    CREW_CASH("كاش حصّله المصور", "Cash a photographer collected"),
    CORRECTION("تعديل باليد", "Corrected by hand"),
    SHEET("تعديل من الشيت", "Changed in the sheet"),
    IMPORT("تعديل من ملف Excel", "Changed by an Excel file");

    fun label(): String = AppLocalization.tr(ar, en)

    companion object {
        fun fromRaw(raw: String): PaymentEntryKind = entries.firstOrNull { it.name == raw } ?: PAYMENT
    }
}

/**
 * One change to what a client paid, kept for good in `users/{owner}/payments/{id}`. The rules let nobody
 * edit or delete it, so the order's own paid amount can always be explained.
 */
@Immutable
data class PaymentEntry(
    val id: String,
    val bookingId: String,
    val receiptNumber: String = "",
    val clientName: String = "",
    val kind: PaymentEntryKind = PaymentEntryKind.PAYMENT,
    /** Less than zero when a correction lowered the paid amount. */
    val amount: Double = 0.0,
    val before: Double = 0.0,
    val after: Double = 0.0,
    val method: String = PaymentMethod.CASH.name,
    val note: String = "",
    val atMillis: Long = 0L,
    val source: String = "",
    val device: String = "",
    val byEmail: String = ""
)

object PaymentLedger {
    const val COLLECTION = "payments"
    const val ANDROID = "ANDROID"

    fun entryFor(
        order: Booking,
        paid: Booking,
        id: String,
        kind: PaymentEntryKind,
        note: String,
        atMillis: Long
    ) = PaymentEntry(
        id = id,
        bookingId = order.id,
        receiptNumber = order.receiptNumber,
        clientName = order.clientName,
        kind = kind,
        amount = cents(paid.depositAmount - order.depositAmount),
        before = order.depositAmount,
        after = paid.depositAmount,
        method = PaymentMethod.fromRaw(paid.paymentMethod).name,
        note = note,
        atMillis = atMillis
    )

    fun fields(entry: PaymentEntry, signedInUid: String, email: String): Map<String, Any> = mapOf(
        "bookingId" to entry.bookingId,
        "receiptNumber" to entry.receiptNumber.trim().take(40),
        "clientName" to entry.clientName.trim().take(100),
        "kind" to entry.kind.name,
        "amount" to entry.amount,
        "before" to entry.before,
        "after" to entry.after,
        "method" to entry.method,
        "note" to entry.note.trim().take(200),
        "atMillis" to entry.atMillis,
        "source" to ANDROID,
        "device" to "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim().take(80),
        "byUid" to signedInUid,
        "byEmail" to email.trim().take(160),
        "createdAt" to FieldValue.serverTimestamp()
    )

    fun read(doc: DocumentSnapshot): PaymentEntry {
        fun text(key: String) = doc.get(key)?.toString().orEmpty()
        fun number(key: String) = (doc.get(key) as? Number)?.toDouble() ?: 0.0
        return PaymentEntry(
            id = doc.id,
            bookingId = text("bookingId"),
            receiptNumber = text("receiptNumber"),
            clientName = text("clientName"),
            kind = PaymentEntryKind.fromRaw(text("kind")),
            amount = number("amount"),
            before = number("before"),
            after = number("after"),
            method = PaymentMethod.fromRaw(text("method")).name,
            note = text("note"),
            atMillis = (doc.get("atMillis") as? Number)?.toLong() ?: 0L,
            source = text("source"),
            device = text("device"),
            byEmail = text("byEmail")
        )
    }

    private fun cents(value: Double) = kotlin.math.round(value * 100.0) / 100.0
}
