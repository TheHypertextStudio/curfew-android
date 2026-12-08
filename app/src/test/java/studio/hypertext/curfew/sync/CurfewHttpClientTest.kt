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
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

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
                    respond("""{"nonce":"n1"}""", HttpStatusCode.OK)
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
}
