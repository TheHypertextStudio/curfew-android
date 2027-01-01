package studio.hypertext.curfew.callback

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.protocols.CallbackDefinition
import studio.hypertext.curfew.protocols.CallbackPollPolicy
import studio.hypertext.curfew.sync.CurfewHttpClient
import kotlin.time.Clock

/**
 * Verifies [HttpsCallbackClient] transport enforcement on Ktor responses: redirects are rejected,
 * non-2xx statuses raise [CallbackTransportException], and oversized payloads are bounded.
 */
class HttpsCallbackClientTest {
    private val definition =
        CallbackDefinition(
            callbackId = "018f4f45-cafe-7f00-9a82-e47805fb4d34",
            displayLabel = "Start the day",
            endpoint = "https://callback.example.test/condition",
            pollPolicy =
                CallbackPollPolicy(
                    intervalSeconds = 15,
                    maximumBackoffSeconds = 60,
                    requestTimeoutSeconds = 5,
                ),
            secret = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8",
        )

    @Test
    fun rejectsRedirectResponses() {
        val engine =
            MockEngine {
                respond(
                    content = "",
                    status = HttpStatusCode.Found,
                    headers = headersOf(HttpHeaders.Location, "https://other.example.test"),
                )
            }
        val failure =
            runBlocking {
                runCatching {
                    HttpsCallbackClient(InMemoryNonceLedger(), httpClient = CurfewHttpClient.create(engine))
                        .poll(definition, "018f4f45-7a98-7f53-89af-a4805f705d20", Clock.System.now())
                }.exceptionOrNull()
            }
        assertTrue(failure is CallbackTransportException)
        assertTrue(failure?.message?.contains("redirects") == true)
    }

    @Test
    fun rejectsNonSuccessStatusCodes() {
        val engine =
            MockEngine {
                respond(
                    content = """{"error":"unavailable"}""",
                    status = HttpStatusCode.ServiceUnavailable,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        val failure =
            runBlocking {
                runCatching {
                    HttpsCallbackClient(InMemoryNonceLedger(), httpClient = CurfewHttpClient.create(engine))
                        .poll(definition, "018f4f45-7a98-7f53-89af-a4805f705d20", Clock.System.now())
                }.exceptionOrNull()
            }
        assertTrue(failure is CallbackTransportException)
        assertTrue(failure?.message?.contains("503") == true)
    }

    @Test
    fun rejectsOversizedBodiesBeyondBound() {
        val oversized = "x".repeat(CurfewHttpClient.DEFAULT_MAX_BYTES + 128)
        val engine =
            MockEngine {
                respond(
                    content = oversized,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        val failure =
            runBlocking {
                runCatching {
                    HttpsCallbackClient(InMemoryNonceLedger(), httpClient = CurfewHttpClient.create(engine))
                        .poll(definition, "018f4f45-7a98-7f53-89af-a4805f705d20", Clock.System.now())
                }.exceptionOrNull()
            }
        assertTrue(failure is CallbackTransportException)
        assertTrue(failure?.message?.contains("too large") == true)
    }
}
