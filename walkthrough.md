# BloodConnect — Critical Security, Privacy & Production Audit Remediation Report

Organization: **বুড়িচং ব্রাহ্মণপাড়া উপজেলা ব্লাড ফাউন্ডেশন ও সামাজিক সংগঠন**  
Package ID: `com.aistudio.bloodconnect.bbbfqx`  
Target Firebase Project: `gen-lang-client-0827143271`  
Target Firestore Database: `ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83`

---

# Security Summary

A source-code-based critical security, privacy, and production remediation audit was executed across `firestore.rules`, `firestore.indexes.json`, `firebase-blueprint.json`, Cloud Functions (`functions/index.js`), Admin bootstrap CLI (`scripts/bootstrap-super-admin.js`), Android repositories/ViewModels/UI screens, FCM token/message pipelines, diagnostic logging (`FirestoreErrorHandler.kt`), deep-link parsing (`IntentUtils.kt`), and automated verification suites.

Key before-vs-after security remediations:

| Area | Before Audit | After Remediation |
| :--- | :--- | :--- |
| **Blood Request Read Privacy (`firestore.rules`, `BloodRequestRepository.kt`)** | Any signed-in user could `get()` or `list()` non-cancelled requests regardless of `verificationStatus` (`PENDING`/`REJECTED`), and `medicalNotes` lived in the public root document. | Both `get` and `list` require `owner || isAdmin() || (verificationStatus == 'VERIFIED' && status in ['URGENT', 'ACTIVE', 'FULFILLED'])`; `observeFeedRequests()` queries `verificationStatus == 'VERIFIED'`; `medicalNotes` moved strictly to `/bloodRequests/{id}/private/contact` (`owner || admin` only). |
| **Public Phone Leakage on Inactive Requests (`firestore.rules`, `BloodRequestRepository.kt`, `CommonComponents.kt`, `RequestsAndCreateScreens.kt`)** | Cancelled, fulfilled, or rejected requests could retain `sharePhonePublicly = true` and a dialable `contactPhone`. | Rules (`isPhoneStrippedWhenInactive`), repository transitions (`updateRequestStatus`, `verifyRequestAdmin`), and UI (`BloodRequestCard`, `RequestDetailScreen`) clear and hide public phone numbers on `CANCELLED`, `FULFILLED`, and `REJECTED` requests. |
| **Atomic Multi-Document Writes & Retry Idempotency (`BloodRequestRepository.kt`, `DonorAndCommunityRepository.kt`, `firestore.rules`)** | Root document and `/private/contact` wrote sequentially, risking partial failure; retries could trigger duplicate errors; `auditLogs` failure could abort user mutations. | Both `createBloodRequest` and `saveDonorProfile` commit root + `/private/contact` atomically via `WriteBatch` (validated via `existsAfter`/`getAfter`); `createBloodRequest` uses idempotent `draftRequestId`; `updateRequestDetails` uses `runTransaction`; `auditLogs` executes post-commit via `runCatching`. |
| **Admin Bootstrap & Custom Claims (`firestore.rules`, `UserAndNotificationRepository.kt`, `Models.kt`, `functions/index.js`, `scripts/bootstrap-super-admin.js`)** | Hardcoded personal email (`isBootstrappedAdmin()`, `BOOTSTRAPPED_ADMIN_EMAIL`, default `OrganizationInfo.contactEmail`). | All hardcoded admin emails removed; authorization relies on Firebase Auth Custom Claims (`role` / `superAdmin`) with `adminRoles/{uid}` checked first for instant revocation, synced automatically via `onAdminRoleWritten`, and bootstrapped offline-safe via `scripts/bootstrap-super-admin.js` (ADC). |
| **Audit Logs, Donor Responses & Notifications Integrity (`firestore.rules`)** | `auditLogs` allowed arbitrary action strings from any user; `donorResponses` and response `notifications` did not check parent `verificationStatus == 'VERIFIED'`. | `auditLogs` splits `isUserAuditAction` vs `isAdmin() && isAdminAuditAction`; `donorResponses` enforces deterministic `{requestId}_{uid}` IDs and parent `VERIFIED` + non-terminal checks; response `notifications` enforce `userId != request.auth.uid` and parent `VERIFIED` + active status. |
| **PII Logging, Deep Links & FCM Hygiene (`FirestoreErrorHandler.kt`, `IntentUtils.kt`, `BloodConnectMessagingService.kt`, `FcmTokenManager.kt`)** | `handleFirestoreError` serialized UIDs and emails into `Log.e`; URI deep links read `lastPathSegment` without segment count validation; `onMessageReceived` didn't regex-check `requestId`. | Removed UID/email from `FirestoreErrorHandler` logs; `IntentUtils` requires `pathSegments.size == 1`; `BloodConnectMessagingService` regex-validates `requestId`; `FcmTokenManager` falls back safely to cached pending token on transient `token.await()` failures. |

