package studio.hypertext.curfew.sync

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit

/**
 * Shared non-redirecting Kotlin-native Ktor [HttpClient] factory and response helpers for Curfew
 * account, recovery, OIDC, callback, and wake sync networking. Disabling redirects enforces the
 * first-party security boundary on every request.
 */
internal object CurfewHttpClient {
    /** Default socket/connect/read timeout enforced on first-party network calls. */
    const val TIMEOUT_SECONDS = 5L

    /** Timeout in milliseconds matching [TIMEOUT_SECONDS] for Ktor [HttpTimeout]. */
    const val TIMEOUT_MILLIS = TIMEOUT_SECONDS * 1_000L

    /** Maximum total request duration allowed for short JSON and form RPC calls. */
    const val REQUEST_TIMEOUT_MILLIS = 10_000L

    /** Hard ceiling in bytes on bounded HTTP and WebSocket text payloads. */
    const val DEFAULT_MAX_BYTES = 32 * 1024

    /** Lenient JSON codec aligned with OIDC/Ktor responses (`ignoreUnknownKeys = true`). */
    val json: Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    /** Process-wide Ktor client backed by an OkHttp connection pool with redirects disabled. */
    val shared: HttpClient by lazy {
        HttpClient(OkHttp) {
            expectSuccess = false
            followRedirects = false
            engine {
                config {
                    followRedirects(false)
                    followSslRedirects(false)
                    connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                }
            }
            install(HttpTimeout) {
                connectTimeoutMillis = TIMEOUT_MILLIS
                socketTimeoutMillis = TIMEOUT_MILLIS
                requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
            }
            install(ContentNegotiation) {
                json(json)
            }
            install(WebSockets) {
                maxFrameSize = DEFAULT_MAX_BYTES.toLong()
            }
        }
    }

    /** Builds a configured Ktor client around a caller-supplied [engine] such as `MockEngine`. */
    fun create(engine: HttpClientEngine): HttpClient =
        HttpClient(engine) {
            expectSuccess = false
            followRedirects = false
            install(HttpTimeout) {
                connectTimeoutMillis = TIMEOUT_MILLIS
                socketTimeoutMillis = TIMEOUT_MILLIS
                requestTimeoutMillis = REQUEST_TIMEOUT_MILLIS
            }
            install(ContentNegotiation) {
                json(json)
            }
            install(WebSockets) {
                maxFrameSize = DEFAULT_MAX_BYTES.toLong()
            }
        }
}

/**
 * Reads an HTTP response body up to [maxBytes] UTF-8 bytes, failing fast when an endpoint exceeds
 * the bounded response budget.
 */
internal suspend fun HttpResponse.readBoundedBody(
    maxBytes: Int = CurfewHttpClient.DEFAULT_MAX_BYTES,
): String {
    val packet = bodyAsChannel().readBuffer(maxBytes.toLong() + 1L)
    val bytes = packet.readByteArray()
    require(bytes.size <= maxBytes) { "HTTP response exceeded $maxBytes bytes" }
    return bytes.toString(Charsets.UTF_8)
}
