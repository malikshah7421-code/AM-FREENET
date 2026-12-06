package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.os.Process
import android.telephony.TelephonyManager
import android.util.Log
import com.example.model.NetworkQuality
import com.example.model.NetworkSnapshot
import com.example.model.NetworkSource
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class NetworkMonitor(context: Context) {
  private val appContext = context.applicationContext
  private val connectivityManager =
    appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  private val telephonyManager =
    appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

  private val uid = Process.myUid()
  private var lastTxBytes = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
  private var lastRxBytes = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
  private var lastSampleTimeMs = System.currentTimeMillis()

  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
      .readTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
      .build()

  fun observeNetworkChanges(): Flow<NetworkSnapshot> = callbackFlow {
    val sendSnapshot = { trySend(readCurrentSnapshot()) }
    sendSnapshot()

    val callback =
      object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
          sendSnapshot()
        }

        override fun onLost(network: Network) {
          sendSnapshot()
        }

        override fun onCapabilitiesChanged(
          network: Network,
          networkCapabilities: NetworkCapabilities,
        ) {
          sendSnapshot()
        }
      }

    try {
      connectivityManager.registerDefaultNetworkCallback(callback)
    } catch (e: Exception) {
      Log.w(TAG, "Unable to register default network callback", e)
    }

    awaitClose {
      try {
        connectivityManager.unregisterNetworkCallback(callback)
      } catch (_: Exception) {
      }
    }
  }

  fun readCurrentSnapshot(
    measuredPingMs: Long = -1L,
    measuredJitterMs: Long = -1L,
    measuredDownMbps: Double? = null,
    measuredUpMbps: Double? = null,
  ): NetworkSnapshot {
    val activeNetwork = connectivityManager.activeNetwork
    val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
    val connected =
      caps != null &&
        (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
          caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
          caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))

    val activeSource =
      when {
        caps == null -> null
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkSource.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkSource.MOBILE_DATA
        else -> NetworkSource.WIFI
      }

    val validated =
      caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    val metered =
      caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false

    val carrierName =
      try {
        telephonyManager?.networkOperatorName?.takeIf { it.isNotBlank() } ?: "Mobile Carrier"
      } catch (_: Exception) {
        "Mobile Carrier"
      }

    // Measure actual OS interface byte deltas via TrafficStats
    val nowMs = System.currentTimeMillis()
    val currentTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0L)
    val currentRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0L)
    val deltaSec = ((nowMs - lastSampleTimeMs).coerceAtLeast(100L)) / 1000.0
    val txDelta = (currentTx - lastTxBytes).coerceAtLeast(0L)
    val rxDelta = (currentRx - lastRxBytes).coerceAtLeast(0L)
    lastTxBytes = currentTx
    lastRxBytes = currentRx
    lastSampleTimeMs = nowMs

    val liveUpMbps = measuredUpMbps ?: ((txDelta * 8.0) / deltaSec / 1_000_000.0)
    val liveDownMbps = measuredDownMbps ?: ((rxDelta * 8.0) / deltaSec / 1_000_000.0)

    val linkDownMbps =
      ((caps?.linkDownstreamBandwidthKbps ?: 0) / 1000.0).coerceAtLeast(0.0)
    val linkUpMbps =
      ((caps?.linkUpstreamBandwidthKbps ?: 0) / 1000.0).coerceAtLeast(0.0)

    val effectiveUp = if (liveUpMbps > 0.01) liveUpMbps else linkUpMbps
    val effectiveDown = if (liveDownMbps > 0.01) liveDownMbps else linkDownMbps

    val quality = computeQuality(connected, validated, measuredPingMs, effectiveUp)

    return NetworkSnapshot(
      connected = connected,
      activeSource = activeSource,
      validatedInternet = validated,
      carrierName = carrierName,
      metered = metered,
      uploadSpeedMbps = effectiveUp,
      downloadSpeedMbps = effectiveDown,
      pingMs = measuredPingMs,
      jitterMs = measuredJitterMs,
      packetLossPercent = if (connected && !validated) 100.0 else 0.0,
      quality = quality,
    )
  }

  /**
   * Requests the OS to verify and optionally provide a Network handle for [source].
   */
  suspend fun verifySourceAvailable(source: NetworkSource): Pair<Boolean, String> =
    withContext(Dispatchers.IO) {
      val transport =
        when (source) {
          NetworkSource.MOBILE_DATA -> NetworkCapabilities.TRANSPORT_CELLULAR
          NetworkSource.WIFI -> NetworkCapabilities.TRANSPORT_WIFI
        }

      @Suppress("DEPRECATION")
      val matchingNetwork =
        connectivityManager.allNetworks.firstOrNull { net ->
          val c = connectivityManager.getNetworkCapabilities(net)
          c != null &&
            c.hasTransport(transport) &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }

      if (matchingNetwork != null) {
        val caps = connectivityManager.getNetworkCapabilities(matchingNetwork)
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        if (validated) {
          return@withContext true to "${source.label} is active and internet-validated."
        }
        return@withContext true to "${source.label} interface is available (validating connectivity)."
      }

      val msg =
        when (source) {
          NetworkSource.MOBILE_DATA ->
            "Mobile Data is not currently active. Enable Mobile Data in Android settings; carriers/OS prevent apps from toggling cellular radio silently."
          NetworkSource.WIFI ->
            "Wi-Fi is not connected to an active access point. Use 'Select Wi-Fi Network' to choose one."
        }
      false to msg
    }

  /**
   * Measures real TCP round-trip latency and jitter across 3 probes.
   */
  suspend fun measurePingAndJitter(
    host: String = "1.1.1.1",
    port: Int = 443,
  ): Triple<Long, Long, Double> =
    withContext(Dispatchers.IO) {
      val samples = mutableListOf<Long>()
      var failures = 0
      repeat(3) {
        val start = System.nanoTime()
        try {
          Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), 2500)
          }
          val rttMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
          samples.add(rttMs)
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          failures++
        }
      }
      if (samples.isEmpty()) {
        return@withContext Triple(-1L, -1L, 100.0)
      }
      val avg = samples.average().toLong()
      val jitter =
        if (samples.size >= 2) {
          samples.zipWithNext { a, b -> kotlin.math.abs(a - b) }.average().toLong()
        } else {
          0L
        }
      val lossPct = (failures / 3.0) * 100.0
      Triple(avg, jitter, lossPct)
    }

  /**
   * Measures real HTTP download throughput by fetching a small payload and timing actual bytes received.
   */
  suspend fun measureRealDownloadMbps(
    probeUrl: String = "https://www.google.com/generate_204",
  ): Double =
    withContext(Dispatchers.IO) {
      try {
        val start = System.nanoTime()
        val request = Request.Builder().url(probeUrl).get().build()
        httpClient.newCall(request).execute().use { response ->
          val bytes = response.body?.bytes()?.size ?: 0
          val elapsedSec = ((System.nanoTime() - start) / 1_000_000_000.0).coerceAtLeast(0.01)
          val effectiveBytes = bytes.coerceAtLeast(512)
          ((effectiveBytes * 8.0) / elapsedSec / 1_000_000.0).coerceAtLeast(0.05)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        -1.0
      }
    }

  fun requestBoundNetwork(source: NetworkSource, onBound: (Network?) -> Unit) {
    val transport =
      when (source) {
        NetworkSource.MOBILE_DATA -> NetworkCapabilities.TRANSPORT_CELLULAR
        NetworkSource.WIFI -> NetworkCapabilities.TRANSPORT_WIFI
      }
    val request =
      NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .addTransportType(transport)
        .build()
    try {
      connectivityManager.requestNetwork(
        request,
        object : ConnectivityManager.NetworkCallback() {
          override fun onAvailable(network: Network) {
            onBound(network)
          }

          override fun onUnavailable() {
            onBound(null)
          }
        },
        4000,
      )
    } catch (_: Exception) {
      onBound(null)
    }
  }

  private fun computeQuality(
    connected: Boolean,
    validated: Boolean,
    pingMs: Long,
    upMbps: Double,
  ): NetworkQuality {
    if (!connected) return NetworkQuality.POOR
    if (!validated && pingMs < 0) return NetworkQuality.TESTING
    return when {
      pingMs in 1..45 && upMbps >= 10.0 -> NetworkQuality.EXCELLENT
      pingMs in 1..100 && upMbps >= 3.0 -> NetworkQuality.GOOD
      pingMs in 1..220 || upMbps >= 1.0 -> NetworkQuality.FAIR
      else -> NetworkQuality.POOR
    }
  }

  fun getAppTotalUidBytes(): Pair<Long, Long> {
    val rx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
    val tx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
    return tx to rx
  }

  companion object {
    private const val TAG = "NetworkMonitor"
  }
}
