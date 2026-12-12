package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.readBoundedBody

/** RFC 7591 dynamic OAuth 2.1 client registration request body sent to Better Auth. */
@Serializable
private data class OAuthClientRegistrationRequest(
    @SerialName("client_name") val clientName: String,
    @SerialName("token_endpoint_auth_method") val tokenEndpointAuthMethod: String,
    @SerialName("application_type") val applicationType: String,
    @SerialName("redirect_uris") val redirectUris: List<String>,
    @SerialName("grant_types") val grantTypes: List<String>,
    @SerialName("response_types") val responseTypes: List<String>,
    val scope: String,
)

/** Minimal RFC 7591 dynamic client registration response carrying the issued `client_id`. */
@Serializable
private data class OAuthClientRegistrationResponse(
    @SerialName("client_id") val clientId: String,
)

/**
 * Registers this installation's public OAuth client with the Curfew account service and caches
 * its client ID. Registration supplies the exact redirect and does not require an embedded
 * client secret.
 */
class OAuthDynamicClientRegistrar(
    context: Context,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val secrets = AndroidKeystoreSecretStore(context)

    /** Returns the cached OAuth `client_id` or registers this native client dynamically. */
    suspend fun registeredClientId(): String =
        withContext(ioDispatcher) {
            secrets.get(ProductionServices.OAUTH_CLIENT_CACHE_KEY)?.toString(Charsets.UTF_8)?.let {
                return@withContext it
            }
            val endpoint = "${ProductionServices.ACCOUNT_ORIGIN}/api/auth/oauth2/register"
            val payload =
                OAuthClientRegistrationRequest(
                    clientName = "Curfew for Android",
                    tokenEndpointAuthMethod = "none",
                    applicationType = "native",
                    redirectUris = listOf(AccountOAuthRedirect.URL),
                    grantTypes = listOf("authorization_code", "refresh_token"),
                    responseTypes = listOf("code"),
                    scope = CURFEW_ANDROID_SCOPES,
                )
            val response =
                httpClient.post(endpoint) {
                    contentType(ContentType.Application.Json)
                    accept(ContentType.Application.Json)
                    setBody(payload)
                }
            val status = response.status.value
            check(status !in 300..399) { "OAuth client registration redirects are rejected" }
            check(status in 200..299) { "OAuth client registration returned HTTP $status" }
            val body = response.readBoundedBody()
            val clientId =
                CurfewHttpClient.json
                    .decodeFromString<OAuthClientRegistrationResponse>(body)
                    .clientId
                    .takeIf(String::isNotBlank)
                    ?: error("OAuth client registration omitted client_id")
            secrets.put(ProductionServices.OAUTH_CLIENT_CACHE_KEY, clientId.toByteArray())
            clientId
        }
}
