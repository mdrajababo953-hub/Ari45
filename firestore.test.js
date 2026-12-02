const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_owner_001";
const ADMIN_EMAIL = "mdrajababo953@gmail.com";
const PUBLIC_USER_UID = "public_user_999";
const DEVICE_A = "a".repeat(64);
const DEVICE_B = "b".repeat(64);

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function adminDb() {
  return testEnv
    .authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true })
    .firestore();
}

function deviceDb() {
  return testEnv.unauthenticatedContext().firestore();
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

test("Non-admin caller cannot list collections or read PII users/admins", async () => {
  const unauth = deviceDb();
  const nonAdmin = testEnv
    .authenticatedContext(PUBLIC_USER_UID, { email: "random@gmail.com", email_verified: true })
    .firestore();

  await assertFails(unauth.collection("vip_keys").get());
  await assertFails(unauth.collection("device_presence").get());
  await assertFails(unauth.collection("device_profiles").get());
  await assertFails(unauth.collection("blocked_devices").get());
  await assertFails(unauth.collection("users").doc(ADMIN_UID).get());
  await assertFails(nonAdmin.collection("vip_keys").get());
  await assertFails(nonAdmin.collection("device_presence").get());
  await assertFails(nonAdmin.collection("blocked_devices").get());
  await assertFails(nonAdmin.collection("users").doc(ADMIN_UID).get());
});

test("Email spoofing with email_verified=false cannot gain admin privilege", async () => {
  const spoofDb = testEnv
    .authenticatedContext("spoof_user", { email: ADMIN_EMAIL, email_verified: false })
    .firestore();
  await assertFails(
    spoofDb.collection("vip_keys").doc("FAKE_KEY").set({ active: true })
  );
  await assertFails(spoofDb.collection("vip_keys").get());
  await assertFails(
    spoofDb.collection("blocked_devices").doc(DEVICE_A).set({
      deviceId: DEVICE_A,
      deviceName: "Xiaomi Test",
      blocked: true,
      blockedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("VIP key lifecycle: admin creates, device claims once without Google login, replay/other device rejected", async () => {
  const past = new Date(Date.now() - 2000);
  const client = deviceDb();

  // Public device cannot create or list keys
  await assertFails(client.collection("vip_keys").doc("KEY_ALPHA").set({ active: true }));
  await assertFails(client.collection("vip_keys").get());

  // Admin creates minimal key
  await assertSucceeds(
    adminDb().collection("vip_keys").doc("KEY_ALPHA").set({ active: true, durationHours: 24 })
  );

  // Device A can read exact key doc by ID
  await assertSucceeds(client.collection("vip_keys").doc("KEY_ALPHA").get());

  // Device A claims unused key atomically with device name
  await assertSucceeds(
    client.collection("vip_keys").doc("KEY_ALPHA").update({
      used: true,
      usedByUid: "",
      usedByDeviceId: DEVICE_A,
      usedByDeviceName: "Xiaomi Redmi Note 12 (Android 13)",
      usedByEmail: "",
      redeemedAt: past,
      updatedAt: past,
    })
  );

  // Device B CANNOT re-claim the used key
  await assertFails(
    client.collection("vip_keys").doc("KEY_ALPHA").update({
      used: true,
      usedByUid: "",
      usedByDeviceId: DEVICE_B,
      usedByDeviceName: "Samsung Galaxy A54 (Android 14)",
      usedByEmail: "",
      redeemedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Even Device A CANNOT extend/replay redeemedAt on its already-used key
  await assertFails(
    client.collection("vip_keys").doc("KEY_ALPHA").update({
      used: true,
      usedByDeviceId: DEVICE_A,
      usedByDeviceName: "Xiaomi Redmi Note 12 (Android 13)",
      redeemedAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Device profile & presence enforce valid SHA-256 ID, deviceName bounds, and atomic live counter", async () => {
  const past = new Date(Date.now() - 1500);
  const client = deviceDb();

  // Short invalid device ID must fail
  await assertFails(
    client.collection("device_profiles").doc("short_id").set({
      deviceId: "short_id",
      deviceName: "Test Phone",
      activeVipKey: "",
      serverClockAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    client.collection("device_profiles").doc(DEVICE_A).set({
      deviceId: DEVICE_A,
      deviceName: "Xiaomi Redmi Note 12 (Android 13)",
      activeVipKey: "",
      serverClockAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Batched presence + live count increment succeeds
  const batch = client.batch();
  batch.set(client.collection("device_presence").doc(DEVICE_A), {
    deviceId: DEVICE_A,
    deviceName: "Xiaomi Redmi Note 12 (Android 13)",
    vipActive: false,
    activeVipKey: "",
    sessionState: "IDLE",
    lastSeen: past,
    createdAt: past,
  });
  batch.set(client.collection("app_stats").doc("live"), {
    onlineCount: 1,
    lastDeviceId: DEVICE_A,
    updatedAt: past,
  });
  await assertSucceeds(batch.commit());

  // Client cannot spike onlineCount arbitrarily
  await assertFails(
    client.collection("app_stats").doc("live").update({
      onlineCount: 99,
      lastDeviceId: DEVICE_A,
      updatedAt: past,
    })
  );

  // Client can read live counter, Admin can list all devices
  await assertSucceeds(client.collection("app_stats").doc("live").get());
  await assertSucceeds(adminDb().collection("device_presence").get());
});

test("Blocked devices and global app_config allow admin-only writes", async () => {
  const past = new Date(Date.now() - 1000);
  const client = deviceDb();
  const nonAdmin = testEnv
    .authenticatedContext(PUBLIC_USER_UID, { email: "public@gmail.com", email_verified: true })
    .firestore();

  // Non-admin or device cannot block/unblock or change app_config
  await assertFails(
    client.collection("blocked_devices").doc(DEVICE_A).set({
      deviceId: DEVICE_A,
      deviceName: "Xiaomi Redmi Note 12",
      blocked: true,
      blockedAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    nonAdmin.collection("app_config").doc("global").set({
      maintenanceMode: true,
      vipOnlyLaunch: false,
      announcement: "Hacked",
      updatedAt: past,
    })
  );

  // Admin CAN block a device and delete/unblock it
  await assertSucceeds(
    adminDb().collection("blocked_devices").doc(DEVICE_A).set({
      deviceId: DEVICE_A,
      deviceName: "Xiaomi Redmi Note 12",
      reason: "Blocked by Admin",
      blocked: true,
      blockedAt: past,
      updatedAt: past,
    })
  );
  await assertSucceeds(client.collection("blocked_devices").doc(DEVICE_A).get());
  await assertFails(client.collection("blocked_devices").doc(DEVICE_A).delete());
  await assertSucceeds(adminDb().collection("blocked_devices").doc(DEVICE_A).delete());

  // Admin CAN update app_config/global
  await assertSucceeds(
    adminDb().collection("app_config").doc("global").set({
      maintenanceMode: false,
      vipOnlyLaunch: false,
      announcement: "Welcome to ARIYAN GLORY PRO",
      updatedAt: past,
    })
  );
  await assertSucceeds(client.collection("app_config").doc("global").get());
});
