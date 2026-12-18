package studio.hypertext.curfew.screenshots

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import studio.hypertext.curfew.account.AccountRecoveryState
import studio.hypertext.curfew.checkin.PlaceDraft
import studio.hypertext.curfew.checkin.PlaceEnrollment
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.readiness.AlarmSoundCheckState
import studio.hypertext.curfew.ui.ActionButtonPhase
import studio.hypertext.curfew.ui.AlarmDatePicker
import studio.hypertext.curfew.ui.AlarmReadinessScreen
import studio.hypertext.curfew.ui.AlarmRecoveryScreen
import studio.hypertext.curfew.ui.AlarmRingingScreen
import studio.hypertext.curfew.ui.AlarmSetupReview
import studio.hypertext.curfew.ui.AlarmSoundCheckDialog
import studio.hypertext.curfew.ui.AlarmTimePicker
import studio.hypertext.curfew.ui.BedtimeProtectionScreen
import studio.hypertext.curfew.ui.CheckInScreen
import studio.hypertext.curfew.ui.CheckInState
import studio.hypertext.curfew.ui.CurfewAccountScreen
import studio.hypertext.curfew.ui.CurfewSettingsScreen
import studio.hypertext.curfew.ui.CurfewWelcomeScreen
import studio.hypertext.curfew.ui.FirstUseLoadErrorScreen
import studio.hypertext.curfew.ui.LocalActionButtonPreviewPhase
import studio.hypertext.curfew.ui.LocalTaskInitialScroll
import studio.hypertext.curfew.ui.PlaceCheckInSetup
import studio.hypertext.curfew.ui.SunriseDailyScreen
import studio.hypertext.curfew.ui.SunriseScheduleEditor
import studio.hypertext.curfew.ui.theme.CurfewTheme

