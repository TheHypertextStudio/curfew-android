package studio.hypertext.curfew.account

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.account.system.InMemorySecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.io.IOException

/**
 * Verifies [OAuthTokenRefresher] single-flight dedup, crash-safe refresh-token rotation order,
 * RFC 8707 `resource` parameter preservation with `oidc-core`, rejection flagging
 * (`reauthRequired`), and transient failure preservation.
 */
class OAuthTokenRefresherTest {
    @Test
    fun persistsRotatedRefreshTokenStrictlyBeforeNewAccessToken() =
        runBlocking {
            val writeOrder = mutableListOf<String>()
            val baseSecrets =
                InMemorySecretStore().apply {
                    put(CLIENT_KEY, "client-1".toByteArray())
                    put(ACCESS_KEY, "expired-access".toByteArray())
                    put(REFRESH_KEY, "refresh-v1".toByteArray())
                }
            val recordingStore = RecordingSecretStore(baseSecrets, writeOrder)
            var reauthFlag: Boolean? = null
            val mockEngine =
                MockEngine { request ->
                    val form = (request.body as? FormDataContent)?.formData
                    assertEquals("refresh_token", form?.get("grant_type"))
                    assertEquals("refresh-v1", form?.get("refresh_token"))
                    assertEquals("client-1", form?.get("client_id"))
                    assertEquals("https://sync.thecurfew.app", form?.get("resource"))
                    respond(
                        content = """{"token_type":"Bearer","access_token":"access-v2","refresh_token":"refresh-v2"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }

            val refresher =
                OAuthTokenRefresher(
                    secrets = recordingStore,
                    setReauthRequired = { reauthFlag = it },
                    accountOrigin = "https://account.thecurfew.app",
                    syncOrigin = "https://sync.thecurfew.app",
                    clientIdKey = CLIENT_KEY,
                    accessTokenKey = ACCESS_KEY,
                    refreshTokenKey = REFRESH_KEY,
                    httpClient = CurfewHttpClient.create(mockEngine),
                )

            val result = refresher.refresh("expired-access")

            assertEquals(TokenRefreshResult.Refreshed("access-v2"), result)
            assertEquals(listOf(REFRESH_KEY, ACCESS_KEY), writeOrder)
            assertEquals("refresh-v2", baseSecrets.get(REFRESH_KEY)?.toString(Charsets.UTF_8))
            assertEquals("access-v2", baseSecrets.get(ACCESS_KEY)?.toString(Charsets.UTF_8))
            assertEquals(false, reauthFlag)
        }

    @Test
    fun returnsNewerStoredAccessTokenWithoutCallingBackendWhenAlreadyRotated() =
        runBlocking {
            val secrets =
                InMemorySecretStore().apply {
                    put(CLIENT_KEY, "client-1".toByteArray())
                    put(ACCESS_KEY, "fresh-access-from-peer-worker".toByteArray())
                    put(REFRESH_KEY, "refresh-v2".toByteArray())
                }
            var httpCalls = 0
            val mockEngine =
                MockEngine {
                    httpCalls++
                    error("should not hit network when access token already rotated")
                }
            val refresher =
                OAuthTokenRefresher(
                    secrets = secrets,
                    setReauthRequired = {},
                    clientIdKey = CLIENT_KEY,
                    accessTokenKey = ACCESS_KEY,
                    refreshTokenKey = REFRESH_KEY,
                    httpClient = CurfewHttpClient.create(mockEngine),
                )

            val result = refresher.refresh(failedAccessToken = "older-expired-access")

            assertEquals(TokenRefreshResult.Refreshed("fresh-access-from-peer-worker"), result)
            assertEquals(0, httpCalls)
        }

    @Test
    fun setsReauthRequiredWhenServerRejectsRefreshToken() =
        runBlocking {
            val secrets =
                InMemorySecretStore().apply {
                    put(CLIENT_KEY, "client-1".toByteArray())
                    put(ACCESS_KEY, "expired-access".toByteArray())
                    put(REFRESH_KEY, "revoked-refresh".toByteArray())
                }
            var reauthRequired = false
            val mockEngine =
                MockEngine {
                    respond(
                        content = """{"error":"invalid_grant"}""",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            val refresher =
                OAuthTokenRefresher(
                    secrets = secrets,
                    setReauthRequired = { reauthRequired = it },
                    clientIdKey = CLIENT_KEY,
                    accessTokenKey = ACCESS_KEY,
                    refreshTokenKey = REFRESH_KEY,
                    httpClient = CurfewHttpClient.create(mockEngine),
                )

            val result = refresher.refresh("expired-access")

            assertEquals(TokenRefreshResult.Rejected(401), result)
            assertTrue(reauthRequired)
        }

    @Test
    fun treatsNetworkErrorsAsTransientWithoutRequiringReauth() =
        runBlocking {
            val secrets =
                InMemorySecretStore().apply {
                    put(CLIENT_KEY, "client-1".toByteArray())
                    put(ACCESS_KEY, "expired-access".toByteArray())
                    put(REFRESH_KEY, "refresh-v1".toByteArray())
                }
            var reauthRequired = false
            val mockEngine = MockEngine { throw IOException("offline") }
            val refresher =
                OAuthTokenRefresher(
                    secrets = secrets,
                    setReauthRequired = { reauthRequired = it },
                    clientIdKey = CLIENT_KEY,
                    accessTokenKey = ACCESS_KEY,
                    refreshTokenKey = REFRESH_KEY,
                    httpClient = CurfewHttpClient.create(mockEngine),
                )

            val result = refresher.refresh("expired-access")

            assertEquals(TokenRefreshResult.TransientFailure, result)
            assertFalse(reauthRequired)
        }

    private companion object {
        const val CLIENT_KEY = "test:client"
        const val ACCESS_KEY = "test:access"
        const val REFRESH_KEY = "test:refresh"
    }
}

/** Secret store wrapper that records write identifier order for rotation ordering assertions. */
private class RecordingSecretStore(
    private val delegate: InMemorySecretStore,
    private val writeOrder: MutableList<String>,
) : studio.hypertext.curfew.security.SecretStore by delegate {
    override fun put(
        identifier: String,
        secret: ByteArray,
    ) {
        writeOrder += identifier
        delegate.put(identifier, secret)
    }
}
