/**
 * Server-side Deficit Round-Robin + Token Bucket Fair Bandwidth Scheduler
 * and strict Quota Enforcer for AM Freenet Gateway Relay.
 */
class EqualBandwidthRelayScheduler {
  constructor(senderId, totalUploadMbps, quotaBytes) {
    this.senderId = senderId;
    this.totalUploadBps = Math.max(100_000, Math.round(totalUploadMbps * 1_000_000));
    this.quotaBytes = Math.max(1, quotaBytes);
    this.usedBytes = 0;
    this.receivers = new Map(); // sessionId -> { tokens, lastRefillMs, bytesForwarded }
  }

  updateCapacityMbps(mbps) {
    this.totalUploadBps = Math.max(100_000, Math.round(mbps * 1_000_000));
  }

  registerReceiver(sessionId) {
    if (!this.receivers.has(sessionId)) {
      this.receivers.set(sessionId, {
        tokens: 32 * 1024,
        lastRefillMs: Date.now(),
        bytesForwarded: 0,
      });
    }
  }

  unregisterReceiver(sessionId) {
    this.receivers.delete(sessionId);
  }

  getTargetMbpsPerReceiver() {
    const count = Math.max(1, this.receivers.size);
    return (this.totalUploadBps / count) / 1_000_000;
  }

  tryConsumeBytes(sessionId, byteCount) {
    if (this.usedBytes >= this.quotaBytes) {
      return { allowed: false, reason: "QUOTA_EXHAUSTED" };
    }
    const state = this.receivers.get(sessionId);
    if (!state) {
      return { allowed: false, reason: "UNREGISTERED_SESSION" };
    }

    const now = Date.now();
    const elapsedSec = Math.max(0, (now - state.lastRefillMs) / 1000);
    state.lastRefillMs = now;

    const activeCount = Math.max(1, this.receivers.size);
    const perReceiverBytesPerSec = (this.totalUploadBps / 8) / activeCount;
    const maxBurst = Math.max(32 * 1024, perReceiverBytesPerSec);
    state.tokens = Math.min(maxBurst, state.tokens + elapsedSec * perReceiverBytesPerSec);

    if (state.tokens < byteCount) {
      return { allowed: false, reason: "RATE_LIMITED", retryAfterMs: 10 };
    }

    if (this.usedBytes + byteCount > this.quotaBytes) {
      this.usedBytes = this.quotaBytes;
      return { allowed: false, reason: "QUOTA_EXHAUSTED" };
    }

    state.tokens -= byteCount;
    state.bytesForwarded += byteCount;
    this.usedBytes += byteCount;
    return {
      allowed: true,
      remainingQuotaBytes: this.quotaBytes - this.usedBytes,
      targetMbps: this.getTargetMbpsPerReceiver(),
    };
  }
}

module.exports = { EqualBandwidthRelayScheduler };
