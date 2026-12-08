package studio.hypertext.curfew.config

import studio.hypertext.curfew.BuildConfig
import java.net.URI

/** First-party authorities from curfew/deployment/environments.json, populated from Gradle BuildConfig. */
object ProductionServices {
    internal const val CANONICAL_PRODUCTION_ACCOUNT_ORIGIN = "https://account.thecurfew.app"
    internal const val CANONICAL_PRODUCTION_SYNC_ORIGIN = "https://sync.thecurfew.app"

    val ENVIRONMENT: String = BuildConfig.CURFEW_ENVIRONMENT
    val IS_STAGING: Boolean = ENVIRONMENT == "staging"
    val ACCOUNT_ORIGIN: String = BuildConfig.ACCOUNT_ORIGIN
    val SYNC_ORIGIN: String = BuildConfig.SYNC_ORIGIN
    val ACCOUNT_PORTAL: String = BuildConfig.ACCOUNT_PORTAL_URL
    val SYNC_SOCKET_ORIGIN: String = BuildConfig.SYNC_SOCKET_ORIGIN
    val OAUTH_CLIENT_CACHE_KEY: String = "oauth:dynamic-client-id:$ACCOUNT_ORIGIN"

    val ACCESS_TOKEN_KEY: String = "account:access-token:$ACCOUNT_ORIGIN"
    val REFRESH_TOKEN_KEY: String = "account:refresh-token:$ACCOUNT_ORIGIN"
    val ROOT_KEY: String = "account:root-key:$ACCOUNT_ORIGIN"
    val PENDING_RECOVERY_KEY: String = "account:pending-recovery-key:$ACCOUNT_ORIGIN"

    private val syncAuthority: String = requireNotNull(URI(SYNC_ORIGIN).rawAuthority)

    fun isAccountIssuer(endpoint: URI): Boolean = endpoint.toASCIIString() == ACCOUNT_ORIGIN

    fun isSyncRequest(endpoint: URI): Boolean = hasSyncAuthority(endpoint, "https")

    fun isSyncSocket(endpoint: URI): Boolean = hasSyncAuthority(endpoint, "wss")

    private fun hasSyncAuthority(
        endpoint: URI,
        scheme: String,
    ): Boolean =
        endpoint.scheme == scheme &&
            endpoint.rawAuthority == syncAuthority &&
            endpoint.rawFragment == null &&
            endpoint.rawPath.orEmpty().startsWith("/")
}
