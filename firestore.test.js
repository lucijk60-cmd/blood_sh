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
const ADMIN_UID = "admin_uid_789";
const ADMIN_EMAIL = "jabedjk112@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 2000) {
  return new Date(Date.now() - msOffset);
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
  await assertFails(unauth.collection("bloodRequests").where("status", "in", ["URGENT", "ACTIVE"]).get());
  await assertFails(unauth.collection("articles").where("published", "==", true).get());
  await assertFails(
    unauth.collection("bloodRequests").doc("req_1").set({
      userId: ALICE_UID,
      patientName: "Test Patient",
      bloodGroup: "O+",
      unitsRequired: 1,
      hospitalName: "Cumilla Medical",
      district: "Cumilla",
      upazila: "Burichang",
      locationDetail: "Ward 3",
      requiredDateTimeText: "Today 5 PM",
      requiredAtMillis: Date.now(),
      sharePhonePublicly: false,
      urgencyLevel: "URGENT",
      status: "URGENT",
      verificationStatus: "PENDING",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("User profiles enforce ownership, prevent self-suspension, and reject future timestamps", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();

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

  // Owner cannot tamper with accountStatus or createdAt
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

test("Donor profiles protect phone numbers and require consentPublicListing query filter", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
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

  // Valid donor profile without exposed phone succeeds
  await assertSucceeds(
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
      createdAt: created,
      updatedAt: created,
    })
  );

  // Private phone stored in /donors/{uid}/private/contact
  await assertSucceeds(
    aliceDb.collection("donors").doc(ALICE_UID).collection("private").doc("contact").set({
      userId: ALICE_UID,
      phoneNumber: "01711000000",
      updatedAt: pastDate(),
    })
  );

  // Bob cannot read Alice's private phone
  await assertFails(bobDb.collection("donors").doc(ALICE_UID).collection("private").doc("contact").get());

  // Bob can query consented donors
  await assertSucceeds(bobDb.collection("donors").where("consentPublicListing", "==", true).get());

  // Bob cannot run unfiltered donors query
  await assertFails(bobDb.collection("donors").get());

  // Owner cannot self-verify
  await assertFails(
    aliceDb.collection("donors").doc(ALICE_UID).update({
      verifiedDonor: true,
      updatedAt: pastDate(),
    })
  );
});

test("Blood requests enforce workflow, terminal locking, and admin verification", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const unverifiedSpoofAdminDb = testEnv.authenticatedContext(BOB_UID, { email: ADMIN_EMAIL, email_verified: false }).firestore();

  const created = pastDate(8000);

  // Cannot self-verify on create
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_bad").set({
      userId: ALICE_UID,
      patientName: "Patient X",
      bloodGroup: "B+",
      unitsRequired: 2,
      hospitalName: "Brahmanpara Upazila Health Complex",
      district: "Cumilla",
      upazila: "Brahmanpara",
      locationDetail: "Emergency Ward",
      requiredDateTimeText: "আজ সন্ধ্যা ৬টা",
      requiredAtMillis: Date.now(),
      sharePhonePublicly: false,
      urgencyLevel: "EMERGENCY",
      status: "URGENT",
      verificationStatus: "VERIFIED",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid create
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_1").set({
      userId: ALICE_UID,
      patientName: "Rahim Uddin",
      bloodGroup: "B+",
      unitsRequired: 2,
      hospitalName: "Brahmanpara Upazila Health Complex",
      district: "Cumilla",
      upazila: "Brahmanpara",
      locationDetail: "Emergency Ward",
      requiredDateTimeText: "আজ সন্ধ্যা ৬টা",
      requiredAtMillis: Date.now(),
      sharePhonePublicly: false,
      urgencyLevel: "EMERGENCY",
      status: "URGENT",
      verificationStatus: "PENDING",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Unfiltered query rejected; status-filtered query allowed
  await assertFails(bobDb.collection("bloodRequests").get());
  await assertSucceeds(
    bobDb.collection("bloodRequests").where("status", "in", ["URGENT", "ACTIVE", "FULFILLED"]).get()
  );

  // Unverified spoofed admin email rejected
  await assertFails(
    unverifiedSpoofAdminDb.collection("bloodRequests").doc("req_1").update({
      verificationStatus: "VERIFIED",
      verifiedBy: BOB_UID,
      updatedAt: pastDate(),
    })
  );

  // Real verified admin can verify request
  await assertSucceeds(
    adminDb.collection("bloodRequests").doc("req_1").update({
      verificationStatus: "VERIFIED",
      verifiedBy: ADMIN_UID,
      updatedAt: pastDate(),
    })
  );

  // Bob can create donor response referencing req_1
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

  // Owner marks request FULFILLED -> terminal lock prevents further owner edits
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_1").update({
      status: "FULFILLED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    aliceDb.collection("bloodRequests").doc("req_1").update({
      patientName: "Edited After Fulfilled",
      updatedAt: pastDate(500),
    })
  );
});

