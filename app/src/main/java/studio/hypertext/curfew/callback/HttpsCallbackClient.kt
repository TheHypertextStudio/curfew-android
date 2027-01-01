package studio.hypertext.curfew.callback

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.accept
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.protocols.CallbackDefinition
import studio.hypertext.curfew.protocols.CallbackReceiptAcceptance
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.readBoundedBody
import java.io.IOException
import java.net.URI
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant

/** Transport failure raised when an HTTPS wake callback request fails or violates bounds. */
class CallbackTransportException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** Ktor-backed HTTPS wake callback polling client enforcing signed requests and response bounds. */
class HttpsCallbackClient(
    private val nonceLedger: NonceLedger,
    private val json: Json = Json,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
) {
    suspend fun poll(
        definition: CallbackDefinition,
        campaignId: String,
        campaignStartedAt: Instant,
        now: Instant = Clock.System.now(),
    ): CallbackReceiptAcceptance {
        val nonce =
            ByteArray(16).also(SecureRandom()::nextBytes).let {
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(it)
            }
        val authenticator = CallbackAuthenticator(nonceLedger, json)
        val challenge =
            authenticator.createChallenge(
                definition,
                campaignId,
                campaignStartedAt,
                now,
                nonce,
            )
        val endpoint = URI(definition.endpoint)
        require(endpoint.scheme == "https")
        val timeoutMillis = definition.pollPolicy.requestTimeoutSeconds * 1_000L
        return try {
            val response =
                httpClient.post(endpoint.toASCIIString()) {
                    timeout {
                        connectTimeoutMillis = timeoutMillis
                        socketTimeoutMillis = timeoutMillis
                        requestTimeoutMillis = timeoutMillis
                    }
                    contentType(ContentType.Application.Json)
                    accept(ContentType.Application.Json)
                    setBody(json.encodeToString(challenge))
                }
            val status = response.status.value
            if (status in 300..399) {
                throw CallbackTransportException("callback redirects are rejected")
            }
            if (status !in 200..299) {
                throw CallbackTransportException("callback returned HTTP $status")
            }
            val body =
                try {
                    response.readBoundedBody(CurfewHttpClient.DEFAULT_MAX_BYTES)
                } catch (_: IllegalArgumentException) {
                    throw CallbackTransportException("callback response is too large")
                }
            authenticator.verifyJson(definition, challenge, body, Clock.System.now())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: CallbackVerificationException) {
            throw exception
        } catch (exception: CallbackTransportException) {
            throw exception
        } catch (exception: Exception) {
            throw CallbackTransportException("callback transport failed", exception)
        }
    }
}
