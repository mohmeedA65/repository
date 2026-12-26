package com.example.data

import android.content.Context
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A payment recorded on this phone that the cloud has not confirmed. [atMillis] also tells it apart from any other. */
data class PendingPayment(
    val path: String,
    val signedInUid: String,
    val clientName: String,
    val amount: Double,
    /** Blank keeps the order's own method. */
    val method: String,
    val note: String,
    val atMillis: Long,
    val markPendingSync: Boolean,
    /** The cloud will never take it (the order is gone or cancelled); kept until the person is told. */
    val refused: Boolean = false
)

/** What [StudioRepository.recordPaymentAtomic] did: [waitingForInternet] when the payment is only on this phone so far. */
data class RecordedPayment(val booking: Booking, val waitingForInternet: Boolean)

/** The order with [payment] added, or null when it is already in there. */
fun Booking.withPayment(payment: PendingPayment): Booking? {
    if (PaymentHistoryCodec.parse(paymentHistory).any { it.dateMillis == payment.atMillis }) return null
    val mutation = PaymentHistoryCodec.applyPaymentDelta(
        currentDeposit = depositAmount,
        totalAmount = totalAmount,
        currentStatus = statusEnum(),
        currentPaymentMethod = paymentMethod,
        currentHistory = paymentHistory,
        createdAtMillis = createdAt?.toDate()?.time ?: 0L,
        sessionDateMillis = sessionDateMillis,
        addedAmount = payment.amount,
        paymentMethod = payment.method.takeIf { it.isNotBlank() }?.let(PaymentMethod::fromRaw),
        note = payment.note,
        nowMillis = payment.atMillis
    )
    return copy(
        depositAmount = mutation.newDepositAmount,
        paymentMethod = mutation.effectiveMethod.name,
        paymentHistory = mutation.updatedHistory,
        status = mutation.newStatus.name,
        pendingSync = payment.markPendingSync,
        syncedToSheet = false
    )
}

/**
 * Payments wait here, on the phone's storage, until the cloud confirms them. Each is then added to
 * the order as the cloud has it at that moment, once only, so two phones without internet can both
 * record a payment, and a slow connection can neither lose one nor record it twice.
 */
object PendingPayments {
    private const val PREFS = "farouk_pending_payments"
    private const val KEY = "payments"
    private const val WORK = "farouk_send_pending_payments"

    private var appContext: Context? = null
    private val _all = MutableStateFlow<List<PendingPayment>>(emptyList())
    val all: StateFlow<List<PendingPayment>> = _all.asStateFlow()

    fun load(context: Context) {
        appContext = context.applicationContext
        _all.value = decode(prefs()?.getString(KEY, null).orEmpty())
    }

    /** Stored before anything is sent, so closing the app in the middle loses nothing. */
    fun add(payment: PendingPayment): PendingPayment {
        var added = payment
        change { list ->
            while (list.any { it.atMillis == added.atMillis }) added = added.copy(atMillis = added.atMillis + 1)
            list + added
        }
        sendWhenOnline()
        return added
    }

    fun restore(payments: List<PendingPayment>) {
        if (payments.isEmpty()) return
        change { list -> list + payments.filter { p -> list.none { it.atMillis == p.atMillis } } }
        sendWhenOnline()
    }

    fun remove(payment: PendingPayment) = change { list -> list.filterNot { it.atMillis == payment.atMillis } }

    fun refuse(payment: PendingPayment) =
        change { list -> list.map { if (it.atMillis == payment.atMillis) it.copy(refused = true) else it } }

    /** Only for the account that recorded them: another one on the same phone must not see the client's name or amount. */
    fun refusedFor(signedInUid: String, payments: List<PendingPayment> = _all.value): List<PendingPayment> =
        payments.filter { it.refused && it.signedInUid == signedInUid }

    fun waiting(path: String): List<PendingPayment> = _all.value.filter { it.path == path && !it.refused }

    /** Hands over the payments waiting for one order, for a write that already contains them. */
    fun take(path: String): List<PendingPayment> = waiting(path).onEach(::remove)

    /** The orders as the person should see them, with what they recorded and the cloud does not show yet. */
    fun addTo(bookings: List<Booking>, bookingsPath: String, payments: List<PendingPayment>): List<Booking> {
        val byPath = payments.filterNot { it.refused }.groupBy { it.path }
        if (byPath.isEmpty()) return bookings
        return bookings.map { booking ->
            byPath["$bookingsPath/${booking.id}"].orEmpty().fold(booking) { shown, payment ->
                if (shown.statusEnum() == BookingStatus.CANCELLED) shown else shown.withPayment(payment) ?: shown
            }
        }
    }

    fun encode(payments: List<PendingPayment>): String = JSONArray().apply {
        payments.forEach { p ->
            put(
                JSONObject()
                    .put("path", p.path).put("uid", p.signedInUid).put("name", p.clientName)
                    .put("amount", p.amount).put("method", p.method).put("note", p.note)
                    .put("at", p.atMillis).put("sheet", p.markPendingSync).put("refused", p.refused)
            )
        }
    }.toString()

    fun decode(raw: String): List<PendingPayment> {
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            PendingPayment(
                path = o.optString("path"),
                signedInUid = o.optString("uid"),
                clientName = o.optString("name"),
                amount = o.optDouble("amount", 0.0),
                method = o.optString("method"),
                note = o.optString("note"),
                atMillis = o.optLong("at"),
                markPendingSync = o.optBoolean("sheet"),
                refused = o.optBoolean("refused")
            ).takeIf { it.path.isNotBlank() && it.amount > 0.0 && it.atMillis > 0L }
        }
    }

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    private fun change(edit: (List<PendingPayment>) -> List<PendingPayment>) {
        val next = edit(_all.value)
        // Money: on the disk before it is shown as recorded.
        prefs()?.edit(commit = true) { putString(KEY, encode(next)) }
        _all.value = next
    }

    fun sendWhenOnline() {
        val context = appContext ?: return
        val request = OneTimeWorkRequestBuilder<PendingPaymentsWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(10, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        runCatching { WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request) }
    }
}

/** Sends the waiting payments once the internet is back, even if the app is closed. */
class PendingPaymentsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        AppLocalization.load(applicationContext)
        return if (StudioRepository(applicationContext).sendPendingPayments()) Result.success() else Result.retry()
    }
}
