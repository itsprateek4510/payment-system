# Database Schema (UPI Offline Mesh)

This document describes the database design for the project: an offline UPI-style payment system where encrypted payment packets travel over a mesh and are settled by a backend when a bridge node gets connectivity.

**Project goal:** see [`project-goal.md`](project-goal.md). The rebuild targets an interview-ready live demo where I show a QR code, a real other person pays from their phone over the internet, and the payment settles end to end. The schema and every next layer should support that flow.

It covers:
- the **current demo schema** (as implemented now), and
- a **recommended “complete project” schema** for a from-scratch rebuild.

## What exists today (payment/)

Right now the project has the Spring Boot app, the 8 JPA entities, and the 8 repository interfaces. No service or controller calls the repositories yet.

```mermaid
flowchart TD
    A[PaymentApplication<br/>main] --> B[Spring Boot context<br/>auto-configuration]
    P[application.properties<br/>MySQL URL + ddl-auto] --> B
    B --> H[HikariCP DataSource]
    B --> J[Hibernate / JPA]
    B --> S[Spring Data JPA]

    H -->|JDBC, pooled| DB[(MySQL: upi_payment)]
    J -->|maps @Entity| E[Model entities<br/>8 classes + enums]
    E -->|DDL| DB
    R[Repositories<br/>8 interfaces] -->|implemented by| S
    S -->|uses EntityManager| J

    T[Tests] --> H2[(H2 in-memory)]
```

| Component | Talks to | How / why |
|---|---|---|
| `PaymentApplication` | Spring Boot context | `main()` starts the app and triggers auto-configuration |
| `application.properties` | DataSource + JPA | Supplies the MySQL URL, credentials, and `ddl-auto=update` |
| Model entities | Hibernate | Entity annotations define tables, columns and foreign keys |
| Hibernate | MySQL `upi_payment` | Creates or updates tables from the entities at startup |
| HikariCP | MySQL `upi_payment` | Opens and reuses the pooled JDBC connections |
| Repositories | Spring Data JPA | Spring generates the implementation from the interface |
| Spring Data JPA | Hibernate | Runs queries through the JPA `EntityManager` |
| Tests | H2 in-memory | Boots the same Spring context without needing MySQL |
| Services / controllers | Repositories | **Not built yet** — this is the next layer to write |

## Future: end-to-end data flow (not built yet)

Once the service and API layers exist, this is the path a payment will take, and the DB tables touched at each stage. The payment stays encrypted until it reaches the backend.

```mermaid
flowchart LR
    S[Sender phone<br/>offline] -->|PaymentInstruction| E[Hybrid encrypt<br/>RSA-OAEP + AES-GCM]
    E -->|MeshPacket<br/>ciphertext only| M[Mesh gossip<br/>devices copy packet<br/>TTL-- per hop]
    M -->|packet reaches bridge| B[Bridge phone<br/>has 4G]
    B -->|POST /api/bridge/ingest| P[Backend pipeline]
    P -->|SHA-256 ciphertext| I[(idempotency_keys)]
    P -->|claim + decrypt + validate| K[(payment_packets)]
    P -->|debit + credit| A[(accounts)]
    P -->|settlement record| T[(transactions)]
    P -->|double-entry audit| L[(ledger_entries)]
    P -->|delivery audit| U[(bridge_uploads)]
```

| What moves | From -> To | Why it matters |
|---|---|---|
| `PaymentInstruction` | Sender phone -> encrypted payload | Hides sender, receiver, and amount from every intermediate phone |
| `MeshPacket` outer fields (`packetId`, `ttl`, `createdAt`) | Phone -> Phone | Needed for routing, deduplication, and TTL decrement; contains no secrets |
| `ciphertext` | Bridge phone -> Backend | Only the server’s private key can decrypt it; AES-GCM detects tampering |
| `SHA-256(ciphertext)` | Backend -> `idempotency_keys` | Atomic claim makes duplicate delivery settle exactly once |
| Decrypted payment | Backend -> `accounts`, `transactions`, `ledger_entries` | Moves money once and leaves an auditable ledger trail |
| Bridge metadata | Bridge -> `payment_packets`, `bridge_uploads` | Records which device delivered the packet and what the backend decided |

