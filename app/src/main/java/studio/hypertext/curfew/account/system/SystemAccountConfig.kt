package studio.hypertext.curfew.account.system

import android.content.Context
import studio.hypertext.curfew.R

/**
 * Resolves build-variant account and sync identifiers from Android resources and defines the
 * non-secret `userData` keys stored on the system [android.accounts.Account] record.
 */
internal data class SystemAccountConfig(
    val accountType: String,
    val wakeAuthority: String,
    val actionSystemAddAccount: String,
    val actionOpenAccountSettings: String,
    val actionOpenRecoveryKey: String,
    val actionOpenAccountPortal: String,
) {
    companion object {
        const val KEY_ISSUER = "account_issuer"
        const val KEY_SUBJECT = "account_subject"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_ENROLLMENT_STATE = "enrollment_state"
        const val STATE_PENDING_RECOVERY = "pending_recovery"
        const val STATE_READY = "ready"
        const val KEY_DEVICE_PRIVATE = "account:device-private-key"

        /** Loads the current package's build-variant account and sync configuration from [context]. */
        fun from(context: Context): SystemAccountConfig =
            SystemAccountConfig(
                accountType = context.getString(R.string.curfew_account_type),
                wakeAuthority = context.getString(R.string.curfew_sync_authority_wake),
                actionSystemAddAccount = context.getString(R.string.curfew_action_system_add_account),
                actionOpenAccountSettings = context.getString(R.string.curfew_action_open_account_settings),
                actionOpenRecoveryKey = context.getString(R.string.curfew_action_open_recovery_key),
                actionOpenAccountPortal = context.getString(R.string.curfew_action_open_account_portal),
            )
    }
}
