package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppPreferences
import com.example.model.ConnectionMode
import com.example.model.NetworkSnapshot
import com.example.model.SenderNode
import com.example.model.SharingSession
import com.example.model.SortOption
import com.example.model.VpnServerRegion
import com.example.model.ZeroBalanceProbeResult
import com.example.model.ZeroBalanceReachability
import com.example.network.VpnRuntimeState
import com.example.ui.components.ReceiverDashboardCard
import com.example.ui.components.SenderConnectDialog
import com.example.ui.components.SenderNodeCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberBg
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonBg
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldBg
import com.example.util.Formatters
import com.example.viewmodel.UiState

@Composable
fun HomeScreen(
  displayName: String,
  networkSnapshot: NetworkSnapshot,
  zeroBalanceProbe: ZeroBalanceProbeResult,
  sendersUiState: UiState<List<SenderNode>>,
  filteredSenders: List<SenderNode>,
  searchQuery: String,
  sortOption: SortOption,
  expandedSenderList: Boolean,
  connectionMode: ConnectionMode,
  vpnState: VpnRuntimeState,
  vpnRegions: List<VpnServerRegion>,
  preferences: AppPreferences,
  activeReceiverSession: SharingSession?,
  connectedSenderNode: SenderNode?,
  isBusy: Boolean,
  onSearchChanged: (String) -> Unit,
  onSortSelected: (SortOption) -> Unit,
  onToggleExpand: () -> Unit,
  onRefresh: () -> Unit,
  onProbeZeroBalance: () -> Unit,
  onNavigateToSenders: () -> Unit,
  onConnectSender: (SenderNode, String?) -> Unit,
  onDisconnectReceiver: () -> Unit,
  onReconnectReceiver: () -> Unit,
  onStartVpn: (VpnServerRegion) -> Unit,
  onStopVpn: () -> Unit,
  onSelectVpnRegion: (String) -> Unit,
  onMeasureVpnLatency: () -> Unit,
) {
  var selectedSenderForDialog by remember { mutableStateOf<SenderNode?>(null) }
  var showVpnDialog by remember { mutableStateOf(false) }

  val visibleSenders =
    if (expandedSenderList || filteredSenders.size <= 3) {
      filteredSenders
    } else {
      filteredSenders.take(3)
    }

  val selectedVpnRegion =
    vpnRegions.firstOrNull { it.id == preferences.vpnServerId } ?: vpnRegions.first()

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Brand Header + User Name + Live Network Pill
    item {
      Column(modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
              painter = painterResource(id = R.drawable.img_launcher_emblem_1796583054082),
              contentDescription = "AM Freenet logo",
              modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
              contentScale = ContentScale.Crop,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text(
                text = "AM FREENET",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "Mr AM ♥ • ${displayName.ifBlank { "Global User" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          val netLabel =
            when {
              !networkSnapshot.connected -> "Offline"
              networkSnapshot.activeSource != null -> networkSnapshot.activeSource.label
              else -> "Connected"
            }
          StatusPill(
            label = netLabel,
            color = if (networkSnapshot.connected) StatusEmerald else StatusCrimson,
            backgroundColor = if (networkSnapshot.connected) StatusEmeraldBg else StatusCrimsonBg,
          )
        }
      }
    }

    // 2. Active Receiver Dashboard (if connected to a Sender)
    if (activeReceiverSession != null) {
      item {
        ReceiverDashboardCard(
          session = activeReceiverSession,
          sender = connectedSenderNode,
          vpnState = vpnState,
          onDisconnect = onDisconnectReceiver,
          onRefresh = onRefresh,
          onReconnect = onReconnectReceiver,
        )
      }
    }

    // 3. Independent VPN Mode + Quick Sender Switch Strip
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Card(
          onClick = { showVpnDialog = true },
          modifier = Modifier.weight(1f).testTag("vpn_mode_card"),
          shape = RoundedCornerShape(18.dp),
          colors =
            CardDefaults.cardColors(
              containerColor =
                if (vpnState.connected && !vpnState.isReceiverTunnel) {
                  MaterialTheme.colorScheme.primaryContainer
                } else {
                  MaterialTheme.colorScheme.surface
                }
            ),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                Icons.Default.Shield,
                contentDescription = "Independent VPN Mode",
                tint = MaterialTheme.colorScheme.primary,
              )
              StatusPill(
                label =
                  if (vpnState.connected && !vpnState.isReceiverTunnel) "VPN ON" else "VPN OFF",
                color =
                  if (vpnState.connected && !vpnState.isReceiverTunnel) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                backgroundColor =
                  if (vpnState.connected && !vpnState.isReceiverTunnel) StatusEmeraldBg else MaterialTheme.colorScheme.surfaceVariant,
              )
            }
            Text("VPN Mode", style = MaterialTheme.typography.titleMedium)
            Text(
              text =
                if (vpnState.connected && !vpnState.isReceiverTunnel) {
                  "${vpnState.serverLabel} • ↓ ${Formatters.formatSpeedMbps(vpnState.downloadMbps)}"
                } else {
                  "Independent tunnel (${selectedVpnRegion.name})"
                },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Card(
          onClick = onNavigateToSenders,
          modifier = Modifier.weight(1f).testTag("quick_sender_card"),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        ) {
          Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                Icons.Default.Wifi,
                contentDescription = "Share Internet",
                tint = MaterialTheme.colorScheme.secondary,
              )
              StatusPill(
                label = if (connectionMode == ConnectionMode.SENDER_SHARING) "SHARING" else "READY",
                color = if (connectionMode == ConnectionMode.SENDER_SHARING) StatusEmerald else MaterialTheme.colorScheme.primary,
                backgroundColor = if (connectionMode == ConnectionMode.SENDER_SHARING) StatusEmeraldBg else MaterialTheme.colorScheme.primaryContainer,
              )
            }
            Text("Share Data", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Become a Sender & set quota",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }

    // 4. Zero-Balance & Network Diagnostics Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(Icons.Default.NetworkCheck, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Spacer(modifier = Modifier.width(8.dp))
              Column {
                Text("Network & Zero-Balance Bootstrap", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "Carrier: ${networkSnapshot.carrierName} • Ping: ${Formatters.formatPing(networkSnapshot.pingMs)}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            OutlinedButton(
              onClick = onProbeZeroBalance,
              modifier = Modifier.testTag("probe_zero_balance_button"),
            ) {
              Text("Probe")
            }
          }

          val probeColor =
            when (zeroBalanceProbe.reachability) {
              ZeroBalanceReachability.REACHABLE, ZeroBalanceReachability.WIFI_AVAILABLE -> StatusEmerald
              ZeroBalanceReachability.BLOCKED -> StatusCrimson
              ZeroBalanceReachability.PROBING -> StatusAmber
              ZeroBalanceReachability.UNCHECKED -> MaterialTheme.colorScheme.onSurfaceVariant
            }
          Text(
            text = zeroBalanceProbe.message,
            style = MaterialTheme.typography.bodyMedium,
            color = probeColor,
          )
        }
      }
    }

    // 5. Global Online Sender Discovery Controls
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Global Online Senders (${filteredSenders.size})",
            style = MaterialTheme.typography.titleLarge,
          )
          Row {
            IconButton(
              onClick = onRefresh,
              modifier = Modifier.testTag("refresh_senders_button"),
            ) {
              if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Senders")
              }
            }
          }
        }

        OutlinedTextField(
          value = searchQuery,
          onValueChange = onSearchChanged,
          placeholder = { Text("Search Senders by name, city, or source...") },
          leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
          singleLine = true,
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().testTag("sender_search_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          SortOption.entries.forEach { option ->
            FilterChip(
              selected = sortOption == option,
              onClick = { onSortSelected(option) },
              label = { Text(option.label) },
            )
          }
        }
      }
    }

    // 6. Sender List States
    when (sendersUiState) {
      is UiState.Loading -> {
        item {
          Row(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalArrangement = Arrangement.Center,
          ) {
            CircularProgressIndicator()
          }
        }
      }
      is UiState.Error -> {
        item {
          Card(
            colors = CardDefaults.cardColors(containerColor = StatusCrimsonBg),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = sendersUiState.message,
              color = StatusCrimson,
              modifier = Modifier.padding(16.dp),
            )
          }
        }
      }
      is UiState.Success -> {
        if (filteredSenders.isEmpty()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(20.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            ) {
              Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Image(
                  painter = painterResource(id = R.drawable.img_empty_senders_1796583055415),
                  contentDescription = "No online Senders found",
                  modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(14.dp)),
                  contentScale = ContentScale.Crop,
                )
                Text("No Online Senders Right Now", style = MaterialTheme.typography.titleMedium)
                Text(
                  text =
                    "Only live, heartbeat-verified Senders appear here. Tap Share Data to publish your own connection or Refresh to check again.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onNavigateToSenders) {
                  Text("Become First Sender")
                }
              }
            }
          }
        } else {
          items(visibleSenders, key = { it.id }) { sender ->
            SenderNodeCard(
              sender = sender,
              onClick = { selectedSenderForDialog = sender },
            )
          }

          if (filteredSenders.size > 3) {
            item {
              OutlinedButton(
                onClick = onToggleExpand,
                modifier = Modifier.fillMaxWidth().testTag("expand_senders_button"),
              ) {
                Icon(
                  imageVector = if (expandedSenderList) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                  contentDescription = null,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (expandedSenderList) {
                    "Collapse Sender List"
                  } else {
                    "Show All Senders (${filteredSenders.size})"
                  }
                )
              }
            }
          }
        }
      }
    }
  }

  // Connect to Sender Dialog
  val dialogSender = selectedSenderForDialog
  if (dialogSender != null) {
    SenderConnectDialog(
      sender = dialogSender,
      isBusy = isBusy,
      onDismiss = { selectedSenderForDialog = null },
      onConnect = { pwd ->
        onConnectSender(dialogSender, pwd)
        selectedSenderForDialog = null
      },
    )
  }

  // Independent VPN Control Dialog
  if (showVpnDialog) {
    AlertDialog(
      onDismissRequest = { showVpnDialog = false },
      title = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(modifier = Modifier.width(8.dp))
          Text("Independent VPN Mode")
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text =
              if (vpnState.connected && !vpnState.isReceiverTunnel) {
                "Connected to ${vpnState.serverLabel}\n" +
                  "↑ ${Formatters.formatSpeedMbps(vpnState.uploadMbps)} (${Formatters.formatBytes(vpnState.bytesUp)})\n" +
                  "↓ ${Formatters.formatSpeedMbps(vpnState.downloadMbps)} (${Formatters.formatBytes(vpnState.bytesDown)})\n" +
                  "Ping: ${Formatters.formatPing(vpnState.pingMs)} • IPv4/IPv6 + DNS 1.1.1.1"
              } else {
                "Connect to a VPN gateway using your device's active internet connection. Mutually exclusive with Sender Connection Mode."
              },
            style = MaterialTheme.typography.bodyMedium,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Select Server Region", style = MaterialTheme.typography.labelMedium)
            TextButton(onClick = onMeasureVpnLatency) {
              Text("Test Latency")
            }
          }

          vpnRegions.forEach { region ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                RadioButton(
                  selected = region.id == selectedVpnRegion.id,
                  onClick = { onSelectVpnRegion(region.id) },
                )
                Column {
                  Text(region.name, style = MaterialTheme.typography.bodyLarge)
                  Text(
                    "${region.country} • ${region.protocol}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Text(
                text = Formatters.formatPing(region.measuredPingMs),
                style = MonoMetricStyle,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }

          AnimatedVisibility(visible = vpnState.errorMessage != null) {
            Text(
              text = vpnState.errorMessage ?: "",
              color = StatusCrimson,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      },
      confirmButton = {
        if (vpnState.connected && !vpnState.isReceiverTunnel) {
          Button(
            onClick = {
              onStopVpn()
              showVpnDialog = false
            },
            colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
            modifier = Modifier.testTag("stop_vpn_button"),
          ) {
            Text("Stop VPN")
          }
        } else {
          Button(
            onClick = {
              onStartVpn(selectedVpnRegion)
              showVpnDialog = false
            },
            modifier = Modifier.testTag("start_vpn_button"),
          ) {
            Text("Start VPN")
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { showVpnDialog = false }) {
          Text("Close")
        }
      },
    )
  }
}
