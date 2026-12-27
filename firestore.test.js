const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_journal_user";
const BOB_UID = "bob_journal_user";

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

test("Unauthenticated access is denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("entries").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("notes").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("folders").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("attachments").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("backups").get());
});

test("Owner can create, update, list, and delete journal entries with valid schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const entryRef = aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1");

  await assertSucceeds(
    entryRef.set({
      userId: ALICE_UID,
      dateKey: "2026-12-26",
      title: "Morning Pages",
      contentHtml: "<p>Calm start to the day.</p>",
      plainTextPreview: "Calm start to the day.",
      wordCount: 5,
      fontFamily: "SERIF",
      fontSizeSp: 16,
      textAlign: "START",
      attachmentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").get()
  );

  await assertSucceeds(
    entryRef.update({
      title: "Quiet Morning",
      contentHtml: "<p><b>Calm</b> start to the day.</p>",
      plainTextPreview: "Calm start to the day.",
      wordCount: 5,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    entryRef.update({
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject extra ghost field / @DocumentId id field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_bad").set({
      id: "entry_bad",
      userId: ALICE_UID,
      dateKey: "2026-12-26",
      title: "Bad",
      contentHtml: "",
      plainTextPreview: "",
      wordCount: 0,
      fontFamily: "SERIF",
      fontSizeSp: 16,
      textAlign: "START",
      attachmentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Cross-user read/write denied
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("entries").doc("entry_1").update({
      title: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Default folder cannot be deleted, custom folder can", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const folders = aliceDb.collection("users").doc(ALICE_UID).collection("folders");

  await assertSucceeds(
    folders.doc("default_notes").set({
      userId: ALICE_UID,
      name: "Notes",
      defaultFolder: true,
      sortOrder: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(folders.doc("default_notes").delete());

  await assertSucceeds(
    folders.doc("ideas_1").set({
      userId: ALICE_UID,
      name: "Ideas",
      defaultFolder: false,
      sortOrder: 1,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(folders.doc("ideas_1").delete());
});

test("Notes CRUD and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);
  const noteRef = aliceDb.collection("users").doc(ALICE_UID).collection("notes").doc("note_1");

  await assertSucceeds(
    noteRef.set({
      userId: ALICE_UID,
      folderId: "default_notes",
      title: "Reading List",
      contentHtml: "<ul><li>Meditations</li></ul>",
      plainTextPreview: "Meditations",
      wordCount: 1,
      pinned: true,
      fontFamily: "SANS",
      fontSizeSp: 16,
      textAlign: "START",
      attachmentCount: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(noteRef.update({ pinned: false, updatedAt: new Date(Date.now() - 500) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("notes").get());
  await assertSucceeds(noteRef.delete());
});
