package studio.hypertext.curfew.checkpoint
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * The OS alarm boundary used by [CheckpointPlanner] and the receiver. Implementations keep at most one pending alarm per checkpoint id, and a new schedule replaces the old one. [scheduleDeferred] marks the alarm as a retry so the receiver passes `alreadyDeferred` to the policy.
 */
interface CheckpointAlarmGateway {
    fun schedule(
        checkpointId: String,
        at: Instant,
    )

    fun scheduleDeferred(
        checkpointId: String,
        at: Instant,
    )

    fun cancel(checkpointId: String)
}

/** Keeps one pending alarm per enabled checkpoint, always at the next firing. */
class CheckpointPlanner(
    private val scheduler: CheckpointScheduler,
    private val gateway: CheckpointAlarmGateway,
    private val clock: () -> Instant = Clock.System::now,
) {
    fun reschedule(
        definition: CheckpointDefinition,
        zone: TimeZone,
    ) {
        val next = scheduler.next(definition, clock(), zone)
        if (next == null) gateway.cancel(definition.id) else gateway.schedule(definition.id, next)
    }

    /**
     * Advances past [scheduledAt] so an alarm delivered slightly early by the OS
     * never schedules the same firing minute twice.
     */
    fun rescheduleAfterFire(
        definition: CheckpointDefinition,
        scheduledAt: Instant?,
        zone: TimeZone,
    ) {
        val now = clock()
        val floor = scheduledAt?.plus(1.seconds)
        val after = if (floor != null && floor > now) floor else now
        val next = scheduler.next(definition, after, zone)
        if (next == null) gateway.cancel(definition.id) else gateway.schedule(definition.id, next)
    }

    /**
     * [knownIds] lists checkpoints that may have an alarm left over from before, so a deleted
     * checkpoint stops firing even though it is no longer in [definitions].
     */
    fun rescheduleAll(
        definitions: List<CheckpointDefinition>,
        zone: TimeZone,
        knownIds: Set<String> = emptySet(),
    ) {
        definitions.forEach { reschedule(it, zone) }
        (knownIds - definitions.map { it.id }.toSet()).forEach(gateway::cancel)
    }
}
