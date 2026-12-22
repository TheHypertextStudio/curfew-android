package studio.hypertext.curfew.security

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec

/** Checks another enrolled device's ES256 record signatures with the P-256 key the account lists for it. */
class DeviceSignatureVerifier(
    x: String,
    y: String,
) : RecordVerifier {
    private val publicKey: PublicKey = p256PublicKey(decodeBase64Url(x), decodeBase64Url(y))

    override fun verify(
        canonicalInput: ByteArray,
        signature: ByteArray,
    ): Boolean {
        if (signature.size != P1363_BYTES) return false
        return Signature.getInstance("SHA256withECDSA").run {
            initVerify(publicKey)
            update(canonicalInput)
            runCatching { verify(p1363ToDer(signature)) }.getOrDefault(false)
        }
    }

    private companion object {
        const val P1363_BYTES = 64

        fun p256PublicKey(
            x: ByteArray,
            y: ByteArray,
        ): PublicKey {
            val curve =
                AlgorithmParameters.getInstance("EC").run {
                    init(ECGenParameterSpec("secp256r1"))
                    getParameterSpec(ECParameterSpec::class.java)
                }
            return KeyFactory
                .getInstance("EC")
                .generatePublic(ECPublicKeySpec(ECPoint(BigInteger(1, x), BigInteger(1, y)), curve))
        }

        // Java only verifies DER signatures, while the wire format carries raw r || s.
        fun p1363ToDer(signature: ByteArray): ByteArray {
            val r = derInteger(signature.copyOfRange(0, P1363_BYTES / 2))
            val s = derInteger(signature.copyOfRange(P1363_BYTES / 2, P1363_BYTES))
            return byteArrayOf(0x30, (r.size + s.size).toByte()) + r + s
        }

        fun derInteger(unsigned: ByteArray): ByteArray {
            val body = BigInteger(1, unsigned).toByteArray()
            return byteArrayOf(0x02, body.size.toByte()) + body
        }
    }
}
