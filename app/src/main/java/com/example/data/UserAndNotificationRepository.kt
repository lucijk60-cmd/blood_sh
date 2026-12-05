package com.example.data

import android.content.Context
import com.example.R
import com.example.model.AdminRoleRecord
import com.example.model.DeviceToken
import com.example.model.NotificationItem
import com.example.model.RequestStatus
import com.example.model.UserProfile
import com.example.model.UserRole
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
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class UserAndNotificationRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  fun currentUserIdOrEmpty(): String = auth.currentUser?.uid.orEmpty()

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("ব্যবহারকারী সাইন-ইন করা নেই। অনুগ্রহ করে গুগল দিয়ে সাইন-ইন করুন।")

  private suspend fun resolveRoleFromClaims(): UserRole {
    val user = auth.currentUser ?: return UserRole.USER
    val claims = runCatching { user.getIdToken(false).await().claims }.getOrNull() ?: return UserRole.USER
    val isSuperClaim = claims["superAdmin"] == true || claims["role"] == UserRole.SUPER_ADMIN.raw
    if (isSuperClaim) return UserRole.SUPER_ADMIN
    return UserRole.safeValueOf(claims["role"] as? String)
  }

  suspend fun ensureUserProfile(): Result<UserProfile> {
    val user = auth.currentUser ?: return Result.failure(IllegalStateException("অ্যাকাউন্ট লগইন করা নেই।"))
    val docPath = "users/${user.uid}"
    return try {
      val docRef = db.collection("users").document(user.uid)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val profile = UserProfile(
          userId = user.uid,
          displayName = user.displayName?.take(100)?.ifBlank { "সদস্য" } ?: "সদস্য",
          email = user.email?.take(200) ?: "${user.uid}@user.local",
        )
        docRef.set(profile.toCreateMap()).await()
        val created = docRef.get().await()
          .toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          ?: profile.copy(id = user.uid)
        Result.success(created)
      } else {
        val existing = snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          ?: UserProfile(id = user.uid, userId = user.uid)
        Result.success(existing)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, docPath)
      Result.failure(e)
    }
  }

  fun observeMyProfile(uid: String): Flow<UserProfile?> = flow {
    if (uid.isBlank()) {
      emit(null)
      return@flow
    }
    val path = "users/$uid"
    emitAll(
      db.collection("users").document(uid)
        .snapshots()
        .map { it.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  suspend fun updateUserProfile(
    displayName: String,
    phone: String,
    district: String,
    upazila: String,
    bloodGroup: String,
    notifyEmergency: Boolean,
    notifyMatchingGroup: Boolean,
  ): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("সাইন-ইন প্রয়োজন।"))
    val docPath = "users/$uid"
    return try {
      val cleanName = displayName.trim()
      require(cleanName.length in 1..100) { "নাম ১ থেকে ১০০ অক্ষরের মধ্যে হতে হবে।" }
      val cleanPhone = BanglaUtils.sanitizePhone(phone)
      if (cleanPhone.isNotEmpty()) {
        require(BanglaUtils.isValidBangladeshPhone(cleanPhone)) { "সঠিক ১১ ডিজিটের মোবাইল নম্বর লিখুন।" }
      }
      val cleanBloodGroup = bloodGroup.trim()
      if (cleanBloodGroup.isNotEmpty()) {
        require(BanglaUtils.isValidBloodGroup(cleanBloodGroup)) { "সঠিক রক্তের গ্রুপ নির্বাচন করুন।" }
      }

      val docRef = db.collection("users").document(uid)
      if (!docRef.get().await().exists()) {
        ensureUserProfile().getOrThrow()
      }

      val updates = buildMap<String, Any> {
        put("displayName", cleanName)
        put("phone", cleanPhone)
        if (district.isNotBlank()) put("district", district.trim().take(60))
        if (upazila.isNotBlank()) put("upazila", upazila.trim().take(60))
        if (cleanBloodGroup.isNotEmpty()) put("bloodGroup", cleanBloodGroup)
        put("notifyEmergency", notifyEmergency)
        put("notifyMatchingGroup", notifyMatchingGroup)
        put("updatedAt", FieldValue.serverTimestamp())
      }
      docRef.update(updates).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  fun observeMyRole(uid: String): Flow<UserRole> = flow {
    if (uid.isBlank()) {
      emit(UserRole.USER)
      return@flow
    }
    val claimsRole = resolveRoleFromClaims()
    emit(claimsRole)
    val path = "adminRoles/$uid"
    emitAll(
      db.collection("adminRoles").document(uid)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            val record = snapshot.toObject(
              AdminRoleRecord::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            UserRole.safeValueOf(record?.role)
          } else {
            resolveRoleFromClaims()
          }
        }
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
          emit(resolveRoleFromClaims())
        }
    )
  }

  fun observeNotifications(uid: String): Flow<List<NotificationItem>> = flow {
    if (uid.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "notifications"
    emitAll(
      db.collection(path)
        .whereEqualTo("userId", uid)
        .limit(100)
        .snapshots()
        .map { snap ->
          snap.toObjects(NotificationItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

  suspend fun markNotificationRead(notificationId: String): Result<Unit> {
    requireUserId()
    val path = "notifications/$notificationId"
    return try {
      require(notificationId.isNotBlank())
      // Zero-trust rule lock: clients can only update readFlag and updatedAt (deliveryStatus is server/admin-controlled)
      db.collection("notifications").document(notificationId)
        .update(
          mapOf(
            "readFlag" to true,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observeMyDeviceToken(uid: String, preferredDocId: String = ""): Flow<DeviceToken?> = flow {
    if (uid.isBlank()) {
      emit(null)
      return@flow
    }
    val path = "deviceTokens"
    emitAll(
      db.collection(path)
        .whereEqualTo("userId", uid)
        .limit(10)
        .snapshots()
        .map { snap ->
          val tokens = snap.toObjects(DeviceToken::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          if (preferredDocId.isNotBlank()) {
            tokens.firstOrNull { it.id == preferredDocId }
              ?: tokens.maxByOrNull { it.updatedAt?.seconds ?: 0L }
          } else {
            tokens.maxByOrNull { it.updatedAt?.seconds ?: 0L }
          }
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
          emit(null)
        }
    )
  }

  suspend fun upsertDeviceToken(
    docId: String,
    fcmToken: String,
    bloodGroup: String?,
    upazila: String?,
    notificationsEnabled: Boolean,
    emergencyAlertsOnly: Boolean,
    notifyMatchingGroup: Boolean = true,
    appVersion: String = "1.0",
  ): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("সাইন-ইন করা নেই।"))
    val safeDocId = docId.ifBlank { "${uid}_android" }.take(128)
    val path = "deviceTokens/$safeDocId"
    return try {
      require(safeDocId.matches(Regex("^[a-zA-Z0-9_-]{1,128}$"))) { "অবৈধ ডিভাইস টোকেন আইডি।" }
      require(fcmToken.length in 10..512) { "অবৈধ FCM টোকেন।" }
      val docRef = db.collection("deviceTokens").document(safeDocId)
      val snap = docRef.get().await()
      val bg = bloodGroup?.trim()?.takeIf { BanglaUtils.isValidBloodGroup(it) }
      val up = upazila?.trim()?.takeIf { it.isNotBlank() }?.take(60)
      val cleanVersion = appVersion.trim().ifBlank { "1.0" }.take(30)

      if (!snap.exists()) {
        val payload = buildMap<String, Any> {
          put("userId", uid)
          put("fcmToken", fcmToken)
          put("platform", "android")
          if (bg != null) put("bloodGroup", bg)
          if (up != null) put("upazila", up)
          put("notificationsEnabled", notificationsEnabled)
          put("emergencyAlertsOnly", emergencyAlertsOnly)
          put("notifyMatchingGroup", notifyMatchingGroup)
          put("appVersion", cleanVersion)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(payload).await()
      } else {
        val updates = buildMap<String, Any> {
          put("fcmToken", fcmToken)
          put("platform", "android")
          if (bg != null) put("bloodGroup", bg)
          if (up != null) put("upazila", up)
          put("notificationsEnabled", notificationsEnabled)
          put("emergencyAlertsOnly", emergencyAlertsOnly)
          put("notifyMatchingGroup", notifyMatchingGroup)
          put("appVersion", cleanVersion)
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.update(updates).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteDeviceTokenDoc(docId: String): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.success(Unit)
    if (docId.isBlank()) return Result.success(Unit)
    return try {
      db.collection("deviceTokens").document(docId).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, "deviceTokens/$docId")
      Result.failure(e)
    }
  }

  suspend fun sendTargetedNotificationAdmin(
    targetUserId: String,
    title: String,
    body: String,
    requestId: String? = null,
    bloodGroup: String? = null,
    hospitalName: String? = null,
    locationText: String? = null,
    urgencyLevel: String? = null,
  ): Result<Unit> {
    val adminUid = requireUserId()
    val docRef = db.collection("notifications").document()
    val path = docRef.path
    return try {
      require(targetUserId.isNotBlank()) { "টার্গেট ব্যবহারকারী উল্লেখ করুন।" }
      require(title.trim().length in 1..140) { "শিরোনাম ১-১৪০ অক্ষরের মধ্যে দিন।" }
      require(body.trim().length in 1..500) { "বার্তা ১-৫০০ অক্ষরের মধ্যে দিন।" }
      val validBg = bloodGroup?.trim()?.takeIf { BanglaUtils.isValidBloodGroup(it) }
      val payload = buildMap<String, Any> {
        put("userId", targetUserId.trim())
        if (!requestId.isNullOrBlank()) put("requestId", requestId.trim().take(128))
        put("title", title.trim())
        put("body", body.trim())
        if (validBg != null) put("bloodGroup", validBg)
        if (!hospitalName.isNullOrBlank()) put("hospitalName", hospitalName.trim().take(120))
        if (!locationText.isNullOrBlank()) put("locationText", locationText.trim().take(150))
        if (!urgencyLevel.isNullOrBlank()) put("urgencyLevel", urgencyLevel)
        put("channel", "FCM")
        put("deliveryStatus", "ATTEMPTED")
        put("readFlag", false)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      docRef.set(payload).await()
      appendAuditLog(
        actorId = adminUid,
        action = "SEND_NOTIFICATION",
        targetCollection = "notifications",
        targetId = docRef.id,
        summary = "Targeted alert queued for user $targetUserId",
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun sendTargetedNotificationBatchAdmin(
    targetUserIds: List<String>,
    title: String,
    body: String,
    requestId: String? = null,
    bloodGroup: String? = null,
  ): Result<Int> {
    val adminUid = requireUserId()
    return try {
      val cleanTargets = targetUserIds.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(50)
      require(cleanTargets.isNotEmpty()) { "কমপক্ষে একজন প্রাপক নির্বাচন করুন।" }
      require(title.trim().length in 1..140) { "শিরোনাম ১-১৪০ অক্ষরের মধ্যে দিন।" }
      require(body.trim().length in 1..500) { "বার্তা ১-৫০০ অক্ষরের মধ্যে দিন।" }
      val validBg = bloodGroup?.trim()?.takeIf { BanglaUtils.isValidBloodGroup(it) }

      var sent = 0
      for (uid in cleanTargets) {
        val docRef = db.collection("notifications").document()
        docRef.set(
          buildMap<String, Any> {
            put("userId", uid)
            if (!requestId.isNullOrBlank()) put("requestId", requestId.trim().take(128))
            put("title", title.trim())
            put("body", body.trim())
            if (validBg != null) put("bloodGroup", validBg)
            put("channel", "FCM")
            put("deliveryStatus", "ATTEMPTED")
            put("readFlag", false)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
          }
        ).await()
        sent++
      }
      appendAuditLog(
        actorId = adminUid,
        action = "SEND_BATCH_NOTIFICATION",
        targetCollection = "notifications",
        targetId = requestId?.ifBlank { "batch" } ?: "batch",
        summary = "Queued targeted alert for $sent donor(s) (${validBg ?: "ALL"})",
      )
      Result.success(sent)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, "notifications")
      Result.failure(e)
    }
  }

  suspend fun deleteMyAccountData(): Result<Unit> {
    val uid = requireUserId()
    return try {
      // 1. Delete all device tokens registered to this account
      val myTokens = runCatching {
        db.collection("deviceTokens").whereEqualTo("userId", uid).get().await()
      }.getOrNull()
      myTokens?.documents?.forEach { tokenDoc ->
        runCatching { tokenDoc.reference.delete().await() }
      }
      runCatching { db.collection("deviceTokens").document("${uid}_android").delete().await() }

      // 2. Cancel active blood requests & strip private contact docs
      val myRequests = runCatching {
        db.collection("bloodRequests").whereEqualTo("userId", uid).get().await()
      }.getOrNull()
      myRequests?.documents?.forEach { reqDoc ->
        val status = reqDoc.getString("status")
        if (status == RequestStatus.URGENT.raw || status == RequestStatus.ACTIVE.raw) {
          runCatching {
            reqDoc.reference.update(
              mapOf(
                "status" to RequestStatus.CANCELLED.raw,
                "sharePhonePublicly" to false,
                "contactPhone" to "",
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).await()
          }
        }
        runCatching { reqDoc.reference.collection("private").document("contact").delete().await() }
      }

      // 3. Delete donor, volunteer, and user profile records
      runCatching { db.collection("donors").document(uid).collection("private").document("contact").delete().await() }
      runCatching { db.collection("donors").document(uid).delete().await() }
      runCatching { db.collection("volunteers").document(uid).delete().await() }
      db.collection("users").document(uid).delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, "users/$uid")
      Result.failure(e)
    }
  }

  suspend fun appendAuditLog(
    actorId: String,
    action: String,
    targetCollection: String,
    targetId: String,
    summary: String,
  ) {
    val logRef = db.collection("auditLogs").document()
    try {
      val email = auth.currentUser?.email?.take(200) ?: actorId
      logRef.set(
        mapOf(
          "actorId" to actorId,
          "actorEmail" to email,
          "action" to action.take(60),
          "targetCollection" to targetCollection.take(60),
          "targetId" to targetId.take(128),
          "summary" to summary.take(300),
          "createdAt" to FieldValue.serverTimestamp(),
        )
      ).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, logRef.path)
    }
  }
}
