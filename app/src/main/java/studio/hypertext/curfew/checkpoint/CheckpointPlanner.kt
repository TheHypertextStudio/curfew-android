package studio.hypertext.curfew.checkpoint

import java.time.Instant
import java.time.ZoneId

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
    private val clock: () -> Instant = Instant::now,
) {
    fun reschedule(
        definition: CheckpointDefinition,
        zone: ZoneId,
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
        zone: ZoneId,
    ) {
        val now = clock()
        val floor = scheduledAt?.plusSeconds(1)
        val after = if (floor != null && floor.isAfter(now)) floor else now
        val next = scheduler.next(definition, after, zone)
        if (next == null) gateway.cancel(definition.id) else gateway.schedule(definition.id, next)
    }

    /**
     * [knownIds] lists checkpoints that may have an alarm left over from before, so a deleted
     * checkpoint stops firing even though it is no longer in [definitions].
     */
    fun rescheduleAll(
        definitions: List<CheckpointDefinition>,
        zone: ZoneId,
        knownIds: Set<String> = emptySet(),
    ) {
        definitions.forEach { reschedule(it, zone) }
        (knownIds - definitions.map { it.id }.toSet()).forEach(gateway::cancel)
    }
}
