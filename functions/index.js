const { onDocumentCreated, onDocumentUpdated, onDocumentWritten } = require("firebase-functions/v2/firestore");
const logger = require("firebase-functions/logger");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const {
  compatibleDonorGroups,
  isExpiredRequest,
  shouldNotifyTokenForRequest,
  isInvalidTokenErrorCode,
  buildRequestNotificationPayload,
  selectAndroidNotificationConfig,
} = require("./helpers");

initializeApp();

const DATABASE_ID = "ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83";
const defaultDb = getFirestore(DATABASE_ID);
const defaultMessaging = getMessaging();
const ADMIN_PRIVILEGED_ROLES = new Set(["SUPER_ADMIN", "ADMIN", "MODERATOR", "VERIFIED_VOLUNTEER"]);

function chunkArray(arr, size) {
  const chunks = [];
  for (let i = 0; i < arr.length; i += size) {
    chunks.push(arr.slice(i, i + size));
  }
  return chunks;
}

/**
 * Idempotently dispatches FCM notifications to eligible donors' active devices
 * when a blood request is verified and active/urgent.
 *
 * Safeguards:
 * - Never notifies the request creator (`reqData.userId`).
 * - Skips expired, REJECTED, or terminal (`FULFILLED`, `CANCELLED`) or non-VERIFIED requests.
 * - Filters out suspended users and donors marked `available == false`.
 * - Groups multiple device tokens per userId so a user with phone + tablet receives
 *   push on all their devices while maintaining 1 idempotent notification record.
 * - Claims `notifications/{requestId}_{userId}` in a Firestore transaction (`SENDING`)
 *   before multicast so concurrent triggers or retries never send duplicate alerts.
 * - Tracks per-user multicast successCount/failureCount/targetedDeviceCount/partialFailure.
 * - Recovers cleanly to FAILED if multicast throws an exception so docs never stall in SENDING.
 * - Cleans up only expired/unregistered tokens returned by FCM (deduplicated).
 */
