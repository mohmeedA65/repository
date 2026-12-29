package com.example.receipt

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.data.Booking
import com.example.data.BookingStatus
import com.example.data.DEFAULT_RECEIPT_TERMS
import com.example.data.DEFAULT_STUDIO_BRAND_SUBTITLE
import com.example.data.DEFAULT_STUDIO_BRAND_TITLE
import com.example.data.DEFAULT_STUDIO_PHONE_1
import com.example.data.DEFAULT_STUDIO_PHONE_2
import com.example.data.DEFAULT_STUDIO_QR_URL
import com.example.data.ReceiptPricingCalculator
import com.example.data.ReceiptTheme
import com.example.data.StudioDigits
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.ui.i18n.AppLocalization
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class ReceiptPalette(
    val bg: Int,
    val border: Int,
    val text: Int,
    val muted: Int,
    val divider: Int,
    val sectionLine: Int,
    val titleBg: Int,
    val titleText: Int,
    val fieldBorder: Int,
    val highlightBg: Int,
    val notesBg: Int,
    val notesBorder: Int,
    val accent: Int,
    val qrBg: Int,
    val qrFg: Int
)

data class InstalledWhatsAppApp(
    val packageName: String,
    val displayName: String
)

object ReceiptGenerator {

    const val RECEIPT_LOGICAL_WIDTH = 1080f
    const val RECEIPT_EXPORT_WIDTH_PX = 1800 // True 3x density on 600dp receipt paper (>= 1600px HD)
    const val RECEIPT_EXPORT_DENSITY_DPI = DisplayMetrics.DENSITY_XXHIGH // 480 dpi = 3.0x
    const val WHATSAPP_PACKAGE = "com.whatsapp"
    const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    private const val CRISP_TEXT_FLAGS =
        Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG

    private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
    private val LOCATION_HTTP_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val LOCATION_LAT_LNG_REGEX = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*[,،]\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")

    private val LEGACY_RECEIPT_TERMS =
        "العربون لتأكيد حجز الموعد وغير قابل للاسترداد عند الإلغاء قبل السيشن بأقل من 48 ساعة.\n" +
            "يتم سداد باقي المبلغ بالكامل يوم التصوير قبل استلام العمل.\n" +
            "يتم تسليم الصور المعدلة خلال المدة المتفق عليها في الإيصال."
    private val ARABIC_CHAR_REGEX = Regex("[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]")

    fun computeExportDimensions(
        hasExtrasOrNotes: Boolean,
        termsCount: Int,
        hasAddress: Boolean = false
    ): Pair<Int, Int> {
        val extrasExtraHeight = if (hasExtrasOrNotes) 130 else 0
        val extraTermsHeight = (termsCount - 4).coerceAtLeast(0) * 58
        val addressExtraHeight = if (hasAddress) 54 else 0
        val logicalHeight = (1430 + extrasExtraHeight + extraTermsHeight + addressExtraHeight)
            .coerceIn(1430, 2600)
        val hdScale = RECEIPT_EXPORT_WIDTH_PX / RECEIPT_LOGICAL_WIDTH
        val outputHeight = (logicalHeight * hdScale).toInt()
        return RECEIPT_EXPORT_WIDTH_PX to outputHeight
    }

    fun paletteFor(theme: ReceiptTheme): ReceiptPalette = when (theme) {
        ReceiptTheme.CLASSIC -> ReceiptPalette(
            bg = Color.parseColor("#FFFFFF"),
            border = Color.parseColor("#D4D4D8"),
            text = Color.parseColor("#000000"),
            muted = Color.parseColor("#52525B"),
            divider = Color.parseColor("#000000"),
            sectionLine = Color.parseColor("#E5E5EA"),
            titleBg = Color.parseColor("#000000"),
            titleText = Color.parseColor("#FFFFFF"),
            fieldBorder = Color.parseColor("#8E8E93"),
            highlightBg = Color.parseColor("#EFEFEF"),
            notesBg = Color.parseColor("#F8F8FA"),
            notesBorder = Color.parseColor("#EAEAEF"),
            accent = Color.parseColor("#000000"),
            qrBg = Color.parseColor("#FFFFFF"),
            qrFg = Color.parseColor("#000000")
        )
        ReceiptTheme.EDITORIAL -> ReceiptPalette(
            bg = Color.parseColor("#FCFAF5"),
            border = Color.parseColor("#3F3426"),
            text = Color.parseColor("#1F1A14"),
            muted = Color.parseColor("#6B5C49"),
            divider = Color.parseColor("#3F3426"),
            sectionLine = Color.parseColor("#E5DCCB"),
            titleBg = Color.parseColor("#78350F"),
            titleText = Color.parseColor("#FEF3C7"),
            fieldBorder = Color.parseColor("#A89478"),
            highlightBg = Color.parseColor("#F2EAD9"),
            notesBg = Color.parseColor("#F7F3EA"),
            notesBorder = Color.parseColor("#DDD0B8"),
            accent = Color.parseColor("#78350F"),
            qrBg = Color.parseColor("#FCFAF5"),
            qrFg = Color.parseColor("#1F1A14")
        )
    }

