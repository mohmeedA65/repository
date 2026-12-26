package com.example.sync

import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.PaymentHistoryCodec
import com.example.data.StudioArabicSearch
import com.example.data.StudioDigits
import com.example.data.StudioPhoneUtils
import com.example.data.StudioRepository
import com.example.importing.ImportMoney
import com.example.importing.ImportText
import com.example.importing.valueOrNull
import java.util.Calendar
import kotlin.math.abs

/** The Google Sheet columns that can change an order. [key] is the column's name in the script's answer. */
enum class SheetField(val key: String, val label: ImportText) {
    CLIENT("clientName", ImportText("اسم العميل", "Client name")),
    PHONE("phone", ImportText("التليفون", "Phone")),
    OCCASION("occasion", ImportText("المناسبة", "Occasion")),
    DATE("eventDate", ImportText("تاريخ التصوير", "Shoot date")),
    LOCATION("location", ImportText("المكان", "Place")),
    TOTAL("totalAmount", ImportText("الإجمالي", "Total")),
    DEPOSIT("deposit", ImportText("العربون", "Deposit")),
    PHOTOGRAPHER("photographer", ImportText("المصور", "Photographer")),
    PRINT_COST("printCost", ImportText("تكلفة الطباعة", "Print cost")),
    PHOTO_FEE("photographerFee", ImportText("أجر المصور", "Photographer fee")),
    OFFER("offer", ImportText("العرض", "Package")),
    STATUS("status", ImportText("الحالة", "Status"))
}

/** One row as the sheet holds it: which cells really say something, and which couldn't be read. */
data class SheetBookingRow(
    val booking: Booking,
    /** The row's place in the sheet, counting the heading as row 1. */
    val rowNumber: Int,
    val hasOwnReceipt: Boolean,
    /** Cells with a value the app understood. Only these may change an order. */
    val provided: Set<SheetField>,
    val unreadable: Map<SheetField, ImportText> = emptyMap(),
    /** The cells' own text, to tell a new mistake from something the app itself wrote there. */
    val raw: Map<SheetField, String> = emptyMap(),
    /** The number older versions gave a row without a receipt; it changed whenever the sheet was sorted. */
    val legacyReceipt: String = ""
)

/** Something in the sheet the person has to look at. */
data class SheetIssue(val rowNumber: Int, val clientName: String, val text: ImportText)

data class SheetOrderUpdate(
    val before: Booking,
    val after: Booking,
    val fields: Set<SheetField>,
    /** The app has something newer than the sheet: nothing changes here, but the order goes up again. */
    val sendAgain: Boolean = false
)

data class SheetMergePlan(
    val creates: List<Booking>,
    val updates: List<SheetOrderUpdate>,
    val issues: List<SheetIssue>
)

/**
 * Decides what a pull from Google Sheets may change. The sheet can add to or correct an order, but an
 * empty or unreadable cell, or a sheet that is behind the app, never removes what the app knows.
 */
object SheetMergePlanner {
    /** How the numbers the app gives to rows without a receipt begin. */
    private const val GENERATED = "SH-"
    private val NEEDED_FOR_NEW = setOf(SheetField.DATE, SheetField.TOTAL, SheetField.DEPOSIT)

