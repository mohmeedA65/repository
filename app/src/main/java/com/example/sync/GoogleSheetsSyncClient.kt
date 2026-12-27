package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.ReceiptExtra
import com.example.data.ReceiptExtrasCodec
import com.example.data.ReceiptPricingCalculator
import com.example.data.StudioArabicSearch
import com.example.data.StudioDigits
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.importing.CellRead
import com.example.importing.DateOrder
import com.example.importing.DateRead
import com.example.importing.ImportDates
import com.example.importing.ImportMoney
import com.example.importing.ImportPhones
import com.example.importing.ImportText
import com.example.importing.valueOrNull
import com.example.ui.i18n.AppLocalization
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class SheetSyncResult(
    val success: Boolean,
    val message: String,
    val httpCode: Int = 0
)

data class SheetFetchResult(
    val success: Boolean,
    val bookings: List<Booking> = emptyList(),
    val rowCount: Int = 0,
    val nextReceiptId: Long? = null,
    val message: String,
    val httpCode: Int = 0,
    /** The same rows with what each cell really said; this is what a merge works from. */
    val rows: List<SheetBookingRow> = emptyList()
)

class GoogleSheetsSyncClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    companion object {
        private val JSON_UTF8_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * Exact 13 JSON keys expected by the live Google Apps Script doPost(e) contract.
         */
        val SHEET_POST_KEYS: List<String> = listOf(
            "receiptId",
            "clientName",
            "phone",
            "occasion",
            "eventDate",
            "location",
            "totalAmount",
            "deposit",
            "remaining",
            "photographer",
            "printCost",
            "netProfit",
            "offer"
        )

        /** Which script each link leads to: whether it is the newer one, and until when that is believed. */
        internal val newScripts = java.util.concurrent.ConcurrentHashMap<String, Pair<Boolean, Long>>()
        private const val OLD_SCRIPT_BELIEVED_MS = 10 * 60_000L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()

        /** Google answers some failures with a whole web page, which tells the person nothing. */
        fun readableServerDetail(body: String): String =
            if (body.isBlank() || body.trimStart().startsWith("<")) {
                AppLocalization.tr("راجع رابط Google Sheets وصلاحياته", "check the Google Sheets link and its access")
            } else {
                body.take(180)
            }

        fun isValidAppsScriptUrl(rawUrl: String): Boolean {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return false
            val parsed = trimmed.toHttpUrlOrNull() ?: return false
            return parsed.scheme.equals("https", ignoreCase = true) && parsed.host.isNotBlank()
        }

        /**
         * Builds `<BASE_URL>?action=all` cleanly for the live Apps Script GET endpoint,
         * optionally appending `token` when a secret is configured.
         */
        fun buildFetchAllUrl(baseUrl: String, secretToken: String = ""): String {
            val trimmed = baseUrl.trim()
            val token = secretToken.trim()
            val parsed = trimmed.toHttpUrlOrNull()
            if (parsed != null) {
                val builder = parsed.newBuilder().setQueryParameter("action", "all")
                if (token.isNotEmpty()) {
                    builder.setQueryParameter("token", token)
                }
                return builder.build().toString()
            }
            val baseWithAction = if (trimmed.contains("?")) "$trimmed&action=all" else "$trimmed?action=all"
            return if (token.isNotEmpty()) "$baseWithAction&token=$token" else baseWithAction
        }

        /**
         * Strips `?action=all` if present so POST always targets `<BASE_URL>`,
         * optionally appending `token` when a secret is configured.
         */
        fun buildPostBaseUrl(baseUrl: String, secretToken: String = ""): String {
            val trimmed = baseUrl.trim()
            val token = secretToken.trim()
            val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
            val builder = parsed.newBuilder().removeAllQueryParameters("action")
            if (token.isNotEmpty()) {
                builder.setQueryParameter("token", token)
            }
            return builder.build().toString()
        }

        fun isNetworkAvailable(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val activeNetwork = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

        /**
         * Formats numbers strictly as plain English-digit strings (e.g., "5000", "4500.5").
         */
        fun formatNumericString(value: Double): String {
            if (value.isNaN() || value.isInfinite()) return "0"
            val rounded = kotlin.math.round(value * 100.0) / 100.0
            return if (rounded % 1.0 == 0.0) {
                rounded.toLong().toString()
            } else {
                BigDecimal.valueOf(rounded).stripTrailingZeros().toPlainString()
            }
        }

        /**
         * Formats date strictly as DD/MM/YYYY with English digits.
         */
        fun formatEventDateDdMmYyyy(
            sessionDateMillis: Long,
            fallbackMillis: Long = System.currentTimeMillis()
        ): String {
            val millis = if (sessionDateMillis > 0L) sessionDateMillis else fallbackMillis
            return SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date(millis))
        }

        /**
         * Formats session time cleanly in Arabic 12-hour format (e.g., "04:30 م", "10:00 ص").
         */
        fun formatEventTimeArabic(sessionDateMillis: Long): String {
            if (sessionDateMillis <= 0L) return ""
            return SimpleDateFormat("hh:mm a", Locale.US)
                .format(Date(sessionDateMillis))
                .replace("AM", "ص")
                .replace("PM", "م")
        }

        private val OFFER_TIME_SEGMENT_REGEX = Regex(
            """^(?:(?:الوقت|الساعة|الساعه|وقت|time|⏰)\s*[:：\-]?\s*)(\d{1,2}:\d{2}(?:\s*(?:AM|PM|am|pm|ص|م|صباحا|صباحاً|مساء|مساءً))?)$""",
            RegexOption.IGNORE_CASE
        )

        private val INLINE_DATE_TIME_REGEX = Regex(
            """^(\d{1,4}[/\-]\d{1,2}[/\-]\d{1,4})\s*(?:[·•,\-@T]|\s)+\s*(\d{1,2}:\d{2}(?:\s*(?:AM|PM|am|pm|ص|م|صباحا|صباحاً|مساء|مساءً))?)$""",
            RegexOption.IGNORE_CASE
        )

        private fun normalizeTimeToken(raw: String): String {
            var clean = StudioDigits.normalizeToLatin(raw).trim()
            if (clean.isEmpty()) return ""
            clean = clean
                .replace("صباحاً", "AM")
                .replace("صباحا", "AM")
                .replace("مساءً", "PM")
                .replace("مساء", "PM")
                .replace(Regex("""(?<=[\d\s])ص$"""), " AM")
                .replace(Regex("""(?<=[\d\s])م$"""), " PM")
                .replace(Regex("""\s+"""), " ")
                .trim()
            clean = clean.replace(Regex("""(\d)(AM|PM)$""", RegexOption.IGNORE_CASE)) { m ->
                "${m.groupValues[1]} ${m.groupValues[2]}"
            }
            return clean
        }

        private fun isTimeOfferSegment(segment: String): Boolean {
            val norm = StudioDigits.normalizeToLatin(segment).trim()
            return norm.isNotEmpty() && OFFER_TIME_SEGMENT_REGEX.matches(norm)
        }

