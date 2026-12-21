package studio.hypertext.curfew.security

import studio.hypertext.curfew.protocols.CipherSuite
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.SignatureAlgorithm
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

fun interface RecordVerifier {
    /** Returns true when [signature] is a valid 64-byte IEEE P1363 r || s ES256 signature for [canonicalInput]. */
    fun verify(
        canonicalInput: ByteArray,
        signature: ByteArray,
    ): Boolean
}

/**
 * Verifies and decrypts an [EncryptedRecord] sealed by [EncryptedRecordSealer] or a peer Curfew client.
 * Mirrors the exact HKDF-SHA256 derivation, canonical AAD, `aadDigest`, and ES256 signature input.
 */
class EncryptedRecordOpener(
    private val verifier: RecordVerifier,
) {
    fun open(
        record: EncryptedRecord,
        rootKey: ByteArray,
    ): ByteArray {
        require(rootKey.size == 32) { "account root key must contain 256 bits" }
        require(record.cipherSuite == CipherSuite.AES256Gcm) { "unsupported cipher suite" }
        require(record.signatureAlgorithm == SignatureAlgorithm.Es256P1363Sha256) {
            "unsupported signature algorithm"
        }
        val nonce = decodeBase64Url(record.nonce)
        require(nonce.size == 12) { "AES-GCM nonce must contain 96 bits" }
        val signature = decodeBase64Url(record.signature)
        require(signature.size == 64) { "ES256 signature must use 64-byte P1363 encoding" }
        val ciphertext = decodeBase64Url(record.ciphertext)
        val updatedAt = Instant.parse(record.updatedAt)

        val aad =
            canonicalJson(
                "cipherSuite" to CipherSuite.AES256Gcm.value,
                "keyEpoch" to record.keyEpoch,
                "namespace" to record.namespace.value,
                "recordId" to record.recordId,
                "updatedAt" to updatedAt.toString(),
                "version" to record.version,
                "writerCounter" to record.writerCounter,
                "writerDeviceId" to record.writerDeviceId,
            ).toByteArray(StandardCharsets.UTF_8)
        val expectedDigest = base64Url(MessageDigest.getInstance("SHA-256").digest(aad))
        require(expectedDigest == record.aadDigest) { "encrypted record AAD digest mismatch" }

        val signatureInput =
            canonicalJson(
                "aadDigest" to record.aadDigest,
                "cipherSuite" to CipherSuite.AES256Gcm.value,
                "ciphertext" to record.ciphertext,
                "keyEpoch" to record.keyEpoch,
                "namespace" to record.namespace.value,
                "nonce" to record.nonce,
                "recordId" to record.recordId,
                "signatureAlgorithm" to SignatureAlgorithm.Es256P1363Sha256.value,
                "updatedAt" to updatedAt.toString(),
                "version" to record.version,
                "writerCounter" to record.writerCounter,
                "writerDeviceId" to record.writerDeviceId,
            ).toByteArray(StandardCharsets.UTF_8)
        require(verifier.verify(signatureInput, signature)) {
            "encrypted record signature verification failed"
        }

        val namespaceKey =
            hkdfSha256(
                inputKeyMaterial = rootKey,
                salt = "curfew-encrypted-record-v2".toByteArray(StandardCharsets.UTF_8),
                info =
                    "namespace=${record.namespace.value};keyEpoch=${record.keyEpoch}"
                        .toByteArray(StandardCharsets.UTF_8),
                length = 32,
            )
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(namespaceKey, "AES"),
            GCMParameterSpec(128, nonce),
        )
        cipher.updateAAD(aad)
        return runCatching { cipher.doFinal(ciphertext) }.getOrElse { error ->
            throw IllegalArgumentException("encrypted record decryption failed", error)
        }
    }
}

internal fun decodeBase64Url(value: String): ByteArray = Base64.getUrlDecoder().decode(value)
