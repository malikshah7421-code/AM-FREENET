package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.FreenetRepository
import com.example.data.PreferencesRepository
import com.example.network.AndroidServiceController
import com.example.network.GatewayApiClient
import com.example.network.NetworkMonitor
import com.example.network.ZeroBalanceProber
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.signOut
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.AiAdvisorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ModeHubScreen
import com.example.ui.screens.SendersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VpnScreen
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentMagenta
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AmFreenetTheme
import com.example.ui.theme.StatusAmber
import com.example.util.configureAppCheck
import com.example.viewmodel.AiViewModel
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

enum class AppWorkspace {
  MODE_HUB,
  VPN_MODE,
  FREENET_MODE,
}

sealed class AppDestination(
  val route: String,
  val label: String,
  val icon: ImageVector,
  val accentColor: Color,
) {
  data object Home : AppDestination("home", "Discover", Icons.Default.Home, AccentElectricBlue)
  data object Senders : AppDestination("senders", "Share", Icons.Default.WifiTethering, AccentTeal)
  data object AiAdvisor : AppDestination("ai_advisor", "AI", Icons.Default.AutoAwesome, AccentRoyalViolet)
  data object ActivityTab : AppDestination("activity", "Activity", Icons.Default.Timeline, AccentMagenta)
  data object Settings : AppDestination("settings", "Settings", Icons.Default.Settings, StatusAmber)
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()
    setContent {
      AppContent()
    }
  }
}

@Composable
fun AppContent() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember { CredentialManager.create(context) }
  val isFirebaseInitialized =
    remember(context) {
      runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    }

  var currentUser by
    remember(isFirebaseInitialized) {
      mutableStateOf(
        if (isFirebaseInitialized) {
          runCatching { Firebase.auth.currentUser }.getOrNull()
        } else {
          null
        }
      )
    }

  DisposableEffect(isFirebaseInitialized) {
    if (!isFirebaseInitialized) {
      return@DisposableEffect onDispose {}
    }
    val auth = runCatching { Firebase.auth }.getOrNull() ?: return@DisposableEffect onDispose {}
    val listener =
      FirebaseAuth.AuthStateListener { firebaseAuth -> currentUser = firebaseAuth.currentUser }
    auth.addAuthStateListener(listener)
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      onAuthSuccess = { currentUser = runCatching { auth.currentUser }.getOrNull() },
      onUnauthenticated = {},
      scope = scope,
    )
    onDispose { auth.removeAuthStateListener(listener) }
  }

  val user = currentUser
  if (!isFirebaseInitialized || user == null) {
    AmFreenetTheme(darkTheme = false) {
      AuthScreen(
        firebaseInitialized = isFirebaseInitialized,
        onAuthSuccess = {
          if (isFirebaseInitialized) {
            currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
          }
        },
      )
    }
  } else {
    key(user.uid) {
      AmFreenetAuthenticatedApp(
        currentUserId = user.uid,
        accountDisplayName = user.displayName ?: "AM User",
        onSignOut = {
          signOut(credentialManager, scope) {
            currentUser = null
          }
        },
      )
    }
  }
}

