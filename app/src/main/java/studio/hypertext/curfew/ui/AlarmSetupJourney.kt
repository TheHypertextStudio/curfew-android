package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import studio.hypertext.curfew.R
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.AlarmSetupEntry
import studio.hypertext.curfew.alarm.AlarmSetupUiState
import studio.hypertext.curfew.alarm.SunriseSchedule
import java.io.IOException

/**
 * Persistence operations shared by the multi-screen alarm setup journey. Draft and welcome
 * writes suspend so navigation cannot get ahead of storage.
 */
internal data class AlarmSetupActions(
    val onSaveAlarm: (SunriseSchedule) -> Unit,
    val onToggleAlarm: (Boolean) -> Unit,
    val onPrepareDraft: suspend (AlarmSetupDraft) -> Unit,
    val onSetupActivated: () -> Unit,
    val onPlayAlarmSound: () -> Unit = {},
    val onStopAlarmSound: () -> Unit = {},
)

/**
 * Holds the setup mode, draft, and pending navigation work that span multiple alarm screens. A
 * check-in form owns its own state and supplies only a temporary back-navigation callback.
 */
@Stable
internal class AlarmSetupJourney(
    val navigation: CurfewNavigationState,
    private val scope: CoroutineScope,
    setup: MutableState<Boolean>,
    prepared: MutableState<AlarmSetupDraft?>,
) {
    var setupMode by setup
    var draft by prepared
    var skippedCheckIn by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var preparing by mutableStateOf(false)
        private set
    var setupError by mutableStateOf<Int?>(null)
    private var draftSave: Job? = null
    var onCheckInBack: (() -> Boolean)? = null

    fun navigate(destination: CurfewDestination) = navigation.navigate(destination)

    fun openEditor(needsSetup: Boolean) {
        setupMode = needsSetup
        navigate(CurfewDestination.Edit)
    }

    fun back(alarmBusy: Boolean) {
        if (preparing || saving || alarmBusy) return
        if (navigation.currentDestination == CurfewDestination.CheckIn && onCheckInBack?.invoke() == true) return
        navigation.popBack()
    }

    fun nextSetupTask(state: AlarmSetupUiState) = navigate(nextAlarmSetupDestination(draft, state, skippedCheckIn))

    /** Lets setup proceed without a QR code or check-in service; one can be added later from Daily. */
    fun skipCheckIn(state: AlarmSetupUiState) {
        skippedCheckIn = true
        nextSetupTask(state)
    }

    /**
     * Shows a change made on the last step at once and stores it. A newer change replaces a write
     * that has not finished, because a drag reports many steps.
     */
    fun changeDraft(
        changed: AlarmSetupDraft,
        saveDraft: suspend (AlarmSetupDraft) -> Unit,
    ) {
        draft = changed
        setupError = null
        draftSave?.cancel()
        draftSave =
            scope.launch {
                try {
                    saveDraft(changed)
                } catch (_: IOException) {
                    setupError = R.string.setup_save_wake_time_failed
                }
            }
    }

    fun prepareDraft(
        draft: AlarmSetupDraft,
        saveDraft: suspend (AlarmSetupDraft) -> Unit,
        state: AlarmSetupUiState,
    ) {
        if (preparing) return
        preparing = true
        setupError = null
        scope.launch {
            try {
                saveDraft(draft)
                this@AlarmSetupJourney.draft = draft
                nextSetupTask(state)
            } catch (_: IOException) {
                setupError = R.string.setup_save_wake_time_failed
            } finally {
                preparing = false
            }
        }
    }
}

/**
 * Chooses the first unfinished task for a draft: wake time, check-in, platform readiness, or
 * review.
 */
private fun nextAlarmSetupDestination(
    draft: AlarmSetupDraft?,
    state: AlarmSetupUiState,
    skippedCheckIn: Boolean = false,
): CurfewDestination =
    when {
        draft == null -> {
            CurfewDestination.Edit
        }

        !skippedCheckIn && (!state.conditionVerified || state.callbackId == null || state.conditionLabel == null) -> {
            CurfewDestination.CodeIntro
        }

        !state.readiness.canArm -> {
            CurfewDestination.Readiness
        }

        else -> {
            CurfewDestination.Review
        }
    }

/**
 * Restores the back stack and the setup draft for this composition. The initial persisted
 * state is used only when there is no saved navigation state.
 */
@Composable
internal fun rememberAlarmSetupJourney(
    entry: AlarmSetupEntry,
    state: AlarmSetupUiState,
): AlarmSetupJourney {
    val firstDestination =
        when {
            entry.showWelcome -> CurfewDestination.Welcome
            entry.startSetup -> nextAlarmSetupDestination(entry.draft, state)
            else -> CurfewDestination.Daily
        }
    val navigation =
        rememberCurfewNavigationState(firstDestination, entry.startSetup || entry.showWelcome, entry.draft != null)
    val setup = rememberSaveable { mutableStateOf(entry.startSetup || entry.showWelcome) }
    val draft = rememberSaveable(stateSaver = AlarmSetupDraftSaver) { mutableStateOf(entry.draft) }
    val scope = rememberCoroutineScope()
    return remember(navigation, scope) { AlarmSetupJourney(navigation, scope, setup, draft) }
}
