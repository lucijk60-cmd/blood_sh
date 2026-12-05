package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AccountStatus(val raw: String) {
  ACTIVE("ACTIVE"),
  SUSPENDED("SUSPENDED");

  companion object {
    fun safeValueOf(raw: String?): AccountStatus =
      entries.firstOrNull { it.raw == raw } ?: ACTIVE
  }
}

enum class PreferredContactMethod(val raw: String, val labelBn: String) {
  IN_APP("IN_APP", "অ্যাপের মাধ্যমে বার্তা"),
  CALL("CALL", "ফোন কল"),
  WHATSAPP("WHATSAPP", "হোয়াটসঅ্যাপ");

  companion object {
    fun safeValueOf(raw: String?): PreferredContactMethod =
      entries.firstOrNull { it.raw == raw } ?: IN_APP
  }
}

enum class UrgencyLevel(val raw: String, val labelBn: String) {
  EMERGENCY("EMERGENCY", "জরুরি (তাৎক্ষণিক)"),
  URGENT("URGENT", "অগ্রাধিকার"),
  NORMAL("NORMAL", "সাধারণ");

  companion object {
    fun safeValueOf(raw: String?): UrgencyLevel =
      entries.firstOrNull { it.raw == raw } ?: URGENT
  }
}

enum class RequestStatus(val raw: String, val labelBn: String) {
  URGENT("URGENT", "জরুরি"),
  ACTIVE("ACTIVE", "সক্রিয়"),
  FULFILLED("FULFILLED", "সম্পন্ন"),
  CANCELLED("CANCELLED", "বাতিল");

  companion object {
    fun safeValueOf(raw: String?): RequestStatus =
      entries.firstOrNull { it.raw == raw } ?: ACTIVE
  }
}

enum class VerificationStatus(val raw: String, val labelBn: String) {
  PENDING("PENDING", "যাচাইয়ের অপেক্ষায়"),
  VERIFIED("VERIFIED", "যাচাইকৃত"),
  REJECTED("REJECTED", "প্রত্যাখ্যাত");

  companion object {
    fun safeValueOf(raw: String?): VerificationStatus =
      entries.firstOrNull { it.raw == raw } ?: PENDING
  }
}

enum class DonorResponseStatus(val raw: String, val labelBn: String) {
  AVAILABLE("AVAILABLE", "রক্তদানে প্রস্তুত"),
  CONTACT_ME("CONTACT_ME", "যোগাযোগ করুন"),
  UNAVAILABLE("UNAVAILABLE", "এখন সম্ভব নয়");

  companion object {
    fun safeValueOf(raw: String?): DonorResponseStatus =
      entries.firstOrNull { it.raw == raw } ?: CONTACT_ME
  }
}

enum class ArticleCategory(val raw: String, val labelBn: String) {
  ANNOUNCEMENT("ANNOUNCEMENT", "ঘোষণা"),
  NEWS("NEWS", "সংবাদ"),
  AWARENESS("AWARENESS", "সচেতনতা"),
  GUIDELINE("GUIDELINE", "রক্তদান নির্দেশিকা");

  companion object {
    fun safeValueOf(raw: String?): ArticleCategory =
      entries.firstOrNull { it.raw == raw } ?: AWARENESS
  }
}

enum class UserRole(val raw: String, val labelBn: String) {
  SUPER_ADMIN("SUPER_ADMIN", "সুপার অ্যাডমিন"),
  ADMIN("ADMIN", "অ্যাডমিন"),
  MODERATOR("MODERATOR", "মডারেটর"),
  VERIFIED_VOLUNTEER("VERIFIED_VOLUNTEER", "যাচাইকৃত স্বেচ্ছাসেবক"),
  USER("USER", "সাধারণ সদস্য");

  fun hasAdminAccess(): Boolean =
    this == SUPER_ADMIN || this == ADMIN || this == MODERATOR

  companion object {
    fun safeValueOf(raw: String?): UserRole =
      entries.firstOrNull { it.raw == raw } ?: USER
  }
}

object StatusLabelsBn {
  fun volunteerStatus(raw: String?): String = when (raw) {
    "APPROVED" -> "অনুমোদিত"
    "REJECTED" -> "বাতিল"
    else -> "পর্যালোচনার অপেক্ষায়"
  }

  fun reportStatus(raw: String?): String = when (raw) {
    "REVIEWED" -> "পর্যালোচিত"
    "RESOLVED" -> "সমাধান হয়েছে"
    else -> "খোলা"
  }

  fun accountStatus(raw: String?): String = when (raw) {
    "SUSPENDED" -> "স্থগিত"
    else -> "সক্রিয়"
  }

  fun notificationDelivery(raw: String?, readFlag: Boolean): String {
    if (readFlag || raw == "READ") return "পঠিত"
    return when (raw) {
      "SENT" -> "প্রেরিত"
      "ATTEMPTED", "SENDING" -> "প্রেরণ চলছে"
      "FAILED" -> "ব্যর্থ"
      else -> "প্রাপ্ত"
    }
  }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String = "",
  val email: String = "",
  val phone: String = "",
  val district: String = "কুমিল্লা (Cumilla)",
  val upazila: String = "বুড়িচং (Burichang)",
  val bloodGroup: String = "",
  val accountStatus: String = AccountStatus.ACTIVE.raw,
  val notifyEmergency: Boolean = true,
  val notifyMatchingGroup: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun toCreateMap(): Map<String, Any> = buildMap {
    put("userId", userId)
    put("displayName", displayName.take(100).ifBlank { "সদস্য" })
    put("email", email.take(200))
    if (phone.isNotBlank()) put("phone", phone.take(20))
    if (district.isNotBlank()) put("district", district.take(60))
    if (upazila.isNotBlank()) put("upazila", upazila.take(60))
    if (bloodGroup.isNotBlank()) put("bloodGroup", bloodGroup)
    put("accountStatus", AccountStatus.ACTIVE.raw)
    put("notifyEmergency", notifyEmergency)
    put("notifyMatchingGroup", notifyMatchingGroup)
    put("createdAt", FieldValue.serverTimestamp())
    put("updatedAt", FieldValue.serverTimestamp())
  }
}

