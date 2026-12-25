package studio.hypertext.curfew.docket

import io.ktor.client.HttpClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import studio.hypertext.curfew.enforcement.DocketActiveWorkReader
import studio.hypertext.curfew.security.SecretStore

/**
 * Owns the phone's Docket connection: the registered client, the pending browser request, the
 * token pair, and the MCP client that reads active work. Tokens live in the Keystore-backed
 * [secrets], never in DataStore. The secret identifiers are persisted, so renaming one
 * disconnects every phone that saved it.
 *
 * Refresh happens when the access token is within [REFRESH_SKEW_MS] of expiry, and once more
 * after a 401. A refresh that Docket rejects clears the tokens, which turns the Docket source off
 * until the owner connects again.
 */
class DocketConnection(
    private val secrets: SecretStore,
    httpClient: HttpClient,
    private val endpoints: DocketEndpoints = DocketEndpoints.current,
    private val now: () -> Long = System::currentTimeMillis,
) : DocketActiveWorkReader {
    private val oauth = DocketOAuthClient(httpClient, endpoints)
    private val mcp = DocketMcpClient(httpClient, endpoints.mcpResource)
    private val tokenLock = Mutex()

    override suspend fun isConnected(): Boolean = secrets.get(REFRESH_TOKEN) != null

    /**
     * Registers a client if needed (or when the stored registration belongs to an older redirect
     * URI), saves the PKCE verifier under a fresh state, and returns the authorization URL for the
     * caller to open in a browser tab.
     */
    suspend fun beginConnect(): String {
        val redirect = DocketAuthorization.redirectUri(endpoints)
        val registeredRedirect = secrets.get(CLIENT_REDIRECT_URI)?.decodeToString()
        val clientId =
            secrets.get(CLIENT_ID)?.decodeToString()?.takeIf { registeredRedirect == redirect }
                ?: oauth.register(redirect).also {
                    secrets.put(CLIENT_ID, it.toByteArray())
                    secrets.put(CLIENT_REDIRECT_URI, redirect.toByteArray())
                }
        val request = DocketAuthorization.create(endpoints, clientId)
        secrets.put(PENDING, "${request.state}\n${request.verifier}".toByteArray())
        return request.url
    }

    /** Completes the browser return [callbackUrl]; the pending request is consumed even on failure. */
    suspend fun completeConnect(callbackUrl: String) {
        val pending =
            secrets.get(PENDING)?.decodeToString()?.split("\n")
                ?: throw DocketProtocolException("No Docket sign-in is pending")
        secrets.delete(PENDING)
        val (state, verifier) = pending
        val clientId =
            secrets.get(CLIENT_ID)?.decodeToString() ?: throw DocketProtocolException("Docket client is not registered")
        val code = DocketAuthorization.authorizationCode(callbackUrl, endpoints, state)
        val request = DocketAuthorizationRequest("", state, verifier, DocketAuthorization.redirectUri(endpoints))
        save(oauth.exchange(code, request, clientId, now()))
        mcp.reset()
    }

    /** Forgets the tokens and MCP session; the registered client ID is kept for the next connect. */
    suspend fun disconnect() {
        listOf(ACCESS_TOKEN, REFRESH_TOKEN, EXPIRES_AT, PENDING).forEach(secrets::delete)
        mcp.reset()
    }

    /** True when [url] is a Docket callback for this build. */
    fun isCallback(url: String): Boolean = DocketAuthorization.isCallback(url, endpoints)

    override suspend fun readActiveWork(): DocketActiveWork {
        val token = validAccessToken(forceRefresh = false)
        return try {
            mcp.readActiveWork(token)
        } catch (_: DocketUnauthorizedException) {
            mcp.readActiveWork(validAccessToken(forceRefresh = true))
        }
    }

    private suspend fun validAccessToken(forceRefresh: Boolean): String =
        tokenLock.withLock {
            val access = secrets.get(ACCESS_TOKEN)?.decodeToString()
            val expiresAt = secrets.get(EXPIRES_AT)?.decodeToString()?.toLongOrNull() ?: 0L
            if (!forceRefresh && access != null && expiresAt > now() + REFRESH_SKEW_MS) return@withLock access
            val refresh = secrets.get(REFRESH_TOKEN)?.decodeToString() ?: throw DocketUnauthorizedException()
            val clientId = secrets.get(CLIENT_ID)?.decodeToString() ?: throw DocketUnauthorizedException()
            val tokens =
                try {
                    oauth.refresh(refresh, clientId, now())
                } catch (error: DocketUnauthorizedException) {
                    listOf(ACCESS_TOKEN, REFRESH_TOKEN, EXPIRES_AT).forEach(secrets::delete)
                    throw error
                }
            save(tokens)
            tokens.accessToken
        }

    private fun save(tokens: DocketTokens) {
        secrets.put(ACCESS_TOKEN, tokens.accessToken.toByteArray())
        secrets.put(REFRESH_TOKEN, tokens.refreshToken.toByteArray())
        secrets.put(EXPIRES_AT, tokens.expiresAtEpochMs.toString().toByteArray())
    }

    private companion object {
        const val CLIENT_ID = "docket:client-id"
        const val CLIENT_REDIRECT_URI = "docket:client-redirect-uri"
        const val ACCESS_TOKEN = "docket:access-token"
        const val REFRESH_TOKEN = "docket:refresh-token"
        const val EXPIRES_AT = "docket:expires-at"
        const val PENDING = "docket:pending-authorization"
        const val REFRESH_SKEW_MS = 30_000L
    }
}
