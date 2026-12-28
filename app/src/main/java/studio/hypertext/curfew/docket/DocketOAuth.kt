package studio.hypertext.curfew.docket

import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.curfew.sync.readBoundedBody
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64

/** Docket access for the work-block source: read active work, and refresh without a browser. */
val DOCKET_SCOPES = listOf("work:read", "offline_access")

/** The access and refresh token pair, with the wall-clock instant the access token expires. */
data class DocketTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
)

/**
 * One PKCE authorization request. [verifier] stays on the phone until the callback with the same
 * [state] consumes it.
 */
data class DocketAuthorizationRequest(
    val url: String,
    val state: String,
    val verifier: String,
    val redirectUri: String,
)

/**
 * Builds Docket's browser authorization request and validates its callback. It is pure so the
 * PKCE and callback rules are tested without Android.
 */
object DocketAuthorization {
    private const val CALLBACK_SCHEME = "https"
    internal const val CALLBACK_PATH = "/oauth/callback/native/android"

    /** The verified HTTPS App Link redirect URI for [endpoints] (RFC 8252 Section 7.2). */
    fun redirectUri(endpoints: DocketEndpoints): String {
        val authority =
            requireNotNull(URI(endpoints.webOrigin).rawAuthority) {
                "Docket web origin must include a host"
            }
        return "$CALLBACK_SCHEME://$authority$CALLBACK_PATH"
    }

    /** Creates a request with fresh state and verifier unless the caller supplies them. */
    fun create(
        endpoints: DocketEndpoints,
        clientId: String,
        state: String = randomUrlSafe(STATE_BYTES),
        verifier: String = randomUrlSafe(VERIFIER_BYTES),
    ): DocketAuthorizationRequest {
        require(clientId.isNotEmpty() && state.isNotEmpty() && verifier.length in 43..128)
        val challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val redirect = redirectUri(endpoints)
        val query =
            listOf(
                "client_id" to clientId,
                "redirect_uri" to redirect,
                "response_type" to "code",
                "scope" to DOCKET_SCOPES.joinToString(" "),
                "resource" to endpoints.mcpResource,
                "state" to state,
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
            ).joinToString("&") { (key, value) -> "$key=${encode(value)}" }
        return DocketAuthorizationRequest("${endpoints.authorizationEndpoint}?$query", state, verifier, redirect)
    }

    /** True when [url] matches the exact HTTPS Docket callback for [endpoints], before any state check. */
    fun isCallback(
        url: String,
        endpoints: DocketEndpoints = DocketEndpoints.current,
    ): Boolean {
        val expectedAuthority = runCatching { URI(endpoints.webOrigin).rawAuthority }.getOrNull() ?: return false
        return runCatching { URI(url) }.getOrNull()?.let {
            it.scheme == CALLBACK_SCHEME && it.rawAuthority == expectedAuthority && it.rawPath == CALLBACK_PATH
        } == true
    }

    /**
     * Returns the authorization code from [url] when it carries exactly one [expectedState], one
     * code, and no error; throws otherwise so a forged or replayed callback cannot connect.
     */
    fun authorizationCode(
        url: String,
        endpoints: DocketEndpoints,
        expectedState: String,
    ): String {
        if (!isCallback(url, endpoints)) throw DocketProtocolException("Not a Docket callback")
        val pairs =
            URI(url).rawQuery.orEmpty().split('&').filter(String::isNotEmpty).map {
                val (key, value) = (it.split('=', limit = 2) + "").take(2)
                URLDecoder.decode(key, Charsets.UTF_8) to URLDecoder.decode(value, Charsets.UTF_8)
            }
        val counts = pairs.groupingBy { it.first }.eachCount()
        if (listOf("state", "code", "error").any {
                (counts[it] ?: 0) > 1
            }
        ) {
            throw DocketProtocolException("Repeated callback field")
        }
        val values = pairs.toMap()
        val code = values["code"]
        if (values["state"] != expectedState || values.containsKey("error") || code.isNullOrEmpty()) {
            throw DocketProtocolException("Callback rejected")
        }
        return code
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8).replace("+", "%20")

