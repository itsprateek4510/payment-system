# Continuation Prompt (Offline UPI Mesh Project)

Copy-paste the prompt below into a new chat/session.

---

```text
Continue work in /Users/itsprateek4510/Desktop/UPI_Without_Internet. The main app is `payment/` (Spring Boot + MySQL runtime, H2 tests, React/Vite frontend in `payment/frontend`). Do not break the existing demo.

## Goal (preserve)
Offline-UPI mesh payment system: sender creates an encrypted payment packet, packet hops phone-to-phone offline across untrusted devices (store-and-forward), a device that later gets internet acts as bridge and uploads packet to backend, backend validates/decrypts and settles exactly once (idempotent), result is visible (status/balances/transactions). Demo must still work: show QR, another real person pays from their phone, payment settles end to end.

## Current state (already working; keep compatible)
- Backend: `AccountService`, `IdempotencyService`, `SettlementService` (atomic debit/credit + transaction + 2 ledger entries), `CryptoService`, `PaymentService` (QR create/confirm/status), `BridgeIngestionService` (hash -> claim idempotency -> decrypt -> validate -> settle once -> audit), `TransactionService`.
- APIs: `POST /api/admin/payments/qr`, `GET/POST /api/public/payments/{paymentId}` + `/confirm`, `GET /api/admin/accounts`, `GET /api/admin/transactions`, `GET /api/admin/transactions/account/{vpa}`, `POST /api/public/bridge/ingest`, `GET /api/public/server-key`, `POST /api/admin/bridge/encrypt`.
- Security/config: stateless HTTP Basic, `/api/public/**` public, `/api/admin/**` DEMO role, CORS configured, demo seeder (`alice@demo` 10000 INR, `bob@demo` 5000 INR), MySQL env config, H2 tests.
- Crypto/idempotency (DO NOT break format): RSA-OAEP SHA-256 wraps AES-256-GCM key; wire bytes before base64 = `[256B RSA-encrypted AES key][12B IV][AES-GCM ciphertext+tag]`; `packetHash` = SHA-256 hex of ciphertext UTF-8 string; server public key is SPKI base64 from `/api/public/server-key`; server keys persist via `APP_CRYPTO_KEY_FILE` or env keys. Same packet settles once; duplicates return `DUPLICATE_DROPPED`.
- QR payload: `${APP_PUBLIC_BASE_URL}/#/pay/{paymentId}`.
- Optional bridge key: `X-Bridge-Key` checked when `APP_BRIDGE_INGEST_KEY` is set. Basic rate limit exists for public confirm/ingest.
- Frontend: QR dashboard + public pay page + mesh relay page. Mesh relay does real local WebCrypto encryption (same format), localStorage store-and-forward, manual QR/copy-import hop, hop trail/count, bridge upload, duplicate/settled status. PWA manifest/service worker added.
- Verified before handoff: `./mvnw -q test` passes; prod jar builds; static frontend bundled into `payment/src/main/resources/static/`.

## Remaining work (do this)
1. **Primary (missing): Native Android offline-mesh app** (Kotlin). Must provide automatic offline phone-to-phone packet hopping (not manual-only).
   - Fetch/cache server public key from `/api/public/server-key`.
   - Create encrypted packet locally/offline using the exact same crypto/hash/wire format as backend/web.
   - Store-and-forward packet inbox/outbox locally.
   - Auto-discover nearby devices and exchange packets offline (choose practical stack: Nearby Connections / WiFi Direct / BLE; justify choice).
   - Preserve/increment hop metadata (`hopCount`, hop/device labels).
   - When internet is available, auto-upload pending packets to `POST /api/public/bridge/ingest` (include bridge headers/fields; support optional `X-Bridge-Key`).
   - UI: create packet, inbox/outbox, hop trail, upload/settlement status, duplicate/invalid/rejected result.
   - Must interoperate with existing backend and packet format; do not invent a new format.

2. **After Android core works (production hardening):**
   - Flyway migrations (don’t rely on `ddl-auto=update` for prod).
   - Minimal user/device registration/identity needed for Android.
   - Concurrency/integration tests for parallel duplicate ingest/confirm.
   - Clear config/docs for secrets, bridge key, CORS/public URL, and PWA/offline behavior.

## Rules
- Inspect existing code/DTOs/endpoints before changing.
- Keep existing web demo and APIs working; minimal compatible changes only.
- Preserve settle-once idempotency as the core invariant.
- No secrets in code/git; use env vars.
- Run relevant tests/builds; report exactly what was verified.

## Deliverables
- Android app source in repo with build/run instructions.
- Any minimal backend/frontend interoperability changes.
- Updated README/runbook with exact steps for: backend, web demo, Android 2+ phone demo (sender offline -> relay hop offline -> bridge online upload -> settled once visible).
- Honest final status: fully working, tested, and remaining limits.
```
