package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.nearby.SavedAccountDevices
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.RecoveryKeyEnvelope
import studio.hypertext.curfew.protocols.RootKeyEnvelope
import studio.hypertext.curfew.sync.CurfewAuthenticatedClient
import studio.hypertext.curfew.sync.CurfewHttpClient

/** Ktor-backed suspending recovery and peer root-key envelope transport using [CurfewAuthenticatedClient]. */
class NativeAccountRecoveryTransport(
    context: Context,
    httpClient: HttpClient = CurfewHttpClient.shared,
) : AccountRecoveryTransport,
    PeerRootEnvelopeTransport {
    private val appContext = context.applicationContext
    private val authenticator = NativeDeviceProofAuthenticator(appContext, httpClient)
    private val authenticatedClient =
        CurfewAuthenticatedClient.forContext(appContext, httpClient, authenticator)
    private val savedDevices = SavedAccountDevices(appContext)
    private val json = Json { ignoreUnknownKeys = false }

    override suspend fun getRootEnvelope(): RootKeyEnvelope? {
        val deviceId = authenticator.deviceId()
        return get("${ProductionServices.SYNC_ORIGIN}/sync/devices/$deviceId/root-key-envelope")
    }

    override suspend fun getRecoveryEnvelope(): RecoveryKeyEnvelope? =
        get("${ProductionServices.SYNC_ORIGIN}/sync/e2ee/recovery-envelope")

    override suspend fun putRecoveryEnvelope(envelope: RecoveryKeyEnvelope): Boolean {
        val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/e2ee/recovery-envelope"
        val body = json.encodeToString(envelope)
        val response =
            authenticatedClient.execute(
                method = HttpMethod.Put,
                endpoint = endpoint,
                jsonBody = body,
                maxBytes = MAX_RESPONSE_BYTES,
                deviceIdHeaderName = DEVICE_ID_HEADER,
            )
        return when (val status = response.statusCode) {
            in 200..299 -> true
            409 -> false
            in 300..399 -> error("recovery envelope redirects are rejected")
            else -> error("recovery envelope upload returned HTTP $status")
        }
    }

    override fun currentDeviceId(): String = authenticator.deviceId()

    override suspend fun listDevices(): List<AccountDeviceEnrollment> =
        get<List<AccountDeviceEnrollment>>(
            "${ProductionServices.SYNC_ORIGIN}/sync/devices",
        )?.also(savedDevices::save) ?: emptyList()

    override suspend fun putRootEnvelope(envelope: RootKeyEnvelope) {
        val endpoint =
            "${ProductionServices.SYNC_ORIGIN}/sync/devices/${envelope.recipientDeviceId}/root-key-envelope"
        val body = json.encodeToString(envelope)
        val response =
            authenticatedClient.execute(
                method = HttpMethod.Put,
                endpoint = endpoint,
                jsonBody = body,
                maxBytes = MAX_RESPONSE_BYTES,
                deviceIdHeaderName = DEVICE_ID_HEADER,
            )
        val status = response.statusCode
        check(status !in 300..399) { "root envelope redirects are rejected" }
        check(status in 200..299) { "root envelope upload returned HTTP $status" }
    }

    private suspend inline fun <reified T> get(endpoint: String): T? {
        val response =
            authenticatedClient.execute(
                method = HttpMethod.Get,
                endpoint = endpoint,
                maxBytes = MAX_RESPONSE_BYTES,
                deviceIdHeaderName = DEVICE_ID_HEADER,
            )
        return when (val status = response.statusCode) {
            404 -> null
            in 200..299 -> json.decodeFromString(response.body)
            in 300..399 -> error("encrypted-key recovery redirects are rejected")
            else -> error("encrypted-key recovery returned HTTP $status")
        }
    }

    private companion object {
        const val MAX_RESPONSE_BYTES = 32 * 1024
        const val DEVICE_ID_HEADER = "x-curfew-device-id"
    }
}
