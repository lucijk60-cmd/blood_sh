package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BloodRequestRepository
import com.example.data.DonorAndCommunityRepository
import com.example.data.UserAndNotificationRepository
import com.example.fcm.FcmTokenManager
import com.example.model.AbuseReport
import com.example.model.AdminRoleRecord
import com.example.model.Article
import com.example.model.ArticleCategory
import com.example.model.AuditLog
import com.example.model.Banner
import com.example.model.BloodRequest
import com.example.model.DeviceToken
import com.example.model.DonorProfile
import com.example.model.DonorResponseStatus
import com.example.model.NotificationItem
import com.example.model.OrganizationInfo
import com.example.model.PreferredContactMethod
import com.example.model.PrivateContact
import com.example.model.RequestStatus
import com.example.model.UrgencyLevel
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.model.VolunteerApplication
import com.example.util.BanglaUtils
import com.example.util.UiState
import com.example.util.asUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BloodConnectViewModel(
  private val requestRepo: BloodRequestRepository,
  private val donorRepo: DonorAndCommunityRepository,
  private val userRepo: UserAndNotificationRepository,
  val currentUserId: String,
  preferredTokenDocId: String = "",
) : ViewModel() {

  private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
  val uiMessages = _uiMessages.asSharedFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _darkThemeOverride = MutableStateFlow<Boolean?>(null)
  val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

  val myProfile: StateFlow<UserProfile?> = userRepo.observeMyProfile(currentUserId)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val myRole: StateFlow<UserRole> = userRepo.observeMyRole(currentUserId)
    .stateIn(
      viewModelScope,
      SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
      UserRole.USER,
    )

  val feedRequestsState: StateFlow<UiState<List<BloodRequest>>> = requestRepo.observeFeedRequests()
    .asUiState(TAG, "রক্তের অনুরোধ লোড করতে সমস্যা হয়েছে।")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val myRequests: StateFlow<List<BloodRequest>> = requestRepo.observeMyRequests(currentUserId)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val donorsState: StateFlow<UiState<List<DonorProfile>>> = donorRepo.observeConsentedDonors()
    .asUiState(TAG, "রক্তদাতার তালিকা লোড করতে সমস্যা হয়েছে।")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val myDonorProfile: StateFlow<DonorProfile?> = donorRepo.observeMyDonorProfile(currentUserId)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val notificationsState: StateFlow<UiState<List<NotificationItem>>> = userRepo.observeNotifications(currentUserId)
    .asUiState(TAG, "বিজ্ঞপ্তি লোড করতে সমস্যা হয়েছে।")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val myDeviceToken: StateFlow<DeviceToken?> = userRepo.observeMyDeviceToken(currentUserId, preferredTokenDocId)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val articlesState: StateFlow<UiState<List<Article>>> = donorRepo.observePublishedArticles()
    .asUiState(TAG, "তথ্য ও ঘোষণা লোড করতে সমস্যা হয়েছে।")
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

  val banners: StateFlow<List<Banner>> = donorRepo.observeActiveBanners()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  val myVolunteerApplication: StateFlow<VolunteerApplication?> = donorRepo.observeMyVolunteerApplication(currentUserId)
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

  val organizationInfo: StateFlow<OrganizationInfo> = donorRepo.observeOrganizationInfo()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), OrganizationInfo(id = "main"))

  @OptIn(ExperimentalCoroutinesApi::class)
  val adminAllRequests: StateFlow<List<BloodRequest>> = myRole
    .flatMapLatest { role -> if (role.hasAdminAccess()) requestRepo.observeAllRequestsAdmin() else flowOf(emptyList()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val adminAllUsers: StateFlow<List<UserProfile>> = myRole
    .flatMapLatest { role -> if (role.hasAdminAccess()) donorRepo.observeAllUsersAdmin() else flowOf(emptyList()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val adminReports: StateFlow<List<AbuseReport>> = myRole
    .flatMapLatest { role -> if (role.hasAdminAccess()) donorRepo.observeAllReportsAdmin() else flowOf(emptyList()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val adminVolunteers: StateFlow<List<VolunteerApplication>> = myRole
    .flatMapLatest { role -> if (role.hasAdminAccess()) donorRepo.observeAllVolunteersAdmin() else flowOf(emptyList()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val adminAuditLogs: StateFlow<List<AuditLog>> = myRole
    .flatMapLatest { role -> if (role.hasAdminAccess()) donorRepo.observeAuditLogsAdmin() else flowOf(emptyList()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  @OptIn(ExperimentalCoroutinesApi::class)
  val adminRoles: StateFlow<List<AdminRoleRecord>> = myRole
    .flatMapLatest { role -> if (role.hasAdminAccess()) donorRepo.observeAdminRolesAdmin() else flowOf(emptyList()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

  init {
    viewModelScope.launch {
      userRepo.ensureUserProfile()
    }
  }

  fun emitMessage(message: String) {
    _uiMessages.tryEmit(message)
  }

  fun toggleDarkTheme(isDark: Boolean) {
    _darkThemeOverride.value = isDark
  }

  fun observeRequestDetailState(requestId: String): Flow<UiState<BloodRequest?>> =
    requestRepo.observeRequestById(requestId)
      .asUiState(TAG, "অনুরোধের তথ্য লোড করা যায়নি।")

  fun observeResponsesForMyRequest(requestId: String, ownerUid: String) =
    requestRepo.observeResponsesForMyRequest(requestId, ownerUid)

  fun observeMyResponseForRequest(requestId: String) =
    requestRepo.observeMyResponseForRequest(requestId, currentUserId)

  suspend fun loadPrivateDonorPhone(): String? =
    donorRepo.getMyPrivateDonorPhone(currentUserId)

  suspend fun loadPrivateRequestPhone(requestId: String): String? =
    requestRepo.getPrivateRequestContact(requestId)

  suspend fun loadPrivateRequestDetails(requestId: String): PrivateContact? =
    requestRepo.getPrivateRequestDetails(requestId)

  fun newDraftRequestId(): String = requestRepo.allocateRequestId()

  suspend fun prepareSignOutCleanup(context: Context) {
    FcmTokenManager.unregisterOnSignOut(context.applicationContext, userRepo)
  }

  fun retryPendingFcmSyncIfNeeded(context: Context) {
    if (!FcmTokenManager.hasPendingSync(context, currentUserId)) return
    val saved = FcmTokenManager.readLocalPreferences(context, expectedUid = currentUserId)
    syncFcmToken(
      context = context,
      notificationsEnabled = myDeviceToken.value?.notificationsEnabled ?: saved.notificationsEnabled,
      emergencyAlertsOnly = myDeviceToken.value?.emergencyAlertsOnly ?: saved.emergencyAlertsOnly,
      notifyMatchingGroup = myDeviceToken.value?.notifyMatchingGroup ?: saved.notifyMatchingGroup,
    )
  }

  fun syncFcmToken(
    context: Context,
    notificationsEnabled: Boolean = myDeviceToken.value?.notificationsEnabled ?: myProfile.value?.notifyEmergency ?: true,
    emergencyAlertsOnly: Boolean = myDeviceToken.value?.emergencyAlertsOnly ?: false,
    notifyMatchingGroup: Boolean = myDeviceToken.value?.notifyMatchingGroup ?: myProfile.value?.notifyMatchingGroup ?: true,
  ) {
    viewModelScope.launch {
      val bg = myDonorProfile.value?.bloodGroup ?: myProfile.value?.bloodGroup
      val up = myDonorProfile.value?.upazila ?: myProfile.value?.upazila
      val res = FcmTokenManager.syncTokenToFirestore(
        context = context.applicationContext,
        repository = userRepo,
        bloodGroup = bg?.takeIf { it.isNotBlank() },
        upazila = up?.takeIf { it.isNotBlank() },
        notificationsEnabled = notificationsEnabled,
        emergencyAlertsOnly = emergencyAlertsOnly,
        notifyMatchingGroup = notifyMatchingGroup,
      )
      if (res.isFailure) {
        _uiMessages.tryEmit("পুশ বিজ্ঞপ্তি টোকেন সিঙ্ক করা যায়নি (ডিভাইস সেটিংস বা নেটওয়ার্ক পরীক্ষা করুন)।")
      }
    }
  }

  fun findSmartMatchingDonors(
    request: BloodRequest,
    allDonors: List<DonorProfile>,
  ): List<DonorProfile> {
    val compatible = BanglaUtils.compatibleDonorGroupsForSearch(request.bloodGroup)
    return allDonors
      .filter { donor ->
        donor.consentPublicListing &&
          donor.available &&
          donor.bloodGroup in compatible &&
          donor.userId != request.userId
      }
      .sortedWith(
        compareByDescending<DonorProfile> { it.bloodGroup.equals(request.bloodGroup, ignoreCase = true) }
          .thenByDescending { it.upazila.contains(request.upazila.take(4), ignoreCase = true) }
          .thenByDescending { it.verifiedDonor }
          .thenByDescending { it.totalDonations }
      )
  }

  fun createBloodRequest(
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
    onSuccess: (String) -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val result = requestRepo.createBloodRequest(
        patientName = patientName,
        bloodGroup = bloodGroup,
        unitsInput = unitsInput,
        hospitalName = hospitalName,
        district = district,
        upazila = upazila,
        locationDetail = locationDetail,
        requiredDateTimeText = requiredDateTimeText,
        requiredAtMillis = requiredAtMillis,
        contactPhone = contactPhone,
        sharePhonePublicly = sharePhonePublicly,
        urgencyLevel = urgencyLevel,
        medicalNotes = medicalNotes,
        draftRequestId = draftRequestId,
      )
      _isBusy.value = false
      result.fold(
        onSuccess = { id ->
          _uiMessages.tryEmit("রক্তের অনুরোধ সফলভাবে জমা হয়েছে (যাচাইয়ের অপেক্ষায়)।")
          onSuccess(id)
        },
        onFailure = { err ->
          _uiMessages.tryEmit(err.localizedMessage ?: "অনুরোধ জমা দিতে ব্যর্থ হয়েছে।")
        },
      )
    }
  }

  fun updateRequestStatus(requestId: String, newStatus: RequestStatus) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = requestRepo.updateRequestStatus(requestId, newStatus)
      _isBusy.value = false
      res.fold(
        onSuccess = { _uiMessages.tryEmit("অনুরোধের অবস্থা '${newStatus.labelBn}' করা হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আপডেট ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun editRequestDetails(
    requestId: String,
    patientName: String,
    unitsInput: String,
    hospitalName: String,
    locationDetail: String,
    requiredDateTimeText: String,
    medicalNotes: String,
    urgencyLevel: UrgencyLevel,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = requestRepo.updateRequestDetails(
        requestId = requestId,
        patientName = patientName,
        unitsInput = unitsInput,
        hospitalName = hospitalName,
        locationDetail = locationDetail,
        requiredDateTimeText = requiredDateTimeText,
        medicalNotes = medicalNotes,
        urgencyLevel = urgencyLevel,
      )
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("অনুরোধের তথ্য আপডেট হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আপডেট ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun submitDonorResponse(
    request: BloodRequest,
    responseStatus: DonorResponseStatus,
    note: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val donorProfile = myDonorProfile.value
      val profile = myProfile.value
      val name = donorProfile?.fullName?.ifBlank { null }
        ?: profile?.displayName?.ifBlank { null }
        ?: "রক্তদাতা"
      val bg = donorProfile?.bloodGroup?.ifBlank { null }
        ?: profile?.bloodGroup?.ifBlank { null }
        ?: request.bloodGroup
      val res = requestRepo.submitDonorResponse(
        request = request,
        donorName = name,
        donorBloodGroup = bg,
        responseStatus = responseStatus,
        note = note,
      )
      _isBusy.value = false
      res.fold(
        onSuccess = { _uiMessages.tryEmit("আপনার প্রতিক্রিয়া (${responseStatus.labelBn}) পাঠানো হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "প্রতিক্রিয়া পাঠানো যায়নি।") },
      )
    }
  }

  fun saveDonorProfile(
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
    context: Context,
    onSuccess: () -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.saveDonorProfile(
        fullName = fullName,
        bloodGroup = bloodGroup,
        phoneNumber = phoneNumber,
        district = district,
        upazila = upazila,
        specificLocation = specificLocation,
        lastDonationDateText = lastDonationDateText,
        lastDonationAtMillis = lastDonationAtMillis,
        available = available,
        preferredContactMethod = preferredContactMethod,
        consentPublicListing = consentPublicListing,
        showPhonePublicly = showPhonePublicly,
        totalDonationsInput = totalDonationsInput,
      )
      _isBusy.value = false
      res.fold(
        onSuccess = {
          syncFcmToken(context)
          _uiMessages.tryEmit("রক্তদাতার প্রোফাইল সফলভাবে সংরক্ষিত হয়েছে।")
          onSuccess()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "তথ্য সংরক্ষণ ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun toggleDonorAvailability(available: Boolean) {
    viewModelScope.launch {
      val res = donorRepo.toggleDonorAvailability(available)
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit(
            if (available) "আপনি এখন রক্তদানের জন্য প্রস্তুত হিসেবে চিহ্নিত।"
            else "আপনি সাময়িকভাবে অনুপলব্ধ হিসেবে চিহ্নিত।"
          )
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আপডেট ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun updateProfileAndNotificationPrefs(
    context: Context,
    displayName: String,
    phone: String,
    district: String,
    upazila: String,
    bloodGroup: String,
    notifyEmergency: Boolean,
    notifyMatchingGroup: Boolean,
    emergencyAlertsOnly: Boolean = myDeviceToken.value?.emergencyAlertsOnly ?: false,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = userRepo.updateUserProfile(
        displayName = displayName,
        phone = phone,
        district = district,
        upazila = upazila,
        bloodGroup = bloodGroup,
        notifyEmergency = notifyEmergency,
        notifyMatchingGroup = notifyMatchingGroup,
      )
      _isBusy.value = false
      res.fold(
        onSuccess = {
          syncFcmToken(
            context = context,
            notificationsEnabled = notifyEmergency || notifyMatchingGroup,
            emergencyAlertsOnly = emergencyAlertsOnly,
            notifyMatchingGroup = notifyMatchingGroup,
          )
          _uiMessages.tryEmit("প্রোফাইল ও বিজ্ঞপ্তি সেটিংস সংরক্ষিত হয়েছে।")
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "প্রোফাইল আপডেট ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun markNotificationRead(notificationId: String) {
    viewModelScope.launch {
      userRepo.markNotificationRead(notificationId)
    }
  }

  fun submitVolunteer(
    fullName: String,
    phone: String,
    upazila: String,
    skills: String,
    motivation: String,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.submitVolunteerApplication(fullName, phone, upazila, skills, motivation)
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("স্বেচ্ছাসেবক আবেদন সফলভাবে জমা হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আবেদন জমা ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun submitAbuseReport(
    targetType: String,
    targetId: String,
    reason: String,
    details: String,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.submitAbuseReport(targetType, targetId, reason, details)
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("রিপোর্ট অ্যাডমিন টিমের কাছে পাঠানো হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "রিপোর্ট পাঠানো ব্যর্থ হয়েছে।") },
      )
    }
  }

  // --- Admin Actions ---
  fun verifyRequestAdmin(requestId: String, status: VerificationStatus) {
    viewModelScope.launch {
      val res = requestRepo.verifyRequestAdmin(requestId, status)
      res.fold(
        onSuccess = {
          val msg = if (status == VerificationStatus.VERIFIED) {
            "অনুরোধ যাচাইকৃত হয়েছে — উপযুক্ত রক্তদাতাদের কাছে পুশ সতর্কতা সার্ভার থেকে পাঠানো হবে।"
          } else {
            "অনুরোধ '${status.labelBn}' হিসেবে আপডেট করা হয়েছে।"
          }
          _uiMessages.tryEmit(msg)
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "যাচাই ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun verifyDonorAdmin(donorId: String, verified: Boolean) {
    viewModelScope.launch {
      val res = donorRepo.verifyDonorAdmin(donorId, verified)
      res.fold(
        onSuccess = { _uiMessages.tryEmit(if (verified) "রক্তদাতা যাচাইকৃত হয়েছে।" else "যাচাই বাতিল করা হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আপডেট ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun setUserSuspensionAdmin(targetUid: String, suspend: Boolean) {
    viewModelScope.launch {
      val res = donorRepo.setUserSuspensionAdmin(targetUid, suspend)
      res.fold(
        onSuccess = { _uiMessages.tryEmit(if (suspend) "অ্যাকাউন্ট সাময়িক স্থগিত করা হয়েছে।" else "অ্যাকাউন্ট সক্রিয় করা হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "অপারেশন ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun createArticleAdmin(
    title: String,
    summary: String,
    body: String,
    category: ArticleCategory,
    medicallyReviewed: Boolean,
    reviewerName: String,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.createArticleAdmin(title, summary, body, category, medicallyReviewed, reviewerName)
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("পোস্ট প্রকাশিত হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "প্রকাশ ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun createBannerAdmin(title: String, subtitle: String, imageUrl: String, onDone: () -> Unit) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.createBannerAdmin(title, subtitle, imageUrl)
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("ব্যানার যোগ করা হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "ব্যানার যোগ ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun sendTargetedNotificationAdmin(
    targetUserId: String,
    title: String,
    body: String,
    requestId: String?,
    bloodGroup: String?,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = userRepo.sendTargetedNotificationAdmin(
        targetUserId = targetUserId,
        title = title,
        body = body,
        requestId = requestId,
        bloodGroup = bloodGroup,
      )
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("টার্গেটেড বিজ্ঞপ্তি কিউ করা হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "পাঠানো ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun sendTargetedNotificationToGroupAdmin(
    bloodGroup: String,
    title: String,
    body: String,
    requestId: String?,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      val allDonors = (donorsState.value as? UiState.Success)?.data ?: emptyList()
      val compatible = BanglaUtils.compatibleDonorGroupsForSearch(bloodGroup)
      val targets = allDonors
        .filter { it.available && it.bloodGroup in compatible && it.userId != currentUserId }
        .map { it.userId }
        .distinct()
      if (targets.isEmpty()) {
        _uiMessages.tryEmit("$bloodGroup গ্রুপের জন্য উপযুক্ত কোনো সক্রিয় ডোনার পাওয়া যায়নি।")
        return@launch
      }
      _isBusy.value = true
      val res = userRepo.sendTargetedNotificationBatchAdmin(
        targetUserIds = targets,
        title = title,
        body = body,
        requestId = requestId,
        bloodGroup = bloodGroup,
      )
      _isBusy.value = false
      res.fold(
        onSuccess = { count ->
          _uiMessages.tryEmit("${BanglaUtils.toBanglaDigits(count)} জন উপযুক্ত রক্তদাতাকে বিজ্ঞপ্তি পাঠানো হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "পাঠানো ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun deleteArticleAdmin(articleId: String) {
    viewModelScope.launch {
      donorRepo.deleteArticleAdmin(articleId).fold(
        onSuccess = { _uiMessages.tryEmit("পোস্ট মুছে ফেলা হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "মুছে ফেলা যায়নি।") },
      )
    }
  }

  fun deleteBannerAdmin(bannerId: String) {
    viewModelScope.launch {
      donorRepo.deleteBannerAdmin(bannerId).fold(
        onSuccess = { _uiMessages.tryEmit("ব্যানার মুছে ফেলা হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "মুছে ফেলা যায়নি।") },
      )
    }
  }

  fun saveOrganizationInfoAdmin(
    helplinePhone: String,
    contactEmail: String,
    officeAddress: String,
    noticeText: String,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.saveOrganizationInfoAdmin(helplinePhone, contactEmail, officeAddress, noticeText)
      _isBusy.value = false
      res.fold(
        onSuccess = { _uiMessages.tryEmit("সংগঠনের যোগাযোগ তথ্য সংরক্ষিত হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "সংরক্ষণ ব্যর্থ হয়েছে।") },
      )
    }
  }

  fun updateReportStatusAdmin(reportId: String, status: String) {
    viewModelScope.launch {
      donorRepo.updateReportStatusAdmin(reportId, status).fold(
        onSuccess = { _uiMessages.tryEmit("রিপোর্ট স্ট্যাটাস আপডেট হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আপডেট ব্যর্থ।") },
      )
    }
  }

  fun updateVolunteerApprovalAdmin(volunteerId: String, status: String) {
    viewModelScope.launch {
      donorRepo.updateVolunteerApprovalAdmin(volunteerId, status).fold(
        onSuccess = { _uiMessages.tryEmit("স্বেচ্ছাসেবক আবেদন আপডেট হয়েছে।") },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "আপডেট ব্যর্থ।") },
      )
    }
  }

  fun assignRoleAdmin(targetUid: String, email: String, role: UserRole, onDone: () -> Unit) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = donorRepo.assignRoleAdmin(targetUid, email, role)
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("ভূমিকা নির্ধারণ সম্পন্ন হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "ভূমিকা নির্ধারণ ব্যর্থ।") },
      )
    }
  }

  fun deleteMyAccountData(onDone: () -> Unit) {
    viewModelScope.launch {
      _isBusy.value = true
      val res = userRepo.deleteMyAccountData()
      _isBusy.value = false
      res.fold(
        onSuccess = {
          _uiMessages.tryEmit("আপনার ব্যক্তিগত তথ্য মুছে ফেলা হয়েছে।")
          onDone()
        },
        onFailure = { _uiMessages.tryEmit(it.localizedMessage ?: "তথ্য মুছতে সমস্যা হয়েছে।") },
      )
    }
  }

  private companion object {
    const val TAG = "BloodConnectVM"
    const val STOP_TIMEOUT_MS = 5000L
  }
}
