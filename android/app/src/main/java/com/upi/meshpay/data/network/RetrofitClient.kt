package com.upi.meshpay.data.network

import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object BackendUrl {
    /** "192.168.1.5:8080" -> "http://192.168.1.5:8080/"; always ends with "/". */
    fun normalize(raw: String): String {
        var u = raw.trim()
        if (u.isEmpty()) u = "http://10.0.2.2:8080"
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        return if (u.endsWith("/")) u else "$u/"
    }
}

/**
 * Pure JVM. The base URL and JWT are read per request, so changing the backend URL or signing in/out
 * needs no client rebuild. A 401 on an api/me call calls [onUnauthorized] (ends the session).
 */
class RetrofitClient(
    private val baseUrlProvider: () -> String,
    private val tokenProvider: () -> String,
    private val onUnauthorized: () -> Unit,
    debugLogging: Boolean = false
) {
    private val rewrite = Interceptor { chain ->
        val req = chain.request()
        val target = BackendUrl.normalize(baseUrlProvider()).toHttpUrlOrNull()
        val url = if (target != null) req.url.newBuilder().scheme(target.scheme).host(target.host).port(target.port).build() else req.url
        chain.proceed(req.newBuilder().url(url).build())
    }

    private val auth = Interceptor { chain ->
        val req = chain.request()
        val isMe = req.url.encodedPath.contains("/api/me/")
        val token = tokenProvider()
        val out = if (isMe && token.isNotBlank()) req.newBuilder().header("Authorization", "Bearer $token").build() else req
        val res: Response = chain.proceed(out)
        if (isMe && res.code == 401) onUnauthorized()
        res
    }

    private val ok = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor(rewrite).addInterceptor(auth)
        .apply {
            if (debugLogging) addInterceptor(HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Authorization"); redactHeader("X-Bridge-Key")
            })
        }.build()

    val api: ApiService = Retrofit.Builder()
        .baseUrl("http://localhost/")
        .client(ok)
        .addConverterFactory(Json { ignoreUnknownKeys = true; explicitNulls = false }.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(ApiService::class.java)
}
