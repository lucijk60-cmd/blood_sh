package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.BloodRequest
import com.example.model.DonorProfile
import com.example.model.DonorResponseStatus
import com.example.model.PreferredContactMethod
import com.example.model.PrivateContact
import com.example.model.RequestStatus
import com.example.model.UrgencyLevel
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.components.BloodGroupBadge
import com.example.ui.components.BloodGroupFilterRow
import com.example.ui.components.BloodRequestCard
import com.example.ui.components.DonorCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MedicalDisclaimerBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusUrgentBg
import com.example.ui.theme.StatusUrgentRed
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.theme.StatusWarningAmber
import com.example.ui.theme.StatusWarningBg
import com.example.ui.viewmodel.BloodConnectViewModel
import com.example.util.BangladeshLocations
import com.example.util.BanglaUtils
import com.example.util.IntentUtils
import com.example.util.UiState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun BloodRequestsScreen(
  requestsState: UiState<List<BloodRequest>>,
  myRequests: List<BloodRequest>,
  onOpenRequestDetail: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var selectedBloodGroup by remember { mutableStateOf<String?>(null) }
  var selectedStatus by remember { mutableStateOf<String?>(null) }
  var showMineOnly by remember { mutableStateOf(false) }

  val baseList = if (showMineOnly) {
    myRequests
  } else {
    (requestsState as? UiState.Success)?.data ?: emptyList()
  }

  val filtered = remember(baseList, searchQuery, selectedBloodGroup, selectedStatus) {
    baseList.filter { req ->
      val matchBg = selectedBloodGroup == null || req.bloodGroup == selectedBloodGroup
      val matchStatus = selectedStatus == null || req.status == selectedStatus
      val q = searchQuery.trim()
      val matchQ = q.isEmpty() ||
        req.patientName.contains(q, ignoreCase = true) ||
        req.hospitalName.contains(q, ignoreCase = true) ||
        req.upazila.contains(q, ignoreCase = true) ||
        req.locationDetail.contains(q, ignoreCase = true)
      matchBg && matchStatus && matchQ
    }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Text(
        text = "রক্তের অনুরোধসমূহ",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
      )
      Spacer(modifier = Modifier.height(8.dp))
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("হাসপাতাল, এলাকা বা রোগীর নাম লিখুন...") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("requests_search_input"),
      )
    }

    item {
      BloodGroupFilterRow(
        selectedGroup = selectedBloodGroup,
        onSelectGroup = { selectedBloodGroup = it },
      )
    }

    item {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = showMineOnly,
          onClick = { showMineOnly = !showMineOnly },
          label = { Text("আমার অনুরোধ (${BanglaUtils.toBanglaDigits(myRequests.size)})") },
          modifier = Modifier.testTag("filter_my_requests"),
        )
        FilterChip(
          selected = selectedStatus == null,
          onClick = { selectedStatus = null },
          label = { Text("সব অবস্থা") },
        )
        RequestStatus.entries.forEach { st ->
          FilterChip(
            selected = selectedStatus == st.raw,
            onClick = { selectedStatus = if (selectedStatus == st.raw) null else st.raw },
            label = { Text(st.labelBn) },
          )
        }
      }
    }

    if (!showMineOnly && requestsState is UiState.Loading) {
      item {
        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
          CircularProgressIndicator()
        }
      }
    } else if (!showMineOnly && requestsState is UiState.Error) {
      item {
        Text(text = requestsState.message, color = MaterialTheme.colorScheme.error)
      }
    } else if (filtered.isEmpty()) {
      item {
        EmptyStateView(
          title = "কোনো অনুরোধ পাওয়া যায়নি",
          subtitle = "ফিল্টার পরিবর্তন করে দেখুন অথবা নতুন রক্তের অনুরোধ করুন।",
        )
      }
    } else {
      items(filtered, key = { it.id }) { req ->
        BloodRequestCard(request = req, onClick = { onOpenRequestDetail(req.id) })
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateRequestScreen(
  viewModel: BloodConnectViewModel,
  onRequestCreated: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
  val profile by viewModel.myProfile.collectAsStateWithLifecycle()

  var patientName by remember { mutableStateOf("") }
  var bloodGroup by remember { mutableStateOf("O+") }
  var unitsText by remember { mutableStateOf("১") }
  var hospitalName by remember { mutableStateOf("") }
  var district by remember { mutableStateOf(BangladeshLocations.districts.first()) }
  var upazila by remember { mutableStateOf(BangladeshLocations.cumillaUpazilas.first()) }
  var locationDetail by remember { mutableStateOf("") }
  var requiredDateTimeText by remember { mutableStateOf("এখনই জরুরি প্রয়োজন") }
  var pickedDateMillis by remember { mutableStateOf<Long?>(null) }
  var showDatePicker by remember { mutableStateOf(false) }
  var contactPhone by remember { mutableStateOf("") }
  var phoneHydrated by remember { mutableStateOf(false) }
  var sharePhonePublicly by remember { mutableStateOf(true) }
  var urgencyLevel by remember { mutableStateOf(UrgencyLevel.EMERGENCY) }
  var medicalNotes by remember { mutableStateOf("") }
  var validationError by remember { mutableStateOf<String?>(null) }
  var draftRequestId by remember { mutableStateOf(viewModel.newDraftRequestId()) }

  LaunchedEffect(profile?.phone) {
    val profilePhone = profile?.phone.orEmpty()
    if (!phoneHydrated && profilePhone.isNotBlank()) {
      contactPhone = profilePhone
      phoneHydrated = true
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = "রক্তের জরুরি অনুরোধ করুন",
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = "বাংলা বা ইংরেজি যেকোনো সংখ্যা ব্যবহার করতে পারেন (যেমন: ১ বা 1, ০১৭...)।",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    OutlinedTextField(
      value = patientName,
      onValueChange = { patientName = it },
      label = { Text("রোগীর নাম *") },
      singleLine = true,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("create_patient_name"),
    )

    Text(text = "প্রয়োজনীয় রক্তের গ্রুপ *", style = MaterialTheme.typography.labelLarge)
    BloodGroupFilterRow(
      selectedGroup = bloodGroup,
      onSelectGroup = { if (it != null) bloodGroup = it },
      includeAllChip = false,
    )

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
      OutlinedTextField(
        value = unitsText,
        onValueChange = { unitsText = it },
        label = { Text("ব্যাগ সংখ্যা *") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        singleLine = true,
        modifier = Modifier
          .weight(1f)
          .testTag("create_units_input"),
      )
      OutlinedTextField(
        value = requiredDateTimeText,
        onValueChange = {
          requiredDateTimeText = it
          pickedDateMillis = null
        },
        label = { Text("কখন প্রয়োজন *") },
        trailingIcon = {
          IconButton(onClick = { showDatePicker = true }) {
            Icon(Icons.Filled.DateRange, contentDescription = "তারিখ নির্বাচন করুন")
          }
        },
        singleLine = true,
        modifier = Modifier
          .weight(1.7f)
          .testTag("create_datetime_input"),
      )
    }
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      listOf("এখনই জরুরি প্রয়োজন", "আজকের মধ্যে", "আগামীকাল সকাল").forEach { preset ->
        FilterChip(
          selected = requiredDateTimeText == preset,
          onClick = {
            requiredDateTimeText = preset
            pickedDateMillis = null
          },
          label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
        )
      }
      FilterChip(
        selected = pickedDateMillis != null,
        onClick = { showDatePicker = true },
        label = { Text("ক্যালেন্ডার তারিখ", style = MaterialTheme.typography.labelSmall) },
      )
    }

    if (showDatePicker) {
      val datePickerState = rememberDatePickerState()
      DatePickerDialog(
        onDismissRequest = { showDatePicker = false },
        confirmButton = {
          TextButton(
            onClick = {
              datePickerState.selectedDateMillis?.let { ms ->
                val todayStartUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                  timeInMillis = System.currentTimeMillis()
                  set(Calendar.HOUR_OF_DAY, 0)
                  set(Calendar.MINUTE, 0)
                  set(Calendar.SECOND, 0)
                  set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                if (ms < todayStartUtc) {
                  validationError = "অতীতের তারিখ নির্বাচন করা যাবে না। আজ বা পরবর্তী তারিখ দিন।"
                } else {
                  val formatted = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                  }.format(Date(ms))
                  requiredDateTimeText = BanglaUtils.toBanglaDigits(formatted)
                  pickedDateMillis = ms
                  validationError = null
                }
              }
              showDatePicker = false
            }
          ) { Text("নির্বাচন") }
        },
        dismissButton = {
          TextButton(onClick = { showDatePicker = false }) { Text("বাতিল") }
        },
      ) {
        DatePicker(state = datePickerState)
      }
    }

    Text(text = "জরুরি মাত্রা *", style = MaterialTheme.typography.labelLarge)
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      UrgencyLevel.entries.forEach { level ->
        FilterChip(
          selected = urgencyLevel == level,
          onClick = { urgencyLevel = level },
          label = { Text(level.labelBn) },
        )
      }
    }

    OutlinedTextField(
      value = hospitalName,
      onValueChange = { hospitalName = it },
      label = { Text("হাসপাতাল বা ক্লিনিকের নাম *") },
      singleLine = true,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("create_hospital_input"),
    )
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      BangladeshLocations.commonHospitals.forEach { hosp ->
        FilterChip(
          selected = hospitalName == hosp,
          onClick = { hospitalName = hosp },
          label = { Text(hosp, style = MaterialTheme.typography.labelSmall) },
        )
      }
    }

    Text(text = "উপজেলা নির্বাচন *", style = MaterialTheme.typography.labelLarge)
    Row(
      modifier = Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      BangladeshLocations.cumillaUpazilas.forEach { up ->
        FilterChip(
          selected = upazila == up,
          onClick = { upazila = up },
          label = { Text(up) },
        )
      }
    }

    OutlinedTextField(
      value = district,
      onValueChange = { district = it },
      label = { Text("জেলা *") },
      singleLine = true,
      modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
      value = locationDetail,
      onValueChange = { locationDetail = it },
      label = { Text("ওয়ার্ড / নির্দিষ্ট ঠিকানা *") },
      singleLine = true,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("create_location_input"),
    )

    OutlinedTextField(
      value = contactPhone,
      onValueChange = {
        contactPhone = it
        phoneHydrated = true
      },
      label = { Text("যোগাযোগের মোবাইল নম্বর *") },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
      singleLine = true,
      modifier = Modifier
        .fillMaxWidth()
        .testTag("create_phone_input"),
    )

    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      shape = MaterialTheme.shapes.small,
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("মোবাইল নম্বর অনুরোধে প্রকাশ করুন", style = MaterialTheme.typography.titleSmall)
          Text(
            text = if (sharePhonePublicly) "সদস্যরা সরাসরি কল করতে পারবেন।" else "নম্বর গোপন থাকবে; দাতারা ইন-অ্যাপ রেসপন্স করবেন।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = sharePhonePublicly,
          onCheckedChange = { sharePhonePublicly = it },
        )
      }
    }

    OutlinedTextField(
      value = medicalNotes,
      onValueChange = { medicalNotes = it },
      label = { Text("রোগের বিবরণ / হিমোগ্লোবিন / নোট (ঐচ্ছিক)") },
      minLines = 2,
      maxLines = 4,
      modifier = Modifier.fillMaxWidth(),
    )

    if (validationError != null) {
      Text(
        text = validationError!!,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall,
      )
    }

    Button(
      onClick = {
        val units = BanglaUtils.parsePositiveInt(unitsText)
        val cleanPhone = BanglaUtils.sanitizePhone(contactPhone)
        when {
          patientName.trim().length < 2 -> validationError = "রোগীর নাম কমপক্ষে ২ অক্ষরের লিখুন।"
          units == null || units !in 1..10 -> validationError = "ব্যাগ সংখ্যা ১ থেকে ১০ এর মধ্যে লিখুন।"
          hospitalName.trim().length < 2 -> validationError = "হাসপাতালের নাম লিখুন।"
          district.trim().length < 2 -> validationError = "জেলার নাম লিখুন।"
          locationDetail.trim().length < 2 -> validationError = "ওয়ার্ড বা নির্দিষ্ট ঠিকানা লিখুন।"
          requiredDateTimeText.trim().length < 2 -> validationError = "প্রয়োজনের সময় লিখুন।"
          !BanglaUtils.isValidBangladeshPhone(cleanPhone) -> validationError = "সঠিক ১১ ডিজিটের মোবাইল নম্বর দিন (যেমন: 017XXXXXXXX)।"
          else -> {
            validationError = null
            viewModel.createBloodRequest(
              patientName = patientName,
              bloodGroup = bloodGroup,
              unitsInput = unitsText,
              hospitalName = hospitalName,
              district = district,
              upazila = upazila,
              locationDetail = locationDetail,
              requiredDateTimeText = requiredDateTimeText,
              requiredAtMillis = BanglaUtils.resolveRequiredAtMillis(requiredDateTimeText, pickedDateMillis),
              contactPhone = contactPhone,
              sharePhonePublicly = sharePhonePublicly,
              urgencyLevel = urgencyLevel,
              medicalNotes = medicalNotes,
              draftRequestId = draftRequestId,
              onSuccess = { createdId ->
                draftRequestId = viewModel.newDraftRequestId()
                onRequestCreated(createdId)
              },
            )
          }
        }
      },
      enabled = !isBusy,
      modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .testTag("submit_blood_request_button"),
    ) {
      if (isBusy) {
        CircularProgressIndicator(
          modifier = Modifier.size(22.dp),
          color = MaterialTheme.colorScheme.onPrimary,
          strokeWidth = 2.dp,
        )
      } else {
        Text("রক্তের অনুরোধ জমা দিন", fontWeight = FontWeight.Bold)
      }
    }

    Spacer(modifier = Modifier.height(16.dp))
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestDetailScreen(
  requestId: String,
  viewModel: BloodConnectViewModel,
  allDonors: List<DonorProfile>,
  myRole: UserRole,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val requestState by viewModel.observeRequestDetailState(requestId)
    .collectAsStateWithLifecycle(initialValue = UiState.Loading)
  val loadedRequest = (requestState as? UiState.Success)?.data
  val myResponse by viewModel.observeMyResponseForRequest(requestId).collectAsStateWithLifecycle(initialValue = null)
  val isOwner = loadedRequest?.userId == viewModel.currentUserId
  val ownerResponses by viewModel.observeResponsesForMyRequest(requestId, loadedRequest?.userId ?: "")
    .collectAsStateWithLifecycle(initialValue = emptyList())

  var privateDetails by remember { mutableStateOf<PrivateContact?>(null) }
  var showEditDialog by remember { mutableStateOf(false) }
  var showReportDialog by remember { mutableStateOf(false) }
  var selectedMatchingDonor by remember { mutableStateOf<DonorProfile?>(null) }
  var responseNote by remember { mutableStateOf("") }

  LaunchedEffect(loadedRequest?.id, isOwner, myRole) {
    if (loadedRequest != null && (isOwner || myRole.hasAdminAccess())) {
      privateDetails = viewModel.loadPrivateRequestDetails(requestId)
    } else {
      privateDetails = null
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("অনুরোধের বিস্তারিত") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান")
          }
        },
        actions = {
          loadedRequest?.let { r ->
            IconButton(
              onClick = {
                val shareText = buildString {
                  appendLine("জরুরি ${r.bloodGroup} রক্তের প্রয়োজন!")
                  appendLine("রোগী: ${r.patientName} (${BanglaUtils.toBanglaDigits(r.unitsRequired)} ব্যাগ)")
                  appendLine("হাসপাতাল: ${r.hospitalName}")
                  appendLine("ঠিকানা: ${r.locationDetail}, ${r.upazila}, ${r.district}")
                  appendLine("সময়: ${r.requiredDateTimeText}")
                  if (r.sharePhonePublicly && r.contactPhone.isNotBlank()) {
                    appendLine("যোগাযোগ: ${r.contactPhone}")
                  }
                  appendLine("অ্যাপ লিংক: bloodconnect://request/${r.id}")
                }
                IntentUtils.safeShareText(
                  context = context,
                  subject = "জরুরি ${r.bloodGroup} রক্তের অনুরোধ",
                  text = shareText,
                  chooserTitle = "রক্তের অনুরোধ শেয়ার করুন",
                ) { viewModel.emitMessage(it) }
              },
              modifier = Modifier.testTag("share_request_button"),
            ) {
              Icon(Icons.Filled.Share, contentDescription = "অনুরোধ শেয়ার করুন")
            }
            IconButton(onClick = { showReportDialog = true }, modifier = Modifier.testTag("report_request_button")) {
              Icon(Icons.Filled.Flag, contentDescription = "অভিযোগ বা স্প্যাম রিপোর্ট")
            }
          }
        },
      )
    },
  ) { innerPadding ->
    when (val state = requestState) {
      is UiState.Loading -> {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator()
        }
        return@Scaffold
      }
      is UiState.Error -> {
        Column(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          EmptyStateView(
            title = "অনুরোধ লোড করা যায়নি",
            subtitle = state.message,
          )
          Spacer(modifier = Modifier.height(12.dp))
          Button(onClick = onBack) {
            Text("ফিরে যান")
          }
        }
        return@Scaffold
      }
      is UiState.Success -> {
        val req = state.data
        if (req == null) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .padding(innerPadding)
              .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            EmptyStateView(
              title = "অনুরোধটি পাওয়া যায়নি বা মুছে ফেলা হয়েছে",
              subtitle = "অনুরোধটি বাতিল বা অপসারণ করা হয়ে থাকতে পারে।",
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onBack, modifier = Modifier.testTag("not_found_back_button")) {
              Text("তালিকায় ফিরে যান")
            }
          }
          return@Scaffold
        }

        val statusEnum = RequestStatus.safeValueOf(req.status)
        val verifyEnum = VerificationStatus.safeValueOf(req.verificationStatus)
        val isTerminal = statusEnum == RequestStatus.FULFILLED || statusEnum == RequestStatus.CANCELLED
        val isExpired = BanglaUtils.isExpiredRequest(req.requiredAtMillis, req.status)
        val matchingDonors = remember(req, allDonors) {
          viewModel.findSmartMatchingDonors(req, allDonors)
        }

        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
          contentPadding = PaddingValues(16.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (isExpired) {
            item {
              Card(colors = CardDefaults.cardColors(containerColor = StatusWarningBg)) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(Icons.Filled.Warning, contentDescription = null, tint = StatusWarningAmber)
                  Text(
                    text = "সতর্কতা: এই অনুরোধটির নির্ধারিত সময় অতিক্রান্ত হয়েছে। যোগাযোগের আগে বর্তমান অবস্থা নিশ্চিত হয়ে নিন।",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusWarningAmber,
                  )
                }
              }
            }
          }

          item {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              shape = MaterialTheme.shapes.large,
            ) {
              Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BloodGroupBadge(req.bloodGroup)
                    StatusPill(
                      text = statusEnum.labelBn,
                      containerColor = if (statusEnum == RequestStatus.URGENT) StatusUrgentBg else StatusWarningBg,
                      contentColor = if (statusEnum == RequestStatus.URGENT) StatusUrgentRed else StatusWarningAmber,
                    )
                  }
                  StatusPill(
                    text = verifyEnum.labelBn,
                    containerColor = if (verifyEnum == VerificationStatus.VERIFIED) StatusVerifiedBg else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (verifyEnum == VerificationStatus.VERIFIED) StatusVerifiedGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                Text(
                  text = "রোগী: ${req.patientName}",
                  style = MaterialTheme.typography.headlineSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "প্রয়োজন: ${BanglaUtils.toBanglaDigits(req.unitsRequired)} ব্যাগ • ${UrgencyLevel.safeValueOf(req.urgencyLevel).labelBn}",
                  style = MaterialTheme.typography.titleSmall,
                  color = MaterialTheme.colorScheme.primary,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Filled.LocalHospital, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(req.hospitalName, style = MaterialTheme.typography.bodyLarge)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("${req.locationDetail}, ${req.upazila}, ${req.district}", style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(req.requiredDateTimeText, style = MaterialTheme.typography.bodyMedium)
                }

                val visibleMedicalNotes = if (isOwner || myRole.hasAdminAccess()) {
                  privateDetails?.medicalNotes?.takeIf { it.isNotBlank() } ?: req.medicalNotes
                } else {
                  ""
                }
                if (visibleMedicalNotes.isNotBlank()) {
                  Text(
                    text = "মেডিকেল নোট: $visibleMedicalNotes",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                val allowPublicCall = !isTerminal &&
                  verifyEnum != VerificationStatus.REJECTED &&
                  req.sharePhonePublicly &&
                  req.contactPhone.isNotBlank()
                val visiblePhone = when {
                  allowPublicCall -> req.contactPhone
                  (isOwner || myRole.hasAdminAccess()) && !privateDetails?.phoneNumber.isNullOrBlank() ->
                    privateDetails?.phoneNumber
                  else -> null
                }

                if (visiblePhone != null) {
                  Button(
                    onClick = { IntentUtils.safeDial(context, visiblePhone) { viewModel.emitMessage(it) } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                  ) {
                    Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("কল করুন: ${BanglaUtils.toBanglaDigits(visiblePhone)}")
                  }
                } else {
                  Text(
                    text = "গোপনীয়তা সেটিংস অনুযায়ী নম্বর সংরক্ষিত রয়েছে। নিচের বোতামের মাধ্যমে রক্তদানের সম্মতি জানান।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          // Request History & Audit Summary
          item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("অনুরোধের ইতিহাস ও অবস্থা", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                Text("তৈরি হয়েছে: ${BanglaUtils.formatTimestampBn(req.createdAt)}", style = MaterialTheme.typography.bodySmall)
                Text("সর্বশেষ আপডেট: ${BanglaUtils.formatTimestampBn(req.updatedAt)}", style = MaterialTheme.typography.bodySmall)
                Text("অবস্থা: ${statusEnum.labelBn} • যাচাই: ${verifyEnum.labelBn}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
          }

          // Owner actions
          if (isOwner && !isTerminal) {
            item {
              Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text("আপনার অনুরোধ পরিচালনা", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                      onClick = { viewModel.updateRequestStatus(req.id, RequestStatus.FULFILLED) },
                      colors = ButtonDefaults.buttonColors(containerColor = StatusVerifiedGreen),
                      modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("mark_fulfilled_button"),
                    ) {
                      Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("রক্ত পাওয়া গেছে")
                    }
                    if (verifyEnum != VerificationStatus.REJECTED) {
                      OutlinedButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("edit_request_button"),
                      ) {
                        Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (verifyEnum == VerificationStatus.VERIFIED) "নোট সম্পাদনা" else "সম্পাদনা")
                      }
                    }
                  }
                  OutlinedButton(
                    onClick = { viewModel.updateRequestStatus(req.id, RequestStatus.CANCELLED) },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("cancel_request_button"),
                  ) {
                    Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("অনুরোধ বাতিল করুন")
                  }
                }
              }
            }
          }

          // Admin verification quick bar
          if (myRole.hasAdminAccess()) {
            val adminCanModify = !isTerminal || myRole == UserRole.SUPER_ADMIN
            item {
              Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Verified, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("অ্যাডমিন যাচাইকরণ", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                  }
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                      onClick = { viewModel.verifyRequestAdmin(req.id, VerificationStatus.VERIFIED) },
                      enabled = adminCanModify && verifyEnum != VerificationStatus.VERIFIED,
                      modifier = Modifier.weight(1f).testTag("admin_verify_button"),
                    ) {
                      Text(if (verifyEnum == VerificationStatus.VERIFIED) "যাচাইকৃত" else "যাচাই অনুমোদন")
                    }
                    OutlinedButton(
                      onClick = { viewModel.verifyRequestAdmin(req.id, VerificationStatus.REJECTED) },
                      enabled = adminCanModify && verifyEnum != VerificationStatus.REJECTED,
                      modifier = Modifier.weight(1f).testTag("admin_reject_button"),
                    ) {
                      Text(if (verifyEnum == VerificationStatus.REJECTED) "প্রত্যাখ্যাত" else "প্রত্যাখ্যান")
                    }
                  }
                  if (!adminCanModify) {
                    Text(
                      text = "সম্পন্ন বা বাতিল অনুরোধ কেবল সুপার অ্যাডমিন পরিবর্তন করতে পারবেন।",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                  }
                }
              }
            }
          }

          // Donor Response section (for non-owners when verified and active)
          if (!isOwner && verifyEnum == VerificationStatus.VERIFIED && (statusEnum == RequestStatus.ACTIVE || statusEnum == RequestStatus.URGENT)) {
            item {
              Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  Text("রক্তদাতা হিসেবে সাড়া দিন", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                  if (myResponse != null) {
                    Text(
                      text = "আপনার বর্তমান অবস্থা: ${DonorResponseStatus.safeValueOf(myResponse?.responseStatus).labelBn}",
                      style = MaterialTheme.typography.bodySmall,
                      color = StatusVerifiedGreen,
                      fontWeight = FontWeight.SemiBold,
                    )
                  }
                  OutlinedTextField(
                    value = responseNote,
                    onValueChange = { responseNote = it },
                    label = { Text("সংক্ষিপ্ত বার্তা / যোগাযোগের সময় (ঐচ্ছিক)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    Button(
                      onClick = { viewModel.submitDonorResponse(req, DonorResponseStatus.AVAILABLE, responseNote) },
                      modifier = Modifier.testTag("respond_available_button"),
                    ) { Text("রক্তদানে প্রস্তুত") }
                    OutlinedButton(
                      onClick = { viewModel.submitDonorResponse(req, DonorResponseStatus.CONTACT_ME, responseNote) },
                      modifier = Modifier.testTag("respond_contact_button"),
                    ) { Text("যোগাযোগ করুন") }
                    OutlinedButton(
                      onClick = { viewModel.submitDonorResponse(req, DonorResponseStatus.UNAVAILABLE, responseNote) },
                    ) { Text("সম্ভব নয়") }
                  }
                }
              }
            }
          }

          // Owner sees responses from donors
          if (isOwner) {
            item {
              Text(
                text = "রক্তদাতাদের সাড়া (${BanglaUtils.toBanglaDigits(ownerResponses.size)})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
            }
            if (ownerResponses.isEmpty()) {
              item {
                Text(
                  text = "এখনো কোনো রক্তদাতা সাড়া দেননি।",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            } else {
              items(ownerResponses, key = { it.id }) { resp ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                  Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Text("${resp.donorName} (${resp.bloodGroup})", fontWeight = FontWeight.Bold)
                      Text(
                        DonorResponseStatus.safeValueOf(resp.responseStatus).labelBn,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium,
                      )
                    }
                    if (resp.note.isNotBlank()) {
                      Spacer(modifier = Modifier.height(4.dp))
                      Text(resp.note, style = MaterialTheme.typography.bodySmall)
                    }
                  }
                }
              }
            }
          }

          // Smart Blood Matching List
          item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "সম্ভাব্য উপযুক্ত রক্তদাতা (${BanglaUtils.toBanglaDigits(matchingDonors.size)})",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(6.dp))
            MedicalDisclaimerBanner()
          }

          if (matchingDonors.isEmpty()) {
            item {
              Text(
                text = "এই মুহূর্তে তালিকাভুক্ত প্রস্তুত ডোনার পাওয়া যায়নি। ডোনার ডিরেক্টরি দেখুন।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          } else {
            items(matchingDonors.take(10), key = { "match_${it.id}" }) { donor ->
              DonorCard(
                donor = donor,
                onClick = { selectedMatchingDonor = donor },
              )
            }
          }
        }

        if (showEditDialog) {
          val currentNotes = privateDetails?.medicalNotes?.takeIf { it.isNotBlank() } ?: req.medicalNotes
          EditRequestDialog(
            request = req,
            initialNotes = currentNotes,
            onDismiss = { showEditDialog = false },
            onSave = { pName, units, hosp, loc, dt, notes, urg ->
              viewModel.editRequestDetails(req.id, pName, units, hosp, loc, dt, notes, urg) {
                showEditDialog = false
              }
            },
          )
        }

        if (showReportDialog) {
          ReportAbuseDialog(
            onDismiss = { showReportDialog = false },
            onSubmit = { reason, details ->
              viewModel.submitAbuseReport("REQUEST", req.id, reason, details) {
                showReportDialog = false
              }
            },
          )
        }

        selectedMatchingDonor?.let { donor ->
          AlertDialog(
            onDismissRequest = { selectedMatchingDonor = null },
            title = { Text("${donor.fullName} (${donor.bloodGroup})") },
            text = {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("উপজেলা: ${donor.upazila}")
                Text("ঠিকানা: ${donor.specificLocation}")
                Text("মোট রক্তদান: ${BanglaUtils.toBanglaDigits(donor.totalDonations)} বার")
                Text("যোগাযোগ মাধ্যম: ${PreferredContactMethod.safeValueOf(donor.preferredContactMethod).labelBn}")
                if (donor.verifiedDonor) {
                  Text("সংগঠন দ্বারা যাচাইকৃত রক্তদাতা", color = StatusVerifiedGreen, fontWeight = FontWeight.SemiBold)
                }
                if (donor.showPhonePublicly && donor.publicPhone.isNotBlank()) {
                  Text("ফোন: ${BanglaUtils.toBanglaDigits(donor.publicPhone)}", fontWeight = FontWeight.Medium)
                } else {
                  Text(
                    text = "গোপনীয়তা সেটিংস অনুযায়ী মোবাইল নম্বর গোপন রাখা হয়েছে।",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            },
            confirmButton = {
              if (donor.showPhonePublicly && donor.publicPhone.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  OutlinedButton(
                    onClick = { IntentUtils.safeOpenWhatsApp(context, donor.publicPhone) { viewModel.emitMessage(it) } },
                  ) {
                    Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("WhatsApp")
                  }
                  Button(
                    onClick = { IntentUtils.safeDial(context, donor.publicPhone) { viewModel.emitMessage(it) } },
                  ) {
                    Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("কল করুন")
                  }
                }
              }
            },
            dismissButton = {
              TextButton(onClick = { selectedMatchingDonor = null }) { Text("বন্ধ করুন") }
            },
          )
        }
      }
    }
  }
}

