package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.example.fcm.BloodConnectMessagingService
import com.example.fcm.FcmTokenManager
import com.example.util.IntentUtils
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BloodConnectRobolectricTest {

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  @Test
  fun extractsDeepLinkRequestIdFromNotificationExtrasAndUri() {
    val foregroundIntent = Intent().apply {
      putExtra(BloodConnectMessagingService.EXTRA_REQUEST_ID, "req_fg_123")
    }
    assertEquals("req_fg_123", IntentUtils.extractDeepLinkRequestId(foregroundIntent))

    val fcmTrayIntent = Intent().apply {
      putExtra("requestId", "req_bg_456")
    }
    assertEquals("req_bg_456", IntentUtils.extractDeepLinkRequestId(fcmTrayIntent))

    val uriIntent = Intent(Intent.ACTION_VIEW, Uri.parse("bloodconnect://request/req_uri_789"))
    assertEquals("req_uri_789", IntentUtils.extractDeepLinkRequestId(uriIntent))

    val maliciousIntent = Intent().apply {
      putExtra("requestId", "../etc/passwd")
    }
    assertNull(IntentUtils.extractDeepLinkRequestId(maliciousIntent))
  }

  @Test
  fun persistsLocalFcmPreferencesAndGeneratesStablePerInstallTokenDocId() {
    val id1 = FcmTokenManager.getOrCreateDeviceId(context)
    val id2 = FcmTokenManager.getOrCreateDeviceId(context)
    assertEquals(id1, id2)
    assertTrue(id1.length in 8..32)

    val docId = FcmTokenManager.buildTokenDocId(context, "user_uid_abc")
    assertEquals("user_uid_abc_$id1", docId)

    FcmTokenManager.saveLocalPreferences(
      context = context,
      bloodGroup = "AB-",
      upazila = "ব্রাহ্মণপাড়া (Brahmanpara)",
      notificationsEnabled = true,
      emergencyAlertsOnly = true,
      notifyMatchingGroup = false,
    )
    val prefs = FcmTokenManager.readLocalPreferences(context)
    assertEquals("AB-", prefs.bloodGroup)
    assertEquals("ব্রাহ্মণপাড়া (Brahmanpara)", prefs.upazila)
    assertTrue(prefs.notificationsEnabled)
    assertTrue(prefs.emergencyAlertsOnly)
    assertEquals(false, prefs.notifyMatchingGroup)
  }

  @Test
  fun notificationIconDrawableExistsAndChannelsRegisterCleanly() {
    val icon = ContextCompat.getDrawable(context, R.drawable.ic_notification)
    assertNotNull(icon)

    BloodConnectMessagingService.ensureNotificationChannels(context)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
      assertNotNull(manager.getNotificationChannel(BloodConnectMessagingService.CHANNEL_EMERGENCY))
      assertNotNull(manager.getNotificationChannel(BloodConnectMessagingService.CHANNEL_GENERAL))
    }
  }

  @Test
  fun handleFirestoreErrorWorksSafelyWithoutInitializedFirebaseApp() {
    val json = handleFirestoreError(
      exception = IllegalStateException("Missing or insufficient permissions"),
      operationType = OperationType.GET,
      path = "bloodRequests/req_test",
    )
    val parsed = org.json.JSONObject(json)
    assertEquals("Missing or insufficient permissions", parsed.getString("error"))
    assertEquals("get", parsed.getString("operationType"))
    assertEquals("bloodRequests/req_test", parsed.getString("path"))
  }
}
