package com.example.data

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

const val DEFAULT_GOOGLE_SHEETS_URL = ""
const val DEFAULT_STUDIO_BRAND_TITLE = "Mohamed Farouk"
const val DEFAULT_STUDIO_BRAND_SUBTITLE = "Photography"
const val DEFAULT_STUDIO_PHONE_1 = "01113162053"
const val DEFAULT_STUDIO_PHONE_2 = "01096783469"
const val DEFAULT_STUDIO_QR_URL = "https://www.facebook.com/profile.php?id=100071674834703"
const val DEFAULT_RECEIPT_TERMS =
    "لا يتم تأكيد الحجز إلا بدفع العربون.\n" +
        "العربون غير قابل للاسترجاع نهائيًا.\n" +
        "يُدفع المبلغ المتبقي بالكامل بعد انتهاء التصوير مباشرة.\n" +
        "أي تأخير سيتم احتساب 500 ج غرامة تأخير للساعة الواحده."

@Stable
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    @Immutable
    data class Success<T>(val data: T) : UiState<T>
    data object Empty : UiState<Nothing>
    @Immutable
    data class Error(val message: String) : UiState<Nothing>
}

object StudioDigits {
    private val FIRST_NUMBER_REGEX = Regex("""-?\d+(?:\.\d+)?""")

    fun normalizeToLatin(raw: String): String {
        if (raw.isEmpty()) return raw
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                '٫' -> sb.append('.')
                '٬', '،' -> sb.append(',')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun sanitizeDecimalInput(raw: String, maxLength: Int = 10): String {
        val normalized = normalizeToLatin(raw)
        val filtered = buildString {
            var seenDot = false
            for (ch in normalized) {
                if (ch in '0'..'9') {
                    append(ch)
                } else if (ch == '.' && !seenDot) {
                    seenDot = true
                    append(ch)
                }
            }
        }
        return filtered.take(maxLength)
    }

    fun parseNumberOrZero(raw: Any?): Double {
        if (raw == null) return 0.0
        if (raw is Number) {
            val d = raw.toDouble()
            return if (d.isNaN() || d.isInfinite()) 0.0 else d.coerceAtLeast(0.0)
        }
        val cleaned = normalizeToLatin(raw.toString()).replace(",", "")
        val match = FIRST_NUMBER_REGEX.find(cleaned)?.value ?: return 0.0
        return match.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    }
}

/**
 * Smart Arabic & Latin text normalization for forgiving search, CRM deduplication,
 * and photographer name matching (unifies أ/إ/آ -> ا, ة -> ه, ى -> ي, strips tashkeel).
 */
object StudioArabicSearch {
    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        // One pass without patterns: this runs for every word of every order.
        val latinDigits = StudioDigits.normalizeToLatin(raw)
        val unified = StringBuilder(latinDigits.length)
        for (ch in latinDigits) {
            when {
                ch.isWhitespace() -> if (unified.isNotEmpty() && unified.last() != ' ') unified.append(' ')
                ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640' -> Unit
                ch == 'أ' || ch == 'إ' || ch == 'آ' || ch == 'ٱ' -> unified.append('ا')
                ch == 'ة' -> unified.append('ه')
                ch == 'ى' || ch == 'ئ' -> unified.append('ي')
                ch == 'ؤ' -> unified.append('و')
                else -> unified.append(ch)
            }
        }
        if (unified.isNotEmpty() && unified.last() == ' ') unified.setLength(unified.length - 1)
        return unified.toString().lowercase(Locale.getDefault())
    }

    fun containsQuery(haystack: String?, normalizedQuery: String): Boolean {
        if (normalizedQuery.isEmpty()) return true
        if (haystack.isNullOrBlank()) return false
        return normalize(haystack).contains(normalizedQuery)
    }

    fun containsAny(normalizedQuery: String, vararg fields: String?): Boolean {
        if (normalizedQuery.isEmpty()) return true
        return fields.any { containsQuery(it, normalizedQuery) }
    }
}

/**
 * Normalizes, validates, deduplicates, and splits multi-phone client entries such as
 * `"01025332436 / 01157845331"`, `"٠١٠٠ ١٩٢٤٩٨٠ / ٠١١٥٦٦٠٨٧١١"`, `"01115516517 / +20 102 774 2555"`,
 * `"1033000431"` (missing leading zero), `" / 01030391384"`, and rejects Sheet errors (`#ERROR!`, `NaN`).
 */
object StudioPhoneUtils {
    private val BIDI_INVISIBLE_REGEX =
        Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val MULTI_PHONE_SPLIT_REGEX =
        Regex("""(?:\s*[/\\|,،;\n\r]+\s*|\s+-\s+)""")
    private val INVALID_PHONE_TOKENS = setOf(
        "#error!", "#n/a", "#ref!", "#value!", "#name?", "#div/0!",
        "nan", "null", "undefined", "-", "--", "لا يوجد", "لايوجد"
    )

    fun cleanSinglePhone(raw: String): String {
        val noBidi = BIDI_INVISIBLE_REGEX.replace(raw, "")
        val cleaned = StudioDigits.normalizeToLatin(noBidi).trim()
        if (cleaned.isBlank()) return ""
        val lower = cleaned.lowercase(Locale.US)
        if (lower in INVALID_PHONE_TOKENS || cleaned.startsWith("#")) return ""
        val hasLeadingPlus = cleaned.startsWith("+")
        val digits = cleaned.filter { it.isDigit() }
        if (digits.length < 6) return ""
        if (!hasLeadingPlus &&
            digits.length == 10 &&
            (digits.startsWith("10") || digits.startsWith("11") || digits.startsWith("12") || digits.startsWith("15"))
        ) {
            return "0$digits"
        }
        return if (hasLeadingPlus) "+$digits" else digits
    }

    fun comparisonKey(cleanedPhone: String): String {
        val digits = StudioDigits.normalizeToLatin(cleanedPhone).filter { it.isDigit() }
        val noIntlZero = if (digits.startsWith("00")) digits.drop(2) else digits
        val localEgypt = if (noIntlZero.startsWith("20") && noIntlZero.length == 12) {
            "0${noIntlZero.drop(2)}"
        } else {
            noIntlZero
        }
        return if (localEgypt.length >= 10) localEgypt.takeLast(10) else localEgypt
    }

    fun extractPhones(rawPhone1: String, rawPhone2: String = ""): List<String> {
        val candidates = listOf(rawPhone1, rawPhone2)
            .flatMap { raw ->
                val noBidi = BIDI_INVISIBLE_REGEX.replace(raw, "")
                if (noBidi.isBlank()) emptyList() else MULTI_PHONE_SPLIT_REGEX.split(noBidi)
            }
            .map { cleanSinglePhone(it) }
            .filter { it.isNotBlank() }

        val seenKeys = LinkedHashSet<String>()
        val result = ArrayList<String>(candidates.size)
        for (phone in candidates) {
            val key = comparisonKey(phone).ifBlank { phone }
            if (seenKeys.add(key)) {
                result.add(phone)
            }
        }
        return result
    }

