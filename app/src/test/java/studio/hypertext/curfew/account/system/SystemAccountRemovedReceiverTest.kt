package studio.hypertext.curfew.account.system

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.account.AccountIdentity

/**
 * Verifies that [SystemAccountRemovedReceiver]'s [wipeIfAccountRemoved] helper ignores spurious
 * removal broadcasts while an active Curfew system account exists and wipes local state once gone.
 */
class SystemAccountRemovedReceiverTest {
    @Test
    fun skipsWipeWhenSystemAccountIsStillRegistered() =
        runBlocking {
            val store =
                ReceiverFakeAccountStore().apply {
                    registerSignedInAccount(
                        identity = AccountIdentity(subject = "sub-1", displayName = "owner@thecurfew.app"),
                        deviceId = "device-1",
                        enrolled = true,
                    )
                }
            var wiped = false

            val performedWipe = wipeIfAccountRemoved(store, AccountWiper { wiped = true })

            assertFalse(performedWipe)
            assertFalse(wiped)
        }

    @Test
    fun wipesWhenSystemAccountIsNoLongerRegistered() =
        runBlocking {
            val store = ReceiverFakeAccountStore()
            var wiped = false

            val performedWipe = wipeIfAccountRemoved(store, AccountWiper { wiped = true })

            assertTrue(performedWipe)
            assertTrue(wiped)
        }
}

/** Minimal in-memory [SystemAccountStore] double for [SystemAccountRemovedReceiverTest]. */
private class ReceiverFakeAccountStore : SystemAccountStore {
    private var snapshot: SystemAccountSnapshot? = null

    override fun activeSnapshot(): SystemAccountSnapshot? = snapshot

    override fun registerSignedInAccount(
        identity: AccountIdentity,
        deviceId: String,
        enrolled: Boolean,
    ): SystemAccountSnapshot =
        SystemAccountSnapshot(
            accountName = identity.displayName,
            accountType = "studio.hypertext.curfew.account",
            subject = identity.subject,
            deviceId = deviceId,
            enrolled = enrolled,
        ).also { snapshot = it }

    override fun updateEnrollmentState(enrolled: Boolean) {
        snapshot = snapshot?.copy(enrolled = enrolled)
    }

    override fun removeActiveAccount(): Boolean = (snapshot != null).also { snapshot = null }
}
