package studio.hypertext.curfew.sync

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.RemoteCommandResultStage
import studio.hypertext.curfew.protocols.RemoteDeadlinePolicyKind
import studio.hypertext.curfew.protocols.SignedRemoteCommandEnvelope
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.DEVICE_ID
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.USER_ID
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.commandPayloadJson
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.jwks
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.now
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.signCommand
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.signReceipt
import kotlin.time.Duration.Companion.seconds

/** Unit tests for ES256 JWS verification, RFC 8785 JCS canonicalization, and receipt proof checks. */
class RemoteCommandJwsVerifierTest {
    private val keyPair = generateRecordKeys()
    private val otherKeyPair = generateRecordKeys()
    private val verificationKeys = jwks(keyPair)

    @Test
    fun acceptsValidFixedDurationAndNextScheduledUnlockCommands() {
        val fixed = signCommand(keyPair, commandPayloadJson())
        val fixedResult = RemoteCommandJwsCrypto.verifyCommand(fixed, verificationKeys, USER_ID, DEVICE_ID, now)
        assertTrue(fixedResult is RemoteCommandVerificationResult.Valid)
        assertEquals(
            RemoteDeadlinePolicyKind.FixedDuration,
            (fixedResult as RemoteCommandVerificationResult.Valid).command.deadlinePolicy.kind,
        )

        val nextUnlock =
            signCommand(
                keyPair,
                commandPayloadJson(deadlinePolicy = buildJsonObject { put("kind", "next_scheduled_unlock") }),
            )
        val unlockResult = RemoteCommandJwsCrypto.verifyCommand(nextUnlock, verificationKeys, USER_ID, DEVICE_ID, now)
        assertTrue(unlockResult is RemoteCommandVerificationResult.Valid)
        assertEquals(
            RemoteDeadlinePolicyKind.NextScheduledUnlock,
            (unlockResult as RemoteCommandVerificationResult.Valid).command.deadlinePolicy.kind,
        )
    }

    @Test
    fun matchesCurfewProtocolsV2GoldenVectorForResultDigest() {
        // Matches curfew-protocols/tests/vectors/v2-golden.json cryptography.remoteCommandResult.
        val result =
            RemoteCommandResult(
                commandId = "018f4f45-4d34-7d98-a6c5-4de1bd63a21c",
                deviceId = "018f4f45-7a98-7f53-89af-a4805f705d20",
                sequence = 42L,
                stage = RemoteCommandResultStage.Applied,
                resolvedAt = "2026-09-05T12:00:00.123Z",
                appliedDeadline = "2026-09-05T12:30:00.456Z",
            )
        val expectedCanonical =
            """{"appliedDeadline":"2026-09-05T12:30:00.456Z","commandId":"018f4f45-4d34-7d98-a6c5-4de1bd63a21c",""" +
                """"deviceId":"018f4f45-7a98-7f53-89af-a4805f705d20","resolvedAt":"2026-09-05T12:00:00.123Z",""" +
                """"sequence":42,"stage":"applied"}"""
        assertEquals(expectedCanonical, RemoteCommandJwsCrypto.canonicalResultJson(result))
        assertEquals("fklqwyZFhC9HaRAqnZyalSkC3UQLKW9nOMuNyCgttOY", RemoteCommandJwsCrypto.resultDigest(result))
    }