    fun splitBookingPhones(rawPhone1: String, rawPhone2: String = ""): Pair<String, String> {
        val list = extractPhones(rawPhone1, rawPhone2)
        return (list.getOrElse(0) { "" } to list.getOrElse(1) { "" })
    }

    fun formatSheetPhoneColumn(rawPhone1: String, rawPhone2: String = ""): String =
        extractPhones(rawPhone1, rawPhone2).take(2).joinToString(" / ")

    fun formatDisplayPhones(rawPhone1: String, rawPhone2: String = ""): String =
        extractPhones(rawPhone1, rawPhone2).joinToString(" / ")

    fun toDialPhone(rawPhone: String): String =
        extractPhones(rawPhone).firstOrNull().orEmpty()

    fun toWhatsAppDigits(rawPhone: String): String {
        val primary = extractPhones(rawPhone).firstOrNull().orEmpty()
        if (primary.isBlank()) return ""
        val digits = primary.filter { it.isDigit() }
        return when {
            digits.startsWith("00") -> digits.drop(2)
            digits.startsWith("01") && digits.length == 11 -> "2$digits"
            else -> digits
        }
    }
}

enum class ReceiptTheme(val arabicLabel: String, val englishLabel: String) {
    CLASSIC("كلاسيكي (رسمي)", "Classic (Formal)"),
    EDITORIAL("تحريري (دافئ)", "Editorial (Warm)");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String): ReceiptTheme =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CLASSIC
    }
}

enum class PaymentStatus(val arabicLabel: String, val englishLabel: String) {
    UNPAID("غير مدفوع", "Unpaid"),
    DEPOSIT_PAID("مدفوع عربون", "Deposit Paid"),
    FULLY_PAID("مدفوع بالكامل", "Paid in Full"),
    OVERPAID("مدفوع بزيادة", "Overpaid");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel
}

@Immutable
data class ReceiptExtra(
    val label: String,
    val price: Double
)

object ReceiptExtrasCodec {
    fun parse(raw: String): List<ReceiptExtra> {
        if (raw.isBlank()) return emptyList()
        return raw.split("|")
            .mapNotNull { segment ->
                val trimmed = segment.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val colonIdx = trimmed.lastIndexOf(':')
                if (colonIdx <= 0) {
                    ReceiptExtra(label = trimmed, price = 0.0)
                } else {
                    val label = trimmed.substring(0, colonIdx).trim()
                    val price = StudioDigits.parseNumberOrZero(trimmed.substring(colonIdx + 1))
                    if (label.isBlank()) null else ReceiptExtra(label = label, price = price)
                }
            }
    }

    fun serialize(extras: List<ReceiptExtra>): String {
        return extras
            .filter { it.label.isNotBlank() }
            .joinToString("|") { extra ->
                val safeLabel = extra.label.replace("|", " ").replace(":", " ").trim()
                val safePrice = extra.price.coerceAtLeast(0.0)
                val formattedPrice = if (safePrice % 1.0 == 0.0) safePrice.toLong().toString() else safePrice.toString()
                "$safeLabel:$formattedPrice"
            }
            .take(1000)
    }

    fun sumPrice(extras: List<ReceiptExtra>): Double =
        extras.sumOf { it.price.coerceAtLeast(0.0) }
}

@Immutable
data class ReceiptFinancials(
    val baseAmount: Double,
    val extrasTotal: Double,
    val finalTotal: Double,
    val depositAmount: Double,
    val remaining: Double,
    val printCost: Double,
    val photographerFee: Double,
    val netProfit: Double,
    val profitMarginPercent: Int,
    val paymentStatus: PaymentStatus
)

object ReceiptPricingCalculator {
    fun calculate(
        baseAmount: Double,
        extras: List<ReceiptExtra>,
        depositAmount: Double,
        printCost: Double = 0.0,
        photographerFee: Double = 0.0
    ): ReceiptFinancials {
        val safeBase = baseAmount.coerceAtLeast(0.0)
        val extrasTotal = ReceiptExtrasCodec.sumPrice(extras)
        val finalTotal = (safeBase + extrasTotal).coerceAtLeast(0.0)
        return calculateFromTotals(
            finalTotal = finalTotal,
            extrasTotal = extrasTotal,
            depositAmount = depositAmount,
            printCost = printCost,
            photographerFee = photographerFee
        )
    }

    fun calculate(booking: Booking): ReceiptFinancials {
        val extrasList = ReceiptExtrasCodec.parse(booking.extrasSummary)
        val extrasTotal = if (booking.extrasTotal > 0.0) {
            booking.extrasTotal.coerceAtLeast(0.0)
        } else {
            ReceiptExtrasCodec.sumPrice(extrasList)
        }
        return calculateFromTotals(
            finalTotal = booking.totalAmount.coerceAtLeast(0.0),
            extrasTotal = extrasTotal,
            depositAmount = booking.depositAmount.coerceAtLeast(0.0),
            printCost = booking.printCost.coerceAtLeast(0.0),
            photographerFee = booking.crewCost()
        )
    }

    fun calculateFromTotals(
        finalTotal: Double,
        extrasTotal: Double,
        depositAmount: Double,
        printCost: Double = 0.0,
        photographerFee: Double = 0.0
    ): ReceiptFinancials {
        val safeTotal = finalTotal.coerceAtLeast(0.0)
        val safeExtras = extrasTotal.coerceIn(0.0, safeTotal)
        val safeBase = (safeTotal - safeExtras).coerceAtLeast(0.0)
        val safeDeposit = depositAmount.coerceAtLeast(0.0)
        val remaining = (safeTotal - safeDeposit).coerceAtLeast(0.0)
        val safePrintCost = printCost.coerceAtLeast(0.0)
        val safePhotoFee = photographerFee.coerceAtLeast(0.0)
        val netProfit = safeTotal - safePrintCost - safePhotoFee
        val margin = if (safeTotal > 0.0) ((netProfit / safeTotal) * 100.0).roundToInt() else 0
        val paymentStatus = when {
            safeTotal > 0.0 && safeDeposit > safeTotal -> PaymentStatus.OVERPAID
            safeTotal > 0.0 && safeDeposit >= safeTotal -> PaymentStatus.FULLY_PAID
            safeDeposit > 0.0 -> PaymentStatus.DEPOSIT_PAID
            else -> PaymentStatus.UNPAID
        }
        return ReceiptFinancials(
            baseAmount = safeBase,
            extrasTotal = safeExtras,
            finalTotal = safeTotal,
            depositAmount = safeDeposit,
            remaining = remaining,
            printCost = safePrintCost,
            photographerFee = safePhotoFee,
            netProfit = netProfit,
            profitMarginPercent = margin,
            paymentStatus = paymentStatus
        )
    }

