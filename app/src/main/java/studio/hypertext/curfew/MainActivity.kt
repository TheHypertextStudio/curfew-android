package studio.hypertext.curfew

import android.accounts.AccountAuthenticatorResponse
import android.accounts.AccountManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import studio.hypertext.curfew.account.AccountViewModel
import studio.hypertext.curfew.account.system.PendingAuthenticatorResponseHolder
import studio.hypertext.curfew.docket.DocketConnection
import studio.hypertext.curfew.enforcement.UsageAccessEnforcementService
import studio.hypertext.curfew.platform.SystemSettingsLauncher
import studio.hypertext.curfew.ui.CurfewRoot
import studio.hypertext.curfew.ui.RingingAlarmViewModel
import javax.inject.Inject

/**
 * Owns Android activity entry and intent delivery. It translates each Intent at the boundary,
 * sends account and alarm commands to their owners, retains any pending Settings `Add account`
 * response across browser OAuth, and exposes deep-link requests to the composition.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var systemSettings: SystemSettingsLauncher

    @Inject internal lateinit var docket: DocketConnection

    @Inject internal lateinit var authenticatorResponseHolder: PendingAuthenticatorResponseHolder

    private val account by viewModels<AccountViewModel>()
    private val ringing by viewModels<RingingAlarmViewModel>()
    private val protectionEntry = MutableStateFlow<LaunchRequest.Enforcement?>(null)
    private val accountEntry = MutableStateFlow<AccountLaunchMode?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        observeSystemAddCompletion()
        dispatchIntent(intent, allowOAuth = savedInstanceState == null)
        setContent {
            CurfewRoot(
                systemSettings = systemSettings,
                protectionEntry = protectionEntry,
                onProtectionEntryConsumed = { entry -> protectionEntry.compareAndSet(entry, null) },
                accountEntry = accountEntry,
                onAccountEntryConsumed = { mode -> accountEntry.compareAndSet(mode, null) },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // The owner may have just granted or revoked Usage access or display over apps in
        // Settings; Curfew is in front here, so Android allows the foreground-service start.
        UsageAccessEnforcementService.sync(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        dispatchIntent(intent)
    }

    override fun onDestroy() {
        if (isFinishing) {
            authenticatorResponseHolder.cancelIfPending()
        }
        super.onDestroy()
    }

    private fun observeSystemAddCompletion() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                account.systemAddFinished.collect {
                    finish()
                }
            }
        }
    }

    private fun dispatchIntent(
        intent: Intent,
        allowOAuth: Boolean = true,
    ) {
        val request = intent.toLaunchRequest(this)
        val authResponse =
            IntentCompat.getParcelableExtra(
                intent,
                AccountManager.KEY_ACCOUNT_AUTHENTICATOR_RESPONSE,
                AccountAuthenticatorResponse::class.java,
            )
        authenticatorResponseHolder.capture(authResponse)
        // Consumed callbacks and one-shot route requests should not replay on recreation.
        val clearIntent =
            request is LaunchRequest.OAuthCallback ||
                request is LaunchRequest.DocketCallback ||
                request is LaunchRequest.Enforcement ||
                request is LaunchRequest.AccountAction
        setIntent(if (clearIntent) Intent() else intent)
        when (request) {
            is LaunchRequest.OAuthCallback -> {
                if (allowOAuth) account.completeSignIn(request.url)
            }

            is LaunchRequest.DocketCallback -> {
                if (allowOAuth) completeDocketConnect(request.url)
            }

            is LaunchRequest.ShowAlarm -> {
                ringing.present(request.campaignId)
            }

            is LaunchRequest.Enforcement -> {
                protectionEntry.value = request
            }

            is LaunchRequest.AccountAction -> {
                handleAccountAction(request.mode)
            }

            LaunchRequest.None -> {
                Unit
            }
        }
    }

    /** Finishes the Docket sign-in, then opens protection settings so the owner sees the result. */
    private fun completeDocketConnect(url: String) {
        lifecycleScope.launch {
            runCatching { docket.completeConnect(url) }
                .onFailure { android.util.Log.w("DocketConnect", "Docket sign-in did not complete") }
            protectionEntry.value = LaunchRequest.Enforcement(null)
        }
    }

    private fun handleAccountAction(mode: AccountLaunchMode) {
        if (mode == AccountLaunchMode.OPEN_PORTAL) {
            systemSettings.openAccountPortal()
        } else {
            accountEntry.value = mode
        }
    }

    companion object {
        const val EXTRA_SHOW_ALARM = "show_alarm"
    }
}