    @Test
    fun rejectsTamperedSignatureUnknownKidWrongHeaderAndWrongBindings() {
        val wrongSig = signCommand(otherKeyPair, commandPayloadJson())
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_SIGNATURE),
            RemoteCommandJwsCrypto.verifyCommand(wrongSig, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val unknownKid = signCommand(keyPair, commandPayloadJson(), kid = "unknown-kid")
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.UNKNOWN_KEY),
            RemoteCommandJwsCrypto.verifyCommand(unknownKid, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val wrongTyp = signCommand(keyPair, commandPayloadJson(), typ = RemoteCommandJwsCrypto.RECEIPT_JWS_TYPE)
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_HEADER),
            RemoteCommandJwsCrypto.verifyCommand(wrongTyp, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val wrongAlg = signCommand(keyPair, commandPayloadJson(), alg = "HS256")
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_HEADER),
            RemoteCommandJwsCrypto.verifyCommand(wrongAlg, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val wrongUser = signCommand(keyPair, commandPayloadJson(userId = "other-user"))
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.WRONG_USER),
            RemoteCommandJwsCrypto.verifyCommand(wrongUser, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val wrongDevice =
            signCommand(keyPair, commandPayloadJson(deviceId = "018f4f45-a055-7502-8b0c-7276bfe16c80"))
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.NON_TARGET_DEVICE),
            RemoteCommandJwsCrypto.verifyCommand(wrongDevice, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val wrongAudience = signCommand(keyPair, commandPayloadJson(audience = "other-audience"))
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_PAYLOAD),
            RemoteCommandJwsCrypto.verifyCommand(wrongAudience, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.MALFORMED_JWS),
            RemoteCommandJwsCrypto.verifyCommand(
                SignedRemoteCommandEnvelope("not.a.jws"),
                verificationKeys,
                USER_ID,
                DEVICE_ID,
                now,
            ),
        )
    }

    @Test
    fun classifiesExpiredCommandsAndRejectsInvalidClockOrDurationBounds() {
        val expired = signCommand(keyPair, commandPayloadJson(issuedAt = now - 60.seconds, expiresAt = now - 1.seconds))
        assertTrue(
            RemoteCommandJwsCrypto.verifyCommand(expired, verificationKeys, USER_ID, DEVICE_ID, now) is
                RemoteCommandVerificationResult.Expired,
        )

        val tooLongWindow =
            signCommand(keyPair, commandPayloadJson(issuedAt = now, expiresAt = now + 301.seconds))
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_CLOCK),
            RemoteCommandJwsCrypto.verifyCommand(tooLongWindow, verificationKeys, USER_ID, DEVICE_ID, now),
        )

        val shortDuration =
            signCommand(
                keyPair,
                commandPayloadJson(
                    deadlinePolicy =
                        buildJsonObject {
                            put("kind", "fixed_duration")
                            put("durationSeconds", 299L)
                        },
                ),
            )
        assertEquals(
            RemoteCommandVerificationResult.Rejected(RemoteCommandVerificationError.INVALID_PAYLOAD),
            RemoteCommandJwsCrypto.verifyCommand(shortDuration, verificationKeys, USER_ID, DEVICE_ID, now),
        )
    }

    @Test
    fun verifiesResultReceiptsAndRejectsExpiredTamperedOrMismatchedDigests() {
        val result =
            RemoteCommandResult(
                commandId = RemoteCommandTestFixtures.COMMAND_ID,
                deviceId = DEVICE_ID,
                sequence = 1L,
                stage = RemoteCommandResultStage.Applied,
                resolvedAt = now.toString(),
                appliedDeadline = (now + 1800.seconds).toString(),
            )
        assertEquals(
            ReceiptVerificationResult.Valid,
            RemoteCommandJwsCrypto.verifyResultReceipt(signReceipt(keyPair, result), result, verificationKeys, now),
        )
        assertEquals(
            ReceiptVerificationResult.Invalid(RemoteCommandVerificationError.INVALID_SIGNATURE),
            RemoteCommandJwsCrypto.verifyResultReceipt(
                signReceipt(otherKeyPair, result),
                result,
                verificationKeys,
                now,
            ),
        )
        assertEquals(
            ReceiptVerificationResult.Invalid(RemoteCommandVerificationError.EXPIRED),
            RemoteCommandJwsCrypto.verifyResultReceipt(
                signReceipt(keyPair, result, acceptedAt = now - 60.seconds, expiresAt = now - 1.seconds),
                result,
                verificationKeys,
                now,
            ),
        )
        assertEquals(
            ReceiptVerificationResult.Invalid(RemoteCommandVerificationError.RESULT_MISMATCH),
            RemoteCommandJwsCrypto.verifyResultReceipt(
                signReceipt(keyPair, result, digestOverride = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"),
                result,
                verificationKeys,
                now,
            ),
        )
    }
}
