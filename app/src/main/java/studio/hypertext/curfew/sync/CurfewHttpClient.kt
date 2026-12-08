package studio.hypertext.curfew.sync

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.net.URI
import java.util.concurrent.TimeUnit

/** Bounded HTTP status and UTF-8 response body returned by [CurfewHttpClient]. */
internal data class BoundedHttpResponse(
    val statusCode: Int,
    val body: String,
)

/**
 * Shared non-redirecting HTTP/2 + TLS connection pool for Curfew account, recovery, OAuth, and
 * sync requests. Disabling redirects enforces the first-party security boundary on every call.
 */
internal object CurfewHttpClient {
    const val TIMEOUT_SECONDS = 5L
    const val DEFAULT_MAX_BYTES = 32 * 1024
    val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded; charset=UTF-8".toMediaType()
    val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    /** Single shared client reusing TLS sessions and sockets across sync, OAuth, and WebSockets. */
    val shared: OkHttpClient =
        OkHttpClient
            .Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()

    /** Executes [request] synchronously on the caller's IO thread and caps the response at [maxBytes]. */
    fun execute(
        request: Request,
        maxBytes: Int = DEFAULT_MAX_BYTES,
        client: OkHttpClient = shared,
    ): BoundedHttpResponse =
        client.newCall(request).execute().use { response ->
            BoundedHttpResponse(
                statusCode = response.code,
                body = readBoundedBody(response, maxBytes),
            )
        }

    /** Sends an `application/x-www-form-urlencoded` POST without following redirects. */
    fun postForm(
        endpoint: URI,
        encodedBody: String,
        maxBytes: Int = DEFAULT_MAX_BYTES,
        client: OkHttpClient = shared,
    ): BoundedHttpResponse {
        val request =
            Request
                .Builder()
                .url(endpoint.toASCIIString())
                .post(encodedBody.toRequestBody(FORM_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()
        return execute(request, maxBytes, client)
    }

    private fun readBoundedBody(
        response: Response,
        maxBytes: Int,
    ): String {
        val source = response.body.source()
        source.request(maxBytes.toLong() + 1L)
        val buffer = source.buffer
        val byteCount = buffer.size.toInt()
        require(byteCount <= maxBytes) { "HTTP response exceeded $maxBytes bytes" }
        return buffer.readUtf8()
    }
}
