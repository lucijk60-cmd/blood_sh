package com.example.fcm

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.data.UserAndNotificationRepository
import com.example.util.BanglaUtils
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class LocalFcmPreferences(
  val ownerUid: String = "",
  val bloodGroup: String?,
  val upazila: String?,
  val notificationsEnabled: Boolean,
  val emergencyAlertsOnly: Boolean,
  val notifyMatchingGroup: Boolean,
)

object FcmTokenManager {
  private const val TAG = "FcmTokenManager"
  private const val PREFS_NAME = "bloodconnect_fcm_prefs"
  private const val KEY_PENDING_TOKEN = "pending_fcm_token"
  private const val KEY_PENDING_SYNC_DIRTY = "pending_token_sync_dirty"
  private const val KEY_DEVICE_ID = "install_device_id"
  private const val KEY_OWNER_UID = "pref_owner_uid"
  private const val KEY_BLOOD_GROUP = "pref_blood_group"
  private const val KEY_UPAZILA = "pref_upazila"
  private const val KEY_NOTIF_ENABLED = "pref_notif_enabled"
  private const val KEY_EMERGENCY_ONLY = "pref_emergency_only"
  private const val KEY_MATCHING_GROUP = "pref_matching_group"
  private const val KEY_LEGACY_TOPICS_CLEANED = "legacy_topics_cleaned_v2"

  private val LEGACY_FCM_TOPICS: List<String> = listOf(
    "emergency_blood",
    "blood_A_pos",
    "blood_A_neg",
    "blood_B_pos",
    "blood_B_neg",
    "blood_AB_pos",
    "blood_AB_neg",
    "blood_O_pos",
    "blood_O_neg",
  )

  fun getOrCreateDeviceId(context: Context): String {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val existing = prefs.getString(KEY_DEVICE_ID, null)?.trim()
    if (!existing.isNullOrBlank() && existing.matches(Regex("^[a-zA-Z0-9_-]{8,32}$"))) {
      return existing
    }
    val generated = UUID.randomUUID().toString().replace("-", "").take(16)
    prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
    return generated
  }

  fun buildTokenDocId(context: Context, uid: String): String {
    val cleanUid = uid.replace(Regex("[^a-zA-Z0-9_-]"), "").take(80)
    val deviceId = getOrCreateDeviceId(context)
    return "${cleanUid}_${deviceId}".take(128)
  }

