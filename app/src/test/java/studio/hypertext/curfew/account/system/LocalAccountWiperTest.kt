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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.SecretStore
import java.io.File

/**
 * Verifies [LocalAccountWiper] deletes all account Keystore identifiers, clears the sync outbox,
 * cancels background workers, and resets account session state while preserving local alarm checks.
 */
class LocalAccountWiperTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun wipeDeletesSecretsClearsOutboxAndPreservesLocalSettings() =
        runBlocking {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val store = PreferenceDataStoreFactory.create(scope = scope) { File(directory.root, "wiper.preferences_pb") }
                val preferences = CurfewPreferences(store)
                preferences.setPrimaryAlarmDevice("device-1")
                preferences.selectCallback("home-checkin")
                preferences.setAccountSignedIn(true)
                preferences.setAccountEnrolled(true)
                preferences.setSystemAccountRegistered(true, "owner@thecurfew.app")
                preferences.recordWakeSync(1_234L)

                val secrets = InMemorySecretStore().apply {
                    put(ProductionServices.ACCESS_TOKEN_KEY, "a".toByteArray())
                    put(ProductionServices.REFRESH_TOKEN_KEY, "r".toByteArray())
                    put(ProductionServices.ROOT_KEY, "k".toByteArray())
                    put(ProductionServices.PENDING_RECOVERY_KEY, "p".toByteArray())
                    put(SystemAccountConfig.KEY_DEVICE_PRIVATE, "d".toByteArray())
                    put("callback:home-checkin:secret", "keep-me".toByteArray())
                }
                var clearedOutbox = false
                var canceledWork = false

                LocalAccountWiper(
                    secretStore = secrets,
                    preferences = preferences,
                    clearOutbox = { clearedOutbox = true },
                    cancelBackgroundWork = { canceledWork = true },
                ).wipe()

                assertNull(secrets.get(ProductionServices.ACCESS_TOKEN_KEY))
                assertNull(secrets.get(ProductionServices.REFRESH_TOKEN_KEY))
                assertNull(secrets.get(ProductionServices.ROOT_KEY))
                assertNull(secrets.get(ProductionServices.PENDING_RECOVERY_KEY))
                assertNull(secrets.get(SystemAccountConfig.KEY_DEVICE_PRIVATE))
                assertEquals("keep-me", secrets.get("callback:home-checkin:secret")?.toString(Charsets.UTF_8))
                assertTrue(clearedOutbox)
                assertTrue(canceledWork)

                val state = preferences.state.first()
                assertFalse(state.accountSignedIn)
                assertFalse(state.accountEnrolled)
                assertFalse(state.systemAccountRegistered)
                assertNull(state.accountLabel)
                assertNull(state.lastWakeSyncAtEpochMs)
                assertEquals("home-checkin", state.selectedCallbackId)
            } finally {
                scope.coroutineContext[Job]!!.cancelAndJoin()
            }
        }
}

/** Provides a JVM [SecretStore] map for unit testing secret cleanup without Android Keystore. */
internal class InMemorySecretStore : SecretStore {
    private val map = linkedMapOf<String, ByteArray>()

    override fun put(
        identifier: String,
        secret: ByteArray,
    ) {
        map[identifier] = secret.copyOf()
    }

    override fun get(identifier: String): ByteArray? = map[identifier]?.copyOf()

    override fun getOrPut(
        identifier: String,
        create: () -> ByteArray,
    ): ByteArray = map.getOrPut(identifier) { create().copyOf() }.copyOf()

    override fun delete(identifier: String) {
        map.remove(identifier)
    }
}
