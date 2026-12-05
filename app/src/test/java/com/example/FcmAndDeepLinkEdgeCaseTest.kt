package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.fcm.BloodConnectMessagingService
import com.example.fcm.FcmTokenManager
import com.example.util.IntentUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FcmAndDeepLinkEdgeCaseTest {

  private val context: Context
    get() = ApplicationProvider.getApplicationContext()

  @Before
  fun setUp() {
    context.getSharedPreferences("bloodconnect_fcm_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    context.getSharedPreferences("bloodconnect_fcm_dedup", Context.MODE_PRIVATE).edit().clear().commit()
  }

  @Test
  fun accountSwitchIsolatesAndClearsCachedFcmPreferences() {
    FcmTokenManager.saveLocalPreferences(
      context = context,
      ownerUid = "user_alpha",
      bloodGroup = "AB-",
      upazila = "Burichang",
      notificationsEnabled = false,
      emergencyAlertsOnly = true,
      notifyMatchingGroup = false,
    )

    val alphaPrefs = FcmTokenManager.readLocalPreferences(context, expectedUid = "user_alpha")
    assertEquals("AB-", alphaPrefs.bloodGroup)
    assertFalse(alphaPrefs.notificationsEnabled)
    assertTrue(alphaPrefs.emergencyAlertsOnly)

    // Switching to another account on the same device must discard Alpha's preferences
    val betaPrefs = FcmTokenManager.readLocalPreferences(context, expectedUid = "user_beta")
    assertNull(betaPrefs.bloodGroup)
    assertNull(betaPrefs.upazila)
    assertTrue(betaPrefs.notificationsEnabled)
    assertFalse(betaPrefs.emergencyAlertsOnly)
    assertTrue(betaPrefs.notifyMatchingGroup)
  }

  @Test
  fun pendingOfflineTokenSyncFlagTracksDirtyStatePerOwner() {
    FcmTokenManager.saveLocalPreferences(
      context = context,
      ownerUid = "user_1",
      bloodGroup = "O+",
      upazila = "Brahmanpara",
      notificationsEnabled = true,
      emergencyAlertsOnly = false,
      notifyMatchingGroup = true,
    )
    assertFalse(FcmTokenManager.hasPendingSync(context, "user_1"))

    FcmTokenManager.markPendingSyncDirty(context, true)
    assertTrue(FcmTokenManager.hasPendingSync(context, "user_1"))
    assertFalse(FcmTokenManager.hasPendingSync(context, "user_2"))

    FcmTokenManager.clearLocalUserPreferences(context)
    assertFalse(FcmTokenManager.hasPendingSync(context, "user_1"))
  }

  @Test
  fun multiDeviceInstallIdsRemainDistinctWhenPreferencesReset() {
    val deviceA = FcmTokenManager.buildTokenDocId(context, "shared_user")
    context.getSharedPreferences("bloodconnect_fcm_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    val deviceB = FcmTokenManager.buildTokenDocId(context, "shared_user")

    assertNotEquals(deviceA, deviceB)
    assertTrue(deviceA.startsWith("shared_user_"))
    assertTrue(deviceB.startsWith("shared_user_"))
  }

  @Test
  fun dedupSuppressesIdenticalBurstsPreservesUpdatesExpiresAfterWindowAndBoundsSize() {
    val t0 = 1_750_000_000_000L

    // First delivery shown
    assertFalse(
      BloodConnectMessagingService.isDuplicateRecentAlert(
        context = context,
        requestId = "req_100",
        title = "জরুরি O+ রক্তের প্রয়োজন!",
        body = "Cumilla Medical • 1 ব্যাগ",
        nowMs = t0,
      )
    )
    // Identical burst within 60s suppressed
    assertTrue(
      BloodConnectMessagingService.isDuplicateRecentAlert(
        context = context,
        requestId = "req_100",
        title = "জরুরি O+ রক্তের প্রয়োজন!",
        body = "Cumilla Medical • 1 ব্যাগ",
        nowMs = t0 + 15_000L,
      )
    )
    // Distinct urgency/status update for same requestId within 60s is NOT suppressed
    assertFalse(
      BloodConnectMessagingService.isDuplicateRecentAlert(
        context = context,
        requestId = "req_100",
        title = "আপডেট: ২ ব্যাগ O+ প্রয়োজন",
        body = "Cumilla Medical • 2 ব্যাগ",
        nowMs = t0 + 20_000L,
      )
    )
    // Identical burst after 60s window expires is allowed again
    assertFalse(
      BloodConnectMessagingService.isDuplicateRecentAlert(
        context = context,
        requestId = "req_100",
        title = "জরুরি O+ রক্তের প্রয়োজন!",
        body = "Cumilla Medical • 1 ব্যাগ",
        nowMs = t0 + 61_000L,
      )
    )

    // Bounded storage check: insert 80 distinct alerts within window -> max 50 stored
    for (i in 1..80) {
      BloodConnectMessagingService.isDuplicateRecentAlert(
        context = context,
        requestId = "req_bulk_$i",
        title = "Title $i",
        body = "Body $i",
        nowMs = t0 + 62_000L + i,
      )
    }
    val dedupSize = context.getSharedPreferences("bloodconnect_fcm_dedup", Context.MODE_PRIVATE).all.size
    assertTrue("Expected dedup cache <= 50 entries, actual=$dedupSize", dedupSize <= 50)
  }

  @Test
  fun notificationIdsAvoidCollisionsForBlankRequestIdsAndZeroHashes() {
    val reqIdA = BloodConnectMessagingService.computeNotificationId("req_1", "Title", "Body")
    val reqIdB = BloodConnectMessagingService.computeNotificationId("req_2", "Title", "Body")
    assertNotEquals(reqIdA, reqIdB)
    assertTrue(reqIdA > 0)

    val blank1 = BloodConnectMessagingService.computeNotificationId("", "Alert", "Body")
    val blank2 = BloodConnectMessagingService.computeNotificationId("", "Alert", "Body")
    assertNotEquals(blank1, blank2)
    assertTrue(blank1 > 0 && blank2 > 0)
  }

  @Test
  fun deepLinkConsumptionPreventsReplayAcrossActivityRecreation() {
    val fcmIntent = Intent().apply {
      putExtra("requestId", "req_cold_777")
    }
    assertEquals("req_cold_777", IntentUtils.extractUnconsumedDeepLinkRequestId(fcmIntent))

    IntentUtils.markDeepLinkConsumed(fcmIntent)
    assertNull(IntentUtils.extractUnconsumedDeepLinkRequestId(fcmIntent))

    val freshNewIntent = Intent().apply {
      putExtra(BloodConnectMessagingService.EXTRA_REQUEST_ID, "req_fg_888")
    }
    assertEquals("req_fg_888", IntentUtils.extractUnconsumedDeepLinkRequestId(freshNewIntent))
  }
}
