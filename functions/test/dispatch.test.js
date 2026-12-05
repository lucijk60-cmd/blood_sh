const { test } = require("node:test");
const assert = require("node:assert/strict");
const Module = require("node:module");

let usedSdkShim = false;
try {
  require.resolve("firebase-functions/v2/firestore", { paths: [__dirname, process.cwd()] });
} catch {
  usedSdkShim = true;
  const origLoad = Module._load;
  Module._load = function patchedLoad(request, parent, isMain) {
    if (request === "firebase-functions/v2/firestore") {
      return {
        onDocumentCreated: (opts, handler) => {
          const wrapped = (event) => handler(event);
          wrapped.__endpoint = { eventTrigger: { eventFilters: { document: opts.document, database: opts.database } } };
          return wrapped;
        },
        onDocumentUpdated: (opts, handler) => {
          const wrapped = (event) => handler(event);
          wrapped.__endpoint = { eventTrigger: { eventFilters: { document: opts.document, database: opts.database } } };
          return wrapped;
        },
        onDocumentWritten: (opts, handler) => {
          const wrapped = (event) => handler(event);
          wrapped.__endpoint = { eventTrigger: { eventFilters: { document: opts.document, database: opts.database } } };
          return wrapped;
        },
      };
    }
    if (request === "firebase-functions/logger") {
      return { info() {}, warn() {}, error() {}, debug() {} };
    }
    if (request === "firebase-admin/app") {
      return { initializeApp() {} };
    }
    if (request === "firebase-admin/auth") {
      return {
        getAuth() {
          return {
            getUser: async () => ({ customClaims: {} }),
            setCustomUserClaims: async () => {},
            revokeRefreshTokens: async () => {},
          };
        },
      };
    }
    if (request === "firebase-admin/firestore") {
      return {
        getFirestore(databaseId) {
          return { databaseId, _databaseId: databaseId };
        },
        FieldValue: { serverTimestamp: () => "SERVER_TIMESTAMP" },
      };
    }
    if (request === "firebase-admin/messaging") {
      return {
        getMessaging() {
          return { sendEachForMulticast: async () => ({ responses: [] }) };
        },
      };
    }
    return origLoad.apply(this, arguments);
  };
}

const fn = require("../index");

const {
  DATABASE_ID,
  db: exportedDb,
  dispatchBloodRequestNotifications,
  processTargetedNotification,
  syncAdminCustomClaims,
  handleBloodRequestCreated,
  handleBloodRequestVerified,
  handleAdminRoleWritten,
} = fn._internal;

