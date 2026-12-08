package com.upi.meshpay.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(
    tableName = "accounts",
    indices = [Index(value = ["vpa"], unique = true)]
)
data class AccountEntity(
    @PrimaryKey val id: String,
    val vpa: String,
    val holderName: String,
    val balance: Double,
    val currency: String = "INR",
    val status: String = "ACTIVE",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "payment_requests")
data class PaymentRequestEntity(
    @PrimaryKey val paymentId: String,
    val receiverVpa: String,
    val receiverName: String,
    val amount: Double,
    val currency: String = "INR",
    val note: String? = null,
    val status: String = "PENDING", // PENDING, SETTLED, EXPIRED, CANCELLED
    val qrPayload: String,
    val settledTransactionId: String? = null,
    val createdAt: Long,
    val expiresAt: Long,
    val settledAt: Long? = null
)

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["packetHash"], unique = true)]
)
data class TransactionEntity(
    @PrimaryKey val id: String,
    val packetHash: String,
    val senderVpa: String,
    val receiverVpa: String,
    val amount: Double,
    val currency: String = "INR",
    val status: String, // SETTLED, REJECTED, FAILED
    val signedAt: Long,
    val settledAt: Long?,
    val failureReason: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "ledger_entries",
    indices = [Index(value = ["transactionId"]), Index(value = ["accountVpa"])]
)
data class LedgerEntryEntity(
    @PrimaryKey val id: String,
    val transactionId: String,
    val accountVpa: String,
    val direction: String, // DEBIT, CREDIT
    val amount: Double,
    val balanceAfter: Double,
    val createdAt: Long
)

@Entity(tableName = "idempotency_keys")
data class IdempotencyKeyEntity(
    @PrimaryKey val keyHash: String,
    val owner: String,
    val state: String, // CLAIMED, SETTLED, FAILED
    val createdAt: Long,
    val expiresAt: Long
)

@Entity(tableName = "mesh_packets")
data class MeshPacketEntity(
    @PrimaryKey val packetHash: String,
    val packetId: String,
    val ciphertext: String,
    val senderVpa: String,
    val receiverVpa: String,
    val amount: Double,
    val createdAt: Long,
    val hopCount: Int,
    val hopsJson: String,
    val status: String, // PENDING, UPLOADING, SETTLED, DUPLICATE_DROPPED, INVALID, REJECTED, ERROR
    val lastMessage: String? = null,
    val txId: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun hops(): List<String> = runCatching {
        Json.decodeFromString<List<String>>(hopsJson)
    }.getOrDefault(emptyList())

    companion object {
        fun encodeHops(hops: List<String>): String = Json.encodeToString(hops)
    }
}

@Entity(
    tableName = "bridge_uploads",
    indices = [Index(value = ["packetHash"])]
)
data class BridgeUploadEntity(
    @PrimaryKey val id: String,
    val packetHash: String,
    val bridgeNodeLabel: String,
    val hopCount: Int?,
    val receivedAt: Long,
    val result: String, // SETTLED, DUPLICATE_DROPPED, INVALID, REJECTED
    val errorReason: String? = null
)

@Serializable
data class WirePacket(
    val packetId: String,
    val ciphertext: String,
    val packetHash: String,
    val senderVpa: String,
    val receiverVpa: String,
    val amount: Double,
    val createdAt: Long,
    val hopCount: Int = 0,
    val hops: List<String> = emptyList(),
    val status: String = "PENDING"
)
