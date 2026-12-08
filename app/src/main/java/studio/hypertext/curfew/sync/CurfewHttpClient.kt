package studio.hypertext.curfew.sync

import android.net.TrafficStats
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.encodedPath
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import studio.hypertext.curfew.BuildConfig
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Shared non-redirecting Kotlin-native Ktor [HttpClient] factory and response helpers for Curfew
 * account, recovery, OIDC, callback, and wake sync networking. Disabling redirects enforces the
 * first-party security boundary on every request, while [baseOkHttp] shares one connection pool
 * and socket-tagging factory across short HTTP RPCs and long-lived wake WebSockets.
 */
internal object CurfewHttpClient {
    /** Default socket/connect/read timeout enforced on first-party HTTP calls. */
    const val TIMEOUT_SECONDS = 5L

    /** Timeout in milliseconds matching [TIMEOUT_SECONDS] for Ktor [HttpTimeout]. */
    const val TIMEOUT_MILLIS = TIMEOUT_SECONDS * 1_000L

    /** Maximum total request duration allowed for short JSON and form RPC calls. */
    const val REQUEST_TIMEOUT_MILLIS = 10_000L

    /** Hard ceiling in bytes on bounded HTTP and WebSocket text payloads. */
    const val DEFAULT_MAX_BYTES = 32 * 1024

    /** Interval in seconds between OkHttp WebSocket protocol pings to keep NAT bindings warm. */
    const val WEBSOCKET_PING_SECONDS = 25L

    /** Deterministic Android [TrafficStats] tag (`CRFW`) applied to sockets opened by Curfew. */
    const val TRAFFIC_TAG = 0x43524657

    /** First-party `User-Agent` header sent on every HTTP and WebSocket handshake request. */
    val USER_AGENT: String = "CurfewAndroid/${BuildConfig.VERSION_NAME}"

    /** Maximum backoff delay in milliseconds enforced across production HTTP retry attempts. */
    const val MAX_RETRY_DELAY_MILLIS = 5_000L

    private const val DEFAULT_RETRY_BASE_DELAY_MILLIS = 100L
    private const val DEFAULT_TEST_MAX_RETRY_DELAY_MILLIS = 2_000L
    private const val MILLIS_PER_SECOND = 1_000L
    private const val HEADER_DPOP = "DPoP"
    private const val CHALLENGE_PATH = "/sync/device-proof/challenge"
    private val retryableServerStatuses = setOf(429, 500, 502, 503, 504)

    /** Lenient JSON codec aligned with OIDC/Ktor responses (`ignoreUnknownKeys = true`). */
    val json: Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Volatile
    private var debugTlsDelegate: Pair<SSLSocketFactory, X509TrustManager>? = null

    /**
     * Installs or clears a temporary TLS socket/trust delegate for debug instrumentation fixtures
     * such as loopback callback verifiers. Refuses execution in non-debug builds.
     */
    internal fun setDebugTlsDelegate(delegate: Pair<SSLSocketFactory, X509TrustManager>?) {
        check(BuildConfig.DEBUG) { "Test TLS delegates are forbidden in release builds" }
        debugTlsDelegate = delegate
    }

