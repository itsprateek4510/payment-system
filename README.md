# MeshPay: Android app on the Spring Boot backend (single project)

```
backend/   Spring Boot 4 (Java 25, Maven, MySQL, Flyway) + React web dashboard + android-mesh reference app
android/   Kotlin/Compose app (package com.upi.meshpay, applicationId com.aistudio.meshpay.qrxkvn)
           Firebase removed. It talks to the backend with Retrofit/OkHttp (kotlinx-serialization).
           android/legacy-firebase/ = the old Firebase config files, kept for reference only.
```

## What changed
- Backend: Google Sign-In endpoint `POST /api/public/auth/google` (ID token -> user + wallet on first sign-in -> JWT, jjwt 0.12.6),
  per-user `GET /api/me/balance|transactions|ledger`, `POST /api/me/payments/qr|confirm` (acting VPA always comes from the JWT).
  `/api/admin/**` is still Basic auth demo/demo123 (role DEMO); alice@demo / bob@demo still seeded; web frontend untouched.
  Flyway `V2__add_google_auth.sql`, `V3__add_account_version.sql`. No ddl-auto.
- Android: `AuthRepository` keeps the CredentialManager flow and only swaps what happens after the ID token (exchange for the JWT).
  `RestLedgerRepository` has the same method surface as the old Firestore repo. Listeners became polling (every 4 s + refresh after writes).
  Bridge upload goes to `POST /api/public/bridge/ingest` with `X-Bridge-Node-Id`, `X-Hop-Count`, optional `X-Bridge-Key`.
  `NearbyMeshManager` and the crypto/packet/idempotency formats are untouched.

## Run the backend
Needs JDK 25 and MySQL 8. Use a FRESH database (a DB created earlier by Hibernate ddl-auto will not match Flyway V1).
```
cd backend
export APP_JWT_SECRET='<at least 32 random chars>'      # required, no default
export GOOGLE_CLIENT_ID='<web OAuth client id>'          # audience check for Google ID tokens
export DB_USERNAME=root DB_PASSWORD='<pw>'
export APP_PUBLIC_BASE_URL='https://<your-ngrok-host>'   # used inside QR payloads
./mvnw spring-boot:run
./mvnw test        # no MySQL needed (H2)
```
Optional: `APP_BRIDGE_INGEST_KEY` (then set the same key in the app's bridge key setting).

## Run the web dashboard
Same as before: see `backend/README.md` (`cd backend/frontend && npm install && npm run dev`, or build and copy into `src/main/resources/static`).

## 2-phone demo
1. Start the backend as above and expose it over HTTPS: `ngrok http 8080`.
2. Google Cloud Console: create a Web OAuth client (its id = `GOOGLE_CLIENT_ID` on the backend AND `MESHPAY_GOOGLE_WEB_CLIENT_ID` at app build time) and an Android OAuth client for package `com.aistudio.meshpay.qrxkvn` with the APK's SHA-1.
3. Build: `cd android && ./gradlew :app:assembleDebug -PMESHPAY_GOOGLE_WEB_CLIENT_ID=<id> -PMESHPAY_BACKEND_URL=https://<ngrok-host>/` (needs `local.properties` with `sdk.dir`). Install on both phones.
4. Sign in with Google on each phone (the Backend URL field is on the sign-in screen). Each gets a wallet with INR 10,000.
5. Online: phone A makes a Receive QR, phone B scans and pays. Balances update within ~4 s.
6. Offline: phone B pays while offline (mesh packet), relay over Nearby to a phone with internet, which uploads it (bridge). It settles exactly once and shows in both apps and in the admin dashboard.
Cleartext HTTP is only meant for localhost / 10.0.2.2; use the ngrok HTTPS URL for real phones.

## Status (honest)
Run and passed:
- Backend `./mvnw test`: 9 tests, 0 failures (4 Google-auth/JWT/per-user payment flow tests with a fake Google verifier, 1 Flyway V1-V3 migration + Hibernate validate test on H2 in MySQL mode, 1 context test, 3 original payment tests).
- Android `./gradlew :app:assembleDebug`: BUILD SUCCESSFUL, produced a 45 MB debug APK (JDK 25, AGP 9.1.1). It was built but never installed or launched.

Implemented but NOT verified:
- Installing or running the APK, any Android unit or UI test (none were written).
- Real MySQL (only H2 in MySQL mode), the real Google tokeninfo call (faked in tests), a real Google sign-in, real phones, Nearby mesh relay, the bridge path end to end from the app, the web dashboard against the changed backend.

Known limits and decisions:
- Polling (4 s) instead of Firestore listeners.
- One wallet per Google account (`createVpaWallet` is unsupported). The backend has no "list my payment requests" endpoint, so the Receive-QR list is in memory on the device; bridge upload history is also local.
- Security: bridge ingest is unauthenticated and trusts the sender VPA inside the packet, which is encrypted with the PUBLIC server key. Anyone who has that key could forge a packet that drains another wallet. A real fix needs per-device signing, which changes the packet format the spec forbids changing. Demo-grade only. The QR confirm path (`/api/me/payments/confirm`) is bound to the JWT.
- The original backend never ran Flyway (Boot 4 needs `spring-boot-starter-flyway`; only flyway-core was present) and the V1 baseline lacked `accounts.version`; both fixed. UUID columns are CHAR(36), so Hibernate is set to CHAR.
- applicationId is unchanged to keep any existing Google OAuth registration.
