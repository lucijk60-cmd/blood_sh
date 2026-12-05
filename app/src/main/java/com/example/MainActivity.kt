package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Bloodtype
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.auth.attemptAutoSignIn
import com.example.auth.authStateFlow
import com.example.data.BloodRequestRepository
import com.example.data.DonorAndCommunityRepository
import com.example.data.UserAndNotificationRepository
import com.example.fcm.BloodConnectMessagingService
import com.example.fcm.FcmTokenManager
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BloodRequestsScreen
import com.example.ui.screens.CommunityHubScreen
import com.example.ui.screens.CreateRequestScreen
import com.example.ui.screens.DonorRegistrationScreen
import com.example.ui.screens.FindDonorsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.RequestDetailScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.BloodConnectViewModel
import com.example.util.IntentUtils
import com.example.util.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

object Routes {
  const val HOME = "home"
  const val REQUESTS = "requests"
  const val DONORS = "donors"
  const val CREATE_REQUEST = "create_request"
  const val NOTIFICATIONS = "notifications"
  const val PROFILE = "profile"
  const val ADMIN = "admin"
  const val REQUEST_DETAIL = "request_detail/{requestId}"
  const val DONOR_REGISTRATION = "donor_registration"
  const val COMMUNITY_HUB = "community_hub"

  fun requestDetail(requestId: String) = "request_detail/$requestId"
}

private data class NavTab(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

class MainActivity : ComponentActivity() {
  private val pendingDeepLinkRequestId = mutableStateOf<String?>(null)
  private var lastConsumedDeepLinkId: String? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    BloodConnectMessagingService.ensureNotificationChannels(this)
    lastConsumedDeepLinkId = savedInstanceState?.getString(KEY_CONSUMED_DEEP_LINK_ID)
    val restoredPending = savedInstanceState?.getString(KEY_PENDING_DEEP_LINK_ID)
    if (!restoredPending.isNullOrBlank()) {
      pendingDeepLinkRequestId.value = restoredPending
    } else {
      val incomingId = IntentUtils.extractUnconsumedDeepLinkRequestId(intent)
      if (incomingId != null && (savedInstanceState == null || incomingId != lastConsumedDeepLinkId)) {
        pendingDeepLinkRequestId.value = incomingId
      }
    }

    setContent {
      val systemDark = isSystemInDarkTheme()
      var darkOverride by remember { mutableStateOf<Boolean?>(null) }
      MyApplicationTheme(darkTheme = darkOverride ?: systemDark) {
        AppRoot(
          deepLinkRequestId = pendingDeepLinkRequestId.value,
          onDeepLinkConsumed = {
            lastConsumedDeepLinkId = pendingDeepLinkRequestId.value
            pendingDeepLinkRequestId.value = null
            IntentUtils.markDeepLinkConsumed(intent)
          },
          onDarkOverrideChanged = { darkOverride = it },
        )
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    outState.putString(KEY_PENDING_DEEP_LINK_ID, pendingDeepLinkRequestId.value)
    outState.putString(KEY_CONSUMED_DEEP_LINK_ID, lastConsumedDeepLinkId)
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    IntentUtils.extractUnconsumedDeepLinkRequestId(intent)?.let {
      lastConsumedDeepLinkId = null
      pendingDeepLinkRequestId.value = it
    }
  }

  private companion object {
    const val KEY_PENDING_DEEP_LINK_ID = "state_pending_deep_link_id"
    const val KEY_CONSUMED_DEEP_LINK_ID = "state_consumed_deep_link_id"
  }
}

@Composable
private fun AppRoot(
  deepLinkRequestId: String?,
  onDeepLinkConsumed: () -> Unit,
  onDarkOverrideChanged: (Boolean?) -> Unit,
) {
  val context = LocalContext.current
  val auth = remember { runCatching { Firebase.auth }.getOrNull() }
  if (auth == null) {
    AuthScreen(onAuthSuccess = {})
    return
  }
  val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

  LaunchedEffect(Unit) {
    val credentialManager = runCatching { CredentialManager.create(context) }.getOrNull()
    if (credentialManager != null) {
      attemptAutoSignIn(
        context = context,
        credentialManager = credentialManager,
        onAuthSuccess = {},
        onUnauthenticated = {},
        scope = this,
      )
    }
  }

  val user = currentUser
  if (user == null) {
    DisposableEffect(Unit) {
      onDarkOverrideChanged(null)
      onDispose {}
    }
    AuthScreen(onAuthSuccess = {})
  } else {
    key(user.uid) {
      val viewModel: BloodConnectViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
          initializer {
            val app = checkNotNull(this[APPLICATION_KEY])
            val dbId = app.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            val tokenDocId = FcmTokenManager.buildTokenDocId(app, user.uid)
            BloodConnectViewModel(
              requestRepo = BloodRequestRepository(db),
              donorRepo = DonorAndCommunityRepository(db),
              userRepo = UserAndNotificationRepository(db),
              currentUserId = user.uid,
              preferredTokenDocId = tokenDocId,
            )
          }
        },
      )
      val darkOverride by viewModel.darkThemeOverride.collectAsStateWithLifecycle()
      DisposableEffect(darkOverride) {
        onDarkOverrideChanged(darkOverride)
        onDispose {}
      }
      MainAuthenticatedScaffold(
        viewModel = viewModel,
        deepLinkRequestId = deepLinkRequestId,
        onDeepLinkConsumed = onDeepLinkConsumed,
      )
    }
  }
}

