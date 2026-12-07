package com.example.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.network.NetworkMonitor
import com.example.network.NotificationHelper
import com.example.network.RuntimeStateBus
import com.example.network.scheduler.QuotaEnforcer
import com.example.util.Formatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Android VpnService supporting two mutually exclusive operating modes:
 * 1) Independent VPN Mode (own internet routed through secure TUN + selected server)
 * 2) Receiver Connection Mode (routed through Sender's relay endpoint with strict quota enforcement)
 */
class AmFreenetVpnService : VpnService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var tunInterface: ParcelFileDescriptor? = null
  private var packetEngine: TunPacketEngine? = null
  private var metricsJob: Job? = null
  private lateinit var networkMonitor: NetworkMonitor
  private var quotaEnforcer: QuotaEnforcer? = null

  override fun onCreate() {
    super.onCreate()
    networkMonitor = NetworkMonitor(this)
    NotificationHelper.ensureChannels(this)
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopVpnInternal(quotaExhausted = false)
        return START_NOT_STICKY
      }
      ACTION_START_INDEPENDENT, ACTION_START_RECEIVER -> {
        val isReceiver = intent.action == ACTION_START_RECEIVER
        val serverLabel = intent.getStringExtra(EXTRA_SERVER_LABEL) ?: "AM Freenet Tunnel"
        val relayHost = intent.getStringExtra(EXTRA_RELAY_HOST) ?: ""
        val relayPort = intent.getIntExtra(EXTRA_RELAY_PORT, 0)
        val quotaBytes = intent.getLongExtra(EXTRA_QUOTA_BYTES, 0L)
        val initialUsed = intent.getLongExtra(EXTRA_INITIAL_USED_BYTES, 0L)

        startVpnInternal(
          isReceiverTunnel = isReceiver,
          serverLabel = serverLabel,
          relayHost = relayHost,
          relayPort = relayPort,
          quotaBytes = quotaBytes,
          initialUsedBytes = initialUsed,
        )
        return START_STICKY
      }
      else -> return START_NOT_STICKY
    }
  }

  private fun startVpnInternal(
    isReceiverTunnel: Boolean,
    serverLabel: String,
    relayHost: String,
    relayPort: Int,
    quotaBytes: Long,
    initialUsedBytes: Long,
  ) {
    // Tear down any previous session before switching modes
    tearDownTunnelOnly()

    RuntimeStateBus.updateVpnState {
      it.copy(
        connecting = true,
        connected = false,
        isReceiverTunnel = isReceiverTunnel,
        serverLabel = serverLabel,
        quotaBytes = quotaBytes,
        quotaExhausted = false,
        errorMessage = null,
      )
    }

    startForeground(
      NotificationHelper.NOTIF_ID_VPN,
      NotificationHelper.buildServiceNotification(
        this,
        title = if (isReceiverTunnel) "AM Freenet Receiver Connected" else "AM Freenet VPN Active",
        text = "Connecting to $serverLabel...",
      ),
    )

    try {
      val builder =
        Builder()
          .setSession(if (isReceiverTunnel) "AM Freenet Receiver" else "AM Freenet VPN")
          .setMtu(1500)
          .addAddress("10.88.0.2", 24)
          .addRoute("0.0.0.0", 0)
          .addDnsServer("1.1.1.1")
          .addDnsServer("8.8.8.8")

      // Prevent routing loop for AM Freenet's own Firebase/Socket traffic
      try {
        builder.addDisallowedApplication(packageName)
      } catch (_: Exception) {
      }

      val pfd = builder.establish()
      if (pfd == null) {
        RuntimeStateBus.updateVpnState {
          it.copy(
            connecting = false,
            connected = false,
            errorMessage = "VPN permission was not granted by Android.",
          )
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        return
      }

      tunInterface = pfd
      quotaEnforcer =
        if (isReceiverTunnel && quotaBytes > 0L) {
          QuotaEnforcer(quotaBytes = quotaBytes, initialUsedBytes = initialUsedBytes)
        } else {
          null
        }

      val hostOnly =
        relayHost.removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")

      var lastUiPushMs = 0L
      val engine =
        TunPacketEngine(
          vpnService = this,
          tunFd = pfd,
          upstreamSocksHost = hostOnly.takeIf { it.isNotBlank() },
          upstreamSocksPort = relayPort,
          quotaEnforcer = quotaEnforcer,
          onBytesTransferred = { up, down ->
            val now = System.currentTimeMillis()
            if (now - lastUiPushMs >= 250L) {
              lastUiPushMs = now
              RuntimeStateBus.updateVpnState { state ->
                state.copy(bytesUp = up, bytesDown = down)
              }
            }
          },
          onQuotaExhausted = {
            stopVpnInternal(quotaExhausted = true)
          },
          onRelayStatusChanged = { active ->
            RuntimeStateBus.updateVpnState { state ->
              state.copy(relayActive = active)
            }
          },
        )
      packetEngine = engine
      engine.start()

      val startMs = System.currentTimeMillis()
      RuntimeStateBus.updateVpnState {
        it.copy(
          connecting = false,
          connected = true,
          isReceiverTunnel = isReceiverTunnel,
          serverLabel = serverLabel,
          tunnelIp = "10.88.0.2",
          dnsLabel = "1.1.1.1 • 8.8.8.8",
          relayActive = false,
          startedAtMs = startMs,
          bytesUp = 0L,
          bytesDown = 0L,
          quotaBytes = quotaBytes,
          quotaExhausted = false,
          errorMessage = null,
        )
      }

      NotificationHelper.postAlert(
        this,
        title = if (isReceiverTunnel) "Connected to Sender" else "VPN Connected",
        message = "$serverLabel tunnel established.",
      )

      startTelemetryLoop(serverLabel, isReceiverTunnel)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to establish VPN tunnel", e)
      RuntimeStateBus.updateVpnState {
        it.copy(
          connecting = false,
          connected = false,
          errorMessage = e.localizedMessage ?: "Failed to start VPN tunnel",
        )
      }
      stopForeground(STOP_FOREGROUND_REMOVE)
      stopSelf()
    }
  }

  private fun startTelemetryLoop(serverLabel: String, isReceiverTunnel: Boolean) {
    metricsJob?.cancel()
    metricsJob =
      serviceScope.launch {
        var prevUp = 0L
        var prevDown = 0L
        // Measure initial latency immediately on connect
        runCatching {
          val (initialPing, _, _) = networkMonitor.measurePingAndJitter()
          RuntimeStateBus.updateVpnState { it.copy(pingMs = initialPing) }
        }
        while (isActive) {
          delay(1500)
          try {
            val current = RuntimeStateBus.vpnState.value
            val deltaUp = (current.bytesUp - prevUp).coerceAtLeast(0L)
            val deltaDown = (current.bytesDown - prevDown).coerceAtLeast(0L)
            prevUp = current.bytesUp
            prevDown = current.bytesDown

            val upMbps = (deltaUp * 8.0) / 1.5 / 1_000_000.0
            val downMbps = (deltaDown * 8.0) / 1.5 / 1_000_000.0
            val (pingMs, _, _) = networkMonitor.measurePingAndJitter()

            RuntimeStateBus.updateVpnState {
              it.copy(
                uploadMbps = upMbps,
                downloadMbps = downMbps,
                pingMs = pingMs,
              )
            }

            val total = current.bytesUp + current.bytesDown
            val notifText =
              if (isReceiverTunnel && current.quotaBytes > 0L) {
                "$serverLabel • Used ${Formatters.formatBytes(total)} / ${Formatters.formatBytes(current.quotaBytes)}"
              } else {
                "$serverLabel • ↓ ${Formatters.formatSpeedMbps(downMbps)} • Ping ${Formatters.formatPing(pingMs)}"
              }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.notify(
              NotificationHelper.NOTIF_ID_VPN,
              NotificationHelper.buildServiceNotification(
                this@AmFreenetVpnService,
                title = if (isReceiverTunnel) "Receiver Tunnel Active" else "AM Freenet VPN Connected",
                text = notifText,
              ),
            )
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
          }
        }
      }
  }

  private fun tearDownTunnelOnly() {
    metricsJob?.cancel()
    metricsJob = null
    packetEngine?.stop()
    packetEngine = null
    try {
      tunInterface?.close()
    } catch (_: Exception) {
    }
    tunInterface = null
  }

  private fun stopVpnInternal(quotaExhausted: Boolean) {
    tearDownTunnelOnly()
    RuntimeStateBus.updateVpnState {
      it.copy(
        connecting = false,
        connected = false,
        quotaExhausted = quotaExhausted,
        uploadMbps = 0.0,
        downloadMbps = 0.0,
      )
    }
    if (quotaExhausted) {
      NotificationHelper.postAlert(
        this,
        title = "Sender Quota Exhausted",
        message = "The Sender's sharing limit was reached. Connection closed automatically.",
      )
    }
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onRevoke() {
    stopVpnInternal(quotaExhausted = false)
    super.onRevoke()
  }

  override fun onDestroy() {
    tearDownTunnelOnly()
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "AmFreenetVpnService"
    const val ACTION_START_INDEPENDENT = "com.example.vpn.START_INDEPENDENT"
    const val ACTION_START_RECEIVER = "com.example.vpn.START_RECEIVER"
    const val ACTION_STOP = "com.example.vpn.STOP"

    const val EXTRA_SERVER_LABEL = "extra_server_label"
    const val EXTRA_RELAY_HOST = "extra_relay_host"
    const val EXTRA_RELAY_PORT = "extra_relay_port"
    const val EXTRA_QUOTA_BYTES = "extra_quota_bytes"
    const val EXTRA_INITIAL_USED_BYTES = "extra_initial_used_bytes"

    fun startIndependentVpn(
      context: Context,
      serverLabel: String,
      relayHost: String,
      relayPort: Int,
    ) {
      val intent =
        Intent(context, AmFreenetVpnService::class.java).apply {
          action = ACTION_START_INDEPENDENT
          putExtra(EXTRA_SERVER_LABEL, serverLabel)
          putExtra(EXTRA_RELAY_HOST, relayHost)
          putExtra(EXTRA_RELAY_PORT, relayPort)
        }
      androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun startReceiverTunnel(
      context: Context,
      senderName: String,
      relayHost: String,
      relayPort: Int,
      quotaBytes: Long,
      initialUsedBytes: Long,
    ) {
      val intent =
        Intent(context, AmFreenetVpnService::class.java).apply {
          action = ACTION_START_RECEIVER
          putExtra(EXTRA_SERVER_LABEL, senderName)
          putExtra(EXTRA_RELAY_HOST, relayHost)
          putExtra(EXTRA_RELAY_PORT, relayPort)
          putExtra(EXTRA_QUOTA_BYTES, quotaBytes)
          putExtra(EXTRA_INITIAL_USED_BYTES, initialUsedBytes)
        }
      androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun stopVpn(context: Context) {
      val intent =
        Intent(context, AmFreenetVpnService::class.java).apply {
          action = ACTION_STOP
        }
      context.startService(intent)
    }
  }
}
