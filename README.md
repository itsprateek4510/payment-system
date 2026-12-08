# MeshPay

UPI payments that work without the internet.

Two people can pay each other with a QR code when they're online. When the payer has no signal, the payment is encrypted on their phone, passed to a nearby phone over Bluetooth/Wi-Fi Direct, and settled on the server as soon as any phone in the chain gets back online. It settles exactly once, no matter how many times the packet gets uploaded.

I built it to answer one question: can money leave a phone with zero connectivity, hop through other phones, and still be safe when it reaches the cloud? Everything here is about that problem.

## What it does

- **Online:** Phone B shows a Receive QR. Phone A scans it and pays. Both balances update in about 4 seconds.
- **Offline:** Phone A creates an encrypted payment packet and relays it over Google Nearby Connections. A relay phone later uploads it to the backend, which settles it once.
- **Dashboard:** A small React admin view of accounts, transactions and bridge uploads.

Each Google account gets one wallet with ₹10,000 seeded for the demo. The same packet format is used by the Android app, the backend, and the old web flow, so a packet made anywhere can be settled anywhere.

## How it fits together

```mermaid
flowchart LR
    subgraph Phone["📱 Android phone"]
        UI[Compose UI] --> VM[ViewModel] --> REPO[RestLedgerRepository]
        REPO <--> ROOM[(Room DB)]
        CRYPTO[MeshCryptoService] --> REPO
        NEARBY[NearbyMeshManager]
        WORKER[WorkManager uploader]
    end

    subgraph Server["☁️ Spring Boot"]
        API[REST API] --> SEC[JWT / Basic auth]
        API --> SETTLE[SettlementService]
        API --> BRIDGE[BridgeIngestionService]
        BRIDGE --> IDEM[IdempotencyService]
        BRIDGE --> CRYPTO_S[CryptoService]
        SETTLE --> DB[(MySQL / Flyway)]
    end

    WEB[React dashboard] --> API
    REPO -->|HTTPS| API
    NEARBY -->|offline hop| NEARBY
    NEARBY -->|when online| WORKER -->|POST /bridge/ingest| API
```

- **Android:** Kotlin + Jetpack Compose, Room for local storage, Nearby Connections for offline transfer, WorkManager for retrying uploads.
- **Backend:** Spring Boot 4 on Java 25, MySQL 8 with Flyway migrations, JWT for users and HTTP Basic for the admin dashboard.
- **Crypto:** RSA-2048-OAEP + AES-256-GCM. Any device can encrypt with the server's public key; only the server can decrypt.

## Online payment

```mermaid
sequenceDiagram
    participant B as Phone B (receiver)
    participant API as Backend
    participant A as Phone A (payer)

    B->>API: POST /api/me/payments/qr (JWT + amount)
    API-->>B: paymentId + QR payload
    B-->>A: QR shown on screen
    A->>API: POST /api/me/payments/confirm (JWT + paymentId)
    API->>API: check balance, settle once
    API-->>A: SETTLED
    Note over A,B: Apps poll every 4s and refresh after writes
```

The sender's VPA is read from the JWT, not the request body, so a client can't confirm a payment as someone else.

## Offline payment

```mermaid
sequenceDiagram
    participant A as Phone A (offline)
    participant B as Phone B (relay, offline)
    participant C as Phone C (bridge, online)
    participant API as Backend

    Note over A: Cached the server public key earlier
    A->>A: Build payload, AES-GCM encrypt, RSA-wrap the key
    A->>A: packetHash = SHA-256(ciphertext), save to Room
    A-->>B: Nearby Connections hop
    B-->>C: Later, when C is in range
    C->>API: POST /api/public/bridge/ingest
    API->>API: decrypt, validate, settle
    API-->>C: SETTLED or DUPLICATE_DROPPED
```

It's store-and-forward, not a live mesh network. A phone keeps the packet until another phone is close, and any phone that gets internet can act as the bridge.

## Settling exactly once

If ten phones upload the same packet, the balance still changes once. That's enforced by the database, not just by code.

```mermaid
flowchart TD
    START([POST /bridge/ingest]) --> HASH[Compute packetHash]
    HASH --> EX{Transaction exists?}
    EX -->|yes| DUP[DUPLICATE_DROPPED]
    EX -->|no| CLAIM{Atomic claim on packet_hash}
    CLAIM -->|already claimed| DUP
    CLAIM -->|claimed| SAVE[Save PaymentPacket]
    SAVE -->|unique violation| DUP
    SAVE --> DECRYPT{Decrypts?}
    DECRYPT -->|no| REJECT[Reject]
    DECRYPT -->|yes| VALID{Fresh? Active VPAs?<br/>Balance ok?}
    VALID -->|no| REJECT
    VALID -->|yes| SETTLE[Settle in one transaction]
    SETTLE --> DONE([SETTLED])
```

Three things stop double-spends: a lookup on `transactions.packet_hash`, a unique insert on `idempotency_keys.packet_hash`, and a unique constraint on `payment_packets.packet_hash`. The settlement itself runs in one `@Transactional` block, so the debit, credit, transaction and ledger rows commit together.

## Decisions I made

