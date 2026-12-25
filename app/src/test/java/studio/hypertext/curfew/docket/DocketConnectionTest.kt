package studio.hypertext.curfew.docket

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.security.SecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI
import java.net.URLDecoder

/**
 * Tests the Android port of the macOS Docket active-work client against a scripted Docket:
 * PKCE authorization, callback validation, token exchange and refresh, and the MCP
 * initialize-then-read flow with an SSE answer.
 */
class DocketConnectionTest {
    private val endpoints = DocketEndpoints.of("https://docket.test", "https://api.docket.test")
    private val callbackUrl = "https://docket.test/oauth/callback/native/android"

    /** Plain map standing in for the Keystore store. */
    private class MemorySecrets : SecretStore {
        val values = mutableMapOf<String, ByteArray>()

        override fun put(
            identifier: String,
            secret: ByteArray,
        ) {
            values[identifier] = secret
        }

        override fun get(identifier: String) = values[identifier]

        override fun getOrPut(
            identifier: String,
            create: () -> ByteArray,
        ) = values.getOrPut(identifier, create)

        override fun delete(identifier: String) {
            values.remove(identifier)
        }
    }

    private val activeWork =
        """{"schemaVersion":"active-work/1","observedAt":"2026-12-16T15:00:00Z",""" +
            """"tracking":"running","recordId":"r1",""" +
            """"task":{"id":"t1","organizationId":"o1","title":"Write the launch post","description":null,""" +
            """"stateType":"started","workspace":{"id":"w","name":"W"},"project":null,"labels":[],"references":[]}}"""

    private fun body(request: HttpRequestData): String =
        when (val content = request.body) {
            is TextContent -> content.text
            is OutgoingContent.ByteArrayContent -> content.bytes().decodeToString()
            else -> ""
        }

    private fun MockRequestHandleScope.json(
        text: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        extra: Pair<String, String>? = null,
    ): HttpResponseData {
        val headers =
            listOfNotNull(
                HttpHeaders.ContentType to listOf("application/json"),
                extra?.let { it.first to listOf(it.second) },
            )
        return respond(text, status, headersOf(*headers.toTypedArray()))
    }

    private fun rpcResult(
        request: HttpRequestData,
        result: String,
    ): String {
        val id = Regex("\"id\":(\\d+)").find(body(request))!!.groupValues[1]
        return """{"jsonrpc":"2.0","id":$id,"result":$result}"""
    }

    private var accessTokensIssued = 0
    private val mcpAuthorizations = mutableListOf<String>()

    private var registerCount = 0

