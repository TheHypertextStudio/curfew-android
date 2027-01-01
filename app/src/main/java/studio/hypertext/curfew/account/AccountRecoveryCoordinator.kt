package studio.hypertext.curfew.account

import studio.hypertext.curfew.protocols.RecoveryKeyEnvelope
import studio.hypertext.curfew.protocols.RootKeyEnvelope
import studio.hypertext.curfew.security.AccountRootKeyRecovery
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Instant

interface AccountRecoveryTransport {
    suspend fun getRootEnvelope(): RootKeyEnvelope?

    suspend fun getRecoveryEnvelope(): RecoveryKeyEnvelope?

    /** Returns false when another device already created the envelope for this epoch. */
    suspend fun putRecoveryEnvelope(envelope: RecoveryKeyEnvelope): Boolean
}

interface AccountRootKeySink {
    fun storeRootKey(value: ByteArray)

    fun storePendingRecoveryKey(value: ByteArray)

    fun clearPendingRecoveryKey()
}

sealed interface AccountRecoveryState {
    data object Ready : AccountRecoveryState

    data object EnterRecoveryKey : AccountRecoveryState

    data class SaveRecoveryKey(
        val encodedRecoveryKey: String,
    ) : AccountRecoveryState
}

class AccountRecoveryCoordinator(
    private val transport: AccountRecoveryTransport,
    private val keySink: AccountRootKeySink,
    private val rootEnvelopeOpener: (RootKeyEnvelope) -> ByteArray,
    private val randomBytes: (Int) -> ByteArray = ::secureRandomBytes,
    // Curfew for Mac up to 0.5 reads this time only in whole seconds, and can't open the account otherwise.
    private val now: () -> String = { Instant.fromEpochSeconds(Clock.System.now().epochSeconds).toString() },
) {
    suspend fun resumeAfterEnrollment(): AccountRecoveryState {
        if (receiveSharedKey()) return AccountRecoveryState.Ready

        if (transport.getRecoveryEnvelope() != null) {
            return AccountRecoveryState.EnterRecoveryKey
        }

        val rootKey = randomBytes(ROOT_KEY_BYTES).requireSize(ROOT_KEY_BYTES).copyOf()
        val recoveryKey = randomBytes(ROOT_KEY_BYTES).requireSize(ROOT_KEY_BYTES).copyOf()
        val envelope =
            AccountRootKeyRecovery.createRecoveryEnvelope(
                rootKey = rootKey,
                recoveryKey = recoveryKey,
                keyEpoch = INITIAL_KEY_EPOCH,
                createdAt = now(),
                salt = randomBytes(RECOVERY_SALT_BYTES).requireSize(RECOVERY_SALT_BYTES),
                nonce = randomBytes(GCM_NONCE_BYTES).requireSize(GCM_NONCE_BYTES),
            )

        if (!transport.putRecoveryEnvelope(envelope)) {
            rootKey.fill(0)
            recoveryKey.fill(0)
            return AccountRecoveryState.EnterRecoveryKey
        }

        keySink.storeRootKey(rootKey.copyOf())
        keySink.storePendingRecoveryKey(recoveryKey.copyOf())
        val encodedRecoveryKey = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(recoveryKey)
        rootKey.fill(0)
        recoveryKey.fill(0)
        return AccountRecoveryState.SaveRecoveryKey(encodedRecoveryKey)
    }

    /** Stores the account key if another device has shared it with this one. Returns false when none has yet. */
    suspend fun receiveSharedKey(): Boolean {
        val envelope = transport.getRootEnvelope() ?: return false
        keySink.storeRootKey(rootEnvelopeOpener(envelope).requireRootKey())
        return true
    }

    suspend fun restore(encodedRecoveryKey: String): AccountRecoveryState {
        val recoveryKey =
            try {
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(encodedRecoveryKey)
            } catch (error: IllegalArgumentException) {
                throw IllegalArgumentException("Curfew Recovery Key is not valid base64url", error)
            }.requireSize(ROOT_KEY_BYTES)
        val envelope =
            requireNotNull(transport.getRecoveryEnvelope()) {
                "account does not have a recovery envelope"
            }
        return try {
            val rootKey = AccountRootKeyRecovery.openRecoveryEnvelope(envelope, recoveryKey)
            keySink.storeRootKey(rootKey.copyOf())
            rootKey.fill(0)
            AccountRecoveryState.Ready
        } finally {
            recoveryKey.fill(0)
        }
    }

    fun acknowledgeSavedRecoveryKey() {
        keySink.clearPendingRecoveryKey()
    }

    private fun ByteArray.requireRootKey(): ByteArray = requireSize(ROOT_KEY_BYTES)

    private fun ByteArray.requireSize(expected: Int): ByteArray {
        require(size == expected)
        return this
    }

    private companion object {
        const val INITIAL_KEY_EPOCH = 1L
        const val ROOT_KEY_BYTES = 32
        const val RECOVERY_SALT_BYTES = 16
        const val GCM_NONCE_BYTES = 12

        fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also(SecureRandom()::nextBytes)
    }
}
