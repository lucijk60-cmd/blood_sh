# BloodConnect — বুড়িচং ব্রাহ্মণপাড়া উপজেলা ব্লাড ফাউন্ডেশন ও সামাজিক সংগঠন

Native Android application (Kotlin + Jetpack Compose + Material 3) backed by Firebase Authentication (Google Sign-In via Jetpack Credential Manager), Cloud Firestore, Firebase Cloud Messaging (FCM), and Cloud Functions v2 for community blood donation management in Burichang & Brahmanpara, Cumilla, Bangladesh.

---

## Target Identifiers & Environment

- **Android Application ID**: `com.aistudio.bloodconnect.bbbfqx`
- **Firebase Project ID**: `gen-lang-client-0827143271`
- **Named Firestore Database ID**: `ai-studio-android-bloodcon-bcf7bf75-8c60-4a5c-89ab-f01702988f83`
- **Manifest Permissions**: `android.permission.INTERNET` (network) and `android.permission.POST_NOTIFICATIONS` (Android 13+ runtime prompt for emergency push alerts).

> **Important**: All Android repositories (`BloodRequestRepository`, `DonorAndCommunityRepository`, `UserAndNotificationRepository`), Cloud Functions (`functions/index.js`), and `firebase.json` target the named Firestore database above rather than `(default)`.

---

## Key Capabilities & Security Architecture

1. **Bengali-First Community Platform**:
   - **Home**: Organization helpline & notice card, active campaign banners (`https://`-only URLs), live verified blood request stats, urgent alerts preview, search/filter, and verified awareness articles.
   - **Blood Requests**: Verified request feed (`URGENT`, `ACTIVE`, `FULFILLED`), detail view with donor response tracking, post-verification field locks, and owner/admin status management.
   - **Find Donors**: Consented donor directory filterable by blood group & availability, privacy-preserving phone visibility (`showPhonePublicly` vs `/donors/{uid}/private/contact`), and in-app/WhatsApp/dialer actions.
   - **Create Request (+)**: Atomic batch creation of `bloodRequests/{id}` and `bloodRequests/{id}/private/contact` with client `draftRequestId` idempotency across retries and medical notes isolated strictly to owner/admin.
   - **Notifications & Deep Links**: Push alerts routed per user (`deviceTokens/{uid}_{deviceId}`) across `blood_emergency_channel` / `blood_general_channel`, 60-second bounded deduplication, UID-scoped preferences, and `bloodconnect://request/{requestId}` + FCM tap deep-linking.
   - **Admin Dashboard**: Claim- and role-verified verification queue (`PENDING` -> `VERIFIED` / `REJECTED`), donor badge verification, user suspension, banner/article publishing, organization settings, role assignment, reports, and immutable audit logs.

2. **Security & Privacy Controls**:
   - Zero-trust `firestore.rules` restricting unverified (`PENDING`) and `REJECTED`/`CANCELLED` blood request reads (`get` and `list`) strictly to the requester and admins.
   - Sensitive `medicalNotes` and private contact numbers stored exclusively under `/bloodRequests/{requestId}/private/contact` (`owner || admin` only).
   - Automatic public phone stripping (`sharePhonePublicly = false`, `contactPhone = ""`) enforced on `FULFILLED`, `CANCELLED`, and `REJECTED` transitions.
   - Admin authorization governed by Firebase Auth Custom Claims (`role` / `superAdmin`) paired with `adminRoles/{uid}` immediate revocation override and Cloud Function synchronization (`onAdminRoleWritten`).
   - PII-free diagnostic error logging (`FirestoreErrorHandler.kt` omits UIDs and emails).

---

## Project Structure

- `app/` — Kotlin & Jetpack Compose Android application (`minSdk 24`, `targetSdk 36`, `compileSdk 36.1`)
- `firestore.rules` — Zero-trust Firestore security rules for all 13 collections + private subcollections
- `firestore.indexes.json` — Composite Firestore indexes for verified request feed, per-device tokens, and responses
- `firestore.test.js` — Firebase Firestore Emulator rules test suite (9 suites)
- `functions/` — Cloud Functions v2 triggers (`onBloodRequestCreated`, `onBloodRequestVerified`, `onTargetedNotificationQueued`, `onAdminRoleWritten`) and `node:test` unit suite (`functions/test/*.test.js`)
- `scripts/bootstrap-super-admin.js` — Idempotent Admin SDK CLI to promote or revoke `SUPER_ADMIN` claims and `adminRoles/{uid}`
- `docs/DEPLOYMENT_AND_SETUP.md` — Deployment steps, Firebase setup, release signing, and physical device QA matrix
- `walkthrough.md` — Detailed security remediation audit report & PoC verification log

---

## Prerequisites & Local Verification

### Offline / Local Verification Commands

```bash
# 1. Android Unit & Robolectric Tests (20 tests)
gradle :app:testDebugUnitTest

# 2. Android Debug APK Build & Lint
gradle :app:assembleDebug
gradle :app:lint

# 3. Cloud Functions Syntax & Unit Tests (13 tests)
node --check functions/index.js
node --check functions/helpers.js
node --check scripts/bootstrap-super-admin.js
node --test functions/test/*.test.js

# 4. Firestore Security Rules Emulator Suite (9 suites)
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" firebase emulators:exec --only firestore --project demo-no-project 'node --test firestore.test.js'
```

*(Note: `./gradlew` attempts to download the Gradle wrapper over the network in offline containers; use system `gradle` offline or `./gradlew --no-daemon` in CI/connected workstations. When `functions/node_modules` is absent locally, `functions/test/dispatch.test.js` uses an inline SDK shim; run `npm --prefix functions ci --omit=dev` or `npm --prefix functions install` on connected hosts to test against live packages.)*

---

## Firebase Setup & Deployment

1. **Register Keystore SHA-1 & SHA-256 Fingerprints**:
   - Obtain fingerprints via `keytool -list -v -keystore <keystore_path> -alias <alias>` for both your debug keystore and release upload keystore, and register them under **Firebase Console -> Project Settings -> Android App (`com.aistudio.bloodconnect.bbbfqx`)** so Google Sign-In via Credential Manager succeeds.
2. **Deploy Rules, Indexes & Cloud Functions** *(requires Firebase Blaze billing plan)*:
   ```bash
   npm --prefix functions ci --omit=dev
   firebase deploy --only firestore:rules,firestore:indexes,functions --project gen-lang-client-0827143271
   ```
3. **Bootstrap Initial Super Admin** *(via Application Default Credentials — never commit service account keys)*:
   ```bash
   export GOOGLE_APPLICATION_CREDENTIALS=/path/to/service-account.json
   node scripts/bootstrap-super-admin.js --email <admin-google-email>
   # Revoke if needed:
   # node scripts/bootstrap-super-admin.js --uid <firebase-uid> --revoke
   ```
   Sign out and back in on the app once promoted so the refreshed ID token includes the `SUPER_ADMIN` claim.

---

## Honest Scope & Environment Limitations

- Live Firebase deployment (`firebase deploy`), Google Sign-In token exchange, physical device FCM delivery across OEM battery policies, and release APK/AAB signing with `RELEASE_KEYSTORE_BASE64` require connected Firebase Console credentials and physical Android hardware (not present in this headless offline container).