    private val docket =
        MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/register") -> {
                    registerCount++
                    json("""{"client_id":"client-$registerCount"}""")
                }

                path.endsWith("/token") -> {
                    accessTokensIssued++
                    json(
                        """{"access_token":"access-$accessTokensIssued","refresh_token":"refresh-$accessTokensIssued","token_type":"Bearer","expires_in":3600}""",
                    )
                }

                path.endsWith("/mcp") -> {
                    val auth = request.headers[HttpHeaders.Authorization].orEmpty()
                    mcpAuthorizations += auth
                    val text = body(request)
                    when {
                        text.contains("\"initialize\"") -> {
                            json(
                                rpcResult(request, """{"protocolVersion":"2025-11-25"}"""),
                                extra = "Mcp-Session-Id" to "session-1",
                            )
                        }

                        text.contains("notifications/initialized") -> {
                            respond("", HttpStatusCode.Accepted)
                        }

                        else -> {
                            val result = """{"contents":[{"uri":"docket://hub/active-work","text":${kotlinx.serialization.json.JsonPrimitive(
                                activeWork,
                            )}}]}"""
                            respond(
                                "event: message\ndata: ${rpcResult(request, result)}\n\n",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "text/event-stream"),
                            )
                        }
                    }
                }

                else -> {
                    json("", HttpStatusCode.NotFound)
                }
            }
        }

    private fun query(url: String): Map<String, String> =
        URI(url).rawQuery.split('&').associate {
            val (k, v) = it.split('=', limit = 2)
            k to URLDecoder.decode(v, Charsets.UTF_8)
        }

    @Test
    fun `authorization request asks for work read and offline access with S256 PKCE`() {
        val request = DocketAuthorization.create(endpoints, "client-1", state = "s", verifier = "v".repeat(43))
        val q = query(request.url)
        assertTrue(request.url.startsWith("https://docket.test/api/auth/oauth2/authorize?"))
        assertEquals("work:read offline_access", q["scope"])
        assertEquals("S256", q["code_challenge_method"])
        assertEquals("https://api.docket.test/mcp", q["resource"])
        assertEquals(callbackUrl, q["redirect_uri"])
    }

    @Test
    fun `callback with the wrong state, an error, a custom scheme, or a repeated code is rejected`() {
        assertEquals("abc", DocketAuthorization.authorizationCode("$callbackUrl?state=s&code=abc", endpoints, "s"))
        listOf(
            "$callbackUrl?state=x&code=abc",
            "$callbackUrl?state=s&code=abc&error=denied",
            "$callbackUrl?state=s&code=a&code=b",
            "$callbackUrl/extra?state=s&code=abc",
            "https://docket.test:8443/oauth/callback/native/android?state=s&code=abc",
            "https://user@docket.test/oauth/callback/native/android?state=s&code=abc",
            "https://evil.test/oauth/callback/native/android?state=s&code=abc",
            "http://docket.test/oauth/callback/native/android?state=s&code=abc",
            "studio.hypertext.curfew://docket-oauth/callback?state=s&code=abc",
            "evil://docket-oauth/callback?state=s&code=abc",
        ).forEach { url ->
            assertTrue(url, runCatching { DocketAuthorization.authorizationCode(url, endpoints, "s") }.isFailure)
        }
    }

    @Test
    fun `connecting then polling reads the running task over MCP`() =
        runBlocking {
            val secrets = MemorySecrets()
            val connection = DocketConnection(secrets, CurfewHttpClient.create(docket), endpoints) { 1_000L }
            assertFalse(connection.isConnected())
            val url = connection.beginConnect()
            val state = query(url).getValue("state")
            connection.completeConnect("$callbackUrl?state=$state&code=good")
            assertTrue(connection.isConnected())

            val work = connection.readActiveWork()
            assertEquals(DocketTrackingState.RUNNING, work.tracking)
            assertEquals("Write the launch post", work.task?.title)
            assertEquals("Bearer access-1", mcpAuthorizations.last())
        }

    @Test
    fun `changing redirect uri registers a fresh client`() =
        runBlocking {
            val secrets = MemorySecrets()
            secrets.put("docket:client-id", "legacy-client".toByteArray())
            val connection = DocketConnection(secrets, CurfewHttpClient.create(docket), endpoints) { 1_000L }
            val url = connection.beginConnect()
            assertEquals("client-1", query(url)["client_id"])
            assertEquals(callbackUrl, query(url)["redirect_uri"])
            assertEquals(1, registerCount)
            connection.beginConnect()
            assertEquals(1, registerCount)
        }

    @Test
    fun `an expired access token is refreshed before polling`() =
        runBlocking {
            val secrets = MemorySecrets()
            var now = 1_000L
            val connection = DocketConnection(secrets, CurfewHttpClient.create(docket), endpoints) { now }
            val state = query(connection.beginConnect()).getValue("state")
            connection.completeConnect("$callbackUrl?state=$state&code=good")
            now += 2 * 3_600_000L
            connection.readActiveWork()
            assertEquals("Bearer access-2", mcpAuthorizations.last())
        }

    @Test
    fun `sse payload must be exactly one message event`() {
        assertEquals("{}", McpPayload.extract("event: message\ndata: {}\n\n", "text/event-stream"))
        assertEquals("{}", McpPayload.extract("{}", "application/json"))
        assertTrue(
            runCatching {
                McpPayload.extract("event: message\ndata: {}\n\nevent: message\ndata: {}\n\n", "text/event-stream")
            }.isFailure,
        )
    }

    @Test
    fun `active work with another schema version is rejected`() {
        assertTrue(
            runCatching { DocketActiveWorkCodec.decode(activeWork.replace("active-work/1", "active-work/2")) }
                .isFailure,
        )
    }
}
