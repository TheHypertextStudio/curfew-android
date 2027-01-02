package studio.hypertext.curfew.sync

import studio.hypertext.curfew.alarm.WeekPlan
import kotlin.time.Instant

/**
 * [SharedWeekStore] over the phone's saved alarm. Only a repeating alarm that is on is shared, so
 * turning the alarm off or setting it for one night never changes another device.
 */
internal class AlarmSharedWeekStore(
    private val readWeek: suspend () -> WeekPlan?,
    private val adoptWeek: suspend (WeekPlan) -> Unit,
    private val readAgreed: suspend () -> String?,
    private val writeAgreed: suspend (String) -> Unit,
) : SharedWeekStore {
    override suspend fun localPlan(): WeekPlan? = readWeek()

    override suspend fun adopt(plan: WeekPlan) = adoptWeek(plan)

    override suspend fun agreed(): AgreedWeek? =
        readAgreed()?.let { text ->
            runCatching {
                val (updatedAt, plan) = text.split(SEPARATOR, limit = 2)
                AgreedWeek(WeekPlan.decode(plan), Instant.parse(updatedAt))
            }.getOrNull()
        }

    override suspend fun remember(week: AgreedWeek) = writeAgreed("${week.updatedAt}$SEPARATOR${week.plan.encode()}")

    private companion object {
        const val SEPARATOR = "|"
    }
}