function createInMemoryFirestore(seed = {}) {
  const store = new Map();
  for (const [colName, docsObj] of Object.entries(seed)) {
    const colMap = new Map();
    for (const [docId, docData] of Object.entries(docsObj)) {
      colMap.set(docId, { ...docData });
    }
    store.set(colName, colMap);
  }

  function ensureCol(colName) {
    if (!store.has(colName)) store.set(colName, new Map());
    return store.get(colName);
  }

  function makeRef(colName, docId) {
    const path = `${colName}/${docId}`;
    return {
      id: docId,
      path,
      async get() {
        const val = ensureCol(colName).get(docId);
        return {
          id: docId,
          ref: this,
          exists: val !== undefined,
          data: () => (val ? { ...val } : undefined),
        };
      },
      async update(updates) {
        const existing = ensureCol(colName).get(docId);
        if (!existing) throw new Error(`Doc not found: ${path}`);
        ensureCol(colName).set(docId, { ...existing, ...updates });
      },
    };
  }

  function makeQuery(colName, filters = []) {
    return {
      where(field, op, val) {
        return makeQuery(colName, [...filters, { field, op, val }]);
      },
      async get() {
        const docs = [];
        for (const [docId, docData] of ensureCol(colName).entries()) {
          const matches = filters.every((f) => {
            if (f.op === "==") return docData[f.field] === f.val;
            return false;
          });
          if (matches) {
            const ref = makeRef(colName, docId);
            docs.push({ id: docId, ref, exists: true, data: () => ({ ...docData }) });
          }
        }
        return { docs };
      },
    };
  }

  let txQueue = Promise.resolve();
  const fakeDb = {
    _store: store,
    collection(colName) {
      return {
        doc(docId) {
          return makeRef(colName, docId);
        },
        where(field, op, val) {
          return makeQuery(colName, [{ field, op, val }]);
        },
      };
    },
    async getAll(...refs) {
      return Promise.all(refs.map((r) => r.get()));
    },
    runTransaction(fnBody) {
      const next = txQueue.then(async () => {
        const staged = [];
        const tx = {
          async get(ref) {
            return ref.get();
          },
          async getAll(...refs) {
            return Promise.all(refs.map((r) => r.get()));
          },
          set(ref, data) {
            staged.push({ type: "set", ref, data: { ...data } });
          },
          update(ref, data) {
            staged.push({ type: "update", ref, data: { ...data } });
          },
        };
        const result = await fnBody(tx);
        for (const op of staged) {
          const [colName, docId] = op.ref.path.split("/");
          if (op.type === "set") {
            ensureCol(colName).set(docId, op.data);
          } else if (op.type === "update") {
            const prev = ensureCol(colName).get(docId) || {};
            ensureCol(colName).set(docId, { ...prev, ...op.data });
          }
        }
        return result;
      });
      txQueue = next.catch(() => {});
      return next;
    },
    batch() {
      const ops = [];
      return {
        update(ref, data) {
          ops.push({ type: "update", ref, data: { ...data } });
        },
        delete(ref) {
          ops.push({ type: "delete", ref });
        },
        async commit() {
          for (const op of ops) {
            const [colName, docId] = op.ref.path.split("/");
            if (op.type === "update") {
              const prev = ensureCol(colName).get(docId) || {};
              ensureCol(colName).set(docId, { ...prev, ...op.data });
            } else if (op.type === "delete") {
              ensureCol(colName).delete(docId);
            }
          }
        },
      };
    },
  };

  return fakeDb;
}

test("Cloud Functions initialize exact named Firestore database and expose only valid triggers", () => {
  assert.equal(DATABASE_ID, "ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83");
  const resolvedDatabaseId =
    typeof exportedDb.databaseId === "string"
      ? exportedDb.databaseId
      : exportedDb._databaseId?.database || exportedDb._databaseId;
  assert.equal(
    resolvedDatabaseId,
    "ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83"
  );
  assert.deepEqual(
    Object.keys(fn).sort(),
    ["onAdminRoleWritten", "onBloodRequestCreated", "onBloodRequestVerified", "onTargetedNotificationQueued"]
  );
  assert.equal(fn.onAdminRoleWritten.__endpoint?.eventTrigger?.eventFilters?.database, DATABASE_ID);
  assert.equal(fn.onBloodRequestCreated.__endpoint?.eventTrigger?.eventFilters?.database, DATABASE_ID);
  assert.equal(fn.onBloodRequestVerified.__endpoint?.eventTrigger?.eventFilters?.database, DATABASE_ID);
  assert.equal(fn.onTargetedNotificationQueued.__endpoint?.eventTrigger?.eventFilters?.database, DATABASE_ID);
  assert.equal(typeof usedSdkShim, "boolean");
});