    /**
     * @param seen the app's orders from before the sheet was read
     * @param fresh the server's orders from after it; an order that differs between the two was edited
     *   while the sheet was on its way, so it waits for the next sync
     */
    fun plan(
        rows: List<SheetBookingRow>,
        seen: List<Booking>,
        fresh: List<Booking>,
        deletedReceipts: Collection<String> = emptyList(),
        reopenedIds: Set<String> = emptySet()
    ): SheetMergePlan {
        val deleted = deletedReceipts.mapTo(HashSet()) { StudioRepository.normalizeReceiptKey(it) }.apply { remove("") }
        val seenById = seen.associateBy { it.id }
        val byReceipt = fresh.filter { it.receiptNumber.isNotBlank() }.groupBy { StudioRepository.normalizeReceiptKey(it.receiptNumber) }
        val byId = fresh.associateBy { it.id }
        val byPerson = fresh.filter { it.clientName.isNotBlank() }.groupBy { nameKey(it.clientName) }

        val creates = ArrayList<Booking>()
        val updates = ArrayList<SheetOrderUpdate>()
        val issues = ArrayList<SheetIssue>()
        val rowOfReceipt = HashMap<String, Int>()
        val rowOfOrder = HashMap<String, Int>()
        val matches = ArrayList<Pair<SheetBookingRow, Booking>>()
        val unmatched = ArrayList<SheetBookingRow>()

        fun report(row: SheetBookingRow, ar: String, en: String) {
            issues += SheetIssue(row.rowNumber, row.booking.clientName, ImportText(ar, en))
        }

        fun match(row: SheetBookingRow, order: Booking) {
            val earlier = rowOfOrder.putIfAbsent(order.id, row.rowNumber)
            if (earlier == null) {
                matches += row to order
            } else {
                report(row, "نفس أوردر الصف $earlier، فالصف ده ما اتاخدش", "This is the same order as row $earlier, so it was left out")
            }
        }

        // Rows with their own receipt go first, so a row without one can't take their order.
        for (row in rows.sortedBy { !it.hasOwnReceipt }) {
            val receipt = row.booking.receiptNumber
            val key = StudioRepository.normalizeReceiptKey(receipt)
            if (key.isBlank() || key in deleted) continue
            if (!row.hasOwnReceipt && StudioRepository.normalizeReceiptKey(row.legacyReceipt) in deleted) continue

            val earlier = rowOfReceipt.putIfAbsent(key, row.rowNumber)
            if (earlier != null) {
                if (row.hasOwnReceipt) {
                    report(row, "رقم الإيصال $receipt مكرر في الصف $earlier، واتاخد الصف $earlier بس", "Receipt $receipt is also in row $earlier; only row $earlier was used")
                } else {
                    report(row, "نفس بيانات الصف $earlier من غير رقم إيصال، واتاخد مرة واحدة", "Same details as row $earlier without a receipt number; taken once")
                }
                continue
            }

            val sameReceipt = byReceipt[key].orEmpty()
            if (sameReceipt.size > 1) {
                val one = sameReceipt.singleOrNull { samePersonAndDay(it, row.booking) }
                if (one != null) match(row, one)
                else report(row, "رقم الإيصال $receipt موجود على ${sameReceipt.size} أوردرات في التطبيق. غيّر رقم واحد منهم", "Receipt $receipt is on ${sameReceipt.size} orders in the app. Change one of them")
                continue
            }
            val direct = sameReceipt.singleOrNull() ?: byId[StudioRepository.deterministicSheetDocId(receipt)]
            if (direct != null) {
                match(row, direct)
                continue
            }
            if (row.hasOwnReceipt) {
                unmatched += row
                continue
            }

            // No receipt: the same client, day and phone is the same order, unless that one is another row's
            // and this row is for a different occasion.
            val alike = byPerson[nameKey(row.booking.clientName)].orEmpty()
                .filter { samePersonAndDay(it, row.booking) && samePhone(it, row.booking) }
                .filter { it.id !in rowOfOrder || nameKey(it.occasionType) == nameKey(row.booking.occasionType) }
            val found = alike.filter { it.receiptNumber.startsWith(GENERATED) }.minByOrNull { it.receiptNumber }
                ?: alike.singleOrNull()
                ?: byReceipt[StudioRepository.normalizeReceiptKey(row.legacyReceipt)].orEmpty()
                    .singleOrNull { nameKey(it.clientName) == nameKey(row.booking.clientName) }
            when {
                found != null -> match(row, found)
                alike.size > 1 -> report(row, "العميل ده ليه ${alike.size} أوردرات في نفس اليوم. اكتب رقم الإيصال في الشيت", "This client has ${alike.size} orders on that day. Write the receipt number in the sheet")
                else -> unmatched += row
            }
        }

        for (row in unmatched) {
            // A corrected date: everything else is still the same, and only one order fits.
            val moved = if (row.hasOwnReceipt) null else byPerson[nameKey(row.booking.clientName)].orEmpty()
                .filter { it.id !in rowOfOrder && it.receiptNumber.startsWith(GENERATED) && isSameButForDate(it, row.booking) }
                .singleOrNull()
            if (moved != null) {
                match(row, moved)
                continue
            }
            val blocked = NEEDED_FOR_NEW.any { it in row.unreadable }
            row.unreadable.forEach { (field, reason) ->
                issues += SheetIssue(row.rowNumber, row.booking.clientName, describe(field, reason, blocked))
            }
            if (!blocked) creates += row.booking.withUnreadablePhone(row)
        }

        for ((row, existing) in matches) {
            val status = existing.statusEnum()
            if (status == BookingStatus.CANCELLED) continue
            // Not in the sheet yet: the app's version is the newer one.
            if (existing.pendingSync || !existing.syncedToSheet) continue
            val known = seenById[existing.id] ?: continue
            if (!sameContent(known, existing)) continue

            val written = GoogleSheetsSyncClient.buildBookingFieldsMap(existing)
            fun isOwnText(field: SheetField) = field.key in written && row.raw[field].orEmpty().trim() == written[field.key].orEmpty().trim()
            row.unreadable.forEach { (field, reason) ->
                if (!isOwnText(field)) {
                    issues.add(SheetIssue(row.rowNumber, existing.clientName, describe(field, reason, wholeRow = false)))
                }
            }
            // What the app itself wrote is not a change, whatever shape it comes back in. The time travels in the
            // package column, so the date is always compared.
            val changed = row.provided.filterTo(HashSet()) { it == SheetField.DATE || !isOwnText(it) }
            val update = change(row, changed, existing, onlyDeposit = status == BookingStatus.COMPLETED, reopened = existing.id in reopenedIds) { field, value ->
                issues.add(
                    SheetIssue(
                        row.rowNumber, existing.clientName,
                        ImportText(
                            "${field.label.ar} صفر في الشيت و$value في التطبيق، وسيبنا رقم التطبيق",
                            "${field.label.en} is zero in the sheet and $value in the app; the app's number was kept"
                        )
                    )
                )
            }
            if (update != null) updates += update
        }
        return SheetMergePlan(creates, updates, issues.sortedBy { it.rowNumber })
    }

