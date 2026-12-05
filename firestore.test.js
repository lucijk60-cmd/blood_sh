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
const CAROL_UID = "carol_uid_999";
const ADMIN_UID = "admin_uid_789";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
}

function buildValidBloodRequest(overrides = {}) {
  const created = pastDate(8000);
  return {
    userId: ALICE_UID,
    patientName: "Rahim Uddin",
    bloodGroup: "B+",
    unitsRequired: 2,
    hospitalName: "Brahmanpara Upazila Health Complex",
    district: "Cumilla",
    upazila: "Brahmanpara",
    locationDetail: "Emergency Ward",
    requiredDateTimeText: "আজ সন্ধ্যা ৬টা",
    requiredAtMillis: Date.now() + 3600000,
    sharePhonePublicly: false,
    contactPhone: "",
    urgencyLevel: "EMERGENCY",
    status: "URGENT",
    verificationStatus: "PENDING",
    createdAt: created,
    updatedAt: created,
    ...overrides,
  };
}

function superAdminContext(uid = ADMIN_UID) {
  return testEnv.authenticatedContext(uid, {
    email: "superadmin@bloodconnect.org",
    email_verified: true,
    role: "SUPER_ADMIN",
    superAdmin: true,
  });
}

function userContext(uid, email) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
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

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("donors").where("consentPublicListing", "==", true).get());
  await assertFails(
    unauth.collection("bloodRequests")
      .where("verificationStatus", "==", "VERIFIED")
      .where("status", "in", ["URGENT", "ACTIVE", "FULFILLED"])
      .get()
  );
  await assertFails(unauth.collection("articles").where("published", "==", true).get());
  await assertFails(
    unauth.collection("bloodRequests").doc("req_1").set(buildValidBloodRequest())
  );
});

test("User profiles enforce ownership, prevent self-suspension, and reject future timestamps", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();

  const created = pastDate(5000);
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      accountStatus: "ACTIVE",
      notifyEmergency: true,
      notifyMatchingGroup: true,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user read/write blocked
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ displayName: "Hacked" }));

  // Owner cannot tamper with accountStatus
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "SUSPENDED",
      updatedAt: pastDate(),
    })
  );

  // Future timestamp rejected
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      accountStatus: "ACTIVE",
      notifyEmergency: true,
      notifyMatchingGroup: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: pastDate(),
    })
  );
});

test("Donor profiles protect phone numbers, support atomic WriteBatch with private/contact, and enforce consent listing", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();
  const created = pastDate(5000);

  // Cannot create donor with publicPhone while showPhonePublicly=false
  await assertFails(
    aliceDb.collection("donors").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "Alice Donor",
      bloodGroup: "A+",
      district: "Cumilla",
      upazila: "Burichang",
      specificLocation: "Burichang Bazar",
      available: true,
      preferredContactMethod: "IN_APP",
      consentPublicListing: true,
      showPhonePublicly: false,
      verifiedDonor: false,
      totalDonations: 2,
      publicPhone: "01711000000",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Atomic batch write of donor profile + private/contact succeeds
  const donorBatch = aliceDb.batch();
  donorBatch.set(aliceDb.collection("donors").doc(ALICE_UID), {
    userId: ALICE_UID,
    fullName: "Alice Donor",
    bloodGroup: "A+",
    district: "Cumilla",
    upazila: "Burichang",
    specificLocation: "Burichang Bazar",
    available: true,
    preferredContactMethod: "IN_APP",
    consentPublicListing: true,
    showPhonePublicly: false,
    verifiedDonor: false,
    totalDonations: 2,
    publicPhone: "",
    createdAt: created,
    updatedAt: created,
  });
  donorBatch.set(aliceDb.collection("donors").doc(ALICE_UID).collection("private").doc("contact"), {
    userId: ALICE_UID,
    phoneNumber: "01711000000",
    updatedAt: created,
  });
  await assertSucceeds(donorBatch.commit());

  // Bob cannot read Alice's private phone
  await assertFails(bobDb.collection("donors").doc(ALICE_UID).collection("private").doc("contact").get());

  // Bob can query consented donors; unfiltered query fails
  await assertSucceeds(bobDb.collection("donors").where("consentPublicListing", "==", true).get());
  await assertFails(bobDb.collection("donors").get());

  // Owner cannot self-verify
  await assertFails(
    aliceDb.collection("donors").doc(ALICE_UID).update({
      verifiedDonor: true,
      updatedAt: pastDate(),
    })
  );
});

