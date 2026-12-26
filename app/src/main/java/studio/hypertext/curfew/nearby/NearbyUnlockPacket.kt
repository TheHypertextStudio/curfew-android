package studio.hypertext.curfew.nearby

import studio.hypertext.curfew.security.hkdfSha256
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * One datagram Curfew devices send each other over the local network, so a morning unlock opens the
 * others while the internet is down.
 *
 * Every packet has the same size and holds nothing readable. A packet with an unlock looks like one
 * without, because devices also send empty packets. `docs/nearby-unlock.md` in curfew-protocols
 * defines the format that Curfew for Mac shares.
 */
internal object NearbyUnlockPacket {
    /** Fits one unfragmented packet on any network Curfew meets. */
    const val SIZE = 1_200

    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private const val LENGTH_BYTES = 2
    private const val KEY_BYTES = 32

    /** The most a sealed record may weigh and still fit. */
    const val MAX_RECORD_BYTES = SIZE - NONCE_BYTES - TAG_BYTES - LENGTH_BYTES

    private val label = "curfew-nearby-unlock-v1".toByteArray()

    /** Seals [record], or an empty packet when it is null. Returns null when the record doesn't fit. */
    fun seal(
        record: String?,
        accountRootKey: ByteArray,
        nonce: ByteArray = ByteArray(NONCE_BYTES).also(SecureRandom()::nextBytes),
    ): ByteArray? {
        val bytes = record.orEmpty().toByteArray()
        if (bytes.size > MAX_RECORD_BYTES) return null
        val plaintext = ByteArray(LENGTH_BYTES + MAX_RECORD_BYTES)
        plaintext[0] = (bytes.size shr Byte.SIZE_BITS).toByte()
        plaintext[1] = bytes.size.toByte()
        bytes.copyInto(plaintext, LENGTH_BYTES)
        return nonce + cipher(Cipher.ENCRYPT_MODE, accountRootKey, nonce).doFinal(plaintext)
    }

    /**
     * The record in [packet]: empty when the sender had nothing to say, null unless a device holding
     * this account's key made it. That alone doesn't prove an unlock. The record must also carry the
     * signature of a device that is still on the account.
     */
    fun open(
        packet: ByteArray,
        accountRootKey: ByteArray,
    ): String? {
        if (packet.size != SIZE) return null
        val plaintext =
            try {
                cipher(Cipher.DECRYPT_MODE, accountRootKey, packet.copyOf(NONCE_BYTES))
                    .doFinal(packet, NONCE_BYTES, SIZE - NONCE_BYTES)
            } catch (_: GeneralSecurityException) {
                return null
            }
        val length = (plaintext[0].toUByte().toInt() shl Byte.SIZE_BITS) or plaintext[1].toUByte().toInt()
        if (length > MAX_RECORD_BYTES) return null
        return String(plaintext, LENGTH_BYTES, length, Charsets.UTF_8)
    }

    private fun cipher(
        mode: Int,
        accountRootKey: ByteArray,
        nonce: ByteArray,
    ): Cipher {
        require(accountRootKey.size == KEY_BYTES) { "account root key must contain 256 bits" }
        val key = hkdfSha256(accountRootKey, salt = label, info = "packet".toByteArray(), length = KEY_BYTES)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * Byte.SIZE_BITS, nonce))
            updateAAD(label)
        }
    }
}
