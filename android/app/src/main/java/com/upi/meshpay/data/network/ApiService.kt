package com.upi.meshpay.data.network

import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/** Retrofit surface of the MeshPay Spring Boot backend. Calls under api/me get the JWT from RetrofitClient. */
interface ApiService {
    @POST("api/public/auth/google") suspend fun googleAuth(@Body body: GoogleAuthRequest): AuthResponse
    @GET("api/public/server-key") suspend fun serverKey(): ServerKeyResponse

    @POST("api/public/bridge/ingest")
    suspend fun bridgeIngest(
        @Body body: BridgeIngestRequestDto,
        @Header("X-Bridge-Node-Id") bridgeNodeId: String,
        @Header("X-Hop-Count") hopCount: Int,
        @Header("X-Bridge-Key") bridgeKey: String? = null
    ): BridgeIngestResponseDto

    @GET("api/me/balance") suspend fun myBalance(): AccountDto
    @GET("api/me/transactions") suspend fun myTransactions(): List<TransactionDto>
    @GET("api/me/ledger") suspend fun myLedger(): List<LedgerDto>
    @POST("api/me/payments/qr") suspend fun createMyQr(@Body body: MyQrRequest): QrDto
    @GET("api/public/payments/{id}") suspend fun getPayment(@Path("id") paymentId: String): PaymentStatusDto
    @POST("api/me/payments/confirm") suspend fun confirmMyPayment(@Body body: MyConfirmRequest): PaymentStatusDto
}
