package com.example.data

import android.content.Context
import com.example.R
import com.example.model.BloodRequest
import com.example.model.DonorResponse
import com.example.model.DonorResponseStatus
import com.example.model.PrivateContact
import com.example.model.RequestStatus
import com.example.model.UrgencyLevel
import com.example.model.VerificationStatus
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

class BloodRequestRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private val validIdRegex = Regex("^[a-zA-Z0-9_-]{1,128}$")

  fun allocateRequestId(): String = db.collection("bloodRequests").document().id

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("অনুরোধ করতে অনুগ্রহ করে গুগল দিয়ে সাইন-ইন করুন।")

  fun observeFeedRequests(): Flow<List<BloodRequest>> = flow {
    val uid = auth.currentUser?.uid ?: return@flow
    val path = "bloodRequests"
    emitAll(
      db.collection(path)
        .whereEqualTo("verificationStatus", VerificationStatus.VERIFIED.raw)
        .whereIn("status", listOf("URGENT", "ACTIVE", "FULFILLED"))
        .limit(100)
        .snapshots()
        .map { snap ->
          snap.toObjects(BloodRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedWith(
              compareBy<BloodRequest> {
                when (it.status) {
                  RequestStatus.URGENT.raw -> 0
                  RequestStatus.ACTIVE.raw -> 1
                  else -> 2
                }
              }.thenByDescending { it.createdAt?.seconds ?: 0L }
            )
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

  fun observeAllRequestsAdmin(): Flow<List<BloodRequest>> = flow {
    val uid = auth.currentUser?.uid ?: return@flow
    val path = "bloodRequests"
    emitAll(
      db.collection(path)
        .whereIn("status", listOf("URGENT", "ACTIVE", "FULFILLED", "CANCELLED"))
        .limit(150)
        .snapshots()
        .map { snap ->
          snap.toObjects(BloodRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

  fun observeMyRequests(uid: String): Flow<List<BloodRequest>> = flow {
    if (uid.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "bloodRequests"
    emitAll(
      db.collection(path)
        .whereEqualTo("userId", uid)
        .snapshots()
        .map { snap ->
          snap.toObjects(BloodRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

  fun observeRequestById(requestId: String): Flow<BloodRequest?> = flow {
    if (!validIdRegex.matches(requestId)) {
      emit(null)
      return@flow
    }
    val uid = auth.currentUser?.uid ?: return@flow
    val path = "bloodRequests/$requestId"
    emitAll(
      db.collection("bloodRequests").document(requestId)
        .snapshots()
        .map { snap ->
          if (!snap.exists()) null
          else snap.toObject(BloodRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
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

  suspend fun getPrivateRequestDetails(requestId: String): PrivateContact? {
    if (!validIdRegex.matches(requestId)) return null
    val uid = auth.currentUser?.uid ?: return null
    val path = "bloodRequests/$requestId/private/contact"
    return try {
      val snap = db.collection("bloodRequests").document(requestId)
        .collection("private").document("contact").get().await()
      snap.toObject(PrivateContact::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (auth.currentUser?.uid == uid) {
        handleFirestoreError(e, OperationType.GET, path)
      }
      null
    }
  }

  suspend fun getPrivateRequestContact(requestId: String): String? =
    getPrivateRequestDetails(requestId)?.phoneNumber

  fun observeResponsesForMyRequest(requestId: String, ownerUid: String): Flow<List<DonorResponse>> = flow {
    if (requestId.isBlank() || ownerUid.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "donorResponses"
    emitAll(
      db.collection(path)
        .whereEqualTo("requestId", requestId)
        .whereEqualTo("requestOwnerId", ownerUid)
        .snapshots()
        .map { snap ->
          snap.toObjects(DonorResponse::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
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

  fun observeMyResponseForRequest(requestId: String, donorUid: String): Flow<DonorResponse?> = flow {
    if (requestId.isBlank() || donorUid.isBlank()) {
      emit(null)
      return@flow
    }
    val docId = "${requestId}_${donorUid}"
    val path = "donorResponses/$docId"
    emitAll(
      db.collection("donorResponses").document(docId)
        .snapshots()
        .map { snap ->
          if (!snap.exists()) null
          else snap.toObject(DonorResponse::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
        .catch { error ->
          val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == donorUid &&
            firestoreError?.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
          ) {
            handleFirestoreError(exceptionToLog, OperationType.GET, path)
          }
          emit(null)
        }
    )
  }

  suspend fun createBloodRequest(
    patientName: String,
    bloodGroup: String,
    unitsInput: String,
    hospitalName: String,
    district: String,
    upazila: String,
    locationDetail: String,
    requiredDateTimeText: String,
    requiredAtMillis: Long,
    contactPhone: String,
    sharePhonePublicly: Boolean,
    urgencyLevel: UrgencyLevel,
    medicalNotes: String,
    draftRequestId: String? = null,
  ): Result<String> {
    val uid = try {
      requireUserId()
    } catch (e: Exception) {
      return Result.failure(e)
    }
    val cleanDraftId = draftRequestId?.trim()?.takeIf { validIdRegex.matches(it) }
    val docRef = if (cleanDraftId != null) {
      db.collection("bloodRequests").document(cleanDraftId)
    } else {
      db.collection("bloodRequests").document()
    }
    val path = docRef.path
    return try {
      val cleanPatient = patientName.trim()
      val cleanBloodGroup = bloodGroup.trim().uppercase()
      val cleanHospital = hospitalName.trim()
      val cleanLocation = locationDetail.trim()
      val cleanDateTime = requiredDateTimeText.trim()
      val cleanNotes = medicalNotes.trim().take(400)
      val cleanPhone = BanglaUtils.sanitizePhone(contactPhone)
      val units = BanglaUtils.parsePositiveInt(unitsInput)
        ?: return Result.failure(IllegalArgumentException("ব্যাগের সংখ্যা ১ থেকে ১০ এর মধ্যে হতে হবে।"))

      val cleanDistrict = district.trim()
      val cleanUpazila = upazila.trim()
      require(cleanPatient.length in 2..100) { "রোগীর নাম কমপক্ষে ২ অক্ষরের হতে হবে।" }
      require(BanglaUtils.isValidBloodGroup(cleanBloodGroup)) { "সঠিক রক্তের গ্রুপ নির্বাচন করুন।" }
      require(units in 1..10) { "রক্তের পরিমাণ ১ থেকে ১০ ব্যাগের মধ্যে দিন।" }
      require(cleanHospital.length in 2..120) { "হাসপাতালের নাম সঠিকভাবে লিখুন।" }
      require(cleanDistrict.length in 2..60) { "জেলার নাম কমপক্ষে ২ অক্ষরের হতে হবে।" }
      require(cleanUpazila.length in 2..60) { "উপজেলা সঠিকভাবে নির্বাচন করুন।" }
      require(cleanLocation.length in 2..150) { "সুনির্দিষ্ট ঠিকানা বা ওয়ার্ড লিখুন।" }
      require(cleanDateTime.length in 2..60) { "প্রয়োজনীয় সময় উল্লেখ করুন।" }
      require(requiredAtMillis > 0L) { "প্রয়োজনের সঠিক সময় বা তারিখ নির্ধারণ করুন।" }
      require(BanglaUtils.isValidBangladeshPhone(cleanPhone)) { "সঠিক ১১ ডিজিটের মোবাইল নম্বর দিন।" }

      // Idempotent retry check: if a previous attempt timed out after server commit, return existing request cleanly.
      if (cleanDraftId != null) {
        val preExisting = runCatching { docRef.get().await() }.getOrNull()
        if (preExisting != null && preExisting.exists() && preExisting.getString("userId") == uid) {
          return Result.success(docRef.id)
        }
      }

      // Duplicate & spam rate-limit protection against user's recent requests
      val existingMine = db.collection("bloodRequests")
        .whereEqualTo("userId", uid)
        .get()
        .await()
        .toObjects(BloodRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

      val nowMs = System.currentTimeMillis()
      val activeMine = existingMine.filter { it.status == RequestStatus.URGENT.raw || it.status == RequestStatus.ACTIVE.raw }
      if (activeMine.size >= 5) {
        return Result.failure(IllegalStateException("একসাথে সর্বোচ্চ ৫টি সক্রিয় অনুরোধ রাখা যায়। অনুগ্রহ করে পূর্বের সম্পন্ন অনুরোধ আপডেট করুন।"))
      }
      val duplicate = activeMine.firstOrNull {
        it.bloodGroup.equals(cleanBloodGroup, ignoreCase = true) &&
          it.hospitalName.equals(cleanHospital, ignoreCase = true) &&
          it.patientName.equals(cleanPatient, ignoreCase = true)
      }
      if (duplicate != null) {
        return Result.failure(IllegalStateException("একই রোগী ও হাসপাতালের জন্য একটি সক্রিয় অনুরোধ ইতিমধ্যেই রয়েছে।"))
      }
      val recentBurst = existingMine.any {
        val createdMs = it.createdAt?.toDate()?.time ?: 0L
        createdMs > 0L && (nowMs - createdMs) < 90_000L
      }
      if (recentBurst) {
        return Result.failure(IllegalStateException("অতিরিক্ত অনুরোধ রোধে অনুগ্রহ করে ২ মিনিট পর আবার চেষ্টা করুন।"))
      }

      val initialStatus = if (urgencyLevel == UrgencyLevel.EMERGENCY) RequestStatus.URGENT.raw else RequestStatus.ACTIVE.raw
      val publicPayload = buildMap<String, Any> {
        put("userId", uid)
        put("patientName", cleanPatient)
        put("bloodGroup", cleanBloodGroup)
        put("unitsRequired", units.toLong())
        put("hospitalName", cleanHospital)
        put("district", cleanDistrict.take(60))
        put("upazila", cleanUpazila.take(60))
        put("locationDetail", cleanLocation)
        put("requiredDateTimeText", cleanDateTime)
        put("requiredAtMillis", requiredAtMillis)
        put("sharePhonePublicly", sharePhonePublicly)
        if (sharePhonePublicly) {
          put("contactPhone", cleanPhone)
        }
        put("urgencyLevel", urgencyLevel.raw)
        put("status", initialStatus)
        put("verificationStatus", VerificationStatus.PENDING.raw)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }

      val privatePayload = buildMap<String, Any> {
        put("userId", uid)
        put("phoneNumber", cleanPhone)
        if (cleanNotes.isNotEmpty()) {
          put("medicalNotes", cleanNotes)
        }
        put("updatedAt", FieldValue.serverTimestamp())
      }

      // Atomic batch write: public request + owner/admin-only private contact & medicalNotes
      val batch = db.batch()
      batch.set(docRef, publicPayload)
      batch.set(docRef.collection("private").document("contact"), privatePayload)
      batch.commit().await()

      // Best-effort audit logging: never fail request creation after atomic batch commits
      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to uid,
            "actorEmail" to (auth.currentUser?.email ?: uid),
            "action" to "CREATE_REQUEST",
            "targetCollection" to "bloodRequests",
            "targetId" to docRef.id,
            "summary" to "$cleanBloodGroup ($units bag) at $cleanHospital",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }.onFailure { err ->
        if (err is CancellationException) throw err
        handleFirestoreError(err, OperationType.CREATE, "auditLogs")
      }

      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateRequestStatus(requestId: String, newStatus: RequestStatus): Result<Unit> {
    val uid = requireUserId()
    val path = "bloodRequests/$requestId"
    return try {
      require(validIdRegex.matches(requestId)) { "অবৈধ অনুরোধ আইডি।" }
      val docRef = db.collection("bloodRequests").document(requestId)
      db.runTransaction { tx ->
        val snap = tx.get(docRef)
        if (!snap.exists()) throw IllegalStateException("অনুরোধটি পাওয়া যায়নি।")
        val currentStatus = snap.getString("status")
        if (currentStatus == RequestStatus.FULFILLED.raw || currentStatus == RequestStatus.CANCELLED.raw) {
          throw IllegalStateException("সম্পন্ন বা বাতিল হওয়া অনুরোধ আর পরিবর্তন করা যায় না।")
        }
        val updates = buildMap<String, Any> {
          put("status", newStatus.raw)
          if (newStatus == RequestStatus.CANCELLED || newStatus == RequestStatus.FULFILLED) {
            put("sharePhonePublicly", false)
            put("contactPhone", "")
          }
          put("updatedAt", FieldValue.serverTimestamp())
        }
        tx.update(docRef, updates)
      }.await()

      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to uid,
            "actorEmail" to (auth.currentUser?.email ?: uid),
            "action" to "UPDATE_REQUEST_STATUS_${newStatus.raw}",
            "targetCollection" to "bloodRequests",
            "targetId" to requestId,
            "summary" to "Request marked ${newStatus.raw}",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }.onFailure { err ->
        if (err is CancellationException) throw err
        handleFirestoreError(err, OperationType.CREATE, "auditLogs")
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateRequestDetails(
    requestId: String,
    patientName: String,
    unitsInput: String,
    hospitalName: String,
    locationDetail: String,
    requiredDateTimeText: String,
    medicalNotes: String,
    urgencyLevel: UrgencyLevel,
  ): Result<Unit> {
    val uid = requireUserId()
    val path = "bloodRequests/$requestId"
    return try {
      require(validIdRegex.matches(requestId)) { "অবৈধ অনুরোধ আইডি।" }
      val units = BanglaUtils.parsePositiveInt(unitsInput)
        ?: return Result.failure(IllegalArgumentException("সঠিক ব্যাগ সংখ্যা লিখুন (১-১০)।"))
      require(patientName.trim().length in 2..100) { "রোগীর নাম ২ থেকে ১০০ অক্ষরের মধ্যে হতে হবে।" }
      require(units in 1..10) { "ব্যাগ সংখ্যা ১ থেকে ১০ এর মধ্যে দিন।" }
      require(hospitalName.trim().length in 2..120) { "হাসপাতালের নাম কমপক্ষে ২ অক্ষরের হতে হবে।" }
      require(locationDetail.trim().length in 2..150) { "ওয়ার্ড বা ঠিকানা কমপক্ষে ২ অক্ষরের হতে হবে।" }
      require(requiredDateTimeText.trim().length in 2..60) { "প্রয়োজনের সময় উল্লেখ করুন।" }

      val cleanNotes = medicalNotes.trim().take(400)
      val docRef = db.collection("bloodRequests").document(requestId)
      val privateRef = docRef.collection("private").document("contact")

      db.runTransaction { tx ->
        val snap = tx.get(docRef)
        if (!snap.exists()) throw IllegalStateException("অনুরোধটি পাওয়া যায়নি।")
        val privSnap = tx.get(privateRef)
        val currentStatus = snap.getString("status")
        if (currentStatus == RequestStatus.FULFILLED.raw || currentStatus == RequestStatus.CANCELLED.raw) {
          throw IllegalStateException("সম্পন্ন বা বাতিল অনুরোধ সম্পাদনা করা যাবে না।")
        }
        val verificationStatus = snap.getString("verificationStatus")
        if (verificationStatus == VerificationStatus.REJECTED.raw) {
          throw IllegalStateException("প্রত্যাখ্যাত অনুরোধ সম্পাদনা করা যাবে না।")
        }
        if (verificationStatus != VerificationStatus.VERIFIED.raw) {
          val nextStatus = if (urgencyLevel == UrgencyLevel.EMERGENCY) {
            RequestStatus.URGENT.raw
          } else {
            RequestStatus.ACTIVE.raw
          }
          tx.update(
            docRef,
            mapOf(
              "patientName" to patientName.trim(),
              "unitsRequired" to units.toLong(),
              "hospitalName" to hospitalName.trim(),
              "locationDetail" to locationDetail.trim(),
              "requiredDateTimeText" to requiredDateTimeText.trim(),
              "urgencyLevel" to urgencyLevel.raw,
              "status" to nextStatus,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
        }
        if (privSnap.exists()) {
          tx.update(
            privateRef,
            mapOf(
              "medicalNotes" to cleanNotes,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
        }
      }.await()

      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to uid,
            "actorEmail" to (auth.currentUser?.email ?: uid),
            "action" to "EDIT_REQUEST",
            "targetCollection" to "bloodRequests",
            "targetId" to requestId,
            "summary" to "Edited request details",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }.onFailure { err ->
        if (err is CancellationException) throw err
        handleFirestoreError(err, OperationType.CREATE, "auditLogs")
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  /**
   * Transitions request verification status atomically.
   * Authoritative FCM donor fan-out is performed server-side by the Cloud Function
   * `onBloodRequestVerified` when `verificationStatus` transitions to `VERIFIED`.
   */
  suspend fun verifyRequestAdmin(
    requestId: String,
    verificationStatus: VerificationStatus,
  ): Result<Unit> {
    val adminUid = requireUserId()
    val path = "bloodRequests/$requestId"
    return try {
      require(validIdRegex.matches(requestId)) { "অবৈধ অনুরোধ আইডি।" }
      val reqDocRef = db.collection("bloodRequests").document(requestId)
      db.runTransaction { tx ->
        val snap = tx.get(reqDocRef)
        if (!snap.exists()) throw IllegalStateException("অনুরোধটি পাওয়া যায়নি।")
        val updates = buildMap<String, Any> {
          put("verificationStatus", verificationStatus.raw)
          put("verifiedBy", adminUid)
          if (verificationStatus == VerificationStatus.REJECTED) {
            put("sharePhonePublicly", false)
            put("contactPhone", "")
          }
          put("updatedAt", FieldValue.serverTimestamp())
        }
        tx.update(reqDocRef, updates)
      }.await()

      runCatching {
        db.collection("auditLogs").document().set(
          mapOf(
            "actorId" to adminUid,
            "actorEmail" to (auth.currentUser?.email ?: adminUid),
            "action" to "VERIFY_REQUEST_${verificationStatus.raw}",
            "targetCollection" to "bloodRequests",
            "targetId" to requestId,
            "summary" to "Admin set verification=${verificationStatus.raw}",
            "createdAt" to FieldValue.serverTimestamp(),
          )
        ).await()
      }.onFailure { err ->
        if (err is CancellationException) throw err
        handleFirestoreError(err, OperationType.CREATE, "auditLogs")
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun submitDonorResponse(
    request: BloodRequest,
    donorName: String,
    donorBloodGroup: String,
    responseStatus: DonorResponseStatus,
    note: String,
  ): Result<Unit> {
    val donorUid = requireUserId()
    val docId = "${request.id}_${donorUid}"
    val docRef = db.collection("donorResponses").document(docId)
    val path = docRef.path
    return try {
      val cleanName = donorName.trim().take(100).ifBlank { auth.currentUser?.displayName ?: "রক্তদাতা" }
      val cleanBg = donorBloodGroup.trim().uppercase()
        .takeIf { BanglaUtils.isValidBloodGroup(it) } ?: request.bloodGroup
      val cleanNote = note.trim().take(250)
      val snap = docRef.get().await()
      if (!snap.exists()) {
        val payload = buildMap<String, Any> {
          put("requestId", request.id)
          put("requestOwnerId", request.userId)
          put("donorUserId", donorUid)
          put("donorName", cleanName)
          put("bloodGroup", cleanBg)
          put("responseStatus", responseStatus.raw)
          if (cleanNote.isNotEmpty()) put("note", cleanNote)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(payload).await()
      } else {
        val updates = buildMap<String, Any> {
          put("responseStatus", responseStatus.raw)
          put("donorName", cleanName)
          put("bloodGroup", cleanBg)
          put("note", cleanNote)
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.update(updates).await()
      }

      // Notify request owner in-app when a donor volunteers or asks to contact
      if (responseStatus != DonorResponseStatus.UNAVAILABLE && request.userId != donorUid) {
        val respNotifRef = db.collection("notifications").document("${request.id}_${donorUid}_resp")
        runCatching {
          val noteSuffix = cleanNote.takeIf { it.isNotEmpty() }?.let { " — \"$it\"" }.orEmpty()
          respNotifRef.set(
            buildMap<String, Any> {
              put("userId", request.userId)
              put("requestId", request.id)
              put("title", "${request.bloodGroup} রক্তদাতা সাড়া দিয়েছেন")
              put("body", "$cleanName ($cleanBg): ${responseStatus.labelBn}$noteSuffix".take(500))
              put("bloodGroup", cleanBg)
              put("hospitalName", request.hospitalName.take(120))
              put("locationText", request.upazila.take(150))
              put("urgencyLevel", request.urgencyLevel)
              put("channel", "IN_APP")
              put("deliveryStatus", "SENT")
              put("readFlag", false)
              put("createdAt", FieldValue.serverTimestamp())
              put("updatedAt", FieldValue.serverTimestamp())
            }
          ).await()
        }
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }
}
