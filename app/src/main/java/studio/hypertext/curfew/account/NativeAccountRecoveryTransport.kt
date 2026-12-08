package studio.hypertext.curfew.account

import android.content.Context
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.RecoveryKeyEnvelope
import studio.hypertext.curfew.protocols.RootKeyEnvelope
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.BoundedHttpResponse
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI

class NativeAccountRecoveryTransport(
    context: Context,
) : AccountRecoveryTransport,
    PeerRootEnvelopeTransport {
    private val appContext = context.applicationContext
    private val secrets = AndroidKeystoreSecretStore(appContext)
    private val authenticator = NativeDeviceProofAuthenticator(appContext)
    private val json = Json { ignoreUnknownKeys = false }

    override fun getRootEnvelope(): RootKeyEnvelope? {
        val deviceId = authenticator.deviceId()
        return get(
            URI("${ProductionServices.SYNC_ORIGIN}/sync/devices/$deviceId/root-key-envelope"),
            deviceId,
        )
    }

    override fun getRecoveryEnvelope(): RecoveryKeyEnvelope? =
        get(
            URI("${ProductionServices.SYNC_ORIGIN}/sync/e2ee/recovery-envelope"),
            authenticator.deviceId(),
        )

    override fun putRecoveryEnvelope(envelope: RecoveryKeyEnvelope): Boolean {
        val endpoint = URI("${ProductionServices.SYNC_ORIGIN}/sync/e2ee/recovery-envelope")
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
            URI("${ProductionServices.SYNC_ORIGIN}/sync/devices"),
            authenticator.deviceId(),
        ) ?: emptyList()

    override fun putRootEnvelope(envelope: RootKeyEnvelope) {
        val endpoint =
            URI(
                "${ProductionServices.SYNC_ORIGIN}/sync/devices/${envelope.recipientDeviceId}/root-key-envelope",
            )
        val body = json.encodeToString(envelope)
        val response = executeAuthenticated(endpoint, "PUT", body)
        val status = response.statusCode
        check(status !in 300..399) { "root envelope redirects are rejected" }
        check(status in 200..299) { "root envelope upload returned HTTP $status" }
    }

    private inline fun <reified T> get(
        endpoint: URI,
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
        endpoint: URI,
        method: String,
        body: String?,
        deviceId: String = authenticator.deviceId(),
    ): BoundedHttpResponse {
        val firstToken =
            requireNotNull(secrets.get(ProductionServices.ACCESS_TOKEN_KEY)) {
                "account access token is missing"
            }.toString(Charsets.UTF_8)
        val firstAttempt =
            try {
                sendAuthenticatedRequest(endpoint, method, body, deviceId, firstToken)
            } catch (authFailure: DeviceProofAuthException) {
                BoundedHttpResponse(authFailure.statusCode, "")
            }
        if (firstAttempt.statusCode != 401 && firstAttempt.statusCode != 403) {
            return firstAttempt
        }
        val refreshed =
            runBlocking { OAuthTokenRefresher.shared(appContext).refresh(firstToken) }
                as? TokenRefreshResult.Refreshed
                ?: return firstAttempt
        return sendAuthenticatedRequest(endpoint, method, body, deviceId, refreshed.accessToken)
    }

    private fun sendAuthenticatedRequest(
        endpoint: URI,
        method: String,
        body: String?,
        deviceId: String,
        accessToken: String,
    ): BoundedHttpResponse {
        val proof =
            authenticator.proof(
                accessToken = accessToken,
                method = method,
                canonicalUrl = endpoint.toASCIIString(),
                jsonBody = body,
            )
        val builder =
            Request
                .Builder()
                .url(endpoint.toASCIIString())
                .header("Authorization", "Bearer $accessToken")
                .header("DPoP", proof)
                .header("x-curfew-device-id", deviceId)
                .header("Accept", "application/json")
        if (body != null) {
            val requestBody = body.toRequestBody(CurfewHttpClient.JSON_MEDIA_TYPE)
            if (method == "PUT") builder.put(requestBody) else builder.post(requestBody)
        } else {
            builder.get()
        }
        return CurfewHttpClient.execute(builder.build(), maxBytes = MAX_RESPONSE_BYTES)
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 32 * 1024
    }
}
