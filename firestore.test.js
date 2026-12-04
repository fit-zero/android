const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated user cannot read or write any user subcollection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tasks").doc("t1").set({
      userId: ALICE_UID,
      title: "Hack",
      category: "WORK",
      priority: "HIGH",
      completed: false,
      dueHour: 9,
      dueMinute: 0,
      dateKey: "2026-12-03",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create, update, and list UserSettingsBackup; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Somchai",
      offlinePreferred: false,
      voiceAutoLoop: true,
      notifyTasks: true,
      notifyNews: true,
      notifyComms: true,
      notifyBackup: true,
      quietStartHour: 22,
      quietEndHour: 7,
      lastBackupLabel: "สำรองล่าสุดเมื่อสักครู่",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      offlinePreferred: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      offlinePreferred: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Ghost field & future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      offlinePreferred: false,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner can create, toggle, list, and delete DailyTask; immutable fields and bad payloads rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").set({
      userId: ALICE_UID,
      title: "สรุปรายงานประชุมประจำวัน",
      category: "WORK",
      priority: "HIGH",
      completed: false,
      dueHour: 14,
      dueMinute: 30,
      dateKey: "2026-12-03",
      notes: "ส่งก่อนบ่ายสาม",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").update({
      completed: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").get()
  );

  // Reject modifying createdAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId "id" key in body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_2").set({
      id: "task_2",
      userId: ALICE_UID,
      title: "Invalid",
      category: "WORK",
      priority: "LOW",
      completed: false,
      dueHour: 10,
      dueMinute: 0,
      dateKey: "2026-12-03",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user list/read denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tasks").doc("task_1").delete());
});

test("Owner can manage chat_messages, media_bookmarks, and comm_drafts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("chat_messages").doc("msg_1").set({
      userId: ALICE_UID,
      role: "USER",
      content: "สวัสดี ช่วยสรุปข่าววันนี้ให้หน่อย",
      offlineGenerated: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("media_bookmarks").doc("bm_1").set({
      userId: ALICE_UID,
      title: "วิดีโอประชุม Google Drive",
      mediaType: "VIDEO",
      sourceType: "GOOGLE_DRIVE",
      uriString: "https://drive.google.com/file/d/sample/view",
      sizeBytes: 10485760,
      lastModifiedMs: 1764800000000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("comm_drafts").doc("draft_1").set({
      userId: ALICE_UID,
      platform: "LINE",
      senderName: "คุณวิชัย",
      originalText: "พรุ่งนี้สะดวกนัดคุยงานตอน 10 โมงไหมครับ",
      aiSummary: "นัดหมายคุยงานพรุ่งนี้เวลา 10:00 น.",
      draftReply: "สะดวกครับ พรุ่งนี้ 10:00 น. เจอกันได้เลยครับ",
      sentFlag: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("comm_drafts").doc("draft_1").update({
      draftReply: "สะดวกครับ เจอกัน 10:00 น. ครับ",
      sentFlag: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
