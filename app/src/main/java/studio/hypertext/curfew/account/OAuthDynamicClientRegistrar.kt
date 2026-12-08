package studio.hypertext.curfew.account

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI

/**
 * Registers this installation's public OAuth client with the Curfew account service and caches
 * its client ID. Registration supplies the exact redirect and does not require an embedded
 * client secret.
 */
class OAuthDynamicClientRegistrar(
    context: Context,
) {
    private val secrets = AndroidKeystoreSecretStore(context)

    suspend fun registeredClientId(): String =
        withContext(Dispatchers.IO) {
            secrets.get(ProductionServices.OAUTH_CLIENT_CACHE_KEY)?.toString(Charsets.UTF_8)?.let { return@withContext it }
            val endpoint = URI("${ProductionServices.ACCOUNT_ORIGIN}/api/auth/oauth2/register")
            val body =
                buildJsonObject {
                    put("client_name", "Curfew for Android")
                    put("token_endpoint_auth_method", "none")
                    put("application_type", "native")
                    put("redirect_uris", buildJsonArray { add(AccountOAuthRedirect.URL) })
                    put(
                        "grant_types",
                        buildJsonArray {
                            add("authorization_code")
                            add("refresh_token")
                        },
                    )
                    put("response_types", buildJsonArray { add("code") })
                    put("scope", CURFEW_ANDROID_SCOPES)
                }.toString()
            val request =
                Request
                    .Builder()
                    .url(endpoint.toASCIIString())
                    .post(body.toRequestBody(CurfewHttpClient.JSON_MEDIA_TYPE))
                    .header("Accept", "application/json")
                    .build()
            val response = CurfewHttpClient.execute(request)
            check(response.statusCode !in 300..399) { "OAuth client registration redirects are rejected" }
            check(response.statusCode in 200..299) { "OAuth client registration returned HTTP ${response.statusCode}" }
            val clientId =
                Json
                    .parseToJsonElement(response.body)
                    .jsonObject["client_id"]
                    ?.jsonPrimitive
                    ?.content
                    ?.takeIf(String::isNotBlank)
                    ?: error("OAuth client registration omitted client_id")
            secrets.put(ProductionServices.OAUTH_CLIENT_CACHE_KEY, clientId.toByteArray())
            clientId
        }
}
