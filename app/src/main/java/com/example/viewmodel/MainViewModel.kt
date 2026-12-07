package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FreenetRepository
import com.example.data.PreferencesRepository
import com.example.model.ActivityLog
import com.example.model.ActivityMode
import com.example.model.AppPreferences
import com.example.model.ConnectionMode
import com.example.model.NetworkQuality
import com.example.model.NetworkSnapshot
import com.example.model.NetworkSource
import com.example.model.SenderNode
import com.example.model.SenderStatus
import com.example.model.SessionStatus
import com.example.model.SharingSession
import com.example.model.SortOption
import com.example.model.UserProfile
import com.example.model.VpnServerRegion
import com.example.model.ZeroBalanceProbeResult
import com.example.network.GatewayApiClient
import com.example.network.NetworkMonitor
import com.example.network.RuntimeStateBus
import com.example.network.SenderRuntimeState
import com.example.network.ServiceController
import com.example.network.VpnRuntimeState
import com.example.network.ZeroBalanceProber
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

class MainViewModel(
  private val repository: FreenetRepository,
  private val preferencesRepository: PreferencesRepository,
  private val networkMonitor: NetworkMonitor,
  private val zeroBalanceProber: ZeroBalanceProber,
  private val gatewayApiClient: GatewayApiClient,
  private val serviceController: ServiceController,
  private val currentUserId: String,
  initialAccountName: String,
) : ViewModel() {

  val preferences: StateFlow<AppPreferences> =
    preferencesRepository.preferences.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
      initialValue = AppPreferences(),
    )

  val userProfileState: StateFlow<UiState<UserProfile?>> =
    repository.observeUserProfile(currentUserId)
      .toUiState("Failed to load profile")

  val globalSendersState: StateFlow<UiState<List<SenderNode>>> =
    repository.observeGlobalSenders()
      .toUiState("Failed to load global Senders")

  val mySessionsState: StateFlow<UiState<List<SharingSession>>> =
    repository.observeMySessions(currentUserId)
      .toUiState("Failed to load active sessions")

  val activityLogsState: StateFlow<UiState<List<ActivityLog>>> =
    repository.observeActivityLogs(currentUserId)
      .toUiState("Failed to load activity history")

  val vpnRuntime: StateFlow<VpnRuntimeState> = RuntimeStateBus.vpnState
  val senderRuntime: StateFlow<SenderRuntimeState> = RuntimeStateBus.senderState
  val connectionMode: StateFlow<ConnectionMode> = RuntimeStateBus.connectionMode

  private val _networkSnapshot = MutableStateFlow(networkMonitor.readCurrentSnapshot())
  val networkSnapshot: StateFlow<NetworkSnapshot> = _networkSnapshot.asStateFlow()

  private val _zeroBalanceProbe = MutableStateFlow(ZeroBalanceProbeResult())
  val zeroBalanceProbe: StateFlow<ZeroBalanceProbeResult> = _zeroBalanceProbe.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _sortOption = MutableStateFlow(SortOption.FASTEST_SPEED)
  val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

  private val _expandedSenderList = MutableStateFlow(false)
  val expandedSenderList: StateFlow<Boolean> = _expandedSenderList.asStateFlow()

  private val _activeReceiverSession = MutableStateFlow<SharingSession?>(null)
  val activeReceiverSession: StateFlow<SharingSession?> = _activeReceiverSession.asStateFlow()

  private val _connectedSenderNode = MutableStateFlow<SenderNode?>(null)
  val connectedSenderNode: StateFlow<SenderNode?> = _connectedSenderNode.asStateFlow()

  private val _transientMessage = MutableStateFlow<String?>(null)
  val transientMessage: StateFlow<String?> = _transientMessage.asStateFlow()

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _gatewayStatus = MutableStateFlow<String>("Standalone Firestore Mode (Gateway optional)")
  val gatewayStatus: StateFlow<String> = _gatewayStatus.asStateFlow()

  private val _vpnRegions = MutableStateFlow(DEFAULT_VPN_REGIONS)
  val vpnRegions: StateFlow<List<VpnServerRegion>> = _vpnRegions.asStateFlow()

  val filteredSenders: StateFlow<List<SenderNode>> =
    combine(globalSendersState, _searchQuery, _sortOption) { state, query, sort ->
      val raw = (state as? UiState.Success)?.data ?: emptyList()
      val q = query.trim().lowercase()
      val matched =
        if (q.isEmpty()) {
          raw
        } else {
          raw.filter {
            it.displayName.lowercase().contains(q) ||
              it.region.lowercase().contains(q) ||
              it.parsedSource.label.lowercase().contains(q)
          }
        }
      when (sort) {
        SortOption.FASTEST_SPEED -> matched.sortedByDescending { it.uploadSpeedMbps }
        SortOption.LOWEST_PING ->
          matched.sortedBy { if (it.pingMs < 0) Long.MAX_VALUE else it.pingMs }
        SortOption.MOST_AVAILABLE_DATA -> matched.sortedByDescending { it.remainingBytes }
        SortOption.BEST_QUALITY -> matched.sortedBy { it.parsedQuality.ordinal }
        SortOption.REGION -> matched.sortedBy { it.region.lowercase() }
      }
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
      initialValue = emptyList(),
    )

  init {
    viewModelScope.launch {
      repository.ensureUserProfile(
        defaultDisplayName = initialAccountName.ifBlank { "AM User" },
        darkMode = false,
      )
    }

    viewModelScope.launch {
      networkMonitor.observeNetworkChanges().collect { snap ->
        _networkSnapshot.value = snap
      }
    }

    // Monitor connected Sender availability and quota exhaustion while in Receiver mode
    viewModelScope.launch {
      combine(globalSendersState, _activeReceiverSession, vpnRuntime) { sendersUi, session, vpn ->
        Triple(sendersUi, session, vpn)
      }.collect { (sendersUi, session, vpn) ->
        if (session != null) {
          if (vpn.quotaExhausted) {
            handleAutoDisconnectReceiver(session, SessionStatus.QUOTA_EXHAUSTED, "Sender quota exhausted. Disconnected automatically.")
            return@collect
          }
          val list = (sendersUi as? UiState.Success)?.data ?: return@collect
          val liveSender = list.firstOrNull { it.id == session.senderId }
          if (liveSender != null) {
            _connectedSenderNode.value = liveSender
            if (liveSender.parsedStatus == SenderStatus.OFFLINE || liveSender.remainingBytes <= 0L) {
              handleAutoDisconnectReceiver(
                session,
                if (liveSender.remainingBytes <= 0L) SessionStatus.QUOTA_EXHAUSTED else SessionStatus.SENDER_OFFLINE,
                "Sender disconnected or ran out of quota.",
              )
            }
          }
        }
      }
    }
  }

  private fun handleAutoDisconnectReceiver(
    session: SharingSession,
    status: SessionStatus,
    message: String,
  ) {
    viewModelScope.launch {
      val vpn = vpnRuntime.value
      val used = vpn.bytesUp + vpn.bytesDown
      val duration =
        if (vpn.startedAtMs > 0L) ((System.currentTimeMillis() - vpn.startedAtMs) / 1000L) else 0L
      serviceController.stopVpn()
      repository.disconnectReceiverSession(session, status, used)
      repository.recordActivityLog(
        mode = ActivityMode.RECEIVER,
        peerName = session.senderDisplayName,
        region = _connectedSenderNode.value?.region ?: "Global",
        bytesTransferred = used,
        durationSeconds = duration,
        avgSpeedMbps = vpn.downloadMbps,
        avgPingMs = vpn.pingMs,
        status = status.name,
      )
      _activeReceiverSession.value = null
      _connectedSenderNode.value = null
      _transientMessage.value = message
    }
  }

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun updateSortOption(option: SortOption) {
    _sortOption.value = option
  }

  fun toggleExpandedSenderList() {
    _expandedSenderList.value = !_expandedSenderList.value
  }

  fun clearMessage() {
    _transientMessage.value = null
  }

  fun refreshNetworkMetrics() {
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val (ping, jitter, loss) = networkMonitor.measurePingAndJitter()
        val downMbps = networkMonitor.measureRealDownloadMbps()
        val snap =
          networkMonitor.readCurrentSnapshot(
            measuredPingMs = ping,
            measuredJitterMs = jitter,
            measuredDownMbps = if (downMbps > 0) downMbps else null,
          ).copy(packetLossPercent = loss)
        _networkSnapshot.value = snap
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun probeZeroBalance() {
    viewModelScope.launch {
      val prefs = preferences.value
      _zeroBalanceProbe.value =
        _zeroBalanceProbe.value.copy(
          reachability = com.example.model.ZeroBalanceReachability.PROBING,
          message = "Running lightweight bootstrap reachability probe...",
        )
      val result =
        zeroBalanceProber.probeBootstrapConnectivity(
          relayHost = prefs.relayHost,
          relayPort = prefs.relayPort,
        )
      _zeroBalanceProbe.value = result
    }
  }

  fun measureVpnRegionsLatency() {
    viewModelScope.launch {
      val probeHosts = listOf("1.1.1.1", "8.8.8.8", "9.9.9.9", "208.67.222.222")
      val updated = coroutineScope {
        _vpnRegions.value.mapIndexed { idx, region ->
          async {
            val targetHost = probeHosts[idx % probeHosts.size]
            val (ping, _, _) = networkMonitor.measurePingAndJitter(host = targetHost, port = 443)
            region.copy(measuredPingMs = ping)
          }
        }.awaitAll()
      }
      _vpnRegions.value = updated
    }
  }

  fun selectVpnRegion(regionId: String) {
    viewModelScope.launch {
      val prefs = preferences.value
      preferencesRepository.updateVpnSelection(regionId, prefs.customVpnHost, prefs.customVpnPort)
    }
  }

  /**
   * Independent VPN Mode: mutually exclusive with Sender Connection Mode.
   */
  fun startIndependentVpn(
    region: VpnServerRegion,
    onRequestVpnConsent: () -> Unit,
  ) {
    viewModelScope.launch {
      if (serviceController.needsVpnConsent()) {
        onRequestVpnConsent()
        return@launch
      }
      // Mode switching rule: stop Sender or Receiver session if active
      val existingSession = _activeReceiverSession.value
      if (existingSession != null) {
        disconnectReceiver()
      }
      if (senderRuntime.value.sharingActive) {
        stopSenderSharing()
      }

      val prefs = preferences.value
      val host = prefs.customVpnHost.ifBlank { prefs.relayHost }
      val port = if (prefs.customVpnHost.isNotBlank()) prefs.customVpnPort else prefs.relayPort
      serviceController.startIndependentVpn(
        serverLabel = "${region.name} (${region.country})",
        relayHost = host,
        relayPort = port,
      )
      _transientMessage.value = "Independent VPN starting (${region.name})..."
    }
  }

  fun stopIndependentVpn() {
    viewModelScope.launch {
      val vpn = vpnRuntime.value
      val totalBytes = vpn.bytesUp + vpn.bytesDown
      val duration =
        if (vpn.startedAtMs > 0L) ((System.currentTimeMillis() - vpn.startedAtMs) / 1000L) else 0L
      serviceController.stopVpn()
      if (vpn.connected) {
        repository.recordActivityLog(
          mode = ActivityMode.VPN,
          peerName = vpn.serverLabel,
          region = vpn.serverLabel,
          bytesTransferred = totalBytes,
          durationSeconds = duration,
          avgSpeedMbps = vpn.downloadMbps,
          avgPingMs = vpn.pingMs,
          status = "COMPLETED",
        )
      }
      _transientMessage.value = "VPN disconnected."
    }
  }

  /**
   * Sender Connection Mode (Receiver connecting to a Sender):
   * Automatically stops Independent VPN Mode first if active.
   */
  fun connectToSender(
    sender: SenderNode,
    password: String?,
    onRequestVpnConsent: () -> Unit,
    onSuccess: () -> Unit,
  ) {
    viewModelScope.launch {
      if (serviceController.needsVpnConsent()) {
        onRequestVpnConsent()
        return@launch
      }
      _isBusy.value = true
      try {
        // Mode switching rule: stop Independent VPN if active
        if (vpnRuntime.value.connected && !vpnRuntime.value.isReceiverTunnel) {
          serviceController.stopVpn()
        }
        val displayName =
          preferences.value.displayName.ifBlank {
            (userProfileState.value as? UiState.Success)?.data?.displayName ?: "AM Receiver"
          }
        val result = repository.connectToSenderAsReceiver(sender, displayName, password)
        result
          .onSuccess { session ->
            _activeReceiverSession.value = session
            _connectedSenderNode.value = sender
            val relayParts = sender.relayEndpoint.split(":")
            val relayHost = relayParts.getOrNull(0) ?: ""
            val relayPort = relayParts.getOrNull(1)?.toIntOrNull() ?: 1080
            serviceController.startReceiverTunnel(
              senderName = sender.displayName,
              relayHost = relayHost,
              relayPort = relayPort,
              quotaBytes = sender.remainingBytes,
              initialUsedBytes = 0L,
            )
            _transientMessage.value = "Connected to ${sender.displayName}"
            onSuccess()
          }
          .onFailure { err ->
            _transientMessage.value = err.message ?: "Failed to connect to Sender"
          }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun disconnectReceiver() {
    viewModelScope.launch {
      val session = _activeReceiverSession.value
      val vpn = vpnRuntime.value
      val used = vpn.bytesUp + vpn.bytesDown
      val duration =
        if (vpn.startedAtMs > 0L) ((System.currentTimeMillis() - vpn.startedAtMs) / 1000L) else 0L
      serviceController.stopVpn()
      if (session != null) {
        repository.disconnectReceiverSession(session, SessionStatus.DISCONNECTED, used)
        repository.recordActivityLog(
          mode = ActivityMode.RECEIVER,
          peerName = session.senderDisplayName,
          region = _connectedSenderNode.value?.region ?: "Global",
          bytesTransferred = used,
          durationSeconds = duration,
          avgSpeedMbps = vpn.downloadMbps,
          avgPingMs = vpn.pingMs,
          status = "DISCONNECTED",
        )
      }
      _activeReceiverSession.value = null
      _connectedSenderNode.value = null
      _transientMessage.value = "Disconnected from Sender."
    }
  }

  fun reconnectReceiver() {
    val sender = _connectedSenderNode.value ?: return
    disconnectReceiver()
    connectToSender(sender, null, onRequestVpnConsent = {}, onSuccess = {})
  }

  suspend fun verifySenderNetworkSource(source: NetworkSource): Pair<Boolean, String> {
    return networkMonitor.verifySourceAvailable(source)
  }

  fun startSenderSharing(
    displayName: String,
    source: NetworkSource,
    region: String,
    quotaBytes: Long,
    maxReceivers: Int,
    password: String?,
  ) {
    viewModelScope.launch {
      _isBusy.value = true
      try {
        val (okSource, sourceMsg) = networkMonitor.verifySourceAvailable(source)
        if (!okSource) {
          _transientMessage.value = sourceMsg
          return@launch
        }
        // Mode switching rule: stop VPN/Receiver tunnel if active
        if (vpnRuntime.value.connected) {
          serviceController.stopVpn()
        }
        val (ping, _, _) = networkMonitor.measurePingAndJitter()
        val snap = networkMonitor.readCurrentSnapshot(measuredPingMs = ping)
        val prefs = preferences.value
        val relayEndpoint = "${prefs.relayHost}:${prefs.relayPort}"

        val res =
          repository.publishSenderNode(
            displayName = displayName,
            source = source,
            region = region,
            quotaBytes = quotaBytes,
            maxReceivers = maxReceivers,
            password = password,
            relayEndpoint = relayEndpoint,
            uploadSpeedMbps = snap.uploadSpeedMbps.coerceAtLeast(1.0),
            downloadSpeedMbps = snap.downloadSpeedMbps.coerceAtLeast(1.0),
            pingMs = ping,
            quality = snap.quality,
          )
        res
          .onSuccess {
            serviceController.startSenderSharing(displayName, source, quotaBytes, maxReceivers)
            _transientMessage.value = "Sharing started on ${source.label}."
          }
          .onFailure { err ->
            _transientMessage.value = err.message ?: "Unable to publish Sender node"
          }
      } finally {
        _isBusy.value = false
      }
    }
  }

  fun pauseSenderSharing() {
    viewModelScope.launch {
      serviceController.pauseSenderSharing()
      repository.updateSenderStatus(SenderStatus.PAUSED)
    }
  }

  fun resumeSenderSharing() {
    viewModelScope.launch {
      serviceController.resumeSenderSharing()
      repository.updateSenderStatus(SenderStatus.ONLINE)
    }
  }

  fun stopSenderSharing() {
    viewModelScope.launch {
      val s = senderRuntime.value
      val duration =
        if (s.startedAtMs > 0L) ((System.currentTimeMillis() - s.startedAtMs) / 1000L) else 0L
      serviceController.stopSenderSharing()
      repository.updateSenderStatus(SenderStatus.OFFLINE)
      if (s.sharingActive) {
        repository.recordActivityLog(
          mode = ActivityMode.SENDER,
          peerName = s.displayName,
          region = s.source.label,
          bytesTransferred = s.usedBytes,
          durationSeconds = duration,
          avgSpeedMbps = s.liveUploadMbps,
          avgPingMs = s.pingMs,
          status = "COMPLETED",
        )
      }
      _transientMessage.value = "Sharing stopped."
    }
  }

  fun updateDisplayName(name: String) {
    viewModelScope.launch {
      val trimmed = name.trim()
      if (trimmed.length < 2) {
        _transientMessage.value = "Display name must be at least 2 characters."
        return@launch
      }
      preferencesRepository.updateDisplayName(trimmed)
      repository.updateProfilePreferences(trimmed, preferences.value.darkMode)
      _transientMessage.value = "Display name updated."
    }
  }

  fun toggleDarkMode(enabled: Boolean) {
    viewModelScope.launch {
      preferencesRepository.setDarkMode(enabled)
      val name =
        preferences.value.displayName.ifBlank {
          (userProfileState.value as? UiState.Success)?.data?.displayName ?: "AM User"
        }
      repository.updateProfilePreferences(name, enabled)
    }
  }

  fun updateGatewayAndRelay(gatewayUrl: String, relayHost: String, relayPort: Int) {
    viewModelScope.launch {
      preferencesRepository.updateGatewayEndpoints(gatewayUrl, relayHost, relayPort)
      _transientMessage.value = "Gateway & Relay configuration saved."
    }
  }

  fun testGatewayConnection() {
    viewModelScope.launch {
      val url = preferences.value.gatewayBaseUrl
      _gatewayStatus.value = "Probing $url..."
      val res = gatewayApiClient.testGatewayReachable(url)
      _gatewayStatus.value =
        res.fold(
          onSuccess = { "Connected to Gateway (${it.region}, whitelisted=${it.carrierWhitelisted})" },
          onFailure = { "Gateway unreachable (${it.localizedMessage ?: "Offline"}) — Firestore discovery active" },
        )
    }
  }

  private fun <T> Flow<T>.toUiState(fallbackError: String): StateFlow<UiState<T>> =
    this.map<T, UiState<T>> { UiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, fallbackError, root)
        emit(UiState.Error(root.message ?: fallbackError))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = UiState.Loading,
      )

  companion object {
    private const val TAG = "MainViewModel"
    private const val STOP_TIMEOUT_MS = 5000L

    val DEFAULT_VPN_REGIONS =
      listOf(
        VpnServerRegion("sg-1", "Singapore Core", "Singapore", "sg-vpn.amfreenet.net", 1080, "SOCKS5/TUN"),
        VpnServerRegion("ae-1", "Dubai Edge", "UAE", "ae-vpn.amfreenet.net", 1080, "SOCKS5/TUN"),
        VpnServerRegion("de-1", "Frankfurt Gateway", "Germany", "de-vpn.amfreenet.net", 1080, "SOCKS5/TUN"),
        VpnServerRegion("us-1", "New York Relay", "United States", "us-vpn.amfreenet.net", 1080, "SOCKS5/TUN"),
      )
  }
}