- **Encrypt on the client, decrypt only on the server.** Devices only need the public key, and the private key never leaves the server. The cost is that the server is a single point of trust.
- **One fixed packet format.** The backend, Android app and web flow all produce the same bytes, so packets are portable. Changing it now would need a coordinated migration.
- **Idempotency keyed by packet hash.** A relayed packet is byte-identical, so hashing it is a natural dedupe key. A new encryption of the same logical payment gets a new hash, which is why the payload also carries a nonce and timestamp.
- **Polling instead of push.** A 4-second poll plus a refresh after writes keeps the client simple. The trade-off is a few seconds of lag and more requests.
- **Store-and-forward instead of live routing.** It matches reality: no guaranteed path, no guaranteed connection. Delivery is eventual, not instant.
- **Nearby Connections.** No pairing hassle and it works over Bluetooth/Wi-Fi Direct. It needs Google Play services and isn't long-range.
- **Flyway over `ddl-auto`.** Money schemas should change through reviewable SQL. The downside is you need a fresh database; an old Hibernate-created one won't match V1.
- **Server keys on disk** (`./data/server-keys.properties`). Packets encrypted before a restart still decrypt after it. That file is a secret and needs protecting.

A few rules I kept throughout: identity always comes from the JWT, money is `BigDecimal` on the server, and "settle once" lives at the data layer so it holds under concurrent uploads.

## Repo layout

```
backend/                 Spring Boot 4 + React dashboard
  src/main/java/...      controllers, services, models, config
  src/main/resources/    Flyway migrations + built dashboard
  src/test/java/         H2-backed tests
  frontend/              React + Vite source
  docs/                  schema + project goal
android/                 Kotlin + Compose app
  app/src/main/java/...  ui, data, crypto, mesh
  legacy-firebase/       old config, kept for reference
```

The Android `applicationId` stays `com.aistudio.meshpay.qrxkvn` so an existing Google OAuth client keeps working.

## Running it

You need JDK 25 and MySQL 8. Use a fresh database.

```bash
cd backend
export APP_JWT_SECRET='<32+ random chars>'     # required
export GOOGLE_CLIENT_ID='<web OAuth client id>'
export DB_USERNAME=root DB_PASSWORD='<pw>'
export APP_PUBLIC_BASE_URL='https://<ngrok-host>'
./mvnw spring-boot:run
./mvnw test          # runs on H2, no MySQL needed
```

Dashboard (optional):

```bash
cd backend/frontend
npm install && npm run dev   # http://localhost:5173, login demo / demo123
```

Android:

```bash
cd android
./gradlew :app:assembleDebug \
  -PMESHPAY_GOOGLE_WEB_CLIENT_ID=<id> \
  -PMESHPAY_BACKEND_URL=https://<ngrok-host>/
```

Needs `local.properties` with `sdk.dir`. Settings are injected at build time; nothing secret is hardcoded.

**Two-phone demo**

1. Run the backend and expose it with `ngrok http 8080`.
2. In Google Cloud Console, make a Web OAuth client (use its id for `GOOGLE_CLIENT_ID` and the build flag) and an Android client for the app package and its SHA-1.
3. Build and install on both phones.
4. Sign in with Google on each. You get a wallet each.
5. Online: A creates a QR, B scans and pays.
6. Offline: B pays with no connection, the packet hops to a phone with internet, and it settles once.

Cleartext HTTP is only for `localhost` and `10.0.2.2`. Use the HTTPS ngrok URL for real phones.

## API

Public:
`POST /api/public/auth/google`, `GET /api/public/payments/{id}`, `POST /api/public/payments/confirm`, `GET /api/public/server-key`, `POST /api/public/bridge/ingest`, `POST /api/public/devices/register`, `POST /api/public/devices/{id}/heartbeat`

Per user (JWT):
`GET /api/me/balance`, `GET /api/me/transactions`, `GET /api/me/ledger`, `POST /api/me/payments/qr`, `POST /api/me/payments/confirm`

Admin (Basic auth):
`GET /api/admin/accounts`, `GET /api/admin/transactions`, `POST /api/admin/payments/qr`, `POST /api/admin/bridge/encrypt`

## What's missing

- **The bridge endpoint is unauthenticated.** It trusts the sender VPA inside a packet encrypted with the public key, so anyone with that key could forge a packet and drain a wallet. The real fix is per-device signing, which changes the packet format. This is demo-grade, not production money. The online confirm path is bound to the JWT and is safer.
- One wallet per Google account. No "create another wallet".
- The Receive-QR list lives in memory on the phone because the backend has no "list my payment requests" endpoint.
- Admin login is `demo/demo123`.
- Losing the server key file makes existing packets undecryptable.

## Tests

`./mvnw test` passes 9 tests: Google auth, JWT and per-user payments (with a fake Google verifier), a Flyway V1–V3 migration check, a context test, and the original payment tests.

`./gradlew :app:assembleDebug` builds a ~45 MB debug APK. It was never installed or run.

Not verified on real hardware: the APK, real Google sign-in, real MySQL (tests use H2 in MySQL mode), the Nearby relay end to end, and the dashboard against the new backend.

## Next

1. Per-device signing, to close the forge-a-packet hole.
2. A server-side payment request list.
3. Push instead of polling.
4. Automated end-to-end tests on two phones.
5. Metrics for duplicate drops, settlement latency and hop counts.
6. Real admin accounts and a rotated JWT secret.

If you're reviewing this, the parts worth arguing about are the decisions above and the security notes.
