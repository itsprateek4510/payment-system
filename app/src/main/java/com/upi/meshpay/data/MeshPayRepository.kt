package com.upi.meshpay.data

import android.util.Base64
import com.google.firebase.auth.FirebaseUser
import com.upi.meshpay.crypto.MeshCryptoService
import com.upi.meshpay.crypto.PaymentInstructionPayload
import com.upi.meshpay.data.cloud.AuthRepository
import com.upi.meshpay.data.cloud.BridgeIngestResult
import com.upi.meshpay.data.cloud.FirestoreLedgerRepository
import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.BridgeUploadEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.MeshPacketEntity
import com.upi.meshpay.data.db.MeshPayDatabase
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity
import com.upi.meshpay.data.db.WirePacket
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.util.UUID

class MeshPayRepository(
    private val db: MeshPayDatabase,
    val settings: SettingsStore,
    private val authRepo: AuthRepository,
    private val cloudRepo: FirestoreLedgerRepository
) {
    private val json = Json { ignoreUnknownKeys = true }

    // ---- Cloud Firestore Observations (user-scoped) ----

    fun observeAccounts(uid: String): Flow<List<AccountEntity>> = cloudRepo.observeMyAccounts(uid)
    fun observePaymentRequests(uid: String): Flow<List<PaymentRequestEntity>> = cloudRepo.observeMyPaymentRequests(uid)
    fun observeTransactions(uid: String): Flow<List<TransactionEntity>> = cloudRepo.observeMyTransactions(uid)
    fun observeLedgerEntries(uid: String): Flow<List<LedgerEntryEntity>> = cloudRepo.observeMyLedgerEntries(uid)
    fun observeBridgeUploads(uid: String): Flow<List<BridgeUploadEntity>> = cloudRepo.observeMyBridgeUploads(uid)

    // ---- Local Offline Store-and-Forward Mesh Outbox ----

    fun observePackets(): Flow<List<MeshPacketEntity>> = db.meshPacketDao().observeAll()

    suspend fun bootstrapUser(user: FirebaseUser): AccountEntity =
        cloudRepo.bootstrapUserAndNetwork(user)

    suspend fun refreshNetworkKeys(uid: String) {
        cloudRepo.ensureNetworkKeys(uid)
    }

    suspend fun addAccount(uid: String, vpa: String, holderName: String, initialBalance: Double): AccountEntity =
        cloudRepo.createVpaWallet(uid, vpa, holderName, initialBalance)

    suspend fun createQr(uid: String, receiverVpa: String, amount: Double, note: String?): PaymentRequestEntity =
        cloudRepo.createPaymentQr(uid, receiverVpa, amount, note)

    suspend fun getPaymentRequest(paymentId: String): PaymentRequestEntity? =
        cloudRepo.getPaymentRequest(paymentId)

    suspend fun confirmQrPayment(uid: String, paymentId: String, senderVpa: String): PaymentRequestEntity =
        cloudRepo.confirmQrPayment(uid, paymentId, senderVpa, settings.deviceLabel)

    suspend fun createLocalMeshPacket(senderVpa: String, receiverVpa: String, amount: Double): MeshPacketEntity {
        val cleanSender = senderVpa.trim().lowercase()
        val cleanReceiver = receiverVpa.trim().lowercase()
        require(cleanSender.isNotBlank() && cleanReceiver.isNotBlank()) { "Sender and receiver VPAs are required" }
        require(cleanSender != cleanReceiver) { "Sender and receiver VPAs must be different" }
        require(amount > 0) { "Amount must be greater than 0" }

        val publicKey = settings.networkPublicKey
        require(publicKey.isNotBlank()) {
            "Mesh encryption key is not cached yet. Connect online once after sign-in to sync the network key."
        }

        val now = System.currentTimeMillis()
        val payload = PaymentInstructionPayload(
            senderVpa = cleanSender,
            receiverVpa = cleanReceiver,
            amount = amount,
            nonce = UUID.randomUUID().toString(),
            signedAt = now
        )
        val encrypted = MeshCryptoService.encrypt(payload, publicKey)
        val packetId = "pkt-${UUID.randomUUID().toString().take(8)}"

        val entity = MeshPacketEntity(
            packetHash = encrypted.packetHash,
            packetId = packetId,
            ciphertext = encrypted.ciphertext,
            senderVpa = cleanSender,
            receiverVpa = cleanReceiver,
            amount = amount,
            createdAt = now,
            hopCount = 0,
            hopsJson = MeshPacketEntity.encodeHops(listOf(settings.deviceLabel)),
            status = "PENDING",
            lastMessage = "Encrypted offline on ${settings.deviceLabel}",
            updatedAt = now
        )
        db.meshPacketDao().upsert(entity)
        return entity
    }

    suspend fun importPacketFromText(rawInput: String, hopLabel: String = settings.deviceLabel): MeshPacketEntity {
        val trimmed = rawInput.trim()
        val jsonStr = if (trimmed.contains("import=")) {
            val b64Url = trimmed.substringAfter("import=").substringBefore("&")
            val standardB64 = b64Url.replace('-', '+').replace('_', '/') +
                "===".take((4 - b64Url.length % 4) % 4)
            String(Base64.decode(standardB64, Base64.DEFAULT), StandardCharsets.UTF_8)
        } else {
            trimmed
        }
        val wire = json.decodeFromString<WirePacket>(jsonStr)
        val computedHash = MeshCryptoService.hashCiphertext(wire.ciphertext)
        require(computedHash == wire.packetHash || wire.packetHash.isBlank()) {
            "Packet hash mismatch: ciphertext may be corrupted"
        }
        val existing = db.meshPacketDao().findByHash(computedHash)
        val currentHops = (wire.hops + hopLabel).distinct()
        val newHopCount = if (wire.hops.contains(hopLabel)) wire.hopCount else wire.hopCount + 1

        val merged = MeshPacketEntity(
            packetHash = computedHash,
            packetId = wire.packetId,
            ciphertext = wire.ciphertext,
            senderVpa = wire.senderVpa,
            receiverVpa = wire.receiverVpa,
            amount = wire.amount,
            createdAt = wire.createdAt,
            hopCount = maxOf(existing?.hopCount ?: 0, newHopCount),
            hopsJson = MeshPacketEntity.encodeHops(
                ((existing?.hops() ?: emptyList()) + currentHops).distinct()
            ),
            status = if (existing?.status == "SETTLED") "SETTLED" else "PENDING",
            lastMessage = "Imported hop on $hopLabel (hops: $newHopCount)",
            txId = existing?.txId,
            updatedAt = System.currentTimeMillis()
        )
        db.meshPacketDao().upsert(merged)
        return merged
    }

    suspend fun mergeIncomingFromNearby(wire: WirePacket, fromNode: String?): Boolean {
        val computedHash = MeshCryptoService.hashCiphertext(wire.ciphertext)
        val existing = db.meshPacketDao().findByHash(computedHash)
        val selfLabel = settings.deviceLabel
        val mergedHops = ((existing?.hops() ?: emptyList()) + wire.hops + selfLabel).distinct()
        val incomingHopCount = if (wire.hops.contains(selfLabel)) wire.hopCount else wire.hopCount + 1

        if (existing != null) {
            if (existing.hops() == mergedHops && existing.status == "SETTLED") return false
            val updated = existing.copy(
                hopCount = maxOf(existing.hopCount, incomingHopCount),
                hopsJson = MeshPacketEntity.encodeHops(mergedHops),
                lastMessage = "Synced via Nearby from ${fromNode ?: "peer"}",
                updatedAt = System.currentTimeMillis()
            )
            db.meshPacketDao().upsert(updated)
            return mergedHops != existing.hops()
        }

        val fresh = MeshPacketEntity(
            packetHash = computedHash,
            packetId = wire.packetId,
            ciphertext = wire.ciphertext,
            senderVpa = wire.senderVpa,
            receiverVpa = wire.receiverVpa,
            amount = wire.amount,
            createdAt = wire.createdAt,
            hopCount = incomingHopCount,
            hopsJson = MeshPacketEntity.encodeHops(mergedHops),
            status = if (wire.status == "SETTLED") "SETTLED" else "PENDING",
            lastMessage = "Received offline via Nearby from ${fromNode ?: "peer"}",
            updatedAt = System.currentTimeMillis()
        )
        db.meshPacketDao().upsert(fresh)
        return true
    }

    suspend fun uploadPacketAsBridge(packetHash: String): BridgeIngestResult {
        require(!settings.simulatedOffline) {
            "Offline Test Mode is active. Turn it off to upload via Cloud Bridge."
        }
        val bridgeUid = authRepo.currentUser?.uid
            ?: throw IllegalStateException("Sign in with Google before uploading to Cloud Bridge.")

        val packet = db.meshPacketDao().findByHash(packetHash)
            ?: throw IllegalArgumentException("Packet not found")

        db.meshPacketDao().upsert(packet.copy(status = "UPLOADING", updatedAt = System.currentTimeMillis()))

        return try {
            val res = cloudRepo.settleMeshPacketInCloud(bridgeUid, packet, settings.deviceLabel)
            db.meshPacketDao().upsert(
                packet.copy(
                    status = res.result,
                    lastMessage = res.message,
                    txId = res.transactionId ?: packet.txId,
                    updatedAt = System.currentTimeMillis()
                )
            )
            res
        } catch (e: Exception) {
            db.meshPacketDao().upsert(
                packet.copy(
                    status = "ERROR",
                    lastMessage = e.message ?: "Bridge upload failed",
                    updatedAt = System.currentTimeMillis()
                )
            )
            throw e
        }
    }

    suspend fun uploadAllPending(): Pair<Int, Int> {
        if (settings.simulatedOffline) return 0 to 0
        if (authRepo.currentUser == null) return 0 to 0
        val pending = db.meshPacketDao().getPendingForUpload()
        if (pending.isEmpty()) return 0 to 0
        var settledOrHandled = 0
        for (pkt in pending) {
            runCatching {
                uploadPacketAsBridge(pkt.packetHash)
                settledOrHandled++
            }
        }
        return settledOrHandled to pending.size
    }

    suspend fun getShareableWirePackets(): List<WirePacket> =
        db.meshPacketDao().getShareable().map { toWirePacket(it) }

    fun toWirePacket(entity: MeshPacketEntity): WirePacket = WirePacket(
        packetId = entity.packetId,
        ciphertext = entity.ciphertext,
        packetHash = entity.packetHash,
        senderVpa = entity.senderVpa,
        receiverVpa = entity.receiverVpa,
        amount = entity.amount,
        createdAt = entity.createdAt,
        hopCount = entity.hopCount,
        hops = entity.hops(),
        status = entity.status
    )

    fun encodeShareUrl(entity: MeshPacketEntity): String {
        val wireJson = json.encodeToString(toWirePacket(entity))
        val b64 = Base64.encodeToString(wireJson.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
            .replace('+', '-')
            .replace('/', '_')
            .trimEnd('=')
        return "upimesh://mesh?import=$b64"
    }

    fun encodePacketJson(entity: MeshPacketEntity): String =
        json.encodeToString(toWirePacket(entity))

    suspend fun deletePacket(packetHash: String) = db.meshPacketDao().deleteByHash(packetHash)
}
