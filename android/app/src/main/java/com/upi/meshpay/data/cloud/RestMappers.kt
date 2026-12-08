package com.upi.meshpay.data.cloud

import com.upi.meshpay.data.db.AccountEntity
import com.upi.meshpay.data.db.LedgerEntryEntity
import com.upi.meshpay.data.db.PaymentRequestEntity
import com.upi.meshpay.data.db.TransactionEntity
import com.upi.meshpay.data.network.AccountDto
import com.upi.meshpay.data.network.LedgerDto
import com.upi.meshpay.data.network.PaymentStatusDto
import com.upi.meshpay.data.network.QrDto
import com.upi.meshpay.data.network.TransactionDto
import java.time.Instant

fun isoToMillis(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

fun AccountDto.toEntity() = AccountEntity(id = id, vpa = vpa, holderName = holderName, balance = balance, currency = currency, status = status)

fun TransactionDto.toEntity(): TransactionEntity {
    val signed = isoToMillis(signedAt) ?: 0L
    val settled = isoToMillis(settledAt)
    return TransactionEntity(
        id = id, packetHash = packetHash.orEmpty(), senderVpa = senderVpa.orEmpty(), receiverVpa = receiverVpa.orEmpty(),
        amount = amount, currency = currency, status = status ?: "SETTLED", signedAt = signed,
        settledAt = settled, failureReason = failureReason, createdAt = settled ?: signed
    )
}

fun LedgerDto.toEntity() = LedgerEntryEntity(
    id = id, transactionId = transactionId, accountVpa = accountVpa, direction = direction,
    amount = amount, balanceAfter = balanceAfter ?: 0.0, createdAt = isoToMillis(createdAt) ?: 0L
)

fun QrDto.toEntity() = PaymentRequestEntity(
    paymentId = paymentId, receiverVpa = receiverVpa, receiverName = receiverName.orEmpty(), amount = amount,
    currency = currency, note = note, status = "PENDING", qrPayload = qrPayload,
    createdAt = System.currentTimeMillis(), expiresAt = isoToMillis(expiresAt) ?: (System.currentTimeMillis() + 15 * 60 * 1000L)
)

/** The backend reports the request state in requestStatus (PENDING/SETTLED/EXPIRED/CANCELLED). */
fun PaymentStatusDto.toEntity(qrPayload: String) = PaymentRequestEntity(
    paymentId = paymentId, receiverVpa = receiverVpa.orEmpty(), receiverName = receiverName.orEmpty(), amount = amount,
    currency = currency, note = note, status = requestStatus ?: "PENDING", qrPayload = qrPayload,
    createdAt = isoToMillis(createdAt) ?: System.currentTimeMillis(), expiresAt = isoToMillis(expiresAt) ?: 0L,
    settledAt = isoToMillis(settledAt)
)
