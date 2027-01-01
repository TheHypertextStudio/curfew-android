package studio.hypertext.curfew.ui

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import studio.hypertext.curfew.AccountLaunchMode
import studio.hypertext.curfew.LaunchRequest
import studio.hypertext.curfew.account.AccountViewModel
import studio.hypertext.curfew.account.canUseAccountSignIn
import studio.hypertext.curfew.alarm.AlarmSetupUiState
import studio.hypertext.curfew.alarm.AlarmSetupViewModel
import studio.hypertext.curfew.platform.SystemSettingsLauncher
import studio.hypertext.curfew.readiness.AlarmSoundCheckViewModel
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorEntry
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryEntry
import studio.hypertext.curfew.ui.checkpoints.CheckpointsEntry
import studio.hypertext.curfew.ui.checkpoints.CheckpointsViewModel
import studio.hypertext.curfew.ui.theme.CurfewTheme

/**
 * Stable saveable-state slot for the normal app shell while an active alarm temporarily
 * replaces it.
 */
private const val APP_SHELL_KEY = "app-shell"

/**
 * Compose entry for the Activity. It resolves Hilt models whose work crosses destinations,
 * attaches window and lifecycle effects, and chooses alarm presentation or the normal
 * navigation shell.
 */
@Composable
internal fun CurfewRoot(
    systemSettings: SystemSettingsLauncher,
    protectionEntry: StateFlow<LaunchRequest.Enforcement?>,
    onProtectionEntryConsumed: (LaunchRequest.Enforcement) -> Unit,
    accountEntry: StateFlow<AccountLaunchMode?>,
    onAccountEntryConsumed: (AccountLaunchMode) -> Unit,
) {
    // These lifetimes cross navigation entries: alarm presentation, browser
    // sign-in, and the setup journey that spans several alarm destinations.
    val ringing: RingingAlarmViewModel = hiltViewModel()
    val account: AccountViewModel = hiltViewModel()
    val setup: AlarmSetupViewModel = hiltViewModel()
    val checkpoints: CheckpointsViewModel = hiltViewModel()
    val appearanceModel: AppearanceViewModel = hiltViewModel()
    val alarmSound: AlarmSoundCheckViewModel = hiltViewModel()
    val activeAlarm by ringing.presentation.collectAsStateWithLifecycle()
    val entry by setup.entry.collectAsStateWithLifecycle()
    val appearance by appearanceModel.appearance.collectAsStateWithLifecycle()
    val initialAlarm by produceState<AlarmSetupUiState?>(null, setup) {
        value = setup.state.first { it.loaded }
    }
    val shell = rememberSaveableStateHolder()

    RestoreOnResumeEffect {
        setup.onResume()
        account.onResume()
    }
    AccountFeedback(account.messages)
    FinishAccountSetupEffect(account)
    LocalActivity.current?.let { ShowOverKeyguardEffect(it, active = activeAlarm != null) }

    CurfewTheme(appearance = appearance) {
        val presentation = activeAlarm
        val initial = initialAlarm
        when {
            presentation != null -> {
                key(presentation.snapshot.state.campaignId) {
                    AlarmRingingHost(
                        alarm = presentation,
                        onApprovePlaceCode = ringing::approvePlaceCode,
                        onStopWithoutCondition = ringing::stopAlarmWithoutCondition,
                        onOpenCheckIn = systemSettings::openCheckIn,
                        onSecuritySettings = systemSettings::openSecuritySettings,
                    )
                }
            }

            !entry.loaded -> {
                SetupLoading()
            }

            entry.loadError -> {
                FirstUseLoadErrorScreen(setup::retryFirstUse)
            }

            initial == null -> {
                SetupLoading()
            }

            else -> {
                val rootContext = LocalContext.current
                val rootScope = rememberCoroutineScope()
                shell.SaveableStateProvider(APP_SHELL_KEY) {
                    CurfewJourney(
                        entry = entry,
                        initialAlarm = initial,
                        alarm = setup.state,
                        actions =
                            AlarmSetupActions(
                                onSaveAlarm = setup::saveAlarm,
                                onToggleAlarm = setup::toggleAlarm,
                                onPrepareDraft = setup::prepareDraft,
                                onSetupActivated = setup::clearDraft,
                                onPlayAlarmSound = alarmSound::play,
                                onStopAlarmSound = alarmSound::cancel,
                            ),
                        onSignIn =
                            if (canUseAccountSignIn(rootContext.packageName)) {
                                {
                                    rootScope.launch {
                                        launchAccountSignIn(
                                            context = rootContext,
                                            systemSettings = systemSettings,
                                            onSigningInChange = account::setSigningIn,
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                        navigationEffects = { navigation ->
                            val context = LocalContext.current
                            AccountRecoveryNavigation(account.needsRecovery, navigation)
                            AccountEntryNavigation(
                                accountEntries = accountEntry,
                                accountState = account.state,
                                navigation = navigation,
                                onStartSystemAddAccount = {
                                    launchAccountSignIn(
                                        context = context,
                                        systemSettings = systemSettings,
                                        onSigningInChange = account::setSigningIn,
                                    )
                                },
                                onConsumed = onAccountEntryConsumed,
                            )
                            ProtectionNavigation(protectionEntry, navigation)
                        },
                    ) { destination, journey, inlineHeader ->
                        val accountPage: @Composable () -> Unit = {
                            AccountEntry(
                                accountState = account.state,
                                onSigningInChange = account::setSigningIn,
                                onRestoreRecoveryKey = account::restoreRecoveryKey,
                                onAcknowledgeRecoveryKey = account::acknowledgeRecoveryKey,
                                onToggleWakeSync = account::toggleWakeSync,
                                onSyncNow = account::syncNow,
                                onSignOut = account::signOut,
                                systemSettings = systemSettings,
                            )
                        }
                        val settingsPage: @Composable (SettingsCategory?) -> Unit = { initial ->
                            SettingsEntry(journey, initial) { category ->
                                when (category) {
                                    SettingsCategory.CHECK_IN -> {
                                        CheckInEntry(journey, setup.state, inlineHeader)
                                    }

                                    SettingsCategory.ALARM_SETUP -> {
                                        ReadinessEntry(
                                            journey,
                                            setup.state,
                                            systemSettings,
                                            setup::refreshCapabilities,
                                            setup::acknowledgeLimitations,
                                        )
                                    }

                                    SettingsCategory.BEDTIME_PROTECTION -> {
                                        BedtimeEntry(systemSettings, protectionEntry, onProtectionEntryConsumed)
                                    }

                                    SettingsCategory.ACCOUNT -> {
                                        accountPage()
                                    }

                                    SettingsCategory.APPEARANCE -> {}
                                }
                            }
                        }
                        when (destination) {
                            CurfewDestination.CheckIn -> {
                                CheckInEntry(
                                    journey,
                                    setup.state,
                                    inlineHeader,
                                )
                            }

                            CurfewDestination.Readiness -> {
                                ReadinessEntry(
                                    journey,
                                    setup.state,
                                    systemSettings,
                                    setup::refreshCapabilities,
                                    setup::acknowledgeLimitations,
                                )
                            }

                            CurfewDestination.Settings -> {
                                settingsPage(null)
                            }

                            CurfewDestination.Appearance -> {
                                SettingsSectionPage(
                                    besideList = { settingsPage(SettingsCategory.APPEARANCE) },
                                    page = { AppearanceEntry() },
                                )
                            }

                            CurfewDestination.Enforcement -> {
                                BedtimeEntry(systemSettings, protectionEntry, onProtectionEntryConsumed)
                            }

                            CurfewDestination.Account -> {
                                SettingsSectionPage(
                                    besideList = { settingsPage(SettingsCategory.ACCOUNT) },
                                    page = accountPage,
                                )
                            }

                            CurfewDestination.Checkpoints -> {
                                CheckpointsEntry(journey, setup.state, checkpoints)
                            }

                            CurfewDestination.CheckpointEditor -> {
                                CheckpointEditorEntry(journey, checkpoints)
                            }

                            CurfewDestination.CheckpointHistory -> {
                                CheckpointHistoryEntry(journey, checkpoints)
                            }

                            CurfewDestination.PlaceName -> {
                                PlaceNameEntry(journey)
                            }

                            CurfewDestination.PlaceCode -> {
                                PlaceCodeEntry(journey)
                            }

                            CurfewDestination.PlaceScan -> {
                                PlaceScanEntry(journey)
                            }

                            CurfewDestination.PlaceDone -> {
                                PlaceDoneEntry(journey, setup.state)
                            }

                            else -> {}
                        }
                    }
                }
            }
        }
    }
}

/**
 * Opens Account when a browser sign-in leaves a recovery-key step that needs the user's
 * attention.
 */
@Composable
private fun AccountRecoveryNavigation(
    needsRecovery: Flow<Boolean>,
    navigation: CurfewNavigationState,
) {
    val recovery by needsRecovery.collectAsStateWithLifecycle(initialValue = false)
    LaunchedEffect(recovery) {
        if (recovery) navigation.navigate(CurfewDestination.Account)
    }
}

/**
 * Opens Account when Android system Settings launches Curfew via Add account or Account settings,
 * starting browser OAuth immediately when invoked from Add account while signed out.
 */
@Composable
private fun AccountEntryNavigation(
    accountEntries: StateFlow<AccountLaunchMode?>,
    accountState: StateFlow<studio.hypertext.curfew.account.AccountUiState>,
    navigation: CurfewNavigationState,
    onStartSystemAddAccount: suspend () -> Unit,
    onConsumed: (AccountLaunchMode) -> Unit,
) {
    val entry by accountEntries.collectAsStateWithLifecycle()
    val state by accountState.collectAsStateWithLifecycle()
    LaunchedEffect(entry) {
        val current = entry ?: return@LaunchedEffect
        navigation.navigate(CurfewDestination.Account)
        onConsumed(current)
        if (current == AccountLaunchMode.SYSTEM_ADD_ACCOUNT && !state.accountSignedIn && !state.isSigningIn) {
            onStartSystemAddAccount()
        }
    }
}

/**
 * Opens the protection route when the Activity receives a protection entry. The destination
 * consumes the request once it has saved the intercepted package.
 */
@Composable
private fun ProtectionNavigation(
    entries: StateFlow<LaunchRequest.Enforcement?>,
    navigation: CurfewNavigationState,
) {
    val entry by entries.collectAsStateWithLifecycle()
    LaunchedEffect(entry) {
        if (entry != null) navigation.navigate(CurfewDestination.Enforcement)
    }
}

/**
 * Displays one-shot account outcomes while the Activity is visible. The account model supplies
 * resource IDs, never callback details or recovery-key text.
 */
@Composable
private fun AccountFeedback(messages: Flow<Int>) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(messages, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            messages.collect { message ->
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** Lets a phone that is waiting for the account key finish as soon as another device shares it. */
@Composable
private fun FinishAccountSetupEffect(account: AccountViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(account, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { account.finishWhenKeyIsShared() }
    }
}

/**
 * Displays progress while persisted setup loads, before the navigation shell chooses a first
 * screen.
 */
@Composable
private fun SetupLoading() {
    Surface(Modifier.fillMaxSize()) {
        Box(contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}