  fun cachePendingToken(context: Context, token: String) {
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_PENDING_TOKEN, token)
      .apply()
  }

  fun readPendingToken(context: Context): String? {
    return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getString(KEY_PENDING_TOKEN, null)
      ?.trim()
      ?.takeIf { it.length >= 10 }
  }

  fun markPendingSyncDirty(context: Context, dirty: Boolean) {
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_PENDING_SYNC_DIRTY, dirty)
      .apply()
  }

  fun hasPendingSync(context: Context, currentUid: String = ""): Boolean {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (!prefs.getBoolean(KEY_PENDING_SYNC_DIRTY, false)) return false
    val owner = prefs.getString(KEY_OWNER_UID, "").orEmpty()
    return currentUid.isBlank() || owner.isBlank() || owner == currentUid
  }

  fun saveLocalPreferences(
    context: Context,
    ownerUid: String = "",
    bloodGroup: String?,
    upazila: String?,
    notificationsEnabled: Boolean,
    emergencyAlertsOnly: Boolean,
    notifyMatchingGroup: Boolean,
  ) {
    val validBg = bloodGroup?.trim()?.takeIf { BanglaUtils.isValidBloodGroup(it) }
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_OWNER_UID, ownerUid.trim())
      .putString(KEY_BLOOD_GROUP, validBg)
      .putString(KEY_UPAZILA, upazila?.trim()?.take(60))
      .putBoolean(KEY_NOTIF_ENABLED, notificationsEnabled)
      .putBoolean(KEY_EMERGENCY_ONLY, emergencyAlertsOnly)
      .putBoolean(KEY_MATCHING_GROUP, notifyMatchingGroup)
      .apply()
  }

  fun readLocalPreferences(context: Context, expectedUid: String = ""): LocalFcmPreferences {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val storedOwner = prefs.getString(KEY_OWNER_UID, "").orEmpty()
    if (expectedUid.isNotBlank() && storedOwner.isNotBlank() && storedOwner != expectedUid) {
      // Account switched: clear previous user's preference cache so settings never leak across accounts.
      clearLocalUserPreferences(context)
      return LocalFcmPreferences(
        ownerUid = expectedUid,
        bloodGroup = null,
        upazila = null,
        notificationsEnabled = true,
        emergencyAlertsOnly = false,
        notifyMatchingGroup = true,
      )
    }
    return LocalFcmPreferences(
      ownerUid = storedOwner,
      bloodGroup = prefs.getString(KEY_BLOOD_GROUP, null)?.takeIf { BanglaUtils.isValidBloodGroup(it) },
      upazila = prefs.getString(KEY_UPAZILA, null)?.takeIf { it.isNotBlank() },
      notificationsEnabled = prefs.getBoolean(KEY_NOTIF_ENABLED, true),
      emergencyAlertsOnly = prefs.getBoolean(KEY_EMERGENCY_ONLY, false),
      notifyMatchingGroup = prefs.getBoolean(KEY_MATCHING_GROUP, true),
    )
  }

  fun clearLocalUserPreferences(context: Context) {
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .remove(KEY_OWNER_UID)
      .remove(KEY_BLOOD_GROUP)
      .remove(KEY_UPAZILA)
      .remove(KEY_NOTIF_ENABLED)
      .remove(KEY_EMERGENCY_ONLY)
      .remove(KEY_MATCHING_GROUP)
      .remove(KEY_PENDING_TOKEN)
      .putBoolean(KEY_PENDING_SYNC_DIRTY, false)
      .apply()
  }

  private suspend fun unsubscribeAllLegacyTopics(appCtx: Context, force: Boolean = false) {
    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (!force && prefs.getBoolean(KEY_LEGACY_TOPICS_CLEANED, false)) return
    val messaging = runCatching { FirebaseMessaging.getInstance() }.getOrNull() ?: return
    var allSucceeded = true
    for (topic in LEGACY_FCM_TOPICS) {
      val ok = runCatching { messaging.unsubscribeFromTopic(topic).await() }.isSuccess
      if (!ok) allSucceeded = false
    }
    if (allSucceeded) {
      prefs.edit().putBoolean(KEY_LEGACY_TOPICS_CLEANED, true).apply()
    }
  }

  suspend fun syncTokenToFirestore(
    context: Context,
    repository: UserAndNotificationRepository,
    bloodGroup: String?,
    upazila: String?,
    notificationsEnabled: Boolean,
    emergencyAlertsOnly: Boolean,
    notifyMatchingGroup: Boolean = true,
  ): Result<String> {
    val appCtx = context.applicationContext
    val uid = repository.currentUserIdOrEmpty()
    if (uid.isBlank()) {
      return Result.failure(IllegalStateException("ব্যবহারকারী সাইন-ইন করা নেই।"))
    }
    saveLocalPreferences(
      context = appCtx,
      ownerUid = uid,
      bloodGroup = bloodGroup,
      upazila = upazila,
      notificationsEnabled = notificationsEnabled,
      emergencyAlertsOnly = emergencyAlertsOnly,
      notifyMatchingGroup = notifyMatchingGroup,
    )
    return try {
      BloodConnectMessagingService.ensureNotificationChannels(appCtx)
      // Personalized blood alerts use server-side deviceTokens targeting exclusively;
      // clean up any legacy public blood-group topic subscriptions.
      unsubscribeAllLegacyTopics(appCtx, force = !notificationsEnabled)

      val fetchedToken = runCatching { FirebaseMessaging.getInstance().token.await() }
        .getOrNull()
        ?.trim()
        ?.takeIf { it.length >= 10 }
      val token = fetchedToken ?: readPendingToken(appCtx)
        ?: throw IllegalStateException("FCM টোকেন পাওয়া যায়নি।")
      if (fetchedToken != null) {
        cachePendingToken(appCtx, fetchedToken)
      }

      val docId = buildTokenDocId(appCtx, uid)
      val saveResult = repository.upsertDeviceToken(
        docId = docId,
        fcmToken = token,
        bloodGroup = bloodGroup,
        upazila = upazila,
        notificationsEnabled = notificationsEnabled,
        emergencyAlertsOnly = emergencyAlertsOnly,
        notifyMatchingGroup = notifyMatchingGroup,
        appVersion = BuildConfig.VERSION_NAME,
      )

      if (saveResult.isSuccess) {
        markPendingSyncDirty(appCtx, false)
        Result.success(token)
      } else {
        markPendingSyncDirty(appCtx, true)
        Result.failure(saveResult.exceptionOrNull() ?: IllegalStateException("টোকেন সংরক্ষণ ব্যর্থ হয়েছে।"))
      }
    } catch (e: Exception) {
      markPendingSyncDirty(appCtx, true)
      Log.w(TAG, "FCM token registration failed (${e.javaClass.simpleName})")
      Result.failure(e)
    }
  }

  suspend fun unregisterOnSignOut(
    context: Context,
    repository: UserAndNotificationRepository,
  ) {
    val appCtx = context.applicationContext
    val uid = repository.currentUserIdOrEmpty()
    if (uid.isNotBlank()) {
      val docId = buildTokenDocId(appCtx, uid)
      runCatching { repository.deleteDeviceTokenDoc(docId) }
    }
    unsubscribeAllLegacyTopics(appCtx, force = true)
    clearLocalUserPreferences(appCtx)
  }
}
