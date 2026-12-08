package studio.hypertext.curfew.account.system

import android.accounts.AccountManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens for Android's explicit [AccountManager.ACTION_ACCOUNT_REMOVED] broadcast when the user
 * removes the Curfew account from Android Settings and wipes local tokens and sync state.
 */
class SystemAccountRemovedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != AccountManager.ACTION_ACCOUNT_REMOVED) return
        val expectedType = SystemAccountConfig.from(context).accountType
        val removedType = intent.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE)
        if (removedType != expectedType) return
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                wipeIfAccountRemoved(
                    systemAccounts = AndroidSystemAccountRegistry(appContext),
                    wiper = LocalAccountWiper(appContext),
                )
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * Wipes local account state only when [systemAccounts] confirms no Curfew system account remains.
 *
 * Android's `AccountManagerService` broadcasts `ACTION_ACCOUNT_REMOVED` after `setAccountVisibility`
 * updates and `exported="true"` receivers can receive forged broadcasts, so checking live system
 * presence prevents spurious wipes while an account is still active.
 */
internal suspend fun wipeIfAccountRemoved(
    systemAccounts: SystemAccountStore,
    wiper: AccountWiper,
): Boolean {
    if (systemAccounts.activeSnapshot() != null) return false
    wiper.wipe()
    return true
}
