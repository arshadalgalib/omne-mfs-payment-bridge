package com.omneverse.mfspaymentbridge.data.api

import com.omneverse.mfspaymentbridge.data.security.HmacSigner
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import okio.Buffer
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.util.UUID

/** Retrofit service for /wp-json/omne-mfs/v1/ */
interface OmneApiService {
    @POST("device/pair")
    suspend fun pair(@Body req: PairRequest): PairResponse

    @POST("device/heartbeat")
    suspend fun heartbeat(@Body req: HeartbeatRequest): DeviceConfigResponse

    @POST("transactions")
    suspend fun submitTransaction(@Body tx: TransactionSubmission): TransactionResponse

    @GET("device/config")
    suspend fun config(): DeviceConfigResponse

    @POST("device/revoke")
    suspend fun revoke(@Body req: Map<String, String>): Map<String, Any>
}

/**
 * OkHttp interceptor that HMAC-signs every authenticated request.
 * Pairing is the only unsigned call (no device secret exists yet).
 * The interceptor reads the request body to hash it — bodies here are
 * small JSON payloads, so buffering is safe.
 */
class HmacAuthInterceptor(
    private val deviceIdProvider: () -> String?,
    private val secretProvider: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val deviceId = deviceIdProvider() ?: return chain.proceed(original)
        val secret = secretProvider() ?: return chain.proceed(original)
        val path = original.url.encodedPath // includes /wp-json/omne-mfs/v1/…
        val bodyString = original.body?.let { body ->
            val buffer = Buffer()
            body.writeTo(buffer)
            buffer.readUtf8()
        } ?: ""
        val timestamp = System.currentTimeMillis() / 1000L
        val nonce = UUID.randomUUID().toString()
        val canonical = HmacSigner.canonicalString(timestamp, nonce, original.method, path, bodyString)
        val signature = HmacSigner.sign(secret, canonical)
        val signed = original.newBuilder()
            .header("X-Omne-Device-Id", deviceId)
            .header("X-Omne-Timestamp", timestamp.toString())
            .header("X-Omne-Nonce", nonce)
            .header("X-Omne-Signature", signature)
            .build()
        return chain.proceed(signed)
    }
}

object ApiClient {
    /** siteUrl e.g. "https://shop.example.com" — trailing slash is tolerated. */
    fun create(siteUrl: String, deviceId: () -> String?, secret: () -> String?): OmneApiService {
        val base = siteUrl.trimEnd('/') + "/wp-json/omne-mfs/v1/"
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC // never BODY: bodies contain txn data
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(HmacAuthInterceptor(deviceId, secret))
            .addInterceptor(logging)
            .build()
        return Retrofit.Builder()
            .baseUrl(base)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OmneApiService::class.java)
    }
}
