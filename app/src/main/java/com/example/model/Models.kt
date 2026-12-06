package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NetworkSource(val label: String) {
  MOBILE_DATA("Mobile Data"),
  WIFI("Wi-Fi"),
}

enum class SenderStatus(val label: String) {
  ONLINE("Online"),
  PAUSED("Paused"),
  BUSY("Busy"),
  FULL("Full"),
  OFFLINE("Offline"),
}

enum class NetworkQuality(val label: String) {
  EXCELLENT("Excellent"),
  GOOD("Good"),
  FAIR("Fair"),
  POOR("Poor"),
  TESTING("Testing"),
}

enum class SortOption(val label: String) {
  FASTEST_SPEED("Fastest Speed"),
  LOWEST_PING("Lowest Ping"),
  MOST_AVAILABLE_DATA("Most Available Data"),
  BEST_QUALITY("Best Connection Quality"),
  REGION("Region"),
}

enum class ConnectionMode {
  DISCONNECTED,
  SENDER_SHARING,
  RECEIVER_CONNECTED,
  INDEPENDENT_VPN,
}

enum class SessionStatus {
  ACTIVE,
  DISCONNECTED,
  QUOTA_EXHAUSTED,
  SENDER_OFFLINE,
}

enum class ActivityMode {
  SENDER,
  RECEIVER,
  VPN,
}

enum class ZeroBalanceReachability {
  UNCHECKED,
  PROBING,
  REACHABLE,
  BLOCKED,
  WIFI_AVAILABLE,
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String = "AM User",
  val darkMode: Boolean = false,
  val totalBytesShared: Long = 0L,
  val totalBytesReceived: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class SenderNode(
  @DocumentId val id: String = "",
  val ownerUid: String = "",
  val displayName: String = "",
  val visibility: String = "GLOBAL",
  val status: String = SenderStatus.ONLINE.name,
  val networkSource: String = NetworkSource.WIFI.name,
  val region: String = "Global",
  val uploadSpeedMbps: Double = 0.0,
  val downloadSpeedMbps: Double = 0.0,
  val throughputMbps: Double = 0.0,
  val pingMs: Long = -1L,
  val networkQuality: String = NetworkQuality.TESTING.name,
  val quotaBytes: Long = 0L,
  val usedBytes: Long = 0L,
  val activeReceivers: Long = 0L,
  val maxReceivers: Long = 1L,
  val passwordProtected: Boolean = false,
  val passwordSalt: String? = null,
  val passwordHash: String? = null,
  val relayEndpoint: String = "relay.amfreenet.net:443",
  @ServerTimestamp val lastHeartbeatAt: Timestamp? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val remainingBytes: Long
    get() = (quotaBytes - usedBytes).coerceAtLeast(0L)

  val parsedStatus: SenderStatus
    get() = enumValues<SenderStatus>().firstOrNull { it.name == status } ?: SenderStatus.OFFLINE

  val parsedSource: NetworkSource
    get() = enumValues<NetworkSource>().firstOrNull { it.name == networkSource } ?: NetworkSource.WIFI

  val parsedQuality: NetworkQuality
    get() =
      enumValues<NetworkQuality>().firstOrNull { it.name == networkQuality }
        ?: NetworkQuality.TESTING

  val effectiveStatus: SenderStatus
    get() =
      when {
        parsedStatus == SenderStatus.OFFLINE -> SenderStatus.OFFLINE
        parsedStatus == SenderStatus.PAUSED -> SenderStatus.PAUSED
        remainingBytes <= 0L -> SenderStatus.OFFLINE
        activeReceivers >= maxReceivers -> SenderStatus.FULL
        else -> parsedStatus
      }
}

@Keep
@IgnoreExtraProperties
data class SharingSession(
  @DocumentId val id: String = "",
  val receiverUid: String = "",
  val senderId: String = "",
  val senderOwnerUid: String = "",
  val senderDisplayName: String = "",
  val receiverDisplayName: String = "",
  val memberUids: List<String> = emptyList(),
  val status: String = SessionStatus.ACTIVE.name,
  val allocatedBandwidthMbps: Double = 0.0,
  val bytesUsed: Long = 0L,
  val pingMs: Long = -1L,
  @ServerTimestamp val startedAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedStatus: SessionStatus
    get() =
      enumValues<SessionStatus>().firstOrNull { it.name == status } ?: SessionStatus.DISCONNECTED
}

@Keep
@IgnoreExtraProperties
data class ActivityLog(
  @DocumentId val id: String = "",
  val userId: String = "",
  val mode: String = ActivityMode.RECEIVER.name,
  val peerName: String = "",
  val region: String = "Global",
  val bytesTransferred: Long = 0L,
  val durationSeconds: Long = 0L,
  val avgSpeedMbps: Double = 0.0,
  val avgPingMs: Long = -1L,
  val status: String = "COMPLETED",
  @ServerTimestamp val createdAt: Timestamp? = null,
)

data class VpnServerRegion(
  val id: String,
  val name: String,
  val country: String,
  val host: String,
  val port: Int,
  val protocol: String,
  val measuredPingMs: Long = -1L,
)

data class NetworkSnapshot(
  val connected: Boolean = false,
  val activeSource: NetworkSource? = null,
  val validatedInternet: Boolean = false,
  val carrierName: String = "Unknown",
  val metered: Boolean = false,
  val uploadSpeedMbps: Double = 0.0,
  val downloadSpeedMbps: Double = 0.0,
  val pingMs: Long = -1L,
  val jitterMs: Long = -1L,
  val packetLossPercent: Double = 0.0,
  val quality: NetworkQuality = NetworkQuality.TESTING,
  val wifiSsidHint: String? = null,
)

data class ZeroBalanceProbeResult(
  val reachability: ZeroBalanceReachability = ZeroBalanceReachability.UNCHECKED,
  val carrierName: String = "Unknown",
  val dnsReachable: Boolean = false,
  val discoveryReachable: Boolean = false,
  val relayReachable: Boolean = false,
  val probeBytesUsed: Long = 0L,
  val rttMs: Long = -1L,
  val message: String = "Tap Probe Bootstrap to check zero-balance network reachability.",
)

data class TrafficSample(
  val timestampMillis: Long,
  val uploadMbps: Double,
  val downloadMbps: Double,
  val totalBytes: Long,
)

data class AppPreferences(
  val displayName: String = "",
  val darkMode: Boolean = false,
  val gatewayBaseUrl: String = "https://relay.amfreenet.net",
  val relayHost: String = "relay.amfreenet.net",
  val relayPort: Int = 1080,
  val vpnServerId: String = "sg-1",
  val customVpnHost: String = "",
  val customVpnPort: Int = 51820,
)
