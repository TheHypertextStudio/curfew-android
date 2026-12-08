package studio.hypertext.curfew.account

import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.http.ContentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.readBoundedBody
import java.util.concurrent.ConcurrentHashMap

/**
 * RFC 8414 OAuth 2.0 Authorization Server Metadata document returned from
 * `/.well-known/oauth-authorization-server`.
 */
@Serializable
internal data class OAuthServerMetadata(
    val issuer: String,
    @SerialName("authorization_endpoint") val authorizationEndpoint: String? = null,
    @SerialName("token_endpoint") val tokenEndpoint: String? = null,
    @SerialName("userinfo_endpoint") val userinfoEndpoint: String? = null,
    @SerialName("revocation_endpoint") val revocationEndpoint: String? = null,
    @SerialName("registration_endpoint") val registrationEndpoint: String? = null,
)

/**
 * Resolved OAuth 2.1 endpoint URLs for an account origin, populated either from validated
 * RFC 8414 discovery metadata or from Curfew's default Better Auth endpoint paths.
 */
internal data class OAuthResolvedEndpoints(
    val issuer: String,
    val authorizationEndpoint: String,
    val tokenEndpoint: String,
    val userinfoEndpoint: String,
    val revocationEndpoint: String,
    val registrationEndpoint: String? = null,
)

/**
 * Fetches and validates RFC 8414 authorization-server metadata from
 * `<accountOrigin>/.well-known/oauth-authorization-server` with an in-memory 1-hour cache.
 *
 * Rejects any response whose `issuer` does not match the normalized `accountOrigin` and exposes
 * [fetchOrFallback] so callers degrade cleanly to Curfew's default Better Auth paths when
 * discovery is offline or returns a non-2xx status.
 */
internal class OAuthServerMetadataClient(
    private val httpClient: HttpClient = CurfewHttpClient.shared,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class CachedMetadata(
        val metadata: OAuthServerMetadata,
        val fetchedAtMillis: Long,
    )

    private val cache = ConcurrentHashMap<String, CachedMetadata>()

    /**
     * Fetches and validates [OAuthServerMetadata] for [accountOrigin], serving a cached entry when
     * it is younger than [CACHE_TTL_MILLIS]. Throws on non-2xx HTTP status, malformed JSON, or
     * RFC 8414 `issuer` mismatch.
     */
    suspend fun fetch(accountOrigin: String): OAuthServerMetadata {
        val normalizedOrigin = normalizeOrigin(accountOrigin)
        val cached = cache[normalizedOrigin]
        if (cached != null && clockMillis() - cached.fetchedAtMillis < CACHE_TTL_MILLIS) {
            return cached.metadata
        }
        return withContext(ioDispatcher) {
            val response =
                httpClient.get("$normalizedOrigin$WELL_KNOWN_PATH") {
                    accept(ContentType.Application.Json)
                }
            val status = response.status.value
            check(status in 200..299) {
                "OAuth authorization server metadata returned HTTP $status"
            }
            val body = response.readBoundedBody()
            val metadata = CurfewHttpClient.json.decodeFromString<OAuthServerMetadata>(body)
            val discoveredIssuer = metadata.issuer.trim().trimEnd('/')
            check(discoveredIssuer == normalizedOrigin) {
                "OAuth metadata issuer mismatch: expected $normalizedOrigin, got ${metadata.issuer}"
            }
            cache[normalizedOrigin] =
                CachedMetadata(
                    metadata = metadata,
                    fetchedAtMillis = clockMillis(),
                )
            metadata
        }
    }

    /**
     * Resolves OAuth endpoints for [accountOrigin] from validated RFC 8414 metadata, falling back
     * to Curfew's default Better Auth endpoint paths on network, HTTP, decode, or issuer errors.
     * Always rethrows [CancellationException].
     */
    suspend fun fetchOrFallback(accountOrigin: String): OAuthResolvedEndpoints {
        val normalizedOrigin = normalizeOrigin(accountOrigin)
        val metadata =
            try {
                fetch(normalizedOrigin)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                null
            }
        return if (metadata != null) {
            OAuthResolvedEndpoints(
                issuer = normalizedOrigin,
                authorizationEndpoint =
                    metadata.authorizationEndpoint?.takeIf(String::isNotBlank)
                        ?: "$normalizedOrigin$DEFAULT_AUTHORIZE_PATH",
                tokenEndpoint =
                    metadata.tokenEndpoint?.takeIf(String::isNotBlank)
                        ?: "$normalizedOrigin$DEFAULT_TOKEN_PATH",
                userinfoEndpoint =
                    metadata.userinfoEndpoint?.takeIf(String::isNotBlank)
                        ?: "$normalizedOrigin$DEFAULT_USERINFO_PATH",
                revocationEndpoint =
                    metadata.revocationEndpoint?.takeIf(String::isNotBlank)
                        ?: "$normalizedOrigin$DEFAULT_REVOKE_PATH",
                registrationEndpoint = metadata.registrationEndpoint?.takeIf(String::isNotBlank),
            )
        } else {
            defaultsFor(normalizedOrigin)
        }
    }

    private fun normalizeOrigin(accountOrigin: String): String = accountOrigin.trim().trimEnd('/')

    private fun defaultsFor(normalizedOrigin: String): OAuthResolvedEndpoints =
        OAuthResolvedEndpoints(
            issuer = normalizedOrigin,
            authorizationEndpoint = "$normalizedOrigin$DEFAULT_AUTHORIZE_PATH",
            tokenEndpoint = "$normalizedOrigin$DEFAULT_TOKEN_PATH",
            userinfoEndpoint = "$normalizedOrigin$DEFAULT_USERINFO_PATH",
            revocationEndpoint = "$normalizedOrigin$DEFAULT_REVOKE_PATH",
            registrationEndpoint = null,
        )

    companion object {
        internal const val CACHE_TTL_MILLIS = 3_600_000L
        private const val WELL_KNOWN_PATH = "/.well-known/oauth-authorization-server"
        private const val DEFAULT_AUTHORIZE_PATH = "/api/auth/oauth2/authorize"
        private const val DEFAULT_TOKEN_PATH = "/api/auth/oauth2/token"
        private const val DEFAULT_USERINFO_PATH = "/api/auth/oauth2/userinfo"
        private const val DEFAULT_REVOKE_PATH = "/api/auth/oauth2/revoke"
    }
}
