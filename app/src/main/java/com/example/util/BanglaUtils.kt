package com.example.util

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class BloodGroup(val label: String) {
  A_POS("A+"),
  A_NEG("A-"),
  B_POS("B+"),
  B_NEG("B-"),
  AB_POS("AB+"),
  AB_NEG("AB-"),
  O_POS("O+"),
  O_NEG("O-");

  companion object {
    fun fromLabel(raw: String): BloodGroup =
      entries.firstOrNull { it.label.equals(raw.trim(), ignoreCase = true) } ?: O_POS

    val allLabels: List<String> = entries.map { it.label }
  }
}

object BangladeshLocations {
  val districts = listOf(
    "কুমিল্লা (Cumilla)",
    "ঢাকা (Dhaka)",
    "চট্টগ্রাম (Chattogram)",
    "ব্রাহ্মণবাড়িয়া (Brahmanbaria)",
    "চাঁদপুর (Chandpur)",
    "নোয়াখালী (Noakhali)"
  )

  val cumillaUpazilas = listOf(
    "বুড়িচং (Burichang)",
    "ব্রাহ্মণপাড়া (Brahmanpara)",
    "কুমিল্লা আদর্শ সদর",
    "কুমিল্লা সদর দক্ষিণ",
    "দেবিদ্বার (Debidwar)",
    "চান্দিনা (Chandina)",
    "মুরাদনগর (Muradnagar)",
    "দাউদকান্দি (Daudkandi)",
    "চৌদ্দগ্রাম (Chauddagram)",
    "লাকসাম (Laksam)"
  )

  val commonHospitals = listOf(
    "বুড়িচং উপজেলা স্বাস্থ্য কমপ্লেক্স",
    "ব্রাহ্মণপাড়া উপজেলা স্বাস্থ্য কমপ্লেক্স",
    "কুমিল্লা মেডিকেল কলেজ হাসপাতাল",
    "কুমিল্লা সদর হাসপাতাল",
    "ময়নামতি মেডিকেল কলেজ হাসপাতাল",
    "ইস্টার্ন মেডিকেল কলেজ হাসপাতাল"
  )
}

object BanglaUtils {
  private val banglaDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
  private const val EXPIRY_GRACE_MS = 72L * 60L * 60L * 1000L

  fun normalizeDigitsToEnglish(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input) {
      val idx = banglaDigits.indexOf(ch)
      if (idx >= 0) sb.append(('0'.code + idx).toChar()) else sb.append(ch)
    }
    return sb.toString()
  }

  fun toBanglaDigits(input: String): String {
    val sb = StringBuilder(input.length)
    for (ch in input) {
      if (ch in '0'..'9') sb.append(banglaDigits[ch - '0']) else sb.append(ch)
    }
    return sb.toString()
  }

  fun toBanglaDigits(number: Long): String = toBanglaDigits(number.toString())

  fun toBanglaDigits(number: Int): String = toBanglaDigits(number.toString())

  fun parsePositiveInt(input: String): Int? {
    val normalized = normalizeDigitsToEnglish(input).trim()
    return normalized.toIntOrNull()?.takeIf { it > 0 }
  }

  fun sanitizePhone(input: String): String {
    return normalizeDigitsToEnglish(input)
      .replace(" ", "")
      .replace("-", "")
      .replace("(", "")
      .replace(")", "")
      .trim()
  }

  fun isValidBangladeshPhone(input: String): Boolean {
    val clean = sanitizePhone(input)
    return clean.matches(Regex("^(\\+?88)?01[3-9]\\d{8}$"))
  }

  fun isValidBloodGroup(input: String): Boolean =
    BloodGroup.allLabels.any { it.equals(input.trim(), ignoreCase = true) }

  fun isValidHttpsUrl(input: String): Boolean {
    val clean = input.trim()
    return clean.startsWith("https://", ignoreCase = true) && clean.length in 8..500 && !clean.contains(" ")
  }

  fun maskPhone(phone: String): String {
    if (phone.length < 6) return "সংরক্ষিত"
    return "${phone.take(3)}•••••${phone.takeLast(3)}"
  }

  fun formatTimestampBn(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "নির্ধারিত নয়"
    val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
    return toBanglaDigits(fmt.format(date))
  }

  fun resolveRequiredAtMillis(
    presetOrText: String,
    pickedDateMillis: Long?,
    nowMs: Long = System.currentTimeMillis(),
  ): Long {
    if (pickedDateMillis != null && pickedDateMillis > 0L) {
      // End of selected calendar day (23:59:59 from midnight UTC)
      return pickedDateMillis + (23L * 3600_000L + 59L * 60_000L)
    }
    return when (presetOrText.trim()) {
      "এখনই জরুরি প্রয়োজন" -> nowMs + 6L * 3600_000L
      "আজকের মধ্যে" -> nowMs + 12L * 3600_000L
      "আগামীকাল সকাল" -> nowMs + 24L * 3600_000L
      else -> nowMs + 24L * 3600_000L
    }
  }

  fun isExpiredRequest(
    requiredAtMillis: Long,
    status: String,
    nowMs: Long = System.currentTimeMillis(),
  ): Boolean {
    if (status == "FULFILLED" || status == "CANCELLED") return false
    if (requiredAtMillis <= 0L) return false
    return nowMs - requiredAtMillis > EXPIRY_GRACE_MS
  }

  /**
   * Standard blood-group search helper (strictly filtering by compatible donor groups).
   * Final compatibility must always be confirmed by qualified medical personnel via cross-matching.
   */
  fun compatibleDonorGroupsForSearch(requestedGroup: String): List<String> {
    val normalized = requestedGroup.trim().uppercase()
    return when (normalized) {
      "A+" -> listOf("A+", "A-", "O+", "O-")
      "A-" -> listOf("A-", "O-")
      "B+" -> listOf("B+", "B-", "O+", "O-")
      "B-" -> listOf("B-", "O-")
      "AB+" -> listOf("AB+", "AB-", "A+", "A-", "B+", "B-", "O+", "O-")
      "AB-" -> listOf("AB-", "A-", "B-", "O-")
      "O+" -> listOf("O+", "O-")
      "O-" -> listOf("O-")
      else -> listOf(normalized)
    }
  }

  /**
   * Standard 90-day / 120-day spacing check helper (informational only; medical screening required).
   */
  fun daysSinceLastDonation(lastDonationAtMillis: Long?): Long? {
    if (lastDonationAtMillis == null || lastDonationAtMillis <= 0L) return null
    val diff = System.currentTimeMillis() - lastDonationAtMillis
    return (diff / (1000L * 60L * 60L * 24L)).coerceAtLeast(0L)
  }
}
