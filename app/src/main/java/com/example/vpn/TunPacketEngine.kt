package com.example.vpn

import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.network.scheduler.QuotaEnforcer
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pure-Kotlin userspace IPv4 TUN packet forwarder for Android VpnService.
 *
 * - Forwards UDP (including DNS port 53) via VpnService-protected DatagramSockets.
 * - Forwards TCP streams via VpnService-protected Sockets (directly or via upstream SOCKS5 relay).
 * - Measures real uplink/downlink byte counters and enforces QuotaEnforcer in Receiver mode.
 */
class TunPacketEngine(
  private val vpnService: VpnService,
  private val tunFd: ParcelFileDescriptor,
  private val upstreamSocksHost: String?,
  private val upstreamSocksPort: Int,
  private val quotaEnforcer: QuotaEnforcer?,
  private val onBytesTransferred: (upBytes: Long, downBytes: Long) -> Unit,
  private val onQuotaExhausted: () -> Unit,
  private val onRelayStatusChanged: (Boolean) -> Unit = {},
) {
  private data class TupleKey(
    val srcIp: Int,
    val srcPort: Int,
    val dstIp: Int,
    val dstPort: Int,
  )

  private inner class TcpSession(
    val key: TupleKey,
    val clientSeqStart: Long,
  ) {
    var serverSeq: Long = (System.nanoTime() and 0x7FFFFFFFL)
    var clientAckExpected: Long = clientSeqStart + 1
    var socket: Socket? = null
    var outStream: OutputStream? = null
    val closed = AtomicBoolean(false)

    fun close() {
      if (closed.compareAndSet(false, true)) {
        try {
          socket?.close()
        } catch (_: Exception) {
        }
        tcpSessions.remove(key)
      }
    }
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val running = AtomicBoolean(false)
  private val tcpSessions = ConcurrentHashMap<TupleKey, TcpSession>()
  private val tunOutLock = Any()
  private val bytesUp = AtomicLong(0L)
  private val bytesDown = AtomicLong(0L)
  @Volatile private var socksRelayReachable: Boolean = false
  @Volatile private var lastRelayCheckMs: Long = 0L
  private val relayCheckLock = Any()

  private lateinit var tunIn: FileInputStream
  private lateinit var tunOut: FileOutputStream

  fun start() {
    if (!running.compareAndSet(false, true)) return
    tunIn = FileInputStream(tunFd.fileDescriptor)
    tunOut = FileOutputStream(tunFd.fileDescriptor)

    scope.launch {
      val buffer = ByteArray(32767)
      try {
        while (running.get() && isActive) {
          val len = tunIn.read(buffer)
          if (len <= 0) continue
          val packet = buffer.copyOf(len)
          handleOutgoingIpPacket(packet)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (running.get()) {
          Log.d(TAG, "TUN read loop ended: ${e.message}")
        }
      }
    }
  }

  fun stop() {
    running.set(false)
    tcpSessions.values.forEach { it.close() }
    tcpSessions.clear()
    scope.cancel()
  }

  private fun consumeQuotaOrExhaust(bytes: Int): Boolean {
    val enforcer = quotaEnforcer ?: return true
    val allowed = enforcer.tryConsume(bytes.toLong())
    if (!allowed) {
      running.set(false)
      onQuotaExhausted()
    }
    return allowed
  }

  private fun handleOutgoingIpPacket(packet: ByteArray) {
    if (packet.size < 20) return
    val version = (packet[0].toInt() ushr 4) and 0x0F
    if (version != 4) return

    val ihl = (packet[0].toInt() and 0x0F) * 4
    if (ihl < 20 || packet.size < ihl) return

    if (!consumeQuotaOrExhaust(packet.size)) return
    val totalUp = bytesUp.addAndGet(packet.size.toLong())
    onBytesTransferred(totalUp, bytesDown.get())

    val protocol = packet[9].toInt() and 0xFF
    val srcIp = readInt(packet, 12)
    val dstIp = readInt(packet, 16)

    when (protocol) {
      PROTO_UDP -> handleUdpPacket(packet, ihl, srcIp, dstIp)
      PROTO_TCP -> handleTcpPacket(packet, ihl, srcIp, dstIp)
    }
  }

  private fun handleUdpPacket(packet: ByteArray, ihl: Int, srcIp: Int, dstIp: Int) {
    if (packet.size < ihl + 8) return
    val srcPort = readUShort(packet, ihl)
    val dstPort = readUShort(packet, ihl + 2)
    val udpLen = readUShort(packet, ihl + 4)
    val payloadOffset = ihl + 8
    val payloadLen = (udpLen - 8).coerceAtMost(packet.size - payloadOffset).coerceAtLeast(0)
    if (payloadLen == 0) return

    val payload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLen)
    scope.launch {
      try {
        DatagramSocket().use { udpSocket ->
          vpnService.protect(udpSocket)
          udpSocket.soTimeout = 5000
          val dstAddr = intToInetAddress(dstIp)
          udpSocket.send(DatagramPacket(payload, payload.size, dstAddr, dstPort))

          val respBuf = ByteArray(8192)
          val respPacket = DatagramPacket(respBuf, respBuf.size)
          udpSocket.receive(respPacket)

          val respLen = respPacket.length
          if (respLen > 0 && running.get() && consumeQuotaOrExhaust(respLen + 28)) {
            val replyIp = buildUdpIpv4Packet(
              srcIp = dstIp,
              dstIp = srcIp,
              srcPort = dstPort,
              dstPort = srcPort,
              payload = respBuf.copyOf(respLen),
            )
            writeToTun(replyIp)
            val totalDown = bytesDown.addAndGet(replyIp.size.toLong())
            onBytesTransferred(bytesUp.get(), totalDown)
          }
        }
      } catch (_: Exception) {
        // Timed out or unreachable UDP endpoint
      }
    }
  }

  private fun handleTcpPacket(packet: ByteArray, ihl: Int, srcIp: Int, dstIp: Int) {
    if (packet.size < ihl + 20) return
    val srcPort = readUShort(packet, ihl)
    val dstPort = readUShort(packet, ihl + 2)
    val seqNum = readUInt(packet, ihl + 4)
    val dataOffset = ((packet[ihl + 12].toInt() ushr 4) and 0x0F) * 4
    val flags = packet[ihl + 13].toInt() and 0xFF
    val payloadOffset = ihl + dataOffset
    val payloadLen = (packet.size - payloadOffset).coerceAtLeast(0)

    val isSyn = (flags and TCP_SYN) != 0
    val isAck = (flags and TCP_ACK) != 0
    val isFin = (flags and TCP_FIN) != 0
    val isRst = (flags and TCP_RST) != 0

    val key = TupleKey(srcIp, srcPort, dstIp, dstPort)

    if (isRst) {
      tcpSessions[key]?.close()
      return
    }

    if (isSyn && !isAck) {
      if (tcpSessions.containsKey(key)) return
      val session = TcpSession(key, seqNum)
      tcpSessions[key] = session
      scope.launch {
        connectTcpUpstream(session)
      }
      return
    }

    val session = tcpSessions[key] ?: return
    if (payloadLen > 0) {
      val expectedSeq = session.clientAckExpected
      if (seqNum != expectedSeq) {
        // Retransmission or out-of-order segment: re-ACK expected sequence without corrupting TLS stream
        writeToTun(
          buildTcpIpv4Packet(
            srcIp = dstIp,
            dstIp = srcIp,
            srcPort = dstPort,
            dstPort = srcPort,
            seq = session.serverSeq,
            ack = expectedSeq,
            flags = TCP_ACK,
            payload = ByteArray(0),
          )
        )
        return
      }
      val payload = packet.copyOfRange(payloadOffset, payloadOffset + payloadLen)
      session.clientAckExpected = (seqNum + payloadLen) and 0xFFFFFFFFL
      // ACK client payload immediately
      writeToTun(
        buildTcpIpv4Packet(
          srcIp = dstIp,
          dstIp = srcIp,
          srcPort = dstPort,
          dstPort = srcPort,
          seq = session.serverSeq,
          ack = session.clientAckExpected,
          flags = TCP_ACK,
          payload = ByteArray(0),
        )
      )
      scope.launch {
        try {
          session.outStream?.write(payload)
          session.outStream?.flush()
        } catch (_: Exception) {
          sendTcpRst(session)
          session.close()
        }
      }
    }

    if (isFin) {
      session.clientAckExpected = (seqNum + payloadLen + 1) and 0xFFFFFFFFL
      writeToTun(
        buildTcpIpv4Packet(
          srcIp = dstIp,
          dstIp = srcIp,
          srcPort = dstPort,
          dstPort = srcPort,
          seq = session.serverSeq,
          ack = session.clientAckExpected,
          flags = TCP_FIN or TCP_ACK,
          payload = ByteArray(0),
        )
      )
      session.close()
    }
  }

  private fun isRelayAvailable(host: String, port: Int): Boolean {
    val now = System.currentTimeMillis()
    if (now - lastRelayCheckMs < 30_000L) {
      return socksRelayReachable
    }
    synchronized(relayCheckLock) {
      val recheckNow = System.currentTimeMillis()
      if (recheckNow - lastRelayCheckMs < 30_000L) {
        return socksRelayReachable
      }
      val reachable =
        runCatching {
          Socket().use { probe ->
            vpnService.protect(probe)
            probe.connect(InetSocketAddress(host, port), 1000)
            true
          }
        }.getOrDefault(false)
      socksRelayReachable = reachable
      lastRelayCheckMs = recheckNow
      onRelayStatusChanged(reachable)
      return reachable
    }
  }

  private fun connectTcpUpstream(session: TcpSession) {
    try {
      val dstAddr = intToInetAddress(session.key.dstIp)
      val socket = Socket()
      vpnService.protect(socket)
      socket.tcpNoDelay = true

      val socksHost = upstreamSocksHost?.takeIf { it.isNotBlank() }
      if (socksHost != null && upstreamSocksPort > 0 && isRelayAvailable(socksHost, upstreamSocksPort)) {
        try {
          socket.connect(InetSocketAddress(socksHost, upstreamSocksPort), 2500)
          performSocks5Connect(socket, dstAddr.address, session.key.dstPort)
        } catch (_: Exception) {
          socksRelayReachable = false
          onRelayStatusChanged(false)
          socket.close()
          val direct = Socket()
          vpnService.protect(direct)
          direct.tcpNoDelay = true
          direct.connect(InetSocketAddress(dstAddr, session.key.dstPort), 4000)
          attachConnectedSocket(session, direct)
          return
        }
      } else {
        socket.connect(InetSocketAddress(dstAddr, session.key.dstPort), 4000)
      }

      attachConnectedSocket(session, socket)
    } catch (_: Exception) {
      sendTcpRst(session)
      session.close()
    }
  }

  private fun attachConnectedSocket(session: TcpSession, socket: Socket) {
    session.socket = socket
    session.outStream = socket.getOutputStream()

    // Send SYN-ACK back to TUN
    writeToTun(
      buildTcpIpv4Packet(
        srcIp = session.key.dstIp,
        dstIp = session.key.srcIp,
        srcPort = session.key.dstPort,
        dstPort = session.key.srcPort,
        seq = session.serverSeq,
        ack = session.clientAckExpected,
        flags = TCP_SYN or TCP_ACK,
        payload = ByteArray(0),
      )
    )
    session.serverSeq = (session.serverSeq + 1) and 0xFFFFFFFFL

    val inStream: InputStream = socket.getInputStream()
    val readBuf = ByteArray(1400)
    try {
      while (running.get() && !session.closed.get()) {
        val n = inStream.read(readBuf)
        if (n <= 0) break
        if (!consumeQuotaOrExhaust(n + 40)) break
        val chunk = readBuf.copyOf(n)
        val pkt =
          buildTcpIpv4Packet(
            srcIp = session.key.dstIp,
            dstIp = session.key.srcIp,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seq = session.serverSeq,
            ack = session.clientAckExpected,
            flags = TCP_PSH or TCP_ACK,
            payload = chunk,
          )
        session.serverSeq = (session.serverSeq + n) and 0xFFFFFFFFL
        writeToTun(pkt)
        val totalDown = bytesDown.addAndGet(pkt.size.toLong())
        onBytesTransferred(bytesUp.get(), totalDown)
      }
    } catch (_: Exception) {
    } finally {
      if (!session.closed.get()) {
        writeToTun(
          buildTcpIpv4Packet(
            srcIp = session.key.dstIp,
            dstIp = session.key.srcIp,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seq = session.serverSeq,
            ack = session.clientAckExpected,
            flags = TCP_FIN or TCP_ACK,
            payload = ByteArray(0),
          )
        )
      }
      session.close()
    }
  }

  private fun performSocks5Connect(socket: Socket, ipv4: ByteArray, port: Int) {
    val out = socket.getOutputStream()
    val inp = socket.getInputStream()
    out.write(byteArrayOf(0x05, 0x01, 0x00))
    out.flush()
    val greeting = ByteArray(2)
    if (inp.read(greeting) != 2 || greeting[0] != 0x05.toByte()) {
      error("SOCKS5 greeting rejected")
    }
    val req = ByteArray(10)
    req[0] = 0x05
    req[1] = 0x01 // CONNECT
    req[2] = 0x00
    req[3] = 0x01 // IPv4
    System.arraycopy(ipv4, 0, req, 4, 4)
    req[8] = ((port ushr 8) and 0xFF).toByte()
    req[9] = (port and 0xFF).toByte()
    out.write(req)
    out.flush()
    val resp = ByteArray(10)
    if (inp.read(resp) < 4 || resp[1] != 0x00.toByte()) {
      error("SOCKS5 connect rejected")
    }
  }

  private fun sendTcpRst(session: TcpSession) {
    writeToTun(
      buildTcpIpv4Packet(
        srcIp = session.key.dstIp,
        dstIp = session.key.srcIp,
        srcPort = session.key.dstPort,
        dstPort = session.key.srcPort,
        seq = session.serverSeq,
        ack = session.clientAckExpected,
        flags = TCP_RST or TCP_ACK,
        payload = ByteArray(0),
      )
    )
  }

  private fun writeToTun(packet: ByteArray) {
    if (!running.get()) return
    synchronized(tunOutLock) {
      try {
        tunOut.write(packet)
      } catch (_: Exception) {
      }
    }
  }

  private fun buildUdpIpv4Packet(
    srcIp: Int,
    dstIp: Int,
    srcPort: Int,
    dstPort: Int,
    payload: ByteArray,
  ): ByteArray {
    val udpLen = 8 + payload.size
    val totalLen = 20 + udpLen
    val buf = ByteBuffer.allocate(totalLen)
    writeIpv4Header(buf, totalLen, PROTO_UDP, srcIp, dstIp)
    buf.putShort(srcPort.toShort())
    buf.putShort(dstPort.toShort())
    buf.putShort(udpLen.toShort())
    buf.putShort(0) // UDP checksum placeholder
    buf.put(payload)
    val bytes = buf.array()
    val udpChecksum = transportChecksum(bytes, 20, udpLen, PROTO_UDP, srcIp, dstIp)
    bytes[26] = ((udpChecksum ushr 8) and 0xFF).toByte()
    bytes[27] = (udpChecksum and 0xFF).toByte()
    return bytes
  }

  private fun buildTcpIpv4Packet(
    srcIp: Int,
    dstIp: Int,
    srcPort: Int,
    dstPort: Int,
    seq: Long,
    ack: Long,
    flags: Int,
    payload: ByteArray,
  ): ByteArray {
    val tcpLen = 20 + payload.size
    val totalLen = 20 + tcpLen
    val buf = ByteBuffer.allocate(totalLen)
    writeIpv4Header(buf, totalLen, PROTO_TCP, srcIp, dstIp)
    buf.putShort(srcPort.toShort())
    buf.putShort(dstPort.toShort())
    buf.putInt(seq.toInt())
    buf.putInt(ack.toInt())
    buf.put((5 shl 4).toByte()) // Data offset = 20 bytes
    buf.put(flags.toByte())
    buf.putShort(32768.toShort()) // Window size
    buf.putShort(0) // Checksum placeholder
    buf.putShort(0) // Urgent pointer
    buf.put(payload)
    val bytes = buf.array()
    val tcpChecksum = transportChecksum(bytes, 20, tcpLen, PROTO_TCP, srcIp, dstIp)
    bytes[36] = ((tcpChecksum ushr 8) and 0xFF).toByte()
    bytes[37] = (tcpChecksum and 0xFF).toByte()
    return bytes
  }

  private fun writeIpv4Header(
    buf: ByteBuffer,
    totalLen: Int,
    protocol: Int,
    srcIp: Int,
    dstIp: Int,
  ) {
    buf.put(0x45.toByte())
    buf.put(0x00.toByte())
    buf.putShort(totalLen.toShort())
    buf.putShort(0)
    buf.putShort(0x4000.toShort()) // Don't fragment
    buf.put(64.toByte()) // TTL
    buf.put(protocol.toByte())
    buf.putShort(0) // Checksum placeholder
    buf.putInt(srcIp)
    buf.putInt(dstIp)

    val arr = buf.array()
    var sum = 0
    for (i in 0 until 20 step 2) {
      sum += ((arr[i].toInt() and 0xFF) shl 8) or (arr[i + 1].toInt() and 0xFF)
    }
    while ((sum ushr 16) != 0) {
      sum = (sum and 0xFFFF) + (sum ushr 16)
    }
    val checksum = sum.inv() and 0xFFFF
    arr[10] = ((checksum ushr 8) and 0xFF).toByte()
    arr[11] = (checksum and 0xFF).toByte()
  }

  private fun transportChecksum(
    packet: ByteArray,
    offset: Int,
    length: Int,
    protocol: Int,
    srcIp: Int,
    dstIp: Int,
  ): Int {
    var sum = 0
    sum += (srcIp ushr 16) and 0xFFFF
    sum += srcIp and 0xFFFF
    sum += (dstIp ushr 16) and 0xFFFF
    sum += dstIp and 0xFFFF
    sum += protocol and 0xFF
    sum += length and 0xFFFF

    var i = offset
    val end = offset + length
    while (i + 1 < end) {
      sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
      i += 2
    }
    if (i < end) {
      sum += (packet[i].toInt() and 0xFF) shl 8
    }
    while ((sum ushr 16) != 0) {
      sum = (sum and 0xFFFF) + (sum ushr 16)
    }
    return sum.inv() and 0xFFFF
  }

  private fun readInt(arr: ByteArray, offset: Int): Int =
    ((arr[offset].toInt() and 0xFF) shl 24) or
      ((arr[offset + 1].toInt() and 0xFF) shl 16) or
      ((arr[offset + 2].toInt() and 0xFF) shl 8) or
      (arr[offset + 3].toInt() and 0xFF)

  private fun readUInt(arr: ByteArray, offset: Int): Long = readInt(arr, offset).toLong() and 0xFFFFFFFFL

  private fun readUShort(arr: ByteArray, offset: Int): Int =
    ((arr[offset].toInt() and 0xFF) shl 8) or (arr[offset + 1].toInt() and 0xFF)

  private fun intToInetAddress(ip: Int): InetAddress {
    val bytes =
      byteArrayOf(
        ((ip ushr 24) and 0xFF).toByte(),
        ((ip ushr 16) and 0xFF).toByte(),
        ((ip ushr 8) and 0xFF).toByte(),
        (ip and 0xFF).toByte(),
      )
    return InetAddress.getByAddress(bytes)
  }

  companion object {
    private const val TAG = "TunPacketEngine"
    private const val PROTO_TCP = 6
    private const val PROTO_UDP = 17
    private const val TCP_FIN = 0x01
    private const val TCP_SYN = 0x02
    private const val TCP_RST = 0x04
    private const val TCP_PSH = 0x08
    private const val TCP_ACK = 0x10
  }
}
