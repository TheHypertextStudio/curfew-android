package studio.hypertext.curfew.ui

import androidx.compose.runtime.Composable
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.readiness.AlarmPresentation
import studio.hypertext.curfew.readiness.AlarmReadiness
import studio.hypertext.curfew.ui.checkpoints.CheckpointHistoryUiState
import studio.hypertext.curfew.ui.checkpoints.DayActivity
import studio.hypertext.curfew.ui.checkpoints.HistoryAnswerPreview
import studio.hypertext.curfew.ui.checkpoints.HistoryBadgeTone
import studio.hypertext.curfew.ui.checkpoints.HistoryDayGroup
import studio.hypertext.curfew.ui.checkpoints.HistoryEntry
import studio.hypertext.curfew.ui.checkpoints.HistoryFilterState
import studio.hypertext.curfew.ui.checkpoints.HistoryMonthSummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/** Sample checkpoint definitions shared by the visual matrix capture tests. */
internal val captureCheckpointDefinitions: List<CheckpointDefinition> =
    listOf(
        CheckpointDefinition(
            id = "afternoon",
            name = "Afternoon checkpoint",
            questions =
                listOf(
                    CheckpointQuestion.Rating("q1", "How is your day going?", 10, "Rough", "Great"),
                    CheckpointQuestion.Text("q2", "What is taking your attention?"),
                    CheckpointQuestion.YesNo("q3", "Did you wrap up your main task?"),
                ),
            schedule = CheckpointSchedule.Fixed(LocalTime.of(15, 0)),
            weekdays = DayOfWeek.entries.toSet() - setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
        ),
        CheckpointDefinition(
            id = "evening",
            name = "Evening checkpoint",
            questions = listOf(CheckpointQuestion.YesNo("q3", "Did you step away from work?")),
            schedule = CheckpointSchedule.Window(LocalTime.of(19, 0), LocalTime.of(21, 0)),
            weekdays = DayOfWeek.entries.toSet(),
        ),
    )

/** Builds sample Checkpoint History UI state anchored on [today] and filtered by [searchQuery]. */
internal fun captureHistoryState(
    today: LocalDate,
    searchQuery: String = "",
): CheckpointHistoryUiState {
    val month = YearMonth.from(today)
    val activity =
        (1..today.dayOfMonth).associate { day ->
            month.atDay(day) to DayActivity.entries[day % DayActivity.entries.size]
        }
    val entries =
        listOf(
            HistoryEntry(
                "r1",
                "afternoon",
                today,
                "Afternoon checkpoint",
                "3:00 PM",
                listOf(
                    HistoryAnswerPreview("How is your day going?", "8 / 10"),
                    HistoryAnswerPreview(
                        "What is taking your attention?",
                        "Wrapping up the release checklist before dinner.",
                    ),
                ),
                "8 / 10",
                HistoryBadgeTone.RATING,
            ),
            HistoryEntry(
                "r2",
                "evening",
                today.minusDays(1),
                "Evening checkpoint",
                "7:42 PM",
                listOf(HistoryAnswerPreview("Did you step away from work?", "Yes")),
                "Answered",
                HistoryBadgeTone.ANSWERED,
            ),
            HistoryEntry(
                "r3",
                "afternoon",
                today.minusDays(1),
                "Afternoon checkpoint",
                "3:00 PM",
                emptyList(),
                "Skipped",
                HistoryBadgeTone.MUTED,
            ),
        ).filter { entry ->
            val needle = searchQuery.trim().lowercase()
            needle.isEmpty() ||
                entry.title.lowercase().contains(needle) ||
                entry.answers.any { pair ->
                    pair.prompt?.lowercase()?.contains(needle) == true ||
                        pair.value.lowercase().contains(needle)
                }
        }
    return CheckpointHistoryUiState(
        filter =
            HistoryFilterState(
                selectedMonth = month,
                searchQuery = searchQuery,
                availableYearRange = (today.year - 3)..today.year,
                availableCheckpoints = captureCheckpointDefinitions.map { it.id to it.name },
            ),
        summary = HistoryMonthSummary(activity, answeredCount = 12, totalCount = 15, hasAnyHistory = true),
        dayGroups = entries.groupBy { it.date }.map { (date, rows) -> HistoryDayGroup(date, rows) },
    )
}

/** Deterministic sub-screens displayed in the Settings List-Detail right pane during visual captures. */
@Composable
internal fun CaptureSettingsDetailContent(category: SettingsCategory) {
    when (category) {
        SettingsCategory.CHECK_IN -> {
            CheckInScreen(
                callbackId = "home",
                savedLabel = "Home gate",
                verified = true,
                busy = false,
                message = null,
                onSave = { _, _, _ -> "home" },
                onExport = {},
                onVerify = {},
                onDone = {},
            )
        }

        SettingsCategory.ALARM_SETUP -> {
            AlarmReadinessScreen(
                readiness = AlarmReadiness(true, emptySet(), emptySet(), AlarmPresentation.FULL_SCREEN),
                onGrantExactAlarm = {},
                onGrantNotifications = {},
                onRepairAlarmChannel = {},
                onPlayTestSound = {},
                onAcknowledgeLimitations = {},
                onRaiseAlarmVolume = {},
                onDone = {},
                onGrantFullScreen = {},
            )
        }

        SettingsCategory.BEDTIME_PROTECTION -> {
            BedtimeProtectionScreen(
                isAccessibilityReady = true,
                activeSession = null,
                chosenApps = emptySet(),
                onToggleChosenApp = { _, _ -> },
                onOpenAccessibilitySettings = {},
                onStartSession = { _, _ -> },
                onEmergencyStop = {},
            )
        }

        SettingsCategory.ACCOUNT -> {
            CurfewAccountScreen(
                enrolled = false,
                signedIn = false,
                recoveryState = null,
                onOpenAccount = {},
                onEnrollAccount = {},
                onRestoreRecoveryKey = {},
                onAcknowledgeRecoveryKey = {},
            )
        }

        SettingsCategory.APPEARANCE -> {}
    }
}