@Keep
@IgnoreExtraProperties
data class DonorProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val fullName: String = "",
  val bloodGroup: String = "O+",
  val district: String = "কুমিল্লা (Cumilla)",
  val upazila: String = "বুড়িচং (Burichang)",
  val specificLocation: String = "",
  val available: Boolean = true,
  val preferredContactMethod: String = PreferredContactMethod.IN_APP.raw,
  val consentPublicListing: Boolean = true,
  val showPhonePublicly: Boolean = false,
  val verifiedDonor: Boolean = false,
  val totalDonations: Long = 0L,
  val lastDonationDateText: String = "",
  val lastDonationAtMillis: Long = 0L,
  val publicPhone: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PrivateContact(
  @DocumentId val id: String = "",
  val userId: String = "",
  val phoneNumber: String = "",
  val medicalNotes: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BloodRequest(
  @DocumentId val id: String = "",
  val userId: String = "",
  val patientName: String = "",
  val bloodGroup: String = "O+",
  val unitsRequired: Long = 1L,
  val hospitalName: String = "",
  val district: String = "কুমিল্লা (Cumilla)",
  val upazila: String = "বুড়িচং (Burichang)",
  val locationDetail: String = "",
  val requiredDateTimeText: String = "",
  val requiredAtMillis: Long = 0L,
  val sharePhonePublicly: Boolean = false,
  val contactPhone: String = "",
  val urgencyLevel: String = UrgencyLevel.URGENT.raw,
  val medicalNotes: String = "",
  val status: String = RequestStatus.ACTIVE.raw,
  val verificationStatus: String = VerificationStatus.PENDING.raw,
  val verifiedBy: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DonorResponse(
  @DocumentId val id: String = "",
  val requestId: String = "",
  val requestOwnerId: String = "",
  val donorUserId: String = "",
  val donorName: String = "",
  val bloodGroup: String = "O+",
  val responseStatus: String = DonorResponseStatus.AVAILABLE.raw,
  val note: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class NotificationItem(
  @DocumentId val id: String = "",
  val userId: String = "",
  val requestId: String = "",
  val title: String = "",
  val body: String = "",
  val bloodGroup: String = "",
  val hospitalName: String = "",
  val locationText: String = "",
  val urgencyLevel: String = "",
  val channel: String = "IN_APP",
  val deliveryStatus: String = "SENT",
  val targetedDeviceCount: Long = 0L,
  val successCount: Long = 0L,
  val failureCount: Long = 0L,
  val partialFailure: Boolean = false,
  val readFlag: Boolean = false,
  val errorMessage: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class DeviceToken(
  @DocumentId val id: String = "",
  val userId: String = "",
  val fcmToken: String = "",
  val platform: String = "android",
  val bloodGroup: String = "",
  val upazila: String = "",
  val notificationsEnabled: Boolean = true,
  val emergencyAlertsOnly: Boolean = false,
  val notifyMatchingGroup: Boolean = true,
  val appVersion: String = "1.0",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Article(
  @DocumentId val id: String = "",
  val authorId: String = "",
  val title: String = "",
  val summary: String = "",
  val body: String = "",
  val category: String = ArticleCategory.AWARENESS.raw,
  val medicallyReviewed: Boolean = false,
  val reviewerName: String = "",
  val published: Boolean = true,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Banner(
  @DocumentId val id: String = "",
  val uploadedBy: String = "",
  val title: String = "",
  val subtitle: String = "",
  val imageUrl: String = "",
  val active: Boolean = true,
  val priority: Long = 1L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VolunteerApplication(
  @DocumentId val id: String = "",
  val userId: String = "",
  val fullName: String = "",
  val phone: String = "",
  val upazila: String = "বুড়িচং (Burichang)",
  val skills: String = "",
  val motivation: String = "",
  val approvalStatus: String = "PENDING",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AdminRoleRecord(
  @DocumentId val id: String = "",
  val userId: String = "",
  val email: String = "",
  val role: String = UserRole.USER.raw,
  val assignedBy: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AbuseReport(
  @DocumentId val id: String = "",
  val reporterId: String = "",
  val targetType: String = "REQUEST",
  val targetId: String = "",
  val reason: String = "",
  val details: String = "",
  val reportStatus: String = "OPEN",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
  @DocumentId val id: String = "",
  val actorId: String = "",
  val actorEmail: String = "",
  val action: String = "",
  val targetCollection: String = "",
  val targetId: String = "",
  val summary: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OrganizationInfo(
  @DocumentId val id: String = "",
  val helplinePhone: String = "",
  val contactEmail: String = "",
  val officeAddress: String = "বুড়িচং ও ব্রাহ্মণপাড়া, কুমিল্লা",
  val noticeText: String = "জরুরি রক্ত সংগ্রহ, স্বেচ্ছাসেবক সমন্বয় এবং অসচ্ছল রোগীদের সহায়তায় কমিউনিটি নেটওয়ার্ক।",
  val updatedBy: String = "",
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

