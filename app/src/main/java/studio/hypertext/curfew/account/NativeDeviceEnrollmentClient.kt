package studio.hypertext.curfew.account

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.protocols.DeviceEnrollmentRequest
import studio.hypertext.curfew.protocols.DeviceProof
import studio.hypertext.curfew.security.AndroidDeviceEncryptionKey
import studio.hypertext.curfew.security.AndroidDeviceSigner
import studio.hypertext.curfew.security.NativeDeviceProofFactory
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI
import java.time.Instant

class NativeDeviceEnrollmentClient(
    context: Context,
) {
    private val signingKey = AndroidDeviceSigner()
    private val encryptionKey = AndroidDeviceEncryptionKey()
    private val proofAuthenticator = NativeDeviceProofAuthenticator(context)

    fun enroll(
        accessToken: String,
        pkceChallenge: String,
        state: String,
    ) {
        val deviceId = proofAuthenticator.deviceId()
        val challenge = proofAuthenticator.challenge(accessToken)
        val enrolledAt = Instant.now().toString()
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
        val endpoint = URI("${ProductionServices.SYNC_ORIGIN}/sync/devices/enroll")
        val proof =
            NativeDeviceProofFactory(signingKey).create(
                accessToken = accessToken,
                nonce = challenge,
                method = "POST",
                canonicalUrl = endpoint.toASCIIString(),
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
                // Android has not offered remote-control consent in its setup flow.
                remoteControlEnabled = false,
                signingPublicKeyJwk = signingJwk,
                state = state,
            )
        val httpRequest =
            Request
                .Builder()
                .url(endpoint.toASCIIString())
                .post(Json.encodeToString(request).toRequestBody(CurfewHttpClient.JSON_MEDIA_TYPE))
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .build()
        val response = CurfewHttpClient.execute(httpRequest)
        val status = response.statusCode
        check(status !in 300..399) { "device enrollment redirects are rejected" }
        check(status in 200..299) { "device enrollment returned HTTP $status" }
    }
}
