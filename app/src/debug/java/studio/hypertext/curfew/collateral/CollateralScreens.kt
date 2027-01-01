package studio.hypertext.curfew.collateral

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import kotlinx.datetime.TimeZone
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkin.PlaceCodeImage
import studio.hypertext.curfew.checkpoint.CheckpointDraft
import studio.hypertext.curfew.enforcement.ProtectionAvailability
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.ReadinessAction
import studio.hypertext.curfew.ui.AccountActions
import studio.hypertext.curfew.ui.AlarmReadinessScreen
import studio.hypertext.curfew.ui.AlarmSetupReview
import studio.hypertext.curfew.ui.AppPickerSource
import studio.hypertext.curfew.ui.AppearanceSettingsScreen
import studio.hypertext.curfew.ui.BedtimeProtectionScreen
import studio.hypertext.curfew.ui.CodeIntroScreen
import studio.hypertext.curfew.ui.CurfewAccountScreen
import studio.hypertext.curfew.ui.CurfewApp
import studio.hypertext.curfew.ui.CurfewDestination
import studio.hypertext.curfew.ui.CurfewNavigationState
import studio.hypertext.curfew.ui.CurfewSettingsScreen
import studio.hypertext.curfew.ui.CurfewTopBar
import studio.hypertext.curfew.ui.CurfewWelcomeScreen
import studio.hypertext.curfew.ui.PlaceCheckInSetup
import studio.hypertext.curfew.ui.PlaceCodeScreen
import studio.hypertext.curfew.ui.SettingsCategory
import studio.hypertext.curfew.ui.SettingsSectionPage
import studio.hypertext.curfew.ui.SunriseDailyScreen
import studio.hypertext.curfew.ui.SunriseScheduleEditor
import studio.hypertext.curfew.ui.WorkBlocksActions
import studio.hypertext.curfew.ui.WorkBlocksSection
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointEditorUiState
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewActions
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewScreen
import studio.hypertext.curfew.ui.checkpoints.CheckpointsOverviewUiState
import studio.hypertext.curfew.ui.rememberAppLocale
import studio.hypertext.curfew.ui.rememberUse24HourFormat
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.supportsDynamicWallpaperColor
import kotlin.time.Instant

/** A phone that has passed every alarm check. */
private val readyAlarm =
    AlarmReadiness(
        canArm = true,
        requiredActions = emptySet(),
        disclosures = emptySet(),
        presentation = AlarmPresentation.FULL_SCREEN,
    )

/** Work-block callbacks that do nothing, because captures never tap. */
private val stillWorkBlocks = WorkBlocksActions({}, {}, {}, {}, { _, _ -> }, {}, {}, {}, {}, {})

/** Draws [moment] at [now]: a takeover on its own, or a page inside the app's real shell. */
@Composable
internal fun CollateralScreen(
    moment: CollateralMoment,
    now: Instant,
    zone: TimeZone,
) {
    when (moment) {
        CollateralMoment.ALARM_RINGING -> CollateralRingingAlarm()
        CollateralMoment.WORK_BLOCK -> CollateralWorkBlock(now, zone)
        CollateralMoment.CHECKPOINT_PROMPT -> CollateralCheckpointPrompt()
        else -> CollateralShell(moment, now, zone)
    }
}

/** The app shell opened on the moment's page, with the page a person came from behind it. */
@Composable
private fun CollateralShell(
    moment: CollateralMoment,
    now: Instant,
    zone: TimeZone,
) {
    val navigation =
        remember(moment) {
            val root = if (moment.inSetup) CurfewDestination.Welcome else CurfewDestination.Daily
            val stack = mutableStateListOf(root)
            moment.destination?.takeIf { it != root }?.let { stack.add(it) }
            CurfewNavigationState(backStack = stack, setupRequired = moment.inSetup)
        }
    CurfewApp(
        navigation = navigation,
        onBack = {},
        onOpenSettings = {},
        topBar = { destination, showSettings ->
            if (destination != CurfewDestination.CheckpointHistory &&
                destination != CurfewDestination.CheckpointEditor
            ) {
                CurfewTopBar(
                    currentDestination = destination,
                    onBack = {},
                    onOpenSettings = {},
                    showSettingsAction = showSettings,
                    onOpenCheckpoints = {},
                    atSetupRoot = navigation.setupRequired && navigation.backStack.size <= 1,
                )
            }
        },
    ) { destination, _ ->
        if (moment.inSetup) CollateralSetupPage(destination) else CollateralPage(destination, now, zone)
    }
}

