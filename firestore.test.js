const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const assert = require("node:assert/strict");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "photographer_alice";
const BOB_UID = "photographer_bob";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validBookingPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    receiptNumber: "FS-26001",
    clientName: "أحمد محمود",
    clientPhone: "01012345678",
    clientPhone2: "01198765432",
    occasionType: "زفاف",
    packageName: "باقة الزفاف الكاملة",
    sessionDateMillis: Date.now() + 86400000 * 3,
    hasExplicitTime: true,
    deliveryDate: "2026-12-15",
    location: "فندق نايل ريتز كارلتون",
    totalAmount: 12500,
    depositAmount: 4000,
    extrasSummary: "ألبوم إضافي:500",
    extrasTotal: 500,
    photographerName: "محمد فاروق",
    printCost: 1500,
    photographerFee: 1000,
    paymentMethod: "INSTAPAY",
    status: "CONFIRMED",
    reminderMinutesBefore: 1440,
    notes: "تصوير فوتو + ألبوم مطبوع 40x60",
    followUpNote: "تم تأكيد الموعد مع العريس",
    followUpDone: false,
    deliveryStage: "NOT_STARTED",
    galleryLink: "",
    paymentHistory: "",
    photographerPaid: false,
    pendingSync: true,
    syncedToSheet: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validExpensePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "إيجار الاستوديو الشهري",
    category: "RENT",
    amount: 3500,
    dateMillis: Date.now() - 86400000,
    note: "إيجار شهر نوفمبر",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validPackagePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    name: "سيشن خطوبة أوت دور",
    category: "خطوبة",
    price: 4500,
    defaultPrintCost: 600,
    deliveryDays: 14,
    durationHours: 3,
    deliverables: "80 صورة معدلة + ريلز قصير",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validProfilePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    studioName: "استوديو فاروق",
    studioEnglishName: "Mohamed Farouk Studio",
    studioPhone: "01000000000",
    studioPhone2: "01113162053",
    studioAddress: "القاهرة - مدينة نصر",
    qrUrl: "https://faroukstudio.example.com",
    googleSheetsUrl: "https://script.google.com/macros/s/AKfycbxTest/exec",
    googleSheetsSecret: "",
    deletedReceiptNumbers: [],
    receiptTheme: "CLASSIC",
    currency: "ج.م",
    receiptTerms: "العربون غير قابل للاسترداد في حالة الإلغاء قبل الموعد بـ 48 ساعة.",
    defaultReminderMinutes: 1440,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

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

test("Unauthenticated users are denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/bookings`).get());
  await assertFails(
    unauthDb
      .collection(`users/${ALICE_UID}/bookings`)
      .doc("b1")
      .set(validBookingPayload(ALICE_UID))
  );
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/packages`).get());
  await assertFails(unauthDb.doc(`users/${ALICE_UID}/settings/studio`).get());
});

test("Owner can list empty user-scoped collections and create/update/sync/delete bookings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bookingsCol = aliceDb.collection(`users/${ALICE_UID}/bookings`);

  await assertSucceeds(bookingsCol.get());
  await assertSucceeds(bookingsCol.doc("booking_01").set(validBookingPayload(ALICE_UID)));

  // Mark synced to Google Sheets + record payment
  await assertSucceeds(
    bookingsCol.doc("booking_01").update({
      depositAmount: 12500,
      pendingSync: false,
      syncedToSheet: true,
      followUpDone: true,
      followUpNote: "تم تحصيل كامل المبلغ ومزامنة الشيت",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Transition to COMPLETED
  await assertSucceeds(
    bookingsCol.doc("booking_01").update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Post-session balance collection + follow-up + sync status update allowed on COMPLETED booking
  await assertSucceeds(
    bookingsCol.doc("booking_01").update({
      depositAmount: 12500,
      paymentMethod: "CASH",
      followUpNote: "تم تسليم الصور النهائية وتحصيل المتبقي",
      followUpDone: true,
      pendingSync: false,
      syncedToSheet: true,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Total amount mutation still blocked on COMPLETED booking
  await assertFails(
    bookingsCol.doc("booking_01").update({
      totalAmount: 99999,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reopening COMPLETED -> IN_PROGRESS is allowed
  await assertSucceeds(
    bookingsCol.doc("booking_01").update({
      status: "IN_PROGRESS",
      pendingSync: true,
      syncedToSheet: false,
      updatedAt: new Date(Date.now() - 150),
    })
  );

  await assertSucceeds(bookingsCol.doc("booking_01").delete());
});

test("Cancelled booking locks status/financial edits while allowing sync flag update", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docRef = aliceDb.collection(`users/${ALICE_UID}/bookings`).doc("booking_cancel");

  await assertSucceeds(docRef.set(validBookingPayload(ALICE_UID)));
  await assertSucceeds(
    docRef.update({
      status: "CANCELLED",
      pendingSync: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Sync status update allowed on CANCELLED booking
  await assertSucceeds(
    docRef.update({
      pendingSync: false,
      syncedToSheet: true,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Status revert or financial edits on CANCELLED booking must be rejected
  await assertFails(
    docRef.update({
      status: "CONFIRMED",
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("Schema validation rejects ghost fields, negative costs, invalid receiptTheme, and future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bookingsCol = aliceDb.collection(`users/${ALICE_UID}/bookings`);
  const profileRef = aliceDb.doc(`users/${ALICE_UID}/settings/studio`);

  // Ghost field / @DocumentId 'id' rejected
  await assertFails(
    bookingsCol.doc("b_ghost").set(validBookingPayload(ALICE_UID, { id: "b_ghost" }))
  );
  await assertFails(
    bookingsCol.doc("b_ghost2").set(validBookingPayload(ALICE_UID, { isAdmin: true }))
  );

  // Negative printCost rejected
  await assertFails(
    bookingsCol.doc("b_neg").set(validBookingPayload(ALICE_UID, { printCost: -100 }))
  );

  // Invalid paymentMethod enum rejected
  await assertFails(
    bookingsCol.doc("b_enum").set(validBookingPayload(ALICE_UID, { paymentMethod: "CRYPTO" }))
  );

  // Invalid receiptTheme enum rejected
  await assertFails(
    profileRef.set(validProfilePayload(ALICE_UID, { receiptTheme: "NEON" }))
  );

  // Tampered future timestamp rejected
  await assertFails(
    bookingsCol
      .doc("b_future")
      .set(validBookingPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Immutable createdAt mutation rejected
  await assertSucceeds(bookingsCol.doc("b_imm").set(validBookingPayload(ALICE_UID)));
  await assertFails(
    bookingsCol.doc("b_imm").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or modifying Alice's studio data", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${ALICE_UID}/bookings/b1`).set(validBookingPayload(ALICE_UID));
    await db.doc(`users/${ALICE_UID}/packages/p1`).set(validPackagePayload(ALICE_UID));
    await db.doc(`users/${ALICE_UID}/settings/studio`).set(validProfilePayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(bobDb.collection(`users/${ALICE_UID}/bookings`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/bookings/b1`).get());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/bookings/b1`).update({
      clientName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.doc(`users/${ALICE_UID}/bookings/b1`).delete());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/packages`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/settings/studio`).get());
});

