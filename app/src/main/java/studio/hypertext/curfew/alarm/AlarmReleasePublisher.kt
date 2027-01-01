package studio.hypertext.curfew.alarm

import studio.hypertext.curfew.protocols.Result
import kotlin.time.Instant

/** Publishes an alarm stopped on this phone to the account's other devices, when there is an account. */
internal interface AlarmReleasePublisher {
    /** Runs after the stop is stored. It never throws for a sync failure, because the alarm is already off. */
    suspend fun publish(
        campaignId: String,
        releasedAt: Instant,
        /** Owner recovery passes [Result.RemoteOverride], so no device records it as a check-in. */
        result: Result = Result.Satisfied,
    )
}
