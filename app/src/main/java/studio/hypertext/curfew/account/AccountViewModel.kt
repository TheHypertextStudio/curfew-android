package studio.hypertext.curfew.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.system.AccountWiper
import studio.hypertext.curfew.account.system.PendingAuthenticatorResponseHolder
import studio.hypertext.curfew.account.system.SystemAccountStore
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.sync.SyncStatusRepository
import javax.inject.Inject

/**
 * Exchanges a validated browser return for account recovery state. The account model depends
 * on this port so it does not need Android networking or OAuth parsing.
 */
internal fun interface AccountSignIn {
    suspend fun exchange(callbackUrl: String): AccountRecoveryState
}

/**
 * State for the account and Android sync destination. Signed in means the session exists; enrolled
 * means setup and any recovery-key step are complete. Sync fields mirror Android's system toggles.
 */
internal data class AccountUiState(
    val accountEnrolled: Boolean = false,
    val accountSignedIn: Boolean = false,
    val recoveryState: AccountRecoveryState? = null,
    val accountLabel: String? = null,
    val masterAutoSyncEnabled: Boolean = true,
    val wakeSyncEnabled: Boolean = true,
    val syncActive: Boolean = false,
    val syncPending: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null,
    val isSigningIn: Boolean = false,
    val reauthRequired: Boolean = false,
    val isStagingEnvironment: Boolean = ProductionServices.IS_STAGING,
)

/**
 * Owns browser sign-in completion, account recovery, Android system sync controls, and sign-out
 * cleanup. Lives at Activity scope because browser OAuth can return while another screen is open.
 */
