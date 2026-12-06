package com.example

import com.example.network.scheduler.FairBandwidthScheduler
import com.example.network.scheduler.QuotaEnforcer
import com.example.util.CryptoUtils
import com.example.util.Formatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmFreenetCoreUnitTest {

  @Test
  fun fairBandwidthScheduler_dividesBandwidthEquallyAcrossReceivers() {
    val scheduler = FairBandwidthScheduler(initialTotalUploadMbps = 12.0)
    scheduler.registerReceiver("r1")
    scheduler.registerReceiver("r2")
    scheduler.registerReceiver("r3")

    assertEquals(3, scheduler.activeReceiverCount())
    assertEquals(4.0, scheduler.targetMbpsPerReceiver(), 0.05)

    // Enqueue 3 packets for r1 and 1 packet each for r2, r3
    val payload = ByteArray(1024) { 1 }
    repeat(3) { assertTrue(scheduler.enqueuePacket("r1", payload)) }
    assertTrue(scheduler.enqueuePacket("r2", payload))
    assertTrue(scheduler.enqueuePacket("r3", payload))

    // Deficit Round-Robin must serve r1, r2, r3 fairly in order without r1 monopolizing
    val p1 = scheduler.pollNextFairPacket()
    val p2 = scheduler.pollNextFairPacket()
    val p3 = scheduler.pollNextFairPacket()
    assertEquals("r1", p1?.receiverId)
    assertEquals("r2", p2?.receiverId)
    assertEquals("r3", p3?.receiverId)

    // When r3 disconnects, allocation dynamically updates to 6.0 Mbps each
    scheduler.unregisterReceiver("r3")
    assertEquals(2, scheduler.activeReceiverCount())
    assertEquals(6.0, scheduler.targetMbpsPerReceiver(), 0.05)
  }

  @Test
  fun quotaEnforcer_triggersNearLimitAndHardCutoff() {
    val enforcer = QuotaEnforcer(quotaBytes = 1000L, initialUsedBytes = 0L)
    var nearLimitFired = 0
    var exhaustedFired = 0

    assertTrue(enforcer.tryConsume(700L, { nearLimitFired++ }, { exhaustedFired++ }))
    assertEquals(0, nearLimitFired)
    assertEquals(300L, enforcer.remainingBytes())

    // Cross 80% threshold
    assertTrue(enforcer.tryConsume(150L, { nearLimitFired++ }, { exhaustedFired++ }))
    assertEquals(1, nearLimitFired)
    assertEquals(150L, enforcer.remainingBytes())

    // Exceed remaining quota -> blocked & exhausted fired
    assertFalse(enforcer.tryConsume(200L, { nearLimitFired++ }, { exhaustedFired++ }))
    assertEquals(1, exhaustedFired)
    assertTrue(enforcer.isExhausted())
    assertEquals(0L, enforcer.remainingBytes())
  }

  @Test
  fun cryptoUtils_saltedPbkdf2VerificationWorks() {
    val salt1 = CryptoUtils.generateSaltHex()
    val salt2 = CryptoUtils.generateSaltHex()
    assertNotEquals(salt1, salt2)

    val hash = CryptoUtils.hashPassword("SecretPass#2026", salt1)
    assertTrue(CryptoUtils.verifyPassword("SecretPass#2026", salt1, hash))
    assertFalse(CryptoUtils.verifyPassword("WrongPass", salt1, hash))
    assertFalse(CryptoUtils.verifyPassword("SecretPass#2026", salt2, hash))
  }

  @Test
  fun formatters_formatTelemetryCleanly() {
    assertEquals("512 B", Formatters.formatBytes(512L))
    assertEquals("1.0 MB", Formatters.formatBytes(1024L * 1024L))
    assertEquals("12.50 Mbps", Formatters.formatSpeedMbps(12.5))
    assertEquals("Testing", Formatters.formatSpeedMbps(-1.0))
    assertEquals("28 ms", Formatters.formatPing(28L))
    assertEquals("Testing", Formatters.formatPing(-1L))
    assertEquals("02:05", Formatters.formatDuration(125L))
  }
}
