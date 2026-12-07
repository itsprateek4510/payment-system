# UPI Offline Mesh Pay (Spring Boot + React + Android)

This project demonstrates the full offline-UPI mesh flow:

- **QR flow (online, real-phone demo):** receiver creates a QR, payer scans link on phone and confirms, backend settles once, dashboard shows balances/transactions.
- **Mesh relay flow (real encrypted packets):** a device encrypts a payment packet locally (same RSA-OAEP+AES-GCM format as backend), packet is stored locally and transferred device-to-device (store-and-forward), then a bridge device uploads it to backend; backend decrypts/validates and settles once (duplicates dropped).

## End-goal status (honest)

- **Working now:** QR end-to-end payment, backend settle-once/idempotency, encrypted packet format + hash, web mesh relay (manual QR/copy-import hop), bridge ingest, balances/transactions, persistent server keys.
- **Implemented (needs real-device build/test):** Native Android app in `payment/android-mesh/` using Google Nearby Connections for automatic offline packet exchange + WorkManager auto-upload when internet returns.
- **Not fully proven in this environment:** real 2+ Android phones automatic radio hop demo (Android SDK/devices not available here).

## Run backend

```bash
cd payment
export DB_USERNAME=root
export DB_PASSWORD='your_mysql_password'
export APP_PUBLIC_BASE_URL='http://localhost:5173'   # frontend dev URL, or public URL
./mvnw spring-boot:run
```

Health: `http://localhost:8080/actuator/health`

## Run web frontend (dev)

```bash
cd payment/frontend
npm install
npm run dev
```

Open `http://localhost:5173` (login `demo` / `demo123` by default).

## Production build (single jar)

```bash
cd payment/frontend && npm run build
rm -rf ../src/main/resources/static/* && cp -R dist/* ../src/main/resources/static/
cd .. && ./mvnw -DskipTests clean package
java -jar target/payment-0.0.1-SNAPSHOT.jar
```

## Real phone QR demo (ngrok)

```bash
ngrok http 8080
# restart backend with:
export APP_PUBLIC_BASE_URL='https://<ngrok-url>'
export APP_CORS_ALLOWED_ORIGINS='http://localhost:*,http://127.0.0.1:*,https://*.ngrok-free.app,https://*.ngrok.io'
```

Open the ngrok URL. QR payloads point to `/#/pay/{paymentId}`.

## Android mesh app (automatic offline hop)

Project: `payment/android-mesh/` (Kotlin + Jetpack Compose).

### What it does
- Fetches/caches server public key from `GET /api/public/server-key` (internet once).
- Creates encrypted payment packets locally/offline using the **exact same format** as backend/web:
  - payload JSON: `{senderVpa, receiverVpa, amount, nonce, signedAt}`
  - AES-256-GCM + RSA-OAEP(SHA-256)
  - wire bytes before base64: `[256B RSA-encrypted AES key][12B IV][AES-GCM ciphertext+tag]`
  - `packetHash` = SHA-256 hex of base64 ciphertext string (UTF-8 bytes)
- Stores packets in local Room DB (store-and-forward).
- Auto-discovers nearby devices and exchanges packets offline using **Google Nearby Connections** (`P2P_CLUSTER` over Bluetooth/WiFi radios; no internet required).
- Preserves/increments hop metadata (`hopCount`, hop labels).
- Auto-uploads pending packets when internet is available (WorkManager) to `POST /api/public/bridge/ingest`.
- Sends `X-Bridge-Node-Id`, `X-Hop-Count`, and optional `X-Bridge-Key`.

### Why Nearby Connections
- Practical demo stack: handles nearby discovery/connection and byte payload exchange without manual pairing.
- Works for opportunistic store-and-forward when devices come into range.
- Tradeoff: requires Google Play services on phones; not a long-range ad-hoc routing protocol.

### Run on phones
1. Open `payment/android-mesh/` in Android Studio.
2. Use 2+ real Android phones with Google Play services (real nearby radios; emulator is not a real mesh demo).
3. Start backend and expose it with ngrok/public HTTPS URL.
4. In app, set Backend base URL to that public URL.
5. Tap **Fetch/cache server key** once (online).
6. Tap **Start mesh** on all phones and grant permissions.
7. Phone A (sender): create packet (can be offline after key cached).
8. Phone B (relay, offline): comes near Phone A, receives packet automatically (store-and-forward hop).
9. Phone B/C (bridge, online later): packet auto-uploads; backend settles once; duplicate uploads show `DUPLICATE_DROPPED`.

## Key API endpoints

- `POST /api/admin/payments/qr` (Basic auth) - create QR
- `GET /api/public/payments/{paymentId}` - payment status
- `POST /api/public/payments/confirm` - confirm QR payment (settles once)
- `GET /api/public/server-key` - server public key for local packet encryption
- `POST /api/public/bridge/ingest` - upload encrypted mesh packet (settles once)
- `POST /api/admin/bridge/encrypt` - server-side encrypt helper
- `GET /api/admin/accounts`, `GET /api/admin/transactions` - dashboard data
- `POST /api/public/devices/register` - minimal mesh device registration

## Config

- `DB_USERNAME`, `DB_PASSWORD`
- `APP_DEMO_USERNAME`, `APP_DEMO_PASSWORD`
- `APP_PUBLIC_BASE_URL`
- `APP_CORS_ALLOWED_ORIGINS`
- `APP_CRYPTO_KEY_FILE` (default `./data/server-keys.properties`)
- `APP_CRYPTO_PUBLIC_KEY`, `APP_CRYPTO_PRIVATE_KEY` (optional explicit key material)
- `APP_BRIDGE_INGEST_KEY` (optional shared key; send as `X-Bridge-Key`)
- `APP_RATE_LIMIT_ENABLED`, `APP_RATE_LIMIT_MAX_REQUESTS`, `APP_RATE_LIMIT_WINDOW_SECONDS`

## Notes

- MySQL is used at runtime; tests use H2.
- Demo seeder creates `alice@demo` and `bob@demo` when DB is empty.
- Server crypto keys are persisted so packets remain decryptable after restart.
- `BridgeIngestionService` is the idempotent settlement gate: same packet hash settles once.
