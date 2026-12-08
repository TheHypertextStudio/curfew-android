package studio.hypertext.curfew.sync

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import studio.hypertext.curfew.account.DeviceProofAuthException
import studio.hypertext.curfew.account.TokenRefreshResult

/**
 * Verifies [CurfewAuthenticatedClient] DPoP header signing, missing-token handling, bounded
 * conditional body reads, and single-flight 401/403 refresh-and-retry behavior.
 */
class CurfewAuthenticatedClientTest {
    @Test
    fun refreshesOnceOnEndpointUnauthorizedAndReplaysWithNewProof() =
        runBlocking {
            var currentToken = "expired-token"
            var refreshCalls = 0
            val seenAuthHeaders = mutableListOf<String?>()
            val seenProofHeaders = mutableListOf<String?>()
            val seenDeviceHeaders = mutableListOf<String?>()
            val engine =
                MockEngine { request ->
                    seenAuthHeaders += request.headers[HttpHeaders.Authorization]
                    seenProofHeaders += request.headers["DPoP"]
                    seenDeviceHeaders += request.headers["x-curfew-device-id"]
                    if (seenAuthHeaders.size == 1) {
                        respond("", HttpStatusCode.Unauthorized)
                    } else {
                        respond(
                            content = """{"ok":true}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }
            val client =
                CurfewAuthenticatedClient(
                    httpClient = CurfewHttpClient.create(engine, retryBaseDelayMs = 1L),
                    readAccessToken = { currentToken },
                    refreshToken = { failed ->
                        refreshCalls += 1
                        assertEquals("expired-token", failed)
                        currentToken = "fresh-token"
                        TokenRefreshResult.Refreshed("fresh-token")
                    },
                    createProof = { token, method, url, _ -> "proof:$token:${method.value}:$url" },
                    deviceIdProvider = { "device-1" },
                )

            val response =
                client.execute(
                    method = HttpMethod.Get,
                    endpoint = "https://sync.thecurfew.app/sync/devices",
                    deviceIdHeaderName = "x-curfew-device-id",
                )

            assertEquals(200, response.statusCode)
            assertEquals("""{"ok":true}""", response.body)
            assertEquals("fresh-token", response.accessTokenUsed)
            assertEquals(1, refreshCalls)
            assertEquals(listOf("Bearer expired-token", "Bearer fresh-token"), seenAuthHeaders)
            assertEquals(
                listOf(
                    "proof:expired-token:GET:https://sync.thecurfew.app/sync/devices",
                    "proof:fresh-token:GET:https://sync.thecurfew.app/sync/devices",
                ),
                seenProofHeaders,
            )
            assertEquals(listOf("device-1", "device-1"), seenDeviceHeaders)
        }

    @Test
    fun recoversWhenDeviceProofChallengeReturnsUnauthorized() =
        runBlocking {
            val engine =
                MockEngine {
                    respond("accepted", HttpStatusCode.Created)
                }
            val client =
                CurfewAuthenticatedClient(
                    httpClient = CurfewHttpClient.create(engine, retryBaseDelayMs = 1L),
                    readAccessToken = { "stale-token" },
                    refreshToken = { TokenRefreshResult.Refreshed("fresh-token") },
                    createProof = { token, _, _, _ ->
                        if (token == "stale-token") throw DeviceProofAuthException(401)
                        "proof:$token"
                    },
                    deviceIdProvider = { "device-2" },
                )

            val response =
                client.execute(
                    method = HttpMethod.Post,
                    endpoint = "https://sync.thecurfew.app/sync/wake/status",
                    jsonBody = """{"statusVersion":1}""",
                )

            assertEquals(201, response.statusCode)
            assertEquals("accepted", response.body)
            assertEquals("fresh-token", response.accessTokenUsed)
            assertEquals(1, engine.requestHistory.size)
        }

    @Test
    fun skipsSecondAttemptWhenRefreshIsRejectedAndReadsConfiguredConflictBody() =
        runBlocking {
            var refreshAttempts = 0
            val rejectedEngine =
                MockEngine {
                    respond("denied", HttpStatusCode.Forbidden)
                }
            val rejectedClient =
                CurfewAuthenticatedClient(
                    httpClient = CurfewHttpClient.create(rejectedEngine, retryBaseDelayMs = 1L),
                    readAccessToken = { "bad-token" },
                    refreshToken = {
                        refreshAttempts += 1
                        TokenRefreshResult.Rejected(400)
                    },
                    createProof = { token, _, _, _ -> "proof:$token" },
                    deviceIdProvider = { "device-3" },
                )

            val forbidden =
                rejectedClient.execute(
                    method = HttpMethod.Get,
                    endpoint = "https://sync.thecurfew.app/sync/wake/status",
                )
            assertEquals(403, forbidden.statusCode)
            assertEquals("", forbidden.body)
            assertEquals(1, refreshAttempts)
            assertEquals(1, rejectedEngine.requestHistory.size)

            val conflictEngine =
                MockEngine {
                    respond("""{"current":{"statusVersion":2}}""", HttpStatusCode.Conflict)
                }
            val conflictClient =
                CurfewAuthenticatedClient(
                    httpClient = CurfewHttpClient.create(conflictEngine, retryBaseDelayMs = 1L),
                    readAccessToken = { "good-token" },
                    refreshToken = { TokenRefreshResult.MissingCredentials },
                    createProof = { token, _, _, _ -> "proof:$token" },
                    deviceIdProvider = { "device-4" },
                )
            val conflict =
                conflictClient.execute(
                    method = HttpMethod.Post,
                    endpoint = "https://sync.thecurfew.app/sync/wake/status",
                    jsonBody = """{"statusVersion":1}""",
                    readBodyOnStatuses = setOf(409),
                )
            assertEquals(409, conflict.statusCode)
            assertEquals("""{"current":{"statusVersion":2}}""", conflict.body)
        }

    @Test
    fun throwsMissingAccessTokenWhenCredentialsAreAbsent() {
        val client =
            CurfewAuthenticatedClient(
                httpClient = CurfewHttpClient.create(MockEngine { respond("", HttpStatusCode.OK) }),
                readAccessToken = { null },
                refreshToken = { TokenRefreshResult.MissingCredentials },
                createProof = { _, _, _, _ -> "unused" },
                deviceIdProvider = { "device-5" },
            )

        assertThrows(MissingAccessTokenException::class.java) {
            runBlocking {
                client.execute(HttpMethod.Get, "https://sync.thecurfew.app/sync/devices")
            }
        }
    }

    @Test
    fun sendsIfNoneMatchAndPreservesEtagOnNotModified() =
        runBlocking {
            val seenIfNoneMatch = mutableListOf<String?>()
            val engine =
                MockEngine { request ->
                    seenIfNoneMatch += request.headers[HttpHeaders.IfNoneMatch]
                    respond(
                        content = "",
                        status = HttpStatusCode.NotModified,
                        headers = headersOf(HttpHeaders.ETag, "\"v42\""),
                    )
                }
            val client =
                CurfewAuthenticatedClient(
                    httpClient = CurfewHttpClient.create(engine, retryBaseDelayMs = 1L),
                    readAccessToken = { "good-token" },
                    refreshToken = { TokenRefreshResult.MissingCredentials },
                    createProof = { token, _, _, _ -> "proof:$token" },
                    deviceIdProvider = { "device-6" },
                )

            val response =
                client.execute(
                    method = HttpMethod.Get,
                    endpoint = "https://sync.thecurfew.app/sync/wake/status",
                    ifNoneMatch = "\"v41\"",
                )
            assertEquals(304, response.statusCode)
            assertEquals("", response.body)
            assertEquals("\"v42\"", response.etag)
            assertNull(response.problemDetails)

            client.execute(
                method = HttpMethod.Get,
                endpoint = "https://sync.thecurfew.app/sync/wake/status",
                ifNoneMatch = "   ",
            )
            assertEquals(listOf("\"v41\"", null), seenIfNoneMatch)
        }

    @Test
    fun decodesProblemDetailsWithoutLeakingBodyUnlessRequested() =
        runBlocking {
            val problemJson =
                """
                {
                  "type": "https://thecurfew.app/problems/device-revoked",
                  "title": "Device revoked",
                  "status": 403,
                  "detail": "Enroll this device again to resume sync.",
                  "error": "device_revoked"
                }
                """.trimIndent()
            val engine =
                MockEngine {
                    respond(
                        content = problemJson,
                        status = HttpStatusCode.Forbidden,
                        headers = headersOf(HttpHeaders.ContentType, "application/problem+json; charset=utf-8"),
                    )
                }
            val client =
                CurfewAuthenticatedClient(
                    httpClient = CurfewHttpClient.create(engine, retryBaseDelayMs = 1L),
                    readAccessToken = { "token-1" },
                    refreshToken = { TokenRefreshResult.Rejected(401) },
                    createProof = { token, _, _, _ -> "proof:$token" },
                    deviceIdProvider = { "device-7" },
                )

            val hiddenBodyResponse =
                client.execute(
                    method = HttpMethod.Get,
                    endpoint = "https://sync.thecurfew.app/sync/wake/status",
                )
            assertEquals(403, hiddenBodyResponse.statusCode)
            assertEquals("", hiddenBodyResponse.body)
            assertEquals("Device revoked", hiddenBodyResponse.problemDetails?.title)
            assertEquals("device_revoked", hiddenBodyResponse.problemDetails?.error)
            assertEquals(403, hiddenBodyResponse.problemDetails?.status)

            val visibleBodyResponse =
                client.execute(
                    method = HttpMethod.Get,
                    endpoint = "https://sync.thecurfew.app/sync/wake/status",
                    readBodyOnStatuses = setOf(403),
                )
            assertEquals(problemJson, visibleBodyResponse.body)
            assertEquals("Enroll this device again to resume sync.", visibleBodyResponse.problemDetails?.detail)
        }
}
