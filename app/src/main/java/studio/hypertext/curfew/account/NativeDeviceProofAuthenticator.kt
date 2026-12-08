package studio.hypertext.curfew.account

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.security.AndroidDeviceSigner
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.NativeDeviceProofFactory
import studio.hypertext.curfew.sync.CurfewHttpClient
import java.net.URI
import java.util.UUID

/** Signals that `/sync/device-proof/challenge` rejected the bearer token with HTTP 401 or 403. */
internal class DeviceProofAuthException(val statusCode: Int) : IllegalStateException("device proof challenge returned HTTP $statusCode")

class NativeDeviceProofAuthenticator(
    context: Context,
) {
    private val secrets = AndroidKeystoreSecretStore(context)
    private val signer = AndroidDeviceSigner()

    fun deviceId(): String =
        secrets
            .getOrPut(DEVICE_ID_KEY) {
                UUID.randomUUID().toString().toByteArray(Charsets.UTF_8)
            }.toString(Charsets.UTF_8)

    fun proof(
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

    fun challenge(accessToken: String): String {
        val endpoint = URI("${ProductionServices.SYNC_ORIGIN}/sync/device-proof/challenge")
        val payload = buildJsonObject { put("deviceId", deviceId()) }.toString()
        val request =
            Request
                .Builder()
                .url(endpoint.toASCIIString())
                .post(payload.toRequestBody(CurfewHttpClient.JSON_MEDIA_TYPE))
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .build()
        val response = CurfewHttpClient.execute(request, maxBytes = 8 * 1024)
        val status = response.statusCode
        check(status !in 300..399) { "device proof challenge redirects are rejected" }
        if (status == 401 || status == 403) throw DeviceProofAuthException(status)
        check(status in 200..299) { "device proof challenge returned HTTP $status" }
        return Json
            .parseToJsonElement(response.body)
            .jsonObject
            .getValue("nonce")
            .jsonPrimitive.content
    }

    private companion object {
        const val DEVICE_ID_KEY = "account:device-id"
    }
}
