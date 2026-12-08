package com.upi.meshpay.data.network

import kotlinx.serialization.Serializable

// Wire models for the Spring Boot backend (com.upi.payment). Field names match the backend DTOs.
@Serializable data class GoogleAuthRequest(val idToken: String)

@Serializable
data class AuthResponse(
    val token: String, val vpa: String, val holderName: String,
    val email: String? = null, val balance: Double = 0.0, val currency: String = "INR"
)

@Serializable
data class ServerKeyResponse(val publicKey: String, val algorithm: String? = null, val hybridScheme: String? = null)

@Serializable
data class AccountDto(
    val id: String, val vpa: String, val holderName: String, val balance: Double,
    val currency: String = "INR", val status: String = "ACTIVE"
)

@Serializable
data class TransactionDto(
    val id: String, val packetHash: String? = null, val senderVpa: String? = null, val receiverVpa: String? = null,
    val amount: Double, val currency: String = "INR", val status: String? = null,
    val signedAt: String? = null, val settledAt: String? = null, val failureReason: String? = null
)

@Serializable
data class LedgerDto(
    val id: String, val transactionId: String, val accountVpa: String, val direction: String,
    val amount: Double, val balanceAfter: Double? = null, val createdAt: String? = null
)

@Serializable data class MyQrRequest(val amount: Double, val note: String? = null)

@Serializable
data class QrDto(
    val paymentId: String, val receiverVpa: String, val receiverName: String? = null, val amount: Double,
    val currency: String = "INR", val note: String? = null, val qrPayload: String, val expiresAt: String? = null
)

@Serializable
data class PaymentStatusDto(
    val paymentId: String, val packetHash: String? = null, val senderVpa: String? = null, val receiverVpa: String? = null,
    val amount: Double, val currency: String = "INR", val status: String? = null, val message: String? = null,
    val settledAt: String? = null, val requestStatus: String? = null, val receiverName: String? = null,
    val note: String? = null, val expiresAt: String? = null, val createdAt: String? = null
)

@Serializable data class MyConfirmRequest(val paymentId: String, val amount: Double, val clientNonce: String)

@Serializable
data class BridgeIngestRequestDto(
    val packetId: String, val ttl: Int, val createdAt: Long, val ciphertext: String,
    val bridgeNodeLabel: String? = null, val hopCount: Int? = null
)

@Serializable
data class BridgeIngestResponseDto(
    val packetId: String? = null, val packetHash: String? = null, val result: String,
    val duplicate: Boolean = false, val message: String? = null,
    val transactionId: String? = null, val settledAt: String? = null
)

@Serializable data class ErrorDto(val status: Int? = null, val error: String? = null, val message: String? = null)
