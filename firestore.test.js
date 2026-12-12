const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_trinetra_01";
const BOB_UID = "bob_driver_02";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

function pastTime(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("bus_routes").where("active", "==", true).get());
  await assertFails(unauth.collection("bus_bookings").where("passengerId", "==", ALICE_UID).get());
});

test("UserProfile: owner can create & partially update preferences, cross-user PII read & shadow fields denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime(10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Asha Rao",
      phoneNumber: "9876543210",
      passcodeHash: "a".repeat(64),
      speechRate: 1.0,
      voiceGuidanceEnabled: true,
      autoConfirmSos: false,
      highContrastDark: true,
      onboardingCompleted: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Partial preferences update matches TrinetraRepository.updateUserPreferences
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      speechRate: 1.2,
      voiceGuidanceEnabled: true,
      autoConfirmSos: true,
      highContrastDark: false,
      updatedAt: pastTime(1000),
    })
  );

  // Cross-user PII read rejected
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());

  // Shadow field injection rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: pastTime(500),
    })
  );

  // Future timestamp tampering rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      speechRate: 1.1,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Medicine reminders, emergency contacts, healthcare records & SOS subcollections enforce strict owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime(8000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("medicine_reminders").doc("rem_1").set({
      userId: ALICE_UID,
      medicineName: "Vitamin D3",
      dosageNote: "After breakfast",
      scheduleTime: "08:00",
      frequency: "DAILY",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("medicine_reminders").doc("rem_1").update({
      active: false,
      updatedAt: pastTime(1000),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("medicine_reminders").get()
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("medicine_reminders").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("emergency_contacts").doc("ec_1").set({
      userId: ALICE_UID,
      name: "Ravi",
      phone: "9988776655",
      relationship: "Brother",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("healthcare_records").doc("hr_1").set({
      userId: ALICE_UID,
      recordType: "PRESCRIPTION",
      title: "Eye Drops Rx",
      extractedText: "Use 1 drop twice daily",
      summary: "Eye drops prescription",
      uncertainTerms: ["0.5%"],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sos_events").doc("sos_1").set({
      userId: ALICE_UID,
      latitude: 12.9141,
      longitude: 74.856,
      addressSummary: "Mangalore, Karnataka",
      status: "DISPATCHED",
      contactsNotifiedCount: 1,
      notes: "SOS logged",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sos_events").get()
  );
});

test("Bus routes & bookings enforce driver registration RBAC, query alignment, and terminal cancellation lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastTime(8000);

  // Unregistered user cannot publish bus route
  await assertFails(
    bobDb.collection("bus_routes").doc("route_1").set({
      driverId: BOB_UID,
      operatorName: "Coastal Express",
      busNumber: "KA-19-101",
      origin: "Bengaluru",
      destination: "Mangalore",
      departureTime: "09:30 AM",
      fareInr: 650,
      seatsAvailable: 24,
      demoRoute: false,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Driver registers profile first
  await assertSucceeds(
    bobDb.collection("driver_profiles").doc(BOB_UID).set({
      driverId: BOB_UID,
      driverName: "Bob Driver",
      operatorName: "Coastal Express",
      licenseNumber: "KA19-2026-001",
      contactPhone: "9845012345",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Registered driver publishes bus route
  await assertSucceeds(
    bobDb.collection("bus_routes").doc("route_1").set({
      driverId: BOB_UID,
      operatorName: "Coastal Express",
      busNumber: "KA-19-101",
      origin: "Bengaluru",
      destination: "Mangalore",
      departureTime: "09:30 AM",
      fareInr: 650,
      seatsAvailable: 24,
      demoRoute: false,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Passenger filtered query succeeds; unfiltered list fails
  await assertSucceeds(aliceDb.collection("bus_routes").where("active", "==", true).get());
  await assertFails(aliceDb.collection("bus_routes").get());

  // Passenger books seat on existing route
  await assertSucceeds(
    aliceDb.collection("bus_bookings").doc("book_1").set({
      passengerId: ALICE_UID,
      driverId: BOB_UID,
      routeId: "route_1",
      busNumber: "KA-19-101",
      origin: "Bengaluru",
      destination: "Mangalore",
      departureTime: "09:30 AM",
      passengerName: "Asha Rao",
      seatCount: 1,
      status: "CONFIRMED",
      demoBooking: false,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Passenger & Driver scoped queries succeed; unfiltered bookings query fails
  await assertSucceeds(aliceDb.collection("bus_bookings").where("passengerId", "==", ALICE_UID).get());
  await assertSucceeds(bobDb.collection("bus_bookings").where("driverId", "==", BOB_UID).get());
  await assertFails(aliceDb.collection("bus_bookings").get());

  // Passenger cancels booking (valid transition)
  await assertSucceeds(
    aliceDb.collection("bus_bookings").doc("book_1").update({
      status: "CANCELLED",
      updatedAt: pastTime(1000),
    })
  );

  // Terminal state lock: cannot reactivate a CANCELLED booking
  await assertFails(
    aliceDb.collection("bus_bookings").doc("book_1").update({
      status: "CONFIRMED",
      updatedAt: pastTime(500),
    })
  );
});
