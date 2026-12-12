package studio.hypertext.curfew.sync

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import studio.hypertext.curfew.account.DeviceProofAuthException
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.account.OAuthTokenRefresher
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore

/** Bounded HTTP response returned by [CurfewAuthenticatedClient.execute]. */
internal data class AuthenticatedHttpResponse(
    val statusCode: Int,
    val body: String,
    val accessTokenUsed: String,
    val etag: String? = null,
    val problemDetails: ProblemDetails? = null,
)

/** Raised when an authenticated sync or recovery call starts without a stored access token. */
internal class MissingAccessTokenException : IllegalStateException("account access token is missing")

/**
 * Coordinates DPoP challenge signing, `Authorization: Bearer` headers, bounded body reads, and
 * single-flight `401`/`403` token refresh retries across Curfew sync and recovery endpoints.
 */
internal class CurfewAuthenticatedClient(
    private val httpClient: HttpClient,
    private val readAccessToken: suspend () -> String?,
    private val refreshToken: suspend (failedAccessToken: String) -> TokenRefreshResult,
    private val createProof: suspend (
        accessToken: String,
        method: HttpMethod,
        endpoint: String,
        jsonBody: String?,
    ) -> String,
    private val deviceIdProvider: () -> String,
) {
    /**
     * Executes an authenticated [method] request against [endpoint], automatically refreshing the
     * access token once on `401`/`403` from either the `/sync/device-proof/challenge` preflight or
     * the target endpoint itself. Sends `If-None-Match` when [ifNoneMatch] is non-blank, captures
     * any response `ETag`, and decodes RFC 7807 `application/problem+json` error payloads.
     */
    suspend fun execute(
        method: HttpMethod,
        endpoint: String,
        jsonBody: String? = null,
        maxBytes: Int = CurfewHttpClient.DEFAULT_MAX_BYTES,
        deviceIdHeaderName: String = DEFAULT_DEVICE_ID_HEADER,
        readBodyOnStatuses: Set<Int> = emptySet(),
        ifNoneMatch: String? = null,
    ): AuthenticatedHttpResponse {
        val firstToken =
            readAccessToken()?.takeIf(String::isNotBlank)
                ?: throw MissingAccessTokenException()
        val firstAttempt =
            attempt(
                method = method,
                endpoint = endpoint,
                jsonBody = jsonBody,
                maxBytes = maxBytes,
                deviceIdHeaderName = deviceIdHeaderName,
                readBodyOnStatuses = readBodyOnStatuses,
                ifNoneMatch = ifNoneMatch,
                accessToken = firstToken,
            )
        if (firstAttempt.statusCode != 401 && firstAttempt.statusCode != 403) {
            return firstAttempt
        }
        val refreshed =
            refreshToken(firstToken) as? TokenRefreshResult.Refreshed
                ?: return firstAttempt
        return attempt(
            method = method,
            endpoint = endpoint,
            jsonBody = jsonBody,
            maxBytes = maxBytes,
            deviceIdHeaderName = deviceIdHeaderName,
            readBodyOnStatuses = readBodyOnStatuses,
            ifNoneMatch = ifNoneMatch,
            accessToken = refreshed.accessToken,
        )
    }

    private suspend fun attempt(
        method: HttpMethod,
        endpoint: String,
        jsonBody: String?,
        maxBytes: Int,
        deviceIdHeaderName: String,
        readBodyOnStatuses: Set<Int>,
        ifNoneMatch: String?,
        accessToken: String,
    ): AuthenticatedHttpResponse {
        val proof =
            try {
                createProof(accessToken, method, endpoint, jsonBody)
            } catch (authFailure: DeviceProofAuthException) {
                return AuthenticatedHttpResponse(
                    statusCode = authFailure.statusCode,
                    body = "",
                    accessTokenUsed = accessToken,
                )
            }
        val response =
            httpClient.request(endpoint) {
                this.method = method
                bearerAuth(accessToken)
                header("DPoP", proof)
                header(deviceIdHeaderName, deviceIdProvider())
                ifNoneMatch?.takeIf(String::isNotBlank)?.let { header(HttpHeaders.IfNoneMatch, it) }
                accept(ContentType.Application.Json)
                if (jsonBody != null) {
                    contentType(ContentType.Application.Json)
                    setBody(jsonBody)
                }
            }
        val status = response.status.value
        val etag = response.headers[HttpHeaders.ETag]
        val contentType = response.headers[HttpHeaders.ContentType]
        val shouldReadBody = status in 200..299 || status in readBodyOnStatuses
        val shouldReadProblem = status >= 400 && ProblemDetails.isProblemJson(contentType)
        val rawBody =
            if (shouldReadBody || shouldReadProblem) {
                response.readBoundedBody(maxBytes)
            } else {
                ""
            }
        val body = if (shouldReadBody) rawBody else ""
        val problemDetails =
            if (shouldReadProblem) {
                ProblemDetails.parseOrNull(contentType, rawBody)
            } else {
                null
            }
        return AuthenticatedHttpResponse(
            statusCode = status,
            body = body,
            accessTokenUsed = accessToken,
            etag = etag,
            problemDetails = problemDetails,
        )
    }

    companion object {
        private const val DEFAULT_DEVICE_ID_HEADER = "X-Curfew-Device-ID"

        /**
         * Builds a [CurfewAuthenticatedClient] wired to [AndroidKeystoreSecretStore],
         * [OAuthTokenRefresher], and [NativeDeviceProofAuthenticator] for [context].
         */
        fun forContext(
            context: Context,
            httpClient: HttpClient = CurfewHttpClient.shared,
            authenticator: NativeDeviceProofAuthenticator =
                NativeDeviceProofAuthenticator(context.applicationContext, httpClient),
        ): CurfewAuthenticatedClient {
            val appContext = context.applicationContext
            val secrets = AndroidKeystoreSecretStore(appContext)
            return CurfewAuthenticatedClient(
                httpClient = httpClient,
                readAccessToken = {
                    secrets.get(ProductionServices.ACCESS_TOKEN_KEY)?.toString(Charsets.UTF_8)
                },
                refreshToken = { failedAccessToken ->
                    OAuthTokenRefresher.shared(appContext).refresh(failedAccessToken)
                },
                createProof = { accessToken, method, endpoint, jsonBody ->
                    authenticator.proof(
                        accessToken = accessToken,
                        method = method.value,
                        canonicalUrl = endpoint,
                        jsonBody = jsonBody,
                    )
                },
                deviceIdProvider = authenticator::deviceId,
            )
        }
    }
}
