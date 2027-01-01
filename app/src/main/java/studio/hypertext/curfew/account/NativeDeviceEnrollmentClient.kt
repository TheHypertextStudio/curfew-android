package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.DeviceEnrollmentRequest
import studio.hypertext.curfew.protocols.DeviceProof
import studio.hypertext.curfew.security.AndroidDeviceEncryptionKey
import studio.hypertext.curfew.security.AndroidDeviceSigner
import studio.hypertext.curfew.security.NativeDeviceProofFactory
import studio.hypertext.curfew.sync.CurfewHttpClient
import kotlin.time.Clock

/** Enrolls this device's hardware-backed signing and encryption public keys after OAuth exchange. */
class NativeDeviceEnrollmentClient(
    context: Context,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
) {
    private val signingKey = AndroidDeviceSigner()
    private val encryptionKey = AndroidDeviceEncryptionKey()
    private val proofAuthenticator = NativeDeviceProofAuthenticator(context, httpClient)

    suspend fun enroll(
        accessToken: String,
        pkceChallenge: String,
        state: String,
    ) {
        val deviceId = proofAuthenticator.deviceId()
        val challenge = proofAuthenticator.challenge(accessToken)
        val enrolledAt = Clock.System.now().toString()
        val signingJwk = signingKey.publicJwk()
        val encryptionJwk = encryptionKey.publicJwk()
        val unsignedBody =
            buildJsonObject {
                put("coordinatorNonce", challenge)
                put("deviceId", deviceId)
                put("encryptionPublicKeyJwk", Json.parseToJsonElement(Json.encodeToString(encryptionJwk)))
                put("enrolledAt", enrolledAt)
                put("keyEpoch", 1)
                put("protocolVersion", "0.3")
                put("pkceChallenge", pkceChallenge)
                put("remoteControlEnabled", false)
                put("signingPublicKeyJwk", Json.parseToJsonElement(Json.encodeToString(signingJwk)))
                put("state", state)
            }.toString()
        val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/devices/enroll"
        val proof =
            NativeDeviceProofFactory(signingKey).create(
                accessToken = accessToken,
                nonce = challenge,
                method = "POST",
                canonicalUrl = endpoint,
                jsonBody = unsignedBody,
            )
        val request =
            DeviceEnrollmentRequest(
                coordinatorNonce = challenge,
                deviceId = deviceId,
                deviceProof = DeviceProof(proof),
                encryptionPublicKeyJwk = encryptionJwk,
                enrolledAt = enrolledAt,
                keyEpoch = 1,
                protocolVersion = "0.3",
                pkceChallenge = pkceChallenge,
                // Native enrollment must register with remoteControlEnabled = false; curfew-sync rejects true with remote_control_requires_portal_consent and requires fresh web AAL2 consent in the Account Portal.
                remoteControlEnabled = false,
                signingPublicKeyJwk = signingJwk,
                state = state,
            )
        val response =
            httpClient.post(endpoint) {
                bearerAuth(accessToken)
                contentType(ContentType.Application.Json)
                accept(ContentType.Application.Json)
                setBody(Json.encodeToString(request))
            }
        val status = response.status.value
        check(status !in 300..399) { "device enrollment redirects are rejected" }
        check(status in 200..299) { "device enrollment returned HTTP $status" }
    }
}
