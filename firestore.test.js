const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_agency_1";
const BOB_UID = "bob_agency_2";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write agency collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("pilgrims").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("receipts").get());
});

test("Owner can create and list pilgrims, cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("pilgrims").doc("p_001").set({
      fullName: "أحمد محمد علي",
      passportNumber: "Y1234567",
      passportExpiryDate: "2029-05-01",
      birthDate: "1990-01-15",
      gender: "MALE",
      phone: "777123456",
      travelMode: "AIR",
      hasPassport: true,
      hasPhotos: true,
      hasFeesPaid: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("pilgrims").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("pilgrims").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("pilgrims").doc("p_001").get());
});

test("Receipts enforce immutable amount and exchange rate and disallow deletion", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("receipts").doc("rcpt_1001").set({
      receiptNumber: "RC-1001",
      accountScope: "HAJJ",
      payerType: "CUSTOMER",
      payerId: "cust_1",
      payerName: "خالد سعيد",
      amount: 5000,
      currency: "SAR",
      exchangeRate: 1,
      discountAmount: 200,
      discountReason: "خصم مبكر",
      paymentMethod: "CASH",
      receiptDate: "2026-12-19",
      allocationLines: ["أحمد محمد علي | برنامج | 5000 SAR"],
      clientRequestId: "req_1001",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Updating note allowed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("receipts").doc("rcpt_1001").update({
      note: "نسخة مطبوعة",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Mutating original cash amount must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("receipts").doc("rcpt_1001").update({
      amount: 9999,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Deleting issued receipt must fail
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("receipts").doc("rcpt_1001").delete()
  );
});

test("Rooms reject capacity outside 2..5 and shadow fields", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("rooms").doc("rm_1").set({
      season: "1448هـ",
      city: "MAKKAH",
      hotelName: "برج الصفوة",
      roomNumber: "402",
      capacity: 4,
      genderType: "FAMILY",
      occupantIds: ["p_001"],
      occupantNames: ["أحمد محمد علي"],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("rooms").doc("rm_bad").set({
      season: "1448هـ",
      city: "MAKKAH",
      hotelName: "برج الصفوة",
      roomNumber: "999",
      capacity: 8,
      genderType: "MALE",
      occupantIds: [],
      occupantNames: [],
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("rooms").doc("rm_shadow").set({
      season: "1448هـ",
      city: "MADINAH",
      hotelName: "أنوار المدينة",
      roomNumber: "201",
      capacity: 3,
      genderType: "FEMALE",
      occupantIds: [],
      occupantNames: [],
      ghostField: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});
