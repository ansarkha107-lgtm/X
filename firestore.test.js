const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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

test("Unauthenticated user cannot read or write conversations or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").set({
      userId: ALICE_UID,
      title: "Hack",
      modelId: "gpt-4.1",
      provider: "OPENAI",
      lastMessagePreview: "Hi",
      messageCount: 0,
      webSearchEnabled: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Authenticated owner can create, list, update, and delete conversations and messages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Quantum Computing",
      modelId: "gpt-4.1",
      provider: "OPENAI",
      lastMessagePreview: "",
      messageCount: 0,
      webSearchEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // List subcollection (even when messages is empty)
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertSucceeds(convRef.collection("messages").get());

  // Create message under existing conversation
  await assertSucceeds(
    convRef.collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "USER",
      content: "Explain quantum entanglement simply",
      provider: "USER",
      modelId: "gpt-4.1",
      citations: [],
      voiceInput: true,
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Partial update on conversation preserving createdAt
  await assertSucceeds(
    convRef.update({
      lastMessagePreview: "Explain quantum entanglement simply",
      messageCount: 1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Assistant message with citations
  await assertSucceeds(
    convRef.collection("messages").doc("msg_2").set({
      userId: ALICE_UID,
      conversationId: "conv_1",
      role: "ASSISTANT",
      content: "Quantum entanglement links particles across distance.",
      provider: "OPENAI",
      modelId: "gpt-4.1",
      citations: ["https://example.com/quantum"],
      voiceInput: false,
      createdAt: new Date(Date.now() - 200),
    })
  );
});

test("Rejects cross-user reads/writes, ghost fields, @DocumentId id fields, and immutable mutations", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const convRef = aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1");
  await assertSucceeds(
    convRef.set({
      userId: ALICE_UID,
      title: "Private Chat",
      modelId: "gemini-4-hydrogen",
      provider: "GEMINI",
      lastMessagePreview: "",
      messageCount: 0,
      webSearchEnabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob cannot read, list, update, or delete Alice's conversation or messages
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").update({ title: "Hijacked" }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_1").delete());

  // Reject ghost field / @DocumentId `id` field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_2").set({
      id: "conv_2",
      userId: ALICE_UID,
      title: "Bad Doc",
      modelId: "gpt-4.1",
      provider: "OPENAI",
      lastMessagePreview: "",
      messageCount: 0,
      webSearchEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    convRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject orphaned message without parent conversation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("missing_conv").collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      conversationId: "missing_conv",
      role: "USER",
      content: "Orphan",
      provider: "USER",
      modelId: "gpt-4.1",
      citations: [],
      voiceInput: false,
      createdAt: now,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("conversations").doc("conv_3").set({
      userId: ALICE_UID,
      title: "Future Chat",
      modelId: "gpt-4.1",
      provider: "OPENAI",
      lastMessagePreview: "",
      messageCount: 0,
      webSearchEnabled: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});
