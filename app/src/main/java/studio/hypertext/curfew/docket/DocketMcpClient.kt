package studio.hypertext.curfew.docket

import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.curfew.sync.readBoundedBody

/**
 * A minimal MCP Streamable HTTP client for the one resource the work-block source reads. It
 * mirrors the macOS `DocketMCPHTTPTransport`: initialize once, send `notifications/initialized`,
 * keep the `Mcp-Session-Id`, and retry once with a new session when Docket reports the old one
 * gone (404 or 410).
 */
class DocketMcpClient(
    private val httpClient: HttpClient,
    private val endpoint: String = DocketEndpoints.current.mcpResource,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var sessionId: String? = null
    private var requestId = 0

    /** Reads and decodes `docket://hub/active-work` with [accessToken]. */
    suspend fun readActiveWork(accessToken: String): DocketActiveWork =
        mutex.withLock {
            val result =
                try {
                    call("resources/read", activeWorkParams(), accessToken)
                } catch (_: StaleSessionException) {
                    sessionId = null
                    call("resources/read", activeWorkParams(), accessToken)
                }
            val text =
                result["contents"]
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.jsonObject
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.content ?: throw DocketProtocolException("Active work had no text")
            DocketActiveWorkCodec.decode(text)
        }

    /** Drops the MCP session, for example after the owner disconnects. */
    suspend fun reset() = mutex.withLock { sessionId = null }

    private fun activeWorkParams() = buildJsonObject { put("uri", JsonPrimitive(ACTIVE_WORK_URI)) }

    private suspend fun call(
        method: String,
        params: JsonObject,
        accessToken: String,
    ): JsonObject {
        val session = sessionId ?: initialize(accessToken)
        return post(method, params, accessToken, session).first
            ?: throw DocketProtocolException("MCP call returned no result")
    }

    private suspend fun initialize(accessToken: String): String {
        val params =
            buildJsonObject {
                put("protocolVersion", JsonPrimitive(PROTOCOL_VERSION))
                put("capabilities", buildJsonObject { })
                put(
                    "clientInfo",
                    buildJsonObject {
                        put("name", JsonPrimitive("Curfew"))
                        put("version", JsonPrimitive("1"))
                    },
                )
            }
        val (result, established) = post("initialize", params, accessToken, null)
        if (result?.get("protocolVersion")?.jsonPrimitive?.content != PROTOCOL_VERSION || established == null) {
            throw DocketProtocolException("MCP initialize rejected")
        }
        send(
            buildJsonObject {
                put("jsonrpc", JsonPrimitive("2.0"))
                put("method", JsonPrimitive("notifications/initialized"))
            },
            accessToken,
            established,
        )
        sessionId = established
        return established
    }

    private suspend fun post(
        method: String,
        params: JsonObject,
        accessToken: String,
        session: String?,
    ): Pair<JsonObject?, String?> {
        val id = ++requestId
        val body =
            buildJsonObject {
                put("jsonrpc", JsonPrimitive("2.0"))
                put("id", JsonPrimitive(id))
                put("method", JsonPrimitive(method))
                put("params", params)
            }
        val response = send(body, accessToken, session)
        val payload =
            McpPayload.extract(response.readBoundedBody(MAX_RESPONSE_BYTES), response.headers[HttpHeaders.ContentType])
        val envelope = json.parseToJsonElement(payload).jsonObject
        if (envelope["jsonrpc"]?.jsonPrimitive?.content != "2.0" || envelope["error"] != null ||
            envelope["id"]?.jsonPrimitive?.intOrNull != id
        ) {
            throw DocketProtocolException("MCP response rejected")
        }
        return envelope["result"] as? JsonObject to response.headers[SESSION_HEADER]
    }

    private suspend fun send(
        body: JsonObject,
        accessToken: String,
        session: String?,
    ): HttpResponse {
        val response =
            httpClient.post(endpoint) {
                bearerAuth(accessToken)
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Accept, "application/json, text/event-stream")
                session?.let { header(SESSION_HEADER, it) }
                setBody(body.toString())
            }
        val status = response.status.value
        if (status == UNAUTHORIZED) throw DocketUnauthorizedException()
        if (session != null && (status == NOT_FOUND || status == GONE)) throw StaleSessionException()
        if (!response.status.isSuccess()) throw DocketProtocolException("MCP HTTP $status")
        return response
    }

    /** Docket forgot the MCP session; the caller starts a new one once. */
    private class StaleSessionException : Exception()

    private companion object {
        const val ACTIVE_WORK_URI = "docket://hub/active-work"
        const val PROTOCOL_VERSION = "2025-11-25"
        const val SESSION_HEADER = "Mcp-Session-Id"
        const val MAX_RESPONSE_BYTES = 1024 * 1024
        const val UNAUTHORIZED = 401
        const val NOT_FOUND = 404
        const val GONE = 410
    }
}

/**
 * Unwraps an MCP HTTP response body. Docket may answer with plain JSON or with a single
 * `text/event-stream` message event; anything else is rejected rather than guessed at.
 */
object McpPayload {
    /** Returns the JSON-RPC text inside [body] given its [contentType]. */
    fun extract(
        body: String,
        contentType: String?,
    ): String {
        if (contentType?.lowercase()?.contains("text/event-stream") != true) return body
        val events = body.replace("\r\n", "\n").split("\n\n").filter { it.isNotBlank() }
        if (events.size != 1) throw DocketProtocolException("Expected one MCP event")
        val lines = events.single().split("\n")
        val eventLines = lines.filter { it.startsWith("event:") }
        val dataLines = lines.filter { it.startsWith("data:") }
        if (eventLines.size != 1 || eventLines.single().removePrefix("event:").trim() != "message" ||
            dataLines.size != 1
        ) {
            throw DocketProtocolException("Unexpected MCP event shape")
        }
        return dataLines
            .single()
            .removePrefix("data:")
            .trim()
            .ifEmpty { throw DocketProtocolException("Empty MCP event") }
    }
}
