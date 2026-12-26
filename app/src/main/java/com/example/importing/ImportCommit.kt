package com.example.importing

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentRecord
import com.example.data.StudioRepository

data class BookingChange(val before: Booking, val after: Booking)

/** Exactly what will be written, once the person says yes. */
data class ImportCommit(val creates: List<Booking>, val updates: List<BookingChange>) {
    val size: Int get() = creates.size + updates.size

    companion object {
        /**
         * [actions] holds only the rows the person changed; the rest keep their default. An action a
         * row doesn't allow (saving a row with an error) is ignored.
         */
        fun build(
            plan: ImportPlan,
            actions: Map<String, RowAction>,
            takenReceipts: Collection<String>,
            sendToTeam: Boolean,
            markPendingSync: Boolean,
            nowMillis: Long,
            newReceipt: () -> String
        ): ImportCommit {
            val taken = takenReceipts.mapTo(HashSet()) { StudioRepository.normalizeReceiptKey(it) }
            val creates = ArrayList<Booking>()
            val updates = LinkedHashMap<String, BookingChange>()
            // Numbers written in the file come first, so a generated one can't take theirs.
            val chosen = plan.rows.map { row -> row to (actions[row.key]?.takeIf { it in row.allowed } ?: row.defaultAction) }
            val reserved = HashSet<String>()
            val owns = chosen.filter { (row, action) -> action == RowAction.ADD && row.booking != null }.associate { (row, _) ->
                val key = StudioRepository.normalizeReceiptKey(row.booking!!.receiptNumber)
                row.key to (key.isNotEmpty() && key !in taken && reserved.add(key))
            }
            taken += reserved
            for ((row, action) in chosen) {
                when (action) {
                    RowAction.SKIP -> Unit
                    RowAction.ADD -> {
                        val b = row.booking ?: continue
                        val receipt = if (owns[row.key] == true) b.receiptNumber else {
                            var candidate = newReceipt()
                            while (!taken.add(StudioRepository.normalizeReceiptKey(candidate))) candidate = newReceipt()
                            candidate
                        }
                        val sendTo = row.photographerEmail?.takeIf { sendToTeam && b.statusEnum().isEditable }
                        creates += b.copy(
                            receiptNumber = receipt,
                            paymentHistory = firstPayment(b, nowMillis),
                            assignedEmails = listOfNotNull(sendTo),
                            crewFees = if (sendTo != null && b.photographerFee > 0.0) mapOf(sendTo to b.photographerFee) else emptyMap(),
                            pendingSync = markPendingSync && b.totalAmount > 0.0,
                            syncedToSheet = false
                        )
                    }
                    RowAction.UPDATE -> {
                        val before = row.existing ?: continue
                        val after = row.updated ?: continue
                        updates[before.id] = BookingChange(
                            before,
                            after.copy(
                                status = if (after.statusEnum() == BookingStatus.PENDING && after.depositAmount > 0.0) BookingStatus.CONFIRMED.name else after.status,
                                pendingSync = markPendingSync && after.totalAmount > 0.0,
                                syncedToSheet = false
                            )
                        )
                    }
                }
            }
            return ImportCommit(creates, updates.values.toList())
        }

        /** The file doesn't say when the money came in; the latest it can be is the shoot, or today. */
        private fun firstPayment(b: Booking, nowMillis: Long): String {
            if (b.depositAmount <= 0.0) return ""
            val at = if (b.sessionDateMillis in 1 until nowMillis) b.sessionDateMillis else nowMillis
            return PaymentHistoryCodec.serialize(listOf(PaymentRecord(b.depositAmount, b.paymentMethod, at, "مدفوع قبل الاستيراد من Excel")))
        }
    }
}