test("Owner can CRUD StudioPackages and StudioProfile with Google Sheets URL and receiptTheme", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const pkgRef = aliceDb.collection(`users/${ALICE_UID}/packages`).doc("pkg_1");
  const profileRef = aliceDb.doc(`users/${ALICE_UID}/settings/studio`);

  await assertSucceeds(pkgRef.set(validPackagePayload(ALICE_UID)));
  await assertSucceeds(
    pkgRef.update({
      price: 5200,
      defaultPrintCost: 850,
      deliveryDays: 10,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(pkgRef.delete());

  await assertSucceeds(profileRef.set(validProfilePayload(ALICE_UID)));
  await assertSucceeds(
    profileRef.update({
      studioName: "استوديو فاروق",
      studioPhone2: "01222334455",
      googleSheetsUrl: "https://script.google.com/macros/s/AKfycbUpdated/exec",
      receiptTheme: "EDITORIAL",
      currency: "ج.م",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Booking supports IN_PROGRESS lifecycle transition and FollowUpTask enforces schema & owner isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const bookingRef = aliceDb.collection(`users/${ALICE_UID}/bookings`).doc("b_progress");
  const taskCol = aliceDb.collection(`users/${ALICE_UID}/followups`);
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(bookingRef.set(validBookingPayload(ALICE_UID)));
  await assertSucceeds(
    bookingRef.update({
      status: "IN_PROGRESS",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    bookingRef.update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  await assertSucceeds(taskCol.get());

  const validTask = {
    userId: ALICE_UID,
    bookingId: "b_progress",
    clientName: "أحمد محمود",
    clientPhone: "01012345678",
    dueDateMillis: Date.now() + 3600000,
    stage: "BEFORE_EVENT",
    priority: "HIGH",
    done: false,
    note: "تأكيد موعد التصوير والعنوان قبل 24 ساعة",
    createdAt: now,
    updatedAt: now,
  };

  await assertSucceeds(taskCol.doc("task_1").set(validTask));
  await assertSucceeds(
    taskCol.doc("task_1").update({
      done: true,
      note: "تم التأكيد عبر واتساب",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  await assertFails(
    taskCol.doc("task_bad_stage").set({ ...validTask, stage: "UNKNOWN" })
  );
  await assertFails(
    taskCol.doc("task_ghost").set({ ...validTask, isDone: true })
  );

  await assertFails(bobDb.collection(`users/${ALICE_UID}/followups`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/followups/task_1`).delete());

  await assertSucceeds(taskCol.doc("task_1").delete());
});

test("Validates hasExplicitTime, googleSheetsSecret, and deletedReceiptNumbers constraints", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bookingsCol = aliceDb.collection(`users/${ALICE_UID}/bookings`);
  const profileRef = aliceDb.doc(`users/${ALICE_UID}/settings/studio`);

  // Date-only Sheet booking with hasExplicitTime: false succeeds
  await assertSucceeds(
    bookingsCol.doc("sheet_1001_abc").set(validBookingPayload(ALICE_UID, { hasExplicitTime: false }))
  );

  // Non-boolean hasExplicitTime fails
  await assertFails(
    bookingsCol.doc("b_bad_time_flag").set(validBookingPayload(ALICE_UID, { hasExplicitTime: "yes" }))
  );

  // Valid googleSheetsSecret & deletedReceiptNumbers succeed
  await assertSucceeds(
    profileRef.set(
      validProfilePayload(ALICE_UID, {
        googleSheetsSecret: "studio_secret_token_2026",
        deletedReceiptNumbers: ["1001", "1002"],
      })
    )
  );

  // googleSheetsSecret > 200 chars fails
  await assertFails(
    profileRef.update({
      googleSheetsSecret: "x".repeat(201),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Invalid deletedReceiptNumbers type (string instead of list) fails
  await assertFails(
    profileRef.update({
      deletedReceiptNumbers: "1001",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Booking supports deliveryStage, galleryLink, paymentHistory, and photographerPaid including on COMPLETED bookings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docRef = aliceDb.collection(`users/${ALICE_UID}/bookings`).doc("b_ecosystem");

  await assertSucceeds(
    docRef.set(
      validBookingPayload(ALICE_UID, {
        deliveryStage: "EDITING",
        galleryLink: "https://drive.google.com/drive/folders/sample123",
        paymentHistory: "1780000000000|4000|INSTAPAY|عربون الحجز",
        photographerPaid: false,
      })
    )
  );

  // Move to COMPLETED
  await assertSucceeds(
    docRef.update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 600),
    })
  );

  // Updating deliveryStage, galleryLink, paymentHistory, photographerPaid on COMPLETED booking succeeds
  await assertSucceeds(
    docRef.update({
      deliveryStage: "DELIVERED",
      galleryLink: "https://photos.example.com/album/99",
      paymentHistory: "1780000000000|4000|INSTAPAY|عربون الحجز;1780100000000|8500|CASH|دفعة التسليم",
      depositAmount: 12500,
      photographerPaid: true,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Invalid deliveryStage enum rejected
  await assertFails(
    docRef.update({
      deliveryStage: "SHIPPED_BY_DRONE",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Unauthorized totalAmount change on COMPLETED booking still rejected
  await assertFails(
    docRef.update({
      totalAmount: 1,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("StudioExpense collection enforces owner CRUD, strict schema validation, and cross-user isolation", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const expCol = aliceDb.collection(`users/${ALICE_UID}/expenses`);

  // Unauthenticated denied
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/expenses`).get());

  // Owner can list empty collection and create/update/delete valid expense
  await assertSucceeds(expCol.get());
  await assertSucceeds(expCol.doc("exp_1").set(validExpensePayload(ALICE_UID)));
  await assertSucceeds(
    expCol.doc("exp_1").update({
      title: "إيجار وصيانة إضاءة",
      category: "EQUIPMENT",
      amount: 4200,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Reject negative amount
  await assertFails(
    expCol.doc("exp_neg").set(validExpensePayload(ALICE_UID, { amount: -50 }))
  );

  // Reject invalid category
  await assertFails(
    expCol.doc("exp_cat").set(validExpensePayload(ALICE_UID, { category: "LUXURY" }))
  );

  // Reject ghost field
  await assertFails(
    expCol.doc("exp_ghost").set(validExpensePayload(ALICE_UID, { approvedBy: "admin" }))
  );

  // Reject cross-user access by Bob
  await assertFails(bobDb.collection(`users/${ALICE_UID}/expenses`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/expenses/exp_1`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/expenses/exp_1`).delete());

  // Owner delete succeeds
  await assertSucceeds(expCol.doc("exp_1").delete());
});

test("Authorized secondary Gmail member gets full studio access until revoked", async () => {
  const bobEmail = "bob@gmail.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: bobEmail,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/members/${bobEmail}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: bobEmail,
      label: "مساعد الاستوديو",
      role: "FULL_ACCESS",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.doc(`studio_access/${bobEmail}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: bobEmail,
      studioName: "استوديو فاروق",
      role: "FULL_ACCESS",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can read his own access doc, cannot list studio_access collection
  await assertSucceeds(bobDb.doc(`studio_access/${bobEmail}`).get());
  await assertFails(bobDb.collection("studio_access").get());

  // Bob has full CRUD access to Alice's bookings and expenses (with userId: ALICE_UID)
  const aliceBookingsForBob = bobDb.collection(`users/${ALICE_UID}/bookings`);
  const aliceExpensesForBob = bobDb.collection(`users/${ALICE_UID}/expenses`);
  await assertSucceeds(aliceBookingsForBob.get());
  await assertSucceeds(aliceBookingsForBob.doc("shared_b1").set(validBookingPayload(ALICE_UID)));
  await assertSucceeds(
    aliceBookingsForBob.doc("shared_b1").update({
      clientName: "عميل مشترك",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(aliceExpensesForBob.doc("shared_e1").set(validExpensePayload(ALICE_UID)));
  await assertSucceeds(aliceBookingsForBob.doc("shared_b1").delete());

  // Bob cannot modify Alice's team members list (owner-only)
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/members/attacker@gmail.com`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: "attacker@gmail.com",
      label: "Attacker",
      role: "FULL_ACCESS",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Alice revokes Bob -> immediate denial on Alice's bookings and expenses
  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/members/${bobEmail}`).delete());
  await assertSucceeds(aliceDb.doc(`studio_access/${bobEmail}`).delete());
  await assertFails(aliceBookingsForBob.get());
  await assertFails(aliceExpensesForBob.get());
});

test("Team Link Code self-join and multi-device GPS locationSessions work across active and completed bookings", async () => {
  const bobEmail = "bob@gmail.com";
  const linkToken = "0123456789abcdef0123456789abcdef";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: bobEmail,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);

  // Owner initializes studio profile with teamLinkToken and a booking
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/settings/studio`).set(
      validProfilePayload(ALICE_UID, { teamLinkToken: linkToken })
    )
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/bookings/b_geo`).set(
      validBookingPayload(ALICE_UID, {
        location: "القلعة",
        venueLat: 30.029,
        venueLng: 31.2599,
        venueRadiusMeters: 400,
        assignedEmails: [bobEmail],
      })
    )
  );

  // Forged link token is rejected
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/members/${bobEmail}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: bobEmail,
      label: "مصوّر ب",
      role: "PHOTOGRAPHER",
      active: true,
      linkToken: "wrong_token_00000000000000000000",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid Team Link Code lets Bob join Alice's shared workspace cleanly
  await assertSucceeds(
    bobDb.doc(`users/${ALICE_UID}/members/${bobEmail}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: bobEmail,
      label: "مصوّر ب",
      role: "PHOTOGRAPHER",
      active: true,
      linkToken: linkToken,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    bobDb.doc(`studio_access/${bobEmail}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: bobEmail,
      studioName: "استوديو فاروق",
      role: "PHOTOGRAPHER",
      active: true,
      accepted: true,
      linkToken: linkToken,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob can write his device's GPS session into Alice's shared booking without overwriting Alice
  const sharedBookingRef = bobDb.doc(`users/${ALICE_UID}/bookings/b_geo`);
  await assertSucceeds(
    sharedBookingRef.update({
      "locationSessions.dev_phone_b": {
        deviceId: "dev_phone_b",
        memberName: "مصوّر ب",
        checkInMillis: Date.now() - 600000,
        checkOutMillis: 0,
        totalMinutes: 0,
        isOnSite: true,
        segmentStartMillis: Date.now() - 600000,
        lastUpdatedMillis: Date.now() - 1000,
      },
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Even after booking transitions to COMPLETED, Bob can still check out cleanly
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/bookings/b_geo`).update({
      status: "COMPLETED",
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertSucceeds(
    sharedBookingRef.update({
      "locationSessions.dev_phone_b": {
        deviceId: "dev_phone_b",
        memberName: "مصوّر ب",
        checkInMillis: Date.now() - 600000,
        checkOutMillis: Date.now() - 200,
        totalMinutes: 10,
        isOnSite: false,
        segmentStartMillis: 0,
        lastUpdatedMillis: Date.now() - 200,
      },
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Invalid coordinates / radius rejected
  await assertFails(
    sharedBookingRef.update({
      venueLat: 999,
      updatedAt: new Date(Date.now() - 150),
    })
  );
  await assertFails(
    sharedBookingRef.update({
      venueRadiusMeters: 20,
      updatedAt: new Date(Date.now() - 120),
    })
  );

  // Linked member cannot mutate owner's teamLinkToken
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/settings/studio`).update({
      teamLinkToken: "hijacked_token_0000000000000000",
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Connected devices accept optional memberName and autoTrackingEnabled metadata
  await assertSucceeds(
    bobDb.doc(`users/${ALICE_UID}/devices/dev_phone_b`).set({
      deviceId: "dev_phone_b",
      deviceName: "Xiaomi 14",
      memberName: "مصوّر ب",
      userEmail: bobEmail,
      appVersionName: "2.0.50",
      appVersionCode: 60,
      lastSyncedAtMillis: Date.now() - 1000,
      lastSeenAtMillis: Date.now() - 1000,
      autoTrackingEnabled: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(bobDb.collection(`users/${ALICE_UID}/devices`).get());
  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/devices`).get());
});




test("Owner invites cannot be pre-accepted or spoof the owner's email, so no one can hijack another account's workspace", async () => {
  const MALLORY_UID = "attacker_mallory";
  const victimEmail = "victim@gmail.com";
  const malloryDb = testEnv.authenticatedContext(MALLORY_UID, {
    email: "mallory@gmail.com",
    email_verified: true,
  }).firestore();
  const victimDb = testEnv.authenticatedContext("victim_uid", {
    email: victimEmail,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);
  const invite = (overrides = {}) => ({
    ownerUid: MALLORY_UID,
    ownerEmail: "mallory@gmail.com",
    memberEmail: victimEmail,
    studioName: "استوديو فاروق",
    role: "FULL_ACCESS",
    active: true,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  });

  // Pre-accepted invite would silently switch the victim's app into Mallory's workspace
  await assertFails(malloryDb.doc(`studio_access/${victimEmail}`).set(invite({ accepted: true })));
  // Invite posing as a different studio owner's email is rejected
  await assertFails(
    malloryDb.doc(`studio_access/${victimEmail}`).set(invite({ ownerEmail: "farouk.studio@gmail.com" }))
  );
  // A normal, honest invite is still allowed (victim sees it and decides)
  await assertSucceeds(malloryDb.doc(`studio_access/${victimEmail}`).set(invite()));
  // Inviter cannot flip it to accepted afterwards
  await assertFails(
    malloryDb.doc(`studio_access/${victimEmail}`).update({ accepted: true, updatedAt: new Date(Date.now() - 1000) })
  );
  // Only the invited member can accept, or decline by deleting it
  await assertSucceeds(
    victimDb.doc(`studio_access/${victimEmail}`).update({ accepted: true, updatedAt: new Date(Date.now() - 500) })
  );
  await assertSucceeds(victimDb.doc(`studio_access/${victimEmail}`).delete());
});

test("Members cannot delete the studio profile or recreate it with a team link token they choose", async () => {
  const bobEmail = "bob@gmail.com";
  const linkToken = "0123456789abcdef0123456789abcdef";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@gmail.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: bobEmail,
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/settings/studio`).set(validProfilePayload(ALICE_UID, { teamLinkToken: linkToken }))
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/members/${bobEmail}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: bobEmail,
      label: "مصوّر ب",
      role: "FULL_ACCESS",
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Bob (full-access member) cannot delete the owner's studio profile
  await assertFails(bobDb.doc(`users/${ALICE_UID}/settings/studio`).delete());

  // Even if the profile is missing, Bob cannot create it with a token he picked
  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/settings/studio`).delete());
  await assertFails(
    bobDb.doc(`users/${ALICE_UID}/settings/studio`).set(
      validProfilePayload(ALICE_UID, { teamLinkToken: "bob_controlled_token_000000000000" })
    )
  );
  // ...but he can still create it without a token (normal member save flow)
  await assertSucceeds(bobDb.doc(`users/${ALICE_UID}/settings/studio`).set(validProfilePayload(ALICE_UID)));

  // Owner can still rotate the token (done automatically when a member is revoked)
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/settings/studio`).update({
      teamLinkToken: "rotated_token_after_revoke_0000000",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

async function seedRoleTeam(roles) {
  // roles: { email: role }. Seeds Alice's studio with members, a profile and two bookings.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = new Date(Date.now() - 5000);
    for (const [email, role] of Object.entries(roles)) {
      await db.doc(`users/${ALICE_UID}/members/${email}`).set({
        ownerUid: ALICE_UID,
        ownerEmail: "alice@gmail.com",
        memberEmail: email,
        label: email.split("@")[0],
        role,
        active: true,
        createdAt: now,
        updatedAt: now,
      });
    }
    await db.doc(`users/${ALICE_UID}/settings/studio`).set(
      validProfilePayload(ALICE_UID, { teamLinkToken: "0123456789abcdef0123456789abcdef" })
    );
    await db.doc(`users/${ALICE_UID}/bookings/b_assigned`).set(
      validBookingPayload(ALICE_UID, { assignedEmails: ["carol@gmail.com"] })
    );
    await db.doc(`users/${ALICE_UID}/bookings/b_other`).set(
      validBookingPayload(ALICE_UID, { receiptNumber: "FS-26002", assignedEmails: ["dave@gmail.com"] })
    );
    await db.doc(`users/${ALICE_UID}/bookings/b_legacy`).set(
      validBookingPayload(ALICE_UID, { receiptNumber: "FS-26003" })
    );
    await db.doc(`users/${ALICE_UID}/expenses/e1`).set(validExpensePayload(ALICE_UID));
    await db.doc(`users/${ALICE_UID}/packages/p1`).set(validPackagePayload(ALICE_UID));
  });
}

function memberDb(uid, email) {
  return testEnv.authenticatedContext(uid, { email, email_verified: true }).firestore();
}

function validAssignmentPayload(uid, bookingId, email, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    ownerUid: uid,
    bookingId,
    memberEmail: email,
    memberName: email.split("@")[0],
    receiptNumber: "FS-26001",
    clientName: "أحمد علي",
    clientPhone: "01001234567",
    occasionType: "زفاف",
    packageName: "باقة ذهبية",
    sessionDateMillis: Date.now() + 86400000,
    hasExplicitTime: true,
    location: "قاعة الماسة",
    crewNote: "تصوير الزفة والكوشة",
    bookingStatus: "CONFIRMED",
    fee: 1500,
    feePaid: false,
    status: "ASSIGNED",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

async function seedAssignments() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc(`users/${ALICE_UID}/assignments/b_assigned__carol`).set(
      validAssignmentPayload(ALICE_UID, "b_assigned", "carol@gmail.com")
    );
    await db.doc(`users/${ALICE_UID}/assignments/b_other__dave`).set(
      validAssignmentPayload(ALICE_UID, "b_other", "dave@gmail.com", { fee: 2500 })
    );
  });
}

test("Photographers never read bookings (client price); they see only their own assignment copy", async () => {
  const carol = "carol@gmail.com";
  await seedRoleTeam({ [carol]: "PHOTOGRAPHER", "dave@gmail.com": "PHOTOGRAPHER" });
  await seedAssignments();
  const db = memberDb("uid_carol", carol);
  const bookings = db.collection(`users/${ALICE_UID}/bookings`);

  // The booking itself is off limits, even the one assigned to her and even by query
  await assertFails(bookings.where("assignedEmails", "array-contains", carol).get());
  await assertFails(bookings.get());
  await assertFails(bookings.doc("b_assigned").get());
  await assertFails(bookings.doc("b_other").get());

  // Her own orders only
  const assignments = db.collection(`users/${ALICE_UID}/assignments`);
  const mine = await assertSucceeds(assignments.where("memberEmail", "==", carol).get());
  assert.deepEqual(mine.docs.map((d) => d.id), ["b_assigned__carol"]);
  assert.equal(mine.docs[0].data().fee, 1500);
  assert.equal("totalAmount" in mine.docs[0].data(), false);
  await assertFails(assignments.get());
  await assertFails(assignments.where("memberEmail", "==", "dave@gmail.com").get());
  await assertSucceeds(assignments.doc("b_assigned__carol").get());
  await assertFails(assignments.doc("b_other__dave").get());

  // She marks it received then done; she cannot touch the fee, the client or someone else's order
  await assertSucceeds(
    assignments.doc("b_assigned__carol").update({
      status: "ACCEPTED",
      acceptedAtMillis: Date.now() - 1000,
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertSucceeds(
    assignments.doc("b_assigned__carol").update({
      status: "DONE",
      doneAtMillis: Date.now() - 800,
      updatedAt: new Date(Date.now() - 700),
    })
  );
  await assertFails(assignments.doc("b_assigned__carol").update({ fee: 99999, updatedAt: new Date(Date.now() - 600) }));
  await assertFails(assignments.doc("b_assigned__carol").update({ feePaid: true, updatedAt: new Date(Date.now() - 600) }));
  await assertFails(assignments.doc("b_assigned__carol").update({ status: "LOST", updatedAt: new Date(Date.now() - 600) }));
  await assertFails(
    assignments.doc("b_assigned__carol").update({ memberEmail: "dave@gmail.com", updatedAt: new Date(Date.now() - 600) })
  );
  await assertFails(assignments.doc("b_other__dave").update({ status: "DONE", updatedAt: new Date(Date.now() - 600) }));
  await assertFails(
    assignments.doc("b_new__carol").set(validAssignmentPayload(ALICE_UID, "b_assigned", carol, { fee: 50000 }))
  );
  await assertFails(assignments.doc("b_assigned__carol").delete());

  // Venue check-in still goes onto the booking (a blind update, no read), only for her own booking
  await assertSucceeds(
    bookings.doc("b_assigned").update({
      "locationSessions.dev_carol": {
        deviceId: "dev_carol",
        memberName: "كارول",
        checkInMillis: Date.now() - 60000,
        checkOutMillis: 0,
        totalMinutes: 0,
        isOnSite: true,
        segmentStartMillis: Date.now() - 60000,
        lastUpdatedMillis: Date.now() - 1000,
      },
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // One check-in at a time, and she cannot wipe the others
  await assertFails(
    bookings.doc("b_assigned").update({
      "locationSessions.dev_x": { deviceId: "dev_x" },
      "locationSessions.dev_y": { deviceId: "dev_y" },
      updatedAt: new Date(Date.now() - 450),
    })
  );
  await assertFails(bookings.doc("b_assigned").update({ locationSessions: {}, updatedAt: new Date(Date.now() - 450) }));
  await assertFails(bookings.doc("b_assigned").update({ totalAmount: 1, updatedAt: new Date(Date.now() - 400) }));
  await assertFails(bookings.doc("b_assigned").update({ assignedEmails: [carol, "x@gmail.com"], updatedAt: new Date(Date.now() - 400) }));
  await assertFails(
    bookings.doc("b_other").update({
      "locationSessions.dev_carol": { deviceId: "dev_carol", isOnSite: true },
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertFails(bookings.doc("b_new").set(validBookingPayload(ALICE_UID, { assignedEmails: [carol] })));
  await assertFails(bookings.doc("b_assigned").delete());

  // No expenses, packages, follow-ups, studio settings (Sheets secret, link token) or sync outbox
  await assertFails(db.collection(`users/${ALICE_UID}/expenses`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/packages`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/followups`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/settings/studio`).get());
  await assertFails(db.collection(`users/${ALICE_UID}/sheet_outbox`).get());

  // Cannot list the team
  await assertFails(db.collection(`users/${ALICE_UID}/members`).get());

  // Still part of the team for presence and app updates
  await assertSucceeds(db.collection(`users/${ALICE_UID}/devices`).get());
  await assertSucceeds(db.doc(`users/${ALICE_UID}/members/${carol}`).get());
});

test("The admin sends orders by name, sets each member's fee and sees who received and finished", async () => {
  await seedRoleTeam({ "carol@gmail.com": "PHOTOGRAPHER" });
  await seedAssignments();
  const owner = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gmail.com", email_verified: true }).firestore();
  const assignments = owner.collection(`users/${ALICE_UID}/assignments`);
  const all = await assertSucceeds(assignments.get());
  assert.equal(all.size, 2);
  await assertSucceeds(
    assignments.doc("b_assigned__eve").set(validAssignmentPayload(ALICE_UID, "b_assigned", "eve@gmail.com", { fee: 800 }))
  );
  await assertSucceeds(assignments.doc("b_assigned__carol").update({ fee: 1750, feePaid: true, updatedAt: new Date(Date.now() - 100) }));
  await assertSucceeds(assignments.doc("b_assigned__eve").delete());
  // No client price, deposit or other junk can be put into a member's copy
  await assertFails(
    assignments.doc("b_leak__carol").set(validAssignmentPayload(ALICE_UID, "b_assigned", "carol@gmail.com", { totalAmount: 20000 }))
  );
  await assertFails(
    assignments.doc("b_bad__carol").set(validAssignmentPayload(ALICE_UID, "b_assigned", "carol@gmail.com", { fee: -5 }))
  );
  // Another studio cannot write into Alice's assignments
  const bob = testEnv.authenticatedContext(BOB_UID, { email: "bob@gmail.com", email_verified: true }).firestore();
  await assertFails(bob.collection(`users/${ALICE_UID}/assignments`).get());
  await assertFails(
    bob.doc(`users/${ALICE_UID}/assignments/b_x__carol`).set(validAssignmentPayload(ALICE_UID, "b_x", "carol@gmail.com"))
  );
});

test("A member writes and removes only their own phone's record", async () => {
  await seedRoleTeam({ "carol@gmail.com": "PHOTOGRAPHER", "eve@gmail.com": "PHOTOGRAPHER", "mark@gmail.com": "MANAGER" });
  const phone = (id, email) => ({
    deviceId: id, deviceName: "Phone", memberName: "", userEmail: email, appVersionName: "2.0", appVersionCode: 80,
    lastSyncedAtMillis: 1, lastSeenAtMillis: 1, autoTrackingEnabled: true, updatedAt: new Date(Date.now() - 100),
  });
  const path = (id) => `users/${ALICE_UID}/devices/${id}`;
  const carol = memberDb("uid_carol", "carol@gmail.com");
  const eve = memberDb("uid_eve", "eve@gmail.com");
  const mark = memberDb("uid_mark", "mark@gmail.com");
  const owner = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gmail.com", email_verified: true }).firestore();
  await assertSucceeds(owner.doc(path("p_owner")).set(phone("p_owner", "alice@gmail.com")));
  await assertSucceeds(carol.doc(path("p_carol")).set(phone("p_carol", "carol@gmail.com")));
  // Not in someone else's name, and not someone else's record
  await assertFails(eve.doc(path("p_fake")).set(phone("p_fake", "carol@gmail.com")));
  await assertFails(eve.doc(path("p_carol")).update({ memberName: "x", updatedAt: new Date(Date.now() - 50) }));
  await assertFails(eve.doc(path("p_carol")).delete());
  await assertFails(eve.doc(path("p_owner")).delete());
  // A phone that changes hands takes the new person's name
  await assertSucceeds(eve.doc(path("p_carol")).set(phone("p_carol", "eve@gmail.com")));
  await assertSucceeds(eve.doc(path("p_carol")).delete());
  // The admin side tidies the list, and removing a record that is already gone is not an error
  await assertSucceeds(carol.doc(path("p_carol")).set(phone("p_carol", "carol@gmail.com")));
  await assertSucceeds(mark.doc(path("p_carol")).delete());
  await assertSucceeds(eve.doc(path("p_gone")).delete());
});

test("A suspended member loses access at once and cannot switch themselves back on with the team link", async () => {
  const carol = "carol@gmail.com";
  await seedRoleTeam({ [carol]: "PHOTOGRAPHER" });
  await seedAssignments();
  const ownerDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@gmail.com", email_verified: true }).firestore();
  await assertSucceeds(
    ownerDb.doc(`users/${ALICE_UID}/members/${carol}`).update({ active: false, updatedAt: new Date(Date.now() - 100) })
  );
  const db = memberDb("uid_carol", carol);
  await assertFails(db.collection(`users/${ALICE_UID}/assignments`).where("memberEmail", "==", carol).get());
  await assertFails(db.collection(`users/${ALICE_UID}/devices`).get());
  const now = new Date(Date.now() - 50);
  await assertFails(
    db.doc(`users/${ALICE_UID}/members/${carol}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: carol,
      label: "carol",
      role: "PHOTOGRAPHER",
      active: true,
      linkToken: "0123456789abcdef0123456789abcdef",
      createdAt: new Date(Date.now() - 5000),
      updatedAt: now,
    })
  );
  // Nor by deleting her records and rejoining with the team link
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`studio_access/${carol}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: carol,
      studioName: "استوديو",
      role: "PHOTOGRAPHER",
      active: false,
      accepted: true,
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 100),
    });
  });
  await assertFails(db.doc(`users/${ALICE_UID}/members/${carol}`).delete());
  await assertFails(db.doc(`studio_access/${carol}`).delete());
  await assertFails(
    db.doc(`studio_access/${carol}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: carol,
      studioName: "استوديو",
      role: "PHOTOGRAPHER",
      active: true,
      accepted: true,
      linkToken: "0123456789abcdef0123456789abcdef",
      createdAt: new Date(Date.now() - 5000),
      updatedAt: now,
    })
  );
  // The admin turns her back on
  await assertSucceeds(
    ownerDb.doc(`users/${ALICE_UID}/members/${carol}`).update({ active: true, updatedAt: new Date(Date.now() - 10) })
  );
  // An active member can still leave the studio
  await assertSucceeds(db.doc(`users/${ALICE_UID}/members/${carol}`).delete());
  await assertSucceeds(
    ownerDb.doc(`users/${ALICE_UID}/members/${carol}`).set({
      ownerUid: ALICE_UID,
      ownerEmail: "alice@gmail.com",
      memberEmail: carol,
      label: "carol",
      role: "PHOTOGRAPHER",
      active: true,
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 10),
    })
  );
  await assertSucceeds(db.collection(`users/${ALICE_UID}/assignments`).where("memberEmail", "==", carol).get());
});

test("Managers run bookings and follow-ups but cannot touch expenses, settings, package prices or delete bookings", async () => {
  const mona = "mona@gmail.com";
  await seedRoleTeam({ [mona]: "MANAGER" });
  const db = memberDb("uid_mona", mona);
  const bookings = db.collection(`users/${ALICE_UID}/bookings`);

  await assertSucceeds(bookings.get());
  await assertSucceeds(bookings.doc("b_new").set(validBookingPayload(ALICE_UID, { receiptNumber: "FS-26009" })));
  await assertSucceeds(
    bookings.doc("b_legacy").update({
      depositAmount: 6000,
      assignedEmails: ["carol@gmail.com"],
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bookings.doc("b_legacy").delete());

  await assertSucceeds(db.collection(`users/${ALICE_UID}/followups`).get());
  await assertSucceeds(db.collection(`users/${ALICE_UID}/packages`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/packages/p2`).set(validPackagePayload(ALICE_UID)));
  await assertFails(db.collection(`users/${ALICE_UID}/expenses`).get());
  await assertFails(db.doc(`users/${ALICE_UID}/expenses/e2`).set(validExpensePayload(ALICE_UID)));
  await assertSucceeds(db.doc(`users/${ALICE_UID}/settings/studio`).get());
  await assertFails(
    db.doc(`users/${ALICE_UID}/settings/studio`).update({ studioName: "تغيير", updatedAt: new Date(Date.now() - 300) })
  );

  // Can read the team list to assign photographers, but not change it
  await assertSucceeds(db.collection(`users/${ALICE_UID}/members`).get());
  await assertFails(
    db.doc(`users/${ALICE_UID}/members/${mona}`).update({ role: "FULL_ACCESS", updatedAt: new Date(Date.now() - 200) })
  );
});

test("Full-access members keep everything they had before roles existed", async () => {
  const sam = "sam@gmail.com";
  await seedRoleTeam({ [sam]: "FULL_ACCESS" });
  const db = memberDb("uid_sam", sam);
  await assertSucceeds(db.collection(`users/${ALICE_UID}/bookings`).get());
  await assertSucceeds(db.collection(`users/${ALICE_UID}/expenses`).get());
  await assertSucceeds(db.doc(`users/${ALICE_UID}/packages/p2`).set(validPackagePayload(ALICE_UID)));
  await assertSucceeds(db.doc(`users/${ALICE_UID}/bookings/b_other`).delete());
  await assertSucceeds(db.collection(`users/${ALICE_UID}/members`).get());
  await assertFails(
    db.doc(`users/${ALICE_UID}/members/${sam}`).update({ label: "x", updatedAt: new Date(Date.now() - 200) })
  );
});

test("Team link joins come in as photographer and nobody but the owner can change a role", async () => {
  const eve = "eve@gmail.com";
  const token = "0123456789abcdef0123456789abcdef";
  await seedRoleTeam({});
  const eveDb = memberDb("uid_eve", eve);
  const aliceDb = memberDb(ALICE_UID, "alice@gmail.com");
  const now = new Date(Date.now() - 2000);
  const memberDoc = (role) => ({
    ownerUid: ALICE_UID,
    ownerEmail: "alice@gmail.com",
    memberEmail: eve,
    label: "eve",
    role,
    active: true,
    linkToken: token,
    createdAt: now,
    updatedAt: now,
  });
  const accessDoc = (role) => ({
    ownerUid: ALICE_UID,
    ownerEmail: "alice@gmail.com",
    memberEmail: eve,
    studioName: "استوديو فاروق",
    role,
    active: true,
    accepted: true,
    linkToken: token,
    createdAt: now,
    updatedAt: now,
  });

  await assertFails(eveDb.doc(`users/${ALICE_UID}/members/${eve}`).set(memberDoc("FULL_ACCESS")));
  await assertFails(eveDb.doc(`users/${ALICE_UID}/members/${eve}`).set(memberDoc("MANAGER")));
  await assertSucceeds(eveDb.doc(`users/${ALICE_UID}/members/${eve}`).set(memberDoc("PHOTOGRAPHER")));
  await assertFails(eveDb.doc(`studio_access/${eve}`).set(accessDoc("FULL_ACCESS")));
  await assertSucceeds(eveDb.doc(`studio_access/${eve}`).set(accessDoc("PHOTOGRAPHER")));

  // Re-using the link cannot upgrade the role
  await assertFails(eveDb.doc(`users/${ALICE_UID}/members/${eve}`).set(memberDoc("FULL_ACCESS")));
  await assertFails(eveDb.doc(`studio_access/${eve}`).set(accessDoc("MANAGER")));

  // The owner can promote, with an unknown role rejected
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/members/${eve}`).update({ role: "MANAGER", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/members/${eve}`).update({ role: "ADMIN", updatedAt: new Date(Date.now() - 400) })
  );
  await assertSucceeds(eveDb.collection(`users/${ALICE_UID}/bookings`).get());
});

/** An order with every optional field, the most the rules ever have to check. */
async function seedFullBooking() {
  const sessions = {};
  for (let i = 0; i < 6; i++) {
    sessions[`dev_${i}`] = {
      deviceId: `dev_${i}`,
      memberName: `مصور ${i}`,
      checkInMillis: Date.now() - 600000,
      checkOutMillis: Date.now() - 1000,
      totalMinutes: 10,
      isOnSite: false,
      segmentStartMillis: 0,
      lastUpdatedMillis: Date.now() - 1000,
    };
  }
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(`users/${ALICE_UID}/bookings/b_full`).set(
      validBookingPayload(ALICE_UID, {
        receiptNumber: "FS-26100",
        venueLat: 30.05,
        venueLng: 31.23,
        venueRadiusMeters: 300,
        locationSessions: sessions,
        paymentHistory: "2026-12-01|4000|CASH;2026-12-10|2000|INSTAPAY",
        galleryLink: "https://example.com/gallery",
        assignedEmails: ["carol@gmail.com", "dave@gmail.com"],
        crewFees: { "carol@gmail.com": 1500, "dave@gmail.com": 1200 },
        crewNote: "تصوير الزفة والكوشة وفيديو ريلز",
      })
    );
  });
}

test("Members can still edit a booking that carries every optional field (rules expression budget)", async () => {
  const sam = "sam@gmail.com";
  const mona = "mona@gmail.com";
  await seedRoleTeam({ [sam]: "FULL_ACCESS", [mona]: "MANAGER" });
  await seedFullBooking();
  for (const [uid, email] of [["uid_sam", sam], ["uid_mona", mona]]) {
    await assertSucceeds(
      memberDb(uid, email).doc(`users/${ALICE_UID}/bookings/b_full`).update({
        notes: `edited by ${email}`,
        depositAmount: 7000,
        assignedEmails: ["carol@gmail.com"],
        crewFees: { "carol@gmail.com": 1800 },
        crewNote: `edited by ${email}`,
        updatedAt: new Date(Date.now() - 500),
      })
    );
  }
});

test("Photographers can report progress on an order copy that carries every field (rules expression budget)", async () => {
  const carol = "carol@gmail.com";
  await seedRoleTeam({ [carol]: "PHOTOGRAPHER" });
  const session = {
    deviceId: "dev_1",
    memberName: "كارول",
    checkInMillis: Date.now() - 600000,
    checkOutMillis: 0,
    totalMinutes: 0,
    isOnSite: true,
    segmentStartMillis: Date.now() - 600000,
    lastUpdatedMillis: Date.now() - 1000,
  };
  const path = `users/${ALICE_UID}/assignments/b_full__carol`;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(path).set(
      validAssignmentPayload(ALICE_UID, "b_full", carol, {
        clientPhone2: "01101234567",
        venueLat: 30.0459,
        venueLng: 31.2326,
        venueRadiusMeters: 250,
        reminderMinutesBefore: 1440,
        status: "ACCEPTED",
        acceptedAtMillis: Date.now() - 900000,
        doneAtMillis: 0,
        locationSessions: { dev_1: session },
        clientDue: 8000,
        orderTotal: 12000,
        orderPaid: 4000,
        clientNotes: "ملاحظات العميل",
        collectedAmount: 0,
        collectedAtMillis: 0,
        cashHandedOver: false,
      })
    );
  });
  const mine = testEnv
    .authenticatedContext("carol_uid", { email: carol, email_verified: true })
    .firestore()
    .doc(path);
  const at = () => new Date(Date.now() - 600);
  await assertSucceeds(mine.update({ "locationSessions.dev_2": session, updatedAt: at() }));
  await assertSucceeds(mine.update({ status: "DONE", doneAtMillis: Date.now(), updatedAt: at() }));
  await assertSucceeds(mine.update({ collectedAmount: 8000, collectedAtMillis: Date.now(), updatedAt: at() }));

  await assertFails(mine.update({ collectedAmount: -1, updatedAt: at() }));
  await assertFails(mine.update({ status: "LOST", updatedAt: at() }));
  await assertFails(mine.update({ locationSessions: "none", updatedAt: at() }));
  await assertFails(mine.update({ clientDue: 0, updatedAt: at() }));
  await assertFails(mine.update({ cashHandedOver: true, updatedAt: at() }));
});

test("Members can finish the paperwork of a completed booking that carries every field (rules expression budget)", async () => {
  const sam = "sam@gmail.com";
  const mona = "mona@gmail.com";
  await seedRoleTeam({ [sam]: "FULL_ACCESS", [mona]: "MANAGER" });
  const path = `users/${ALICE_UID}/bookings/b_done_full`;
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc(path).set(
      validBookingPayload(ALICE_UID, {
        receiptNumber: "FS-26101",
        clientPhone2: "01101234567",
        occasionType: "زفاف",
        hasExplicitTime: true,
        deliveryDate: "2027-01-20",
        extrasSummary: "ألبوم",
        extrasTotal: 500,
        photographerName: "كارول",
        printCost: 100,
        photographerFee: 1500,
        pendingSync: false,
        syncedToSheet: true,
        deliveryStage: "EDITING",
        galleryLink: "",
        paymentHistory: "2026-12-01|4000|CASH",
        photographerPaid: false,
        venueLat: 30.05,
        venueLng: 31.23,
        venueRadiusMeters: 300,
        locationSessions: {},
        assignedEmails: ["carol@gmail.com"],
        crewFees: { "carol@gmail.com": 1500 },
        crewNote: "تصوير الزفة",
        status: "COMPLETED",
      })
    );
  });
  const at = () => new Date(Date.now() - 600);
  for (const [uid, email] of [["sam_uid", sam], ["mona_uid", mona]]) {
    const doc = testEnv.authenticatedContext(uid, { email, email_verified: true }).firestore().doc(path);
    await assertSucceeds(doc.update({ deliveryStage: "DELIVERED", galleryLink: "https://photos.example/x", updatedAt: at() }));
    await assertSucceeds(doc.update({ depositAmount: 5000, paymentHistory: "2026-12-01|4000|CASH;2026-12-20|1000|CASH", updatedAt: at() }));
    await assertSucceeds(doc.update({ photographerPaid: true, updatedAt: at() }));

    await assertFails(doc.update({ depositAmount: -1, updatedAt: at() }));
    await assertFails(doc.update({ deliveryStage: "LOST", updatedAt: at() }));
    await assertFails(doc.update({ venueLat: 500, updatedAt: at() }));
    await assertFails(doc.update({ photographerPaid: "yes", updatedAt: at() }));
    await assertFails(doc.update({ totalAmount: 1, updatedAt: at() }));
    await assertFails(doc.update({ clientName: "تغيير", updatedAt: at() }));
    await assertFails(doc.update({ status: "CANCELLED", updatedAt: at() }));
    await assertFails(doc.update({ followUpDone: true, updatedAt: new Date(Date.now() + 9e6) }));
    // Reopening is allowed on its own, and finishing again.
    await assertFails(doc.update({ status: "IN_PROGRESS", totalAmount: 1, updatedAt: at() }));
    await assertSucceeds(doc.update({ status: "IN_PROGRESS", updatedAt: at() }));
    await assertSucceeds(doc.update({ status: "COMPLETED", updatedAt: at() }));
  }
});

function validPaymentEntry(uid, email, overrides = {}) {
  return {
    bookingId: "b_assigned", receiptNumber: "FS-26001", clientName: "أحمد محمود", kind: "PAYMENT",
    amount: 500, before: 4000, after: 4500, method: "CASH", note: "", atMillis: Date.now(),
    source: "ANDROID", device: "Pixel", byUid: uid, byEmail: email, createdAt: serverTime(),
    ...overrides,
  };
}
const serverTime = () => require("firebase/compat/app").default.firestore.FieldValue.serverTimestamp();
const removeField = () => require("firebase/compat/app").default.firestore.FieldValue.delete();

const TEAM = { "mark@gmail.com": "MANAGER", "frank@gmail.com": "FULL_ACCESS", "carol@gmail.com": "PHOTOGRAPHER", "dave@gmail.com": "PHOTOGRAPHER" };
const aliceDb = () => testEnv.authenticatedContext(ALICE_UID, { email: "alice@gmail.com", email_verified: true }).firestore();

test("The payment ledger is added to by whoever runs the orders, in their own name, and never edited or deleted", async () => {
  await seedRoleTeam(TEAM);
  const entry = (id) => `users/${ALICE_UID}/payments/${id}`;
  const owner = aliceDb();
  const mark = memberDb("uid_mark", "mark@gmail.com");
  const carol = memberDb("uid_carol", "carol@gmail.com");
  await assertSucceeds(owner.doc(entry("p1")).set(validPaymentEntry(ALICE_UID, "alice@gmail.com")));
  await assertSucceeds(mark.doc(entry("p2")).set(validPaymentEntry("uid_mark", "mark@gmail.com", { kind: "CORRECTION", amount: -200, after: 3800 })));
  await assertSucceeds(mark.collection(`users/${ALICE_UID}/payments`).where("bookingId", "==", "b_assigned").get());
  // Not in someone else's name, not with a made-up time or field
  await assertFails(mark.doc(entry("p3")).set(validPaymentEntry(ALICE_UID, "alice@gmail.com")));
  await assertFails(mark.doc(entry("p3")).set(validPaymentEntry("uid_mark", "alice@gmail.com")));
  await assertFails(mark.doc(entry("p3")).set(validPaymentEntry("uid_mark", "mark@gmail.com", { createdAt: new Date(0) })));
  await assertFails(mark.doc(entry("p3")).set(validPaymentEntry("uid_mark", "mark@gmail.com", { amount: "500" })));
  await assertFails(mark.doc(entry("p3")).set(validPaymentEntry("uid_mark", "mark@gmail.com", { extra: 1 })));
  // Nobody rewrites history, not even the owner
  for (const db of [owner, mark]) {
    await assertFails(db.doc(entry("p1")).update({ amount: 1 }));
    await assertFails(db.doc(entry("p1")).set(validPaymentEntry(ALICE_UID, "alice@gmail.com", { amount: 1 })));
    await assertFails(db.doc(entry("p1")).delete());
  }
  // A photographer and a stranger neither read nor write it
  const eve = memberDb("uid_eve", "eve@gmail.com");
  for (const [db, uid, email] of [[carol, "uid_carol", "carol@gmail.com"], [eve, "uid_eve", "eve@gmail.com"]]) {
    await assertFails(db.doc(entry("p1")).get());
    await assertFails(db.collection(`users/${ALICE_UID}/payments`).get());
    await assertFails(db.doc(entry("p4")).set(validPaymentEntry(uid, email)));
  }
});

test("Whoever runs the orders records where a client came from; photographers and strangers never see it", async () => {
  await seedRoleTeam(TEAM);
  const at = (id) => `users/${ALICE_UID}/order_sources/${id}`;
  const source = (overrides = {}) => ({ userId: ALICE_UID, kind: "AD", campaign: "أفراح الشتا", updatedAt: serverTime(), ...overrides });
  const owner = aliceDb();
  const mark = memberDb("uid_mark", "mark@gmail.com");
  await assertSucceeds(owner.doc(at("b1")).set(source()));
  await assertSucceeds(mark.doc(at("b1")).set(source({ kind: "REFERRAL", campaign: "" })));
  await assertSucceeds(memberDb("uid_frank", "frank@gmail.com").doc(at("sheet_FS-1")).set(source({ kind: "RETURNING", campaign: "" })));
  await assertSucceeds(mark.collection(`users/${ALICE_UID}/order_sources`).get());
  await assertFails(owner.doc(at("b2")).set(source({ kind: "TV" })));
  await assertFails(owner.doc(at("b2")).set(source({ campaign: "x".repeat(161) })));
  await assertFails(owner.doc(at("b2")).set(source({ clientName: "منى" })));
  await assertFails(owner.doc(at("b2")).set(source({ userId: "uid_mark" })));
  await assertFails(owner.doc(at("b2")).set(source({ updatedAt: new Date(0) })));
  for (const db of [memberDb("uid_carol", "carol@gmail.com"), memberDb("uid_eve", "eve@gmail.com")]) {
    await assertFails(db.doc(at("b1")).get());
    await assertFails(db.collection(`users/${ALICE_UID}/order_sources`).get());
    await assertFails(db.doc(at("b3")).set(source()));
    await assertFails(db.doc(at("b1")).delete());
  }
  await assertSucceeds(mark.doc(at("b1")).delete());
});

test("A payment and its ledger entry go through together on an order that carries every field (rules expression budget)", async () => {
  await seedRoleTeam(TEAM);
  await seedFullBooking();
  for (const [db, uid, email] of [[aliceDb(), ALICE_UID, "alice@gmail.com"], [memberDb("uid_mark", "mark@gmail.com"), "uid_mark", "mark@gmail.com"]]) {
    await assertSucceeds(db.runTransaction(async (tx) => {
      const order = db.doc(`users/${ALICE_UID}/bookings/b_full`);
      const entry = db.doc(`users/${ALICE_UID}/payments/pay_${uid}`);
      await tx.get(order);
      await tx.get(entry);
      tx.set(entry, validPaymentEntry(uid, email, { bookingId: "b_full" }));
      tx.update(order, {
        depositAmount: 7000, paymentMethod: "CASH", paymentHistory: `${Date.now()}|500|CASH|x|pay_${uid}`,
        status: "CONFIRMED", pendingSync: false, syncedToSheet: false, updatedAt: serverTime(),
      });
    }));
  }
});

test("The sheet password and the join token in settings/private are for the owner and full access only", async () => {
  await seedRoleTeam(TEAM);
  const path = `users/${ALICE_UID}/settings/private`;
  const studio = `users/${ALICE_UID}/settings/studio`;
  const secrets = () => ({ googleSheetsSecret: "s3cret", teamLinkToken: "abcdef0123456789abcdef0123456789", updatedAt: serverTime() });
  const owner = aliceDb();
  const mark = memberDb("uid_mark", "mark@gmail.com");
  const frank = memberDb("uid_frank", "frank@gmail.com");
  const carol = memberDb("uid_carol", "carol@gmail.com");
  // Only the owner moves them there, taking them out of the settings everyone in the office reads
  await assertFails(frank.doc(path).set(secrets()));
  await assertFails(mark.doc(path).set(secrets()));
  const move = owner.batch();
  move.set(owner.doc(path), secrets());
  move.update(owner.doc(studio), { googleSheetsSecret: "", teamLinkToken: "", secretsPrivate: true, updatedAt: serverTime() });
  await assertSucceeds(move.commit());
  await assertSucceeds(frank.doc(path).get());
  for (const db of [mark, carol, memberDb("uid_eve", "eve@gmail.com")]) {
    await assertFails(db.doc(path).get());
    await assertFails(db.collection(`users/${ALICE_UID}/settings`).get());
    await assertFails(db.doc(path).update({ googleSheetsSecret: "x", updatedAt: serverTime() }));
  }
  await assertSucceeds(mark.doc(studio).get());
  // Full access keeps the sheet password up to date but does not choose the join token
  await assertSucceeds(frank.doc(path).update({ googleSheetsSecret: "new", updatedAt: serverTime() }));
  await assertFails(frank.doc(path).update({ teamLinkToken: "0000000000000000", updatedAt: serverTime() }));
  await assertFails(frank.doc(studio).update({ secretsPrivate: false, updatedAt: serverTime() }));
  await assertFails(frank.doc(path).delete());
  await assertSucceeds(frank.doc(studio).update({ studioPhone: "0100", updatedAt: serverTime() }));
  // Joining now goes by the private token; the old one stopped working
  const join = async (uid, email, token) => {
    const db = memberDb(uid, email);
    const batch = db.batch();
    batch.set(db.doc(`users/${ALICE_UID}/members/${email}`), {
      ownerUid: ALICE_UID, ownerEmail: "alice@gmail.com", memberEmail: email, label: "x", role: "PHOTOGRAPHER",
      active: true, linkToken: token, createdAt: serverTime(), updatedAt: serverTime(),
    });
    return batch.commit();
  };
  await assertFails(join("uid_new", "new@gmail.com", "0123456789abcdef0123456789abcdef"));
  await assertSucceeds(join("uid_new", "new@gmail.com", "abcdef0123456789abcdef0123456789"));
  // Then the member's own app takes the token off the record that managers can read, and nothing else
  const fresh = memberDb("uid_new", "new@gmail.com");
  const record = `users/${ALICE_UID}/members/new@gmail.com`;
  await assertFails(fresh.doc(record).update({ linkToken: removeField(), role: "MANAGER", updatedAt: serverTime() }));
  await assertFails(carol.doc(record).update({ linkToken: removeField(), updatedAt: serverTime() }));
  await assertSucceeds(fresh.doc(record).update({ linkToken: removeField(), updatedAt: serverTime() }));
});

test("A photographer cannot reach another photographer's work, any price, or a higher role", async () => {
  await seedRoleTeam(TEAM);
  await seedAssignments();
  const carol = memberDb("uid_carol", "carol@gmail.com");
  const u = `users/${ALICE_UID}`;
  const later = () => ({ updatedAt: serverTime() });
  // Another member's order
  await assertFails(carol.doc(`${u}/assignments/b_other__dave`).get());
  await assertFails(carol.collection(`${u}/assignments`).get());
  await assertFails(carol.doc(`${u}/assignments/b_other__dave`).update({ status: "DONE", ...later() }));
  // Amounts
  await assertFails(carol.doc(`${u}/bookings/b_assigned`).get());
  await assertFails(carol.doc(`${u}/bookings/b_assigned`).update({ depositAmount: 0, ...later() }));
  await assertFails(carol.doc(`${u}/bookings/b_assigned`).update({ totalAmount: 1, ...later() }));
  await assertFails(carol.doc(`${u}/assignments/b_assigned__carol`).update({ fee: 9999, ...later() }));
  await assertFails(carol.doc(`${u}/assignments/b_assigned__carol`).update({ feePaid: true, ...later() }));
  await assertFails(carol.doc(`${u}/expenses/e1`).get());
  await assertFails(carol.doc(`${u}/packages/p1`).update({ price: 1, ...later() }));
  // Team secrets
  await assertFails(carol.doc(`${u}/settings/studio`).get());
  await assertFails(carol.doc(`${u}/settings/private`).get());
  // A higher role, for themselves or a friend
  for (const role of ["MANAGER", "FULL_ACCESS"]) {
    await assertFails(carol.doc(`${u}/members/carol@gmail.com`).update({ role, ...later() }));
    await assertFails(carol.doc(`studio_access/carol@gmail.com`).set({ ownerUid: ALICE_UID, ownerEmail: "alice@gmail.com", memberEmail: "carol@gmail.com", studioName: "x", role, active: true, createdAt: serverTime(), updatedAt: serverTime() }));
  }
  const mark = memberDb("uid_mark", "mark@gmail.com");
  await assertFails(mark.doc(`${u}/members/mark@gmail.com`).update({ role: "FULL_ACCESS", ...later() }));
  await assertFails(mark.doc(`${u}/members/carol@gmail.com`).update({ role: "MANAGER", ...later() }));
  await assertFails(mark.doc(`${u}/packages/p1`).update({ price: 1, ...later() }));
});
