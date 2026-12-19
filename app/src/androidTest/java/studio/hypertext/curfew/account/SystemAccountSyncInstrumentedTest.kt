package studio.hypertext.curfew.account

import android.accounts.AccountManager
import android.content.ContentResolver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.account.system.LocalAccountWiper
import studio.hypertext.curfew.account.system.SystemAccountConfig
import studio.hypertext.curfew.account.system.SystemAccountReconciler
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.FirstUsePreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.AndroidSyncPolicy

/**
 * Verifies real Android [AccountManager] registration, visibility restriction, [ContentResolver]
 * wake sync settings, and removal cleanup on an instrumented device or emulator.
 */
@RunWith(AndroidJUnit4::class)
class SystemAccountSyncInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val config = SystemAccountConfig.from(context)
    private val registry = AndroidSystemAccountRegistry(context)
    private val accountManager = AccountManager.get(context)

    @After
    fun cleanUp() {
        if (InstrumentationRegistry.getArguments().getString("walkthroughSeed") == "true") return
        runBlocking {
            registry.removeActiveAccount()
            LocalAccountWiper(context).wipe()
        }
    }

    /** Seeds a signed-in account and deferred onboarding state only when requested by the video walkthrough driver. */
    @Test
    fun registersSignedInAccountForWalkthroughWhenRequested() =
        runBlocking {
            Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("walkthroughSeed") == "true")
            FirstUsePreferences(context).chooseContinue()
            val preferences = CurfewPreferences(context)
            preferences.setAccountSignedIn(true)
            preferences.setAccountEnrolled(true)
            AndroidKeystoreSecretStore(context).put(
                ProductionServices.ACCESS_TOKEN_KEY,
                "walkthrough-token".toByteArray(),
            )
            val snapshot =
                registry.registerSignedInAccount(
                    identity = AccountIdentity(subject = "walkthrough-sub", displayName = "walkthrough@thecurfew.app"),
                    deviceId = "walkthrough-device",
                    enrolled = true,
                )
            preferences.setSystemAccountRegistered(true, snapshot.accountName)
            preferences.recordWakeSync(System.currentTimeMillis() - 120_000L)
        }

    @Test
    fun registersSystemAccountInitializesWakeSyncAndWipesOnRemoval() =
        runBlocking {
            val preferences = CurfewPreferences(context)
            preferences.setAccountSignedIn(true)
            preferences.setAccountEnrolled(true)
            val secrets = AndroidKeystoreSecretStore(context)
            secrets.put(ProductionServices.ACCESS_TOKEN_KEY, "token-for-test".toByteArray())

            val snapshot =
                registry.registerSignedInAccount(
                    identity = AccountIdentity(subject = "subj-test-1", displayName = "walkthrough@thecurfew.app"),
                    deviceId = "device-test-1",
                    enrolled = true,
                )
            preferences.setSystemAccountRegistered(true, snapshot.accountName)
            delay(700L)
            assertTrue(preferences.state.first().accountSignedIn)
            assertNotNull(secrets.get(ProductionServices.ACCESS_TOKEN_KEY))

            val accounts = accountManager.getAccountsByType(config.accountType)
            assertEquals(1, accounts.size)
            val systemAccount = accounts.single()
            assertEquals("walkthrough@thecurfew.app", systemAccount.name)
            assertNull(accountManager.getPassword(systemAccount))
            assertEquals(
                AccountManager.VISIBILITY_NOT_VISIBLE,
                accountManager.getAccountVisibility(systemAccount, AccountManager.PACKAGE_NAME_KEY_LEGACY_VISIBLE),
            )

            assertTrue(ContentResolver.getIsSyncable(systemAccount, config.wakeAuthority) > 0)
            ContentResolver.setSyncAutomatically(systemAccount, config.wakeAuthority, false)
            assertFalse(ContentResolver.getSyncAutomatically(systemAccount, config.wakeAuthority))
            assertFalse(AndroidSyncPolicy(context).isWakeAutoSyncEnabled())

            ContentResolver.setSyncAutomatically(systemAccount, config.wakeAuthority, true)
            assertTrue(ContentResolver.getSyncAutomatically(systemAccount, config.wakeAuthority))

            assertTrue(registry.removeActiveAccount())
            assertEquals(0, accountManager.getAccountsByType(config.accountType).size)

            SystemAccountReconciler(context).reconcile()
            val prefsAfter = preferences.state.first()
            assertFalse(prefsAfter.accountSignedIn)
            assertFalse(prefsAfter.systemAccountRegistered)
            assertNull(secrets.get(ProductionServices.ACCESS_TOKEN_KEY))
            assertNotNull(snapshot.accountType)
        }
}
