package studio.hypertext.curfew.account.system

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Bound service exposing [CurfewAccountAuthenticator] to Android's system `AccountManager`.
 * Runs in Curfew's primary single process with `exported="false"` so only privileged system
 * components can bind to it without introducing multi-process Keystore or DataStore races.
 */
class CurfewAuthenticatorService : Service() {
    private lateinit var authenticator: CurfewAccountAuthenticator

    override fun onCreate() {
        super.onCreate()
        authenticator = CurfewAccountAuthenticator(applicationContext)
    }

    override fun onBind(intent: Intent?): IBinder? =
        authenticator.iBinder.takeIf { intent?.action == android.accounts.AccountManager.ACTION_AUTHENTICATOR_INTENT }
}
