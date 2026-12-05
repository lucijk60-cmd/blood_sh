package com.example.fcm

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.UserAndNotificationRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

class BloodConnectMessagingService : FirebaseMessagingService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onNewToken(token: String) {
    super.onNewToken(token)
    Log.i(TAG, "FCM token refreshed")
    FcmTokenManager.cachePendingToken(applicationContext, token)
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
    if (user != null) {
      val repo = UserAndNotificationRepository(applicationContext)
      val savedPrefs = FcmTokenManager.readLocalPreferences(applicationContext, expectedUid = user.uid)
      val docId = FcmTokenManager.buildTokenDocId(applicationContext, user.uid)
      serviceScope.launch {
        val result = repo.upsertDeviceToken(
          docId = docId,
          fcmToken = token,
          bloodGroup = savedPrefs.bloodGroup,
          upazila = savedPrefs.upazila,
          notificationsEnabled = savedPrefs.notificationsEnabled,
          emergencyAlertsOnly = savedPrefs.emergencyAlertsOnly,
          notifyMatchingGroup = savedPrefs.notifyMatchingGroup,
          appVersion = BuildConfig.VERSION_NAME,
        )
        FcmTokenManager.markPendingSyncDirty(applicationContext, result.isFailure)
      }
    }
  }

  override fun onMessageReceived(remoteMessage: RemoteMessage) {
    super.onMessageReceived(remoteMessage)
    val data = remoteMessage.data
    val requestId = data["requestId"]?.trim()?.takeIf { VALID_REQUEST_ID_REGEX.matches(it) }.orEmpty()
    val bloodGroup = data["bloodGroup"]?.trim().orEmpty()
    val hospitalName = data["hospitalName"]?.trim().orEmpty()
    val locationText = data["locationText"]?.trim().orEmpty()
    val urgency = data["urgencyLevel"]?.trim().orEmpty()

    val title = remoteMessage.notification?.title
      ?: data["title"]
      ?: if (bloodGroup.isNotBlank()) "জরুরি $bloodGroup রক্তের প্রয়োজন!" else "রক্তদানের জরুরি অনুরোধ"

    val body = remoteMessage.notification?.body
      ?: data["body"]
      ?: listOfNotNull(
        hospitalName.takeIf { it.isNotBlank() },
        locationText.takeIf { it.isNotBlank() },
        urgency.takeIf { it.isNotBlank() },
      ).joinToString(" • ").ifBlank { "বিস্তারিত দেখতে ট্যাপ করুন।" }

    // Deduplicate identical alert bursts within 60 seconds while preserving updated alerts and bounding storage
    if (requestId.isNotBlank() && isDuplicateRecentAlert(applicationContext, requestId, title, body)) {
      Log.d(TAG, "Skipped duplicate notification delivery")
      return
    }

    showNotification(
      title = title,
      body = body,
      requestId = requestId,
      isEmergency = urgency.equals("EMERGENCY", ignoreCase = true) || urgency.equals("URGENT", ignoreCase = true),
    )
  }

  private fun showNotification(
    title: String,
    body: String,
    requestId: String,
    isEmergency: Boolean,
  ) {
    ensureNotificationChannels(applicationContext)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted = ContextCompat.checkSelfPermission(
        applicationContext,
        Manifest.permission.POST_NOTIFICATIONS,
      ) == PackageManager.PERMISSION_GRANTED
      if (!granted) {
        Log.w(TAG, "POST_NOTIFICATIONS permission not granted; skipping system tray notification.")
        return
      }
    }

    val intent = Intent(applicationContext, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
      if (requestId.isNotBlank()) {
        putExtra(EXTRA_REQUEST_ID, requestId)
      }
    }

    val notifId = computeNotificationId(requestId, title, body)
    val pendingIntent = PendingIntent.getActivity(
      applicationContext,
      notifId,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val channelId = if (isEmergency) CHANNEL_EMERGENCY else CHANNEL_GENERAL
    val notification = NotificationCompat.Builder(applicationContext, channelId)
      .setSmallIcon(R.drawable.ic_notification)
      .setColor(ContextCompat.getColor(applicationContext, R.color.blood_crimson))
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(if (isEmergency) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .build()

    try {
      NotificationManagerCompat.from(applicationContext).notify(notifId, notification)
    } catch (se: SecurityException) {
      Log.w(TAG, "Missing notification permission at notify time (${se.javaClass.simpleName})")
    }
  }

  companion object {
    private const val TAG = "BloodConnectFCM"
    const val EXTRA_REQUEST_ID = "extra_request_id"
    const val CHANNEL_EMERGENCY = "blood_emergency_channel"
    const val CHANNEL_GENERAL = "blood_general_channel"
    private const val PREFS_NAME = "bloodconnect_fcm_dedup"
    private const val DEDUP_WINDOW_MS = 60_000L
    private const val MAX_DEDUP_ENTRIES = 50
    private val VALID_REQUEST_ID_REGEX = Regex("^[a-zA-Z0-9_-]{1,128}$")
    private val nextFallbackNotifId = AtomicInteger(10_000)

    fun ensureNotificationChannels(context: Context) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val emergencyChannel = NotificationChannel(
          CHANNEL_EMERGENCY,
          "জরুরি রক্তের অনুরোধ (Emergency Blood Alerts)",
          NotificationManager.IMPORTANCE_HIGH,
        ).apply {
          description = "জরুরি ও যাচাইকৃত রক্তের অনুরোধের তাৎক্ষণিক বিজ্ঞপ্তি"
          enableVibration(true)
        }
        val generalChannel = NotificationChannel(
          CHANNEL_GENERAL,
          "সাধারণ আপডেট ও ঘোষণা (General Updates)",
          NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
          description = "সংগঠনের ঘোষণা এবং দাতা প্রতিক্রিয়া"
        }
        manager.createNotificationChannel(emergencyChannel)
        manager.createNotificationChannel(generalChannel)
      }
    }

    internal fun computeNotificationId(requestId: String, title: String, body: String): Int {
      if (requestId.isNotBlank()) {
        val positive = requestId.hashCode() and 0x7FFFFFFF
        return if (positive == 0) 1 else positive
      }
      val seed = nextFallbackNotifId.incrementAndGet()
      val mixed = ("$seed:$title:$body").hashCode() and 0x7FFFFFFF
      return if (mixed == 0) seed else mixed
    }

    internal fun isDuplicateRecentAlert(
      context: Context,
      requestId: String,
      title: String = "",
      body: String = "",
      nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
      val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val contentFingerprint = "${title.trim()}\n${body.trim()}".hashCode().toUInt().toString(16)
      val key = "seen_${requestId}_$contentFingerprint"

      val allEntries = prefs.all
      val lastSeen = (allEntries[key] as? Long) ?: 0L
      if (lastSeen > 0L && (nowMs - lastSeen) in 0 until DEDUP_WINDOW_MS) {
        return true
      }

      val editor = prefs.edit()
      val activeEntries = mutableListOf<Pair<String, Long>>()
      for ((entryKey, rawVal) in allEntries) {
        val ts = rawVal as? Long
        if (ts == null || (nowMs - ts) >= DEDUP_WINDOW_MS || nowMs < ts) {
          editor.remove(entryKey)
        } else if (entryKey != key) {
          activeEntries.add(entryKey to ts)
        }
      }
      if (activeEntries.size >= MAX_DEDUP_ENTRIES) {
        val excess = activeEntries.size - MAX_DEDUP_ENTRIES + 1
        activeEntries.sortedBy { it.second }.take(excess).forEach { (oldKey, _) ->
          editor.remove(oldKey)
        }
      }
      editor.putLong(key, nowMs).apply()
      return false
    }
  }
}
