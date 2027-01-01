package studio.hypertext.curfew.sync
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

enum class Distribution { PLAIN, GMS }

data class SyncTransportPlan(
    val usesPushAcceleration: Boolean,
    val usesForegroundWebSocket: Boolean = true,
    val usesWorkManagerOutbox: Boolean = true,
    val maximumActivePollingInterval: Duration = 60.seconds,
) {
    companion object {
        fun forDistribution(distribution: Distribution): SyncTransportPlan =
            SyncTransportPlan(usesPushAcceleration = distribution == Distribution.GMS)
    }
}