> In the demo, only `accounts` and `transactions` are persisted. The complete schema adds `idempotency_keys`, `payment_packets`, `ledger_entries`, and `bridge_uploads`.

## 1. Current demo schema (implemented)

The demo uses an in-memory H2 database (`jdbc:h2:mem:upimesh`, `ddl-auto=create-drop`) with two tables. Idempotency is **not** stored in the DB (it is an in-memory `ConcurrentHashMap`).

### 1.1 `accounts`

Represents a demo ledger account (owned by this service in the demo).

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `vpa` | VARCHAR (PK) | No | Virtual Payment Address, e.g. `alice@demo` |
| `holder_name` | VARCHAR | No | Display name |
| `balance` | DECIMAL(19,2) | No | Current balance |
| `version` | BIGINT | Yes | JPA `@Version` optimistic-lock column |

**Notes**
- `version` prevents lost updates on concurrent debit/credit.
- In a real system this ledger would live in a bank/core system, not this service.

### 1.2 `transactions`

Immutable record of a settlement attempt/result. Written once.

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | BIGINT (PK) | No | Identity / auto-increment |
| `packet_hash` | VARCHAR(64) | No | **UNIQUE**, indexed (`idx_packet_hash`). SHA-256 hex of ciphertext; idempotency key |
| `sender_vpa` | VARCHAR | No | Sender VPA |
| `receiver_vpa` | VARCHAR | No | Receiver VPA |
| `amount` | DECIMAL(19,2) | No | Payment amount |
| `signed_at` | TIMESTAMP | No | When sender signed/created instruction (offline) |
| `settled_at` | TIMESTAMP | No | When backend processed it |
| `bridge_node_id` | VARCHAR | No | Node that delivered the packet |
| `hop_count` | INT | No | Mesh hops taken |
| `status` | VARCHAR/ENUM | No | `SETTLED` or `REJECTED` |

**Notes**
- `packet_hash` unique index is defense-in-depth against double-settlement.
- Current code records rejected cases (e.g. insufficient balance) as `REJECTED` rows; decryption/freshness failures return an error result and are not persisted as transaction rows.

### 1.3 Current ERD

```mermaid
erDiagram
    ACCOUNTS {
        varchar vpa PK
        varchar holder_name
        decimal balance
        bigint version
    }

    TRANSACTIONS {
        bigint id PK
        varchar packet_hash UK
        varchar sender_vpa
        varchar receiver_vpa
        decimal amount
        timestamp signed_at
        timestamp settled_at
        varchar bridge_node_id
        int hop_count
        varchar status
    }

    ACCOUNTS ||--o{ TRANSACTIONS : "sender_vpa"
    ACCOUNTS ||--o{ TRANSACTIONS : "receiver_vpa"
```

> The FK relationship is logical in the demo (the current JPA model stores VPAs as strings, not explicit FK associations).

---

## 2. Recommended complete schema (for a from-scratch rebuild)

The demo proves the core idea. A complete project should persist idempotency, separate users/devices from accounts, record packet ingestion/audit, and be safe for concurrent/distributed operation.

### 2.1 Design goals

- **Exactly-once settlement** per payment packet (idempotency key = ciphertext hash).
- **Ledger correctness**: atomic debit/credit, auditable history.
- **Replay/tamper resistance**: store enough metadata to audit decisions (without storing secrets/PINs in plaintext).
- **Traceability**: which device/bridge delivered what, when, and with what outcome.
- **Operational readiness**: works with a persistent DB (PostgreSQL/MySQL), supports cleanup/retention.

### 2.2 Proposed tables

