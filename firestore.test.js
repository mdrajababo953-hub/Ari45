const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const crypto = require("node:crypto");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_owner_001";
const ADMIN_EMAIL = "mdrajababo953@gmail.com";
const PUBLIC_USER_UID = "public_user_999";
const DEVICE_A = "a".repeat(64);
const DEVICE_B = "b".repeat(64);
const DEVICE_C = "c".repeat(64);

function hashAdminPassword(emailLower, password) {
  return crypto
    .createHash("sha256")
    .update(`ARIYAN_PRO_ADMIN_V1|${emailLower}|${password}`, "utf8")
    .digest("hex");
}

function hashAuthBoxId(passHash) {
  return crypto
    .createHash("sha256")
    .update(`BOX_V1|${passHash}`, "utf8")
    .digest("hex");
}

function randomHex64() {
  return crypto.randomBytes(32).toString("hex");
}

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

test("Non-admin caller cannot read vault, list keys/blocked/users, or perform admin writes", async () => {
  const unauth = deviceDb();
  const nonAdmin = testEnv
    .authenticatedContext(PUBLIC_USER_UID, { email: "random@gmail.com", email_verified: true })
    .firestore();

  await assertFails(unauth.collection("admin_vault").doc("credentials").get());
  await assertFails(unauth.collection("vip_keys").get());
  await assertFails(unauth.collection("device_presence").get()); // unfiltered fails limit check
  await assertFails(unauth.collection("device_profiles").get());
  await assertFails(unauth.collection("blocked_devices").get());
  await assertFails(unauth.collection("users").doc(ADMIN_UID).get());
  await assertFails(nonAdmin.collection("vip_keys").get());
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
    spoofDb.collection("app_posts").doc("vip_free").set({
      enabled: true,
      title: "Hacked",
      content: "Free",
      linkUrl: "https://example.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Online admin password vault: bootstrap, reject wrong password, rotate password & invalidate old session", async () => {
  const client = deviceDb();
  const past = new Date(Date.now() - 2000);
  const initialPassHash = hashAdminPassword(ADMIN_EMAIL, ["nobita", "@#$", "321"].join(""));
  const initialBoxId = hashAuthBoxId(initialPassHash);
  const listToken1 = randomHex64();
  const session1 = randomHex64();

  // Wrong password bootstrap MUST fail
  const wrongHash = hashAdminPassword(ADMIN_EMAIL, "wrong_pass_999");
  await assertFails(
    client.collection("admin_vault").doc("credentials").set({
      adminEmail: ADMIN_EMAIL,
      passwordHash: wrongHash,
      listToken: listToken1,
      authBoxId: hashAuthBoxId(wrongHash),
      passwordVersion: 1,
      updatedAt: past,
    })
  );

  // Wrong email bootstrap MUST fail
  await assertFails(
    client.collection("admin_vault").doc("credentials").set({
      adminEmail: "attacker@gmail.com",
      passwordHash: initialPassHash,
      listToken: listToken1,
      authBoxId: initialBoxId,
      passwordVersion: 1,
      updatedAt: past,
    })
  );

  // Valid bootstrap batch succeeds atomically
  const bootstrapBatch = client.batch();
  bootstrapBatch.set(client.collection("admin_vault").doc("credentials"), {
    adminEmail: ADMIN_EMAIL,
    passwordHash: initialPassHash,
    listToken: listToken1,
    authBoxId: initialBoxId,
    passwordVersion: 1,
    updatedAt: past,
  });
  bootstrapBatch.set(client.collection("admin_auth_boxes").doc(initialBoxId), {
    authBoxId: initialBoxId,
    adminEmail: ADMIN_EMAIL,
    listToken: listToken1,
    passwordVersion: 1,
    createdAt: past,
  });
  bootstrapBatch.set(client.collection("admin_sessions").doc(session1), {
    sessionId: session1,
    deviceId: DEVICE_A,
    deviceName: "Xiaomi Redmi Note 12",
    adminEmail: ADMIN_EMAIL,
    passHash: initialPassHash,
    listToken: listToken1,
    passwordVersion: 1,
    createdAt: past,
    updatedAt: past,
  });
  await assertSucceeds(bootstrapBatch.commit());

  // Vault doc stays completely unreadable
  await assertFails(client.collection("admin_vault").doc("credentials").get());
  // Auth box readable ONLY by exact 256-bit box ID; cannot list collection
  await assertSucceeds(client.collection("admin_auth_boxes").doc(initialBoxId).get());
  await assertFails(client.collection("admin_auth_boxes").get());
  // Valid session can verify itself
  await assertSucceeds(client.collection("admin_sessions").doc(session1).get());

  // Another session on Device B logs in with current password
  const session2 = randomHex64();
  await assertSucceeds(
    client.collection("admin_sessions").doc(session2).set({
      sessionId: session2,
      deviceId: DEVICE_B,
      deviceName: "Samsung A54",
      adminEmail: ADMIN_EMAIL,
      passHash: initialPassHash,
      listToken: listToken1,
      passwordVersion: 1,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Password change via WriteBatch on Device A
  const newPassHash = hashAdminPassword(ADMIN_EMAIL, "superNewPass!99");
  const newBoxId = hashAuthBoxId(newPassHash);
  const listToken2 = randomHex64();
  const opId = randomHex64();
  const rotateNow = new Date(Date.now() - 1000);

  const rotateBatch = client.batch();
  rotateBatch.set(client.collection("admin_ops").doc(opId), {
    opId,
    sessionId: session1,
    action: "CHANGE_PASSWORD",
    oldPassHash: initialPassHash,
    newPassHash,
    newListToken: listToken2,
    createdAt: rotateNow,
  });
  rotateBatch.update(client.collection("admin_vault").doc("credentials"), {
    adminEmail: ADMIN_EMAIL,
    passwordHash: newPassHash,
    listToken: listToken2,
    authBoxId: newBoxId,
    passwordVersion: 2,
    lastOpId: opId,
    updatedAt: rotateNow,
  });
  rotateBatch.set(client.collection("admin_auth_boxes").doc(newBoxId), {
    authBoxId: newBoxId,
    adminEmail: ADMIN_EMAIL,
    listToken: listToken2,
    passwordVersion: 2,
    lastOpId: opId,
    createdAt: rotateNow,
  });
  rotateBatch.delete(client.collection("admin_auth_boxes").doc(initialBoxId));
  rotateBatch.update(client.collection("admin_sessions").doc(session1), {
    passHash: newPassHash,
    listToken: listToken2,
    passwordVersion: 2,
    updatedAt: rotateNow,
  });
  await assertSucceeds(rotateBatch.commit());

  // Old session2 (with old passHash & version 1) is IMMEDIATELY invalidated!
  await assertFails(client.collection("admin_sessions").doc(session2).get());
  await assertFails(
    client.collection("admin_ops").doc(randomHex64()).set({
      opId: randomHex64(),
      sessionId: session2,
      action: "CREATE_KEY",
      createdAt: rotateNow,
    })
  );

  // Stale listToken1 is IMMEDIATELY blocked from listing catalog after password rotation
  await assertFails(client.collection("admin_spaces").doc(listToken1).collection("keys").get());
  await assertFails(client.collection("admin_spaces").doc(listToken1).collection("blocked").get());
  await assertSucceeds(client.collection("admin_spaces").doc(listToken2).collection("keys").get());

  // New session1 stays valid
  await assertSucceeds(client.collection("admin_sessions").doc(session1).get());
});

test("Multi-user custom-day VIP key lifecycle via Password-Admin session", async () => {
  const client = deviceDb();
  const past = new Date(Date.now() - 2000);
  const passHash = hashAdminPassword(ADMIN_EMAIL, ["nobita", "@#$", "321"].join(""));
  const boxId = hashAuthBoxId(passHash);
  const listToken = randomHex64();
  const sessionId = randomHex64();

  // Bootstrap password session
  const b1 = client.batch();
  b1.set(client.collection("admin_vault").doc("credentials"), {
    adminEmail: ADMIN_EMAIL,
    passwordHash: passHash,
    listToken,
    authBoxId: boxId,
    passwordVersion: 1,
    updatedAt: past,
  });
  b1.set(client.collection("admin_auth_boxes").doc(boxId), {
    authBoxId: boxId,
    adminEmail: ADMIN_EMAIL,
    listToken,
    passwordVersion: 1,
    createdAt: past,
  });
  b1.set(client.collection("admin_sessions").doc(sessionId), {
    sessionId,
    deviceId: DEVICE_A,
    deviceName: "Admin Phone",
    adminEmail: ADMIN_EMAIL,
    passHash,
    listToken,
    passwordVersion: 1,
    createdAt: past,
    updatedAt: past,
  });
  await assertSucceeds(b1.commit());

  // Password-Admin creates custom 2-user, 7-day key + writes catalog pointer
  const createOpId = randomHex64();
  const b2 = client.batch();
  b2.set(client.collection("admin_ops").doc(createOpId), {
    opId: createOpId,
    sessionId,
    action: "CREATE_KEY",
    createdAt: past,
  });
  b2.set(client.collection("vip_keys").doc("MULTI-VIP-7D"), {
    active: true,
    deleted: false,
    durationDays: 7,
    durationHours: 168,
    maxUsers: 2,
    usedCount: 0,
    used: false,
    note: "Max 2 users for 7 days",
    lastOpId: createOpId,
    createdAt: past,
    updatedAt: past,
  });
  b2.set(client.collection("admin_spaces").doc(listToken).collection("keys").doc("MULTI-VIP-7D"), {
    keyId: "MULTI-VIP-7D",
    createdAt: past,
  });
  await assertSucceeds(b2.commit());

  // Device A claims slot 1/2 atomically
  const tA = client.batch();
  tA.set(client.collection("vip_keys").doc("MULTI-VIP-7D").collection("redemptions").doc(DEVICE_A), {
    deviceId: DEVICE_A,
    deviceName: "Redmi Note 12",
    uid: "",
    redeemedAt: past,
    updatedAt: past,
  });
  tA.update(client.collection("vip_keys").doc("MULTI-VIP-7D"), {
    usedCount: 1,
    used: false,
    usedByUid: "",
    usedByDeviceId: DEVICE_A,
    usedByDeviceName: "Redmi Note 12",
    usedByEmail: "",
    redeemedAt: past,
    updatedAt: past,
  });
  await assertSucceeds(tA.commit());

  // Device B claims slot 2/2 atomically -> used becomes true
  const tB = client.batch();
  tB.set(client.collection("vip_keys").doc("MULTI-VIP-7D").collection("redemptions").doc(DEVICE_B), {
    deviceId: DEVICE_B,
    deviceName: "Samsung Galaxy A54",
    uid: "",
    redeemedAt: past,
    updatedAt: past,
  });
  tB.update(client.collection("vip_keys").doc("MULTI-VIP-7D"), {
    usedCount: 2,
    used: true,
    usedByUid: "",
    usedByDeviceId: DEVICE_B,
    usedByDeviceName: "Samsung Galaxy A54",
    usedByEmail: "",
    redeemedAt: past,
    updatedAt: past,
  });
  await assertSucceeds(tB.commit());

  // Device C CANNOT claim slot 3/2 (maxUsers exceeded!)
  const tC = client.batch();
  tC.set(client.collection("vip_keys").doc("MULTI-VIP-7D").collection("redemptions").doc(DEVICE_C), {
    deviceId: DEVICE_C,
    deviceName: "Pixel 8",
    uid: "",
    redeemedAt: past,
    updatedAt: past,
  });
  tC.update(client.collection("vip_keys").doc("MULTI-VIP-7D"), {
    usedCount: 3,
    used: true,
    usedByUid: "",
    usedByDeviceId: DEVICE_C,
    usedByDeviceName: "Pixel 8",
    usedByEmail: "",
    redeemedAt: past,
    updatedAt: past,
  });
  await assertFails(tC.commit());

  // Password-Admin can list capability-scoped catalog
  await assertSucceeds(client.collection("admin_spaces").doc(listToken).collection("keys").get());
});

test("Free VIP Post (app_posts/vip_free) allows verified admin publish and public read; rejects javascript: URL or public write", async () => {
  const client = deviceDb();
  const past = new Date(Date.now() - 1000);

  // Public cannot write post
  await assertFails(
    client.collection("app_posts").doc("vip_free").set({
      enabled: true,
      title: "vip key free",
      content: "FREE-KEY",
      linkUrl: "https://t.me/example",
      updatedAt: past,
    })
  );

  // Invalid javascript: linkUrl rejected even for admin
  await assertFails(
    adminDb().collection("app_posts").doc("vip_free").set({
      enabled: true,
      title: "vip key free",
      content: "FREE-KEY",
      linkUrl: "javascript:alert(1)",
      updatedAt: past,
    })
  );

  // Google Admin publishes valid post + link
  await assertSucceeds(
    adminDb().collection("app_posts").doc("vip_free").set({
      enabled: true,
      title: "vip key free",
      content: "Use key: FREE-7D-PRO",
      linkUrl: "https://example.com/get-key",
      updatedAt: past,
    })
  );

  // Public can read post by doc ID
  await assertSucceeds(client.collection("app_posts").doc("vip_free").get());
  await assertFails(client.collection("app_posts").get());
});

test("Device presence enforces valid ID, bounded list, and atomic live counter", async () => {
  const past = new Date(Date.now() - 1500);
  const client = deviceDb();

  const batch = client.batch();
  batch.set(client.collection("device_presence").doc(DEVICE_A), {
    deviceId: DEVICE_A,
    deviceName: "Xiaomi Redmi Note 12 (Android 13)",
    vipActive: false,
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

  await assertSucceeds(client.collection("device_presence").limit(100).get());
  await assertFails(client.collection("device_presence").get());
  await assertSucceeds(adminDb().collection("device_presence").get());
});

test("Global app_config enforces safe forceUpdateUrl, terminalInputLocked, and rejects public write", async () => {
  const client = deviceDb();
  const past = new Date(Date.now() - 1000);

  await assertFails(
    client.collection("app_config").doc("global").set({
      maintenanceMode: false,
      vipOnlyLaunch: false,
      terminalInputLocked: true,
      announcement: "Hacked",
      forceUpdateUrl: "https://evil.example",
      updatedAt: past,
    })
  );

  await assertFails(
    adminDb().collection("app_config").doc("global").set({
      maintenanceMode: false,
      vipOnlyLaunch: false,
      terminalInputLocked: false,
      announcement: "",
      forceUpdateUrl: "javascript:alert(1)",
      updatedAt: past,
    })
  );

  await assertSucceeds(
    adminDb().collection("app_config").doc("global").set({
      maintenanceMode: false,
      maintenanceMessage: "Scheduled upgrade at midnight",
      vipOnlyLaunch: true,
      terminalInputLocked: true,
      blockNewRedemptions: false,
      allowDismissUpdate: false,
      forceUpdateTitle: "Mandatory Core Update",
      announcement: "Server VIP Lock Enabled",
      bannerAccent: "CYAN",
      forceUpdateUrl: "https://t.me/ariyan_glory_pro",
      supportUrl: "https://t.me/ariyan_support",
      channelUrl: "https://t.me/ariyan_channel",
      appTitleOverride: "ARIYAN STUDIO PRO",
      appSubtitleOverride: "VIP CLOUD ENGINE",
      terminalFontSizeSp: 11,
      maxTerminalLines: 1000,
      terminalLineSpacing: "RELAXED",
      showLineNumbers: true,
      terminalWordWrap: true,
      showCopyLogBtn: true,
      confirmDeleteAccount: true,
      lightingMode: "TURBO",
      vipWingsEnabled: true,
      vipWelcomeNote: "Welcome to Royal VIP Lounge",
      macro1Label: "Auto Start",
      macro1Command: "1",
      macro2Label: "Status",
      macro2Command: "2",
      showLiveCounter: true,
      allowFloatingWindow: true,
      showQuickMacros: true,
      showDeleteAccountBtn: false,
      autoScrollTerminal: true,
      autoClearOnRestart: true,
      compactHeaderMode: false,
      updatedAt: past,
    })
  );

  // Hourly key creation (e.g., 3 hours) & invalid 0-hour key rejection
  await assertSucceeds(
    adminDb().collection("vip_keys").doc("HOURLY-3H-VIP").set({
      active: true,
      deleted: false,
      durationDays: 1,
      durationHours: 3,
      maxUsers: 5,
      usedCount: 0,
      used: false,
      note: "3-hour trial pass",
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(
    adminDb().collection("vip_keys").doc("BAD-0H-VIP").set({
      active: true,
      deleted: false,
      durationDays: 1,
      durationHours: 0,
      maxUsers: 1,
      usedCount: 0,
      used: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Invalid customization bounds must fail
  await assertFails(
    adminDb().collection("app_config").doc("global").set({
      lightingMode: "ULTRA_MEGA_INVALID",
      terminalFontSizeSp: 99,
      updatedAt: past,
    })
  );

  await assertSucceeds(client.collection("app_config").doc("global").get());
});

test("Brute-force lockout: 5 failed attempts lock device and block admin_sessions creation until Admin unlocks", async () => {
  const client = deviceDb();
  const past = new Date(Date.now() - 2000);
  const lockoutRef = client.collection("admin_lockouts").doc(DEVICE_A);

  // Cannot create forged lockout with failedAttempts != 1 or locked == true
  await assertFails(
    lockoutRef.set({
      deviceId: DEVICE_A,
      deviceName: "Attacker Phone",
      failedAttempts: 5,
      locked: true,
      reason: "Forged",
      lastAttemptAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Attempt 1 (valid create)
  await assertSucceeds(
    lockoutRef.set({
      deviceId: DEVICE_A,
      deviceName: "Attacker Phone",
      failedAttempts: 1,
      locked: false,
      reason: "Wrong admin password",
      lastAttemptAt: past,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Attempts 2..4 increment cleanly
  for (let count = 2; count <= 4; count++) {
    await assertSucceeds(
      lockoutRef.update({
        deviceName: "Attacker Phone",
        failedAttempts: count,
        locked: false,
        reason: "Wrong admin password",
        lastAttemptAt: new Date(Date.now() - 500),
        updatedAt: new Date(Date.now() - 500),
      })
    );
  }

  // Attempt 5 must set locked: true (setting locked: false at attempt 5 is rejected)
  await assertFails(
    lockoutRef.update({
      deviceName: "Attacker Phone",
      failedAttempts: 5,
      locked: false,
      reason: "Try bypass lock",
      lastAttemptAt: new Date(Date.now() - 300),
      updatedAt: new Date(Date.now() - 300),
    })
  );

  await assertSucceeds(
    lockoutRef.update({
      deviceName: "Attacker Phone",
      failedAttempts: 5,
      locked: true,
      reason: "Blocked after 5 failed Admin login attempts",
      lastAttemptAt: new Date(Date.now() - 300),
      lockedAt: new Date(Date.now() - 300),
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Non-admin attacker CANNOT self-unlock or reset counter!
  await assertFails(
    lockoutRef.update({
      deviceName: "Attacker Phone",
      failedAttempts: 0,
      locked: false,
      reason: "Self unlock",
      lastAttemptAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Locked device CANNOT create an admin_sessions doc even with the REAL password hash!
  const realHash = hashAdminPassword(ADMIN_EMAIL, ["nobita", "@#$", "321"].join(""));
  const blockedSessionId = randomHex64();
  await assertFails(
    client.collection("admin_sessions").doc(blockedSessionId).set({
      sessionId: blockedSessionId,
      deviceId: DEVICE_A,
      deviceName: "Attacker Phone",
      adminEmail: ADMIN_EMAIL,
      passHash: realHash,
      listToken: randomHex64(),
      passwordVersion: 1,
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Real Admin unlocks the device -> login succeeds again
  await assertSucceeds(
    adminDb().collection("admin_lockouts").doc(DEVICE_A).update({
      deviceName: "Attacker Phone",
      failedAttempts: 0,
      locked: false,
      reason: "Unlocked by Admin",
      lastAttemptAt: new Date(Date.now() - 50),
      updatedAt: new Date(Date.now() - 50),
    })
  );

  await assertSucceeds(
    client.collection("admin_sessions").doc(blockedSessionId).set({
      sessionId: blockedSessionId,
      deviceId: DEVICE_A,
      deviceName: "Attacker Phone",
      adminEmail: ADMIN_EMAIL,
      passHash: realHash,
      listToken: randomHex64(),
      passwordVersion: 1,
      createdAt: new Date(Date.now() - 20),
      updatedAt: new Date(Date.now() - 20),
    })
  );
});


