package studio.hypertext.curfew.nearby

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Offers this phone's morning unlock to devices on the same network and reports what they offer.
 * It only carries sealed records. The caller decides whether a record counts.
 */
internal class NearbyUnlockLink(
    private val carrier: NearbyUnlockCarrier,
    private val accountRootKey: ByteArray,
    private val interval: ClosedRange<Duration> = 2.seconds..4.seconds,
    private val retryAfter: Duration = 30.seconds,
) {
    /**
     * Sends [record], or empty packets when it is null, and passes each record heard to [onRecord].
     * Runs until it is cancelled.
     */
    suspend fun run(
        record: String?,
        onRecord: suspend (String) -> Unit,
    ) {
        val heard = Channel<String>(HEARD_CAPACITY, BufferOverflow.DROP_OLDEST)
        carrier.use {
            carrier.open { packet ->
                NearbyUnlockPacket
                    .open(packet, accountRootKey)
                    ?.takeIf(String::isNotEmpty)
                    ?.let(heard::trySend)
            }
            coroutineScope {
                launch {
                    while (true) {
                        NearbyUnlockPacket.seal(record, accountRootKey)?.let(carrier::send)
                        // An uneven rhythm hides where one packet stream took over from another.
                        delay(interval.start + (interval.endInclusive - interval.start) * Random.nextDouble())
                    }
                }
                val tried = mutableMapOf<String, TimeMark>()
                for (candidate in heard) {
                    // Devices repeat a record for hours, and checking one can ask the account service.
                    tried.values.removeAll { it.hasPassedNow() }
                    if (candidate in tried) continue
                    onRecord(candidate)
                    tried[candidate] = TimeSource.Monotonic.markNow() + retryAfter
                }
            }
        }
    }

    private companion object {
        const val HEARD_CAPACITY = 8
    }
}
