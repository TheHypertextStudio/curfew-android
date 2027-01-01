package studio.hypertext.curfew.sync

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.AcknowledgementStage
import studio.hypertext.curfew.protocols.DAcknowledgement
import studio.hypertext.curfew.protocols.RemoteCommandDeliveryBatch
import studio.hypertext.curfew.protocols.RemoteCommandJWKS
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.SignedRemoteCommandResultReceiptEnvelope

/** HTTP transport abstraction for coordinator remote-command endpoints. */
internal interface RemoteCommandTransport {
    suspend fun fetchJwks(): CachedRemoteCommandJwks?

    suspend fun fetchCommands(): RemoteCommandDeliveryBatch?

    suspend fun acknowledgeDelivery(acknowledgement: DAcknowledgement): Boolean

    suspend fun submitResult(result: RemoteCommandResult): SignedRemoteCommandResultReceiptEnvelope?
}

/**
 * Production HTTP client talking to `curfew-sync` remote-control endpoints:
 * - `GET /.well-known/curfew-command-jwks.json` (unauthenticated, Cache-Control TTL)
 * - `GET /sync/remote-control/commands` (DPoP `curfew:devices:read`)
 * - `POST /sync/remote-control/commands/acknowledge` (DPoP `curfew:devices:read`)
 * - `POST /sync/remote-control/commands/result` (DPoP `curfew:devices:read`)
 */
internal class CurfewRemoteCommandClient(
    private val httpClient: HttpClient,
    private val authenticatedClient: CurfewAuthenticatedClient,
    private val syncOrigin: String = ProductionServices.SYNC_ORIGIN,
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
) : RemoteCommandTransport {
    override suspend fun fetchJwks(): CachedRemoteCommandJwks? {
        val response =
            httpClient.get("$syncOrigin$JWKS_PATH") {
                accept(ContentType.Application.Json)
            }
        if (response.status.value !in 200..299) return null
        val body = response.readBoundedBody(MAX_JWKS_BYTES)
        val jwks = runCatching { wireJson.decodeFromString<RemoteCommandJWKS>(body) }.getOrNull() ?: return null
        if (!RemoteCommandJwsCrypto.isValidJwks(jwks)) return null
        val maxAgeSeconds = parseCacheControlMaxAge(response.headers[HttpHeaders.CacheControl])
        return CachedRemoteCommandJwks(
            jwks = jwks,
            fetchedAtEpochMs = nowEpochMs(),
            maxAgeSeconds = maxAgeSeconds,
        )
    }

    override suspend fun fetchCommands(): RemoteCommandDeliveryBatch? {
        val response =
            authenticatedClient.execute(
                method = HttpMethod.Get,
                endpoint = "$syncOrigin$COMMANDS_PATH",
                maxBytes = MAX_BATCH_BYTES,
            )
        if (response.statusCode !in 200..299) return null
        return runCatching { wireJson.decodeFromString<RemoteCommandDeliveryBatch>(response.body) }.getOrNull()
    }

    override suspend fun acknowledgeDelivery(acknowledgement: DAcknowledgement): Boolean {
        val body = wireJson.encodeToString(acknowledgement)
        val response =
            authenticatedClient.execute(
                method = HttpMethod.Post,
                endpoint = "$syncOrigin$ACKNOWLEDGE_PATH",
                jsonBody = body,
            )
        return response.statusCode in 200..299
    }

    override suspend fun submitResult(result: RemoteCommandResult): SignedRemoteCommandResultReceiptEnvelope? {
        val body = wireJson.encodeToString(result)
        val response =
            authenticatedClient.execute(
                method = HttpMethod.Post,
                endpoint = "$syncOrigin$RESULT_PATH",
                jsonBody = body,
            )
        if (response.statusCode !in 200..299) return null
        return runCatching {
            wireJson.decodeFromString<SignedRemoteCommandResultReceiptEnvelope>(response.body)
        }.getOrNull()
    }

    companion object {
        const val JWKS_PATH = "/.well-known/curfew-command-jwks.json"
        const val COMMANDS_PATH = "/sync/remote-control/commands"
        const val ACKNOWLEDGE_PATH = "/sync/remote-control/commands/acknowledge"
        const val RESULT_PATH = "/sync/remote-control/commands/result"
        private const val MAX_JWKS_BYTES = 16 * 1024
        private const val MAX_BATCH_BYTES = 128 * 1024
        private const val DEFAULT_MAX_AGE_SECONDS = 300L
        private const val MIN_MAX_AGE_SECONDS = 30L
        private const val MAX_MAX_AGE_SECONDS = 3_600L
        private val maxAgeRegex = Regex("""(?:^|,|\s)max-age=(\d+)""")

        private val wireJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }

        /** Parses `Cache-Control: max-age=<n>` clamped to 30..3600 seconds (default 300). */
        fun parseCacheControlMaxAge(header: String?): Long {
            if (header.isNullOrBlank()) return DEFAULT_MAX_AGE_SECONDS
            if (header.contains("no-store", ignoreCase = true)) return MIN_MAX_AGE_SECONDS
            val match = maxAgeRegex.find(header) ?: return DEFAULT_MAX_AGE_SECONDS
            val seconds = match.groupValues[1].toLongOrNull() ?: return DEFAULT_MAX_AGE_SECONDS
            return seconds.coerceIn(MIN_MAX_AGE_SECONDS, MAX_MAX_AGE_SECONDS)
        }

        /** Builds a delivered acknowledgement for one verified command envelope. */
        fun deliveredAcknowledgement(
            commandId: String,
            deviceId: String,
            sequence: Long,
            acknowledgedAt: String,
        ): DAcknowledgement =
            DAcknowledgement(
                acknowledgedAt = acknowledgedAt,
                commandId = commandId,
                deviceId = deviceId,
                sequence = sequence,
                stage = AcknowledgementStage.Delivered,
            )

        /** Creates a production [CurfewRemoteCommandClient] bound to Android auth credentials. */
        fun forContext(
            context: Context,
            httpClient: HttpClient = CurfewHttpClient.shared,
        ): CurfewRemoteCommandClient =
            CurfewRemoteCommandClient(
                httpClient = httpClient,
                authenticatedClient = CurfewAuthenticatedClient.forContext(context, httpClient),
            )
    }
}