enum class CatalogState {
    PLACE_INTRO,
    PLACE_CODE,
    PLACE_CODE_SAVED,
    PLACE_READY,
    PLACE_ERROR,
    PLACE_BUSY,
    PLACE_CAMERA_REQUIRED,
    EDIT_NEEDS_SETUP,
    EDIT_NO_DAYS,
    CHECKIN_EDIT_EXISTING,
    TIME_INPUT_INVALID,
    TIME_INPUT_EMPTY,
    READINESS_EXPANDED_LIMITS,
    WELCOME,
    SETUP_ONCE,
    SETUP_WEEKLY,
    EDIT_ONCE,
    EDIT_WEEKLY,
    EDIT_BUSY,
    EDIT_ERROR,
    CHECKIN_INTRO,
    CHECKIN_DEFER_BUSY,
    CHECKIN_DEFER_ERROR,
    CHECKIN_EMPTY,
    CHECKIN_VALID,
    CHECKIN_INVALID,
    CHECKIN_DETAILS,
    CHECKIN_INVALID_ACTION,
    CHECKIN_SAVING,
    CHECKIN_SAVE_ERROR,
    CHECKIN_TRANSFER,
    CHECKIN_TEST_READY,
    CHECKIN_CHECKING,
    CHECKIN_TEST_ERROR,
    CHECKIN_CONNECTED,
    CHECKIN_CONNECTION_DETAILS,
    CHECKIN_REPLACE,
    READINESS_EXACT,
    READINESS_NOTIFICATIONS,
    READINESS_FULLSCREEN,
    READINESS_CHANNEL,
    READINESS_VOLUME,
    READINESS_SOUND,
    READINESS_SOUND_PLAYING,
    READINESS_SOUND_HEARD,
    READINESS_SOUND_FAILED,
    READINESS_SOUND_SAVING,
    READINESS_SOUND_SAVE_FAILED,
    READINESS_LIMITS,
    READINESS_READY,
    REVIEW_ONCE,
    REVIEW_WEEKLY,
    REVIEW_BUSY,
    REVIEW_ERROR,
    DAILY_EMPTY,
    DAILY_ON,
    DAILY_OFF,
    DAILY_WEEKLY,
    DAILY_COMPLETE,
    DAILY_ATTENTION,
    DAILY_BUSY,
    DAILY_ERROR,
    DAILY_UNVERIFIED,
    SETTINGS_EMPTY,
    SETTINGS_READY,
    ACCOUNT_LOCAL,
    ACCOUNT_PENDING,
    ACCOUNT_ENROLLED,
    RECOVERY_EMPTY,
    RECOVERY_ENTERED,
    RECOVERY_SAVE,
    SOUND_PLAYING,
    SOUND_HEARD,
    SOUND_FAILED,
    SOUND_SAVING,
    SOUND_SAVE_FAILED,
    TIME_PICKER,
    DATE_PICKER,
    RINGING_ACTION,
    RINGING_NO_ACTION,
    RINGING_QUIET,
    RINGING_LONG,
    RECOVERY_REASON_EMPTY,
    RECOVERY_REASON_SHORT,
    RECOVERY_REASON_READY,
    RECOVERY_NO_LOCK,
    RECOVERY_BUSY,
    RECOVERY_ERROR,
    LOAD_ERROR,
    BEDTIME_ACCESS_REQUIRED,
    BEDTIME_READY,
    BEDTIME_ACTIVE,
    BEDTIME_INTERRUPTED,
    WORK_BLOCK_SCREEN,
    WORK_BLOCKS_SETTINGS,
    WORK_BLOCKS_UNAVAILABLE,
    WORK_BLOCKS_SLOWER,
    WORK_APP_PICKER,
    WORK_APP_PICKER_CATEGORY,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogFixture(
    state: CatalogState,
    position: String,
    dark: Boolean,
) {
    val id = state.name.lowercase()
    val ready = AlarmReadiness(true, emptySet(), emptySet(), AlarmPresentation.FULL_SCREEN)
    CurfewTheme(darkTheme = dark, dynamicColor = false) {
        CompositionLocalProvider(LocalTaskInitialScroll provides if (position == "bottom") Int.MAX_VALUE else 0) {
            Surface(Modifier.fillMaxSize()) {
                when {
                    id == "welcome" -> {
                        CurfewWelcomeScreen({}, motionEnabled = false)
                    }

                    id.startsWith("setup_") || id.startsWith("edit_") -> {
                        SunriseScheduleEditor(
                            if (id.startsWith("setup")) null else alarm(id in setOf("edit_weekly", "edit_no_days")),
                            "example-checkin",
                            id != "edit_needs_setup",
                            id == "edit_busy",
                            if (id == "edit_error") "Couldn’t save alarm. Try again." else null,
                            {},
                            {},
                            setupMode = id.startsWith("setup"),
                            initialDraft = draft(id.endsWith("weekly") || id == "edit_no_days"),
                            initialWeekdayMask = if (id == "edit_no_days") 0 else null,
                        )
                    }

                    id.startsWith("place_") -> {
                        val example =
                            PlaceDraft(
                                PlaceEnrollment("00000000-0000-4000-8000-000000000001", "Bathroom", "A".repeat(43)),
                                "EXAMPLE-NOT-A-REAL-CODE",
                            )
                        CompositionLocalProvider(
                            LocalActionButtonPreviewPhase provides
                                ActionButtonPhase.Done.takeIf { id == "place_code_saved" },
                        ) {
                            PlaceCheckInSetup(
                                draft = example.takeIf { id in setOf("place_code", "place_code_saved", "place_error") },
                                enrollment =
                                    example.enrollment.takeIf {
                                        id in setOf("place_ready", "place_camera_required")
                                    },
                                busy = id == "place_busy",
                                error =
                                    "Couldn’t save the code. Choose another location and try again.".takeIf {
                                        id == "place_error"
                                    },
                                onCreate = {},
                                onExport = { true },
                                onPrint = {},
                                onScan = {},
                                onCancel = {},
                                onReplace = {},
                                onRemove = {},
                                onAdvanced = {},
                                onDone = {},
                                onUseForAlarm = null,
                                cameraReady = id != "place_camera_required",
                            )
                        }
                    }

                    id.startsWith("checkin_") -> {
                        val editing =
                            id in
                                setOf(
                                    "checkin_empty",
                                    "checkin_valid",
                                    "checkin_invalid",
                                    "checkin_details",
                                    "checkin_invalid_action",
                                    "checkin_saving",
                                    "checkin_save_error",
                                    "checkin_edit_existing",
                                )
                        val connected =
                            id in
                                setOf(
                                    "checkin_transfer",
                                    "checkin_test_ready",
                                    "checkin_checking",
                                    "checkin_test_error",
                                    "checkin_connected",
                                    "checkin_connection_details",
                                    "checkin_replace",
                                    "checkin_edit_existing",
                                )
                        val verified = id in setOf("checkin_connected", "checkin_connection_details", "checkin_replace")
                        val form =
                            remember(id) {
                                CheckInState().apply {
                                    this.editing = editing
                                    endpoint =
                                        when (id) {
                                            "checkin_empty" -> "";
                                            "checkin_invalid" -> "http://example.invalid/check-in";
                                            else -> "https://example.invalid/check-in"
                                        }
                                    name = "Morning check-in"
                                    actionUrl =
                                        if (id ==
                                            "checkin_invalid_action"
                                        ) {
                                            "not a link"
                                        } else {
                                            "https://example.invalid/wake"
                                        }
                                    optionalDetails = id in setOf("checkin_details", "checkin_invalid_action")
                                    connectionDetails = id == "checkin_connection_details"
                                }
                            }
                        CheckInScreen(
                            if (connected) "example-checkin" else null,
                            if (connected) "Morning check-in" else null,
                            verified,
                            id in setOf("checkin_saving", "checkin_checking"),
                            when (id) {
                                "checkin_save_error" -> "Couldn’t save the check-in. Try again.";
                                "checkin_test_error" -> "Couldn’t connect. Try again.";
                                else -> null
                            },
                            { _, _, _ -> "example-checkin" },
                            {},
                            {},
                            {},
                            inSetup = id != "checkin_replace",
                            state = form,
                            onDefer = {},
                            deferBusy = id == "checkin_defer_busy",
                            deferError =
                                if (id ==
                                    "checkin_defer_error"
                                ) {
                                    "Couldn’t save your wake time. Try again."
                                } else {
                                    null
                                },
                            onUseForAlarm = if (id == "checkin_replace") ({}) else null,
                            setupFileSaved = id == "checkin_test_ready",
                        )
                    }

                    id.startsWith("readiness_") -> {
                        val action = readinessAction(id)
                        AlarmReadinessScreen(
                            ready
                                .copy(
                                    canArm = action == null,
                                    requiredActions = action?.let { setOf(it) } ?: emptySet(),
                                ),
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            {},
                            inSetup = action != null,
                            initiallyShowLimits = id == "readiness_expanded_limits",
                            soundState = readinessSoundState(id),
                        )
                    }

                    id.startsWith("review_") -> {
                        AlarmSetupReview(
                            draft(id == "review_weekly"),
                            "Morning check-in",
                            id == "review_busy",
                            if (id == "review_error") "Choose a future wake time." else null,
                            onActivate = {},
                        )
                    }

                    id.startsWith("daily_") -> {
                        SunriseDailyScreen(
                            if (id ==
                                "daily_empty"
                            ) {
                                null
                            } else {
                                alarm(id == "daily_weekly", id != "daily_off", id == "daily_complete")
                            },
                            if (id == "daily_empty") null else "Morning check-in",
                            id != "daily_unverified",
                            id != "daily_attention",
                            id == "daily_busy",
                            if (id == "daily_error") "Couldn’t update alarm. Try again." else null,
                            {},
                            {},
                            {},
                            {},
                        )
                    }

                    id.startsWith("settings_") -> {
                        CurfewSettingsScreen(
                            if (id == "settings_ready") "Morning check-in" else null,
                            id == "settings_ready",
                            id == "settings_ready",
                            id == "settings_ready",
                            onCheckIn = {},
                            onReadiness = {},
                            onAccount = {},
                        )
                    }

                    id.startsWith("account_") || id in setOf("recovery_empty", "recovery_entered", "recovery_save") -> {
                        CurfewAccountScreen(
                            state =
                                studio.hypertext.curfew.account.AccountUiState(
                                    accountEnrolled = id == "account_enrolled",
                                    accountSignedIn = id != "account_local",
                                    recoveryState =
                                        when (id) {
                                            "recovery_empty", "recovery_entered" -> {
                                                AccountRecoveryState.EnterRecoveryKey
                                            }

                                            "recovery_save" -> {
                                                AccountRecoveryState
                                                    .SaveRecoveryKey("EXAMPLE-NOT-A-REAL-RECOVERY-KEY")
                                            }

                                            else -> {
                                                null
                                            }
                                        },
                                    accountLabel = if (id != "account_local") "alex@example.com" else null,
                                ),
                            actions =
                                studio.hypertext.curfew.ui
                                    .AccountActions(),
                            initialRecoveryKey =
                                if (id ==
                                    "recovery_entered"
                                ) {
                                    "EXAMPLE-NOT-A-REAL-RECOVERY-KEY"
                                } else {
                                    ""
                                },
                        )
                    }

                    id.startsWith("sound_") -> {
                        AlarmSoundCheckDialog(
                            when (id) {
                                "sound_playing" -> AlarmSoundCheckState.PLAYING;
                                "sound_heard" -> AlarmSoundCheckState.AWAITING_CONFIRMATION;
                                "sound_failed" -> AlarmSoundCheckState.FAILED;
                                "sound_saving" -> AlarmSoundCheckState.SAVING;
                                else -> AlarmSoundCheckState.SAVE_FAILED
                            },
                            {},
                            {},
                            {},
                        )
                    }

                    id == "time_picker" || id.startsWith("time_input_") -> {
                        AlarmTimePicker(
                            fixedTime,
                            {},
                            {},
                            initialInputMode = id.startsWith("time_input_"),
                            initialHourText =
                                if (id == "time_input_invalid") {
                                    "99"
                                } else if (id == "time_input_empty") {
                                    ""
                                } else {
                                    null
                                },
                            initialMinuteText = if (id == "time_input_invalid") "99" else null,
                        )
                    }

                    id == "date_picker" -> {
                        AlarmDatePicker(fixedDate, {}, {})
                    }

                    id.startsWith("ringing_") -> {
                        AlarmRingingScreen(
                            "07:00",
                            if (id ==
                                "ringing_long"
                            ) {
                                "Complete your morning check-in with the service you connected"
                            } else {
                                "Morning check-in"
                            },
                            if (id == "ringing_no_action") null else "Open check-in",
                            {},
                            {},
                            if (id == "ringing_quiet") "07:03" else null,
                        )
                    }

                    id.startsWith("recovery_") -> {
                        AlarmRecoveryScreen(
                            "Morning check-in",
                            id != "recovery_no_lock",
                            id == "recovery_busy",
                            if (id == "recovery_error") "Couldn’t confirm recovery. Try again." else null,
                            {},
                            {},
                            {},
                            {},
                            {},
                            initialReason =
                                when (id) {
                                    "recovery_reason_short" -> {
                                        "My service is unavailable."
                                    }

                                    "recovery_reason_ready", "recovery_busy", "recovery_error" -> {
                                        "My check-in service is unavailable this morning, and I need to recover this alarm."
                                    }

                                    else -> {
                                        ""
                                    }
                                },
                        )
                    }

                    id == "load_error" -> {
                        FirstUseLoadErrorScreen({})
                    }

                    id.startsWith("work_") -> {
                        WorkBlockCatalogFixture(id)
                    }

                    id.startsWith("bedtime_") -> {
                        BedtimeProtectionScreen(
                            isAccessibilityReady = id != "bedtime_access_required",
                            activeSession =
                                bedtimeSession.takeIf {
                                    id in setOf("bedtime_active", "bedtime_interrupted")
                                },
                            chosenApps = chosenEntertainmentApps,
                            onSetChosenApps = {},
                            onOpenAccessibilitySettings = {},
                            onStartSession = { _, _ -> },
                            onEmergencyStop = {},
                            interceptedPackage = "com.zhiliaoapp.musically".takeIf { id == "bedtime_interrupted" },
                            pickerSource = catalogPickerSource,
                        )
                    }
                }
            }
        }
    }
}