        /**
         * Extracts an explicit session time embedded in the Sheet `offer` column
         * (e.g. `"باقة الزفاف | الوقت: 06:30 م"` -> `"06:30 PM"`).
         */
        fun extractTimeFromOffer(rawOffer: String): String {
            val trimmed = rawOffer.trim()
            if (trimmed.isEmpty()) return ""
            val segments = trimmed.split("|")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (seg in segments.asReversed()) {
                val norm = StudioDigits.normalizeToLatin(seg).trim()
                val match = OFFER_TIME_SEGMENT_REGEX.matchEntire(norm)
                if (match != null) {
                    return normalizeTimeToken(match.groupValues[1])
                }
            }
            return ""
        }

        /**
         * Builds the exact 13-key map required by the live Apps Script doPost(e).
         */
        fun buildBookingFieldsMap(
            booking: Booking,
            nowMillis: Long = System.currentTimeMillis()
        ): LinkedHashMap<String, String> {
            val fin = ReceiptPricingCalculator.calculate(booking)
            val extras = ReceiptExtrasCodec.parse(booking.extrasSummary)
            val offerText = buildString {
                append(extractPackageNameFromOffer(booking.packageName))
                if (extras.isNotEmpty()) {
                    val extrasStr = extras.joinToString(" + ") { ex ->
                        "${ex.label} (${formatNumericString(ex.price)})"
                    }
                    if (isNotEmpty()) append(" | ")
                    append(extrasStr)
                }
                if (booking.hasExplicitTime && booking.sessionDateMillis > 0L) {
                    val timeStr = formatEventTimeArabic(booking.sessionDateMillis)
                    if (timeStr.isNotBlank()) {
                        if (isNotEmpty()) append(" | ")
                        append("الوقت: ").append(timeStr)
                    }
                }
            }
            val receiptKey = StudioDigits.normalizeToLatin(booking.receiptNumber)
                .trim()
                .ifBlank { booking.id.trim() }

            return linkedMapOf(
                "receiptId" to receiptKey,
                "clientName" to asSheetText(booking.clientName.trim()),
                "phone" to StudioPhoneUtils.formatSheetPhoneColumn(booking.clientPhone, booking.clientPhone2),
                "occasion" to asSheetText(booking.occasionType.trim().ifBlank { booking.packageName.trim() }),
                "eventDate" to if (booking.sessionDateMillis > 0L) formatEventDateDdMmYyyy(booking.sessionDateMillis, nowMillis) else "",
                "location" to asSheetText(booking.location.trim()),
                "totalAmount" to formatNumericString(fin.finalTotal),
                "deposit" to formatNumericString(fin.depositAmount),
                "remaining" to formatNumericString(fin.remaining),
                "photographer" to asSheetText(booking.photographerName.trim()),
                "printCost" to formatNumericString(fin.printCost),
                "netProfit" to formatNumericString(fin.netProfit),
                "offer" to asSheetText(offerText)
            )
        }

        /** A sheet runs text that starts like a formula; the quote makes it stay text there. */
        private fun asSheetText(text: String): String =
            if (text.isNotEmpty() && text[0] in "=+-@\t\r") "'$text" else text

