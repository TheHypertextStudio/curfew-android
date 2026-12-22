package studio.hypertext.curfew.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.AccountUiState
import studio.hypertext.curfew.platform.SystemSettingsLauncher
import studio.hypertext.curfew.ui.theme.ThemePalette
import studio.hypertext.curfew.ui.theme.supportsDynamicWallpaperColor

/**
 * Resolves the settings model for the current NavEntry and refreshes capability summaries when
 * that screen resumes.
 */
@Composable
internal fun SettingsEntry(
    journey: AlarmSetupJourney,
    initialCategory: SettingsCategory? = null,
    detailContent: (@Composable (SettingsCategory) -> Unit)? = null,
) {
    val model: SettingsViewModel = hiltViewModel()
    val settings by model.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refreshCapabilities() }
    SettingsRoute(
        journey = journey,
        settings = settings,
        supportsWallpaperColors = supportsDynamicWallpaperColor(),
        onThemePaletteChange = model::setThemePalette,
        initialCategory = initialCategory,
        detailContent = detailContent,
    )
}

/**
 * Resolves the appearance route so compact and medium screens adjust color palette independently
 * of the root Settings summary list.
 */
@Composable
internal fun AppearanceEntry() {
    val model: SettingsViewModel = hiltViewModel()
    val settings by model.state.collectAsStateWithLifecycle()
    AppearanceSettingsScreen(
        appearance = settings.appearance,
        supportsWallpaperColors = supportsDynamicWallpaperColor(),
        onThemePaletteChange = model::setThemePalette,
    )
}

/**
 * Renders the Settings screen from [settings] without touching AlarmSetupViewModel state and
 * delegates navigation and detail-pane rendering to the shared shell.
 */
@Composable
internal fun SettingsRoute(
    journey: AlarmSetupJourney,
    settings: SettingsUiState,
    supportsWallpaperColors: Boolean = true,
    onThemePaletteChange: (ThemePalette) -> Unit = {},
    initialCategory: SettingsCategory? = null,
    detailContent: (@Composable (SettingsCategory) -> Unit)? = null,
) {
    CurfewSettingsScreen(
        conditionLabel = settings.conditionLabel,
        conditionVerified = settings.conditionVerified,
        readinessComplete = settings.readinessComplete,
        signedIn = settings.accountSignedIn,
        accountLabel = settings.accountLabel,
        accountSyncPaused = settings.accountSyncPaused,
        enforcementSummary =
            stringResource(
                when (settings.protection) {
                    ProtectionStatus.ACTIVE -> R.string.protection_status_active
                    ProtectionStatus.READY -> R.string.protection_status_ready
                    ProtectionStatus.NEEDS_ATTENTION -> R.string.protection_status_needs_attention
                },
            ),
        onCheckIn = { journey.navigate(CurfewDestination.CheckIn) },
        onReadiness = { journey.navigate(CurfewDestination.Readiness) },
        onAccount = { journey.navigate(CurfewDestination.Account) },
        onBedtimeProtection = { journey.navigate(CurfewDestination.Enforcement) },
        onCheckpoints = { journey.navigate(CurfewDestination.Checkpoints) },
        onAppearance = { journey.navigate(CurfewDestination.Appearance) },
        appearance = settings.appearance,
        supportsWallpaperColors = supportsWallpaperColors,
        onThemePaletteChange = onThemePaletteChange,
        initialCategory = initialCategory,
        detailContent = detailContent,
    )
}

/**
 * Collects [accountState] once at the Account NavEntry boundary and wires browser enrollment,
 * recovery, Android sync controls, and sign-out actions cleanly.
 */
@Composable
internal fun AccountEntry(
    accountState: StateFlow<AccountUiState>,
    onSigningInChange: (Boolean) -> Unit,
    onRestoreRecoveryKey: (String) -> Unit,
    onAcknowledgeRecoveryKey: () -> Unit,
    onToggleWakeSync: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onSignOut: () -> Unit,
    systemSettings: SystemSettingsLauncher,
) {
    val state by accountState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    AccountRoute(
        state = state,
        actions =
            AccountActions(
                onOpenAccount = systemSettings::openAccountPortal,
                onEnrollAccount = {
                    if (state.isSigningIn) return@AccountActions
                    scope.launch {
                        launchAccountSignIn(context, systemSettings, onSigningInChange)
                    }
                },
                onRestoreRecoveryKey = onRestoreRecoveryKey,
                onAcknowledgeRecoveryKey = onAcknowledgeRecoveryKey,
                onToggleWakeSync = onToggleWakeSync,
                onSyncNow = onSyncNow,
                onOpenSystemSyncSettings = systemSettings::openAndroidSyncSettings,
                onSignOut = onSignOut,
            ),
    )
}

/** Runs browser OAuth sign-in while toggling [onSigningInChange] and surfacing launch failures. */
internal suspend fun launchAccountSignIn(
    context: Context,
    systemSettings: SystemSettingsLauncher,
    onSigningInChange: (Boolean) -> Unit,
) {
    onSigningInChange(true)
    try {
        systemSettings.enrollAccount()
    } catch (cancelled: CancellationException) {
        onSigningInChange(false)
        throw cancelled
    } catch (_: Exception) {
        onSigningInChange(false)
        Toast.makeText(context, R.string.account_enrollment_failed, Toast.LENGTH_LONG).show()
    }
}

/**
 * Renders account and Android system sync state with supplied [actions]. Used by tests and preview
 * fixtures without binding to Hilt or system services.
 */
@Composable
internal fun AccountRoute(
    state: AccountUiState,
    actions: AccountActions,
) {
    CurfewAccountScreen(state = state, actions = actions)
}