    fun computeDeliveryDateIso(sessionDateMillis: Long, deliveryDays: Int): String {
        if (sessionDateMillis <= 0L || deliveryDays <= 0) return ""
        val cal = Calendar.getInstance().apply {
            timeInMillis = sessionDateMillis
            add(Calendar.DAY_OF_YEAR, deliveryDays.coerceIn(0, 365))
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }
}

enum class BookingStatus(val arabicLabel: String, val englishLabel: String) {
    PENDING("بانتظار العربون", "Pending Deposit"),
    CONFIRMED("مؤكد", "Confirmed"),
    IN_PROGRESS("جاري التنفيذ", "In Progress"),
    COMPLETED("مكتمل", "Completed"),
    CANCELLED("ملغي", "Cancelled");

    val isEditable: Boolean
        get() = this == PENDING || this == CONFIRMED || this == IN_PROGRESS

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String): BookingStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CONFIRMED
    }
}

enum class PaymentMethod(val arabicLabel: String, val englishLabel: String) {
    CASH("نقدي", "Cash"),
    INSTAPAY("انستاباي", "InstaPay"),
    VODAFONE_CASH("فودافون كاش", "Vodafone Cash"),
    BANK_TRANSFER("تحويل بنكي", "Bank Transfer"),
    CARD("بطاقة بنكية", "Bank Card");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String): PaymentMethod =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CASH
    }
}

enum class ReminderOption(val minutes: Long, val arabicLabel: String, val englishLabel: String) {
    NONE(0L, "بدون تنبيه", "No Reminder"),
    ONE_HOUR(60L, "قبل ساعة", "1 Hour Before"),
    THREE_HOURS(180L, "قبل 3 ساعات", "3 Hours Before"),
    SIX_HOURS(360L, "قبل 6 ساعات", "6 Hours Before"),
    ONE_DAY(1440L, "قبل 24 ساعة", "24 Hours Before"),
    TWO_DAYS(2880L, "قبل يومين", "2 Days Before");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromMinutes(minutes: Long): ReminderOption =
            entries.firstOrNull { it.minutes == minutes }
                ?: if (minutes <= 0L) NONE else ONE_DAY
    }
}

enum class FollowUpStage(val arabicLabel: String, val englishLabel: String) {
    PRE_BOOKING("ما قبل الحجز", "Pre-Booking"),
    DEPOSIT_REMINDER("تذكير بالعربون", "Deposit Reminder"),
    BEFORE_EVENT("تأكيد قبل السيشن", "Pre-Session Confirmation"),
    POST_DELIVERY("ما بعد التسليم", "Post-Delivery");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String): FollowUpStage =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BEFORE_EVENT
    }
}

enum class FollowUpPriority(val arabicLabel: String, val englishLabel: String) {
    HIGH("عاجل", "Urgent"),
    MEDIUM("متوسط", "Medium"),
    LOW("عادي", "Normal");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String): FollowUpPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

enum class DeliveryStage(val arabicLabel: String, val englishLabel: String, val stepIndex: Int) {
    NOT_STARTED("لم يبدأ", "Not Started", 0),
    EDITING("فرز ومونتاج", "Culling & Editing", 1),
    PRINTING("في المطبعة", "Printing", 2),
    READY("جاهز للتسليم", "Ready for Delivery", 3),
    DELIVERED("تم التسليم", "Delivered", 4);

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    fun nextStage(): DeliveryStage? = when (this) {
        NOT_STARTED -> EDITING
        EDITING -> PRINTING
        PRINTING -> READY
        READY -> DELIVERED
        DELIVERED -> null
    }

    companion object {
        fun fromRaw(raw: String): DeliveryStage =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NOT_STARTED
    }
}

enum class ExpenseCategory(val arabicLabel: String, val englishLabel: String) {
    RENT("إيجار", "Rent"),
    EQUIPMENT("معدات", "Equipment"),
    ADS("إعلانات", "Advertising"),
    PRINTING("طباعة", "Printing"),
    TRANSPORT("مواصلات", "Transport"),
    OTHER("أخرى", "Other");

    fun displayLabel(language: AppLanguage = AppLocalization.currentLanguage): String =
        if (language.isEnglish) englishLabel else arabicLabel

