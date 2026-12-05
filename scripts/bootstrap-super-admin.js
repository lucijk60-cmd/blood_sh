#!/usr/bin/env node
"use strict";

/**
 * Idempotent CLI script to bootstrap or revoke a BloodConnect SUPER_ADMIN.
 *
 * Uses Application Default Credentials (GOOGLE_APPLICATION_CREDENTIALS or gcloud ADC).
 * Never embeds private keys in source code.
 *
 * Usage:
 *   node scripts/bootstrap-super-admin.js --email admin@example.org
 *   node scripts/bootstrap-super-admin.js --uid <FIREBASE_AUTH_UID>
 *   node scripts/bootstrap-super-admin.js --uid <FIREBASE_AUTH_UID> --revoke
 *
 * Optional flags:
 *   --project  <PROJECT_ID>   Defaults to gen-lang-client-0827143271
 *   --database <DATABASE_ID>  Defaults to ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83
 */

const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");

const DEFAULT_PROJECT_ID = "gen-lang-client-0827143271";
const DEFAULT_DATABASE_ID = "ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83";

function parseArgs(argv) {
  const args = {
    uid: "",
    email: "",
    project: DEFAULT_PROJECT_ID,
    database: DEFAULT_DATABASE_ID,
    revoke: false,
  };
  for (let i = 0; i < argv.length; i += 1) {
    const token = argv[i];
    if (token === "--uid" && argv[i + 1]) {
      args.uid = argv[++i].trim();
    } else if (token === "--email" && argv[i + 1]) {
      args.email = argv[++i].trim();
    } else if (token === "--project" && argv[i + 1]) {
      args.project = argv[++i].trim();
    } else if (token === "--database" && argv[i + 1]) {
      args.database = argv[++i].trim();
    } else if (token === "--revoke") {
      args.revoke = true;
    } else if (token === "--help" || token === "-h") {
      args.help = true;
    }
  }
  return args;
}

function buildRoleClaims(existingClaims = {}, revoke = false) {
  const nextClaims = { ...existingClaims };
  if (revoke) {
    delete nextClaims.superAdmin;
    delete nextClaims.role;
  } else {
    nextClaims.role = "SUPER_ADMIN";
    nextClaims.superAdmin = true;
  }
  return nextClaims;
}

async function run() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help || (!opts.uid && !opts.email)) {
    console.log("Usage: node scripts/bootstrap-super-admin.js (--uid <uid> | --email <email>) [--revoke] [--project <id>] [--database <id>]");
    process.exit(opts.help ? 0 : 1);
  }

  initializeApp({
    credential: applicationDefault(),
    projectId: opts.project,
  });

  const auth = getAuth();
  const db = getFirestore(opts.database);

  const userRecord = opts.uid
    ? await auth.getUser(opts.uid)
    : await auth.getUserByEmail(opts.email);

  const targetUid = userRecord.uid;
  const targetEmail = userRecord.email || opts.email || "";
  const updatedClaims = buildRoleClaims(userRecord.customClaims || {}, opts.revoke);

  await auth.setCustomUserClaims(targetUid, updatedClaims);
  await auth.revokeRefreshTokens(targetUid);

  const roleRef = db.collection("adminRoles").doc(targetUid);
  if (opts.revoke) {
    await roleRef.set(
      {
        userId: targetUid,
        email: targetEmail,
        role: "USER",
        assignedBy: "cli_bootstrap",
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
    console.log(`Revoked SUPER_ADMIN claims and set adminRoles/${targetUid} to USER on database ${opts.database}.`);
  } else {
    const existing = await roleRef.get();
    const payload = {
      userId: targetUid,
      email: targetEmail,
      role: "SUPER_ADMIN",
      assignedBy: "cli_bootstrap",
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (!existing.exists) {
      payload.createdAt = FieldValue.serverTimestamp();
    }
    await roleRef.set(payload, { merge: true });
    console.log(`Bootstrapped SUPER_ADMIN claims and adminRoles/${targetUid} on database ${opts.database}.`);
    console.log("Note: Target user should sign out and sign back in to refresh their ID token.");
  }
}

if (require.main === module) {
  run().catch((err) => {
    console.error("Bootstrap failed:", err && err.message ? err.message : String(err));
    process.exit(1);
  });
}

module.exports = { parseArgs, buildRoleClaims };