#### A. `users`
Owns an identity/profile (optional if you only keep VPAs, but useful for a complete app).

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | User id |
| `phone` | VARCHAR(20) | Yes | Unique, optional |
| `display_name` | VARCHAR(100) | No | Name |
| `status` | VARCHAR(20) | No | `ACTIVE` / `BLOCKED` |
| `created_at` | TIMESTAMPTZ | No | |
| `updated_at` | TIMESTAMPTZ | No | |

#### B. `accounts`
Ledger account (one per VPA). In a real deployment this may be external; for a self-contained project it’s local.

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | Internal id |
| `user_id` | UUID (FK -> users.id) | Yes | Owner (nullable for system/demo accounts) |
| `vpa` | VARCHAR(100) | No | **UNIQUE** (business key) |
| `holder_name` | VARCHAR(100) | No | |
| `balance` | DECIMAL(19,2) | No | Available balance |
| `currency` | CHAR(3) | No | e.g. `INR` |
| `status` | VARCHAR(20) | No | `ACTIVE` / `FROZEN` |
| `version` | BIGINT | No | Optimistic lock |
| `created_at` | TIMESTAMPTZ | No | |
| `updated_at` | TIMESTAMPTZ | No | |

**Indexes:** unique(`vpa`), index(`user_id`).

#### C. `devices`
Represents a client/mesh node (sender or bridge). Useful for auth, rate limits, and audit.

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | Device id |
| `user_id` | UUID (FK -> users.id) | Yes | Owner |
| `device_label` | VARCHAR(100) | No | Human-friendly name |
| `public_key` | TEXT | Yes | Device key for signing/auth (future) |
| `is_bridge_enabled` | BOOLEAN | No | Can upload packets |
| `last_seen_at` | TIMESTAMPTZ | Yes | |
| `created_at` | TIMESTAMPTZ | No | |

**Indexes:** index(`user_id`).

#### D. `payment_packets` (ingestion/audit record)
Stores metadata about packets seen by the backend. **Do not store plaintext PIN**; store ciphertext hash and (optionally) ciphertext for audit/debug only if needed.

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | |
| `packet_hash` | CHAR(64) | No | **UNIQUE**. SHA-256 hex of ciphertext (canonical idempotency key) |
| `packet_id` | VARCHAR(100) | Yes | Client-supplied mesh packet id (not trusted as idempotency key) |
| `ciphertext` | TEXT | Yes | Optional; consider encrypt-at-rest / omit in prod |
| `sender_vpa` | VARCHAR(100) | Yes | Filled after decrypt |
| `receiver_vpa` | VARCHAR(100) | Yes | Filled after decrypt |
| `amount` | DECIMAL(19,2) | Yes | Filled after decrypt |
| `nonce` | VARCHAR(100) | Yes | From decrypted instruction (unique per payment intent) |
| `signed_at` | TIMESTAMPTZ | Yes | Sender-signed time |
| `received_at` | TIMESTAMPTZ | No | First time backend saw it |
| `expires_at` | TIMESTAMPTZ | Yes | Freshness/retention window |
| `decrypt_status` | VARCHAR(20) | No | `PENDING` / `DECRYPTED` / `FAILED` |
| `validation_status` | VARCHAR(30) | No | `PENDING` / `VALID` / `STALE` / `INVALID` / `DUPLICATE` |
| `failure_reason` | VARCHAR(255) | Yes | e.g. `decryption_failed`, `stale_packet` |

**Indexes:** unique(`packet_hash`), index(`received_at`), index(`sender_vpa`, `signed_at`), optional unique(`sender_vpa`,`nonce`) for an extra replay guard.

#### E. `idempotency_keys` (required for distributed correctness)
Persists the “claim” so two backend instances can’t settle the same packet. (In Redis this is SETNX+TTL; in SQL use a unique constraint.)

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `key_hash` | CHAR(64) (PK) | No | Same as `packet_hash` |
| `owner` | VARCHAR(100) | Yes | Instance/request id that claimed it |
| `state` | VARCHAR(20) | No | `CLAIMED` / `SETTLED` / `REJECTED` / `FAILED` |
| `created_at` | TIMESTAMPTZ | No | Claim time |
| `expires_at` | TIMESTAMPTZ | No | TTL/retention |

