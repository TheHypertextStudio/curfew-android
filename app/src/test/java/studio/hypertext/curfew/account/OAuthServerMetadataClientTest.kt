package studio.hypertext.curfew.account

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.io.IOException

/**
 * Verifies RFC 8414 [OAuthServerMetadataClient] discovery, issuer validation, 1-hour in-memory
 * caching, Curfew endpoint fallbacks, and cancellation propagation.
 */
class OAuthServerMetadataClientTest {
    @Test
    fun fetchesValidatedMetadataAndCachesForOneHour() =
        runBlocking {
            var nowMillis = 1_000L
            var requests = 0
            val engine =
                MockEngine { request ->
                    requests += 1
                    assertEquals(
                        "https://account.thecurfew.app/.well-known/oauth-authorization-server",
                        request.url.toString(),
                    )
                    respond(
                        content =
                            """
                            {
                              "issuer": "https://account.thecurfew.app/",
                              "authorization_endpoint": "https://account.thecurfew.app/oauth/authorize",
                              "token_endpoint": "https://account.thecurfew.app/oauth/token",
                              "userinfo_endpoint": "https://account.thecurfew.app/oauth/userinfo",
                              "revocation_endpoint": "https://account.thecurfew.app/oauth/revoke",
                              "registration_endpoint": "https://account.thecurfew.app/oauth/register"
                            }
                            """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            val client =
                OAuthServerMetadataClient(
                    httpClient = CurfewHttpClient.create(engine, retryBaseDelayMs = 1L),
                    clockMillis = { nowMillis },
                    ioDispatcher = Dispatchers.Unconfined,
                )

            val first = client.fetchOrFallback("https://account.thecurfew.app/")
            assertEquals("https://account.thecurfew.app", first.issuer)
            assertEquals("https://account.thecurfew.app/oauth/authorize", first.authorizationEndpoint)
            assertEquals("https://account.thecurfew.app/oauth/token", first.tokenEndpoint)
            assertEquals("https://account.thecurfew.app/oauth/userinfo", first.userinfoEndpoint)
            assertEquals("https://account.thecurfew.app/oauth/revoke", first.revocationEndpoint)
            assertEquals("https://account.thecurfew.app/oauth/register", first.registrationEndpoint)
            assertEquals(1, requests)

            nowMillis += OAuthServerMetadataClient.CACHE_TTL_MILLIS - 1L
            client.fetchOrFallback("https://account.thecurfew.app")
            assertEquals(1, requests)

            nowMillis += 1L
            client.fetchOrFallback("https://account.thecurfew.app")
            assertEquals(2, requests)
        }

    @Test
    fun rejectsIssuerMismatchAndFallsBackToCurfewDefaults() =
        runBlocking {
            val mismatchEngine =
                MockEngine {
                    respond(
                        content =
                            """
                            {
                              "issuer": "https://evil.example",
                              "authorization_endpoint": "https://evil.example/authorize",
                              "token_endpoint": "https://evil.example/token"
                            }
                            """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            val mismatchClient =
                OAuthServerMetadataClient(
                    httpClient = CurfewHttpClient.create(mismatchEngine, retryBaseDelayMs = 1L),
                    ioDispatcher = Dispatchers.Unconfined,
                )

            assertThrows(IllegalStateException::class.java) {
                runBlocking { mismatchClient.fetch("https://account.thecurfew.app") }
            }

            val fallback = mismatchClient.fetchOrFallback("https://account.thecurfew.app/")
            assertEquals("https://account.thecurfew.app", fallback.issuer)
            assertEquals(
                "https://account.thecurfew.app/api/auth/oauth2/authorize",
                fallback.authorizationEndpoint,
            )
            assertEquals(
                "https://account.thecurfew.app/api/auth/oauth2/token",
                fallback.tokenEndpoint,
            )
            assertEquals(
                "https://account.thecurfew.app/api/auth/oauth2/userinfo",
                fallback.userinfoEndpoint,
            )
            assertEquals(
                "https://account.thecurfew.app/api/auth/oauth2/revoke",
                fallback.revocationEndpoint,
            )
        }

    @Test
    fun fallsBackOnHttpOrTransportFailureAndRethrowsCancellation() =
        runBlocking {
            val serverErrorClient =
                OAuthServerMetadataClient(
                    httpClient =
                        CurfewHttpClient.create(
                            MockEngine { respond("unavailable", HttpStatusCode.ServiceUnavailable) },
                            retryBaseDelayMs = 1L,
                        ),
                    ioDispatcher = Dispatchers.Unconfined,
                )
            val fromHttpError = serverErrorClient.fetchOrFallback("https://account-staging.thecurfew.app")
            assertEquals(
                "https://account-staging.thecurfew.app/api/auth/oauth2/authorize",
                fromHttpError.authorizationEndpoint,
            )

            val networkErrorClient =
                OAuthServerMetadataClient(
                    httpClient =
                        CurfewHttpClient.create(
                            MockEngine { throw IOException("offline") },
                            retryBaseDelayMs = 1L,
                        ),
                    ioDispatcher = Dispatchers.Unconfined,
                )
            val fromNetworkError = networkErrorClient.fetchOrFallback("https://account-staging.thecurfew.app")
            assertEquals(
                "https://account-staging.thecurfew.app/api/auth/oauth2/token",
                fromNetworkError.tokenEndpoint,
            )

            val cancellingClient =
                OAuthServerMetadataClient(
                    httpClient =
                        CurfewHttpClient.create(
                            MockEngine { throw CancellationException("cancelled") },
                            retryBaseDelayMs = 1L,
                        ),
                    ioDispatcher = Dispatchers.Unconfined,
                )
            assertThrows(CancellationException::class.java) {
                runBlocking { cancellingClient.fetchOrFallback("https://account.thecurfew.app") }
            }
            Unit
        }
}
