package studio.hypertext.curfew.account.system

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import studio.hypertext.curfew.account.AccountIdentity
import studio.hypertext.curfew.config.ProductionServices

/**
 * Abstract boundary over Android's [AccountManager] and [ContentResolver] sync settings so account
 * lifecycle reconcilers and ViewModels can be tested without an Android framework process.
 */
interface SystemAccountStore {
    /** Returns the active non-secret account projection, or `null` when none is registered. */
    fun activeSnapshot(): SystemAccountSnapshot?

    /** Registers or updates the single system account, configures visibility, and initializes sync. */
    fun registerSignedInAccount(
        identity: AccountIdentity,
        deviceId: String,
        enrolled: Boolean,
    ): SystemAccountSnapshot

    /** Updates the non-secret enrollment flag on the active system account if one is registered. */
    fun updateEnrollmentState(enrolled: Boolean)

    /** Removes the active Curfew account from Android's account registry, returning `true` if removed. */
    fun removeActiveAccount(): Boolean
}

/**
 * Registers Curfew's single account with [AccountManager] and configures wake sync defaults in
 * [ContentResolver]. Secret tokens and keys are never placed in password or userData fields.
 */
internal class AndroidSystemAccountRegistry(
    context: Context,
) : SystemAccountStore {
    private val appContext = context.applicationContext
    private val accountManager = AccountManager.get(appContext)
    private val config = SystemAccountConfig.from(appContext)

    /** Returns the raw framework [Account] managed by Curfew, or `null` when signed out. */
    fun activeAccount(): Account? = accountManager.getAccountsByType(config.accountType).firstOrNull()

    override fun activeSnapshot(): SystemAccountSnapshot? = activeAccount()?.let(::toSnapshot)

    override fun registerSignedInAccount(
        identity: AccountIdentity,
        deviceId: String,
        enrolled: Boolean,
    ): SystemAccountSnapshot {
        val enrollmentState =
            if (enrolled) SystemAccountConfig.STATE_READY else SystemAccountConfig.STATE_PENDING_RECOVERY
        val existing = activeAccount()
        val account =
            when {
                existing == null -> {
                    val created = Account(identity.displayName, config.accountType)
                    val initialData =
                        Bundle().apply {
                            putString(SystemAccountConfig.KEY_ISSUER, ProductionServices.ACCOUNT_ORIGIN)
                            putString(SystemAccountConfig.KEY_SUBJECT, identity.subject.orEmpty())
                            putString(SystemAccountConfig.KEY_DEVICE_ID, deviceId)
                            putString(SystemAccountConfig.KEY_ENROLLMENT_STATE, enrollmentState)
                        }
                    accountManager.addAccountExplicitly(created, null, initialData)
                    accountManager.notifyAccountAuthenticated(created)
                    restrictVisibility(created)
                    initializeSync(created)
                    created
                }

                existing.name != identity.displayName &&
                    sameSubject(existing, identity.subject) -> {
                    val renamed = accountManager.renameAccount(existing, identity.displayName, null, null).result
                    updateMetadata(renamed, identity.subject, deviceId, enrollmentState)
                    restrictVisibility(renamed)
                    accountManager.notifyAccountAuthenticated(renamed)
                    renamed
                }

                else -> {
                    updateMetadata(existing, identity.subject, deviceId, enrollmentState)
                    restrictVisibility(existing)
                    accountManager.notifyAccountAuthenticated(existing)
                    existing
                }
            }
        return toSnapshot(account)
    }

    override fun updateEnrollmentState(enrolled: Boolean) {
        val account = activeAccount() ?: return
        val state =
            if (enrolled) SystemAccountConfig.STATE_READY else SystemAccountConfig.STATE_PENDING_RECOVERY
        accountManager.setUserData(account, SystemAccountConfig.KEY_ENROLLMENT_STATE, state)
    }

    override fun removeActiveAccount(): Boolean {
        val account = activeAccount() ?: return false
        return accountManager.removeAccountExplicitly(account)
    }

    private fun updateMetadata(
        account: Account,
        subject: String?,
        deviceId: String,
        enrollmentState: String,
    ) {
        accountManager.setUserData(account, SystemAccountConfig.KEY_ISSUER, ProductionServices.ACCOUNT_ORIGIN)
        accountManager.setUserData(account, SystemAccountConfig.KEY_SUBJECT, subject.orEmpty())
        accountManager.setUserData(account, SystemAccountConfig.KEY_DEVICE_ID, deviceId)
        accountManager.setUserData(account, SystemAccountConfig.KEY_ENROLLMENT_STATE, enrollmentState)
    }

    private fun restrictVisibility(account: Account) {
        accountManager.setAccountVisibility(
            account,
            AccountManager.PACKAGE_NAME_KEY_LEGACY_VISIBLE,
            AccountManager.VISIBILITY_NOT_VISIBLE,
        )
        accountManager.setAccountVisibility(
            account,
            AccountManager.PACKAGE_NAME_KEY_LEGACY_NOT_VISIBLE,
            AccountManager.VISIBILITY_NOT_VISIBLE,
        )
    }

    private fun initializeSync(account: Account) {
        ContentResolver.setIsSyncable(account, config.wakeAuthority, 1)
        if (!ContentResolver.getSyncAutomatically(account, config.wakeAuthority)) {
            ContentResolver.setSyncAutomatically(account, config.wakeAuthority, true)
        }
        ContentResolver.addPeriodicSync(account, config.wakeAuthority, Bundle.EMPTY, PERIODIC_FALLBACK_SECONDS)
    }

    private fun sameSubject(
        existing: Account,
        newSubject: String?,
    ): Boolean {
        val storedSubject =
            accountManager
                .getUserData(existing, SystemAccountConfig.KEY_SUBJECT)
                ?.takeIf(String::isNotBlank)
        return storedSubject == null || newSubject == null || storedSubject == newSubject
    }

    private fun toSnapshot(account: Account): SystemAccountSnapshot {
        val subject = accountManager.getUserData(account, SystemAccountConfig.KEY_SUBJECT)?.takeIf(String::isNotBlank)
        val deviceId =
            accountManager
                .getUserData(account, SystemAccountConfig.KEY_DEVICE_ID)
                ?.takeIf(String::isNotBlank)
        val enrolled =
            accountManager.getUserData(account, SystemAccountConfig.KEY_ENROLLMENT_STATE) ==
                SystemAccountConfig.STATE_READY
        return SystemAccountSnapshot(
            accountName = account.name,
            accountType = account.type,
            subject = subject,
            deviceId = deviceId,
            enrolled = enrolled,
        )
    }

    private companion object {
        const val PERIODIC_FALLBACK_SECONDS = 21_600L
    }
}
