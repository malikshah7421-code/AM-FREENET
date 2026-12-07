package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ActivityLog
import com.example.model.NetworkSnapshot
import com.example.network.VpnRuntimeState
import com.example.ui.components.StatusPill
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentMagenta
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentVividCyan
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldBg
import com.example.util.Formatters
import com.example.viewmodel.UiState

@Composable
fun ActivityScreen(
  networkSnapshot: NetworkSnapshot,
  vpnState: VpnRuntimeState,
  logsUiState: UiState<List<ActivityLog>>,
  onRefreshMetrics: () -> Unit,
) {
  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Network & Traffic Activity", style = MaterialTheme.typography.headlineMedium)
        IconButton(
          onClick = onRefreshMetrics,
          modifier = Modifier.testTag("activity_refresh_button"),
        ) {
          Icon(Icons.Default.Refresh, contentDescription = "Run speed and ping test")
        }
      }
    }

    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Live Interface Telemetry", style = MaterialTheme.typography.titleMedium)
            StatusPill(
              label = networkSnapshot.quality.label,
              color = StatusEmerald,
              backgroundColor = StatusEmeraldBg,
            )
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TelemetryColumn("Download", Formatters.formatSpeedMbps(networkSnapshot.downloadSpeedMbps), AccentVividCyan)
            TelemetryColumn("Upload", Formatters.formatSpeedMbps(networkSnapshot.uploadSpeedMbps), AccentRoyalViolet)
            TelemetryColumn("Ping", Formatters.formatPing(networkSnapshot.pingMs), StatusEmerald)
            TelemetryColumn("Jitter", Formatters.formatPing(networkSnapshot.jitterMs), StatusAmber)
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TelemetryColumn("Source", networkSnapshot.activeSource?.label ?: "Offline", AccentElectricBlue)
            TelemetryColumn("Carrier", networkSnapshot.carrierName, AccentTeal)
            TelemetryColumn("Loss", "${networkSnapshot.packetLossPercent.toInt()}%", AccentMagenta)
          }

          if (vpnState.connected) {
            Text(
              text =
                "Active Tunnel (${vpnState.serverLabel}): ↑ ${Formatters.formatBytes(vpnState.bytesUp)} • ↓ ${Formatters.formatBytes(vpnState.bytesDown)}",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }
    }

    item {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Session History", style = MaterialTheme.typography.titleLarge)
      }
    }

    when (logsUiState) {
      is UiState.Loading -> {
        item {
          Text("Loading session history...", style = MaterialTheme.typography.bodyMedium)
        }
      }
      is UiState.Error -> {
        item {
          Text(logsUiState.message, color = MaterialTheme.colorScheme.error)
        }
      }
      is UiState.Success -> {
        if (logsUiState.data.isEmpty()) {
          item {
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
              Text(
                text = "No completed sessions yet. Connect to a Sender, share data, or use VPN Mode to record real traffic logs.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
              )
            }
          }
        } else {
          items(logsUiState.data, key = { it.id }) { log ->
            Card(
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text("${log.mode} • ${log.peerName}", style = MaterialTheme.typography.titleMedium)
                  Text(log.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                  text =
                    "Data: ${Formatters.formatBytes(log.bytesTransferred)} • Duration: ${Formatters.formatDuration(log.durationSeconds)} • Avg Speed: ${Formatters.formatSpeedMbps(log.avgSpeedMbps)} • Ping: ${Formatters.formatPing(log.avgPingMs)}",
                  style = MaterialTheme.typography.bodyMedium,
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
private fun TelemetryColumn(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
  Column {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MonoMetricStyle, color = valueColor)
  }
}
