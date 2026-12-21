package studio.hypertext.curfew.account

import studio.hypertext.curfew.config.ProductionServices
import java.net.URI

/**
 * Single source for the verified HTTPS App Link OAuth redirect used by the browser, token
 * exchange, and launch parsing (RFC 8252 Section 7.2). Match the raw authority and path exactly
 * so a lookalike host, port, or encoded path cannot be mistaken for this callback.
 */
internal object AccountOAuthRedirect {
    private const val SCHEME = "https"
    private val AUTHORITY = requireNotNull(URI(ProductionServices.ACCOUNT_ORIGIN).rawAuthority)
    internal const val PATH = "/oauth/callback/native/android"
    val URL = "$SCHEME://$AUTHORITY$PATH"

    fun matches(uri: URI): Boolean = uri.scheme == SCHEME && uri.rawAuthority == AUTHORITY && uri.rawPath == PATH
}
