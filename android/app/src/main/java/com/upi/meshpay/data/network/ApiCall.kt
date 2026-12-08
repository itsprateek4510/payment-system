package com.upi.meshpay.data.network

import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException

class ApiException(message: String, val httpCode: Int) : Exception(message)

private val errJson = Json { ignoreUnknownKeys = true }

/** Runs a Retrofit call and turns failures into readable exceptions. */
suspend fun <T> apiCall(block: suspend () -> T): T = try {
    block()
} catch (e: HttpException) {
    val body = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
    val msg = body?.let { runCatching { errJson.decodeFromString<ErrorDto>(it).message }.getOrNull() }
    throw ApiException(msg ?: "Server error ${e.code()}", e.code())
} catch (e: IOException) {
    throw ApiException("Cannot reach backend: ${e.message ?: "network error"}", 0)
}
