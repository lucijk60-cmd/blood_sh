package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AbuseReport
import com.example.model.AccountStatus
import com.example.model.AdminRoleRecord
import com.example.model.Article
import com.example.model.ArticleCategory
import com.example.model.AuditLog
import com.example.model.Banner
import com.example.model.DonorProfile
import com.example.model.OrganizationInfo
import com.example.model.PreferredContactMethod
import com.example.model.PrivateContact
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VolunteerApplication
import com.example.util.BanglaUtils
import com.example.util.OperationType
import com.example.util.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class DonorAndCommunityRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("অনুগ্রহ করে গুগল দিয়ে সাইন-ইন করুন।")

  fun observeConsentedDonors(): Flow<List<DonorProfile>> = flow {
    val uid = auth.currentUser?.uid ?: return@flow
    val path = "donors"
    emitAll(
      db.collection(path)
        .whereEqualTo("consentPublicListing", true)
        .limit(150)
        .snapshots()
        .map { snap ->
          snap.toObjects(DonorProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeMyDonorProfile(uid: String): Flow<DonorProfile?> = flow {
    if (uid.isBlank()) {
      emit(null)
      return@flow
    }
    val path = "donors/$uid"
    emitAll(
      db.collection("donors").document(uid)
        .snapshots()
        .map { it.toObject(DonorProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid &&
            firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
          ) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          emit(null)
        }
    )
  }

  suspend fun getMyPrivateDonorPhone(uid: String): String? {
    val path = "donors/$uid/private/contact"
    return try {
      val snap = db.collection("donors").document(uid).collection("private").document("contact").get().await()
      snap.toObject(PrivateContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.phoneNumber
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (auth.currentUser?.uid == uid) {
        handleFirestoreError(e, OperationType.GET, path)
      }
      null
    }
  }

  suspend fun saveDonorProfile(
    fullName: String,
    bloodGroup: String,
    phoneNumber: String,
    district: String,
    upazila: String,
    specificLocation: String,
    lastDonationDateText: String,
    lastDonationAtMillis: Long,
    available: Boolean,
    preferredContactMethod: PreferredContactMethod,
    consentPublicListing: Boolean,
    showPhonePublicly: Boolean,
    totalDonationsInput: String,
  ): Result<Unit> {
    val uid = try {
      requireUserId()
    } catch (e: Exception) {
      return Result.failure(e)
    }
    val docRef = db.collection("donors").document(uid)
    val path = docRef.path
    return try {
      val cleanName = fullName.trim()
      val cleanBloodGroup = bloodGroup.trim().uppercase()
      val cleanPhone = BanglaUtils.sanitizePhone(phoneNumber)
      val cleanLocation = specificLocation.trim()
      val cleanTotal = BanglaUtils.normalizeDigitsToEnglish(totalDonationsInput).trim().toLongOrNull() ?: 0L

      require(cleanName.length in 2..100) { "পূর্ণ নাম কমপক্ষে ২ অক্ষরের হতে হবে।" }
      require(BanglaUtils.isValidBloodGroup(cleanBloodGroup)) { "সঠিক রক্তের গ্রুপ নির্বাচন করুন।" }
      require(BanglaUtils.isValidBangladeshPhone(cleanPhone)) { "সঠিক ১১ ডিজিটের মোবাইল নম্বর দিন।" }
      require(cleanLocation.length in 2..150) { "এলাকা বা গ্রাম/সড়কের বিবরণ লিখুন।" }
      require(cleanTotal in 0L..500L) { "মোট রক্তদানের সংখ্যা ০ থেকে ৫০০ এর মধ্যে হতে হবে।" }
      require(lastDonationAtMillis <= System.currentTimeMillis() + 86_400_000L) { "সর্বশেষ রক্তদানের তারিখ ভবিষ্যতের হতে পারে না।" }

      val snap = docRef.get().await()
      val batch = db.batch()
      if (!snap.exists()) {
        val payload = buildMap<String, Any> {
          put("userId", uid)
          put("fullName", cleanName)
          put("bloodGroup", cleanBloodGroup)
          put("district", district.trim().take(60))
          put("upazila", upazila.trim().take(60))
          put("specificLocation", cleanLocation)
          put("available", available)
          put("preferredContactMethod", preferredContactMethod.raw)
          put("consentPublicListing", consentPublicListing)
          put("showPhonePublicly", showPhonePublicly)
          put("verifiedDonor", false)
          put("totalDonations", cleanTotal)
          if (lastDonationDateText.trim().isNotEmpty()) {
            put("lastDonationDateText", lastDonationDateText.trim().take(40))
          }
          if (lastDonationAtMillis > 0L) {
            put("lastDonationAtMillis", lastDonationAtMillis)
          }
          if (showPhonePublicly) {
            put("publicPhone", cleanPhone)
          }
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        batch.set(docRef, payload)
      } else {
        val updates = buildMap<String, Any> {
          put("fullName", cleanName)
          put("bloodGroup", cleanBloodGroup)
          put("district", district.trim().take(60))
          put("upazila", upazila.trim().take(60))
          put("specificLocation", cleanLocation)
          put("available", available)
          put("preferredContactMethod", preferredContactMethod.raw)
          put("consentPublicListing", consentPublicListing)
          put("showPhonePublicly", showPhonePublicly)
          put("totalDonations", cleanTotal)
          put("lastDonationDateText", lastDonationDateText.trim().take(40))
          if (lastDonationAtMillis >= 0L) {
            put("lastDonationAtMillis", lastDonationAtMillis)
          }
          put("publicPhone", if (showPhonePublicly) cleanPhone else "")
          put("updatedAt", FieldValue.serverTimestamp())
        }
        batch.update(docRef, updates)
      }

      // Always store the real phone atomically in owner/admin-only private subcollection
      batch.set(
        docRef.collection("private").document("contact"),
        mapOf(
          "userId" to uid,
          "phoneNumber" to cleanPhone,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.commit().await()

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun toggleDonorAvailability(available: Boolean): Result<Unit> {
    val uid = requireUserId()
    val path = "donors/$uid"
    return try {
      db.collection("donors").document(uid)
        .update(mapOf("available" to available, "updatedAt" to FieldValue.serverTimestamp()))
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun verifyDonorAdmin(donorId: String, verified: Boolean): Result<Unit> {
    val adminUid = requireUserId()
    val path = "donors/$donorId"
    return try {
      db.collection("donors").document(donorId)
        .update(mapOf("verifiedDonor" to verified, "updatedAt" to FieldValue.serverTimestamp()))
        .await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to if (verified) "VERIFY_DONOR" else "UNVERIFY_DONOR",
            "targetCollection" to "donors",
            "targetId" to donorId,
            "summary" to "Donor verification=$verified",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observePublishedArticles(): Flow<List<Article>> = flow {
    val uid = auth.currentUser?.uid ?: return@flow
    val path = "articles"
    emitAll(
      db.collection(path)
        .whereEqualTo("published", true)
        .limit(40)
        .snapshots()
        .map { snap ->
          snap.toObjects(Article::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  fun observeActiveBanners(): Flow<List<Banner>> = flow {
    val uid = auth.currentUser?.uid ?: return@flow
    val path = "banners"
    emitAll(
      db.collection(path)
        .whereEqualTo("active", true)
        .limit(10)
        .snapshots()
        .map { snap ->
          snap.toObjects(Banner::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.priority }
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          emit(emptyList())
        }
    )
  }

  suspend fun createArticleAdmin(
    title: String,
    summary: String,
    body: String,
    category: ArticleCategory,
    medicallyReviewed: Boolean,
    reviewerName: String,
  ): Result<Unit> {
    val adminUid = requireUserId()
    val docRef = db.collection("articles").document()
    val path = docRef.path
    return try {
      require(title.trim().length in 3..160) { "শিরোনাম ৩-১৬০ অক্ষরের মধ্যে দিন।" }
      require(summary.trim().length in 5..320) { "সংক্ষিপ্ত বিবরণ ৫-৩২০ অক্ষরের মধ্যে দিন।" }
      require(body.trim().length in 10..5000) { "মূল বিষয়বস্তু কমপক্ষে ১০ অক্ষরের দিন।" }
      val payload = buildMap<String, Any> {
        put("authorId", adminUid)
        put("title", title.trim())
        put("summary", summary.trim())
        put("body", body.trim())
        put("category", category.raw)
        put("medicallyReviewed", medicallyReviewed)
        if (reviewerName.trim().isNotEmpty()) put("reviewerName", reviewerName.trim().take(100))
        put("published", true)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      docRef.set(payload).await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "CREATE_ARTICLE",
            "targetCollection" to "articles",
            "targetId" to docRef.id,
            "summary" to title.trim().take(100),
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun createBannerAdmin(title: String, subtitle: String, imageUrl: String): Result<Unit> {
    val adminUid = requireUserId()
    val docRef = db.collection("banners").document()
    val path = docRef.path
    return try {
      require(title.trim().length in 2..120) { "ব্যানার শিরোনাম ২-১২০ অক্ষরের দিন।" }
      require(subtitle.trim().length in 2..240) { "ব্যানার সাবটাইটেল ২-২৪০ অক্ষরের দিন।" }
      require(BanglaUtils.isValidHttpsUrl(imageUrl)) { "শুধুমাত্র নিরাপদ https:// ইমেজ URL দিন।" }
      docRef.set(
        mapOf(
          "uploadedBy" to adminUid,
          "title" to title.trim(),
          "subtitle" to subtitle.trim(),
          "imageUrl" to imageUrl.trim(),
          "active" to true,
          "priority" to 10L,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteArticleAdmin(articleId: String): Result<Unit> {
    val adminUid = requireUserId()
    val path = "articles/$articleId"
    return try {
      db.collection("articles").document(articleId).delete().await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "DELETE_ARTICLE",
            "targetCollection" to "articles",
            "targetId" to articleId,
            "summary" to "Deleted article $articleId",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteBannerAdmin(bannerId: String): Result<Unit> {
    val adminUid = requireUserId()
    val path = "banners/$bannerId"
    return try {
      db.collection("banners").document(bannerId).delete().await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "DELETE_BANNER",
            "targetCollection" to "banners",
            "targetId" to bannerId,
            "summary" to "Deleted banner $bannerId",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeOrganizationInfo(): Flow<OrganizationInfo> = flow {
    val uid = auth.currentUser?.uid ?: return@flow
    emitAll(
      db.collection("organizationInfo").document("main")
        .snapshots()
        .map { snap ->
          snap.toObject(OrganizationInfo::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?: OrganizationInfo(id = "main")
        }
        .catch { error ->
          if (error is CancellationException &&
            generateSequence<Throwable>(error) { it.cause }.none { it is FirebaseFirestoreException }
          ) throw error
          if (auth.currentUser?.uid == uid) {
            emit(OrganizationInfo(id = "main"))
          }
        }
    )
  }

  suspend fun saveOrganizationInfoAdmin(
    helplinePhone: String,
    contactEmail: String,
    officeAddress: String,
    noticeText: String,
  ): Result<Unit> {
    val adminUid = requireUserId()
    val path = "organizationInfo/main"
    return try {
      val cleanPhone = BanglaUtils.sanitizePhone(helplinePhone).take(30)
      val cleanEmail = contactEmail.trim().take(160)
      val cleanAddress = officeAddress.trim().take(200)
      val cleanNotice = noticeText.trim().take(400)
      require(cleanAddress.length >= 2) { "সংগঠনের ঠিকানা কমপক্ষে ২ অক্ষরের দিন।" }
      require(cleanNotice.length >= 2) { "সংক্ষিপ্ত পরিচিতি লিখুন।" }
      db.collection("organizationInfo").document("main").set(
        mapOf(
          "helplinePhone" to cleanPhone,
          "contactEmail" to cleanEmail,
          "officeAddress" to cleanAddress,
          "noticeText" to cleanNotice,
          "updatedBy" to adminUid,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "UPDATE_ORG_INFO",
            "targetCollection" to "organizationInfo",
            "targetId" to "main",
            "summary" to "Updated organization helpline & address",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeMyVolunteerApplication(uid: String): Flow<VolunteerApplication?> = flow {
    if (uid.isBlank()) {
      emit(null)
      return@flow
    }
    val path = "volunteers/$uid"
    emitAll(
      db.collection("volunteers").document(uid)
        .snapshots()
        .map { it.toObject(VolunteerApplication::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid &&
            firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
          ) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          emit(null)
        }
    )
  }

  suspend fun submitVolunteerApplication(
    fullName: String,
    phone: String,
    upazila: String,
    skills: String,
    motivation: String,
  ): Result<Unit> {
    val uid = requireUserId()
    val docRef = db.collection("volunteers").document(uid)
    val path = docRef.path
    return try {
      val cleanPhone = BanglaUtils.sanitizePhone(phone)
      require(fullName.trim().length in 2..100) { "পূর্ণ নাম লিখুন।" }
      require(BanglaUtils.isValidBangladeshPhone(cleanPhone)) { "সঠিক মোবাইল নম্বর দিন।" }
      require(skills.trim().length in 2..200) { "আপনার দক্ষতা বা অভিজ্ঞতা লিখুন।" }
      require(motivation.trim().length in 5..400) { "স্বেচ্ছাসেবক হওয়ার আগ্রহ সম্পর্কে লিখুন।" }
      docRef.set(
        mapOf(
          "userId" to uid,
          "fullName" to fullName.trim(),
          "phone" to cleanPhone,
          "upazila" to upazila.trim().take(60),
          "skills" to skills.trim(),
          "motivation" to motivation.trim(),
          "approvalStatus" to "PENDING",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun submitAbuseReport(
    targetType: String,
    targetId: String,
    reason: String,
    details: String,
  ): Result<Unit> {
    val uid = requireUserId()
    val docRef = db.collection("reports").document()
    val path = docRef.path
    return try {
      require(targetId.isNotBlank())
      require(reason.trim().length in 3..120) { "রিপোর্টের কারণ লিখুন।" }
      require(details.trim().length in 3..500) { "বিস্তারিত বিবরণ লিখুন।" }
      docRef.set(
        mapOf(
          "reporterId" to uid,
          "targetType" to targetType,
          "targetId" to targetId.take(128),
          "reason" to reason.trim(),
          "details" to details.trim(),
          "reportStatus" to "OPEN",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  // --- Admin Streams (gracefully degrade on non-super-admin list scope) ---

  fun observeAllUsersAdmin(): Flow<List<UserProfile>> = flow {
    emitAll(
      db.collection("users").limit(100).snapshots()
        .map { it.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          if (error is CancellationException &&
            generateSequence<Throwable>(error) { it.cause }.none { it is FirebaseFirestoreException }
          ) throw error
          emit(emptyList())
        }
    )
  }

  fun observeAllReportsAdmin(): Flow<List<AbuseReport>> = flow {
    emitAll(
      db.collection("reports").limit(60).snapshots()
        .map { it.toObjects(AbuseReport::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          if (error is CancellationException &&
            generateSequence<Throwable>(error) { it.cause }.none { it is FirebaseFirestoreException }
          ) throw error
          emit(emptyList())
        }
    )
  }

  fun observeAllVolunteersAdmin(): Flow<List<VolunteerApplication>> = flow {
    emitAll(
      db.collection("volunteers").limit(60).snapshots()
        .map { it.toObjects(VolunteerApplication::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          if (error is CancellationException &&
            generateSequence<Throwable>(error) { it.cause }.none { it is FirebaseFirestoreException }
          ) throw error
          emit(emptyList())
        }
    )
  }

  fun observeAuditLogsAdmin(): Flow<List<AuditLog>> = flow {
    emitAll(
      db.collection("auditLogs").orderBy("createdAt", Query.Direction.DESCENDING).limit(80).snapshots()
        .map { it.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          if (error is CancellationException &&
            generateSequence<Throwable>(error) { it.cause }.none { it is FirebaseFirestoreException }
          ) throw error
          emit(emptyList())
        }
    )
  }

  fun observeAdminRolesAdmin(): Flow<List<AdminRoleRecord>> = flow {
    emitAll(
      db.collection("adminRoles").limit(50).snapshots()
        .map { it.toObjects(AdminRoleRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          if (error is CancellationException &&
            generateSequence<Throwable>(error) { it.cause }.none { it is FirebaseFirestoreException }
          ) throw error
          emit(emptyList())
        }
    )
  }

  suspend fun setUserSuspensionAdmin(targetUid: String, suspend: Boolean): Result<Unit> {
    val adminUid = requireUserId()
    val path = "users/$targetUid"
    return try {
      val newStatus = if (suspend) AccountStatus.SUSPENDED.raw else AccountStatus.ACTIVE.raw
      db.collection("users").document(targetUid)
        .update(mapOf("accountStatus" to newStatus, "updatedAt" to FieldValue.serverTimestamp()))
        .await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to if (suspend) "SUSPEND_USER" else "ACTIVATE_USER",
            "targetCollection" to "users",
            "targetId" to targetUid,
            "summary" to "Set accountStatus=$newStatus",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun assignRoleAdmin(targetUid: String, email: String, role: UserRole): Result<Unit> {
    val adminUid = requireUserId()
    val docRef = db.collection("adminRoles").document(targetUid)
    val path = docRef.path
    return try {
      require(targetUid.isNotBlank() && email.isNotBlank()) { "ইউজার আইডি ও ইমেইল দিন।" }
      val snap = docRef.get().await()
      if (!snap.exists()) {
        docRef.set(
          mapOf(
            "userId" to targetUid.trim(),
            "email" to email.trim(),
            "role" to role.raw,
            "assignedBy" to adminUid,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      } else {
        docRef.update(
          mapOf(
            "email" to email.trim(),
            "role" to role.raw,
            "assignedBy" to adminUid,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "ASSIGN_ROLE",
            "targetCollection" to "adminRoles",
            "targetId" to targetUid,
            "summary" to "Assigned ${role.raw} to $email",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun updateReportStatusAdmin(reportId: String, status: String): Result<Unit> {
    val adminUid = requireUserId()
    val path = "reports/$reportId"
    return try {
      db.collection("reports").document(reportId)
        .update(mapOf("reportStatus" to status, "updatedAt" to FieldValue.serverTimestamp()))
        .await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "UPDATE_REPORT",
            "targetCollection" to "reports",
            "targetId" to reportId,
            "summary" to "Report status=$status",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateVolunteerApprovalAdmin(volunteerId: String, status: String): Result<Unit> {
    val adminUid = requireUserId()
    val path = "volunteers/$volunteerId"
    return try {
      db.collection("volunteers").document(volunteerId)
        .update(mapOf("approvalStatus" to status, "updatedAt" to FieldValue.serverTimestamp()))
        .await()
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "UPDATE_VOLUNTEER",
            "targetCollection" to "volunteers",
            "targetId" to volunteerId,
            "summary" to "Volunteer approval=$status",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }
}