    companion object {
        fun fromRaw(raw: String): ExpenseCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

@Immutable
data class PaymentRecord(
    val amount: Double,
    val method: String = PaymentMethod.CASH.name,
    val dateMillis: Long = 0L,
    val note: String = "",
    /** Tells this payment apart from any other; blank on payments from before ids existed. */
    val id: String = ""
) {
    fun methodEnum(): PaymentMethod = PaymentMethod.fromRaw(method)
}

@Immutable
data class AtomicPaymentMutation(
    val newDepositAmount: Double,
    val newStatus: BookingStatus,
    val effectiveMethod: PaymentMethod,
    val updatedHistory: String
)

object PaymentHistoryCodec {
    private const val RECORD_SEP = ";"
    private const val FIELD_SEP = "|"
    private const val MAX_RECORDS = 40
    private const val MAX_LENGTH = 4000

    fun parse(raw: String): List<PaymentRecord> {
        if (raw.isBlank()) return emptyList()
        return raw.split(RECORD_SEP).mapNotNull { entry ->
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val parts = trimmed.split(FIELD_SEP)
            if (parts.size < 2) return@mapNotNull null
            val dateMillis = StudioDigits.normalizeToLatin(parts[0]).toLongOrNull() ?: 0L
            val amount = StudioDigits.parseNumberOrZero(parts[1])
            if (amount <= 0.0) return@mapNotNull null
            val method = parts.getOrNull(2)?.trim()?.ifBlank { PaymentMethod.CASH.name } ?: PaymentMethod.CASH.name
            val note = parts.getOrNull(3)?.trim().orEmpty()
            PaymentRecord(
                amount = amount,
                method = PaymentMethod.fromRaw(method).name,
                dateMillis = dateMillis,
                note = note,
                id = parts.getOrNull(4)?.trim().orEmpty()
            )
        }
    }

    /** An older app version may have dropped the id, so the moment of the payment counts too. */
    fun contains(raw: String, id: String, atMillis: Long): Boolean = parse(raw).any {
        if (it.id.isNotEmpty() && id.isNotEmpty()) it.id == id else it.dateMillis == atMillis
    }

    fun serialize(records: List<PaymentRecord>): String {
        var kept = records.filter { it.amount > 0.0 }
        var entries = kept.map(::write)
        // Too long for the order: the two oldest become one, so the list still adds up to what was paid.
        while (kept.size > 1 && (kept.size > MAX_RECORDS || entries.sumOf { it.length + 1 } - 1 > MAX_LENGTH)) {
            val oldest = kept[0]
            val merged = oldest.copy(amount = cents(oldest.amount + kept[1].amount), note = "دفعات قديمة مجمّعة", id = "")
            kept = listOf(merged) + kept.drop(2)
            entries = listOf(write(merged)) + entries.drop(2)
        }
        return entries.joinToString(RECORD_SEP)
    }

    private fun write(rec: PaymentRecord): String {
        fun clean(text: String) = text.replace(RECORD_SEP, " ").replace(FIELD_SEP, " ").trim()
        val amount = if (rec.amount % 1.0 == 0.0) rec.amount.toLong().toString() else rec.amount.toString()
        val fields = listOf(rec.dateMillis.toString(), amount, PaymentMethod.fromRaw(rec.method).name, clean(rec.note).take(80))
        return (if (rec.id.isEmpty()) fields else fields + clean(rec.id)).joinToString(FIELD_SEP)
    }

    private fun cents(value: Double) = kotlin.math.round(value * 100.0) / 100.0

    /** The amount a payment had before it was corrected by hand, so the change is not silent. */
    private fun correctedNote(rec: PaymentRecord): String {
        val base = rec.note.substringBefore(" (كان ").ifBlank { "دفعة" }
        val first = Regex(""" \(كان ([\d.]+)\)""").find(rec.note)?.groupValues?.get(1)
            ?: if (rec.amount % 1.0 == 0.0) rec.amount.toLong().toString() else rec.amount.toString()
        return "${base.take(50)} (كان $first)"
    }

    fun append(raw: String, record: PaymentRecord): String {
        if (record.amount <= 0.0) return raw
        val existing = parse(raw)
        return serialize(existing + record)
    }

    fun reconcileForDepositChange(
        existingHistoryRaw: String,
        previousDeposit: Double,
        newDeposit: Double,
        paymentMethod: String,
        totalAmount: Double = 0.0,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val safePrev = previousDeposit.coerceAtLeast(0.0)
        val safeNew = newDeposit.coerceAtLeast(0.0)
        val existingRecords = parse(existingHistoryRaw)
        val existingSum = existingRecords.sumOf { it.amount }

        if (kotlin.math.abs(safeNew - safePrev) < 0.005) {
            if (safeNew <= 0.0) return ""
            if (existingRecords.isNotEmpty() && kotlin.math.abs(existingSum - safeNew) < 0.005) {
                return existingHistoryRaw
            }
        }

        if (safeNew <= 0.0) return ""

        val resolvedMethod = PaymentMethod.fromRaw(paymentMethod).name
        if (existingRecords.isEmpty()) {
            val baseNote = if (totalAmount > 0.0 && safeNew >= totalAmount) {
                "سداد كامل"
            } else {
                "عربون الحجز"
            }
            return serialize(
                listOf(
                    PaymentRecord(
                        amount = safeNew,
                        method = resolvedMethod,
                        dateMillis = nowMillis,
                        note = baseNote
                    )
                )
            )
        }

        if (existingRecords.size == 1) {
            val only = existingRecords.first()
            return serialize(
                listOf(
                    only.copy(
                        amount = safeNew,
                        method = resolvedMethod,
                        dateMillis = if (only.dateMillis > 0L) only.dateMillis else nowMillis,
                        note = if (kotlin.math.abs(only.amount - safeNew) < 0.005) only.note else correctedNote(only)
                    )
                )
            )
        }

        val delta = safeNew - existingSum
        if (kotlin.math.abs(delta) < 0.005) {
            return serialize(existingRecords)
        }
        return if (delta > 0.0) {
            append(
                existingHistoryRaw,
                PaymentRecord(
                    amount = kotlin.math.round(delta * 100.0) / 100.0,
                    method = resolvedMethod,
                    dateMillis = nowMillis,
                    note = "تعديل الدفعة"
                )
            )
        } else {
            var toDeduct = -delta
            val mutable = existingRecords.toMutableList()
            for (i in mutable.lastIndex downTo 0) {
                if (toDeduct <= 0.005) break
                val rec = mutable[i]
                if (rec.amount <= toDeduct + 0.005) {
                    toDeduct -= rec.amount
                    mutable.removeAt(i)
                } else {
                    val remainingAmt = kotlin.math.round((rec.amount - toDeduct) * 100.0) / 100.0
                    mutable[i] = rec.copy(
                        amount = remainingAmt,
                        note = correctedNote(rec)
                    )
                    toDeduct = 0.0
                }
            }
            serialize(mutable)
        }
    }

    /**
     * Pure atomic payment delta helper used inside Firestore transactions (and offline fallback)
     * so concurrent payments from two connected devices always accumulate onto the latest balance
     * and preserve both history entries.
     */
    fun applyPaymentDelta(
        currentDeposit: Double,
        totalAmount: Double,
        currentStatus: BookingStatus,
        currentPaymentMethod: String,
        currentHistory: String,
        createdAtMillis: Long,
        sessionDateMillis: Long,
        addedAmount: Double,
        paymentMethod: PaymentMethod? = null,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        paymentId: String = ""
    ): AtomicPaymentMutation {
        require(addedAmount > 0.0 && !addedAmount.isNaN() && !addedAmount.isInfinite()) {
            AppLocalization.tr("مبلغ الدفعة يجب أن يكون أكبر من صفر", "Payment amount must be greater than zero")
        }
        require(currentStatus != BookingStatus.CANCELLED) {
            AppLocalization.tr("لا يمكن تسجيل دفعة على حجز ملغي", "Cannot record payment on a cancelled booking")
        }
        val safeCurrent = currentDeposit.coerceAtLeast(0.0)
        val roundedAdded = kotlin.math.round(addedAmount * 100.0) / 100.0
        val updatedDeposit = (kotlin.math.round((safeCurrent + roundedAdded) * 100.0) / 100.0)
            .coerceIn(0.0, 100_000_000.0)
        val updatedStatus = if (currentStatus == BookingStatus.PENDING && updatedDeposit > 0.0) {
            BookingStatus.CONFIRMED
        } else {
            currentStatus
        }
        val effectiveMethod = paymentMethod ?: PaymentMethod.fromRaw(currentPaymentMethod)
        val entryNote = note.trim().ifBlank {
            if (updatedDeposit >= totalAmount && totalAmount > 0.0) {
                AppLocalization.tr("سداد المتبقي", "Remaining balance paid")
            } else {
                AppLocalization.tr("دفعة جديدة", "New payment")
            }
        }
        val baseHistory = if (currentHistory.isBlank() && safeCurrent > 0.0) {
            serialize(
                listOf(
                    PaymentRecord(
                        amount = safeCurrent,
                        method = PaymentMethod.fromRaw(currentPaymentMethod).name,
                        dateMillis = if (createdAtMillis > 0L) createdAtMillis else sessionDateMillis,
                        note = AppLocalization.tr("دفعة سابقة", "Previous payment")
                    )
                )
            )
        } else {
            currentHistory
        }
        val updatedHistory = append(
            baseHistory,
            PaymentRecord(
                amount = roundedAdded,
                method = effectiveMethod.name,
                dateMillis = nowMillis,
                note = entryNote,
                id = paymentId
            )
        )

        return AtomicPaymentMutation(
            newDepositAmount = updatedDeposit,
            newStatus = updatedStatus,
            effectiveMethod = effectiveMethod,
            updatedHistory = updatedHistory
        )
    }
}

@Keep
@Immutable
@IgnoreExtraProperties
data class LocationSession(
    val deviceId: String = "",
    val memberName: String = "",
    val checkInMillis: Long = 0L,
    val checkOutMillis: Long = 0L,
    val totalMinutes: Long = 0L,
    @get:PropertyName("isOnSite")
    @field:PropertyName("isOnSite")
    val isOnSite: Boolean = false,
    val segmentStartMillis: Long = 0L,
    val lastUpdatedMillis: Long = 0L
) {
    fun effectiveSegmentStartMillis(): Long =
        if (segmentStartMillis > 0L) segmentStartMillis else checkInMillis

    fun liveElapsedMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val baseMillis = totalMinutes.coerceAtLeast(0L) * 60_000L
        if (!isOnSite) return baseMillis
        val segStart = effectiveSegmentStartMillis()
        if (segStart <= 0L) return baseMillis
        val activeDelta = (nowMillis - segStart).coerceIn(0L, 18L * 60L * 60L * 1000L)
        return baseMillis + activeDelta
    }

    fun toFirestoreMap(): Map<String, Any> = mapOf(
        "deviceId" to deviceId.trim().take(64),
        "memberName" to memberName.trim().take(80),
        "checkInMillis" to checkInMillis.coerceAtLeast(0L),
        "checkOutMillis" to checkOutMillis.coerceAtLeast(0L),
        "totalMinutes" to totalMinutes.coerceAtLeast(0L),
        "isOnSite" to isOnSite,
        "segmentStartMillis" to segmentStartMillis.coerceAtLeast(0L),
        "lastUpdatedMillis" to lastUpdatedMillis.coerceAtLeast(0L)
    )
}

@Keep
@Immutable
@IgnoreExtraProperties
data class Booking(
    @DocumentId val id: String = "",
    val userId: String = "",
    val receiptNumber: String = "",
    val clientName: String = "",
    val clientPhone: String = "",
    val clientPhone2: String = "",
    val occasionType: String = "",
    val packageName: String = "",
    val sessionDateMillis: Long = 0L,
    val hasExplicitTime: Boolean = true,
    val deliveryDate: String = "",
    val location: String = "",
    val totalAmount: Double = 0.0,
    val depositAmount: Double = 0.0,
    val extrasSummary: String = "",
    val extrasTotal: Double = 0.0,
    val photographerName: String = "",
    val printCost: Double = 0.0,
    val photographerFee: Double = 0.0,
    val paymentMethod: String = PaymentMethod.CASH.name,
    val status: String = BookingStatus.CONFIRMED.name,
    val reminderMinutesBefore: Long = 1440L,
    val notes: String = "",
    val followUpNote: String = "",
    val followUpDone: Boolean = false,
    val pendingSync: Boolean = false,
    val syncedToSheet: Boolean = false,
    val deliveryStage: String = DeliveryStage.NOT_STARTED.name,
    val galleryLink: String = "",
    val paymentHistory: String = "",
    val photographerPaid: Boolean = false,
    val venueLat: Double? = null,
    val venueLng: Double? = null,
    val venueRadiusMeters: Int = 250,
    val locationSessions: Map<String, LocationSession> = emptyMap(),
    /** Team members' Gmail addresses (lowercase) this booking is assigned to. */
    val assignedEmails: List<String> = emptyList(),
    /** Each team member's fee for this order, keyed by their email. Only the admin side reads it. */
    val crewFees: Map<String, Double> = emptyMap(),
    /** Instructions the team sees on their copy of the order (never prices). */
    val crewNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): BookingStatus = BookingStatus.fromRaw(status)
    fun paymentMethodEnum(): PaymentMethod = PaymentMethod.fromRaw(paymentMethod)
    fun deliveryStageEnum(): DeliveryStage = DeliveryStage.fromRaw(deliveryStage)
    fun paymentRecords(): List<PaymentRecord> = PaymentHistoryCodec.parse(paymentHistory)
    fun extrasList(): List<ReceiptExtra> = ReceiptExtrasCodec.parse(extrasSummary)
    fun financials(): ReceiptFinancials = ReceiptPricingCalculator.calculate(this)
    fun baseAmount(): Double = financials().baseAmount
    /** What the team costs on this order: each member's fee when set, otherwise the single photographer fee. */
    fun crewCost(): Double =
        crewFees.values.sumOf { it.coerceAtLeast(0.0) }.takeIf { it > 0.0 } ?: photographerFee.coerceAtLeast(0.0)
    fun remainingAmount(): Double = (totalAmount - depositAmount).coerceAtLeast(0.0)
    fun resolvedPhones(): List<String> = StudioPhoneUtils.extractPhones(clientPhone, clientPhone2)
    fun primaryPhone(): String = resolvedPhones().firstOrNull().orEmpty()
    fun secondaryPhone(): String = resolvedPhones().getOrNull(1).orEmpty()
    fun paymentProgress(): Float =
        if (totalAmount <= 0.0) 1f else (depositAmount / totalAmount).toFloat().coerceIn(0f, 1f)
    fun hasResolvedVenueCoordinates(): Boolean {
        val lat = venueLat ?: return false
        val lng = venueLng ?: return false
        return lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)
    }
    fun activeOnSiteSessions(): List<LocationSession> =
        locationSessions.values
            .filter { it.isOnSite }
            .sortedBy { it.checkInMillis }
    fun hasAnyLocationActivity(): Boolean =
        locationSessions.values.any { it.isOnSite || it.checkInMillis > 0L || it.totalMinutes > 0L }
}

