package studio.hypertext.curfew.alarm
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

data class AlarmSetupDraft(
    val id: String,
    val wakeTime: LocalTime,
    val onceDate: LocalDate?,
    val weekdays: Set<DayOfWeek>,
    val times: WeeklyTimes = WeeklyTimes.NONE,
) {
    init {
        require(id.isNotBlank())
        require((onceDate != null && weekdays.isEmpty()) || (onceDate == null && weekdays.isNotEmpty()))
        require(times.coversOnly(weekdays))
    }

    fun toSchedule(callbackId: String?): SunriseSchedule =
        SunriseSchedule(
            id,
            wakeTime,
            onceDate,
            weekdays,
            enabled = true,
            callbackId = callbackId,
            times = times,
        )
}
