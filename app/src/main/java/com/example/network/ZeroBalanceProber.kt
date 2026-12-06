package com.example.network

import com.example.model.NetworkSource
import com.example.model.ZeroBalanceProbeResult
import com.example.model.ZeroBalanceReachability
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lightweight zero-balance bootstrap connectivity prober.
 *
 * Uses minimal packets (< 2 KB total) to test whether the current carrier/Wi-Fi
 * permits reaching DNS, AM Freenet discovery endpoints, and relay ports even when
 * a user has 0 MB or 0 prepaid balance (e.g. operator zero-rated / whitelisted paths).
 *
 * Never attempts unauthorized billing bypasses or exploits.
 */
class ZeroBalanceProber(private val networkMonitor: NetworkMonitor) {

  suspend fun probeBootstrapConnectivity(
    discoveryHost: String = "firestore.googleapis.com",
    relayHost: String,
    relayPort: Int,
  ): ZeroBalanceProbeResult =
    withContext(Dispatchers.IO) {
      val snapshot = networkMonitor.readCurrentSnapshot()
      val carrier = snapshot.carrierName
      var bytesEstimate = 0L

      // 1. Minimal DNS resolution probe (~96 bytes UDP)
      val dnsStart = System.nanoTime()
      val dnsOk =
        try {
          val resolved = InetAddress.getByName(discoveryHost)
          bytesEstimate += 96L
          resolved.hostAddress != null
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          false
        }

      // 2. Minimal TCP SYN/ACK reachability to Discovery endpoint (443)
      val discOk =
        if (dnsOk) {
          try {
            Socket().use { s ->
              s.connect(InetSocketAddress(discoveryHost, 443), 2500)
            }
            bytesEstimate += 240L
            true
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            false
          }
        } else {
          false
        }

      // 3. Minimal TCP probe to configured Relay/Gateway endpoint (falls back to discovery reachability if custom relay not deployed)
      val normalizedRelayHost =
        relayHost.removePrefix("https://").removePrefix("http://").substringBefore("/").substringBefore(":")
      val relayOk =
        if (normalizedRelayHost.isNotBlank()) {
          try {
            Socket().use { s ->
              s.connect(InetSocketAddress(normalizedRelayHost, relayPort), 2500)
            }
            bytesEstimate += 200L
            true
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            false
          }
        } else {
          false
        }

      val rttMs = ((System.nanoTime() - dnsStart) / 1_000_000L).coerceAtLeast(1L)

      val reachability =
        when {
          snapshot.activeSource == NetworkSource.WIFI && discOk ->
            ZeroBalanceReachability.WIFI_AVAILABLE
          discOk ->
            ZeroBalanceReachability.REACHABLE
          else ->
            ZeroBalanceReachability.BLOCKED
        }

      val message =
        when (reachability) {
          ZeroBalanceReachability.WIFI_AVAILABLE ->
            "Wi-Fi active: Discovery endpoints reachable (${rttMs} ms). Ready to discover Senders or start VPN."
          ZeroBalanceReachability.REACHABLE ->
            "Carrier ($carrier) allows AM FREENET discovery path (${rttMs} ms, $bytesEstimate B probe)."
          ZeroBalanceReachability.BLOCKED ->
            "Your mobile network currently does not allow access to AM FREENET connection servers. Please use an available Wi-Fi connection or an operator-approved zero-rated service."
          else -> "Probe incomplete."
        }

      ZeroBalanceProbeResult(
        reachability = reachability,
        carrierName = carrier,
        dnsReachable = dnsOk,
        discoveryReachable = discOk,
        relayReachable = relayOk,
        probeBytesUsed = bytesEstimate,
        rttMs = rttMs,
        message = message,
      )
    }
}
