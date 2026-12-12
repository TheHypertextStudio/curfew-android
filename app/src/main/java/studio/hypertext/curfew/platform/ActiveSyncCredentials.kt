package studio.hypertext.curfew.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.account.DeviceProofAuthException
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.account.OAuthTokenRefresher
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.di.suspendRunCatching

/** The bearer token and device proof that open the foreground wake socket. */
internal class ActiveSyncCredentials(
    val token: String,
    val deviceId: String,
    val deviceProof: String,
)

/**
 * Signs a device proof for [canonicalUrl]. A rejected proof means the access token expired,
 * so it refreshes the token once and signs again. Returns null when neither attempt succeeds.
 */
internal suspend fun acquireActiveSyncCredentials(
    proofAuthenticator: NativeDeviceProofAuthenticator,
    tokenRefresher: OAuthTokenRefresher,
    accessToken: String,
    canonicalUrl: String,
): ActiveSyncCredentials? {
    val deviceId = withContext(Dispatchers.IO) { proofAuthenticator.deviceId() }
    val sign: suspend (String) -> String = { token ->
        withContext(Dispatchers.IO) {
            proofAuthenticator.proof(accessToken = token, method = "GET", canonicalUrl = canonicalUrl)
        }
    }
    return try {
        ActiveSyncCredentials(accessToken, deviceId, sign(accessToken))
    } catch (_: DeviceProofAuthException) {
        val refreshed = tokenRefresher.refresh(accessToken) as? TokenRefreshResult.Refreshed ?: return null
        val proof = suspendRunCatching { sign(refreshed.accessToken) }.getOrNull() ?: return null
        ActiveSyncCredentials(refreshed.accessToken, deviceId, proof)
    }
}
