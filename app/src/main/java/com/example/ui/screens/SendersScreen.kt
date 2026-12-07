package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.NetworkSnapshot
import com.example.model.NetworkSource
import com.example.model.SenderStatus
import com.example.network.SenderRuntimeState
import com.example.ui.components.StatusPill
import com.example.ui.components.TrafficLineChart
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentVividCyan
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberBg
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldBg
import com.example.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun SendersScreen(
  defaultDisplayName: String,
  networkSnapshot: NetworkSnapshot,
  senderRuntime: SenderRuntimeState,
  isBusy: Boolean,
  onVerifySource: suspend (NetworkSource) -> Pair<Boolean, String>,
  onStartSharing: (
    displayName: String,
    source: NetworkSource,
    region: String,
    quotaBytes: Long,
    maxReceivers: Int,
    password: String?,
  ) -> Unit,
  onPauseSharing: () -> Unit,
  onResumeSharing: () -> Unit,
  onStopSharing: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  if (senderRuntime.sharingActive) {
    ActiveSenderDashboard(
      senderRuntime = senderRuntime,
      onPause = onPauseSharing,
      onResume = onResumeSharing,
      onStop = onStopSharing,
    )
    return
  }

  var displayName by remember(defaultDisplayName) {
    mutableStateOf(defaultDisplayName.ifBlank { "Mr AM Internet" })
  }
  var region by remember { mutableStateOf("Global") }
  var selectedSource by remember {
    mutableStateOf(networkSnapshot.activeSource ?: NetworkSource.WIFI)
  }
  var sourceStatusMsg by remember { mutableStateOf<String?>(null) }

  val quotaPresets =
    listOf(
      "100 MB" to 100L * 1024L * 1024L,
      "250 MB" to 250L * 1024L * 1024L,
      "500 MB" to 500L * 1024L * 1024L,
      "1 GB" to 1024L * 1024L * 1024L,
      "2 GB" to 2L * 1024L * 1024L * 1024L,
      "5 GB" to 5L * 1024L * 1024L * 1024L,
    )
  var selectedQuotaBytes by remember { mutableLongStateOf(500L * 1024L * 1024L) }
  var customQuotaMb by remember { mutableStateOf("") }

  val receiverPresets = listOf(1, 2, 3, 5, 10)
  var maxReceivers by remember { mutableIntStateOf(3) }
  var customMaxReceivers by remember { mutableStateOf("") }

  var passwordProtected by remember { mutableStateOf(false) }
  var connectionPassword by remember { mutableStateOf("") }

  LaunchedEffect(selectedSource) {
    val (_, msg) = onVerifySource(selectedSource)
    sourceStatusMsg = msg
  }

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Column {
        Text(
          "Become a Sender",
          style = MaterialTheme.typography.headlineMedium,
          color = AccentTeal,
        )
        Text(
          text =
            "Share your existing Mobile Data or Wi-Fi connection safely. Your carrier MB balance stays on your SIM; AM Freenet meters shared traffic up to your chosen quota.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    // A. Sender Display Name & Region
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, AccentElectricBlue.copy(alpha = 0.35f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text("Public Identity (No Phone Number Exposed)", style = MaterialTheme.typography.titleMedium)
          OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it },
            label = { Text("Sender Display Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("sender_display_name_input"),
          )
          OutlinedTextField(
            value = region,
            onValueChange = { region = it },
            label = { Text("City / Region (Coarse)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("sender_region_input"),
          )
        }
      }
    }

    // B. Internet Source Selection (Two Large Cards)
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Internet Source Selection", style = MaterialTheme.typography.titleMedium)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          SourceSelectionCard(
            title = "Mobile Data",
            subtitle = "Cellular SIM connection",
            icon = Icons.Default.CellTower,
            selected = selectedSource == NetworkSource.MOBILE_DATA,
            onClick = {
              selectedSource = NetworkSource.MOBILE_DATA
              scope.launch {
                val (_, msg) = onVerifySource(NetworkSource.MOBILE_DATA)
                sourceStatusMsg = msg
              }
            },
            modifier = Modifier.weight(1f).testTag("source_mobile_card"),
          )
          SourceSelectionCard(
            title = "Wi-Fi",
            subtitle = "Active Wi-Fi access point",
            icon = Icons.Default.Wifi,
            selected = selectedSource == NetworkSource.WIFI,
            onClick = {
              selectedSource = NetworkSource.WIFI
              scope.launch {
                val (_, msg) = onVerifySource(NetworkSource.WIFI)
                sourceStatusMsg = msg
              }
            },
            modifier = Modifier.weight(1f).testTag("source_wifi_card"),
          )
        }

        if (selectedSource == NetworkSource.WIFI) {
          OutlinedButton(
            onClick = {
              val intent =
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                  Intent(Settings.Panel.ACTION_WIFI)
                } else {
                  Intent(Settings.ACTION_WIFI_SETTINGS)
                }
              context.startActivity(intent)
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Select Wi-Fi Network (Android Settings)")
          }
        }

        if (sourceStatusMsg != null) {
          Text(
            text = sourceStatusMsg ?: "",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    // C. Shared Data Quota
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Shared Data Quota", style = MaterialTheme.typography.titleMedium)
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            quotaPresets.forEach { (label, bytes) ->
              FilterChip(
                selected = customQuotaMb.isBlank() && selectedQuotaBytes == bytes,
                onClick = {
                  customQuotaMb = ""
                  selectedQuotaBytes = bytes
                },
                label = { Text(label) },
              )
            }
          }
          OutlinedTextField(
            value = customQuotaMb,
            onValueChange = { input ->
              customQuotaMb = input.filter { it.isDigit() }
              val mb = customQuotaMb.toLongOrNull()
              if (mb != null && mb > 0) {
                selectedQuotaBytes = mb * 1024L * 1024L
              }
            },
            label = { Text("Custom Quota (MB)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("custom_quota_input"),
          )
        }
      }
    }

    // D. Maximum Receiver Count & Equal Speed Policy
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Maximum Receivers (Equal Bandwidth Sharing)", style = MaterialTheme.typography.titleMedium)
          Text(
            text = "Bandwidth is divided fairly among all connected Receivers via Deficit Round-Robin scheduling.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            receiverPresets.forEach { count ->
              FilterChip(
                selected = customMaxReceivers.isBlank() && maxReceivers == count,
                onClick = {
                  customMaxReceivers = ""
                  maxReceivers = count
                },
                label = { Text("$count ${if (count == 1) "Receiver" else "Receivers"}") },
              )
            }
          }
          OutlinedTextField(
            value = customMaxReceivers,
            onValueChange = { input ->
              customMaxReceivers = input.filter { it.isDigit() }
              val count = customMaxReceivers.toIntOrNull()
              if (count != null && count in 1..50) {
                maxReceivers = count
              }
            },
            label = { Text("Custom Max Receivers (1–50)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }

    // E. Optional Connection Password
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text("Connection Password", style = MaterialTheme.typography.titleMedium)
              Text(
                text = if (passwordProtected) "Password Protected (PBKDF2 hashed)" else "Open Connection",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = passwordProtected,
              onCheckedChange = { passwordProtected = it },
              modifier = Modifier.testTag("password_protection_switch"),
            )
          }
          if (passwordProtected) {
            OutlinedTextField(
              value = connectionPassword,
              onValueChange = { connectionPassword = it },
              label = { Text("Set Connection Password") },
              singleLine = true,
              visualTransformation = PasswordVisualTransformation(),
              modifier = Modifier.fillMaxWidth().testTag("sender_setup_password_input"),
            )
          }
        }
      }
    }

    // F. Start Sharing Button
    item {
      Button(
        onClick = {
          onStartSharing(
            displayName,
            selectedSource,
            region,
            selectedQuotaBytes,
            maxReceivers,
            connectionPassword.takeIf { passwordProtected },
          )
        },
        enabled = !isBusy && displayName.trim().length >= 2 && (!passwordProtected || connectionPassword.length >= 4),
        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("start_sharing_button"),
        shape = RoundedCornerShape(16.dp),
      ) {
        Text("Start Sharing", style = MaterialTheme.typography.titleMedium)
      }
    }
  }
}

