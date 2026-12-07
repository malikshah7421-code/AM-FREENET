package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.NetworkSource
import com.example.model.SenderNode
import com.example.model.SenderStatus
import com.example.model.SharingSession
import com.example.model.TrafficSample
import com.example.network.VpnRuntimeState
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentVividCyan
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberBg
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonBg
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldBg
import com.example.util.Formatters

@Composable
fun StatusPill(
  label: String,
  color: Color,
  backgroundColor: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    color = backgroundColor,
    shape = RoundedCornerShape(50),
    modifier = modifier,
  ) {
    Text(
      text = label,
      color = color,
      style = MaterialTheme.typography.labelMedium,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun SenderNodeCard(
  sender: SenderNode,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val effStatus = sender.effectiveStatus
  val (badgeColor, badgeBg) =
    when (effStatus) {
      SenderStatus.ONLINE -> StatusEmerald to StatusEmeraldBg
      SenderStatus.BUSY, SenderStatus.PAUSED -> StatusAmber to StatusAmberBg
      SenderStatus.FULL, SenderStatus.OFFLINE -> StatusCrimson to StatusCrimsonBg
    }

  val quotaRatio =
    if (sender.quotaBytes > 0) {
      (sender.usedBytes.toFloat() / sender.quotaBytes.toFloat()).coerceIn(0f, 1f)
    } else {
      0f
    }

  Card(
    onClick = onClick,
    modifier = modifier.fillMaxWidth().testTag("sender_card_${sender.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          val sourceTint =
            if (sender.parsedSource == NetworkSource.MOBILE_DATA) AccentRoyalViolet else AccentTeal
          Surface(
            shape = CircleShape,
            color = sourceTint.copy(alpha = 0.14f),
            modifier = Modifier.size(38.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector =
                  if (sender.parsedSource == NetworkSource.MOBILE_DATA) {
                    Icons.Default.CellTower
                  } else {
                    Icons.Default.Wifi
                  },
                contentDescription = sender.parsedSource.label,
                tint = sourceTint,
                modifier = Modifier.size(20.dp),
              )
            }
          }
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = sender.displayName,
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.Public,
                contentDescription = "Region",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(13.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "${sender.region} • ${sender.parsedSource.label}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(
            imageVector = if (sender.passwordProtected) Icons.Default.Lock else Icons.Default.LockOpen,
            contentDescription = if (sender.passwordProtected) "Password protected" else "Open connection",
            tint = if (sender.passwordProtected) StatusAmber else StatusEmerald,
            modifier = Modifier.size(18.dp),
          )
          StatusPill(label = effStatus.label, color = badgeColor, backgroundColor = badgeBg)
        }
      }

      // Real speed, throughput, download, ping & quality grid
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        MetricColumn("Upload", Formatters.formatSpeedMbps(sender.uploadSpeedMbps), AccentRoyalViolet)
        MetricColumn(
          "Download",
          if (sender.downloadSpeedMbps > 0.0) Formatters.formatSpeedMbps(sender.downloadSpeedMbps) else "Not measured",
          AccentVividCyan,
        )
        MetricColumn("Ping", Formatters.formatPing(sender.pingMs), StatusEmerald)
        MetricColumn("Quality", sender.parsedQuality.label, AccentElectricBlue)
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        MetricColumn(
          "Throughput",
          if (sender.throughputMbps > 0.0) Formatters.formatSpeedMbps(sender.throughputMbps) else "Not measured",
        )
        MetricColumn(
          "Receivers",
          "${sender.activeReceivers} / ${sender.maxReceivers}",
        )
        MetricColumn(
          "Security",
          if (sender.passwordProtected) "Password" else "Open",
        )
      }

      // Data Quota Progress
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Remaining: ${Formatters.formatBytes(sender.remainingBytes)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Used ${Formatters.formatBytes(sender.usedBytes)} / ${Formatters.formatBytes(sender.quotaBytes)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        LinearProgressIndicator(
          progress = { 1f - quotaRatio },
          modifier = Modifier.fillMaxWidth().height(6.dp),
          color = if (sender.remainingBytes > 0) MaterialTheme.colorScheme.primary else StatusCrimson,
          trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun MetricColumn(
  label: String,
  value: String,
  valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
  Column {
    Text(
      text = label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MonoMetricStyle,
      color = valueColor,
    )
  }
}

@Composable
fun SenderConnectDialog(
  sender: SenderNode,
  isBusy: Boolean,
  onDismiss: () -> Unit,
  onConnect: (password: String?) -> Unit,
) {
  var password by remember { mutableStateOf("") }
  val isFull = sender.activeReceivers >= sender.maxReceivers || sender.effectiveStatus == SenderStatus.FULL
  val isUnavailable = sender.effectiveStatus == SenderStatus.OFFLINE || sender.effectiveStatus == SenderStatus.PAUSED

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column {
        Text(sender.displayName, style = MaterialTheme.typography.titleLarge)
        Text(
          "${sender.region} • ${sender.parsedSource.label} • ${sender.effectiveStatus.label}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            "Available Data: ${Formatters.formatBytes(sender.remainingBytes)} of ${Formatters.formatBytes(sender.quotaBytes)}\n" +
              "Upload: ${Formatters.formatSpeedMbps(sender.uploadSpeedMbps)} • Ping: ${Formatters.formatPing(sender.pingMs)}\n" +
              "Quality: ${sender.parsedQuality.label} • Users: ${sender.activeReceivers} / ${sender.maxReceivers}",
          style = MaterialTheme.typography.bodyMedium,
        )

        val estimatedPerUser =
          sender.uploadSpeedMbps / (sender.activeReceivers + 1).coerceAtLeast(1)
        Text(
          text = "Equal Bandwidth Allocation: ~${Formatters.formatSpeedMbps(estimatedPerUser)} fair share",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
        )

        if (isFull) {
          Text(
            text = "Full — Maximum users reached.",
            color = StatusCrimson,
            fontWeight = FontWeight.Bold,
          )
        } else if (sender.passwordProtected) {
          OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Connection Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag("sender_password_input"),
          )
        } else {
          Text(
            text = "Open Connection — No password required.",
            style = MaterialTheme.typography.bodyMedium,
            color = StatusEmerald,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConnect(password.takeIf { sender.passwordProtected }) },
        enabled = !isFull && !isUnavailable && !isBusy && (!sender.passwordProtected || password.isNotBlank()),
        modifier = Modifier.testTag("confirm_connect_sender_button"),
      ) {
        Text(if (isFull) "Full" else "Connect")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
fun ReceiverDashboardCard(
  session: SharingSession,
  sender: SenderNode?,
  vpnState: VpnRuntimeState,
  onDisconnect: () -> Unit,
  onRefresh: () -> Unit,
  onReconnect: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val totalQuota = sender?.quotaBytes ?: vpnState.quotaBytes.coerceAtLeast(1L)
  val used = (vpnState.bytesUp + vpnState.bytesDown).coerceAtLeast(session.bytesUsed)
  val remaining = (totalQuota - used).coerceAtLeast(0L)
  val durationSec =
    if (vpnState.startedAtMs > 0L) ((System.currentTimeMillis() - vpnState.startedAtMs) / 1000L) else 0L

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
  ) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text("Connected as Receiver", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
          Text(session.senderDisplayName, style = MaterialTheme.typography.titleLarge)
        }
        StatusPill(
          label = if (vpnState.connected) "ACTIVE" else "CONNECTING",
          color = StatusEmerald,
          backgroundColor = StatusEmeraldBg,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        MetricColumn("Download", Formatters.formatSpeedMbps(vpnState.downloadMbps))
        MetricColumn("Upload", Formatters.formatSpeedMbps(vpnState.uploadMbps))
        MetricColumn("Ping", Formatters.formatPing(vpnState.pingMs))
        MetricColumn("Duration", Formatters.formatDuration(durationSec))
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        MetricColumn("Shared Quota", Formatters.formatBytes(totalQuota))
        MetricColumn("Used", Formatters.formatBytes(used))
        MetricColumn("Remaining", Formatters.formatBytes(remaining))
      }

      Text(
        text = "Equal Fair Share: ~${Formatters.formatSpeedMbps(session.allocatedBandwidthMbps)} • Quality: ${sender?.parsedQuality?.label ?: "Good"}",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
          onClick = onDisconnect,
          colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
          modifier = Modifier.weight(1f).testTag("receiver_disconnect_button"),
        ) {
          Text("Disconnect")
        }
        OutlinedButton(onClick = onRefresh, modifier = Modifier.weight(1f)) {
          Text("Refresh")
        }
        OutlinedButton(onClick = onReconnect, modifier = Modifier.weight(1f)) {
          Text("Reconnect")
        }
      }
    }
  }
}

@Composable
fun TrafficLineChart(
  samples: List<TrafficSample>,
  modifier: Modifier = Modifier,
) {
  val lineColor = AccentRoyalViolet
  val secondaryColor = AccentVividCyan
  val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)

  Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Default.Speed, contentDescription = null, tint = lineColor, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Real-Time Throughput (Mbps)", style = MaterialTheme.typography.labelMedium)
        }
        Text(
          text = samples.lastOrNull()?.let { "↑ ${Formatters.formatSpeedMbps(it.uploadMbps)}" } ?: "Sampling...",
          style = MonoMetricStyle,
          color = lineColor,
        )
      }
      Spacer(modifier = Modifier.height(10.dp))
      Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
        val w = size.width
        val h = size.height
        // Horizontal gridlines
        for (step in 1..3) {
          val y = h * (step / 4f)
          drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }
        if (samples.size < 2) return@Canvas
        val maxVal = samples.maxOf { maxOf(it.uploadMbps, it.downloadMbps, 1.0) }.toFloat()
        val upPath = Path()
        val downPath = Path()
        samples.forEachIndexed { idx, s ->
          val x = (idx.toFloat() / (samples.size - 1).coerceAtLeast(1)) * w
          val yUp = h - ((s.uploadMbps.toFloat() / maxVal) * (h * 0.85f)) - 4f
          val yDown = h - ((s.downloadMbps.toFloat() / maxVal) * (h * 0.85f)) - 4f
          if (idx == 0) {
            upPath.moveTo(x, yUp)
            downPath.moveTo(x, yDown)
          } else {
            upPath.lineTo(x, yUp)
            downPath.lineTo(x, yDown)
          }
        }
        drawPath(downPath, color = secondaryColor.copy(alpha = 0.65f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawPath(upPath, color = lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
      }
    }
  }
}