test("Notifications, device tokens, articles, and auditLogs enforce strict access control", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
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

  // Audit log is append-only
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
  await assertFails(
    aliceDb.collection("auditLogs").doc("log_1").update({ summary: "Tampered" })
  );
  await assertFails(aliceDb.collection("auditLogs").doc("log_1").delete());
});

test("Donor response can notify request owner via IN_APP only; organizationInfo is admin-write only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
  const created = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_2").set({
      userId: ALICE_UID,
      patientName: "Karim",
      bloodGroup: "O+",
      unitsRequired: 1,
      hospitalName: "Burichang Hospital",
      district: "Cumilla",
      upazila: "Burichang",
      locationDetail: "Ward 2",
      requiredDateTimeText: "আজ",
      requiredAtMillis: Date.now(),
      sharePhonePublicly: false,
      urgencyLevel: "URGENT",
      status: "URGENT",
      verificationStatus: "PENDING",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob can create IN_APP response notification addressed to Alice for req_2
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

  // Bob cannot spoof notification for an arbitrary user or FCM channel
  await assertFails(
    bobDb.collection("notifications").doc("req_2_" + BOB_UID + "_resp2").set({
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
      contactEmail: "test@example.com",
      officeAddress: "Burichang",
      noticeText: "Updated notice",
      updatedBy: ALICE_UID,
      updatedAt: created,
    })
  );

  // Admin can update organizationInfo/main and members can read it
  await assertSucceeds(
    adminDb.collection("organizationInfo").doc("main").set({
      helplinePhone: "01711223344",
      contactEmail: ADMIN_EMAIL,
      officeAddress: "বুড়িচং ও ব্রাহ্মণপাড়া, কুমিল্লা",
      noticeText: "২৪/৭ জরুরি রক্ত সহায়তা হেল্পলাইন",
      updatedBy: ADMIN_UID,
      updatedAt: created,
    })
  );
  await assertSucceeds(aliceDb.collection("organizationInfo").doc("main").get());
});