    private val numberFormatTl = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
    }
    private val arabicLocale = Locale.forLanguageTag("ar-EG-u-nu-latn")
    private val fullDateFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("EEEE d MMMM yyyy", arabicLocale)
    }
    private val fullDateFmtEnTl = ThreadLocal.withInitial {
        SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US)
    }
    private val shortDateFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("d MMM yyyy", arabicLocale)
    }
    private val shortDateFmtEnTl = ThreadLocal.withInitial {
        SimpleDateFormat("d MMM yyyy", Locale.US)
    }
    private val isoDateFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("yyyy-MM-dd", Locale.US)
    }
    private val issueDateFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("dd/MM/yyyy", Locale.US)
    }
    private val eventDateFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("dd/MM/yyyy", Locale.US)
    }
    private val timeFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("hh:mm a", Locale.US)
    }

    private val displayTimeFmtTl = ThreadLocal.withInitial {
        SimpleDateFormat("h:mm a", Locale.US)
    }

    fun formatMoney(amount: Double, currency: String): String {
        val displayCurrency = AppLocalization.formatCurrencyLabel(currency)
        return "${formatNumberLatin(amount)} $displayCurrency"
    }

    fun formatMoneyRaw(amount: Double, currency: String): String {
        return "${formatNumberLatin(amount)} $currency"
    }

    fun formatNumberLatin(amount: Double): String {
        val clean = if (abs(amount) < 0.005) 0.0 else amount
        return numberFormatTl.get()!!.format(clean)
    }

    private fun formatWithCurrentTz(tl: ThreadLocal<SimpleDateFormat>, date: Date): String {
        val fmt = tl.get()!!
        val tz = TimeZone.getDefault()
        if (fmt.timeZone.id != tz.id || fmt.timeZone.rawOffset != tz.rawOffset) {
            fmt.timeZone = tz
        }
        return fmt.format(date)
    }

    fun formatSessionDate(millis: Long): String {
        if (millis <= 0L) return AppLocalization.tr("غير محدد", "Not set")
        val fmt = if (AppLocalization.isEnglish()) fullDateFmtEnTl else fullDateFmtTl
        return formatWithCurrentTz(fmt, Date(millis))
    }

    fun formatSessionShortDate(millis: Long): String {
        if (millis <= 0L) return AppLocalization.tr("غير محدد", "Not set")
        val fmt = if (AppLocalization.isEnglish()) shortDateFmtEnTl else shortDateFmtTl
        return formatWithCurrentTz(fmt, Date(millis))
    }

    fun formatSessionIsoDate(millis: Long): String {
        if (millis <= 0L) return ""
        return formatWithCurrentTz(isoDateFmtTl, Date(millis))
    }

    fun formatIssueDate(date: Date? = null): String {
        return formatWithCurrentTz(issueDateFmtTl, date ?: Date())
    }

    fun formatSessionTime(millis: Long): String {
        if (millis <= 0L) return "--:--"
        val time = formatWithCurrentTz(displayTimeFmtTl, Date(millis))
        return if (AppLocalization.isEnglish()) time else time.replace("AM", "ص").replace("PM", "م")
    }

    fun formatEventDateTime(booking: Booking): String {
        if (booking.sessionDateMillis <= 0L) return ""
        val d = formatWithCurrentTz(eventDateFmtTl, Date(booking.sessionDateMillis))
        if (!booking.hasExplicitTime) return d
        // The sheet reads this one back, so it keeps the fixed AM/PM form.
        val t = formatWithCurrentTz(timeFmtTl, Date(booking.sessionDateMillis))
        return listOf(d, t).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun resolveReceiptBrand(profile: StudioProfile): Pair<String, String> {
        val rawName = profile.studioName.trim()
        val rawEng = profile.studioEnglishName.trim()
        val title = if (rawName.isBlank() || rawName == "استوديو فاروق") {
            DEFAULT_STUDIO_BRAND_TITLE
        } else {
            rawName
        }
        val subtitle = if (rawEng.isBlank() || rawEng == "Mohamed Farouk Studio") {
            DEFAULT_STUDIO_BRAND_SUBTITLE
        } else {
            rawEng
        }
        return title to subtitle
    }

    fun resolveStudioPhones(profile: StudioProfile): Pair<String, String> {
        val p1 = profile.studioPhone.trim()
        val p2 = profile.studioPhone2.trim()
        return if (p1.isBlank() && p2.isBlank()) {
            DEFAULT_STUDIO_PHONE_1 to DEFAULT_STUDIO_PHONE_2
        } else {
            p1 to p2
        }
    }

    fun resolveReceiptQrUrl(profile: StudioProfile): String {
        return profile.qrUrl.trim().ifBlank { DEFAULT_STUDIO_QR_URL }
    }

    fun parseTermsBullets(rawTerms: String): List<String> {
        val normalized = rawTerms.trim()
        val source = if (normalized.isEmpty() || normalized == LEGACY_RECEIPT_TERMS) {
            DEFAULT_RECEIPT_TERMS
        } else {
            rawTerms
        }
        val lines = source.split("\n", "•")
            .map { it.trim().trimStart('-', '*', '•').trim() }
            .filter { it.isNotBlank() }
        return if (lines.isNotEmpty()) lines else DEFAULT_RECEIPT_TERMS.split("\n")
    }

    private val qrMatrixCache = ConcurrentHashMap<String, Array<BooleanArray>>()
    private const val MAX_QR_CACHE_ENTRIES = 16

    fun getCachedQrMatrix(content: String): Array<BooleanArray>? {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return null
        return qrMatrixCache[trimmed]
    }

    /**
     * Generates a real, scannable ZXing QR Code module matrix for [content].
     * Cached in memory so opening booking receipts never re-runs ZXing encoding for the same URL.
     * Returns null when [content] is blank so no fake QR code is ever displayed.
     */
    fun generateQrMatrix(content: String): Array<BooleanArray>? {
        val trimmed = content.trim()
        if (trimmed.isBlank()) return null
        qrMatrixCache[trimmed]?.let { return it }
        val generated = runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8"
            )
            val bitMatrix = QRCodeWriter().encode(
                trimmed,
                BarcodeFormat.QR_CODE,
                0,
                0,
                hints
            )
            Array(bitMatrix.height) { row ->
                BooleanArray(bitMatrix.width) { col ->
                    bitMatrix[col, row]
                }
            }
        }.getOrNull()
        if (generated != null) {
            if (qrMatrixCache.size >= MAX_QR_CACHE_ENTRIES) {
                qrMatrixCache.clear()
            }
            qrMatrixCache[trimmed] = generated
        }
        return generated
    }

    fun buildWhatsAppConfirmationMessage(booking: Booking, profile: StudioProfile): String {
        val currency = profile.currency.ifBlank { "ج.م" }
        val fin = ReceiptPricingCalculator.calculate(booking)
        val extras = booking.extrasList()
        val statusText = when {
            booking.statusEnum() == BookingStatus.CANCELLED -> "تم إلغاء الحجز"
            fin.remaining <= 0.0 -> "مدفوع بالكامل ✓"
            booking.depositAmount > 0.0 -> "تم تأكيد الحجز بدفع العربون ✓"
            else -> "بانتظار تأكيد العربون"
        }
        val (phone1, phone2) = StudioPhoneUtils.splitBookingPhones(booking.clientPhone, booking.clientPhone2)
        return buildString {
            appendLine("📸 *${profile.studioName.ifBlank { "استوديو فاروق" }}*")
            appendLine("إيصال حجز رسمي")
            appendLine("━━━━━━━━━━━━━━━━")
            appendLine("🔖 رقم الإيصال: #${booking.receiptNumber}")
            appendLine("👤 اسم العميل: ${booking.clientName}")
            if (phone1.isNotBlank()) {
                appendLine("📞 رقم الهاتف 1: $phone1")
            }
            if (phone2.isNotBlank()) {
                appendLine("📞 رقم الهاتف 2: $phone2")
            }
            if (booking.occasionType.isNotBlank()) {
                appendLine("🎉 نوع المناسبة: ${booking.occasionType}")
            }
            appendLine("✨ تفاصيل العرض: ${booking.packageName}")
            if (booking.photographerName.isNotBlank()) {
                appendLine("📷 المصور: ${booking.photographerName.trim()}")
            }
            if (extras.isNotEmpty()) {
                appendLine("➕ الإضافات: ${extras.joinToString(" · ") { "${it.label} (${formatNumberLatin(it.price)})" }}")
            }
            appendLine("📅 تاريخ المناسبة: ${formatEventDateTime(booking)}")
            if (booking.deliveryDate.isNotBlank()) {
                appendLine("📦 تاريخ التسليم: ${booking.deliveryDate}")
            }
            if (booking.location.isNotBlank()) {
                appendLine("📍 مكان التصوير: ${booking.location}")
            }
            appendLine("━━━━━━━━━━━━━━━━")
            appendLine("💰 إجمالي المبلغ: ${formatMoneyRaw(fin.finalTotal, currency)}")
            appendLine("✅ العربون: ${formatMoneyRaw(fin.depositAmount, currency)} (${booking.paymentMethodEnum().arabicLabel})")
            appendLine("⏳ المتبقي: ${formatMoneyRaw(fin.remaining, currency)}")
            appendLine("📌 الحالة: $statusText")
            if (booking.notes.isNotBlank()) {
                appendLine("📝 ملاحظات: ${booking.notes}")
            }
            val phones = listOf(profile.studioPhone, profile.studioPhone2).filter { it.isNotBlank() }
            if (phones.isNotEmpty() || profile.studioAddress.isNotBlank()) {
                appendLine()
                if (phones.isNotEmpty()) {
                    appendLine("للتواصل: ${phones.joinToString(" / ")}")
                }
                if (profile.studioAddress.isNotBlank()) {
                    appendLine("العنوان: ${profile.studioAddress.trim()}")
                }
            }
        }
    }

    fun openWhatsApp(context: Context, booking: Booking, profile: StudioProfile) {
        val message = buildWhatsAppConfirmationMessage(booking, profile)
        openWhatsAppDirect(context, booking.primaryPhone(), message)
    }

    fun normalizeWhatsAppPhone(phone: String): String =
        StudioPhoneUtils.toWhatsAppDigits(phone)

    fun normalizeDialPhone(phone: String): String =
        StudioPhoneUtils.toDialPhone(phone)

    private fun applySafeActivityFlags(context: Context, intent: Intent): Intent {
        if (context !is android.app.Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return intent
    }

    private fun encodeUrlQueryText(text: String): String =
        URLEncoder.encode(text, "UTF-8").replace("+", "%20")

    fun buildWhatsAppDirectUrl(phone: String, message: String = ""): String {
        val normalizedPhone = normalizeWhatsAppPhone(phone)
        val trimmedMessage = message.trim()
        return if (normalizedPhone.length >= 8) {
            if (trimmedMessage.isEmpty()) {
                "https://wa.me/$normalizedPhone"
            } else {
                "https://wa.me/$normalizedPhone?text=${encodeUrlQueryText(trimmedMessage)}"
            }
        } else {
            if (trimmedMessage.isEmpty()) {
                "https://wa.me/"
            } else {
                "https://wa.me/?text=${encodeUrlQueryText(trimmedMessage)}"
            }
        }
    }

    fun buildWhatsAppSchemeUrl(phone: String, message: String = ""): String {
        val normalizedPhone = normalizeWhatsAppPhone(phone)
        val trimmedMessage = message.trim()
        return if (normalizedPhone.length >= 8) {
            if (trimmedMessage.isEmpty()) {
                "whatsapp://send?phone=$normalizedPhone"
            } else {
                "whatsapp://send?phone=$normalizedPhone&text=${encodeUrlQueryText(trimmedMessage)}"
            }
        } else {
            if (trimmedMessage.isEmpty()) {
                "whatsapp://send"
            } else {
                "whatsapp://send?text=${encodeUrlQueryText(trimmedMessage)}"
            }
        }
    }

    fun openWhatsAppDirect(
        context: Context,
        phone: String,
        message: String = "",
        targetPackage: String? = null
    ) {
        val directUri = Uri.parse(buildWhatsAppDirectUrl(phone, message))
        val schemeUri = Uri.parse(buildWhatsAppSchemeUrl(phone, message))

        if (!targetPackage.isNullOrBlank()) {
            val targetedIntents = listOf(
                Intent(Intent.ACTION_VIEW, schemeUri).setPackage(targetPackage),
                Intent(Intent.ACTION_VIEW, directUri).setPackage(targetPackage)
            )
            for (candidate in targetedIntents) {
                val launched = runCatching {
                    context.startActivity(applySafeActivityFlags(context, candidate))
                    true
                }.getOrDefault(false)
                if (launched) return
            }
        }

        val installedApps = getInstalledWhatsAppApps(context)
        if (targetPackage.isNullOrBlank() && installedApps.size >= 2) {
            val primary = Intent(Intent.ACTION_VIEW, schemeUri).setPackage(installedApps.first().packageName)
            val extras = installedApps.drop(1).map { app ->
                Intent(Intent.ACTION_VIEW, schemeUri).setPackage(app.packageName)
            }.toTypedArray()
            val chooser = Intent.createChooser(
                primary,
                AppLocalization.tr("اختر نسخة واتساب", "Choose WhatsApp App")
            ).apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extras)
            }
            val launchedChooser = runCatching {
                context.startActivity(applySafeActivityFlags(context, chooser))
                true
            }.getOrDefault(false)
            if (launchedChooser) return
        }

        if (installedApps.isNotEmpty()) {
            val schemeLaunched = runCatching {
                context.startActivity(applySafeActivityFlags(context, Intent(Intent.ACTION_VIEW, schemeUri)))
                true
            }.getOrDefault(false)
            if (schemeLaunched) return
        }

        val waIntent = applySafeActivityFlags(context, Intent(Intent.ACTION_VIEW, directUri))
        try {
            context.startActivity(waIntent)
        } catch (_: Exception) {
            if (message.isNotBlank()) {
                val shareFallback = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, message)
                }
                val chooser = applySafeActivityFlags(
                    context,
                    Intent.createChooser(shareFallback, AppLocalization.tr("مشاركة عبر واتساب", "Share via WhatsApp"))
                )
                runCatching { context.startActivity(chooser) }
            }
        }
    }

    fun dialClient(context: Context, phone: String) {
        val normalized = normalizeDialPhone(phone)
        if (normalized.isBlank()) return
        val intent = applySafeActivityFlags(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$normalized")))
        runCatching { context.startActivity(intent) }
    }

    internal fun buildGoogleMapsAppIntent(location: String): Intent? {
        val trimmed = location.trim()
        if (trimmed.isEmpty()) return null
        val urlMatch = LOCATION_HTTP_URL_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', '،')
        if (urlMatch != null) {
            return Intent(Intent.ACTION_VIEW, Uri.parse(urlMatch)).apply {
                setPackage(GOOGLE_MAPS_PACKAGE)
            }
        }
        if (trimmed.startsWith("geo:", ignoreCase = true)) {
            return Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                setPackage(GOOGLE_MAPS_PACKAGE)
            }
        }
        val normalizedDigits = StudioDigits.normalizeToLatin(trimmed).trim()
        val latLngMatch = LOCATION_LAT_LNG_REGEX.matchEntire(normalizedDigits)
        if (latLngMatch != null) {
            val lat = latLngMatch.groupValues[1].toDoubleOrNull()
            val lng = latLngMatch.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)) {
                val coords = "${latLngMatch.groupValues[1]},${latLngMatch.groupValues[2]}"
                return Intent(Intent.ACTION_VIEW, Uri.parse("geo:$coords?q=$coords")).apply {
                    setPackage(GOOGLE_MAPS_PACKAGE)
                }
            }
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(trimmed)}")).apply {
            setPackage(GOOGLE_MAPS_PACKAGE)
        }
    }

    internal fun buildGoogleMapsWebIntent(location: String): Intent? {
        val trimmed = location.trim()
        if (trimmed.isEmpty()) return null
        val urlMatch = LOCATION_HTTP_URL_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ')', ']', '،')
        if (urlMatch != null) {
            return Intent(Intent.ACTION_VIEW, Uri.parse(urlMatch))
        }
        val query = when {
            trimmed.startsWith("geo:", ignoreCase = true) -> {
                val qIdx = trimmed.indexOf("q=", ignoreCase = true)
                if (qIdx >= 0) {
                    Uri.decode(trimmed.substring(qIdx + 2)).substringBefore("&").ifBlank { trimmed }
                } else {
                    trimmed.substring(4).substringBefore("?").ifBlank { trimmed }
                }
            }
            else -> {
                val normalizedDigits = StudioDigits.normalizeToLatin(trimmed).trim()
                val latLngMatch = LOCATION_LAT_LNG_REGEX.matchEntire(normalizedDigits)
                if (latLngMatch != null) {
                    val lat = latLngMatch.groupValues[1].toDoubleOrNull()
                    val lng = latLngMatch.groupValues[2].toDoubleOrNull()
                    if (lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)) {
                        "${latLngMatch.groupValues[1]},${latLngMatch.groupValues[2]}"
                    } else {
                        trimmed
                    }
                } else {
                    trimmed
                }
            }
        }
        val webUrl = "https://www.google.com/maps/search/?api=1&query=${URLEncoder.encode(query, "UTF-8")}"
        return Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
    }

    internal fun buildBookingGoogleMapsAppIntent(booking: Booking): Intent? {
        if (booking.hasResolvedVenueCoordinates()) {
            val lat = booking.venueLat!!
            val lng = booking.venueLng!!
            val label = booking.location.trim()
            val geoUri = if (label.isNotEmpty()) {
                "geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})"
            } else {
                "geo:$lat,$lng?q=$lat,$lng"
            }
            return Intent(Intent.ACTION_VIEW, Uri.parse(geoUri)).apply {
                setPackage(GOOGLE_MAPS_PACKAGE)
            }
        }
        return buildGoogleMapsAppIntent(booking.location)
    }

    internal fun buildBookingGoogleMapsWebIntent(booking: Booking): Intent? {
        if (booking.hasResolvedVenueCoordinates()) {
            val lat = booking.venueLat!!
            val lng = booking.venueLng!!
            val webUrl = "https://www.google.com/maps/search/?api=1&query=${URLEncoder.encode("$lat,$lng", "UTF-8")}"
            return Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))
        }
        return buildGoogleMapsWebIntent(booking.location)
    }

    fun openLocationInGoogleMaps(context: Context, location: String): Boolean {
        val appIntent = buildGoogleMapsAppIntent(location) ?: return false
        val launchedApp = runCatching {
            context.startActivity(applySafeActivityFlags(context, appIntent))
            true
        }.getOrDefault(false)
        if (launchedApp) return true

        val webIntent = buildGoogleMapsWebIntent(location) ?: return false
        return runCatching {
            context.startActivity(applySafeActivityFlags(context, webIntent))
            true
        }.getOrDefault(false)
    }

    fun openBookingLocationInGoogleMaps(context: Context, booking: Booking): Boolean {
        val appIntent = buildBookingGoogleMapsAppIntent(booking) ?: return false
        val launchedApp = runCatching {
            context.startActivity(applySafeActivityFlags(context, appIntent))
            true
        }.getOrDefault(false)
        if (launchedApp) return true

        val webIntent = buildBookingGoogleMapsWebIntent(booking) ?: return false
        return runCatching {
            context.startActivity(applySafeActivityFlags(context, webIntent))
            true
        }.getOrDefault(false)
    }

    private suspend fun exportReceiptPngToCacheAsync(
        context: Context,
        booking: Booking,
        profile: StudioProfile
    ): Uri {
        val bitmap = withContext(Dispatchers.Default) {
            renderReceiptBitmap(context, booking, profile)
        }
        return withContext(Dispatchers.IO) {
            try {
                val receiptsDir = File(context.cacheDir, "receipts").apply { mkdirs() }
                val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                receiptsDir.listFiles()
                    ?.sortedByDescending { it.lastModified() }
                    ?.forEachIndexed { idx, oldFile ->
                        if (idx >= 20 || oldFile.lastModified() < cutoff) {
                            oldFile.delete()
                        }
                    }
                val safeSerial = StudioDigits.normalizeToLatin(booking.receiptNumber)
                    .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val file = File(receiptsDir, "receipt_${safeSerial.ifBlank { "booking" }}_${System.currentTimeMillis()}.png")
                FileOutputStream(file).use { out ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        AppLocalization.tr("فشل ضغط صورة الإيصال", "Failed to encode receipt image")
                    }
                    out.flush()
                }
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    internal fun buildImageOnlyReceiptShareIntent(
        uri: Uri,
        targetPackage: String? = null
    ): Intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        if (!targetPackage.isNullOrBlank()) {
            setPackage(targetPackage)
        }
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("إيصال حجز", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    suspend fun shareReceiptImageAsync(
        context: Context,
        booking: Booking,
        profile: StudioProfile
    ): Boolean {
        return try {
            val uri = exportReceiptPngToCacheAsync(context, booking, profile)
            val shareIntent = buildImageOnlyReceiptShareIntent(uri)
            withContext(Dispatchers.Main) {
                context.startActivity(
                    applySafeActivityFlags(
                        context,
                        Intent.createChooser(shareIntent, AppLocalization.tr("مشاركة إيصال الحجز", "Share Booking Receipt"))
                    )
                )
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    fun resolveWhatsAppApps(installedPackages: Set<String>): List<InstalledWhatsAppApp> = buildList {
        if (WHATSAPP_PACKAGE in installedPackages) {
            add(InstalledWhatsAppApp(WHATSAPP_PACKAGE, AppLocalization.tr("واتساب (WhatsApp)", "WhatsApp")))
        }
        if (WHATSAPP_BUSINESS_PACKAGE in installedPackages) {
            add(
                InstalledWhatsAppApp(
                    WHATSAPP_BUSINESS_PACKAGE,
                    AppLocalization.tr("واتساب للأعمال (WhatsApp Business)", "WhatsApp Business")
                )
            )
        }
    }

    fun getInstalledWhatsAppApps(context: Context): List<InstalledWhatsAppApp> {
        val pm = context.packageManager
        val detected = buildSet {
            for (pkg in listOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)) {
                val pkgInfo = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0)
                    }
                }.getOrNull()
                val installedAndEnabled = (pkgInfo != null && pkgInfo.applicationInfo?.enabled != false) ||
                    runCatching { pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
                if (installedAndEnabled) {
                    add(pkg)
                }
            }
            runCatching {
                val queryIntent = Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://send"))
                val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(queryIntent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(queryIntent, 0)
                }
                resolved.forEach { resolveInfo ->
                    val pkg = resolveInfo.activityInfo?.packageName
                    if (pkg == WHATSAPP_PACKAGE || pkg == WHATSAPP_BUSINESS_PACKAGE) {
                        add(pkg)
                    }
                }
            }
        }
        return resolveWhatsAppApps(detected)
    }

    /**
     * 1-tap Share Receipt lossless HD PNG image directly to WhatsApp (or WhatsApp Business)
     * with no accompanying text, falling back to the system image-only chooser if WhatsApp is unavailable.
     */
    suspend fun shareReceiptToWhatsAppAsync(
        context: Context,
        booking: Booking,
        profile: StudioProfile,
        targetPackage: String? = null
    ): Boolean {
        return try {
            val uri = exportReceiptPngToCacheAsync(context, booking, profile)
            val resolvedPackage = targetPackage?.takeIf { it.isNotBlank() }
                ?: getInstalledWhatsAppApps(context).firstOrNull()?.packageName
            withContext(Dispatchers.Main) {
                val openedDirect = if (resolvedPackage != null) {
                    runCatching {
                        val waIntent = applySafeActivityFlags(
                            context,
                            buildImageOnlyReceiptShareIntent(uri, targetPackage = resolvedPackage)
                        )
                        context.startActivity(waIntent)
                        true
                    }.getOrDefault(false)
                } else {
                    false
                }
                if (!openedDirect) {
                    val fallbackIntent = buildImageOnlyReceiptShareIntent(uri)
                    context.startActivity(
                        applySafeActivityFlags(
                            context,
                            Intent.createChooser(fallbackIntent, AppLocalization.tr("مشاركة إيصال الحجز", "Share Booking Receipt"))
                        )
                    )
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Saves lossless HD PNG receipt directly into the device Gallery (MediaStore on Android 10+
     * with zero runtime storage permissions, or app external Pictures directory on older APIs).
     */
    suspend fun saveReceiptToGalleryAsync(
        context: Context,
        booking: Booking,
        profile: StudioProfile
    ): Result<String> {
        return try {
            val bitmap = withContext(Dispatchers.Default) {
                renderReceiptBitmap(context, booking, profile)
            }
            Result.success(
                withContext(Dispatchers.IO) {
                try {
                    val safeSerial = StudioDigits.normalizeToLatin(booking.receiptNumber)
                        .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                        .ifBlank { "booking" }
                    val fileName = "FaroukStudio_${safeSerial}_${System.currentTimeMillis()}.png"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                            put(
                                MediaStore.Images.Media.RELATIVE_PATH,
                                "${Environment.DIRECTORY_PICTURES}/FaroukStudio"
                            )
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                        val resolver = context.contentResolver
                        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: error(AppLocalization.tr("تعذر إنشاء ملف الصورة في المعرض", "Could not create image file in Gallery"))
                        try {
                            resolver.openOutputStream(uri)?.use { out ->
                                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                                    AppLocalization.tr("فشل ضغط صورة الإيصال", "Failed to encode receipt image")
                                }
                                out.flush()
                            } ?: error(AppLocalization.tr("تعذر فتح مجرى الكتابة للمعرض", "Could not open Gallery output stream"))
                            val done = ContentValues().apply {
                                put(MediaStore.Images.Media.IS_PENDING, 0)
                            }
                            resolver.update(uri, done, null, null)
                        } catch (t: Throwable) {
                            resolver.delete(uri, null, null)
                            throw t
                        }
                        AppLocalization.tr("تم حفظ الإيصال في معرض الصور (FaroukStudio)", "Receipt saved to Gallery (FaroukStudio)")
                    } else {
                        val dir = File(
                            context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                            "FaroukStudio"
                        ).apply { mkdirs() }
                        val file = File(dir, fileName)
                        FileOutputStream(file).use { out ->
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                                AppLocalization.tr("فشل ضغط صورة الإيصال", "Failed to encode receipt image")
                            }
                            out.flush()
                        }
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(file.absolutePath),
                            arrayOf("image/png"),
                            null
                        )
                        AppLocalization.tr("تم حفظ الإيصال بنجاح", "Receipt saved successfully")
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Renders a crisp, print-grade PNG matching `ReceiptPaper.tsx` (Classic & Editorial themes)
     * with Android StaticLayout RTL Arabic shaping so zero letters break or disconnect.
     * Pass [maxOutputHeightPx] > 0 for on-screen GPU-safe Compose previews (below GL_MAX_TEXTURE_SIZE).
     */
    fun renderReceiptBitmap(
        context: Context,
        booking: Booking,
        profile: StudioProfile,
        maxOutputHeightPx: Int = 0
    ): Bitmap {
        val theme = profile.receiptThemeEnum()
        val p = paletteFor(theme)
        val fin = ReceiptPricingCalculator.calculate(booking)
        val extras = booking.extrasList()
        val termsBullets = parseTermsBullets(profile.receiptTerms)
        val currency = profile.currency.ifBlank { "ج.م" }
        val studioAddress = profile.studioAddress.trim()
        val (brandTitle, brandSubtitle) = resolveReceiptBrand(profile)
        val (phone1, phone2) = resolveStudioPhones(profile)
        val effectiveQrUrl = resolveReceiptQrUrl(profile)

        val tajawal = ResourcesCompat.getFont(context, R.font.tajawal) ?: Typeface.DEFAULT
        val tajawalBold = Typeface.create(tajawal, Typeface.BOLD)
        val sansBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val mono = ResourcesCompat.getFont(context, R.font.jetbrains_mono) ?: Typeface.MONOSPACE
        val monoBold = Typeface.create(mono, Typeface.BOLD)

        val hasExtrasOrNotes = extras.isNotEmpty() || booking.notes.isNotBlank()
        val (outputWidth, baseOutputHeight) = computeExportDimensions(
            hasExtrasOrNotes = hasExtrasOrNotes,
            termsCount = termsBullets.size,
            hasAddress = studioAddress.isNotBlank()
        )
        val hdScale = outputWidth / RECEIPT_LOGICAL_WIDTH
        val width = RECEIPT_LOGICAL_WIDTH.toInt()
        val margin = 40f
        val innerLeft = margin
        val innerRight = width - margin
        val contentWidth = innerRight - innerLeft
        val colGap = 48f
        val colWidth = (contentWidth - colGap) / 2f
        val fieldLabelW = 168f
        val colValueW = (colWidth - fieldLabelW - 14f).coerceAtLeast(80f)
        val fullValueW = (contentWidth - fieldLabelW - 14f).coerceAtLeast(120f)

        val fieldLabelPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 22f
            typeface = tajawalBold
        }
        val fieldValuePaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 22f
            typeface = tajawalBold
        }
        val fieldMonoPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 22f
            typeface = monoBold
            textAlign = Paint.Align.RIGHT
        }
        val fieldCurrPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 20f
            typeface = tajawalBold
        }

        val qrMatrix = generateQrMatrix(effectiveQrUrl)
        val hasQr = qrMatrix != null
        val qrSize = 124f

        fun measureRtlFieldLayout(text: String, boxWidth: Float, maxLines: Int): StaticLayout? {
            val clean = text.trim()
            if (clean.isEmpty()) return null
            return StaticLayout.Builder
                .obtain(clean, 0, clean.length, fieldValuePaint, boxWidth.toInt().coerceAtLeast(20))
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(4f, 1.0f)
                .setMaxLines(maxLines)
                .build()
        }

        fun fullRowAdvance(layout: StaticLayout?): Float =
            maxOf(34f, layout?.height?.toFloat() ?: 34f) + 34f

        val preOfferLayout = measureRtlFieldLayout(booking.packageName, colValueW, maxLines = 3)
        val preLocationLayout = measureRtlFieldLayout(booking.location, fullValueW, maxLines = 3)

        val stripLines = if (hasExtrasOrNotes) {
            buildString {
                if (extras.isNotEmpty()) {
                    append("الإضافات: ")
                    append(extras.joinToString(" · ") { "${it.label} (${formatNumberLatin(it.price)})" })
                }
                if (booking.notes.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append("ملاحظات: ").append(booking.notes.trim())
                }
            }
        } else {
            ""
        }
        val stripPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 21f
            typeface = tajawal
        }
        val preStripLayout = if (stripLines.isNotEmpty()) {
            StaticLayout.Builder
                .obtain(stripLines, 0, stripLines.length, stripPaint, (contentWidth - 40f).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(6f, 1.0f)
                .setMaxLines(6)
                .build()
        } else {
            null
        }
        val notesHeaderPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 25f
            typeface = tajawalBold
        }
        val bulletPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 21f
            typeface = tajawalBold
        }
        val preHeaderLayout = StaticLayout.Builder
            .obtain("ملحوظات هامة:", 0, "ملحوظات هامة:".length, notesHeaderPaint, (contentWidth - 56f).toInt())
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(4f, 1.0f)
            .setMaxLines(1)
            .build()
        val totalBulletsH = termsBullets.sumOf { bullet ->
            val line = "•  $bullet"
            StaticLayout.Builder
                .obtain(line, 0, line.length, bulletPaint, (contentWidth - 56f).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(4f, 1.0f)
                .setMaxLines(4)
                .build()
                .height + 14
        }.toFloat()

        val headerTopEst = 36f
        val rowStepY = 76f
        val offerExtraH = ((preOfferLayout?.height?.toFloat() ?: 34f) - 104f).coerceAtLeast(0f)
        val gridHeightEst = (rowStepY * 5f + 24f) + offerExtraH
        val baseBeforeNotesY = headerTopEst + qrSize + 28f + 28f + 120f + 86f + 46f +
            gridHeightEst +
            fullRowAdvance(preLocationLayout) +
            (if (preStripLayout != null) preStripLayout.height + 32f + 24f else 18f) + 32f
        val addressReserve = if (studioAddress.isNotBlank()) 48f else 0f
        val measuredLogicalHeight = (baseBeforeNotesY + 28f + preHeaderLayout.height + 18f + totalBulletsH + 28f + 28f + addressReserve).toInt()
        val baseLogicalHeight = (baseOutputHeight / hdScale).toInt()
        val height = maxOf(baseLogicalHeight, measuredLogicalHeight).coerceIn(1430, 4000)
        val rawOutputHeight = (height * hdScale).toInt()
        val effectiveScale = if (maxOutputHeightPx > 0 && rawOutputHeight > maxOutputHeightPx) {
            maxOutputHeightPx.toFloat() / height.toFloat()
        } else {
            hdScale
        }
        val finalOutputWidth = (width * effectiveScale).toInt().coerceAtLeast(320)
        val finalOutputHeight = (height * effectiveScale).toInt().coerceAtLeast(480)

        val bitmap = Bitmap.createBitmap(finalOutputWidth, finalOutputHeight, Bitmap.Config.ARGB_8888).apply {
            density = RECEIPT_EXPORT_DENSITY_DPI
        }
        val canvas = Canvas(bitmap)
        canvas.drawColor(p.bg)
        canvas.save()
        canvas.scale(effectiveScale, effectiveScale)

        // Subtle outer sheet frame hugging the receipt perimeter (matches reference template)
        val frameInset = 3f
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            color = p.border
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRect(frameInset, frameInset, width - frameInset, height - frameInset, borderPaint)

        // Helper for connected RTL Arabic text using StaticLayout with clean ellipsizing
        fun drawRtlText(
            text: String,
            left: Float,
            top: Float,
            boxWidth: Float,
            paint: TextPaint,
            alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
            maxLines: Int = 2
        ): Float {
            if (text.isEmpty() || boxWidth <= 4f) return 0f
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, boxWidth.toInt().coerceAtLeast(10))
                .setAlignment(alignment)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setLineSpacing(4f, 1.0f)
                .setMaxLines(maxLines)
                .build()
            canvas.save()
            canvas.translate(left, top)
            layout.draw(canvas)
            canvas.restore()
            return layout.height.toFloat()
        }

        fun autoFitTextSize(
            text: String,
            sourcePaint: TextPaint,
            maxWidth: Float,
            minTextSize: Float = 15f
        ): TextPaint {
            val fitted = TextPaint(sourcePaint)
            val safeMax = maxWidth.coerceAtLeast(20f)
            while (fitted.measureText(text) > safeMax && fitted.textSize > minTextSize) {
                fitted.textSize = (fitted.textSize - 1.5f).coerceAtLeast(minTextSize)
            }
            return fitted
        }

        // Draws Latin number in JetBrains Mono + Arabic currency via StaticLayout RTL
        fun drawMoneyValue(
            valLeft: Float,
            valWidth: Float,
            rowTop: Float,
            amountText: String,
            currencyText: String,
            numPaint: TextPaint,
            currPaint: TextPaint,
            numBaselineOffset: Float,
            currTopOffset: Float,
            rightPadding: Float = 0f
        ) {
            val safeAvailableW = (valWidth - rightPadding).coerceAtLeast(24f)
            val rightEdge = valLeft + valWidth - rightPadding
            val currGap = 8f
            val fittedNumPaint = TextPaint(numPaint)
            val fittedCurrPaint = TextPaint(currPaint)

            if (currencyText.isNotBlank()) {
                while (
                    fittedNumPaint.measureText(amountText) + currGap + fittedCurrPaint.measureText(currencyText) > safeAvailableW &&
                    fittedNumPaint.textSize > 16f
                ) {
                    fittedNumPaint.textSize = (fittedNumPaint.textSize - 1.5f).coerceAtLeast(16f)
                    fittedCurrPaint.textSize = (fittedCurrPaint.textSize - 1f).coerceAtLeast(14f)
                }
            } else {
                while (fittedNumPaint.measureText(amountText) > safeAvailableW && fittedNumPaint.textSize > 16f) {
                    fittedNumPaint.textSize = (fittedNumPaint.textSize - 1.5f).coerceAtLeast(16f)
                }
            }

            canvas.save()
            canvas.clipRect(valLeft, rowTop - 10f, valLeft + valWidth, rowTop + 62f)
            val numWidth = fittedNumPaint.measureText(amountText)
            canvas.drawText(amountText, rightEdge, rowTop + numBaselineOffset, fittedNumPaint)
            if (currencyText.isNotBlank()) {
                val availableCurrW = (safeAvailableW - numWidth - currGap).coerceAtLeast(20f)
                val currBoxLeft = (rightEdge - numWidth - currGap - availableCurrW).coerceAtLeast(valLeft)
                drawRtlText(
                    text = currencyText,
                    left = currBoxLeft,
                    top = rowTop + currTopOffset,
                    boxWidth = availableCurrW,
                    paint = fittedCurrPaint,
                    alignment = Layout.Alignment.ALIGN_NORMAL,
                    maxLines = 1
                )
            }
            canvas.restore()
        }

        val dottedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.fieldBorder
            strokeWidth = 2f
            pathEffect = DashPathEffect(floatArrayOf(3f, 5f), 0f)
        }
        val solidDividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.divider
            strokeWidth = 3f
        }
        val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.sectionLine
            strokeWidth = 2f
        }

        // ==================== ZONE 1: HEADER (QR right | Mohamed Farouk + Camera center | Phones left) ====================
        var cursorY = 36f
        val headerTop = cursorY
        val qrLeft = innerRight - qrSize

        if (qrMatrix != null) {
            val qrRows = qrMatrix.size
            val qrCols = qrMatrix.firstOrNull()?.size ?: qrRows
            val qrCellW = qrSize / qrCols
            val qrCellH = qrSize / qrRows
            val qrBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.qrBg }
            val qrFgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.qrFg }
            canvas.drawRect(qrLeft, headerTop, qrLeft + qrSize, headerTop + qrSize, qrBgPaint)
            for (r in 0 until qrRows) {
                for (c in 0 until qrCols) {
                    if (qrMatrix[r][c]) {
                        canvas.drawRect(
                            qrLeft + c * qrCellW,
                            headerTop + r * qrCellH,
                            qrLeft + (c + 1) * qrCellW + 0.5f,
                            headerTop + (r + 1) * qrCellH + 0.5f,
                            qrFgPaint
                        )
                    }
                }
            }
        }

        // Studio phones on Left side (wide tracked monospace matching official receipt)
        val hasPhones = phone1.isNotBlank() || phone2.isNotBlank()
        val phonePaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 21f
            typeface = monoBold
            textAlign = Paint.Align.LEFT
            letterSpacing = 0.08f
        }
        val maxPhoneW = 240f
        val longestPhone = maxOf(
            if (phone1.isNotBlank()) phonePaint.measureText(phone1) else 0f,
            if (phone2.isNotBlank()) phonePaint.measureText(phone2) else 0f
        )
        if (longestPhone > maxPhoneW) {
            val scale = (maxPhoneW / longestPhone).coerceAtLeast(0.7f)
            phonePaint.textSize = (phonePaint.textSize * scale).coerceAtLeast(15f)
        }
        if (phone1.isNotBlank()) {
            canvas.drawText(phone1, innerLeft, headerTop + 34f, phonePaint)
        }
        if (phone2.isNotBlank()) {
            canvas.drawText(phone2, innerLeft, headerTop + 82f, phonePaint)
        }

        // Center Studio Brand ("Mohamed Farouk" + Solid Camera Icon to the RIGHT + "Photography" below)
        val phoneReserve = if (hasPhones) 248f else 16f
        val qrReserve = if (hasQr) (qrSize + 24f) else 16f
        val symmetricReserve = if (hasQr) maxOf(phoneReserve, qrReserve) else phoneReserve
        val centerAreaLeft = innerLeft + phoneReserve
        val centerAreaRight = innerRight - qrReserve
        val centerAreaWidth = (centerAreaRight - centerAreaLeft).coerceAtLeast(260f)
        val centerX = (innerLeft + symmetricReserve + innerRight - symmetricReserve) / 2f

        val isArabicTitle = ARABIC_CHAR_REGEX.containsMatchIn(brandTitle)
        val camSize = 36f
        val camGap = 14f
        val titlePaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = if (isArabicTitle) 40f else 38f
            typeface = if (isArabicTitle) tajawalBold else sansBold
            textAlign = Paint.Align.LEFT
        }
        val maxTitleW = (centerAreaWidth - camSize - camGap - 16f).coerceAtLeast(140f)
        var measuredTitleW = titlePaint.measureText(brandTitle)
        while (measuredTitleW > maxTitleW && titlePaint.textSize > 24f) {
            titlePaint.textSize -= 2f
            measuredTitleW = titlePaint.measureText(brandTitle)
        }
        val effectiveTitleW = measuredTitleW.coerceAtMost(maxTitleW)
        val groupW = effectiveTitleW + camGap + camSize
        val maxGroupLeft = (centerAreaRight - groupW).coerceAtLeast(centerAreaLeft)
        val groupLeft = (centerX - groupW / 2f).coerceIn(centerAreaLeft, maxGroupLeft)

        val titleBoxLeft = groupLeft
        val camLeft = groupLeft + effectiveTitleW + camGap
        drawSolidCameraIcon(canvas, camLeft, headerTop + 21f, camSize, p.accent)
        if (isArabicTitle) {
            drawRtlText(
                text = brandTitle,
                left = titleBoxLeft,
                top = headerTop + 14f,
                boxWidth = effectiveTitleW + 8f,
                paint = titlePaint,
                alignment = Layout.Alignment.ALIGN_NORMAL,
                maxLines = 1
            )
        } else {
            canvas.save()
            canvas.clipRect(titleBoxLeft, headerTop, titleBoxLeft + maxTitleW, headerTop + 72f)
            canvas.drawText(brandTitle, titleBoxLeft, headerTop + 53f, titlePaint)
            canvas.restore()
        }

        val isArabicSubtitle = brandSubtitle.any { it in '\u0600'..'\u06FF' }
        val subPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.muted
            textSize = 21f
            typeface = tajawal
            textAlign = Paint.Align.CENTER
            letterSpacing = if (isArabicSubtitle) 0f else 0.06f
        }
        while (subPaint.measureText(brandSubtitle) > (centerAreaWidth - 12f) && subPaint.textSize > 14f) {
            subPaint.textSize -= 1f
        }
        canvas.save()
        canvas.clipRect(centerAreaLeft, headerTop + 66f, centerAreaRight, headerTop + 116f)
        canvas.drawText(brandSubtitle, centerX, headerTop + 98f, subPaint)
        canvas.restore()

        cursorY = headerTop + qrSize + 28f
        canvas.drawLine(innerLeft, cursorY, innerRight, cursorY, solidDividerPaint)
        cursorY += 28f

        // ==================== ZONE 2: STACKED META ROW (رقم الإيصال: right, تاريخ التحرير: left) ====================
        val metaLabelPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 23f
            typeface = tajawalBold
        }
        val metaValPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 22f
            typeface = tajawal
            textAlign = Paint.Align.CENTER
        }
        val metaColW = 165f
        // Right side (RTL start): Receipt ID
        drawRtlText("رقم الإيصال:", innerRight - metaColW, cursorY, metaColW, metaLabelPaint, Layout.Alignment.ALIGN_NORMAL, 1)
        val fittedReceiptValPaint = autoFitTextSize(booking.receiptNumber.ifBlank { "---" }, metaValPaint, metaColW - 8f, minTextSize = 14f)
        canvas.save()
        canvas.clipRect(innerRight - metaColW, cursorY + 34f, innerRight, cursorY + 74f)
        canvas.drawText(
            booking.receiptNumber.ifBlank { "---" },
            innerRight - metaColW / 2f,
            cursorY + 62f,
            fittedReceiptValPaint
        )
        canvas.restore()
        canvas.drawLine(innerRight - metaColW, cursorY + 74f, innerRight, cursorY + 74f, dottedPaint)

        // Left side (RTL end): Issue Date (dd/MM/yyyy)
        drawRtlText("تاريخ التحرير:", innerLeft, cursorY, metaColW, metaLabelPaint, Layout.Alignment.ALIGN_OPPOSITE, 1)
        val issueDateStr = formatIssueDate(booking.createdAt?.toDate())
        canvas.drawText(issueDateStr, innerLeft + metaColW / 2f, cursorY + 62f, metaValPaint)
        canvas.drawLine(innerLeft, cursorY + 74f, innerLeft + metaColW, cursorY + 74f, dottedPaint)

        cursorY += 120f

        // ==================== ZONE 3: CENTERED TITLE PILL ("إيصال حجز") ====================
        val pillW = 288f
        val pillH = 86f
        val pillRect = RectF(width / 2f - pillW / 2f, cursorY, width / 2f + pillW / 2f, cursorY + pillH)
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.titleBg }
        canvas.drawRoundRect(pillRect, 12f, 12f, pillBgPaint)
        val pillTextPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.titleText
            textSize = 36f
            typeface = tajawalBold
        }
        drawRtlText("إيصال حجز", pillRect.left, pillRect.top + 18f, pillW, pillTextPaint, Layout.Alignment.ALIGN_CENTER, 1)

        cursorY += pillH + 46f

        // ==================== ZONE 4: 2-COLUMN DETAILS GRID (Exact Template Fields) ====================
        val rightColLeft = innerRight - colWidth // RTL Column 1 (Right: 4 rows)
        val leftColLeft = innerLeft              // RTL Column 2 (Left: 5 rows)

        fun drawDottedField(
            colLeft: Float,
            colW: Float,
            rowTop: Float,
            label: String,
            value: String,
            isNumeric: Boolean = false,
            maxLines: Int = 1
        ): Float {
            val labelLeft = colLeft + colW - fieldLabelW
            val valLeft = colLeft
            val valWidth = (colW - fieldLabelW - 14f).coerceAtLeast(60f)

            drawRtlText(label, labelLeft, rowTop + 6f, fieldLabelW, fieldLabelPaint, Layout.Alignment.ALIGN_NORMAL, 1)
            canvas.save()
            val clipBottom = if (maxLines > 1) rowTop + 108f else rowTop + 56f
            canvas.clipRect(valLeft, rowTop - 8f, valLeft + valWidth, clipBottom)
            var drawnHeight = 34f
            if (isNumeric) {
                val fittedMono = autoFitTextSize(value, fieldMonoPaint, valWidth - 4f, minTextSize = 14f)
                canvas.drawText(value, valLeft + valWidth, rowTop + 34f, fittedMono)
            } else {
                val cleanVal = value.trim()
                val fittedRtl = if (cleanVal.isNotEmpty() && maxLines == 1) {
                    autoFitTextSize(cleanVal, fieldValuePaint, valWidth - 4f, minTextSize = 16f)
                } else {
                    fieldValuePaint
                }
                // Too long even at the smallest size: two small lines in the same row, so nothing is cut.
                val twoLines = maxLines == 1 && fittedRtl.measureText(cleanVal) > valWidth - 4f
                val topOffset = if (twoLines) rowTop - 4f else if (fittedRtl.textSize < 19f) rowTop + 10f else rowTop + 6f
                if (cleanVal.isNotEmpty()) {
                    drawnHeight = maxOf(
                        34f,
                        drawRtlText(cleanVal, valLeft, topOffset, valWidth, fittedRtl, Layout.Alignment.ALIGN_NORMAL, if (twoLines) 2 else maxLines)
                    )
                }
            }
            canvas.restore()
            val lineY = if (maxLines > 1 && drawnHeight > 44f) rowTop + drawnHeight + 14f else rowTop + 48f
            canvas.drawLine(valLeft, lineY, valLeft + valWidth, lineY, dottedPaint)
            return lineY
        }

        fun drawDottedMoneyField(
            colLeft: Float,
            colW: Float,
            rowTop: Float,
            label: String,
            amount: Double
        ) {
            val labelLeft = colLeft + colW - fieldLabelW
            val valLeft = colLeft
            val valWidth = colW - fieldLabelW - 14f
            drawRtlText(label, labelLeft, rowTop + 6f, fieldLabelW, fieldLabelPaint, Layout.Alignment.ALIGN_NORMAL, 1)
            drawMoneyValue(
                valLeft = valLeft,
                valWidth = valWidth,
                rowTop = rowTop,
                amountText = formatNumberLatin(amount),
                currencyText = currency,
                numPaint = fieldMonoPaint,
                currPaint = fieldCurrPaint,
                numBaselineOffset = 34f,
                currTopOffset = 9f
            )
            canvas.drawLine(valLeft, rowTop + 48f, valLeft + valWidth, rowTop + 48f, dottedPaint)
        }

        fun drawFullWidthMultiLineField(
            label: String,
            valueLayout: StaticLayout?,
            rowTop: Float
        ): Float {
            val labelLeft = innerRight - fieldLabelW
            val valRight = innerRight - fieldLabelW - 14f
            drawRtlText(label, labelLeft, rowTop + 6f, fieldLabelW, fieldLabelPaint, Layout.Alignment.ALIGN_NORMAL, 1)
            if (valueLayout != null) {
                canvas.save()
                canvas.translate(innerLeft, rowTop + 6f)
                valueLayout.draw(canvas)
                canvas.restore()
            }
            val contentH = maxOf(34f, valueLayout?.height?.toFloat() ?: 34f)
            canvas.drawLine(innerLeft, rowTop + contentH + 14f, valRight, rowTop + contentH + 14f, dottedPaint)
            return rowTop + contentH + 34f
        }

        val (clientPhone1, clientPhone2) = StudioPhoneUtils.splitBookingPhones(
            booking.clientPhone,
            booking.clientPhone2
        )

        val gridStartY = cursorY
        val eventCombined = formatEventDateTime(booking)

        // Right Column (RTL): 4 rows matching official template
        drawDottedField(rightColLeft, colWidth, gridStartY + rowStepY * 0, "اسم العميل:", booking.clientName, maxLines = 1)
        drawDottedField(rightColLeft, colWidth, gridStartY + rowStepY * 1, "الهاتف (1):", clientPhone1, isNumeric = true)
        drawDottedField(rightColLeft, colWidth, gridStartY + rowStepY * 2, "الهاتف (2):", clientPhone2, isNumeric = true)
        val offerBottomY = drawDottedField(
            rightColLeft,
            colWidth,
            gridStartY + rowStepY * 3,
            "العرض:",
            booking.packageName,
            maxLines = 3
        )

        // Left Column (RTL): 5 rows matching official template
        drawDottedField(leftColLeft, colWidth, gridStartY + rowStepY * 0, "المناسبة:", booking.occasionType.ifBlank { "جلسة تصوير" })
        drawDottedField(leftColLeft, colWidth, gridStartY + rowStepY * 1, "تاريخ المناسبة:", eventCombined, isNumeric = true)
        drawDottedMoneyField(leftColLeft, colWidth, gridStartY + rowStepY * 2, "المبلغ الكلي:", fin.finalTotal)
        drawDottedMoneyField(leftColLeft, colWidth, gridStartY + rowStepY * 3, "العربون:", fin.depositAmount)

        // Highlighted Remaining Balance Row (Row 5 of Left Column)
        val remRowTop = gridStartY + rowStepY * 4
        val remLabelLeft = leftColLeft + colWidth - fieldLabelW
        val remBoxLeft = leftColLeft
        val remBoxW = colWidth - fieldLabelW - 14f
        drawRtlText("المبلغ المتبقي:", remLabelLeft, remRowTop + 11f, fieldLabelW, fieldLabelPaint, Layout.Alignment.ALIGN_NORMAL, 1)
        val remBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.highlightBg }
        canvas.drawRect(remBoxLeft, remRowTop, remBoxLeft + remBoxW, remRowTop + 56f, remBgPaint)
        canvas.drawLine(remBoxLeft, remRowTop + 56f, remBoxLeft + remBoxW, remRowTop + 56f, solidDividerPaint)
        val remValPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 25f
            typeface = monoBold
            textAlign = Paint.Align.RIGHT
        }
        val remCurrPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
            color = p.text
            textSize = 22f
            typeface = tajawalBold
        }
        drawMoneyValue(
            valLeft = remBoxLeft,
            valWidth = remBoxW,
            rowTop = remRowTop,
            amountText = formatNumberLatin(fin.remaining),
            currencyText = currency,
            numPaint = remValPaint,
            currPaint = remCurrPaint,
            numBaselineOffset = 38f,
            currTopOffset = 11f,
            rightPadding = 14f
        )

        cursorY = maxOf(gridStartY + rowStepY * 5 + 24f, offerBottomY + 24f)

        // ==================== ZONE 5: FULL-WIDTH SHOOTING LOCATION ROW ====================
        cursorY = drawFullWidthMultiLineField("مكان التصوير:", preLocationLayout, cursorY)

        // Optional Extras & Client Notes Strip (shown only when present so no booking data is lost)
        if (preStripLayout != null) {
            val stripH = preStripLayout.height + 32f
            val stripRect = RectF(innerLeft, cursorY, innerRight, cursorY + stripH)
            val notesBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.notesBg }
            val notesBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.notesBorder
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRoundRect(stripRect, 14f, 14f, notesBgPaint)
            canvas.drawRoundRect(stripRect, 14f, 14f, notesBorderPaint)
            canvas.save()
            canvas.translate(innerLeft + 20f, cursorY + 16f)
            preStripLayout.draw(canvas)
            canvas.restore()
            cursorY += stripH + 24f
        } else {
            cursorY += 18f
        }

        // Hairline Section Divider
        canvas.drawLine(innerLeft, cursorY, innerRight, cursorY, hairlinePaint)
        cursorY += 32f

        // ==================== ZONE 6: BORDERED IMPORTANT NOTES FOOTER BOX ====================
        val notesBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.notesBg }
        val notesBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.notesBorder
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val notesTop = cursorY
        val maxNotesBottom = (height - margin - addressReserve).coerceAtLeast(notesTop + 120f)
        val notesBottom = maxNotesBottom
        val notesRect = RectF(innerLeft, notesTop, innerRight, notesBottom)
        canvas.drawRoundRect(notesRect, 18f, 18f, notesBgPaint)
        canvas.drawRoundRect(notesRect, 18f, 18f, notesBorderPaint)

        canvas.save()
        canvas.clipRect(notesRect)
        var ny = notesTop + 28f
        ny += drawRtlText("ملحوظات هامة:", innerLeft + 28f, ny, contentWidth - 56f, notesHeaderPaint, Layout.Alignment.ALIGN_NORMAL, 1) + 18f

        for (bullet in termsBullets) {
            if (ny > notesBottom - 36f) break
            val h = drawRtlText(
                text = "•  $bullet",
                left = innerLeft + 28f,
                top = ny,
                boxWidth = contentWidth - 56f,
                paint = bulletPaint,
                alignment = Layout.Alignment.ALIGN_NORMAL,
                maxLines = 4
            )
            ny += h + 14f
        }
        canvas.restore()

        // Optional Studio Address line at the bottom of the receipt
        if (studioAddress.isNotBlank()) {
            val addressPaint = TextPaint(CRISP_TEXT_FLAGS).apply {
                color = p.muted
                textSize = 19f
                typeface = tajawalBold
            }
            drawRtlText(
                text = "العنوان: $studioAddress",
                left = innerLeft,
                top = notesBottom + 12f,
                boxWidth = contentWidth,
                paint = addressPaint,
                alignment = Layout.Alignment.ALIGN_CENTER,
                maxLines = 1
            )
        }

        canvas.restore()
        return bitmap
    }

    private fun drawSolidCameraIcon(
        canvas: Canvas,
        left: Float,
        top: Float,
        size: Float,
        color: Int
    ) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val bodyTop = top + size * 0.22f
        val bodyRect = RectF(left, bodyTop, left + size, top + size * 0.92f)
        canvas.drawRoundRect(bodyRect, size * 0.14f, size * 0.14f, fillPaint)

        // Camera top viewfinder hump
        val humpPath = Path().apply {
            moveTo(left + size * 0.28f, bodyTop)
            lineTo(left + size * 0.36f, top + size * 0.08f)
            lineTo(left + size * 0.64f, top + size * 0.08f)
            lineTo(left + size * 0.72f, bodyTop)
            close()
        }
        canvas.drawPath(humpPath, fillPaint)

        // Inner lens ring cutout (white ring) + lens center
        val cx = left + size * 0.5f
        val cy = top + size * 0.57f
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = size * 0.085f
        }
        canvas.drawCircle(cx, cy, size * 0.17f, ringPaint)
    }
}