test("dispatchBloodRequestNotifications excludes requester, suspended users, unavailable donors, and enforces concurrent idempotency", async () => {
  const db = createInMemoryFirestore({
    deviceTokens: {
      owner_tok: { userId: "owner_1", fcmToken: "token_owner_12345", bloodGroup: "O-", notificationsEnabled: true },
      suspended_tok: { userId: "susp_1", fcmToken: "token_susp_12345", bloodGroup: "O+", notificationsEnabled: true },
      unavail_tok: { userId: "unavail_1", fcmToken: "token_unav_12345", bloodGroup: "O+", notificationsEnabled: true },
      incompat_tok: { userId: "incompat_1", fcmToken: "token_inc_12345", bloodGroup: "A+", notificationsEnabled: true },
      donor1_devA: { userId: "donor_1", fcmToken: "token_donor1_a_12345", bloodGroup: "O-", notificationsEnabled: true },
      donor1_devB: { userId: "donor_1", fcmToken: "token_donor1_b_12345", bloodGroup: "O-", notificationsEnabled: true },
    },
    users: {
      susp_1: { accountStatus: "SUSPENDED" },
      donor_1: { accountStatus: "ACTIVE" },
    },
    donors: {
      unavail_1: { available: false },
      donor_1: { available: true },
    },
  });

  const sentBatches = [];
  const messaging = {
    async sendEachForMulticast(msg) {
      sentBatches.push(msg);
      return {
        responses: msg.tokens.map(() => ({ success: true })),
      };
    },
  };

  const reqData = {
    userId: "owner_1",
    bloodGroup: "O+",
    hospitalName: "Cumilla Medical",
    upazila: "Burichang",
    locationDetail: "ICU",
    unitsRequired: 2,
    requiredDateTimeText: "Today",
    requiredAtMillis: Date.now() + 3600_000,
    urgencyLevel: "EMERGENCY",
    status: "URGENT",
    verificationStatus: "VERIFIED",
  };

  // Concurrent / duplicate execution for same request must dispatch exactly once to donor_1
  const [res1, res2] = await Promise.all([
    dispatchBloodRequestNotifications("req_abc", reqData, { db, messaging, serverTimestamp: () => "TS" }),
    dispatchBloodRequestNotifications("req_abc", reqData, { db, messaging, serverTimestamp: () => "TS" }),
  ]);

  const totalDispatched = res1.dispatchedUsers + res2.dispatchedUsers;
  assert.equal(totalDispatched, 1);
  assert.equal(sentBatches.length, 1);
  assert.deepEqual(sentBatches[0].tokens, ["token_donor1_a_12345", "token_donor1_b_12345"]);
  assert.equal(sentBatches[0].android.notification.channelId, "blood_emergency_channel");

  const notifDoc = db._store.get("notifications").get("req_abc_donor_1");
  assert.equal(notifDoc.deliveryStatus, "SENT");
  assert.equal(notifDoc.targetedDeviceCount, 2);
  assert.equal(notifDoc.successCount, 2);
  assert.equal(notifDoc.failureCount, 0);
  assert.equal(notifDoc.partialFailure, false);
});

test("dispatchBloodRequestNotifications suppresses rejected, cancelled, fulfilled, unverified, and expired requests", async () => {
  const db = createInMemoryFirestore({
    deviceTokens: {
      donor_tok: { userId: "donor_1", fcmToken: "token_donor1_12345", bloodGroup: "O+", notificationsEnabled: true },
    },
  });
  let fcmCalls = 0;
  const messaging = {
    async sendEachForMulticast() {
      fcmCalls += 1;
      return { responses: [] };
    },
  };

  const base = {
    userId: "owner_1",
    bloodGroup: "O+",
    status: "ACTIVE",
    verificationStatus: "VERIFIED",
    requiredAtMillis: Date.now() + 3600_000,
  };

  assert.equal((await dispatchBloodRequestNotifications("r1", { ...base, verificationStatus: "PENDING" }, { db, messaging })).skippedReason, "not_verified");
  assert.equal((await dispatchBloodRequestNotifications("r2", { ...base, verificationStatus: "REJECTED" }, { db, messaging })).skippedReason, "not_verified");
  assert.equal((await dispatchBloodRequestNotifications("r3", { ...base, status: "CANCELLED" }, { db, messaging })).skippedReason, "inactive_status");
  assert.equal((await dispatchBloodRequestNotifications("r4", { ...base, status: "FULFILLED" }, { db, messaging })).skippedReason, "inactive_status");
  assert.equal(
    (await dispatchBloodRequestNotifications("r5", { ...base, requiredAtMillis: Date.now() - 10 * 3600_000 }, { db, messaging })).skippedReason,
    "expired"
  );
  assert.equal(fcmCalls, 0);
});

