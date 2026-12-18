package studio.hypertext.curfew.screenshots

import androidx.compose.runtime.Composable
import studio.hypertext.curfew.enforcement.AppCategory
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.EnforcementSessionState
import studio.hypertext.curfew.enforcement.PickableApp
import studio.hypertext.curfew.enforcement.ProtectionAvailability
import studio.hypertext.curfew.enforcement.WeeklyWorkWindow
import studio.hypertext.curfew.enforcement.WorkBlockPlatformState
import studio.hypertext.curfew.enforcement.WorkBlockSettings
import studio.hypertext.curfew.enforcement.WorkBlocksUiState
import studio.hypertext.curfew.ui.AllowedAppEntry
import studio.hypertext.curfew.ui.AppPickerContent
import studio.hypertext.curfew.ui.AppPickerSource
import studio.hypertext.curfew.ui.AppPickerTitles
import studio.hypertext.curfew.ui.BedtimeProtectionScreen
import studio.hypertext.curfew.ui.BlockTimeLeft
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

/** Ten allowed apps, enough to fill the block screen's two rows and spill into "more". */
private val blockScreenApps =
    listOf(
        "com.google.android.calendar" to "Calendar",
        "com.google.android.apps.docs" to "Drive",
        "com.google.android.gm" to "Gmail",
        "com.google.android.apps.docs.editors.docs" to "Docs",
        "com.slack" to "Slack",
        "com.figma.mirror" to "Figma",
        "app.linear" to "Linear",
        "notion.id" to "Notion",
        "com.google.android.keep" to "Keep",
        "com.google.android.calculator" to "Calculator",
    )

/**
 * A phone's worth of launchable apps for the picker fixtures: enough to need search, with
 * categories so the chips have something to cover.
 */
internal val catalogPickerSource =
    AppPickerSource(
        apps =
            listOf(
                PickableApp("com.zhiliaoapp.musically", "TikTok", AppCategory.SOCIAL),
                PickableApp("com.instagram.android", "Instagram", AppCategory.SOCIAL),
                PickableApp("com.google.android.youtube", "YouTube", AppCategory.VIDEO),
                PickableApp("com.netflix.mediaclient", "Netflix", AppCategory.VIDEO),
                PickableApp("tv.twitch.android.app", "Twitch", AppCategory.VIDEO),
                PickableApp("com.twitter.android", "X", AppCategory.SOCIAL),
                PickableApp("com.reddit.frontpage", "Reddit", AppCategory.SOCIAL),
                PickableApp("com.chess", "Chess", AppCategory.GAMES),
                PickableApp("com.google.android.gm", "Gmail"),
                PickableApp("com.google.android.apps.docs", "Drive"),
                PickableApp("com.slack", "Slack"),
                PickableApp("com.google.android.calendar", "Calendar"),
                PickableApp("com.google.android.keep", "Keep Notes"),
                PickableApp("com.spotify.music", "Spotify"),
                PickableApp("com.google.android.dialer", "Phone"),
                PickableApp("com.google.android.apps.messaging", "Messages"),
                PickableApp("com.google.android.apps.maps", "Maps"),
                PickableApp("com.google.android.deskclock", "Clock"),
                PickableApp("com.google.android.apps.authenticator2", "Authenticator"),
            ),
        usageMinutes =
            mapOf(
                "com.google.android.youtube" to 610L,
                "com.reddit.frontpage" to 340L,
                "com.slack" to 300L,
                "com.spotify.music" to 220L,
                "com.google.android.gm" to 95L,
            ),
        alwaysWorks =
            setOf(
                "com.google.android.dialer",
                "com.google.android.apps.messaging",
                "com.google.android.apps.maps",
                "com.google.android.deskclock",
                "com.google.android.apps.authenticator2",
            ),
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
 * `work_block_screen` (the screen shown over a blocked app),
 * `work_blocks_settings` (the sources card on a ready phone) and `work_blocks_unavailable` (the
 * same card when Advanced Protection refuses Curfew's accessibility service) and
 * `work_blocks_slower` (a block running in slower mode). [CatalogFixture]
 * routes every `work_` ID here.
 */
@Composable
internal fun WorkBlockCatalogFixture(id: String) {
    when (id) {
        "work_app_picker" -> {
            AppPickerContent(
                title = AppPickerTitles.WORK,
                source = catalogPickerSource,
                initial = setOf("com.google.android.gm", "com.slack", "com.google.android.calendar"),
                onDismiss = {},
                onSave = {},
                chosenHeading = "Allowed",
            )
        }

        "work_app_picker_category" -> {
            AppPickerContent(
                title = AppPickerTitles.BEDTIME,
                source = catalogPickerSource,
                initial = setOf(AppCategory.VIDEO.token, "com.zhiliaoapp.musically"),
                onDismiss = {},
                onSave = {},
                chosenHeading = "Blocked at bedtime",
            )
        }

        "work_block_screen" -> {
            WorkBlockScreen(
                WorkBlockScreenState(
                    label = "Deep work",
                    taskTitle = "Draft the Q1 plan",
                    timeLeft = BlockTimeLeft(fraction = .78f, text = "47 minutes left · until 1:02 PM"),
                    blockedLine = "YouTube can wait until 1:02.",
                    allowedApps = blockScreenApps.map { (pkg, name) -> AllowedAppEntry(pkg, name) },
                ),
                WorkBlockScreenActions({}, {}, {}),
                motionEnabled = false,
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
        pickerSource = catalogPickerSource,
        isAccessibilityReady = availability.canBlock,
        activeSession = state.session,
        chosenApps = chosenEntertainmentApps,
        onSetChosenApps = {},
        onOpenAccessibilitySettings = {},
        onStartSession = { _, _ -> },
        onEmergencyStop = {},
        workBlocks = { WorkBlocksSection(state, noWorkBlockActions, availability) },
        availability = availability,
    )
}
