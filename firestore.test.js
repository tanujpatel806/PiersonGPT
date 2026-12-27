const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";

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

test("Unauthenticated users cannot read or write profiles, chats, creations, or ledger", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      planId: "FREE",
      countryCode: "IN",
      creditsBalance: 25,
      totalCreditsUsed: 0,
      createdAt: past,
      updatedAt: past,
    })
  );
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("creations").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("creditLedger").get());
});

test("User profile lifecycle: valid signup, credit spending, plan upgrade, Discord linking, and negative guards", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  // Valid FREE signup with 25 starter credits (no @DocumentId 'id' field)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Pierson",
      email: "alice@example.com",
      planId: "FREE",
      countryCode: "IN",
      creditsBalance: 25,
      totalCreditsUsed: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject cross-user read and write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      displayName: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 1: Spend 5 credits (PDF)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      creditsBalance: 20,
      totalCreditsUsed: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid credit spend delta (e.g. +1000 self-mint via spend action)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      creditsBalance: 1020,
      totalCreditsUsed: 5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: Upgrade to PiersonGPT Pro (+800 credits)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      planId: "PRO",
      creditsBalance: 820,
      countryCode: "IN",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 3: Link Discord account
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      discordId: "998877665544332211",
      discordUsername: "alice_dev",
      discordAvatarUrl: "https://cdn.discordapp.com/avatars/1/abc.png",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject Ghost Field (Shadow Update Test)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future timestamp tampering
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      countryCode: "US",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice New",
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Chats, messages, creations, and immutable credit ledger enforce owner isolation and schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);

  // Create chat session
  const chatRef = aliceDb.collection("users").doc(ALICE_UID).collection("chats").doc("chat_001");
  await assertSucceeds(
    chatRef.set({
      title: "Kotlin Coroutines Help",
      lastMessagePreview: "Explain structured concurrency",
      messageCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Update chat session preview
  await assertSucceeds(
    chatRef.update({
      lastMessagePreview: "Structured concurrency scopes coroutines...",
      messageCount: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Create search-grounded message under existing chat
  await assertSucceeds(
    chatRef.collection("messages").doc("msg_001").set({
      role: "model",
      text: "Structured concurrency guarantees child jobs finish before parents.",
      citations: ["Kotlin Docs||https://kotlinlang.org/docs/coroutines-basics.html"],
      searchGrounded: true,
      creditsCharged: 1,
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Orphaned message (missing parent chat) must fail
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chats")
      .doc("nonexistent_chat")
      .collection("messages")
      .doc("msg_orphan")
      .set({
        role: "user",
        text: "Orphan message",
        creditsCharged: 1,
        createdAt: now,
      })
  );

  // Studio creation metadata (IMAGE = 2 credits)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("creations").doc("cr_img_1").set({
      type: "IMAGE",
      title: "Neon Skyline",
      prompt: "Futuristic obsidian neon city skyline",
      localFilePath: "/data/user/0/com.aistudio.piersongpt.kxrvqp/files/creations/img_1.png",
      engineLabel: "Pollinations Flux",
      creditsUsed: 2,
      createdAt: now,
    })
  );

  // Credit ledger entry is append-only (create allowed, update/delete denied)
  const ledgerRef = aliceDb.collection("users").doc(ALICE_UID).collection("creditLedger").doc("led_1");
  await assertSucceeds(
    ledgerRef.set({
      actionType: "IMAGE",
      description: "Generated image: Neon Skyline",
      delta: -2,
      balanceAfter: 23,
      createdAt: now,
    })
  );
  await assertFails(ledgerRef.update({ delta: 999 }));
  await assertFails(ledgerRef.delete());

  // Owner list queries succeed; cross-user list queries fail
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("creations").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("creditLedger").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("chats").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("creations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("creditLedger").get());
});
