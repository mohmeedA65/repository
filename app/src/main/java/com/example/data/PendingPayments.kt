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
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * A payment recorded on this phone that the cloud has not confirmed, or a paid amount somebody typed over
 * in the editor ([seenDeposit] is set and [amount] is the new total paid).
 */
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
    val refused: Boolean = false,
    /** The same on every try, so the cloud takes the payment once only. */
    val id: String = "p_" + UUID.randomUUID().toString().replace("-", ""),
    /** What the person saw as paid when they typed a new amount; null for a payment. */
    val seenDeposit: Double? = null,
    /** Another phone changed the paid amount meanwhile, to this. Nobody guesses: it waits for the person to choose. */
    val cloudDeposit: Double? = null
) {
    val isCorrection: Boolean get() = seenDeposit != null
    val needsReview: Boolean get() = cloudDeposit != null
    val waits: Boolean get() = !refused && !needsReview
}

/** The paid amount on the order is neither what the person saw nor what they typed. */
class PaidAmountChangedException(val cloudDeposit: Double) : Exception("The paid amount changed on another phone")

private fun sameMoney(a: Double, b: Double) = kotlin.math.abs(a - b) < 0.005

/** What [StudioRepository.recordPaymentAtomic] did: [waitingForInternet] when the payment is only on this phone so far. */
data class RecordedPayment(val booking: Booking, val waitingForInternet: Boolean)

/**
 * The order with [payment] in it, or null when it already is.
 * @throws PaidAmountChangedException for a correction that no longer fits what the order says
 */
fun Booking.withPayment(payment: PendingPayment): Booking? {
    if (payment.seenDeposit != null) return withCorrection(payment, payment.seenDeposit)
    if (PaymentHistoryCodec.contains(paymentHistory, payment.id, payment.atMillis)) return null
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
        nowMillis = payment.atMillis,
        paymentId = payment.id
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

private fun Booking.withCorrection(payment: PendingPayment, seen: Double): Booking? {
    if (sameMoney(depositAmount, payment.amount)) return null
    if (!sameMoney(depositAmount, seen)) throw PaidAmountChangedException(depositAmount)
    require(statusEnum() != BookingStatus.CANCELLED) {
        AppLocalization.tr("لا يمكن تعديل المدفوع في حجز ملغي", "The paid amount of a cancelled booking cannot change")
    }
    return copy(
        depositAmount = payment.amount,
        paymentHistory = PaymentHistoryCodec.reconcileForDepositChange(
            existingHistoryRaw = paymentHistory,
            previousDeposit = depositAmount,
            newDeposit = payment.amount,
            paymentMethod = payment.method.ifBlank { paymentMethod },
            totalAmount = totalAmount,
            nowMillis = payment.atMillis
        ),
        status = if (statusEnum() == BookingStatus.PENDING && payment.amount > 0.0) BookingStatus.CONFIRMED.name else status,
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
            // A newly typed amount answers an open question about the same order.
            val kept = if (added.isCorrection) list.filterNot { it.path == added.path && it.needsReview } else list
            val last = kept.lastOrNull { it.path == added.path }
            if (added.isCorrection && last != null && last.isCorrection && last.waits && last.signedInUid == added.signedInUid) {
                // Typed twice without internet: one change, from what the cloud last had.
                added = added.copy(seenDeposit = last.seenDeposit)
                kept - last + added
            } else {
                kept + added
            }
        }
        sendWhenOnline()
        return added
    }

    fun restore(payments: List<PendingPayment>) {
        if (payments.isEmpty()) return
        change { list -> list + payments.filter { p -> list.none { it.id == p.id } } }
        sendWhenOnline()
    }

    fun remove(payment: PendingPayment) = change { list -> list.filterNot { it.id == payment.id } }

    fun refuse(payment: PendingPayment) =
        change { list -> list.map { if (it.id == payment.id) it.copy(refused = true) else it } }

    fun askAbout(payment: PendingPayment, cloudDeposit: Double) =
        change { list -> list.map { if (it.id == payment.id) it.copy(cloudDeposit = cloudDeposit) else it } }

    /** The amounts this account typed that another phone changed meanwhile. */
    fun toReview(signedInUid: String, payments: List<PendingPayment> = _all.value): List<PendingPayment> =
        payments.filter { it.needsReview && !it.refused && it.signedInUid == signedInUid }

    /** Only for the account that recorded them: another one on the same phone must not see the client's name or amount. */
    fun refusedFor(signedInUid: String, payments: List<PendingPayment> = _all.value): List<PendingPayment> =
        payments.filter { it.refused && it.signedInUid == signedInUid }

    fun waiting(path: String): List<PendingPayment> = _all.value.filter { it.path == path && it.waits }

    /** Hands over the payments waiting for one order, for a write that already contains them. */
    fun take(path: String): List<PendingPayment> = waiting(path).onEach(::remove)

    /** The orders as the person should see them, with what they recorded and the cloud does not show yet. */
    fun addTo(bookings: List<Booking>, bookingsPath: String, payments: List<PendingPayment>): List<Booking> {
        val byPath = payments.filter { it.waits }.groupBy { it.path }
        if (byPath.isEmpty()) return bookings
        return bookings.map { booking ->
            byPath["$bookingsPath/${booking.id}"].orEmpty().fold(booking) { shown, payment ->
                if (shown.statusEnum() == BookingStatus.CANCELLED) shown else try {
                    shown.withPayment(payment) ?: shown
                } catch (_: PaidAmountChangedException) {
                    shown
                }
            }
        }
    }

    fun encode(payments: List<PendingPayment>): String = JSONArray().apply {
        payments.forEach { p ->
            put(
                JSONObject()
                    .put("path", p.path).put("uid", p.signedInUid).put("name", p.clientName)
                    .put("amount", p.amount).put("method", p.method).put("note", p.note)
                    .put("at", p.atMillis).put("sheet", p.markPendingSync).put("refused", p.refused).put("id", p.id)
                    .putOpt("seen", p.seenDeposit).putOpt("cloud", p.cloudDeposit)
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
                refused = o.optBoolean("refused"),
                id = o.optString("id").ifBlank { "p_${o.optLong("at")}" },
                seenDeposit = if (o.has("seen")) o.optDouble("seen", 0.0) else null,
                cloudDeposit = if (o.has("cloud")) o.optDouble("cloud", 0.0) else null
            ).takeIf { it.path.isNotBlank() && (it.amount > 0.0 || it.isCorrection) && it.atMillis > 0L }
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
