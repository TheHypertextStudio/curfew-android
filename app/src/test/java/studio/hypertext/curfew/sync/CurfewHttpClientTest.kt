package studio.hypertext.curfew.sync

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Verifies [CurfewHttpClient] User-Agent stamping, strict non-redirect handling, idempotent retry
 * boundaries (avoiding duplicate non-challenge DPoP/POST mutations), and bounded body reads.
 */
class CurfewHttpClientTest {
    @Test
    fun attachesFirstPartyUserAgentAndRejectsFollowingRedirects() =
        runBlocking {
            var seenUserAgent: String? = null
            val engine =
                MockEngine { request ->
                    seenUserAgent = request.headers[HttpHeaders.UserAgent]
                    respond(
                        content = "",
                        status = HttpStatusCode.Found,
                        headers = headersOf(HttpHeaders.Location, "https://evil.example/steal"),
                    )
                }
            val client = CurfewHttpClient.create(engine, retryBaseDelayMs = 1L)

            val response = client.get("https://sync.thecurfew.app/sync/wake/status")

            assertEquals(CurfewHttpClient.USER_AGENT, seenUserAgent)
            assertEquals(302, response.status.value)
            assertEquals(1, engine.requestHistory.size)
        }

    @Test
    fun retriesUnsignedGetAndDeviceProofChallengeOnServerErrors() =
        runBlocking {
            var getAttempts = 0
            val getEngine =
                MockEngine {
                    getAttempts += 1
                    if (getAttempts < 3) {
                        respond("unavailable", HttpStatusCode.ServiceUnavailable)
                    } else {
                        respond("ok", HttpStatusCode.OK)
                    }
                }
            val getClient = CurfewHttpClient.create(getEngine, retryBaseDelayMs = 1L)
            val getResponse = getClient.get("https://sync.thecurfew.app/health")
            assertEquals(200, getResponse.status.value)
            assertEquals(3, getAttempts)

            var challengeAttempts = 0
            val challengeEngine =
                MockEngine {
                    challengeAttempts += 1
                    if (challengeAttempts == 1) {
                        throw IOException("reset")
                    }
                    respond("""{"coordinatorNonce":"n1"}""", HttpStatusCode.OK)
                }
            val challengeClient = CurfewHttpClient.create(challengeEngine, retryBaseDelayMs = 1L)
            val challengeResponse =
                challengeClient.post("https://sync.thecurfew.app/sync/device-proof/challenge")
            assertEquals(200, challengeResponse.status.value)
            assertEquals(2, challengeAttempts)
        }

    @Test
    fun skipsServerRetryForDpopSignedRequestsAndNonChallengePosts() =
        runBlocking {
            var dpopGetAttempts = 0
            val dpopEngine =
                MockEngine {
                    dpopGetAttempts += 1
                    respond("bad gateway", HttpStatusCode.BadGateway)
                }
            val dpopClient = CurfewHttpClient.create(dpopEngine, retryBaseDelayMs = 1L)
            val dpopResponse =
                dpopClient.get("https://sync.thecurfew.app/sync/wake/status") {
                    header("DPoP", "single-use-proof")
                }
            assertEquals(502, dpopResponse.status.value)
            assertEquals(1, dpopGetAttempts)

            var postAttempts = 0
            val postEngine =
                MockEngine {
                    postAttempts += 1
                    respond("error", HttpStatusCode.ServiceUnavailable)
                }
            val postClient = CurfewHttpClient.create(postEngine, retryBaseDelayMs = 1L)
            val postResponse = postClient.post("https://sync.thecurfew.app/sync/records")
            assertEquals(503, postResponse.status.value)
            assertEquals(1, postAttempts)
        }

