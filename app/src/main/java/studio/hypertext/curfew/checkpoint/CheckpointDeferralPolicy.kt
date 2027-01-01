package studio.hypertext.curfew.checkpoint
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * Conditions at the moment a checkpoint alarm fires, gathered by the receiver.
 *
 * [alreadyDeferred] is true when this firing is the retry of an earlier deferral, which makes the next block final.
 */
data class DeferralContext(
    val wakeAlarmActive: Boolean,
    val inPhoneCall: Boolean,
    val dndActive: Boolean,
    val alreadyDeferred: Boolean,
)

/**
 * What [CheckpointDeferralPolicy.decide] tells the receiver to do with a firing: show it, retry later, or record it as missed.
 */
sealed interface DeferralDecision {
    data object Deliver : DeferralDecision

    data class Defer(
        val delay: Duration,
    ) : DeferralDecision

    data object DropAsMissed : DeferralDecision
}

/**
 * Keeps a checkpoint from stacking on top of a wake alarm, interrupting a call,
 * or breaking Do Not Disturb. It defers once, then drops as missed if still blocked.
 */
object CheckpointDeferralPolicy {
    val DEFER_DELAY: Duration = 10.minutes

    fun decide(context: DeferralContext): DeferralDecision {
        val blocked = context.wakeAlarmActive || context.inPhoneCall || context.dndActive
        return when {
            !blocked -> DeferralDecision.Deliver
            !context.alreadyDeferred -> DeferralDecision.Defer(DEFER_DELAY)
            else -> DeferralDecision.DropAsMissed
        }
    }
}