test("Regression: promoted ADMIN list access, notification anti-spoofing, cancelled privacy, multi-device tokens, and HTTPS banners", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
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
    bobDb.collection("bloodRequests").doc("req_cancel_bad").set({
      userId: BOB_UID,
      patientName: "Patient C",
      bloodGroup: "O+",
      unitsRequired: 1,
      hospitalName: "Burichang Health Complex",
      district: "Cumilla",
      upazila: "Burichang",
      locationDetail: "Ward 1",
      requiredDateTimeText: "Today",
      requiredAtMillis: Date.now(),
      sharePhonePublicly: false,
      urgencyLevel: "NORMAL",
      status: "CANCELLED",
      verificationStatus: "PENDING",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob creates req_cancel in ACTIVE state, then cancels it
  await assertSucceeds(
    bobDb.collection("bloodRequests").doc("req_cancel").set({
      userId: BOB_UID,
      patientName: "Patient C",
      bloodGroup: "O+",
      unitsRequired: 1,
      hospitalName: "Burichang Health Complex",
      district: "Cumilla",
      upazila: "Burichang",
      locationDetail: "Ward 1",
      requiredDateTimeText: "Today",
      requiredAtMillis: Date.now(),
      sharePhonePublicly: false,
      urgencyLevel: "NORMAL",
      status: "ACTIVE",
      verificationStatus: "PENDING",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    bobDb.collection("bloodRequests").doc("req_cancel").update({
      status: "CANCELLED",
      updatedAt: pastDate(3000),
    })
  );

  // Non-admin cannot query CANCELLED requests publicly, while promoted ADMIN can
  const carolDb = testEnv.authenticatedContext("carol_uid_999", { email: "carol@example.com", email_verified: true }).firestore();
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
      updatedAt: pastDate(1500),
    })
  );

  // Carol cannot spoof self-notification or alter deliveryStatus when marking read
  await assertFails(
    carolDb.collection("notifications").doc("self_spoof").set({
      userId: "carol_uid_999",
      title: "Fake Alert",
      body: "Spoof",
      channel: "FCM",
      deliveryStatus: "SENT",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  // Even promoted ADMIN cannot fabricate client-created channel='FCM' notification as SENT (must queue as ATTEMPTED)
  await assertFails(
    aliceDb.collection("notifications").doc("notif_carol_spoof_sent").set({
      userId: "carol_uid_999",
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
      userId: "carol_uid_999",
      title: "Verified Alert",
      body: "Body message",
      channel: "FCM",
      deliveryStatus: "ATTEMPTED",
      readFlag: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  // Changing deliveryStatus fails; updating only readFlag + updatedAt succeeds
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

  // Multi-device token creation with notifyMatchingGroup
  await assertSucceeds(
    carolDb.collection("deviceTokens").doc("carol_uid_999_devA").set({
      userId: "carol_uid_999",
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
  await assertSucceeds(
    carolDb.collection("deviceTokens").doc("carol_uid_999_devB").set({
      userId: "carol_uid_999",
      fcmToken: "token_device_b_1234567890",
      platform: "android",
      bloodGroup: "B+",
      upazila: "Burichang",
      notificationsEnabled: true,
      emergencyAlertsOnly: true,
      notifyMatchingGroup: false,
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
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: ADMIN_EMAIL, email_verified: true }).firestore();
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

  // Neither peer nor promoted ADMIN nor even SUPER_ADMIN can read or delete another user's raw deviceToken on client
  await assertFails(bobDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").get());
  await assertFails(adminDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").get());
  await assertFails(adminDb.collection("deviceTokens").get());
  await assertFails(bobDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").delete());

  // Cannot create token doc using another user's UID prefix or arbitrary unprefixed doc ID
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

  // Cannot transfer device token ownership
  await assertFails(
    aliceDb.collection("deviceTokens").doc(ALICE_UID + "_dev1").update({
      userId: BOB_UID,
      updatedAt: pastDate(2000),
    })
  );

  // Post-verification blood request field lock
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").set({
      userId: ALICE_UID,
      patientName: "Patient A",
      bloodGroup: "O+",
      unitsRequired: 1,
      hospitalName: "Cumilla Medical",
      district: "Cumilla",
      upazila: "Burichang",
      locationDetail: "Ward 4",
      requiredDateTimeText: "Today",
      requiredAtMillis: Date.now() + 3600000,
      sharePhonePublicly: false,
      urgencyLevel: "URGENT",
      status: "URGENT",
      verificationStatus: "PENDING",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Before verification (PENDING), owner can edit clinical details
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      unitsRequired: 2,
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

  // Once VERIFIED, owner CANNOT mutate bloodGroup, patientName, unitsRequired, hospitalName, location, urgencyLevel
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
      urgencyLevel: "NORMAL",
      updatedAt: pastDate(2000),
    })
  );

  // Owner of VERIFIED request CAN still update medicalNotes and fulfill the request
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      medicalNotes: "Attendant reached ward 4",
      updatedAt: pastDate(1500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("bloodRequests").doc("req_ver_lock").update({
      status: "FULFILLED",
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