/** The first-run pages, each filled in as the person leaves it. */
@Composable
private fun CollateralSetupPage(destination: CurfewDestination) {
    when (destination) {
        CurfewDestination.Welcome -> {
            CurfewWelcomeScreen(onContinue = {}, onSignIn = {})
        }

        CurfewDestination.Edit -> {
            SunriseScheduleEditor(
                alarm = null,
                callbackId = null,
                canArm = true,
                busy = false,
                error = null,
                onSave = {},
                onFinishSetup = {},
                setupMode = true,
                initialDraft = CollateralStory.alarmDraft,
            )
        }

        CurfewDestination.CodeIntro -> {
            CodeIntroScreen(onMakeCode = {})
        }

        CurfewDestination.PlaceCode -> {
            PlaceCodeScreen(
                placeName = CollateralStory.PLACE,
                code = remember { PlaceCodeImage.create(CollateralStory.placePayload) },
                error = null,
                onSave = { true },
                onPrint = {},
                onScan = {},
            )
        }

        CurfewDestination.Readiness -> {
            CollateralReadiness(
                readiness =
                    readyAlarm.copy(canArm = false, requiredActions = setOf(ReadinessAction.PLAY_TEST_SOUND)),
                inSetup = true,
            )
        }

        CurfewDestination.Review -> {
            AlarmSetupReview(
                draft = CollateralStory.alarmDraft,
                conditionLabel = CollateralStory.PLACE,
                busy = false,
                error = null,
                onActivate = {},
            )
        }

        else -> {
            error("$destination has no setup capture")
        }
    }
}

/** The pages a person uses once their alarm is saved. */
@Composable
private fun CollateralPage(
    destination: CurfewDestination,
    now: Instant,
    zone: TimeZone,
) {
    when (destination) {
        CurfewDestination.Daily -> {
            SunriseDailyScreen(
                alarm = CollateralStory.alarm(now, zone),
                conditionLabel = CollateralStory.PLACE,
                conditionVerified = true,
                canArm = true,
                busy = false,
                error = null,
                onEdit = {},
                onCheckIn = {},
                onSetup = {},
                onToggle = {},
            )
        }

        CurfewDestination.Checkpoints -> {
            CheckpointsOverviewScreen(
                state = CheckpointsOverviewUiState(definitions = CollateralStory.checkpoints),
                actions = CheckpointsOverviewActions(),
            )
        }

        CurfewDestination.CheckpointEditor -> {
            CheckpointEditorScreen(
                state =
                    CheckpointEditorUiState(
                        draft = CheckpointDraft.from(CollateralStory.checkpoints.first()),
                        isNew = false,
                    ),
                actions = CheckpointEditorActions(),
            )
        }

        CurfewDestination.CheckpointHistory -> {
            CollateralHistoryPage(now, zone)
        }

        CurfewDestination.Settings -> {
            CollateralSettings(now)
        }

        CurfewDestination.Enforcement -> {
            CollateralAppBlocking()
        }

        CurfewDestination.Appearance -> {
            SettingsSectionPage(
                besideList = { CollateralSettings(now, SettingsCategory.APPEARANCE) },
                page = { CollateralAppearance() },
            )
        }

        CurfewDestination.Account -> {
            SettingsSectionPage(
                besideList = { CollateralSettings(now, SettingsCategory.ACCOUNT) },
                page = { CurfewAccountScreen(CollateralStory.account(now), AccountActions()) },
            )
        }

        else -> {
            error("$destination has no capture")
        }
    }
}

