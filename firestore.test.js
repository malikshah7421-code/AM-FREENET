const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_sender_1";
const BOB_UID = "bob_receiver_2";
const CHARLIE_UID = "charlie_outsider_3";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTime(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users are completely blocked", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("senders").where("visibility", "==", "GLOBAL").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("sessions").where("memberUids", "array-contains", ALICE_UID).get());
});

test("User profiles & activity logs enforce strict owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Mr AM",
      darkMode: false,
      totalBytesShared: 0,
      totalBytesReceived: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user read/write must fail
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hijacked", updatedAt: pastTime(500) })
  );

  // Activity log create & list for owner
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity_logs").doc("log_1").set({
      userId: ALICE_UID,
      mode: "SENDER",
      peerName: "Mr AM Internet",
      region: "Karachi, PK",
      bytesTransferred: 1048576,
      durationSeconds: 120,
      avgSpeedMbps: 12.5,
      avgPingMs: 28,
      status: "COMPLETED",
      createdAt: now,
    })
  );
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("activity_logs").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("activity_logs").get());
});

test("Global Sender discovery matches visibility query and blocks spoofing", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = pastTime();

  const senderPayload = {
    ownerUid: ALICE_UID,
    displayName: "Mr AM Internet",
    visibility: "GLOBAL",
    status: "ONLINE",
    networkSource: "MOBILE_DATA",
    region: "Karachi, PK",
    uploadSpeedMbps: 18.4,
    downloadSpeedMbps: 34.2,
    throughputMbps: 18.4,
    pingMs: 32,
    networkQuality: "EXCELLENT",
    quotaBytes: 524288000,
    usedBytes: 0,
    activeReceivers: 0,
    maxReceivers: 3,
    passwordProtected: false,
    relayEndpoint: "relay-ap-south.amfreenet.net:443",
    lastHeartbeatAt: now,
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(aliceDb.collection("senders").doc(ALICE_UID).set(senderPayload));

  // Filtered global query succeeds; unfiltered query fails
  await assertSucceeds(bobDb.collection("senders").where("visibility", "==", "GLOBAL").get());
  await assertFails(bobDb.collection("senders").get());

  // Bob cannot spoof Alice's sender doc or inject ghost fields
  await assertFails(
    bobDb.collection("senders").doc("fake_sender").set({
      ...senderPayload,
      ownerUid: ALICE_UID,
    })
  );
  await assertFails(
    aliceDb.collection("senders").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );
});

test("Sessions enforce member isolation, sender existence, and terminal state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = pastTime();

  await assertSucceeds(
    aliceDb.collection("senders").doc(ALICE_UID).set({
      ownerUid: ALICE_UID,
      displayName: "Mr AM Internet",
      visibility: "GLOBAL",
      status: "ONLINE",
      networkSource: "WIFI",
      region: "Lahore, PK",
      uploadSpeedMbps: 24.0,
      downloadSpeedMbps: 50.0,
      throughputMbps: 24.0,
      pingMs: 22,
      networkQuality: "EXCELLENT",
      quotaBytes: 1073741824,
      usedBytes: 0,
      activeReceivers: 0,
      maxReceivers: 3,
      passwordProtected: false,
      relayEndpoint: "relay-ap-south.amfreenet.net:443",
      lastHeartbeatAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob connects to Alice's sender
  await assertSucceeds(
    bobDb.collection("sessions").doc("sess_1").set({
      receiverUid: BOB_UID,
      senderId: ALICE_UID,
      senderOwnerUid: ALICE_UID,
      senderDisplayName: "Mr AM Internet",
      receiverDisplayName: "Bob Device",
      memberUids: [BOB_UID, ALICE_UID],
      status: "ACTIVE",
      allocatedBandwidthMbps: 24.0,
      bytesUsed: 0,
      pingMs: 22,
      startedAt: now,
      updatedAt: now,
    })
  );

  // Charlie cannot read or query Bob & Alice's session
  await assertFails(charlieDb.collection("sessions").doc("sess_1").get());
  await assertFails(charlieDb.collection("sessions").get());

  // Bob's filtered session list succeeds
  await assertSucceeds(bobDb.collection("sessions").where("memberUids", "array-contains", BOB_UID).get());

  // Bob updates usage & disconnects -> status becomes DISCONNECTED (terminal)
  await assertSucceeds(
    bobDb.collection("sessions").doc("sess_1").update({
      bytesUsed: 2048000,
      status: "DISCONNECTED",
      updatedAt: pastTime(500),
    })
  );

  // Terminal state locking: cannot mutate once DISCONNECTED
  await assertFails(
    bobDb.collection("sessions").doc("sess_1").update({
      status: "ACTIVE",
      updatedAt: pastTime(200),
    })
  );
});
