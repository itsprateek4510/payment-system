package com.upi.meshpay.data.cloud

/** Result of uploading one mesh packet to the backend bridge-ingest endpoint. */
data class BridgeIngestResult(
    val packetId: String,
    val packetHash: String,
    val result: String, // SETTLED, DUPLICATE_DROPPED, INVALID, REJECTED
    val duplicate: Boolean,
    val message: String,
    val transactionId: String? = null,
    val settledAt: String? = null
)