/** History over the story's month, formatted for the device's language and clock. */
@Composable
private fun CollateralHistoryPage(
    now: Instant,
    zone: TimeZone,
) {
    val resources = LocalResources.current
    val locale = rememberAppLocale()
    val use24Hour = rememberUse24HourFormat()
    val state =
        remember(now, zone, locale, use24Hour, resources) {
            collateralHistory(now, zone, locale, use24Hour) { id, args -> resources.getString(id, *args) }
        }
    CheckpointHistoryScreen(state = state, actions = CheckpointHistoryActions())
}

/** Settings with everything set up. Wide windows open [section], or the morning code, beside the list. */
@Composable
private fun CollateralSettings(
    now: Instant,
    section: SettingsCategory? = null,
) {
    CurfewSettingsScreen(
        conditionLabel = CollateralStory.PLACE,
        conditionVerified = true,
        readinessComplete = true,
        signedIn = true,
        accountLabel = CollateralStory.account(now).accountLabel,
        enforcementSummary = stringResource(R.string.protection_status_ready),
        onCheckIn = {},
        onReadiness = {},
        onAccount = {},
        supportsWallpaperColors = supportsDynamicWallpaperColor(),
        initialCategory = section,
        detailContent = { category ->
            when (category) {
                SettingsCategory.CHECK_IN -> CollateralSavedCode()
                SettingsCategory.ALARM_SETUP -> CollateralReadiness(readyAlarm, inSetup = false)
                SettingsCategory.BEDTIME_PROTECTION -> CollateralAppBlocking()
                SettingsCategory.ACCOUNT -> CurfewAccountScreen(CollateralStory.account(now), AccountActions())
                SettingsCategory.APPEARANCE -> Unit
            }
        },
    )
}

/** The saved morning code as Settings manages it. */
@Composable
private fun CollateralSavedCode() {
    PlaceCheckInSetup(
        draft = null,
        enrollment = CollateralStory.place,
        busy = false,
        error = null,
        onMakeCode = {},
        onFinishCode = {},
        onReplace = {},
        onRemove = {},
        onAdvanced = {},
        onDone = {},
        onUseForAlarm = null,
        cameraReady = true,
    )
}

/** The alarm checks in the state [readiness] describes. */
@Composable
private fun CollateralReadiness(
    readiness: AlarmReadiness,
    inSetup: Boolean,
) {
    AlarmReadinessScreen(
        readiness = readiness,
        onGrantExactAlarm = {},
        onGrantNotifications = {},
        onRepairAlarmChannel = {},
        onPlayTestSound = {},
        onAcknowledgeLimitations = {},
        onRaiseAlarmVolume = {},
        onDone = {},
        inSetup = inSetup,
    )
}

/** Bedtime and work-block settings on a phone that can block apps, with nothing running. */
@Composable
private fun CollateralAppBlocking() {
    BedtimeProtectionScreen(
        isAccessibilityReady = true,
        activeSession = null,
        chosenApps = CollateralStory.bedtimeChoices,
        onSetChosenApps = {},
        onOpenAccessibilitySettings = {},
        onStartSession = { _, _ -> },
        onEmergencyStop = {},
        workBlocks = {
            WorkBlocksSection(CollateralStory.workBlocks, stillWorkBlocks, ProtectionAvailability.READY)
        },
        pickerSource = AppPickerSource(CollateralStory.workApps),
    )
}

/** Color choices with Curfew's own palette selected. */
@Composable
private fun CollateralAppearance() {
    AppearanceSettingsScreen(
        appearance = AppearanceSettings(),
        supportsWallpaperColors = supportsDynamicWallpaperColor(),
        onThemePaletteChange = {},
    )
}
