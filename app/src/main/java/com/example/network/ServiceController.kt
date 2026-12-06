package com.example.network

import android.content.Context
import android.net.VpnService
import com.example.model.NetworkSource
import com.example.vpn.AmFreenetVpnService

interface ServiceController {
  fun needsVpnConsent(): Boolean
  fun startIndependentVpn(serverLabel: String, relayHost: String, relayPort: Int)
  fun startReceiverTunnel(
    senderName: String,
    relayHost: String,
    relayPort: Int,
    quotaBytes: Long,
    initialUsedBytes: Long,
  )
  fun stopVpn()
  fun startSenderSharing(
    displayName: String,
    source: NetworkSource,
    quotaBytes: Long,
    maxReceivers: Int,
  )
  fun pauseSenderSharing()
  fun resumeSenderSharing()
  fun stopSenderSharing()
}

class AndroidServiceController(context: Context) : ServiceController {
  private val appContext = context.applicationContext

  override fun needsVpnConsent(): Boolean = VpnService.prepare(appContext) != null

  override fun startIndependentVpn(serverLabel: String, relayHost: String, relayPort: Int) {
    AmFreenetVpnService.startIndependentVpn(appContext, serverLabel, relayHost, relayPort)
  }

  override fun startReceiverTunnel(
    senderName: String,
    relayHost: String,
    relayPort: Int,
    quotaBytes: Long,
    initialUsedBytes: Long,
  ) {
    AmFreenetVpnService.startReceiverTunnel(
      appContext,
      senderName,
      relayHost,
      relayPort,
      quotaBytes,
      initialUsedBytes,
    )
  }

  override fun stopVpn() {
    AmFreenetVpnService.stopVpn(appContext)
  }

  override fun startSenderSharing(
    displayName: String,
    source: NetworkSource,
    quotaBytes: Long,
    maxReceivers: Int,
  ) {
    SenderSharingService.startSharing(appContext, displayName, source, quotaBytes, maxReceivers)
  }

  override fun pauseSenderSharing() {
    SenderSharingService.pauseSharing(appContext)
  }

  override fun resumeSenderSharing() {
    SenderSharingService.resumeSharing(appContext)
  }

  override fun stopSenderSharing() {
    SenderSharingService.stopSharing(appContext)
  }
}
