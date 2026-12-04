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

function buildValidAdultProfile(uid, nowMinusMs = 2000) {
  const ts = new Date(Date.now() - nowMinusMs);
  return {
    userId: uid,
    displayName: "Nourhan",
    birthYear: 1998,
    birthMonth: 6,
    birthDay: 15,
    underEighteen: false,
    guardianPermissionGranted: false,
    onboardingCompleted: true,
    hideNutritionDetails: false,
    languageCode: "en",
    helpGoals: ["FIND_PLAN_MEALS", "DISCOVER_NEARBY"],
    diningFrequency: "ONE_TO_TWO",
    hardestPart: "MATCHING_PLAN",
    orderingHabit: "NUTRITION_AND_INGREDIENTS",
    planSource: "EXPLORING",
    eatingStyles: ["MEDITERRANEAN"],
    lovedCategories: ["PROTEINS", "MAIN_DISHES", "BREAKFAST"],
    lovedFoods: ["shawarma", "koshary", "grilled_chicken"],
    avoidedFoods: ["PEANUTS"],
    preferredNeighborhood: "Zamalek, Cairo",
    targetCalories: 2100,
    targetProteinG: 130,
    targetCarbsG: 230,
    targetFatG: 65,
    planLabel: "ESTIMATED",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user cannot read or write profiles or favorites", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(buildValidAdultProfile(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("favorites").get()
  );
});

test("Authenticated adult owner can create, read, partially update, and delete profile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const payload = buildValidAdultProfile(ALICE_UID, 10000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(payload));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  // Partial update preserving createdAt and userId
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      languageCode: "ar",
      hideNutritionDetails: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      languageCode: "en",
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).delete());
});

test("Under-18 user cannot store ESTIMATED planLabel, but can store NONE or USER_ENTERED", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 5000);

  // Reject underEighteen + ESTIMATED
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      birthYear: 2012,
      underEighteen: true,
      guardianPermissionGranted: true,
      onboardingCompleted: true,
      hideNutritionDetails: false,
      languageCode: "en",
      planLabel: "ESTIMATED",
      targetCalories: 1800,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Allow underEighteen + USER_ENTERED (from qualified professional)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      birthYear: 2012,
      underEighteen: true,
      guardianPermissionGranted: true,
      onboardingCompleted: true,
      hideNutritionDetails: false,
      languageCode: "en",
      planLabel: "USER_ENTERED",
      targetCalories: 2000,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Cross-user isolation blocks reading or mutating another user's profile and favorites", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).set(buildValidAdultProfile(BOB_UID, 10000));
    await db.collection("users").doc(BOB_UID).collection("favorites").doc("zooba_zamalek").set({
      restaurantId: "zooba_zamalek",
      restaurantNameEn: "Zooba",
      restaurantNameAr: "زوبا",
      cuisineEn: "Modern Egyptian",
      cuisineAr: "مصري حديث",
      neighborhoodEn: "Zamalek",
      neighborhoodAr: "الزمالك",
      demoData: true,
      createdAt: new Date(Date.now() - 10000),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).update({
    displayName: "Hijacked",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("favorites").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("favorites").doc("zooba_zamalek").delete());
});

test("Owner can create, list, and delete favorite restaurants matching Kotlin subcollection query", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("zooba_zamalek").set({
      restaurantId: "zooba_zamalek",
      restaurantNameEn: "Zooba",
      restaurantNameAr: "زوبا",
      cuisineEn: "Modern Egyptian",
      cuisineAr: "مصري حديث",
      neighborhoodEn: "Zamalek",
      neighborhoodAr: "الزمالك",
      demoData: true,
      createdAt: ts,
    })
  );

  // Reject mismatched restaurantId vs doc ID
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("other_id").set({
      restaurantId: "zooba_zamalek",
      restaurantNameEn: "Zooba",
      restaurantNameAr: "زوبا",
      cuisineEn: "Modern Egyptian",
      cuisineAr: "مصري حديث",
      neighborhoodEn: "Zamalek",
      neighborhoodAr: "الزمالك",
      demoData: true,
      createdAt: ts,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("favorites").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("favorites").doc("zooba_zamalek").delete()
  );
});

test("Owner can manage savedMeals and update usefulMealIds/dislikedMealIds while others are blocked", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = new Date(Date.now() - 2000);

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(buildValidAdultProfile(ALICE_UID, 10000)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      usefulMealIds: ["zooba_ful_olive"],
      dislikedMealIds: ["mcdonalds_fries"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("savedMeals").doc("zooba_zamalek__zooba_ful_olive").set({
      mealKey: "zooba_zamalek__zooba_ful_olive",
      mealId: "zooba_ful_olive",
      restaurantId: "zooba_zamalek",
      mealNameEn: "Baladi Ful with Olive Oil & Lemon",
      mealNameAr: "فول بلدي بزيت الزيتون والليمون",
      restaurantNameEn: "Zooba Zamalek",
      restaurantNameAr: "زوبا الزمالك",
      category: "BREAKFAST",
      priceEgp: 95,
      caloriesKcal: 430,
      demoData: true,
      createdAt: ts,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("savedMeals").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("savedMeals").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("savedMeals").doc("zooba_zamalek__zooba_ful_olive").delete()
  );
});
