package com.upi.meshpay.data.cloud

import android.util.Log
import com.upi.meshpay.data.SettingsStore
import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.BridgeUploadEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.MeshPacketEntity
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity
import com.upi.meshpay.data.network.ApiException
import com.upi.meshpay.data.network.ApiService
import com.upi.meshpay.data.network.BackendUrl
import com.upi.meshpay.data.network.BridgeIngestRequestDto
import com.upi.meshpay.data.network.MyConfirmRequest
import com.upi.meshpay.data.network.MyQrRequest
import com.upi.meshpay.data.network.apiCall
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * REST replacement for the old Firestore repository, same public method surface. Firestore listeners
 * become polling every POLL_MS plus an immediate refresh after any write.
 */
class RestLedgerRepository(private val settings: SettingsStore, private val api: ApiService) {
    private val tag = "RestLedgerRepo"
    private val refreshNow = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    // The backend has no "list my payment requests" endpoint, so requests created on this device are kept in memory.
    private val knownRequests = MutableStateFlow<Map<String, PaymentRequestEntity>>(emptyMap())
    // Bridge upload log is local to this device (ingest is public, not tied to a user).
    private val bridgeLog = MutableStateFlow<List<BridgeUploadEntity>>(emptyList())

    private fun <T> poll(fetch: suspend () -> T): Flow<T> = flow {
        while (true) {
            try {
                emit(fetch())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(tag, "poll failed: ${e.message}")
            }
            withTimeoutOrNull(POLL_MS) { refreshNow.first() }
        }
    }

    fun observeMyAccounts(uid: String): Flow<List<AccountEntity>> = poll { listOf(apiCall { api.myBalance() }.toEntity()) }

    fun observeMyPaymentRequests(uid: String): Flow<List<PaymentRequestEntity>> = poll {
        for (req in knownRequests.value.values.filter { it.status == "PENDING" }) {
            val fresh = runCatching { apiCall { api.getPayment(req.paymentId) } }.getOrNull() ?: continue
            knownRequests.update { it + (req.paymentId to fresh.toEntity(req.qrPayload)) }
        }
        knownRequests.value.values.sortedByDescending { it.createdAt }.take(25)
    }

    fun observeMyTransactions(uid: String): Flow<List<TransactionEntity>> =
        poll { apiCall { api.myTransactions() }.map { it.toEntity() }.sortedByDescending { it.settledAt ?: it.createdAt } }

    fun observeMyLedgerEntries(uid: String): Flow<List<LedgerEntryEntity>> =
        poll { apiCall { api.myLedger() }.map { it.toEntity() }.sortedByDescending { it.createdAt }.take(100) }

    fun observeMyBridgeUploads(uid: String): Flow<List<BridgeUploadEntity>> = poll { bridgeLog.value }

    suspend fun bootstrapUserAndNetwork(user: SessionUser): AccountEntity {
        ensureNetworkKeys(user.uid)
        val account = apiCall { api.myBalance() }.toEntity()
        settings.ownerVpa = account.vpa
        return account
    }

    /** Caches the server's RSA public key. The private key stays on the server; returns (public, ""). */
    suspend fun ensureNetworkKeys(uid: String): Pair<String, String> {
        val key = apiCall { api.serverKey() }.publicKey
        require(key.isNotBlank()) { "Server returned an empty public key" }
        settings.cacheNetworkKeys(key, "")
        return key to ""
    }

    suspend fun createVpaWallet(uid: String, vpa: String, holderName: String, initialBalance: Double): AccountEntity =
        throw UnsupportedOperationException("A wallet is created automatically on Google sign-in (one wallet per account).")

    suspend fun createPaymentQr(uid: String, receiverVpa: String, amount: Double, note: String?): PaymentRequestEntity {
        val rounded = BigDecimal.valueOf(amount).setScale(2, RoundingMode.HALF_UP).toDouble()
        require(rounded > 0.0) { "Amount must be greater than INR 0" }
        require(receiverVpa.trim().equals(settings.snapshot.value.sessionVpa, ignoreCase = true)) {
            "You can only create Receive QRs for your own VPA"
        }
        val entity = apiCall { api.createMyQr(MyQrRequest(rounded, note?.trim()?.takeIf { it.isNotEmpty() }?.take(140))) }.toEntity()
        knownRequests.update { it + (entity.paymentId to entity) }
        refreshNow.tryEmit(Unit)
        return entity
    }

    suspend fun getPaymentRequest(paymentId: String): PaymentRequestEntity? {
        val id = paymentId.trim()
        if (id.isBlank()) return null
        return try {
            apiCall { api.getPayment(id) }.toEntity("${BackendUrl.normalize(settings.backendBaseUrl)}#/pay/$id")
        } catch (e: ApiException) {
            if (e.httpCode == 404 || e.httpCode == 400) null else throw e
        }
    }

    suspend fun confirmQrPayment(uid: String, paymentId: String, senderVpa: String, bridgeLabel: String): PaymentRequestEntity {
        require(senderVpa.trim().equals(settings.snapshot.value.sessionVpa, ignoreCase = true)) { "You can only pay from your own VPA" }
        val current = getPaymentRequest(paymentId) ?: throw IllegalArgumentException("Payment request not found: $paymentId")
        if (current.status == "SETTLED") return current
        val res = apiCall { api.confirmMyPayment(MyConfirmRequest(paymentId.trim(), current.amount, UUID.randomUUID().toString())) }
        refreshNow.tryEmit(Unit)
        return res.toEntity(current.qrPayload)
    }

    /** Offline mesh bridge: POST /api/public/bridge/ingest with X-Bridge-Node-Id, X-Hop-Count, optional X-Bridge-Key. */
    suspend fun settleMeshPacketInCloud(bridgeUid: String, packet: MeshPacketEntity, bridgeNodeLabel: String): BridgeIngestResult {
        val label = bridgeNodeLabel.trim().take(64).ifBlank { "bridge-node" }
        val hops = packet.hopCount.coerceIn(0, 64)
        val res = apiCall {
            api.bridgeIngest(
                BridgeIngestRequestDto(packet.packetId, 0, packet.createdAt, packet.ciphertext, label, hops),
                bridgeNodeId = label, hopCount = hops, bridgeKey = settings.snapshot.value.bridgeKey.ifBlank { null }
            )
        }
        val result = BridgeIngestResult(
            res.packetId ?: packet.packetId, res.packetHash ?: packet.packetHash, res.result,
            res.duplicate, res.message ?: res.result, res.transactionId, res.settledAt
        )
        val failed = result.result == "INVALID" || result.result == "REJECTED"
        bridgeLog.update {
            (listOf(
                BridgeUploadEntity(UUID.randomUUID().toString(), result.packetHash, label, hops, System.currentTimeMillis(),
                    result.result, if (failed) result.message.take(255) else null)
            ) + it).take(60)
        }
        refreshNow.tryEmit(Unit)
        return result
    }

    companion object { const val POLL_MS = 4_000L }
}