@Composable
private fun SourceSelectionCard(
  title: String,
  subtitle: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Card(
    onClick = onClick,
    modifier = modifier,
    shape = RoundedCornerShape(18.dp),
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
      ),
    border =
      BorderStroke(
        width = if (selected) 2.dp else 1.dp,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
      ),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Active Sender Dashboard:
 * - Displays live telemetry, real-time usage graph, and Pause/Resume/Stop controls.
 * - Strictly obeys product rule: NO individual Remove/Kick/Disconnect/Block Receiver control.
 */
@Composable
private fun ActiveSenderDashboard(
  senderRuntime: SenderRuntimeState,
  onPause: () -> Unit,
  onResume: () -> Unit,
  onStop: () -> Unit,
) {
  var showStopConfirm by remember { mutableStateOf(false) }

  val remaining = (senderRuntime.quotaBytes - senderRuntime.usedBytes).coerceAtLeast(0L)
  val progress =
    if (senderRuntime.quotaBytes > 0) {
      (senderRuntime.usedBytes.toFloat() / senderRuntime.quotaBytes.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }
  val durationSec =
    if (senderRuntime.startedAtMs > 0L) ((System.currentTimeMillis() - senderRuntime.startedAtMs) / 1000L) else 0L

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    contentPadding = PaddingValues(16.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    item {
      Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
      ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text("Sender Dashboard", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              Text(senderRuntime.displayName, style = MaterialTheme.typography.titleLarge)
              Text(
                "Source: ${senderRuntime.source.label} • Relay Port: ${senderRuntime.localRelayPort}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            StatusPill(
              label = if (senderRuntime.paused) "PAUSED" else "ONLINE",
              color = if (senderRuntime.paused) StatusAmber else StatusEmerald,
              backgroundColor = if (senderRuntime.paused) StatusAmberBg else StatusEmeraldBg,
            )
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DashboardMetric("Upload", Formatters.formatSpeedMbps(senderRuntime.liveUploadMbps), AccentRoyalViolet)
            DashboardMetric("Download", Formatters.formatSpeedMbps(senderRuntime.liveDownloadMbps), AccentVividCyan)
            DashboardMetric("Ping", Formatters.formatPing(senderRuntime.pingMs), StatusEmerald)
            DashboardMetric("Duration", Formatters.formatDuration(durationSec), AccentElectricBlue)
          }

          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            DashboardMetric("Receivers", "${senderRuntime.activeReceivers} / ${senderRuntime.maxReceivers}", AccentTeal)
            DashboardMetric("Fair Share", "${Formatters.formatSpeedMbps(senderRuntime.allocatedPerReceiverMbps)}/user", AccentRoyalViolet)
            DashboardMetric("Remaining", Formatters.formatBytes(remaining), StatusEmerald)
          }

          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text("Used: ${Formatters.formatBytes(senderRuntime.usedBytes)}", style = MaterialTheme.typography.labelMedium)
              Text("Quota: ${Formatters.formatBytes(senderRuntime.quotaBytes)}", style = MaterialTheme.typography.labelMedium)
            }
            LinearProgressIndicator(
              progress = { progress },
              modifier = Modifier.fillMaxWidth().height(8.dp),
            )
          }

          Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            if (senderRuntime.paused) {
              Button(
                onClick = onResume,
                modifier = Modifier.weight(1f).testTag("resume_sharing_button"),
              ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Resume")
              }
            } else {
              OutlinedButton(
                onClick = onPause,
                modifier = Modifier.weight(1f).testTag("pause_sharing_button"),
              ) {
                Icon(Icons.Default.Pause, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pause")
              }
            }

            Button(
              onClick = {
                if (senderRuntime.activeReceivers > 0) {
                  showStopConfirm = true
                } else {
                  onStop()
                }
              },
              colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
              modifier = Modifier.weight(1f).testTag("stop_sharing_button"),
            ) {
              Icon(Icons.Default.Stop, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text("Stop")
            }
          }
        }
      }
    }

    item {
      TrafficLineChart(samples = senderRuntime.trafficHistory)
    }

    item {
      Text("Session Events", style = MaterialTheme.typography.titleMedium)
    }

    items(senderRuntime.events) { event ->
      Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Text(
          text = event,
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.fillMaxWidth().padding(12.dp),
        )
      }
    }
  }

  if (showStopConfirm) {
    AlertDialog(
      onDismissRequest = { showStopConfirm = false },
      title = { Text("Stop Sharing Session?") },
      text = {
        Text(
          "${senderRuntime.activeReceivers} Receiver(s) are currently connected. Stopping permanently ends the entire sharing session for all connected Receivers."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showStopConfirm = false
            onStop()
          },
          colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
        ) {
          Text("Stop Sharing")
        }
      },
      dismissButton = {
        TextButton(onClick = { showStopConfirm = false }) {
          Text("Keep Active")
        }
      },
    )
  }
}

@Composable
private fun DashboardMetric(
  label: String,
  value: String,
  valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
  Column {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MonoMetricStyle, color = valueColor)
  }
}
