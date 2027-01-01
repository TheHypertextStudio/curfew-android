package studio.hypertext.curfew.account

import android.content.Context
import io.ktor.client.HttpClient
import studio.hypertext.curfew.security.AccountKeyMaterialStore
import studio.hypertext.curfew.security.AndroidDeviceEncryptionKey
import studio.hypertext.curfew.sync.CurfewHttpClient
import kotlin.io.encoding.Base64

/** Coordinates Android account key-recovery state transitions and peer root-key distribution. */
class AndroidAccountRecovery(
    context: Context,
    httpClient: HttpClient = CurfewHttpClient.shared,
) {
    private val keyStore = AccountKeyMaterialStore(context)
    private val transport = NativeAccountRecoveryTransport(context, httpClient)
    private val coordinator =
        AccountRecoveryCoordinator(
            transport = transport,
            keySink = keyStore,
            rootEnvelopeOpener = AndroidDeviceEncryptionKey()::open,
        )
    private val distributor =
        PeerRootKeyDistributor(
            transport = transport,
            rootKeyProvider = keyStore::accountRootKey,
        )

    suspend fun resumeAfterEnrollment(): AccountRecoveryState =
        coordinator.resumeAfterEnrollment().also {
            if (it == AccountRecoveryState.Ready) distributor.distribute()
        }

    /**
     * Stores the account key if another device has shared it since this phone signed in. A phone that
     * still has a recovery key to show made the account, so it already holds the key.
     */
    suspend fun receiveSharedKey(): Boolean = keyStore.pendingRecoveryKey() == null && coordinator.receiveSharedKey()

    suspend fun restore(encodedRecoveryKey: String): AccountRecoveryState =
        coordinator.restore(encodedRecoveryKey.trim()).also {
            if (it == AccountRecoveryState.Ready) distributor.distribute()
        }

    suspend fun distributeRootKeyToPeers(): Int = distributor.distribute()

    fun acknowledgeSavedRecoveryKey() = coordinator.acknowledgeSavedRecoveryKey()

    fun pendingState(): AccountRecoveryState? =
        keyStore.pendingRecoveryKey()?.let { key ->
            AccountRecoveryState.SaveRecoveryKey(
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(key),
            )
        }
}