@Composable
private fun MainAuthenticatedScaffold(
  viewModel: BloodConnectViewModel,
  deepLinkRequestId: String?,
  onDeepLinkConsumed: () -> Unit,
) {
  val context = LocalContext.current
  val navController = rememberNavController()
  val snackbarHostState = remember { SnackbarHostState() }

  val requestsState by viewModel.feedRequestsState.collectAsStateWithLifecycle()
  val myRequests by viewModel.myRequests.collectAsStateWithLifecycle()
  val donorsState by viewModel.donorsState.collectAsStateWithLifecycle()
  val myDonorProfile by viewModel.myDonorProfile.collectAsStateWithLifecycle()
  val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
  val deviceToken by viewModel.myDeviceToken.collectAsStateWithLifecycle()
  val articlesState by viewModel.articlesState.collectAsStateWithLifecycle()
  val banners by viewModel.banners.collectAsStateWithLifecycle()
  val organizationInfo by viewModel.organizationInfo.collectAsStateWithLifecycle()
  val myRole by viewModel.myRole.collectAsStateWithLifecycle()
  val darkOverride by viewModel.darkThemeOverride.collectAsStateWithLifecycle()
  val systemDark = isSystemInDarkTheme()
  val isDark = darkOverride ?: systemDark

  val unreadNotifications = remember(notificationsState) {
    ((notificationsState as? UiState.Success)?.data ?: emptyList()).count { !it.readFlag }
  }
  val allDonors = (donorsState as? UiState.Success)?.data ?: emptyList()

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner, viewModel.currentUserId) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.retryPendingFcmSyncIfNeeded(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(viewModel.currentUserId) {
    viewModel.syncFcmToken(context)
  }

  LaunchedEffect(viewModel) {
    viewModel.uiMessages.collect { msg ->
      snackbarHostState.showSnackbar(msg)
    }
  }

  LaunchedEffect(deepLinkRequestId) {
    if (!deepLinkRequestId.isNullOrBlank()) {
      navController.navigate(Routes.requestDetail(deepLinkRequestId)) {
        launchSingleTop = true
      }
      onDeepLinkConsumed()
    }
  }

  val baseTabs = remember(myRole) {
    buildList {
      add(NavTab(Routes.HOME, "হোম", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"))
      add(NavTab(Routes.REQUESTS, "অনুরোধ", Icons.Filled.Bloodtype, Icons.Outlined.Bloodtype, "nav_requests"))
      add(NavTab(Routes.CREATE_REQUEST, "চাহিদা +", Icons.Filled.AddCircle, Icons.Outlined.AddCircleOutline, "nav_create"))
      add(NavTab(Routes.DONORS, "ডোনার", Icons.Filled.Groups, Icons.Outlined.Groups, "nav_donors"))
      add(NavTab(Routes.NOTIFICATIONS, "বিজ্ঞপ্তি", Icons.Filled.Notifications, Icons.Outlined.Notifications, "nav_notifications"))
      add(NavTab(Routes.PROFILE, "প্রোফাইল", Icons.Filled.Person, Icons.Outlined.Person, "nav_profile"))
      if (myRole.hasAdminAccess()) {
        add(NavTab(Routes.ADMIN, "অ্যাডমিন", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings, "nav_admin"))
      }
    }
  }

  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route
  val showTopLevelNav = currentRoute in baseTabs.map { it.route }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Scaffold(
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        if (showTopLevelNav && !useRail) {
          NavigationBar {
            val compactTabs = if (myRole.hasAdminAccess()) {
              baseTabs.filter { it.route != Routes.ADMIN }
            } else {
              baseTabs
            }
            compactTabs.forEach { tab ->
              val selected = currentRoute == tab.route
              NavigationBarItem(
                selected = selected,
                onClick = {
                  navController.navigate(tab.route) {
                    popUpTo(Routes.HOME) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                },
                icon = {
                  if (tab.route == Routes.NOTIFICATIONS && unreadNotifications > 0) {
                    BadgedBox(badge = { Badge { Text(unreadNotifications.toString()) } }) {
                      Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                    }
                  } else {
                    Icon(
                      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                      contentDescription = tab.label,
                      modifier = if (tab.route == Routes.CREATE_REQUEST) Modifier.size(28.dp) else Modifier.size(22.dp),
                    )
                  }
                },
                label = {
                  Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (showTopLevelNav && useRail) {
          NavigationRail {
            baseTabs.forEach { tab ->
              val selected = currentRoute == tab.route
              NavigationRailItem(
                selected = selected,
                onClick = {
                  navController.navigate(tab.route) {
                    popUpTo(Routes.HOME) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                },
                icon = {
                  if (tab.route == Routes.NOTIFICATIONS && unreadNotifications > 0) {
                    BadgedBox(badge = { Badge { Text(unreadNotifications.toString()) } }) {
                      Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                    }
                  } else {
                    Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label)
                  }
                },
                label = { Text(tab.label, maxLines = 1) },
                modifier = Modifier.testTag(tab.testTag),
              )
            }
          }
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxSize(),
          contentAlignment = Alignment.TopCenter,
        ) {
          NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
              .widthIn(max = 840.dp)
              .fillMaxSize(),
          ) {
            composable(Routes.HOME) {
              HomeScreen(
                requestsState = requestsState,
                donorsState = donorsState,
                articlesState = articlesState,
                banners = banners,
                myRole = myRole,
                organizationInfo = organizationInfo,
                onOpenRequestDetail = { id -> navController.navigate(Routes.requestDetail(id)) },
                onOpenCreateRequest = { navController.navigate(Routes.CREATE_REQUEST) },
                onOpenDonors = { navController.navigate(Routes.DONORS) },
                onOpenAllRequests = { navController.navigate(Routes.REQUESTS) },
                onOpenCommunityHub = { navController.navigate(Routes.COMMUNITY_HUB) },
                onOpenAdminPanel = { navController.navigate(Routes.ADMIN) },
                onShowMessage = { viewModel.emitMessage(it) },
              )
            }

            composable(Routes.REQUESTS) {
              BloodRequestsScreen(
                requestsState = requestsState,
                myRequests = myRequests,
                onOpenRequestDetail = { id -> navController.navigate(Routes.requestDetail(id)) },
              )
            }

            composable(Routes.CREATE_REQUEST) {
              CreateRequestScreen(
                viewModel = viewModel,
                onRequestCreated = { createdId ->
                  navController.navigate(Routes.requestDetail(createdId)) {
                    popUpTo(Routes.HOME)
                  }
                },
              )
            }

            composable(Routes.DONORS) {
              FindDonorsScreen(
                donorsState = donorsState,
                myDonorProfile = myDonorProfile,
                onOpenDonorRegistration = { navController.navigate(Routes.DONOR_REGISTRATION) },
                onToggleMyAvailability = { viewModel.toggleDonorAvailability(it) },
                onReportDonor = { donorId, reason, details ->
                  viewModel.submitAbuseReport("DONOR", donorId, reason, details) {}
                },
                onShowMessage = { viewModel.emitMessage(it) },
              )
            }

            composable(Routes.NOTIFICATIONS) {
              NotificationsScreen(
                notificationsState = notificationsState,
                deviceToken = deviceToken,
                onSyncToken = { en, em -> viewModel.syncFcmToken(context, notificationsEnabled = en, emergencyAlertsOnly = em) },
                onNotificationClick = { item ->
                  if (!item.readFlag) viewModel.markNotificationRead(item.id)
                  if (item.requestId.isNotBlank()) {
                    navController.navigate(Routes.requestDetail(item.requestId))
                  }
                },
              )
            }

            composable(Routes.PROFILE) {
              ProfileScreen(
                viewModel = viewModel,
                isDarkTheme = isDark,
                onToggleDarkTheme = { viewModel.toggleDarkTheme(it) },
                onOpenDonorRegistration = { navController.navigate(Routes.DONOR_REGISTRATION) },
                onOpenCommunityHub = { navController.navigate(Routes.COMMUNITY_HUB) },
                onOpenAdminPanel = { navController.navigate(Routes.ADMIN) },
              )
            }

            composable(Routes.ADMIN) {
              AdminDashboardScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenRequestDetail = { id -> navController.navigate(Routes.requestDetail(id)) },
              )
            }

            composable(
              route = Routes.REQUEST_DETAIL,
              arguments = listOf(navArgument("requestId") { type = NavType.StringType }),
            ) { entry ->
              val reqId = entry.arguments?.getString("requestId").orEmpty()
              RequestDetailScreen(
                requestId = reqId,
                viewModel = viewModel,
                allDonors = allDonors,
                myRole = myRole,
                onBack = { navController.popBackStack() },
              )
            }

            composable(Routes.DONOR_REGISTRATION) {
              DonorRegistrationScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
              )
            }

            composable(Routes.COMMUNITY_HUB) {
              CommunityHubScreen(
                viewModel = viewModel,
                articlesState = articlesState,
                onBack = { navController.popBackStack() },
              )
            }
          }
        }
      }
    }
  }
}