@HiltViewModel
internal class AccountViewModel
    @Inject
    constructor(
        private val accountRecovery: AndroidAccountRecovery,
        private val preferences: CurfewPreferences,
        private val signIn: AccountSignIn,
        private val systemAccounts: SystemAccountStore,
        private val accountWiper: AccountWiper,
        private val syncStatus: SyncStatusRepository,
        private val authenticatorResponseHolder: PendingAuthenticatorResponseHolder,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        private val recovery = MutableStateFlow<AccountRecoveryState?>(null)
        private val signingIn = MutableStateFlow(false)
        private val messageChannel =
            Channel<Int>(Channel.BUFFERED).also { channel ->
                addCloseable { channel.close() }
            }
        private val systemAddFinishedChannel =
            Channel<Unit>(Channel.BUFFERED).also { channel ->
                addCloseable { channel.close() }
            }

        val messages = messageChannel.receiveAsFlow()
        val systemAddFinished = systemAddFinishedChannel.receiveAsFlow()

        init {
            viewModelScope.launch {
                // Do not overwrite a newer state if an OAuth callback arrived during this read.
                val pending =
                    try {
                        withContext(ioDispatcher) { accountRecovery.pendingState() }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                recovery.compareAndSet(null, pending)
            }
        }

        val state =
            combine(preferences.state, recovery, syncStatus.state, signingIn) {
                prefs,
                recoveryState,
                sync,
                signInBusy,
                ->
                AccountUiState(
                    accountEnrolled = prefs.accountEnrolled,
                    accountSignedIn = prefs.accountSignedIn,
                    recoveryState = recoveryState.takeIf { prefs.accountSignedIn },
                    accountLabel = (sync.accountName ?: prefs.accountLabel).takeIf { prefs.accountSignedIn },
                    masterAutoSyncEnabled = sync.masterAutoSyncEnabled,
                    wakeSyncEnabled = sync.wakeSyncEnabled,
                    syncActive = sync.syncActive,
                    syncPending = sync.syncPending,
                    lastSyncedAtEpochMs = sync.lastSyncedAtEpochMs ?: prefs.lastWakeSyncAtEpochMs,
                    isSigningIn = signInBusy,
                    reauthRequired = prefs.reauthRequired,
                    isStagingEnvironment = ProductionServices.IS_STAGING,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountUiState())

        val needsRecovery =
            state
                .map { it.recoveryState != null && it.recoveryState != AccountRecoveryState.Ready }
                .distinctUntilChanged()

        /** Records whether a browser OAuth registration/exchange flow is currently running. */
        fun setSigningIn(active: Boolean) {
            signingIn.value = active
        }

        /** Clears in-progress sign-in spinner state if the user returned without an OAuth callback. */
        fun onResume() {
            // completeSignIn runs synchronously on viewModelScope from onNewIntent before onResume;
            // reset busy state only when no exchange is active in the Activity ViewModel.
            if (!exchangingCallback) signingIn.value = false
        }

        @Volatile
        private var exchangingCallback = false

        /** Completes OAuth token exchange, updates enrollment, and finishes any Settings add-account flow. */
        fun completeSignIn(callbackUrl: String) {
            viewModelScope.launch {
                exchangingCallback = true
                signingIn.value = true
                val message =
                    try {
                        val result = signIn.exchange(callbackUrl)
                        if (result == AccountRecoveryState.Ready) {
                            preferences.setAccountEnrolled(true)
                            finishSystemEnrollment()
                        }
                        recovery.value = result
                        when (result) {
                            AccountRecoveryState.Ready -> R.string.account_signed_in
                            AccountRecoveryState.EnterRecoveryKey -> R.string.account_enter_recovery_key
                            is AccountRecoveryState.SaveRecoveryKey -> R.string.account_save_recovery_key
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        authenticatorResponseHolder.cancelIfPending()
                        R.string.account_sign_in_failed
                    } finally {
                        exchangingCallback = false
                        signingIn.value = false
                    }
                messageChannel.send(message)
            }
        }

        /**
         * Finishes setup without the recovery key once another device has shared the account key.
         * Runs while the app is open, and asks only when this phone is signed in without the key.
         */
        suspend fun finishWhenKeyIsShared() {
            combine(preferences.state, recovery, signingIn) { prefs, recoveryState, signInBusy ->
                prefs.accountSignedIn && !prefs.accountEnrolled && !signInBusy &&
                    recoveryState !is AccountRecoveryState.SaveRecoveryKey
            }.distinctUntilChanged()
                .collectLatest { waiting ->
                    if (!waiting) return@collectLatest
                    awaitSharedKey { withContext(ioDispatcher) { accountRecovery.receiveSharedKey() } }
                    // Saving the enrollment ends this wait, and must not cancel the rest of setup.
                    withContext(NonCancellable) {
                        preferences.setAccountEnrolled(true)
                        recovery.value = AccountRecoveryState.Ready
                        finishSystemEnrollment()
                        messageChannel.send(R.string.account_signed_in)
                    }
                }
        }

        /** Decrypts and restores the account root key using the user-provided Recovery Key. */
        fun restoreRecoveryKey(encodedKey: String) {
            viewModelScope.launch {
                try {
                    val result = withContext(ioDispatcher) { accountRecovery.restore(encodedKey) }
                    preferences.setAccountEnrolled(true)
                    recovery.value = result
                    finishSystemEnrollment()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    messageChannel.send(R.string.account_recovery_key_failed)
                }
            }
        }

        /** Confirms the user backed up their Recovery Key and marks enrollment ready. */
        fun acknowledgeRecoveryKey() {
            viewModelScope.launch {
                try {
                    withContext(ioDispatcher) { accountRecovery.acknowledgeSavedRecoveryKey() }
                    preferences.setAccountEnrolled(true)
                    recovery.value = AccountRecoveryState.Ready
                    finishSystemEnrollment()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    messageChannel.send(R.string.account_recovery_key_save_failed)
                }
            }
        }

        /** Updates Android's auto-sync preference for Curfew's Alarms & check-in authority. */
        fun toggleWakeSync(enabled: Boolean) {
            syncStatus.setWakeSyncEnabled(enabled)
        }

        /** Triggers an immediate manual Android `SyncAdapter` run for Curfew's wake authority. */
        fun syncNow() {
            viewModelScope.launch {
                if (syncStatus.requestManualWakeSync()) {
                    messageChannel.send(R.string.account_sync_now_requested)
                }
            }
        }

        /** Removes Curfew's Android system account and wipes local OAuth tokens and keys. */
        fun signOut() {
            viewModelScope.launch {
                withContext(ioDispatcher) {
                    systemAccounts.removeActiveAccount()
                    accountWiper.wipe()
                }
                recovery.value = null
                authenticatorResponseHolder.cancelIfPending()
                messageChannel.send(R.string.account_signed_out_toast)
            }
        }

        private suspend fun finishSystemEnrollment() {
            val snapshot =
                withContext(ioDispatcher) {
                    systemAccounts.updateEnrollmentState(true)
                    systemAccounts.activeSnapshot()
                } ?: return
            if (authenticatorResponseHolder.complete(snapshot.accountName, snapshot.accountType)) {
                systemAddFinishedChannel.send(Unit)
            }
        }
    }