        private fun escapeJsonString(raw: String): String {
            val sb = StringBuilder(raw.length + 16)
            sb.append('"')
            for (ch in raw) {
                when (ch) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\b' -> sb.append("\\b")
                    '\u000C' -> sb.append("\\f")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> {
                        if (ch.code < 0x20) {
                            sb.append(String.format(Locale.US, "\\u%04x", ch.code))
                        } else {
                            sb.append(ch)
                        }
                    }
                }
            }
            sb.append('"')
            return sb.toString()
        }

        /**
         * Pure-JVM UTF-8 JSON serializer outputting ONLY the exact 13 contract keys
         * while preserving Arabic characters directly (no ASCII escaping).
         */
        fun buildBookingPayloadJson(
            booking: Booking,
            nowMillis: Long = System.currentTimeMillis()
        ): String {
            val fields = buildBookingFieldsMap(booking, nowMillis)
            return fields.entries.joinToString(prefix = "{", postfix = "}") { (k, v) ->
                "${escapeJsonString(k)}:${escapeJsonString(v)}"
            }
        }

        fun buildBookingPayload(
            booking: Booking,
            nowMillis: Long = System.currentTimeMillis()
        ): JSONObject = JSONObject(buildBookingPayloadJson(booking, nowMillis))

        /**
         * Builds the explicit deletion payload sent to Google Apps Script `doPost(e)`.
         * Intentionally omits `totalAmount` so older Apps Script deployments safely reject
         * with `"Error: Missing Data"` instead of appending an invalid row.
         */
        fun buildDeleteFieldsMap(
            receiptNumber: String,
            clientName: String = "",
            occasionType: String = "",
            sessionDateMillis: Long = 0L
        ): LinkedHashMap<String, String> {
            val map = LinkedHashMap<String, String>(5)
            map["action"] = "delete"
            map["receiptId"] = StudioDigits.normalizeToLatin(receiptNumber).trim()
            map["clientName"] = clientName.trim()
            map["occasion"] = occasionType.trim()
            map["eventDate"] = if (sessionDateMillis > 0L) formatEventDateDdMmYyyy(sessionDateMillis) else ""
            return map
        }

        fun buildDeletePayloadJson(
            receiptNumber: String,
            clientName: String = "",
            occasionType: String = "",
            sessionDateMillis: Long = 0L
        ): String {
            val fields = buildDeleteFieldsMap(receiptNumber, clientName, occasionType, sessionDateMillis)
            return fields.entries.joinToString(prefix = "{", postfix = "}") { (k, v) ->
                "${escapeJsonString(k)}:${escapeJsonString(v)}"
            }
        }

        /**
         * Evaluates the plain-text response returned by Apps Script `doPost(e)` for `action = "delete"`.
         */
        fun parseDeleteResponse(rawBody: String, httpCode: Int = 200): SheetSyncResult {
            val trimmed = rawBody.trim()
            if (trimmed.equals("Deleted", ignoreCase = true) ||
                trimmed.startsWith("Deleted", ignoreCase = true) ||
                trimmed.equals("Success", ignoreCase = true)
            ) {
                return SheetSyncResult(
                    success = true,
                    message = AppLocalization.tr(
                        "تم حذف الإيصال من Google Sheets وتقويم Google ✓",
                        "Deleted receipt from Google Sheets & Google Calendar ✓"
                    ),
                    httpCode = httpCode
                )
            }
            if (trimmed.equals("NotFound", ignoreCase = true) ||
                trimmed.equals("Not Found", ignoreCase = true)
            ) {
                return SheetSyncResult(
                    success = true,
                    message = AppLocalization.tr(
                        "تم الحذف (الإيصال غير موجود مسبقاً في Google Sheets)",
                        "Deleted (receipt was not present in Google Sheets)"
                    ),
                    httpCode = httpCode
                )
            }
            if (trimmed.equals("Error: Missing Data", ignoreCase = true)) {
                return SheetSyncResult(
                    success = false,
                    message = AppLocalization.tr(
                        "تم الحذف من التطبيق فقط — حدّث كود Google Apps Script ليدعم الحذف من الشيت والتقويم",
                        "Deleted in app only — update Google Apps Script to support Sheet & Calendar deletion"
                    ),
                    httpCode = httpCode
                )
            }
            if (trimmed.startsWith("Error:", ignoreCase = true)) {
                return SheetSyncResult(
                    success = false,
                    message = trimmed,
                    httpCode = httpCode
                )
            }
            val scriptErr = detectScriptError(trimmed)
            if (scriptErr != null) {
                return SheetSyncResult(
                    success = false,
                    message = scriptErr,
                    httpCode = httpCode
                )
            }
            return SheetSyncResult(
                success = false,
                message = trimmed.ifBlank {
                    AppLocalization.tr(
                        "لم يرد Google Sheets بتأكيد الحذف (HTTP $httpCode)",
                        "Google Sheets did not confirm deletion (HTTP $httpCode)"
                    )
                }.take(240),
                httpCode = httpCode
            )
        }

        /**
         * Evaluates the plain-text response returned by the live Apps Script `doPost(e)`:
         * - Trimmed `"Success"` => synced!
         * - Starts with `"Error:"` => not synced, surface exact raw script error!
         * - HTML login wall or any other non-Success response => not synced, surface raw message!
         */
        fun parsePostResponse(rawBody: String, httpCode: Int = 200): SheetSyncResult {
            val trimmed = rawBody.trim()
            if (trimmed.equals("Success", ignoreCase = true)) {
                return SheetSyncResult(
                    success = true,
                    message = AppLocalization.tr("تم الحفظ في Google Sheets بنجاح ✓", "Saved to Google Sheets ✓"),
                    httpCode = httpCode
                )
            }
            if (trimmed.startsWith("Error:", ignoreCase = true)) {
                return SheetSyncResult(
                    success = false,
                    message = trimmed,
                    httpCode = httpCode
                )
            }
            val scriptErr = detectScriptError(trimmed)
            if (scriptErr != null) {
                return SheetSyncResult(
                    success = false,
                    message = scriptErr,
                    httpCode = httpCode
                )
            }
            return SheetSyncResult(
                success = false,
                message = trimmed.ifBlank {
                    AppLocalization.tr("لم يرد Google Sheets بتأكيد Success (HTTP $httpCode)", "Google Sheets did not return Success (HTTP $httpCode)")
                }.take(240),
                httpCode = httpCode
            )
        }

        /**
         * Inspects raw Apps Script response body for login walls, HTML errors,
         * or plain-text `"Error: ..."` responses.
         */
        fun detectScriptError(rawBody: String): String? {
            val trimmed = rawBody.trim()
            if (trimmed.isEmpty()) return null
            val lower = trimmed.lowercase(Locale.US)

            if (lower.contains("accounts.google.com") || lower.contains("servicelogin")) {
                return AppLocalization.tr(
                    "رابط Google Apps Script يتطلب صلاحية وصول عامة (اجعل النشر: Anyone)",
                    "Google Apps Script URL requires public access (Deploy as: Anyone)"
                )
            }
            if (lower.startsWith("<!doctype html") || lower.startsWith("<html")) {
                val snippet = trimmed.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().take(180)
                return AppLocalization.tr(
                    "استجابة غير صالحة من Google Apps Script: $snippet",
                    "Invalid response from Google Apps Script: $snippet"
                )
            }
            if (lower.startsWith("error:") ||
                lower.startsWith("error ") ||
                lower.startsWith("exception") ||
                lower.startsWith("typeerror") ||
                lower.startsWith("referenceerror") ||
                lower.startsWith("syntaxerror") ||
                lower.contains("script function not found")
            ) {
                return trimmed.take(260)
            }
            if (trimmed.startsWith("{")) {
                val parsed = runCatching { MinimalJsonParser(trimmed).parseValue() as? Map<*, *> }.getOrNull()
                if (parsed != null) {
                    val errorVal = parsed["error"]?.toString()?.trim().orEmpty()
                    val okVal = parsed["ok"]
                    val successVal = parsed["success"]
                    if (okVal == false || successVal == false || (errorVal.isNotEmpty() && okVal != true && successVal != true)) {
                        return errorVal.ifBlank { parsed["message"]?.toString()?.trim().orEmpty() }.ifBlank { trimmed.take(240) }
                    }
                }
            }
            return null
        }

        /**
         * Pure-JVM crash-proof parser for the live Apps Script `GET <BASE_URL>?action=all` response:
         * ```json
         * {
         *   "nextReceiptId": 1005,
         *   "bookings": [
         *     {
         *       "receiptId": "1001",
         *       "clientName": "...",
         *       "phone": "...",
         *       "occasion": "...",
         *       "eventDate": "28/11/2026",
         *       "location": "...",
         *       "totalAmount": "5000",
         *       "deposit": "1000",
         *       "remaining": "4000",
         *       "photographer": "...",
         *       "printCost": "500",
         *       "netProfit": "4500",
         *       "calendarStatus": "...",
         *       "offer": "..."
         *     }
         *   ]
         * }
         * ```
         */
        fun parseBookingsFromSheetResponse(
            rawBody: String,
            userId: String = ""
        ): SheetFetchResult {
            val scriptErr = detectScriptError(rawBody)
            if (scriptErr != null) {
                return SheetFetchResult(success = false, message = scriptErr)
            }

            val trimmed = rawBody.trim()
            if (trimmed.isEmpty()) {
                return SheetFetchResult(
                    success = false,
                    message = AppLocalization.tr("استجابة فارغة من Google Sheets", "Empty response from Google Sheets")
                )
            }

            val parsed = runCatching { MinimalJsonParser(trimmed).parseValue() }.getOrElse { ex ->
                return SheetFetchResult(
                    success = false,
                    message = AppLocalization.tr(
                        "تعذر قراءة استجابة Google Sheets: ${ex.message ?: trimmed.take(140)}",
                        "Could not parse Google Sheets response: ${ex.message ?: trimmed.take(140)}"
                    )
                )
            }

            var nextReceiptId: Long? = null
            val rawRows: List<Map<String, Any?>> = when (parsed) {
                is Map<*, *> -> {
                    val map = parsed.entries.associate { (k, v) -> k.toString() to v }
                    nextReceiptId = parseOptionalPositiveLong(map["nextReceiptId"])
                    val listCandidate = map["bookings"] as? List<*>
                        ?: map["rows"] as? List<*>
                        ?: map["data"] as? List<*>
                    if (listCandidate == null && nextReceiptId == null) {
                        val statusHint = map["status"]?.toString()
                            ?: map["message"]?.toString()
                            ?: map["code"]?.toString()
                            ?: trimmed.take(140)
                        return SheetFetchResult(
                            success = false,
                            message = AppLocalization.tr(
                                "استجابة غير متوقعة من Google Sheets: $statusHint",
                                "Unexpected response from Google Sheets: $statusHint"
                            )
                        )
                    }
                    listCandidate?.mapNotNull { item ->
                        (item as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }
                    }.orEmpty()
                }
                is List<*> -> parsed.mapNotNull { item ->
                    (item as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v }
                }
                else -> {
                    return SheetFetchResult(
                        success = false,
                        message = AppLocalization.tr(
                            "استجابة غير صالحة من Google Sheets",
                            "Invalid response format from Google Sheets"
                        )
                    )
                }
            }

            val rows = rawRows.mapIndexedNotNull { idx, row -> readLiveRow(row, userId, idx) }
            val bookings = rows.map { it.booking }
            val nextSuffix = nextReceiptId?.let {
                AppLocalization.tr(" (رقم الإيصال التالي: #$it)", " (Next receipt: #$it)")
            }.orEmpty()
            return SheetFetchResult(
                success = true,
                bookings = bookings,
                rows = rows,
                rowCount = bookings.size,
                nextReceiptId = nextReceiptId,
                message = AppLocalization.tr(
                    "تم الاتصال بـ Google Sheets بنجاح ✓ — تم تحميل ${bookings.size} حجز$nextSuffix",
                    "Connected to Google Sheets ✓ — loaded ${bookings.size} booking(s)$nextSuffix"
                )
            )
        }

        private fun parseOptionalPositiveLong(raw: Any?): Long? {
            if (raw == null) return null
            if (raw is Number) {
                val v = raw.toLong()
                return if (v > 0L) v else null
            }
            val norm = StudioDigits.normalizeToLatin(raw.toString()).trim()
            val v = norm.toLongOrNull() ?: norm.toDoubleOrNull()?.toLong()
            return if (v != null && v > 0L) v else null
        }

        private fun strField(row: Map<String, Any?>, key: String): String =
            row[key]?.toString()?.trim().orEmpty().let {
                if (it.length > 1 && it[0] == '\'' && it[1] in "=+-@") it.drop(1) else it
            }

        fun extractPackageNameFromOffer(offer: String, existingPackageName: String = ""): String {
            val trimmedOffer = offer.trim()
            val trimmedExisting = existingPackageName.trim()
            if (trimmedOffer.isBlank()) return trimmedExisting.take(120)
            if (trimmedExisting.isNotBlank()) {
                if (trimmedOffer.equals(trimmedExisting, ignoreCase = true) ||
                    trimmedOffer.startsWith("$trimmedExisting |") ||
                    trimmedOffer.startsWith("$trimmedExisting|")
                ) {
                    return trimmedExisting.take(120)
                }
            }
            val baseSegment = trimmedOffer.substringBefore(" | ").substringBefore("|").trim()
            if (isTimeOfferSegment(baseSegment)) {
                return trimmedExisting.take(120)
            }
            return baseSegment.ifBlank { trimmedOffer }.take(120)
        }

        private val PAREN_EXTRA_REGEX = Regex("""^(.*?)\s*\(([^()]+)\)\s*$""")

        /**
         * Parses extras serialized in Sheet's `offer` column after the first `|` delimiter,
         * supporting both `"label (500) + label2 (300)"` and `"label:500 | label2:300"`,
         * while ignoring embedded session time markers (`"الوقت: 06:30 م"`).
         */
        private val EXTRAS_PLUS_SEPARATOR_REGEX = Regex("""(?<=\))\s*\+\s*""")

        fun parseExtrasFromOffer(rawOffer: String): List<ReceiptExtra> {
            val trimmed = rawOffer.trim()
            val pipeIdx = trimmed.indexOf('|')
            if (pipeIdx < 0) return emptyList()
            val tail = trimmed.substring(pipeIdx + 1).trim()
            if (tail.isBlank()) return emptyList()
            val pipeSegments = tail.split("|")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !isTimeOfferSegment(it) }
            val segments = pipeSegments.flatMap { seg ->
                if (seg.contains(")") && seg.contains("+")) {
                    EXTRAS_PLUS_SEPARATOR_REGEX.split(seg)
                } else {
                    listOf(seg)
                }
            }.map { it.trim() }.filter { it.isNotEmpty() && !isTimeOfferSegment(it) }
            return segments.mapNotNull { seg ->
                val parenMatch = PAREN_EXTRA_REGEX.matchEntire(seg)
                if (parenMatch != null) {
                    val label = parenMatch.groupValues[1].trim()
                    val price = StudioDigits.parseNumberOrZero(parenMatch.groupValues[2])
                    if (label.isNotBlank()) ReceiptExtra(label, price) else null
                } else {
                    val colonIdx = seg.lastIndexOf(':')
                    if (colonIdx > 0) {
                        val label = seg.substring(0, colonIdx).trim()
                        val price = StudioDigits.parseNumberOrZero(seg.substring(colonIdx + 1))
                        if (label.isNotBlank()) ReceiptExtra(label, price) else null
                    } else {
                        ReceiptExtra(seg, 0.0)
                    }
                }
            }
        }

        private fun hasPlausibleYear(date: Date): Boolean =
            Calendar.getInstance().apply { time = date }.get(Calendar.YEAR) in 2000..2100

        private fun isSheetErrorOrPlaceholder(raw: Any?): Boolean {
            if (raw == null) return true
            val str = raw.toString().trim()
            if (str.isEmpty() || str == "-" || str == "--" || str.equals("NaN", ignoreCase = true)) return true
            if (str.startsWith("#")) return true
            return false
        }

        private fun readLiveRow(row: Map<String, Any?>, userId: String, rowIndex: Int): SheetBookingRow? {
            val receiptId = StudioDigits.normalizeToLatin(strField(row, "receiptId")).trim().take(40)
            val clientName = strField(row, "clientName").take(100)

            // Ignore completely empty rows
            if (receiptId.isBlank() && clientName.isBlank()) return null

            val provided = LinkedHashSet<SheetField>()
            val unreadable = LinkedHashMap<SheetField, ImportText>()

            val phoneText = strField(row, "phone")
            val secondPhoneText = strField(row, "phone2").ifBlank { strField(row, "secondaryPhone") }
            val phoneCell = listOf(phoneText, secondPhoneText).filter { it.isNotBlank() }.joinToString(" / ")
            val phoneRead = ImportPhones.parse(phoneCell)
            when (phoneRead) {
                is CellRead.Value -> provided += SheetField.PHONE
                is CellRead.Bad -> unreadable[SheetField.PHONE] = phoneRead.reason
                CellRead.Blank -> Unit
            }
            val phones = phoneRead.valueOrNull().orEmpty()
            val occasion = strField(row, "occasion").take(80)
            val rawOffer = strField(row, "offer")
            val offerPackage = extractPackageNameFromOffer(rawOffer)
            val parsedExtras = parseExtrasFromOffer(rawOffer)
            val extrasSummary = ReceiptExtrasCodec.serialize(parsedExtras)
            val extrasTotal = ReceiptExtrasCodec.sumPrice(parsedExtras)
            val location = strField(row, "location").take(200)
            val photographer = strField(row, "photographer").take(100)
            val calendarStatus = strField(row, "calendarStatus").take(120)
            val statusHint = listOf(strField(row, "status"), calendarStatus)
                .filter { it.isNotBlank() }
                .joinToString(" ")

            val eventDateRaw = strField(row, "eventDate")
            val explicitTimeColumn = strField(row, "eventTime")
                .ifBlank { strField(row, "sessionTime") }
                .ifBlank { strField(row, "time") }
                .ifBlank { strField(row, "الوقت") }
            val resolvedTimeRaw = explicitTimeColumn.ifBlank { extractTimeFromOffer(rawOffer) }
            val parsedTimeHm = parseTimeHoursMinutes(resolvedTimeRaw)
            val sessionMillis = parseSessionMillis(eventDateRaw, if (parsedTimeHm != null) resolvedTimeRaw else "")
            val hasExplicitTime = hasExplicitTimeInRawDate(eventDateRaw) || parsedTimeHm != null

            when (val date = readSheetDate(eventDateRaw, sessionMillis)) {
                is CellRead.Value -> provided += SheetField.DATE
                is CellRead.Bad -> unreadable[SheetField.DATE] = date.reason
                CellRead.Blank -> Unit
            }

            fun money(field: SheetField): Double = when (val read = ImportMoney.parse(row[field.key])) {
                is CellRead.Value -> read.value.also { provided += field }
                is CellRead.Bad -> 0.0.also { unreadable[field] = read.reason }
                CellRead.Blank -> 0.0
            }

            val totalRaw = money(SheetField.TOTAL)
            val deposit = money(SheetField.DEPOSIT)
            val printCost = money(SheetField.PRINT_COST)
            val explicitPhotoFee = money(SheetField.PHOTO_FEE)
            val remainingRaw = ImportMoney.parse(row["remaining"]).valueOrNull() ?: 0.0
            val netProfitRaw = row["netProfit"]
            val netProfit = StudioDigits.parseNumberOrZero(netProfitRaw)

            val totalAmount = when {
                totalRaw > 0.0 -> totalRaw
                SheetField.TOTAL !in unreadable && deposit + remainingRaw > 0.0 -> deposit + remainingRaw
                else -> 0.0
            }

            // Preserve netProfit from Sheet via photographerFee only when netProfit is a real positive
            // number (never fabricating photographer debt from #VALUE!/#REF!/0 unfilled formula cells,
            // and never misinterpreting legacy `remaining - printCost` sheet formulas).
            val hasValidNetProfit = !isSheetErrorOrPlaceholder(netProfitRaw) && netProfit > 0.0
            val impliedPhotoFee = when {
                explicitPhotoFee > 0.0 -> explicitPhotoFee
                hasValidNetProfit && totalAmount > 0.0 -> {
                    val remainingMinusPrint = (remainingRaw - printCost).coerceAtLeast(0.0)
                    if (deposit > 0.0 && abs(netProfit - remainingMinusPrint) < 0.01) {
                        0.0
                    } else {
                        (totalAmount - printCost - netProfit).coerceAtLeast(0.0)
                    }
                }
                else -> 0.0
            }

            val status = parseCalendarOrBookingStatus(statusHint, totalAmount, deposit, sessionMillis)
            val displayPackage = offerPackage.ifBlank { occasion.ifBlank { "جلسة تصوير" } }
            // Sorting the sheet moves a row without a receipt, so its number comes from what it says, not where it is.
            val finalReceiptId = receiptId.ifBlank {
                val day = if (sessionMillis > 0L) formatEventDateDdMmYyyy(sessionMillis) else eventDateRaw
                val phoneKey = phones.firstOrNull()?.let { StudioPhoneUtils.comparisonKey(it) } ?: phoneCell
                "SH-%09d".format(Locale.US, stableHash("${StudioArabicSearch.normalize(clientName)}|$day|$phoneKey|$occasion") % 1_000_000_000L)
            }
            val legacyReceipt = if (receiptId.isNotBlank()) "" else {
                val oldPhone = StudioPhoneUtils.splitBookingPhones(phoneText, secondPhoneText).first
                val fingerprint = "$clientName|$eventDateRaw|$oldPhone|$occasion|$rowIndex"
                "SH-${(fingerprint.hashCode() and 0x7FFFFFFF) % 900000 + 100000}"
            }

            if (clientName.isNotBlank()) provided += SheetField.CLIENT
            if (occasion.isNotBlank()) provided += SheetField.OCCASION
            if (location.isNotBlank()) provided += SheetField.LOCATION
            if (photographer.isNotBlank()) provided += SheetField.PHOTOGRAPHER
            if (rawOffer.isNotBlank()) provided += SheetField.OFFER
            // Only words that say the order ended count; a past date alone is the app's own business.
            if (parseCalendarOrBookingStatus(statusHint, 0.0, 0.0, 0L).let { it == BookingStatus.CANCELLED || it == BookingStatus.COMPLETED }) {
                provided += SheetField.STATUS
            }

            val booking = Booking(
                id = "",
                userId = userId,
                receiptNumber = finalReceiptId,
                clientName = clientName.ifBlank { "عميل #$finalReceiptId" },
                clientPhone = phones.getOrElse(0) { "" }.take(30),
                clientPhone2 = phones.getOrElse(1) { "" }.take(30),
                notes = phones.drop(2).takeIf { it.isNotEmpty() }?.joinToString(" / ", prefix = "أرقام تانية: ").orEmpty(),
                occasionType = occasion,
                packageName = displayPackage,
                sessionDateMillis = sessionMillis,
                hasExplicitTime = hasExplicitTime,
                location = location,
                totalAmount = totalAmount,
                depositAmount = deposit,
                extrasSummary = extrasSummary,
                extrasTotal = extrasTotal,
                photographerName = photographer,
                printCost = printCost,
                photographerFee = impliedPhotoFee,
                status = status.name,
                reminderMinutesBefore = 1440L,
                followUpNote = calendarStatus,
                pendingSync = false,
                syncedToSheet = true
            )
            return SheetBookingRow(
                booking = booking,
                rowNumber = rowIndex + 2,
                hasOwnReceipt = receiptId.isNotBlank(),
                provided = provided,
                unreadable = unreadable,
                raw = SheetField.entries.associateWith { strField(row, it.key) } + (SheetField.PHONE to phoneCell),
                legacyReceipt = legacyReceipt
            )
        }

        /** Whether the date cell is empty, understood, or something the person must fix. */
        private fun readSheetDate(raw: String, millis: Long): CellRead<Long> {
            if (millis > 0L) return CellRead.Value(millis)
            return when (val read = ImportDates.parse(raw, DateOrder.DAY_FIRST)) {
                DateRead.Blank -> CellRead.Blank
                is DateRead.Bad -> CellRead.Bad(read.reason)
                else -> CellRead.Bad(ImportText("«$raw» مش تاريخ واضح", "“$raw” is not a clear date"))
            }
        }

        /** FNV-1a: the same words give the same number on every phone. */
        private fun stableHash(text: String): Long {
            var hash = -0x340d631b7bdddcdbL
            for (ch in text) {
                hash = hash xor ch.code.toLong()
                hash *= 0x100000001b3L
            }
            return hash and Long.MAX_VALUE
        }

        private val ISO_UTC_MIDNIGHT_REGEX =
            Regex("""^\d{4}-\d{2}-\d{2}T00:00(?::00(?:\.\d{1,3})?)?Z$""", RegexOption.IGNORE_CASE)

        private val ISO_SHEETS_TIME_EPOCH_REGEX =
            Regex("""^1899-12-(?:29|30|31)T(\d{2}):(\d{2})(?::\d{2}(?:\.\d{1,3})?)?Z$""", RegexOption.IGNORE_CASE)

        private fun isLocalMidnightUtcIso(cleanIso: String): Boolean {
            if (!cleanIso.endsWith("Z", ignoreCase = true) || !cleanIso.contains("T")) return false
            val utcPatterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
            for (pat in utcPatterns) {
                val parsed = runCatching {
                    SimpleDateFormat(pat, Locale.US).apply {
                        isLenient = false
                        timeZone = TimeZone.getTimeZone("UTC")
                    }.parse(cleanIso)
                }.getOrNull() ?: continue
                val localCal = Calendar.getInstance().apply { time = parsed }
                if (localCal.get(Calendar.HOUR_OF_DAY) == 0 &&
                    localCal.get(Calendar.MINUTE) == 0 &&
                    localCal.get(Calendar.SECOND) == 0
                ) {
                    return true
                }
            }
            return false
        }

        private fun parseTimeHoursMinutes(rawTime: String): Pair<Int, Int>? {
            val trimmed = StudioDigits.normalizeToLatin(rawTime).trim()
            if (trimmed.isEmpty()) return null
            ISO_SHEETS_TIME_EPOCH_REGEX.matchEntire(trimmed)?.let { m ->
                val utcFmt = SimpleDateFormat(
                    if (trimmed.contains('.')) "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'" else "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    Locale.US
                ).apply { timeZone = TimeZone.getTimeZone("UTC") }
                val parsed = runCatching { utcFmt.parse(trimmed) }.getOrNull()
                if (parsed != null) {
                    val localCal = Calendar.getInstance().apply { time = parsed }
                    return localCal.get(Calendar.HOUR_OF_DAY) to localCal.get(Calendar.MINUTE)
                }
            }
            val cleanTime = normalizeTimeToken(trimmed)
            if (cleanTime.isEmpty() || !cleanTime.contains(":")) return null
            val hasMeridiem = cleanTime.contains("AM", ignoreCase = true) ||
                cleanTime.contains("PM", ignoreCase = true)
            val timeFormats = if (hasMeridiem) {
                listOf("hh:mm:ss a", "h:mm:ss a", "hh:mm a", "h:mm a")
            } else {
                listOf("HH:mm:ss", "H:mm:ss", "HH:mm", "H:mm")
            }
            for (tp in timeFormats) {
                val tDate = runCatching {
                    SimpleDateFormat(tp, Locale.US).apply { isLenient = false }.parse(cleanTime)
                }.getOrNull()
                if (tDate != null) {
                    val tCal = Calendar.getInstance().apply { time = tDate }
                    return tCal.get(Calendar.HOUR_OF_DAY) to tCal.get(Calendar.MINUTE)
                }
            }
            return null
        }

        /**
         * Returns true only if [dateRaw] carries a meaningful non-placeholder time of day.
         * ISO midnight strings emitted by Google Apps Script (`yyyy-MM-ddT00:00:00.000Z` or
         * local-timezone midnight like `2026-11-27T22:00:00.000Z` in Africa/Cairo) represent
         * date-only sheet cells and intentionally return false.
         */
        fun hasExplicitTimeInRawDate(dateRaw: String): Boolean {
            val clean = StudioDigits.normalizeToLatin(dateRaw).trim()
            if (clean.isEmpty() || !clean.contains(":")) return false
            if (ISO_UTC_MIDNIGHT_REGEX.matches(clean)) return false
            if (isLocalMidnightUtcIso(clean)) return false
            return true
        }

        private fun parseCalendarOrBookingStatus(
            calendarStatus: String,
            totalAmount: Double,
            deposit: Double,
            sessionMillis: Long,
            nowMillis: Long = System.currentTimeMillis()
        ): BookingStatus {
            val norm = calendarStatus.trim().lowercase(Locale.US)
            return when {
                norm.contains("cancel") || norm.contains("ملغ") -> BookingStatus.CANCELLED
                norm.contains("complet") || norm.contains("مكتمل") || norm.contains("تم التسليم") ||
                    norm.contains("منته") || norm.contains("انته") ||
                    norm.contains("finished") || norm.contains("done") -> BookingStatus.COMPLETED
                sessionMillis > 0L && sessionMillis < BookingAutoLifecycleLogic.startOfTodayMillis(nowMillis) -> BookingStatus.COMPLETED
                norm.contains("progress") || norm.contains("جاري") -> BookingStatus.IN_PROGRESS
                deposit > 0.0 -> BookingStatus.CONFIRMED
                else -> BookingStatus.PENDING
            }
        }

        /**
         * Parses `DD/MM/YYYY` strictly first (handling English & Arabic-Indic digits),
         * with safe fallbacks for ISO dates (`yyyy-MM-dd` / ISO-8601) and epoch millis.
         */
        fun parseSessionMillis(dateRaw: String, timeRaw: String = ""): Long {
            val normalizedRaw = StudioDigits.normalizeToLatin(dateRaw).trim()
            if (normalizedRaw.isEmpty()) return 0L

            normalizedRaw.toLongOrNull()?.let { num ->
                if (num > 1_000_000_000_000L) return num
                if (num > 1_000_000_000L) return num * 1000L
            }

            val inlineMatch = INLINE_DATE_TIME_REGEX.matchEntire(normalizedRaw)
            val cleanDate = inlineMatch?.groupValues?.get(1)?.trim() ?: normalizedRaw
            val inlineTime = inlineMatch?.groupValues?.get(2)?.trim().orEmpty()

            // Strictly prioritize DD/MM/YYYY as required by the live Apps Script contract
            val dateFormats = listOf(
                "dd/MM/yyyy",
                "d/M/yyyy",
                "dd-MM-yyyy",
                "d-M-yyyy",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm",
                "yyyy-MM-dd",
                "yyyy/MM/dd"
            )
            var parsedDate: Date? = null
            var matchedPattern = ""
            for (pattern in dateFormats) {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    if (pattern.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }
                // "15/08/26" fits dd/MM/yyyy as the year 26, so the year is checked too.
                parsedDate = runCatching { fmt.parse(cleanDate) }.getOrNull()?.takeIf { hasPlausibleYear(it) }
                if (parsedDate != null) {
                    matchedPattern = pattern
                    break
                }
            }
            if (parsedDate == null) {
                val serial = normalizedRaw.toDoubleOrNull()?.takeIf { ImportDates.isLikelySerial(it) }?.let { ImportDates.fromExcelSerial(it) }
                val read = serial ?: (ImportDates.parse(cleanDate, DateOrder.DAY_FIRST) as? DateRead.Value)?.date ?: return 0L
                parsedDate = Date(read.toMillis())
                if (read.hasTime) return parsedDate.time
            }

            val isUtcMidnightPlaceholder = matchedPattern.endsWith("'Z'") && ISO_UTC_MIDNIGHT_REGEX.matches(cleanDate)
            val cal = if (isUtcMidnightPlaceholder) {
                // Preserve exact UTC calendar Y/M/D into local calendar at noon so timezone offsets never shift day
                val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { time = parsedDate }
                Calendar.getInstance().apply {
                    set(utcCal.get(Calendar.YEAR), utcCal.get(Calendar.MONTH), utcCal.get(Calendar.DAY_OF_MONTH), 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
            } else {
                Calendar.getInstance().apply { time = parsedDate }
            }

            val parsedHm = parseTimeHoursMinutes(timeRaw.ifBlank { inlineTime })
            var appliedExplicitTime = false
            if (parsedHm != null) {
                cal.set(Calendar.HOUR_OF_DAY, parsedHm.first)
                cal.set(Calendar.MINUTE, parsedHm.second)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                appliedExplicitTime = true
            }
            if (!appliedExplicitTime && !hasExplicitTimeInRawDate(normalizedRaw)) {
                cal.set(Calendar.HOUR_OF_DAY, 12)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }

    /**
     * Whether the studio's script is the newer one (google-sheet/Code.gs): it takes the password inside the
     * request, never in the link, and accepts orders with a zero total. Asked once per link. A script that
     * does not know the question answers with an error and changes nothing. Null when it could not be reached or
     * the answer is not a script's (a web page, a server error): the password must not go into a link only
     * because something went wrong. The newer script answers this whatever the password, so a wrong one is
     * never mistaken for the older script. The older one is asked again after a while, in case it was replaced.
     */
    suspend fun isNewScript(endpointUrl: String, secretToken: String): Boolean? = withContext(Dispatchers.IO) {
        val url = buildPostBaseUrl(endpointUrl)
        newScripts[url]?.let { (isNew, until) -> if (System.currentTimeMillis() < until) return@withContext isNew }
        runCatching {
            httpClient.newCall(sheetPost(url, """{"action":"hello"}""", secretToken.trim(), newScript = true)).execute().use { response ->
                val answer = response.body?.string().orEmpty().trim()
                val api = runCatching { (MinimalJsonParser(answer).parseValue() as? Map<*, *>)?.get("api") }.getOrNull()
                val isNew = (api as? Number)?.let { it.toInt() >= 2 } == true
                if (!response.isSuccessful || (!isNew && (answer.isEmpty() || answer.startsWith("<")))) return@use null
                newScripts[url] = isNew to if (isNew) Long.MAX_VALUE else System.currentTimeMillis() + OLD_SCRIPT_BELIEVED_MS
                isNew
            }
        }.getOrNull()
    }

    private fun unreachable() = AppLocalization.tr(
        "Error: تعذر الاتصال بـ Google Sheets — راجع النت وجرّب تاني",
        "Error: Could not reach Google Sheets — check the internet and try again"
    )

    /** [payloadJson] with the password added inside it for the newer script, in the link for the older one. */
    private fun sheetPost(endpointUrl: String, payloadJson: String, secret: String, newScript: Boolean): Request {
        val body = if (newScript) payloadJson.dropLast(1) + ",\"token\":${escapeJsonString(secret)}}" else payloadJson
        return Request.Builder()
            .url(buildPostBaseUrl(endpointUrl, if (newScript) "" else secret))
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Charset", "utf-8")
            .apply { if (secret.isNotEmpty() && !newScript) header("X-Studio-Token", secret) }
            .post(body.toRequestBody(JSON_UTF8_MEDIA_TYPE))
            .build()
    }

    suspend fun syncBooking(
        endpointUrl: String,
        booking: Booking,
        profile: StudioProfile = StudioProfile()
    ): SheetSyncResult = withContext(Dispatchers.IO) {
        val secret = profile.googleSheetsSecret.trim()
        val cleanUrl = buildPostBaseUrl(endpointUrl)
        if (!isValidAppsScriptUrl(cleanUrl)) {
            return@withContext SheetSyncResult(
                success = false,
                message = AppLocalization.tr(
                    "رابط Google Apps Script غير صالح (يجب أن يبدأ بـ https://)",
                    "Invalid Google Apps Script URL (must start with https://)"
                )
            )
        }
        if (booking.clientName.trim().isEmpty()) {
            return@withContext SheetSyncResult(
                success = false,
                message = AppLocalization.tr(
                    "Error: اسم العميل مطلوب للحفظ في Google Sheets",
                    "Error: Client name is required to save to Google Sheets"
                )
            )
        }
        val fin = ReceiptPricingCalculator.calculate(booking)
        val newScript = isNewScript(cleanUrl, secret) ?: return@withContext SheetSyncResult(false, unreachable())
        if (fin.finalTotal <= 0.0 && !newScript) {
            return@withContext SheetSyncResult(
                success = false,
                message = AppLocalization.tr(
                    "Error: إجمالي المبلغ يجب أن يكون أكبر من صفر للحفظ في Google Sheets",
                    "Error: Total amount must be greater than zero to save to Google Sheets"
                )
            )
        }

        val payloadJson = buildBookingPayloadJson(booking)
        val request = sheetPost(cleanUrl, payloadJson, secret, newScript)

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    val detail = readableServerDetail(bodyText)
                    return@use SheetSyncResult(
                        success = false,
                        message = AppLocalization.tr(
                            "Error: فشل الحفظ في Google Sheets (${response.code}): $detail",
                            "Error: Failed to save to Google Sheets (${response.code}): $detail"
                        ),
                        httpCode = response.code
                    )
                }
                parsePostResponse(bodyText, response.code)
            }
        }.getOrElse { ex ->
            SheetSyncResult(
                success = false,
                message = unreachable()
            )
        }
    }

    /**
     * Permanently deletes the booking row from Google Sheets and its matching event
     * from Google Calendar via `POST` with `action = "delete"`.
     */
    suspend fun deleteBooking(
        endpointUrl: String,
        receiptNumber: String,
        clientName: String = "",
        occasionType: String = "",
        sessionDateMillis: Long = 0L,
        profile: StudioProfile = StudioProfile()
    ): SheetSyncResult = withContext(Dispatchers.IO) {
        val secret = profile.googleSheetsSecret.trim()
        val cleanUrl = buildPostBaseUrl(endpointUrl)
        if (!isValidAppsScriptUrl(cleanUrl)) {
            return@withContext SheetSyncResult(
                success = false,
                message = AppLocalization.tr(
                    "رابط Google Apps Script غير صالح (يجب أن يبدأ بـ https://)",
                    "Invalid Google Apps Script URL (must start with https://)"
                )
            )
        }
        val cleanReceiptId = StudioDigits.normalizeToLatin(receiptNumber).trim()
        if (cleanReceiptId.isEmpty()) {
            return@withContext SheetSyncResult(
                success = false,
                message = AppLocalization.tr(
                    "Error: رقم الإيصال غير متوفر للحذف من Google Sheets",
                    "Error: Receipt number is missing for Google Sheets deletion"
                )
            )
        }

        val newScript = isNewScript(cleanUrl, secret) ?: return@withContext SheetSyncResult(false, unreachable())
        val payloadJson = buildDeletePayloadJson(
            receiptNumber = cleanReceiptId,
            clientName = clientName,
            occasionType = occasionType,
            sessionDateMillis = sessionDateMillis
        )
        val request = sheetPost(cleanUrl, payloadJson, secret, newScript)

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    val detail = readableServerDetail(bodyText)
                    return@use SheetSyncResult(
                        success = false,
                        message = AppLocalization.tr(
                            "Error: فشل الحذف من Google Sheets (${response.code}): $detail",
                            "Error: Failed to delete from Google Sheets (${response.code}): $detail"
                        ),
                        httpCode = response.code
                    )
                }
                parseDeleteResponse(bodyText, response.code)
            }
        }.getOrElse { ex ->
            SheetSyncResult(
                success = false,
                message = AppLocalization.tr(
                    "Error: تعذر الاتصال بـ Google Sheets للحذف — راجع النت وجرّب تاني",
                    "Error: Could not reach Google Sheets to delete — check the internet and try again"
                )
            )
        }
    }

    /**
     * Calls `GET <BASE_URL>?action=all` with automatic 302 redirect handling
     * to fetch `nextReceiptId` and all existing `bookings` from the live Google Sheet.
     */
    suspend fun fetchAllBookings(
        endpointUrl: String,
        userId: String = "",
        secretToken: String = ""
    ): SheetFetchResult = withContext(Dispatchers.IO) {
        val cleanBase = endpointUrl.trim()
        if (!isValidAppsScriptUrl(cleanBase)) {
            return@withContext SheetFetchResult(
                success = false,
                message = AppLocalization.tr(
                    "يرجى إدخال رابط Google Apps Script صالح في الإعدادات أولاً",
                    "Please enter a valid Google Apps Script URL in Settings first"
                )
            )
        }

        val secret = secretToken.trim()
        val newScript = isNewScript(cleanBase, secret) ?: return@withContext SheetFetchResult(false, message = unreachable())
        val request = if (newScript) {
            sheetPost(cleanBase, """{"action":"all"}""", secret, newScript = true)
        } else {
            Request.Builder()
                .url(buildFetchAllUrl(cleanBase, secret))
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Charset", "utf-8")
                .apply { if (secret.isNotEmpty()) header("X-Studio-Token", secret) }
                .get()
                .build()
        }

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val bodyText = response.body?.string().orEmpty().trim()
                if (!response.isSuccessful) {
                    val detail = readableServerDetail(bodyText)
                    return@use SheetFetchResult(
                        success = false,
                        message = AppLocalization.tr(
                            "Error: فشل جلب البيانات من Google Sheets (HTTP ${response.code}): $detail",
                            "Error: Failed to fetch data from Google Sheets (HTTP ${response.code}): $detail"
                        ),
                        httpCode = response.code
                    )
                }
                parseBookingsFromSheetResponse(bodyText, userId).copy(httpCode = response.code)
            }
        }.getOrElse { ex ->
            SheetFetchResult(
                success = false,
                message = AppLocalization.tr(
                    "Error: تعذر الوصول إلى Google Sheets — راجع النت وجرّب تاني",
                    "Error: Could not reach Google Sheets — check the internet and try again"
                )
            )
        }
    }

    suspend fun testConnection(endpointUrl: String, secretToken: String = ""): SheetSyncResult {
        val fetch = fetchAllBookings(endpointUrl, secretToken = secretToken)
        return SheetSyncResult(
            success = fetch.success,
            message = fetch.message,
            httpCode = fetch.httpCode
        )
    }
}

