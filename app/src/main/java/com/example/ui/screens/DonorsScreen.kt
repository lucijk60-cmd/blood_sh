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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DonorProfile
import com.example.model.PreferredContactMethod
import com.example.ui.components.BloodGroupFilterRow
import com.example.ui.components.DonorCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MedicalDisclaimerBanner
import com.example.ui.viewmodel.BloodConnectViewModel
import com.example.util.BangladeshLocations
import com.example.util.BanglaUtils
import com.example.util.IntentUtils
import com.example.util.UiState

@Composable
fun FindDonorsScreen(
  donorsState: UiState<List<DonorProfile>>,
  myDonorProfile: DonorProfile?,
  onOpenDonorRegistration: () -> Unit,
  onToggleMyAvailability: (Boolean) -> Unit,
  onReportDonor: (String, String, String) -> Unit = { _, _, _ -> },
  onShowMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedBloodGroup by remember { mutableStateOf<String?>(null) }
  var selectedUpazila by remember { mutableStateOf<String?>(null) }
  var availableOnly by remember { mutableStateOf(true) }
  var selectedDonor by remember { mutableStateOf<DonorProfile?>(null) }
  var reportTargetDonorId by remember { mutableStateOf<String?>(null) }

  val allDonors = (donorsState as? UiState.Success)?.data ?: emptyList()
  val filtered = remember(allDonors, searchQuery, selectedBloodGroup, selectedUpazila, availableOnly) {
    allDonors.filter { d ->
      val matchBg = selectedBloodGroup == null || d.bloodGroup == selectedBloodGroup
      val matchUp = selectedUpazila == null || d.upazila == selectedUpazila
      val matchAvail = !availableOnly || d.available
      val q = searchQuery.trim()
      val matchQ = q.isEmpty() ||
        d.fullName.contains(q, ignoreCase = true) ||
        d.specificLocation.contains(q, ignoreCase = true) ||
        d.upazila.contains(q, ignoreCase = true)
      matchBg && matchUp && matchAvail && matchQ
    }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "রক্তদাতা খুঁজুন",
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
        )
        Button(
          onClick = onOpenDonorRegistration,
          modifier = Modifier.testTag("open_donor_registration_button"),
        ) {
          Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (myDonorProfile == null) "ডোনার নিবন্ধন" else "আমার প্রোফাইল")
        }
      }
    }

    if (myDonorProfile != null) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
          shape = MaterialTheme.shapes.medium,
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "আমার ডোনার স্ট্যাটাস (${myDonorProfile.bloodGroup})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = if (myDonorProfile.available) "আপনি বর্তমানে রক্তদানে প্রস্তুত আছেন" else "আপনি সাময়িক বিরতিতে আছেন",
                style = MaterialTheme.typography.bodySmall,
              )
            }
            Switch(
              checked = myDonorProfile.available,
              onCheckedChange = onToggleMyAvailability,
            )
          }
        }
      }
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("নাম, গ্রাম বা এলাকা দিয়ে খুঁজুন...") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().testTag("donor_search_input"),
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
          selected = availableOnly,
          onClick = { availableOnly = !availableOnly },
          label = { Text("শুধু প্রস্তুত রক্তদাতা") },
        )
        FilterChip(
          selected = selectedUpazila == null,
          onClick = { selectedUpazila = null },
          label = { Text("সব উপজেলা") },
        )
        BangladeshLocations.cumillaUpazilas.take(6).forEach { up ->
          FilterChip(
            selected = selectedUpazila == up,
            onClick = { selectedUpazila = if (selectedUpazila == up) null else up },
            label = { Text(up) },
          )
        }
      }
    }

    item {
      MedicalDisclaimerBanner()
    }

    when (donorsState) {
      UiState.Loading -> {
        item {
          Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
      }
      is UiState.Error -> {
        item {
          Text(text = donorsState.message, color = MaterialTheme.colorScheme.error)
        }
      }
      is UiState.Success -> {
        if (filtered.isEmpty()) {
          item {
            EmptyStateView(
              title = "কোনো তালিকাভুক্ত রক্তদাতা পাওয়া যায়নি",
              subtitle = "সম্মতি প্রদানকারী রক্তদাতা হিসেবে যুক্ত হতে 'ডোনার নিবন্ধন' বাটনে ট্যাপ করুন।",
            )
          }
        } else {
          items(filtered, key = { it.id }) { donor ->
            DonorCard(donor = donor, onClick = { selectedDonor = donor })
          }
        }
      }
    }
  }

  selectedDonor?.let { donor ->
    AlertDialog(
      onDismissRequest = { selectedDonor = null },
      title = { Text("${donor.fullName} (${donor.bloodGroup})") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("অবস্থান: ${donor.specificLocation}, ${donor.upazila}, ${donor.district}")
          Text("মোট রক্তদান: ${BanglaUtils.toBanglaDigits(donor.totalDonations)} বার")
          if (donor.lastDonationDateText.isNotBlank()) {
            Text("সর্বশেষ রক্তদান: ${donor.lastDonationDateText}")
          }
          val daysAgo = BanglaUtils.daysSinceLastDonation(donor.lastDonationAtMillis)
          if (daysAgo != null) {
            Text(
              text = if (daysAgo >= 90L) {
                "সর্বশেষ রক্তদানের ${BanglaUtils.toBanglaDigits(daysAgo)} দিন হয়েছে (প্রাথমিকভাবে ৯০+ দিন পূর্ণ)"
              } else {
                "সর্বশেষ রক্তদানের ${BanglaUtils.toBanglaDigits(daysAgo)} দিন হয়েছে (মেডিকেল বিরতি বিবেচ্য)"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = "যোগাযোগ মাধ্যম: ${PreferredContactMethod.safeValueOf(donor.preferredContactMethod).labelBn}",
          )
          if (donor.showPhonePublicly && donor.publicPhone.isNotBlank()) {
            Text(
              text = "মোবাইল: ${BanglaUtils.toBanglaDigits(donor.publicPhone)}",
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
          } else {
            Text(
              text = "ডোনারের প্রাইভেসি অনুযায়ী মোবাইল নম্বর গোপন রাখা হয়েছে। রক্তের অনুরোধ পোস্ট করলে উপযুক্ত ডোনার সতর্কতা পাবেন।",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      },
      confirmButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (donor.showPhonePublicly && donor.publicPhone.isNotBlank()) {
            if (donor.preferredContactMethod == PreferredContactMethod.WHATSAPP.raw) {
              OutlinedButton(
                onClick = {
                  IntentUtils.safeOpenWhatsApp(context, donor.publicPhone, onShowMessage)
                  selectedDonor = null
                },
              ) {
                Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("WhatsApp")
              }
            }
            Button(
              onClick = {
                IntentUtils.safeDial(context, donor.publicPhone, onShowMessage)
                selectedDonor = null
              },
            ) {
              Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("কল করুন")
            }
          } else {
            TextButton(onClick = { selectedDonor = null }) { Text("বন্ধ করুন") }
          }
        }
      },
      dismissButton = {
        Row {
          TextButton(
            onClick = {
              reportTargetDonorId = donor.id
              selectedDonor = null
            },
          ) {
            Icon(Icons.Filled.Flag, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("রিপোর্ট")
          }
          if (donor.showPhonePublicly && donor.publicPhone.isNotBlank()) {
            TextButton(onClick = { selectedDonor = null }) { Text("বন্ধ") }
          }
        }
      },
    )
  }

  reportTargetDonorId?.let { targetId ->
    ReportAbuseDialog(
      onDismiss = { reportTargetDonorId = null },
      onSubmit = { reason, details ->
        onReportDonor(targetId, reason, details)
        reportTargetDonorId = null
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonorRegistrationScreen(
  viewModel: BloodConnectViewModel,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val existing by viewModel.myDonorProfile.collectAsStateWithLifecycle()
  val profile by viewModel.myProfile.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

  var fullName by remember { mutableStateOf("") }
  var bloodGroup by remember { mutableStateOf("O+") }
  var phone by remember { mutableStateOf("") }
  var district by remember { mutableStateOf(BangladeshLocations.districts.first()) }
  var upazila by remember { mutableStateOf(BangladeshLocations.cumillaUpazilas.first()) }
  var specificLocation by remember { mutableStateOf("") }
  var lastDonationDateText by remember { mutableStateOf("") }
  var lastDonationAtMillis by remember { mutableLongStateOf(0L) }
  var showLastDonationDatePicker by remember { mutableStateOf(false) }
  var totalDonationsText by remember { mutableStateOf("0") }
  var available by remember { mutableStateOf(true) }
  var preferredMethod by remember { mutableStateOf(PreferredContactMethod.IN_APP) }
  var consentPublicListing by remember { mutableStateOf(true) }
  var showPhonePublicly by remember { mutableStateOf(false) }
  var errorText by remember { mutableStateOf<String?>(null) }
  var hydratedSource by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(existing?.id, profile?.userId) {
    val key = when {
      existing != null -> "donor:${existing!!.id}"
      profile != null && hydratedSource == null -> "profile:${profile!!.userId}"
      else -> null
    }
    if (key != null && hydratedSource != key) {
      val e = existing
      if (e != null) {
        fullName = e.fullName
        bloodGroup = e.bloodGroup.ifBlank { "O+" }
        district = e.district.ifBlank { BangladeshLocations.districts.first() }
        upazila = e.upazila.ifBlank { BangladeshLocations.cumillaUpazilas.first() }
        specificLocation = e.specificLocation
        lastDonationDateText = e.lastDonationDateText
        lastDonationAtMillis = e.lastDonationAtMillis
        totalDonationsText = e.totalDonations.toString()
        available = e.available
        preferredMethod = PreferredContactMethod.safeValueOf(e.preferredContactMethod)
        consentPublicListing = e.consentPublicListing
        showPhonePublicly = e.showPhonePublicly
        val privatePhone = viewModel.loadPrivateDonorPhone()
        if (!privatePhone.isNullOrBlank()) phone = privatePhone
      } else if (profile != null) {
        if (fullName.isBlank()) fullName = profile?.displayName ?: ""
        val pBg = profile?.bloodGroup.orEmpty()
        if (BanglaUtils.isValidBloodGroup(pBg)) bloodGroup = pBg
        if (phone.isBlank()) phone = profile?.phone ?: ""
        if (profile?.district?.isNotBlank() == true) district = profile!!.district
        if (profile?.upazila?.isNotBlank() == true) upazila = profile!!.upazila
      }
      hydratedSource = key
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("রক্তদাতা নিবন্ধন ও প্রোফাইল") },
        navigationIcon = {
          IconButton(onClick = onBack, modifier = Modifier.testTag("donor_reg_back_btn")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
      ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Shield, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "আপনার মোবাইল নম্বর সুরক্ষিত ডাটাবেসে সংরক্ষিত থাকবে। আপনি অনুমতি না দিলে অন্য কেউ নম্বর দেখতে পারবেন না।",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }

      OutlinedTextField(
        value = fullName,
        onValueChange = { fullName = it },
        label = { Text("পূর্ণ নাম *") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("donor_fullname_input"),
      )

      Text("রক্তের গ্রুপ *", style = MaterialTheme.typography.labelLarge)
      BloodGroupFilterRow(
        selectedGroup = bloodGroup,
        onSelectGroup = { if (it != null) bloodGroup = it },
        includeAllChip = false,
      )

      OutlinedTextField(
        value = phone,
        onValueChange = { phone = it },
        label = { Text("মোবাইল নম্বর *") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("donor_phone_input"),
      )

      Text("উপজেলা *", style = MaterialTheme.typography.labelLarge)
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        BangladeshLocations.cumillaUpazilas.forEach { up ->
          FilterChip(selected = upazila == up, onClick = { upazila = up }, label = { Text(up) })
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
        value = specificLocation,
        onValueChange = { specificLocation = it },
        label = { Text("গ্রাম / বাজার / সুনির্দিষ্ট ঠিকানা *") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("donor_location_input"),
      )

      Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
          value = lastDonationDateText,
          onValueChange = { lastDonationDateText = it },
          label = { Text("সর্বশেষ রক্তদান (ঐচ্ছিক)") },
          placeholder = { Text("তারিখ নির্বাচন করুন") },
          trailingIcon = {
            IconButton(onClick = { showLastDonationDatePicker = true }) {
              Icon(Icons.Filled.DateRange, contentDescription = "তারিখ নির্বাচন")
            }
          },
          singleLine = true,
          modifier = Modifier.weight(1.5f),
        )
        OutlinedTextField(
          value = totalDonationsText,
          onValueChange = { totalDonationsText = it },
          label = { Text("মোট দান") },
          singleLine = true,
          modifier = Modifier.weight(0.75f),
        )
      }

      val daysSince = BanglaUtils.daysSinceLastDonation(lastDonationAtMillis)
      if (daysSince != null) {
        Text(
          text = if (daysSince >= 90L) {
            "সর্বশেষ রক্তদানের ${BanglaUtils.toBanglaDigits(daysSince)} দিন অতিক্রান্ত হয়েছে (সাধারণ ৯০-১২০ দিন বিরতি পূর্ণ)।"
          } else {
            "সর্বশেষ রক্তদানের ${BanglaUtils.toBanglaDigits(daysSince)} দিন হয়েছে — পরবর্তী রক্তদানের পূর্বে অন্তত ৯০-১২০ দিন বিরতি ও চিকিৎসকের পরামর্শ নিন।"
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      if (showLastDonationDatePicker) {
        val datePickerState = rememberDatePickerState(
          initialSelectedDateMillis = lastDonationAtMillis.takeIf { it > 0L },
        )
        DatePickerDialog(
          onDismissRequest = { showLastDonationDatePicker = false },
          confirmButton = {
            TextButton(
              onClick = {
                datePickerState.selectedDateMillis?.let { ms ->
                  if (ms > System.currentTimeMillis() + 86_400_000L) {
                    errorText = "সর্বশেষ রক্তদানের তারিখ আজ বা পূর্বের দিন হতে হবে।"
                  } else {
                    errorText = null
                    lastDonationAtMillis = ms
                    val formatted = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(ms))
                    lastDonationDateText = BanglaUtils.toBanglaDigits(formatted)
                  }
                }
                showLastDonationDatePicker = false
              }
            ) { Text("নির্বাচন") }
          },
          dismissButton = {
            TextButton(onClick = { showLastDonationDatePicker = false }) { Text("বাতিল") }
          },
        ) {
          DatePicker(state = datePickerState)
        }
      }

      Text("পছন্দের যোগাযোগ মাধ্যম", style = MaterialTheme.typography.labelLarge)
      Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        PreferredContactMethod.entries.forEach { method ->
          FilterChip(
            selected = preferredMethod == method,
            onClick = { preferredMethod = method },
            label = { Text(method.labelBn) },
          )
        }
      }

      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("রক্তদানের জন্য বর্তমানে প্রস্তুত", modifier = Modifier.weight(1f))
            Switch(checked = available, onCheckedChange = { available = it })
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(checked = consentPublicListing, onCheckedChange = { consentPublicListing = it })
            Text(
              text = "রক্তদাতা ডিরেক্টরিতে আমার নাম ও এলাকা দেখাতে সম্মত আছি (প্রয়োজনে)",
              style = MaterialTheme.typography.bodySmall,
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("মোবাইল নম্বর প্রোফাইলে দেখান", style = MaterialTheme.typography.bodyMedium)
              Text(
                text = "বন্ধ থাকলে শুধু অ্যাডমিন ও জরুরি সমন্বয়কারী নম্বর দেখতে পারবেন।",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(checked = showPhonePublicly, onCheckedChange = { showPhonePublicly = it })
          }
        }
      }

      if (errorText != null) {
        Text(text = errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
      }

      Button(
        onClick = {
          val cleanPhone = BanglaUtils.sanitizePhone(phone)
          when {
            fullName.trim().length < 2 -> errorText = "পূর্ণ নাম লিখুন।"
            !BanglaUtils.isValidBangladeshPhone(cleanPhone) -> errorText = "সঠিক মোবাইল নম্বর দিন।"
            specificLocation.trim().length < 2 -> errorText = "গ্রাম বা এলাকার বিবরণ লিখুন।"
            else -> {
              errorText = null
              viewModel.saveDonorProfile(
                fullName = fullName,
                bloodGroup = bloodGroup,
                phoneNumber = phone,
                district = district,
                upazila = upazila,
                specificLocation = specificLocation,
                lastDonationDateText = lastDonationDateText,
                lastDonationAtMillis = lastDonationAtMillis,
                available = available,
                preferredContactMethod = preferredMethod,
                consentPublicListing = consentPublicListing,
                showPhonePublicly = showPhonePublicly,
                totalDonationsInput = totalDonationsText,
                context = context,
                onSuccess = onBack,
              )
            }
          }
        },
        enabled = !isBusy,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 52.dp)
          .testTag("save_donor_profile_button"),
      ) {
        if (isBusy) {
          CircularProgressIndicator(modifier = Modifier.size(22.dp), color = MaterialTheme.colorScheme.onPrimary)
        } else {
          Text("ডোনার তথ্য সংরক্ষণ করুন", fontWeight = FontWeight.Bold)
        }
      }
    }
  }
}
