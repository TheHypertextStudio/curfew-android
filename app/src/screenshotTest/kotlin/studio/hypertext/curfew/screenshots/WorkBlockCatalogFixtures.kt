package studio.hypertext.curfew.screenshots

import androidx.compose.runtime.Composable
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.PickableApp
import studio.hypertext.curfew.enforcement.ProtectionAvailability
import studio.hypertext.curfew.enforcement.WeeklyWorkWindow
import studio.hypertext.curfew.enforcement.WorkBlockPlatformState
import studio.hypertext.curfew.enforcement.WorkBlockSettings
import studio.hypertext.curfew.enforcement.WorkBlocksUiState
import studio.hypertext.curfew.ui.AllowedAppEntry
import studio.hypertext.curfew.ui.BedtimeProtectionScreen
import studio.hypertext.curfew.ui.WorkBlockScreen
import studio.hypertext.curfew.ui.WorkBlockScreenActions
import studio.hypertext.curfew.ui.WorkBlockScreenState
import studio.hypertext.curfew.ui.WorkBlocksActions
import studio.hypertext.curfew.ui.WorkBlocksSection

/** Launchable apps the work-block fixtures offer in allow lists; names only, no icons. */
private val workApps =
    listOf(
        PickableApp("com.google.android.gm", "Gmail"),
        PickableApp("com.google.android.apps.docs", "Drive"),
        PickableApp("com.slack", "Slack"),
    )

/** Weekday mornings plus one profile, the common shape of a saved work schedule. */
private val workSettings =
    WorkBlockSettings(
        defaultPackages = setOf("com.google.android.gm", "com.slack"),
        schedule = listOf(WeeklyWorkWindow("example-window", setOf(1, 2, 3, 4, 5), 9 * 60, 12 * 60)),
    )

/** A running work block; the catalog never evaluates its expiry. */
private val workSession =
    bedtimeSession.copy(
        purpose = EnforcementPurpose.PROTECTED_WORK,
        chosenAppPackages = emptySet(),
        label = "Deep work",
        allowedAppPackages = workSettings.defaultPackages,
        state = EnforcementSessionState.ACTIVE,
    )

/** Actions that do nothing, because catalog captures never click. */
private val noWorkBlockActions =
    WorkBlocksActions({}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {})

/**
 * Renders the work-block catalog states owned by `config/screenshots/matrix.json`:
 * `work_block_screen` (the screen shown after a blocked app is sent Home),
 * `work_blocks_settings` (the sources card on a ready phone) and `work_blocks_unavailable` (the
 * same card when Advanced Protection refuses Curfew's accessibility service) and
 * `work_blocks_slower` (a block running in slower mode). [CatalogFixture]
 * routes every `work_` ID here.
 */
@Composable
internal fun WorkBlockCatalogFixture(id: String) {
    when (id) {
        "work_block_screen" -> {
            WorkBlockScreen(
                WorkBlockScreenState(
                    label = "Deep work",
                    untilText = "Until 12:00 PM",
                    blockedAppName = "YouTube",
                    allowedApps = workApps.take(2).map { AllowedAppEntry(it.packageName, it.name) },
                ),
                WorkBlockScreenActions({}, {}, {}),
            )
        }

        else -> {
            WorkBlocksCatalogScreen(
                availability =
                    when (id) {
                        "work_blocks_unavailable" -> ProtectionAvailability.BLOCKED_BY_ADVANCED_PROTECTION
                        "work_blocks_slower" -> ProtectionAvailability.READY_SLOWER
                        else -> ProtectionAvailability.READY
                    },
            )
        }
    }
}

/** The Bedtime & focus screen with the work-block sources card under [availability]. */
@Composable
private fun WorkBlocksCatalogScreen(availability: ProtectionAvailability) {
    val state =
        WorkBlocksUiState(
            settings = workSettings,
            session = workSession.takeIf { availability.canBlock },
            platform = WorkBlockPlatformState(apps = workApps),
        )
    BedtimeProtectionScreen(
        isAccessibilityReady = availability.canBlock,
        activeSession = state.session,
        chosenApps = chosenEntertainmentApps,
        onToggleChosenApp = { _, _ -> },
        onOpenAccessibilitySettings = {},
        onStartSession = { _, _ -> },
        onEmergencyStop = {},
        workBlocks = { WorkBlocksSection(state, noWorkBlockActions, availability) },
        availability = availability,
    )
}
