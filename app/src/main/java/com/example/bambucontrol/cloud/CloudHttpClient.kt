package com.example.bambucontrol.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Jednotná HTTP odpoveď pre balíky bambulab a tapo.
 */
data class CloudHttpResponse(
    val statusCode: Int,
    val body: String,
    val isSuccessful: Boolean
)

/**
 * Zdieľaný HTTPS klient zapuzdrený v balíku cloud.
 * Zvyšok aplikácie nepracuje priamo s OkHttp.
 */
class CloudHttpClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val binaryMediaType = "application/octet-stream".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Vykoná HTTPS GET požiadavku na IO vlákne. */
    suspend fun get(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): CloudHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (key, value) -> builder.addHeader(key, value) }
        execute(builder.build())
    }

    /** Vykoná HTTPS POST požiadavku s JSON telom. */
    suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap()
    ): CloudHttpResponse = withContext(Dispatchers.IO) {
        val body = jsonBody.toRequestBody(jsonMediaType)
        val builder = Request.Builder().url(url).post(body)
        headers.forEach { (key, value) -> builder.addHeader(key, value) }
        execute(builder.build())
    }

    /** Nahrá binárne dáta (napr. .gcode.3mf súbor) na cloudové úložisko. */
    suspend fun putBytes(
        url: String,
        data: ByteArray,
        headers: Map<String, String> = emptyMap()
    ): CloudHttpResponse = withContext(Dispatchers.IO) {
        val body = data.toRequestBody(binaryMediaType)
        val builder = Request.Builder().url(url).put(body)
        headers.forEach { (key, value) -> builder.addHeader(key, value) }
        execute(builder.build())
    }

    private fun execute(request: Request): CloudHttpResponse {
        return try {
            client.newCall(request).execute().use { response ->
                CloudHttpResponse(
                    statusCode = response.code,
                    body = response.body?.string().orEmpty(),
                    isSuccessful = response.isSuccessful
                )
            }
        } catch (e: IOException) {
            CloudHttpResponse(
                statusCode = -1,
                body = e.localizedMessage ?: "Sieťová chyba pri komunikácii so serverom.",
                isSuccessful = false
            )
        }
    }
}
