package studio.hypertext.curfew.sync

import android.content.ContentResolver
import android.content.Context
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.account.system.SystemAccountConfig

/**
 * Evaluates whether Android's system sync controls permit automatic background sync for Curfew's
 * wake authority. Manual syncs requested by the user bypass auto-sync toggles.
 */
interface SyncPolicy {
    /** Returns `true` when Android's global Auto-sync setting is enabled. */
    fun isMasterAutoSyncEnabled(): Boolean

    /** Returns `true` when Curfew's wake sync authority switch is enabled on the active account. */
    fun isWakeAutoSyncEnabled(): Boolean

    /** Returns `true` when an active system account exists and both master and wake auto-sync are enabled. */
    fun isAutoSyncAllowed(): Boolean
}

/**
 * Reads live system sync settings from [ContentResolver] and [AndroidSystemAccountRegistry].
 */
internal class AndroidSyncPolicy(
    context: Context,
) : SyncPolicy {
    private val appContext = context.applicationContext
    private val config = SystemAccountConfig.from(appContext)
    private val registry = AndroidSystemAccountRegistry(appContext)

    override fun isMasterAutoSyncEnabled(): Boolean = ContentResolver.getMasterSyncAutomatically()

    override fun isWakeAutoSyncEnabled(): Boolean {
        val account = registry.activeAccount() ?: return false
        return ContentResolver.getSyncAutomatically(account, config.wakeAuthority)
    }

    override fun isAutoSyncAllowed(): Boolean {
        val account = registry.activeAccount() ?: return false
        return ContentResolver.getMasterSyncAutomatically() &&
            ContentResolver.getSyncAutomatically(account, config.wakeAuthority)
    }
}
