package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AccountStatus
import com.example.model.Article
import com.example.model.ArticleCategory
import com.example.model.Banner
import com.example.model.DonorProfile
import com.example.model.OrganizationInfo
import com.example.model.RequestStatus
import com.example.model.StatusLabelsBn
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.components.BloodGroupFilterRow
import com.example.ui.components.EmptyStateView
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusUrgentBg
import com.example.ui.theme.StatusUrgentRed
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.viewmodel.BloodConnectViewModel
import com.example.util.BanglaUtils
import com.example.util.IntentUtils
import com.example.util.UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
  viewModel: BloodConnectViewModel,
  onBack: () -> Unit,
  onOpenRequestDetail: (String) -> Unit,
) {
  val context = LocalContext.current
  val myRole by viewModel.myRole.collectAsStateWithLifecycle()
  val allRequests by viewModel.adminAllRequests.collectAsStateWithLifecycle()
  val allUsers by viewModel.adminAllUsers.collectAsStateWithLifecycle()
  val donorsState by viewModel.donorsState.collectAsStateWithLifecycle()
  val articlesState by viewModel.articlesState.collectAsStateWithLifecycle()
  val banners by viewModel.banners.collectAsStateWithLifecycle()
  val orgInfo by viewModel.organizationInfo.collectAsStateWithLifecycle()
  val reports by viewModel.adminReports.collectAsStateWithLifecycle()
  val volunteers by viewModel.adminVolunteers.collectAsStateWithLifecycle()
  val auditLogs by viewModel.adminAuditLogs.collectAsStateWithLifecycle()
  val adminRoles by viewModel.adminRoles.collectAsStateWithLifecycle()

  val donors = (donorsState as? UiState.Success)?.data ?: emptyList()
  val articles = (articlesState as? UiState.Success)?.data ?: emptyList()

  if (!myRole.hasAdminAccess()) {
    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text("অ্যাডমিন প্যানেল") },
          navigationIcon = {
            IconButton(onClick = onBack) {
              Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান")
            }
          },
        )
      },
    ) { padding ->
      Column(modifier = Modifier.padding(padding).padding(24.dp)) {
        Text("এই বিভাগে প্রবেশের অনুমতি আপনার নেই।", style = MaterialTheme.typography.titleMedium)
      }
    }
    return
  }

  var selectedTab by remember { mutableIntStateOf(0) }
  val tabs = listOf("অনুরোধ", "সদস্য ও ডোনার", "কনটেন্ট ও FCM", "রিপোর্ট ও লগ")

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("অ্যাডমিন ড্যাশবোর্ড") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("admin_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান")
          }
        },
        actions = {
          IconButton(
            onClick = {
              val csv = buildString {
                appendLine("RequestID,Patient,BloodGroup,Units,Hospital,Upazila,Status,Verification")
                allRequests.forEach { r ->
                  val safePatient = r.patientName.replace("\"", "\"\"")
                  val safeHospital = r.hospitalName.replace("\"", "\"\"")
                  val safeUpazila = r.upazila.replace("\"", "\"\"")
                  appendLine("${r.id},\"$safePatient\",${r.bloodGroup},${r.unitsRequired},\"$safeHospital\",\"$safeUpazila\",${r.status},${r.verificationStatus}")
                }
              }
              IntentUtils.safeShareText(
                context = context,
                subject = "BloodConnect Requests Report",
                text = csv,
                chooserTitle = "রিপোর্ট এক্সপোর্ট করুন",
                mimeType = "text/csv",
              ) { viewModel.emitMessage(it) }
            },
            modifier = Modifier.testTag("export_csv_button"),
          ) {
            Icon(Icons.Filled.Download, contentDescription = "CSV এক্সপোর্ট")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState())
          .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        AdminKpiChip("মোট ব্যবহারকারী", allUsers.size)
        AdminKpiChip("নিবন্ধিত ডোনার", donors.size)
        AdminKpiChip("সক্রিয় অনুরোধ", allRequests.count { it.status == RequestStatus.ACTIVE.raw || it.status == RequestStatus.URGENT.raw })
        AdminKpiChip("জরুরি অনুরোধ", allRequests.count { it.status == RequestStatus.URGENT.raw })
        AdminKpiChip("সম্পন্ন", allRequests.count { it.status == RequestStatus.FULFILLED.raw })
        AdminKpiChip("খোলা রিপোর্ট", reports.count { it.reportStatus == "OPEN" })
      }

      TabRow(selectedTabIndex = selectedTab) {
        tabs.forEachIndexed { index, title ->
          Tab(
            selected = selectedTab == index,
            onClick = { selectedTab = index },
            text = { Text(title, maxLines = 1) },
          )
        }
      }

      when (selectedTab) {
        0 -> AdminRequestsTab(allRequests, myRole, viewModel, onOpenRequestDetail)
        1 -> AdminUsersAndDonorsTab(allUsers, donors, viewModel)
        2 -> AdminContentAndAlertsTab(donors, allRequests, articles, banners, orgInfo, viewModel)
        3 -> AdminReportsLogsRolesTab(myRole, allUsers, reports, volunteers, auditLogs, adminRoles, viewModel)
      }
    }
  }
}

