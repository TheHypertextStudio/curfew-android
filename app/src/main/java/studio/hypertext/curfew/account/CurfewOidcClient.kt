package studio.hypertext.curfew.account

import io.ktor.client.HttpClient
import org.publicvalue.multiplatform.oidc.DefaultOpenIdConnectClient
import org.publicvalue.multiplatform.oidc.OpenIdConnectClientConfig
import org.publicvalue.multiplatform.oidc.types.CodeChallengeMethod
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.sync.CurfewHttpClient

/**
 * Factory creating pre-configured `oidc-core` [DefaultOpenIdConnectClient] instances backed by
 * [CurfewHttpClient] for PKCE authorization, token exchange, and refresh-token rotation.
 */
internal object CurfewOidcClient {
    /** Builds an OIDC client bound to explicit first-party Curfew endpoints without discovery overhead. */
    fun create(
        clientId: String,
        accountOrigin: String = ProductionServices.ACCOUNT_ORIGIN,
        redirectUri: String = AccountOAuthRedirect.URL,
        scope: String = CURFEW_ANDROID_SCOPES,
        httpClient: HttpClient = CurfewHttpClient.shared,
    ): DefaultOpenIdConnectClient {
        val base = accountOrigin.trimEnd('/')
        val config =
            OpenIdConnectClientConfig().apply {
                endpoints {
                    authorizationEndpoint = "$base/api/auth/oauth2/authorize"
                    tokenEndpoint = "$base/api/auth/oauth2/token"
                    userInfoEndpoint = "$base/api/auth/oauth2/userinfo"
                    revocationEndpoint = "$base/api/auth/oauth2/revoke"
                }
                this.clientId = clientId
                this.scope = scope
                this.redirectUri = redirectUri
                this.codeChallengeMethod = CodeChallengeMethod.S256
                this.disableNonce = true
            }
        return DefaultOpenIdConnectClient(httpClient = httpClient, config = config)
    }
}