test("dispatchBloodRequestNotifications handles partial multicast failure, cleans only invalid tokens, and selects general channel for NORMAL requests", async () => {
  const db = createInMemoryFirestore({
    deviceTokens: {
      d_ok: { userId: "donor_1", fcmToken: "token_ok_12345", bloodGroup: "B+", notificationsEnabled: true },
      d_unreg: { userId: "donor_1", fcmToken: "token_unreg_12345", bloodGroup: "B+", notificationsEnabled: true },
      d_transient: { userId: "donor_1", fcmToken: "token_transient_12345", bloodGroup: "B+", notificationsEnabled: true },
    },
  });

  let capturedAndroidCfg = null;
  const messaging = {
    async sendEachForMulticast(msg) {
      capturedAndroidCfg = msg.android;
      return {
        responses: [
          { success: true },
          { success: false, error: { code: "messaging/registration-token-not-registered", message: "Not registered" } },
          { success: false, error: { code: "messaging/internal-error", message: "Temporary outage" } },
        ],
      };
    },
  };

  const res = await dispatchBloodRequestNotifications(
    "req_norm",
    {
      userId: "owner_1",
      bloodGroup: "B+",
      hospitalName: "Burichang Clinic",
      upazila: "Burichang",
      unitsRequired: 1,
      requiredDateTimeText: "Tomorrow",
      requiredAtMillis: Date.now() + 86400_000,
      urgencyLevel: "NORMAL",
      status: "ACTIVE",
      verificationStatus: "VERIFIED",
    },
    { db, messaging, serverTimestamp: () => "TS" }
  );

  assert.equal(res.dispatchedUsers, 1);
  assert.equal(res.cleanedTokens, 1);
  assert.equal(capturedAndroidCfg.priority, "normal");
  assert.equal(capturedAndroidCfg.notification.channelId, "blood_general_channel");

  const notifDoc = db._store.get("notifications").get("req_norm_donor_1");
  assert.equal(notifDoc.deliveryStatus, "SENT");
  assert.equal(notifDoc.targetedDeviceCount, 3);
  assert.equal(notifDoc.successCount, 1);
  assert.equal(notifDoc.failureCount, 2);
  assert.equal(notifDoc.partialFailure, true);
  assert.ok(notifDoc.errorMessage);

  // Only unregistered token was deleted; healthy & transient-error tokens remain
  assert.equal(db._store.get("deviceTokens").has("d_ok"), true);
  assert.equal(db._store.get("deviceTokens").has("d_unreg"), false);
  assert.equal(db._store.get("deviceTokens").has("d_transient"), true);
});

test("dispatchBloodRequestNotifications and processTargetedNotification finalize SENDING docs to FAILED if multicast throws", async () => {
  const db = createInMemoryFirestore({
    deviceTokens: {
      d1: { userId: "donor_1", fcmToken: "token_donor1_12345", bloodGroup: "A+", notificationsEnabled: true },
    },
    notifications: {
      targeted_1: {
        userId: "donor_1",
        requestId: "req_t1",
        title: "Update",
        body: "General notice",
        urgencyLevel: "NORMAL",
        channel: "FCM",
        deliveryStatus: "ATTEMPTED",
        readFlag: false,
      },
    },
  });

  const throwingMessaging = {
    async sendEachForMulticast() {
      throw new Error("FCM transport timeout");
    },
  };

  const broadcastRes = await dispatchBloodRequestNotifications(
    "req_fail",
    {
      userId: "owner_1",
      bloodGroup: "A+",
      hospitalName: "Hospital",
      upazila: "Burichang",
      unitsRequired: 1,
      requiredDateTimeText: "Now",
      requiredAtMillis: Date.now() + 3600_000,
      urgencyLevel: "URGENT",
      status: "URGENT",
      verificationStatus: "VERIFIED",
    },
    { db, messaging: throwingMessaging, serverTimestamp: () => "TS" }
  );
  assert.equal(broadcastRes.failedUsers, 1);
  const failedBroadcastDoc = db._store.get("notifications").get("req_fail_donor_1");
  assert.equal(failedBroadcastDoc.deliveryStatus, "FAILED");
  assert.match(failedBroadcastDoc.errorMessage, /FCM transport timeout/);

  const targetedRef = db.collection("notifications").doc("targeted_1");
  const targetedSnap = await targetedRef.get();
  const targetedRes = await processTargetedNotification(targetedSnap, targetedSnap.data(), {
    db,
    messaging: throwingMessaging,
    serverTimestamp: () => "TS",
  });
  assert.equal(targetedRes.status, "FAILED");
  assert.equal(db._store.get("notifications").get("targeted_1").deliveryStatus, "FAILED");

  // Re-running processTargetedNotification after FAILED/SENT does not double-send
  const retryRes = await processTargetedNotification(await targetedRef.get(), (await targetedRef.get()).data(), {
    db,
    messaging: throwingMessaging,
    serverTimestamp: () => "TS",
  });
  assert.equal(retryRes.status, "skipped");
});

