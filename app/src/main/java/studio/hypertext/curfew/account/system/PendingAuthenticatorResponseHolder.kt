package studio.hypertext.curfew.account.system

import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.os.Bundle
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Retains the in-flight [AccountAuthenticatorResponse] started by Android Settings across the
 * Chrome Custom Tab OAuth round-trip inside the single application process.
 */
@Singleton
class PendingAuthenticatorResponseHolder
    @Inject
    constructor() {
        private var pending: AccountAuthenticatorResponse? = null

        /** Stores a new authenticator [response], cancelling any stale unfinished response first. */
        fun capture(response: AccountAuthenticatorResponse?) {
            if (response == null) return
            pending?.takeIf { it !== response }?.onError(AccountManager.ERROR_CODE_CANCELED, CANCELED_REASON)
            pending = response
            response.onRequestContinued()
        }

        /** Reports `true` when Android Settings is awaiting completion of an Add-account request. */
        fun isPending(): Boolean = pending != null

        /** Delivers the newly registered account identity back to `AccountManager`. */
        fun complete(
            accountName: String,
            accountType: String,
        ): Boolean {
            val response = pending ?: return false
            pending = null
            response.onResult(
                Bundle().apply {
                    putString(AccountManager.KEY_ACCOUNT_NAME, accountName)
                    putString(AccountManager.KEY_ACCOUNT_TYPE, accountType)
                },
            )
            return true
        }

        /** Cancels an unfulfilled Add-account request when the Activity exits or sign-in aborts. */
        fun cancelIfPending(message: String = CANCELED_REASON) {
            val response = pending ?: return
            pending = null
            response.onError(AccountManager.ERROR_CODE_CANCELED, message)
        }

        private companion object {
            const val CANCELED_REASON = "Account sign-in was canceled."
        }
    }