    @Test
    fun retriesIdempotentPutOnTransportErrorAndEnforcesBoundedBodyLimit() =
        runBlocking {
            var putAttempts = 0
            val putEngine =
                MockEngine {
                    putAttempts += 1
                    if (putAttempts == 1) {
                        throw IOException("socket closed")
                    }
                    respond("12345", HttpStatusCode.OK)
                }
            val client = CurfewHttpClient.create(putEngine, retryBaseDelayMs = 1L)
            val response = client.put("https://sync.thecurfew.app/sync/e2ee/recovery-envelope")
            assertEquals(2, putAttempts)
            assertEquals("12345", response.readBoundedBody(maxBytes = 5))

            val oversizedResponse = client.put("https://sync.thecurfew.app/sync/e2ee/recovery-envelope")
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { oversizedResponse.readBoundedBody(maxBytes = 4) }
            }
            Unit
        }

    @Test
    fun retriesUnsignedGetOn429WithClampedRetryAfter() =
        runBlocking {
            var attempts = 0
            val fixedNow = Instant.parse("2026-12-08T12:00:00Z")
            val engine =
                MockEngine {
                    attempts += 1
                    if (attempts == 1) {
                        respond(
                            content = "rate limited",
                            status = HttpStatusCode.TooManyRequests,
                            headers = headersOf(HttpHeaders.RetryAfter, "Tue, 08 Dec 2026 12:00:05 GMT"),
                        )
                    } else {
                        respond("ok", HttpStatusCode.OK)
                    }
                }
            val client =
                CurfewHttpClient.create(
                    engine = engine,
                    retryBaseDelayMs = 1L,
                    maxRetryDelayMs = 20L,
                    now = { fixedNow },
                )

            val response = client.get("https://sync.thecurfew.app/health")
            assertEquals(200, response.status.value)
            assertEquals(2, attempts)
        }

    @Test
    fun neverRetriesASingleUseDeviceProofOn429() =
        runBlocking {
            var dpop429Attempts = 0
            val dpopClient =
                CurfewHttpClient.create(
                    engine =
                        MockEngine {
                            dpop429Attempts += 1
                            respond("slow down", HttpStatusCode.TooManyRequests)
                        },
                    retryBaseDelayMs = 1L,
                )
            val dpopResponse =
                dpopClient.get("https://sync.thecurfew.app/sync/wake/status") {
                    header("DPoP", "single-use-proof")
                }
            assertEquals(429, dpopResponse.status.value)
            assertEquals(1, dpop429Attempts)
        }

    @Test
    fun retriesDeviceProofChallengeOn429() =
        runBlocking {
            var challenge429Attempts = 0
            val challengeClient =
                CurfewHttpClient.create(
                    engine =
                        MockEngine {
                            challenge429Attempts += 1
                            if (challenge429Attempts == 1) {
                                respond(
                                    content = "rate limited",
                                    status = HttpStatusCode.TooManyRequests,
                                    headers = headersOf(HttpHeaders.RetryAfter, "1"),
                                )
                            } else {
                                respond("""{"coordinatorNonce":"n2"}""", HttpStatusCode.OK)
                            }
                        },
                    retryBaseDelayMs = 1L,
                    maxRetryDelayMs = 20L,
                )
            val challengeResponse =
                challengeClient.post("https://sync.thecurfew.app/sync/device-proof/challenge")
            assertEquals(200, challengeResponse.status.value)
            assertEquals(2, challenge429Attempts)
        }

    @Test
    fun parsesRfc9110RetryAfterDeltaSecondsAndImfFixdateWithClamping() {
        val fixedNow = Instant.parse("2026-12-08T12:00:00Z")

        assertEquals(0L, CurfewHttpClient.parseRetryAfterMillis("0", fixedNow, 2_000L))
        assertEquals(1_000L, CurfewHttpClient.parseRetryAfterMillis("1", fixedNow, 2_000L))
        assertEquals(2_000L, CurfewHttpClient.parseRetryAfterMillis("30", fixedNow, 2_000L))
        assertEquals(
            CurfewHttpClient.MAX_RETRY_DELAY_MILLIS,
            CurfewHttpClient.parseRetryAfterMillis("99999999999999999999", fixedNow),
        )
        assertNull(CurfewHttpClient.parseRetryAfterMillis("-5", fixedNow, 2_000L))
        assertNull(CurfewHttpClient.parseRetryAfterMillis("not-a-date", fixedNow, 2_000L))
        assertNull(CurfewHttpClient.parseRetryAfterMillis(null, fixedNow, 2_000L))

        assertEquals(
            1_500L,
            CurfewHttpClient
                .parseRetryAfterMillis("Tue, 08 Dec 2026 12:00:02 GMT", fixedNow.plus(500L.milliseconds), 5_000L),
        )
        assertEquals(
            2_000L,
            CurfewHttpClient.parseRetryAfterMillis("Tue, 08 Dec 2026 12:00:10 GMT", fixedNow, 2_000L),
        )
        assertEquals(
            0L,
            CurfewHttpClient.parseRetryAfterMillis("Tue, 08 Dec 2026 11:59:55 GMT", fixedNow, 2_000L),
        )
    }
}
