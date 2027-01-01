package studio.hypertext.curfew.sync

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.RemoteCommandResultStage

/** Verifies exact HTTP paths, Cache-Control parsing, and wire omission rules for [CurfewRemoteCommandClient]. */
class CurfewRemoteCommandClientTest {
    private val keyPair = generateRecordKeys()

    @Test
    fun parsesCacheControlMaxAgeWithBounds() {
        assertEquals(300L, CurfewRemoteCommandClient.parseCacheControlMaxAge(null))
        assertEquals(
            300L,
            CurfewRemoteCommandClient.parseCacheControlMaxAge("public, max-age=300, stale-while-revalidate=3600"),
        )
        assertEquals(30L, CurfewRemoteCommandClient.parseCacheControlMaxAge("max-age=5"))
        assertEquals(3_600L, CurfewRemoteCommandClient.parseCacheControlMaxAge("max-age=86400"))
        assertEquals(30L, CurfewRemoteCommandClient.parseCacheControlMaxAge("no-store"))
    }

    @Test
    fun hitsExactCoordinatorPathsAndOmitsNullVariantFieldsInResultPayload() =
        runBlocking {
            val seen = mutableListOf<Pair<HttpMethod, String>>()
            val postedBodies = mutableListOf<String>()
            val result = sampleResult()
            val client = createTestClient(result, seen, postedBodies)

            val fetchedJwks = client.fetchJwks()
            assertNotNull(fetchedJwks)
            assertEquals(300L, fetchedJwks!!.maxAgeSeconds)
            assertEquals(0, client.fetchCommands()!!.commands.size)
            assertTrue(client.acknowledgeDelivery(sampleAck()))
            assertNotNull(client.submitResult(result))
            val resultObj = Json.parseToJsonElement(postedBodies.single()).jsonObject
            assertTrue("appliedDeadline" in resultObj)
            assertFalse("rejectionCode" in resultObj)
            assertEquals(
                listOf(
                    HttpMethod.Get to "/.well-known/curfew-command-jwks.json",
                    HttpMethod.Get to "/sync/remote-control/commands",
                    HttpMethod.Post to "/sync/remote-control/commands/acknowledge",
                    HttpMethod.Post to "/sync/remote-control/commands/result",
                ),
                seen,
            )
        }

    private fun sampleResult() =
        RemoteCommandResult(
            commandId = RemoteCommandTestFixtures.COMMAND_ID,
            deviceId = RemoteCommandTestFixtures.DEVICE_ID,
            sequence = 1L,
            stage = RemoteCommandResultStage.Applied,
            resolvedAt = RemoteCommandTestFixtures.now.toString(),
            appliedDeadline = "2026-12-28T22:30:00Z",
        )

    private fun sampleAck() =
        CurfewRemoteCommandClient.deliveredAcknowledgement(
            commandId = RemoteCommandTestFixtures.COMMAND_ID,
            deviceId = RemoteCommandTestFixtures.DEVICE_ID,
            sequence = 1L,
            acknowledgedAt = RemoteCommandTestFixtures.now.toString(),
        )

    private fun createTestClient(
        result: RemoteCommandResult,
        seen: MutableList<Pair<HttpMethod, String>>,
        postedBodies: MutableList<String>,
    ): CurfewRemoteCommandClient {
        val jwksJson = Json.encodeToString(RemoteCommandTestFixtures.jwks(keyPair))
        val receiptJson = Json.encodeToString(RemoteCommandTestFixtures.signReceipt(keyPair, result))
        val engine = createMockEngine(jwksJson, receiptJson, seen, postedBodies)
        val httpClient = CurfewHttpClient.create(engine)
        val authClient =
            CurfewAuthenticatedClient(
                httpClient = httpClient,
                readAccessToken = { "token" },
                refreshToken = { TokenRefreshResult.MissingCredentials },
                createProof = { _, _, _, _ -> "proof" },
                deviceIdProvider = { RemoteCommandTestFixtures.DEVICE_ID },
            )
        return CurfewRemoteCommandClient(httpClient, authClient, "https://sync.example")
    }

    private fun createMockEngine(
        jwksJson: String,
        receiptJson: String,
        seen: MutableList<Pair<HttpMethod, String>>,
        postedBodies: MutableList<String>,
    ) = MockEngine { request ->
        seen += request.method to request.url.encodedPath
        val jsonHeader = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
        when (request.url.encodedPath) {
            CurfewRemoteCommandClient.JWKS_PATH -> {
                respond(
                    content = jwksJson,
                    status = HttpStatusCode.OK,
                    headers =
                        headersOf(
                            HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                            HttpHeaders.CacheControl to listOf("public, max-age=300"),
                        ),
                )
            }

            CurfewRemoteCommandClient.COMMANDS_PATH -> {
                respond("""{"commands":[]}""", HttpStatusCode.OK, jsonHeader)
            }

            CurfewRemoteCommandClient.ACKNOWLEDGE_PATH -> {
                respond("""{"acknowledged":true}""", HttpStatusCode.OK, jsonHeader)
            }

            CurfewRemoteCommandClient.RESULT_PATH -> {
                postedBodies += (request.body as TextContent).text
                respond(receiptJson, HttpStatusCode.OK, jsonHeader)
            }

            else -> {
                respond("", HttpStatusCode.NotFound)
            }
        }
    }
}
