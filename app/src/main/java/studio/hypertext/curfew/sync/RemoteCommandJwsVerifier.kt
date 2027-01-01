package studio.hypertext.curfew.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import studio.hypertext.curfew.protocols.Alg
import studio.hypertext.curfew.protocols.CoordinatorAudience
import studio.hypertext.curfew.protocols.Crv
import studio.hypertext.curfew.protocols.Kty
import studio.hypertext.curfew.protocols.RemoteCommandJWKS
import studio.hypertext.curfew.protocols.RemoteCommandKind
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.RemoteCommandResultReceiptProof
import studio.hypertext.curfew.protocols.RemoteDeadlinePolicyKind
import studio.hypertext.curfew.protocols.RemoteLockCommand
import studio.hypertext.curfew.protocols.SignedRemoteCommandEnvelope
import studio.hypertext.curfew.protocols.SignedRemoteCommandResultReceiptEnvelope
import studio.hypertext.curfew.protocols.Use
import studio.hypertext.curfew.security.DeviceSignatureVerifier
import studio.hypertext.curfew.security.base64Url
import studio.hypertext.curfew.security.decodeBase64Url
import java.security.MessageDigest
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Failure reasons emitted by ES256 compact JWS verification for commands and result receipts. */
internal enum class RemoteCommandVerificationError {
    MALFORMED_JWS,
    INVALID_HEADER,
    UNKNOWN_KEY,
    INVALID_KEY,
    INVALID_SIGNATURE,
    INVALID_PAYLOAD,
    INVALID_AUDIENCE,
    WRONG_USER,
    NON_TARGET_DEVICE,
    INVALID_CLOCK,
    EXPIRED,
    RESULT_MISMATCH,
}

/** Verified outcome for one [SignedRemoteCommandEnvelope]. */
internal sealed interface RemoteCommandVerificationResult {
    /** Signature and all policy invariants passed; command is ready to apply. */
    data class Valid(
        val command: RemoteLockCommand,
    ) : RemoteCommandVerificationResult

    /** Signature, identity, and clock window are valid, but [command] has already expired. */
    data class Expired(
        val command: RemoteLockCommand,
    ) : RemoteCommandVerificationResult

    /** Envelope failed cryptographic, header, identity, or schema validation. */
    data class Rejected(
        val error: RemoteCommandVerificationError,
    ) : RemoteCommandVerificationResult
}

/** Verified outcome for one [SignedRemoteCommandResultReceiptEnvelope]. */
internal sealed interface ReceiptVerificationResult {
    /** Receipt proof matches the submitted terminal result and is currently valid. */
    data object Valid : ReceiptVerificationResult

    /** Receipt failed verification or did not match the expected terminal result. */
    data class Invalid(
        val error: RemoteCommandVerificationError,
    ) : ReceiptVerificationResult
}

@Serializable
private data class CoordinatorJwsHeader(
    val alg: String,
    val kid: String,
    val typ: String,
)

/**
 * Shared ES256 compact JWS verification, schema validation, and RFC 8785 JCS canonical hashing
 * matching `curfew-protocols/schemas/remote-command.json` and `curfew-sync`.
 */
internal object RemoteCommandJwsCrypto {
    const val COMMAND_JWS_TYPE = "curfew-command+jwt"
    const val RECEIPT_JWS_TYPE = "curfew-result-receipt+jwt"
    const val COORDINATOR_AUDIENCE = "curfew-device-agent"
    const val MIN_FIXED_DURATION_SECONDS = 300L
    const val MAX_FIXED_DURATION_SECONDS = 43_200L
    private const val MAX_JWKS_KEYS = 8
    private const val MAX_KID_LENGTH = 80
    private const val MAX_USER_ID_LENGTH = 128
    private const val SIGNATURE_BYTES = 64
    private const val SIGNATURE_SEGMENT_LENGTH = 86
    private const val MAX_TOKEN_LIFETIME_SECONDS = 300L
    private const val MAX_FUTURE_CLOCK_SKEW_SECONDS = 60L

    private val strictJson = Json { ignoreUnknownKeys = false }
    private val base64UrlRegex = Regex("^[A-Za-z0-9_-]+$")
    private val sha256Base64UrlRegex = Regex("^[A-Za-z0-9_-]{43}$")
    private val entropyTokenRegex = Regex("^[A-Za-z0-9_-]{22,86}$")
    private val canonicalUuidRegex =
        Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    private val utcInstantRegex =
        Regex("^[0-9]{4}-(0[1-9]|1[0-2])-([0-2][0-9]|3[01])T([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9](\\.[0-9]{1,9})?Z$")
    private val receiptInstantRegex =
        Regex("^[0-9]{4}-(0[1-9]|1[0-2])-([0-2][0-9]|3[01])T([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9](\\.[0-9]{1,3})?Z$")

