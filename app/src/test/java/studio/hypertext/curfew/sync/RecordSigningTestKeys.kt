package studio.hypertext.curfew.sync

import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.AccountPublicKeyJWK
import studio.hypertext.curfew.protocols.Crv
import studio.hypertext.curfew.protocols.Kty
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import kotlin.io.encoding.Base64

/** Epoch 3 proves that records carry the device's own epoch and not the default of 1. */
internal const val TEST_KEY_EPOCH = 3L

internal fun generateRecordKeys(): KeyPair =
    KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

internal fun signRecord(
    keys: KeyPair,
    input: ByteArray,
): ByteArray =
    Signature.getInstance("SHA256withECDSAinP1363Format").run {
        initSign(keys.private)
        update(input)
        sign()
    }

internal fun testEnrollment(
    id: String,
    keys: KeyPair,
): AccountDeviceEnrollment {
    val point = (keys.public as ECPublicKey).w
    val jwk = AccountPublicKeyJWK(Crv.P256, Kty.Ec, coordinate(point.affineX), coordinate(point.affineY))
    return AccountDeviceEnrollment(id, jwk, "2026-12-01T00:00:00Z", TEST_KEY_EPOCH, "0.1", jwk)
}

private fun coordinate(value: BigInteger): String {
    val bytes = value.toByteArray().takeLast(32).toByteArray()
    return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(ByteArray(32 - bytes.size) + bytes)
}
