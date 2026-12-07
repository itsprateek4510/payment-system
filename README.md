# MeshPay — Offline Mesh + Shared Cloud UPI Android App

MeshPay is a native Kotlin + Jetpack Compose Android application combining a **shared Firebase Firestore ledger**, **Google Sign-In**, a **live CameraX + ML Kit QR scanner**, and an **offline encrypted store-and-forward mesh relay** (Nearby Connections P2P + Hop QR).

## Core Flows

1. **Sign In & Auto Wallet Setup**:
   - Sign in with Google on each phone (`CredentialManager` + Firebase Auth).
   - Every phone connects to the same shared Firestore ledger (`ai-studio-android-payments-af9d61ea-e2c3-4aa2-9b32-fe368e726f94`) and gets a personal VPA (e.g. `yourname@meshpay`) seeded with `INR 10,000.00`.
2. **Receive & Scan-to-Pay (Online)**:
   - Phone B opens **Home** -> enters an amount -> taps **Generate Receive QR**.
   - Phone A opens **Scan & Pay** -> taps **Scan QR with Camera** -> scans Phone B's QR -> taps **Pay Now**.
   - Both phones see live balances and settled transaction updates immediately.
3. **Offline Mesh Relay & Bridge Settlement (No Internet on Payer)**:
   - While online once, each phone automatically caches the network RSA-2048 encryption key.
   - Phone A goes offline (or enables **Offline Test Mode** in **Mesh Relay**), encrypts an offline payment (`RSA-2048-OAEP + AES-256-GCM`), and relays it to Phone B via **Nearby P2P Radio** (Bluetooth / Wi-Fi Direct) or by having Phone B scan the **Hop QR**.
   - When Phone B is online (or reconnects), **Bridge Settle** (or background WorkManager) decrypts and settles the transaction atomically once via `idempotency_keys/{packetHash}` — duplicate uploads are safely returned as `DUPLICATE_DROPPED`.

## Downloadable Debug APK

- **From Google AI Studio**: Use the **Settings -> Generate APK** menu or **Push to GitHub**.
- **From GitHub**: After pushing to GitHub, `.github/workflows/build-apk.yml` builds `MeshPay-debug.apk` from source and publishes a direct download link under **Releases (`latest`)** as well as **Actions -> MeshPay-debug-apk**.