@Composable
private fun EditRequestDialog(
  request: BloodRequest,
  initialNotes: String,
  onDismiss: () -> Unit,
  onSave: (String, String, String, String, String, String, UrgencyLevel) -> Unit,
) {
  val isVerifiedLocked = request.verificationStatus == VerificationStatus.VERIFIED.raw
  var patientName by remember { mutableStateOf(request.patientName) }
  var units by remember { mutableStateOf(request.unitsRequired.toString()) }
  var hospital by remember { mutableStateOf(request.hospitalName) }
  var location by remember { mutableStateOf(request.locationDetail) }
  var dt by remember { mutableStateOf(request.requiredDateTimeText) }
  var notes by remember { mutableStateOf(initialNotes) }
  var urgency by remember { mutableStateOf(UrgencyLevel.safeValueOf(request.urgencyLevel)) }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (isVerifiedLocked) "মেডিকেল নোট সম্পাদনা" else "অনুরোধ সম্পাদনা করুন") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (isVerifiedLocked) {
          Text(
            text = "যাচাইকৃত অনুরোধের রোগী, গ্রুপ, ব্যাগ, হাসপাতাল ও সময় পরিবর্তনযোগ্য নয়; কেবল মেডিকেল নোট আপডেট করা যাবে।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        OutlinedTextField(value = patientName, onValueChange = { patientName = it }, enabled = !isVerifiedLocked, label = { Text("রোগীর নাম *") })
        OutlinedTextField(value = units, onValueChange = { units = it }, enabled = !isVerifiedLocked, label = { Text("ব্যাগ সংখ্যা (১-১০) *") })
        Text("জরুরি মাত্রা *", style = MaterialTheme.typography.labelMedium)
        Row(
          modifier = Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          UrgencyLevel.entries.forEach { lvl ->
            FilterChip(
              selected = urgency == lvl,
              enabled = !isVerifiedLocked,
              onClick = { urgency = lvl },
              label = { Text(lvl.labelBn, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
        OutlinedTextField(value = hospital, onValueChange = { hospital = it }, enabled = !isVerifiedLocked, label = { Text("হাসপাতাল *") })
        OutlinedTextField(value = location, onValueChange = { location = it }, enabled = !isVerifiedLocked, label = { Text("ওয়ার্ড/ঠিকানা *") })
        OutlinedTextField(value = dt, onValueChange = { dt = it }, enabled = !isVerifiedLocked, label = { Text("সময় *") })
        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("নোট") })
        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (isVerifiedLocked) {
            errorText = null
            onSave(request.patientName, request.unitsRequired.toString(), request.hospitalName, request.locationDetail, request.requiredDateTimeText, notes, UrgencyLevel.safeValueOf(request.urgencyLevel))
            return@Button
          }
          val parsedUnits = BanglaUtils.parsePositiveInt(units)
          when {
            patientName.trim().length < 2 -> errorText = "রোগীর নাম কমপক্ষে ২ অক্ষরের লিখুন।"
            parsedUnits == null || parsedUnits !in 1..10 -> errorText = "ব্যাগ সংখ্যা ১ থেকে ১০ এর মধ্যে দিন।"
            hospital.trim().length < 2 -> errorText = "হাসপাতালের নাম লিখুন।"
            location.trim().length < 2 -> errorText = "ওয়ার্ড বা ঠিকানা লিখুন।"
            dt.trim().length < 2 -> errorText = "প্রয়োজনের সময় লিখুন।"
            else -> {
              errorText = null
              onSave(patientName, units, hospital, location, dt, notes, urgency)
            }
          }
        },
      ) {
        Text("সংরক্ষণ")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

@Composable
fun ReportAbuseDialog(
  onDismiss: () -> Unit,
  onSubmit: (String, String) -> Unit,
) {
  var reason by remember { mutableStateOf("ভুয়া বা স্প্যাম অনুরোধ") }
  var details by remember { mutableStateOf("") }
  var errorText by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("অভিযোগ / স্প্যাম রিপোর্ট") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("কারণ *") })
        OutlinedTextField(
          value = details,
          onValueChange = { details = it },
          label = { Text("বিস্তারিত বিবরণ *") },
          minLines = 2,
        )
        if (errorText != null) {
          Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          when {
            reason.trim().length < 3 -> errorText = "অনুগ্রহ করে রিপোর্টের কারণ লিখুন।"
            details.trim().length < 3 -> errorText = "কমপক্ষে ৩ অক্ষরে বিস্তারিত বিবরণ লিখুন।"
            else -> {
              errorText = null
              onSubmit(reason, details)
            }
          }
        },
      ) { Text("পাঠান") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("বাতিল") }
    },
  )
}

