package studio.hypertext.curfew.sync

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
import studio.hypertext.curfew.alarm.SharedDay
import studio.hypertext.curfew.protocols.AccountScheduleDayV1
import studio.hypertext.curfew.protocols.AccountScheduleDaysV1
import studio.hypertext.curfew.protocols.AccountScheduleModeV1
import studio.hypertext.curfew.protocols.AccountScheduleV1
import studio.hypertext.curfew.security.canonicalJsonElement

/**
 * Reads and writes the plaintext of one `account_settings` record. A record outside the shared
 * format is refused whole, because half a schedule could loosen another device.
 */
internal object SharedScheduleCodec {
    private const val SCHEMA_VERSION = 1L
    private const val MAX_HOURS_LIMIT_MINUTES = 1_440L
    private val TIME = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

    // Unknown keys are an error: the schema allows none.
    private val json = Json { explicitNulls = false }

    /** The canonical JSON to encrypt. */
    fun encode(schedule: AccountScheduleV1): String = canonicalJsonElement(json.encodeToJsonElement(schedule))

    /** The schedule in [text], or null when it is malformed or outside the shared format. */
    fun decode(text: String): AccountScheduleV1? =
        runCatching { json.decodeFromString<AccountScheduleV1>(text) }
            .getOrNull()
            ?.takeIf {
                it.schemaVersion == SCHEMA_VERSION &&
                    it.days
                        .byDay()
                        .values
                        .all(::fitsSharedFormat)
            }

    /** The times of each day of [schedule]. A day limited only by hours has no lock time to follow. */
    fun days(schedule: AccountScheduleV1): Map<DayOfWeek, SharedDay> =
        schedule.days.byDay().mapValues { (_, day) ->
            SharedDay(
                off = day.isDayOff || day.mode == AccountScheduleModeV1.Hours,
                lock = LocalTime.parse(day.lockTime),
                unlock = LocalTime.parse(day.unlockTime),
            )
        }

    /**
     * [days] as a schedule, keeping the mode, hours limit, and exception that [previous] had for
     * each day.
     *
     * @param previous The schedule being replaced, or null to write one from [days] alone.
     */
    fun schedule(
        days: Map<DayOfWeek, SharedDay>,
        previous: AccountScheduleV1?,
    ): AccountScheduleV1 {
        val kept = previous?.days?.byDay()

        fun write(day: DayOfWeek): AccountScheduleDayV1 {
            val shared = days.getValue(day)
            val old = kept?.getValue(day)
            // A day that only limits hours stays that way while the phone leaves it off.
            val hoursOnly = old?.mode == AccountScheduleModeV1.Hours
            if (hoursOnly && shared.off) return old
            return AccountScheduleDayV1(
                exception = old?.exception,
                hoursLimitMinutes = old?.hoursLimitMinutes,
                isDayOff = shared.off,
                lockTime = shared.lock.toString(),
                // A bedtime on a day limited by hours keeps the limit too.
                mode = if (hoursOnly) AccountScheduleModeV1.Combined else old?.mode ?: AccountScheduleModeV1.Time,
                unlockTime = shared.unlock.toString(),
            )
        }
        return AccountScheduleV1(
            days =
                AccountScheduleDaysV1(
                    friday = write(DayOfWeek.FRIDAY),
                    monday = write(DayOfWeek.MONDAY),
                    saturday = write(DayOfWeek.SATURDAY),
                    sunday = write(DayOfWeek.SUNDAY),
                    thursday = write(DayOfWeek.THURSDAY),
                    tuesday = write(DayOfWeek.TUESDAY),
                    wednesday = write(DayOfWeek.WEDNESDAY),
                ),
            schemaVersion = SCHEMA_VERSION,
        )
    }

    private fun AccountScheduleDaysV1.byDay(): Map<DayOfWeek, AccountScheduleDayV1> =
        mapOf(
            DayOfWeek.MONDAY to monday,
            DayOfWeek.TUESDAY to tuesday,
            DayOfWeek.WEDNESDAY to wednesday,
            DayOfWeek.THURSDAY to thursday,
            DayOfWeek.FRIDAY to friday,
            DayOfWeek.SATURDAY to saturday,
            DayOfWeek.SUNDAY to sunday,
        )

    private fun fitsSharedFormat(day: AccountScheduleDayV1): Boolean =
        TIME.matches(day.lockTime) &&
            TIME.matches(day.unlockTime) &&
            day.hoursLimitMinutes.let { it == null || it in 1..MAX_HOURS_LIMIT_MINUTES }
}
