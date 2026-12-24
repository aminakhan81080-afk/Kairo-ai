const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_omni_123";
const BOB_UID = "bob_omni_456";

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

test("Unauthenticated users are denied all Omni collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("memories").get());
  await assertFails(
    unauth.collection("users").doc(ALICE_UID).collection("soul").doc("active").set({
      assistantName: "Omni",
      tone: "WARM",
      language: "HINGLISH",
      systemPrompt: "Be helpful",
      voiceEnabled: true,
      updatedAt: now,
    })
  );
  await assertFails(unauth.collection("users").doc(ALICE_UID).collection("threats").get());
});

test("Owner can CRUD Soul profile and invalid payloads fail", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const soulRef = alice.collection("users").doc(ALICE_UID).collection("soul").doc("active");

  await assertSucceeds(
    soulRef.set({
      assistantName: "Omni",
      tone: "TACTICAL",
      language: "HINGLISH",
      systemPrompt: "Always stay concise and sharp.",
      voiceEnabled: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(soulRef.get());
  await assertSucceeds(
    soulRef.update({
      tone: "WARM",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    soulRef.update({
      tone: "CARING",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user denied
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("soul").doc("active").get());
  // Shadow ghost field denied
  await assertFails(
    soulRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Invalid tone enum denied
  await assertFails(
    soulRef.update({
      tone: "HACKER",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Wrong doc ID denied
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("soul").doc("other").set({
      assistantName: "Omni",
      tone: "WARM",
      language: "HINGLISH",
      systemPrompt: "Test",
      voiceEnabled: true,
      updatedAt: now,
    })
  );
});

test("Owner can CRUD Remember memories with immutable createdAt and strict bounds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const memCol = alice.collection("users").doc(ALICE_UID).collection("memories");

  // List empty collection works
  await assertSucceeds(memCol.get());

  await assertSucceeds(
    memCol.doc("mem_1").set({
      title: "Creator Goal",
      content: "Upload 3 scam awareness YouTube Shorts every week.",
      category: "GOAL",
      pinned: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update preserving createdAt
  await assertSucceeds(
    memCol.doc("mem_1").update({
      pinned: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Mutating createdAt denied
  await assertFails(
    memCol.doc("mem_1").update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Including @DocumentId `id` field denied
  await assertFails(
    memCol.doc("mem_2").set({
      id: "mem_2",
      title: "Bad ID",
      content: "Should fail",
      category: "FACT",
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Future timestamp denied
  await assertFails(
    memCol.doc("mem_3").set({
      title: "Future",
      content: "Tampered clock",
      category: "FACT",
      pinned: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user access denied
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").delete());

  await assertSucceeds(memCol.doc("mem_1").delete());
});

test("Owner can manage Campaigns, Guardian config, and immutable Threat scans", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  const campRef = alice.collection("users").doc(ALICE_UID).collection("campaigns").doc("camp_1");
  await assertSucceeds(
    campRef.set({
      topic: "Delivery SMS Scam Alert",
      title: "Don't Scan That Delivery Text!",
      hook: "Wait before tapping that fake parcel link!",
      description: "Protect your bank account from fake courier texts.",
      tags: ["delivery scam", "cyber safety"],
      hashtags: ["#Shorts", "#ScamAlert"],
      scriptOutline: ["Show fake SMS", "Reveal red flag", "Call official app"],
      commentReply: "Great catch! Always verify inside the official courier app.",
      createdAt: created,
      updatedAt: created,
    })
  );

  const guardRef = alice.collection("users").doc(ALICE_UID).collection("guardian").doc("config");
  await assertSucceeds(
    guardRef.set({
      triggerPhrase: "Help omni",
      contactName: "Sumit",
      contactPhone: "+919999900000",
      autoSpeakAlert: true,
      updatedAt: created,
    })
  );

  const threatRef = alice.collection("users").doc(ALICE_UID).collection("threats").doc("scan_1");
  await assertSucceeds(
    threatRef.set({
      inputSummary: "Your parcel is stuck, click bit.ly/xyz",
      riskLevel: "HIGH",
      threatScore: 86,
      category: "Phishing SMS",
      verdict: "Suspicious shortened link posing as delivery notice.",
      redFlags: ["Urgency pressure", "Shortened URL"],
      safeSteps: ["Do not tap the link", "Check official courier app"],
      createdAt: created,
    })
  );

  // Threat logs are immutable (no update allowed)
  await assertFails(
    threatRef.update({
      threatScore: 0,
    })
  );

  // Invalid threat score (>100) denied
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("threats").doc("scan_2").set({
      inputSummary: "Bad score",
      riskLevel: "SAFE",
      threatScore: 150,
      category: "Test",
      verdict: "Bad",
      redFlags: [],
      safeSteps: [],
      createdAt: created,
    })
  );
});
