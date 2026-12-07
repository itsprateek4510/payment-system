# Android Mesh App (UPI Offline Mesh)

Kotlin/Jetpack Compose Android app for the offline mesh demo.

## What it does
- Fetches and caches server public key from `GET /api/public/server-key` (needs internet once).
- Creates encrypted payment packets locally/offline using the **same format as backend/web**:
  - JSON payload: `{senderVpa, receiverVpa, amount, nonce, signedAt}`
  - AES-256-GCM + RSA-OAEP(SHA-256) hybrid
  - wire bytes before base64: `[256B RSA-encrypted AES key][12B IV][AES-GCM ciphertext+tag]`
  - `packetHash` = SHA-256 hex of the base64 ciphertext string (UTF-8 bytes)
- Stores packets in local Room DB (store-and-forward outbox/inbox).
- Auto-discovers nearby devices and exchanges packets offline using **Google Nearby Connections** (`P2P_CLUSTER`, Bluetooth/WiFi radios; no internet required).
- Preserves/increments hop metadata (`hopCount`, hop labels).
- Auto-uploads pending packets when internet is available via WorkManager to `POST /api/public/bridge/ingest` (sends `X-Bridge-Node-Id`, `X-Hop-Count`, and optional `X-Bridge-Key`).

## Why Nearby Connections
- Practical for a phone demo: handles discovery/connection over nearby radios without manual pairing.
- Supports byte payload exchange suitable for JSON packet sync.
- Tradeoff: requires Google Play services; true long-range/multi-hop routing is limited to opportunistic store-and-forward when devices come into range.

## Build / run
1. Open `payment/android-mesh/` in Android Studio (recent version).
2. Use real Android phones with Google Play services (recommended for real nearby radio demo).
3. Start backend and expose with ngrok/public HTTPS URL.
4. In app, set **Backend base URL** to that URL (or LAN URL).
5. Tap **Fetch/cache server key** once while online.
6. Tap **Start mesh** on all phones and grant permissions.
7. On sender phone (can go offline after key cached): create packet.
8. Bring relay phone near sender (offline ok) — packet syncs automatically.
9. Bring bridge phone online — pending packet auto-uploads and settles once.

## Demo notes
- Demo VPAs: `alice@demo`, `bob@demo`.
- If backend sets `APP_BRIDGE_INGEST_KEY`, enter the same key in the app.
- The app keeps local history/status; backend remains source of truth for settlement.

## Status
Code is implemented in-repo. Real 2+ phone radio-hop validation requires Android devices/SDK not available in this CLI environment.
