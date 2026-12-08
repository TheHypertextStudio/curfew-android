package studio.hypertext.curfew.account

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import java.net.URI

/**
 * Starts the native account sign-in in a browser tab. It stores the PKCE verifier under the
 * request state and removes it when the matching callback consumes it.
 *
 * Uses [CustomTabsClient.getPackageName] per RFC 8252 to prefer a Custom Tabs-capable browser
 * and falls back to [Intent.ACTION_VIEW] when no Custom Tabs handler can launch the URI.
 */
class BrowserOAuthEnrollment(
    context: Context,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val hostContext = context
    private val secrets = AndroidKeystoreSecretStore(context)

    /**
     * Generates a PKCE enrollment request, persists its verifier keyed by OAuth state, and opens
     * the authorization URI in the preferred Custom Tabs browser on [mainDispatcher].
     */
    suspend fun begin(): OAuthEnrollmentRequest {
        check(canUseAccountSignIn(hostContext.packageName)) { "Account sign-in is unavailable in this test build." }
        val clientId = OAuthDynamicClientRegistrar(hostContext).registeredClientId()
        val request =
            OAuthEnrollmentRequest.create(
                issuer = URI(ProductionServices.ACCOUNT_ORIGIN),
                clientId = clientId,
                redirectUri = URI(AccountOAuthRedirect.URL),
            )
        secrets.put("oauth:${request.state}:verifier", request.codeVerifier.toByteArray())
        val authUri = request.authorizationUri.toASCIIString().toUri()
        val customTabsPackage = CustomTabsClient.getPackageName(hostContext, null)
        withContext(mainDispatcher) {
            try {
                val customTabsIntent =
                    CustomTabsIntent
                        .Builder()
                        .setShowTitle(true)
                        .build()
                if (customTabsPackage != null) {
                    customTabsIntent.intent.setPackage(customTabsPackage)
                }
                customTabsIntent.launchUrl(hostContext, authUri)
            } catch (_: ActivityNotFoundException) {
                hostContext.startActivity(Intent(Intent.ACTION_VIEW, authUri))
            }
        }
        return request
    }

    /** Returns and deletes the stored PKCE verifier associated with [state], or `null` if absent. */
    fun consumeVerifier(state: String): String? {
        val identifier = "oauth:$state:verifier"
        val verifier = secrets.get(identifier)?.toString(Charsets.UTF_8)
        secrets.delete(identifier)
        return verifier
    }
}
