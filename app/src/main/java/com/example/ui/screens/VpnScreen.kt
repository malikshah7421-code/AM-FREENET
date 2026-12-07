package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.VpnServerRegion
import com.example.network.VpnRuntimeState
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentVividCyan
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.VpnCardBorder
import com.example.ui.theme.VpnCardGlass
import com.example.ui.theme.VpnDarkBgBottom
import com.example.ui.theme.VpnDarkBgMid
import com.example.ui.theme.VpnDarkBgTop
import com.example.util.Formatters
import kotlinx.coroutines.delay

@Composable
fun VpnScreen(
  vpnState: VpnRuntimeState,
  vpnRegions: List<VpnServerRegion>,
  selectedRegionId: String,
  onSelectRegion: (String) -> Unit,
  onMeasureLatency: () -> Unit,
  onStartVpn: (VpnServerRegion) -> Unit,
  onStopVpn: () -> Unit,
  onBackToHub: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBackToHub)

  var showRegionPicker by remember { mutableStateOf(false) }
  var isPingingRegions by remember { mutableStateOf(false) }

  val selectedRegion =
    vpnRegions.firstOrNull { it.id == selectedRegionId } ?: vpnRegions.first()

  val isVpnActive = vpnState.connected && !vpnState.isReceiverTunnel
  val isConnecting = vpnState.connecting && !vpnState.isReceiverTunnel

  var elapsedSec by remember { mutableLongStateOf(0L) }
  LaunchedEffect(isVpnActive, vpnState.startedAtMs) {
    if (isVpnActive && vpnState.startedAtMs > 0L) {
      while (true) {
        elapsedSec = ((System.currentTimeMillis() - vpnState.startedAtMs) / 1000L).coerceAtLeast(0L)
        delay(1000L)
      }
    } else {
      elapsedSec = 0L
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "vpn_orb_pulse")
  val pulseScale by
    infiniteTransition.animateFloat(
      initialValue = 1f,
      targetValue = if (isVpnActive || isConnecting) 1.14f else 1.04f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = if (isConnecting) 750 else 1500, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "pulse_scale",
    )

  val primaryAccent by
    animateColorAsState(
      targetValue =
        when {
          isVpnActive -> StatusEmerald
          isConnecting -> StatusAmber
          else -> AccentElectricBlue
        },
      label = "vpn_primary_accent",
    )
  val secondaryAccent by
    animateColorAsState(
      targetValue =
        when {
          isVpnActive -> AccentVividCyan
          isConnecting -> AccentVividCyan
          else -> AccentRoyalViolet
        },
      label = "vpn_secondary_accent",
    )

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(VpnDarkBgTop, VpnDarkBgMid, VpnDarkBgBottom)
          )
        )
        .windowInsetsPadding(WindowInsets.safeDrawing),
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // 1. Standalone VPN Top Header
      item {
        Row(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(
            shape = CircleShape,
            color = VpnCardGlass,
            border = BorderStroke(1.dp, VpnCardBorder),
          ) {
            IconButton(
              onClick = onBackToHub,
              modifier = Modifier.size(48.dp).testTag("vpn_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back to Mode Hub",
                tint = Color.White,
              )
            }
          }

          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = "AM VPN",
              style = MaterialTheme.typography.titleLarge,
              fontWeight = FontWeight.ExtraBold,
              color = Color.White,
            )
            Text(
              text = if (isVpnActive) "TUNNEL ENCRYPTED" else "PRIVATE TUNNEL",
              style = MaterialTheme.typography.labelSmall,
              color = primaryAccent,
            )
          }

          Surface(
            shape = RoundedCornerShape(50),
            color = primaryAccent.copy(alpha = 0.18f),
            border = BorderStroke(1.dp, primaryAccent.copy(alpha = 0.65f)),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Box(
                modifier =
                  Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(primaryAccent)
              )
              Text(
                text =
                  when {
                    isVpnActive -> "PROTECTED"
                    isConnecting -> "CONNECTING"
                    else -> "STANDBY"
                  },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White,
              )
            }
          }
        }
      }

      // 2. Central Animated Power Orb + Timer
      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp).padding(vertical = 8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(220.dp),
          ) {
            // Outer Halo Ring
            Box(
              modifier =
                Modifier
                  .size(204.dp)
                  .scale(pulseScale)
                  .clip(CircleShape)
                  .background(
                    Brush.radialGradient(
                      colors = listOf(
                        primaryAccent.copy(alpha = if (isVpnActive) 0.36f else 0.22f),
                        secondaryAccent.copy(alpha = 0.08f),
                        Color.Transparent,
                      )
                    )
                  )
            )
            // Middle Ring
            Surface(
              shape = CircleShape,
              color = primaryAccent.copy(alpha = 0.14f),
              border = BorderStroke(2.dp, primaryAccent.copy(alpha = 0.55f)),
              modifier = Modifier.size(176.dp),
            ) {}
            // Power Orb Button
            Surface(
              shape = CircleShape,
              color = Color.Transparent,
              shadowElevation = 14.dp,
              modifier =
                Modifier
                  .size(150.dp)
                  .clip(CircleShape)
                  .clickable(enabled = !isConnecting) {
                    if (isVpnActive) {
                      onStopVpn()
                    } else {
                      onStartVpn(selectedRegion)
                    }
                  }
                  .testTag("vpn_power_button"),
            ) {
              Box(
                modifier =
                  Modifier
                    .fillMaxSize()
                    .background(
                      Brush.linearGradient(
                        colors = listOf(primaryAccent, secondaryAccent)
                      )
                    ),
                contentAlignment = Alignment.Center,
              ) {
                if (isConnecting) {
                  CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(48.dp),
                  )
                } else {
                  Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Default.PowerSettingsNew,
                      contentDescription = if (isVpnActive) "Disconnect VPN" else "Connect VPN",
                      tint = Color.White,
                      modifier = Modifier.size(54.dp),
                    )
                    Text(
                      text = if (isVpnActive) "DISCONNECT" else "CONNECT",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.ExtraBold,
                      color = Color.White,
                    )
                  }
                }
              }
            }
          }

          Text(
            text =
              when {
                isVpnActive -> "Connected to ${vpnState.serverLabel}"
                isConnecting -> "Establishing secure TUN interface..."
                else -> "Tap power button to protect traffic"
              },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
          )

          Surface(
            shape = RoundedCornerShape(50),
            color = VpnCardGlass,
            border = BorderStroke(1.dp, VpnCardBorder),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = if (isVpnActive) Icons.Default.CheckCircle else Icons.Default.Shield,
                contentDescription = null,
                tint = primaryAccent,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = if (isVpnActive) Formatters.formatDuration(elapsedSec) else "00:00",
                style = MonoMetricStyle,
                fontWeight = FontWeight.Bold,
                color = Color.White,
              )
            }
          }

          AnimatedVisibility(visible = vpnState.errorMessage != null) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = StatusCrimson.copy(alpha = 0.2f),
              border = BorderStroke(1.dp, StatusCrimson.copy(alpha = 0.65f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = vpnState.errorMessage ?: "",
                color = Color(0xFFFCA5A5),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp),
              )
            }
          }
        }
      }

      // 3. Server Location Selector Card
      item {
        Card(
          modifier =
            Modifier
              .fillMaxWidth()
              .widthIn(max = 600.dp)
              .clip(RoundedCornerShape(22.dp))
              .clickable { showRegionPicker = true }
              .testTag("vpn_server_selector_card"),
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = VpnCardGlass),
          border = BorderStroke(1.dp, AccentVividCyan.copy(alpha = 0.45f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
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
                color = AccentElectricBlue.copy(alpha = 0.22f),
                modifier = Modifier.size(46.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Default.Public,
                    contentDescription = "Server region",
                    tint = AccentVividCyan,
                    modifier = Modifier.size(24.dp),
                  )
                }
              }
              Column {
                Text(
                  text = "SERVER LOCATION",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color(0xFF94A3B8),
                )
                Text(
                  text = selectedRegion.name,
                  style = MaterialTheme.typography.titleMedium,
                  fontWeight = FontWeight.Bold,
                  color = Color.White,
                )
                Text(
                  text = "${selectedRegion.country} • ${selectedRegion.protocol}",
                  style = MaterialTheme.typography.bodySmall,
                  color = AccentVividCyan,
                )
              }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              if (selectedRegion.measuredPingMs > 0L) {
                Surface(
                  shape = RoundedCornerShape(50),
                  color = StatusEmerald.copy(alpha = 0.2f),
                ) {
                  Text(
                    text = Formatters.formatPing(selectedRegion.measuredPingMs),
                    style = MonoMetricStyle,
                    color = Color(0xFF6EE7B7),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                  )
                }
              }
              IconButton(
                onClick = {
                  isPingingRegions = true
                  onMeasureLatency()
                },
                modifier = Modifier.size(48.dp).testTag("vpn_ping_regions_button"),
              ) {
                Icon(
                  imageVector = Icons.Default.Refresh,
                  contentDescription = "Test server latency",
                  tint = Color(0xFFBAE6FD),
                )
              }
              Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Choose server",
                tint = Color.White,
              )
            }
          }
        }
      }

      // 4. Colorful 2x2 Live Telemetry Grid
      item {
        Column(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            VpnMetricTile(
              title = "DOWNLOAD",
              value = Formatters.formatSpeedMbps(if (isVpnActive) vpnState.downloadMbps else 0.0),
              subtitle = "${Formatters.formatBytes(if (isVpnActive) vpnState.bytesDown else 0L)} total",
              accent = AccentVividCyan,
              icon = Icons.Default.ArrowDownward,
              modifier = Modifier.weight(1f),
            )
            VpnMetricTile(
              title = "UPLOAD",
              value = Formatters.formatSpeedMbps(if (isVpnActive) vpnState.uploadMbps else 0.0),
              subtitle = "${Formatters.formatBytes(if (isVpnActive) vpnState.bytesUp else 0L)} total",
              accent = AccentRoyalViolet,
              icon = Icons.Default.ArrowUpward,
              modifier = Modifier.weight(1f),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            VpnMetricTile(
              title = "LATENCY",
              value = Formatters.formatPing(if (isVpnActive) vpnState.pingMs else selectedRegion.measuredPingMs),
              subtitle = if (isVpnActive) "Live Tunnel RTT" else "Server Latency",
              accent = StatusEmerald,
              icon = Icons.Default.Speed,
              modifier = Modifier.weight(1f),
            )
            VpnMetricTile(
              title = "DATA USED",
              value = Formatters.formatBytes(if (isVpnActive) vpnState.bytesUp + vpnState.bytesDown else 0L),
              subtitle = if (isVpnActive) "Active Session" else "No active session",
              accent = StatusAmber,
              icon = Icons.Default.DataUsage,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }

      // 5. Tunnel Security & DNS Strip
      item {
        Card(
          modifier = Modifier.fillMaxWidth().widthIn(max = 600.dp),
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = VpnCardGlass.copy(alpha = 0.85f)),
          border = BorderStroke(1.dp, VpnCardBorder),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TunnelSpecPill(
              icon = Icons.Default.Lock,
              label = "TUN IP",
              value = vpnState.tunnelIp,
              tint = AccentTeal,
            )
            TunnelSpecPill(
              icon = Icons.Default.Dns,
              label = "DNS SHIELD",
              value = "1.1.1.1 • 8.8.8.8",
              tint = AccentElectricBlue,
            )
            TunnelSpecPill(
              icon = Icons.Default.Shield,
              label = "ROUTING",
              value = if (vpnState.relayActive) "SOCKS5 Relay" else "Protected TUN",
              tint = AccentRoyalViolet,
            )
          }
        }
      }

      item {
        Spacer(modifier = Modifier.height(10.dp))
      }
    }
  }

  if (showRegionPicker) {
    AlertDialog(
      onDismissRequest = { showRegionPicker = false },
      containerColor = Color(0xFF0F172A),
      titleContentColor = Color.White,
      textContentColor = Color.White,
      title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Icon(Icons.Default.Public, contentDescription = null, tint = AccentVividCyan)
          Text("Select VPN Server", fontWeight = FontWeight.Bold)
        }
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          vpnRegions.forEach { region ->
            val selected = region.id == selectedRegion.id
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (selected) AccentElectricBlue.copy(alpha = 0.24f) else VpnCardGlass,
              border = BorderStroke(1.dp, if (selected) AccentVividCyan else VpnCardBorder),
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(14.dp))
                  .clickable {
                    onSelectRegion(region.id)
                    showRegionPicker = false
                    if (isVpnActive) {
                      onStartVpn(region)
                    }
                  },
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                  RadioButton(
                    selected = selected,
                    onClick = {
                      onSelectRegion(region.id)
                      showRegionPicker = false
                      if (isVpnActive) {
                        onStartVpn(region)
                      }
                    },
                    colors =
                      RadioButtonDefaults.colors(
                        selectedColor = AccentVividCyan,
                        unselectedColor = Color(0xFF94A3B8),
                      ),
                  )
                  Column {
                    Text(region.name, style = MaterialTheme.typography.titleSmall, color = Color.White)
                    Text(
                      "${region.country} • ${region.protocol}",
                      style = MaterialTheme.typography.bodySmall,
                      color = Color(0xFF94A3B8),
                    )
                  }
                }
                Text(
                  text = Formatters.formatPing(region.measuredPingMs),
                  style = MonoMetricStyle,
                  color = Color(0xFF6EE7B7),
                )
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onMeasureLatency()
          },
        ) {
          Text("Test Latency", color = AccentVividCyan)
        }
      },
      dismissButton = {
        TextButton(onClick = { showRegionPicker = false }) {
          Text("Close", color = Color.White)
        }
      },
    )
  }
}

@Composable
private fun VpnMetricTile(
  title: String,
  value: String,
  subtitle: String,
  accent: Color,
  icon: ImageVector,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier,
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = VpnCardGlass),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = Color(0xFF94A3B8),
        )
        Surface(
          shape = CircleShape,
          color = accent.copy(alpha = 0.2f),
          modifier = Modifier.size(30.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = icon,
              contentDescription = title,
              tint = accent,
              modifier = Modifier.size(16.dp),
            )
          }
        }
      }
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.ExtraBold,
        color = Color.White,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = accent.copy(alpha = 0.9f),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun TunnelSpecPill(
  icon: ImageVector,
  label: String,
  value: String,
  tint: Color,
) {
  Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = Color(0xFF94A3B8),
      )
    }
    Text(
      text = value,
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = Color.White,
    )
  }
}
