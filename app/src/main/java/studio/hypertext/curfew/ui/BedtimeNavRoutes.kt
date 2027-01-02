package studio.hypertext.curfew.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import studio.hypertext.curfew.LaunchRequest
import studio.hypertext.curfew.enforcement.BedtimeProtectionUiState
import studio.hypertext.curfew.enforcement.BedtimeProtectionViewModel
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.WorkBlockActivity
import studio.hypertext.curfew.enforcement.WorkBlocksViewModel
import studio.hypertext.curfew.platform.SystemSettingsLauncher

/**
 * Resolves the protection model from the current NavEntry and refreshes accessibility on
 * resume. The intercepted package is saveable within this entry and is consumed after
 * navigation.
 */
@Composable
internal fun BedtimeEntry(
    systemSettings: SystemSettingsLauncher,
    entries: StateFlow<LaunchRequest.Enforcement?>,
    onEntryConsumed: (LaunchRequest.Enforcement) -> Unit,
) {
    val model: BedtimeProtectionViewModel = hiltViewModel()
    val workModel: WorkBlocksViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val workState by workModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val calendarAccess =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { workModel.refresh() }
    LaunchedEffect(workModel) {
        workModel.docketBrowserRequests.collect { url ->
            CustomTabsIntent
                .Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, Uri.parse(url))
        }
    }
    val entry by entries.collectAsStateWithLifecycle()
    var interceptedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var askingToStop by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(entry) {
        entry?.let {
            interceptedPackage = it.interceptedPackage
            askingToStop = it.askToStop
            onEntryConsumed(it)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        model.refreshAccessibility()
        workModel.refresh()
    }
    val workActions =
        WorkBlocksActions(
            onSaveWindow = workModel::saveWindow,
            onRemoveWindow = workModel::removeWindow,
            onSetDefaultApps = workModel::setDefaultApps,
            onSetAlwaysAllowed = workModel::setAlwaysAllowed,
            onSaveProfile = workModel::saveProfile,
            onRemoveProfile = workModel::removeProfile,
            onChooseCalendar = workModel::chooseCalendar,
            onRequestCalendarAccess = { calendarAccess.launch(Manifest.permission.READ_CALENDAR) },
            onConnectDocket = workModel::connectDocket,
            onDisconnectDocket = workModel::disconnectDocket,
        )
    BedtimeRoute(
        state = state,
        onSetChosenApps = model::setChosenApps,
        removedAppsHeldUntil = state.removedAppsHeldUntil,
        onOpenAccessibilitySettings = {
            model.noteAccessibilitySettingsOpened()
            systemSettings.openAccessibilitySettings()
        },
        onAllowSlowerMode = systemSettings::openSlowerModeAccess,
        onStartSession = { purpose, minutes ->
            askingToStop = false
            // Focus sessions are work blocks: allow-list mode with the default apps.
            if (purpose ==
                EnforcementPurpose.PROTECTED_WORK
            ) {
                workModel.startManualBlock(minutes)
            } else {
                model.startSession(purpose, minutes)
            }
        },
        onEmergencyStop = {
            // An enforcing session asks for a reason first: a work block on the block screen, which
            // also starts its wait, and bedtime here. One that cannot block anything just ends.
            when {
                !state.availability.canBlock -> {
                    model.emergencyStop()
                }

                state.session?.purpose == EnforcementPurpose.PROTECTED_WORK -> {
                    context.startActivity(WorkBlockActivity.exitIntent(context))
                }

                else -> {
                    askingToStop = true
                }
            }
        },
        interceptedPackage = interceptedPackage,
        onDismissInterception = { interceptedPackage = null },
        workBlocks = { WorkBlocksSection(workState, workActions, state.availability) },
        pickerSource = workState.platform.pickerSource(workState.settings.alwaysAllowedPackages),
        stopQuestion =
            if (askingToStop && state.session?.purpose == EnforcementPurpose.BEDTIME) {
                {
                    BedtimeStopQuestion(
                        onEnd = {
                            askingToStop = false
                            interceptedPackage = null
                            model.endBedtime(it)
                        },
                        onNotNow = { askingToStop = false },
                    )
                }
            } else {
                null
            },
    )
}

/**
 * Renders protection state and sends user actions to the entry's callbacks. It has no service
 * or persistence dependencies.
 */
@Composable
internal fun BedtimeRoute(
    state: BedtimeProtectionUiState,
    onSetChosenApps: (Set<String>) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onStartSession: (EnforcementPurpose, Int) -> Unit,
    onEmergencyStop: () -> Unit,
    interceptedPackage: String?,
    onDismissInterception: () -> Unit,
    workBlocks: @Composable ColumnScope.() -> Unit = {},
    onAllowSlowerMode: () -> Unit = {},
    pickerSource: AppPickerSource = AppPickerSource(emptyList()),
    stopQuestion: (@Composable () -> Unit)? = null,
) {
    BedtimeProtectionScreen(
        isAccessibilityReady = state.accessibilityEnabled,
        availability = state.availability,
        activeSession = state.session,
        chosenApps = state.chosenApps,
        onSetChosenApps = onSetChosenApps,
        onOpenAccessibilitySettings = onOpenAccessibilitySettings,
        onAllowSlowerMode = onAllowSlowerMode,
        onStartSession = onStartSession,
        onEmergencyStop = onEmergencyStop,
        interceptedPackage = interceptedPackage,
        onDismissInterceptionBanner = onDismissInterception,
        workBlocks = workBlocks,
        pickerSource = pickerSource,
        stopQuestion = stopQuestion,
    )
}