    private val baseOkHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .socketFactory(CurfewTaggedSocketFactory())
            .apply {
                if (BuildConfig.DEBUG) {
                    sslSocketFactory(
                        CurfewDebugSslSocketFactory { debugTlsDelegate?.first },
                        CurfewDebugTrustManager { debugTlsDelegate?.second },
                    )
                }
            }.build()
    }

    /** Process-wide Ktor client backed by [baseOkHttp] for short JSON and form HTTP calls. */
    val shared: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                preconfigured = baseOkHttp
            }
            configureCommon(
                retryBaseDelayMs = DEFAULT_RETRY_BASE_DELAY_MILLIS,
                maxRetryDelayMs = MAX_RETRY_DELAY_MILLIS,
                socketTimeoutMs = TIMEOUT_MILLIS,
                requestTimeoutMs = REQUEST_TIMEOUT_MILLIS,
                includeWebSockets = false,
            )
        }
    }

    /**
     * Shared Ktor WebSocket client reusing [baseOkHttp]'s connection pool and thread dispatcher
     * with infinite read/request timeouts and [WEBSOCKET_PING_SECONDS] OkHttp keepalive pings.
     */
    val webSocket: HttpClient by lazy {
        HttpClient(OkHttp) {
            engine {
                preconfigured =
                    baseOkHttp.newBuilder()
                        .readTimeout(0L, TimeUnit.MILLISECONDS)
                        .pingInterval(WEBSOCKET_PING_SECONDS, TimeUnit.SECONDS)
                        .build()
            }
            configureCommon(
                retryBaseDelayMs = DEFAULT_RETRY_BASE_DELAY_MILLIS,
                maxRetryDelayMs = MAX_RETRY_DELAY_MILLIS,
                socketTimeoutMs = HttpTimeoutConfig.INFINITE_TIMEOUT_MS,
                requestTimeoutMs = HttpTimeoutConfig.INFINITE_TIMEOUT_MS,
                includeWebSockets = true,
            )
        }
    }

    /**
     * Builds a configured Ktor client around a caller-supplied [engine] such as `MockEngine`,
     * using [retryBaseDelayMs] as the initial exponential backoff and clamping retries (including
     * RFC 9110 `Retry-After` delays) to [maxRetryDelayMs] relative to [now].
     */
    fun create(
        engine: HttpClientEngine,
        retryBaseDelayMs: Long = 10L,
        maxRetryDelayMs: Long = DEFAULT_TEST_MAX_RETRY_DELAY_MILLIS,
        now: () -> Instant = Instant::now,
    ): HttpClient =
        HttpClient(engine) {
            configureCommon(
                retryBaseDelayMs = retryBaseDelayMs,
                maxRetryDelayMs = maxRetryDelayMs,
                socketTimeoutMs = TIMEOUT_MILLIS,
                requestTimeoutMs = REQUEST_TIMEOUT_MILLIS,
                includeWebSockets = true,
                now = now,
            )
        }

    /**
     * Parses an RFC 9110 `Retry-After` header value (non-negative delta-seconds or IMF-fixdate)
     * relative to [now] and clamps the resulting delay into `0L..maxRetryDelayMs`. Returns `null`
     * when [headerValue] is missing or unparseable.
     */
    internal fun parseRetryAfterMillis(
        headerValue: String?,
        now: Instant = Instant.now(),
        maxRetryDelayMs: Long = MAX_RETRY_DELAY_MILLIS,
    ): Long? {
        val trimmed = headerValue?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val ceilingMs = maxRetryDelayMs.coerceAtLeast(0L)
        if (trimmed.all { it in '0'..'9' }) {
            val seconds = trimmed.toLongOrNull() ?: return ceilingMs
            val millis =
                if (seconds > Long.MAX_VALUE / MILLIS_PER_SECOND) {
                    Long.MAX_VALUE
                } else {
                    seconds * MILLIS_PER_SECOND
                }
            return millis.coerceIn(0L, ceilingMs)
        }
        val targetInstant =
            runCatching {
                ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
            }.getOrNull() ?: return null
        val deltaMillis =
            try {
                Duration.between(now, targetInstant).toMillis()
            } catch (_: ArithmeticException) {
                if (targetInstant.isAfter(now)) ceilingMs else 0L
            }
        return deltaMillis.coerceIn(0L, ceilingMs)
    }

    private fun HttpClientConfig<*>.configureCommon(
        retryBaseDelayMs: Long,
        maxRetryDelayMs: Long,
        socketTimeoutMs: Long,
        requestTimeoutMs: Long,
        includeWebSockets: Boolean,
        now: () -> Instant = Instant::now,
    ) {
        expectSuccess = false
        followRedirects = false
        defaultRequest {
            header(HttpHeaders.UserAgent, USER_AGENT)
        }
        // Install retry before HttpTimeout so each retried attempt starts with a fresh timeout budget.
        install(HttpRequestRetry) {
            maxRetries = 2
            retryIf { request, response ->
                response.status.value in retryableServerStatuses &&
                    isRetryableForServerError(
                        method = request.method,
                        encodedPath = request.url.encodedPath,
                        hasDpopHeader = request.headers[HEADER_DPOP] != null,
                    )
            }
            retryOnExceptionIf { request, cause ->
                isRetryableTransportCause(cause) &&
                    isRetryableForTransportError(
                        method = request.method,
                        encodedPath = request.url.encodedPath,
                    )
            }
            delayMillis(respectRetryAfterHeader = false) { retry ->
                val ceilingMs = maxRetryDelayMs.coerceAtLeast(0L)
                parseRetryAfterMillis(
                    headerValue = response?.headers?.get(HttpHeaders.RetryAfter),
                    now = now(),
                    maxRetryDelayMs = ceilingMs,
                ) ?: (retryBaseDelayMs shl (retry - 1).coerceAtLeast(0)).coerceAtMost(ceilingMs)
            }
        }
        install(HttpTimeout) {
            connectTimeoutMillis = TIMEOUT_MILLIS
            socketTimeoutMillis = socketTimeoutMs
            requestTimeoutMillis = requestTimeoutMs
        }
        install(ContentNegotiation) {
            json(json)
        }
        if (includeWebSockets) {
            install(WebSockets) {
                maxFrameSize = DEFAULT_MAX_BYTES.toLong()
            }
        }
    }

    private fun isRetryableForServerError(
        method: HttpMethod,
        encodedPath: String,
        hasDpopHeader: Boolean,
    ): Boolean = !hasDpopHeader && (method == HttpMethod.Get || encodedPath == CHALLENGE_PATH)

    private fun isRetryableForTransportError(
        method: HttpMethod,
        encodedPath: String,
    ): Boolean =
        method == HttpMethod.Get ||
            method == HttpMethod.Put ||
            encodedPath == CHALLENGE_PATH

    private fun isRetryableTransportCause(cause: Throwable): Boolean =
        cause is HttpRequestTimeoutException || cause is IOException
}

