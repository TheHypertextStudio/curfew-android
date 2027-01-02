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

    /** The week this draft rings on, or null when it rings on one date. */
    val plan: WeekPlan?
        get() = if (onceDate == null) WeekPlan.of(wakeTime, weekdays, times) else null

    /** This draft ringing on the mornings of [plan]. */
    fun with(plan: WeekPlan): AlarmSetupDraft = copy(wakeTime = plan.usualWake, onceDate = null, weekdays = plan.days, times = plan.times)
}