test("CRITICAL 1 & 2: Blood request privacy, atomic WriteBatch creation, private medicalNotes, and verified workflow", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();
  const adminDb = superAdminContext().firestore();
  const unverifiedClaimSpoof = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
    role: "USER",
  }).firestore();

  // Root medicalNotes is rejected on bloodRequests create
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_notes_root").set(
      buildValidBloodRequest({ medicalNotes: "Patient has severe anemia" })
    )
  );

  // Cannot self-verify on create
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_bad").set(
      buildValidBloodRequest({ verificationStatus: "VERIFIED" })
    )
  );

  // Atomic WriteBatch creates root bloodRequests/req_1 + bloodRequests/req_1/private/contact (with medicalNotes)
  const batch = aliceDb.batch();
  const reqRef = aliceDb.collection("bloodRequests").doc("req_1");
  const privRef = reqRef.collection("private").doc("contact");
  batch.set(reqRef, buildValidBloodRequest());
  batch.set(privRef, {
    userId: ALICE_UID,
    phoneNumber: "01711000111",
    medicalNotes: "ICU Ward 3, Bed 7",
    updatedAt: pastDate(7000),
  });
  await assertSucceeds(batch.commit());

  // Privacy check while PENDING: non-owner cannot get() OR list() PENDING requests or private/contact
  await assertFails(bobDb.collection("bloodRequests").doc("req_1").get());
  await assertFails(
    bobDb.collection("bloodRequests").where("status", "in", ["URGENT", "ACTIVE", "FULFILLED"]).get()
  );
  await assertFails(bobDb.collection("bloodRequests").doc("req_1").collection("private").doc("contact").get());

  // Owner and admin CAN read PENDING request and its private medicalNotes
  await assertSucceeds(aliceDb.collection("bloodRequests").doc("req_1").get());
  await assertSucceeds(aliceDb.collection("bloodRequests").doc("req_1").collection("private").doc("contact").get());
  await assertSucceeds(adminDb.collection("bloodRequests").doc("req_1").get());
  await assertSucceeds(adminDb.collection("bloodRequests").doc("req_1").collection("private").doc("contact").get());

  // Non-owner cannot create donorResponse or response notification while request is PENDING
  await assertFails(
    bobDb.collection("donorResponses").doc("req_1_" + BOB_UID).set({
      requestId: "req_1",
      requestOwnerId: ALICE_UID,
      donorUserId: BOB_UID,
      donorName: "Bob",
      bloodGroup: "B+",
      responseStatus: "AVAILABLE",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Non-admin user claim cannot verify
  await assertFails(
    unverifiedClaimSpoof.collection("bloodRequests").doc("req_1").update({
      verificationStatus: "VERIFIED",
      verifiedBy: BOB_UID,
      updatedAt: pastDate(),
    })
  );

  // Super Admin verifies request using custom claims
  await assertSucceeds(
    adminDb.collection("bloodRequests").doc("req_1").update({
      verificationStatus: "VERIFIED",
      verifiedBy: ADMIN_UID,
      updatedAt: pastDate(),
    })
  );

  // Now Bob CAN read & query VERIFIED active request (still CANNOT read private/contact or unfiltered queries!)
  await assertSucceeds(bobDb.collection("bloodRequests").doc("req_1").get());
  await assertSucceeds(
    bobDb.collection("bloodRequests")
      .where("verificationStatus", "==", "VERIFIED")
      .where("status", "in", ["URGENT", "ACTIVE", "FULFILLED"])
      .get()
  );
  await assertFails(bobDb.collection("bloodRequests").get());
  await assertFails(bobDb.collection("bloodRequests").doc("req_1").collection("private").doc("contact").get());

  // Bob can create deterministic donorResponse for VERIFIED req_1 (arbitrary ID rejected)
  await assertFails(
    bobDb.collection("donorResponses").doc("arbitrary_resp_id").set({
      requestId: "req_1",
      requestOwnerId: ALICE_UID,
      donorUserId: BOB_UID,
      donorName: "Bob",
      bloodGroup: "B+",
      responseStatus: "AVAILABLE",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    bobDb.collection("donorResponses").doc("req_1_" + BOB_UID).set({
      requestId: "req_1",
      requestOwnerId: ALICE_UID,
      donorUserId: BOB_UID,
      donorName: "Bob",
      bloodGroup: "B+",
      responseStatus: "AVAILABLE",
      note: "I can reach within 30 mins",
      createdAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Owner marks request FULFILLED -> public phone is guaranteed stripped and edits lock afterward
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_1").update({
      status: "FULFILLED",
      sharePhonePublicly: false,
      contactPhone: "",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_1").update({
      patientName: "Edited After Fulfilled",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_1").collection("private").doc("contact").update({
      userId: ALICE_UID,
      phoneNumber: "01711000111",
      medicalNotes: "Mutated after fulfilled",
      updatedAt: pastDate(500),
    })
  );
});

test("CRITICAL 3: Admin custom claims revocation via adminRoles/{uid} and suspended user mutation blocks", async () => {
  const revokedAdminUid = "revoked_super_uid";
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const revokedAdminDb = superAdminContext(revokedAdminUid).firestore();
  const adminDb = superAdminContext().firestore();
  const created = pastDate(8000);

  // Before revocation doc exists, custom claim grants admin read
  await assertSucceeds(revokedAdminDb.collection("users").get());

  // Super Admin revokes/demotes revokedAdminUid by writing role: USER into adminRoles/{uid}
  await assertSucceeds(
    adminDb.collection("adminRoles").doc(revokedAdminUid).set({
      userId: revokedAdminUid,
      email: "revoked@bloodconnect.org",
      role: "USER",
      assignedBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Even while the stale JWT still carries superAdmin=true custom claim, Firestore Rules immediately deny admin access!
  await assertFails(revokedAdminDb.collection("users").get());
  await assertFails(revokedAdminDb.collection("bloodRequests").get());
  await assertFails(
    revokedAdminDb.collection("organizationInfo").doc("main").set({
      helplinePhone: "01700000000",
      contactEmail: "",
      officeAddress: "Burichang",
      noticeText: "Hijacked",
      updatedBy: revokedAdminUid,
      updatedAt: pastDate(),
    })
  );

  // Suspend Alice's account and confirm suspended mutations are denied across user collections
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      accountStatus: "ACTIVE",
      notifyEmergency: true,
      notifyMatchingGroup: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    adminDb.collection("users").doc(ALICE_UID).update({
      accountStatus: "SUSPENDED",
      updatedAt: pastDate(3000),
    })
  );
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_susp").set(buildValidBloodRequest())
  );
  await assertFails(
    aliceDb.collection("reports").doc("rep_susp").set({
      reporterId: ALICE_UID,
      targetType: "DONOR",
      targetId: BOB_UID,
      reason: "Spam",
      details: "Suspended user attempting report",
      reportStatus: "OPEN",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("auditLogs").doc("log_susp").set({
      actorId: ALICE_UID,
      actorEmail: "alice@example.com",
      action: "REGISTER_DONOR",
      targetCollection: "donors",
      targetId: ALICE_UID,
      summary: "Attempt by suspended user",
      createdAt: created,
    })
  );
});

test("Notifications, device tokens, articles, and auditLogs action allowlist enforce strict access control", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();
  const adminDb = superAdminContext().firestore();
  const created = pastDate(4000);

  // Device token registration
  await assertSucceeds(
    aliceDb.collection("deviceTokens").doc(ALICE_UID + "_android").set({
      userId: ALICE_UID,
      fcmToken: "fcm_token_sample_1234567890",
      platform: "android",
      bloodGroup: "O+",
      upazila: "Burichang",
      notificationsEnabled: true,
      emergencyAlertsOnly: false,
      appVersion: "1.0",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(bobDb.collection("deviceTokens").doc(ALICE_UID + "_android").get());

  // Article publish: non-admin fails, admin succeeds
  await assertFails(
    aliceDb.collection("articles").doc("art_1").set({
      authorId: ALICE_UID,
      title: "Unauthorized Article",
      summary: "Summary text here",
      body: "Body content for testing permissions",
      category: "AWARENESS",
      medicallyReviewed: false,
      published: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    adminDb.collection("articles").doc("art_1").set({
      authorId: ADMIN_UID,
      title: "রক্তদানের উপকারিতা ও নিয়মাবলি",
      summary: "সুস্থ প্রাপ্তবয়স্কদের জন্য নিরাপদ রক্তদান নির্দেশিকা।",
      body: "১৮ থেকে ৬০ বছর বয়সী সুস্থ মানুষ প্রতি ৪ মাস পরপর নিরাপদে রক্তদান করতে পারেন।",
      category: "GUIDELINE",
      medicallyReviewed: true,
      reviewerName: "ডা. তানভীর আহমেদ",
      published: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(bobDb.collection("articles").where("published", "==", true).get());

  // Audit log enforces action allowlist and append-only immutability
  await assertFails(
    aliceDb.collection("auditLogs").doc("log_spoof_admin_action").set({
      actorId: ALICE_UID,
      actorEmail: "alice@example.com",
      action: "ASSIGN_ROLE",
      targetCollection: "adminRoles",
      targetId: ALICE_UID,
      summary: "Non-admin attempting to forge admin action log",
      createdAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("auditLogs").doc("log_1").set({
      actorId: ALICE_UID,
      actorEmail: "alice@example.com",
      action: "REGISTER_DONOR",
      targetCollection: "donors",
      targetId: ALICE_UID,
      summary: "Registered as blood donor",
      createdAt: created,
    })
  );
  await assertSucceeds(
    adminDb.collection("auditLogs").doc("log_admin_1").set({
      actorId: ADMIN_UID,
      actorEmail: "superadmin@bloodconnect.org",
      action: "ASSIGN_ROLE",
      targetCollection: "adminRoles",
      targetId: BOB_UID,
      summary: "Promoted moderator",
      createdAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("auditLogs").doc("log_1").update({ summary: "Tampered" })
  );
  await assertFails(aliceDb.collection("auditLogs").doc("log_1").delete());
});

test("Donor response can notify owner via IN_APP only for VERIFIED active requests; organizationInfo is admin-write only", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();
  const adminDb = superAdminContext().firestore();
  const created = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_2").set(
      buildValidBloodRequest({
        patientName: "Karim",
        bloodGroup: "O+",
        unitsRequired: 1,
        hospitalName: "Burichang Hospital",
        upazila: "Burichang",
        locationDetail: "Ward 2",
        requiredDateTimeText: "আজ",
        createdAt: created,
        updatedAt: created,
      })
    )
  );

  // Cannot send response notification before request is VERIFIED
  await assertFails(
    bobDb.collection("notifications").doc("req_2_" + BOB_UID + "_resp").set({
      userId: ALICE_UID,
      requestId: "req_2",
      title: "রক্তদাতা সাড়া দিয়েছেন",
      body: "Bob (O+) রক্তদানে প্রস্তুত।",
      bloodGroup: "O+",
      channel: "IN_APP",
      deliveryStatus: "SENT",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    adminDb.collection("bloodRequests").doc("req_2").update({
      verificationStatus: "VERIFIED",
      verifiedBy: ADMIN_UID,
      updatedAt: pastDate(3000),
    })
  );

  // Bob can create deterministic IN_APP response notification addressed to Alice for VERIFIED req_2
  await assertSucceeds(
    bobDb.collection("notifications").doc("req_2_" + BOB_UID + "_resp").set({
      userId: ALICE_UID,
      requestId: "req_2",
      title: "রক্তদাতা সাড়া দিয়েছেন",
      body: "Bob (O+) রক্তদানে প্রস্তুত।",
      bloodGroup: "O+",
      channel: "IN_APP",
      deliveryStatus: "SENT",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob cannot spoof FCM channel notification
  await assertFails(
    bobDb.collection("notifications").doc("req_2_" + BOB_UID + "_resp").set({
      userId: ALICE_UID,
      requestId: "req_2",
      title: "Spoof",
      body: "Spoofed FCM",
      channel: "FCM",
      deliveryStatus: "ATTEMPTED",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Non-admin cannot update organizationInfo/main
  await assertFails(
    aliceDb.collection("organizationInfo").doc("main").set({
      helplinePhone: "01700000000",
      contactEmail: "",
      officeAddress: "Burichang",
      noticeText: "Updated notice",
      updatedBy: ALICE_UID,
      updatedAt: created,
    })
  );

  // Admin can update organizationInfo/main (even with blank contactEmail) and members can read it
  await assertSucceeds(
    adminDb.collection("organizationInfo").doc("main").set({
      helplinePhone: "01711223344",
      contactEmail: "",
      officeAddress: "বুড়িচং ও ব্রাহ্মণপাড়া, কুমিল্লা",
      noticeText: "২৪/৭ জরুরি রক্ত সহায়তা হেল্পলাইন",
      updatedBy: ADMIN_UID,
      updatedAt: created,
    })
  );
  await assertSucceeds(aliceDb.collection("organizationInfo").doc("main").get());
});

test("Regression: promoted ADMIN list access, cancelled/rejected phone stripping, multi-device tokens, and HTTPS banners", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();
  const carolDb = userContext(CAROL_UID, "carol@example.com").firestore();
  const adminDb = superAdminContext().firestore();
  const created = pastDate(8000);

  // Seed adminRoles promoting Alice to ADMIN
  await assertSucceeds(
    adminDb.collection("adminRoles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      role: "ADMIN",
      assignedBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Promoted ADMIN can list users, requests, and reports
  await assertSucceeds(aliceDb.collection("users").get());
  await assertSucceeds(aliceDb.collection("bloodRequests").get());
  await assertSucceeds(aliceDb.collection("reports").get());

  // Cannot create a blood request initially in CANCELLED status
  await assertFails(
    bobDb.collection("bloodRequests").doc("req_cancel_bad").set(
      buildValidBloodRequest({ userId: BOB_UID, status: "CANCELLED", createdAt: created, updatedAt: created })
    )
  );

  // Bob creates req_cancel in ACTIVE state with public phone, then tries to cancel WITHOUT stripping phone -> FAILS!
  await assertSucceeds(
    bobDb.collection("bloodRequests").doc("req_cancel").set(
      buildValidBloodRequest({
        userId: BOB_UID,
        status: "ACTIVE",
        sharePhonePublicly: true,
        contactPhone: "01712345678",
        createdAt: created,
        updatedAt: created,
      })
    )
  );
  await assertFails(
    bobDb.collection("bloodRequests").doc("req_cancel").update({
      status: "CANCELLED",
      updatedAt: pastDate(3500),
    })
  );
  // Cancelling WITH phone stripped succeeds
  await assertSucceeds(
    bobDb.collection("bloodRequests").doc("req_cancel").update({
      status: "CANCELLED",
      sharePhonePublicly: false,
      contactPhone: "",
      updatedAt: pastDate(3000),
    })
  );

  // Non-admin cannot read or query CANCELLED requests; promoted ADMIN can
  await assertFails(carolDb.collection("bloodRequests").doc("req_cancel").get());
  await assertFails(carolDb.collection("bloodRequests").where("status", "==", "CANCELLED").get());
  await assertSucceeds(aliceDb.collection("bloodRequests").where("status", "==", "CANCELLED").get());

  // Promoted ADMIN (non-SUPER_ADMIN) cannot modify verificationStatus once terminal (CANCELLED), whereas SUPER_ADMIN can
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_cancel").update({
      verificationStatus: "VERIFIED",
      verifiedBy: ALICE_UID,
      updatedAt: pastDate(2000),
    })
  );
  await assertSucceeds(
    adminDb.collection("bloodRequests").doc("req_cancel").update({
      verificationStatus: "REJECTED",
      verifiedBy: ADMIN_UID,
      sharePhonePublicly: false,
      contactPhone: "",
      updatedAt: pastDate(1500),
    })
  );

  // Carol cannot spoof self-notification or alter deliveryStatus when marking read
  await assertFails(
    carolDb.collection("notifications").doc("self_spoof").set({
      userId: CAROL_UID,
      title: "Fake Alert",
      body: "Spoof",
      channel: "FCM",
      deliveryStatus: "SENT",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("notifications").doc("notif_carol_spoof_sent").set({
      userId: CAROL_UID,
      title: "Verified Alert",
      body: "Body message",
      channel: "FCM",
      deliveryStatus: "SENT",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("notifications").doc("notif_carol_1").set({
      userId: CAROL_UID,
      title: "Verified Alert",
      body: "Body message",
      channel: "FCM",
      deliveryStatus: "ATTEMPTED",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    carolDb.collection("notifications").doc("notif_carol_1").update({
      readFlag: true,
      deliveryStatus: "READ",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    carolDb.collection("notifications").doc("notif_carol_1").update({
      readFlag: true,
      updatedAt: pastDate(1000),
    })
  );

  // Multi-device token creation
  await assertSucceeds(
    carolDb.collection("deviceTokens").doc(CAROL_UID + "_devA").set({
      userId: CAROL_UID,
      fcmToken: "token_device_a_1234567890",
      platform: "android",
      bloodGroup: "B+",
      upazila: "Burichang",
      notificationsEnabled: true,
      emergencyAlertsOnly: false,
      notifyMatchingGroup: true,
      appVersion: "1.0",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Banner enforces HTTPS imageUrl
  await assertFails(
    adminDb.collection("banners").doc("ban_http").set({
      uploadedBy: ADMIN_UID,
      title: "Insecure Banner",
      subtitle: "Uses plain HTTP",
      imageUrl: "http://example.com/banner.png",
      active: true,
      priority: 1,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    adminDb.collection("banners").doc("ban_https").set({
      uploadedBy: ADMIN_UID,
      title: "Blood Camp",
      subtitle: "Burichang Bazar",
      imageUrl: "https://example.com/banner.png",
      active: true,
      priority: 1,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("CRITICAL 10 & 11 & 12: DeviceTokens owner-only isolation, post-verification request lock, and admin escalation lock", async () => {
  const aliceDb = userContext(ALICE_UID, "alice@example.com").firestore();
  const bobDb = userContext(BOB_UID, "bob@example.com").firestore();
  const adminDb = superAdminContext().firestore();
  const created = pastDate(8000);

  // Promote Bob to ADMIN (not SUPER_ADMIN)
  await assertSucceeds(
    adminDb.collection("adminRoles").doc(BOB_UID).set({
      userId: BOB_UID,
      email: "bob@example.com",
      role: "ADMIN",
      assignedBy: ADMIN_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Promoted ADMIN (non-SUPER_ADMIN) cannot promote themselves or others
  await assertFails(
    bobDb.collection("adminRoles").doc(BOB_UID).update({
      role: "SUPER_ADMIN",
      assignedBy: BOB_UID,
      updatedAt: pastDate(4000),
    })
  );
  await assertFails(
    aliceDb.collection("adminRoles").doc(ALICE_UID).set({
      userId: ALICE_UID,
      email: "alice@example.com",
      role: "SUPER_ADMIN",
      assignedBy: ALICE_UID,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Alice creates a valid device token prefixed by her UID
  await assertSucceeds(
    aliceDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").set({
      userId: ALICE_UID,
      fcmToken: "alice_secret_fcm_token_123456",
      platform: "android",
      bloodGroup: "A+",
      upazila: "Burichang",
      notificationsEnabled: true,
      emergencyAlertsOnly: false,
      notifyMatchingGroup: true,
      appVersion: "1.0",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Neither peer nor promoted ADMIN nor SUPER_ADMIN can read/delete another user's raw deviceToken
  await assertFails(bobDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").get());
  await assertFails(adminDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").get());
  await assertFails(adminDb.collection("deviceTokens").get());
  await assertFails(bobDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").delete());

  // Cannot create token doc using another user's UID prefix
  await assertFails(
    bobDb.collection("deviceTokens").doc(ALICE_UID + "_spoof").set({
      userId: BOB_UID,
      fcmToken: "bob_token_1234567890",
      platform: "android",
      notificationsEnabled: true,
      emergencyAlertsOnly: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Post-verification blood request field lock + private/contact medicalNotes
  const batch = aliceDb.batch();
  const reqRef = aliceDb.collection("bloodRequests").doc("req_ver_lock");
  const privRef = reqRef.collection("private").doc("contact");
  batch.set(reqRef, buildValidBloodRequest({ createdAt: created, updatedAt: created }));
  batch.set(privRef, {
    userId: ALICE_UID,
    phoneNumber: "01711223344",
    medicalNotes: "Initial notes",
    updatedAt: created,
  });
  await assertSucceeds(batch.commit());

  // Before verification (PENDING), owner can edit clinical details
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      unitsRequired: 3,
      updatedAt: pastDate(3000),
    })
  );

  // Admin verifies request
  await assertSucceeds(
    adminDb.collection("bloodRequests").doc("req_ver_lock").update({
      verificationStatus: "VERIFIED",
      verifiedBy: ADMIN_UID,
      updatedAt: pastDate(2500),
    })
  );

  // Once VERIFIED, owner CANNOT mutate bloodGroup, patientName, unitsRequired, urgencyLevel, or root medicalNotes
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      bloodGroup: "AB-",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      patientName: "Changed Patient",
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      medicalNotes: "Injected into root doc",
      updatedAt: pastDate(2000),
    })
  );

  // Owner of VERIFIED request CAN still update private/contact.medicalNotes and fulfill the request
  await assertSucceeds(
    privRef.update({
      userId: ALICE_UID,
      phoneNumber: "01711223344",
      medicalNotes: "Attendant reached ward 4",
      updatedAt: pastDate(1500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      status: "FULFILLED",
      sharePhonePublicly: false,
      contactPhone: "",
      updatedAt: pastDate(1000),
    })
  );

  // Cannot reopen FULFILLED request
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      status: "ACTIVE",
      updatedAt: pastDate(500),
    })
  );
});
