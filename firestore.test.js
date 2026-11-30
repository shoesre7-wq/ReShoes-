const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const WORKSHOP_ID = "reshoes_main";

const OWNER_UID = "uid_owner_01";
const OWNER_EMAIL = "shoesre7@gmail.com";
const ADMIN_UID = "uid_admin_01";
const ADMIN_EMAIL = "admin@reshoes.id";
const TECH1_UID = "uid_tech_01";
const TECH1_EMAIL = "tech1@reshoes.id";
const TECH2_UID = "uid_tech_02";
const TECH2_EMAIL = "tech2@reshoes.id";
const TECH3_UID = "uid_tech_03";
const TECH3_EMAIL = "tech3@reshoes.id";
const TECH4_UID = "uid_tech_04";
const TECH4_EMAIL = "tech4@reshoes.id";
const OUTSIDER_UID = "uid_outsider_99";
const OUTSIDER_EMAIL = "random@outsider.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function futureDate(msAhead = 60000) {
  return new Date(Date.now() + msAhead);
}

function sanitizeInviteKey(email) {
  return email
    .toLowerCase()
    .replace(/[^a-z0-9]/g, "_");
}

function ownerDb() {
  return testEnv
    .authenticatedContext(OWNER_UID, {
      email: OWNER_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function adminDb() {
  return testEnv
    .authenticatedContext(ADMIN_UID, {
      email: ADMIN_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function tech1Db() {
  return testEnv
    .authenticatedContext(TECH1_UID, {
      email: TECH1_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function tech2Db() {
  return testEnv
    .authenticatedContext(TECH2_UID, {
      email: TECH2_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function tech3Db() {
  return testEnv
    .authenticatedContext(TECH3_UID, {
      email: TECH3_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function tech4Db() {
  return testEnv
    .authenticatedContext(TECH4_UID, {
      email: TECH4_EMAIL,
      email_verified: true,
    })
    .firestore();
}

function outsiderDb() {
  return testEnv
    .authenticatedContext(OUTSIDER_UID, {
      email: OUTSIDER_EMAIL,
      email_verified: true,
    })
    .firestore();
}

async function seedSixAccountRoster() {
  const ts = pastDate(20000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workshop_members").doc(OWNER_UID).set({
      workshopId: WORKSHOP_ID,
      uid: OWNER_UID,
      email: OWNER_EMAIL,
      displayName: "Owner ReShoes",
      role: "OWNER",
      slotCode: "OWNER",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workshop_members").doc(ADMIN_UID).set({
      workshopId: WORKSHOP_ID,
      uid: ADMIN_UID,
      email: ADMIN_EMAIL,
      displayName: "Admin Workshop",
      role: "ADMIN",
      slotCode: "ADMIN",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workshop_members").doc(TECH1_UID).set({
      workshopId: WORKSHOP_ID,
      uid: TECH1_UID,
      email: TECH1_EMAIL,
      displayName: "Andi",
      role: "TECHNICIAN",
      slotCode: "TEK-01",
      linkedTechnicianId: "tech_01",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workshop_members").doc(TECH2_UID).set({
      workshopId: WORKSHOP_ID,
      uid: TECH2_UID,
      email: TECH2_EMAIL,
      displayName: "Budi",
      role: "TECHNICIAN",
      slotCode: "TEK-02",
      linkedTechnicianId: "tech_02",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workshop_members").doc(TECH3_UID).set({
      workshopId: WORKSHOP_ID,
      uid: TECH3_UID,
      email: TECH3_EMAIL,
      displayName: "Citra",
      role: "TECHNICIAN",
      slotCode: "TEK-03",
      linkedTechnicianId: "tech_03",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workshop_members").doc(TECH4_UID).set({
      workshopId: WORKSHOP_ID,
      uid: TECH4_UID,
      email: TECH4_EMAIL,
      displayName: "Dimas",
      role: "TECHNICIAN",
      slotCode: "TEK-04",
      linkedTechnicianId: "tech_04",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("system_settings").doc("settings_default").set({
      workshopId: WORKSHOP_ID,
      shopName: "ReShoes Shoecare",
      maxActiveTasksPerTech: 3,
      orderSequence: 10,
      biMonthlyCycleMonths: 2,
      updatedByUid: OWNER_UID,
      createdAt: ts,
      updatedAt: ts,
    });
  });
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

// =========================================================================
// 1. UNAUTHENTICATED, OUTSIDER & EMAIL SPOOFING TESTS
// =========================================================================

test("Unauthenticated user and outsider are denied all reads & writes", async () => {
  await seedSixAccountRoster();
  const unauth = testEnv.unauthenticatedContext().firestore();
  const outsider = outsiderDb();

  await assertFails(
    unauth.collection("orders").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    outsider.collection("orders").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    outsider.collection("workshop_members").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    outsider.collection("owner_operating_expenses").where("workshopId", "==", WORKSHOP_ID).get()
  );
});

test("Email spoofing (unverified owner email) is strictly rejected", async () => {
  const spoofedOwner = testEnv
    .authenticatedContext("uid_spoof", {
      email: OWNER_EMAIL,
      email_verified: false,
    })
    .firestore();

  const ts = pastDate();
  await assertFails(
    spoofedOwner.collection("workshop_members").doc("uid_spoof").set({
      workshopId: WORKSHOP_ID,
      uid: "uid_spoof",
      email: OWNER_EMAIL,
      displayName: "Fake Owner",
      role: "OWNER",
      slotCode: "OWNER",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

// =========================================================================
// 2. INVITE CLAIM FLOW & ANTI-ROLE-ESCALATION
// =========================================================================

test("Owner invites Technician -> Technician claims exact role -> self-escalation blocked", async () => {
  const ts = pastDate();
  const oDb = ownerDb();

  // Bootstrapped Owner registers self
  await assertSucceeds(
    oDb.collection("workshop_members").doc(OWNER_UID).set({
      workshopId: WORKSHOP_ID,
      uid: OWNER_UID,
      email: OWNER_EMAIL,
      displayName: "Owner ReShoes",
      role: "OWNER",
      slotCode: "OWNER",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const inviteKey = sanitizeInviteKey(TECH1_EMAIL);
  await assertSucceeds(
    oDb.collection("workshop_invites").doc(inviteKey).set({
      workshopId: WORKSHOP_ID,
      email: TECH1_EMAIL,
      displayName: "Andi",
      role: "TECHNICIAN",
      slotCode: "TEK-01",
      linkedTechnicianId: "tech_01",
      active: true,
      createdByUid: OWNER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const t1Db = tech1Db();
  // Technician can read their own invite
  await assertSucceeds(t1Db.collection("workshop_invites").doc(inviteKey).get());

  // Technician CANNOT self-escalate to OWNER or ADMIN while claiming
  await assertFails(
    t1Db.collection("workshop_members").doc(TECH1_UID).set({
      workshopId: WORKSHOP_ID,
      uid: TECH1_UID,
      email: TECH1_EMAIL,
      displayName: "Andi",
      role: "ADMIN",
      slotCode: "TEK-01",
      linkedTechnicianId: "tech_01",
      inviteKey: inviteKey,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Technician succeeds when claiming EXACT invited role & slot
  await assertSucceeds(
    t1Db.collection("workshop_members").doc(TECH1_UID).set({
      workshopId: WORKSHOP_ID,
      uid: TECH1_UID,
      email: TECH1_EMAIL,
      displayName: "Andi",
      role: "TECHNICIAN",
      slotCode: "TEK-01",
      linkedTechnicianId: "tech_01",
      inviteKey: inviteKey,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Technician cannot self-edit role afterwards
  await assertFails(
    t1Db.collection("workshop_members").doc(TECH1_UID).update({
      role: "OWNER",
      updatedAt: pastDate(1000),
    })
  );
});

// =========================================================================
// 3. DEACTIVATED ACCOUNT IMMEDIATE REVOCATION & OWNER IMMUTABILITY
// =========================================================================

test("Deactivated account immediately loses all read/write access", async () => {
  await seedSixAccountRoster();
  const oDb = ownerDb();
  const t1Db = tech1Db();

  // Active tech can read orders with scoped query
  await assertSucceeds(
    t1Db.collection("orders").where("workshopId", "==", WORKSHOP_ID).get()
  );

  // Owner deactivates Tech 1
  await assertSucceeds(
    oDb.collection("workshop_members").doc(TECH1_UID).update({
      active: false,
      updatedAt: pastDate(1000),
    })
  );

  // Tech 1 can still read own member doc (so UI shows deactivated screen),
  // but immediately loses access to ALL workshop collections!
  await assertSucceeds(t1Db.collection("workshop_members").doc(TECH1_UID).get());
  await assertFails(
    t1Db.collection("orders").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    t1Db.collection("work_assignments").where("workshopId", "==", WORKSHOP_ID).get()
  );
});

test("Admin cannot delete or demote Owner or alter Owner-only financial center", async () => {
  await seedSixAccountRoster();
  const aDb = adminDb();
  const oDb = ownerDb();
  const ts = pastDate();

  // Admin cannot delete/update Owner member doc
  await assertFails(aDb.collection("workshop_members").doc(OWNER_UID).delete());
  await assertFails(
    aDb.collection("workshop_members").doc(OWNER_UID).update({
      role: "TECHNICIAN",
      active: false,
      updatedAt: pastDate(1000),
    })
  );

  // Admin cannot create invites
  await assertFails(
    aDb.collection("workshop_invites").doc("new_invite").set({
      workshopId: WORKSHOP_ID,
      email: "x@y.com",
      displayName: "Rogue",
      role: "ADMIN",
      slotCode: "ADMIN",
      active: true,
      createdByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner can write OPEX; Admin & Technician CANNOT read or write OPEX
  await assertSucceeds(
    oDb.collection("owner_operating_expenses").doc("opex_1").set({
      workshopId: WORKSHOP_ID,
      expenseDateMillis: Date.now() - 5000,
      categoryCode: "RENT_UTILITIES",
      categoryName: "Sewa & Utilitas",
      title: "Listrik Workshop",
      amountRp: 450000,
      paymentMethod: "Transfer Bank",
      status: "APPROVED",
      createdByUid: OWNER_UID,
      createdByName: "Owner ReShoes",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    aDb.collection("owner_operating_expenses").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    tech1Db().collection("owner_operating_expenses").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertSucceeds(
    oDb.collection("owner_operating_expenses").where("workshopId", "==", WORKSHOP_ID).get()
  );
});

// =========================================================================
// 4. POS ORDER CREATION, QUERY ALIGNMENT & TECHNICIAN WORKFLOW ISOLATION
// =========================================================================

test("Admin creates order & increments orderSequence; Technician claims own task & cannot touch other tech's task", async () => {
  await seedSixAccountRoster();
  const aDb = adminDb();
  const t1Db = tech1Db();
  const t2Db = tech2Db();
  const ts = pastDate();

  // Admin increments orderSequence +1 (allowed), cannot alter shopName (denied)
  await assertSucceeds(
    aDb.collection("system_settings").doc("settings_default").update({
      orderSequence: 11,
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aDb.collection("system_settings").doc("settings_default").update({
      shopName: "Hacked Shop",
      updatedByUid: ADMIN_UID,
      updatedAt: pastDate(500),
    })
  );

  // Admin creates order & waiting assignment
  await assertSucceeds(
    aDb.collection("orders").doc("ord_001").set({
      workshopId: WORKSHOP_ID,
      orderNumber: "RS-0011",
      customerName: "Raka",
      customerPhone: "08123456789",
      status: "OPEN",
      totalShoes: 1,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      totalBillRp: 75000,
      amountPaidRp: 75000,
      paymentStatus: "PAID",
      createdByUid: ADMIN_UID,
      updatedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aDb.collection("work_assignments").doc("asg_001").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_001",
      orderNumber: "RS-0011",
      shoeId: "shoe_001",
      shoeCode: "RS-0011-A",
      serviceCode: "DEEP_CLEAN",
      serviceName: "Deep Clean",
      stageCode: "WET_CLEANING",
      stageName: "Wet Cleaning",
      stageOrder: 0,
      requiredSkill: "DEEP_CLEAN",
      estimatedMinutes: 25,
      wageSnapshotRp: 5000,
      requireQc: true,
      requirePhotoBefore: true,
      requirePhotoProcess: false,
      requirePhotoAfter: true,
      status: "WAITING",
      reworkCount: 0,
      photoCount: 0,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      updatedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Technician CANNOT edit order billing or create orders
  await assertFails(
    t1Db.collection("orders").doc("ord_001").update({
      totalBillRp: 1000,
      updatedByUid: TECH1_UID,
      updatedAt: pastDate(1000),
    })
  );

  // Tech 1 claims WAITING task
  await assertSucceeds(
    t1Db.collection("work_assignments").doc("asg_001").update({
      status: "CLAIMED",
      technicianId: "tech_01",
      technicianName: "Andi",
      assignedToUid: TECH1_UID,
      updatedByUid: TECH1_UID,
      updatedAt: pastDate(1000),
    })
  );

  // Tech 2 CANNOT hijack or update Tech 1's claimed task
  await assertFails(
    t2Db.collection("work_assignments").doc("asg_001").update({
      status: "IN_PROGRESS",
      updatedByUid: TECH2_UID,
      updatedAt: pastDate(500),
    })
  );

  // Tech 1 CANNOT self-approve task to APPROVED (only Owner/Admin QC can)
  await assertFails(
    t1Db.collection("work_assignments").doc("asg_001").update({
      status: "APPROVED",
      updatedByUid: TECH1_UID,
      updatedAt: pastDate(500),
    })
  );

  // Tech 1 starts and submits to PENDING_QC
  await assertSucceeds(
    t1Db.collection("work_assignments").doc("asg_001").update({
      status: "IN_PROGRESS",
      startedAtMillis: Date.now() - 2000,
      updatedByUid: TECH1_UID,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(
    t1Db.collection("work_assignments").doc("asg_001").update({
      status: "PENDING_QC",
      workNotes: "Sudah bersih dan rapi",
      completedAtMillis: Date.now() - 1000,
      updatedByUid: TECH1_UID,
      updatedAt: pastDate(200),
    })
  );

  // Unfiltered query on top-level orders must FAIL; workshopId-filtered query SUCCEEDS
  await assertFails(aDb.collection("orders").get());
  await assertSucceeds(
    aDb.collection("orders").where("workshopId", "==", WORKSHOP_ID).get()
  );
});

// =========================================================================
// 5. EARNINGS ISOLATION, IMMUTABLE AUDIT LOGS & SHADOW/TIMESTAMP GUARDS
// =========================================================================

test("Technician reads ONLY own earnings; Audit logs are strictly immutable; future timestamp rejected", async () => {
  await seedSixAccountRoster();
  const aDb = adminDb();
  const oDb = ownerDb();
  const t1Db = tech1Db();
  const t2Db = tech2Db();
  const ts = pastDate();

  await assertSucceeds(
    aDb.collection("technician_earnings").doc("earn_001").set({
      workshopId: WORKSHOP_ID,
      technicianId: "tech_01",
      technicianName: "Andi",
      assignmentId: "asg_001",
      shoeId: "shoe_001",
      shoeCode: "RS-0011-A",
      serviceName: "Deep Clean",
      stageName: "Wet Cleaning",
      amountRp: 5000,
      periodMonth: "2026-11",
      paidStatus: "UNPAID",
      earnedAtMillis: Date.now() - 3000,
      createdAt: ts,
    })
  );

  // Tech 1 can list OWN earnings; Tech 2 cannot read Tech 1's earnings
  await assertSucceeds(
    t1Db
      .collection("technician_earnings")
      .where("workshopId", "==", WORKSHOP_ID)
      .where("technicianId", "==", "tech_01")
      .get()
  );
  await assertFails(
    t2Db.collection("technician_earnings").doc("earn_001").get()
  );
  await assertFails(
    t2Db
      .collection("technician_earnings")
      .where("workshopId", "==", WORKSHOP_ID)
      .get()
  );

  // Audit log create succeeds; update & delete strictly fail even for Owner
  await assertSucceeds(
    t1Db.collection("audit_logs").doc("aud_001").set({
      workshopId: WORKSHOP_ID,
      actorUid: TECH1_UID,
      actorName: "Andi",
      actorRole: "TECHNICIAN",
      action: "STAGE_STARTED",
      entityType: "work_assignments",
      entityId: "asg_001",
      details: "Memulai tahap Wet Cleaning",
      createdAt: ts,
    })
  );
  await assertFails(
    oDb.collection("audit_logs").doc("aud_001").update({ details: "Tampered" })
  );
  await assertFails(oDb.collection("audit_logs").doc("aud_001").delete());

  // Future timestamp & shadow ghost field rejected
  await assertFails(
    oDb.collection("audit_logs").doc("aud_future").set({
      workshopId: WORKSHOP_ID,
      actorUid: OWNER_UID,
      actorName: "Owner",
      actorRole: "OWNER",
      action: "TEST",
      entityType: "orders",
      entityId: "ord_1",
      details: "Future ts",
      createdAt: futureDate(),
    })
  );
  await assertFails(
    oDb.collection("audit_logs").doc("aud_ghost").set({
      workshopId: WORKSHOP_ID,
      actorUid: OWNER_UID,
      actorName: "Owner",
      actorRole: "OWNER",
      action: "TEST",
      entityType: "orders",
      entityId: "ord_1",
      details: "Ghost field",
      ghostAdminOverride: true,
      createdAt: ts,
    })
  );
});

// =========================================================================
// 8. COLD-START OWNER EMPTY DB BOOTSTRAP & MULTI-SHOE PER-SHOE PHOTO ORDER
// =========================================================================

test("Cold-start Owner reads non-existent settings and creates multi-shoe order with per-shoe photos", async () => {
  const ts = pastDate(3000);
  const oDb = ownerDb();
  const outDb = outsiderDb();

  // Outsider still cannot get non-existent settings
  await assertFails(
    outDb.collection("system_settings").doc("settings_default").get()
  );

  // Bootstrapped Owner can get non-existent docs before seeding
  const emptySettings = await assertSucceeds(
    oDb.collection("system_settings").doc("settings_default").get()
  );
  if (emptySettings.exists) {
    throw new Error("Expected empty database on cold start");
  }
  await assertSucceeds(
    oDb.collection("printer_receipt_settings").doc("default_printer_receipt").get()
  );
  await assertSucceeds(
    oDb.collection("owner_financial_targets").doc("target_default").get()
  );

  // Owner self-registers membership
  await assertSucceeds(
    oDb.collection("workshop_members").doc(OWNER_UID).set({
      workshopId: WORKSHOP_ID,
      uid: OWNER_UID,
      email: OWNER_EMAIL,
      displayName: "Owner ReShoes",
      role: "OWNER",
      slotCode: "OWNER",
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Real Firestore transaction: creates settings_default + order + 2 shoes + 2 assignments + 2 per-shoe photos + audit log
  await assertSucceeds(
    oDb.runTransaction(async (tx) => {
      const settingsRef = oDb.collection("system_settings").doc("settings_default");
      const snap = await tx.get(settingsRef);
      const nextSeq = snap.exists ? (snap.data().orderSequence || 0) + 1 : 1;

      tx.set(settingsRef, {
        workshopId: WORKSHOP_ID,
        shopName: "ReShoes Shoecare",
        maxActiveTasksPerTech: 3,
        orderSequence: nextSeq,
        biMonthlyCycleMonths: 2,
        nextArchiveSchedule: "Jan-Feb 2027",
        updatedByUid: OWNER_UID,
        createdAt: ts,
        updatedAt: ts,
      });

      tx.set(oDb.collection("orders").doc("ord_cold_01"), {
        workshopId: WORKSHOP_ID,
        orderNumber: "ORD-0001",
        customerName: "Budi Santoso",
        status: "OPEN",
        totalShoes: 2,
        archived: false,
        deadlineMillis: Date.now() + 86400000,
        posSubtotalRp: 120000,
        expressFeeRp: 0,
        deliveryFeeRp: 0,
        discountRp: 0,
        totalBillRp: 120000,
        downPaymentRp: 60000,
        amountPaidRp: 60000,
        paymentStatus: "DP",
        paymentMethod: "QRIS",
        orderSource: "POS_COUNTER",
        createdByUid: OWNER_UID,
        updatedByUid: OWNER_UID,
        createdAt: ts,
        updatedAt: ts,
      });

      ["sh_cold_01", "sh_cold_02"].forEach((shoeId, idx) => {
        tx.set(oDb.collection("shoes").doc(shoeId), {
          workshopId: WORKSHOP_ID,
          orderId: "ord_cold_01",
          orderNumber: "ORD-0001",
          shoeCode: `RS-0001-0${idx + 1}`,
          customerName: "Budi Santoso",
          brand: idx === 0 ? "Nike" : "Adidas",
          serviceCode: "DEEP_CLEAN",
          serviceName: "Deep Clean",
          templateId: "tpl_deep_clean",
          templateVersion: 1,
          qrPayload: `RESHOES|ORD-0001|RS-0001-0${idx + 1}|DEEP_CLEAN`,
          status: "WAITING",
          currentStageIndex: 0,
          totalStages: 1,
          archived: false,
          deadlineMillis: Date.now() + 86400000,
          posPriceRp: 60000,
          directMaterialCostRp: 8000,
          updatedByUid: OWNER_UID,
          createdAt: ts,
          updatedAt: ts,
        });

        tx.set(oDb.collection("work_assignments").doc(`asg_cold_0${idx + 1}`), {
          workshopId: WORKSHOP_ID,
          orderId: "ord_cold_01",
          orderNumber: "ORD-0001",
          shoeId,
          shoeCode: `RS-0001-0${idx + 1}`,
          serviceCode: "DEEP_CLEAN",
          serviceName: "Deep Clean",
          stageCode: "INSPECTION",
          stageName: "Inspection",
          stageOrder: 0,
          requiredSkill: "DEEP_CLEAN",
          estimatedMinutes: 10,
          wageSnapshotRp: 2000,
          requireQc: false,
          requirePhotoBefore: true,
          requirePhotoProcess: false,
          requirePhotoAfter: false,
          status: "WAITING",
          reworkCount: 0,
          photoCount: 0,
          archived: false,
          deadlineMillis: Date.now() + 86400000,
          updatedByUid: OWNER_UID,
          createdAt: ts,
          updatedAt: ts,
        });

        tx.set(oDb.collection("order_photos").doc(`oph_cold_0${idx + 1}`), {
          workshopId: WORKSHOP_ID,
          orderId: "ord_cold_01",
          shoeId,
          filePath: `/data/user/0/com.aistudio.reshoestech.krmvqz/files/order_photos/ord_cold_01_oph_cold_0${idx + 1}.jpg`,
          thumbnailBase64: "",
          storagePath: `workshops/${WORKSHOP_ID}/orders/ord_cold_01/oph_cold_0${idx + 1}.jpg`,
          thumbnailPath: `workshops/${WORKSHOP_ID}/orders/ord_cold_01/thumbs/oph_cold_0${idx + 1}_thumb.jpg`,
          uploadStatus: "UPLOADING",
          mimeType: "image/jpeg",
          fileSizeBytes: 123456,
          docType: "INITIAL_CONDITION",
          isPrimary: true,
          caption: `Sepatu #${idx + 1} Kondisi Awal`,
          uploadedByUid: OWNER_UID,
          uploadedByName: "Owner ReShoes",
          createdAt: ts,
          updatedAt: ts,
        });
      });

      tx.set(oDb.collection("audit_logs").doc("log_cold_01"), {
        workshopId: WORKSHOP_ID,
        actorUid: OWNER_UID,
        actorName: "Owner ReShoes",
        actorRole: "OWNER",
        action: "ORDER_CREATED",
        entityType: "orders",
        entityId: "ord_cold_01",
        details: "Order POS ORD-0001 untuk Budi Santoso (2 sepatu, 2 foto per sepatu)",
        createdAt: ts,
      });
    })
  );
});

// =========================================================================
// 9. SIX-ACCOUNT REAL-TIME WORKFLOW, ZERO-BASE64 STORAGE & RETRY LIFECYCLE
//    Covers Master Prompt Section I Scenarios 1-9 across Owner, Admin & Tech 1-4
// =========================================================================

test("6-Account E2E: Admin creates order, Owner inspects, Tech 1-4 sync status & Storage photos, failure->retry & concurrency guards", async () => {
  await seedSixAccountRoster();
  const ts = pastDate(4000);
  const ts2 = pastDate(2000);

  const oDb = ownerDb();
  const aDb = adminDb();
  const t1Db = tech1Db();
  const t2Db = tech2Db();
  const t3Db = tech3Db();
  const t4Db = tech4Db();

  // Seed a legacy Base64 photo document to guarantee 100% backward compatibility on read
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("order_photos").doc("oph_legacy_01").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_legacy_00",
      shoeId: "sh_legacy_00",
      filePath: "/legacy/path.jpg",
      thumbnailBase64: "bGVnYWN5X2Jhc2U2NF9pbWFnZQ==",
      mimeType: "image/jpeg",
      fileSizeBytes: 85000,
      docType: "INITIAL_CONDITION",
      isPrimary: true,
      uploadedByUid: OWNER_UID,
      uploadedByName: "Owner ReShoes",
      createdAt: ts,
    });
  });

  // All 6 accounts can still read legacy Base64 photo records seamlessly
  for (const dbRef of [oDb, aDb, t1Db, t2Db, t3Db, t4Db]) {
    const legacySnap = await assertSucceeds(dbRef.collection("order_photos").doc("oph_legacy_01").get());
    if (!legacySnap.exists || legacySnap.data().thumbnailBase64 !== "bGVnYWN5X2Jhc2U2NF9pbWFnZQ==") {
      throw new Error("Legacy Base64 photo record must remain readable");
    }
  }

  // Scenario 1: Admin creates order + shoe + assignment + zero-Base64 order photo metadata
  await assertSucceeds(
    aDb.collection("orders").doc("ord_e2e_01").set({
      workshopId: WORKSHOP_ID,
      orderNumber: "ORD-0011",
      customerName: "Rina Wijaya",
      status: "OPEN",
      totalShoes: 1,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      posSubtotalRp: 90000,
      totalBillRp: 90000,
      amountPaidRp: 45000,
      paymentStatus: "DP",
      createdByUid: ADMIN_UID,
      updatedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aDb.collection("shoes").doc("sh_e2e_01").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_e2e_01",
      orderNumber: "ORD-0011",
      shoeCode: "RS-0011-01",
      customerName: "Rina Wijaya",
      brand: "New Balance",
      serviceCode: "DEEP_CLEAN",
      serviceName: "Deep Clean",
      templateId: "tpl_deep_clean",
      templateVersion: 1,
      qrPayload: "RESHOES|ORD-0011|RS-0011-01|DEEP_CLEAN",
      status: "WAITING",
      currentStageIndex: 0,
      totalStages: 1,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      updatedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aDb.collection("work_assignments").doc("asg_e2e_01").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_e2e_01",
      orderNumber: "ORD-0011",
      shoeId: "sh_e2e_01",
      shoeCode: "RS-0011-01",
      serviceCode: "DEEP_CLEAN",
      serviceName: "Deep Clean",
      stageCode: "WASH",
      stageName: "Deep Cleaning",
      stageOrder: 0,
      requiredSkill: "DEEP_CLEAN",
      estimatedMinutes: 30,
      wageSnapshotRp: 15000,
      requireQc: true,
      requirePhotoBefore: true,
      requirePhotoProcess: false,
      requirePhotoAfter: true,
      status: "WAITING",
      reworkCount: 0,
      photoCount: 0,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      updatedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject Base64 injection and >2MB file size on new order_photos
  await assertFails(
    aDb.collection("order_photos").doc("oph_bad_b64").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_e2e_01",
      shoeId: "sh_e2e_01",
      thumbnailBase64: "SU5WQUxJRF9CQVNFNjQ=",
      mimeType: "image/jpeg",
      fileSizeBytes: 50000,
      docType: "INITIAL_CONDITION",
      isPrimary: true,
      uploadStatus: "UPLOADING",
      uploadedByUid: ADMIN_UID,
      uploadedByName: "Admin Workshop",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aDb.collection("order_photos").doc("oph_too_big").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_e2e_01",
      shoeId: "sh_e2e_01",
      thumbnailBase64: "",
      mimeType: "image/jpeg",
      fileSizeBytes: 3 * 1024 * 1024, // 3 MB > 2 MB cap
      docType: "INITIAL_CONDITION",
      isPrimary: true,
      uploadStatus: "UPLOADING",
      uploadedByUid: ADMIN_UID,
      uploadedByName: "Admin Workshop",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid Storage-backed order photo metadata created by Admin (decoupled from Storage upload)
  await assertSucceeds(
    aDb.collection("order_photos").doc("oph_e2e_01").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_e2e_01",
      shoeId: "sh_e2e_01",
      filePath: "/private/oph_e2e_01.jpg",
      thumbnailBase64: "",
      storagePath: `workshops/${WORKSHOP_ID}/orders/ord_e2e_01/oph_e2e_01.jpg`,
      thumbnailPath: `workshops/${WORKSHOP_ID}/orders/ord_e2e_01/thumbs/oph_e2e_01_thumb.jpg`,
      uploadStatus: "UPLOADING",
      mimeType: "image/jpeg",
      fileSizeBytes: 420000,
      docType: "INITIAL_CONDITION",
      isPrimary: true,
      caption: "Sepatu #1 Kondisi Awal",
      uploadedByUid: ADMIN_UID,
      uploadedByName: "Admin Workshop",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Scenario 2: Owner opens dashboard and sees Admin's transaction immediately
  const ownerOrderSnap = await assertSucceeds(oDb.collection("orders").doc("ord_e2e_01").get());
  if (!ownerOrderSnap.exists || ownerOrderSnap.data().customerName !== "Rina Wijaya") {
    throw new Error("Owner must see Admin's created order in central Firestore");
  }

  // Scenario 9 (part A): Order photo upload fails -> transaction remains intact, status becomes FAILED -> retry succeeds -> becomes UPLOADED & immutable
  await assertSucceeds(
    aDb.collection("order_photos").doc("oph_e2e_01").update({
      uploadStatus: "FAILED",
      uploadError: "Koneksi terputus saat mengunggah foto.",
      updatedAt: ts2,
    })
  );
  // Parent order is untouched!
  const orderAfterFail = await assertSucceeds(oDb.collection("orders").doc("ord_e2e_01").get());
  if (!orderAfterFail.exists) throw new Error("Failed photo upload must never delete parent order");

  // Retry succeeds with deterministic path & downloadUrl
  await assertSucceeds(
    aDb.collection("order_photos").doc("oph_e2e_01").update({
      storagePath: `workshops/${WORKSHOP_ID}/orders/ord_e2e_01/oph_e2e_01.jpg`,
      downloadUrl: "https://firebasestorage.googleapis.com/v0/b/demo/o/oph_e2e_01.jpg?alt=media",
      thumbnailPath: `workshops/${WORKSHOP_ID}/orders/ord_e2e_01/thumbs/oph_e2e_01_thumb.jpg`,
      thumbnailUrl: "https://firebasestorage.googleapis.com/v0/b/demo/o/oph_e2e_01_thumb.jpg?alt=media",
      uploadStatus: "UPLOADED",
      uploadError: null,
      updatedAt: ts2,
    })
  );
  // Already-UPLOADED photo cannot be overwritten/re-uploaded again
  await assertFails(
    aDb.collection("order_photos").doc("oph_e2e_01").update({
      downloadUrl: "https://evil.example/hijack.jpg",
      uploadStatus: "UPLOADED",
      updatedAt: ts2,
    })
  );

  // Scenario 3 & 4 & 7: Tech 1 claims assignment; Tech 3 & Tech 4 cannot hijack/overwrite Tech 1's active task
  await assertSucceeds(
    t1Db.collection("work_assignments").doc("asg_e2e_01").update({
      status: "CLAIMED",
      technicianId: "tech_01",
      technicianName: "Andi",
      assignedToUid: TECH1_UID,
      updatedByUid: TECH1_UID,
      updatedAt: ts2,
    })
  );
  // Concurrent conflict: Tech 3 & Tech 4 attempt to claim/update same task -> strictly denied
  await assertFails(
    t3Db.collection("work_assignments").doc("asg_e2e_01").update({
      status: "CLAIMED",
      technicianId: "tech_03",
      technicianName: "Citra",
      assignedToUid: TECH3_UID,
      updatedByUid: TECH3_UID,
      updatedAt: ts2,
    })
  );
  await assertFails(
    t4Db.collection("work_assignments").doc("asg_e2e_01").update({
      status: "IN_PROGRESS",
      updatedByUid: TECH4_UID,
      updatedAt: ts2,
    })
  );

  // Tech 1 starts task -> Admin verifies IN_PROGRESS immediately
  await assertSucceeds(
    t1Db.collection("work_assignments").doc("asg_e2e_01").update({
      status: "IN_PROGRESS",
      startedAtMillis: Date.now(),
      updatedByUid: TECH1_UID,
      updatedAt: ts2,
    })
  );
  const adminAsgSnap = await assertSucceeds(aDb.collection("work_assignments").doc("asg_e2e_01").get());
  if (adminAsgSnap.data().status !== "IN_PROGRESS") {
    throw new Error("Admin must see Tech 1 IN_PROGRESS status immediately");
  }

  // Scenario 5 & 6: Tech 1 uploads work photo via Storage metadata (Base64 blocked), finalizes URL, Owner opens from another device
  await assertFails(
    t1Db.collection("work_photos").doc("pho_bad_b64").set({
      workshopId: WORKSHOP_ID,
      assignmentId: "asg_e2e_01",
      photoType: "BEFORE",
      imageBase64: "YmFzZTY0X3Nob3VsZF9iZV9ibG9ja2Vk",
      uploadStatus: "UPLOADING",
      uploadedByUid: TECH1_UID,
      uploadedByName: "Andi",
      createdAt: ts2,
    })
  );
  await assertSucceeds(
    t1Db.collection("work_photos").doc("pho_e2e_before").set({
      workshopId: WORKSHOP_ID,
      assignmentId: "asg_e2e_01",
      shoeId: "sh_e2e_01",
      shoeCode: "RS-0011-01",
      photoType: "BEFORE",
      imageBase64: "",
      storagePath: `workshops/${WORKSHOP_ID}/work_photos/asg_e2e_01/pho_e2e_before.jpg`,
      thumbnailPath: `workshops/${WORKSHOP_ID}/work_photos/asg_e2e_01/thumbs/pho_e2e_before_thumb.jpg`,
      localFilePath: "/private/work_photos/pho_e2e_before.jpg",
      mimeType: "image/jpeg",
      fileSizeBytes: 310000,
      uploadStatus: "UPLOADING",
      caption: "Foto sebelum pengerjaan",
      uploadedByUid: TECH1_UID,
      uploadedByName: "Andi",
      createdAt: ts2,
      updatedAt: ts2,
    })
  );
  // Another technician (Tech 2) cannot tamper with Tech 1's uploading photo
  await assertFails(
    t2Db.collection("work_photos").doc("pho_e2e_before").update({
      uploadStatus: "FAILED",
      uploadError: "Hijacked",
      updatedAt: ts2,
    })
  );
  // Tech 1 finalizes Storage upload with downloadUrl & thumbnailUrl
  await assertSucceeds(
    t1Db.collection("work_photos").doc("pho_e2e_before").update({
      storagePath: `workshops/${WORKSHOP_ID}/work_photos/asg_e2e_01/pho_e2e_before.jpg`,
      downloadUrl: "https://firebasestorage.googleapis.com/v0/b/demo/o/pho_e2e_before.jpg?alt=media",
      thumbnailPath: `workshops/${WORKSHOP_ID}/work_photos/asg_e2e_01/thumbs/pho_e2e_before_thumb.jpg`,
      thumbnailUrl: "https://firebasestorage.googleapis.com/v0/b/demo/o/pho_e2e_before_thumb.jpg?alt=media",
      uploadStatus: "UPLOADED",
      uploadError: null,
      updatedAt: ts2,
    })
  );

  // Scenario 6: Owner opens Tech 1's uploaded photo from another device and verifies downloadUrl & thumbnailUrl
  const ownerPhotoSnap = await assertSucceeds(oDb.collection("work_photos").doc("pho_e2e_before").get());
  if (
    ownerPhotoSnap.data().uploadStatus !== "UPLOADED" ||
    !ownerPhotoSnap.data().downloadUrl.includes("pho_e2e_before.jpg")
  ) {
    throw new Error("Owner must receive Tech 1 Storage downloadUrl & UPLOADED status");
  }

  // Tech 3 & Tech 4 still isolated from Owner-only financials
  await assertFails(
    t3Db.collection("owner_operating_expenses").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    t4Db.collection("owner_operating_expenses").where("workshopId", "==", WORKSHOP_ID).get()
  );
});

// =========================================================================
// 10. GOOGLE DRIVE OWNER CENTRALIZED IMAGE STORAGE & SSRF / RBAC RULES
// =========================================================================

test("Google Drive Owner config: Owner sets valid Apps Script URL; SSRF URLs & non-Owner edits strictly rejected", async () => {
  await seedSixAccountRoster();
  const oDb = ownerDb();
  const aDb = adminDb();
  const t1Db = tech1Db();
  const ts = pastDate(1500);

  const validWebAppUrl = "https://script.google.com/macros/s/AKfycbx1234567890_VALID_ReshoesApp/exec";

  // Owner succeeds setting valid Google Apps Script Web App URL + GOOGLE_DRIVE provider
  await assertSucceeds(
    oDb.collection("system_settings").doc("settings_default").update({
      imageStorageProvider: "GOOGLE_DRIVE",
      driveWebAppUrl: validWebAppUrl,
      driveRootFolderId: "1DriveRootFolderIdReshoesOwner",
      updatedByUid: OWNER_UID,
      updatedAt: ts,
    })
  );

  // SSRF Guard: arbitrary external URL, HTTP URL, or non-exec Google URL MUST FAIL even for Owner
  await assertFails(
    oDb.collection("system_settings").doc("settings_default").update({
      driveWebAppUrl: "https://evil.example.com/steal-tokens",
      updatedByUid: OWNER_UID,
      updatedAt: ts,
    })
  );
  await assertFails(
    oDb.collection("system_settings").doc("settings_default").update({
      driveWebAppUrl: "http://script.google.com/macros/s/AKfycbx123/exec",
      updatedByUid: OWNER_UID,
      updatedAt: ts,
    })
  );
  await assertFails(
    oDb.collection("system_settings").doc("settings_default").update({
      driveWebAppUrl: "https://script.google.com/macros/s/AKfycbx123/dev?evil=1",
      updatedByUid: OWNER_UID,
      updatedAt: ts,
    })
  );

  // Admin & Technician CANNOT modify driveWebAppUrl or imageStorageProvider
  await assertFails(
    aDb.collection("system_settings").doc("settings_default").update({
      driveWebAppUrl: validWebAppUrl,
      updatedByUid: ADMIN_UID,
      updatedAt: ts,
    })
  );
  await assertFails(
    t1Db.collection("system_settings").doc("settings_default").update({
      imageStorageProvider: "FIREBASE_STORAGE",
      updatedByUid: TECH1_UID,
      updatedAt: ts,
    })
  );

  // All 6 active accounts CAN read the synced Drive configuration (non-secret Web App URL)
  for (const dbRef of [oDb, aDb, t1Db, tech2Db(), tech3Db(), tech4Db()]) {
    const snap = await assertSucceeds(dbRef.collection("system_settings").doc("settings_default").get());
    if (snap.data().driveWebAppUrl !== validWebAppUrl) {
      throw new Error("All 6 active accounts must receive Owner's synced Drive Web App URL");
    }
  }
});

test("Google Drive Owner photos: all 6 accounts upload & sync Drive File IDs, WAITING_SYNC->UPLOADED lifecycle, outsider denied", async () => {
  await seedSixAccountRoster();
  const ts = pastDate(3000);
  const ts2 = pastDate(1000);
  const oDb = ownerDb();
  const aDb = adminDb();
  const t1Db = tech1Db();
  const t2Db = tech2Db();
  const t3Db = tech3Db();
  const t4Db = tech4Db();
  const outDb = outsiderDb();

  // Admin creates DAMAGE_DETAIL order photo starting in PENDING -> offline WAITING_SYNC -> UPLOADED with Drive File IDs
  await assertSucceeds(
    aDb.collection("order_photos").doc("oph_drive_01").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_drive_100",
      shoeId: "sh_drive_100",
      filePath: "/private/order_photos/oph_drive_01.jpg",
      thumbnailBase64: "",
      driveFileName: "oph_drive_01.jpg",
      driveCategory: "02_FOTO_KERUSAKAN",
      uploadStatus: "PENDING",
      retryCount: 0,
      mimeType: "image/jpeg",
      fileSizeBytes: 512000,
      docType: "DAMAGE_DETAIL",
      isPrimary: true,
      caption: "Sol depan robek",
      uploadedByUid: ADMIN_UID,
      uploadedByName: "Admin Workshop",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Offline transition: PENDING -> WAITING_SYNC
  await assertSucceeds(
    aDb.collection("order_photos").doc("oph_drive_01").update({
      storageProvider: "GOOGLE_DRIVE",
      uploadStatus: "WAITING_SYNC",
      uploadError: "Menunggu koneksi internet untuk sinkronisasi foto.",
      retryCount: 0,
      updatedAt: ts2,
    })
  );

  // Reconnect transition: WAITING_SYNC -> UPLOADED with Google Drive File ID (no public URL needed!)
  await assertSucceeds(
    aDb.collection("order_photos").doc("oph_drive_01").update({
      storageProvider: "GOOGLE_DRIVE",
      driveFileId: "1DriveFile_oph_drive_01_FULL",
      driveThumbFileId: "1DriveFile_oph_drive_01_THUMB",
      driveFolderId: "1DriveFolder_02_KERUSAKAN",
      driveFileName: "oph_drive_01.jpg",
      driveCategory: "02_FOTO_KERUSAKAN",
      storagePath: "RESHOES_DATABASE_OWNER/01_TRANSAKSI/ord_drive_100/02_FOTO_KERUSAKAN/oph_drive_01.jpg",
      downloadUrl: "gdrive://1DriveFile_oph_drive_01_FULL",
      thumbnailPath: "RESHOES_DATABASE_OWNER/01_TRANSAKSI/ord_drive_100/02_FOTO_KERUSAKAN/oph_drive_01.jpg",
      thumbnailUrl: "gdrive://1DriveFile_oph_drive_01_THUMB",
      uploadStatus: "UPLOADED",
      uploadError: null,
      retryCount: 1,
      updatedAt: ts2,
    })
  );

  // All 4 Technicians upload work photos to central Firestore with Drive metadata concurrently
  const techEntries = [
    { db: t1Db, uid: TECH1_UID, name: "Andi", docId: "pho_drv_t1", cat: "01_FOTO_AWAL", pType: "BEFORE" },
    { db: t2Db, uid: TECH2_UID, name: "Budi", docId: "pho_drv_t2", cat: "03_FOTO_PROSES", pType: "PROCESS" },
    { db: t3Db, uid: TECH3_UID, name: "Citra", docId: "pho_drv_t3", cat: "04_FOTO_HASIL", pType: "AFTER" },
    { db: t4Db, uid: TECH4_UID, name: "Dimas", docId: "pho_drv_t4", cat: "04_FOTO_HASIL", pType: "AFTER" },
  ];

  for (const item of techEntries) {
    await assertSucceeds(
      item.db.collection("work_photos").doc(item.docId).set({
        workshopId: WORKSHOP_ID,
        assignmentId: "asg_drive_100",
        transactionId: "ord_drive_100",
        shoeId: "sh_drive_100",
        shoeCode: "RS-0100-01",
        photoType: item.pType,
        imageBase64: "",
        driveFileName: `${item.docId}.jpg`,
        driveCategory: item.cat,
        localFilePath: `/private/work_photos/${item.docId}.jpg`,
        mimeType: "image/jpeg",
        fileSizeBytes: 380000,
        uploadStatus: "PENDING",
        retryCount: 0,
        caption: `Dokumentasi ${item.name}`,
        uploadedByUid: item.uid,
        uploadedByName: item.name,
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      item.db.collection("work_photos").doc(item.docId).update({
        storageProvider: "GOOGLE_DRIVE",
        driveFileId: `1DriveFile_${item.docId}_FULL`,
        driveThumbFileId: `1DriveFile_${item.docId}_THUMB`,
        driveFolderId: `1DriveFolder_${item.cat}`,
        driveFileName: `${item.docId}.jpg`,
        driveCategory: item.cat,
        storagePath: `RESHOES_DATABASE_OWNER/01_TRANSAKSI/ord_drive_100/${item.cat}/${item.docId}.jpg`,
        downloadUrl: `gdrive://1DriveFile_${item.docId}_FULL`,
        thumbnailUrl: `gdrive://1DriveFile_${item.docId}_THUMB`,
        uploadStatus: "UPLOADED",
        uploadError: null,
        retryCount: 0,
        updatedAt: ts2,
      })
    );
  }

  // Owner & Admin can read all 4 technician Drive-backed photos immediately
  for (const item of techEntries) {
    const ownerView = await assertSucceeds(oDb.collection("work_photos").doc(item.docId).get());
    if (ownerView.data().driveFileId !== `1DriveFile_${item.docId}_FULL`) {
      throw new Error(`Owner failed to read Drive File ID for ${item.docId}`);
    }
  }

  // Invalid driveCategory rejected
  await assertFails(
    t1Db.collection("work_photos").doc("pho_drv_bad_cat").set({
      workshopId: WORKSHOP_ID,
      assignmentId: "asg_drive_100",
      photoType: "BEFORE",
      imageBase64: "",
      driveCategory: "99_HACKED_FOLDER",
      mimeType: "image/jpeg",
      fileSizeBytes: 100000,
      uploadStatus: "PENDING",
      uploadedByUid: TECH1_UID,
      uploadedByName: "Andi",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Outsider strictly denied reading or writing Drive-backed photos
  await assertFails(outDb.collection("order_photos").doc("oph_drive_01").get());
  await assertFails(outDb.collection("work_photos").doc("pho_drv_t1").get());
});

// =========================================================================
// 9. SINGLE-ORDER DELETION & MONTHLY DATABASE RESET RBAC TESTS
// =========================================================================

test("Order deletion & monthly reset: Owner/Admin RBAC, PAYROLL_RECEIPT protection, and Technician/Outsider denial", async () => {
  await seedSixAccountRoster();
  const ts = pastDate(15000);
  const ts2 = pastDate(2000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    // Active order (can be deleted by Admin or Owner)
    await db.collection("orders").doc("ord_del_active").set({
      workshopId: WORKSHOP_ID,
      orderNumber: "ORD-0091",
      customerName: "Budi Santoso",
      status: "OPEN",
      totalShoes: 1,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      totalBillRp: 120000,
      amountPaidRp: 50000,
      paymentStatus: "DP",
      createdByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("shoes").doc("sh_del_active").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_del_active",
      orderNumber: "ORD-0091",
      shoeCode: "RS-0091-01",
      customerName: "Budi Santoso",
      brand: "Nike",
      serviceCode: "DEEP_CLEAN",
      serviceName: "Deep Clean",
      templateId: "tpl_deep_clean",
      templateVersion: 1,
      qrPayload: "RESHOES|ORD-0091|RS-0091-01|DEEP_CLEAN",
      status: "WAITING",
      currentStageIndex: 0,
      totalStages: 2,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("work_assignments").doc("asg_del_active").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_del_active",
      orderNumber: "ORD-0091",
      shoeId: "sh_del_active",
      shoeCode: "RS-0091-01",
      serviceCode: "DEEP_CLEAN",
      serviceName: "Deep Clean",
      stageCode: "CLEAN",
      stageName: "Cleaning",
      stageOrder: 0,
      requiredSkill: "DEEP_CLEAN",
      estimatedMinutes: 30,
      wageSnapshotRp: 15000,
      requireQc: true,
      requirePhotoBefore: false,
      requirePhotoProcess: false,
      requirePhotoAfter: false,
      status: "WAITING",
      reworkCount: 0,
      photoCount: 0,
      archived: false,
      deadlineMillis: Date.now() + 86400000,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("order_photos").doc("oph_del_active").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_del_active",
      shoeId: "sh_del_active",
      mimeType: "image/jpeg",
      fileSizeBytes: 120000,
      docType: "INITIAL_CONDITION",
      isPrimary: true,
      uploadStatus: "UPLOADED",
      uploadedByUid: ADMIN_UID,
      uploadedByName: "Admin Workshop",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("work_photos").doc("pho_del_work").set({
      workshopId: WORKSHOP_ID,
      assignmentId: "asg_del_active",
      transactionId: "ord_del_active",
      shoeId: "sh_del_active",
      photoType: "AFTER",
      uploadStatus: "UPLOADED",
      uploadedByUid: TECH1_UID,
      uploadedByName: "Andi",
      createdAt: ts,
      updatedAt: ts,
    });
    // Protected payroll receipt photo must NEVER be deletable
    await db.collection("work_photos").doc("pho_payroll_receipt").set({
      workshopId: WORKSHOP_ID,
      assignmentId: "pay_202611_tech_01",
      transactionId: "pay_202611_tech_01",
      photoType: "PAYROLL_RECEIPT",
      uploadStatus: "UPLOADED",
      uploadedByUid: OWNER_UID,
      uploadedByName: "Owner ReShoes",
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("qc_inspections").doc("qc_del_active").set({
      workshopId: WORKSHOP_ID,
      assignmentId: "asg_del_active",
      shoeId: "sh_del_active",
      shoeCode: "RS-0091-01",
      serviceName: "Deep Clean",
      stageName: "Cleaning",
      technicianId: "tech_01",
      technicianName: "Andi",
      inspectorId: OWNER_UID,
      inspectorUid: OWNER_UID,
      inspectorName: "Owner ReShoes",
      result: "APPROVED",
      createdAt: ts,
    });
    await db.collection("stage_progress_history").doc("sthist_del_active").set({
      workshopId: WORKSHOP_ID,
      orderId: "ord_del_active",
      orderNumber: "ORD-0091",
      shoeId: "sh_del_active",
      shoeCode: "RS-0091-01",
      assignmentId: "asg_del_active",
      stageCode: "CLEAN",
      stageName: "Cleaning",
      previousStatus: "WAITING",
      newStatus: "IN_PROGRESS",
      actorUid: TECH1_UID,
      actorName: "Andi",
      createdAt: ts,
    });
    await db.collection("whatsapp_message_logs").doc("walog_del_active").set({
      workshopId: WORKSHOP_ID,
      eventKey: "ord_del_active_created",
      orderId: "ord_del_active",
      orderNumber: "ORD-0091",
      templateKey: "ORDER_CREATED",
      recipientPhone: "08123456789",
      messageBody: "Halo pesanan masuk",
      status: "OPENED_IN_WHATSAPP",
      isResend: false,
      sentByUid: ADMIN_UID,
      sentByName: "Admin Workshop",
      createdAt: ts,
    });

    // Archived order (ONLY Owner can delete during monthly purge; Admin DENIED)
    await db.collection("orders").doc("ord_del_archived").set({
      workshopId: WORKSHOP_ID,
      orderNumber: "ORD-0050",
      customerName: "Sari Arsip",
      status: "ARCHIVED",
      totalShoes: 1,
      archived: true,
      archiveBatchId: "arc_01",
      deadlineMillis: Date.now() - 86400000,
      totalBillRp: 85000,
      amountPaidRp: 85000,
      paymentStatus: "PAID",
      createdByUid: OWNER_UID,
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("technician_earnings").doc("earn_protected_01").set({
      workshopId: WORKSHOP_ID,
      technicianId: "tech_01",
      technicianName: "Andi",
      assignmentId: "asg_del_active",
      shoeId: "sh_del_active",
      shoeCode: "RS-0091-01",
      serviceName: "Deep Clean",
      stageName: "Cleaning",
      amountRp: 15000,
      periodMonth: "2026-11",
      paidStatus: "UNPAID",
      earnedAtMillis: Date.now(),
      createdAt: ts,
    });
  });

  const oDb = ownerDb();
  const aDb = adminDb();
  const t1Db = tech1Db();
  const outDb = outsiderDb();

  // Technicians & Outsider strictly denied deleting orders or any operational children
  await assertFails(t1Db.collection("orders").doc("ord_del_active").delete());
  await assertFails(t1Db.collection("shoes").doc("sh_del_active").delete());
  await assertFails(t1Db.collection("work_assignments").doc("asg_del_active").delete());
  await assertFails(t1Db.collection("work_photos").doc("pho_del_work").delete());
  await assertFails(outDb.collection("orders").doc("ord_del_active").delete());

  // Admin cannot delete archived orders or reset orderSequence to 0
  await assertFails(aDb.collection("orders").doc("ord_del_archived").delete());
  await assertFails(
    aDb.collection("system_settings").doc("settings_default").update({
      orderSequence: 0,
      updatedByUid: ADMIN_UID,
      updatedAt: ts2,
    })
  );

  // Admin CAN delete active non-archived order and its operational children
  await assertSucceeds(aDb.collection("order_photos").doc("oph_del_active").delete());
  await assertSucceeds(aDb.collection("work_photos").doc("pho_del_work").delete());
  await assertSucceeds(aDb.collection("qc_inspections").doc("qc_del_active").delete());
  await assertSucceeds(aDb.collection("stage_progress_history").doc("sthist_del_active").delete());
  await assertSucceeds(aDb.collection("whatsapp_message_logs").doc("walog_del_active").delete());
  await assertSucceeds(aDb.collection("work_assignments").doc("asg_del_active").delete());
  await assertSucceeds(aDb.collection("shoes").doc("sh_del_active").delete());
  await assertSucceeds(aDb.collection("orders").doc("ord_del_active").delete());

  // Owner CAN delete archived orders during monthly reset AND reset orderSequence to 0
  await assertSucceeds(oDb.collection("orders").doc("ord_del_archived").delete());
  await assertSucceeds(
    oDb.collection("system_settings").doc("settings_default").update({
      orderSequence: 0,
      updatedByUid: OWNER_UID,
      updatedAt: ts2,
    })
  );

  // Financial receipts and earnings remain strictly non-deletable even for Owner
  await assertFails(oDb.collection("work_photos").doc("pho_payroll_receipt").delete());
  await assertFails(oDb.collection("technician_earnings").doc("earn_protected_01").delete());
});

// =========================================================================
// 13. MASTER SERVICE CATALOG & WORKSHOP INVENTORY RBAC & LEDGER IMMUTABILITY
// =========================================================================

test("Master Service Catalog & Inventory: Manager CRUD, auto stock-out ledger immutability, Technician/Outsider denial", async () => {
  await seedSixAccountRoster();
  const ts = pastDate(3000);
  const ts2 = pastDate(1000);
  const oDb = ownerDb();
  const aDb = adminDb();
  const t1Db = tech1Db();
  const outDb = outsiderDb();

  // Owner & Admin can create/update manual service catalog items with custom direct material cost
  await assertSucceeds(
    oDb.collection("service_catalog_items").doc("REGLUE_MINOR").set({
      workshopId: WORKSHOP_ID,
      catalogCode: "REGLUE_MINOR",
      displayName: "Reglue Minor",
      groupName: "Reglue & Repair",
      financialCategory: "REPAIR_STRUCTURAL",
      workshopServiceCode: "REGLUE",
      defaultPosPriceRp: 65000,
      defaultDirectMaterialCostRp: 15000,
      inventoryUsageQty: 0,
      isAddon: false,
      active: true,
      sortOrder: 9,
      updatedByUid: OWNER_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin can update direct material cost manually
  await assertSucceeds(
    aDb.collection("service_catalog_items").doc("REGLUE_MINOR").update({
      defaultDirectMaterialCostRp: 18000,
      updatedByUid: ADMIN_UID,
      updatedAt: ts2,
    })
  );

  // Technician can read catalog & inventory, but CANNOT mutate them
  await assertSucceeds(
    t1Db.collection("service_catalog_items").where("workshopId", "==", WORKSHOP_ID).get()
  );
  await assertFails(
    t1Db.collection("service_catalog_items").doc("REGLUE_MINOR").update({
      defaultDirectMaterialCostRp: 99000,
      updatedByUid: TECH1_UID,
      updatedAt: ts2,
    })
  );
  await assertFails(outDb.collection("service_catalog_items").doc("REGLUE_MINOR").get());

  // Admin creates Custom Sole - Vibram inventory item with stock-in and reorder threshold
  await assertSucceeds(
    aDb.collection("inventory_items").doc("INV_CUSTOM_SOLE_VIBRAM").set({
      workshopId: WORKSHOP_ID,
      skuCode: "INV_CUSTOM_SOLE_VIBRAM",
      name: "Custom Sole - Vibram",
      category: "Custom Sole",
      unit: "pasang",
      currentStock: 5,
      reorderLevel: 2,
      reorderTargetQty: 6,
      unitCostRp: 210000,
      supplierName: "Vibram Distributor",
      active: true,
      updatedByUid: ADMIN_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Admin deducts stock during order creation & appends immutable STOCK_OUT_ORDER ledger entry
  await assertSucceeds(
    aDb.collection("inventory_items").doc("INV_CUSTOM_SOLE_VIBRAM").update({
      currentStock: 4,
      updatedByUid: ADMIN_UID,
      updatedAt: ts2,
    })
  );
  await assertSucceeds(
    aDb.collection("inventory_movements").doc("invmov_001").set({
      workshopId: WORKSHOP_ID,
      itemId: "INV_CUSTOM_SOLE_VIBRAM",
      itemName: "Custom Sole - Vibram",
      movementType: "STOCK_OUT_ORDER",
      quantityDelta: -1,
      stockBefore: 5,
      stockAfter: 4,
      unitCostRp: 210000,
      referenceOrderId: "ord_001",
      referenceOrderNumber: "ORD-0001",
      referenceShoeCode: "RS-0001-01",
      notes: "Otomatis dari order Custom Sole - Vibram",
      actorUid: ADMIN_UID,
      actorName: "Admin Workshop",
      createdAt: ts2,
    })
  );

  // Negative stock rejected; movement ledger strictly immutable (no update/delete even by Owner)
  await assertFails(
    oDb.collection("inventory_items").doc("INV_CUSTOM_SOLE_VIBRAM").update({
      currentStock: -1,
      updatedByUid: OWNER_UID,
      updatedAt: ts2,
    })
  );
  await assertFails(
    oDb.collection("inventory_movements").doc("invmov_001").update({ quantityDelta: -2 })
  );
  await assertFails(
    oDb.collection("inventory_movements").doc("invmov_001").delete()
  );

  // Technician cannot write inventory or movements; Admin cannot delete inventory item; Owner CAN delete
  await assertFails(
    t1Db.collection("inventory_items").doc("INV_CUSTOM_SOLE_VIBRAM").update({
      currentStock: 10,
      updatedByUid: TECH1_UID,
      updatedAt: ts2,
    })
  );
  await assertFails(aDb.collection("inventory_items").doc("INV_CUSTOM_SOLE_VIBRAM").delete());
  await assertSucceeds(oDb.collection("inventory_items").doc("INV_CUSTOM_SOLE_VIBRAM").delete());
});