@Keep
@Immutable
@IgnoreExtraProperties
data class StudioExpense(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = ExpenseCategory.OTHER.name,
    val amount: Double = 0.0,
    val dateMillis: Long = 0L,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun categoryEnum(): ExpenseCategory = ExpenseCategory.fromRaw(category)
}

@Keep
@Immutable
@IgnoreExtraProperties
data class FollowUpTask(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookingId: String = "",
    val clientName: String = "",
    val clientPhone: String = "",
    val dueDateMillis: Long = 0L,
    val stage: String = FollowUpStage.BEFORE_EVENT.name,
    val priority: String = FollowUpPriority.MEDIUM.name,
    val done: Boolean = false,
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun stageEnum(): FollowUpStage = FollowUpStage.fromRaw(stage)
    fun priorityEnum(): FollowUpPriority = FollowUpPriority.fromRaw(priority)
    fun isOverdue(nowMillis: Long = System.currentTimeMillis()): Boolean =
        !done && dueDateMillis > 0L && dueDateMillis < nowMillis
}

@Keep
@Immutable
@IgnoreExtraProperties
data class StudioPackage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = "",
    val price: Double = 0.0,
    val defaultPrintCost: Double = 0.0,
    val deliveryDays: Int = 14,
    val durationHours: Double = 2.0,
    val deliverables: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@Immutable