@Composable
private fun AmFreenetAuthenticatedApp(
  currentUserId: String,
  accountDisplayName: String,
  onSignOut: () -> Unit,
) {
  val context = LocalContext.current
  val viewModel: MainViewModel =
    viewModel(
      key = currentUserId,
      factory =
        viewModelFactory {
          initializer {
            val app =
              checkNotNull(this[APPLICATION_KEY]) {
                "APPLICATION_KEY missing from CreationExtras"
              }
            val databaseId = app.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(databaseId)
            val netMonitor = NetworkMonitor(app)
            MainViewModel(
              repository = FreenetRepository(db),
              preferencesRepository = PreferencesRepository(app),
              networkMonitor = netMonitor,
              zeroBalanceProber = ZeroBalanceProber(netMonitor),
              gatewayApiClient = GatewayApiClient(),
              serviceController = AndroidServiceController(app),
              currentUserId = currentUserId,
              initialAccountName = accountDisplayName,
            )
          }
        },
    )

  val aiViewModel: AiViewModel =
    viewModel(
      key = currentUserId,
      factory = viewModelFactory { initializer { AiViewModel() } },
    )
  val aiMessages by aiViewModel.messages.collectAsStateWithLifecycle()
  val aiStreamState by aiViewModel.streamState.collectAsStateWithLifecycle()

  val preferences by viewModel.preferences.collectAsStateWithLifecycle()
  val profileUiState by viewModel.userProfileState.collectAsStateWithLifecycle()
  val sendersUiState by viewModel.globalSendersState.collectAsStateWithLifecycle()
  val filteredSenders by viewModel.filteredSenders.collectAsStateWithLifecycle()
  val logsUiState by viewModel.activityLogsState.collectAsStateWithLifecycle()
  val networkSnapshot by viewModel.networkSnapshot.collectAsStateWithLifecycle()
  val zeroBalanceProbe by viewModel.zeroBalanceProbe.collectAsStateWithLifecycle()
  val vpnState by viewModel.vpnRuntime.collectAsStateWithLifecycle()
  val senderRuntime by viewModel.senderRuntime.collectAsStateWithLifecycle()
  val connectionMode by viewModel.connectionMode.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
  val expandedSenderList by viewModel.expandedSenderList.collectAsStateWithLifecycle()
  val vpnRegions by viewModel.vpnRegions.collectAsStateWithLifecycle()
  val activeReceiverSession by viewModel.activeReceiverSession.collectAsStateWithLifecycle()
  val connectedSenderNode by viewModel.connectedSenderNode.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
  val gatewayStatus by viewModel.gatewayStatus.collectAsStateWithLifecycle()
  val transientMessage by viewModel.transientMessage.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(transientMessage) {
    val msg = transientMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearMessage()
  }

  // Runtime Notification Permission (Android 13+)
  val notifLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  // Pending VPN action when OS consent dialog is triggered
  var pendingVpnAction by remember { mutableStateOf<(() -> Unit)?>(null) }
  val vpnConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        pendingVpnAction?.invoke()
      }
      pendingVpnAction = null
    }

  val requestVpnConsentAndRun: (() -> Unit) -> Unit = { action ->
    val prepareIntent = VpnService.prepare(context)
    if (prepareIntent != null) {
      pendingVpnAction = action
      vpnConsentLauncher.launch(prepareIntent)
    } else {
      action()
    }
  }

  val resolvedDisplayName =
    preferences.displayName.ifBlank {
      (profileUiState as? UiState.Success)?.data?.displayName ?: accountDisplayName
    }

  val selectedVpnRegion =
    vpnRegions.firstOrNull { it.id == preferences.vpnServerId } ?: vpnRegions.first()

  var workspace by rememberSaveable { mutableStateOf(AppWorkspace.MODE_HUB) }

  AmFreenetTheme(darkTheme = preferences.darkMode) {
    when (workspace) {
      AppWorkspace.MODE_HUB -> {
        Scaffold(
          snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innerPadding ->
          ModeHubScreen(
            displayName = resolvedDisplayName,
            networkSnapshot = networkSnapshot,
            connectionMode = connectionMode,
            vpnState = vpnState,
            senderRuntime = senderRuntime,
            selectedVpnRegion = selectedVpnRegion,
            onlineSenderCount = filteredSenders.size,
            preferences = preferences,
            isBusy = isBusy,
            onOpenVpnMode = { workspace = AppWorkspace.VPN_MODE },
            onOpenFreenetMode = { workspace = AppWorkspace.FREENET_MODE },
            onRefreshMetrics = viewModel::refreshNetworkMetrics,
            onToggleDarkMode = viewModel::toggleDarkMode,
            onSignOut = {
              if (vpnState.connected) viewModel.stopIndependentVpn()
              if (senderRuntime.sharingActive) viewModel.stopSenderSharing()
              onSignOut()
            },
            modifier = Modifier.padding(innerPadding),
          )
        }
      }

      AppWorkspace.VPN_MODE -> {
        Scaffold(
          snackbarHost = { SnackbarHost(snackbarHostState) },
          contentWindowInsets = WindowInsets(0, 0, 0, 0),
          containerColor = Color(0xFF050A18),
        ) { innerPadding ->
          VpnScreen(
            vpnState = vpnState,
            vpnRegions = vpnRegions,
            selectedRegionId = selectedVpnRegion.id,
            onSelectRegion = viewModel::selectVpnRegion,
            onMeasureLatency = viewModel::measureVpnRegionsLatency,
            onStartVpn = { region ->
              requestVpnConsentAndRun {
                viewModel.startIndependentVpn(region, onRequestVpnConsent = {})
              }
            },
            onStopVpn = viewModel::stopIndependentVpn,
            onBackToHub = { workspace = AppWorkspace.MODE_HUB },
            modifier = Modifier.padding(innerPadding),
          )
        }
      }

      AppWorkspace.FREENET_MODE -> {
        val navController = rememberNavController()
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = navBackStackEntry?.destination?.route ?: AppDestination.Home.route

        BackHandler(enabled = currentRoute == AppDestination.Home.route) {
          workspace = AppWorkspace.MODE_HUB
        }

        val destinations =
          listOf(
            AppDestination.Home,
            AppDestination.Senders,
            AppDestination.AiAdvisor,
            AppDestination.ActivityTab,
            AppDestination.Settings,
          )

        val navigateTo: (AppDestination) -> Unit = { dest ->
          navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
          }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
          val useNavigationRail = maxWidth >= 600.dp

          Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
              if (!useNavigationRail) {
                NavigationBar(
                  containerColor = MaterialTheme.colorScheme.surface,
                ) {
                  destinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    NavigationBarItem(
                      selected = selected,
                      onClick = { navigateTo(dest) },
                      icon = { Icon(dest.icon, contentDescription = dest.label) },
                      label = { Text(dest.label) },
                      colors =
                        NavigationBarItemDefaults.colors(
                          selectedIconColor = dest.accentColor,
                          selectedTextColor = dest.accentColor,
                          indicatorColor = dest.accentColor.copy(alpha = 0.14f),
                        ),
                    )
                  }
                }
              }
            },
          ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
              if (useNavigationRail) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                  destinations.forEach { dest ->
                    val selected = currentRoute == dest.route
                    NavigationRailItem(
                      selected = selected,
                      onClick = { navigateTo(dest) },
                      icon = { Icon(dest.icon, contentDescription = dest.label) },
                      label = { Text(dest.label) },
                      colors =
                        NavigationRailItemDefaults.colors(
                          selectedIconColor = dest.accentColor,
                          selectedTextColor = dest.accentColor,
                          indicatorColor = dest.accentColor.copy(alpha = 0.14f),
                        ),
                    )
                  }
                }
              }

              Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                NavHost(
                  navController = navController,
                  startDestination = AppDestination.Home.route,
                ) {
                  composable(AppDestination.Home.route) {
                    HomeScreen(
                      displayName = resolvedDisplayName,
                      networkSnapshot = networkSnapshot,
                      zeroBalanceProbe = zeroBalanceProbe,
                      sendersUiState = sendersUiState,
                      filteredSenders = filteredSenders,
                      searchQuery = searchQuery,
                      sortOption = sortOption,
                      expandedSenderList = expandedSenderList,
                      connectionMode = connectionMode,
                      vpnState = vpnState,
                      activeReceiverSession = activeReceiverSession,
                      connectedSenderNode = connectedSenderNode,
                      isBusy = isBusy,
                      onSearchChanged = viewModel::updateSearchQuery,
                      onSortSelected = viewModel::updateSortOption,
                      onToggleExpand = viewModel::toggleExpandedSenderList,
                      onRefresh = viewModel::refreshNetworkMetrics,
                      onProbeZeroBalance = viewModel::probeZeroBalance,
                      onNavigateToSenders = { navigateTo(AppDestination.Senders) },
                      onBackToModes = { workspace = AppWorkspace.MODE_HUB },
                      onConnectSender = { sender, password ->
                        requestVpnConsentAndRun {
                          viewModel.connectToSender(
                            sender = sender,
                            password = password,
                            onRequestVpnConsent = { requestVpnConsentAndRun {} },
                            onSuccess = {},
                          )
                        }
                      },
                      onDisconnectReceiver = viewModel::disconnectReceiver,
                      onReconnectReceiver = viewModel::reconnectReceiver,
                    )
                  }

                  composable(AppDestination.Senders.route) {
                    SendersScreen(
                      defaultDisplayName = resolvedDisplayName,
                      networkSnapshot = networkSnapshot,
                      senderRuntime = senderRuntime,
                      isBusy = isBusy,
                      onVerifySource = viewModel::verifySenderNetworkSource,
                      onStartSharing = viewModel::startSenderSharing,
                      onPauseSharing = viewModel::pauseSenderSharing,
                      onResumeSharing = viewModel::resumeSenderSharing,
                      onStopSharing = viewModel::stopSenderSharing,
                    )
                  }

                  composable(AppDestination.AiAdvisor.route) {
                    AiAdvisorScreen(
                      messages = aiMessages,
                      streamState = aiStreamState,
                      networkSnapshot = networkSnapshot,
                      zeroBalanceProbe = zeroBalanceProbe,
                      senders = filteredSenders,
                      vpnState = vpnState,
                      onSendMessage = { prompt ->
                        aiViewModel.sendMessage(
                          userPrompt = prompt,
                          networkSnapshot = networkSnapshot,
                          zeroBalanceProbe = zeroBalanceProbe,
                          senders = filteredSenders,
                          vpnState = vpnState,
                        )
                      },
                      onClearChat = aiViewModel::clearConversation,
                    )
                  }

                  composable(AppDestination.ActivityTab.route) {
                    ActivityScreen(
                      networkSnapshot = networkSnapshot,
                      vpnState = vpnState,
                      logsUiState = logsUiState,
                      onRefreshMetrics = viewModel::refreshNetworkMetrics,
                    )
                  }

                  composable(AppDestination.Settings.route) {
                    SettingsScreen(
                      preferences = preferences,
                      gatewayStatus = gatewayStatus,
                      onSaveDisplayName = viewModel::updateDisplayName,
                      onToggleDarkMode = viewModel::toggleDarkMode,
                      onSaveGatewaySettings = viewModel::updateGatewayAndRelay,
                      onTestGateway = viewModel::testGatewayConnection,
                      onSignOut = {
                        if (vpnState.connected) viewModel.stopIndependentVpn()
                        if (senderRuntime.sharingActive) viewModel.stopSenderSharing()
                        onSignOut()
                      },
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
