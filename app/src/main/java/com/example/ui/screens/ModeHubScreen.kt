package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.example.model.AppPreferences
import com.example.model.ConnectionMode
import com.example.model.NetworkSnapshot
import com.example.model.VpnServerRegion
import com.example.network.SenderRuntimeState
import com.example.network.VpnRuntimeState
import com.example.ui.components.StatusPill
import com.example.ui.theme.AccentElectricBlue
import com.example.ui.theme.AccentMagenta
import com.example.ui.theme.AccentRoyalViolet
import com.example.ui.theme.AccentTeal
import com.example.ui.theme.AccentVividCyan
import com.example.ui.theme.BrandCobalt
import com.example.ui.theme.BrandViolet
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusAmberBg
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusCrimsonBg
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.StatusEmeraldBg
import com.example.util.Formatters

@Composable
fun ModeHubScreen(
  displayName: String,
  networkSnapshot: NetworkSnapshot,
  connectionMode: ConnectionMode,
  vpnState: VpnRuntimeState,
  senderRuntime: SenderRuntimeState,
  selectedVpnRegion: VpnServerRegion,
  onlineSenderCount: Int,
  preferences: AppPreferences,
  isBusy: Boolean,
  onOpenVpnMode: () -> Unit,
  onOpenFreenetMode: () -> Unit,
  onRefreshMetrics: () -> Unit,
  onToggleDarkMode: (Boolean) -> Unit,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isIndependentVpnActive = vpnState.connected && !vpnState.isReceiverTunnel
  val netLabel =
    when {
      !networkSnapshot.connected -> "Offline"
      networkSnapshot.activeSource != null -> networkSnapshot.activeSource.label
      else -> "Connected"
    }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors =
              if (preferences.darkMode) {
                listOf(Color(0xFF060B18), Color(0xFF0A142B), Color(0xFF060B18))
              } else {
                listOf(Color(0xFFEEF4FF), Color(0xFFF6F9FF), Color(0xFFEFFCF9))
              }
          )
        ),
  ) {
    LazyColumn(
      modifier = Modifier.fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // 1. Vibrant Brand Header with Emblem, Theme Toggle & Sign Out
      item {
        Row(
          modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Image(
              painter = painterResource(id = R.drawable.img_launcher_emblem_1796583054082),
              contentDescription = "AM Freenet emblem",
              modifier =
                Modifier
                  .size(48.dp)
                  .clip(RoundedCornerShape(14.dp)),
              contentScale = ContentScale.Crop,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
              Text(
                text = "AM FREENET",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = "Welcome, ${displayName.ifBlank { "AM User" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StatusPill(
              label = netLabel,
              color = if (networkSnapshot.connected) StatusEmerald else StatusCrimson,
              backgroundColor = if (networkSnapshot.connected) StatusEmeraldBg else StatusCrimsonBg,
            )
            IconButton(
              onClick = { onToggleDarkMode(!preferences.darkMode) },
              modifier = Modifier.size(48.dp).testTag("hub_theme_toggle_button"),
            ) {
              Icon(
                imageVector = if (preferences.darkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                contentDescription = "Toggle theme",
                tint = if (preferences.darkMode) StatusAmber else AccentRoyalViolet,
              )
            }
            IconButton(
              onClick = onSignOut,
              modifier = Modifier.size(48.dp).testTag("hub_sign_out_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = "Sign out",
                tint = StatusCrimson,
              )
            }
          }
        }
      }

      // 2. Active Mode Status Strip + Quick Headline
      item {
        Card(
          modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
          shape = RoundedCornerShape(22.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
          border = BorderStroke(1.dp, AccentElectricBlue.copy(alpha = 0.25f)),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "Choose Your Mode",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              val modeDesc =
                when (connectionMode) {
                  ConnectionMode.INDEPENDENT_VPN ->
                    "VPN Active • ${vpnState.serverLabel} (${Formatters.formatPing(vpnState.pingMs)})"
                  ConnectionMode.RECEIVER_CONNECTED ->
                    "Freenet Receiver Active • ${vpnState.serverLabel}"
                  ConnectionMode.SENDER_SHARING ->
                    "Freenet Sender Sharing • ${senderRuntime.activeReceivers} Receivers"
                  ConnectionMode.DISCONNECTED ->
                    "Select dedicated VPN Mode or Freenet Peer Sharing"
                }
              Text(
                text = modeDesc,
                style = MaterialTheme.typography.bodyMedium,
                color =
                  when (connectionMode) {
                    ConnectionMode.DISCONNECTED -> MaterialTheme.colorScheme.onSurfaceVariant
                    else -> StatusEmerald
                  },
              )
            }

            IconButton(
              onClick = onRefreshMetrics,
              modifier = Modifier.size(48.dp).testTag("hub_refresh_button"),
            ) {
              if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              } else {
                Icon(
                  imageVector = Icons.Default.Refresh,
                  contentDescription = "Refresh network metrics",
                  tint = AccentVividCyan,
                )
              }
            }
          }
        }
      }

      // 3. Option 1: Dedicated VPN Mode Hero Card
      item {
        Card(
          modifier =
            Modifier
              .fillMaxWidth()
              .widthIn(max = 720.dp)
              .clip(RoundedCornerShape(26.dp))
              .clickable(onClick = onOpenVpnMode)
              .testTag("hub_vpn_mode_card"),
          shape = RoundedCornerShape(26.dp),
          colors = CardDefaults.cardColors(containerColor = Color.Transparent),
          border =
            BorderStroke(
              width = if (isIndependentVpnActive) 2.dp else 1.dp,
              color = if (isIndependentVpnActive) StatusEmerald else AccentVividCyan.copy(alpha = 0.45f),
            ),
        ) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .background(
                  Brush.linearGradient(
                    colors =
                      listOf(
                        Color(0xFF0F256E),
                        BrandCobalt,
                        BrandViolet,
                      )
                  )
                )
                .padding(20.dp),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  Surface(
                    shape = CircleShape,
                    color = AccentVividCyan.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, AccentVividCyan.copy(alpha = 0.6f)),
                    modifier = Modifier.size(54.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = "VPN Mode",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                      )
                    }
                  }
                  Column {
                    Text(
                      text = "VPN MODE",
                      style = MaterialTheme.typography.headlineSmall,
                      fontWeight = FontWeight.ExtraBold,
                      color = Color.White,
                    )
                    Text(
                      text = "Dedicated Full-Screen VPN",
                      style = MaterialTheme.typography.labelLarge,
                      color = Color(0xFFBAE6FD),
                    )
                  }
                }

                StatusPill(
                  label =
                    when {
                      vpnState.connecting && !vpnState.isReceiverTunnel -> "CONNECTING"
                      isIndependentVpnActive -> "CONNECTED"
                      else -> "READY"
                    },
                  color = if (isIndependentVpnActive) Color(0xFF064E3B) else Color.White,
                  backgroundColor =
                    when {
                      isIndependentVpnActive -> Color(0xFF6EE7B7)
                      vpnState.connecting && !vpnState.isReceiverTunnel -> StatusAmber
                      else -> Color.White.copy(alpha = 0.18f)
                    },
                )
              }

              Text(
                text =
                  if (isIndependentVpnActive) {
                    "Tunnel active via ${vpnState.serverLabel} • ↓ ${Formatters.formatSpeedMbps(vpnState.downloadMbps)} • Ping ${Formatters.formatPing(vpnState.pingMs)}"
                  } else {
                    "Fast private IPv4 tunnel with 1.1.1.1 DNS shield, global regions, and one-tap connect."
                  },
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.90f),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                HubTagBadge(text = selectedVpnRegion.name, bgColor = Color.White.copy(alpha = 0.16f))
                HubTagBadge(text = "DNS 1.1.1.1", bgColor = AccentVividCyan.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                  shape = RoundedCornerShape(50),
                  color = Color.White,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = "Open VPN",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.Bold,
                      color = BrandCobalt,
                    )
                    Icon(
                      imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                      contentDescription = "Enter VPN Mode",
                      tint = BrandCobalt,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }

      // 4. Option 2: Freenet Mode Hero Card
      item {
        val freenetActive =
          connectionMode == ConnectionMode.SENDER_SHARING ||
            connectionMode == ConnectionMode.RECEIVER_CONNECTED
        Card(
          modifier =
            Modifier
              .fillMaxWidth()
              .widthIn(max = 720.dp)
              .clip(RoundedCornerShape(26.dp))
              .clickable(onClick = onOpenFreenetMode)
              .testTag("hub_freenet_mode_card"),
          shape = RoundedCornerShape(26.dp),
          colors = CardDefaults.cardColors(containerColor = Color.Transparent),
          border =
            BorderStroke(
              width = if (freenetActive) 2.dp else 1.dp,
              color = if (freenetActive) StatusEmerald else AccentTeal.copy(alpha = 0.5f),
            ),
        ) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .background(
                  Brush.linearGradient(
                    colors =
                      listOf(
                        Color(0xFF064E3B),
                        Color(0xFF0D9488),
                        Color(0xFF0284C7),
                      )
                  )
                )
                .padding(20.dp),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                  Surface(
                    shape = CircleShape,
                    color = Color(0xFF34D399).copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, Color(0xFF6EE7B7).copy(alpha = 0.6f)),
                    modifier = Modifier.size(54.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Default.WifiTethering,
                        contentDescription = "Freenet Mode",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                      )
                    }
                  }
                  Column {
                    Text(
                      text = "FREENET MODE",
                      style = MaterialTheme.typography.headlineSmall,
                      fontWeight = FontWeight.ExtraBold,
                      color = Color.White,
                    )
                    Text(
                      text = "Peer Internet Sharing & Senders",
                      style = MaterialTheme.typography.labelLarge,
                      color = Color(0xFFA7F3D0),
                    )
                  }
                }

                StatusPill(
                  label =
                    when (connectionMode) {
                      ConnectionMode.SENDER_SHARING -> "SHARING"
                      ConnectionMode.RECEIVER_CONNECTED -> "RECEIVING"
                      else -> "$onlineSenderCount SENDERS"
                    },
                  color = Color(0xFF064E3B),
                  backgroundColor = Color(0xFFA7F3D0),
                )
              }

              Text(
                text = "Discover global Senders, share your Wi-Fi or Mobile Data with strict quota fairness, chat with Gemini AI Advisor, and track traffic logs.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.92f),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                HubTagBadge(text = "Global Senders", bgColor = Color.White.copy(alpha = 0.16f))
                HubTagBadge(text = "AI Advisor", bgColor = AccentMagenta.copy(alpha = 0.30f))
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                  shape = RoundedCornerShape(50),
                  color = Color.White,
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text(
                      text = "Open Freenet",
                      style = MaterialTheme.typography.labelLarge,
                      fontWeight = FontWeight.Bold,
                      color = Color(0xFF047857),
                    )
                    Icon(
                      imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                      contentDescription = "Enter Freenet Mode",
                      tint = Color(0xFF047857),
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }

      // 5. Colorful Live Telemetry Summary Cards Row
      item {
        Row(
          modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          HubMiniStatCard(
            title = "Ping",
            value = Formatters.formatPing(networkSnapshot.pingMs),
            accent = StatusEmerald,
            icon = Icons.Default.Speed,
            modifier = Modifier.weight(1f),
          )
          HubMiniStatCard(
            title = "Carrier",
            value = networkSnapshot.carrierName.ifBlank { "Network" },
            accent = AccentElectricBlue,
            icon = Icons.Default.Public,
            modifier = Modifier.weight(1f),
          )
          HubMiniStatCard(
            title = "Online",
            value = "$onlineSenderCount Nodes",
            accent = AccentRoyalViolet,
            icon = Icons.Default.AutoAwesome,
            modifier = Modifier.weight(1f),
          )
        }
      }

      item {
        Spacer(modifier = Modifier.height(8.dp))
      }
    }
  }
}

@Composable
private fun HubTagBadge(
  text: String,
  bgColor: Color,
) {
  Surface(
    shape = RoundedCornerShape(50),
    color = bgColor,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.SemiBold,
      color = Color.White,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
    )
  }
}

@Composable
private fun HubMiniStatCard(
  title: String,
  value: String,
  accent: Color,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  modifier: Modifier = Modifier,
) {
  Card(
    modifier = modifier,
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f),
        modifier = Modifier.size(30.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(16.dp),
          )
        }
      }
      Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = value,
        style = MonoMetricStyle,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
      )
    }
  }
}