**Indexes:** PK(`key_hash`), index(`expires_at`) for cleanup.

**Usage pattern (atomic):**
1. `INSERT INTO idempotency_keys(key_hash, state, created_at, expires_at) VALUES (...)`
2. If insert succeeds -> first claimer, proceed.
3. If unique-violation -> duplicate, drop safely.

#### F. `transactions` (settlement ledger record)
The canonical settlement record (similar to current demo, but linked).

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | |
| `packet_hash` | CHAR(64) | No | **UNIQUE**, FK-like link to packet/idempotency key |
| `sender_account_id` | UUID (FK -> accounts.id) | No | |
| `receiver_account_id` | UUID (FK -> accounts.id) | No | |
| `amount` | DECIMAL(19,2) | No | > 0 |
| `currency` | CHAR(3) | No | `INR` |
| `status` | VARCHAR(20) | No | `SETTLED` / `REJECTED` |
| `signed_at` | TIMESTAMPTZ | No | |
| `settled_at` | TIMESTAMPTZ | No | |
| `failure_reason` | VARCHAR(255) | Yes | e.g. `insufficient_balance` |
| `created_at` | TIMESTAMPTZ | No | |

**Indexes:** unique(`packet_hash`), index(`sender_account_id`, `settled_at`), index(`receiver_account_id`, `settled_at`).

#### G. `ledger_entries` (recommended for a real ledger)
Double-entry style audit of balance movement. Makes balances explainable/reconcilable.

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | |
| `transaction_id` | UUID (FK -> transactions.id) | No | |
| `account_id` | UUID (FK -> accounts.id) | No | |
| `direction` | VARCHAR(10) | No | `DEBIT` / `CREDIT` |
| `amount` | DECIMAL(19,2) | No | Positive amount |
| `balance_after` | DECIMAL(19,2) | Yes | Optional snapshot |
| `created_at` | TIMESTAMPTZ | No | |

**Indexes:** index(`transaction_id`), index(`account_id`, `created_at`).

#### H. `bridge_uploads` (delivery/audit trail)
Records each upload attempt (many uploads may reference the same packet hash).

| Column | Type | Null | Constraints / Notes |
|---|---|---:|---|
| `id` | UUID (PK) | No | |
| `packet_hash` | CHAR(64) | No | FK-like to `payment_packets.packet_hash` |
| `bridge_device_id` | UUID (FK -> devices.id) | Yes | Null for unknown/demo bridge |
| `bridge_node_label` | VARCHAR(100) | Yes | Raw label/header value |
| `hop_count` | INT | Yes | |
| `received_at` | TIMESTAMPTZ | No | |
| `result` | VARCHAR(30) | No | `SETTLED` / `DUPLICATE_DROPPED` / `INVALID` / `REJECTED` |
| `error_reason` | VARCHAR(255) | Yes | |
| `request_meta` | JSON/JSONB | Yes | Optional (IP, user-agent, etc.) |

**Indexes:** index(`packet_hash`), index(`bridge_device_id`, `received_at`).

### 2.3 Recommended ERD (complete)

