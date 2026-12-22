package studio.hypertext.curfew.sync

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.checkpoint.HistoryRecord
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.protocols.CipherSuite
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.protocols.SignatureAlgorithm
import studio.hypertext.curfew.security.EncryptedRecordOpener
import studio.hypertext.curfew.security.EncryptedRecordSealer
import studio.hypertext.curfew.security.base64Url
import studio.hypertext.curfew.security.canonicalJson
import studio.hypertext.curfew.security.hkdfSha256
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Verifies the encrypted round-trip for `checkpoints` and `checkpoint_entries` using real
 * EC P-256 signing and verification through [EncryptedRecordSealer] and [EncryptedRecordOpener].
 */
class CheckpointSyncTransportTest {
    private fun generateEcKeyPair() =
        KeyPairGenerator
            .getInstance("EC")
            .apply {
                initialize(ECGenParameterSpec("secp256r1"))
            }.generateKeyPair()

    private fun testRootKey(): ByteArray = ByteArray(32) { index -> index.toByte() }

    private fun testSealer(privateKey: java.security.PrivateKey) =
        EncryptedRecordSealer { input ->
            val der =
                Signature.getInstance("SHA256withECDSA").run {
                    initSign(privateKey)
                    update(input)
                    sign()
                }
            derToP1363(der)
        }

