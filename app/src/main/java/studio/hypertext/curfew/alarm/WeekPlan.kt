package studio.hypertext.curfew.alarm
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime

/**
 * One morning that rings, and the bedtime that leads into it.
 *
 * @property wake When the alarm rings that morning.
 * @property bedtime When blocking starts the night before, or null to start none.
 */
data class Night(
    val wake: LocalTime,
    val bedtime: LocalTime? = null,
)

/**
 * The week as a person edits it: the mornings that are on, each with its own [Night]. A schedule
 * stores one usual wake time plus the days that differ, which this converts to and from.
 */
data class WeekPlan(
    val nights: Map<DayOfWeek, Night>,
) {
    init {
        require(nights.isNotEmpty()) { "an alarm rings on at least one day" }
    }

    /** The mornings that are on. */
    val days: Set<DayOfWeek> get() = nights.keys

    /** The wake time shared by the most mornings, breaking ties toward the start of the week. */
    val usualWake: LocalTime
        get() =
            DayOfWeek.entries
                .mapNotNull { nights[it]?.wake }
                .groupingBy { it }
                .eachCount()
                .maxBy { it.value }
                .key

    /** The per-day times a schedule keeps beside [usualWake]. */
    val times: WeeklyTimes
        get() =
            usualWake.let { usual ->
                WeeklyTimes(
                    wakeTimes = nights.filterValues { it.wake != usual }.mapValues { it.value.wake },
                    bedtimes = nights.mapNotNull { (day, night) -> night.bedtime?.let { day to it } }.toMap(),
                )
            }

    /** Sets [day] to [night], turning the day on if it was off. */
    fun with(
        day: DayOfWeek,
        night: Night,
    ): WeekPlan = WeekPlan(nights + (day to night))

    /** Turns [day] off. The last day that is on stays on. */
    fun without(day: DayOfWeek): WeekPlan = if (days == setOf(day)) this else WeekPlan(nights - day)

    /** Gives every weekday morning the times of [day]. Does nothing when [day] is off. */
    fun copyToWeekdays(day: DayOfWeek): WeekPlan {
        val night = nights[day] ?: return this
        val weekdays = DayOfWeek.entries.filter { it <= DayOfWeek.FRIDAY }
        return WeekPlan(nights + weekdays.associateWith { night })
    }

    /** Writes the plan for saved instance state. [decode] reads it back. */
    fun encode(): String =
        nights.entries.joinToString(";") { (day, night) -> "${day.name}=${night.wake}/${night.bedtime ?: ""}" }

    companion object {
        /** The wake time offered before a person chooses one. */
        val DEFAULT_WAKE: LocalTime = LocalTime(7, 0)

        /** The bedtime offered when a new alarm is set up. */
        val DEFAULT_BEDTIME: LocalTime = LocalTime(23, 0)

        /** The plan a new alarm starts from: every day, with a bedtime. */
        val NEW = WeekPlan(DayOfWeek.entries.associateWith { Night(DEFAULT_WAKE, DEFAULT_BEDTIME) })

        /** Builds the plan stored as [wakeTime], [days] and [times]. */
        fun of(
            wakeTime: LocalTime,
            days: Set<DayOfWeek>,
            times: WeeklyTimes,
        ): WeekPlan =
            WeekPlan(
                DayOfWeek.entries
                    .filter { it in days }
                    .associateWith { Night(times.wakeTimes[it] ?: wakeTime, times.bedtimes[it]) },
            )

        /** Restores a plan written by [encode]. */
        fun decode(text: String): WeekPlan =
            WeekPlan(
                text.split(";").associate { entry ->
                    val (day, value) = entry.split("=", limit = 2)
                    val (wake, bedtime) = value.split("/", limit = 2)
                    DayOfWeek.valueOf(day) to
                        Night(LocalTime.parse(wake), bedtime.takeIf { it.isNotEmpty() }?.let(LocalTime::parse))
                },
            )
    }
}