/**
 * [SocketFactory] wrapper that tags every outbound socket with [CurfewHttpClient.TRAFFIC_TAG]
 * before connecting, preventing Android StrictMode untagged-socket violations and attributing sync
 * traffic accurately.
 */
private class CurfewTaggedSocketFactory(
    private val delegate: SocketFactory = getDefault(),
) : SocketFactory() {
    override fun createSocket(): Socket {
        tagCurrentThread()
        return delegate.createSocket()
    }

    override fun createSocket(
        host: String?,
        port: Int,
    ): Socket {
        tagCurrentThread()
        return delegate.createSocket(host, port)
    }

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int,
    ): Socket {
        tagCurrentThread()
        return delegate.createSocket(host, port, localHost, localPort)
    }

    override fun createSocket(
        host: InetAddress?,
        port: Int,
    ): Socket {
        tagCurrentThread()
        return delegate.createSocket(host, port)
    }

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket {
        tagCurrentThread()
        return delegate.createSocket(address, port, localAddress, localPort)
    }

    private fun tagCurrentThread() {
        TrafficStats.setThreadStatsTag(CurfewHttpClient.TRAFFIC_TAG)
    }
}

/**
 * Debug-only [SSLSocketFactory] that delegates to a temporary loopback verifier factory when set
 * during instrumentation tests, falling back to the platform default factory.
 */
private class CurfewDebugSslSocketFactory(
    private val overrideProvider: () -> SSLSocketFactory?,
) : SSLSocketFactory() {
    private val platformFactory: SSLSocketFactory by lazy {
        getDefault() as SSLSocketFactory
    }

    override fun getDefaultCipherSuites(): Array<String> =
        (overrideProvider() ?: platformFactory).defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> =
        (overrideProvider() ?: platformFactory).supportedCipherSuites

    override fun createSocket(): Socket = (overrideProvider() ?: platformFactory).createSocket()

    override fun createSocket(
        s: Socket?,
        host: String?,
        port: Int,
        autoClose: Boolean,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(s, host, port, autoClose)

    override fun createSocket(
        host: String?,
        port: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(host, port)

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(host, port, localHost, localPort)

    override fun createSocket(
        host: InetAddress?,
        port: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(host, port)

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(address, port, localAddress, localPort)
}

/**
 * Debug-only [X509ExtendedTrustManager] that delegates to a temporary loopback verifier trust
 * manager during instrumentation tests and otherwise enforces the platform system trust store.
 */
private class CurfewDebugTrustManager(
    private val overrideProvider: () -> X509TrustManager?,
) : X509ExtendedTrustManager() {
    private val systemTrustManager: X509TrustManager by lazy {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) {
        (overrideProvider() ?: systemTrustManager).checkClientTrusted(chain, authType)
    }

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkClientTrusted(chain, authType, socket)
            else -> active.checkClientTrusted(chain, authType)
        }
    }

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkClientTrusted(chain, authType, engine)
            else -> active.checkClientTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) {
        (overrideProvider() ?: systemTrustManager).checkServerTrusted(chain, authType)
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkServerTrusted(chain, authType, socket)
            else -> active.checkServerTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkServerTrusted(chain, authType, engine)
            else -> active.checkServerTrusted(chain, authType)
        }
    }

    @Suppress("unused")
    fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        host: String,
    ): List<X509Certificate> {
        checkServerTrusted(chain, authType)
        return chain.toList()
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> =
        (overrideProvider() ?: systemTrustManager).acceptedIssuers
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