/**
 * Lightweight, zero-dependency, pure-JVM RFC 8259 JSON parser so Sheet parsing works
 * identically in Android runtime and pure-JVM unit tests without Android JSON stubs.
 */
private class MinimalJsonParser(private val src: String) {
    private var idx = 0

    fun parseValue(): Any? {
        skipWhitespace()
        if (idx >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (src[idx]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> parseLiteral("true", true)
            'f' -> parseLiteral("false", false)
            'n' -> parseLiteral("null", null)
            else -> parseNumber()
        }
    }

    private fun parseObject(): LinkedHashMap<String, Any?> {
        expect('{')
        val map = LinkedHashMap<String, Any?>()
        skipWhitespace()
        if (peek() == '}') {
            idx++
            return map
        }
        while (true) {
            skipWhitespace()
            val key = parseString()
            skipWhitespace()
            expect(':')
            val value = parseValue()
            map[key] = value
            skipWhitespace()
            when (peek()) {
                ',' -> idx++
                '}' -> {
                    idx++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at index $idx")
            }
        }
    }

    private fun parseArray(): List<Any?> {
        expect('[')
        val list = ArrayList<Any?>()
        skipWhitespace()
        if (peek() == ']') {
            idx++
            return list
        }
        while (true) {
            list.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> idx++
                ']' -> {
                    idx++
                    return list
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at index $idx")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (idx < src.length) {
            val c = src[idx++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (idx >= src.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = src[idx++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            val hex = src.substring(idx, (idx + 4).coerceAtMost(src.length))
                            sb.append(hex.toInt(16).toChar())
                            idx += 4
                        }
                        else -> sb.append(esc)
                    }
                }
                else -> sb.append(c)
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun parseLiteral(literal: String, value: Any?): Any? {
        if (src.startsWith(literal, idx)) {
            idx += literal.length
            return value
        }
        throw IllegalArgumentException("Unexpected token at index $idx")
    }

    private fun parseNumber(): Number {
        val start = idx
        if (peek() == '-') idx++
        while (idx < src.length && src[idx] in '0'..'9') idx++
        var isFloat = false
        if (peek() == '.') {
            isFloat = true
            idx++
            while (idx < src.length && src[idx] in '0'..'9') idx++
        }
        if (peek() == 'e' || peek() == 'E') {
            isFloat = true
            idx++
            if (peek() == '+' || peek() == '-') idx++
            while (idx < src.length && src[idx] in '0'..'9') idx++
        }
        val numStr = src.substring(start, idx)
        if (numStr.isEmpty()) throw IllegalArgumentException("Invalid number at index $start")
        return if (isFloat) numStr.toDouble() else numStr.toLongOrNull() ?: numStr.toDouble()
    }

    private fun skipWhitespace() {
        while (idx < src.length && src[idx].isWhitespace()) idx++
    }

    private fun peek(): Char? = if (idx < src.length) src[idx] else null

    private fun expect(ch: Char) {
        if (idx >= src.length || src[idx] != ch) {
            throw IllegalArgumentException("Expected '$ch' at index $idx")
        }
        idx++
    }
}