@IgnoreExtraProperties
data class StudioProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val studioName: String = "استوديو فاروق",
    val studioEnglishName: String = DEFAULT_STUDIO_BRAND_SUBTITLE,
    val studioPhone: String = DEFAULT_STUDIO_PHONE_1,
    val studioPhone2: String = DEFAULT_STUDIO_PHONE_2,
    val studioAddress: String = "",
    val qrUrl: String = DEFAULT_STUDIO_QR_URL,
    val googleSheetsUrl: String = DEFAULT_GOOGLE_SHEETS_URL,
    val googleSheetsSecret: String = "",
    val deletedReceiptNumbers: List<String> = emptyList(),
    val receiptTheme: String = ReceiptTheme.CLASSIC.name,
    val currency: String = "ج.م",
    val receiptTerms: String = DEFAULT_RECEIPT_TERMS,
    val defaultReminderMinutes: Long = 1440L,
    val teamLinkToken: String = "",
    /** The sheet password and [teamLinkToken] are in settings/private, which a MANAGER cannot read. */
    val secretsPrivate: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun receiptThemeEnum(): ReceiptTheme = ReceiptTheme.fromRaw(receiptTheme)
}

object BookingConflictDetector {
    const val DEFAULT_CONFLICT_WINDOW_MILLIS = 2L * 60L * 60L * 1000L // 2 hours slot overlap window

    fun findConflicts(
        targetSessionMillis: Long,
        existingBookings: List<Booking>,
        excludeBookingId: String = "",
        targetHasExplicitTime: Boolean = true,
        conflictWindowMillis: Long = DEFAULT_CONFLICT_WINDOW_MILLIS
    ): List<Booking> {
        if (targetSessionMillis <= 0L || !targetHasExplicitTime) return emptyList()
        val window = conflictWindowMillis.coerceAtLeast(30L * 60L * 1000L)
        return existingBookings.filter { other ->
            other.id != excludeBookingId &&
                other.hasExplicitTime &&
                other.statusEnum() != BookingStatus.CANCELLED &&
                other.sessionDateMillis > 0L &&
                abs(other.sessionDateMillis - targetSessionMillis) < window
        }.sortedBy { it.sessionDateMillis }
    }

    /**
     * Detects whether [photographerName] already has another active booking overlapping
     * [targetSessionMillis] (within [conflictWindowMillis] if both have explicit times,
     * or on the same local calendar day if either booking is date-only).
     */
    fun findPhotographerConflicts(
        targetSessionMillis: Long,
        photographerName: String,
        existingBookings: List<Booking>,
        excludeBookingId: String = "",
        targetHasExplicitTime: Boolean = true,
        conflictWindowMillis: Long = DEFAULT_CONFLICT_WINDOW_MILLIS
    ): List<Booking> {
        val normPhotographer = StudioArabicSearch.normalize(photographerName)
        if (targetSessionMillis <= 0L || normPhotographer.isEmpty()) return emptyList()
        val window = conflictWindowMillis.coerceAtLeast(30L * 60L * 1000L)
        val targetCal = Calendar.getInstance().apply { timeInMillis = targetSessionMillis }
        val targetYear = targetCal.get(Calendar.YEAR)
        val targetDay = targetCal.get(Calendar.DAY_OF_YEAR)

        return existingBookings.filter { other ->
            if (other.id == excludeBookingId) return@filter false
            if (other.statusEnum() == BookingStatus.CANCELLED || other.sessionDateMillis <= 0L) return@filter false
            if (StudioArabicSearch.normalize(other.photographerName) != normPhotographer) return@filter false

            if (targetHasExplicitTime && other.hasExplicitTime) {
                abs(other.sessionDateMillis - targetSessionMillis) < window
            } else {
                val oCal = Calendar.getInstance().apply { timeInMillis = other.sessionDateMillis }
                oCal.get(Calendar.YEAR) == targetYear && oCal.get(Calendar.DAY_OF_YEAR) == targetDay
            }
        }.sortedBy { it.sessionDateMillis }
    }

    /**
     * Suggests free time slots on the same calendar day as [dayMillis] that have zero studio
     * conflicts (and zero photographer conflicts when [photographerName] is provided).
     */
    fun suggestAvailableSlotsOnDay(
        dayMillis: Long,
        existingBookings: List<Booking>,
        excludeBookingId: String = "",
        slotDurationHours: Int = 2,
        preferredHours: List<Int> = listOf(10, 12, 14, 16, 18, 20, 22),
        maxSuggestions: Int = 4,
        photographerName: String = ""
    ): List<Long> {
        if (dayMillis <= 0L || maxSuggestions <= 0) return emptyList()
        val windowMillis = slotDurationHours.coerceIn(1, 12) * 60L * 60L * 1000L
        val hasPhotographer = photographerName.isNotBlank()
        // Pre-filter once to bookings within ±36h of the target day so each hour slot checks only
        // same/adjacent-day bookings instead of scanning the entire studio history 7 times.
        val nearbyRadiusMillis = 36L * 60L * 60L * 1000L
        val nearbyBookings = existingBookings.filter { other ->
            other.id != excludeBookingId &&
                other.sessionDateMillis > 0L &&
                other.statusEnum() != BookingStatus.CANCELLED &&
                abs(other.sessionDateMillis - dayMillis) <= nearbyRadiusMillis
        }
        val cal = Calendar.getInstance()
        val results = ArrayList<Long>(maxSuggestions)
        for (hour in preferredHours) {
            cal.timeInMillis = dayMillis
            cal.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val candidate = cal.timeInMillis
            val conflicts = findConflicts(
                targetSessionMillis = candidate,
                existingBookings = nearbyBookings,
                excludeBookingId = excludeBookingId,
                targetHasExplicitTime = true,
                conflictWindowMillis = windowMillis
            )
            val photoConflicts = if (hasPhotographer) {
                findPhotographerConflicts(
                    targetSessionMillis = candidate,
                    photographerName = photographerName,
                    existingBookings = nearbyBookings,
                    excludeBookingId = excludeBookingId,
                    targetHasExplicitTime = true,
                    conflictWindowMillis = windowMillis
                )
            } else {
                emptyList()
            }
            if (conflicts.isEmpty() && photoConflicts.isEmpty()) {
                results.add(candidate)
                if (results.size >= maxSuggestions) break
            }
        }
        return results
    }
}

