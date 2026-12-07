package com.upi.meshpay.data.cloud

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.BridgeUploadEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity

data class BridgeIngestResult(
    val packetId: String,
    val packetHash: String,
    val result: String, // SETTLED, DUPLICATE_DROPPED, INVALID, REJECTED
    val duplicate: Boolean,
    val message: String,
    val transactionId: String? = null,
    val settledAt: String? = null
)

enum class FirestoreOperationType {
    CREATE, UPDATE, DELETE, GET, LIST, WRITE, TRANSACTION
}

fun handleFirestoreError(
    tag: String,
    operationType: FirestoreOperationType,
    path: String,
    uid: String?,
    e: Throwable
): Exception {
    val code = (e as? FirebaseFirestoreException)?.code
    Log.e(
        tag,
        "Firestore failure op=$operationType path=$path uid=${uid ?: "anon"} code=$code msg=${e.message}",
        e
    )
    return when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            SecurityException("Permission denied ($path). Check your account or payment permissions.", e)
        FirebaseFirestoreException.Code.UNAVAILABLE ->
            IllegalStateException("Network unavailable — save offline via Mesh Relay and bridge later.", e)
        FirebaseFirestoreException.Code.ABORTED ->
            IllegalStateException("Concurrent transaction conflict. Please retry.", e)
        else -> (e as? Exception) ?: RuntimeException(e.message ?: "Cloud operation failed", e)
    }
}

fun vpaToDocId(vpa: String): String =
    vpa.trim().lowercase()
        .replace("@", "_at_")
        .replace(".", "_dot_")
        .replace(Regex("[^a-zA-Z0-9_-]"), "_")
        .take(120)

data class CloudAccount(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val vpa: String = "",
    val holderName: String = "",
    val balance: Double = 0.0,
    val currency: String = "INR",
    val status: String = "ACTIVE",
    val lastTxId: String? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toEntity(): AccountEntity = AccountEntity(
        id = id,
        vpa = vpa,
        holderName = holderName,
        balance = balance,
        currency = currency,
        status = status,
        updatedAt = updatedAt?.toDate()?.time ?: System.currentTimeMillis()
    )

    fun toCreateMap(): Map<String, Any> = buildMap {
        put("ownerUid", ownerUid)
        put("vpa", vpa)
        put("holderName", holderName)
        put("balance", balance)
        put("currency", currency)
        put("status", status)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }
}

data class CloudPaymentRequest(
    @DocumentId val paymentId: String = "",
    val receiverUid: String = "",
    val receiverAccountId: String = "",
    val receiverVpa: String = "",
    val receiverName: String = "",
    val amount: Double = 0.0,
    val currency: String = "INR",
    val note: String? = null,
    val status: String = "PENDING",
    val qrPayload: String = "",
    val participantUids: List<String> = emptyList(),
    val senderUid: String? = null,
    val senderVpa: String? = null,
    val settledTransactionId: String? = null,
    val createdAt: Timestamp? = null,
    val expiresAt: Long = 0L,
    val settledAt: Timestamp? = null
) {
    fun toEntity(): PaymentRequestEntity = PaymentRequestEntity(
        paymentId = paymentId,
        receiverVpa = receiverVpa,
        receiverName = receiverName,
        amount = amount,
        currency = currency,
        note = note,
        status = status,
        qrPayload = qrPayload,
        settledTransactionId = settledTransactionId,
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        expiresAt = expiresAt,
        settledAt = settledAt?.toDate()?.time
    )

    fun toCreateMap(): Map<String, Any> = buildMap<String, Any?> {
        put("receiverUid", receiverUid)
        put("receiverAccountId", receiverAccountId)
        put("receiverVpa", receiverVpa)
        put("receiverName", receiverName)
        put("amount", amount)
        put("currency", currency)
        put("note", note?.trim()?.takeIf { it.isNotEmpty() }?.take(140))
        put("status", status)
        put("qrPayload", qrPayload)
        put("participantUids", participantUids)
        put("createdAt", FieldValue.serverTimestamp())
        put("expiresAt", expiresAt)
    }.filterValues { it != null }.mapValues { it.value!! }
}

data class CloudTransaction(
    @DocumentId val id: String = "",
    val packetHash: String = "",
    val senderUid: String = "",
    val receiverUid: String = "",
    val senderVpa: String = "",
    val receiverVpa: String = "",
    val amount: Double = 0.0,
    val currency: String = "INR",
    val status: String = "SETTLED",
    val settlementType: String = "DIRECT_QR",
    val bridgeUid: String = "",
    val bridgeLabel: String = "",
    val hopCount: Int = 0,
    val participantUids: List<String> = emptyList(),
    val signedAt: Long = 0L,
    val createdAt: Timestamp? = null
) {
    fun toEntity(): TransactionEntity = TransactionEntity(
        id = id,
        packetHash = packetHash,
        senderVpa = senderVpa,
        receiverVpa = receiverVpa,
        amount = amount,
        currency = currency,
        status = status,
        signedAt = signedAt,
        settledAt = createdAt?.toDate()?.time ?: signedAt,
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

data class CloudLedgerEntry(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val transactionId: String = "",
    val accountVpa: String = "",
    val direction: String = "DEBIT",
    val amount: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val createdAt: Timestamp? = null
) {
    fun toEntity(): LedgerEntryEntity = LedgerEntryEntity(
        id = id,
        transactionId = transactionId,
        accountVpa = accountVpa,
        direction = direction,
        amount = amount,
        balanceAfter = balanceAfter,
        createdAt = createdAt?.toDate()?.time ?: System.currentTimeMillis()
    )
}

data class CloudBridgeUpload(
    @DocumentId val id: String = "",
    val bridgeUid: String = "",
    val packetHash: String = "",
    val bridgeNodeLabel: String = "",
    val hopCount: Int = 0,
    val result: String = "SETTLED",
    val errorReason: String? = null,
    val createdAt: Timestamp? = null
) {
    fun toEntity(): BridgeUploadEntity = BridgeUploadEntity(
        id = id,
        packetHash = packetHash,
        bridgeNodeLabel = bridgeNodeLabel,
        hopCount = hopCount,
        receivedAt = createdAt?.toDate()?.time ?: System.currentTimeMillis(),
        result = result,
        errorReason = errorReason
    )
}