@Composable
private fun AdminKpiChip(label: String, count: Int) {
  Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
      Text(
        text = BanglaUtils.toBanglaDigits(count),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
  }
}

@Composable
private fun AdminRequestsTab(
  requests: List<com.example.model.BloodRequest>,
  myRole: UserRole,
  viewModel: BloodConnectViewModel,
  onOpenRequestDetail: (String) -> Unit,
) {
  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (requests.isEmpty()) {
      item {
        EmptyStateView(
          title = "কোনো অনুরোধ নেই",
          subtitle = "এখনো কোনো রক্তের অনুরোধ জমা পড়েনি।",
        )
      }
    } else {
      items(requests, key = { it.id }) { req ->
        val isTerminal = req.status == RequestStatus.FULFILLED.raw || req.status == RequestStatus.CANCELLED.raw
        val adminCanModify = !isTerminal || myRole == UserRole.SUPER_ADMIN
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("${req.bloodGroup} • ${req.patientName}", fontWeight = FontWeight.Bold)
              StatusPill(
                text = VerificationStatus.safeValueOf(req.verificationStatus).labelBn,
                containerColor = if (req.verificationStatus == "VERIFIED") StatusVerifiedBg else StatusUrgentBg,
                contentColor = if (req.verificationStatus == "VERIFIED") StatusVerifiedGreen else StatusUrgentRed,
              )
            }
            Text("${req.hospitalName}, ${req.upazila} • ${RequestStatus.safeValueOf(req.status).labelBn}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { viewModel.verifyRequestAdmin(req.id, VerificationStatus.VERIFIED) },
                enabled = adminCanModify && req.verificationStatus != VerificationStatus.VERIFIED.raw,
              ) {
                Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (req.verificationStatus == VerificationStatus.VERIFIED.raw) "যাচাইকৃত" else "যাচাই ও অ্যালার্ট")
              }
              OutlinedButton(
                onClick = { viewModel.verifyRequestAdmin(req.id, VerificationStatus.REJECTED) },
                enabled = adminCanModify && req.verificationStatus != VerificationStatus.REJECTED.raw,
              ) {
                Text(if (req.verificationStatus == VerificationStatus.REJECTED.raw) "প্রত্যাখ্যাত" else "প্রত্যাখ্যান")
              }
              OutlinedButton(onClick = { onOpenRequestDetail(req.id) }) {
                Text("দেখুন")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdminUsersAndDonorsTab(
  users: List<UserProfile>,
  donors: List<DonorProfile>,
  viewModel: BloodConnectViewModel,
) {
  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    item {
      Text("রক্তদাতা যাচাইকরণ (${BanglaUtils.toBanglaDigits(donors.size)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    if (donors.isEmpty()) {
      item {
        Text(
          text = "তালিকাভুক্ত কোনো রক্তদাতা নেই।",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(donors, key = { "ad_${it.id}" }) { donor ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("${donor.fullName} (${donor.bloodGroup})", fontWeight = FontWeight.Bold)
              Text("${donor.upazila} • ${if (donor.available) "প্রস্তুত" else "বিরতিতে"}", style = MaterialTheme.typography.bodySmall)
            }
            OutlinedButton(onClick = { viewModel.verifyDonorAdmin(donor.id, !donor.verifiedDonor) }) {
              Text(if (donor.verifiedDonor) "যাচাই বাতিল" else "যাচাই করুন")
            }
          }
        }
      }
    }

    item {
      Spacer(modifier = Modifier.height(8.dp))
      Text("সদস্য অ্যাকাউন্ট নিয়ন্ত্রণ (${BanglaUtils.toBanglaDigits(users.size)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    if (users.isEmpty()) {
      item {
        Text(
          text = "কোনো ব্যবহারকারীর তথ্য পাওয়া যায়নি।",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(users, key = { "au_${it.id}" }) { user ->
        val suspended = user.accountStatus == AccountStatus.SUSPENDED.raw
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(user.displayName, fontWeight = FontWeight.Bold)
              Text("${user.email} • ${StatusLabelsBn.accountStatus(user.accountStatus)}", style = MaterialTheme.typography.bodySmall)
            }
            if (user.userId != viewModel.currentUserId) {
              OutlinedButton(onClick = { viewModel.setUserSuspensionAdmin(user.userId, !suspended) }) {
                Text(if (suspended) "সক্রিয় করুন" else "স্থগিত করুন")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdminContentAndAlertsTab(
  donors: List<DonorProfile>,
  requests: List<com.example.model.BloodRequest>,
  articles: List<Article>,
  banners: List<Banner>,
  orgInfo: OrganizationInfo,
  viewModel: BloodConnectViewModel,
) {
  var artTitle by remember { mutableStateOf("") }
  var artSummary by remember { mutableStateOf("") }
  var artBody by remember { mutableStateOf("") }
  var artCategory by remember { mutableStateOf(ArticleCategory.ANNOUNCEMENT) }
  var medReviewed by remember { mutableStateOf(false) }
  var reviewerName by remember { mutableStateOf("") }

  var bannerTitle by remember { mutableStateOf("") }
  var bannerSubtitle by remember { mutableStateOf("") }
  var bannerImageUrl by remember { mutableStateOf("") }

  var targetByGroup by remember { mutableStateOf(true) }
  var selectedAlertGroup by remember { mutableStateOf("O+") }
  var notifTargetUid by remember { mutableStateOf("") }
  var notifUidHydrated by remember { mutableStateOf(false) }
  var notifTitle by remember { mutableStateOf("জরুরি রক্তের সতর্কতা") }
  var notifBody by remember { mutableStateOf("") }
  var notifRequestId by remember { mutableStateOf("") }
  var notifReqHydrated by remember { mutableStateOf(false) }

  var helplinePhone by remember { mutableStateOf(orgInfo.helplinePhone) }
  var contactEmail by remember { mutableStateOf(orgInfo.contactEmail) }
  var officeAddress by remember { mutableStateOf(orgInfo.officeAddress) }
  var noticeText by remember { mutableStateOf(orgInfo.noticeText) }
  var orgEditedLocally by remember { mutableStateOf(false) }

  LaunchedEffect(donors) {
    if (!notifUidHydrated && donors.isNotEmpty() && notifTargetUid.isBlank()) {
      notifTargetUid = donors.first().userId
      notifUidHydrated = true
    }
  }

  LaunchedEffect(requests) {
    if (!notifReqHydrated && requests.isNotEmpty() && notifRequestId.isBlank()) {
      notifRequestId = requests.first().id
      notifReqHydrated = true
    }
  }

  LaunchedEffect(orgInfo) {
    if (!orgEditedLocally) {
      helplinePhone = orgInfo.helplinePhone
      contactEmail = orgInfo.contactEmail
      officeAddress = orgInfo.officeAddress
      noticeText = orgInfo.noticeText
    }
  }

  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Organization Helpline & Contact Editor
    item {
      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(6.dp))
            Text("সংগঠনের হেল্পলাইন ও যোগাযোগ সেটিংস", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }
          OutlinedTextField(
            value = helplinePhone,
            onValueChange = { helplinePhone = it; orgEditedLocally = true },
            label = { Text("হেল্পলাইন মোবাইল নম্বর") },
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = contactEmail,
            onValueChange = { contactEmail = it; orgEditedLocally = true },
            label = { Text("অফিসিয়াল ইমেইল") },
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = officeAddress,
            onValueChange = { officeAddress = it; orgEditedLocally = true },
            label = { Text("সংগঠনের ঠিকানা *") },
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = noticeText,
            onValueChange = { noticeText = it; orgEditedLocally = true },
            label = { Text("সংক্ষিপ্ত পরিচিতি *") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
          )
          Button(
            onClick = {
              val cleanPhone = BanglaUtils.sanitizePhone(helplinePhone)
              when {
                helplinePhone.isNotBlank() && !BanglaUtils.isValidBangladeshPhone(cleanPhone) ->
                  viewModel.emitMessage("সঠিক ১১ ডিজিটের হেল্পলাইন মোবাইল নম্বর দিন।")
                officeAddress.trim().length < 3 ->
                  viewModel.emitMessage("সংগঠনের ঠিকানা কমপক্ষে ৩ অক্ষরের লিখুন।")
                noticeText.trim().length < 3 ->
                  viewModel.emitMessage("সংক্ষিপ্ত পরিচিতি কমপক্ষে ৩ অক্ষরের লিখুন।")
                else -> {
                  orgEditedLocally = false
                  viewModel.saveOrganizationInfoAdmin(helplinePhone, contactEmail, officeAddress, noticeText)
                }
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) { Text("হেল্পলাইন তথ্য সংরক্ষণ করুন") }
        }
      }
    }

    // Targeted FCM / In-App Notification Queue
    item {
      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(6.dp))
            Text("টার্গেটেড রক্তদাতা সতর্কতা পাঠান", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          }

          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = targetByGroup,
              onClick = { targetByGroup = true },
              label = { Text("রক্তের গ্রুপ অনুযায়ী") },
            )
            FilterChip(
              selected = !targetByGroup,
              onClick = { targetByGroup = false },
              label = { Text("নির্দিষ্ট রক্তদাতা") },
            )
          }

          if (targetByGroup) {
            Text("কোন গ্রুপের রোগীর জন্য প্রয়োজন?", style = MaterialTheme.typography.labelMedium)
            BloodGroupFilterRow(
              selectedGroup = selectedAlertGroup,
              onSelectGroup = { if (it != null) selectedAlertGroup = it },
              includeAllChip = false,
            )
          } else {
            if (donors.isNotEmpty()) {
              Text("রক্তদাতা নির্বাচন করুন:", style = MaterialTheme.typography.labelMedium)
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                donors.take(20).forEach { d ->
                  FilterChip(
                    selected = notifTargetUid == d.userId,
                    onClick = {
                      notifTargetUid = d.userId
                      notifUidHydrated = true
                    },
                    label = { Text("${d.fullName} (${d.bloodGroup})") },
                  )
                }
              }
            }
            OutlinedTextField(
              value = notifTargetUid,
              onValueChange = {
                notifTargetUid = it
                notifUidHydrated = true
              },
              label = { Text("রক্তদাতার User ID *") },
              modifier = Modifier.fillMaxWidth(),
            )
          }

          if (requests.isNotEmpty()) {
            Text("অনুরোধ সংযুক্ত করুন (ঐচ্ছিক):", style = MaterialTheme.typography.labelMedium)
            Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilterChip(
                selected = notifRequestId.isBlank(),
                onClick = {
                  notifRequestId = ""
                  notifReqHydrated = true
                },
                label = { Text("কোনো অনুরোধ নয়") },
              )
              requests.take(10).forEach { r ->
                FilterChip(
                  selected = notifRequestId == r.id,
                  onClick = {
                    notifRequestId = r.id
                    notifReqHydrated = true
                    selectedAlertGroup = r.bloodGroup
                    notifTitle = "জরুরি ${r.bloodGroup} রক্তের প্রয়োজন!"
                    if (notifBody.isBlank()) {
                      notifBody = "${r.hospitalName}, ${r.upazila} • ${BanglaUtils.toBanglaDigits(r.unitsRequired)} ব্যাগ (${r.requiredDateTimeText})"
                    }
                  },
                  label = { Text("${r.bloodGroup} • ${r.patientName}") },
                )
              }
            }
          }

          OutlinedTextField(value = notifTitle, onValueChange = { notifTitle = it }, label = { Text("বিজ্ঞপ্তির শিরোনাম *") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = notifBody, onValueChange = { notifBody = it }, label = { Text("বার্তা *") }, minLines = 2, modifier = Modifier.fillMaxWidth())
          Button(
            onClick = {
              when {
                !targetByGroup && notifTargetUid.trim().length < 4 ->
                  viewModel.emitMessage("সঠিক রক্তদাতার User ID দিন।")
                notifTitle.trim().length < 2 ->
                  viewModel.emitMessage("বিজ্ঞপ্তির শিরোনাম লিখুন।")
                notifBody.trim().length < 3 ->
                  viewModel.emitMessage("বিজ্ঞপ্তির মূল বার্তা লিখুন।")
                targetByGroup ->
                  viewModel.sendTargetedNotificationToGroupAdmin(selectedAlertGroup, notifTitle, notifBody, notifRequestId.ifBlank { null }) {
                    notifBody = ""
                  }
                else ->
                  viewModel.sendTargetedNotificationAdmin(notifTargetUid, notifTitle, notifBody, notifRequestId.ifBlank { null }, null) {
                    notifBody = ""
                  }
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(if (targetByGroup) "$selectedAlertGroup উপযুক্ত সকল ডোনারকে পাঠান" else "নির্দিষ্ট ডোনারকে বিজ্ঞপ্তি পাঠান")
          }
        }
      }
    }

    // Publish Article / Announcement
    item {
      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("ঘোষণা / নির্দেশিকা প্রকাশ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ArticleCategory.entries.forEach { cat ->
              FilterChip(selected = artCategory == cat, onClick = { artCategory = cat }, label = { Text(cat.labelBn) })
            }
          }
          OutlinedTextField(value = artTitle, onValueChange = { artTitle = it }, label = { Text("শিরোনাম *") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = artSummary, onValueChange = { artSummary = it }, label = { Text("সংক্ষিপ্ত বিবরণ *") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = artBody, onValueChange = { artBody = it }, label = { Text("বিস্তারিত *") }, minLines = 3, modifier = Modifier.fillMaxWidth())
          Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = medReviewed, onCheckedChange = { medReviewed = it })
            Text("চিকিৎসক দ্বারা পর্যালোচিত", style = MaterialTheme.typography.bodySmall)
          }
          if (medReviewed) {
            OutlinedTextField(value = reviewerName, onValueChange = { reviewerName = it }, label = { Text("চিকিৎসকের নাম ও পদবি *") }, modifier = Modifier.fillMaxWidth())
          }
          Button(
            onClick = {
              when {
                artTitle.trim().length < 3 ->
                  viewModel.emitMessage("পোস্টের শিরোনাম কমপক্ষে ৩ অক্ষরের লিখুন।")
                artSummary.trim().length < 5 ->
                  viewModel.emitMessage("সংক্ষিপ্ত বিবরণ কমপক্ষে ৫ অক্ষরের লিখুন।")
                artBody.trim().length < 10 ->
                  viewModel.emitMessage("বিস্তারিত তথ্য কমপক্ষে ১০ অক্ষরের লিখুন।")
                medReviewed && reviewerName.trim().length < 2 ->
                  viewModel.emitMessage("পর্যালোচনাকারী চিকিৎসকের নাম লিখুন।")
                else -> {
                  viewModel.createArticleAdmin(artTitle, artSummary, artBody, artCategory, medReviewed, reviewerName) {
                    artTitle = ""
                    artSummary = ""
                    artBody = ""
                    medReviewed = false
                    reviewerName = ""
                  }
                }
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) { Text("প্রকাশ করুন") }
        }
      }
    }

    if (articles.isNotEmpty()) {
      item {
        Text("প্রকাশিত পোস্টসমূহ (${BanglaUtils.toBanglaDigits(articles.size)})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      }
      items(articles, key = { "adm_art_${it.id}" }) { art ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(art.title, fontWeight = FontWeight.Bold)
              Text(ArticleCategory.safeValueOf(art.category).labelBn, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { viewModel.deleteArticleAdmin(art.id) }) {
              Icon(Icons.Filled.Delete, contentDescription = "পোস্ট মুছুন", tint = MaterialTheme.colorScheme.error)
            }
          }
        }
      }
    }

    // Add Home Banner
    item {
      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("হোম ব্যানার যোগ করুন", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          OutlinedTextField(value = bannerTitle, onValueChange = { bannerTitle = it }, label = { Text("ব্যানার শিরোনাম *") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = bannerSubtitle, onValueChange = { bannerSubtitle = it }, label = { Text("সাবটাইটেল *") }, modifier = Modifier.fillMaxWidth())
          OutlinedTextField(value = bannerImageUrl, onValueChange = { bannerImageUrl = it }, label = { Text("ইমেজ URL (https://...)") }, modifier = Modifier.fillMaxWidth())
          Button(
            onClick = {
              when {
                bannerTitle.trim().length < 2 ->
                  viewModel.emitMessage("ব্যানার শিরোনাম লিখুন।")
                bannerSubtitle.trim().length < 2 ->
                  viewModel.emitMessage("ব্যানার সাবটাইটেল লিখুন।")
                bannerImageUrl.isNotBlank() && !BanglaUtils.isValidHttpsUrl(bannerImageUrl) ->
                  viewModel.emitMessage("ব্যানার ছবির URL অবশ্যই https:// দিয়ে শুরু হতে হবে।")
                else -> {
                  viewModel.createBannerAdmin(bannerTitle, bannerSubtitle, bannerImageUrl) {
                    bannerTitle = ""
                    bannerSubtitle = ""
                    bannerImageUrl = ""
                  }
                }
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) { Text("ব্যানার যোগ করুন") }
        }
      }
    }

    if (banners.isNotEmpty()) {
      item {
        Text("সক্রিয় ব্যানার (${BanglaUtils.toBanglaDigits(banners.size)})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      }
      items(banners, key = { "adm_ban_${it.id}" }) { b ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(b.title, fontWeight = FontWeight.Bold)
              Text(b.subtitle, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { viewModel.deleteBannerAdmin(b.id) }) {
              Icon(Icons.Filled.Delete, contentDescription = "ব্যানার মুছুন", tint = MaterialTheme.colorScheme.error)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AdminReportsLogsRolesTab(
  myRole: UserRole,
  allUsers: List<UserProfile>,
  reports: List<com.example.model.AbuseReport>,
  volunteers: List<com.example.model.VolunteerApplication>,
  auditLogs: List<com.example.model.AuditLog>,
  adminRoles: List<com.example.model.AdminRoleRecord>,
  viewModel: BloodConnectViewModel,
) {
  var targetUid by remember { mutableStateOf("") }
  var targetEmail by remember { mutableStateOf("") }
  var selectedRole by remember { mutableStateOf(UserRole.MODERATOR) }

  LazyColumn(
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (myRole == UserRole.SUPER_ADMIN) {
      item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("অ্যাডমিন ও রোল ব্যবস্থাপনা (সুপার অ্যাডমিন)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (allUsers.isNotEmpty()) {
              Text("সদস্য তালিকা থেকে নির্বাচন করুন:", style = MaterialTheme.typography.labelMedium)
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                allUsers.take(25).forEach { u ->
                  FilterChip(
                    selected = targetUid == u.userId,
                    onClick = {
                      targetUid = u.userId
                      targetEmail = u.email
                    },
                    label = { Text("${u.displayName} (${u.email})") },
                  )
                }
              }
            }
            OutlinedTextField(value = targetUid, onValueChange = { targetUid = it }, label = { Text("ব্যবহারকারীর UID *") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = targetEmail, onValueChange = { targetEmail = it }, label = { Text("ব্যবহারকারীর ইমেইল *") }, modifier = Modifier.fillMaxWidth())
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              UserRole.entries.forEach { role ->
                FilterChip(selected = selectedRole == role, onClick = { selectedRole = role }, label = { Text(role.labelBn) })
              }
            }
            Button(
              onClick = {
                when {
                  targetUid.trim().length < 4 ->
                    viewModel.emitMessage("সঠিক User UID নির্বাচন বা প্রদান করুন।")
                  !targetEmail.contains("@") ->
                    viewModel.emitMessage("সঠিক ইমেইল ঠিকানা দিন।")
                  else -> {
                    viewModel.assignRoleAdmin(targetUid, targetEmail, selectedRole) {
                      targetUid = ""
                      targetEmail = ""
                    }
                  }
                }
              },
              modifier = Modifier.fillMaxWidth(),
            ) { Text("রোল নির্ধারণ করুন") }
            if (adminRoles.isNotEmpty()) {
              Text("বর্তমান রোলসমূহ:", style = MaterialTheme.typography.labelMedium)
              adminRoles.forEach { ar ->
                Text("• ${ar.email}: ${UserRole.safeValueOf(ar.role).labelBn}", style = MaterialTheme.typography.bodySmall)
              }
            }
          }
        }
      }
    }

    item {
      Text("রিপোর্টসমূহ (${BanglaUtils.toBanglaDigits(reports.size)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    if (reports.isEmpty()) {
      item {
        Text(
          text = "কোনো অভিযোগ বা স্প্যাম রিপোর্ট নেই।",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(reports, key = { "rep_${it.id}" }) { rep ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${rep.targetType} (${rep.targetId}) • ${StatusLabelsBn.reportStatus(rep.reportStatus)}", fontWeight = FontWeight.Bold)
            Text("${rep.reason}: ${rep.details}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { viewModel.updateReportStatusAdmin(rep.id, "REVIEWED") },
                enabled = rep.reportStatus != "REVIEWED" && rep.reportStatus != "RESOLVED",
              ) { Text("পর্যালোচিত") }
              Button(
                onClick = { viewModel.updateReportStatusAdmin(rep.id, "RESOLVED") },
                enabled = rep.reportStatus != "RESOLVED",
              ) { Text("সমাধান") }
            }
          }
        }
      }
    }

    item {
      Text("স্বেচ্ছাসেবক আবেদন (${BanglaUtils.toBanglaDigits(volunteers.size)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    if (volunteers.isEmpty()) {
      item {
        Text(
          text = "কোনো স্বেচ্ছাসেবক আবেদন জমা পড়েনি।",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(volunteers, key = { "vol_${it.id}" }) { vol ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${vol.fullName} • ${StatusLabelsBn.volunteerStatus(vol.approvalStatus)}", fontWeight = FontWeight.Bold)
            Text("${vol.upazila} • ${vol.skills} • ${BanglaUtils.toBanglaDigits(vol.phone)}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              Button(
                onClick = { viewModel.updateVolunteerApprovalAdmin(vol.id, "APPROVED") },
                enabled = vol.approvalStatus != "APPROVED",
              ) { Text("অনুমোদন") }
              OutlinedButton(
                onClick = { viewModel.updateVolunteerApprovalAdmin(vol.id, "REJECTED") },
                enabled = vol.approvalStatus != "REJECTED",
              ) { Text("বাতিল") }
            }
          }
        }
      }
    }

    item {
      Text("কার্যক্রম অডিট লগ (${BanglaUtils.toBanglaDigits(auditLogs.size)})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
    if (auditLogs.isEmpty()) {
      item {
        Text(
          text = "এখনো কোনো অডিট লগ রেকর্ড হয়নি।",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      items(auditLogs.take(30), key = { "log_${it.id}" }) { log ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(10.dp)) {
            Text("${log.action} • ${log.targetCollection}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text("${log.summary} (${log.actorEmail})", style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
  }
}

