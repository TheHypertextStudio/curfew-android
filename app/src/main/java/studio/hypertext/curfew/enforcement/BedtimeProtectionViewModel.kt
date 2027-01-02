package studio.hypertext.curfew.enforcement

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Provides the two time sources needed for bounded protection sessions, an immediate in-memory
 * disarm, and a prompt sync after an early stop. Keeping these calls behind a port lets the model avoid direct Android
 * service calls.
 */
internal interface ProtectionRuntime {
    fun wallClockMillis(): Long

    fun elapsedRealtimeMillis(): Long

    fun disarm()

    fun syncSoon()
}

/**
 * The protection screen's current session, chosen apps, and accessibility capability. The
 * intercepted app banner belongs to the navigation entry, not this durable state.
 */
internal data class BedtimeProtectionUiState(
    val session: EnforcementSession? = null,
    val chosenApps: Set<String> = emptySet(),
    val accessibilityEnabled: Boolean = false,
    val availability: ProtectionAvailability =
        if (accessibilityEnabled) ProtectionAvailability.READY else ProtectionAvailability.NEEDS_ACCESS,
    val removedAppsHeldUntil: Instant? = null,
)

/**
 * Owns session start and stop and edits to the chosen app list while the protection entry
 * exists. App selection is saved atomically; both ways of stopping disarm the service before
 * writing the cancelled state.
 */
@HiltViewModel
internal class BedtimeProtectionViewModel
    @Inject
    constructor(
        private val preferences: EnforcementPreferences,
        accessibility: AccessibilityChecker,
        availability: ProtectionAvailabilityChecker,
        private val runtime: ProtectionRuntime,
    ) : ViewModel() {
        private val accessibilityRevision = MutableStateFlow(0)

        val state =
            combine(
                preferences.sessionFlow,
                preferences.chosenAppsFlow,
                preferences.accessibilityEnableRequestedFlow,
                accessibilityRevision,
                preferences.heldAppsFlow,
            ) { session, apps, asked, _, held ->
                val now = Instant.fromEpochMilliseconds(runtime.wallClockMillis())
                BedtimeProtectionUiState(
                    session = session,
                    chosenApps = apps,
                    accessibilityEnabled = accessibility.isEnabled(),
                    availability = availability.read(asked),
                    removedAppsHeldUntil =
                        held.ends.values
                            .maxOfOrNull { it.at }
                            ?.takeIf { it > now },
                )
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BedtimeProtectionUiState())

        fun refreshAccessibility() {
            accessibilityRevision.update { it + 1 }
        }

        /** Records that the owner is leaving to turn the service on, so a refusal is detected on return. */
        fun noteAccessibilitySettingsOpened() {
            viewModelScope.launch { preferences.markAccessibilityEnableRequested() }
        }

        fun setChosenApps(apps: Set<String>) {
            viewModelScope.launch {
                preferences.setChosenApps(apps, runtime.wallClockMillis(), runtime.elapsedRealtimeMillis())
            }
        }

        fun startSession(
            purpose: EnforcementPurpose,
            durationMinutes: Int,
        ) {
            viewModelScope.launch {
                val now = runtime.wallClockMillis()
                preferences.saveSession(
                    EnforcementSession(
                        sessionId = Uuid.random().toString(),
                        purpose = purpose,
                        startEpochMs = now,
                        elapsedRealtimeStartMs = runtime.elapsedRealtimeMillis(),
                        durationMinutes = durationMinutes,
                        wallClockExpiryEpochMs = now + (durationMinutes.toLong()).minutes.inWholeMilliseconds,
                        chosenAppPackages = preferences.readChosenApps(),
                        consentRevision = INITIAL_CONSENT_REVISION,
                        state = EnforcementSessionState.ACTIVE,
                    ),
                )
            }
        }

        /** Stops bedtime at once and keeps [reason]; a reason that is too short stops nothing. */
        fun endBedtime(reason: String) {
            if (!BedtimeStopPolicy.isValidReason(reason)) return
            viewModelScope.launch {
                runtime.disarm()
                if (preferences.endBedtime(reason, runtime.wallClockMillis())) runtime.syncSoon()
            }
        }

        /** Ends a stored session that cannot block anything right now, so there is no reason to ask for. */
        fun emergencyStop() {
            viewModelScope.launch {
                runtime.disarm()
                preferences.emergencyStop()
            }
        }

        private companion object {
            const val INITIAL_CONSENT_REVISION = 1
        }
    }
