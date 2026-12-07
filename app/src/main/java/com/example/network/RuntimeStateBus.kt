package com.example.network

import com.example.model.ConnectionMode
import com.example.model.NetworkSource
import com.example.model.SenderStatus
import com.example.model.TrafficSample
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class VpnRuntimeState(
  val connected: Boolean = false,
  val connecting: Boolean = false,
  val isReceiverTunnel: Boolean = false,
  val serverLabel: String = "Disconnected",
  val tunnelIp: String = "10.88.0.2",
  val dnsLabel: String = "1.1.1.1 • 8.8.8.8",
  val relayActive: Boolean = false,
  val bytesUp: Long = 0L,
  val bytesDown: Long = 0L,
  val uploadMbps: Double = 0.0,
  val downloadMbps: Double = 0.0,
  val pingMs: Long = -1L,
  val startedAtMs: Long = 0L,
  val quotaBytes: Long = 0L,
  val quotaExhausted: Boolean = false,
  val errorMessage: String? = null,
)

data class SenderRuntimeState(
  val sharingActive: Boolean = false,
  val paused: Boolean = false,
  val displayName: String = "",
  val source: NetworkSource = NetworkSource.WIFI,
  val status: SenderStatus = SenderStatus.OFFLINE,
  val quotaBytes: Long = 0L,
  val usedBytes: Long = 0L,
  val activeReceivers: Int = 0,
  val maxReceivers: Int = 3,
  val allocatedPerReceiverMbps: Double = 0.0,
  val liveUploadMbps: Double = 0.0,
  val liveDownloadMbps: Double = 0.0,
  val pingMs: Long = -1L,
  val localRelayPort: Int = 0,
  val startedAtMs: Long = 0L,
  val events: List<String> = emptyList(),
  val trafficHistory: List<TrafficSample> = emptyList(),
)

/**
 * Process-wide reactive telemetry bus connecting background Services (VpnService &
 * SenderSharingService) with Jetpack Compose ViewModels.
 */
object RuntimeStateBus {
  private val _vpnState = MutableStateFlow(VpnRuntimeState())
  val vpnState: StateFlow<VpnRuntimeState> = _vpnState.asStateFlow()

  private val _senderState = MutableStateFlow(SenderRuntimeState())
  val senderState: StateFlow<SenderRuntimeState> = _senderState.asStateFlow()

  private val _connectionMode = MutableStateFlow(ConnectionMode.DISCONNECTED)
  val connectionMode: StateFlow<ConnectionMode> = _connectionMode.asStateFlow()

  fun updateVpnState(transform: (VpnRuntimeState) -> VpnRuntimeState) {
    _vpnState.update(transform)
    syncConnectionMode()
  }

  fun updateSenderState(transform: (SenderRuntimeState) -> SenderRuntimeState) {
    _senderState.update(transform)
    syncConnectionMode()
  }

  fun appendSenderEvent(event: String) {
    _senderState.update { state ->
      state.copy(events = (listOf(event) + state.events).take(25))
    }
  }

  fun appendTrafficSample(sample: TrafficSample) {
    _senderState.update { state ->
      state.copy(trafficHistory = (state.trafficHistory + sample).takeLast(40))
    }
  }

  private fun syncConnectionMode() {
    val vpn = _vpnState.value
    val sender = _senderState.value
    _connectionMode.value =
      when {
        sender.sharingActive -> ConnectionMode.SENDER_SHARING
        vpn.connected && vpn.isReceiverTunnel -> ConnectionMode.RECEIVER_CONNECTED
        vpn.connected -> ConnectionMode.INDEPENDENT_VPN
        else -> ConnectionMode.DISCONNECTED
      }
  }
}
