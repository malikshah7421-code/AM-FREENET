const { test } = require("node:test");
const assert = require("node:assert/strict");
const { EqualBandwidthRelayScheduler } = require("../src/scheduler");

test("EqualBandwidthRelayScheduler divides bandwidth equally among 3 receivers", () => {
  const sched = new EqualBandwidthRelayScheduler("sender_1", 12.0, 100 * 1024 * 1024);
  sched.registerReceiver("r1");
  sched.registerReceiver("r2");
  sched.registerReceiver("r3");

  assert.equal(Math.round(sched.getTargetMbpsPerReceiver() * 10) / 10, 4.0);

  sched.unregisterReceiver("r3");
  assert.equal(Math.round(sched.getTargetMbpsPerReceiver() * 10) / 10, 6.0);
});

test("EqualBandwidthRelayScheduler enforces hard quota cutoff", () => {
  const sched = new EqualBandwidthRelayScheduler("sender_2", 10.0, 1024);
  sched.registerReceiver("r1");

  const ok = sched.tryConsumeBytes("r1", 512);
  assert.equal(ok.allowed, true);
  assert.equal(ok.remainingQuotaBytes, 512);

  const over = sched.tryConsumeBytes("r1", 1024);
  assert.equal(over.allowed, false);
  assert.equal(over.reason, "QUOTA_EXHAUSTED");
});
