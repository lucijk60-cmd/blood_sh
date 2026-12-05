const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  VALID_BLOOD_GROUPS,
  compatibleDonorGroups,
  isExpiredRequest,
  shouldNotifyTokenForRequest,
  isInvalidTokenErrorCode,
  buildRequestNotificationPayload,
  selectAndroidNotificationConfig,
} = require("../helpers");

test("compatibleDonorGroups returns standard ABO/Rh compatible donor groups", () => {
  assert.deepEqual(compatibleDonorGroups("O-"), ["O-"]);
  assert.deepEqual(compatibleDonorGroups("o+"), ["O+", "O-"]);
  assert.deepEqual([...compatibleDonorGroups("AB+")].sort(), [...VALID_BLOOD_GROUPS].sort());
  assert.deepEqual(compatibleDonorGroups("B-"), ["B-", "O-"]);
  assert.deepEqual(compatibleDonorGroups("A+"), ["A+", "A-", "O+", "O-"]);
  assert.deepEqual(compatibleDonorGroups("INVALID"), []);
});

test("isExpiredRequest evaluates grace window safely for immediate and past requests", () => {
  const now = 1_750_000_000_000;
  const sevenHours = 7 * 60 * 60 * 1000;
  const oneHour = 1 * 60 * 60 * 1000;

  assert.equal(isExpiredRequest(null, now), true);
  assert.equal(isExpiredRequest({ requiredAtMillis: 0 }, now), false);
  assert.equal(isExpiredRequest({ requiredAtMillis: now - oneHour }, now), false);
  assert.equal(
    isExpiredRequest({ requiredAtMillis: now - sevenHours, createdAtMillis: now - oneHour }, now),
    false
  );
  assert.equal(
    isExpiredRequest({ requiredAtMillis: now - sevenHours, createdAtMillis: now - sevenHours }, now),
    true
  );
});

test("shouldNotifyTokenForRequest enforces preferences, group match, and creator exclusion", () => {
  const compat = compatibleDonorGroups("O+");
  const emergencyReq = { userId: "owner_1", bloodGroup: "O+", urgencyLevel: "EMERGENCY" };
  const normalReq = { userId: "owner_1", bloodGroup: "O+", urgencyLevel: "NORMAL" };

  // Eligible matching token
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_1",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: true,
        emergencyAlertsOnly: false,
        notifyMatchingGroup: true,
        bloodGroup: "O-",
      },
      normalReq,
      compat
    ),
    true
  );

  // Excludes creator
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "owner_1",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: true,
        bloodGroup: "O+",
      },
      emergencyReq,
      compat
    ),
    false
  );

  // Excludes mismatched blood group
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_2",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: true,
        bloodGroup: "A+",
      },
      emergencyReq,
      compat
    ),
    false
  );

  // Respects emergencyAlertsOnly and notifyMatchingGroup=false on non-emergency request
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_3",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: true,
        emergencyAlertsOnly: true,
        bloodGroup: "O+",
      },
      normalReq,
      compat
    ),
    false
  );
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_4",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: true,
        emergencyAlertsOnly: false,
        notifyMatchingGroup: false,
        bloodGroup: "O+",
      },
      normalReq,
      compat
    ),
    false
  );

  // Allows notifyMatchingGroup=false when urgency is EMERGENCY
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_4",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: true,
        emergencyAlertsOnly: false,
        notifyMatchingGroup: false,
        bloodGroup: "O+",
      },
      emergencyReq,
      compat
    ),
    true
  );

  // Disabled or invalid token rejected
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_5",
        fcmToken: "short",
        notificationsEnabled: true,
        bloodGroup: "O+",
      },
      emergencyReq,
      compat
    ),
    false
  );
  assert.equal(
    shouldNotifyTokenForRequest(
      {
        userId: "donor_6",
        fcmToken: "valid_fcm_token_abcdef_12345",
        notificationsEnabled: false,
        bloodGroup: "O+",
      },
      emergencyReq,
      compat
    ),
    false
  );
});

test("isInvalidTokenErrorCode identifies unregistered and invalid registration tokens", () => {
  assert.equal(isInvalidTokenErrorCode("messaging/registration-token-not-registered"), true);
  assert.equal(isInvalidTokenErrorCode("messaging/invalid-registration-token"), true);
  assert.equal(isInvalidTokenErrorCode("messaging/internal-error"), false);
});

test("buildRequestNotificationPayload generates bounded string data fields without PII phone leakage", () => {
  const payload = buildRequestNotificationPayload("req_123", {
    bloodGroup: "B+",
    hospitalName: "Cumilla Medical College Hospital",
    upazila: "Burichang",
    locationDetail: "Emergency Ward",
    unitsRequired: 2,
    requiredDateTimeText: "আজ সন্ধ্যা ৬টা",
    urgencyLevel: "EMERGENCY",
    contactPhone: "01711111111",
    patientName: "Sensitive Patient",
  });

  assert.equal(payload.data.requestId, "req_123");
  assert.equal(payload.data.bloodGroup, "B+");
  assert.equal(payload.data.urgencyLevel, "EMERGENCY");
  assert.ok(payload.title.includes("B+"));
  assert.ok(payload.body.includes("Cumilla Medical College Hospital"));
  assert.equal(JSON.stringify(payload).includes("01711111111"), false);
  assert.equal(JSON.stringify(payload).includes("Sensitive Patient"), false);
});

test("selectAndroidNotificationConfig maps urgency to matching Android channel and priority", () => {
  const emergencyCfg = selectAndroidNotificationConfig("EMERGENCY");
  assert.equal(emergencyCfg.priority, "high");
  assert.equal(emergencyCfg.notification.channelId, "blood_emergency_channel");
  assert.equal(emergencyCfg.notification.clickAction, "OPEN_BLOOD_REQUEST");

  const urgentCfg = selectAndroidNotificationConfig("URGENT");
  assert.equal(urgentCfg.priority, "high");
  assert.equal(urgentCfg.notification.channelId, "blood_emergency_channel");

  const normalCfg = selectAndroidNotificationConfig("NORMAL");
  assert.equal(normalCfg.priority, "normal");
  assert.equal(normalCfg.notification.channelId, "blood_general_channel");
  assert.equal(normalCfg.notification.clickAction, "OPEN_BLOOD_REQUEST");
});