    private fun describe(field: SheetField, reason: ImportText, wholeRow: Boolean) = if (wholeRow) {
        ImportText("${field.label.ar}: ${reason.ar}. الأوردر ما اتضافش لحد ما يتصلح في الشيت", "${field.label.en}: ${reason.en}. The order waits until it is fixed in the sheet")
    } else {
        ImportText("${field.label.ar}: ${reason.ar}", "${field.label.en}: ${reason.en}")
    }

    /** Keeps a number nobody could read in the notes instead of losing it. */
    private fun Booking.withUnreadablePhone(row: SheetBookingRow): Booking {
        if (SheetField.PHONE !in row.unreadable) return this
        val text = row.raw[SheetField.PHONE].orEmpty().trim()
        return if (text.isEmpty()) this else copy(notes = listOf(notes, "التليفون في الشيت: $text").filter { it.isNotBlank() }.joinToString("\n"))
    }

    private fun change(
        row: SheetBookingRow,
        changed: Set<SheetField>,
        app: Booking,
        onlyDeposit: Boolean,
        reopened: Boolean,
        onZero: (SheetField, String) -> Unit
    ): SheetOrderUpdate? {
        val sheet = row.booking
        var after = app
        val fields = LinkedHashSet<SheetField>()
        fun has(field: SheetField) = field in changed
        fun set(field: SheetField, next: Booking) {
            if (next != after) {
                after = next
                fields += field
            }
        }

        fun amount(field: SheetField, inSheet: Double, inApp: Double): Double? = when {
            !has(field) || abs(inSheet - inApp) <= 0.01 -> null
            inSheet <= 0.0 -> null.also { onZero(field, GoogleSheetsSyncClient.formatNumericString(inApp)) }
            else -> inSheet
        }

        if (!onlyDeposit) {
            if (has(SheetField.CLIENT) && sheet.clientName.trim() != app.clientName.trim()) set(SheetField.CLIENT, after.copy(clientName = sheet.clientName.trim()))
            if (has(SheetField.PHONE)) phones(sheet, app)?.let { (one, two) -> set(SheetField.PHONE, after.copy(clientPhone = one, clientPhone2 = two)) }
            if (has(SheetField.OCCASION)) {
                val occasion = sheet.occasionType.trim()
                // An order without an occasion shows its package in the sheet's occasion column.
                val isOwnPackage = app.occasionType.isBlank() && occasion == app.packageName.trim()
                if (occasion != app.occasionType.trim() && !isOwnPackage) set(SheetField.OCCASION, after.copy(occasionType = occasion))
            }
            if (has(SheetField.DATE) && sheet.sessionDateMillis > 0L) {
                val sameDay = sameDay(app.sessionDateMillis, sheet.sessionDateMillis)
                val newTime = sheet.hasExplicitTime && (!app.hasExplicitTime || abs(sheet.sessionDateMillis - app.sessionDateMillis) >= 60_000L)
                if (!sameDay || newTime) set(SheetField.DATE, after.copy(sessionDateMillis = movedTo(app, sheet, sameDay), hasExplicitTime = sheet.hasExplicitTime || app.hasExplicitTime))
            }
            if (has(SheetField.LOCATION) && sheet.location.trim() != app.location.trim()) {
                set(SheetField.LOCATION, after.copy(location = sheet.location.trim(), venueLat = null, venueLng = null))
            }
            if (has(SheetField.PHOTOGRAPHER) && sheet.photographerName.trim() != app.photographerName.trim()) set(SheetField.PHOTOGRAPHER, after.copy(photographerName = sheet.photographerName.trim()))
            if (has(SheetField.OFFER)) {
                val packageName = GoogleSheetsSyncClient.extractPackageNameFromOffer(sheet.packageName, app.packageName).ifBlank { app.packageName }.take(120)
                if (packageName != app.packageName) set(SheetField.OFFER, after.copy(packageName = packageName))
                if (sheet.extrasSummary.isNotBlank() && sheet.extrasSummary != app.extrasSummary) {
                    set(SheetField.OFFER, after.copy(extrasSummary = sheet.extrasSummary, extrasTotal = sheet.extrasTotal))
                }
            }
            // For a new order a missing total is worked out from the deposit and the rest; here only its own cell counts.
            val total = ImportMoney.parse(row.raw[SheetField.TOTAL]).valueOrNull() ?: sheet.totalAmount
            amount(SheetField.TOTAL, total, app.totalAmount)?.let { set(SheetField.TOTAL, after.copy(totalAmount = it)) }
            amount(SheetField.PRINT_COST, sheet.printCost, app.printCost)?.let { set(SheetField.PRINT_COST, after.copy(printCost = it)) }
            // The sheet knows one number for the whole team, so it never replaces fees set per member.
            if (app.crewFees.values.none { it > 0.0 }) {
                amount(SheetField.PHOTO_FEE, sheet.photographerFee, app.photographerFee)?.let { set(SheetField.PHOTO_FEE, after.copy(photographerFee = it)) }
            }
            val ended = sheet.statusEnum().takeIf { it == BookingStatus.CANCELLED || (it == BookingStatus.COMPLETED && !reopened) }
            if (has(SheetField.STATUS) && ended != null) set(SheetField.STATUS, after.copy(status = ended.name))
        }

        amount(SheetField.DEPOSIT, sheet.depositAmount, app.depositAmount)?.let { deposit ->
            if (isMissingLatestPayments(app, deposit)) {
                return SheetOrderUpdate(app, app, emptySet(), sendAgain = true)
            }
            set(
                SheetField.DEPOSIT,
                after.copy(
                    depositAmount = deposit,
                    paymentHistory = PaymentHistoryCodec.reconcileForDepositChange(
                        existingHistoryRaw = app.paymentHistory,
                        previousDeposit = app.depositAmount,
                        newDeposit = deposit,
                        paymentMethod = app.paymentMethod,
                        totalAmount = if (onlyDeposit) app.totalAmount else maxOf(after.totalAmount, app.totalAmount)
                    )
                )
            )
            // The same as a payment written in the app: money in means the order is confirmed.
            if (after.statusEnum() == BookingStatus.PENDING) set(SheetField.STATUS, after.copy(status = BookingStatus.CONFIRMED.name))
        }
        return if (fields.isEmpty()) null else SheetOrderUpdate(app, after, fields)
    }

