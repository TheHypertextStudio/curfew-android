package studio.hypertext.curfew.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import studio.hypertext.curfew.alarm.AlarmReadinessReader
import studio.hypertext.curfew.checkin.CheckInCatalog
import studio.hypertext.curfew.enforcement.AccessibilityChecker
import studio.hypertext.curfew.enforcement.EnforcementPreferences
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.ThemePalette
import javax.inject.Inject

/**
 * The three protection summaries used on Settings. Only the protection route holds the
 * editable app list and session controls.
 */
internal enum class ProtectionStatus { ACTIVE, READY, NEEDS_ATTENTION }

/**
 * Complete Settings summary state derived from persisted preferences, check-in configuration,
 * alarm readiness, accessibility state, and appearance selection.
 */
internal data class SettingsUiState(
    val conditionLabel: String? = null,
    val conditionVerified: Boolean = false,
    val readinessComplete: Boolean = false,
    val accountSignedIn: Boolean = false,
    val protection: ProtectionStatus = ProtectionStatus.NEEDS_ATTENTION,
    val appearance: AppearanceSettings = AppearanceSettings(),
)

/**
 * Owns the read-only summaries displayed by Settings without borrowing [AlarmSetupViewModel].
 * Recomputes platform capabilities on resume while leaving editable forms to child entries.
 */
@HiltViewModel
internal class SettingsViewModel
    @Inject
    constructor(
        private val preferences: CurfewPreferences,
        private val checkIns: CheckInCatalog,
        private val readiness: AlarmReadinessReader,
        enforcement: EnforcementPreferences,
        accessibility: AccessibilityChecker,
    ) : ViewModel() {
        private val capabilityRevision = MutableStateFlow(0)

        val state =
            combine(preferences.state, enforcement.sessionFlow, capabilityRevision) { prefs, session, _ ->
                val selected = prefs.selectedCallbackId?.let { checkIns.find(it) }
                SettingsUiState(
                    conditionLabel = selected?.displayLabel,
                    conditionVerified =
                        selected?.available == true &&
                            prefs.isCallbackReady(selected.callbackId) &&
                            (!selected.placeCode || checkIns.placeCameraReady()),
                    readinessComplete = readiness.evaluate(prefs).canArm,
                    accountSignedIn = prefs.accountSignedIn,
                    protection =
                        when {
                            session?.state == EnforcementSessionState.ACTIVE -> ProtectionStatus.ACTIVE
                            accessibility.isEnabled() -> ProtectionStatus.READY
                            else -> ProtectionStatus.NEEDS_ATTENTION
                        },
                    appearance = prefs.appearance,
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

        fun refreshCapabilities() {
            capabilityRevision.update { it + 1 }
        }

        /** Persists the user's selected color palette preference. */
        fun setThemePalette(palette: ThemePalette) {
            viewModelScope.launch { preferences.setThemePalette(palette) }
        }
    }
