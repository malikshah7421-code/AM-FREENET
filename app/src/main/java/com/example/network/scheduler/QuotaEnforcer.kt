package com.example.network.scheduler

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe network-layer quota enforcer.
 * Ensures Sender sharing sessions and Receiver tunnels stop accepting traffic
 * immediately once the configured data quota is exhausted.
 */
class QuotaEnforcer(
  quotaBytes: Long,
  initialUsedBytes: Long = 0L,
  private val warningThresholdRatio: Double = 0.80,
) {
  private val totalQuota = AtomicLong(quotaBytes.coerceAtLeast(1L))
  private val consumedBytes = AtomicLong(initialUsedBytes.coerceAtLeast(0L))
  private val warningTriggered = AtomicBoolean(false)
  private val exhaustedTriggered = AtomicBoolean(false)

  fun configure(quotaBytes: Long, initialUsedBytes: Long = 0L) {
    totalQuota.set(quotaBytes.coerceAtLeast(1L))
    consumedBytes.set(initialUsedBytes.coerceAtLeast(0L))
    warningTriggered.set(false)
    exhaustedTriggered.set(initialUsedBytes >= quotaBytes)
  }

  /**
   * Attempts to reserve [bytes] from the remaining quota.
   * Returns true if allowed; returns false if quota is exhausted and marks exhausted.
   */
  fun tryConsume(
    bytes: Long,
    onNearLimit: (() -> Unit)? = null,
    onExhausted: (() -> Unit)? = null,
  ): Boolean {
    if (bytes <= 0L) return !isExhausted()
    val limit = totalQuota.get()
    while (true) {
      val current = consumedBytes.get()
      if (current >= limit) {
        if (exhaustedTriggered.compareAndSet(false, true)) {
          onExhausted?.invoke()
        }
        return false
      }
      val next = current + bytes
      if (next > limit) {
        // Consume up to limit and exhaust
        if (consumedBytes.compareAndSet(current, limit)) {
          if (exhaustedTriggered.compareAndSet(false, true)) {
            onExhausted?.invoke()
          }
          return false
        }
        continue
      }
      if (consumedBytes.compareAndSet(current, next)) {
        val ratio = next.toDouble() / limit.toDouble()
        if (ratio >= warningThresholdRatio && warningTriggered.compareAndSet(false, true)) {
          onNearLimit?.invoke()
        }
        if (next >= limit && exhaustedTriggered.compareAndSet(false, true)) {
          onExhausted?.invoke()
        }
        return true
      }
    }
  }

  fun usedBytes(): Long = consumedBytes.get()

  fun quotaBytes(): Long = totalQuota.get()

  fun remainingBytes(): Long = (totalQuota.get() - consumedBytes.get()).coerceAtLeast(0L)

  fun usageRatio(): Double = (consumedBytes.get().toDouble() / totalQuota.get().toDouble()).coerceIn(0.0, 1.0)

  fun isExhausted(): Boolean = consumedBytes.get() >= totalQuota.get()
}
