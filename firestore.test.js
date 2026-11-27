const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_focuss_1";
const BOB_UID = "bob_focuss_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated users cannot read or write any Focuss collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("blocked_apps").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("schedules").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("blocked_apps").doc("com_game").set({
      userId: ALICE_UID,
      packageName: "com.game",
      appName: "Game",
      category: "GAMES",
      blocked: true,
      dailyLimitMinutes: 0,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, update, list, and delete blocked_apps; ghost fields and cross-user access fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const appRef = aliceDb.collection("users").doc(ALICE_UID).collection("blocked_apps").doc("com_social_app");
  await assertSucceeds(
    appRef.set({
      userId: ALICE_UID,
      packageName: "com.social.app",
      appName: "Social Feed",
      category: "SOCIAL",
      blocked: true,
      dailyLimitMinutes: 30,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Partial update allowed fields
  await assertSucceeds(
    appRef.update({
      blocked: false,
      dailyLimitMinutes: 15,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // List own subcollection
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("blocked_apps").get());

  // Reject ghost `id` field on create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked_apps").doc("com_ghost").set({
      id: "com_ghost",
      userId: ALICE_UID,
      packageName: "com.ghost",
      appName: "Ghost",
      category: "GAMES",
      blocked: true,
      dailyLimitMinutes: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("blocked_apps").doc("com_future").set({
      userId: ALICE_UID,
      packageName: "com.future",
      appName: "Future",
      category: "GAMES",
      blocked: true,
      dailyLimitMinutes: 0,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: now,
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("blocked_apps").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("blocked_apps").doc("com_social_app").update({ blocked: false }));

  await assertSucceeds(appRef.delete());
});

test("Owner can manage schedules and sessions with terminal state locking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const schedRef = aliceDb.collection("users").doc(ALICE_UID).collection("schedules").doc("sched_1");
  await assertSucceeds(
    schedRef.set({
      userId: ALICE_UID,
      title: "Morning Deep Work",
      startHour: 9,
      startMinute: 0,
      endHour: 12,
      endMinute: 0,
      daysOfWeek: [1, 2, 3, 4, 5],
      strictMode: true,
      enabled: true,
      targetCategories: ["GAMES", "SOCIAL"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    schedRef.update({
      enabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const sessionRef = aliceDb.collection("users").doc(ALICE_UID).collection("sessions").doc("sess_1");
  await assertSucceeds(
    sessionRef.set({
      userId: ALICE_UID,
      label: "Deep Sprint",
      plannedMinutes: 25,
      actualMinutes: 0,
      strictMode: true,
      status: "ACTIVE",
      blockedAppsCount: 3,
      interventionsCount: 0,
      startedAtMs: Date.now() - 10000,
      endedAtMs: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Complete session
  await assertSucceeds(
    sessionRef.update({
      status: "COMPLETED",
      actualMinutes: 25,
      interventionsCount: 2,
      endedAtMs: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Terminal state lock: cannot update after COMPLETED
  await assertFails(
    sessionRef.update({
      status: "ACTIVE",
      actualMinutes: 0,
      interventionsCount: 0,
      endedAtMs: 0,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Owner can write and update preferences", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const prefRef = aliceDb.collection("users").doc(ALICE_UID).collection("preferences").doc("main");

  await assertSucceeds(
    prefRef.set({
      userId: ALICE_UID,
      defaultDurationMinutes: 25,
      defaultStrictMode: true,
      cooldownSeconds: 15,
      dailyScreenGoalMinutes: 120,
      shieldMessage: "Stay locked in on your priority.",
      voiceBriefingEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    prefRef.update({
      defaultDurationMinutes: 45,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});