    /** Validates that [jwks] obeys protocol key-set bounds, EC P-256 ES256 sig parameters, and unique `kid`s. */
    fun isValidJwks(jwks: RemoteCommandJWKS): Boolean {
        if (jwks.keys.isEmpty() || jwks.keys.size > MAX_JWKS_KEYS) return false
        val kids = HashSet<String>(jwks.keys.size)
        return jwks.keys.all { key ->
            key.kty == Kty.Ec &&
                key.crv == Crv.P256 &&
                key.alg == Alg.Es256 &&
                key.use == Use.Sig &&
                key.kid.isNotEmpty() &&
                key.kid.length <= MAX_KID_LENGTH &&
                kids.add(key.kid) &&
                sha256Base64UrlRegex.matches(key.x) &&
                sha256Base64UrlRegex.matches(key.y)
        }
    }

    /** Verifies a [SignedRemoteCommandEnvelope] against [jwks] and expected account/device bindings. */
    fun verifyCommand(
        envelope: SignedRemoteCommandEnvelope,
        jwks: RemoteCommandJWKS,
        expectedUserId: String,
        expectedDeviceId: String,
        now: Instant,
    ): RemoteCommandVerificationResult {
        if (expectedUserId.isEmpty() || expectedUserId.length > MAX_USER_ID_LENGTH) {
            return RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_PAYLOAD)
        }
        val payloadBytes =
            verifyCompactJws(envelope.compactJws, COMMAND_JWS_TYPE, jwks)
                .getOrElse { return RemoteCommandVerificationResult.Rejected(it) }
        val command =
            runCatching { strictJson.decodeFromString<RemoteLockCommand>(payloadBytes.toString(Charsets.UTF_8)) }
                .getOrElse {
                    return RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_PAYLOAD)
                }
        val error = validateCommandPayload(command, expectedUserId, expectedDeviceId, now)
        if (error == RemoteCommandVerificationError.EXPIRED) {
            return RemoteCommandVerificationResult.Expired(command)
        }
        if (error != null) return RemoteCommandVerificationResult.Rejected(error)
        return RemoteCommandVerificationResult.Valid(command)
    }

    /** Verifies a [SignedRemoteCommandResultReceiptEnvelope] before clearing [result] from the outbox. */
    fun verifyResultReceipt(
        envelope: SignedRemoteCommandResultReceiptEnvelope,
        result: RemoteCommandResult,
        jwks: RemoteCommandJWKS,
        now: Instant,
    ): ReceiptVerificationResult {
        val payloadBytes =
            verifyCompactJws(envelope.compactJws, RECEIPT_JWS_TYPE, jwks)
                .getOrElse { return ReceiptVerificationResult.Invalid(it) }
        val proof =
            runCatching {
                strictJson.decodeFromString<RemoteCommandResultReceiptProof>(payloadBytes.toString(Charsets.UTF_8))
            }.getOrElse {
                return ReceiptVerificationResult.Invalid(RemoteCommandVerificationError.INVALID_PAYLOAD)
            }
        val expectedDigest = resultDigest(result)
        val acceptedAt = parseInstant(proof.acceptedAt, receiptInstantRegex)
        val expiresAt = parseInstant(proof.expiresAt, receiptInstantRegex)
        val bindingMatches =
            proof.coordinatorAudience == CoordinatorAudience.CurfewDeviceAgent &&
                proof.sequence >= 1L &&
                proof.sequence == result.sequence &&
                proof.commandId.equals(result.commandId, ignoreCase = true) &&
                proof.deviceId.equals(result.deviceId, ignoreCase = true) &&
                proof.resultDigest == expectedDigest &&
                acceptedAt != null &&
                expiresAt != null &&
                expiresAt > acceptedAt &&
                (expiresAt - acceptedAt) <= MAX_TOKEN_LIFETIME_SECONDS.seconds &&
                acceptedAt <= now + MAX_FUTURE_CLOCK_SKEW_SECONDS.seconds
        if (!bindingMatches) {
            return ReceiptVerificationResult.Invalid(RemoteCommandVerificationError.RESULT_MISMATCH)
        }
        if (expiresAt <= now) {
            return ReceiptVerificationResult.Invalid(RemoteCommandVerificationError.EXPIRED)
        }
        return ReceiptVerificationResult.Valid
    }

    /**
     * Computes the unpadded base64url SHA-256 digest over the RFC 8785 JCS canonical UTF-8 bytes
     * of [result], omitting absent variant fields (`appliedDeadline`, `rejectionCode`).
     */
    fun resultDigest(result: RemoteCommandResult): String {
        val canonical = canonicalResultJson(result)
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return base64Url(digest)
    }

    /** Serializes [result] in RFC 8785 JCS canonical form with absent optional variant fields omitted. */
    fun canonicalResultJson(result: RemoteCommandResult): String {
        val obj =
            buildJsonObject {
                put("commandId", result.commandId)
                put("deviceId", result.deviceId)
                put("sequence", result.sequence)
                put("stage", result.stage.value)
                put("resolvedAt", result.resolvedAt)
                result.appliedDeadline?.let { put("appliedDeadline", it) }
                result.rejectionCode?.let { put("rejectionCode", it.value) }
            }
        return canonicalJson(obj)
    }

    /** Encodes an arbitrary [JsonElement] in RFC 8785 JCS order (UTF-16 code-unit sorted keys). */
    fun canonicalJson(element: JsonElement): String =
        when (element) {
            JsonNull -> {
                "null"
            }

            is JsonPrimitive -> {
                canonicalPrimitive(element)
            }

            is JsonArray -> {
                element.joinToString(prefix = "[", postfix = "]", separator = ",", transform = ::canonicalJson)
            }

            is JsonObject -> {
                element.entries
                    .sortedBy { it.key }
                    .joinToString(prefix = "{", postfix = "}", separator = ",") { (key, value) ->
                        "${escapeJsonString(key)}:${canonicalJson(value)}"
                    }
            }
        }

    private fun verifyCompactJws(
        compactJws: String,
        expectedType: String,
        jwks: RemoteCommandJWKS,
    ): JwsResult<ByteArray> {
        val segments = compactJws.split('.')
        if (segments.size != 3 ||
            segments[0].isEmpty() ||
            segments[1].isEmpty() ||
            segments[2].length != SIGNATURE_SEGMENT_LENGTH ||
            segments.any { !base64UrlRegex.matches(it) }
        ) {
            return JwsResult.Failure(RemoteCommandVerificationError.MALFORMED_JWS)
        }
        val headerBytes =
            decodeStrict(segments[0]) ?: return JwsResult.Failure(RemoteCommandVerificationError.MALFORMED_JWS)
        val payloadBytes =
            decodeStrict(segments[1]) ?: return JwsResult.Failure(RemoteCommandVerificationError.MALFORMED_JWS)
        val signatureBytes =
            decodeStrict(segments[2]) ?: return JwsResult.Failure(RemoteCommandVerificationError.MALFORMED_JWS)
        if (signatureBytes.size != SIGNATURE_BYTES) {
            return JwsResult.Failure(RemoteCommandVerificationError.MALFORMED_JWS)
        }
        val header =
            runCatching { strictJson.decodeFromString<CoordinatorJwsHeader>(headerBytes.toString(Charsets.UTF_8)) }
                .getOrNull()
        if (header == null ||
            header.alg != "ES256" ||
            header.typ != expectedType ||
            header.kid.isEmpty() ||
            header.kid.length > MAX_KID_LENGTH
        ) {
            return JwsResult.Failure(RemoteCommandVerificationError.INVALID_HEADER)
        }
        if (!isValidJwks(jwks)) return JwsResult.Failure(RemoteCommandVerificationError.INVALID_KEY)
        val matchingKeys = jwks.keys.filter { it.kid == header.kid }
        if (matchingKeys.isEmpty()) return JwsResult.Failure(RemoteCommandVerificationError.UNKNOWN_KEY)
        if (matchingKeys.size != 1) return JwsResult.Failure(RemoteCommandVerificationError.INVALID_KEY)
        val key = matchingKeys.single()
        val verifier =
            runCatching { DeviceSignatureVerifier(key.x, key.y) }
                .getOrElse { return JwsResult.Failure(RemoteCommandVerificationError.INVALID_KEY) }
        val signingInput = "${segments[0]}.${segments[1]}".toByteArray(Charsets.UTF_8)
        if (!verifier.verify(signingInput, signatureBytes)) {
            return JwsResult.Failure(RemoteCommandVerificationError.INVALID_SIGNATURE)
        }
        return JwsResult.Success(payloadBytes)
    }

    private fun validateCommandPayload(
        command: RemoteLockCommand,
        expectedUserId: String,
        expectedDeviceId: String,
        now: Instant,
    ): RemoteCommandVerificationError? {
        val policyValid =
            when (command.deadlinePolicy.kind) {
                RemoteDeadlinePolicyKind.FixedDuration -> {
                    command.deadlinePolicy.durationSeconds in MIN_FIXED_DURATION_SECONDS..MAX_FIXED_DURATION_SECONDS
                }

                RemoteDeadlinePolicyKind.NextScheduledUnlock -> {
                    command.deadlinePolicy.durationSeconds == null
                }
            }
        val structurallyValid =
            command.kind == RemoteCommandKind.LockDevice &&
                canonicalUuidRegex.matches(command.commandId) &&
                canonicalUuidRegex.matches(command.deviceId) &&
                entropyTokenRegex.matches(command.idempotencyKey) &&
                entropyTokenRegex.matches(command.nonce) &&
                sha256Base64UrlRegex.matches(command.scheduleDigest) &&
                command.sequence >= 1L &&
                command.statusVersion >= 0L &&
                command.userId.isNotEmpty() &&
                command.userId.length <= MAX_USER_ID_LENGTH &&
                policyValid
        if (!structurallyValid) return RemoteCommandVerificationError.INVALID_PAYLOAD
        if (command.coordinatorAudience != CoordinatorAudience.CurfewDeviceAgent) {
            return RemoteCommandVerificationError.INVALID_AUDIENCE
        }
        if (command.userId != expectedUserId) return RemoteCommandVerificationError.WRONG_USER
        if (command.deviceId != expectedDeviceId.lowercase()) {
            return RemoteCommandVerificationError.NON_TARGET_DEVICE
        }
        val issuedAt =
            parseInstant(command.issuedAt, utcInstantRegex)
                ?: return RemoteCommandVerificationError.INVALID_PAYLOAD
        val expiresAt =
            parseInstant(command.expiresAt, utcInstantRegex)
                ?: return RemoteCommandVerificationError.INVALID_PAYLOAD
        if (expiresAt <= issuedAt ||
            (expiresAt - issuedAt) > MAX_TOKEN_LIFETIME_SECONDS.seconds ||
            issuedAt > now + MAX_FUTURE_CLOCK_SKEW_SECONDS.seconds
        ) {
            return RemoteCommandVerificationError.INVALID_CLOCK
        }
        if (expiresAt <= now) return RemoteCommandVerificationError.EXPIRED
        return null
    }

    private fun parseInstant(
        value: String,
        regex: Regex,
    ): Instant? {
        if (!regex.matches(value)) return null
        return runCatching { Instant.parse(value) }.getOrNull()
    }

    private fun decodeStrict(segment: String): ByteArray? = runCatching { decodeBase64Url(segment) }.getOrNull()

    private fun canonicalPrimitive(primitive: JsonPrimitive): String =
        if (primitive.isString) escapeJsonString(primitive.content) else primitive.content

    private fun escapeJsonString(value: String): String =
        buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> {
                        append("\\\"")
                    }

                    '\\' -> {
                        append("\\\\")
                    }

                    '\b' -> {
                        append("\\b")
                    }

                    '\u000c' -> {
                        append("\\f")
                    }

                    '\n' -> {
                        append("\\n")
                    }

                    '\r' -> {
                        append("\\r")
                    }

                    '\t' -> {
                        append("\\t")
                    }

                    else -> {
                        if (ch.code < 0x20) {
                            append("\\u")
                            append(ch.code.toString(16).padStart(4, '0'))
                        } else {
                            append(ch)
                        }
                    }
                }
            }
            append('"')
        }
}

private sealed interface JwsResult<out T> {
    data class Success<T>(
        val value: T,
    ) : JwsResult<T>

    data class Failure(
        val error: RemoteCommandVerificationError,
    ) : JwsResult<Nothing>
}

private inline fun <T> JwsResult<T>.getOrElse(onFailure: (RemoteCommandVerificationError) -> Nothing): T =
    when (this) {
        is JwsResult.Success -> value
        is JwsResult.Failure -> onFailure(error)
    }