    private fun base64Url(bytes: ByteArray) = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)

    private fun randomUrlSafe(byteCount: Int) = base64Url(ByteArray(byteCount).also(SecureRandom()::nextBytes))

    private const val STATE_BYTES = 24
    private const val VERIFIER_BYTES = 48
}

/** Token endpoint response; Docket must return a bearer token with a refresh token. */
@Serializable
private data class DocketTokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String,
    @SerialName("expires_in") val expiresIn: Long,
)

/**
 * Talks to Docket's OAuth server: dynamic client registration, code exchange, and refresh. It
 * holds no state; the caller stores what it returns.
 */
class DocketOAuthClient(
    private val httpClient: HttpClient,
    private val endpoints: DocketEndpoints = DocketEndpoints.current,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Registers a public client for [redirectUri] and returns its client ID. */
    suspend fun register(redirectUri: String): String {
        val body =
            buildJsonObject {
                put("client_name", JsonPrimitive("Curfew for Android"))
                put("redirect_uris", JsonArray(listOf(JsonPrimitive(redirectUri))))
                put("token_endpoint_auth_method", JsonPrimitive("none"))
                put(
                    "grant_types",
                    JsonArray(listOf(JsonPrimitive("authorization_code"), JsonPrimitive("refresh_token"))),
                )
                put("response_types", JsonArray(listOf(JsonPrimitive("code"))))
                put("scope", JsonPrimitive(DOCKET_SCOPES.joinToString(" ")))
            }
        val response =
            httpClient.post(endpoints.registrationEndpoint) {
                contentType(ContentType.Application.Json)
                accept(ContentType.Application.Json)
                setBody(body.toString())
            }
        if (!response.status.isSuccess()) throw DocketProtocolException("Registration failed")
        val clientId =
            json
                .parseToJsonElement(response.readBoundedBody())
                .jsonObject["client_id"]
                ?.jsonPrimitive
                ?.content
        return clientId?.takeIf(String::isNotEmpty) ?: throw DocketProtocolException("Registration returned no client")
    }

    /** Exchanges an authorization [code] for tokens. */
    suspend fun exchange(
        code: String,
        request: DocketAuthorizationRequest,
        clientId: String,
        nowEpochMs: Long,
    ): DocketTokens =
        requestTokens(
            mapOf(
                "grant_type" to "authorization_code",
                "client_id" to clientId,
                "code" to code,
                "code_verifier" to request.verifier,
                "redirect_uri" to request.redirectUri,
                "resource" to endpoints.mcpResource,
            ),
            nowEpochMs,
        )

    /** Trades [refreshToken] for a new token pair. */
    suspend fun refresh(
        refreshToken: String,
        clientId: String,
        nowEpochMs: Long,
    ): DocketTokens =
        requestTokens(
            mapOf(
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken,
                "client_id" to clientId,
                "resource" to endpoints.mcpResource,
            ),
            nowEpochMs,
        )

    private suspend fun requestTokens(
        fields: Map<String, String>,
        nowEpochMs: Long,
    ): DocketTokens {
        val response =
            httpClient.post(endpoints.tokenEndpoint) {
                accept(ContentType.Application.Json)
                setBody(FormDataContent(Parameters.build { fields.forEach { (key, value) -> append(key, value) } }))
            }
        if (response.status.value == UNAUTHORIZED ||
            response.status.value == BAD_REQUEST
        ) {
            throw DocketUnauthorizedException()
        }
        if (!response.status.isSuccess()) throw DocketProtocolException("Token request failed")
        val wire = json.decodeFromString(DocketTokenResponse.serializer(), response.readBoundedBody())
        if (!wire.tokenType.equals("Bearer", ignoreCase = true) || wire.accessToken.isEmpty() ||
            wire.refreshToken.isEmpty() ||
            wire.expiresIn <= 0
        ) {
            throw DocketProtocolException("Token response rejected")
        }
        return DocketTokens(wire.accessToken, wire.refreshToken, nowEpochMs + wire.expiresIn * MS_PER_SECOND)
    }

    private companion object {
        const val MS_PER_SECOND = 1_000L
        const val UNAUTHORIZED = 401
        const val BAD_REQUEST = 400
    }
}

/** Docket rejected the credentials; the owner must connect again. */
class DocketUnauthorizedException : Exception("Docket needs to be connected again")
