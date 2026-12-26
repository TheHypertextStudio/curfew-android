package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.DeviceEnrollmentNonce
import studio.hypertext.curfew.security.AndroidDeviceSigner
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.NativeDeviceProofFactory
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.readBoundedBody
import java.util.UUID

/** Typed `/sync/device-proof/challenge` request body identifying this enrolled device. */
@Serializable
private data class DeviceProofChallengeRequest(
    val deviceId: String,
)

/** Reads the single-use nonce from a `/sync/device-proof/challenge` response [body]. */
internal fun deviceProofNonce(body: String): String =
    CurfewHttpClient.json.decodeFromString<DeviceEnrollmentNonce>(body).coordinatorNonce

/** Signals that `/sync/device-proof/challenge` rejected the bearer token with HTTP 401 or 403. */
internal class DeviceProofAuthException(
    val statusCode: Int,
) : IllegalStateException("device proof challenge returned HTTP $statusCode")

/** Issues single-use DPoP-compatible device proof headers backed by Android Keystore keys. */
class NativeDeviceProofAuthenticator(
    context: Context,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
) {
    private val secrets = AndroidKeystoreSecretStore(context)
    private val signer = AndroidDeviceSigner()

    fun deviceId(): String =
        secrets
            .getOrPut(DEVICE_ID_KEY) {
                UUID.randomUUID().toString().toByteArray(Charsets.UTF_8)
            }.toString(Charsets.UTF_8)

    suspend fun proof(
        accessToken: String,
        method: String,
        canonicalUrl: String,
        jsonBody: String? = null,
    ): String =
        NativeDeviceProofFactory(signer).create(
            accessToken = accessToken,
            nonce = challenge(accessToken),
            method = method,
            canonicalUrl = canonicalUrl,
            jsonBody = jsonBody,
        )

    suspend fun challenge(accessToken: String): String {
        val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/device-proof/challenge"
        val response =
            httpClient.post(endpoint) {
                bearerAuth(accessToken)
                contentType(ContentType.Application.Json)
                accept(ContentType.Application.Json)
                setBody(DeviceProofChallengeRequest(deviceId()))
            }
        val status = response.status.value
        check(status !in 300..399) { "device proof challenge redirects are rejected" }
        if (status == 401 || status == 403) throw DeviceProofAuthException(status)
        check(status in 200..299) { "device proof challenge returned HTTP $status" }
        return deviceProofNonce(response.readBoundedBody(MAX_CHALLENGE_BYTES))
    }

    private companion object {
        const val DEVICE_ID_KEY = "account:device-id"
        const val MAX_CHALLENGE_BYTES = 8 * 1024
    }
}
