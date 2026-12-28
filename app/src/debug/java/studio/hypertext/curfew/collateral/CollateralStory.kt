package studio.hypertext.curfew.collateral

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.account.AccountUiState
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.SavedSunriseAlarm
import studio.hypertext.curfew.alarm.SunriseOccurrence
import studio.hypertext.curfew.checkin.PlaceEnrollment
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSchedule
import studio.hypertext.curfew.enforcement.AppCategory
import studio.hypertext.curfew.enforcement.CalendarChoice
import studio.hypertext.curfew.enforcement.PickableApp
import studio.hypertext.curfew.enforcement.WeeklyWorkWindow
import studio.hypertext.curfew.enforcement.WorkBlockPlatformState
import studio.hypertext.curfew.enforcement.WorkBlockSettings
import studio.hypertext.curfew.enforcement.WorkBlocksUiState
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The made-up person release captures follow. They run the spring fundraiser at Harbor Street
 * Library, the same story the Mac app's captures tell. No name here belongs to a real customer,
 * and app names are generic so no other company's product appears.
 */
internal object CollateralStory {
    /** The task the work block protects. */
    const val TASK = "Draft the spring fundraiser posts"

    /** The name of the work block. */
    const val BLOCK = "Spring fundraiser"

    /** The app the person tried to open during the block. */
    const val BLOCKED_APP = "Videos"

    /** Where the morning code hangs. */
    const val PLACE = "Bathroom"

    /** When the alarm rings. */
    val WAKE_TIME: LocalTime = LocalTime(7, 0)

    /** When the morning work block starts. */
    val BLOCK_START: LocalTime = LocalTime(10, 0)

    /** When the morning work block ends. */
    val BLOCK_END: LocalTime = LocalTime(12, 0)

    /** When the afternoon checkpoint asks its questions. */
    val CHECKPOINT_TIME: LocalTime = LocalTime(15, 0)

    /** The question the history trend follows. */
    const val DAY_QUESTION = "day"

    /** The afternoon's written question. */
    const val ATTENTION_QUESTION = "attention"

    /** The evening's yes or no question. */
    const val STOPPED_QUESTION = "stopped"

    private val workdays = DayOfWeek.entries.toSet() - setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

    /** The printed code. Its digest matches no code anyone can scan. */
    val place = PlaceEnrollment(id = "6f0c2a4e-9b1d-4c57-8a3e-2d7f51b0c946", label = PLACE, digest = "A".repeat(43))

    /** What the printed code would hold. */
    val placePayload = "curfew:place:1:${place.id}:${place.digest}"

    /** The alarm as setup holds it before it is saved. */
    val alarmDraft =
        AlarmSetupDraft(id = "weekday-alarm", wakeTime = WAKE_TIME, onceDate = null, weekdays = workdays)

    /** The saved alarm at [now]: this morning's is done and the next workday's is set. */
    fun alarm(
        now: Instant,
        zone: TimeZone,
    ): SavedSunriseAlarm {
        val today = now.toLocalDateTime(zone).date
        val next =
            generateSequence(today.plus(1, DateTimeUnit.DAY)) { it.plus(1, DateTimeUnit.DAY) }
                .first { it.dayOfWeek in workdays }
        return SavedSunriseAlarm(
            schedule = alarmDraft.toSchedule(callbackId = place.id),
            occurrence =
                SunriseOccurrence(
                    campaignId = "weekday-alarm-next",
                    localDate = next,
                    startsAt = next.atTime(WAKE_TIME).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE),
                ),
            completedThrough = today,
        )
    }

    /** The two checkpoints the person keeps. */
    val checkpoints =
        listOf(
            CheckpointDefinition(
                id = "afternoon",
                name = "Afternoon checkpoint",
                questions =
                    listOf(
                        CheckpointQuestion.Rating(
                            id = DAY_QUESTION,
                            prompt = "How is your day going?",
                            scaleMax = 5,
                            lowLabel = "Rough",
                            highLabel = "Great",
                        ),
                        CheckpointQuestion.Text(ATTENTION_QUESTION, "What is taking your attention?"),
                    ),
                schedule = CheckpointSchedule.Fixed(CHECKPOINT_TIME),
                weekdays = workdays,
            ),
            CheckpointDefinition(
                id = "evening",
                name = "Evening checkpoint",
                questions = listOf(CheckpointQuestion.YesNo(STOPPED_QUESTION, "Did you stop work on time?")),
                schedule = CheckpointSchedule.Window(LocalTime(20, 0), LocalTime(21, 0)),
                weekdays = DayOfWeek.entries.toSet(),
            ),
        )

    /** App kinds blocked at bedtime, chosen whole so the screen names no app. */
    val bedtimeChoices = setOf(AppCategory.VIDEO.token, AppCategory.SOCIAL.token)

    /** The apps the person works in, by the names the block screen and settings show. */
    val workApps =
        listOf("Calendar", "Notes", "Files", "Contacts", "Clock", "Camera")
            .map { PickableApp(packageName = "collateral.${it.lowercase()}", name = it) }

    /** Automatic work blocks: weekday mornings, one calendar and Docket. */
    val workBlocks =
        WorkBlocksUiState(
            settings =
                WorkBlockSettings(
                    defaultPackages = workApps.take(3).map { it.packageName }.toSet(),
                    schedule =
                        listOf(
                            WeeklyWorkWindow(
                                id = "mornings",
                                days = workdays.map { it.isoDayNumber }.toSet(),
                                startMinute = BLOCK_START.toSecondOfDay() / SECONDS_PER_MINUTE,
                                endMinute = BLOCK_END.toSecondOfDay() / SECONDS_PER_MINUTE,
                            ),
                        ),
                    calendarId = CALENDAR_ID,
                    alwaysAllowedPackages = workApps.takeLast(2).map { it.packageName }.toSet(),
                ),
            platform =
                WorkBlockPlatformState(
                    apps = workApps,
                    calendarPermission = true,
                    calendars = listOf(CalendarChoice(id = CALENDAR_ID, name = "Focus time", account = ACCOUNT)),
                    docketConnected = true,
                ),
        )

    /** The signed-in account at [now], synced a few minutes earlier. */
    fun account(now: Instant) =
        AccountUiState(
            accountEnrolled = true,
            accountSignedIn = true,
            accountLabel = ACCOUNT,
            lastSyncedAtEpochMs = (now - SYNC_AGE_MINUTES.minutes).toEpochMilliseconds(),
            isStagingEnvironment = false,
        )

    // The .example domain can never be registered, so this address reaches nobody.
    private const val ACCOUNT = "rowan@harborstreetlibrary.example"
    private const val CALENDAR_ID = 1L
    private const val SYNC_AGE_MINUTES = 4L
    private const val SECONDS_PER_MINUTE = 60
}