```mermaid
erDiagram
    USERS ||--o{ ACCOUNTS : owns
    USERS ||--o{ DEVICES : owns

    ACCOUNTS ||--o{ TRANSACTIONS : sends
    ACCOUNTS ||--o{ TRANSACTIONS : receives
    TRANSACTIONS ||--o{ LEDGER_ENTRIES : has
    ACCOUNTS ||--o{ LEDGER_ENTRIES : affects

    PAYMENT_PACKETS ||--o{ BRIDGE_UPLOADS : "delivered as"
    DEVICES ||--o{ BRIDGE_UPLOADS : uploads
    PAYMENT_PACKETS ||--o| IDEMPOTENCY_KEYS : "claimed by hash"
    PAYMENT_PACKETS ||--o| TRANSACTIONS : "settles as"

    USERS {
        uuid id PK
        varchar phone UK
        varchar display_name
        varchar status
        timestamptz created_at
    }
    ACCOUNTS {
        uuid id PK
        uuid user_id FK
        varchar vpa UK
        decimal balance
        char currency
        bigint version
        varchar status
    }
    DEVICES {
        uuid id PK
        uuid user_id FK
        varchar device_label
        boolean is_bridge_enabled
        timestamptz last_seen_at
    }
    PAYMENT_PACKETS {
        uuid id PK
        char packet_hash UK
        varchar packet_id
        varchar nonce
        timestamptz signed_at
        timestamptz received_at
        varchar decrypt_status
        varchar validation_status
    }
    IDEMPOTENCY_KEYS {
        char key_hash PK
        varchar state
        timestamptz created_at
        timestamptz expires_at
    }
    TRANSACTIONS {
        uuid id PK
        char packet_hash UK
        uuid sender_account_id FK
        uuid receiver_account_id FK
        decimal amount
        varchar status
        timestamptz settled_at
    }
    LEDGER_ENTRIES {
        uuid id PK
        uuid transaction_id FK
        uuid account_id FK
        varchar direction
        decimal amount
    }
    BRIDGE_UPLOADS {
        uuid id PK
        char packet_hash
        uuid bridge_device_id FK
        varchar result
        timestamptz received_at
    }
```

## 3. Key constraints & invariants

- **Idempotency key is the ciphertext hash** (SHA-256 hex), not the client `packetId`. Clients/intermediates may tamper with outer fields; ciphertext is authenticated.
- **Exactly-once settlement:** enforce with a unique claim (`idempotency_keys.key_hash` / `transactions.packet_hash` unique). First successful claim wins.
- **Atomic money movement:** debit + credit + transaction record (+ ledger entries) commit in one DB transaction.
- **Non-negative balance:** enforce in application logic and (optionally) a DB check constraint `balance >= 0`.
- **No plaintext secrets:** never store raw UPI PIN; store only a verifier/hash if required (and prefer server-side verification in a real system).
- **Freshness/replay window:** reject packets whose `signed_at` is outside the allowed window; record the reason.
- **Immutability:** `transactions` / `ledger_entries` are append-only; corrections are compensating entries, not in-place edits.

## 4. Suggested SQL indexes (minimum)

- `accounts(vpa)` UNIQUE
- `transactions(packet_hash)` UNIQUE
- `transactions(sender_account_id, settled_at DESC)`
- `transactions(receiver_account_id, settled_at DESC)`
- `payment_packets(packet_hash)` UNIQUE
- `payment_packets(received_at)`
- `idempotency_keys(expires_at)` (for TTL cleanup)
- `bridge_uploads(packet_hash, received_at)`

## 5. Mapping from current demo -> complete schema

| Current demo | Complete schema | Notes |
|---|---|---|
| `accounts.vpa` (PK) | `accounts.id` (PK) + `accounts.vpa` (UNIQUE) | add user ownership, currency, status |
| `accounts.version` | `accounts.version` | keep optimistic locking |
| `transactions.packet_hash` unique | same (+ `idempotency_keys`) | persist idempotency claim |
| in-memory idempotency cache | `idempotency_keys` (or Redis SETNX) | required for multi-instance |
| no packet audit table | `payment_packets` | store decision/audit metadata |
| no bridge audit table | `bridge_uploads` | one row per delivery attempt |
| no ledger entries | `ledger_entries` | optional but recommended for real ledger |

## 6. Notes for the rebuild

- For a simple single-node rebuild, you can start with **`accounts` + `transactions` + `idempotency_keys`** (minimum safe set) and add `payment_packets`/`bridge_uploads` next.
- Use a persistent DB (PostgreSQL recommended) instead of H2 in-memory; keep H2 only for tests/dev if desired.
- Keep the idempotency claim atomic at the DB level (`INSERT ... ON CONFLICT DO NOTHING` / unique-violation handling) so concurrent bridge uploads remain safe.
- Store timestamps in UTC (`TIMESTAMPTZ`).