test("syncAdminCustomClaims promotes SUPER_ADMIN/ADMIN, revokes USER/deleted roles, and handles errors safely", async () => {
  const claimCalls = [];
  const revokedUids = [];
  const mockAuth = {
    claimsByUid: new Map([
      ["u1", { customClaims: { existingFlag: true } }],
      ["u2", { customClaims: { role: "SUPER_ADMIN", superAdmin: true, keepMe: 1 } }],
    ]),
    async getUser(uid) {
      if (!this.claimsByUid.has(uid)) {
        const err = new Error("User not found");
        err.code = "auth/user-not-found";
        throw err;
      }
      return this.claimsByUid.get(uid);
    },
    async setCustomUserClaims(uid, claims) {
      claimCalls.push({ uid, claims });
      this.claimsByUid.set(uid, { customClaims: claims });
    },
    async revokeRefreshTokens(uid) {
      revokedUids.push(uid);
    },
  };

  // Promote u1 to SUPER_ADMIN while preserving existing unrelated claim
  const resSuper = await syncAdminCustomClaims("u1", { role: "SUPER_ADMIN" }, { auth: mockAuth });
  assert.deepEqual(resSuper, { updated: true, role: "SUPER_ADMIN", superAdmin: true });
  assert.deepEqual(claimCalls[0].claims, { existingFlag: true, role: "SUPER_ADMIN", superAdmin: true });

  // Demote u1 to ADMIN (removes superAdmin boolean)
  const resAdmin = await syncAdminCustomClaims("u1", { role: "ADMIN" }, { auth: mockAuth });
  assert.deepEqual(resAdmin, { updated: true, role: "ADMIN", superAdmin: false });
  assert.deepEqual(claimCalls[1].claims, { existingFlag: true, role: "ADMIN" });

  // Demote u2 to USER -> revokes admin claims & refresh tokens, keeps keepMe
  const resRevoke = await syncAdminCustomClaims("u2", { role: "USER" }, { auth: mockAuth });
  assert.deepEqual(resRevoke, { updated: true, role: "USER", superAdmin: false });
  assert.deepEqual(claimCalls[2].claims, { keepMe: 1 });
  assert.deepEqual(revokedUids, ["u2"]);

  // Delete u1 doc (afterData = null) -> revokes admin claims
  const resDelete = await syncAdminCustomClaims("u1", null, { auth: mockAuth });
  assert.deepEqual(resDelete, { updated: true, role: "USER", superAdmin: false });
  assert.deepEqual(claimCalls[3].claims, { existingFlag: true });
  assert.deepEqual(revokedUids, ["u2", "u1"]);

  // Missing auth user fails gracefully without throwing
  const resMissing = await syncAdminCustomClaims("missing_uid", { role: "ADMIN" }, { auth: mockAuth });
  assert.equal(resMissing.updated, false);
  assert.equal(resMissing.errorCode, "auth/user-not-found");
});

test("Trigger handlers skip PENDING creates and non-verification edits on already-verified requests", async () => {
  const pendingRes = await handleBloodRequestCreated({
    params: { requestId: "req_pending" },
    data: { data: () => ({ verificationStatus: "PENDING", status: "ACTIVE" }) },
  });
  assert.equal(pendingRes.skippedReason, "not_verified");

  const alreadyVerifiedRes = await handleBloodRequestVerified({
    params: { requestId: "req_already_verified" },
    data: {
      before: { data: () => ({ verificationStatus: "VERIFIED", status: "ACTIVE" }) },
      after: { data: () => ({ verificationStatus: "VERIFIED", status: "FULFILLED" }) },
    },
  });
  assert.equal(alreadyVerifiedRes.skippedReason, "not_newly_verified");

  const mockAuth = {
    async getUser() {
      return { customClaims: {} };
    },
    async setCustomUserClaims() {},
    async revokeRefreshTokens() {},
  };
  const roleRes = await handleAdminRoleWritten(
    {
      params: { userId: "admin_1" },
      data: { after: { exists: true, data: () => ({ role: "ADMIN" }) } },
    },
    { auth: mockAuth }
  );
  assert.deepEqual(roleRes, { updated: true, role: "ADMIN", superAdmin: false });
});

