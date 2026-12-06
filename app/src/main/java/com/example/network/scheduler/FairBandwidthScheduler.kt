package com.example.network.scheduler

import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Deficit Round-Robin (DRR) + Token-Bucket Fair Bandwidth Scheduler.
 *
 * Enforces AM Freenet's mandatory EQUAL BANDWIDTH SHARING policy:
 * - Every active Receiver receives an equal share of the Sender's usable upload bandwidth.
 * - No priority is given to earlier or later Receivers.
 * - Prevents any single Receiver from monopolizing bandwidth.
 * - Dynamically recalculates per-Receiver allocation when Receivers join/disconnect
 *   or when the Sender's available bandwidth fluctuates.
 */
class FairBandwidthScheduler(
  initialTotalUploadMbps: Double = 10.0,
  private val quantumBytes: Int = DEFAULT_QUANTUM_BYTES,
) {
  data class QueuedPacket(
    val receiverId: String,
    val payload: ByteArray,
    val enqueuedAtNanos: Long = System.nanoTime(),
  )

  data class ReceiverAllocation(
    val receiverId: String,
    val targetMbps: Double,
    val bytesForwarded: Long,
    val queuedPackets: Int,
  )

  private data class ReceiverQueueState(
    val receiverId: String,
    val packets: ArrayDeque<QueuedPacket> = ArrayDeque(),
    var deficitBytes: Long = 0L,
    var bytesForwarded: Long = 0L,
    var availableTokensBytes: Double = 0.0,
  )

  private val lock = ReentrantLock()
  private val queues = ConcurrentHashMap<String, ReceiverQueueState>()
  private val activeOrder = ArrayDeque<String>()

  @Volatile
  private var totalUploadBps: Long = mbpsToBps(initialTotalUploadMbps.coerceAtLeast(0.1))
  private var lastRefillNanos: Long = System.nanoTime()

  fun updateTotalUploadMbps(mbps: Double) {
    lock.withLock {
      totalUploadBps = mbpsToBps(mbps.coerceAtLeast(0.1))
    }
  }

  fun registerReceiver(receiverId: String) {
    lock.withLock {
      if (!queues.containsKey(receiverId)) {
        val state = ReceiverQueueState(receiverId = receiverId, availableTokensBytes = quantumBytes.toDouble())
        queues[receiverId] = state
        activeOrder.addLast(receiverId)
      }
    }
  }

  fun unregisterReceiver(receiverId: String) {
    lock.withLock {
      queues.remove(receiverId)
      activeOrder.remove(receiverId)
    }
  }

  fun activeReceiverCount(): Int = queues.size

  fun targetMbpsPerReceiver(): Double {
    val count = queues.size.coerceAtLeast(1)
    return (totalUploadBps.toDouble() / count.toDouble()) / 1_000_000.0
  }

  fun enqueuePacket(receiverId: String, payload: ByteArray): Boolean {
    if (payload.isEmpty()) return false
    return lock.withLock {
      val state = queues[receiverId] ?: return@withLock false
      if (state.packets.size >= MAX_QUEUE_DEPTH) {
        return@withLock false
      }
      state.packets.addLast(QueuedPacket(receiverId, payload))
      true
    }
  }

  /**
   * Executes one Deficit Round-Robin pass across active Receiver queues, respecting
   * equal per-Receiver token buckets calculated from totalUploadBps / activeReceivers.
   */
  fun pollNextFairPacket(nowNanos: Long = System.nanoTime()): QueuedPacket? {
    return lock.withLock {
      if (activeOrder.isEmpty()) return@withLock null
      refillTokensLocked(nowNanos)

      val count = activeOrder.size
      repeat(count) {
        val receiverId = activeOrder.pollFirst() ?: return@withLock null
        val state = queues[receiverId]
        if (state == null) {
          return@repeat
        }
        if (state.packets.isEmpty()) {
          state.deficitBytes = 0L
          activeOrder.addLast(receiverId)
          return@repeat
        }

        state.deficitBytes += quantumBytes
        val head = state.packets.peekFirst()
        if (head != null &&
          head.payload.size <= state.deficitBytes &&
          head.payload.size <= state.availableTokensBytes
        ) {
          state.packets.pollFirst()
          state.deficitBytes -= head.payload.size
          state.availableTokensBytes -= head.payload.size
          state.bytesForwarded += head.payload.size
          activeOrder.addLast(receiverId)
          return@withLock head
        } else {
          // Rotate fairly to next receiver without blocking other queues
          activeOrder.addLast(receiverId)
        }
      }
      null
    }
  }

  /**
   * Pacing helper for stream relays: enforces equal per-receiver byte quota per interval.
   */
  fun tryConsumeSendAllowance(receiverId: String, bytes: Int, nowNanos: Long = System.nanoTime()): Boolean {
    if (bytes <= 0) return true
    return lock.withLock {
      refillTokensLocked(nowNanos)
      val state = queues[receiverId] ?: return@withLock false
      if (state.availableTokensBytes >= bytes) {
        state.availableTokensBytes -= bytes
        state.bytesForwarded += bytes
        true
      } else {
        false
      }
    }
  }

  fun snapshotAllocations(): List<ReceiverAllocation> {
    return lock.withLock {
      val perReceiverMbps = targetMbpsPerReceiver()
      queues.values.map { state ->
        ReceiverAllocation(
          receiverId = state.receiverId,
          targetMbps = perReceiverMbps,
          bytesForwarded = state.bytesForwarded,
          queuedPackets = state.packets.size,
        )
      }
    }
  }

  fun reset() {
    lock.withLock {
      queues.clear()
      activeOrder.clear()
      lastRefillNanos = System.nanoTime()
    }
  }

  private fun refillTokensLocked(nowNanos: Long) {
    val elapsedNanos = (nowNanos - lastRefillNanos).coerceAtLeast(0L)
    if (elapsedNanos == 0L || queues.isEmpty()) {
      lastRefillNanos = nowNanos
      return
    }
    lastRefillNanos = nowNanos
    val perReceiverBytesPerSec = (totalUploadBps.toDouble() / 8.0) / queues.size.toDouble()
    val tokensToAdd = perReceiverBytesPerSec * (elapsedNanos / 1_000_000_000.0)
    val maxBurstBytes = (perReceiverBytesPerSec * 1.0).coerceAtLeast(quantumBytes.toDouble() * 4.0)
    for (state in queues.values) {
      state.availableTokensBytes = (state.availableTokensBytes + tokensToAdd).coerceAtMost(maxBurstBytes)
    }
  }

  companion object {
    private const val DEFAULT_QUANTUM_BYTES = 16 * 1024
    private const val MAX_QUEUE_DEPTH = 256

    private fun mbpsToBps(mbps: Double): Long = (mbps * 1_000_000.0).toLong().coerceAtLeast(100_000L)
  }
}
