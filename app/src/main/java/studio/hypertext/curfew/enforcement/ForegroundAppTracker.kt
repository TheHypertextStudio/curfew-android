package studio.hypertext.curfew.enforcement

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/** One `ACTIVITY_RESUMED` usage event: [packageName] came to the front at [timestampMs]. */
data class ResumedEvent(
    val packageName: String,
    val timestampMs: Long,
)

/**
 * Reads activity-resumed usage events. The Android implementation needs Usage access; tests
 * pass a fake list.
 */
fun interface ResumedEventSource {
    /** Returns resumed events with timestamps in [startMs, endMs), in any order. */
    fun resumedBetween(
        startMs: Long,
        endMs: Long,
    ): List<ResumedEvent>
}

/**
 * Tracks the foreground package from usage events for [UsageAccessEnforcementService]. Each
 * [poll] reads only events since the previous poll, so a 500 ms cadence costs one small query.
 * The first poll looks back [initialLookbackMs] so an app already open when a block starts is
 * still found. Owned by one service instance; not thread-safe.
 */
class ForegroundAppTracker(
    private val source: ResumedEventSource,
    private val initialLookbackMs: Long = DEFAULT_INITIAL_LOOKBACK_MS,
) {
    private var queriedUntilMs: Long? = null
    private var latest: ResumedEvent? = null

    /** Returns the package most recently resumed at or before [nowMs], or null if none is known. */
    fun poll(nowMs: Long): String? {
        // Usage events can land a little after their timestamp, so each query overlaps the
        // previous one; an event seen twice only re-confirms the same answer.
        val start = queriedUntilMs?.let { it - OVERLAP_MS } ?: (nowMs - initialLookbackMs)
        val newest = source.resumedBetween(start, nowMs + 1).maxByOrNull { it.timestampMs }
        if (newest != null && newest.timestampMs >= (latest?.timestampMs ?: Long.MIN_VALUE)) latest = newest
        queriedUntilMs = nowMs
        return latest?.packageName
    }

    /** Forgets what was seen, for example when a session ends and polling pauses. */
    fun reset() {
        queriedUntilMs = null
        latest = null
    }

    private companion object {
        const val DEFAULT_INITIAL_LOOKBACK_MS = 6 * 60 * 60_000L
        const val OVERLAP_MS = 2_000L
    }
}

/** [ResumedEventSource] over [UsageStatsManager.queryEvents]; returns nothing without Usage access. */
class UsageStatsResumedEventSource(
    context: Context,
) : ResumedEventSource {
    private val usage = context.getSystemService(UsageStatsManager::class.java)

    override fun resumedBetween(
        startMs: Long,
        endMs: Long,
    ): List<ResumedEvent> {
        val events = runCatching { usage?.queryEvents(startMs, endMs) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<ResumedEvent>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                out += ResumedEvent(event.packageName, event.timeStamp)
            }
        }
        return out
    }
}