    private fun testOpener(publicKey: java.security.PublicKey) =
        EncryptedRecordOpener { input, p1363 ->
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(publicKey)
                update(input)
                verify(p1363ToDer(p1363))
            }
        }

    private fun sampleDefinition(): CheckpointDefinition =
        CheckpointDefinition(
            id = "11111111-2222-4333-8444-555555555555",
            name = "Morning check-in",
            questions = listOf(CheckpointQuestion.YesNo(id = "slept", prompt = "Slept well?")),
            schedule = CheckpointSchedule.Fixed(LocalTime.of(8, 30)),
            weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
        )

    private fun sampleEntry(status: ResponseStatus = ResponseStatus.ANSWERED): HistoryRecord =
        HistoryRecord(
            response =
                CheckpointResponse(
                    id = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
                    checkpointId = "11111111-2222-4333-8444-555555555555",
                    checkpointName = "Morning check-in",
                    firedAt = Instant.parse("2026-11-30T02:00:00Z"),
                    status = status,
                    answers =
                        if (status ==
                            ResponseStatus.ANSWERED
                        ) {
                            mapOf("slept" to Answer.YesNo(true))
                        } else {
                            emptyMap()
                        },
                    resolvedAt =
                        if (status ==
                            ResponseStatus.ANSWERED
                        ) {
                            Instant.parse("2026-11-30T02:05:00Z")
                        } else {
                            null
                        },
                ),
            prompts = mapOf("slept" to "Slept well?"),
        )

    @Test
    fun definitionAndTombstoneRoundTripThroughEncryptedRecord() {
        val pair = generateEcKeyPair()
        val rootKey = testRootKey()
        val sealed =
            CheckpointRecordFactory.buildDefinitionRecord(
                definition = sampleDefinition(),
                rootKey = rootKey,
                writerDeviceId = "dddddddd-0000-4000-8000-000000000001",
                writerCounter = 1,
                version = 1,
                keyEpoch = 1,
                deleted = true,
                updatedAt = Instant.parse("2026-11-30T02:00:00Z"),
                sealer = testSealer(pair.private),
            )
        val wire = Json.encodeToString(sealed)
        val decodedWire = Json.decodeFromString(EncryptedRecord.serializer(), wire)
        assertEquals(EncryptedRecordNamespace.Checkpoints, decodedWire.namespace)

        val plaintext = testOpener(pair.public).open(decodedWire, rootKey).toString(StandardCharsets.UTF_8)
        val decoded = CheckpointSyncCodec.decodeDefinition(plaintext)
        assertTrue(decoded.deleted)
        assertEquals(sampleDefinition(), decoded.definition)
    }

    @Test
    fun answeredEntryRoundTripsAndOpenEntryIsSkipped() {
        val pair = generateEcKeyPair()
        val rootKey = testRootKey()
        assertNull(
            CheckpointRecordFactory.buildEntryRecord(
                record = sampleEntry(ResponseStatus.OPEN),
                zoneId = ZoneId.of("America/Los_Angeles"),
                rootKey = rootKey,
                writerDeviceId = "dddddddd-0000-4000-8000-000000000001",
                writerCounter = 1,
                version = 1,
                keyEpoch = 1,
                updatedAt = Instant.parse("2026-11-30T02:05:00Z"),
                sealer = testSealer(pair.private),
            ),
        )
        val sealed =
            checkNotNull(
                CheckpointRecordFactory.buildEntryRecord(
                    record = sampleEntry(),
                    zoneId = ZoneId.of("America/Los_Angeles"),
                    rootKey = rootKey,
                    writerDeviceId = "dddddddd-0000-4000-8000-000000000001",
                    writerCounter = 2,
                    version = 1,
                    keyEpoch = 1,
                    updatedAt = Instant.parse("2026-11-30T02:05:00Z"),
                    sealer = testSealer(pair.private),
                ),
            )
        assertEquals(EncryptedRecordNamespace.CheckpointEntries, sealed.namespace)
        val plaintext = testOpener(pair.public).open(sealed, rootKey).toString(StandardCharsets.UTF_8)
        val json = Json.parseToJsonElement(plaintext).jsonObject
        assertEquals("2026-11-29", json["askedOn"]?.jsonPrimitive?.content)
        assertEquals("answered", json["status"]?.jsonPrimitive?.content)
    }

    @Test(expected = IllegalArgumentException::class)
    fun wrongVerifierRejectsEncryptedRecord() {
        val writer = generateEcKeyPair()
        val wrong = generateEcKeyPair()
        val rootKey = testRootKey()
        val sealed =
            CheckpointRecordFactory.buildDefinitionRecord(
                definition = sampleDefinition(),
                rootKey = rootKey,
                writerDeviceId = "dddddddd-0000-4000-8000-000000000001",
                writerCounter = 1,
                version = 1,
                keyEpoch = 1,
                updatedAt = Instant.parse("2026-11-30T02:00:00Z"),
                sealer = testSealer(writer.private),
            )
        testOpener(wrong.public).open(sealed, rootKey)
    }

    @Test(expected = IllegalArgumentException::class)
    fun tamperedCiphertextRejectsEncryptedRecord() {
        val writer = generateEcKeyPair()
        val rootKey = testRootKey()
        val sealed =
            CheckpointRecordFactory.buildDefinitionRecord(
                definition = sampleDefinition(),
                rootKey = rootKey,
                writerDeviceId = "dddddddd-0000-4000-8000-000000000001",
                writerCounter = 1,
                version = 1,
                keyEpoch = 1,
                updatedAt = Instant.parse("2026-11-30T02:00:00Z"),
                sealer = testSealer(writer.private),
            )
        testOpener(writer.public).open(sealed.copy(ciphertext = "AAAA"), rootKey)
    }

    @Test
    fun opensARecordWhoseTimestampWasWrittenWithZeroMilliseconds() {
        val pair = generateEcKeyPair()
        val rootKey = testRootKey()
        val plaintext = "{}".toByteArray()

        val record = sealWithTimestampText("2026-11-30T02:00:00.000Z", plaintext, rootKey, pair.private)

        assertEquals("{}", testOpener(pair.public).open(record, rootKey).toString(StandardCharsets.UTF_8))
    }

    /** Seals the way the Mac app does, which signs its own timestamp text instead of `Instant.toString()`. */
    private fun sealWithTimestampText(
        updatedAt: String,
        plaintext: ByteArray,
        rootKey: ByteArray,
        privateKey: java.security.PrivateKey,
    ): EncryptedRecord {
        val nonce = ByteArray(12) { 7 }
        val header =
            arrayOf<Pair<String, Any>>(
                "keyEpoch" to 1L,
                "namespace" to "checkpoints",
                "recordId" to "11111111-2222-4333-8444-555555555555",
                "updatedAt" to updatedAt,
                "version" to 1L,
                "writerCounter" to 1L,
                "writerDeviceId" to "dddddddd-0000-4000-8000-000000000001",
            )
        val aad = canonicalJson("cipherSuite" to "AES-256-GCM", *header).toByteArray()
        val digest = base64Url(MessageDigest.getInstance("SHA-256").digest(aad))
        val key =
            hkdfSha256(
                rootKey,
                "curfew-encrypted-record-v2".toByteArray(),
                "namespace=checkpoints;keyEpoch=1".toByteArray(),
                32,
            )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        val ciphertext = base64Url(cipher.doFinal(plaintext))
        val signed =
            canonicalJson(
                *listOf<Pair<String, Any>>(
                    "aadDigest" to digest,
                    "cipherSuite" to "AES-256-GCM",
                    "ciphertext" to ciphertext,
                    "nonce" to base64Url(nonce),
                    "signatureAlgorithm" to "ES256-P1363-SHA256",
                    *header,
                ).sortedBy { it.first }.toTypedArray(),
            ).toByteArray()
        val signature =
            Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initSign(privateKey)
                update(signed)
                sign()
            }
        return EncryptedRecord(
            aadDigest = digest,
            cipherSuite = CipherSuite.AES256Gcm,
            ciphertext = ciphertext,
            keyEpoch = 1,
            namespace = EncryptedRecordNamespace.Checkpoints,
            nonce = base64Url(nonce),
            recordId = "11111111-2222-4333-8444-555555555555",
            signature = base64Url(signature),
            signatureAlgorithm = SignatureAlgorithm.Es256P1363Sha256,
            updatedAt = updatedAt,
            version = 1,
            writerCounter = 1,
            writerDeviceId = "dddddddd-0000-4000-8000-000000000001",
        )
    }

    private fun derToP1363(der: ByteArray): ByteArray {
        val rLen = der[3].toInt() and 0xFF
        val rBytes = der.copyOfRange(4, 4 + rLen)
        val sStart = 4 + rLen + 2
        val sLen = der[4 + rLen + 1].toInt() and 0xFF
        val sBytes = der.copyOfRange(sStart, sStart + sLen)
        val out = ByteArray(64)
        rBytes.takeLast(32).toByteArray().let { it.copyInto(out, 32 - it.size) }
        sBytes.takeLast(32).toByteArray().let { it.copyInto(out, 64 - it.size) }
        return out
    }

    private fun p1363ToDer(p1363: ByteArray): ByteArray {
        fun encodeInt(raw: ByteArray): ByteArray {
            var start = 0
            while (start < raw.size - 1 && raw[start] == 0.toByte()) start++
            val body = raw.copyOfRange(start, raw.size)
            val padded = if ((body[0].toInt() and 0x80) != 0) byteArrayOf(0) + body else body
            return byteArrayOf(0x02, padded.size.toByte()) + padded
        }
        val r = encodeInt(p1363.copyOfRange(0, 32))
        val s = encodeInt(p1363.copyOfRange(32, 64))
        return byteArrayOf(0x30, (r.size + s.size).toByte()) + r + s
    }
}
