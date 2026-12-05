package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.fcm.BloodConnectMessagingService

object IntentUtils {
  private const val TAG = "IntentUtils"
  private const val EXTRA_DEEP_LINK_CONSUMED = "extra_deep_link_consumed"
  private val validIdRegex = Regex("^[a-zA-Z0-9_-]{1,128}$")

  fun extractDeepLinkRequestId(intent: Intent?): String? {
    if (intent == null) return null
    val rawExtra = intent.getStringExtra(BloodConnectMessagingService.EXTRA_REQUEST_ID)
      ?.trim()
      ?.takeIf { validIdRegex.matches(it) }
    if (rawExtra != null) return rawExtra

    // FCM background/killed notification tray delivers data keys directly as intent extras
    val fcmDataExtra = intent.getStringExtra("requestId")
      ?.trim()
      ?.takeIf { validIdRegex.matches(it) }
    if (fcmDataExtra != null) return fcmDataExtra

    val data = intent.data
    if (data?.scheme == "bloodconnect" && data.host == "request") {
      val segments = data.pathSegments
      if (segments != null && segments.size == 1) {
        return segments[0]?.trim()?.takeIf { validIdRegex.matches(it) }
      }
    }
    return null
  }

  fun extractUnconsumedDeepLinkRequestId(intent: Intent?): String? {
    if (intent == null) return null
    if (intent.getBooleanExtra(EXTRA_DEEP_LINK_CONSUMED, false)) return null
    return extractDeepLinkRequestId(intent)
  }

  fun markDeepLinkConsumed(intent: Intent?) {
    if (intent == null) return
    intent.putExtra(EXTRA_DEEP_LINK_CONSUMED, true)
    intent.removeExtra(BloodConnectMessagingService.EXTRA_REQUEST_ID)
    intent.removeExtra("requestId")
  }

  fun safeDial(context: Context, phone: String, onError: (String) -> Unit = {}) {
    val clean = BanglaUtils.sanitizePhone(phone)
    if (clean.isBlank()) {
      onError("সঠিক ফোন নম্বর পাওয়া যায়নি।")
      return
    }
    launchSafe(
      context = context,
      intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")),
      fallbackMessage = "এই ডিভাইসে ফোন কল করার অ্যাপ পাওয়া যায়নি।",
      onError = onError,
    )
  }

  fun safeSendEmail(context: Context, email: String, onError: (String) -> Unit = {}) {
    val clean = email.trim()
    if (clean.isBlank()) {
      onError("ইমেইল ঠিকানা পাওয়া যায়নি।")
      return
    }
    launchSafe(
      context = context,
      intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$clean")),
      fallbackMessage = "এই ডিভাইসে ইমেইল পাঠানোর অ্যাপ পাওয়া যায়নি।",
      onError = onError,
    )
  }

  fun safeOpenWhatsApp(context: Context, phone: String, onError: (String) -> Unit = {}) {
    val digits = BanglaUtils.sanitizePhone(phone).removePrefix("+")
    if (digits.length < 8) {
      onError("সঠিক WhatsApp নম্বর পাওয়া যায়নি।")
      return
    }
    val waPhone = if (digits.startsWith("88")) digits else "88$digits"
    launchSafe(
      context = context,
      intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$waPhone")),
      fallbackMessage = "WhatsApp বা ব্রাউজার খোলা যায়নি।",
      onError = onError,
    )
  }

  fun safeShareText(
    context: Context,
    subject: String,
    text: String,
    chooserTitle: String,
    mimeType: String = "text/plain",
    onError: (String) -> Unit = {},
  ) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = mimeType
      putExtra(Intent.EXTRA_SUBJECT, subject)
      putExtra(Intent.EXTRA_TEXT, text)
    }
    launchSafe(
      context = context,
      intent = Intent.createChooser(shareIntent, chooserTitle),
      fallbackMessage = "তথ্য শেয়ার করার জন্য কোনো অ্যাপ পাওয়া যায়নি।",
      onError = onError,
    )
  }

  private fun launchSafe(
    context: Context,
    intent: Intent,
    fallbackMessage: String,
    onError: (String) -> Unit,
  ) {
    try {
      context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
      Log.w(TAG, "No activity found for intent: ${intent.action}", e)
      onError(fallbackMessage)
    } catch (e: Exception) {
      Log.w(TAG, "Failed to launch intent: ${e.message}", e)
      onError(fallbackMessage)
    }
  }
}
