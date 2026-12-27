package com.example

import android.content.pm.PackageInstaller
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingCalendarLogic
import com.example.data.BookingConflictDetector
import com.example.data.BookingStatus
import com.example.data.ClientCrmAggregator
import com.example.data.ConnectedDevice
import com.example.data.DeliveryStage
import com.example.data.ExpenseAndTeamAnalytics
import com.example.data.ExpenseCategory
import com.example.data.LocationSession
import com.example.data.PaymentHistoryCodec
import com.example.data.PaymentMethod
import com.example.data.PaymentRecord
import com.example.data.PaymentStatus
import com.example.data.ReceiptExtra
import com.example.data.ReceiptExtrasCodec
import com.example.data.ReceiptPricingCalculator
import com.example.data.StudioArabicSearch
import com.example.data.StudioAccessLinkCodec
import com.example.data.StudioCsvExporter
import com.example.data.StudioExpense
import com.example.data.StudioIntelligenceEngine
import com.example.data.StudioPackage
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.data.StudioRepository
import com.example.data.WhatsAppTemplates
import com.example.location.DeviceVenuePresenceState
import com.example.location.EgyptVenueResolver
import com.example.location.LocalLocationOverlay
import com.example.location.LocalVenuePin
import com.example.location.LocationSessionEngine
import com.example.location.LocationTrackingPrefs
import com.example.location.ProximityAction
import com.example.location.TeamPresenceResolver
import com.example.notifications.SessionReminderScheduler
import com.example.receipt.ReceiptGenerator
import com.example.sync.GoogleSheetsSyncClient
import com.example.ui.BookingFilter
import com.example.ui.BookingListLogic
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.update.AppUpdateInfo
import com.example.update.AppUpdateManager
import com.example.update.AppUpdateUiState
import com.example.update.formatInstallFailureMessage
import com.example.update.isSignatureOrConflictFailure
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.TimeZone

class StudioCoreUnitTest {

    // -------------------------------------------------------------------------
    // 1. Remaining Balance Math & Net Profit Tests
    // -------------------------------------------------------------------------

    @Test
    fun `remaining balance calculates correctly for standard deposit`() {
        val fin = ReceiptPricingCalculator.calculate(
            baseAmount = 5000.0,
            extras = emptyList(),
            depositAmount = 1500.0,
            printCost = 800.0,
            photographerFee = 700.0
        )

        assertEquals(5000.0, fin.finalTotal, 0.001)
        assertEquals(1500.0, fin.depositAmount, 0.001)
        assertEquals(3500.0, fin.remaining, 0.001)
        assertEquals(3500.0, fin.netProfit, 0.001)
        assertEquals(70, fin.profitMarginPercent)
        assertEquals(PaymentStatus.DEPOSIT_PAID, fin.paymentStatus)
    }

    @Test
    fun `remaining balance never goes negative and marks OVERPAID when deposit exceeds total`() {
        val fin = ReceiptPricingCalculator.calculate(
            baseAmount = 3000.0,
            extras = emptyList(),
            depositAmount = 3500.0
        )

        assertEquals(0.0, fin.remaining, 0.001)
        assertEquals(PaymentStatus.OVERPAID, fin.paymentStatus)

        val booking = Booking(totalAmount = 3000.0, depositAmount = 3500.0)
        assertEquals(0.0, booking.remainingAmount(), 0.001)
        assertEquals(1.0f, booking.paymentProgress(), 0.001f)
    }

    @Test
    fun `payment status distinguishes UNPAID and FULLY_PAID and sanitizes negatives`() {
        val unpaid = ReceiptPricingCalculator.calculate(
            baseAmount = 4000.0,
            extras = emptyList(),
            depositAmount = -250.0,
            printCost = -100.0,
            photographerFee = -50.0
        )
        assertEquals(0.0, unpaid.depositAmount, 0.001)
        assertEquals(4000.0, unpaid.remaining, 0.001)
        assertEquals(0.0, unpaid.printCost, 0.001)
        assertEquals(0.0, unpaid.photographerFee, 0.001)
        assertEquals(PaymentStatus.UNPAID, unpaid.paymentStatus)

        val fullyPaid = ReceiptPricingCalculator.calculate(
            baseAmount = 4000.0,
            extras = emptyList(),
            depositAmount = 4000.0
        )
        assertEquals(0.0, fullyPaid.remaining, 0.001)
        assertEquals(PaymentStatus.FULLY_PAID, fullyPaid.paymentStatus)
    }

    // -------------------------------------------------------------------------
    // 2. Package Pricing, Extras Codec & Delivery Date Tests
    // -------------------------------------------------------------------------

    @Test
    fun `package pricing combines base package price and Arabic extras accurately`() {
        val pkg = StudioPackage(
            id = "pkg_wedding_gold",
            name = "باقة الزفاف الذهبية",
            category = "زفاف",
            price = 8500.0,
            defaultPrintCost = 1400.0,
            deliveryDays = 21
        )
        val extras = listOf(
            ReceiptExtra("ميني ألبوم إضافي", 650.0),
            ReceiptExtra("فيديو ريلز انستجرام", 850.0)
        )

        val serialized = ReceiptExtrasCodec.serialize(extras)
        val parsed = ReceiptExtrasCodec.parse(serialized)
        assertEquals(2, parsed.size)
        assertEquals("ميني ألبوم إضافي", parsed[0].label)
        assertEquals(650.0, parsed[0].price, 0.001)
        assertEquals(1500.0, ReceiptExtrasCodec.sumPrice(parsed), 0.001)

        val fin = ReceiptPricingCalculator.calculate(
            baseAmount = pkg.price,
            extras = parsed,
            depositAmount = 4000.0,
            printCost = pkg.defaultPrintCost,
            photographerFee = 1600.0
        )
        assertEquals(8500.0, fin.baseAmount, 0.001)
        assertEquals(1500.0, fin.extrasTotal, 0.001)
        assertEquals(10000.0, fin.finalTotal, 0.001)
        assertEquals(6000.0, fin.remaining, 0.001)
        assertEquals(7000.0, fin.netProfit, 0.001)
        assertEquals(70, fin.profitMarginPercent)
    }

