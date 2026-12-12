package studio.hypertext.curfew.account.system

import android.content.Context
import kotlinx.coroutines.flow.first
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.AccountIdentityParser
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore

/**
 * Keeps [CurfewPreferences] synchronized with Android's [SystemAccountStore] on cold start and
 * live account updates. Handles both silent removal while force-stopped and upgrade migration from
 * pre-`AccountManager` installs.
 */
internal class SystemAccountReconciler(
    private val preferences: CurfewPreferences,
    private val systemAccounts: SystemAccountStore,
    private val wiper: AccountWiper,
    private val readAccessToken: () -> String?,
    private val readDeviceId: () -> String,
    private val defaultLabel: String,
    private val subjectLabel: (String) -> String,
) {
    constructor(context: Context) : this(
        preferences = CurfewPreferences(context.applicationContext),
        systemAccounts = AndroidSystemAccountRegistry(context.applicationContext),
        wiper = LocalAccountWiper(context.applicationContext),
        readAccessToken = {
            AndroidKeystoreSecretStore(context.applicationContext)
                .get(ProductionServices.ACCESS_TOKEN_KEY)
                ?.toString(Charsets.UTF_8)
        },
        readDeviceId = { NativeDeviceProofAuthenticator(context.applicationContext).deviceId() },
        defaultLabel = context.getString(R.string.account_default_label),
        subjectLabel = { preview -> context.getString(R.string.account_subject_label, preview) },
    )

    internal constructor(
        preferences: CurfewPreferences,
        systemAccounts: SystemAccountStore,
        wiper: AccountWiper,
        secrets: SecretStore,
        deviceId: String,
        defaultLabel: String = "Curfew Account",
        subjectLabel: (String) -> String = { preview -> "Curfew Account ($preview)" },
    ) : this(
        preferences = preferences,
        systemAccounts = systemAccounts,
        wiper = wiper,
        readAccessToken = { secrets.get(ProductionServices.ACCESS_TOKEN_KEY)?.toString(Charsets.UTF_8) },
        readDeviceId = { deviceId },
        defaultLabel = defaultLabel,
        subjectLabel = subjectLabel,
    )

    /** Reconciles stored session state with the current Android system account registry. */
    suspend fun reconcile() {
        val prefs = preferences.state.first()
        val snapshot = systemAccounts.activeSnapshot()
        when {
            !prefs.accountSignedIn -> {
                Unit
            }

            snapshot == null && prefs.systemAccountRegistered -> {
                wiper.wipe()
            }

            snapshot == null -> {
                migrateExistingSession(prefs.accountEnrolled)
            }

            !prefs.systemAccountRegistered || prefs.accountLabel != snapshot.accountName -> {
                preferences.setSystemAccountRegistered(true, snapshot.accountName)
            }
        }
    }

    private suspend fun migrateExistingSession(enrolled: Boolean) {
        val token = readAccessToken()?.takeIf(String::isNotBlank)
        if (token == null) {
            wiper.wipe()
            return
        }
        val identity = AccountIdentityParser.resolve(null, token, defaultLabel, subjectLabel)
        val registered = systemAccounts.registerSignedInAccount(identity, readDeviceId(), enrolled)
        preferences.setSystemAccountRegistered(true, registered.accountName)
    }
}
