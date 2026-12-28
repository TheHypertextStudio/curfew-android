package studio.hypertext.curfew.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import studio.hypertext.curfew.protocols.Alg
import studio.hypertext.curfew.protocols.Crv
import studio.hypertext.curfew.protocols.Kty
import studio.hypertext.curfew.protocols.RemoteCommandJWK
import studio.hypertext.curfew.protocols.RemoteCommandJWKS
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.SignedRemoteCommandEnvelope
import studio.hypertext.curfew.protocols.SignedRemoteCommandResultReceiptEnvelope
import studio.hypertext.curfew.protocols.Use
import studio.hypertext.curfew.security.base64Url
import java.math.BigInteger
import java.security.KeyPair
import java.security.interfaces.ECPublicKey
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Reusable ES256 JWS test builder matching `curfew-protocols/schemas/remote-command.json`. */
internal object RemoteCommandTestFixtures {
    const val USER_ID = "user-123"
    const val DEVICE_ID = "018f4f45-a055-7502-8b0c-7276bfe16c8f"
    const val COMMAND_ID = "018f4f45-4d34-7d98-a6c5-4de1bd63a21c"
    const val IDEMPOTENCY_KEY = "AbCdEfGhIjKlMnOpQrStUvWx"
    const val NONCE = "ZzYyXxWwVvUuTtSsRrQqPpOo"
    const val SCHEDULE_DIGEST = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
    const val STATUS_VERSION = 3L
    const val KEY_ID = "cmd-key-1"

    val now: Instant = Instant.parse("2026-12-28T22:00:00Z")

    fun jwks(
        keys: KeyPair,
        kid: String = KEY_ID,
    ): RemoteCommandJWKS = RemoteCommandJWKS(keys = listOf(jwk(keys, kid)))

    fun jwk(
        keys: KeyPair,
        kid: String = KEY_ID,
    ): RemoteCommandJWK {
        val point = (keys.public as ECPublicKey).w
        return RemoteCommandJWK(
            alg = Alg.Es256,
            crv = Crv.P256,
            kid = kid,
            kty = Kty.Ec,
            use = Use.Sig,
            x = fixedCoordinate(point.affineX),
            y = fixedCoordinate(point.affineY),
        )
    }

    fun commandPayloadJson(
        commandId: String = COMMAND_ID,
        idempotencyKey: String = IDEMPOTENCY_KEY,
        userId: String = USER_ID,
        deviceId: String = DEVICE_ID,
        sequence: Long = 1L,
        deadlinePolicy: JsonObject =
            buildJsonObject {
                put("kind", "fixed_duration")
                put("durationSeconds", 1800L)
            },
        issuedAt: Instant = now - 5.seconds,
        expiresAt: Instant = now + 120.seconds,
        audience: String = RemoteCommandJwsCrypto.COORDINATOR_AUDIENCE,
        statusVersion: Long = STATUS_VERSION,
        scheduleDigest: String = SCHEDULE_DIGEST,
        nonce: String = NONCE,
    ): JsonObject =
        buildJsonObject {
            put("commandId", commandId)
            put("idempotencyKey", idempotencyKey)
            put("userId", userId)
            put("deviceId", deviceId)
            put("sequence", sequence)
            put("kind", "lock_device")
            put("deadlinePolicy", deadlinePolicy)
            put("issuedAt", issuedAt.toString())
            put("expiresAt", expiresAt.toString())
            put("nonce", nonce)
            put("coordinatorAudience", audience)
            put("statusVersion", statusVersion)
            put("scheduleDigest", scheduleDigest)
        }

    fun signCommand(
        keys: KeyPair,
        payload: JsonObject = commandPayloadJson(),
        alg: String = "ES256",
        kid: String = KEY_ID,
        typ: String = RemoteCommandJwsCrypto.COMMAND_JWS_TYPE,
    ): SignedRemoteCommandEnvelope = SignedRemoteCommandEnvelope(signCompactJws(keys, payload, alg, kid, typ))

    fun signReceipt(
        keys: KeyPair,
        result: RemoteCommandResult,
        kid: String = KEY_ID,
        digestOverride: String? = null,
        acceptedAt: Instant = now,
        expiresAt: Instant = now + 300.seconds,
        audience: String = RemoteCommandJwsCrypto.COORDINATOR_AUDIENCE,
        typ: String = RemoteCommandJwsCrypto.RECEIPT_JWS_TYPE,
    ): SignedRemoteCommandResultReceiptEnvelope {
        val proof =
            buildJsonObject {
                put("commandId", result.commandId)
                put("deviceId", result.deviceId)
                put("sequence", result.sequence)
                put("resultDigest", digestOverride ?: RemoteCommandJwsCrypto.resultDigest(result))
                put("acceptedAt", acceptedAt.toString())
                put("expiresAt", expiresAt.toString())
                put("coordinatorAudience", audience)
            }
        return SignedRemoteCommandResultReceiptEnvelope(signCompactJws(keys, proof, "ES256", kid, typ))
    }

    fun signCompactJws(
        keys: KeyPair,
        payload: JsonObject,
        alg: String,
        kid: String,
        typ: String,
    ): String {
        val header =
            buildJsonObject {
                put("alg", alg)
                put("kid", kid)
                put("typ", typ)
            }
        val encodedHeader = base64Url(Json.encodeToString(JsonObject.serializer(), header).toByteArray(Charsets.UTF_8))
        val encodedPayload =
            base64Url(Json.encodeToString(JsonObject.serializer(), payload).toByteArray(Charsets.UTF_8))
        val signingInput = "$encodedHeader.$encodedPayload"
        val signature = signRecord(keys, signingInput.toByteArray(Charsets.UTF_8))
        return "$signingInput.${base64Url(signature)}"
    }

    private fun fixedCoordinate(value: BigInteger): String {
        val bytes = value.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        return base64Url(ByteArray(32 - bytes.size) + bytes)
    }
}
