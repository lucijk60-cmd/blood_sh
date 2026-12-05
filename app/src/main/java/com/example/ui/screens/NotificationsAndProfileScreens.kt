package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.signOut
import com.example.model.Article
import com.example.model.ArticleCategory
import com.example.model.DeviceToken
import com.example.model.NotificationItem
import com.example.model.StatusLabelsBn
import com.example.model.UserRole
import com.example.ui.components.BloodGroupFilterRow
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MedicalDisclaimerBanner
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusVerifiedBg
import com.example.ui.theme.StatusVerifiedGreen
import com.example.ui.theme.StatusWarningBg
import com.example.ui.viewmodel.BloodConnectViewModel
import com.example.util.BangladeshLocations
import com.example.util.BanglaUtils
import com.example.util.UiState

@Composable
fun NotificationsScreen(
  notificationsState: UiState<List<NotificationItem>>,
  deviceToken: DeviceToken?,
  onSyncToken: (Boolean, Boolean) -> Unit,
  onNotificationClick: (NotificationItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var hasNotificationPermission by remember {
    mutableStateOf(
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      } else true
    )
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasNotificationPermission = granted
    if (granted) {
      onSyncToken(true, deviceToken?.emergencyAlertsOnly ?: false)
    }
  }

  var enabled by remember { mutableStateOf(true) }
  var emergencyOnly by remember { mutableStateOf(false) }
  var tokenHydrated by remember { mutableStateOf(false) }

  LaunchedEffect(deviceToken?.id) {
    val token = deviceToken
    if (token != null && !tokenHydrated) {
      enabled = token.notificationsEnabled
      emergencyOnly = token.emergencyAlertsOnly
      tokenHydrated = true
    }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Text(
        text = "পুশ বিজ্ঞপ্তি ও সতর্কতা (FCM)",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
      )
    }

    if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "জরুরি রক্তের অ্যালার্ট পেতে নোটিফিকেশন অনুমতি দিন",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = "Android 13+ ডিভাইসে পুশ বিজ্ঞপ্তি প্রদর্শনের জন্য সিস্টেম অনুমতি প্রয়োজন।",
              style = MaterialTheme.typography.bodySmall,
            )
            Button(
              onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
              modifier = Modifier.testTag("grant_notification_permission_btn"),
            ) {
              Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("অনুমতি প্রদান করুন")
            }
          }
        }
      }
    }

    item {
      Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("FCM ডিভাইস নিবন্ধন অবস্থা", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
              Text(
                text = if (deviceToken != null) {
                  "সক্রিয় (টোকেন: ${deviceToken.fcmToken.take(16)}...)"
                } else {
                  "এখনো ডিভাইস টোকেন সিঙ্ক হয়নি"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            OutlinedButton(
              onClick = { onSyncToken(enabled, emergencyOnly) },
              modifier = Modifier.testTag("sync_fcm_token_button"),
            ) {
              Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("সিঙ্ক")
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("জরুরি পুশ বিজ্ঞপ্তি চালু রাখুন", modifier = Modifier.weight(1f))
            Switch(
              checked = enabled,
              onCheckedChange = {
                enabled = it
                onSyncToken(it, emergencyOnly)
              },
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("শুধুমাত্র EMERGENCY অনুরোধে অ্যালার্ট দিন", modifier = Modifier.weight(1f))
            Switch(
              checked = emergencyOnly,
              onCheckedChange = {
                emergencyOnly = it
                onSyncToken(enabled, it)
              },
            )
          }
        }
      }
    }

    // Honest platform limitation notice
    item {
      Card(colors = CardDefaults.cardColors(containerColor = StatusWarningBg)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
          Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "বিজ্ঞপ্তি ডেলিভারি নোট: সার্ভার থেকে FCM পাঠানো মানেই প্রতিটি ডিভাইসে তাৎক্ষণিক রিং হওয়া নিশ্চিত নয়। ডিভাইসের নোটিফিকেশন অনুমতি, নেটওয়ার্ক সংযোগ, ব্যাটারি সেভার/Doze মোড ও OS সীমাবদ্ধতার ওপর ডেলিভারি নির্ভর করে (iOS ওয়েব/PWA ব্যবহারকারীদের ক্ষেত্রে Add to Home Screen ছাড়া পুশ সাপোর্ট করে না)।",
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }

    item {
      Text(
        text = "বিজ্ঞপ্তির ইতিহাস",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    }

    when (notificationsState) {
      UiState.Loading -> {
        item {
          Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
      }
      is UiState.Error -> {
        item {
          Text(text = notificationsState.message, color = MaterialTheme.colorScheme.error)
        }
      }
      is UiState.Success -> {
        if (notificationsState.data.isEmpty()) {
          item {
            EmptyStateView(
              title = "কোনো বিজ্ঞপ্তি নেই",
              subtitle = "যাচাইকৃত জরুরি রক্তের অনুরোধ প্রকাশিত হলে উপযুক্ত রক্তদাতারা এখানে বিজ্ঞপ্তি পাবেন।",
            )
          }
        } else {
          items(notificationsState.data, key = { it.id }) { item ->
            Card(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onNotificationClick(item) }
                .testTag("notification_card_${item.id}"),
              colors = CardDefaults.cardColors(
                containerColor = if (item.readFlag) MaterialTheme.colorScheme.surface
                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
              ),
            ) {
              Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                  )
                  StatusPill(
                    text = StatusLabelsBn.notificationDelivery(item.deliveryStatus, item.readFlag),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Text(text = item.body, style = MaterialTheme.typography.bodySmall)
                Text(
                  text = BanglaUtils.formatTimestampBn(item.createdAt),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
fun ProfileScreen(
  viewModel: BloodConnectViewModel,
  isDarkTheme: Boolean,
  onToggleDarkTheme: (Boolean) -> Unit,
  onOpenDonorRegistration: () -> Unit,
  onOpenCommunityHub: () -> Unit,
  onOpenAdminPanel: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val profile by viewModel.myProfile.collectAsStateWithLifecycle()
  val role by viewModel.myRole.collectAsStateWithLifecycle()
  val myRequests by viewModel.myRequests.collectAsStateWithLifecycle()
  val myDonor by viewModel.myDonorProfile.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

  var displayName by remember { mutableStateOf("") }
  var phone by remember { mutableStateOf("") }
  var district by remember { mutableStateOf(BangladeshLocations.districts.first()) }
  var upazila by remember { mutableStateOf(BangladeshLocations.cumillaUpazilas.first()) }
  var bloodGroup by remember { mutableStateOf("O+") }
  var notifyEmergency by remember { mutableStateOf(true) }
  var notifyMatching by remember { mutableStateOf(true) }
  var profileError by remember { mutableStateOf<String?>(null) }
  var profileHydrated by remember { mutableStateOf(false) }
  var showDeleteDialog by remember { mutableStateOf(false) }

  LaunchedEffect(profile?.userId) {
    val p = profile
    if (p != null && !profileHydrated) {
      displayName = p.displayName
      phone = p.phone
      if (p.district.isNotBlank()) district = p.district
      if (p.upazila.isNotBlank()) upazila = p.upazila
      if (BanglaUtils.isValidBloodGroup(p.bloodGroup)) bloodGroup = p.bloodGroup
      notifyEmergency = p.notifyEmergency
      notifyMatching = p.notifyMatchingGroup
      profileHydrated = true
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
      Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
          Spacer(modifier = Modifier.width(10.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = profile?.displayName?.ifBlank { "সদস্য" } ?: "সদস্য",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = profile?.email ?: "",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          StatusPill(
            text = role.labelBn,
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "আমার রক্তের অনুরোধ: ${BanglaUtils.toBanglaDigits(myRequests.size)} টি • ডোনার প্রোফাইল: ${if (myDonor != null) "নিবন্ধিত (${myDonor?.bloodGroup})" else "নিবন্ধিত নয়"}",
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }

    if (role.hasAdminAccess()) {
      Button(
        onClick = onOpenAdminPanel,
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 50.dp)
          .testTag("open_admin_panel_button"),
      ) {
        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text("অ্যাডমিন ড্যাশবোর্ড খুলুন", fontWeight = FontWeight.Bold)
      }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
      OutlinedButton(
        onClick = onOpenDonorRegistration,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Text(if (myDonor == null) "ডোনার হন" else "ডোনার প্রোফাইল")
      }
      OutlinedButton(
        onClick = onOpenCommunityHub,
        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
      ) {
        Text("কমিউনিটি ও FAQ")
      }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.DarkMode, contentDescription = null)
          Spacer(modifier = Modifier.width(10.dp))
          Text("ডার্ক মোড (Dark Mode)")
        }
        Switch(checked = isDarkTheme, onCheckedChange = onToggleDarkTheme)
      }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
      Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("ব্যক্তিগত তথ্য ও প্রোফাইল আপডেট", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
          value = displayName,
          onValueChange = { displayName = it },
          label = { Text("নাম") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = phone,
          onValueChange = { phone = it },
          label = { Text("ফোন নম্বর (ব্যক্তিগত)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text("আপনার রক্তের গ্রুপ", style = MaterialTheme.typography.labelMedium)
        BloodGroupFilterRow(
          selectedGroup = bloodGroup.ifBlank { null },
          onSelectGroup = { if (it != null) bloodGroup = it },
          includeAllChip = false,
        )
        Text("জেলা", style = MaterialTheme.typography.labelMedium)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          BangladeshLocations.districts.forEach { dist ->
            FilterChip(selected = district == dist, onClick = { district = dist }, label = { Text(dist) })
          }
        }
        Text("উপজেলা", style = MaterialTheme.typography.labelMedium)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          BangladeshLocations.cumillaUpazilas.forEach { up ->
            FilterChip(selected = upazila == up, onClick = { upazila = up }, label = { Text(up) })
          }
        }
        val donorDays = BanglaUtils.daysSinceLastDonation(myDonor?.lastDonationAtMillis)
        if (donorDays != null) {
          Text(
            text = "সর্বশেষ রক্তদান: ${BanglaUtils.toBanglaDigits(donorDays)} দিন আগে (${if (donorDays >= 90L) "প্রাথমিক ৯০+ দিন বিরতি পূর্ণ" else "আরও বিশ্রাম প্রয়োজন"})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("জরুরি রক্ত অ্যালার্ট", modifier = Modifier.weight(1f))
          Switch(checked = notifyEmergency, onCheckedChange = { notifyEmergency = it })
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text("আমার গ্রুপ ম্যাচিং অ্যালার্ট", modifier = Modifier.weight(1f))
          Switch(checked = notifyMatching, onCheckedChange = { notifyMatching = it })
        }
        if (profileError != null) {
          Text(
            text = profileError!!,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        }
        Button(
          onClick = {
            val cleanPhone = BanglaUtils.sanitizePhone(phone)
            when {
              displayName.trim().isEmpty() -> profileError = "নাম খালি রাখা যাবে না।"
              cleanPhone.isNotEmpty() && !BanglaUtils.isValidBangladeshPhone(cleanPhone) ->
                profileError = "সঠিক ১১ ডিজিটের মোবাইল নম্বর লিখুন অথবা খালি রাখুন।"
              else -> {
                profileError = null
                viewModel.updateProfileAndNotificationPrefs(
                  context = context,
                  displayName = displayName,
                  phone = phone,
                  district = district,
                  upazila = upazila,
                  bloodGroup = bloodGroup,
                  notifyEmergency = notifyEmergency,
                  notifyMatchingGroup = notifyMatching,
                )
              }
            }
          },
          enabled = !isBusy,
          modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_profile_button"),
        ) {
          Text("প্রোফাইল সংরক্ষণ করুন")
        }
      }
    }

    OutlinedButton(
      onClick = {
        signOut(
          credentialManager = credentialManager,
          scope = scope,
          beforeSignOut = { viewModel.prepareSignOutCleanup(context) },
        )
      },
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sign_out_button"),
    ) {
      Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
      Spacer(modifier = Modifier.width(8.dp))
      Text("লগ-আউট করুন")
    }

    TextButton(
      onClick = { showDeleteDialog = true },
      colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
      modifier = Modifier.fillMaxWidth().testTag("delete_account_button"),
    ) {
      Icon(Icons.Filled.DeleteForever, contentDescription = null)
      Spacer(modifier = Modifier.width(6.dp))
      Text("আমার প্রোফাইল ও ডেটা মুছে ফেলুন")
    }
  }

  if (showDeleteDialog) {
    AlertDialog(
      onDismissRequest = { showDeleteDialog = false },
      title = { Text("অ্যাকাউন্ট ডেটা মুছবেন?") },
      text = {
        Text("আপনার প্রোফাইল, ডোনার তথ্য, সক্রিয় অনুরোধ ও FCM টোকেন মুছে ফেলা হবে এবং আপনি সাইন-আউট হয়ে যাবেন।")
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteDialog = false
            viewModel.deleteMyAccountData {
              signOut(
                credentialManager = credentialManager,
                scope = scope,
                beforeSignOut = { viewModel.prepareSignOutCleanup(context) },
              )
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) { Text("হ্যাঁ, মুছে ফেলুন") }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteDialog = false }) { Text("না") }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunityHubScreen(
  viewModel: BloodConnectViewModel,
  articlesState: UiState<List<Article>>,
  onBack: () -> Unit,
) {
  val myVolunteer by viewModel.myVolunteerApplication.collectAsStateWithLifecycle()
  val profile by viewModel.myProfile.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

  var fullName by remember { mutableStateOf("") }
  var phone by remember { mutableStateOf("") }
  var upazila by remember { mutableStateOf(BangladeshLocations.cumillaUpazilas.first()) }
  var skills by remember { mutableStateOf("") }
  var motivation by remember { mutableStateOf("") }
  var volunteerError by remember { mutableStateOf<String?>(null) }
  var volHydrated by remember { mutableStateOf(false) }

  LaunchedEffect(profile?.userId) {
    val p = profile
    if (p != null && !volHydrated) {
      if (fullName.isBlank()) fullName = p.displayName
      if (phone.isBlank()) phone = p.phone
      if (p.upazila.isNotBlank()) upazila = p.upazila
      volHydrated = true
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("কমিউনিটি, নির্দেশিকা ও স্বেচ্ছাসেবক") },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "ফিরে যান")
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        MedicalDisclaimerBanner()
      }

      item {
        Text("সংগঠনের সংবাদ, ঘোষণা ও নির্দেশিকা", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      }

      val articles = (articlesState as? UiState.Success)?.data ?: emptyList()
      if (articles.isEmpty()) {
        item {
          Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = StatusVerifiedGreen)
                Spacer(modifier = Modifier.width(6.dp))
                Text("রক্তদানের প্রাথমিক শর্তাবলি (মেডিকেল নির্দেশিকা)", fontWeight = FontWeight.Bold)
              }
              Text(
                text = "• বয়স সাধারণত ১৮-৬০ বছর এবং ওজন কমপক্ষে ৫০ কেজি হওয়া উচিত।\n• রক্তদানের পূর্বে হিমোগ্লোবিন, রক্তচাপ ও সংক্রমণ স্ক্রিনিং চিকিৎসক/টেকনিশিয়ান কর্তৃক যাচাই করা বাধ্যতামূলক।\n• শেষ রক্তদানের পর অন্তত ৯০-১২০ দিন বিরতি রাখুন।",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }
      } else {
        items(articles, key = { it.id }) { art ->
          Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                  text = ArticleCategory.safeValueOf(art.category).labelBn,
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (art.medicallyReviewed) {
                  StatusPill(
                    text = "চিকিৎসক যাচাইকৃত${if (art.reviewerName.isNotBlank()) " (${art.reviewerName})" else ""}",
                    containerColor = StatusVerifiedBg,
                    contentColor = StatusVerifiedGreen,
                  )
                }
              }
              Text(art.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              Text(art.body, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }

      // FAQ Section
      item {
        Text("সচরাচর জিজ্ঞাসিত প্রশ্ন (FAQ)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      }
      item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("১. রক্তদানে কি শরীর দুর্বল হয়?", fontWeight = FontWeight.Bold)
            Text("সুস্থ প্রাপ্তবয়স্ক মানুষের শরীর কয়েক সপ্তাহের মধ্যে রক্তের কণিকা পূরণ করে ফেলে; তবে রক্তদানের পর পর্যাপ্ত পানি ও পুষ্টিকর খাবার গ্রহণ জরুরি।", style = MaterialTheme.typography.bodySmall)
            Text("২. আমার মোবাইল নম্বর কি সবাই দেখতে পাবে?", fontWeight = FontWeight.Bold)
            Text("না। আপনি প্রোফাইলে 'মোবাইল নম্বর প্রকাশ করুন' বন্ধ রাখলে আপনার নম্বর গোপন থাকবে।", style = MaterialTheme.typography.bodySmall)
            Text("৩. কোনো ভুয়া অনুরোধ দেখলে কী করব?", fontWeight = FontWeight.Bold)
            Text("অনুরোধের ভেতরের পতাকা (Flag) আইকনে ট্যাপ করে অ্যাডমিন টিমকে রিপোর্ট করুন।", style = MaterialTheme.typography.bodySmall)
          }
        }
      }

      // Volunteer Registration
      item {
        Text("স্বেচ্ছাসেবক হিসেবে যুক্ত হোন", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
      }
      item {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (myVolunteer != null) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Verified, contentDescription = null, tint = StatusVerifiedGreen)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "আপনার স্বেচ্ছাসেবক আবেদন অবস্থা: ${StatusLabelsBn.volunteerStatus(myVolunteer?.approvalStatus)}",
                  fontWeight = FontWeight.Bold,
                )
              }
            } else {
              OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("পূর্ণ নাম *") }, modifier = Modifier.fillMaxWidth())
              OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("মোবাইল নম্বর *") }, modifier = Modifier.fillMaxWidth())
              Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BangladeshLocations.cumillaUpazilas.take(5).forEach { up ->
                  FilterChip(selected = upazila == up, onClick = { upazila = up }, label = { Text(up) })
                }
              }
              OutlinedTextField(value = skills, onValueChange = { skills = it }, label = { Text("দক্ষতা / অভিজ্ঞতা (যেমন: সমন্বয়, ক্যাম্পেইন) *") }, modifier = Modifier.fillMaxWidth())
              OutlinedTextField(value = motivation, onValueChange = { motivation = it }, label = { Text("কেন যুক্ত হতে চান? *") }, minLines = 2, modifier = Modifier.fillMaxWidth())
              if (volunteerError != null) {
                Text(text = volunteerError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
              }
              Button(
                onClick = {
                  val cleanPhone = BanglaUtils.sanitizePhone(phone)
                  when {
                    fullName.trim().length < 2 -> volunteerError = "পূর্ণ নাম কমপক্ষে ২ অক্ষরের লিখুন।"
                    !BanglaUtils.isValidBangladeshPhone(cleanPhone) -> volunteerError = "সঠিক ১১ ডিজিটের মোবাইল নম্বর দিন।"
                    skills.trim().length < 2 -> volunteerError = "আপনার দক্ষতা বা অভিজ্ঞতা লিখুন।"
                    motivation.trim().length < 5 -> volunteerError = "যুক্ত হওয়ার আগ্রহ কমপক্ষে ৫ অক্ষরে লিখুন।"
                    else -> {
                      volunteerError = null
                      viewModel.submitVolunteer(fullName, phone, upazila, skills, motivation) {}
                    }
                  }
                },
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("submit_volunteer_btn"),
              ) {
                Icon(Icons.Filled.VolunteerActivism, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("স্বেচ্ছাসেবক আবেদন জমা দিন")
              }
            }
          }
        }
      }
    }
  }
}
