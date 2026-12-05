/**
 * Pure domain helpers for BloodConnect Cloud Functions.
 * Extracted for deterministic unit testing and shared validation.
 *
 * Medical notice: compatibleDonorGroups implements standard ABO/Rh RBC
 * donor filtering to narrow outreach. Final compatibility MUST always be
 * confirmed by qualified medical personnel via hospital cross-matching.
 */

const VALID_BLOOD_GROUPS = ["A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-"];

function compatibleDonorGroups(requestedGroup) {
  switch ((requestedGroup || "").trim().toUpperCase()) {
    case "A+": return ["A+", "A-", "O+", "O-"];
    case "A-": return ["A-", "O-"];
    case "B+": return ["B+", "B-", "O+", "O-"];
    case "B-": return ["B-", "O-"];
    case "AB+": return ["AB+", "AB-", "A+", "A-", "B+", "B-", "O+", "O-"];
    case "AB-": return ["AB-", "A-", "B-", "O-"];
    case "O+": return ["O+", "O-"];
    case "O-": return ["O-"];
    default: return VALID_BLOOD_GROUPS.includes((requestedGroup || "").trim().toUpperCase())
      ? [(requestedGroup || "").trim().toUpperCase()]
      : [];
  }
}

function isExpiredRequest(reqData, nowMs = Date.now()) {
  if (!reqData) return true;
  const requiredAt = Number(reqData.requiredAtMillis || 0);
  if (requiredAt <= 0) return false;
  const createdAtMs =
    typeof reqData.createdAt?.toMillis === "function"
      ? reqData.createdAt.toMillis()
      : Number(reqData.createdAtMillis || 0);
  const graceMs = 6 * 60 * 60 * 1000;
  // Immediate requests may record requiredAtMillis near createdAt; only consider
  // expired once both requiredAtMillis and createdAt (if known) are > 6 hours in the past.
  if (requiredAt + graceMs >= nowMs) return false;
  if (createdAtMs > 0 && createdAtMs + graceMs >= nowMs) return false;
  return true;
}

function shouldNotifyTokenForRequest(tokenData, reqData, compatibleGroups) {
  if (!tokenData || !reqData) return false;
  if (!tokenData.fcmToken || typeof tokenData.fcmToken !== "string" || tokenData.fcmToken.length < 10) {
    return false;
  }
  if (!tokenData.notificationsEnabled) return false;
  if (!tokenData.userId || tokenData.userId === reqData.userId) return false;
  if (tokenData.emergencyAlertsOnly && reqData.urgencyLevel !== "EMERGENCY") return false;
  if (tokenData.notifyMatchingGroup === false && reqData.urgencyLevel !== "EMERGENCY") {
    return false;
  }
  if (tokenData.bloodGroup && !compatibleGroups.includes(tokenData.bloodGroup)) {
    return false;
  }
  return true;
}

function isInvalidTokenErrorCode(errCode) {
  return (
    errCode === "messaging/registration-token-not-registered" ||
    errCode === "messaging/invalid-registration-token"
  );
}

function buildRequestNotificationPayload(requestId, reqData) {
  const bloodGroup = String(reqData.bloodGroup || "");
  const hospitalName = String(reqData.hospitalName || "");
  const upazila = String(reqData.upazila || "");
  const locationDetail = String(reqData.locationDetail || "");
  const units = reqData.unitsRequired || 1;
  const requiredWhen = String(reqData.requiredDateTimeText || "");
  const urgencyLevel = String(reqData.urgencyLevel || "URGENT");

  const title = `জরুরি ${bloodGroup} রক্তের প্রয়োজন!`.slice(0, 140);
  const body = `${hospitalName}, ${upazila} • ${units} ব্যাগ (${requiredWhen})`.slice(0, 500);
  const locationText = [locationDetail, upazila].filter(Boolean).join(", ").slice(0, 150);

  return {
    title,
    body,
    locationText,
    data: {
      requestId: String(requestId),
      bloodGroup,
      hospitalName: hospitalName.slice(0, 120),
      locationText,
      urgencyLevel,
      title,
      body,
    },
  };
}

function selectAndroidNotificationConfig(urgencyLevel) {
  const normalized = String(urgencyLevel || "").trim().toUpperCase();
  const isEmergency = normalized === "EMERGENCY" || normalized === "URGENT";
  return {
    priority: isEmergency ? "high" : "normal",
    notification: {
      channelId: isEmergency ? "blood_emergency_channel" : "blood_general_channel",
      clickAction: "OPEN_BLOOD_REQUEST",
    },
  };
}

module.exports = {
  VALID_BLOOD_GROUPS,
  compatibleDonorGroups,
  isExpiredRequest,
  shouldNotifyTokenForRequest,
  isInvalidTokenErrorCode,
  buildRequestNotificationPayload,
  selectAndroidNotificationConfig,
};