    @Test
    fun `computeDeliveryDateIso adds package deliveryDays to session date`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 1, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val deliveryIso = ReceiptPricingCalculator.computeDeliveryDateIso(cal.timeInMillis, 14)
        assertEquals("2026-05-15", deliveryIso)
        assertEquals("", ReceiptPricingCalculator.computeDeliveryDateIso(cal.timeInMillis, 0))
    }

    // -------------------------------------------------------------------------
    // 3. Booking Conflict Detection Tests
    // -------------------------------------------------------------------------

    @Test
    fun `conflict detector flags overlapping bookings within 2 hours and ignores cancelled or self`() {
        val baseTime = 1_780_000_000_000L
        val oneHour = 60L * 60L * 1000L

        val confirmedSameSlot = Booking(
            id = "b_conflict_1",
            clientName = "أحمد محمود",
            sessionDateMillis = baseTime + (45L * 60L * 1000L), // +45 min -> conflict
            status = BookingStatus.CONFIRMED.name
        )
        val selfBooking = Booking(
            id = "b_self",
            clientName = "الحجز الحالي",
            sessionDateMillis = baseTime,
            status = BookingStatus.CONFIRMED.name
        )
        val cancelledSameSlot = Booking(
            id = "b_cancelled",
            clientName = "عميل ملغي",
            sessionDateMillis = baseTime + (15L * 60L * 1000L),
            status = BookingStatus.CANCELLED.name
        )
        val nonOverlappingSlot = Booking(
            id = "b_far",
            clientName = "سارة علي",
            sessionDateMillis = baseTime + (2L * oneHour), // exactly 2 hours -> allowed
            status = BookingStatus.CONFIRMED.name
        )

        val conflicts = BookingConflictDetector.findConflicts(
            targetSessionMillis = baseTime,
            existingBookings = listOf(confirmedSameSlot, selfBooking, cancelledSameSlot, nonOverlappingSlot),
            excludeBookingId = "b_self"
        )

        assertEquals(1, conflicts.size)
        assertEquals("b_conflict_1", conflicts.first().id)
    }

    @Test
    fun `conflict detector ignores date-only sheet imports without explicit time`() {
        val baseTime = 1_780_000_000_000L
        val dateOnlySheetRow = Booking(
            id = "sheet_1001",
            clientName = "عميل شيت بدون وقت",
            sessionDateMillis = baseTime,
            hasExplicitTime = false,
            status = BookingStatus.CONFIRMED.name
        )
        val explicitBooking = Booking(
            id = "b_explicit",
            clientName = "عميل بوقت محدد",
            sessionDateMillis = baseTime,
            hasExplicitTime = true,
            status = BookingStatus.CONFIRMED.name
        )

        val conflictsAgainstDateOnly = BookingConflictDetector.findConflicts(
            targetSessionMillis = baseTime,
            existingBookings = listOf(dateOnlySheetRow),
            targetHasExplicitTime = true
        )
        assertTrue(conflictsAgainstDateOnly.isEmpty())

        val conflictsWhenTargetDateOnly = BookingConflictDetector.findConflicts(
            targetSessionMillis = baseTime,
            existingBookings = listOf(explicitBooking),
            targetHasExplicitTime = false
        )
        assertTrue(conflictsWhenTargetDateOnly.isEmpty())
    }

    // -------------------------------------------------------------------------
    // 4. Google Sheets Live Apps Script POST Contract & URL Tests
    // -------------------------------------------------------------------------

    @Test
    fun `google sheets post payload emits exact 13 contract keys with DD MM YYYY date and UTF-8 Arabic`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 28, 18, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val booking = Booking(
            id = "bk_9001",
            receiptNumber = "١٠٠٥",
            clientName = "محمد فاروق عبد الله",
            clientPhone = "٠١٠١٢٣٤٥٦٧٨",
            occasionType = "زفاف",
            packageName = "باقة الزفاف الملكية",
            sessionDateMillis = cal.timeInMillis,
            location = "قاعة اللؤلؤة - كورنيش النيل",
            totalAmount = 5000.0,
            depositAmount = 1000.0,
            photographerName = "كريم طارق",
            printCost = 500.0,
            photographerFee = 0.0,
            status = BookingStatus.CONFIRMED.name
        )

        val fields = GoogleSheetsSyncClient.buildBookingFieldsMap(
            booking = booking,
            nowMillis = cal.timeInMillis
        )

        // Exact 13-key contract verification (no renamed or invented keys)
        assertEquals(
            listOf(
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
            ),
            fields.keys.toList()
        )
        assertEquals(13, fields.size)
        assertEquals("1005", fields["receiptId"])
        assertEquals("محمد فاروق عبد الله", fields["clientName"])
        assertEquals("01012345678", fields["phone"])
        assertEquals("زفاف", fields["occasion"])
        assertEquals("28/11/2026", fields["eventDate"])
        assertEquals("قاعة اللؤلؤة - كورنيش النيل", fields["location"])
        assertEquals("5000", fields["totalAmount"])
        assertEquals("1000", fields["deposit"])
        assertEquals("4000", fields["remaining"])
        assertEquals("كريم طارق", fields["photographer"])
        assertEquals("500", fields["printCost"])
        assertEquals("4500", fields["netProfit"])
        assertEquals("باقة الزفاف الملكية | الوقت: 06:30 م", fields["offer"])

        val dateOnlyFields = GoogleSheetsSyncClient.buildBookingFieldsMap(
            booking = booking.copy(hasExplicitTime = false),
            nowMillis = cal.timeInMillis
        )
        assertEquals("باقة الزفاف الملكية", dateOnlyFields["offer"])

        // Verify UTF-8 serialized JSON preserves Arabic text verbatim and contains no extra keys
        val json = GoogleSheetsSyncClient.buildBookingPayloadJson(
            booking = booking,
            nowMillis = cal.timeInMillis
        )
        val roundTripped = String(json.toByteArray(StandardCharsets.UTF_8), StandardCharsets.UTF_8)

        assertTrue(roundTripped.startsWith("{") && roundTripped.endsWith("}"))
        assertTrue(roundTripped.contains("\"receiptId\":\"1005\""))
        assertTrue(roundTripped.contains("\"clientName\":\"محمد فاروق عبد الله\""))
        assertTrue(roundTripped.contains("\"eventDate\":\"28/11/2026\""))
        assertTrue(roundTripped.contains("\"totalAmount\":\"5000\""))
        assertTrue(roundTripped.contains("\"deposit\":\"1000\""))
        assertTrue(roundTripped.contains("\"remaining\":\"4000\""))
        assertTrue(roundTripped.contains("\"netProfit\":\"4500\""))
        assertFalse(roundTripped.contains("\"action\":"))
        assertFalse(roundTripped.contains("\"upsertKey\":"))
    }

    @Test
    fun `apps script url helpers enforce empty default and support optional secret token without changing 13-key JSON`() {
        assertEquals("", com.example.data.DEFAULT_GOOGLE_SHEETS_URL)
        assertEquals("", StudioProfile().googleSheetsUrl)

        val sampleUrl = "https://script.google.com/macros/s/AKfycbSampleTest123/exec"
        assertTrue(GoogleSheetsSyncClient.isValidAppsScriptUrl(sampleUrl))
        assertEquals("$sampleUrl?action=all", GoogleSheetsSyncClient.buildFetchAllUrl(sampleUrl))
        assertEquals(sampleUrl, GoogleSheetsSyncClient.buildPostBaseUrl("$sampleUrl?action=all"))
        assertEquals(
            "$sampleUrl?action=all&token=sec_99",
            GoogleSheetsSyncClient.buildFetchAllUrl(sampleUrl, "sec_99")
        )
        assertEquals(
            "$sampleUrl?token=sec_99",
            GoogleSheetsSyncClient.buildPostBaseUrl(sampleUrl, "sec_99")
        )
        assertFalse(GoogleSheetsSyncClient.isValidAppsScriptUrl(""))
        assertFalse(GoogleSheetsSyncClient.isValidAppsScriptUrl("http://script.google.com/macros/s/abc/exec"))
    }

    // -------------------------------------------------------------------------
    // 5. WorkManager Notification Scheduling Tests
    // -------------------------------------------------------------------------

    @Test
    fun `computeReminderDelayMillis returns null when reminder window already passed to prevent 15s repeat loop`() {
        val now = 1_780_000_000_000L
        val hourMs = 60L * 60L * 1000L

        assertNull(SessionReminderScheduler.computeReminderDelayMillis(now + 24 * hourMs, 0L, now))
        assertNull(SessionReminderScheduler.computeReminderDelayMillis(now - hourMs, 60L, now))

        // Session in 10 hours with 3 hours lead time -> delay = 7 hours
        val normalDelay = SessionReminderScheduler.computeReminderDelayMillis(
            sessionDateMillis = now + 10 * hourMs,
            reminderMinutesBefore = 180L,
            nowMillis = now
        )
        assertNotNull(normalDelay)
        assertEquals(7 * hourMs, normalDelay!!)

        // Session in 1 hour with 24 hours lead time -> window already passed, must return null (no 15s loop)
        val passedWindowDelay = SessionReminderScheduler.computeReminderDelayMillis(
            sessionDateMillis = now + hourMs,
            reminderMinutesBefore = 1440L,
            nowMillis = now
        )
        assertNull(passedWindowDelay)
    }

    @Test
    fun `buildReminderWorkRequest builds valid WorkManager request with Arabic data and tags`() {
        val now = 1_780_000_000_000L
        val hourMs = 60L * 60L * 1000L
        val futureBooking = Booking(
            id = "bk_work_test_1",
            clientName = "ياسمين حسن",
            packageName = "باقة خطوبة VIP",
            sessionDateMillis = now + (48L * hourMs),
            location = "حديقة الأزهر",
            totalAmount = 6000.0,
            depositAmount = 2000.0,
            status = BookingStatus.CONFIRMED.name,
            reminderMinutesBefore = 1440L // 24 hours before -> delay = 24 hours
        )

        val request = SessionReminderScheduler.buildReminderWorkRequest(
            booking = futureBooking,
            currency = "ج.م",
            nowMillis = now
        )
        assertNotNull(request)
        val nonNullRequest = request!!
        val expectedTag = SessionReminderScheduler.uniqueWorkName(futureBooking.id)
        assertTrue(nonNullRequest.tags.contains(expectedTag))
        assertEquals(24L * hourMs, nonNullRequest.workSpec.initialDelay)
        assertEquals("bk_work_test_1", nonNullRequest.workSpec.input.getString(SessionReminderScheduler.EXTRA_BOOKING_ID))
        assertEquals("ياسمين حسن", nonNullRequest.workSpec.input.getString(SessionReminderScheduler.EXTRA_CLIENT_NAME))
        assertEquals("باقة خطوبة VIP", nonNullRequest.workSpec.input.getString(SessionReminderScheduler.EXTRA_PACKAGE_NAME))
        assertEquals("حديقة الأزهر", nonNullRequest.workSpec.input.getString(SessionReminderScheduler.EXTRA_LOCATION))
        assertEquals("4,000 ج.م", nonNullRequest.workSpec.input.getString(SessionReminderScheduler.EXTRA_REMAINING_TEXT))

        // Fully paid booking shows Arabic "مدفوع بالكامل"
        val paidRequest = SessionReminderScheduler.buildReminderWorkRequest(
            booking = futureBooking.copy(depositAmount = 6000.0),
            currency = "ج.م",
            nowMillis = now
        )
        assertNotNull(paidRequest)
        assertEquals("مدفوع بالكامل", paidRequest!!.workSpec.input.getString(SessionReminderScheduler.EXTRA_REMAINING_TEXT))
    }

    @Test
    fun `shouldScheduleReminder skips cancelled, completed, past, or disabled bookings`() {
        val now = 1_780_000_000_000L
        val futureTime = now + (36L * 60L * 60L * 1000L)

        val active = Booking(id = "b1", sessionDateMillis = futureTime, status = BookingStatus.CONFIRMED.name, reminderMinutesBefore = 180L)
        val cancelled = active.copy(id = "b2", status = BookingStatus.CANCELLED.name)
        val completed = active.copy(id = "b3", status = BookingStatus.COMPLETED.name)
        val past = active.copy(id = "b4", sessionDateMillis = now - 60_000L)
        val disabled = active.copy(id = "b5", reminderMinutesBefore = 0L)

        assertTrue(SessionReminderScheduler.shouldScheduleReminder(active, now))
        assertFalse(SessionReminderScheduler.shouldScheduleReminder(cancelled, now))
        assertFalse(SessionReminderScheduler.shouldScheduleReminder(completed, now))
        assertFalse(SessionReminderScheduler.shouldScheduleReminder(past, now))
        assertFalse(SessionReminderScheduler.shouldScheduleReminder(disabled, now))
        assertNull(SessionReminderScheduler.buildReminderWorkRequest(cancelled, "ج.م", now))
    }

    // -------------------------------------------------------------------------
    // 6. Ultra-Sharp HD Receipt Export Specs Tests
    // -------------------------------------------------------------------------

    @Test
    fun `hd receipt export enforces at least 1600px width and 3x density`() {
        val (baseW, baseH) = com.example.receipt.ReceiptGenerator.computeExportDimensions(
            hasExtrasOrNotes = false,
            termsCount = 3
        )
        val (expandedW, expandedH) = com.example.receipt.ReceiptGenerator.computeExportDimensions(
            hasExtrasOrNotes = true,
            termsCount = 5
        )

        assertTrue("Export width must be >= 1600px", baseW >= 1600)
        assertEquals(1800, baseW)
        assertEquals(1800, expandedW)
        assertTrue("Expanded receipt height should grow for extras & terms", expandedH > baseH)
        assertEquals(480, com.example.receipt.ReceiptGenerator.RECEIPT_EXPORT_DENSITY_DPI)
    }

    // -------------------------------------------------------------------------
    // 7. Live Apps Script GET (?action=all) Parser, POST Response & Arabic Digits Tests
    // -------------------------------------------------------------------------

    @Test
    fun `parseBookingsFromSheetResponse parses exact action=all JSON with nextReceiptId and DD MM YYYY dates`() {
        val liveGetJson = """
            {
              "nextReceiptId": 1005,
              "bookings": [
                {
                  "receiptId": "1001",
                  "clientName": "عمر خالد",
                  "phone": "٠١٠١٢٣٤٥٦٧٨",
                  "occasion": "خطوبة",
                  "eventDate": "28/11/2026",
                  "location": "قصر عابدين",
                  "totalAmount": "5000",
                  "deposit": "1000",
                  "remaining": "4000",
                  "photographer": "محمد فاروق",
                  "printCost": "500",
                  "netProfit": "4500",
                  "calendarStatus": "Added",
                  "offer": "باقة الخطوبة الفاخرة"
                },
                {
                  "receiptId": "١٠٠٢",
                  "clientName": "منى علي",
                  "phone": "01200011223",
                  "occasion": "تخرج",
                  "eventDate": "٠٥/١٢/٢٠٢٦",
                  "location": "جامعة القاهرة",
                  "totalAmount": "٣٥٠٠",
                  "deposit": "١٠٠٠",
                  "remaining": "٢٥٠٠",
                  "photographer": "",
                  "printCost": "0",
                  "netProfit": "3500",
                  "calendarStatus": "",
                  "offer": ""
                },
                {
                  "receiptId": "",
                  "clientName": ""
                }
              ]
            }
        """.trimIndent()

        val result = GoogleSheetsSyncClient.parseBookingsFromSheetResponse(liveGetJson, userId = "u_1")
        assertTrue(result.success)
        assertEquals(1005L, result.nextReceiptId)
        assertEquals(2, result.rowCount)

        val first = result.bookings[0]
        assertEquals("1001", first.receiptNumber)
        assertEquals("عمر خالد", first.clientName)
        assertEquals("01012345678", first.clientPhone)
        assertEquals("خطوبة", first.occasionType)
        assertEquals("باقة الخطوبة الفاخرة", first.packageName)
        assertEquals("قصر عابدين", first.location)
        assertEquals("محمد فاروق", first.photographerName)
        assertEquals(5000.0, first.totalAmount, 0.001)
        assertEquals(1000.0, first.depositAmount, 0.001)
        assertEquals(4000.0, first.remainingAmount(), 0.001)
        assertEquals(500.0, first.printCost, 0.001)
        assertEquals(4500.0, first.financials().netProfit, 0.001)
        assertEquals("28/11/2026", GoogleSheetsSyncClient.formatEventDateDdMmYyyy(first.sessionDateMillis))
        assertTrue(first.syncedToSheet)
        assertFalse(first.pendingSync)

        val second = result.bookings[1]
        assertEquals("1002", second.receiptNumber)
        assertEquals("تخرج", second.packageName) // falls back to occasion when offer is empty
        assertEquals(3500.0, second.totalAmount, 0.001)
        assertEquals(1000.0, second.depositAmount, 0.001)
        assertEquals("05/12/2026", GoogleSheetsSyncClient.formatEventDateDdMmYyyy(second.sessionDateMillis))
    }

    @Test
    fun `parsePostResponse marks trimmed Success as synced and preserves exact Error text`() {
        val okRes = GoogleSheetsSyncClient.parsePostResponse("  Success\n", 200)
        assertTrue(okRes.success)

        val errRes = GoogleSheetsSyncClient.parsePostResponse("Error: Missing clientName or totalAmount", 200)
        assertFalse(errRes.success)
        assertEquals("Error: Missing clientName or totalAmount", errRes.message)

        val loginWall = GoogleSheetsSyncClient.parsePostResponse(
            "<html><a href='https://accounts.google.com/ServiceLogin'>Login</a></html>",
            200
        )
        assertFalse(loginWall.success)
        assertTrue(loginWall.message.contains("Anyone"))

        val unexpected = GoogleSheetsSyncClient.parsePostResponse("Unknown text", 200)
        assertFalse(unexpected.success)
        assertEquals("Unknown text", unexpected.message)
    }

    @Test
    fun `studio digits normalizes Arabic-Indic numerals and sanitizes decimal inputs`() {
        assertEquals("01012345678", com.example.data.StudioDigits.normalizeToLatin("٠١٠١٢٣٤٥٦٧٨"))
        assertEquals("4500.5", com.example.data.StudioDigits.sanitizeDecimalInput("٤٥٠٠٫٥abc"))
        assertEquals(4500.5, com.example.data.StudioDigits.parseNumberOrZero("٤,٥٠٠.٥ ج.م"), 0.001)
        assertEquals(0.0, com.example.data.StudioDigits.parseNumberOrZero(""), 0.001)
    }

    // -------------------------------------------------------------------------
    // 8. Real ZXing QR Matrix, BookingListLogic & Sheet Import Helpers Tests
    // -------------------------------------------------------------------------

    @Test
    fun `zxing qr generator produces valid square module matrix and returns null for blank input`() {
        assertNull(ReceiptGenerator.generateQrMatrix(""))
        assertNull(ReceiptGenerator.generateQrMatrix("   "))

        val matrix = ReceiptGenerator.generateQrMatrix("https://faroukstudio.example.com")
        assertNotNull(matrix)
        val nonNull = matrix!!
        assertTrue("QR version 1+ must be at least 21x21", nonNull.size >= 21)
        assertEquals(nonNull.size, nonNull[0].size)
        val hasBlack = nonNull.any { row -> row.any { it } }
        val hasWhite = nonNull.any { row -> row.any { !it } }
        assertTrue(hasBlack && hasWhite)
    }

    @Test
    fun `booking list logic sorts upcoming ascending, others descending, filters balance due, and normalizes Arabic digits`() {
        val now = 1_780_000_000_000L
        val dayMs = 86_400_000L

        val upcomingFar = Booking(
            id = "b_far",
            receiptNumber = "1010",
            clientName = "خالد سمير",
            clientPhone = "01099887766",
            sessionDateMillis = now + 5 * dayMs,
            totalAmount = 5000.0,
            depositAmount = 1000.0,
            status = BookingStatus.CONFIRMED.name
        )
        val upcomingNear = Booking(
            id = "b_near",
            receiptNumber = "1001",
            clientName = "ندى محمود",
            clientPhone = "01122334455",
            sessionDateMillis = now + dayMs,
            totalAmount = 4000.0,
            depositAmount = 4000.0,
            status = BookingStatus.CONFIRMED.name
        )
        val completedDue = Booking(
            id = "b_comp_due",
            receiptNumber = "1002",
            clientName = "طارق علي",
            clientPhone = "01233445566",
            sessionDateMillis = now - 2 * dayMs,
            totalAmount = 3000.0,
            depositAmount = 2000.0,
            status = BookingStatus.COMPLETED.name
        )
        val cancelledDue = Booking(
            id = "b_cancel",
            receiptNumber = "1003",
            clientName = "عميل ملغي",
            clientPhone = "01500000000",
            sessionDateMillis = now - dayMs,
            totalAmount = 2000.0,
            depositAmount = 0.0,
            status = BookingStatus.CANCELLED.name
        )

        val all = listOf(upcomingFar, upcomingNear, completedDue, cancelledDue)

        // UPCOMING -> ascending (nearest first)
        val upcoming = BookingListLogic.filterAndSort(all, "", BookingFilter.UPCOMING, now)
        assertEquals(listOf("b_near", "b_far"), upcoming.map { it.id })

        // ALL -> descending (newest first)
        val allSorted = BookingListLogic.filterAndSort(all, "", BookingFilter.ALL, now)
        assertEquals(listOf("b_far", "b_near", "b_cancel", "b_comp_due"), allSorted.map { it.id })

        // BALANCE_DUE -> non-cancelled with remaining > 0, descending
        val balanceDue = BookingListLogic.filterAndSort(all, "", BookingFilter.BALANCE_DUE, now)
        assertEquals(listOf("b_far", "b_comp_due"), balanceDue.map { it.id })

        // Arabic-Indic search query matches Latin receiptNumber and phone
        val searchReceipt = BookingListLogic.filterAndSort(all, "١٠٠١", BookingFilter.ALL, now)
        assertEquals(listOf("b_near"), searchReceipt.map { it.id })

        val searchPhone = BookingListLogic.filterAndSort(all, "٠١٢٣٣٤٤", BookingFilter.ALL, now)
        assertEquals(listOf("b_comp_due"), searchPhone.map { it.id })
    }

    @Test
    fun `sheet import helpers produce deterministic firestore-safe IDs and filter tombstones and duplicates`() {
        val id1 = StudioRepository.deterministicSheetDocId("١٠٠١")
        val id2 = StudioRepository.deterministicSheetDocId("1001")
        assertEquals(id1, id2)
        assertTrue(Regex("^[a-zA-Z0-9_-]+$").matches(id1))

        val rows = listOf(
            Booking(receiptNumber = "1001", clientName = "أول صف"),
            Booking(receiptNumber = "١٠٠١", clientName = "تكرار رقم الإيصال"),
            Booking(receiptNumber = "1002", clientName = "محذوف سابقاً"),
            Booking(receiptNumber = "1003", clientName = "حجز صالح"),
            Booking(receiptNumber = "   ", clientName = "بدون رقم إيصال")
        )
        val importable = StudioRepository.filterImportableSheetRows(
            sheetBookings = rows,
            deletedReceiptNumbers = listOf("١٠٠٢")
        )
        assertEquals(listOf("1001", "1003"), importable.map { it.receiptNumber })
    }

    // -------------------------------------------------------------------------
    // 9. Full Studio Ecosystem Tests (Calendar, Expenses, CRM, Delivery, CSV)
    // -------------------------------------------------------------------------

    @Test
    fun `booking calendar logic computes monthly Sat-first grid, unique booked days, leap years, and ignores cancelled`() {
        // 2028 is a leap year -> February has 29 days, 366 days in year
        assertTrue(BookingCalendarLogic.isLeapYear(2028))
        assertFalse(BookingCalendarLogic.isLeapYear(2026))
        assertEquals(29, BookingCalendarLogic.daysInMonth(2028, Calendar.FEBRUARY))
        assertEquals(28, BookingCalendarLogic.daysInMonth(2026, Calendar.FEBRUARY))

        // Saturday-first index mapping: Sat=0, Sun=1, ..., Fri=6
        assertEquals(0, BookingCalendarLogic.saturdayFirstIndex(Calendar.SATURDAY))
        assertEquals(1, BookingCalendarLogic.saturdayFirstIndex(Calendar.SUNDAY))
        assertEquals(6, BookingCalendarLogic.saturdayFirstIndex(Calendar.FRIDAY))

        val day10Morning = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 10, 11)
        val day10Evening = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 10, 18)
        val day20 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 20, 16)

        val bookings = listOf(
            Booking(
                id = "b1",
                sessionDateMillis = day10Morning,
                totalAmount = 5000.0,
                depositAmount = 2000.0,
                printCost = 500.0,
                status = BookingStatus.CONFIRMED.name
            ),
            Booking(
                id = "b2",
                sessionDateMillis = day10Evening,
                totalAmount = 3000.0,
                depositAmount = 3000.0,
                status = BookingStatus.COMPLETED.name
            ),
            Booking(
                id = "b3_cancelled",
                sessionDateMillis = day20,
                totalAmount = 9000.0,
                depositAmount = 0.0,
                status = BookingStatus.CANCELLED.name
            )
        )

        val monthData = BookingCalendarLogic.buildMonthGrid(
            year = 2026,
            monthZeroBased = Calendar.NOVEMBER,
            bookings = bookings,
            todayMillis = day10Morning
        )
        assertEquals(30, monthData.days.size)
        // Nov 1, 2026 is Sunday -> Sat-first leading blanks = 1
        assertEquals(1, monthData.leadingBlanks)
        assertEquals(2, monthData.kpis.activeBookingsCount)
        assertEquals(1, monthData.kpis.uniqueBookedDays) // Both active bookings on Nov 10
        assertEquals(8000.0, monthData.kpis.revenue, 0.001)
        assertEquals(5000.0, monthData.kpis.collected, 0.001)
        assertEquals(3000.0, monthData.kpis.remaining, 0.001)

        val yearly = BookingCalendarLogic.buildYearlySummary(2026, bookings)
        assertEquals(12, yearly.months.size)
        assertEquals(365, yearly.totalDaysInYear)
        assertEquals(2, yearly.totalBookings)
        assertEquals(1, yearly.totalUniqueBookedDays)
        assertEquals(8000.0, yearly.totalRevenue, 0.001)
        assertEquals(2, yearly.months[Calendar.NOVEMBER].activeBookingsCount)

        assertEquals("12.5k", BookingCalendarLogic.formatCompactAmount(12500.0))
        assertEquals("1M", BookingCalendarLogic.formatCompactAmount(1_000_000.0))
    }

    @Test
    fun `expense and team analytics calculates real net profit, photographer payouts, and overdue deliveries`() {
        val nov10 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 10, 15)
        val nov25 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 25, 12)

        val bookings = listOf(
            Booking(
                id = "b1",
                clientName = "أحمد علي",
                sessionDateMillis = nov10,
                deliveryDate = "2026-11-20", // Overdue relative to Nov 25
                totalAmount = 10000.0,
                depositAmount = 6000.0,
                printCost = 1000.0,
                photographerName = "كريم طارق",
                photographerFee = 1500.0,
                photographerPaid = false,
                status = BookingStatus.COMPLETED.name,
                deliveryStage = DeliveryStage.EDITING.name
            ),
            Booking(
                id = "b2",
                clientName = "سارة حسن",
                sessionDateMillis = nov10,
                deliveryDate = "2026-11-27", // Due within 3 days of Nov 25
                totalAmount = 5000.0,
                depositAmount = 5000.0,
                printCost = 500.0,
                photographerName = "كريم طارق",
                photographerFee = 1000.0,
                photographerPaid = true,
                status = BookingStatus.IN_PROGRESS.name,
                deliveryStage = DeliveryStage.PRINTING.name
            ),
            Booking(
                id = "b3_delivered",
                clientName = "يوسف محمود",
                sessionDateMillis = nov10,
                deliveryDate = "2026-11-18",
                totalAmount = 4000.0,
                depositAmount = 4000.0,
                status = BookingStatus.COMPLETED.name,
                deliveryStage = DeliveryStage.DELIVERED.name
            )
        )
        val expenses = listOf(
            StudioExpense(id = "e1", title = "إيجار", category = ExpenseCategory.RENT.name, amount = 2000.0, dateMillis = nov10),
            StudioExpense(id = "e2", title = "إعلان", category = ExpenseCategory.ADS.name, amount = 500.0, dateMillis = nov10)
        )

        val report = ExpenseAndTeamAnalytics.computeFinancialReport(bookings, expenses, 2026, Calendar.NOVEMBER)
        assertEquals(3, report.bookingsCount)
        assertEquals(19000.0, report.revenue, 0.001)
        assertEquals(1500.0, report.printCosts, 0.001)
        assertEquals(2500.0, report.photographerFees, 0.001)
        assertEquals(2500.0, report.operatingExpenses, 0.001)
        // Real net profit = 19000 - 1500 - 2500 - 2500 = 12500
        assertEquals(12500.0, report.realNetProfit, 0.001)

        val payouts = ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(bookings)
        assertEquals(1, payouts.size)
        assertEquals("كريم طارق", payouts[0].photographerName)
        assertEquals(2500.0, payouts[0].totalFees, 0.001)
        assertEquals(1000.0, payouts[0].paidFees, 0.001)
        assertEquals(1500.0, payouts[0].unpaidFees, 0.001)
        assertEquals(listOf("b1"), payouts[0].unpaidBookingIds)

        val pendingDeliveries = ExpenseAndTeamAnalytics.findPendingDeliveries(bookings, nov25)
        assertEquals(2, pendingDeliveries.size)
        assertEquals("b1", pendingDeliveries[0].booking.id)
        assertTrue(pendingDeliveries[0].isOverdue)
        assertEquals("b2", pendingDeliveries[1].booking.id)
        assertTrue(pendingDeliveries[1].isDueWithin3Days)
    }

    @Test
    fun `client crm aggregator deduplicates normalized Arabic and Latin phones and flags VIP clients`() {
        val bookings = listOf(
            Booking(id = "b1", clientName = "أحمد محمد", clientPhone = "٠١٠١٢٣٤٥٦٧٨", totalAmount = 5000.0, depositAmount = 2000.0, sessionDateMillis = 1000L),
            Booking(id = "b2", clientName = "أحمد محمد", clientPhone = "+201012345678", totalAmount = 4000.0, depositAmount = 4000.0, sessionDateMillis = 2000L),
            Booking(id = "b3", clientName = "منى سعيد", clientPhone = "01299887766", totalAmount = 3000.0, depositAmount = 1000.0, sessionDateMillis = 3000L)
        )

        val clients = ClientCrmAggregator.aggregateClients(bookings)
        assertEquals(2, clients.size)
        // VIP client sorted first even if last session was earlier
        val vip = clients[0]
        assertTrue(vip.isVip)
        assertEquals(2, vip.bookingCount)
        assertEquals(9000.0, vip.totalAmount, 0.001)
        assertEquals(3000.0, vip.totalRemaining, 0.001)

        val suggestions = ClientCrmAggregator.suggestClients("٠١٠١٢٣", bookings)
        assertEquals(1, suggestions.size)
        assertEquals("أحمد محمد", suggestions[0].name)
    }

    @Test
    fun `payment history codec round-trips and appends payment installments cleanly`() {
        val initial = PaymentHistoryCodec.append(
            "",
            PaymentRecord(amount = 1500.0, method = PaymentMethod.INSTAPAY.name, dateMillis = 1000L, note = "عربون الحجز")
        )
        val second = PaymentHistoryCodec.append(
            initial,
            PaymentRecord(amount = 2500.0, method = PaymentMethod.CASH.name, dateMillis = 2000L, note = "دفعة ثانية")
        )

        val parsed = PaymentHistoryCodec.parse(second)
        assertEquals(2, parsed.size)
        assertEquals(1500.0, parsed[0].amount, 0.001)
        assertEquals(PaymentMethod.INSTAPAY, parsed[0].methodEnum())
        assertEquals(2500.0, parsed[1].amount, 0.001)
        assertEquals("دفعة ثانية", parsed[1].note)
    }

    @Test
    fun `csv exporter prepends UTF-8 BOM and escapes Arabic values and commas`() {
        val booking = Booking(
            receiptNumber = "1050",
            clientName = "خالد, محمود",
            packageName = "باقة \"الزفاف\"",
            totalAmount = 6000.0,
            depositAmount = 2000.0
        )
        val expense = StudioExpense(
            title = "معدات إضاءة",
            category = ExpenseCategory.EQUIPMENT.name,
            amount = 1000.0
        )
        val csv = StudioCsvExporter.buildCsvContent(
            bookings = listOf(booking),
            expenses = listOf(expense),
            currency = "ج.م",
            periodLabel = "نوفمبر 2026",
            studioName = "استوديو النخبة"
        )
        assertTrue("CSV must start with UTF-8 BOM for Arabic Excel support", csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("تقرير استوديو النخبة المالي"))
        assertTrue(csv.contains("\"خالد, محمود\""))
        assertTrue(csv.contains("\"باقة \"\"الزفاف\"\"\""))
        assertTrue(csv.contains("صافي الربح الحقيقي,5000"))
    }

    @Test
    fun `csv exporter guards against Excel formula injection and preserves clean numeric formatting`() {
        val booking = Booking(
            receiptNumber = "1051",
            clientName = "=CMD|' /C calc'!A0",
            clientPhone = "+201012345678",
            occasionType = "-زفاف",
            packageName = "@باقة",
            totalAmount = 1000.0,
            depositAmount = 250.5,
            printCost = 1500.0
        )
        val expense = StudioExpense(
            title = "+إيجار إضافي",
            category = ExpenseCategory.RENT.name,
            amount = 500.0,
            note = "=SUM(A1:A5)"
        )

        val csv = StudioCsvExporter.buildCsvContent(
            bookings = listOf(booking),
            expenses = listOf(expense),
            currency = "ج.م",
            periodLabel = "ديسمبر 2026"
        )
        assertTrue(csv.contains("'=CMD|' /C calc'!A0"))
        assertTrue(csv.contains("'+201012345678"))
        assertTrue(csv.contains("'-زفاف"))
        assertTrue(csv.contains("'@باقة"))
        assertTrue(csv.contains("'+إيجار إضافي"))
        assertTrue(csv.contains("'=SUM(A1:A5)"))
        // Decimal kept cleanly without trailing zeros, negative net profit preserved as real number
        assertTrue(csv.contains(",250.5,"))
        assertTrue(csv.contains("صافي الربح الحقيقي,-1000"))
    }

    @Test
    fun `csv exporter keeps an order on one line whatever its notes hold`() {
        val order = Booking(receiptNumber = "1052", clientName = "منى", notes = "سطر\r=1+1\n+2\u2028@x\tآخر", location = "\r=HYPERLINK(1)")
        val csv = StudioCsvExporter.buildCsvContent(listOf(order), emptyList(), "ج.م", "ديسمبر 2026")
        val line = csv.lines().single { "1052" in it }
        assertTrue(line, "سطر =1+1 +2 @x آخر" in line)
        assertTrue(line, "' =HYPERLINK(1)" in line)
        assertFalse(line, line.any { it == '\r' || it == '\t' || it == '\u2028' })
    }

    @Test
    fun `receipt generator normalizes Arabic-Indic phone digits for WhatsApp and dialer`() {
        assertEquals("201012345678", ReceiptGenerator.normalizeWhatsAppPhone("٠١٠١٢٣٤٥٦٧٨"))
        assertEquals("201012345678", ReceiptGenerator.normalizeWhatsAppPhone("+٢٠ ١٠١٢٣٤٥٦٧٨"))
        assertEquals("201012345678", ReceiptGenerator.normalizeWhatsAppPhone("٠٠٢٠١٠١٢٣٤٥٦٧٨"))
        assertEquals("01012345678", ReceiptGenerator.normalizeDialPhone("٠١٠-١٢٣٤-٥٦٧٨"))
        assertEquals("+201012345678", ReceiptGenerator.normalizeDialPhone("+٢٠ ١٠١٢٣٤٥٦٧٨"))
        assertEquals("", ReceiptGenerator.normalizeDialPhone("   "))
    }

    @Test
    fun `client crm aggregator counts only active bookings in bookingCount to match VIP status`() {
        val bookings = listOf(
            Booking(
                id = "b_active_1",
                clientName = "رامي نبيل",
                clientPhone = "01055554444",
                totalAmount = 4000.0,
                depositAmount = 1000.0,
                status = BookingStatus.CONFIRMED.name,
                sessionDateMillis = 1000L
            ),
            Booking(
                id = "b_cancelled_1",
                clientName = "رامي نبيل",
                clientPhone = "٠١٠٥٥٥٥٤٤٤٤",
                totalAmount = 6000.0,
                depositAmount = 0.0,
                status = BookingStatus.CANCELLED.name,
                sessionDateMillis = 2000L
            )
        )

        val clients = ClientCrmAggregator.aggregateClients(bookings)
        assertEquals(1, clients.size)
        val client = clients[0]
        assertEquals(1, client.bookingCount)
        assertEquals(2, client.totalBookingsCount)
        assertFalse("Client with 1 active + 1 cancelled booking must not be VIP", client.isVip)
        assertEquals(4000.0, client.totalAmount, 0.001)
    }

    @Test
    fun `payment history reconciliation keeps history sum aligned when deposit is edited`() {
        // 1. Single initial payment updated from 1000 -> 1500
        val singleRaw = PaymentHistoryCodec.serialize(
            listOf(PaymentRecord(amount = 1000.0, method = PaymentMethod.CASH.name, dateMillis = 1000L, note = "عربون الحجز"))
        )
        val updatedSingle = PaymentHistoryCodec.reconcileForDepositChange(
            existingHistoryRaw = singleRaw,
            previousDeposit = 1000.0,
            newDeposit = 1500.0,
            paymentMethod = PaymentMethod.INSTAPAY.name,
            totalAmount = 5000.0,
            nowMillis = 2000L
        )
        val parsedSingle = PaymentHistoryCodec.parse(updatedSingle)
        assertEquals(1, parsedSingle.size)
        assertEquals(1500.0, parsedSingle[0].amount, 0.001)

        // 2. Multiple payments (1000 + 500 = 1500) increased to 2200 -> appends 700 adjustment
        val multiRaw = PaymentHistoryCodec.append(
            singleRaw,
            PaymentRecord(amount = 500.0, method = PaymentMethod.VODAFONE_CASH.name, dateMillis = 1500L, note = "دفعة ثانية")
        )
        val increased = PaymentHistoryCodec.reconcileForDepositChange(
            existingHistoryRaw = multiRaw,
            previousDeposit = 1500.0,
            newDeposit = 2200.0,
            paymentMethod = PaymentMethod.CASH.name,
            totalAmount = 5000.0,
            nowMillis = 3000L
        )
        val parsedIncreased = PaymentHistoryCodec.parse(increased)
        assertEquals(3, parsedIncreased.size)
        assertEquals(2200.0, parsedIncreased.sumOf { it.amount }, 0.001)
        assertEquals(700.0, parsedIncreased.last().amount, 0.001)

        // 3. Multiple payments (1000 + 500 = 1500) reduced to 1200 -> trims latest payment so sum == 1200
        val decreased = PaymentHistoryCodec.reconcileForDepositChange(
            existingHistoryRaw = multiRaw,
            previousDeposit = 1500.0,
            newDeposit = 1200.0,
            paymentMethod = PaymentMethod.CASH.name,
            totalAmount = 5000.0,
            nowMillis = 4000L
        )
        val parsedDecreased = PaymentHistoryCodec.parse(decreased)
        assertEquals(2, parsedDecreased.size)
        assertEquals(1200.0, parsedDecreased.sumOf { it.amount }, 0.001)

        // 4. Reset deposit to 0 -> clears history
        val cleared = PaymentHistoryCodec.reconcileForDepositChange(
            existingHistoryRaw = multiRaw,
            previousDeposit = 1500.0,
            newDeposit = 0.0,
            paymentMethod = PaymentMethod.CASH.name
        )
        assertEquals("", cleared)
    }

    @Test
    fun `extractPackageNameFromOffer strips appended extras summary to prevent duplicate concatenation on re-import`() {
        assertEquals(
            "باقة الزفاف الملكية",
            GoogleSheetsSyncClient.extractPackageNameFromOffer("باقة الزفاف الملكية | ألبوم إضافي:500")
        )
        assertEquals(
            "باقة خطوبة VIP",
            GoogleSheetsSyncClient.extractPackageNameFromOffer("باقة خطوبة VIP", existingPackageName = "قديمة")
        )
        assertEquals(
            "باقة موجودة",
            GoogleSheetsSyncClient.extractPackageNameFromOffer("", existingPackageName = "باقة موجودة")
        )
    }

    // -------------------------------------------------------------------------
    // 10. Smart Auto-Complete Past Bookings Lifecycle Tests
    // -------------------------------------------------------------------------

    @Test
    fun `auto lifecycle logic selects past active bookings and preserves today, excluded, completed, and cancelled`() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 27, 19, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todayStart = BookingAutoLifecycleLogic.startOfTodayMillis(now)
        val todayMorningPassedHour = todayStart + (9L * 60L * 60L * 1000L) // 09:00 today (earlier than 19:30, still today!)
        val yesterdayLateNight = todayStart - 60_000L // 23:59 yesterday
        val twoDaysAgo = todayStart - (36L * 60L * 60L * 1000L)

        val pastConfirmed = Booking(id = "past_conf", sessionDateMillis = yesterdayLateNight, status = BookingStatus.CONFIRMED.name)
        val pastPending = Booking(id = "past_pend", sessionDateMillis = twoDaysAgo, status = BookingStatus.PENDING.name)
        val pastInProgress = Booking(id = "past_prog", sessionDateMillis = twoDaysAgo, status = BookingStatus.IN_PROGRESS.name)
        val pastReopenedExcluded = Booking(id = "past_reopened", sessionDateMillis = twoDaysAgo, status = BookingStatus.IN_PROGRESS.name)
        val pastCompleted = Booking(id = "past_comp", sessionDateMillis = twoDaysAgo, status = BookingStatus.COMPLETED.name)
        val pastCancelled = Booking(id = "past_cancel", sessionDateMillis = twoDaysAgo, status = BookingStatus.CANCELLED.name)
        val todayEarlierHour = Booking(id = "today_morning", sessionDateMillis = todayMorningPassedHour, status = BookingStatus.CONFIRMED.name)
        val undated = Booking(id = "undated", sessionDateMillis = 0L, status = BookingStatus.CONFIRMED.name)
        val blankId = Booking(id = "", sessionDateMillis = twoDaysAgo, status = BookingStatus.CONFIRMED.name)

        val candidates = BookingAutoLifecycleLogic.findPastActiveBookingsToComplete(
            bookings = listOf(
                pastConfirmed,
                pastPending,
                pastInProgress,
                pastReopenedExcluded,
                pastCompleted,
                pastCancelled,
                todayEarlierHour,
                undated,
                blankId
            ),
            nowMillis = now,
            excludedBookingIds = setOf("past_reopened")
        )

        assertEquals(
            setOf("past_conf", "past_pend", "past_prog"),
            candidates.map { it.id }.toSet()
        )
    }

    @Test
    fun `google sheets import marks yesterday booking with remaining balance as COMPLETED while keeping balance collectible`() {
        val yesterdayCal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, -1)
        }
        val yesterdayDdMmYyyy = GoogleSheetsSyncClient.formatEventDateDdMmYyyy(yesterdayCal.timeInMillis)

        val sheetJson = """
            {
              "nextReceiptId": 2005,
              "bookings": [
                {
                  "receiptId": "2001",
                  "clientName": "حسام الدين",
                  "phone": "01011223344",
                  "occasion": "زفاف",
                  "eventDate": "$yesterdayDdMmYyyy",
                  "location": "قاعة الماسة",
                  "totalAmount": "8000",
                  "deposit": "3000",
                  "remaining": "5000",
                  "photographer": "محمد فاروق",
                  "printCost": "800",
                  "netProfit": "7200",
                  "calendarStatus": "Added",
                  "offer": "باقة الزفاف الذهبية"
                },
                {
                  "receiptId": "2002",
                  "clientName": "عميل ملغي أمس",
                  "phone": "01099887766",
                  "occasion": "خطوبة",
                  "eventDate": "$yesterdayDdMmYyyy",
                  "location": "نادي الجزيرة",
                  "totalAmount": "4000",
                  "deposit": "0",
                  "remaining": "4000",
                  "photographer": "",
                  "printCost": "0",
                  "netProfit": "4000",
                  "calendarStatus": "ملغي",
                  "offer": "باقة خطوبة"
                }
              ]
            }
        """.trimIndent()

        val parsed = GoogleSheetsSyncClient.parseBookingsFromSheetResponse(sheetJson, userId = "u_test")
        assertTrue(parsed.success)
        assertEquals(2, parsed.bookings.size)

        val pastWithBalance = parsed.bookings[0]
        assertEquals(BookingStatus.COMPLETED, pastWithBalance.statusEnum())
        assertEquals(5000.0, pastWithBalance.remainingAmount(), 0.001)

        // Cancelled row from yesterday must remain CANCELLED
        val cancelledYesterday = parsed.bookings[1]
        assertEquals(BookingStatus.CANCELLED, cancelledYesterday.statusEnum())

        // Verify filter consistency for auto-completed booking with remaining balance
        val now = System.currentTimeMillis()
        assertTrue(BookingListLogic.filterAndSort(listOf(pastWithBalance), "", BookingFilter.UPCOMING, now).isEmpty())
        assertEquals(1, BookingListLogic.filterAndSort(listOf(pastWithBalance), "", BookingFilter.COMPLETED, now).size)
        assertEquals(1, BookingListLogic.filterAndSort(listOf(pastWithBalance), "", BookingFilter.BALANCE_DUE, now).size)
    }

    // -------------------------------------------------------------------------
    // 10. Smart Intelligence Engine, Conflict Resolution & Arabic Search Tests
    // -------------------------------------------------------------------------

    @Test
    fun `arabic normalization unifies hamza ta-marbuta and digits across crm and payouts`() {
        val norm = StudioArabicSearch.normalize("أَحْمَد إِبْرَاهِيم مصطفى")
        assertEquals("احمد ابراهيم مصطفي", norm)
        assertTrue(StudioArabicSearch.containsAny(StudioArabicSearch.normalize("ساره"), "سارة محمود"))

        val b1 = Booking(id = "1", clientName = "سارة محمد", clientPhone = "01011223344", photographerName = "أحمد عادل", photographerFee = 500.0)
        val b2 = Booking(id = "2", clientName = "ساره محمد", clientPhone = "201011223344", photographerName = "احمد عادل", photographerFee = 300.0)
        val clients = ClientCrmAggregator.aggregateClients(listOf(b1, b2))
        assertEquals(1, clients.size)
        assertTrue(clients.first().isVip)

        val payouts = ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(listOf(b1, b2))
        assertEquals(1, payouts.size)
        assertEquals(800.0, payouts.first().totalFees, 0.001)
    }

    @Test
    fun `upcoming filter retains same-day noon booking late at night`() {
        val todayCal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val lateNightSameDay = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 15, 22, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todayNoonBooking = Booking(
            id = "b_today",
            clientName = "حجز اليوم",
            sessionDateMillis = todayCal.timeInMillis,
            hasExplicitTime = false,
            status = BookingStatus.CONFIRMED.name
        )
        val filtered = BookingListLogic.filterAndSort(
            bookings = listOf(todayNoonBooking),
            searchQuery = "",
            selectedFilter = BookingFilter.UPCOMING,
            nowMillis = lateNightSameDay
        )
        assertEquals(1, filtered.size)
    }

    @Test
    fun `sheet iso midnight parses as date-only noon without false time`() {
        assertFalse(GoogleSheetsSyncClient.hasExplicitTimeInRawDate("2026-11-28T00:00:00.000Z"))
        assertTrue(GoogleSheetsSyncClient.hasExplicitTimeInRawDate("2026-11-28T16:30:00.000Z"))

        val parsedMillis = GoogleSheetsSyncClient.parseSessionMillis("2026-11-28T00:00:00.000Z")
        val cal = Calendar.getInstance().apply { timeInMillis = parsedMillis }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, cal.get(Calendar.MONTH))
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(12, cal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun `conflict detector handles photographer conflicts and suggests free slots`() {
        val dayCal = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 10, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val existing = Booking(
            id = "e1",
            clientName = "كريم",
            photographerName = "محمود حسن",
            sessionDateMillis = dayCal.timeInMillis,
            hasExplicitTime = true,
            status = BookingStatus.CONFIRMED.name
        )
        val photoConflicts = BookingConflictDetector.findPhotographerConflicts(
            targetSessionMillis = dayCal.timeInMillis + 3_600_000L,
            photographerName = "محمود حسن",
            existingBookings = listOf(existing)
        )
        assertEquals(1, photoConflicts.size)

        val freeSlots = BookingConflictDetector.suggestAvailableSlotsOnDay(
            dayMillis = dayCal.timeInMillis,
            existingBookings = listOf(existing),
            slotDurationHours = 2
        )
        assertTrue(freeSlots.isNotEmpty())
        assertTrue(freeSlots.none { kotlin.math.abs(it - dayCal.timeInMillis) < 2L * 3_600_000L })
    }

    @Test
    fun `smart whatsapp ordering and arabic plurals work accurately`() {
        assertEquals("يومان", BookingAutoLifecycleLogic.formatArabicDaysCount(2))
        assertEquals("5 أيام", BookingAutoLifecycleLogic.formatArabicDaysCount(5))
        assertEquals("15 يوم", BookingAutoLifecycleLogic.formatArabicDaysCount(15))

        val readyBooking = Booking(
            id = "r1",
            clientName = "ندى",
            deliveryStage = DeliveryStage.READY.name,
            galleryLink = "https://example.com/gallery"
        )
        val ordered = WhatsAppTemplates.buildSmartOrderedForBooking(readyBooking, StudioProfile())
        assertEquals("gallery_ready", ordered.first().id)
    }

    @Test
    fun `intelligence engine scores priorities and detects 14-day undated overdue delivery`() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 25, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val oldSession = now - 20L * 24L * 60L * 60L * 1000L
        val overdueBooking = Booking(
            id = "o1",
            receiptNumber = "1020",
            clientName = "طارق",
            sessionDateMillis = oldSession,
            deliveryDate = "",
            deliveryStage = DeliveryStage.EDITING.name,
            status = BookingStatus.COMPLETED.name,
            totalAmount = 5000.0,
            depositAmount = 3000.0
        )
        val pendingDeliveries = ExpenseAndTeamAnalytics.findPendingDeliveries(listOf(overdueBooking), now)
        assertEquals(1, pendingDeliveries.size)
        assertTrue(pendingDeliveries.first().isOverdue)

        val pulse = StudioIntelligenceEngine.computePulse(listOf(overdueBooking), emptyList(), "ج.م", now)
        assertEquals(1, pulse.overdueDeliveryCount)
        assertTrue(pulse.totalOverdueReceivables == 2000.0)
        assertNotNull(pulse.topPriority)
        assertTrue(pulse.insights.none { it.id == "overdue_deliveries" })
        assertTrue(pulse.insights.isNotEmpty())
        assertEquals("0", ReceiptGenerator.formatNumberLatin(-0.0001))
    }

    @Test
    fun `confirmed filter excludes pending completed and cancelled bookings`() {
        val now = System.currentTimeMillis()
        val bookings = listOf(
            Booking(id = "c1", clientName = "مؤكد 1", sessionDateMillis = now + 100_000L, status = BookingStatus.CONFIRMED.name),
            Booking(id = "p1", clientName = "انتظار", sessionDateMillis = now + 50_000L, status = BookingStatus.PENDING.name),
            Booking(id = "d1", clientName = "مكتمل", sessionDateMillis = now - 100_000L, status = BookingStatus.COMPLETED.name),
            Booking(id = "x1", clientName = "ملغي", sessionDateMillis = now + 200_000L, status = BookingStatus.CANCELLED.name),
            Booking(id = "c2", clientName = "مؤكد 2", sessionDateMillis = now + 300_000L, status = BookingStatus.CONFIRMED.name)
        )
        val confirmedOnly = BookingListLogic.filterAndSort(bookings, "", BookingFilter.CONFIRMED, now)
        assertEquals(listOf("c1", "c2"), confirmedOnly.map { it.id })
    }

    @Test
    fun `calendar grid and thread-local formatters remain consistent under repeated calls`() {
        val sampleTime = Calendar.getInstance().apply {
            set(2026, Calendar.JULY, 18, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val b = Booking(id = "cal1", clientName = "يوسف", sessionDateMillis = sampleTime, status = BookingStatus.CONFIRMED.name)
        val grid = BookingCalendarLogic.buildMonthGrid(2026, Calendar.JULY, listOf(b), sampleTime)
        assertEquals(31, grid.days.size)
        assertEquals(1, grid.days[17].activeBookingsCount)
        assertTrue(grid.days[17].isToday)
        assertEquals("12,500", ReceiptGenerator.formatNumberLatin(12500.0))
        assertEquals("12,500", ReceiptGenerator.formatNumberLatin(12500.0))
    }

    // -------------------------------------------------------------------------
    // 14. Regression Tests for Lifecycle, Filters, Conflicts & Sync Fixes
    // -------------------------------------------------------------------------

    @Test
    fun `DST countdown rounding and addLocalDays handle 23-hour spring-forward transitions`() {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"))
            // Verify calendar-day arithmetic around Cairo DST spring-forward (2026-04-24 00:00 -> 01:00)
            val beforeDst = Calendar.getInstance().apply {
                set(2026, Calendar.APRIL, 23, 23, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val plusFourDays = BookingAutoLifecycleLogic.addLocalDays(beforeDst, 4)
            val plusCal = Calendar.getInstance().apply { timeInMillis = plusFourDays }
            assertEquals(2026, plusCal.get(Calendar.YEAR))
            assertEquals(Calendar.APRIL, plusCal.get(Calendar.MONTH))
            assertEquals(27, plusCal.get(Calendar.DAY_OF_MONTH))
            assertEquals(23, plusCal.get(Calendar.HOUR_OF_DAY))

            val now = Calendar.getInstance().apply {
                set(2026, Calendar.APRIL, 23, 12, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val targetSession = Calendar.getInstance().apply {
                set(2026, Calendar.APRIL, 26, 15, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val countdown = BookingAutoLifecycleLogic.formatSmartCountdownArabic(
                sessionMillis = targetSession,
                hasExplicitTime = true,
                nowMillis = now
            )
            assertEquals("بعد 3 أيام", countdown)
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    @Test
    fun `BookingFilter PENDING and IN_PROGRESS match only their respective statuses`() {
        val now = 1_780_000_000_000L
        val bookings = listOf(
            Booking(id = "p1", clientName = "قيد الانتظار", sessionDateMillis = now + 50_000L, status = BookingStatus.PENDING.name),
            Booking(id = "c1", clientName = "مؤكد", sessionDateMillis = now + 60_000L, status = BookingStatus.CONFIRMED.name),
            Booking(id = "i1", clientName = "قيد التنفيذ", sessionDateMillis = now + 70_000L, status = BookingStatus.IN_PROGRESS.name),
            Booking(id = "d1", clientName = "مكتمل", sessionDateMillis = now - 50_000L, status = BookingStatus.COMPLETED.name)
        )
        assertEquals(listOf("p1"), BookingListLogic.filterAndSort(bookings, "", BookingFilter.PENDING, now).map { it.id })
        assertEquals(listOf("i1"), BookingListLogic.filterAndSort(bookings, "", BookingFilter.IN_PROGRESS, now).map { it.id })
    }

    @Test
    fun `suggestAvailableSlotsOnDay excludes photographer conflicts at the same hour`() {
        val day = Calendar.getInstance().apply {
            set(2026, Calendar.AUGUST, 10, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dateOnlyBooking = Booking(
            id = "b_date_only",
            clientName = "حجز بدون ساعة",
            sessionDateMillis = day,
            hasExplicitTime = false,
            location = "قاعة أخرى",
            photographerName = "فاروق",
            status = BookingStatus.CONFIRMED.name
        )
        val withoutPhotographerCheck = BookingConflictDetector.suggestAvailableSlotsOnDay(
            dayMillis = day,
            existingBookings = listOf(dateOnlyBooking),
            preferredHours = listOf(10, 12),
            photographerName = ""
        )
        assertEquals(2, withoutPhotographerCheck.size)

        val blockedByPhotographer = BookingConflictDetector.suggestAvailableSlotsOnDay(
            dayMillis = day,
            existingBookings = listOf(dateOnlyBooking),
            preferredHours = listOf(10, 12),
            photographerName = "فاروق"
        )
        assertTrue(blockedByPhotographer.isEmpty())

        val tenAm = Calendar.getInstance().apply {
            timeInMillis = day
            set(Calendar.HOUR_OF_DAY, 10)
        }.timeInMillis
        val bookings = listOf(
            Booking(
                id = "b_other",
                clientName = "حجز مصور",
                sessionDateMillis = tenAm,
                hasExplicitTime = true,
                location = "قاعة أخرى",
                photographerName = "فاروق",
                status = BookingStatus.CONFIRMED.name
            )
        )
        val slots = BookingConflictDetector.suggestAvailableSlotsOnDay(
            dayMillis = day,
            existingBookings = bookings,
            slotDurationHours = 2,
            preferredHours = listOf(10, 12),
            maxSuggestions = 4,
            photographerName = "فاروق"
        )
        assertEquals(1, slots.size)
        val suggestedHour = Calendar.getInstance().apply { timeInMillis = slots.first() }.get(Calendar.HOUR_OF_DAY)
        assertEquals(12, suggestedHour)
    }

    @Test
    fun `parseExtrasFromOffer extracts structured and unstructured extras from sheet offer string`() {
        val parsed = GoogleSheetsSyncClient.parseExtrasFromOffer(
            "باقة VIP | فيديو 4K (1,500) + ألبوم جلدي: 800"
        )
        assertEquals(2, parsed.size)
        assertEquals("فيديو 4K", parsed[0].label)
        assertEquals(1500.0, parsed[0].price, 0.01)
        assertEquals("ألبوم جلدي", parsed[1].label)
        assertEquals(800.0, parsed[1].price, 0.01)
        assertTrue(GoogleSheetsSyncClient.parseExtrasFromOffer("باقة أساسية فقط").isEmpty())
    }

    @Test
    fun `prioritizeFollowUps surfaces 3-to-7 day upcoming and open balance bookings`() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.SEPTEMBER, 1, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val fiveDaysLater = BookingAutoLifecycleLogic.addLocalDays(now, 5)
        val twentyDaysLater = BookingAutoLifecycleLogic.addLocalDays(now, 20)
        val queue = StudioIntelligenceEngine.prioritizeFollowUps(
            bookings = listOf(
                Booking(
                    id = "upcoming_5d",
                    clientName = "نوران",
                    sessionDateMillis = fiveDaysLater,
                    totalAmount = 5000.0,
                    depositAmount = 5000.0,
                    status = BookingStatus.CONFIRMED.name
                ),
                Booking(
                    id = "open_bal",
                    clientName = "شادي",
                    sessionDateMillis = twentyDaysLater,
                    totalAmount = 4000.0,
                    depositAmount = 1000.0,
                    status = BookingStatus.CONFIRMED.name
                )
            ),
            nowMillis = now
        )
        assertEquals(setOf("upcoming_5d", "open_bal"), queue.map { it.booking.id }.toSet())
    }

    // -------------------------------------------------------------------------
    // 15. Multi-Phone Parsing, Dial/WhatsApp Safety & Full Receipt Details
    // -------------------------------------------------------------------------

    @Test
    fun `StudioPhoneUtils cleans and splits real multi-phone Egyptian and international formats`() {
        assertEquals(
            "01025332436" to "01157845331",
            StudioPhoneUtils.splitBookingPhones("01025332436 / 01157845331")
        )
        assertEquals(
            "01115516517" to "+201027742555",
            StudioPhoneUtils.splitBookingPhones("01115516517 / +20 102 774 2555")
        )
        assertEquals(
            "+201010152972" to "",
            StudioPhoneUtils.splitBookingPhones("\u200F\u200F\u202A+20 10 10152972\u202C\u200F\u202C\u200F")
        )
        assertEquals(
            "01001924980" to "01156608711",
            StudioPhoneUtils.splitBookingPhones("٠١٠٠ ١٩٢٤٩٨٠\u202C / ٠١١٥٦٦٠٨٧١١")
        )
        assertEquals(
            "01030391384" to "",
            StudioPhoneUtils.splitBookingPhones(" / ٠١٠٣٠٣٩١٣٨٤")
        )
        assertEquals(
            "01109359440" to "",
            StudioPhoneUtils.splitBookingPhones("01109359440 / 01109359440")
        )
        assertEquals(
            "01033000431" to "",
            StudioPhoneUtils.splitBookingPhones("1033000431")
        )
        assertEquals("" to "", StudioPhoneUtils.splitBookingPhones("#ERROR!"))
        assertEquals("" to "", StudioPhoneUtils.splitBookingPhones("NaN"))
    }

    @Test
    fun `normalizeDialPhone and normalizeWhatsAppPhone never concatenate two numbers`() {
        assertEquals("01025332436", ReceiptGenerator.normalizeDialPhone("01025332436 / 01157845331"))
        assertEquals("201025332436", ReceiptGenerator.normalizeWhatsAppPhone("01025332436 / 01157845331"))
        assertEquals("01033000431", ReceiptGenerator.normalizeDialPhone("1033000431"))
        assertEquals("201033000431", ReceiptGenerator.normalizeWhatsAppPhone("1033000431"))
        assertEquals("", ReceiptGenerator.normalizeDialPhone("#ERROR!"))
        assertEquals("", ReceiptGenerator.normalizeWhatsAppPhone("NaN"))
    }

    @Test
    fun `parseBookingsFromSheetResponse splits phones handles Arabic status and preserves zero photographerFee`() {
        val futureJson = """
            {
              "bookings": [
                {
                  "receiptId": "1016",
                  "clientName": "هاجر رمضان",
                  "phone": "01025332436 / 01157845331",
                  "occasion": "زفاف",
                  "eventDate": "22/03/2099",
                  "location": "حديقه الميريلاند مصر الجديده",
                  "totalAmount": "4000",
                  "deposit": "1000",
                  "remaining": "3000",
                  "photographer": "احمد فاروق",
                  "printCost": "400",
                  "netProfit": "2600",
                  "status": "منتهي",
                  "offer": "Full day | ألبوم (500)"
                }
              ]
            }
        """.trimIndent()
        val res = GoogleSheetsSyncClient.parseBookingsFromSheetResponse(futureJson, userId = "u_1")
        assertTrue(res.success)
        assertEquals(1, res.bookings.size)
        val b = res.bookings.first()
        assertEquals("01025332436", b.clientPhone)
        assertEquals("01157845331", b.clientPhone2)
        assertEquals(BookingStatus.COMPLETED, b.statusEnum())
        assertEquals(0.0, b.photographerFee, 0.01)

        val outbound = GoogleSheetsSyncClient.buildBookingFieldsMap(b)
        assertEquals("01025332436 / 01157845331", outbound["phone"])
    }

    @Test
    fun `buildWhatsAppConfirmationMessage includes both split phones and photographer name`() {
        val msg = ReceiptGenerator.buildWhatsAppConfirmationMessage(
            booking = Booking(
                receiptNumber = "1016",
                clientName = "هاجر رمضان",
                clientPhone = "01025332436 / 01157845331",
                occasionType = "زفاف",
                packageName = "Full day",
                photographerName = "احمد فاروق",
                location = "حديقه الميريلاند",
                totalAmount = 4000.0,
                depositAmount = 1000.0
            ),
            profile = StudioProfile(studioName = "استوديو فاروق")
        )
        assertTrue(msg.contains("01025332436"))
        assertTrue(msg.contains("01157845331"))
        assertTrue(msg.contains("احمد فاروق"))
    }

    @Test
    fun `client crm aggregator deduplicates same-day repeated rows and prevents false VIP status`() {
        val june26 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.JUNE, 26, 12)
        val sep24 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.SEPTEMBER, 24, 12)
        val oct24 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.OCTOBER, 24, 12)
        val may10 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.MAY, 10, 12)
        val nov20 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 20, 12)

        val bookings = listOf(
            // Duplicate #1048 / #1049 on exact same day -> both receipts stay, with a note (NOT VIP)
            Booking(
                id = "b_1048",
                receiptNumber = "1048",
                clientName = "احمد كرامة",
                clientPhone = "01011857597",
                sessionDateMillis = june26,
                totalAmount = 8000.0,
                depositAmount = 2000.0,
                status = BookingStatus.CONFIRMED.name
            ),
            Booking(
                id = "b_1049",
                receiptNumber = "1049",
                clientName = "احمد كرامة",
                clientPhone = "1011857597",
                sessionDateMillis = june26,
                totalAmount = 8000.0,
                depositAmount = 2000.0,
                status = BookingStatus.CONFIRMED.name
            ),
            // Duplicate #1085 / #1086 edited location on same day -> both receipts stay, with a note (NOT VIP)
            Booking(
                id = "b_1085",
                receiptNumber = "1085",
                clientName = "محمد هشام",
                clientPhone = "01013656427",
                clientPhone2 = "01013656452",
                location = "فيلا الوزير الوراق",
                sessionDateMillis = sep24,
                totalAmount = 12000.0,
                depositAmount = 5000.0,
                status = BookingStatus.CONFIRMED.name
            ),
            Booking(
                id = "b_1086",
                receiptNumber = "1086",
                clientName = "محمد هشام",
                clientPhone = "01013656427",
                location = "فيلا سعودي الوراق",
                sessionDateMillis = sep24,
                totalAmount = 12000.0,
                depositAmount = 5000.0,
                status = BookingStatus.CONFIRMED.name
            ),
            // Same phone with swapped primary/secondary on same day -> one client, both receipts stay (NOT VIP)
            Booking(
                id = "b_1092",
                receiptNumber = "1092",
                clientName = "سيد احمد",
                clientPhone = "01127893353",
                clientPhone2 = "+201144787444",
                sessionDateMillis = oct24,
                totalAmount = 5000.0,
                depositAmount = 1000.0,
                status = BookingStatus.CONFIRMED.name
            ),
            Booking(
                id = "b_1093",
                receiptNumber = "1093",
                clientName = "سعيد احمد",
                clientPhone = "+20 11 44787444",
                clientPhone2 = "01127893353",
                sessionDateMillis = oct24,
                totalAmount = 5000.0,
                depositAmount = 1000.0,
                status = BookingStatus.CONFIRMED.name
            ),
            // Genuine repeat VIP client across two different dates
            Booking(
                id = "b_real_1",
                receiptNumber = "1201",
                clientName = "كريم عادل",
                clientPhone = "01099988877",
                sessionDateMillis = may10,
                totalAmount = 5000.0,
                depositAmount = 2000.0,
                status = BookingStatus.COMPLETED.name
            ),
            Booking(
                id = "b_real_2",
                receiptNumber = "1202",
                clientName = "كريم عادل",
                clientPhone = "01099988877",
                sessionDateMillis = nov20,
                totalAmount = 6000.0,
                depositAmount = 1500.0,
                status = BookingStatus.CONFIRMED.name
            )
        )

        val clients = ClientCrmAggregator.aggregateClients(bookings)
        assertEquals(4, clients.size)

        val realVip = clients.first { it.name == "كريم عادل" }
        assertTrue(realVip.isVip)
        assertEquals(2, realVip.bookingCount)
        assertEquals(11000.0, realVip.totalAmount, 0.001)

        val nonVips = clients.filterNot { it.name == "كريم عادل" }
        assertEquals(3, nonVips.size)
        for (client in nonVips) {
            assertFalse("Duplicate same-day booking must not mark ${client.name} as VIP", client.isVip)
        }
        assertEquals(16000.0, nonVips.first { it.name == "احمد كرامة" }.totalAmount, 0.001)
        assertEquals(24000.0, nonVips.first { it.name == "محمد هشام" }.totalAmount, 0.001)
        assertTrue(nonVips.all { it.maybeRepeated })
        // Two real receipts: both are shown and counted, with a note that one may be a repeat.
        val twoReceipts = nonVips.first { it.bookings.first().receiptNumber in setOf("1092", "1093") }
        assertEquals(10000.0, twoReceipts.totalAmount, 0.001)
        assertTrue(twoReceipts.maybeRepeated)
    }

    @Test
    fun `smart intelligence engine does not emit conflict alert insights`() {
        val now = BookingCalendarLogic.startOfDayMillis(2026, Calendar.AUGUST, 1, 9)
        val sameHour = BookingCalendarLogic.startOfDayMillis(2026, Calendar.AUGUST, 5, 18)
        val thirtyMinLater = sameHour + 30L * 60L * 1000L
        val insights = StudioIntelligenceEngine.detectInsights(
            bookings = listOf(
                Booking(
                    id = "c1",
                    clientName = "عميل 1",
                    photographerName = "فاروق",
                    sessionDateMillis = sameHour,
                    hasExplicitTime = true,
                    totalAmount = 4000.0,
                    depositAmount = 4000.0,
                    status = BookingStatus.CONFIRMED.name
                ),
                Booking(
                    id = "c2",
                    clientName = "عميل 2",
                    photographerName = "فاروق",
                    sessionDateMillis = thirtyMinLater,
                    hasExplicitTime = true,
                    totalAmount = 5000.0,
                    depositAmount = 5000.0,
                    status = BookingStatus.CONFIRMED.name
                )
            ),
            expenses = emptyList(),
            currency = "ج.م",
            nowMillis = now
        )
        assertTrue(insights.none { it.id == "conflicts" })
    }

    @Test
    fun `official Mohamed Farouk receipt template resolves exact defaults aspect ratio dates and terms`() {
        val defaultProfile = StudioProfile()
        assertEquals("01113162053", defaultProfile.studioPhone)
        assertEquals("01096783469", defaultProfile.studioPhone2)
        assertEquals("Photography", defaultProfile.studioEnglishName)
        assertEquals("https://www.facebook.com/profile.php?id=100071674834703", defaultProfile.qrUrl)
        assertEquals("", defaultProfile.googleSheetsUrl)

        val legacyProfile = StudioProfile(
            studioName = "استوديو فاروق",
            studioEnglishName = "Mohamed Farouk Studio",
            studioPhone = "",
            studioPhone2 = "",
            qrUrl = "",
            receiptTerms = ""
        )
        assertEquals("Mohamed Farouk" to "Photography", ReceiptGenerator.resolveReceiptBrand(legacyProfile))
        assertEquals("01113162053" to "01096783469", ReceiptGenerator.resolveStudioPhones(legacyProfile))
        assertEquals(
            "https://www.facebook.com/profile.php?id=100071674834703",
            ReceiptGenerator.resolveReceiptQrUrl(legacyProfile)
        )

        val bullets = ReceiptGenerator.parseTermsBullets(defaultProfile.receiptTerms)
        assertEquals(
            listOf(
                "لا يتم تأكيد الحجز إلا بدفع العربون.",
                "العربون غير قابل للاسترجاع نهائيًا.",
                "يُدفع المبلغ المتبقي بالكامل بعد انتهاء التصوير مباشرة.",
                "أي تأخير سيتم احتساب 500 ج غرامة تأخير للساعة الواحده."
            ),
            bullets
        )

        val (w, h) = ReceiptGenerator.computeExportDimensions(hasExtrasOrNotes = false, termsCount = bullets.size)
        val actualRatio = h.toDouble() / w.toDouble()
        val expectedTemplateRatio = 1024.0 / 774.0
        assertEquals(expectedTemplateRatio, actualRatio, 0.005)

        val nov29 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 29, 12)
        val issueFormatted = ReceiptGenerator.formatIssueDate(java.util.Date(nov29))
        assertEquals("29/11/2026", issueFormatted)
        val eventFormatted = ReceiptGenerator.formatEventDateTime(
            Booking(sessionDateMillis = nov29, hasExplicitTime = false)
        )
        assertEquals("29/11/2026", eventFormatted)
    }

    @Test
    fun `studio access link codec encodes decodes from WhatsApp text and validates emails`() {
        val originalProfile = StudioProfile(
            studioName = "استوديو محمد فاروق",
            studioEnglishName = "Photography",
            studioPhone = "01113162053",
            studioPhone2 = "01096783469",
            studioAddress = "القاهرة - مدينة نصر",
            qrUrl = "https://www.facebook.com/profile.php?id=100071674834703",
            googleSheetsUrl = "https://script.google.com/macros/s/AKfycbTest123/exec?v=2",
            googleSheetsSecret = "sec=ret\\123",
            currency = "ج.م",
            receiptTerms = "بند ١\nبند ٢=مهم"
        )
        val encoded = com.example.data.StudioAccessLinkCodec.encode(
            profile = originalProfile,
            ownerEmail = "Owner@Gmail.COM "
        )
        assertTrue(encoded.startsWith(com.example.data.StudioAccessLinkCodec.PREFIX))

        val whatsappMessage = com.example.data.StudioAccessLinkCodec.buildShareMessage(
            code = encoded,
            studioName = originalProfile.studioName
        )
        val decoded = com.example.data.StudioAccessLinkCodec.decode(whatsappMessage)
        assertNotNull(decoded)
        val payload = decoded!!
        assertEquals("استوديو محمد فاروق", payload.studioName)
        assertEquals("Photography", payload.studioEnglishName)
        assertEquals("01113162053", payload.studioPhone)
        assertEquals("01096783469", payload.studioPhone2)
        assertEquals("القاهرة - مدينة نصر", payload.studioAddress)
        assertEquals(originalProfile.qrUrl, payload.qrUrl)
        assertEquals(originalProfile.googleSheetsUrl, payload.googleSheetsUrl)
        assertEquals("sec=ret\\123", payload.googleSheetsSecret)
        assertEquals("بند ١\nبند ٢=مهم", payload.receiptTerms)
        assertEquals("owner@gmail.com", payload.ownerEmail)

        assertNull(com.example.data.StudioAccessLinkCodec.decode(""))
        assertNull(com.example.data.StudioAccessLinkCodec.decode("RANDOM-PREFIX:abc"))
        assertNull(com.example.data.StudioAccessLinkCodec.decode("FAROUK-STUDIO-V1:!!!"))
        val blankSheetsCode = com.example.data.StudioAccessLinkCodec.encode(
            originalProfile.copy(googleSheetsUrl = ""),
            "owner@gmail.com"
        )
        assertNull(com.example.data.StudioAccessLinkCodec.decode(blankSheetsCode))

        assertEquals("assistant@gmail.com", com.example.data.StudioAccessLinkCodec.normalizeEmail("  Assistant@GMAIL.com "))
        assertTrue(com.example.data.StudioAccessLinkCodec.isValidEmail("assistant@gmail.com"))
        assertFalse(com.example.data.StudioAccessLinkCodec.isValidEmail("invalid-email"))
        assertFalse(com.example.data.StudioAccessLinkCodec.isValidEmail("bad/path@gmail.com"))

        // Compact encoding for default profile shrinks code well under 320 chars and preserves defaults
        val compactDefault = StudioProfile(
            googleSheetsUrl = "https://script.google.com/macros/s/AKfycbShort/exec"
        )
        val compactCode = com.example.data.StudioAccessLinkCodec.encode(compactDefault)
        assertTrue("Compact access code should stay under 320 chars (actual ${compactCode.length})", compactCode.length < 320)
        val compactDecoded = com.example.data.StudioAccessLinkCodec.decode(compactCode)!!
        assertEquals("https://script.google.com/macros/s/AKfycbShort/exec", compactDecoded.googleSheetsUrl)
        assertEquals("01113162053", compactDecoded.studioPhone)
        assertEquals("01096783469", compactDecoded.studioPhone2)

        // Wrapped multi-line code + invisible BiDi marks (WhatsApp copy-paste artifact) still decodes
        val mid = compactCode.length / 2
        val wrappedWithBidi = "\u200F" + compactCode.substring(0, mid) + "\n  \u200E" + compactCode.substring(mid) + "\uFEFF"
        val bidiDecoded = com.example.data.StudioAccessLinkCodec.decode(wrappedWithBidi)
        assertNotNull(bidiDecoded)
        assertEquals("https://script.google.com/macros/s/AKfycbShort/exec", bidiDecoded!!.googleSheetsUrl)

        // Direct Apps Script URL pasted without prefix works as seamless fallback
        val directUrlDecoded = com.example.data.StudioAccessLinkCodec.decode(
            "رابط الشيت: https://script.google.com/macros/s/AKfycbDirect/exec."
        )
        assertNotNull(directUrlDecoded)
        assertEquals("https://script.google.com/macros/s/AKfycbDirect/exec", directUrlDecoded!!.googleSheetsUrl)
    }

    @Test
    fun `resolveWhatsAppApps detects both WhatsApp and WhatsApp Business in deterministic order`() {
        val both = ReceiptGenerator.resolveWhatsAppApps(
            setOf(ReceiptGenerator.WHATSAPP_BUSINESS_PACKAGE, ReceiptGenerator.WHATSAPP_PACKAGE)
        )
        assertEquals(2, both.size)
        assertEquals(ReceiptGenerator.WHATSAPP_PACKAGE, both[0].packageName)
        assertEquals(ReceiptGenerator.WHATSAPP_BUSINESS_PACKAGE, both[1].packageName)

        val businessOnly = ReceiptGenerator.resolveWhatsAppApps(
            setOf(ReceiptGenerator.WHATSAPP_BUSINESS_PACKAGE)
        )
        assertEquals(1, businessOnly.size)
        assertEquals(ReceiptGenerator.WHATSAPP_BUSINESS_PACKAGE, businessOnly[0].packageName)

        val none = ReceiptGenerator.resolveWhatsAppApps(setOf("com.example.other"))
        assertTrue(none.isEmpty())
    }

    @Test
    fun `reminder work request carries split primary phone for quick notification action`() {
        val now = 1_780_000_000_000L
        val booking = Booking(
            id = "b_notif_1",
            clientName = "كريم عادل",
            clientPhone = "01025332436 / 01157845331",
            packageName = "Full Day",
            location = "قاعة الماسة",
            sessionDateMillis = now + 5L * 60L * 60L * 1000L,
            hasExplicitTime = true,
            totalAmount = 6000.0,
            depositAmount = 2000.0,
            reminderMinutesBefore = 60L,
            status = BookingStatus.CONFIRMED.name
        )
        val request = SessionReminderScheduler.buildReminderWorkRequest(booking, "ج.م", now)
        assertNotNull(request)
        assertEquals(
            "01025332436",
            request!!.workSpec.input.getString(SessionReminderScheduler.EXTRA_CLIENT_PHONE)
        )
        assertEquals(
            "قاعة الماسة",
            request.workSpec.input.getString(SessionReminderScheduler.EXTRA_LOCATION)
        )
    }

    @Test
    fun `next session widget logic selects earliest active booking counts today and formats labels`() {
        val now = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 30, 10)
        val todayAfternoon = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 30, 16)
        val todayNight = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 30, 20)
        val tomorrow = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 1, 15)
        val yesterday = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 29, 14)

        val snapshot = com.example.widget.NextSessionWidgetLogic.selectNextSessionSnapshot(
            bookings = listOf(
                Booking(
                    id = "past",
                    clientName = "أمس",
                    sessionDateMillis = yesterday,
                    status = BookingStatus.CONFIRMED.name
                ),
                Booking(
                    id = "cancelled_early",
                    clientName = "ملغي",
                    sessionDateMillis = now + 30L * 60L * 1000L,
                    status = BookingStatus.CANCELLED.name
                ),
                Booking(
                    id = "next_today",
                    clientName = "سارة محمد",
                    clientPhone = "01113162053 / 01096783469",
                    packageName = "سيشن خطوبة",
                    location = "حديقه الميريلاند",
                    sessionDateMillis = todayAfternoon,
                    hasExplicitTime = true,
                    totalAmount = 5000.0,
                    depositAmount = 2000.0,
                    status = BookingStatus.CONFIRMED.name
                ),
                Booking(
                    id = "later_today",
                    clientName = "يوسف علي",
                    sessionDateMillis = todayNight,
                    hasExplicitTime = true,
                    status = BookingStatus.PENDING.name
                ),
                Booking(
                    id = "tomorrow_session",
                    clientName = "عمرو",
                    sessionDateMillis = tomorrow,
                    hasExplicitTime = false,
                    status = BookingStatus.CONFIRMED.name
                )
            ),
            studioName = "استوديو فاروق",
            currency = "ج.م",
            nowMillis = now
        )

        assertTrue(snapshot.hasActiveBooking)
        assertEquals("next_today", snapshot.bookingId)
        assertEquals("سارة محمد", snapshot.clientName)
        assertEquals("01113162053", snapshot.clientPhone)
        assertEquals(2, snapshot.todaySessionsCount)
        assertEquals(3, snapshot.upcomingSessionsCount)
        assertEquals(3000.0, snapshot.remainingAmount, 0.01)

        val badge = com.example.widget.NextSessionWidgetLogic.formatBadgeLabel(snapshot, now)
        assertTrue(badge.startsWith("السيشن القادم اليوم"))
        val remainingText = com.example.widget.NextSessionWidgetLogic.formatRemainingLabel(snapshot)
        assertTrue(remainingText.contains("3,000") && remainingText.contains("ج.م"))
    }

    @Test
    fun `google sheets periodic sync scheduler validates inputs and configures connected constraint`() {
        assertNull(
            com.example.sync.GoogleSheetsSyncScheduler.buildPeriodicSyncRequest(
                workspaceOwnerId = "",
                sheetsUrl = "https://script.google.com/macros/s/AKfycbTest/exec",
                sheetsSecret = ""
            )
        )
        assertNull(
            com.example.sync.GoogleSheetsSyncScheduler.buildPeriodicSyncRequest(
                workspaceOwnerId = "owner_1",
                sheetsUrl = "http://insecure.example.com",
                sheetsSecret = ""
            )
        )

        val request = com.example.sync.GoogleSheetsSyncScheduler.buildPeriodicSyncRequest(
            workspaceOwnerId = "owner_1",
            sheetsUrl = "https://script.google.com/macros/s/AKfycbTest/exec",
            sheetsSecret = "sec_123",
            intervalHours = 3L
        )
        assertNotNull(request)
        val nonNull = request!!
        assertEquals(androidx.work.NetworkType.CONNECTED, nonNull.workSpec.constraints.requiredNetworkType)
        assertEquals("owner_1", nonNull.workSpec.input.getString(com.example.sync.GoogleSheetsSyncScheduler.KEY_WORKSPACE_OWNER_ID))
        assertEquals("https://script.google.com/macros/s/AKfycbTest/exec", nonNull.workSpec.input.getString(com.example.sync.GoogleSheetsSyncScheduler.KEY_SHEETS_URL))
        // Security: plaintext secret must never be persisted in WorkManager SQLite inputData
        assertNull(nonNull.workSpec.input.getString(com.example.sync.GoogleSheetsSyncScheduler.KEY_SHEETS_SECRET))
    }

    @Test
    fun `near-term session reminder falls back to 2h or 1h lead and tags shared prefix`() {
        val now = 1_780_000_000_000L
        val minuteMs = 60L * 1000L
        val hourMs = 60L * minuteMs

        // Booked 8h ahead with 24h default lead -> falls back to 2h before (6h delay)
        val delay8h = SessionReminderScheduler.computeReminderDelayMillis(
            sessionDateMillis = now + 8L * hourMs,
            reminderMinutesBefore = 1440L,
            nowMillis = now
        )
        assertEquals(6L * hourMs, delay8h)

        // Booked 90m ahead with 24h default lead -> falls back to 1h before (30m delay)
        val delay90m = SessionReminderScheduler.computeReminderDelayMillis(
            sessionDateMillis = now + 90L * minuteMs,
            reminderMinutesBefore = 1440L,
            nowMillis = now
        )
        assertEquals(30L * minuteMs, delay90m)

        // Booked <= 60m ahead with 24h lead -> still returns null (no repeat loop)
        assertNull(
            SessionReminderScheduler.computeReminderDelayMillis(
                sessionDateMillis = now + 60L * minuteMs,
                reminderMinutesBefore = 1440L,
                nowMillis = now
            )
        )

        val nearBooking = Booking(
            id = "bk_near_1",
            clientName = "كريم محمود",
            packageName = "سيشن خطوبة",
            sessionDateMillis = now + 8L * hourMs,
            status = BookingStatus.CONFIRMED.name,
            reminderMinutesBefore = 1440L
        )
        val req = SessionReminderScheduler.buildReminderWorkRequest(nearBooking, "ج.م", now)
        assertNotNull(req)
        assertEquals(6L * hourMs, req!!.workSpec.initialDelay)
        assertTrue(req.tags.contains(SessionReminderScheduler.WORK_TAG_PREFIX))
        assertTrue(req.tags.contains(SessionReminderScheduler.uniqueWorkName("bk_near_1")))
    }

    @Test
    fun `google sheets sync round-trips explicit session time and parses inline or column times`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 5, 16, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val original = Booking(
            id = "bk_time_1",
            receiptNumber = "1155",
            clientName = "فرح شلبي",
            clientPhone = "01012345678",
            occasionType = "زفاف",
            packageName = "سيشن + القاعه",
            sessionDateMillis = cal.timeInMillis,
            hasExplicitTime = true,
            extrasSummary = "ألبوم جلدي:800",
            extrasTotal = 800.0,
            totalAmount = 6000.0,
            depositAmount = 1000.0,
            status = BookingStatus.CONFIRMED.name
        )

        val outbound = GoogleSheetsSyncClient.buildBookingFieldsMap(original, cal.timeInMillis)
        assertEquals(13, outbound.size)
        assertEquals("05/12/2026", outbound["eventDate"])
        assertEquals("سيشن + القاعه | ألبوم جلدي (800) | الوقت: 04:30 م", outbound["offer"])

        val roundTripJson = """
            {
              "bookings": [
                {
                  "receiptId": "1155",
                  "clientName": "فرح شلبي",
                  "phone": "01012345678",
                  "occasion": "زفاف",
                  "eventDate": "05/12/2026",
                  "location": "قصر البارون",
                  "totalAmount": "6000",
                  "deposit": "1000",
                  "remaining": "5000",
                  "photographer": "",
                  "printCost": "0",
                  "netProfit": "6000",
                  "offer": "${outbound["offer"]}"
                },
                {
                  "receiptId": "1156",
                  "clientName": "أحمد طارق",
                  "phone": "01112223334",
                  "occasion": "خطوبة",
                  "eventDate": "06/12/2026 07:15 م",
                  "location": "حديقة الأزهر",
                  "totalAmount": "4000",
                  "deposit": "1000",
                  "remaining": "3000",
                  "photographer": "",
                  "printCost": "0",
                  "netProfit": "4000",
                  "offer": "باقة خطوبة"
                }
              ]
            }
        """.trimIndent()

        val parsed = GoogleSheetsSyncClient.parseBookingsFromSheetResponse(roundTripJson, userId = "u_2")
        assertTrue(parsed.success)
        assertEquals(2, parsed.bookings.size)

        val first = parsed.bookings[0]
        assertEquals("سيشن + القاعه", first.packageName)
        assertTrue(first.hasExplicitTime)
        assertEquals(1, first.extrasList().size)
        assertEquals("ألبوم جلدي", first.extrasList().first().label)
        val firstCal = Calendar.getInstance().apply { timeInMillis = first.sessionDateMillis }
        assertEquals(16, firstCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, firstCal.get(Calendar.MINUTE))

        val second = parsed.bookings[1]
        assertTrue(second.hasExplicitTime)
        val secondCal = Calendar.getInstance().apply { timeInMillis = second.sessionDateMillis }
        assertEquals(19, secondCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(15, secondCal.get(Calendar.MINUTE))
    }

    @Test
    fun `prioritizeFollowUps shows today and upcoming orders only and widget badge avoids repeated today`() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 30, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val pastSep = Calendar.getInstance().apply {
            set(2026, Calendar.SEPTEMBER, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val todayNoon = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 30, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tomorrowAfternoon = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 1, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val nextMonthPaid = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 20, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val queue = StudioIntelligenceEngine.prioritizeFollowUps(
            bookings = listOf(
                Booking(
                    id = "past_unpaid",
                    clientName = "عميل سابق",
                    sessionDateMillis = pastSep,
                    totalAmount = 12000.0,
                    depositAmount = 0.0,
                    status = BookingStatus.COMPLETED.name
                ),
                Booking(
                    id = "today_order",
                    clientName = "فرح شلبي",
                    sessionDateMillis = todayNoon,
                    hasExplicitTime = false,
                    totalAmount = 6000.0,
                    depositAmount = 1000.0,
                    status = BookingStatus.CONFIRMED.name
                ),
                Booking(
                    id = "tomorrow_order",
                    clientName = "عميل الغد",
                    sessionDateMillis = tomorrowAfternoon,
                    hasExplicitTime = true,
                    totalAmount = 4000.0,
                    depositAmount = 2000.0,
                    status = BookingStatus.CONFIRMED.name
                ),
                Booking(
                    id = "future_paid",
                    clientName = "عميل الشهر القادم",
                    sessionDateMillis = nextMonthPaid,
                    hasExplicitTime = true,
                    totalAmount = 5000.0,
                    depositAmount = 5000.0,
                    status = BookingStatus.CONFIRMED.name
                )
            ),
            nowMillis = now
        )

        assertEquals(listOf("today_order", "tomorrow_order", "future_paid"), queue.map { it.booking.id })

        val noTimeTodaySnap = com.example.widget.NextSessionWidgetSnapshot(
            bookingId = "today_order",
            clientName = "فرح شلبي",
            sessionDateMillis = todayNoon,
            hasExplicitTime = false
        )
        val badge = com.example.widget.NextSessionWidgetLogic.formatBadgeLabel(noTimeTodaySnap, now)
        assertEquals("السيشن القادم اليوم", badge)
        assertFalse(badge.contains("بدون وقت"))
    }

    @Test
    fun `whatsapp direct url opens blank chat when message is blank and encodes text when provided`() {
        assertEquals(
            "https://wa.me/201012345678",
            ReceiptGenerator.buildWhatsAppDirectUrl("01012345678", "")
        )
        assertEquals(
            "https://wa.me/201012345678",
            ReceiptGenerator.buildWhatsAppDirectUrl("01012345678", "   ")
        )
        assertEquals(
            "https://wa.me/201012345678",
            ReceiptGenerator.buildWhatsAppDirectUrl("01012345678 / 01122334455", "")
        )
        assertFalse(
            ReceiptGenerator.buildWhatsAppDirectUrl("01012345678").contains("?text=")
        )

        val withMessage = ReceiptGenerator.buildWhatsAppDirectUrl("01012345678", "Hello Farouk")
        assertTrue(withMessage.startsWith("https://wa.me/201012345678?text="))
        assertTrue(withMessage.contains("Hello"))
        assertEquals("https://wa.me/", ReceiptGenerator.buildWhatsAppDirectUrl("", ""))

        assertEquals(
            "whatsapp://send?phone=201012345678",
            ReceiptGenerator.buildWhatsAppSchemeUrl("01012345678", "")
        )
        val schemeWithMessage = ReceiptGenerator.buildWhatsAppSchemeUrl("01012345678", "Hello Farouk")
        assertTrue(schemeWithMessage.startsWith("whatsapp://send?phone=201012345678&text="))
        assertTrue(schemeWithMessage.contains("Hello"))
        assertEquals("whatsapp://send", ReceiptGenerator.buildWhatsAppSchemeUrl("", ""))
    }

    @Test
    fun `app localization switches between Arabic and English while preserving Arabic receipt formatting`() {
        val original = AppLocalization.currentLanguage
        try {
            assertEquals(AppLanguage.ARABIC, original)

            AppLocalization.setLanguage(AppLanguage.ENGLISH)
            assertTrue(AppLocalization.isEnglish())
            assertEquals("EGP", AppLocalization.formatCurrencyLabel("ج.م"))
            assertEquals("1,500 EGP", ReceiptGenerator.formatMoney(1500.0, "ج.م"))
            assertEquals("1,500 ج.م", ReceiptGenerator.formatMoneyRaw(1500.0, "ج.م"))
            assertEquals("January", BookingCalendarLogic.monthName(0))
            assertEquals("Sat", BookingCalendarLogic.weekdaysSatFirst().first())
            assertEquals("Confirmed", BookingStatus.CONFIRMED.displayLabel())
            assertEquals("Cash", PaymentMethod.CASH.displayLabel())
            assertEquals("Rent", ExpenseCategory.RENT.displayLabel())

            val now = Calendar.getInstance().apply {
                set(2026, Calendar.NOVEMBER, 30, 10, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val inThreeDays = BookingAutoLifecycleLogic.addLocalDays(now, 3)
            assertEquals(
                "In 3 days",
                BookingAutoLifecycleLogic.formatSmartCountdownArabic(inThreeDays, true, now)
            )

            val todaySnap = com.example.widget.NextSessionWidgetSnapshot(
                bookingId = "today_en",
                clientName = "Farah",
                sessionDateMillis = now + 2L * 60L * 60L * 1000L,
                hasExplicitTime = false,
                remainingAmount = 3000.0,
                currency = "ج.م"
            )
            assertEquals(
                "Next Session Today",
                com.example.widget.NextSessionWidgetLogic.formatBadgeLabel(todaySnap, now)
            )
            assertEquals(
                "Balance: 3,000 EGP",
                com.example.widget.NextSessionWidgetLogic.formatRemainingLabel(todaySnap)
            )
        } finally {
            AppLocalization.setLanguage(AppLanguage.ARABIC)
        }
        assertFalse(AppLocalization.isEnglish())
        assertEquals("ج.م", AppLocalization.formatCurrencyLabel("ج.م"))
    }

    @Test
    fun `google sheets delete payload and response parser handle Deleted NotFound and legacy script`() {
        val nov30 = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 30, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val payload = GoogleSheetsSyncClient.buildDeletePayloadJson(
            receiptNumber = "١١٥٠",
            clientName = "فرح شلبي",
            occasionType = "زفاف",
            sessionDateMillis = nov30
        )
        assertTrue(payload.contains("\"action\":\"delete\""))
        assertTrue(payload.contains("\"receiptId\":\"1150\""))
        assertTrue(payload.contains("\"clientName\":\"فرح شلبي\""))
        assertTrue(payload.contains("\"occasion\":\"زفاف\""))
        assertTrue(payload.contains("\"eventDate\":\"30/11/2026\""))
        assertFalse(payload.contains("\"totalAmount\":"))

        assertTrue(GoogleSheetsSyncClient.parseDeleteResponse("Deleted", 200).success)
        assertTrue(GoogleSheetsSyncClient.parseDeleteResponse("  NotFound \n", 200).success)
        assertTrue(GoogleSheetsSyncClient.parseDeleteResponse("Success", 200).success)

        val legacyRes = GoogleSheetsSyncClient.parseDeleteResponse("Error: Missing Data", 200)
        assertFalse(legacyRes.success)
        assertTrue(legacyRes.message.contains("Apps Script"))

        val errRes = GoogleSheetsSyncClient.parseDeleteResponse("Error: Sheet not found", 200)
        assertFalse(errRes.success)
        assertEquals("Error: Sheet not found", errRes.message)
    }

    @Test
    fun `widget logic automatically advances past finished timed sessions and computes next transition refresh`() {
        val today4Pm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 30, 16)
        val today8Pm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 30, 20)
        val tomorrow3Pm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 1, 15)

        val bookings = listOf(
            Booking(
                id = "order_4pm",
                clientName = "أحمد",
                sessionDateMillis = today4Pm,
                hasExplicitTime = true,
                status = BookingStatus.CONFIRMED.name
            ),
            Booking(
                id = "order_8pm",
                clientName = "ندى",
                sessionDateMillis = today8Pm,
                hasExplicitTime = true,
                status = BookingStatus.CONFIRMED.name
            ),
            Booking(
                id = "order_tomorrow",
                clientName = "مريم",
                sessionDateMillis = tomorrow3Pm,
                hasExplicitTime = false,
                status = BookingStatus.CONFIRMED.name
            )
        )

        // At 5:00 PM (1h after start, within 2h grace) -> still shows 4:00 PM order, next trigger at 6:00:05 PM
        val at5Pm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.NOVEMBER, 30, 17)
        val snap5Pm = com.example.widget.NextSessionWidgetLogic.selectNextSessionSnapshot(
            bookings = bookings,
            studioName = "استوديو فاروق",
            currency = "ج.م",
            nowMillis = at5Pm
        )
        assertEquals("order_4pm", snap5Pm.bookingId)
        assertEquals(2, snap5Pm.todaySessionsCount)
        assertEquals(3, snap5Pm.upcomingSessionsCount)
        val nextTrigger5Pm = com.example.widget.NextSessionWidgetLogic.computeNextAutoRefreshMillis(bookings, at5Pm)
        assertEquals(today4Pm + com.example.widget.NextSessionWidgetLogic.SESSION_FINISHED_GRACE_MILLIS + 5_000L, nextTrigger5Pm)

        // At 6:05 PM (after 4:00 PM order finished) -> automatically advances to 8:00 PM order
        val at605Pm = today4Pm + com.example.widget.NextSessionWidgetLogic.SESSION_FINISHED_GRACE_MILLIS + 5L * 60L * 1000L
        val snap605Pm = com.example.widget.NextSessionWidgetLogic.selectNextSessionSnapshot(
            bookings = bookings,
            studioName = "استوديو فاروق",
            currency = "ج.م",
            nowMillis = at605Pm
        )
        assertEquals("order_8pm", snap605Pm.bookingId)
        assertEquals(1, snap605Pm.todaySessionsCount)
        assertEquals(2, snap605Pm.upcomingSessionsCount)

        // At 10:05 PM (both today orders finished) -> automatically advances to tomorrow's order
        val at1005Pm = today8Pm + com.example.widget.NextSessionWidgetLogic.SESSION_FINISHED_GRACE_MILLIS + 5L * 60L * 1000L
        val snap1005Pm = com.example.widget.NextSessionWidgetLogic.selectNextSessionSnapshot(
            bookings = bookings,
            studioName = "استوديو فاروق",
            currency = "ج.م",
            nowMillis = at1005Pm
        )
        assertEquals("order_tomorrow", snap1005Pm.bookingId)
        assertEquals(0, snap1005Pm.todaySessionsCount)
        assertEquals(1, snap1005Pm.upcomingSessionsCount)
    }

    @Test
    fun `widget background refresh scheduler builds offline-capable 15m periodic and immediate work`() {
        val periodic = com.example.widget.WidgetBackgroundRefreshScheduler.buildPeriodicRefreshRequest(
            workspaceOwnerId = "owner_bg_1",
            intervalMinutes = 15L
        )
        assertEquals(androidx.work.NetworkType.NOT_REQUIRED, periodic.workSpec.constraints.requiredNetworkType)
        assertEquals("owner_bg_1", periodic.workSpec.input.getString(com.example.widget.WidgetBackgroundRefreshScheduler.KEY_WORKSPACE_OWNER_ID))
        assertFalse(periodic.workSpec.input.getBoolean(com.example.widget.WidgetBackgroundRefreshScheduler.KEY_FORCE_SHEETS_SYNC, true))

        val immediate = com.example.widget.WidgetBackgroundRefreshScheduler.buildImmediateRefreshRequest(
            forceSheetsSync = true,
            workspaceOwnerId = "owner_bg_1"
        )
        assertTrue(immediate.workSpec.input.getBoolean(com.example.widget.WidgetBackgroundRefreshScheduler.KEY_FORCE_SHEETS_SYNC, false))
        assertEquals("owner_bg_1", immediate.workSpec.input.getString(com.example.widget.WidgetBackgroundRefreshScheduler.KEY_WORKSPACE_OWNER_ID))

        val transition = com.example.widget.WidgetBackgroundRefreshScheduler.buildTransitionRefreshRequest(
            delayMillis = 5_000L,
            workspaceOwnerId = "owner_bg_1"
        )
        assertTrue(transition.workSpec.initialDelay >= 15_000L)
    }

    @Test
    fun `atomic payment delta accumulates concurrent deposits preserves history and guards cancelled`() {
        val now1 = 1_796_300_000_000L
        val now2 = now1 + 60_000L

        // Device A applies +500 onto an existing booking that had 1000 deposit (without prior history)
        val first = PaymentHistoryCodec.applyPaymentDelta(
            currentDeposit = 1000.0,
            totalAmount = 3000.0,
            currentStatus = BookingStatus.PENDING,
            currentPaymentMethod = PaymentMethod.CASH.name,
            currentHistory = "",
            createdAtMillis = now1 - 86_400_000L,
            sessionDateMillis = now1 + 86_400_000L,
            addedAmount = 500.0,
            paymentMethod = PaymentMethod.VODAFONE_CASH,
            note = "دفعة جهاز أ",
            nowMillis = now1
        )
        assertEquals(1500.0, first.newDepositAmount, 0.001)
        assertEquals(BookingStatus.CONFIRMED, first.newStatus)
        assertEquals(PaymentMethod.VODAFONE_CASH, first.effectiveMethod)

        // Device B concurrently applies +300 onto the committed state from Device A (inside transaction)
        val second = PaymentHistoryCodec.applyPaymentDelta(
            currentDeposit = first.newDepositAmount,
            totalAmount = 3000.0,
            currentStatus = first.newStatus,
            currentPaymentMethod = first.effectiveMethod.name,
            currentHistory = first.updatedHistory,
            createdAtMillis = now1 - 86_400_000L,
            sessionDateMillis = now1 + 86_400_000L,
            addedAmount = 300.0,
            paymentMethod = PaymentMethod.INSTAPAY,
            note = "دفعة جهاز ب",
            nowMillis = now2
        )
        assertEquals(1800.0, second.newDepositAmount, 0.001)
        assertEquals(BookingStatus.CONFIRMED, second.newStatus)
        assertEquals(PaymentMethod.INSTAPAY, second.effectiveMethod)

        val records = PaymentHistoryCodec.parse(second.updatedHistory)
        assertEquals(3, records.size)
        assertEquals(1000.0, records[0].amount, 0.001)
        assertEquals(500.0, records[1].amount, 0.001)
        assertEquals(300.0, records[2].amount, 0.001)
        assertEquals(1800.0, records.sumOf { it.amount }, 0.001)

        // Completed booking keeps COMPLETED status (aligned with firestore.rules Action 2)
        val completedMutation = PaymentHistoryCodec.applyPaymentDelta(
            currentDeposit = 2500.0,
            totalAmount = 3000.0,
            currentStatus = BookingStatus.COMPLETED,
            currentPaymentMethod = PaymentMethod.CASH.name,
            currentHistory = "",
            createdAtMillis = now1,
            sessionDateMillis = now1,
            addedAmount = 500.0,
            nowMillis = now2
        )
        assertEquals(3000.0, completedMutation.newDepositAmount, 0.001)
        assertEquals(BookingStatus.COMPLETED, completedMutation.newStatus)

        // Cancelled bookings and non-positive amounts must be rejected
        val cancelledErr = runCatching {
            PaymentHistoryCodec.applyPaymentDelta(
                currentDeposit = 500.0,
                totalAmount = 2000.0,
                currentStatus = BookingStatus.CANCELLED,
                currentPaymentMethod = PaymentMethod.CASH.name,
                currentHistory = "",
                createdAtMillis = now1,
                sessionDateMillis = now1,
                addedAmount = 200.0,
                nowMillis = now2
            )
        }.exceptionOrNull()
        assertTrue(cancelledErr is IllegalArgumentException)

        val zeroErr = runCatching {
            PaymentHistoryCodec.applyPaymentDelta(
                currentDeposit = 500.0,
                totalAmount = 2000.0,
                currentStatus = BookingStatus.CONFIRMED,
                currentPaymentMethod = PaymentMethod.CASH.name,
                currentHistory = "",
                createdAtMillis = now1,
                sessionDateMillis = now1,
                addedAmount = 0.0,
                nowMillis = now2
            )
        }.exceptionOrNull()
        assertTrue(zeroErr is IllegalArgumentException)
    }

    @Test
    fun `app update ui state invalidates downloaded apk when newer version arrives`() {
        val v30 = AppUpdateInfo(
            versionCode = 30,
            versionName = "2.0.30",
            apkUrl = "https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk"
        )
        val v31 = v30.copy(versionCode = 31, versionName = "2.0.31")

        val notDownloaded = AppUpdateUiState(availableUpdate = v30)
        assertFalse(notDownloaded.isDownloadedApkCurrent())

        val matchingDownload = AppUpdateUiState(
            availableUpdate = v30,
            downloadedApkPath = "/cache/updates/FaroukStudio-v30.apk",
            downloadedVersionCode = 30
        )
        assertTrue(matchingDownload.isDownloadedApkCurrent())

        // Newer version discovered while old APK path is still present -> must NOT be treated as current
        val staleDownload = matchingDownload.copy(availableUpdate = v31)
        assertFalse(staleDownload.isDownloadedApkCurrent())

        // Missing downloadedVersionCode (legacy state) -> must NOT be treated as current
        val legacyState = matchingDownload.copy(downloadedVersionCode = null)
        assertFalse(legacyState.isDownloadedApkCurrent())
    }

    @Test
    fun `payment history serializer drops oldest complete entries without chopping mid-record`() {
        val longNote = "دفعة تحصيل إضافية رقم " + "أ".repeat(55)
        val records = (1..80).map { i ->
            PaymentRecord(
                amount = 100.0 + i,
                method = PaymentMethod.INSTAPAY.name,
                dateMillis = 1_780_000_000_000L + i * 60_000L,
                note = "$longNote $i"
            )
        }
        val serialized = PaymentHistoryCodec.serialize(records)
        assertTrue(serialized.length <= 4000)

        val parsed = PaymentHistoryCodec.parse(serialized)
        assertTrue(parsed.isNotEmpty())
        assertTrue(parsed.size < records.size)
        // Newest record is intact and not chopped mid-string
        val newest = parsed.last()
        assertEquals(180.0, newest.amount, 0.001)
        assertEquals(PaymentMethod.INSTAPAY.name, newest.method)
        assertTrue(newest.note.endsWith(" 80"))
        // Every remaining entry round-trips cleanly with exact method & positive amount
        assertTrue(parsed.all { it.method == PaymentMethod.INSTAPAY.name && it.amount >= 101.0 })
    }

    @Test
    fun `access link codec marks direct url only and ignores trailing inline chat timestamps`() {
        val profile = StudioProfile(
            studioName = "استوديو فاروق",
            googleSheetsUrl = "https://script.google.com/macros/s/AKfycbTrailingTest/exec"
        )
        val code = com.example.data.StudioAccessLinkCodec.encode(profile, "owner@gmail.com")
        // Trailing inline WhatsApp timestamp after code must NOT corrupt Base64 decoding
        val withTrailingTimestamp = "كود الربط: $code 10:45 PM ✓✓"
        val decodedCode = com.example.data.StudioAccessLinkCodec.decode(withTrailingTimestamp)
        assertNotNull(decodedCode)
        assertFalse(decodedCode!!.isDirectUrlOnly)
        assertEquals("https://script.google.com/macros/s/AKfycbTrailingTest/exec", decodedCode.googleSheetsUrl)

        // Direct Apps Script URL sets isDirectUrlOnly so receiver keeps local branding
        val directUrlDecoded = com.example.data.StudioAccessLinkCodec.decode(
            "https://script.google.com/macros/s/AKfycbDirectOnly/exec"
        )
        assertNotNull(directUrlDecoded)
        assertTrue(directUrlDecoded!!.isDirectUrlOnly)
        assertEquals("https://script.google.com/macros/s/AKfycbDirectOnly/exec", directUrlDecoded.googleSheetsUrl)
    }

    @Test
    fun `client crm preserves distinct same-day bookings and transitively merges multi-phone groups`() {
        val dayCal = Calendar.getInstance().apply {
            set(2026, Calendar.AUGUST, 10, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val b1 = Booking(
            id = "b_morning",
            receiptNumber = "2001",
            clientName = "محمد حسام",
            clientPhone = "01011112222",
            packageName = "سيشن صباحي",
            sessionDateMillis = dayCal.timeInMillis,
            totalAmount = 3000.0,
            depositAmount = 1000.0
        )
        val b2 = Booking(
            id = "b_evening",
            receiptNumber = "2002",
            clientName = "محمد حسام",
            clientPhone = "01133334444",
            packageName = "سيشن مسائي",
            sessionDateMillis = dayCal.timeInMillis + 4L * 3_600_000L,
            totalAmount = 4000.0,
            depositAmount = 1500.0
        )
        // Third booking bridges Phone A and Phone B -> all three must merge into one client!
        val bridge = Booking(
            id = "b_bridge",
            receiptNumber = "2003",
            clientName = "محمد حسام",
            clientPhone = "01011112222",
            clientPhone2 = "01133334444",
            packageName = "حفلة زفاف",
            sessionDateMillis = dayCal.timeInMillis + 86_400_000L,
            totalAmount = 6000.0,
            depositAmount = 2000.0
        )

        val clients = ClientCrmAggregator.aggregateClients(listOf(b1, b2, bridge))
        assertEquals(1, clients.size)
        val merged = clients.first()
        assertEquals(3, merged.bookingCount)
        assertTrue(merged.isVip)
        assertEquals(13000.0, merged.totalAmount, 0.01)
    }

    @Test
    fun `sheets parser guards formula errors, plus-in-label extras, cairo midnight iso, and unknown json errors`() {
        // 1. Unrecognized JSON error object must NOT report success with 0 bookings
        val errorResult = GoogleSheetsSyncClient.parseBookingsFromSheetResponse(
            """{"status":"unauthorized","reason":"bad_token"}"""
        )
        assertFalse(errorResult.success)

        // 2. Extras with '+' inside label stay intact while separating '(500) + Next (300)'
        val parsedExtras = GoogleSheetsSyncClient.parseExtrasFromOffer(
            "باقة زفاف | ألبوم + برواز (800) + ريلز (400) | الوقت: 06:00 م"
        )
        assertEquals(2, parsedExtras.size)
        assertEquals("ألبوم + برواز", parsedExtras[0].label)
        assertEquals(800.0, parsedExtras[0].price, 0.01)
        assertEquals("ريلز", parsedExtras[1].label)
        assertEquals(400.0, parsedExtras[1].price, 0.01)

        // 3. Formula error '#VALUE!' in netProfit must NOT inflate photographerFee to totalAmount
        //    and UTC ISO representing local midnight must map to local calendar day with hasExplicitTime = false
        val origTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"))
            val sheetJson = """
                {
                  "bookings": [
                    {
                      "receiptId": "5001",
                      "clientName": "طارق شريف",
                      "phone": "01099887766",
                      "occasion": "زفاف",
                      "eventDate": "2026-01-14T22:00:00.000Z",
                      "location": "فندق الماسة",
                      "totalAmount": "5000",
                      "deposit": "2000",
                      "remaining": "3000",
                      "photographer": "أحمد",
                      "printCost": "500",
                      "netProfit": "#VALUE!",
                      "offer": "Full Day"
                    }
                  ]
                }
            """.trimIndent()
            val parsed = GoogleSheetsSyncClient.parseBookingsFromSheetResponse(sheetJson)
            assertTrue(parsed.success)
            assertEquals(1, parsed.bookings.size)
            val bk = parsed.bookings.first()
            assertEquals(0.0, bk.photographerFee, 0.001)
            assertFalse(bk.hasExplicitTime)
            val cal = Calendar.getInstance(TimeZone.getTimeZone("Africa/Cairo")).apply {
                timeInMillis = bk.sessionDateMillis
            }
            assertEquals(2026, cal.get(Calendar.YEAR))
            assertEquals(Calendar.JANUARY, cal.get(Calendar.MONTH))
            assertEquals(15, cal.get(Calendar.DAY_OF_MONTH))
        } finally {
            TimeZone.setDefault(origTz)
        }
    }

    @Test
    fun `delivery date parser handles two-digit years and priority classifies day plus two`() {
        val parsedShortYear = ExpenseAndTeamAnalytics.parseDeliveryDateMillis("15-12-26")
        assertNotNull(parsedShortYear)
        val cal = Calendar.getInstance().apply { timeInMillis = parsedShortYear!! }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, cal.get(Calendar.MONTH))
        assertEquals(15, cal.get(Calendar.DAY_OF_MONTH))

        val now = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 10, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dayPlus2Evening = Calendar.getInstance().apply {
            set(2026, Calendar.OCTOBER, 12, 20, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val b = Booking(
            id = "bk_day2",
            receiptNumber = "3001",
            clientName = "ندى علي",
            packageName = "خطوبة",
            sessionDateMillis = dayPlus2Evening,
            totalAmount = 4000.0,
            depositAmount = 4000.0,
            status = BookingStatus.CONFIRMED.name
        )
        val prioritized = StudioIntelligenceEngine.prioritizeFollowUps(listOf(b), nowMillis = now)
        assertEquals(1, prioritized.size)
        assertTrue(prioritized.first().urgencyScore >= 70)
    }

    @Test
    fun `photographer payouts expose paidBookingIds for one-tap reopen`() {
        val bookings = listOf(
            Booking(
                id = "bk_paid_1",
                photographerName = "كريم",
                photographerFee = 900.0,
                photographerPaid = true,
                status = BookingStatus.COMPLETED.name
            ),
            Booking(
                id = "bk_unpaid_1",
                photographerName = "كريم",
                photographerFee = 600.0,
                photographerPaid = false,
                status = BookingStatus.CONFIRMED.name
            )
        )
        val payouts = ExpenseAndTeamAnalytics.aggregatePhotographerPayouts(bookings)
        assertEquals(1, payouts.size)
        assertEquals(listOf("bk_unpaid_1"), payouts.first().unpaidBookingIds)
        assertEquals(listOf("bk_paid_1"), payouts.first().paidBookingIds)
        assertEquals(900.0, payouts.first().paidFees, 0.01)
        assertEquals(600.0, payouts.first().unpaidFees, 0.01)
    }

    // -------------------------------------------------------------------------
    // 18. Zero-Effort GPS Geofencing, Egypt Venue Resolver & Team Link Token
    // -------------------------------------------------------------------------

    @Test
    fun `egypt landmark resolver matches Egyptian shoot venues with proper radii and Arabic normalization`() {
        val citadel = EgyptVenueResolver.resolveEgyptianLandmark("القلعة")
        assertNotNull(citadel)
        assertEquals(400, citadel!!.radiusMeters)
        assertTrue(citadel.lat in 29.9..30.1 && citadel.lng in 31.1..31.4)

        val citadelNormalized = EgyptVenueResolver.resolveEgyptianLandmark("قلعه صلاح الدين")
        assertNotNull(citadelNormalized)
        assertEquals(citadel.lat, citadelNormalized!!.lat, 0.0001)

        val azhar = EgyptVenueResolver.resolveEgyptianLandmark("حديقه الازهر")
        assertNotNull(azhar)
        assertEquals(400, azhar!!.radiusMeters)

        val baron = EgyptVenueResolver.resolveEgyptianLandmark("قصر البارون")
        assertNotNull(baron)
        assertEquals(250, baron!!.radiusMeters)

        val englishCitadel = EgyptVenueResolver.resolveEgyptianLandmark("Saladin Citadel Cairo")
        assertNotNull(englishCitadel)
        assertEquals(400, englishCitadel!!.radiusMeters)

        assertNull(EgyptVenueResolver.resolveEgyptianLandmark(""))
        assertNull(EgyptVenueResolver.resolveEgyptianLandmark("قاعة غير معروفة إطلاقاً 999"))
    }

    @Test
    fun `google maps link and coordinate parser extracts valid pins and rejects invalid inputs`() {
        val fromAtUrl = EgyptVenueResolver.parseGoogleMapsUrlOrCoords(
            "https://www.google.com/maps/place/Cairo/@30.0290,31.2599,17z/data=!3m1!4b1"
        )
        assertNotNull(fromAtUrl)
        assertEquals(30.0290, fromAtUrl!!.lat, 0.0001)
        assertEquals(31.2599, fromAtUrl.lng, 0.0001)

        val fromQuery = EgyptVenueResolver.parseGoogleMapsUrlOrCoords(
            "https://maps.google.com/?q=30.0407,31.2647",
            defaultRadiusMeters = 400
        )
        assertNotNull(fromQuery)
        assertEquals(400, fromQuery!!.radiusMeters)
        assertEquals(30.0407, fromQuery.lat, 0.0001)

        val from3d4d = EgyptVenueResolver.parseGoogleMapsUrlOrCoords(
            "https://www.google.com/maps/place/Baron/data=!4m6!3m5!1s0x0!8m2!3d30.0867!4d31.3303"
        )
        assertNotNull(from3d4d)
        assertEquals(30.0867, from3d4d!!.lat, 0.0001)
        assertEquals(31.3303, from3d4d.lng, 0.0001)

        val fromArabicPlain = EgyptVenueResolver.parseGoogleMapsUrlOrCoords("٣٠.٠٢٩٠, ٣١.٢٥٩٩")
        assertNotNull(fromArabicPlain)
        assertEquals(30.0290, fromArabicPlain!!.lat, 0.0001)

        assertNull(EgyptVenueResolver.parseGoogleMapsUrlOrCoords("95.0, 200.0"))
        assertNull(EgyptVenueResolver.parseGoogleMapsUrlOrCoords("0.0, 0.0"))
        assertNull(EgyptVenueResolver.parseGoogleMapsUrlOrCoords("not a coordinate"))
    }

    @Test
    fun `location session engine handles enter exit 2-minute drift smoothing same-day reentry and multi-member isolation`() {
        val t0 = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 7, 10)
        val min = 60_000L

        // 1. Enter at t0
        val s1 = LocationSessionEngine.applyEnter(null, "dev_a", "أحمد", t0)
        assertTrue(s1.isOnSite)
        assertEquals(t0, s1.checkInMillis)
        assertEquals("00:05:30", LocationSessionEngine.formatLiveTimerHms(5 * min + 30_000L))

        // Duplicate ENTER while already on-site is a safe no-op
        val s1Dup = LocationSessionEngine.applyEnter(s1, "dev_a", "أحمد", t0 + 2 * min)
        assertEquals(s1.segmentStartMillis, s1Dup.segmentStartMillis)

        // 2. Exit after 30 minutes
        val s2 = LocationSessionEngine.applyExit(s1, "dev_a", "أحمد", t0 + 30 * min)
        assertFalse(s2.isOnSite)
        assertEquals(30L, s2.totalMinutes)
        assertEquals(t0 + 30 * min, s2.checkOutMillis)

        // 3. Re-enter within 90 seconds (<= 2 min GPS drift smoothing): merges seamlessly!
        val s3 = LocationSessionEngine.applyEnter(s2, "dev_a", "أحمد", t0 + 31 * min + 30_000L)
        assertTrue(s3.isOnSite)
        assertEquals(t0, s3.checkInMillis)
        // Exit 10 min after t0 + 30 -> total should include the smoothed 1.5m drift seamlessly (40m)
        val s4 = LocationSessionEngine.applyExit(s3, "dev_a", "أحمد", t0 + 40 * min)
        assertFalse(s4.isOnSite)
        assertEquals(40L, s4.totalMinutes)

        // 4. Genuine same-day re-entry after 15 minutes away -> accumulates cleanly without counting the 15-min break
        val s5 = LocationSessionEngine.applyEnter(s4, "dev_a", "أحمد", t0 + 55 * min)
        assertTrue(s5.isOnSite)
        assertEquals(t0, s5.checkInMillis)
        assertEquals(40L, s5.totalMinutes)
        val s6 = LocationSessionEngine.applyExit(s5, "dev_a", "أحمد", t0 + 75 * min)
        assertFalse(s6.isOnSite)
        assertEquals(60L, s6.totalMinutes)
        assertEquals("ساعة واحدة", LocationSessionEngine.formatDurationLocalized(60L, isEnglish = false))
        assertEquals("1 ساعة و15 دقيقة", LocationSessionEngine.formatDurationLocalized(75L, isEnglish = false))
        assertEquals("1h 15m", LocationSessionEngine.formatDurationLocalized(75L, isEnglish = true))

        // 5. Multi-device isolation on Booking.locationSessions
        val booking = Booking(
            id = "bk_multi",
            location = "القلعة",
            venueLat = 30.0290,
            venueLng = 31.2599,
            venueRadiusMeters = 400,
            locationSessions = mapOf(
                "dev_a" to s6,
                "dev_b" to LocationSessionEngine.applyEnter(null, "dev_b", "كريم", t0 + 60 * min)
            )
        )
        assertEquals(1, booking.activeOnSiteSessions().size)
        assertEquals("كريم", booking.activeOnSiteSessions().first().memberName)
        assertTrue(booking.hasAnyLocationActivity())
    }

    @Test
    fun `location session eligibility checks auto-geocode window and today geofence window`() {
        val now = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 7, 10)
        val todayConfirmedUnresolved = Booking(
            id = "b_today",
            location = "القلعة",
            sessionDateMillis = now + 2 * 3_600_000L,
            status = BookingStatus.CONFIRMED.name
        )
        assertTrue(LocationSessionEngine.isEligibleForAutoGeocode(todayConfirmedUnresolved, now))
        assertFalse(LocationSessionEngine.isEligibleForTodayGeofence(todayConfirmedUnresolved, now))

        val todayResolved = todayConfirmedUnresolved.copy(venueLat = 30.0290, venueLng = 31.2599, venueRadiusMeters = 400)
        assertFalse(LocationSessionEngine.isEligibleForAutoGeocode(todayResolved, now))
        assertTrue(LocationSessionEngine.isEligibleForTodayGeofence(todayResolved, now))

        val nextWeekResolved = todayResolved.copy(
            id = "b_next_week",
            sessionDateMillis = now + 5L * 24L * 3_600_000L
        )
        assertFalse(LocationSessionEngine.isEligibleForTodayGeofence(nextWeekResolved, now))

        val cancelledToday = todayResolved.copy(id = "b_cancel", status = BookingStatus.CANCELLED.name)
        assertFalse(LocationSessionEngine.isEligibleForTodayGeofence(cancelledToday, now))
    }

    @Test
    fun `studio access link codec round-trips teamLinkToken and ownerUid cleanly with and without sheets`() {
        val profileNoSheets = StudioProfile(
            userId = "owner_uid_abc123",
            studioName = "استوديو فاروق",
            teamLinkToken = "abcdef0123456789abcdef0123456789"
        )
        val cloudOnlyCode = StudioAccessLinkCodec.encode(
            profile = profileNoSheets,
            ownerEmail = "owner@gmail.com",
            ownerUid = profileNoSheets.userId,
            teamLinkToken = profileNoSheets.teamLinkToken
        )
        val decodedCloudOnly = StudioAccessLinkCodec.decode(cloudOnlyCode)
        assertNotNull(decodedCloudOnly)
        assertEquals("owner_uid_abc123", decodedCloudOnly!!.ownerUid)
        assertEquals("abcdef0123456789abcdef0123456789", decodedCloudOnly.teamLinkToken)
        assertEquals("owner@gmail.com", decodedCloudOnly.ownerEmail)
        assertEquals("", decodedCloudOnly.googleSheetsUrl)

        // Blank sheets AND blank token must still be rejected
        val invalidProfile = StudioProfile(studioName = "استوديو فاروق", googleSheetsUrl = "", teamLinkToken = "")
        val invalidCode = StudioAccessLinkCodec.encode(invalidProfile)
        assertNull(StudioAccessLinkCodec.decode(invalidCode))
    }

    @Test
    fun `extractGoogleMapsUrl and url-encoded coordinate parsing handle short links and captions`() {
        val shortCaption = "مكان السيشن https://maps.app.goo.gl/XyZ987AbCdEf، نتجمع الساعة 4"
        assertEquals("https://maps.app.goo.gl/XyZ987AbCdEf", EgyptVenueResolver.extractGoogleMapsUrl(shortCaption))

        val legacyShort = "https://goo.gl/maps/abc123)"
        assertEquals("https://goo.gl/maps/abc123", EgyptVenueResolver.extractGoogleMapsUrl(legacyShort))
        assertNull(EgyptVenueResolver.extractGoogleMapsUrl("القلعة بدون رابط"))

        val placeUrl = "https://www.google.com/maps/place/Baron+Empain+Palace/@30.0867%2C31.3303,17z"
        assertEquals("Baron Empain Palace", EgyptVenueResolver.extractPlaceNameFromMapsUrl(placeUrl))
        assertNull(EgyptVenueResolver.extractPlaceNameFromMapsUrl("https://maps.google.com/?q=30.0290,31.2599"))

        val centerUrl = EgyptVenueResolver.parseGoogleMapsUrlOrCoords(
            "https://maps.google.com/maps/api/staticmap?center=30.0407%2C31.2647&zoom=15",
            defaultRadiusMeters = 400
        )
        assertNotNull(centerUrl)
        assertEquals(30.0407, centerUrl!!.lat, 0.0001)
        assertEquals(31.2647, centerUrl.lng, 0.0001)
        assertEquals(400, centerUrl.radiusMeters)

        val arabicComma = EgyptVenueResolver.parseGoogleMapsUrlOrCoords("٣٠.٠٢٩٠، ٣١.٢٥٩٩")
        assertNotNull(arabicComma)
        assertEquals(30.0290, arabicComma!!.lat, 0.0001)
        assertEquals(31.2599, arabicComma.lng, 0.0001)
    }

    @Test
    fun `order urgency headline identifies today tomorrow and upcoming orders in Arabic and English`() {
        val now = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 8, 10)
        val todayShoot = BookingAutoLifecycleLogic.addLocalDays(now, 0) + 6 * 3_600_000L
        val tomorrowShoot = BookingAutoLifecycleLogic.addLocalDays(now, 1) + 4 * 3_600_000L
        val nextWeekShoot = BookingAutoLifecycleLogic.addLocalDays(now, 4)

        assertEquals(
            "عندك أوردر النهاردة!",
            SessionReminderScheduler.computeOrderUrgencyHeadline(todayShoot, now, isEnglish = false)
        )
        assertEquals(
            "You Have a Shoot TODAY!",
            SessionReminderScheduler.computeOrderUrgencyHeadline(todayShoot, now, isEnglish = true)
        )
        assertEquals(
            "عندك أوردر بكرة!",
            SessionReminderScheduler.computeOrderUrgencyHeadline(tomorrowShoot, now, isEnglish = false)
        )
        assertEquals(
            "You Have a Shoot TOMORROW!",
            SessionReminderScheduler.computeOrderUrgencyHeadline(tomorrowShoot, now, isEnglish = true)
        )
        assertEquals(
            "تذكير بموعد أوردر قريب!",
            SessionReminderScheduler.computeOrderUrgencyHeadline(nextWeekShoot, now, isEnglish = false)
        )
    }

    @Test
    fun `firestore CustomClassMapper round-trips LocationSession isOnSite true inside Booking`() {
        val session = LocationSession(
            deviceId = "dev_test_1",
            memberName = "أحمد فاروق",
            checkInMillis = 1_796_700_000_000L,
            checkOutMillis = 0L,
            totalMinutes = 15L,
            isOnSite = true,
            segmentStartMillis = 1_796_700_900_000L,
            lastUpdatedMillis = 1_796_700_900_000L
        )

        val restoredSession = com.google.firebase.firestore.util.CustomClassMapper.convertToCustomClass(
            session.toFirestoreMap(),
            LocationSession::class.java,
            null
        )
        assertNotNull("LocationSession must deserialize from Firestore map", restoredSession)
        assertTrue("LocationSession.isOnSite MUST remain true after Firestore deserialization", restoredSession.isOnSite)
        assertEquals("أحمد فاروق", restoredSession.memberName)
        assertEquals(15L, restoredSession.totalMinutes)
        assertEquals(1_796_700_900_000L, restoredSession.segmentStartMillis)

        // Also confirm direct POJO serialization uses "isOnSite" (never JavaBean "onSite")
        @Suppress("UNCHECKED_CAST")
        val plain = com.google.firebase.firestore.util.CustomClassMapper.convertToPlainJavaTypes(session) as Map<String, Any?>
        assertEquals(true, plain["isOnSite"])
        assertFalse(plain.containsKey("onSite"))
    }

    @Test
    fun `pending bookings and midnight active shoots stay eligible for auto-geocode and geofencing`() {
        val today10am = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 8, 10)
        val pendingToday = Booking(
            id = "b_pending",
            location = "قصر البارون",
            sessionDateMillis = today10am + 4 * 3_600_000L,
            status = BookingStatus.PENDING.name
        )
        assertTrue(LocationSessionEngine.isEligibleForAutoGeocode(pendingToday, today10am))
        val pendingResolved = pendingToday.copy(venueLat = 30.0867, venueLng = 31.3303, venueRadiusMeters = 250)
        assertTrue(LocationSessionEngine.isEligibleForTodayGeofence(pendingResolved, today10am))

        // Wedding started yesterday at 9:00 PM -> at 1:30 AM today it is within 12h midnight carryover
        val yesterday9pm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 7, 21)
        val today130am = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 8, 1) + 30 * 60_000L
        val lateNightWedding = Booking(
            id = "b_late",
            location = "قاعة الماسة",
            sessionDateMillis = yesterday9pm,
            status = BookingStatus.CONFIRMED.name,
            venueLat = 30.0622,
            venueLng = 31.3204,
            venueRadiusMeters = 250
        )
        assertTrue(LocationSessionEngine.isEligibleForTodayGeofence(lateNightWedding, today130am))

        // After auto-complete at midnight, if a photographer is STILL on-site, geofence MUST remain armed so EXIT fires
        val completedStillOnSite = lateNightWedding.copy(
            status = BookingStatus.COMPLETED.name,
            locationSessions = mapOf(
                "dev_1" to LocationSessionEngine.applyEnter(null, "dev_1", "أحمد", yesterday9pm)
            )
        )
        val nextDayNoon = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 8, 12)
        assertTrue(LocationSessionEngine.isEligibleForTodayGeofence(completedStillOnSite, nextDayNoon))
        val completedOffSite = completedStillOnSite.copy(
            locationSessions = mapOf(
                "dev_1" to LocationSessionEngine.applyExit(
                    completedStillOnSite.locationSessions["dev_1"],
                    "dev_1",
                    "أحمد",
                    today130am
                )
            )
        )
        assertFalse(LocationSessionEngine.isEligibleForTodayGeofence(completedOffSite, nextDayNoon))
    }

    @Test
    fun `proximity evaluator enforces enter radius, 150m exit hysteresis, poor-accuracy guard, and daily arm scheduling`() {
        val venueBooking = Booking(
            id = "b_citadel",
            location = "القلعة",
            venueLat = 30.0290,
            venueLng = 31.2599,
            venueRadiusMeters = 250,
            status = BookingStatus.CONFIRMED.name
        )

        // Exact venue center -> 0m -> ENTER when off-site, NONE when already on-site
        assertEquals(0.0, EgyptVenueResolver.distanceMetersBetween(30.0290, 31.2599, 30.0290, 31.2599), 0.5)
        val enterRes = LocationSessionEngine.evaluateProximityAction(
            booking = venueBooking,
            deviceLat = 30.0295,
            deviceLng = 31.2599,
            accuracyMeters = 15f,
            isCurrentlyOnSite = false
        )!!
        assertEquals(ProximityAction.ENTER, enterRes.action)
        assertTrue(enterRes.distanceMeters in 40.0..70.0)

        // Slight drift to ~310m (outside 250m radius, inside 250+150=400m hysteresis) -> stays NONE when on-site!
        val driftRes = LocationSessionEngine.evaluateProximityAction(
            booking = venueBooking,
            deviceLat = 30.0318, // ~311m north
            deviceLng = 31.2599,
            accuracyMeters = 20f,
            isCurrentlyOnSite = true
        )!!
        assertEquals(ProximityAction.NONE, driftRes.action)

        // Genuine departure ~550m away -> EXIT
        val exitRes = LocationSessionEngine.evaluateProximityAction(
            booking = venueBooking,
            deviceLat = 30.0340, // ~555m north
            deviceLng = 31.2599,
            accuracyMeters = 25f,
            isCurrentlyOnSite = true
        )!!
        assertEquals(ProximityAction.EXIT, exitRes.action)

        // Very poor GPS accuracy (>350m) never causes spurious ENTER or EXIT
        val poorAccRes = LocationSessionEngine.evaluateProximityAction(
            booking = venueBooking,
            deviceLat = 30.0290,
            deviceLng = 31.2599,
            accuracyMeters = 500f,
            isCurrentlyOnSite = false
        )!!
        assertEquals(ProximityAction.NONE, poorAccRes.action)

        // Next daily geofence arming targets 00:05 AM of future shoot day
        val dec8TenAm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 8, 10)
        val dec10Shoot = venueBooking.copy(
            sessionDateMillis = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 10, 18)
        )
        val delayMs = LocationSessionEngine.computeNextGeofenceArmDelayMillis(listOf(dec10Shoot), dec8TenAm)
        assertNotNull(delayMs)
        val expectedTrigger = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 10, 0) + 5L * 60_000L
        assertEquals(expectedTrigger - dec8TenAm, delayMs!!)
        assertNull(LocationSessionEngine.computeNextGeofenceArmDelayMillis(emptyList(), dec8TenAm))
    }

    @Test
    fun `local location overlay preserves local venue pins and active sessions across Firestore rollbacks while preferring newer remote data`() {
        val remoteBookingNoLocationFields = Booking(
            id = "bk_1133",
            clientName = "محمد سمير",
            location = "القلعه",
            status = BookingStatus.CONFIRMED.name
        )
        val localActiveSession = LocationSession(
            deviceId = "dev_realme",
            memberName = "أحمد",
            checkInMillis = 1_796_770_000_000L,
            isOnSite = true,
            segmentStartMillis = 1_796_770_000_000L,
            lastUpdatedMillis = 1_796_770_000_000L
        )
        val overlay = LocalLocationOverlay(
            pins = mapOf(
                "bk_1133" to LocalVenuePin(
                    bookingId = "bk_1133",
                    locationText = "القلعه",
                    lat = 30.0290,
                    lng = 31.2599,
                    radiusMeters = 400,
                    isManualPin = false,
                    savedAtMillis = 1_796_770_000_000L
                )
            ),
            sessions = mapOf(
                "bk_1133" to mapOf("dev_realme" to localActiveSession)
            )
        )

        val merged = LocationTrackingPrefs.applyLocalOverlay(listOf(remoteBookingNoLocationFields), overlay).first()
        assertTrue(merged.hasResolvedVenueCoordinates())
        assertEquals(30.0290, merged.venueLat!!, 0.0001)
        assertEquals(400, merged.venueRadiusMeters)
        assertTrue(merged.locationSessions["dev_realme"]?.isOnSite == true)

        // When remote cloud has a NEWER completed session, remote wins over older local session
        val newerRemoteSession = localActiveSession.copy(
            checkOutMillis = 1_796_773_600_000L,
            totalMinutes = 60L,
            isOnSite = false,
            segmentStartMillis = 0L,
            lastUpdatedMillis = 1_796_773_600_000L
        )
        val withNewerRemote = remoteBookingNoLocationFields.copy(
            locationSessions = mapOf("dev_realme" to newerRemoteSession)
        )
        val mergedWithRemote = LocationTrackingPrefs.applyLocalOverlay(listOf(withNewerRemote), overlay).first()
        assertFalse(mergedWithRemote.locationSessions["dev_realme"]?.isOnSite == true)
        assertEquals(60L, mergedWithRemote.locationSessions["dev_realme"]?.totalMinutes)

        // Auto-resolved local pin does NOT apply if booking location text changed to a different venue
        val movedVenueBooking = remoteBookingNoLocationFields.copy(location = "قصر البارون")
        val mergedMoved = LocationTrackingPrefs.applyLocalOverlay(listOf(movedVenueBooking), overlay).first()
        assertFalse(mergedMoved.hasResolvedVenueCoordinates())
    }

    @Test
    fun `qr matrix cache and pre-filtered conflict slot suggestions stay accurate and fast`() {
        val url = "https://www.facebook.com/profile.php?id=100071674834703"
        val firstMatrix = ReceiptGenerator.generateQrMatrix(url)
        assertNotNull(firstMatrix)
        val cachedMatrix = ReceiptGenerator.getCachedQrMatrix(url)
        assertNotNull(cachedMatrix)
        assertTrue("Cached QR matrix must reuse the exact same array instance", firstMatrix === cachedMatrix)
        assertNull(ReceiptGenerator.getCachedQrMatrix("   "))

        // Build 200 historical bookings across other days + 1 busy 4 PM shoot on target day
        val targetDay = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 20, 12)
        val fourPm = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 20, 16)
        val bookings = buildList {
            repeat(200) { idx ->
                add(
                    Booking(
                        id = "hist_$idx",
                        sessionDateMillis = BookingAutoLifecycleLogic.addLocalDays(targetDay, idx + 3),
                        hasExplicitTime = true,
                        status = BookingStatus.CONFIRMED.name
                    )
                )
            }
            add(
                Booking(
                    id = "busy_4pm",
                    sessionDateMillis = fourPm,
                    hasExplicitTime = true,
                    status = BookingStatus.CONFIRMED.name
                )
            )
        }

        val freeSlots = BookingConflictDetector.suggestAvailableSlotsOnDay(
            dayMillis = targetDay,
            existingBookings = bookings,
            slotDurationHours = 2,
            maxSuggestions = 4
        )
        assertEquals(4, freeSlots.size)
        // 4 PM must NOT be suggested since busy_4pm occupies 16:00
        assertFalse(freeSlots.contains(fourPm))
    }

    @Test
    fun `TeamPresenceResolver sorts live on-site, completed today, and unarrived connected devices with name priority`() {
        val baseDay = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 10, 14)
        val nowMillis = baseDay + 45 * 60_000L

        val ownerDevice = ConnectedDevice(
            deviceId = "dev_owner",
            deviceName = "Samsung S24",
            memberName = "أحمد فاروق",
            userEmail = "owner@gmail.com",
            appVersionName = "2.0.50",
            appVersionCode = 60,
            lastSeenAtMillis = nowMillis - 30_000L,
            lastSyncedAtMillis = nowMillis - 30_000L,
            autoTrackingEnabled = true
        )
        val photographerOnSite = ConnectedDevice(
            deviceId = "dev_photog_1",
            deviceName = "Xiaomi 14",
            memberName = "كريم المصور",
            userEmail = "kareem@gmail.com",
            appVersionName = "2.0.50",
            appVersionCode = 60,
            lastSeenAtMillis = nowMillis - 60_000L,
            lastSyncedAtMillis = nowMillis - 60_000L,
            autoTrackingEnabled = true
        )
        val photographerCompleted = ConnectedDevice(
            deviceId = "dev_photog_2",
            deviceName = "Pixel 8",
            memberName = "يوسف",
            userEmail = "youssef@gmail.com",
            appVersionName = "2.0.49",
            appVersionCode = 59,
            lastSeenAtMillis = nowMillis - 120_000L,
            lastSyncedAtMillis = nowMillis - 120_000L,
            autoTrackingEnabled = false
        )
        val booking = Booking(
            id = "b_today_shoot",
            clientName = "حسام البدري",
            location = "دار الإشارة مدينة نصر",
            sessionDateMillis = baseDay,
            status = BookingStatus.CONFIRMED.name,
            venueLat = 30.070,
            venueLng = 31.330,
            locationSessions = mapOf(
                "dev_photog_1" to LocationSession(
                    deviceId = "dev_photog_1",
                    memberName = "كريم علي",
                    checkInMillis = baseDay + 10 * 60_000L,
                    isOnSite = true,
                    segmentStartMillis = baseDay + 10 * 60_000L,
                    lastUpdatedMillis = nowMillis - 20_000L
                ),
                "dev_photog_2" to LocationSession(
                    deviceId = "dev_photog_2",
                    memberName = "",
                    checkInMillis = baseDay - 2 * 3_600_000L,
                    checkOutMillis = baseDay - 3_600_000L,
                    totalMinutes = 60L,
                    isOnSite = false,
                    lastUpdatedMillis = baseDay - 3_600_000L
                )
            )
        )

        val statuses = TeamPresenceResolver.buildDeviceStatuses(
            connectedDevices = listOf(ownerDevice, photographerCompleted, photographerOnSite),
            bookings = listOf(booking),
            localDeviceId = "dev_owner",
            localMemberName = "أحمد فاروق",
            nowMillis = nowMillis
        )

        assertEquals(3, statuses.size)
        // 1st: remote photographer ON_SITE_NOW, uses session memberName ("كريم علي"), live elapsed = 35 minutes
        assertEquals(DeviceVenuePresenceState.ON_SITE_NOW, statuses[0].presenceState)
        assertEquals("dev_photog_1", statuses[0].deviceId)
        assertEquals("كريم علي", statuses[0].photographerName)
        assertEquals("Xiaomi 14", statuses[0].deviceModelName)
        assertEquals(35 * 60_000L, LocationSessionEngine.computeLiveElapsedMillis(statuses[0].activeSession!!, nowMillis))

        // 2nd: COMPLETED_TODAY, falls back to device.memberName ("يوسف") when session.memberName is blank
        assertEquals(DeviceVenuePresenceState.COMPLETED_TODAY, statuses[1].presenceState)
        assertEquals("dev_photog_2", statuses[1].deviceId)
        assertEquals("يوسف", statuses[1].photographerName)
        assertFalse(statuses[1].autoTrackingEnabled)

        // 3rd: owner device NOT_AT_VENUE_YET, points to today's next booking
        assertEquals(DeviceVenuePresenceState.NOT_AT_VENUE_YET, statuses[2].presenceState)
        assertTrue(statuses[2].isThisDevice)
        assertEquals("b_today_shoot", statuses[2].nextTodayBooking?.id)
    }

    @Test
    fun `TeamPresenceResolver surfaces remote session even before device heartbeat is present`() {
        val baseDay = BookingCalendarLogic.startOfDayMillis(2026, Calendar.DECEMBER, 10, 15)
        val nowMillis = baseDay + 15 * 60_000L
        val booking = Booking(
            id = "b_remote_only",
            clientName = "عميل جديد",
            location = "قصر القبة",
            sessionDateMillis = baseDay,
            status = BookingStatus.CONFIRMED.name,
            locationSessions = mapOf(
                "dev_guest_cam" to LocationSession(
                    deviceId = "dev_guest_cam",
                    memberName = "مصور ميداني",
                    checkInMillis = baseDay,
                    isOnSite = true,
                    segmentStartMillis = baseDay,
                    lastUpdatedMillis = baseDay
                )
            )
        )

        val statuses = TeamPresenceResolver.buildDeviceStatuses(
            connectedDevices = emptyList(),
            bookings = listOf(booking),
            localDeviceId = "dev_owner",
            nowMillis = nowMillis
        )
        assertEquals(1, statuses.size)
        assertEquals(DeviceVenuePresenceState.ON_SITE_NOW, statuses[0].presenceState)
        assertEquals("مصور ميداني", statuses[0].photographerName)
        assertFalse(statuses[0].isThisDevice)
    }

    @Test
    fun `TeamPresenceResolver filters unarrived connected devices per booking and formats relative times`() {
        val d1 = ConnectedDevice(deviceId = "dev:one", deviceName = "Phone 1", lastSeenAtMillis = 100L)
        val d2 = ConnectedDevice(deviceId = "dev_two", deviceName = "Phone 2", lastSeenAtMillis = 300L)
        val d3 = ConnectedDevice(deviceId = "dev_three", deviceName = "Phone 3", lastSeenAtMillis = 200L)
        val booking = Booking(
            id = "b_check",
            locationSessions = mapOf(
                "dev_one" to LocationSession(deviceId = "dev_one", memberName = "One", checkInMillis = 50L, isOnSite = true)
            )
        )

        val unarrived = TeamPresenceResolver.notYetArrivedDevicesForBooking(
            booking = booking,
            connectedDevices = listOf(d1, d2, d3)
        )
        assertEquals(listOf("dev_two", "dev_three"), unarrived.map { it.deviceId })

        val now = 1_800_000_000_000L
        assertEquals("Active now", TeamPresenceResolver.formatRelativeSeenLabel(now - 30_000L, now, isEnglish = true))
        assertEquals("متصل الآن", TeamPresenceResolver.formatRelativeSeenLabel(now - 30_000L, now, isEnglish = false))
        assertEquals("12m ago", TeamPresenceResolver.formatRelativeSeenLabel(now - 12 * 60_000L, now, isEnglish = true))
        assertEquals("منذ 12 د", TeamPresenceResolver.formatRelativeSeenLabel(now - 12 * 60_000L, now, isEnglish = false))
        assertEquals("3h ago", TeamPresenceResolver.formatRelativeSeenLabel(now - 3 * 3_600_000L, now, isEnglish = true))
        assertEquals("2d ago", TeamPresenceResolver.formatRelativeSeenLabel(now - 2 * 86_400_000L, now, isEnglish = true))

        val defaultDevice = ConnectedDevice()
        assertEquals("", defaultDevice.memberName)
        assertTrue(defaultDevice.autoTrackingEnabled)
    }

    @Test
    fun `arrival only counts for the order the photographer is on`() {
        val forSara = Booking(id = "citadel_1", assignedEmails = listOf("Sara@gmail.com"))
        val forAli = Booking(id = "citadel_2", assignedEmails = listOf("ali@gmail.com"))
        val open = Booking(id = "citadel_3")
        assertTrue(LocationSessionEngine.isAutoCheckInFor(forSara, "sara@gmail.com"))
        assertFalse(LocationSessionEngine.isAutoCheckInFor(forAli, "sara@gmail.com"))
        assertFalse(LocationSessionEngine.isAutoCheckInFor(forAli, null))
        assertTrue(LocationSessionEngine.isAutoCheckInFor(open, "sara@gmail.com"))
        assertTrue(LocationSessionEngine.isAutoCheckInFor(open, null))
    }

    @Test
    fun `waiting list shows only the order's crew, once per person`() {
        val owner = ConnectedDevice(deviceId = "dev_owner", userEmail = "owner@gmail.com", lastSeenAtMillis = 500L)
        val saraOld = ConnectedDevice(deviceId = "web_old", userEmail = "Sara@gmail.com", lastSeenAtMillis = 100L)
        val saraNew = ConnectedDevice(deviceId = "web_new", userEmail = "sara@gmail.com", lastSeenAtMillis = 400L)
        val ali = ConnectedDevice(deviceId = "dev_ali", userEmail = "ali@gmail.com", lastSeenAtMillis = 300L)
        val omarPhone = ConnectedDevice(deviceId = "dev_omar_phone", userEmail = "omar@gmail.com", lastSeenAtMillis = 200L)
        val omarTablet = ConnectedDevice(deviceId = "dev_omar_tab", userEmail = "omar@gmail.com", lastSeenAtMillis = 250L)
        val devices = listOf(owner, saraOld, saraNew, ali, omarPhone, omarTablet)

        val assigned = Booking(
            id = "b1",
            assignedEmails = listOf("sara@gmail.com", "omar@gmail.com"),
            locationSessions = mapOf("dev_omar_phone" to LocationSession(deviceId = "dev_omar_phone", checkInMillis = 10L, isOnSite = true))
        )
        // Owner and Ali are not on this order; Omar already arrived on his phone; Sara shows once.
        assertEquals(
            listOf("web_new"),
            TeamPresenceResolver.notYetArrivedDevicesForBooking(assigned, devices).map { it.deviceId }
        )

        // An order nobody was assigned to still lists everyone, once each.
        assertEquals(
            listOf("dev_owner", "web_new", "dev_ali", "dev_omar_tab"),
            TeamPresenceResolver.notYetArrivedDevicesForBooking(Booking(id = "b2"), devices).map { it.deviceId }
        )
    }

    @Test
    fun `TeamPresenceResolver surfaces deviceModelName and userEmail for remote devices and local fallback`() {
        val remoteDevice = ConnectedDevice(
            deviceId = "dev_remote_1",
            deviceName = "Samsung Galaxy S24 Ultra",
            memberName = "كريم مصور",
            userEmail = "kareem.cam@gmail.com",
            lastSeenAtMillis = 500_000L,
            lastSyncedAtMillis = 490_000L
        )
        val statuses = TeamPresenceResolver.buildDeviceStatuses(
            connectedDevices = listOf(remoteDevice),
            bookings = emptyList(),
            localDeviceId = "dev_local_self",
            localMemberName = "أحمد فاروق",
            nowMillis = 505_000L,
            includeLocalFallback = true,
            localUserEmail = "ahmed.farouk@gmail.com",
            localDeviceModelName = "Realme RMX3771"
        )
        assertEquals(2, statuses.size)
        val localStatus = statuses.first { it.isThisDevice }
        val remoteStatus = statuses.first { !it.isThisDevice }

        assertEquals("أحمد فاروق", localStatus.photographerName)
        assertEquals("Realme RMX3771", localStatus.deviceModelName)
        assertEquals("ahmed.farouk@gmail.com", localStatus.userEmail)

        assertEquals("كريم مصور", remoteStatus.photographerName)
        assertEquals("Samsung Galaxy S24 Ultra", remoteStatus.deviceModelName)
        assertEquals("kareem.cam@gmail.com", remoteStatus.userEmail)
    }

    @Test
    fun `AppUpdateManager signing digest compatibility handles match, conflict, and fail-open empty sets`() {
        val digestA = AppUpdateManager.computeSha256Hex("cert-a".toByteArray(StandardCharsets.UTF_8))
        val digestB = AppUpdateManager.computeSha256Hex("cert-b".toByteArray(StandardCharsets.UTF_8))
        assertEquals(64, digestA.length)
        assertTrue(digestA != digestB)

        assertTrue(AppUpdateManager.areSigningDigestsCompatible(setOf(digestA), setOf(digestA)))
        assertTrue(AppUpdateManager.areSigningDigestsCompatible(setOf(digestA, digestB), setOf(digestB)))
        assertFalse(AppUpdateManager.areSigningDigestsCompatible(setOf(digestA), setOf(digestB)))
        assertTrue(AppUpdateManager.areSigningDigestsCompatible(emptySet(), setOf(digestB)))
        assertTrue(AppUpdateManager.areSigningDigestsCompatible(setOf(digestA), emptySet()))
    }

    @Test
    fun `TeamPresenceResolver uses server Timestamp for online status, sorts online first, and enforces 90s threshold`() {
        val nowMillis = 1_800_000_100_000L
        val skewedOnlineDevice = ConnectedDevice(
            deviceId = "dev_skewed_online",
            deviceName = "Pixel 9 Pro",
            memberName = "مصطفى",
            userEmail = "mostafa@gmail.com",
            lastSeenAtMillis = nowMillis - 10 * 60_000L,
            lastSyncedAtMillis = nowMillis - 10 * 60_000L,
            updatedAt = Timestamp((nowMillis - 15_000L) / 1000L, 0)
        )
        val offlineDevice = ConnectedDevice(
            deviceId = "dev_offline_old",
            deviceName = "Galaxy A55",
            memberName = "حسن",
            userEmail = "hassan@gmail.com",
            lastSeenAtMillis = nowMillis - (TeamPresenceResolver.ONLINE_THRESHOLD_MILLIS + 30_000L),
            lastSyncedAtMillis = nowMillis - (TeamPresenceResolver.ONLINE_THRESHOLD_MILLIS + 30_000L)
        )
        val onSiteDevice = ConnectedDevice(
            deviceId = "dev_onsite_now",
            deviceName = "Realme GT",
            memberName = "علي",
            userEmail = "ali@gmail.com",
            lastSeenAtMillis = nowMillis - 20_000L,
            lastSyncedAtMillis = nowMillis - 20_000L
        )
        val onSiteBooking = Booking(
            id = "b_live_1",
            clientName = "حجز تجريبي",
            locationSessions = mapOf(
                "dev_onsite_now" to LocationSession(
                    deviceId = "dev_onsite_now",
                    memberName = "علي",
                    checkInMillis = nowMillis - 600_000L,
                    isOnSite = true,
                    segmentStartMillis = nowMillis - 600_000L,
                    lastUpdatedMillis = nowMillis - 20_000L
                )
            )
        )

        val statuses = TeamPresenceResolver.buildDeviceStatuses(
            connectedDevices = listOf(offlineDevice, skewedOnlineDevice, onSiteDevice),
            bookings = listOf(onSiteBooking),
            localDeviceId = "dev_local_self",
            localMemberName = "أحمد",
            nowMillis = nowMillis,
            includeLocalFallback = true,
            localUserEmail = "ahmed@gmail.com",
            localDeviceModelName = "Realme RMX3771"
        )

        assertEquals(4, statuses.size)
        // Top-level order preserved: ON_SITE_NOW first
        assertEquals("dev_onsite_now", statuses[0].deviceId)
        assertEquals(DeviceVenuePresenceState.ON_SITE_NOW, statuses[0].presenceState)
        assertTrue(statuses[0].isOnlineNow)

        // Among NOT_AT_VENUE_YET: online devices (local + server-timestamp online remote) come BEFORE offline device
        val notAtVenue = statuses.drop(1)
        assertEquals(3, notAtVenue.size)
        assertTrue(notAtVenue.all { it.presenceState == DeviceVenuePresenceState.NOT_AT_VENUE_YET })
        assertTrue(notAtVenue[0].isOnlineNow)
        assertTrue(notAtVenue[1].isOnlineNow)
        assertFalse(notAtVenue[2].isOnlineNow)
        assertEquals("dev_offline_old", notAtVenue[2].deviceId)

        // Verify 90s boundary in formatRelativeSeenLabel
        assertEquals(
            "متصل الآن",
            TeamPresenceResolver.formatRelativeSeenLabel(
                lastSeenMillis = nowMillis - 75_000L,
                nowMillis = nowMillis,
                isEnglish = false
            )
        )
        assertEquals(
            "Active now",
            TeamPresenceResolver.formatRelativeSeenLabel(
                lastSeenMillis = nowMillis - 75_000L,
                nowMillis = nowMillis,
                isEnglish = true
            )
        )
        assertEquals(
            "منذ 2 د",
            TeamPresenceResolver.formatRelativeSeenLabel(
                lastSeenMillis = nowMillis - 125_000L,
                nowMillis = nowMillis,
                isEnglish = false
            )
        )
    }

    @Test
    fun `AppUpdateManager selectNewestUpdate prefers manifest metadata on versionCode tie`() {
        val validCertHex = "e25160fcfa47ca17eb6239b38354754a50237fe72ab02ee0fde722aa728d912d"
        val manifestCandidateWithHashes = AppUpdateInfo(
            versionCode = 61,
            versionName = "2.0.51",
            apkUrl = AppUpdateManager.DEFAULT_LATEST_APK_URL,
            source = "github",
            sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            signingCertSha256 = validCertHex,
            sizeBytes = 28878406L
        )
        val ownerCandidateWithoutHashes = AppUpdateInfo(
            versionCode = 61,
            versionName = "2.0.51",
            apkUrl = AppUpdateManager.DEFAULT_LATEST_APK_URL,
            source = "studio_owner"
        )
        val pickedFirstOrder = AppUpdateManager.selectNewestUpdate(
            currentVersionCode = 60,
            candidates = listOf(ownerCandidateWithoutHashes, manifestCandidateWithHashes)
        )
        assertEquals(manifestCandidateWithHashes.sha256, pickedFirstOrder?.sha256)
        assertEquals(validCertHex, pickedFirstOrder?.signingCertSha256)
        assertEquals(28878406L, pickedFirstOrder?.sizeBytes)

        val pickedReverseOrder = AppUpdateManager.selectNewestUpdate(
            currentVersionCode = 60,
            candidates = listOf(manifestCandidateWithHashes, ownerCandidateWithoutHashes)
        )
        assertEquals(manifestCandidateWithHashes.sha256, pickedReverseOrder?.sha256)
        assertEquals(validCertHex, pickedReverseOrder?.signingCertSha256)
    }

    @Test
    fun `AppUpdateInstallReceiver helpers classify conflicts and format install failures`() {
        val prevLang = AppLocalization.currentLanguage
        try {
            AppLocalization.setLanguage(AppLanguage.ARABIC)

            assertTrue(isSignatureOrConflictFailure(PackageInstaller.STATUS_FAILURE_CONFLICT, ""))
            assertTrue(
                isSignatureOrConflictFailure(
                    PackageInstaller.STATUS_FAILURE,
                    "INSTALL_FAILED_UPDATE_INCOMPATIBLE: signatures do not match"
                )
            )
            assertFalse(isSignatureOrConflictFailure(PackageInstaller.STATUS_FAILURE_STORAGE, "No space left"))

            val downgradeMsg = formatInstallFailureMessage(
                PackageInstaller.STATUS_FAILURE_INVALID,
                "INSTALL_FAILED_VERSION_DOWNGRADE"
            )
            assertTrue(downgradeMsg.contains("أقدم"))

            val conflictMsg = formatInstallFailureMessage(PackageInstaller.STATUS_FAILURE_CONFLICT, "")
            assertTrue(conflictMsg.contains("تعارض"))

            val abortedMsg = formatInstallFailureMessage(PackageInstaller.STATUS_FAILURE_ABORTED, "")
            assertTrue(abortedMsg.contains("إلغاء"))

            val storageMsg = formatInstallFailureMessage(PackageInstaller.STATUS_FAILURE_STORAGE, "")
            assertTrue(storageMsg.contains("مساحة"))

            val genericMsg = formatInstallFailureMessage(
                PackageInstaller.STATUS_FAILURE,
                "INSTALL_FAILED_TEST_ONLY"
            )
            assertTrue(genericMsg.contains("INSTALL_FAILED_TEST_ONLY"))
        } finally {
            AppLocalization.setLanguage(prevLang)
        }
    }
}