---

## PoC Verification

Every control above was verified directly against local execution environments (not claimed by inspection alone):

- **Firestore Emulator Security Rules (`firestore.test.js` — 9/9 suites passing)**:
  - Verified unauthenticated requests fail across all collections.
  - Verified `PENDING` and `CANCELLED`/`REJECTED` blood requests reject non-owner `get` and `list` queries while allowing owners and claim/role admins.
  - Verified root `bloodRequests` writes containing `medicalNotes` fail, while `WriteBatch` commits of `bloodRequests/{id}` + `private/contact` (including `medicalNotes`) succeed and block cross-user reads.
  - Verified phone stripping requirement on `CANCELLED`, `FULFILLED`, and `REJECTED` transitions.
  - Verified `adminRoles/{uid}` `role: 'USER'` immediately revokes a user holding stale `superAdmin: true` JWT custom claims.
  - Verified suspended users cannot mutate requests, reports, or audit logs, and non-admins cannot spoof admin `auditLogs` actions (`ASSIGN_ROLE`, etc.).
  - Verified deterministic `donorResponses` and response notifications require `VERIFIED` non-terminal parent requests.
- **Cloud Functions Triggers, Claims Sync & Helpers (`functions/test/*.test.js` — 13/13 tests passing)**:
  - Verified `getFirestore(DATABASE_ID)` targets `ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83` and exports exactly `onAdminRoleWritten`, `onBloodRequestCreated`, `onBloodRequestVerified`, and `onTargetedNotificationQueued`.
  - Verified `syncAdminCustomClaims` sets `ADMIN`/`SUPER_ADMIN` claims cleanly, revokes claims + refresh tokens on demotion (`USER`) or deletion, and handles Auth errors gracefully.
  - Verified notification trigger guards skip `PENDING` creates and post-verification edits, deduplicate concurrent broadcasts transactionally, clean invalid tokens, and finalize failed multicast batches to `FAILED`.
- **Android Unit, Robolectric & Lint Checks (`gradle :app:testDebugUnitTest` — 20/20 tests passing)**:
  - Verified PII-free `FirestoreErrorHandler` JSON structure, strict single-segment deep-link parsing (`bloodconnect://request/{id}`), blank `OrganizationInfo().contactEmail`, `PrivateContact.medicalNotes` modeling, cached pending FCM token lifecycle & sign-out cleanup, bounded dedup, and Bangla domain validators.

---

## Verification & Build Results (Observed in This Environment)

| Check | Command | Observed Result |
| :--- | :--- | :--- |
| **Android Unit & Robolectric Tests** | `gradle :app:testDebugUnitTest` | **PASSED (20/20)** — `BanglaUtilsTest` (3), `BloodConnectDomainAndValidationTest` (4), `BloodConnectRobolectricTest` (5), `FcmAndDeepLinkEdgeCaseTest` (6), `ExampleRobolectricTest` (1), `ExampleUnitTest` (1) |
| **Android Lint** | `gradle :app:lint` | **PASSED** (verified clean build output) |
| **Debug APK Build** | `gradle :app:assembleDebug` | **PASSED** — `app/build/outputs/apk/debug/app-debug.apk` & `.build-outputs/app-debug.apk` |
| **Cloud Functions & CLI Checks** | `node --check functions/index.js && node --check functions/helpers.js && node --check scripts/bootstrap-super-admin.js && node --test functions/test/*.test.js` | **PASSED (13/13)** — `dispatch.test.js` (7) + `helpers.test.js` (6) |
| **Firestore Security Rules (Emulator)** | `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" firebase emulators:exec --only firestore --project demo-no-project 'node --test firestore.test.js'` | **PASSED (9/9)** |

---

## Remaining Live-Console & Physical Device Prerequisites

- **Live Firebase Deployment (Not Auto-Executed)**: `firestore.rules`, `firestore.indexes.json`, and `functions/` were not deployed automatically to `gen-lang-client-0827143271` (requires Blaze plan authorization):
  ```bash
  npm --prefix functions ci --omit=dev
  firebase deploy --only firestore:rules,firestore:indexes,functions --project gen-lang-client-0827143271
  ```
- **Super Admin Bootstrap**: Run `node scripts/bootstrap-super-admin.js --email <admin-google-email>` with service-account ADC credentials against the live project.
- **Container Constraints**: `./gradlew` cannot download wrapper artifacts inside this offline container (system `gradle` was used cleanly; GitHub Actions runs `./gradlew --no-daemon`), and `functions/test/dispatch.test.js` ran via its conditional offline SDK shim because `functions/node_modules` is absent offline.
- **Physical Device Validation**: Live Google Sign-In with Credential Manager, Play Services FCM registration/delivery on Android 10–15 devices, and signed release AAB/APK generation (`RELEASE_KEYSTORE_BASE64`) require Firebase Console SHA-1/SHA-256 registration and physical hardware.
