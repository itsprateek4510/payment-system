# MeshPay

> **UPI that works without the internet.**
> An Android app + Spring Boot backend that lets two people pay each other over a QR code when online, and over a store-and-forward **mesh of nearby phones** when the payer has no signal. The payment still settles **exactly once** on the server, the moment any phone in the mesh gets back online.

This is a working interview / portfolio project, not a product. I built it to answer one question properly: *"Can a payment leave my phone with zero connectivity, hop through other phones, and still be settled safely and exactly once when it reaches the cloud?"* Everything below explains how it works, **why** it's built the way it is, and where the honest edges are.

---

## Table of contents

- [The problem](#the-problem)
- [What you can actually do today](#what-you-can-actually-do-today)
- [Architecture](#architecture)
- [The flows](#the-flows)
  - [1. Online QR payment](#1-online-qr-payment)
  - [2. Offline mesh payment + bridge settlement](#2-offline-mesh-payment--bridge-settlement)
  - [3. Exactly-once settlement (the core guarantee)](#3-exactly-once-settlement-the-core-guarantee)
  - [4. Sign-in & identity](#4-sign-in--identity)
- [Design decisions & trade-offs](#design-decisions--trade-offs)
- [Repository map](#repository-map)
- [Run it](#run-it)
- [API surface](#api-surface)
- [Security model & honest limits](#security-model--honest-limits)
- [Testing status (honest)](#testing-status-honest)
- [What I'd build next](#what-id-build-next)

---

## The problem

Digital payments assume connectivity. That assumption breaks in exactly the moments money matters most: a packed stadium, a village with patchy 2G, a basement shop, a festival crowd, a disaster zone. UPI's promise is "instant", but "instant" quietly means "instant *if the network cooperates*".

The interesting engineering problem isn't drawing a QR code. It's this:

> A payer with **no internet** must be able to create a *valid, tamper-proof, single-use* payment instruction, hand it to a stranger's phone, and have that stranger eventually carry it to the cloud — **without the payer's balance ever being charged twice or a forged packet draining someone's wallet.**

That constraint drives almost every decision in this repo.

---

## What you can actually do today

Two phones, signed in with Google, each with a ₹10,000 demo wallet:

1. **Online QR** — Phone B generates a "Receive" QR for an amount; Phone A scans it and pays. Both balances update within ~4 seconds.
2. **Offline mesh** — Phone A goes offline, creates an encrypted payment packet, and relays it to Phone B over **Google Nearby Connections** (Bluetooth / Wi-Fi Direct). Phone B later comes online and **bridges** the packet to the backend. It settles exactly once; duplicate uploads are dropped.
3. **Web dashboard** — an admin view of accounts, transactions and bridge uploads, protected by HTTP Basic.

The same packet format is produced by the Android app, the backend, and the (legacy) web mesh flow, so a packet created anywhere can be settled anywhere.

---

## Architecture

Three deployable pieces and one shared contract.

```mermaid
flowchart LR
    subgraph PhoneA["📱 Phone A (payer)"]
        UIA[Jetpack Compose UI]
        VM[ViewModel]
        REPO[RestLedgerRepository]
        ROOM[(Room DB<br/>packets + history)]
        CRYPTO[MeshCryptoService]
        NEARBY[NearbyMeshManager]
        WORKER[WorkManager<br/>BridgeUploadWorker]
    end

    subgraph PhoneB["📱 Phone B (relay / bridge)"]
        B_NEARBY[Nearby Connections]
    end

    subgraph Cloud["☁️ Spring Boot backend"]
        API[REST API<br/>/api/**]
        SEC[Security<br/>JWT + Basic]
        SETTLE[SettlementService]
        BRIDGE[BridgeIngestionService]
        IDEM[IdempotencyService]
        CRYPTO_S[CryptoService<br/>RSA-2048 + AES-256-GCM]
        DB[(MySQL<br/>Flyway)]
    end

    WEB[🖥️ React dashboard]

    UIA --> VM --> REPO
    REPO -->|HTTPS| API
    REPO <--> ROOM
    CRYPTO --> REPO
    NEARBY -->|offline packet hop| B_NEARBY
    B_NEARBY -->|when online| WORKER
    WORKER -->|POST /bridge/ingest| API
    API --> SEC
    API --> SETTLE
    API --> BRIDGE
    BRIDGE --> IDEM
    BRIDGE --> CRYPTO_S
    SETTLE --> DB
    IDEM --> DB
    WEB --> API
```

| Layer | Choice | Why |
|---|---|---|
| Mobile | Kotlin + Jetpack Compose | Modern native UI, single-language stack, Compose is the current default. |
| Offline transport | Google Nearby Connections (`P2P_CLUSTER`) | Handles discovery + byte exchange over Bluetooth/Wi-Fi Direct with no manual pairing. |
| Local store | Room | Store-and-forward needs durable, queryable packets that survive process death. |
| Backend | Spring Boot 4 · Java 25 | Heavyweight but boring-on-purpose: security, transactions, JPA all "just work". |
| Database | MySQL 8 + Flyway | Relational money movement; explicit, versioned migrations instead of `ddl-auto`. |
| Auth | Google Sign-In → backend JWT | Real identity without storing passwords. |
| Packet crypto | RSA-2048-OAEP + AES-256-GCM | Asymmetric so any device can *encrypt*; only the server can *decrypt*. |

---

## The flows

### 1. Online QR payment

The fast, boring, proven path. Used when both phones have internet.

```mermaid
sequenceDiagram
    autonumber
    participant B as Phone B (receiver)
    participant API as Backend
    participant A as Phone A (payer)

    B->>API: POST /api/me/payments/qr (JWT, amount)
    API-->>B: paymentId + QR payload (points at /#/pay/{paymentId})
    B-->>A: QR displayed (base URL from APP_PUBLIC_BASE_URL)
    A->>API: POST /api/me/payments/confirm (JWT, paymentId, amount, clientNonce)
    API->>API: verify JWT sender, check amount, settle once (idempotent on paymentId)
    API-->>A: SETTLED
    Note over A,B: Both apps poll every 4s and refresh immediately after a write
    A->>API: GET /api/me/balance
    B->>API: GET /api/me/balance
```

Key property: **the acting sender VPA always comes from the JWT, never from the request body.** A client cannot confirm a payment "as" someone else by editing JSON.

### 2. Offline mesh payment + bridge settlement

The reason this project exists. Phone A has *no* network from the moment it creates the payment until some other phone carries it to a server.

```mermaid
sequenceDiagram
    autonumber
    participant A as Phone A (offline payer)
    participant B as Phone B (relay, offline)
    participant C as Phone C (bridge, back online)
    participant API as Backend

    Note over A: While A was online earlier, it cached<br/>the server's RSA public key
    A->>A: Build payload {senderVpa, receiverVpa, amount, nonce, signedAt}
    A->>A: AES-256-GCM encrypt, wrap AES key with RSA-OAEP
    A->>A: packetHash = SHA-256(base64 ciphertext)
    A->>A: Persist packet in Room (store-and-forward)

    A-->>B: Nearby Connections hop (no internet)
    B->>B: Store packet, increment hopCount
    B-->>C: Later, when C is in range
    C->>API: POST /api/public/bridge/ingest (X-Bridge-Node-Id, X-Hop-Count)
    API->>API: decrypt, validate freshness + VPAs, settle
    API-->>C: SETTLED (or DUPLICATE_DROPPED)
    Note over C: WorkManager retries pending packets<br/>when connectivity returns
```

The mesh is **opportunistic store-and-forward**, not a live routing protocol: a device holds a packet until another device is in radio range, and any device that regains internet can act as a bridge.

### 3. Exactly-once settlement (the core guarantee)

If ten phones hear the same packet and all upload it, money must still move **once**. This is enforced at the data layer, not in application code alone.

```mermaid
flowchart TD
    START([POST /api/public/bridge/ingest]) --> HASH[Compute packetHash =<br/>SHA-256 of base64 ciphertext]
    HASH --> EX{Transaction with<br/>this hash exists?}
    EX -->|yes| DUP1[Return DUPLICATE_DROPPED]
    EX -->|no| CLAIM{IdempotencyService.claim<br/>atomic insert on packet_hash}
    CLAIM -->|already claimed| DUP2[Return DUPLICATE_DROPPED]
    CLAIM -->|claimed| SAVE[Persist PaymentPacket<br/>(unique packet_hash)]
    SAVE -->|unique violation| DUP3[Return DUPLICATE_DROPPED]
    SAVE --> DECRYPT{Decrypt payload?}
    DECRYPT -->|fail| REJECT[Reject packet, mark FAILED]
    DECRYPT -->|ok| VALID{Validate:<br/>signedAt fresh?<br/>VPAs active?<br/>sender != receiver?<br/>sufficient balance?}
    VALID -->|invalid| REJECT
    VALID -->|valid| SETTLE[SettlementService.settle<br/>@Transactional:<br/>debit sender + credit receiver<br/>+ transaction + 2 ledger rows]
    SETTLE --> MARK[markSettled hash]
    MARK --> DONE([Return SETTLED])
```

Three independent layers stop double-spend:

1. **Fast path** — a `transactions.packet_hash` lookup.
2. **Atomic claim** — a unique `idempotency_keys.packet_hash` insert; the loser of a race gets `false`.
3. **DB uniqueness** — `payment_packets.packet_hash` unique constraint catches the remaining window.

The whole settlement runs in one `@Transactional` block, so balances and ledger rows commit together or not at all.

### 4. Sign-in & identity

```mermaid
flowchart LR
    G[Google Sign-In<br/>CredentialManager] -->|ID token| EX[POST /api/public/auth/google]
    EX --> V{Verify token<br/>signature + audience}
    V -->|new user| CU[Create User +<br/>Wallet @meshpay<br/>seed ₹10,000]
    V -->|existing| LU[Load user]
    CU --> JWT[Issue backend JWT<br/>sub = VPA]
    LU --> JWT
    JWT --> APP[App stores JWT,<br/>uses it for /api/me/**]
```

The JWT is the source of truth for identity on every authenticated call. One Google account ⇒ one wallet (see limits).

---

## Design decisions & trade-offs

The parts that matter are the *reasons*, so here they are plainly.

| Decision | What I chose | Why | Cost I accepted |
|---|---|---|---|
| **Encrypt on the client, decrypt only on the server** | RSA-2048-OAEP wraps an AES-256-GCM key | Any device can create a packet with only the *public* key; the secret never leaves the server | The server is a single trust point; no per-device signing (see limits) |
| **Fixed wire format** | `[256B encrypted AES key][12B IV][AES-GCM ct]`, base64 | Backend, Android and web share one contract, so packets are portable across implementations | Can't change format without a coordinated migration |
| **Idempotency keyed by packet hash** | SHA-256 of the base64 ciphertext | The same physical packet that is relayed/uploaded N times is *byte-identical*, so hashing it is a perfect dedupe key | A malicious re-encryption of the same logical payment gets a new hash (mitigated by nonce/signedAt + balance checks) |
| **Polling instead of Firestore listeners** | 4s poll + immediate refresh after writes | Backend is a plain REST service; polling keeps the client dumb and the contract simple | Up to ~4s UI lag; more requests than a push channel |
| **Store-and-forward, not live routing** | Room + Nearby + WorkManager | Matches real mesh constraints: no guaranteed path, no guaranteed connectivity | Delivery is eventual, not immediate |
| **Nearby Connections** | `P2P_CLUSTER` | Zero-pairing discovery + byte transfer over Bluetooth/Wi-Fi Direct | Requires Google Play services; not a long-range ad-hoc network |
| **Flyway over `ddl-auto`** | Versioned SQL migrations | Money schemas need explicit, reviewable, reversible-ish changes | Must use a fresh DB (an old Hibernate-created schema won't match V1) |
| **JWT for users, Basic auth for admin** | Two auth schemes on one service | Users get stateless tokens; the demo dashboard stays trivially accessible | Admin credentials are demo-grade (`demo/demo123`) |
| **Server keys persisted to disk** | `./data/server-keys.properties` | Packets encrypted before a restart must still decrypt after it | The key file is a secret to protect; it must be mounted/backed up in real deployments |
| **Separation of `SettlementService` / `BridgeIngestionService`** | Idempotency is a *service*, not inline code | The "settle once" rule is testable in isolation and reused by both online confirm and offline ingest | Slightly more moving parts than a single big method |

A few principles I tried to keep throughout:

- **Identity never comes from the body.** The acting VPA is always `Authentication.getName()` (the JWT subject).
- **Money is `BigDecimal`, not `double`.** (The Android client still carries `Double` from the original wire format — a known rough edge.)
- **The rule lives at the data layer.** Idempotency is enforced by unique constraints, so it holds even under concurrent uploads, not just in the happy path.

---

## Repository map

```
meshpay-merged-final/
├── backend/                     Spring Boot 4 + React dashboard
│   ├── src/main/java/com/upi/payment/
│   │   ├── controller/          REST endpoints (public / me / admin)
│   │   ├── service/             Settlement, BridgeIngestion, Crypto, Idempotency, Auth
│   │   ├── model/               JPA entities + enums
│   │   ├── repository/          Spring Data interfaces
│   │   └── config/              Security, JWT filter, rate limit, demo seeder
│   ├── src/main/resources/
│   │   ├── db/migration/        Flyway V1–V3
│   │   └── static/              Built React dashboard (served by Spring)
│   ├── src/test/java/           H2-backed integration + migration tests
│   ├── frontend/                React + Vite dashboard source
│   └── docs/                    Database schema, project goal
│
└── android/                     Kotlin + Compose app (package com.upi.meshpay)
    ├── app/src/main/java/com/upi/meshpay/
    │   ├── ui/                  Compose screens: Home, Pay, Activity, MeshRelay, SignIn
    │   ├── data/                Repository, Retrofit API, Room DB, settings
    │   ├── crypto/              MeshCryptoService (same wire format as backend)
    │   ├── mesh/                NearbyMeshManager, BridgeUploadWorker, foreground service
    │   └── cloud/               AuthRepository, RestLedgerRepository
    └── legacy-firebase/         Old Firebase config (kept for reference only)
```

> The Android `applicationId` (`com.aistudio.meshpay.qrxkvn`) is intentionally unchanged so an existing Google OAuth Android client keeps working.

---

## Run it

### Prerequisites
- **JDK 25** and **MySQL 8** (backend)
- **Node 20+** (dashboard, optional)
- **Android SDK** + 2 real phones with Google Play services (offline mesh needs real radios — an emulator can't demo it)

### 1. Backend

Use a **fresh** database. A DB previously created by Hibernate `ddl-auto` will not match the Flyway baseline.

```bash
cd backend

export APP_JWT_SECRET='<at least 32 random chars>'   # REQUIRED, no default
export GOOGLE_CLIENT_ID='<web OAuth client id>'      # audience check for Google ID tokens
export DB_USERNAME=root DB_PASSWORD='<pw>'
export APP_PUBLIC_BASE_URL='https://<your-ngrok-host>'   # baked into QR payloads

./mvnw spring-boot:run
./mvnw test          # runs on H2, no MySQL needed
```

Health: `http://localhost:8080/actuator/health`

Optional: `APP_BRIDGE_INGEST_KEY` (then set the same key in the app's bridge key setting).

### 2. Web dashboard (optional)

```bash
cd backend/frontend
npm install
npm run dev
# → http://localhost:5173   (login demo / demo123)
```

Production build (single jar): build the frontend, copy `dist/*` into `src/main/resources/static/`, then `./mvnw -DskipTests clean package`.

### 3. Android app

```bash
cd android
./gradlew :app:assembleDebug \
  -PMESHPAY_GOOGLE_WEB_CLIENT_ID=<web client id> \
  -PMESHPAY_BACKEND_URL=https://<ngrok-host>/
```

Needs `local.properties` with `sdk.dir`. Config is injected at build time — **no secrets live in code**.

### 4. Two-phone demo

1. Start the backend and expose it over HTTPS (`ngrok http 8080`).
2. Google Cloud Console: create a **Web** OAuth client (same id on backend `GOOGLE_CLIENT_ID` and build-time `MESHPAY_GOOGLE_WEB_CLIENT_ID`) and an **Android** OAuth client for the app's package + APK SHA-1.
3. Build and install on both phones.
4. Sign in with Google on each (the Backend URL field is on the sign-in screen). Each gets a ₹10,000 wallet.
5. **Online:** phone A makes a Receive QR → phone B scans → pay. Balances update in ~4s.
6. **Offline:** phone B pays while offline (mesh packet) → relay over Nearby to a phone with internet → it uploads. It settles exactly once on both apps and in the admin dashboard.

> Cleartext HTTP is only for `localhost` / `10.0.2.2`. Use the HTTPS ngrok URL for real phones.

---

## API surface

**Public** (no auth; rate-limited)

| Method | Path | Purpose |
|---|---|---|
| `POST` | `/api/public/auth/google` | Exchange Google ID token → user + wallet + JWT |
| `GET` | `/api/public/payments/{paymentId}` | Payment status |
| `POST` | `/api/public/payments/confirm` | Confirm a QR payment (settles once) |
| `GET` | `/api/public/server-key` | Server RSA public key for local packet encryption |
| `POST` | `/api/public/bridge/ingest` | Upload an encrypted mesh packet (settles once) |
| `POST` | `/api/public/devices/register` | Minimal mesh device registration |
| `POST` | `/api/public/devices/{deviceId}/heartbeat` | Device liveness |

**Per-user** (JWT, `ROLE_USER`) — acting VPA comes from the token

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/me/balance` | Current balances |
| `GET` | `/api/me/transactions` | My transactions |
| `GET` | `/api/me/ledger` | My ledger entries |
| `POST` | `/api/me/payments/qr` | Create a Receive QR |
| `POST` | `/api/me/payments/confirm` | Confirm/pay |

**Admin** (HTTP Basic, `ROLE_DEMO`)

| Method | Path | Purpose |
|---|---|---|
| `GET` | `/api/admin/accounts`, `/api/admin/accounts/{vpa}` | Accounts |
| `GET` | `/api/admin/transactions`, `/api/admin/transactions/account/{vpa}` | Transactions |
| `POST` | `/api/admin/payments/qr` | Create a QR server-side |
| `POST` | `/api/admin/bridge/encrypt` | Server-side packet encryption helper |

---

## Security model & honest limits

I'd rather state the edges than pretend they don't exist.

- **The bridge ingest endpoint is unauthenticated.** It trusts the `senderVpa` inside a packet encrypted with the *public* server key. **Anyone holding that public key can forge a packet that debits another wallet.** The correct fix is **per-device signing** (each device signs its packet with its own key pair), but that changes the packet format the spec was built around. So: **demo-grade, not production money.** The online confirm path *is* bound to the JWT and is the safer of the two.
- **One wallet per Google account** — `createVpaWallet` (multiple wallets) is not implemented.
- **The Receive-QR list is in-memory on the device** — the backend has no "list my payment requests" endpoint. Bridge upload history is also local.
- **`APP_JWT_SECRET` is required** and must be ≥ 32 chars. `GOOGLE_CLIENT_ID` empty skips audience checks (dev only).
- **Admin is `demo/demo123`** — fine for a demo, unacceptable anywhere else.
- **Server private key is on disk** (`./data/server-keys.properties`) — protect it; losing it makes existing packets undecryptable.

---

## Testing status (honest)

**Verified by running:**

- **Backend `./mvnw test`** — 9 tests, 0 failures: Google-auth/JWT/per-user payment flow (with a fake Google verifier), Flyway V1–V3 migration + Hibernate `validate` on H2 in MySQL mode, a context test, and the original payment tests.
- **Android `./gradlew :app:assembleDebug`** — `BUILD SUCCESSFUL`, ~45 MB debug APK (JDK 25, AGP 9.1.1).

**Implemented but not verified:**

- Installing/launching the APK; any Android unit or UI tests (none written).
- Real MySQL (tests use H2 in MySQL mode), the real Google tokeninfo call, a real Google sign-in, real phones, the Nearby mesh relay end-to-end, and the dashboard against the changed backend.

I'm listing these because a green build is not the same as a working product, and the next person to pick this up deserves to know exactly where the line is.

---

## What I'd build next

In priority order, the things that turn this from a strong demo into something you could trust with real money:

1. **Per-device packet signing** — the missing piece that closes the forge-a-packet hole, without giving up offline encryption.
2. **Server-side payment request listing** — so the Receive-QR list survives reinstalls.
3. **Replace polling with push** (SSE/WebSocket) and a real offline queue.
4. **End-to-end tests on real hardware** — two phones + a relay, automated.
5. **Observability** — metrics for duplicate-drop rate, settlement latency, bridge hop counts.
6. **Hardened auth** — rotate `APP_JWT_SECRET`, real admin accounts, and passwordless-only user flow.

---

*Built as a deliberate exercise in distributed-systems discipline: offline-first transport, cryptographic packet integrity, and exactly-once semantics at the data layer. If you're reviewing this, the interesting questions are in [Design decisions](#design-decisions--trade-offs) and [Security model](#security-model--honest-limits).*
