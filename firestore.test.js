const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_123";
const BOB_UID = "bob_user_456";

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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection(`users/${ALICE_UID}/brainDumps`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/fridgeRecipes`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/studyDecks`).get());

  await assertFails(
    unauthDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").set({
      userId: ALICE_UID,
      title: "Morning thoughts",
      transcript: "Need to buy milk and finish report",
      todos: [{ id: "t1", text: "Buy milk", done: false }],
      reminders: [{ title: "Finish report", whenText: "Today 4pm", notes: "" }],
      journalBullets: ["Felt busy", "Prioritized work", "Need rest"],
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can create, list, partial-update, and delete BrainDump; cross-user and ghost fields rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  const validDump = {
    userId: ALICE_UID,
    title: "Tuesday Sprint",
    transcript: "Call mom, submit tax form, gym at 6",
    todos: [{ id: "todo_1", text: "Call mom", done: false }],
    reminders: [{ title: "Gym", whenText: "6:00 PM", notes: "Leg day" }],
    journalBullets: ["Busy morning", "Staying on track", "Looking forward to workout"],
    createdAt: past,
    updatedAt: past,
  };

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").set(validDump)
  );
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/brainDumps`).get());

  // Partial todo toggle update
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").update({
      todos: [{ id: "todo_1", text: "Call mom", done: true }],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt tamper
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject extra @DocumentId 'id' or ghost field
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_2").set({
      ...validDump,
      id: "dump_2",
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_3").set({
      ...validDump,
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Cross-user isolation
  await assertFails(bobDb.collection(`users/${ALICE_UID}/brainDumps`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").delete());

  // Owner delete succeeds
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/brainDumps`).doc("dump_1").delete());
});

test("Owner can create, favorite-update, and list FridgeRecipeSet; cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/fridgeRecipes`).doc("rec_1").set({
      userId: ALICE_UID,
      detectedIngredients: ["eggs", "spinach", "cheddar"],
      recipes: [
        {
          title: "Spinach Cheddar Omelette",
          cookTimeMinutes: 12,
          difficulty: "Easy",
          ingredientsUsed: ["eggs", "spinach", "cheddar"],
          missingSwaps: ["No butter? Use olive oil"],
          steps: ["Whisk eggs", "Saute spinach", "Fold with cheese"],
        },
      ],
      favorite: false,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/fridgeRecipes`).get());
  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/fridgeRecipes`).doc("rec_1").update({
      favorite: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Disallow modifying recipes via partial update
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/fridgeRecipes`).doc("rec_1").update({
      detectedIngredients: ["hacked"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/fridgeRecipes`).get());
});

test("Owner can create and update StudyDeck quiz score; invalid score or cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/studyDecks`).doc("deck_1").set({
      userId: ALICE_UID,
      title: "Cell Biology",
      sourceSummary: "Mitochondria and ATP synthesis",
      flashcards: [{ front: "Powerhouse of the cell?", back: "Mitochondria" }],
      quizQuestions: [
        {
          question: "Which molecule is primary energy currency?",
          options: ["ATP", "DNA", "RNA", "NAD"],
          correctIndex: 0,
          explanation: "ATP stores chemical energy in phosphate bonds.",
        },
      ],
      bestScore: 0,
      attempts: 0,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection(`users/${ALICE_UID}/studyDecks`).doc("deck_1").update({
      bestScore: 5,
      attempts: 1,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Score out of bounds (>10) rejected
  await assertFails(
    aliceDb.collection(`users/${ALICE_UID}/studyDecks`).doc("deck_1").update({
      bestScore: 99,
      attempts: 2,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/studyDecks`).get());
});