async function dispatchBloodRequestNotifications(requestId, reqData, deps = {}) {
  const db = deps.db || defaultDb;
  const messaging = deps.messaging || defaultMessaging;
  const serverTimestamp = deps.serverTimestamp || (() => FieldValue.serverTimestamp());

  if (!requestId || !reqData) return { dispatchedUsers: 0, skippedReason: "missing_data" };
  if (reqData.verificationStatus !== "VERIFIED") {
    return { dispatchedUsers: 0, skippedReason: "not_verified" };
  }
  if (!["URGENT", "ACTIVE"].includes(reqData.status)) {
    return { dispatchedUsers: 0, skippedReason: "inactive_status" };
  }
  if (isExpiredRequest(reqData)) {
    logger.info("Skipping FCM broadcast for expired blood request", { requestId });
    return { dispatchedUsers: 0, skippedReason: "expired" };
  }

  const compatible = compatibleDonorGroups(reqData.bloodGroup);
  if (compatible.length === 0) {
    logger.warn("Invalid blood group on verified request", { requestId, bloodGroup: reqData.bloodGroup });
    return { dispatchedUsers: 0, skippedReason: "invalid_blood_group" };
  }

  const tokensSnap = await db
    .collection("deviceTokens")
    .where("notificationsEnabled", "==", true)
    .get();

  const tokensByUser = new Map();
  for (const doc of tokensSnap.docs) {
    const tokenData = doc.data();
    if (!shouldNotifyTokenForRequest(tokenData, reqData, compatible)) continue;
    const list = tokensByUser.get(tokenData.userId) || [];
    list.push({ tokenRef: doc.ref, fcmToken: tokenData.fcmToken });
    tokensByUser.set(tokenData.userId, list);
  }

  if (tokensByUser.size === 0) {
    logger.info("No eligible device tokens found for verified request", { requestId, bloodGroup: reqData.bloodGroup });
    return { dispatchedUsers: 0, skippedReason: "no_eligible_tokens" };
  }

  const candidateUserIds = Array.from(tokensByUser.keys());

  // Batch check donor availability (`available !== false`) and user suspension status
  const eligibleUserIds = [];
  for (const userChunk of chunkArray(candidateUserIds, 100)) {
    const donorRefs = userChunk.map((uid) => db.collection("donors").doc(uid));
    const userRefs = userChunk.map((uid) => db.collection("users").doc(uid));
    const [donorSnaps, userSnaps] = await Promise.all([
      db.getAll(...donorRefs),
      db.getAll(...userRefs),
    ]);

    userChunk.forEach((uid, idx) => {
      const donorSnap = donorSnaps[idx];
      const userSnap = userSnaps[idx];
      if (userSnap.exists && userSnap.data()?.accountStatus === "SUSPENDED") return;
      if (donorSnap.exists && donorSnap.data()?.available === false) return;
      eligibleUserIds.push(uid);
    });
  }

  if (eligibleUserIds.length === 0) {
    return { dispatchedUsers: 0, skippedReason: "all_donors_unavailable_or_suspended" };
  }

  const payload = buildRequestNotificationPayload(requestId, reqData);
  const androidConfig = selectAndroidNotificationConfig(reqData.urgencyLevel);

  // Atomically claim notification docs per userId in small batches to prevent duplicate sends on retry
  const claimedEntries = [];
  for (const userChunk of chunkArray(eligibleUserIds, 50)) {
    await db.runTransaction(async (tx) => {
      const notifRefs = userChunk.map((uid) => db.collection("notifications").doc(`${requestId}_${uid}`));
      const existingSnaps = await tx.getAll(...notifRefs);
      userChunk.forEach((uid, idx) => {
        if (!existingSnaps[idx].exists) {
          const notifRef = notifRefs[idx];
          const userDevices = tokensByUser.get(uid) || [];
          tx.set(notifRef, {
            userId: uid,
            requestId,
            title: payload.title,
            body: payload.body,
            bloodGroup: reqData.bloodGroup,
            hospitalName: String(reqData.hospitalName || "").slice(0, 120),
            locationText: payload.locationText,
            urgencyLevel: String(reqData.urgencyLevel || "URGENT"),
            channel: "FCM",
            deliveryStatus: "SENDING",
            targetedDeviceCount: userDevices.length,
            readFlag: false,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          claimedEntries.push({
            uid,
            notifRef,
            devices: userDevices,
          });
        }
      });
    });
  }

  if (claimedEntries.length === 0) {
    logger.info("All eligible users already notified for request", { requestId });
    return { dispatchedUsers: 0, skippedReason: "already_notified" };
  }

  // Flatten all device tokens for claimed users while tracking user ownership
  const flatTargets = [];
  const perUserResults = new Map();
  for (const entry of claimedEntries) {
    perUserResults.set(entry.uid, {
      notifRef: entry.notifRef,
      targetedDeviceCount: entry.devices.length,
      successCount: 0,
      failureCount: 0,
      firstError: "",
    });
    for (const dev of entry.devices) {
      flatTargets.push({
        uid: entry.uid,
        tokenRef: dev.tokenRef,
        fcmToken: dev.fcmToken,
      });
    }
  }

  const staleTokenMap = new Map();
  for (const tokenBatch of chunkArray(flatTargets, 500)) {
    const message = {
      tokens: tokenBatch.map((t) => t.fcmToken),
      notification: { title: payload.title, body: payload.body },
      data: payload.data,
      android: androidConfig,
    };

    try {
      const response = await messaging.sendEachForMulticast(message);
      response.responses.forEach((res, idx) => {
        const target = tokenBatch[idx];
        const userRes = perUserResults.get(target.uid);
        if (!userRes) return;
        if (res.success) {
          userRes.successCount += 1;
        } else {
          userRes.failureCount += 1;
          const errCode = res.error?.code || "UNKNOWN";
          if (!userRes.firstError) {
            userRes.firstError = String(res.error?.message || errCode).slice(0, 280);
          }
          if (isInvalidTokenErrorCode(errCode) && target.tokenRef) {
            staleTokenMap.set(target.tokenRef.path || target.fcmToken, target.tokenRef);
          }
        }
      });
    } catch (err) {
      const batchErr = String(err?.message || err || "FCM multicast request failed").slice(0, 280);
      logger.error("FCM multicast batch threw exception", { requestId, batchSize: tokenBatch.length, error: batchErr });
      for (const target of tokenBatch) {
        const userRes = perUserResults.get(target.uid);
        if (!userRes) continue;
        userRes.failureCount += 1;
        if (!userRes.firstError) {
          userRes.firstError = batchErr;
        }
      }
    }
  }

  // Write final SENT / FAILED outcomes + remove stale tokens in batches of <= 450
  const writeOps = [];
  let sentUsers = 0;
  let failedUsers = 0;
  for (const userRes of perUserResults.values()) {
    const anySuccess = userRes.successCount > 0;
    const partialFailure = anySuccess && userRes.failureCount > 0;
    if (anySuccess) sentUsers += 1;
    else failedUsers += 1;
    writeOps.push((batch) => {
      const updatePayload = {
        deliveryStatus: anySuccess ? "SENT" : "FAILED",
        targetedDeviceCount: userRes.targetedDeviceCount,
        successCount: userRes.successCount,
        failureCount: userRes.failureCount,
        partialFailure,
        updatedAt: serverTimestamp(),
      };
      if (!anySuccess || partialFailure) {
        updatePayload.errorMessage = userRes.firstError || "FCM delivery failed for one or more devices.";
      }
      batch.update(userRes.notifRef, updatePayload);
    });
  }
  const staleTokenRefs = Array.from(staleTokenMap.values());
  for (const staleRef of staleTokenRefs) {
    writeOps.push((batch) => batch.delete(staleRef));
  }
  for (const opsChunk of chunkArray(writeOps, 450)) {
    const batch = db.batch();
    opsChunk.forEach((fn) => fn(batch));
    await batch.commit();
  }

  logger.info("Blood request FCM broadcast complete", {
    requestId,
    bloodGroup: reqData.bloodGroup,
    targetedUsers: claimedEntries.length,
    sentUsers,
    failedUsers,
    cleanedTokens: staleTokenRefs.length,
  });

  return { dispatchedUsers: sentUsers, failedUsers, cleanedTokens: staleTokenRefs.length };
}

async function processTargetedNotification(snap, data, deps = {}) {
  const db = deps.db || defaultDb;
  const messaging = deps.messaging || defaultMessaging;
  const serverTimestamp = deps.serverTimestamp || (() => FieldValue.serverTimestamp());

  if (!snap || !data || data.channel !== "FCM" || data.deliveryStatus !== "ATTEMPTED") {
    return { status: "skipped" };
  }

  // Atomically transition ATTEMPTED -> SENDING so retries cannot double-send
  const claimed = await db.runTransaction(async (tx) => {
    const fresh = await tx.get(snap.ref);
    const freshData = fresh.data();
    if (!fresh.exists || !freshData || freshData.deliveryStatus !== "ATTEMPTED") {
      return false;
    }
    tx.update(snap.ref, {
      deliveryStatus: "SENDING",
      updatedAt: serverTimestamp(),
    });
    return true;
  });
  if (!claimed) return { status: "already_claimed" };

  const tokensSnap = await db
    .collection("deviceTokens")
    .where("userId", "==", data.userId)
    .where("notificationsEnabled", "==", true)
    .get();

  const validTokenDocs = tokensSnap.docs.filter(
    (d) => typeof d.data().fcmToken === "string" && d.data().fcmToken.length >= 10
  );

  if (validTokenDocs.length === 0) {
    await snap.ref.update({
      deliveryStatus: "FAILED",
      targetedDeviceCount: 0,
      successCount: 0,
      failureCount: 0,
      partialFailure: false,
      errorMessage: "No registered active device token found for recipient.",
      updatedAt: serverTimestamp(),
    });
    return { status: "FAILED", successCount: 0, failureCount: 0, cleanedTokens: 0 };
  }

  const androidConfig = selectAndroidNotificationConfig(data.urgencyLevel);
  let successCount = 0;
  let failureCount = 0;
  let firstErr = "";
  const staleMap = new Map();

  for (const batchDocs of chunkArray(validTokenDocs, 500)) {
    try {
      const res = await messaging.sendEachForMulticast({
        tokens: batchDocs.map((d) => d.data().fcmToken),
        notification: { title: String(data.title || ""), body: String(data.body || "") },
        data: {
          requestId: String(data.requestId || ""),
          bloodGroup: String(data.bloodGroup || ""),
          hospitalName: String(data.hospitalName || ""),
          locationText: String(data.locationText || ""),
          urgencyLevel: String(data.urgencyLevel || "URGENT"),
          title: String(data.title || ""),
          body: String(data.body || ""),
        },
        android: androidConfig,
      });

      res.responses.forEach((r, idx) => {
        if (r.success) {
          successCount += 1;
        } else {
          failureCount += 1;
          const errCode = r.error?.code || "UNKNOWN";
          if (!firstErr) firstErr = String(r.error?.message || errCode).slice(0, 280);
          if (isInvalidTokenErrorCode(errCode)) {
            const ref = batchDocs[idx].ref;
            staleMap.set(ref.path || String(idx), ref);
          }
        }
      });
    } catch (err) {
      failureCount += batchDocs.length;
      if (!firstErr) firstErr = String(err?.message || err || "FCM multicast failed").slice(0, 280);
      logger.error("Targeted notification multicast threw exception", {
        notificationId: snap.id,
        error: firstErr,
      });
    }
  }

  const staleRefs = Array.from(staleMap.values());
  const partialFailure = successCount > 0 && failureCount > 0;
  const finalStatus = successCount > 0 ? "SENT" : "FAILED";
  const cleanupBatch = db.batch();
  staleRefs.forEach((ref) => cleanupBatch.delete(ref));
  const updatePayload = {
    deliveryStatus: finalStatus,
    targetedDeviceCount: validTokenDocs.length,
    successCount,
    failureCount,
    partialFailure,
    updatedAt: serverTimestamp(),
  };
  if (finalStatus === "FAILED" || partialFailure) {
    updatePayload.errorMessage = firstErr || "FCM multicast failed.";
  }
  cleanupBatch.update(snap.ref, updatePayload);
  await cleanupBatch.commit();

  logger.info("Targeted notification processed", {
    notificationId: snap.id,
    userId: data.userId,
    successCount,
    failureCount,
    cleanedTokens: staleRefs.length,
  });

  return {
    status: finalStatus,
    targetedDeviceCount: validTokenDocs.length,
    successCount,
    failureCount,
    partialFailure,
    cleanedTokens: staleRefs.length,
  };
}

async function syncAdminCustomClaims(userId, afterData, deps = {}) {
  const auth = deps.auth || getAuth();
  if (!userId) return { updated: false, skippedReason: "missing_user_id" };

  try {
    const userRecord = await auth.getUser(userId);
    const existingClaims = { ...(userRecord.customClaims || {}) };
    const rawRole = afterData && typeof afterData.role === "string" ? afterData.role.trim() : "";

    if (!afterData || !ADMIN_PRIVILEGED_ROLES.has(rawRole)) {
      delete existingClaims.role;
      delete existingClaims.superAdmin;
      await auth.setCustomUserClaims(userId, existingClaims);
      await auth.revokeRefreshTokens(userId);
      logger.info("Revoked admin custom claims for user", { userId });
      return { updated: true, role: "USER", superAdmin: false };
    }

    existingClaims.role = rawRole;
    if (rawRole === "SUPER_ADMIN") {
      existingClaims.superAdmin = true;
    } else {
      delete existingClaims.superAdmin;
    }
    await auth.setCustomUserClaims(userId, existingClaims);
    logger.info("Synchronized admin custom claims for user", { userId, role: rawRole });
    return { updated: true, role: rawRole, superAdmin: rawRole === "SUPER_ADMIN" };
  } catch (err) {
    logger.error("Failed to synchronize admin custom claims", {
      userId,
      errorCode: err?.code || "UNKNOWN",
    });
    return { updated: false, errorCode: err?.code || "UNKNOWN" };
  }
}

async function handleBloodRequestCreated(event, deps = {}) {
  const reqData = event.data?.data();
  if (!reqData) return { dispatchedUsers: 0, skippedReason: "missing_data" };
  if (reqData.verificationStatus === "VERIFIED") {
    return dispatchBloodRequestNotifications(event.params?.requestId, reqData, deps);
  }
  return { dispatchedUsers: 0, skippedReason: "not_verified" };
}

async function handleBloodRequestVerified(event, deps = {}) {
  const before = event.data?.before?.data();
  const after = event.data?.after?.data();
  if (!before || !after) return { dispatchedUsers: 0, skippedReason: "missing_data" };

  const justVerified =
    before.verificationStatus !== "VERIFIED" && after.verificationStatus === "VERIFIED";
  if (justVerified) {
    return dispatchBloodRequestNotifications(event.params?.requestId, after, deps);
  }
  return { dispatchedUsers: 0, skippedReason: "not_newly_verified" };
}

async function handleAdminRoleWritten(event, deps = {}) {
  const userId = event.params?.userId;
  const afterSnap = event.data?.after;
  const afterData = afterSnap && afterSnap.exists ? afterSnap.data() : null;
  return syncAdminCustomClaims(userId, afterData, deps);
}

exports.onBloodRequestCreated = onDocumentCreated(
  {
    document: "bloodRequests/{requestId}",
    database: DATABASE_ID,
  },
  (event) => handleBloodRequestCreated(event)
);

exports.onBloodRequestVerified = onDocumentUpdated(
  {
    document: "bloodRequests/{requestId}",
    database: DATABASE_ID,
  },
  (event) => handleBloodRequestVerified(event)
);

exports.onTargetedNotificationQueued = onDocumentCreated(
  {
    document: "notifications/{notificationId}",
    database: DATABASE_ID,
  },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const data = snap.data();
    await processTargetedNotification(snap, data);
  }
);

exports.onAdminRoleWritten = onDocumentWritten(
  {
    document: "adminRoles/{userId}",
    database: DATABASE_ID,
  },
  (event) => handleAdminRoleWritten(event)
);

Object.defineProperty(exports, "_internal", {
  enumerable: false,
  value: {
    DATABASE_ID,
    db: defaultDb,
    dispatchBloodRequestNotifications,
    processTargetedNotification,
    syncAdminCustomClaims,
    handleBloodRequestCreated,
    handleBloodRequestVerified,
    handleAdminRoleWritten,
  },
});
