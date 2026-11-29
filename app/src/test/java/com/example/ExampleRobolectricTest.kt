package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.notifications.SessionReminderWorker
import com.example.receipt.ReceiptGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
}
