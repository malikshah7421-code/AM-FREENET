package com.example.network

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.example.R
import com.example.model.NetworkSource
import com.example.model.SenderStatus
import com.example.model.TrafficSample
import com.example.network.scheduler.FairBandwidthScheduler
import com.example.network.scheduler.QuotaEnforcer
import com.example.util.Formatters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Foreground Service managing active Sender internet sharing:
 * - Binds/monitors selected source (Mobile Data or Wi-Fi)
 * - Runs an embedded multi-client SOCKS5 relay with Deficit Round-Robin FairBandwidthScheduler
 * - Enforces QuotaEnforcer byte limits and stops sharing automatically on exhaustion
 * - Sends real-time Firestore heartbeats & speed/ping telemetry
 */
class SenderSharingService : Service() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private lateinit var networkMonitor: NetworkMonitor
  private lateinit var db: FirebaseFirestore
  private val auth = FirebaseAuth.getInstance()

  private val scheduler = FairBandwidthScheduler()
  private var quotaEnforcer = QuotaEnforcer(100L * 1024L * 1024L)
  private var relayServerSocket: ServerSocket? = null
  private val isPaused = AtomicBoolean(false)
  private val isRunning = AtomicBoolean(false)
  private var telemetryJob: Job? = null
  private var sourceObserverJob: Job? = null

  private var activeSenderId: String = ""
  private var activeMaxReceivers: Int = 3
  private var selectedSource: NetworkSource = NetworkSource.WIFI

  override fun onCreate() {
    super.onCreate()
    networkMonitor = NetworkMonitor(this)
    db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
    NotificationHelper.ensureChannels(this)
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_START -> {
        val displayName = intent.getStringExtra(EXTRA_DISPLAY_NAME) ?: "AM Sender"
        val sourceName = intent.getStringExtra(EXTRA_SOURCE) ?: NetworkSource.WIFI.name
        val quotaBytes = intent.getLongExtra(EXTRA_QUOTA_BYTES, 500L * 1024L * 1024L)
        val maxReceivers = intent.getIntExtra(EXTRA_MAX_RECEIVERS, 3)
        selectedSource =
          enumValues<NetworkSource>().firstOrNull { it.name == sourceName } ?: NetworkSource.WIFI
        activeMaxReceivers = maxReceivers.coerceIn(1, 50)
        startSharing(displayName, selectedSource, quotaBytes, activeMaxReceivers)
        return START_STICKY
      }
      ACTION_PAUSE -> {
        isPaused.set(true)
        RuntimeStateBus.updateSenderState {
          it.copy(paused = true, status = SenderStatus.PAUSED)
        }
        RuntimeStateBus.appendSenderEvent("Sharing paused by Sender")
        NotificationHelper.postAlert(this, "Sharing Paused", "New traffic is paused until resumed.")
        updateFirestoreStatus(SenderStatus.PAUSED)
        return START_STICKY
      }
      ACTION_RESUME -> {
        isPaused.set(false)
        RuntimeStateBus.updateSenderState {
          it.copy(paused = false, status = SenderStatus.ONLINE)
        }
        RuntimeStateBus.appendSenderEvent("Sharing resumed")
        updateFirestoreStatus(SenderStatus.ONLINE)
        return START_STICKY
      }
      ACTION_STOP -> {
        stopSharing(exhausted = false)
        return START_NOT_STICKY
      }
      else -> return START_NOT_STICKY
    }
  }

  private fun startSharing(
    displayName: String,
    source: NetworkSource,
    quotaBytes: Long,
    maxReceivers: Int,
  ) {
    if (isRunning.getAndSet(true)) {
      stopRelaySocketsOnly()
    }
    activeSenderId = auth.currentUser?.uid ?: ""
    isPaused.set(false)
    quotaEnforcer.configure(quotaBytes, 0L)
    scheduler.reset()

    startForeground(
      NotificationHelper.NOTIF_ID_SENDER,
      NotificationHelper.buildServiceNotification(
        this,
        title = "AM Freenet Sharing Active",
        text = "$displayName • ${source.label} • 0 B / ${Formatters.formatBytes(quotaBytes)}",
      ),
    )

    val port = startSocks5RelayServer()
    val startedAt = System.currentTimeMillis()
    RuntimeStateBus.updateSenderState {
      it.copy(
        sharingActive = true,
        paused = false,
        displayName = displayName,
        source = source,
        status = SenderStatus.ONLINE,
        quotaBytes = quotaBytes,
        usedBytes = 0L,
        activeReceivers = 0,
        maxReceivers = maxReceivers,
        localRelayPort = port,
        startedAtMs = startedAt,
        events = listOf("Started sharing via ${source.label} (Quota ${Formatters.formatBytes(quotaBytes)})"),
        trafficHistory = emptyList(),
      )
    }

    NotificationHelper.postAlert(
      this,
      title = "Sender Sharing Started",
      message = "$displayName is online on ${source.label} (port $port).",
    )

    observeSourceConnectivity()
    startTelemetryAndHeartbeatLoop()
  }

  private fun startSocks5RelayServer(): Int {
    return try {
      val server = ServerSocket(0)
      relayServerSocket = server
      val boundPort = server.localPort
      serviceScope.launch {
        while (isRunning.get() && !server.isClosed && isActive) {
          try {
            val client = server.accept()
            if (isPaused.get() || quotaEnforcer.isExhausted() || scheduler.activeReceiverCount() >= activeMaxReceivers) {
              client.close()
              continue
            }
            serviceScope.launch {
              handleSocks5Client(client)
            }
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            if (!isRunning.get()) break
          }
        }
      }
      boundPort
    } catch (e: Exception) {
      Log.e(TAG, "Unable to open relay socket", e)
      0
    }
  }

  private suspend fun handleSocks5Client(client: Socket) {
    val connId = UUID.randomUUID().toString()
    scheduler.registerReceiver(connId)
    RuntimeStateBus.appendSenderEvent("Receiver tunnel connected (${scheduler.activeReceiverCount()} active)")
    NotificationHelper.postAlert(
      this,
      title = "Receiver Connected",
      message = "Active receivers: ${scheduler.activeReceiverCount()} / $activeMaxReceivers",
    )

    var upstream: Socket? = null
    try {
      client.soTimeout = 15000
      val cIn = client.getInputStream()
      val cOut = client.getOutputStream()

      // SOCKS5 Greeting
      val ver = cIn.read()
      val nMethods = cIn.read()
      if (ver != 0x05 || nMethods <= 0) return
      val methods = ByteArray(nMethods)
      cIn.read(methods)
      cOut.write(byteArrayOf(0x05, 0x00))
      cOut.flush()

      // SOCKS5 Request
      val header = ByteArray(4)
      if (cIn.read(header) != 4 || header[1] != 0x01.toByte()) return
      val addrType = header[3].toInt() and 0xFF
      val targetAddr: String =
        when (addrType) {
          0x01 -> {
            val raw = ByteArray(4)
            cIn.read(raw)
            InetAddress.getByAddress(raw).hostAddress ?: return
          }
          0x03 -> {
            val len = cIn.read()
            val domain = ByteArray(len)
            cIn.read(domain)
            String(domain)
          }
          else -> return
        }
      val portBytes = ByteArray(2)
      cIn.read(portBytes)
      val targetPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)

      upstream = Socket()
      upstream.connect(InetSocketAddress(targetAddr, targetPort), 5000)

      // Reply success
      cOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
      cOut.flush()

      val uIn = upstream.getInputStream()
      val uOut = upstream.getOutputStream()

      val job1 =
        serviceScope.launch {
          pumpWithFairScheduler(connId, cIn, uOut)
        }
      val job2 =
        serviceScope.launch {
          pumpWithFairScheduler(connId, uIn, cOut)
        }
      job1.join()
      job2.join()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
    } finally {
      scheduler.unregisterReceiver(connId)
      try {
        upstream?.close()
      } catch (_: Exception) {
      }
      try {
        client.close()
      } catch (_: Exception) {
      }
    }
  }

  private suspend fun pumpWithFairScheduler(
    connId: String,
    inp: InputStream,
    out: OutputStream,
  ) {
    val buf = ByteArray(8192)
    while (isRunning.get() && !isPaused.get() && !quotaEnforcer.isExhausted()) {
      val read = inp.read(buf)
      if (read <= 0) break

      // Enforce equal bandwidth allocation via Deficit Round-Robin token bucket
      while (!scheduler.tryConsumeSendAllowance(connId, read)) {
        if (!isRunning.get() || isPaused.get() || quotaEnforcer.isExhausted()) return
        delay(8)
      }

      // Enforce strict Sender quota limit
      val allowed =
        quotaEnforcer.tryConsume(
          bytes = read.toLong(),
          onNearLimit = {
            RuntimeStateBus.appendSenderEvent("80% of shared quota consumed")
            NotificationHelper.postAlert(
              this,
              title = "Sharing Quota Nearly Exhausted",
              message = "80% of your shared data limit has been used.",
            )
          },
          onExhausted = {
            serviceScope.launch { stopSharing(exhausted = true) }
          },
        )
      if (!allowed) break

      out.write(buf, 0, read)
      out.flush()
    }
  }

  private fun observeSourceConnectivity() {
    sourceObserverJob?.cancel()
    sourceObserverJob =
      serviceScope.launch {
        networkMonitor.observeNetworkChanges().collect { snapshot ->
          if (!isRunning.get()) return@collect
          if (!snapshot.connected) {
            RuntimeStateBus.appendSenderEvent("Source internet disconnected")
            NotificationHelper.postAlert(
              this@SenderSharingService,
              title = "Source Internet Disconnected",
              message = "Your ${selectedSource.label} connection dropped.",
            )
          }
        }
      }
  }

  private fun startTelemetryAndHeartbeatLoop() {
    telemetryJob?.cancel()
    telemetryJob =
      serviceScope.launch {
        var tick = 0
        while (isRunning.get() && isActive) {
          delay(3000)
          tick++
          try {
            val (pingMs, _, _) = networkMonitor.measurePingAndJitter()
            val snap = networkMonitor.readCurrentSnapshot(measuredPingMs = pingMs)
            val usableUp = snap.uploadSpeedMbps.coerceAtLeast(1.0)
            scheduler.updateTotalUploadMbps(usableUp)

            val used = quotaEnforcer.usedBytes()
            val perReceiver = scheduler.targetMbpsPerReceiver()

            RuntimeStateBus.updateSenderState {
              it.copy(
                usedBytes = used,
                liveUploadMbps = snap.uploadSpeedMbps,
                liveDownloadMbps = snap.downloadSpeedMbps,
                pingMs = pingMs,
                allocatedPerReceiverMbps = perReceiver,
              )
            }
            RuntimeStateBus.appendTrafficSample(
              TrafficSample(
                timestampMillis = System.currentTimeMillis(),
                uploadMbps = snap.uploadSpeedMbps,
                downloadMbps = snap.downloadSpeedMbps,
                totalBytes = used,
              )
            )

            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val state = RuntimeStateBus.senderState.value
            nm.notify(
              NotificationHelper.NOTIF_ID_SENDER,
              NotificationHelper.buildServiceNotification(
                this@SenderSharingService,
                title = if (isPaused.get()) "Sharing Paused" else "AM Freenet Sharing Active",
                text =
                  "${state.displayName} • ${Formatters.formatBytes(used)} / ${Formatters.formatBytes(state.quotaBytes)} • ${state.activeReceivers}/${state.maxReceivers} users",
              ),
            )

            // Sync heartbeat & telemetry to Firestore every ~15s (5 ticks * 3s)
            if (tick % 5 == 0 && activeSenderId.isNotBlank()) {
              syncSenderTelemetryToFirestore(snap, used)
            }
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
          }
        }
      }
  }

  private suspend fun syncSenderTelemetryToFirestore(snap: com.example.model.NetworkSnapshot, usedBytes: Long) {
    val uid = auth.currentUser?.uid ?: return
    if (uid != activeSenderId) return
    try {
      db.collection("senders").document(uid)
        .update(
          mapOf(
            "uploadSpeedMbps" to snap.uploadSpeedMbps,
            "downloadSpeedMbps" to snap.downloadSpeedMbps,
            "throughputMbps" to snap.uploadSpeedMbps,
            "pingMs" to snap.pingMs,
            "networkQuality" to snap.quality.name,
            "usedBytes" to usedBytes,
            "lastHeartbeatAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.d(TAG, "Heartbeat update skipped: ${e.message}")
    }
  }

  private fun updateFirestoreStatus(status: SenderStatus) {
    val uid = auth.currentUser?.uid ?: return
    serviceScope.launch {
      try {
        db.collection("senders").document(uid)
          .update(
            mapOf(
              "status" to status.name,
              "lastHeartbeatAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          .await()
      } catch (_: Exception) {
      }
    }
  }

  private fun stopRelaySocketsOnly() {
    try {
      relayServerSocket?.close()
    } catch (_: Exception) {
    }
    relayServerSocket = null
    scheduler.reset()
  }

  private fun stopSharing(exhausted: Boolean) {
    if (!isRunning.getAndSet(false)) {
      stopSelf()
      return
    }
    telemetryJob?.cancel()
    sourceObserverJob?.cancel()
    stopRelaySocketsOnly()

    val finalStatus = SenderStatus.OFFLINE
    updateFirestoreStatus(finalStatus)

    RuntimeStateBus.updateSenderState {
      it.copy(
        sharingActive = false,
        paused = false,
        status = finalStatus,
        usedBytes = quotaEnforcer.usedBytes(),
      )
    }
    RuntimeStateBus.appendSenderEvent(
      if (exhausted) "Sharing stopped automatically: Quota exhausted" else "Sharing stopped by Sender"
    )

    NotificationHelper.postAlert(
      this,
      title = if (exhausted) "Sharing Quota Exhausted" else "Sharing Stopped",
      message =
        if (exhausted) {
          "Your configured sharing limit was reached and all traffic has stopped."
        } else {
          "AM Freenet sharing session ended cleanly."
        },
    )

    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  override fun onDestroy() {
    if (isRunning.get()) {
      stopSharing(exhausted = false)
    }
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "SenderSharingService"
    const val ACTION_START = "com.example.sender.START"
    const val ACTION_PAUSE = "com.example.sender.PAUSE"
    const val ACTION_RESUME = "com.example.sender.RESUME"
    const val ACTION_STOP = "com.example.sender.STOP"

    const val EXTRA_DISPLAY_NAME = "extra_display_name"
    const val EXTRA_SOURCE = "extra_source"
    const val EXTRA_QUOTA_BYTES = "extra_quota_bytes"
    const val EXTRA_MAX_RECEIVERS = "extra_max_receivers"

    fun startSharing(
      context: Context,
      displayName: String,
      source: NetworkSource,
      quotaBytes: Long,
      maxReceivers: Int,
    ) {
      val intent =
        Intent(context, SenderSharingService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_DISPLAY_NAME, displayName)
          putExtra(EXTRA_SOURCE, source.name)
          putExtra(EXTRA_QUOTA_BYTES, quotaBytes)
          putExtra(EXTRA_MAX_RECEIVERS, maxReceivers)
        }
      androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun pauseSharing(context: Context) {
      context.startService(
        Intent(context, SenderSharingService::class.java).apply { action = ACTION_PAUSE }
      )
    }

    fun resumeSharing(context: Context) {
      context.startService(
        Intent(context, SenderSharingService::class.java).apply { action = ACTION_RESUME }
      )
    }

    fun stopSharing(context: Context) {
      context.startService(
        Intent(context, SenderSharingService::class.java).apply { action = ACTION_STOP }
      )
    }
  }
}
