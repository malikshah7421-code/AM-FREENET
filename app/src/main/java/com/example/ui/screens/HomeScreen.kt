package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ConnectionMode
import com.example.model.NetworkSnapshot
import com.example.model.SenderNode
import com.example.model.SharingSession
import com.example.model.SortOption
import com.example.model.ZeroBalanceProbeResult
import com.example.model.ZeroBalanceReachability
import com.example.network.VpnRuntimeState
import com.example.ui.components.ReceiverDashboardCard
import com.example.ui.components.SenderConnectDialog
import com.example.ui.components.SenderNodeCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentVividCyan
import com.example.ui.theme.BrandCobalt
import com.example.ui.theme.StatusAmber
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
  activeReceiverSession: SharingSession?,
  connectedSenderNode: SenderNode?,
  isBusy: Boolean,
  onSearchChanged: (String) -> Unit,
  onSortSelected: (SortOption) -> Unit,
  onToggleExpand: () -> Unit,
  onRefresh: () -> Unit,
  onProbeZeroBalance: () -> Unit,
  onNavigateToSenders: () -> Unit,
  onBackToModes: () -> Unit,
  onConnectSender: (SenderNode, String?) -> Unit,
  onDisconnectReceiver: () -> Unit,
  onReconnectReceiver: () -> Unit,
) {
  var selectedSenderForDialog by remember { mutableStateOf<SenderNode?>(null) }

  val visibleSenders =
    if (expandedSenderList || filteredSenders.size <= 3) {
      filteredSenders
    } else {
      filteredSenders.take(3)
    }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // 1. Colorful Freenet Header + Switch Mode Action + Live Network Pill
    item {
      Column(modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
              modifier = Modifier.size(48.dp),
            ) {
              IconButton(
                onClick = onBackToModes,
                modifier = Modifier.size(48.dp).testTag("back_to_modes_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = "Back to Mode Hub",
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Image(
              painter = painterResource(id = R.drawable.img_launcher_emblem_1796583054082),
              contentDescription = "AM Freenet logo",
              modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
              contentScale = ContentScale.Crop,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
              Text(
                text = "FREENET",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "Mr AM ♥ • ${displayName.ifBlank { "Global User" }}",
                style = MaterialTheme.typography.bodySmall,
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

    // 3. Colorful Share Data Hero Banner Card
    item {
      Card(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onNavigateToSenders)
            .testTag("quick_sender_card"),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth()
              .background(
                Brush.linearGradient(
                  colors = listOf(Color(0xFF047857), AccentTeal, BrandCobalt)
                )
              )
              .padding(18.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
              modifier = Modifier.weight(1f),
            ) {
              Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.22f),
                modifier = Modifier.size(48.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Default.WifiTethering,
                    contentDescription = "Share Internet",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                  )
                }
              }
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = "Share Your Data",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                  )
                  StatusPill(
                    label = if (connectionMode == ConnectionMode.SENDER_SHARING) "SHARING" else "SENDER",
                    color = Color(0xFF064E3B),
                    backgroundColor = Color(0xFFA7F3D0),
                  )
                }
                Text(
                  text = "Become a Sender, set custom quota & share fairly",
                  style = MaterialTheme.typography.bodyMedium,
                  color = Color.White.copy(alpha = 0.90f),
                )
              }
            }
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowForward,
              contentDescription = "Go to Share Data",
              tint = Color.White,
            )
          }
        }
      }
    }

    // 4. Colorful Zero-Balance & Network Diagnostics Card
    item {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AccentRoyalViolet.copy(alpha = 0.38f)),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Surface(
                shape = CircleShape,
                color = AccentRoyalViolet.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    Icons.Default.NetworkCheck,
                    contentDescription = null,
                    tint = AccentRoyalViolet,
                    modifier = Modifier.size(22.dp),
                  )
                }
              }
              Spacer(modifier = Modifier.width(10.dp))
              Column {
                Text("Zero-Balance Bootstrap", style = MaterialTheme.typography.titleMedium)
                Text(
                  text = "Carrier: ${networkSnapshot.carrierName} • Ping: ${Formatters.formatPing(networkSnapshot.pingMs)}",
                  style = MaterialTheme.typography.bodyMedium,
                  color = AccentVividCyan,
                )
              }
            }
            Button(
              onClick = onProbeZeroBalance,
              colors = ButtonDefaults.buttonColors(containerColor = AccentRoyalViolet),
              shape = RoundedCornerShape(12.dp),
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
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Global Online Senders",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.Bold,
            )
            StatusPill(
              label = "${filteredSenders.size}",
              color = AccentElectricBlue,
              backgroundColor = AccentElectricBlue.copy(alpha = 0.14f),
            )
          }
          IconButton(
            onClick = onRefresh,
            modifier = Modifier.size(48.dp).testTag("refresh_senders_button"),
          ) {
            if (isBusy) {
              CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
              Icon(
                Icons.Default.Refresh,
                contentDescription = "Refresh Senders",
                tint = AccentElectricBlue,
              )
            }
          }
        }

        OutlinedTextField(
          value = searchQuery,
          onValueChange = onSearchChanged,
          placeholder = { Text("Search Senders by name, city, or source...") },
          leadingIcon = {
            Icon(
              Icons.Default.Search,
              contentDescription = null,
              tint = AccentElectricBlue,
            )
          },
          singleLine = true,
          shape = RoundedCornerShape(16.dp),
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
              colors =
                FilterChipDefaults.filterChipColors(
                  selectedContainerColor = AccentElectricBlue.copy(alpha = 0.18f),
                  selectedLabelColor = AccentElectricBlue,
                ),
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
            CircularProgressIndicator(color = AccentElectricBlue)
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
              border = BorderStroke(1.dp, AccentTeal.copy(alpha = 0.4f)),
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
                Text(
                  text = "No Online Senders Right Now",
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text =
                    "Only live, heartbeat-verified Senders appear here. Tap Share Your Data to publish your connection or Refresh to check again.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                  onClick = onNavigateToSenders,
                  colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                ) {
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
}
