package com.upi.meshpay.data.cloud

import android.content.Context
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.upi.meshpay.R
import com.upi.meshpay.crypto.MeshCryptoService
import com.upi.meshpay.data.SettingsStore
import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.BridgeUploadEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.MeshPacketEntity
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.util.UUID

class FirestoreLedgerRepository(
    appContext: Context,
    private val settings: SettingsStore
) {
    private val tag = "FirestoreLedgerRepo"
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        appContext.getString(R.string.firestore_database_id)
    )

    private val maxPacketAgeMs = 24L * 60L * 60L * 1000L
    private val qrExpiryMs = 15L * 60L * 1000L

    private fun accountsCol() = db.collection("accounts")
    private fun paymentRequestsCol() = db.collection("payment_requests")
    private fun transactionsCol() = db.collection("transactions")
    private fun ledgerEntriesCol() = db.collection("ledger_entries")
    private fun idempotencyCol() = db.collection("idempotency_keys")
    private fun bridgeUploadsCol() = db.collection("bridge_uploads")
    private fun appConfigCol() = db.collection("app_config")

    // ---- Real-time Two-Tier Snapshot Listeners ----

    fun observeMyAccounts(uid: String): Flow<List<AccountEntity>> =
        accountsCol()
            .whereEqualTo("ownerUid", uid)
            .observeList { snap ->
                snap.toObject(CloudAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toEntity()
            }
            .map { list -> list.sortedBy { it.vpa } }

    fun observeMyPaymentRequests(uid: String): Flow<List<PaymentRequestEntity>> =
        paymentRequestsCol()
            .whereArrayContains("participantUids", uid)
            .observeList { snap ->
                snap.toObject(CloudPaymentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toEntity()
            }
            .map { list -> list.sortedByDescending { it.createdAt }.take(25) }

    fun observeMyTransactions(uid: String): Flow<List<TransactionEntity>> =
        transactionsCol()
            .whereArrayContains("participantUids", uid)
            .observeList { snap ->
                snap.toObject(CloudTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toEntity()
            }
            .map { list -> list.sortedByDescending { it.settledAt ?: it.createdAt } }

    fun observeMyLedgerEntries(uid: String): Flow<List<LedgerEntryEntity>> =
        ledgerEntriesCol()
            .whereEqualTo("ownerUid", uid)
            .observeList { snap ->
                snap.toObject(CloudLedgerEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toEntity()
            }
            .map { list -> list.sortedByDescending { it.createdAt }.take(100) }

    fun observeMyBridgeUploads(uid: String): Flow<List<BridgeUploadEntity>> =
        bridgeUploadsCol()
            .whereEqualTo("bridgeUid", uid)
            .observeList { snap ->
                snap.toObject(CloudBridgeUpload::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toEntity()
            }
            .map { list -> list.sortedByDescending { it.receivedAt }.take(60) }

    private fun <T> Query.observeList(mapper: (DocumentSnapshot) -> T?): Flow<List<T>> = callbackFlow {
        val registration = addSnapshotListener(MetadataChanges.EXCLUDE) { snapshot, error ->
            if (error != null) {
                handleFirestoreError(tag, FirestoreOperationType.LIST, "query", null, error)
                return@addSnapshotListener
            }
            val items = snapshot?.documents?.mapNotNull(mapper).orEmpty()
            trySend(items)
        }
        awaitClose { registration.remove() }
    }

    // ---- Bootstrap Network RSA Keys & Personal VPA Wallet ----

    suspend fun bootstrapUserAndNetwork(user: FirebaseUser): AccountEntity {
        ensureNetworkKeys(user.uid)

        val existingSnap = accountsCol()
            .whereEqualTo("ownerUid", user.uid)
            .get()
            .await()

        val existingAccounts = existingSnap.documents.mapNotNull {
            it.toObject(CloudAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toEntity()
        }
        if (existingAccounts.isNotEmpty()) {
            val primary = existingAccounts.first()
            if (settings.ownerVpa.isBlank() || existingAccounts.none { it.vpa.equals(settings.ownerVpa, true) }) {
                settings.ownerVpa = primary.vpa
            }
            return primary
        }

        val rawPrefix = (user.email?.substringBefore("@") ?: user.displayName ?: "user")
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .take(14)
            .ifBlank { "node" }
        val candidateVpa = "$rawPrefix@meshpay"
        val candidateDocId = vpaToDocId(candidateVpa)

        val existingCollision = runCatching { accountsCol().document(candidateDocId).get().await() }.getOrNull()
        val finalVpa = if (existingCollision != null && existingCollision.exists()) {
            "${rawPrefix}_${user.uid.take(4).lowercase()}@meshpay"
        } else {
            candidateVpa
        }

        val holderName = user.displayName?.trim()?.take(60)?.ifBlank { null }
            ?: rawPrefix.replaceFirstChar { it.uppercase() }

        val created = createVpaWallet(
            uid = user.uid,
            vpa = finalVpa,
            holderName = holderName,
            initialBalance = 10000.0
        )
        settings.ownerVpa = created.vpa
        return created
    }

    suspend fun ensureNetworkKeys(uid: String): Pair<String, String> {
        val docRef = appConfigCol().document("mesh_network")
        val snap = docRef.get().await()
        if (snap.exists()) {
            val pub = snap.getString("publicKey").orEmpty()
            val priv = snap.getString("privateKey").orEmpty()
            if (pub.isNotBlank() && priv.isNotBlank()) {
                settings.cacheNetworkKeys(pub, priv)
                return pub to priv
            }
        }

        val kp = MeshCryptoService.generateRsaKeyPair()
        val pub = MeshCryptoService.encodePublicKey(kp.public)
        val priv = MeshCryptoService.encodePrivateKey(kp.private)
        val payload = mapOf(
            "publicKey" to pub,
            "privateKey" to priv,
            "createdByUid" to uid,
            "createdAt" to FieldValue.serverTimestamp()
        )
        try {
            docRef.set(payload).await()
            settings.cacheNetworkKeys(pub, priv)
            return pub to priv
        } catch (e: Exception) {
            // Concurrent creation by another device: re-read canonical doc
            val retrySnap = docRef.get().await()
            val rPub = retrySnap.getString("publicKey").orEmpty()
            val rPriv = retrySnap.getString("privateKey").orEmpty()
            if (rPub.isNotBlank() && rPriv.isNotBlank()) {
                settings.cacheNetworkKeys(rPub, rPriv)
                return rPub to rPriv
            }
            throw handleFirestoreError(tag, FirestoreOperationType.CREATE, "app_config/mesh_network", uid, e)
        }
    }

    suspend fun createVpaWallet(
        uid: String,
        vpa: String,
        holderName: String,
        initialBalance: Double
    ): AccountEntity {
        val cleanVpa = vpa.trim().lowercase()
        require(cleanVpa.contains("@") && cleanVpa.length in 3..64) { "Enter a valid VPA (e.g. name@meshpay)" }
        require(holderName.isNotBlank()) { "Account holder name is required" }
        require(initialBalance in 0.0..50000.0) { "Starting balance must be between INR 0 and INR 50,000" }

        val docId = vpaToDocId(cleanVpa)
        val docRef = accountsCol().document(docId)
        val existing = docRef.get().await()
        require(!existing.exists()) { "VPA '$cleanVpa' already exists" }

        val model = CloudAccount(
            id = docId,
            ownerUid = uid,
            vpa = cleanVpa,
            holderName = holderName.trim().take(80),
            balance = round2(initialBalance),
            currency = "INR",
            status = "ACTIVE"
        )
        try {
            docRef.set(model.toCreateMap()).await()
            val saved = docRef.get().await()
            return saved.toObject(CloudAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.toEntity()
                ?: model.toEntity()
        } catch (e: Exception) {
            throw handleFirestoreError(tag, FirestoreOperationType.CREATE, "accounts/$docId", uid, e)
        }
    }

    suspend fun lookupAccountByVpa(vpa: String): CloudAccount? {
        val cleanVpa = vpa.trim().lowercase()
        if (cleanVpa.isBlank()) return null
        val docId = vpaToDocId(cleanVpa)
        val snap = accountsCol().document(docId).get().await()
        if (!snap.exists()) return null
        return snap.toObject(CloudAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

    // ---- QR Payment Requests ----

    suspend fun createPaymentQr(
        uid: String,
        receiverVpa: String,
        amount: Double,
        note: String?
    ): PaymentRequestEntity {
        val rounded = round2(amount)
        require(rounded > 0.0 && rounded <= 1000000.0) { "Amount must be greater than INR 0" }
        val receiver = lookupAccountByVpa(receiverVpa)
            ?: throw IllegalArgumentException("Receiver VPA not found: $receiverVpa")
        require(receiver.ownerUid == uid) { "You can only create Receive QRs for your own VPA" }
        require(receiver.status == "ACTIVE") { "Account ${receiver.vpa} is frozen" }

        val paymentId = UUID.randomUUID().toString()
        val qrPayload = "upimesh://pay/$paymentId"
        val now = System.currentTimeMillis()
        val model = CloudPaymentRequest(
            paymentId = paymentId,
            receiverUid = uid,
            receiverAccountId = receiver.id,
            receiverVpa = receiver.vpa,
            receiverName = receiver.holderName,
            amount = rounded,
            currency = "INR",
            note = note?.trim()?.takeIf { it.isNotEmpty() }?.take(140),
            status = "PENDING",
            qrPayload = qrPayload,
            participantUids = listOf(uid),
            expiresAt = now + qrExpiryMs
        )
        try {
            paymentRequestsCol().document(paymentId).set(model.toCreateMap()).await()
            return model.toEntity().copy(createdAt = now)
        } catch (e: Exception) {
            throw handleFirestoreError(tag, FirestoreOperationType.CREATE, "payment_requests/$paymentId", uid, e)
        }
    }

    suspend fun getPaymentRequest(paymentId: String): PaymentRequestEntity? {
        val cleanId = paymentId.trim()
        if (cleanId.isBlank()) return null
        return try {
            val snap = paymentRequestsCol().document(cleanId).get().await()
            snap.toObject(CloudPaymentRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.toEntity()
        } catch (e: Exception) {
            throw handleFirestoreError(tag, FirestoreOperationType.GET, "payment_requests/$cleanId", null, e)
        }
    }

    suspend fun confirmQrPayment(
        uid: String,
        paymentId: String,
        senderVpa: String,
        bridgeLabel: String
    ): PaymentRequestEntity {
        val cleanSenderVpa = senderVpa.trim().lowercase()
        val senderDocId = vpaToDocId(cleanSenderVpa)
        val reqRef = paymentRequestsCol().document(paymentId)
        val senderRef = accountsCol().document(senderDocId)
        val idemKey = MeshCryptoService.hashCiphertext("payment:$paymentId")
        val idemRef = idempotencyCol().document(idemKey)
        val txId = UUID.randomUUID().toString()
        val txRef = transactionsCol().document(txId)

        return try {
            db.runTransaction { transaction ->
                val reqSnap = transaction.get(reqRef)
                val req = reqSnap.toObject(CloudPaymentRequest::class.java)
                    ?: throw IllegalArgumentException("Payment request not found: $paymentId")

                if (req.status == "SETTLED") {
                    return@runTransaction req.toEntity()
                }
                if (req.status == "CANCELLED") {
                    throw IllegalStateException("Payment request was cancelled")
                }
                val now = System.currentTimeMillis()
                if (req.expiresAt < now) {
                    throw IllegalStateException("Payment request has expired")
                }

                val idemSnap = transaction.get(idemRef)
                if (idemSnap.exists()) {
                    throw IllegalStateException("This payment request has already been settled")
                }

                val senderSnap = transaction.get(senderRef)
                val sender = senderSnap.toObject(CloudAccount::class.java)
                    ?: throw IllegalArgumentException("Sender VPA not found: $cleanSenderVpa")
                require(sender.ownerUid == uid) { "You can only pay from your own VPA" }
                require(sender.status == "ACTIVE") { "Sender account is frozen" }

                val receiverRef = accountsCol().document(req.receiverAccountId)
                val receiverSnap = transaction.get(receiverRef)
                val receiver = receiverSnap.toObject(CloudAccount::class.java)
                    ?: throw IllegalArgumentException("Receiver account not found: ${req.receiverVpa}")
                require(receiver.status == "ACTIVE") { "Receiver account is frozen" }
                require(sender.vpa != receiver.vpa) { "Sender and receiver cannot be the same VPA" }

                val amt = round2(req.amount)
                require(sender.balance >= amt) { "Insufficient balance in ${sender.vpa} (need INR $amt)" }

                val newSenderBal = round2(sender.balance - amt)
                val newReceiverBal = round2(receiver.balance + amt)
                val participants = listOf(sender.ownerUid, receiver.ownerUid).distinct()

                transaction.set(
                    idemRef,
                    mapOf(
                        "ownerUid" to uid,
                        "state" to "SETTLED",
                        "settlementType" to "DIRECT_QR",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.set(
                    txRef,
                    mapOf(
                        "packetHash" to idemKey,
                        "senderUid" to sender.ownerUid,
                        "receiverUid" to receiver.ownerUid,
                        "senderVpa" to sender.vpa,
                        "receiverVpa" to receiver.vpa,
                        "amount" to amt,
                        "currency" to "INR",
                        "status" to "SETTLED",
                        "settlementType" to "DIRECT_QR",
                        "bridgeUid" to uid,
                        "bridgeLabel" to bridgeLabel.take(64).ifBlank { "mobile" },
                        "hopCount" to 0,
                        "participantUids" to participants,
                        "signedAt" to now,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.update(
                    senderRef,
                    mapOf(
                        "balance" to newSenderBal,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.update(
                    receiverRef,
                    mapOf(
                        "balance" to newReceiverBal,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.update(
                    reqRef,
                    mapOf(
                        "status" to "SETTLED",
                        "senderUid" to uid,
                        "senderVpa" to sender.vpa,
                        "settledTransactionId" to txId,
                        "settledAt" to FieldValue.serverTimestamp(),
                        "participantUids" to listOf(req.receiverUid, uid).distinct()
                    )
                )
                transaction.set(
                    ledgerEntriesCol().document("${txId}_debit"),
                    mapOf(
                        "ownerUid" to sender.ownerUid,
                        "transactionId" to txId,
                        "accountVpa" to sender.vpa,
                        "direction" to "DEBIT",
                        "amount" to amt,
                        "balanceAfter" to newSenderBal,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.set(
                    ledgerEntriesCol().document("${txId}_credit"),
                    mapOf(
                        "ownerUid" to receiver.ownerUid,
                        "transactionId" to txId,
                        "accountVpa" to receiver.vpa,
                        "direction" to "CREDIT",
                        "amount" to amt,
                        "balanceAfter" to newReceiverBal,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )

                req.toEntity().copy(
                    status = "SETTLED",
                    settledTransactionId = txId,
                    settledAt = now
                )
            }.await()
        } catch (e: Exception) {
            throw handleFirestoreError(tag, FirestoreOperationType.TRANSACTION, "payment_requests/$paymentId", uid, e)
        }
    }

    // ---- Offline Mesh Bridge Settlement ----

    suspend fun settleMeshPacketInCloud(
        bridgeUid: String,
        packet: MeshPacketEntity,
        bridgeNodeLabel: String
    ): BridgeIngestResult {
        val computedHash = MeshCryptoService.hashCiphertext(packet.ciphertext)
        val now = System.currentTimeMillis()
        val cleanBridgeLabel = bridgeNodeLabel.trim().take(64).ifBlank { "bridge-node" }

        // Ensure network private key is available
        val privKey = settings.networkPrivateKey.ifBlank {
            ensureNetworkKeys(bridgeUid).second
        }

        val idemRef = idempotencyCol().document(computedHash)
        val fastCheck = idemRef.get().await()
        if (fastCheck.exists()) {
            recordBridgeUpload(bridgeUid, computedHash, cleanBridgeLabel, packet.hopCount, "DUPLICATE_DROPPED", "Already settled")
            return BridgeIngestResult(
                packetId = packet.packetId,
                packetHash = computedHash,
                result = "DUPLICATE_DROPPED",
                duplicate = true,
                message = "Duplicate packet dropped; already settled on cloud ledger"
            )
        }

        val payload = try {
            MeshCryptoService.decrypt(packet.ciphertext, privKey)
        } catch (e: Exception) {
            val msg = "Invalid or corrupted encrypted packet"
            recordBridgeUpload(bridgeUid, computedHash, cleanBridgeLabel, packet.hopCount, "INVALID", msg)
            return BridgeIngestResult(
                packetId = packet.packetId,
                packetHash = computedHash,
                result = "INVALID",
                duplicate = false,
                message = msg
            )
        }

        val ageMs = now - payload.signedAt
        if (ageMs > maxPacketAgeMs || ageMs < -300_000L) {
            val msg = if (ageMs > maxPacketAgeMs) "Packet expired (>24h old)" else "Packet timestamp invalid"
            recordBridgeUpload(bridgeUid, computedHash, cleanBridgeLabel, packet.hopCount, "REJECTED", msg)
            return BridgeIngestResult(
                packetId = packet.packetId,
                packetHash = computedHash,
                result = "REJECTED",
                duplicate = false,
                message = msg
            )
        }

        val senderVpa = payload.senderVpa.trim().lowercase()
        val receiverVpa = payload.receiverVpa.trim().lowercase()
        val senderRef = accountsCol().document(vpaToDocId(senderVpa))
        val receiverRef = accountsCol().document(vpaToDocId(receiverVpa))
        val txId = UUID.randomUUID().toString()
        val txRef = transactionsCol().document(txId)

        return try {
            val settledTxId = db.runTransaction { transaction ->
                val idemSnap = transaction.get(idemRef)
                if (idemSnap.exists()) {
                    return@runTransaction null
                }

                val senderSnap = transaction.get(senderRef)
                val sender = senderSnap.toObject(CloudAccount::class.java)
                    ?: throw IllegalArgumentException("Sender VPA not found: $senderVpa")
                val receiverSnap = transaction.get(receiverRef)
                val receiver = receiverSnap.toObject(CloudAccount::class.java)
                    ?: throw IllegalArgumentException("Receiver VPA not found: $receiverVpa")

                require(sender.status == "ACTIVE") { "Sender account is frozen" }
                require(receiver.status == "ACTIVE") { "Receiver account is frozen" }
                require(sender.vpa != receiver.vpa) { "Sender and receiver cannot be the same VPA" }

                val amt = round2(payload.amount)
                require(amt > 0.0) { "Amount must be greater than 0" }
                require(sender.balance >= amt) { "Insufficient balance in ${sender.vpa}" }

                val newSenderBal = round2(sender.balance - amt)
                val newReceiverBal = round2(receiver.balance + amt)
                val participants = listOf(sender.ownerUid, receiver.ownerUid, bridgeUid).distinct()

                transaction.set(
                    idemRef,
                    mapOf(
                        "ownerUid" to bridgeUid,
                        "state" to "SETTLED",
                        "settlementType" to "MESH_BRIDGE",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.set(
                    txRef,
                    mapOf(
                        "packetHash" to computedHash,
                        "senderUid" to sender.ownerUid,
                        "receiverUid" to receiver.ownerUid,
                        "senderVpa" to sender.vpa,
                        "receiverVpa" to receiver.vpa,
                        "amount" to amt,
                        "currency" to "INR",
                        "status" to "SETTLED",
                        "settlementType" to "MESH_BRIDGE",
                        "bridgeUid" to bridgeUid,
                        "bridgeLabel" to cleanBridgeLabel,
                        "hopCount" to packet.hopCount.coerceIn(0, 64),
                        "participantUids" to participants,
                        "signedAt" to payload.signedAt,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.update(
                    senderRef,
                    mapOf(
                        "balance" to newSenderBal,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.update(
                    receiverRef,
                    mapOf(
                        "balance" to newReceiverBal,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.set(
                    ledgerEntriesCol().document("${txId}_debit"),
                    mapOf(
                        "ownerUid" to sender.ownerUid,
                        "transactionId" to txId,
                        "accountVpa" to sender.vpa,
                        "direction" to "DEBIT",
                        "amount" to amt,
                        "balanceAfter" to newSenderBal,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                transaction.set(
                    ledgerEntriesCol().document("${txId}_credit"),
                    mapOf(
                        "ownerUid" to receiver.ownerUid,
                        "transactionId" to txId,
                        "accountVpa" to receiver.vpa,
                        "direction" to "CREDIT",
                        "amount" to amt,
                        "balanceAfter" to newReceiverBal,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                txId
            }.await()

            if (settledTxId == null) {
                recordBridgeUpload(bridgeUid, computedHash, cleanBridgeLabel, packet.hopCount, "DUPLICATE_DROPPED", "Already settled")
                BridgeIngestResult(
                    packetId = packet.packetId,
                    packetHash = computedHash,
                    result = "DUPLICATE_DROPPED",
                    duplicate = true,
                    message = "Duplicate packet dropped; already settled on cloud ledger"
                )
            } else {
                recordBridgeUpload(bridgeUid, computedHash, cleanBridgeLabel, packet.hopCount, "SETTLED", null)
                BridgeIngestResult(
                    packetId = packet.packetId,
                    packetHash = computedHash,
                    result = "SETTLED",
                    duplicate = false,
                    message = "Settled INR ${"%.2f".format(payload.amount)} ($senderVpa → $receiverVpa) via cloud bridge",
                    transactionId = settledTxId,
                    settledAt = Instant.ofEpochMilli(now).toString()
                )
            }
        } catch (e: Exception) {
            val reason = e.message ?: "Bridge settlement failed"
            val resultCode = if (
                reason.contains("insufficient", ignoreCase = true) ||
                reason.contains("not found", ignoreCase = true) ||
                reason.contains("same VPA", ignoreCase = true) ||
                reason.contains("frozen", ignoreCase = true)
            ) "REJECTED" else "INVALID"

            runCatching {
                recordBridgeUpload(bridgeUid, computedHash, cleanBridgeLabel, packet.hopCount, resultCode, reason.take(255))
            }
            if (e is FirebaseFirestoreException) {
                throw handleFirestoreError(tag, FirestoreOperationType.TRANSACTION, "transactions/$txId", bridgeUid, e)
            }
            BridgeIngestResult(
                packetId = packet.packetId,
                packetHash = computedHash,
                result = resultCode,
                duplicate = false,
                message = reason
            )
        }
    }

    private suspend fun recordBridgeUpload(
        bridgeUid: String,
        packetHash: String,
        bridgeNodeLabel: String,
        hopCount: Int,
        result: String,
        errorReason: String?
    ) {
        val uploadId = UUID.randomUUID().toString()
        val data = buildMap<String, Any?> {
            put("bridgeUid", bridgeUid)
            put("packetHash", packetHash.take(128))
            put("bridgeNodeLabel", bridgeNodeLabel.take(64))
            put("hopCount", hopCount.coerceIn(0, 64))
            put("result", result)
            put("errorReason", errorReason?.take(256))
            put("createdAt", FieldValue.serverTimestamp())
        }.filterValues { it != null }.mapValues { it.value!! }

        runCatching {
            bridgeUploadsCol().document(uploadId).set(data).await()
        }
    }

    private fun round2(v: Double): Double =
        BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).toDouble()
}
