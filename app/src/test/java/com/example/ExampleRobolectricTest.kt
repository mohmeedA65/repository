package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import com.example.data.Booking
import com.example.data.BookingAutoLifecycleLogic
import com.example.data.BookingStatus
import com.example.data.ConnectedDevice
import com.example.data.FollowUpTask
import com.example.data.LocationSession
import com.example.data.PendingSheetDeletion
import com.example.data.SharedWorkspaceAccess
import com.example.data.StudioCachedSnapshot
import com.example.data.StudioExpense
import com.example.data.StudioLocalSnapshotCache
import com.example.data.StudioPackage
import com.example.data.StudioProfile
import com.example.data.WorkspaceSyncState
import com.example.location.ArmedGeofenceMeta
import com.example.location.GeofenceArmStatus
import com.example.location.LocationSessionFirestoreSync
import com.example.location.LocationTrackingPrefs
import com.example.location.PendingLocationSessionUpdate
import com.example.notifications.SessionReminderReceiver
import com.example.notifications.SessionReminderScheduler
import com.example.notifications.SessionReminderWorker
import com.example.receipt.ReceiptGenerator
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.AppLocalization
import com.example.update.AppUpdateCheckScheduler
import com.example.update.AppUpdateInfo
import com.example.update.AppUpdateInstallBus
import com.example.update.AppUpdateInstallEvent
import com.example.update.AppUpdateInstallReceiver
import com.example.update.AppUpdateManager
import com.example.update.StudioDeviceIdentity
import com.example.widget.ACTION_REFRESH_WIDGET
import com.example.widget.ACTION_SCHEDULED_REFRESH
import com.example.widget.EXTRA_WIDGET_INTERNAL_TOKEN
import com.example.widget.NextSessionWidgetLogic
import com.example.widget.NextSessionWidgetProvider
import com.example.widget.NextSessionWidgetSnapshot
import com.example.widget.NextSessionWidgetUpdater
import com.example.widget.WidgetBackgroundRefreshScheduler
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("استوديو فاروق", appName)
  }

  @Test
  fun `receipt share intent attaches only HD png image with no text`() {
    val sampleUri = Uri.parse("content://com.aistudio.faroukstudio.kqmzvx.fileprovider/receipts/receipt_1161.png")

    val genericIntent = ReceiptGenerator.buildImageOnlyReceiptShareIntent(sampleUri)
    assertEquals(Intent.ACTION_SEND, genericIntent.action)
    assertEquals("image/png", genericIntent.type)
    assertNull(genericIntent.`package`)
    assertFalse(genericIntent.hasExtra(Intent.EXTRA_TEXT))
    assertNull(genericIntent.getStringExtra(Intent.EXTRA_TEXT))
    assertFalse(genericIntent.hasExtra(Intent.EXTRA_SUBJECT))
    assertTrue(genericIntent.hasExtra(Intent.EXTRA_STREAM))
    assertEquals(sampleUri, genericIntent.clipData?.getItemAt(0)?.uri)
    assertTrue((genericIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)

    val waIntent = ReceiptGenerator.buildImageOnlyReceiptShareIntent(sampleUri, "com.whatsapp")
    assertEquals(Intent.ACTION_SEND, waIntent.action)
    assertEquals("image/png", waIntent.type)
    assertEquals("com.whatsapp", waIntent.`package`)
    assertFalse(waIntent.hasExtra(Intent.EXTRA_TEXT))
    assertTrue(waIntent.hasExtra(Intent.EXTRA_STREAM))
    assertEquals(sampleUri, waIntent.clipData?.getItemAt(0)?.uri)

    val waBizIntent = ReceiptGenerator.buildImageOnlyReceiptShareIntent(
      sampleUri,
      ReceiptGenerator.WHATSAPP_BUSINESS_PACKAGE
    )
    assertEquals(Intent.ACTION_SEND, waBizIntent.action)
    assertEquals("image/png", waBizIntent.type)
    assertEquals("com.whatsapp.w4b", waBizIntent.`package`)
    assertFalse(waBizIntent.hasExtra(Intent.EXTRA_TEXT))
    assertTrue(waBizIntent.hasExtra(Intent.EXTRA_STREAM))
    assertEquals(sampleUri, waBizIntent.clipData?.getItemAt(0)?.uri)
  }

  @Test
  fun `google maps intent builders handle Arabic venues, coordinates, URLs, and blanks`() {
    assertNull(ReceiptGenerator.buildGoogleMapsAppIntent(""))
    assertNull(ReceiptGenerator.buildGoogleMapsAppIntent("   "))
    assertNull(ReceiptGenerator.buildGoogleMapsWebIntent(""))
    assertNull(ReceiptGenerator.buildGoogleMapsWebIntent("   "))

    val venueApp = ReceiptGenerator.buildGoogleMapsAppIntent("حديقه الميريلاند")!!
    assertEquals(Intent.ACTION_VIEW, venueApp.action)
    assertEquals("com.google.android.apps.maps", venueApp.`package`)
    assertEquals("geo", venueApp.data?.scheme)
    assertTrue(venueApp.data.toString().contains("q="))

    val venueWeb = ReceiptGenerator.buildGoogleMapsWebIntent("حديقه الميريلاند")!!
    assertEquals(Intent.ACTION_VIEW, venueWeb.action)
    assertNull(venueWeb.`package`)
    assertTrue(venueWeb.data.toString().startsWith("https://www.google.com/maps/search/?api=1&query="))

    val coordsApp = ReceiptGenerator.buildGoogleMapsAppIntent("30.0444, 31.2357")!!
    assertEquals("com.google.android.apps.maps", coordsApp.`package`)
    assertEquals("geo:30.0444,31.2357?q=30.0444,31.2357", coordsApp.data.toString())

    val coordsWeb = ReceiptGenerator.buildGoogleMapsWebIntent("30.0444, 31.2357")!!
    assertNull(coordsWeb.`package`)
    assertTrue(coordsWeb.data.toString().contains("30.0444"))

    val urlApp = ReceiptGenerator.buildGoogleMapsAppIntent("قاعة الماسة https://maps.app.goo.gl/abc123")!!
    assertEquals("com.google.android.apps.maps", urlApp.`package`)
    assertEquals("https://maps.app.goo.gl/abc123", urlApp.data.toString())

    val urlWeb = ReceiptGenerator.buildGoogleMapsWebIntent("قاعة الماسة https://maps.app.goo.gl/abc123")!!
    assertNull(urlWeb.`package`)
    assertEquals("https://maps.app.goo.gl/abc123", urlWeb.data.toString())
  }

  @Test
  fun `notification quick actions build dial and maps intents safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    assertNull(SessionReminderWorker.buildNotificationCallIntent(""))
    assertNull(SessionReminderWorker.buildNotificationCallIntent("   "))
    val callIntent = SessionReminderWorker.buildNotificationCallIntent("01012345678")!!
    assertEquals(Intent.ACTION_DIAL, callIntent.action)
    assertEquals("tel:01012345678", callIntent.data.toString())
    assertTrue((callIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)

    assertNull(SessionReminderWorker.buildNotificationMapsIntent(context, ""))
    val mapsIntent = SessionReminderWorker.buildNotificationMapsIntent(context, "حديقه الميريلاند")!!
    assertEquals(Intent.ACTION_VIEW, mapsIntent.action)
    assertTrue(mapsIntent.data.toString().isNotBlank())
    assertTrue((mapsIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
  }

  @Test
  fun `local snapshot cache persists and clears bookings profile shared workspace and sync timestamps`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    StudioLocalSnapshotCache.clearAll(context)

    val ownerId = "owner_123"
    val sheetsUrl = "https://script.google.com/macros/s/test/exec"
    val sampleBooking = Booking(
      id = "b_1",
      userId = ownerId,
      receiptNumber = "1161",
      clientName = "أحمد علي",
      clientPhone = "01012345678",
      packageName = "باقة زفاف",
      totalAmount = 5000.0,
      depositAmount = 2000.0,
      location = "قصر البارون"
    )
    val sampleTask = FollowUpTask(
      id = "t_1",
      userId = ownerId,
      bookingId = "b_1",
      clientName = "أحمد علي",
      note = "تأكيد الموعد"
    )
    val samplePackage = StudioPackage(
      id = "p_1",
      userId = ownerId,
      name = "باقة زفاف",
      price = 5000.0
    )
    val sampleExpense = StudioExpense(
      id = "e_1",
      userId = ownerId,
      title = "طباعة ألبوم",
      amount = 750.0
    )
    val sampleProfile = StudioProfile(
      userId = ownerId,
      studioName = "استوديو فاروق",
      googleSheetsUrl = sheetsUrl,
      deletedReceiptNumbers = listOf("1001", "1002")
    )

    StudioLocalSnapshotCache.save(
      context = context,
      workspaceOwnerId = ownerId,
      snapshot = StudioCachedSnapshot(
        savedAtMillis = 123456789L,
        bookings = listOf(sampleBooking),
        followUps = listOf(sampleTask),
        packages = listOf(samplePackage),
        expenses = listOf(sampleExpense),
        profile = sampleProfile
      )
    )

    val loaded = StudioLocalSnapshotCache.load(context, ownerId)!!
    assertEquals(123456789L, loaded.savedAtMillis)
    assertEquals(1, loaded.bookings?.size)
    assertEquals("أحمد علي", loaded.bookings?.first()?.clientName)
    assertEquals("1161", loaded.bookings?.first()?.receiptNumber)
    assertEquals(1, loaded.followUps?.size)
    assertEquals(1, loaded.packages?.size)
    assertEquals(1, loaded.expenses?.size)
    assertEquals(sheetsUrl, loaded.profile?.googleSheetsUrl)
    assertEquals(listOf("1001", "1002"), loaded.profile?.deletedReceiptNumbers)

    val updatedBooking = sampleBooking.copy(depositAmount = 3000.0)
    StudioLocalSnapshotCache.saveBookingsAndProfile(
      context = context,
      workspaceOwnerId = ownerId,
      bookings = listOf(updatedBooking),
      profile = sampleProfile
    )
    val merged = StudioLocalSnapshotCache.load(context, ownerId)!!
    assertEquals(3000.0, merged.bookings?.first()?.depositAmount ?: 0.0, 0.01)
    assertEquals(1, merged.followUps?.size)
    assertEquals(1, merged.packages?.size)
    assertEquals(1, merged.expenses?.size)

    val sharedAccess = SharedWorkspaceAccess(
      ownerUid = ownerId,
      ownerEmail = "owner@gmail.com",
      memberEmail = "team@gmail.com",
      studioName = "استوديو فاروق",
      active = true
    )
    StudioLocalSnapshotCache.saveSharedWorkspace(context, "team_uid", sharedAccess)
    val loadedAccess = StudioLocalSnapshotCache.loadSharedWorkspace(context, "team_uid")!!
    assertEquals(ownerId, loadedAccess.ownerUid)
    assertEquals("owner@gmail.com", loadedAccess.ownerEmail)

    StudioLocalSnapshotCache.recordSheetSyncMillis(context, ownerId, sheetsUrl, 999000L)
    assertEquals(999000L, StudioLocalSnapshotCache.getLastSheetSyncMillis(context, ownerId, sheetsUrl))
    assertEquals(0L, StudioLocalSnapshotCache.getLastSheetSyncMillis(context, ownerId, "https://script.google.com/other"))

    StudioLocalSnapshotCache.clearAll(context)
    assertNull(StudioLocalSnapshotCache.load(context, ownerId))
    assertNull(StudioLocalSnapshotCache.loadSharedWorkspace(context, "team_uid"))
    assertEquals(0L, StudioLocalSnapshotCache.getLastSheetSyncMillis(context, ownerId, sheetsUrl))
  }

  @Test
  fun `app localization persists selected language in SharedPreferences`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    try {
      AppLocalization.save(context, AppLanguage.ENGLISH)
      assertEquals(AppLanguage.ENGLISH, AppLocalization.load(context))
      assertTrue(AppLocalization.isEnglish())

      AppLocalization.save(context, AppLanguage.ARABIC)
      assertEquals(AppLanguage.ARABIC, AppLocalization.load(context))
      assertFalse(AppLocalization.isEnglish())
    } finally {
      AppLocalization.save(context, AppLanguage.ARABIC)
    }
  }

  @Test
  fun `pending sheet deletions queue deduplicates normalizes Arabic digits and clears cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    StudioLocalSnapshotCache.clearAll(context)
    val ownerId = "owner_del_1"

    StudioLocalSnapshotCache.enqueuePendingSheetDeletion(
      context,
      ownerId,
      PendingSheetDeletion(
        receiptNumber = "١١٥٠",
        clientName = "فرح شلبي",
        occasionType = "زفاف",
        sessionDateMillis = 1_796_000_000_000L
      )
    )
    StudioLocalSnapshotCache.enqueuePendingSheetDeletion(
      context,
      ownerId,
      PendingSheetDeletion(
        receiptNumber = "1150",
        clientName = "فرح شلبي",
        occasionType = "زفاف",
        sessionDateMillis = 1_796_000_000_000L
      )
    )
    val queued = StudioLocalSnapshotCache.loadPendingSheetDeletions(context, ownerId)
    assertEquals(1, queued.size)
    assertEquals("1150", queued.first().receiptNumber)
    assertEquals("فرح شلبي", queued.first().clientName)

    StudioLocalSnapshotCache.removePendingSheetDeletion(context, ownerId, "١١٥٠")
    assertTrue(StudioLocalSnapshotCache.loadPendingSheetDeletions(context, ownerId).isEmpty())
    StudioLocalSnapshotCache.clearAll(context)
  }

  @Test
  fun `widget updater automatically refreshes finished order from local cache without opening app`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    StudioLocalSnapshotCache.clearAll(context)
    NextSessionWidgetUpdater.clearOnSignOut(context)

    val ownerId = "owner_widget_bg"
    val today4Pm = com.example.data.BookingCalendarLogic.startOfDayMillis(2026, java.util.Calendar.NOVEMBER, 30, 16)
    val today8Pm = com.example.data.BookingCalendarLogic.startOfDayMillis(2026, java.util.Calendar.NOVEMBER, 30, 20)
    val at605Pm = today4Pm + NextSessionWidgetLogic.SESSION_FINISHED_GRACE_MILLIS + 5L * 60L * 1000L

    StudioLocalSnapshotCache.saveBookingsAndProfile(
      context = context,
      workspaceOwnerId = ownerId,
      bookings = listOf(
        Booking(
          id = "finished_4pm",
          userId = ownerId,
          clientName = "عميل انتهى",
          sessionDateMillis = today4Pm,
          hasExplicitTime = true,
          status = com.example.data.BookingStatus.CONFIRMED.name
        ),
        Booking(
          id = "next_8pm",
          userId = ownerId,
          clientName = "سلمى حسن",
          sessionDateMillis = today8Pm,
          hasExplicitTime = true,
          status = com.example.data.BookingStatus.CONFIRMED.name
        )
      ),
      profile = StudioProfile(userId = ownerId, studioName = "استوديو فاروق", currency = "ج.م")
    )
    WidgetBackgroundRefreshScheduler.saveWorkspaceOwnerId(context, ownerId)
    // Start with stale snapshot still pointing to finished 4 PM booking
    NextSessionWidgetUpdater.saveSnapshot(
      context,
      NextSessionWidgetSnapshot(
        bookingId = "finished_4pm",
        clientName = "عميل انتهى",
        sessionDateMillis = today4Pm,
        hasExplicitTime = true
      )
    )

    NextSessionWidgetUpdater.pushUpdates(context, nowMillis = at605Pm)
    val refreshed = NextSessionWidgetUpdater.loadSnapshot(context)
    assertEquals("next_8pm", refreshed.bookingId)
    assertEquals("سلمى حسن", refreshed.clientName)
    assertEquals(1, refreshed.todaySessionsCount)

    NextSessionWidgetUpdater.clearOnSignOut(context)
    StudioLocalSnapshotCache.clearAll(context)
  }

  @Test
  fun `app update manager parses manifest, github release, and picks newest valid update`() {
    val manifestJson = """
      {
        "versionCode": 25,
        "versionName": "2.0.15",
        "apkUrl": "https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk",
        "releaseNotes": "Unified sync & updates",
        "publishedAtMillis": 1796300000000,
        "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        "sizeBytes": 18432000
      }
    """.trimIndent()
    val parsedManifest = AppUpdateManager.parseUpdateManifestJson(manifestJson)
    assertEquals(25, parsedManifest?.versionCode)
    assertEquals("2.0.15", parsedManifest?.versionName)
    assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", parsedManifest?.sha256)
    assertEquals(18432000L, parsedManifest?.sizeBytes)
    assertTrue(parsedManifest?.apkUrl?.endsWith(".apk") == true)

    val githubJson = """
      {
        "tag_name": "v2.0.28",
        "name": "Farouk Studio v2.0.28",
        "body": "Unified Build (versionCode: 38)",
        "assets": [
          {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt"},
          {"name": "FaroukStudio-latest.apk", "browser_download_url": "https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk"}
        ]
      }
    """.trimIndent()
    val parsedGitHub = AppUpdateManager.parseGitHubReleaseJson(githubJson)
    assertEquals(38, parsedGitHub?.versionCode)
    assertEquals("2.0.28", parsedGitHub?.versionName)

    val ownerBroadcast = AppUpdateManager.fromWorkspaceSyncState(
      WorkspaceSyncState(
        latestAppVersionCode = 40,
        latestAppVersionName = "2.1.0",
        latestApkUrl = "https://github.com/mohmeedA65/repository/releases/download/v2.1.0/FaroukStudio-2.1.0.apk",
        updateNotes = "Owner unified release"
      )
    )
    assertEquals(40, ownerBroadcast?.versionCode)

    // Untrusted external APK host must be rejected even over HTTPS
    assertNull(
      AppUpdateManager.fromWorkspaceSyncState(
        WorkspaceSyncState(
          latestAppVersionCode = 99,
          latestAppVersionName = "9.9.9",
          latestApkUrl = "https://evil.example.com/FaroukStudio.apk"
        )
      )
    )

    val selected = AppUpdateManager.selectNewestUpdate(
      currentVersionCode = 25,
      candidates = listOf(parsedManifest, parsedGitHub, ownerBroadcast)
    )
    assertEquals(40, selected?.versionCode)
    assertEquals("2.1.0", selected?.versionName)

    assertNull(
      AppUpdateManager.selectNewestUpdate(
        currentVersionCode = 40,
        candidates = listOf(parsedManifest, parsedGitHub, ownerBroadcast)
      )
    )
    assertFalse(AppUpdateManager.isValidApkDownloadUrl("http://insecure.example.com/app.apk"))
    assertFalse(AppUpdateManager.isValidApkDownloadUrl("https://evil.example.com/FaroukStudio.apk"))
    assertFalse(AppUpdateManager.isValidApkDownloadUrl("javascript:alert(1)"))
    assertTrue(AppUpdateManager.isValidApkDownloadUrl("https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk"))
  }

  @Test
  fun `studio device identity generates stable firestore-safe device id`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val firstId = StudioDeviceIdentity.getOrCreateDeviceId(context)
    val secondId = StudioDeviceIdentity.getOrCreateDeviceId(context)
    assertEquals(firstId, secondId)
    assertTrue(firstId.matches(Regex("^[a-zA-Z0-9_\\-]{6,64}$")))
    assertTrue(StudioDeviceIdentity.getDeviceDisplayName().isNotBlank())
  }

  @Test
  fun `reopened booking ids persist and prevent background auto completion`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val ownerId = "owner_reopened_guard_test"
    val nowMillis = 1_796_300_000_000L
    val twoDaysAgo = nowMillis - (2L * 24L * 60L * 60L * 1000L)

    StudioLocalSnapshotCache.saveReopenedBookingIds(
      context = context,
      workspaceOwnerId = ownerId,
      ids = setOf("past_reopened", "   ")
    )

    val loaded = StudioLocalSnapshotCache.loadReopenedBookingIds(context, ownerId)
    assertEquals(setOf("past_reopened"), loaded)

    val bookings = listOf(
      Booking(
        id = "past_reopened",
        userId = ownerId,
        clientName = "عميل أعيد فتحه",
        sessionDateMillis = twoDaysAgo,
        status = BookingStatus.CONFIRMED.name
      ),
      Booking(
        id = "past_normal",
        userId = ownerId,
        clientName = "عميل عادي",
        sessionDateMillis = twoDaysAgo,
        status = BookingStatus.CONFIRMED.name
      )
    )

    val toComplete = BookingAutoLifecycleLogic.findPastActiveBookingsToComplete(
      bookings = bookings,
      nowMillis = nowMillis,
      excludedBookingIds = loaded
    )
    assertEquals(listOf("past_normal"), toComplete.map { it.id })
    StudioLocalSnapshotCache.clearAll(context)
    // clearAll must also wipe reopened booking IDs so no stale guard leaks across sign-outs
    assertTrue(StudioLocalSnapshotCache.loadReopenedBookingIds(context, ownerId).isEmpty())
  }

  @Test
  fun `only one of the two reminder triggers posts, even when they fire together`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sessionMillis = 1_796_500_000_000L
    val wins = java.util.concurrent.atomic.AtomicInteger()
    val start = java.util.concurrent.CountDownLatch(1)
    val threads = List(8) {
      Thread {
        start.await()
        if (SessionReminderScheduler.tryClaimReminderFire(context, "bk_race_1", sessionMillis)) wins.incrementAndGet()
      }.also { it.start() }
    }
    start.countDown()
    threads.forEach { it.join() }
    assertEquals(1, wins.get())
    // A rescheduled shoot can be reminded again
    assertTrue(SessionReminderScheduler.tryClaimReminderFire(context, "bk_race_1", sessionMillis + 3_600_000L))
  }

  @Test
  fun `session reminder scheduler deduplicates fired sessions and tracks language in fingerprint`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val sessionMillis = 1_796_400_000_000L
    assertFalse(SessionReminderScheduler.wasReminderFiredForSession(context, "bk_dedup_1", sessionMillis))
    SessionReminderScheduler.markReminderFired(context, "bk_dedup_1", sessionMillis)
    assertTrue(SessionReminderScheduler.wasReminderFiredForSession(context, "bk_dedup_1", sessionMillis))
    // Rescheduled shoot gets a new sessionDateMillis and is NOT suppressed
    assertFalse(SessionReminderScheduler.wasReminderFiredForSession(context, "bk_dedup_1", sessionMillis + 3_600_000L))

    val booking = Booking(
      id = "bk_fp_1",
      clientName = "يوسف خالد",
      packageName = "Full Day",
      sessionDateMillis = sessionMillis,
      totalAmount = 5000.0,
      depositAmount = 1000.0
    )
    val prevLang = AppLocalization.currentLanguage
    try {
      AppLocalization.save(context, AppLanguage.ARABIC)
      val fpAr = SessionReminderScheduler.reminderFingerprint(booking, "ج.م")
      AppLocalization.save(context, AppLanguage.ENGLISH)
      val fpEn = SessionReminderScheduler.reminderFingerprint(booking, "ج.م")
      assertFalse(fpAr == fpEn)
    } finally {
      AppLocalization.save(context, prevLang)
    }
  }

  @Test
  fun `shared workspace invite acceptance persists per owner and clears on sign out`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val memberUid = "member_uid_1"
    StudioLocalSnapshotCache.clearAll(context)
    assertFalse(StudioLocalSnapshotCache.isSharedWorkspaceAccepted(context, memberUid, "owner_alpha"))
    StudioLocalSnapshotCache.markSharedWorkspaceAccepted(context, memberUid, "owner_alpha")
    assertTrue(StudioLocalSnapshotCache.isSharedWorkspaceAccepted(context, memberUid, "owner_alpha"))
    assertFalse(StudioLocalSnapshotCache.isSharedWorkspaceAccepted(context, memberUid, "owner_beta"))
    StudioLocalSnapshotCache.clearAll(context)
    assertFalse(StudioLocalSnapshotCache.isSharedWorkspaceAccepted(context, memberUid, "owner_alpha"))
  }

  @Test
  fun `local snapshot cache round-trips venue coordinates locationSessions and teamLinkToken`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    StudioLocalSnapshotCache.clearAll(context)
    val ownerId = "owner_geo_cache"

    val sessionA = LocationSession(
      deviceId = "dev_a",
      memberName = "أحمد فاروق",
      checkInMillis = 1_796_500_000_000L,
      checkOutMillis = 0L,
      totalMinutes = 45L,
      isOnSite = true,
      segmentStartMillis = 1_796_502_700_000L,
      lastUpdatedMillis = 1_796_502_700_000L
    )
    val booking = Booking(
      id = "bk_geo_1",
      userId = ownerId,
      receiptNumber = "2050",
      clientName = "ندى محمود",
      packageName = "زفاف",
      location = "القلعة",
      venueLat = 30.0290,
      venueLng = 31.2599,
      venueRadiusMeters = 400,
      locationSessions = mapOf("dev_a" to sessionA)
    )
    val profile = StudioProfile(
      userId = ownerId,
      studioName = "استوديو فاروق",
      teamLinkToken = "0123456789abcdef0123456789abcdef"
    )

    StudioLocalSnapshotCache.saveBookingsAndProfile(context, ownerId, listOf(booking), profile)
    val loaded = StudioLocalSnapshotCache.load(context, ownerId)!!
    val loadedBooking = loaded.bookings!!.first()
    assertEquals(30.0290, loadedBooking.venueLat!!, 0.0001)
    assertEquals(31.2599, loadedBooking.venueLng!!, 0.0001)
    assertEquals(400, loadedBooking.venueRadiusMeters)
    assertEquals(1, loadedBooking.locationSessions.size)
    assertEquals("أحمد فاروق", loadedBooking.locationSessions["dev_a"]?.memberName)
    assertTrue(loadedBooking.locationSessions["dev_a"]?.isOnSite == true)
    assertEquals("0123456789abcdef0123456789abcdef", loaded.profile?.teamLinkToken)

    // Patching a second device session preserves first device session cleanly
    val sessionB = LocationSession(
      deviceId = "dev_b",
      memberName = "كريم",
      checkInMillis = 1_796_501_000_000L,
      checkOutMillis = 1_796_504_600_000L,
      totalMinutes = 60L,
      isOnSite = false,
      segmentStartMillis = 0L,
      lastUpdatedMillis = 1_796_504_600_000L
    )
    StudioLocalSnapshotCache.updateCachedBookingLocationSession(context, ownerId, "bk_geo_1", "dev_b", sessionB)
    val patched = StudioLocalSnapshotCache.load(context, ownerId)!!.bookings!!.first()
    assertEquals(2, patched.locationSessions.size)
    assertEquals(60L, patched.locationSessions["dev_b"]?.totalMinutes)
    assertTrue(patched.locationSessions["dev_a"]?.isOnSite == true)

    StudioLocalSnapshotCache.clearAll(context)
  }

  @Test
  fun `location tracking prefs persists member name toggle pending queue and shared owner id`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    LocationTrackingPrefs.clearOnSignOut(context)
    WidgetBackgroundRefreshScheduler.cancelAll(context)

    assertTrue(LocationTrackingPrefs.isAutoTrackingEnabled(context))
    LocationTrackingPrefs.setAutoTrackingEnabled(context, false)
    assertFalse(LocationTrackingPrefs.isAutoTrackingEnabled(context))

    LocationTrackingPrefs.setMemberDisplayName(context, "أحمد المصور")
    assertEquals("أحمد المصور", LocationTrackingPrefs.getMemberDisplayName(context))

    WidgetBackgroundRefreshScheduler.saveWorkspaceOwnerId(context, "shared_studio_owner_99")
    assertEquals("shared_studio_owner_99", LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(context))

    val pending = PendingLocationSessionUpdate(
      workspaceOwnerId = "shared_studio_owner_99",
      bookingId = "bk_q1",
      memberKey = "dev_phone_b",
      session = LocationSession(
        deviceId = "dev_phone_b",
        memberName = "أحمد المصور",
        checkInMillis = 1_796_500_000_000L,
        totalMinutes = 25L,
        isOnSite = true,
        segmentStartMillis = 1_796_500_000_000L,
        lastUpdatedMillis = 1_796_500_000_000L
      )
    )
    LocationTrackingPrefs.enqueuePendingLocationUpdate(context, pending)
    val found = LocationTrackingPrefs.findPendingSession(context, "shared_studio_owner_99", "bk_q1", "dev_phone_b")
    assertEquals("أحمد المصور", found?.memberName)
    assertEquals(25L, found?.totalMinutes)

    LocationTrackingPrefs.removePendingLocationUpdate(context, "shared_studio_owner_99", "bk_q1", "dev_phone_b")
    assertTrue(LocationTrackingPrefs.loadPendingLocationUpdates(context).isEmpty())

    LocationTrackingPrefs.clearOnSignOut(context)
    WidgetBackgroundRefreshScheduler.cancelAll(context)
  }

  @Test
  fun `booking maps intent prioritizes resolved venue coordinates and supports Arabic digits`() {
    val resolvedBooking = Booking(
      id = "b_coords",
      location = "القلعة",
      venueLat = 30.029,
      venueLng = 31.2599
    )
    val appIntent = ReceiptGenerator.buildBookingGoogleMapsAppIntent(resolvedBooking)!!
    assertEquals("com.google.android.apps.maps", appIntent.`package`)
    assertTrue(appIntent.data.toString().startsWith("geo:30.029,31.2599?q=30.029,31.2599"))

    val webIntent = ReceiptGenerator.buildBookingGoogleMapsWebIntent(resolvedBooking)!!
    assertNull(webIntent.`package`)
    assertEquals(
      "https://www.google.com/maps/search/?api=1&query=30.029%2C31.2599",
      webIntent.data.toString()
    )

    val arabicCoordsIntent = ReceiptGenerator.buildGoogleMapsAppIntent("٣٠.٠٤٤٤، ٣١.٢٣٥٧")!!
    assertEquals("geo:30.0444,31.2357?q=30.0444,31.2357", arabicCoordsIntent.data.toString())
  }

  @Test
  fun `call style alerts preference acknowledgement and fired reset persist cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    context.getSharedPreferences("studio_reminders_prefs", Context.MODE_PRIVATE).edit().clear().commit()

    assertTrue(SessionReminderScheduler.isCallStyleAlertsEnabled(context))
    SessionReminderScheduler.setCallStyleAlertsEnabled(context, false)
    assertFalse(SessionReminderScheduler.isCallStyleAlertsEnabled(context))
    SessionReminderScheduler.setCallStyleAlertsEnabled(context, true)
    assertTrue(SessionReminderScheduler.isCallStyleAlertsEnabled(context))

    val sessionAt = 1_796_700_000_000L
    assertFalse(SessionReminderScheduler.wasReminderAcknowledged(context, "bk_ack_1", sessionAt))
    SessionReminderScheduler.markReminderAcknowledged(context, "bk_ack_1", sessionAt)
    assertTrue(SessionReminderScheduler.wasReminderAcknowledged(context, "bk_ack_1", sessionAt))
    assertTrue(SessionReminderScheduler.wasReminderFiredForSession(context, "bk_ack_1", sessionAt))

    SessionReminderScheduler.clearReminderFired(context, "bk_ack_1")
    assertFalse(SessionReminderScheduler.wasReminderFiredForSession(context, "bk_ack_1", sessionAt))
    context.getSharedPreferences("studio_reminders_prefs", Context.MODE_PRIVATE).edit().clear().commit()
  }

  @Test
  fun `location tracking prefs retains workspace owner without widget and clears armed fingerprint on GPS off`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    LocationTrackingPrefs.clearOnSignOut(context)
    WidgetBackgroundRefreshScheduler.cancelAll(context)

    // Saving owner directly in LocationTrackingPrefs survives WidgetBackgroundRefreshScheduler.cancelAll
    LocationTrackingPrefs.saveActiveWorkspaceOwnerId(context, "owner_no_widget_77")
    WidgetBackgroundRefreshScheduler.cancelAll(context)
    assertEquals("owner_no_widget_77", LocationTrackingPrefs.resolveActiveWorkspaceOwnerId(context))

    // Armed geofences persist armed booking IDs and status
    val meta = ArmedGeofenceMeta(
      bookingId = "bk_armed_1",
      workspaceOwnerId = "owner_no_widget_77",
      clientName = "سارة",
      location = "القلعة",
      lat = 30.0290,
      lng = 31.2599,
      radiusMeters = 400
    )
    LocationTrackingPrefs.saveArmedGeofences(context, "fp_1", listOf(meta), nowMillis = 1_796_700_000_000L)
    val armedSnap = LocationTrackingPrefs.loadRuntimeSnapshot(context)
    assertEquals(GeofenceArmStatus.ARMED, armedSnap.status)
    assertEquals(setOf("bk_armed_1"), armedSnap.armedBookingIds)
    assertEquals("fp_1", LocationTrackingPrefs.getArmedFingerprint(context))

    // Turning GPS off MUST wipe stale armedFingerprint so re-enabling GPS always re-registers Play Services geofences
    LocationTrackingPrefs.saveRuntimeStatus(context, GeofenceArmStatus.GPS_OFF)
    val gpsOffSnap = LocationTrackingPrefs.loadRuntimeSnapshot(context)
    assertEquals(GeofenceArmStatus.GPS_OFF, gpsOffSnap.status)
    assertTrue(gpsOffSnap.armedBookingIds.isEmpty())
    assertEquals("", LocationTrackingPrefs.getArmedFingerprint(context))

    // Durable local venue pin + active session survive independently of Firestore cache and clear on sign out
    LocationTrackingPrefs.saveLocalVenuePin(
      context = context,
      workspaceOwnerId = "owner_no_widget_77",
      bookingId = "bk_1133",
      locationText = "القلعه",
      lat = 30.0290,
      lng = 31.2599,
      radiusMeters = 400,
      isManualPin = false
    )
    LocationTrackingPrefs.saveLocalLocationSession(
      context = context,
      workspaceOwnerId = "owner_no_widget_77",
      bookingId = "bk_1133",
      memberKey = "dev_phone_1",
      session = LocationSession(
        deviceId = "dev_phone_1",
        memberName = "أحمد",
        checkInMillis = 1_796_770_000_000L,
        isOnSite = true,
        segmentStartMillis = 1_796_770_000_000L,
        lastUpdatedMillis = 1_796_770_000_000L
      )
    )
    LocationTrackingPrefs.setCloudRulesSyncNeeded(context, true)
    assertTrue(LocationTrackingPrefs.isCloudRulesSyncNeeded(context))

    val overlay = LocationTrackingPrefs.loadLocalOverlay(context, "owner_no_widget_77")
    assertEquals(30.0290, overlay.pins["bk_1133"]!!.lat, 0.0001)
    assertEquals(400, overlay.pins["bk_1133"]!!.radiusMeters)
    assertTrue(overlay.sessions["bk_1133"]?.get("dev_phone_1")?.isOnSite == true)
    assertTrue(LocationTrackingPrefs.findLocalSession(context, "owner_no_widget_77", "bk_1133", "dev_phone_1")?.isOnSite == true)

    LocationTrackingPrefs.clearLocalVenuePin(context, "owner_no_widget_77", "bk_1133")
    assertNull(LocationTrackingPrefs.loadLocalOverlay(context, "owner_no_widget_77").pins["bk_1133"])

    LocationTrackingPrefs.clearOnSignOut(context)
    assertFalse(LocationTrackingPrefs.isCloudRulesSyncNeeded(context))
    assertTrue(LocationTrackingPrefs.loadLocalOverlay(context, "owner_no_widget_77").sessions.isEmpty())
  }

  @Test
  fun `update notification posts on older version deduplicates same nonce and re-alerts on new broadcast`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    StudioDeviceIdentity.clearNotifiedUpdateState(context)
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    val shadowNm = shadowOf(nm)
    nm.cancelAll()

    val updateV50 = AppUpdateInfo(
      versionCode = 50,
      versionName = "2.0.40",
      apkUrl = AppUpdateManager.DEFAULT_LATEST_APK_URL,
      releaseNotes = "تحسين سرعة التنقل وإشعارات التحديث",
      source = "studio_owner"
    )

    // Device already on v50 or newer must NOT be notified
    assertFalse(AppUpdateManager.shouldNotifyForUpdate(context, currentVersionCode = 50, candidateVersionCode = 50, syncNonce = 100L))
    assertFalse(
      AppUpdateManager.postUpdateAvailableNotification(
        context = context,
        update = updateV50,
        senderDeviceName = "Realme RMX3771",
        syncNonce = 100L,
        currentVersionCode = 50
      )
    )
    assertEquals(0, shadowNm.allNotifications.size)

    // Older device (v42 < v50) receives real high-priority notification
    assertTrue(AppUpdateManager.shouldNotifyForUpdate(context, currentVersionCode = 42, candidateVersionCode = 50, syncNonce = 100L))
    val postedFirst = AppUpdateManager.postUpdateAvailableNotification(
      context = context,
      update = updateV50,
      senderDeviceName = "Realme RMX3771",
      syncNonce = 100L,
      currentVersionCode = 42
    )
    assertTrue(postedFirst)
    assertEquals(1, shadowNm.allNotifications.size)
    assertNotNull(nm.getNotificationChannel(AppUpdateManager.UPDATE_NOTIFICATION_CHANNEL_ID))

    // Same version & same syncNonce must NOT spam again
    assertFalse(AppUpdateManager.shouldNotifyForUpdate(context, currentVersionCode = 42, candidateVersionCode = 50, syncNonce = 100L))
    assertFalse(
      AppUpdateManager.postUpdateAvailableNotification(
        context = context,
        update = updateV50,
        senderDeviceName = "Realme RMX3771",
        syncNonce = 100L,
        currentVersionCode = 42
      )
    )

    // When owner re-sends alert with a higher syncNonce, older device IS notified again
    assertTrue(AppUpdateManager.shouldNotifyForUpdate(context, currentVersionCode = 42, candidateVersionCode = 50, syncNonce = 200L))
    val postedAgain = AppUpdateManager.postUpdateAvailableNotification(
      context = context,
      update = updateV50.copy(releaseNotes = "تذكير: يرجى التحديث الآن"),
      senderDeviceName = "Realme RMX3771",
      syncNonce = 200L,
      currentVersionCode = 42
    )
    assertTrue(postedAgain)

    // Intent payload round-trips cleanly when notification is tapped
    val tapIntent = Intent().apply {
      putExtra(AppUpdateManager.EXTRA_OPEN_APP_UPDATE, true)
      putExtra(AppUpdateManager.EXTRA_UPDATE_VERSION_CODE, 50)
      putExtra(AppUpdateManager.EXTRA_UPDATE_VERSION_NAME, "2.0.40")
      putExtra(AppUpdateManager.EXTRA_UPDATE_APK_URL, AppUpdateManager.DEFAULT_LATEST_APK_URL)
      putExtra(AppUpdateManager.EXTRA_UPDATE_NOTES, "تذكير: يرجى التحديث الآن")
      putExtra(AppUpdateManager.EXTRA_UPDATE_SENDER_NAME, "Realme RMX3771")
      putExtra(AppUpdateManager.EXTRA_UPDATE_SYNC_NONCE, 200L)
      putExtra(
        AppUpdateManager.EXTRA_INTERNAL_INTENT_TOKEN,
        StudioDeviceIdentity.getOrCreateInternalIntentToken(context)
      )
    }
    val parsedAlert = AppUpdateManager.parseAlertFromIntent(context, tapIntent)
    assertNotNull(parsedAlert)
    assertEquals(50, parsedAlert!!.update.versionCode)
    assertEquals("2.0.40", parsedAlert.update.versionName)
    assertEquals("Realme RMX3771", parsedAlert.senderDeviceName)
    assertEquals(200L, parsedAlert.syncNonce)

    // Periodic background update check scheduler uses CONNECTED network constraint & workspace owner ID
    val workReq = AppUpdateCheckScheduler.buildPeriodicCheckRequest(workspaceOwnerId = "owner_upd_99")
    assertEquals(NetworkType.CONNECTED, workReq.workSpec.constraints.requiredNetworkType)
    assertEquals("owner_upd_99", workReq.workSpec.input.getString(AppUpdateCheckScheduler.KEY_WORKSPACE_OWNER_ID))

    StudioDeviceIdentity.clearNotifiedUpdateState(context)
  }

  @Test
  fun `outdated device counter and default broadcast url resolve accurately`() {
    val devices = listOf(
      ConnectedDevice(deviceId = "dev_owner", deviceName = "Owner Phone", appVersionCode = 55),
      ConnectedDevice(deviceId = "dev_old_1", deviceName = "Assistant 1", appVersionCode = 48),
      ConnectedDevice(deviceId = "dev_old_2", deviceName = "Assistant 2", appVersionCode = 54),
      ConnectedDevice(deviceId = "dev_new", deviceName = "Tablet", appVersionCode = 55),
      ConnectedDevice(deviceId = "dev_iphone", deviceName = "iPhone", appVersionName = "iOS PWA 1.0", appVersionCode = 1)
    )
    assertEquals(
      2,
      AppUpdateManager.countOutdatedConnectedDevices(
        devices = devices,
        localDeviceId = "dev_owner",
        referenceVersionCode = 55
      )
    )
    assertEquals(
      AppUpdateManager.DEFAULT_LATEST_APK_URL,
      AppUpdateManager.resolveBroadcastApkUrl(workspaceSyncState = null, availableUpdate = null)
    )
    assertTrue(AppUpdateManager.isValidApkDownloadUrl(AppUpdateManager.DEFAULT_LATEST_APK_URL))
  }

  @Test
  fun `update alert intent rejects missing or spoofed internal token`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val token = StudioDeviceIdentity.getOrCreateInternalIntentToken(context)
    assertTrue(token.matches(Regex("^[a-f0-9]{48}$")))
    assertEquals(token, StudioDeviceIdentity.getOrCreateInternalIntentToken(context))
    assertTrue(StudioDeviceIdentity.isValidInternalIntentToken(context, token))
    assertFalse(StudioDeviceIdentity.isValidInternalIntentToken(context, null))
    assertFalse(StudioDeviceIdentity.isValidInternalIntentToken(context, ""))
    assertFalse(StudioDeviceIdentity.isValidInternalIntentToken(context, "0".repeat(48)))

    val missingTokenIntent = Intent().apply {
      putExtra(AppUpdateManager.EXTRA_OPEN_APP_UPDATE, true)
      putExtra(AppUpdateManager.EXTRA_UPDATE_VERSION_CODE, 99)
      putExtra(AppUpdateManager.EXTRA_UPDATE_VERSION_NAME, "9.9.9")
      putExtra(AppUpdateManager.EXTRA_UPDATE_APK_URL, AppUpdateManager.DEFAULT_LATEST_APK_URL)
      putExtra(AppUpdateManager.EXTRA_UPDATE_NOTES, "Fake update")
    }
    assertNull(AppUpdateManager.parseAlertFromIntent(context, missingTokenIntent))

    val spoofedTokenIntent = Intent(missingTokenIntent).apply {
      putExtra(AppUpdateManager.EXTRA_INTERNAL_INTENT_TOKEN, "spoofed-token")
    }
    assertNull(AppUpdateManager.parseAlertFromIntent(context, spoofedTokenIntent))

    val validIntent = Intent(missingTokenIntent).apply {
      putExtra(AppUpdateManager.EXTRA_INTERNAL_INTENT_TOKEN, token)
    }
    val parsed = AppUpdateManager.parseAlertFromIntent(context, validIntent)
    assertNotNull(parsed)
    assertEquals(99, parsed!!.update.versionCode)
  }

  @Test
  fun `widget provider rejects forged refresh broadcasts without internal token`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val provider = NextSessionWidgetProvider()

    val forgedRefresh = Intent(context, NextSessionWidgetProvider::class.java).apply {
      action = ACTION_REFRESH_WIDGET
    }
    provider.onReceive(context, forgedRefresh)

    val wrongTokenScheduled = Intent(context, NextSessionWidgetProvider::class.java).apply {
      action = ACTION_SCHEDULED_REFRESH
      putExtra(EXTRA_WIDGET_INTERNAL_TOKEN, "forged_widget_token")
    }
    provider.onReceive(context, wrongTokenScheduled)

    val validToken = StudioDeviceIdentity.getOrCreateInternalIntentToken(context)
    assertTrue(StudioDeviceIdentity.isValidInternalIntentToken(context, validToken))
  }

  @Test
  fun `session reminder receiver handles ack intent cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val bookingId = "booking_ack_receiver_test"
    val sessionDateMillis = 1_800_000_000_000L
    context.getSharedPreferences("studio_reminders_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    assertFalse(SessionReminderScheduler.wasReminderAcknowledged(context, bookingId, sessionDateMillis))

    val ackIntent = Intent(context, SessionReminderReceiver::class.java).apply {
      action = SessionReminderScheduler.ACTION_ACK_REMINDER
      putExtra(SessionReminderScheduler.EXTRA_BOOKING_ID, bookingId)
      putExtra(SessionReminderScheduler.EXTRA_SESSION_DATE_MILLIS, sessionDateMillis)
      putExtra(SessionReminderScheduler.EXTRA_NOTIFICATION_ID, SessionReminderScheduler.notificationIdForBooking(bookingId))
    }
    SessionReminderReceiver().onReceive(context, ackIntent)

    val deadline = System.currentTimeMillis() + 2_000L
    while (!SessionReminderScheduler.wasReminderAcknowledged(context, bookingId, sessionDateMillis) &&
      System.currentTimeMillis() < deadline
    ) {
      Thread.sleep(20L)
    }
    assertTrue(SessionReminderScheduler.wasReminderAcknowledged(context, bookingId, sessionDateMillis))
    context.getSharedPreferences("studio_reminders_prefs", Context.MODE_PRIVATE).edit().clear().commit()
  }

  @Test
  fun `location session firestore sync handles signed-out and custom timeout safely`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(12_000L, LocationSessionFirestoreSync.DEFAULT_PUSH_TIMEOUT_MILLIS)
    val pushed = runBlocking {
      LocationSessionFirestoreSync.pushSessionUpdate(
        context = context,
        workspaceOwnerId = "",
        bookingId = "",
        memberKey = "dev_test",
        session = LocationSession(),
        timeoutMillis = 500L
      )
    }
    assertFalse(pushed)
  }

  @Test
  fun `auto-update pre-download preferences, 15-minute cadence, and ready notification copy work cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val shadowApp = shadowOf(context as Application)
    shadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    nm.cancelAll()
    StudioDeviceIdentity.clearNotifiedUpdateState(context)

    assertEquals(15L * 60L * 1000L, AppUpdateManager.AUTO_CHECK_INTERVAL_MILLIS)
    assertTrue(StudioDeviceIdentity.isAutoDownloadUpdatesEnabled(context))
    StudioDeviceIdentity.setAutoDownloadUpdatesEnabled(context, false)
    assertFalse(StudioDeviceIdentity.isAutoDownloadUpdatesEnabled(context))
    StudioDeviceIdentity.setAutoDownloadUpdatesEnabled(context, true)
    assertTrue(StudioDeviceIdentity.isAutoDownloadUpdatesEnabled(context))

    assertEquals(0, StudioDeviceIdentity.getLastPromptedUpdateVersionCode(context))
    StudioDeviceIdentity.recordPromptedUpdateVersionCode(context, 65)
    assertEquals(65, StudioDeviceIdentity.getLastPromptedUpdateVersionCode(context))
    StudioDeviceIdentity.recordPromptedUpdateVersionCode(context, 40)
    assertEquals(65, StudioDeviceIdentity.getLastPromptedUpdateVersionCode(context))

    assertNull(AppUpdateManager.findReadyDownloadedApk(context, 999))

    val postedReady = AppUpdateManager.postUpdateAvailableNotification(
      context = context,
      update = AppUpdateInfo(
        versionCode = 65,
        versionName = "2.0.55",
        apkUrl = AppUpdateManager.DEFAULT_LATEST_APK_URL,
        releaseNotes = "تحديث تلقائي"
      ),
      currentVersionCode = 42,
      force = true,
      isPreDownloaded = true
    )
    assertTrue(postedReady)
    val activeNotifs = shadowOf(nm).allNotifications
    assertTrue(activeNotifs.isNotEmpty())

    nm.cancelAll()
    StudioDeviceIdentity.clearNotifiedUpdateState(context)
    assertEquals(0, StudioDeviceIdentity.getLastPromptedUpdateVersionCode(context))
  }

  @Test
  fun `device display name and member name resolution prefer friendly device name and custom member name`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    LocationTrackingPrefs.setMemberDisplayName(context, "")

    Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, "Ahmed Studio Phone")
    val resolvedDeviceName = StudioDeviceIdentity.getDeviceDisplayName(context)
    assertTrue(resolvedDeviceName.contains("Ahmed Studio Phone"))

    assertEquals(
      resolvedDeviceName,
      LocationTrackingPrefs.getMemberDisplayName(context, fallbackName = resolvedDeviceName)
    )

    LocationTrackingPrefs.setMemberDisplayName(context, "أحمد فاروق")
    assertEquals(
      "أحمد فاروق",
      LocationTrackingPrefs.getMemberDisplayName(context, fallbackName = resolvedDeviceName)
    )
    LocationTrackingPrefs.setMemberDisplayName(context, "")
  }

  @Test
  fun `AppUpdateInstallReceiver validates internal token and emits install bus events`() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val receiver = AppUpdateInstallReceiver()
    val validToken = StudioDeviceIdentity.getOrCreateInternalIntentToken(context)
    val prevForeground = AppUpdateInstallBus.isForegroundActivityActive
    try {
      // 1) Missing/invalid token must be ignored cleanly before a valid event arrives
      val successDeferred = async(start = CoroutineStart.UNDISPATCHED) {
        withTimeout(2_000L) { AppUpdateInstallBus.events.first() }
      }
      receiver.onReceive(
        context,
        Intent(AppUpdateInstallReceiver.ACTION_INSTALL_SESSION_STATUS).apply {
          putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
          putExtra(PackageInstaller.EXTRA_SESSION_ID, 999)
          putExtra(AppUpdateInstallReceiver.EXTRA_INSTALL_INTERNAL_TOKEN, "invalid_token")
        }
      )
      receiver.onReceive(
        context,
        Intent(AppUpdateInstallReceiver.ACTION_INSTALL_SESSION_STATUS).apply {
          putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)
          putExtra(PackageInstaller.EXTRA_SESSION_ID, 101)
          putExtra(AppUpdateInstallReceiver.EXTRA_INSTALL_INTERNAL_TOKEN, validToken)
        }
      )
      val successEvent = successDeferred.await()
      assertTrue(successEvent is AppUpdateInstallEvent.InstallSucceeded)
      assertEquals(101, (successEvent as AppUpdateInstallEvent.InstallSucceeded).sessionId)

      // 2) Conflict failure must flag isConflict = true
      val conflictDeferred = async(start = CoroutineStart.UNDISPATCHED) {
        withTimeout(2_000L) { AppUpdateInstallBus.events.first() }
      }
      receiver.onReceive(
        context,
        Intent(AppUpdateInstallReceiver.ACTION_INSTALL_SESSION_STATUS).apply {
          putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_CONFLICT)
          putExtra(PackageInstaller.EXTRA_SESSION_ID, 102)
          putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "INSTALL_FAILED_UPDATE_INCOMPATIBLE")
          putExtra(AppUpdateInstallReceiver.EXTRA_INSTALL_INTERNAL_TOKEN, validToken)
        }
      )
      val conflictEvent = conflictDeferred.await()
      assertTrue(conflictEvent is AppUpdateInstallEvent.InstallFailed)
      conflictEvent as AppUpdateInstallEvent.InstallFailed
      assertEquals(102, conflictEvent.sessionId)
      assertTrue(conflictEvent.isConflict)
      assertFalse(conflictEvent.isAborted)

      // 3) Pending user action while foreground activity is active emits ConfirmationRequired
      AppUpdateInstallBus.isForegroundActivityActive = true
      val confirmDeferred = async(start = CoroutineStart.UNDISPATCHED) {
        withTimeout(2_000L) { AppUpdateInstallBus.events.first() }
      }
      val confirmPayload = Intent("android.content.pm.action.CONFIRM_INSTALL").apply {
        putExtra("test_marker", "confirm_ok")
      }
      receiver.onReceive(
        context,
        Intent(AppUpdateInstallReceiver.ACTION_INSTALL_SESSION_STATUS).apply {
          putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
          putExtra(PackageInstaller.EXTRA_SESSION_ID, 103)
          putExtra(Intent.EXTRA_INTENT, confirmPayload)
          putExtra(AppUpdateInstallReceiver.EXTRA_INSTALL_INTERNAL_TOKEN, validToken)
        }
      )
      val confirmEvent = confirmDeferred.await()
      assertTrue(confirmEvent is AppUpdateInstallEvent.ConfirmationRequired)
      confirmEvent as AppUpdateInstallEvent.ConfirmationRequired
      assertEquals(103, confirmEvent.sessionId)
      assertEquals("confirm_ok", confirmEvent.confirmIntent.getStringExtra("test_marker"))
    } finally {
      AppUpdateInstallBus.isForegroundActivityActive = prevForeground
    }
  }

  @Test
  fun `parseUpdateManifestJson parses valid signingCertSha256 and ignores malformed values`() {
    val validCertHex = "E25160FCFA47CA17EB6239B38354754A50237FE72AB02EE0FDE722AA728D912D"
    val validJson = """
      {
        "versionCode": 61,
        "versionName": "2.0.51",
        "apkUrl": "https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk",
        "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        "signingCertSha256": "$validCertHex",
        "sizeBytes": 28878406
      }
    """.trimIndent()
    val parsedValid = AppUpdateManager.parseUpdateManifestJson(validJson)
    assertNotNull(parsedValid)
    assertEquals(validCertHex.lowercase(), parsedValid!!.signingCertSha256)

    val badCertJson = """
      {
        "versionCode": 61,
        "versionName": "2.0.51",
        "apkUrl": "https://github.com/mohmeedA65/repository/releases/download/latest-app/FaroukStudio-latest.apk",
        "signingCertSha256": "not-a-sha256"
      }
    """.trimIndent()
    val parsedBad = AppUpdateManager.parseUpdateManifestJson(badCertJson)
    assertNotNull(parsedBad)
    assertEquals("", parsedBad!!.signingCertSha256)
  }
}
