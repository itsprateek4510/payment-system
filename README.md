# MeshPay (Android)

An offline-first UPI mesh payment, QR settlement, and P2P store-and-forward relay application built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room**, **WorkManager**, and **Google Nearby Connections**.

## Features

- **Receiver Dashboard (`DashboardScreen`)**
  - Admin session lock (`demo` / `demo123` default)
  - Create single-settlement QR payment requests (`upimesh://pay/{paymentId}`) rendered with ZXing
  - Live account balances (`alice@demo` ₹10,000.00, `bob@demo` ₹5,000.00, plus custom demo VPAs) and recent transactions
- **Payer Checkout (`PayScreen`)**
  - Open payment requests by ID, deep link (`upimesh://pay/{paymentId}`), or quick-select list
  - Atomic single-settlement confirmation (idempotent by payment hash) or offline encrypted mesh fallback
- **Offline Mesh Relay (`MeshRelayScreen`)**
  - Hybrid **RSA-2048 OAEP (SHA-256) + AES-256-GCM** packet encryption matching `[256B RSA key][12B IV][AES-GCM ciphertext+tag]` and SHA-256 `packetHash`
  - **Nearby Connections (`P2P_CLUSTER`)** foreground service (`MeshForegroundService`) for automatic Bluetooth/Wi-Fi Direct peer discovery and store-and-forward packet exchange
  - Manual QR Hop sharing, JSON/URL packet import, simulated relay hops, and WorkManager background bridge upload
  - Duplicate upload protection (`DUPLICATE_DROPPED`)
- **Audit Trail & Node Config (`AuditConfigScreen`)**
  - Switch seamlessly between the **On-Device Settlement Engine** (Room double-entry ledger) and a **Remote Spring Boot Backend** (`/api/public/server-key`, `/api/public/bridge/ingest`, `/api/admin/...`)
  - Simulated Offline Mode toggle for live demos, double-entry `DEBIT`/`CREDIT` ledger inspector, bridge upload audit log, and demo data reset

## Project Structure

- `app/src/main/java/com/upi/meshpay/crypto/MeshCryptoService.kt` — RSA-OAEP + AES-GCM wire encryption/decryption & SHA-256 packet hashing
- `app/src/main/java/com/upi/meshpay/data/db/` — Room entities, DAOs, and `MeshPayDatabase`
- `app/src/main/java/com/upi/meshpay/data/SettlementEngine.kt` — On-device atomic settlement, idempotency claims, and ledger auditing
- `app/src/main/java/com/upi/meshpay/data/remote/RemoteBridgeApi.kt` — OkHttp client for optional remote backend sync
- `app/src/main/java/com/upi/meshpay/mesh/` — `NearbyMeshManager`, `MeshForegroundService`, `BridgeUploadWorker`, `SyncScheduler`
- `app/src/main/java/com/upi/meshpay/ui/` — Material 3 theme, `MeshPayViewModel`, Navigation Compose shell, and screens
