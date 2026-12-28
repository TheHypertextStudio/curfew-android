package studio.hypertext.curfew.account.system

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.hypertext.curfew.account.AccountIdentity
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import java.io.File
import kotlin.io.encoding.Base64

/**
 * Verifies [SystemAccountReconciler] upgrade migration and background removal reconciliation.
 */
class SystemAccountReconcilerTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun migratesLegacySignedInSessionWithTokenIntoSystemAccountRegistry() =
        runBlocking {
            withPreferences { preferences ->
                preferences.setAccountSignedIn(true)
                preferences.setAccountEnrolled(true)
                val header =
                    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode("""{"alg":"ES256"}""".toByteArray())
                val payload =
                    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(
                        """{"sub":"sub-123456","email":"migrated@thecurfew.app"}""".toByteArray(),
                    )
                val secrets =
                    InMemorySecretStore().apply {
                        put(ProductionServices.ACCESS_TOKEN_KEY, "$header.$payload.sig".toByteArray())
                    }
                val registry = FakeSystemAccountStore()
                var wiped = false

                SystemAccountReconciler(
                    preferences = preferences,
                    systemAccounts = registry,
                    wiper = AccountWiper { wiped = true },
                    secrets = secrets,
                    deviceId = "device-42",
                ).reconcile()

                assertFalse(wiped)
                assertNotNull(registry.activeSnapshot())
                assertEquals("migrated@thecurfew.app", registry.activeSnapshot()?.accountName)
                assertTrue(preferences.state.first().systemAccountRegistered)
                assertEquals("migrated@thecurfew.app", preferences.state.first().accountLabel)
            }
        }

    @Test
    fun wipesLocalSessionWhenPreviouslyRegisteredSystemAccountWasRemovedInSettings() =
        runBlocking {
            withPreferences { preferences ->
                preferences.setAccountSignedIn(true)
                preferences.setAccountEnrolled(true)
                preferences.setSystemAccountRegistered(true, "owner@thecurfew.app")

                var wiped = false
                SystemAccountReconciler(
                    preferences = preferences,
                    systemAccounts = FakeSystemAccountStore(),
                    wiper =
                        AccountWiper {
                            wiped = true
                            preferences.clearAccountSession()
                        },
                    secrets = InMemorySecretStore(),
                    deviceId = "device-42",
                ).reconcile()

                assertTrue(wiped)
                assertFalse(preferences.state.first().accountSignedIn)
            }
        }

    private suspend fun withPreferences(block: suspend (CurfewPreferences) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store =
                PreferenceDataStoreFactory.create(scope = scope) { File(directory.root, "reconciler.preferences_pb") }
            block(CurfewPreferences(store))
        } finally {
            scope.coroutineContext[Job]!!.cancelAndJoin()
        }
    }
}

/** In-memory [SystemAccountStore] test double for reconciler tests. */
private class FakeSystemAccountStore : SystemAccountStore {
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
