package studio.hypertext.curfew.sync

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import studio.hypertext.curfew.persistence.SyncOutboxEntity

/**
 * Keeps this device's records reaching the server in writer-counter order.
 *
 * The server rejects a counter that is not higher than the last one it accepted. A record that was
 * numbered first but sent second would therefore be refused forever.
 */
internal object RecordWriterOrder {
    /** After this many refusals the outbox stops counting a record as pending. */
    const val MAX_ATTEMPTS = 10
    private const val OUTBOX_SCAN_LIMIT = 100
    private val mutex = Mutex()

    /** Numbers a record and puts it in the outbox as one step, so no later number can overtake it. */
    suspend fun <T> numberAndEnqueue(block: suspend () -> T): T = mutex.withLock { block() }

    /** Reserves a counter for a direct upload, or returns null while the outbox holds an older record. */
    suspend fun reserveWhenDrained(
        oldestOutbox: suspend (Int) -> List<SyncOutboxEntity>,
        nextCounter: suspend () -> Long,
    ): Long? =
        mutex.withLock {
            val waiting = oldestOutbox(OUTBOX_SCAN_LIMIT).any { it.attemptCount < MAX_ATTEMPTS }
            if (waiting) null else nextCounter()
        }
}
