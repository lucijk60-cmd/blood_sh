package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Article
import com.example.model.ArticleCategory
import com.example.model.Banner
import com.example.model.BloodRequest
import com.example.model.DonorProfile
import com.example.model.OrganizationInfo
import com.example.model.RequestStatus
import com.example.model.UserRole
import com.example.ui.components.BloodGroupFilterRow
import com.example.ui.components.BloodRequestCard
import com.example.ui.components.EmptyStateView
import com.example.ui.components.MedicalDisclaimerBanner
import com.example.ui.components.StatusPill
import com.example.util.BanglaUtils
import com.example.util.IntentUtils
import com.example.util.UiState

@Composable
fun HomeScreen(
  requestsState: UiState<List<BloodRequest>>,
  donorsState: UiState<List<DonorProfile>>,
  articlesState: UiState<List<Article>>,
  banners: List<Banner>,
  myRole: UserRole,
  organizationInfo: OrganizationInfo,
  onOpenRequestDetail: (String) -> Unit,
  onOpenCreateRequest: () -> Unit,
  onOpenDonors: () -> Unit,
  onOpenAllRequests: () -> Unit,
  onOpenCommunityHub: () -> Unit,
  onOpenAdminPanel: () -> Unit,
  onShowMessage: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var searchQuery by remember { mutableStateOf("") }
  var selectedBloodGroup by remember { mutableStateOf<String?>(null) }

  val allRequests = (requestsState as? UiState.Success)?.data ?: emptyList()
  val allDonors = (donorsState as? UiState.Success)?.data ?: emptyList()
  val allArticles = (articlesState as? UiState.Success)?.data ?: emptyList()

  val emergencyRequests = remember(allRequests) {
    allRequests.filter { it.status == RequestStatus.URGENT.raw }
  }
  val activeCount = remember(allRequests) {
    allRequests.count { it.status == RequestStatus.URGENT.raw || it.status == RequestStatus.ACTIVE.raw }
  }
  val fulfilledCount = remember(allRequests) {
    allRequests.count { it.status == RequestStatus.FULFILLED.raw }
  }
  val availableDonorCount = remember(allDonors) {
    allDonors.count { it.available }
  }

  val filteredRecent = remember(allRequests, searchQuery, selectedBloodGroup) {
    allRequests.filter { req ->
      val matchGroup = selectedBloodGroup == null || req.bloodGroup == selectedBloodGroup
      val q = searchQuery.trim()
      val matchQuery = q.isEmpty() ||
        req.patientName.contains(q, ignoreCase = true) ||
        req.hospitalName.contains(q, ignoreCase = true) ||
        req.upazila.contains(q, ignoreCase = true) ||
        req.bloodGroup.contains(q, ignoreCase = true)
      matchGroup && matchQuery
    }.take(10)
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Organization Hero Header
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
      ) {
        Column {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(155.dp),
          ) {
            Image(
              painter = painterResource(id = R.drawable.img_hero_banner),
              contentDescription = "বুড়িচং ব্রাহ্মণপাড়া উপজেলা ব্লাড ফাউন্ডেশন",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(
                  Brush.horizontalGradient(
                    colors = listOf(
                      Color(0xE69B110F),
                      Color(0x99B71C1C),
                      Color.Transparent,
                    )
                  )
                )
            )
            Column(
              modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
              verticalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                  color = Color.White,
                  contentColor = MaterialTheme.colorScheme.primary,
                  shape = CircleShape,
                  modifier = Modifier.size(38.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Bloodtype, contentDescription = null, modifier = Modifier.size(22.dp))
                  }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                  Text(
                    text = "BloodConnect",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                  )
                  Text(
                    text = "বুড়িচং ব্রাহ্মণপাড়া উপজেলা ব্লাড ফাউন্ডেশন ও সামাজিক সংগঠন",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 2,
                  )
                }
              }

              Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                  onClick = onOpenCreateRequest,
                  colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = MaterialTheme.colorScheme.primary,
                  ),
                  modifier = Modifier.testTag("home_create_request_btn"),
                ) {
                  Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("রক্তের অনুরোধ", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                  onClick = onOpenDonors,
                  colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                  modifier = Modifier.testTag("home_find_donors_btn"),
                ) {
                  Text("রক্তদাতা খুঁজুন")
                }
              }
            }
          }
        }
      }
    }

    // Admin Quick Access Card on compact/all devices
    if (myRole.hasAdminAccess()) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenAdminPanel)
            .testTag("home_admin_quick_card"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text("অ্যাডমিন কন্ট্রোল প্যানেল (${myRole.labelBn})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("অনুরোধ যাচাই, হেল্পলাইন ও ডোনার সতর্কতা পরিচালনা করুন", style = MaterialTheme.typography.bodySmall)
              }
            }
            TextButton(onClick = onOpenAdminPanel) { Text("খুলুন") }
          }
        }
      }
    }

    // Live Statistics Row
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        StatCard(
          label = "জরুরি/সক্রিয়",
          value = BanglaUtils.toBanglaDigits(activeCount),
          icon = Icons.Filled.Emergency,
          accentColor = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f),
        )
        StatCard(
          label = "প্রস্তুত রক্তদাতা",
          value = BanglaUtils.toBanglaDigits(availableDonorCount),
          icon = Icons.Filled.Groups,
          accentColor = Color(0xFF1B5E20),
          modifier = Modifier.weight(1f),
        )
        StatCard(
          label = "সম্পন্ন সহায়তা",
          value = BanglaUtils.toBanglaDigits(fulfilledCount),
          icon = Icons.Filled.CheckCircle,
          accentColor = Color(0xFF0D47A1),
          modifier = Modifier.weight(1f),
        )
      }
    }

    // Admin-Managed Dynamic Banners (if any)
    if (banners.isNotEmpty()) {
      item {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          items(banners, key = { it.id }) { banner ->
            Card(
              modifier = Modifier.width(290.dp),
              shape = MaterialTheme.shapes.medium,
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
              Column {
                if (banner.imageUrl.startsWith("https://", ignoreCase = true)) {
                  AsyncImage(
                    model = banner.imageUrl,
                    contentDescription = banner.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(100.dp),
                  )
                }
                Column(modifier = Modifier.padding(12.dp)) {
                  Text(
                    text = banner.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = banner.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Emergency Blood Requests Section
    if (emergencyRequests.isNotEmpty()) {
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Filled.Emergency,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "জরুরি রক্তের অনুরোধ",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
          }
          TextButton(onClick = onOpenAllRequests) {
            Text("সব দেখুন")
          }
        }
      }
      items(emergencyRequests.take(3), key = { "em_${it.id}" }) { req ->
        BloodRequestCard(request = req, onClick = { onOpenRequestDetail(req.id) })
      }
    }

    // Search & Blood Group Filter
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "সাম্প্রতিক রক্তের অনুরোধ",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
        )
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("হাসপাতাল, উপজেলা বা রোগীর নাম খুঁজুন...") },
          leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "খুঁজুন") },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("home_search_input"),
        )
        BloodGroupFilterRow(
          selectedGroup = selectedBloodGroup,
          onSelectGroup = { selectedBloodGroup = it },
        )
      }
    }

    when (requestsState) {
      UiState.Loading -> {
        item {
          Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
      }
      is UiState.Error -> {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
          ) {
            Text(
              text = requestsState.message,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(16.dp),
            )
          }
        }
      }
      is UiState.Success -> {
        if (filteredRecent.isEmpty()) {
          item {
            EmptyStateView(
              title = "কোনো অনুরোধ পাওয়া যায়নি",
              subtitle = "নতুন জরুরি রক্তের প্রয়োজনে উপরের '+' বোতামে ট্যাপ করুন।",
            )
          }
        } else {
          items(filteredRecent, key = { it.id }) { req ->
            BloodRequestCard(request = req, onClick = { onOpenRequestDetail(req.id) })
          }
        }
      }
    }

    // Admin-Managed Announcements & Articles
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.Campaign, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = "ঘোষণা ও সচেতনতা",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
          )
        }
        TextButton(onClick = onOpenCommunityHub) {
          Text("কমিউনিটি হাব")
        }
      }
    }

    if (allArticles.isEmpty()) {
      item {
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCommunityHub),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Text(
              text = "রক্তদানের সাধারণ নিয়মাবলি ও স্বেচ্ছাসেবক নিবন্ধন",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = "১৮-৬০ বছর বয়সী সুস্থ ব্যক্তি চিকিৎসকের পরামর্শ অনুযায়ী নিয়মিত রক্তদান করতে পারেন। বিস্তারিত জানতে কমিউনিটি হাব দেখুন।",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else {
      items(allArticles.take(3), key = { "art_${it.id}" }) { article ->
        val cat = ArticleCategory.safeValueOf(article.category)
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCommunityHub),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              StatusPill(
                text = cat.labelBn,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              if (article.medicallyReviewed) {
                StatusPill(
                  text = "চিকিৎসক যাচাইকৃত",
                  containerColor = Color(0xFFE8F5E9),
                  contentColor = Color(0xFF1B5E20),
                )
              }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(text = article.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = article.summary,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    // Organization Info & Helpline Card
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.SupportAgent, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "সংগঠন পরিচিতি ও জরুরি সহায়তা",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
          Text(
            text = "বুড়িচং ব্রাহ্মণপাড়া উপজেলা ব্লাড ফাউন্ডেশন ও সামাজিক সংগঠন • ${organizationInfo.officeAddress}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
          )
          Text(
            text = organizationInfo.noticeText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (organizationInfo.helplinePhone.isNotBlank() || organizationInfo.contactEmail.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              if (organizationInfo.helplinePhone.isNotBlank()) {
                Button(
                  onClick = {
                    IntentUtils.safeDial(context, organizationInfo.helplinePhone, onShowMessage)
                  },
                ) {
                  Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("হেল্পলাইন: ${BanglaUtils.toBanglaDigits(organizationInfo.helplinePhone)}")
                }
              }
              if (organizationInfo.contactEmail.isNotBlank()) {
                OutlinedButton(
                  onClick = {
                    IntentUtils.safeSendEmail(context, organizationInfo.contactEmail, onShowMessage)
                  },
                ) {
                  Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("ইমেইল")
                }
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenCommunityHub) {
              Icon(Icons.Filled.HealthAndSafety, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("নির্দেশিকা ও FAQ")
            }
            OutlinedButton(onClick = onOpenCommunityHub) {
              Icon(Icons.Filled.VolunteerActivism, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("স্বেচ্ছাসেবক হন")
            }
          }
        }
      }
    }

    item {
      MedicalDisclaimerBanner()
    }
  }
}

@Composable
private fun StatCard(
  label: String,
  value: String,
  icon: ImageVector,
  accentColor: Color,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      horizontalAlignment = Alignment.Start,
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = accentColor,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}
