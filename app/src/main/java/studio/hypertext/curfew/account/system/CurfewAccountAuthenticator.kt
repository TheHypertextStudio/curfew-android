package studio.hypertext.curfew.account.system

import android.accounts.AbstractAccountAuthenticator
import android.accounts.Account
import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import studio.hypertext.curfew.MainActivity
import studio.hypertext.curfew.R

/**
 * Integrates Curfew's browser-OAuth account with Android's `AccountManager` and system Settings.
 * Tokens and recovery keys stay out of `AccountManager`; external `getAuthToken` requests are rejected.
 */
class CurfewAccountAuthenticator(
    private val context: Context,
) : AbstractAccountAuthenticator(context) {
    private val config = SystemAccountConfig.from(context)

    override fun editProperties(
        response: AccountAuthenticatorResponse,
        accountType: String,
    ): Bundle = unsupportedBundle(R.string.account_external_token_unsupported)

    override fun addAccount(
        response: AccountAuthenticatorResponse,
        accountType: String,
        authTokenType: String?,
        requiredFeatures: Array<out String>?,
        options: Bundle?,
    ): Bundle {
        val existing = AccountManager.get(context).getAccountsByType(config.accountType)
        if (existing.isNotEmpty()) {
            return Bundle().apply {
                putInt(AccountManager.KEY_ERROR_CODE, AccountManager.ERROR_CODE_UNSUPPORTED_OPERATION)
                putString(AccountManager.KEY_ERROR_MESSAGE, context.getString(R.string.account_single_account_only))
            }
        }
        val intent =
            Intent(context, MainActivity::class.java).apply {
                action = config.actionSystemAddAccount
                setPackage(context.packageName)
                putExtra(AccountManager.KEY_ACCOUNT_AUTHENTICATOR_RESPONSE, response)
            }
        return Bundle().apply { putParcelable(AccountManager.KEY_INTENT, intent) }
    }

    override fun confirmCredentials(
        response: AccountAuthenticatorResponse,
        account: Account,
        options: Bundle?,
    ): Bundle = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, false) }

    override fun getAuthToken(
        response: AccountAuthenticatorResponse,
        account: Account,
        authTokenType: String,
        options: Bundle?,
    ): Bundle = unsupportedBundle(R.string.account_external_token_unsupported)

    override fun getAuthTokenLabel(authTokenType: String): String? = null

    override fun updateCredentials(
        response: AccountAuthenticatorResponse,
        account: Account,
        authTokenType: String?,
        options: Bundle?,
    ): Bundle = unsupportedBundle(R.string.account_external_token_unsupported)

    override fun hasFeatures(
        response: AccountAuthenticatorResponse,
        account: Account,
        features: Array<out String>,
    ): Bundle = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, false) }

    override fun getAccountRemovalAllowed(
        response: AccountAuthenticatorResponse,
        account: Account,
    ): Bundle = Bundle().apply { putBoolean(AccountManager.KEY_BOOLEAN_RESULT, true) }

    private fun unsupportedBundle(messageRes: Int): Bundle =
        Bundle().apply {
            putInt(AccountManager.KEY_ERROR_CODE, AccountManager.ERROR_CODE_UNSUPPORTED_OPERATION)
            putString(AccountManager.KEY_ERROR_MESSAGE, context.getString(messageRes))
        }
}
