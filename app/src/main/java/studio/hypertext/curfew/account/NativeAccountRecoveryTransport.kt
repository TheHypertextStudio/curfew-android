package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.RecoveryKeyEnvelope
import studio.hypertext.curfew.protocols.RootKeyEnvelope
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.readBoundedBody

/** Bounded status and response payload read during synchronous recovery transport calls. */
private data class RecoveryHttpResult(
    val statusCode: Int,
    val body: String,
)

/** Ktor-backed account recovery and peer root-key envelope transport with 401 refresh retry. */
class NativeAccountRecoveryTransport(
    context: Context,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
) : AccountRecoveryTransport,
    PeerRootEnvelopeTransport {
    private val appContext = context.applicationContext
    private val secrets = AndroidKeystoreSecretStore(appContext)
    private val authenticator = NativeDeviceProofAuthenticator(appContext, httpClient)
    private val json = Json { ignoreUnknownKeys = false }

    override fun getRootEnvelope(): RootKeyEnvelope? {
        val deviceId = authenticator.deviceId()
        return get(
            "${ProductionServices.SYNC_ORIGIN}/sync/devices/$deviceId/root-key-envelope",
            deviceId,
        )
    }

    override fun getRecoveryEnvelope(): RecoveryKeyEnvelope? =
        get(
            "${ProductionServices.SYNC_ORIGIN}/sync/e2ee/recovery-envelope",
            authenticator.deviceId(),
        )

    override fun putRecoveryEnvelope(envelope: RecoveryKeyEnvelope): Boolean {
        val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/e2ee/recovery-envelope"
        val body = json.encodeToString(envelope)
        val response = executeAuthenticated(endpoint, "PUT", body)
        return when (val status = response.statusCode) {
            in 200..299 -> true
            409 -> false
            in 300..399 -> error("recovery envelope redirects are rejected")
            else -> error("recovery envelope upload returned HTTP $status")
        }
    }

    override fun currentDeviceId(): String = authenticator.deviceId()

    override fun listDevices(): List<AccountDeviceEnrollment> =
        get(
            "${ProductionServices.SYNC_ORIGIN}/sync/devices",
            authenticator.deviceId(),
        ) ?: emptyList()

    override fun putRootEnvelope(envelope: RootKeyEnvelope) {
        val endpoint =
            "${ProductionServices.SYNC_ORIGIN}/sync/devices/${envelope.recipientDeviceId}/root-key-envelope"
        val body = json.encodeToString(envelope)
        val response = executeAuthenticated(endpoint, "PUT", body)
        val status = response.statusCode
        check(status !in 300..399) { "root envelope redirects are rejected" }
        check(status in 200..299) { "root envelope upload returned HTTP $status" }
    }

    private inline fun <reified T> get(
        endpoint: String,
        deviceId: String,
    ): T? {
        val response = executeAuthenticated(endpoint, "GET", null, deviceId)
        return when (val status = response.statusCode) {
            404 -> null
            in 200..299 -> json.decodeFromString(response.body)
            in 300..399 -> error("encrypted-key recovery redirects are rejected")
            else -> error("encrypted-key recovery returned HTTP $status")
        }
    }

    private fun executeAuthenticated(
        endpoint: String,
        method: String,
        body: String?,
        deviceId: String = authenticator.deviceId(),
    ): RecoveryHttpResult =
        runBlocking {
            val firstToken =
                requireNotNull(secrets.get(ProductionServices.ACCESS_TOKEN_KEY)) {
                    "account access token is missing"
                }.toString(Charsets.UTF_8)
            val firstAttempt =
                try {
                    sendAuthenticatedRequest(endpoint, method, body, deviceId, firstToken)
                } catch (authFailure: DeviceProofAuthException) {
                    RecoveryHttpResult(authFailure.statusCode, "")
                }
            if (firstAttempt.statusCode != 401 && firstAttempt.statusCode != 403) {
                return@runBlocking firstAttempt
            }
            val refreshed =
                OAuthTokenRefresher.shared(appContext).refresh(firstToken)
                    as? TokenRefreshResult.Refreshed
                    ?: return@runBlocking firstAttempt
            sendAuthenticatedRequest(endpoint, method, body, deviceId, refreshed.accessToken)
        }

    private suspend fun sendAuthenticatedRequest(
        endpoint: String,
        method: String,
        body: String?,
        deviceId: String,
        accessToken: String,
    ): RecoveryHttpResult {
        val proof =
            authenticator.proof(
                accessToken = accessToken,
                method = method,
                canonicalUrl = endpoint,
                jsonBody = body,
            )
        val response =
            httpClient.request(endpoint) {
                this.method = HttpMethod.parse(method)
                bearerAuth(accessToken)
                header("DPoP", proof)
                header("x-curfew-device-id", deviceId)
                accept(ContentType.Application.Json)
                if (body != null) {
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
        return RecoveryHttpResult(
            statusCode = response.status.value,
            body = response.readBoundedBody(MAX_RESPONSE_BYTES),
        )
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 32 * 1024
    }
}