@Keep
@Immutable
@IgnoreExtraProperties
data class StudioMember(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val memberEmail: String = "",
    val label: String = "",
    val role: String = "FULL_ACCESS",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@Immutable
@IgnoreExtraProperties
data class SharedWorkspaceAccess(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val memberEmail: String = "",
    val studioName: String = "",
    val role: String = "FULL_ACCESS",
    val active: Boolean = true,
    val accepted: Boolean? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@Immutable
@IgnoreExtraProperties
data class ConnectedDevice(
    @DocumentId val id: String = "",
    val deviceId: String = "",
    val deviceName: String = "",
    val memberName: String = "",
    val userEmail: String = "",
    val appVersionName: String = "",
    val appVersionCode: Int = 1,
    val lastSyncedAtMillis: Long = 0L,
    val lastSeenAtMillis: Long = 0L,
    val autoTrackingEnabled: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    /** The iPhone app updates itself when it opens, so it never needs the Android update. */
    fun isWebApp(): Boolean = appVersionName.contains("PWA", ignoreCase = true)
}

@Keep
@Immutable
@IgnoreExtraProperties
data class WorkspaceSyncState(
    val syncNonce: Long = 0L,
    val triggeredByDeviceId: String = "",
    val triggeredByDeviceName: String = "",
    val lastSyncAtMillis: Long = 0L,
    val latestAppVersionCode: Int = 0,
    val latestAppVersionName: String = "",
    val latestApkUrl: String = "",
    val updateNotes: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Immutable
data class StudioAccessPayload(
    val studioName: String = "استوديو فاروق",
    val studioEnglishName: String = DEFAULT_STUDIO_BRAND_SUBTITLE,
    val studioPhone: String = DEFAULT_STUDIO_PHONE_1,
    val studioPhone2: String = DEFAULT_STUDIO_PHONE_2,
    val studioAddress: String = "",
    val qrUrl: String = DEFAULT_STUDIO_QR_URL,
    val googleSheetsUrl: String = "",
    val googleSheetsSecret: String = "",
    val currency: String = "ج.م",
    val receiptTheme: String = ReceiptTheme.CLASSIC.name,
    val receiptTerms: String = DEFAULT_RECEIPT_TERMS,
    val ownerEmail: String = "",
    val ownerUid: String = "",
    val teamLinkToken: String = "",
    val isDirectUrlOnly: Boolean = false
)

object StudioAccessLinkCodec {
    const val PREFIX = "FAROUK-STUDIO-V1:"
    private val INVISIBLE_MARKS_REGEX = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]")
    private val APPS_SCRIPT_URL_REGEX = Regex("""https://script\.google\.com/\S+""", RegexOption.IGNORE_CASE)
    private val EMAIL_REGEX = Regex("""^[^/\s@]+@[^/\s@]+\.[^/\s@]+$""")
    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun normalizeEmail(raw: String): String = raw.trim().lowercase(Locale.US)

    fun isValidEmail(email: String): Boolean {
        val norm = normalizeEmail(email)
        return norm.length in 5..160 && EMAIL_REGEX.matches(norm)
    }

    fun encode(
        profile: StudioProfile,
        ownerEmail: String = "",
        ownerUid: String = "",
        teamLinkToken: String = profile.teamLinkToken
    ): String {
        val cleanName = profile.studioName.trim()
        val cleanEng = profile.studioEnglishName.trim()
        val cleanPhone1 = profile.studioPhone.trim()
        val cleanPhone2 = profile.studioPhone2.trim()
        val cleanAddress = profile.studioAddress.trim()
        val cleanQr = profile.qrUrl.trim()
        val cleanSheetsUrl = profile.googleSheetsUrl.trim()
        val cleanSecret = profile.googleSheetsSecret.trim()
        val cleanCurrency = profile.currency.trim()
        val cleanTheme = ReceiptTheme.fromRaw(profile.receiptTheme).name
        val cleanTerms = profile.receiptTerms.trim()
        val cleanOwnerEmail = normalizeEmail(ownerEmail)
        val cleanOwnerUid = ownerUid.trim().take(128)
        val cleanTeamToken = teamLinkToken.trim().take(128)

        val pairs = buildList {
            add("v" to "1")
            add("su" to cleanSheetsUrl)
            if (cleanSecret.isNotEmpty()) add("ss" to cleanSecret)
            if (cleanName.isNotEmpty() && cleanName != "استوديو فاروق") add("sn" to cleanName)
            if (cleanEng.isNotEmpty() && cleanEng != DEFAULT_STUDIO_BRAND_SUBTITLE) add("se" to cleanEng)
            if (cleanPhone1.isNotEmpty() && cleanPhone1 != DEFAULT_STUDIO_PHONE_1) add("p1" to cleanPhone1)
            if (cleanPhone2.isNotEmpty() && cleanPhone2 != DEFAULT_STUDIO_PHONE_2) add("p2" to cleanPhone2)
            if (cleanAddress.isNotEmpty()) add("ad" to cleanAddress)
            if (cleanQr.isNotEmpty() && cleanQr != DEFAULT_STUDIO_QR_URL) add("qr" to cleanQr)
            if (cleanCurrency.isNotEmpty() && cleanCurrency != "ج.م") add("cu" to cleanCurrency)
            if (cleanTheme != ReceiptTheme.CLASSIC.name) add("th" to cleanTheme)
            if (cleanTerms.isNotEmpty() && cleanTerms != DEFAULT_RECEIPT_TERMS) add("tr" to cleanTerms)
            if (cleanOwnerEmail.isNotEmpty()) add("oe" to cleanOwnerEmail)
            if (cleanOwnerUid.isNotEmpty()) add("ou" to cleanOwnerUid)
            if (cleanTeamToken.isNotEmpty()) add("lt" to cleanTeamToken)
        }
        val serialized = pairs.joinToString("\n") { (k, v) -> "$k=${escapeValue(v)}" }
        return PREFIX + encodeBase64Url(serialized.encodeToByteArray())
    }

    private fun isBase64UrlChar(ch: Char): Boolean =
        ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
            ch == '-' || ch == '_' || ch == '=' || ch == '+' || ch == '/'

    private fun parseEncodedAccessPayload(encoded: String): StudioAccessPayload? {
        if (encoded.isEmpty()) return null
        val decodedText = runCatching { decodeBase64Url(encoded)?.decodeToString() }.getOrNull() ?: return null
        val map = LinkedHashMap<String, String>()
        for (line in decodedText.split('\n')) {
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val key = line.substring(0, eqIdx)
            val value = unescapeValue(line.substring(eqIdx + 1))
            map[key] = value
        }
        if (map["v"] != "1") return null
        val sheetsUrl = map["su"].orEmpty().trim()
        val ownerUid = map["ou"].orEmpty().trim()
        val teamLinkToken = map["lt"].orEmpty().trim()
        if (sheetsUrl.isBlank() && (ownerUid.isBlank() || teamLinkToken.isBlank())) return null
        return StudioAccessPayload(
            studioName = map["sn"].orEmpty().ifBlank { "استوديو فاروق" },
            studioEnglishName = map["se"].orEmpty().ifBlank { DEFAULT_STUDIO_BRAND_SUBTITLE },
            studioPhone = map["p1"].orEmpty().ifBlank { DEFAULT_STUDIO_PHONE_1 },
            studioPhone2 = map["p2"].orEmpty().ifBlank { DEFAULT_STUDIO_PHONE_2 },
            studioAddress = map["ad"].orEmpty(),
            qrUrl = map["qr"].orEmpty().ifBlank { DEFAULT_STUDIO_QR_URL },
            googleSheetsUrl = sheetsUrl,
            googleSheetsSecret = map["ss"].orEmpty(),
            currency = map["cu"].orEmpty().ifBlank { "ج.م" },
            receiptTheme = ReceiptTheme.fromRaw(map["th"].orEmpty()).name,
            receiptTerms = map["tr"].orEmpty().ifBlank { DEFAULT_RECEIPT_TERMS },
            ownerEmail = map["oe"].orEmpty(),
            ownerUid = ownerUid,
            teamLinkToken = teamLinkToken,
            isDirectUrlOnly = false
        )
    }

    fun decode(rawInput: String): StudioAccessPayload? {
        val sanitized = rawInput.replace(INVISIBLE_MARKS_REGEX, "").trim()
        if (sanitized.isEmpty()) return null

        val prefixIdx = sanitized.indexOf(PREFIX, ignoreCase = true)
        if (prefixIdx >= 0) {
            val afterPrefix = sanitized.substring(prefixIdx + PREFIX.length)
            // Split into lines so wrapped multi-line Base64 codes join cleanly, while inline
            // trailing words/timestamps (e.g. "FAROUK-STUDIO-V1:abc... 10:45 PM") stop at space.
            val lines = afterPrefix.split('\n', '\r')
            val segments = ArrayList<String>()
            for ((lineIdx, rawLine) in lines.withIndex()) {
                val trimmedLine = rawLine.trim()
                if (trimmedLine.isEmpty()) {
                    if (segments.isNotEmpty()) break
                    continue
                }
                val segBuilder = StringBuilder()
                var hitInlineStop = false
                for (ch in trimmedLine) {
                    if (isBase64UrlChar(ch)) {
                        segBuilder.append(ch)
                    } else {
                        hitInlineStop = true
                        break
                    }
                }
                val seg = segBuilder.toString()
                if (seg.isEmpty()) break
                segments.add(seg)
                if (hitInlineStop) break
                // If line 0 already decodes cleanly and next line isn't needed, we still check below
                if (lineIdx >= 8) break
            }
            // Prefer the shortest prefix of line segments that decodes cleanly if a trailing sign-off
            // line (e.g. "\nThanks") was pasted after a complete code; otherwise join wrapped lines.
            for (count in 1..segments.size) {
                val candidate = segments.subList(0, count).joinToString("")
                val parsed = parseEncodedAccessPayload(candidate)
                if (parsed != null) {
                    // Check if joining the next line also yields a valid payload (true line wrap)
                    if (count < segments.size) {
                        val extended = segments.subList(0, count + 1).joinToString("")
                        val extendedParsed = parseEncodedAccessPayload(extended)
                        if (extendedParsed != null && (
                                (extendedParsed.googleSheetsUrl.startsWith("https://", ignoreCase = true) &&
                                    extendedParsed.googleSheetsUrl.length > parsed.googleSheetsUrl.length) ||
                                    extendedParsed.teamLinkToken.length > parsed.teamLinkToken.length
                            )
                        ) {
                            continue
                        }
                    }
                    return parsed
                }
            }
            return null
        }

        val directUrl = APPS_SCRIPT_URL_REGEX.find(sanitized)?.value
            ?.trimEnd('.', ',', ')', ']', '،')
            ?.trim()
        if (!directUrl.isNullOrBlank()) {
            return StudioAccessPayload(googleSheetsUrl = directUrl, isDirectUrlOnly = true)
        }
        return null
    }

    fun buildShareMessage(code: String, studioName: String): String {
        val cleanStudio = studioName.trim().ifBlank { AppLocalization.tr("استوديو فاروق", "Farouk Studio") }
        return buildString {
            if (AppLocalization.isEnglish()) {
                appendLine("Studio Team Access Invite: $cleanStudio")
                appendLine("1) Open the app and sign in with your Gmail account.")
                appendLine("2) Go to: Management -> Team and access -> Advanced settings -> paste the code below and tap Join the studio.")
            } else {
                appendLine("دعوة متابعة وإدارة بيانات: $cleanStudio")
                appendLine("1) افتح التطبيق وسجّل بحساب Gmail الخاص بك.")
                appendLine("2) افتح: الإدارة ← الفريق والصلاحيات ← إعدادات متقدمة ← الصق الكود اللي تحت ودوس «ادخل الاستوديو».")
            }
            appendLine()
            append(code.trim())
        }
    }

    private fun escapeValue(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '=' -> append("\\e")
                else -> append(ch)
            }
        }
    }

    private fun unescapeValue(input: String): String = buildString(input.length) {
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length) {
                when (val next = input[i + 1]) {
                    '\\' -> append('\\')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    'e' -> append('=')
                    else -> append(next)
                }
                i += 2
            } else {
                append(ch)
                i++
            }
        }
    }

    private fun encodeBase64Url(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder((bytes.size * 4 + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            out.append(B64_ALPHABET[b0 ushr 2])
            out.append(B64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) out.append(B64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (hasB2) out.append(B64_ALPHABET[b2 and 0x3F])
            i += 3
        }
        return out.toString()
    }

    private fun decodeBase64Url(input: String): ByteArray? {
        val clean = input.trimEnd('=')
        if (clean.length % 4 == 1) return null
        val out = ByteArray((clean.length * 3) / 4)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i]) ?: return null
            val c1 = decodeChar(clean[i + 1]) ?: return null
            val c2 = if (i + 2 < clean.length) decodeChar(clean[i + 2]) ?: return null else -1
            val c3 = if (i + 3 < clean.length) decodeChar(clean[i + 3]) ?: return null else -1
            out[outIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            if (c2 >= 0) {
                out[outIdx++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
            }
            if (c3 >= 0) {
                out[outIdx++] = (((c2 and 0x03) shl 6) or c3).toByte()
            }
            i += 4
        }
        return if (outIdx == out.size) out else out.copyOf(outIdx)
    }

    private fun decodeChar(ch: Char): Int? = when (ch) {
        in 'A'..'Z' -> ch.code - 'A'.code
        in 'a'..'z' -> ch.code - 'a'.code + 26
        in '0'..'9' -> ch.code - '0'.code + 52
        '-', '+' -> 62
        '_', '/' -> 63
        else -> null
    }
}