    /** The sheet's lower deposit is exactly what the app had before its last payments: the sheet is behind. */
    private fun isMissingLatestPayments(app: Booking, sheetDeposit: Double): Boolean {
        if (sheetDeposit >= app.depositAmount) return false
        val payments = PaymentHistoryCodec.parse(app.paymentHistory).sortedBy { it.dateMillis }
        if (payments.size < 2 || abs(payments.sumOf { it.amount } - app.depositAmount) > 0.01) return false
        var left = app.depositAmount
        for (payment in payments.asReversed().dropLast(1)) {
            left -= payment.amount
            if (abs(left - sheetDeposit) <= 0.01) return true
        }
        return false
    }

    /** Null when the app already has every number in the sheet; a second number is never dropped. */
    private fun phones(sheet: Booking, app: Booking): Pair<String, String>? {
        val inSheet = StudioPhoneUtils.extractPhones(sheet.clientPhone, sheet.clientPhone2)
        val inApp = StudioPhoneUtils.extractPhones(app.clientPhone, app.clientPhone2)
        val appKeys = inApp.map { StudioPhoneUtils.comparisonKey(it) }
        val added = inSheet.filter { StudioPhoneUtils.comparisonKey(it) !in appKeys }
        return when {
            added.isEmpty() -> null
            inSheet.size >= 2 -> inSheet[0] to inSheet[1]
            else -> added.first() to app.clientPhone2.takeIf { StudioPhoneUtils.comparisonKey(it) != StudioPhoneUtils.comparisonKey(added.first()) }.orEmpty()
        }
    }

