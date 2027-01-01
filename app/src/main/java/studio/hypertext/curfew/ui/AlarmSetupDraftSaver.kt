package studio.hypertext.curfew.ui

import androidx.compose.runtime.saveable.Saver
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import studio.hypertext.curfew.alarm.AlarmSetupDraft
import studio.hypertext.curfew.alarm.WeeklyTimes

internal val AlarmSetupDraftSaver =
    Saver<AlarmSetupDraft?, List<String>>(
        save = { draft ->
            draft?.let {
                listOf(
                    it.id,
                    it.wakeTime.toString(),
                    it.onceDate?.toString().orEmpty(),
                    it.weekdays.joinToString(",") { day -> day.isoDayNumber.toString() },
                    WeeklyTimes.encode(it.times.wakeTimes).joinToString(","),
                    WeeklyTimes.encode(it.times.bedtimes).joinToString(","),
                )
            }
        },
        restore = { values ->
            AlarmSetupDraft(
                values[0],
                LocalTime.parse(values[1]),
                values[2].takeIf(String::isNotBlank)?.let(LocalDate::parse),
                values[3]
                    .takeIf(String::isNotBlank)
                    ?.split(",")
                    ?.map { DayOfWeek(it.toInt()) }
                    ?.toSet() ?: emptySet(),
                WeeklyTimes(savedTimes(values[4]), savedTimes(values[5])),
            )
        },
    )

/** Reads one comma-separated list of day times from saved instance state. */
private fun savedTimes(value: String) = WeeklyTimes.decode(value.split(",").filter(String::isNotBlank).toSet())