    /** A new day keeps the hour the app knows unless the sheet has its own. */
    private fun movedTo(app: Booking, sheet: Booking, sameDay: Boolean): Long {
        if (sheet.hasExplicitTime || !app.hasExplicitTime) return sheet.sessionDateMillis
        if (sameDay) return app.sessionDateMillis
        val old = Calendar.getInstance().apply { timeInMillis = app.sessionDateMillis }
        return Calendar.getInstance().apply {
            timeInMillis = sheet.sessionDateMillis
            set(Calendar.HOUR_OF_DAY, old.get(Calendar.HOUR_OF_DAY))
            set(Calendar.MINUTE, old.get(Calendar.MINUTE))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /** Everything the sheet can touch, so an edit made during the sync is noticed. */
    fun sameContent(a: Booking, b: Booking): Boolean =
        a.receiptNumber == b.receiptNumber && a.clientName == b.clientName && a.clientPhone == b.clientPhone &&
            a.clientPhone2 == b.clientPhone2 && a.occasionType == b.occasionType && a.packageName == b.packageName &&
            a.sessionDateMillis == b.sessionDateMillis && a.hasExplicitTime == b.hasExplicitTime && a.location == b.location &&
            a.totalAmount == b.totalAmount && a.depositAmount == b.depositAmount && a.extrasSummary == b.extrasSummary &&
            a.extrasTotal == b.extrasTotal && a.photographerName == b.photographerName && a.printCost == b.printCost &&
            a.photographerFee == b.photographerFee && a.crewFees == b.crewFees && a.paymentHistory == b.paymentHistory &&
            a.statusEnum() == b.statusEnum()

    private fun nameKey(name: String) = StudioArabicSearch.normalize(StudioDigits.normalizeToLatin(name)).trim()

    private fun samePersonAndDay(a: Booking, b: Booking) =
        nameKey(a.clientName) == nameKey(b.clientName) && sameDay(a.sessionDateMillis, b.sessionDateMillis)

    private fun isSameButForDate(a: Booking, b: Booking) =
        b.clientPhone.isNotBlank() && samePhone(a, b) && nameKey(a.occasionType) == nameKey(b.occasionType) &&
            abs(a.totalAmount - b.totalAmount) <= 0.01

    private fun samePhone(a: Booking, b: Booking): Boolean {
        val first = StudioPhoneUtils.extractPhones(a.clientPhone, a.clientPhone2).mapTo(HashSet()) { StudioPhoneUtils.comparisonKey(it) }
        val second = StudioPhoneUtils.extractPhones(b.clientPhone, b.clientPhone2).map { StudioPhoneUtils.comparisonKey(it) }
        return if (first.isEmpty() || second.isEmpty()) first.isEmpty() && second.isEmpty() else second.any { it in first }
    }

    private fun sameDay(a: Long, b: Long): Boolean {
        if (a <= 0L || b <= 0L) return a == b
        val first = Calendar.getInstance().apply { timeInMillis = a }
        val second = Calendar.getInstance().apply { timeInMillis = b }
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR) && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR)
    }
}
