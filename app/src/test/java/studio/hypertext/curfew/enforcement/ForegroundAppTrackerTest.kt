package studio.hypertext.curfew.enforcement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests foreground detection from usage events with a fake [ResumedEventSource], and that the
 * Usage access backend reaches the same allow-list decisions as the accessibility backend.
 */
class ForegroundAppTrackerTest {
    /** Fake usage log that records every queried window. */
    private class FakeSource : ResumedEventSource {
        val events = mutableListOf<ResumedEvent>()
        val queries = mutableListOf<LongRange>()

        override fun resumedBetween(
            startMs: Long,
            endMs: Long,
        ): List<ResumedEvent> {
            queries += startMs until endMs
            return events.filter { it.timestampMs in startMs until endMs }
        }
    }

    private val source = FakeSource()
    private val tracker = ForegroundAppTracker(source, initialLookbackMs = 60_000L)

    @Test
    fun `no events means no known foreground app`() {
        assertNull(tracker.poll(100_000L))
    }

    @Test
    fun `first poll finds an app opened before polling began`() {
        source.events += ResumedEvent("com.google.android.youtube", 70_000L)
        assertEquals("com.google.android.youtube", tracker.poll(100_000L))
        assertEquals(40_000L, source.queries.single().first)
    }

    @Test
    fun `newest resumed event wins regardless of order`() {
        source.events += ResumedEvent("com.android.chrome", 99_000L)
        source.events += ResumedEvent("com.google.android.youtube", 98_000L)
        assertEquals("com.android.chrome", tracker.poll(100_000L))
    }

    @Test
    fun `later polls query only recent events with a short overlap`() {
        tracker.poll(100_000L)
        source.events += ResumedEvent("com.google.android.youtube", 100_300L)
        assertEquals("com.google.android.youtube", tracker.poll(100_500L))
        assertTrue(source.queries.last().first >= 100_000L - 2_000L)
    }

    @Test
    fun `the foreground app persists across quiet polls`() {
        source.events += ResumedEvent("com.google.android.youtube", 99_000L)
        tracker.poll(100_000L)
        assertEquals("com.google.android.youtube", tracker.poll(100_500L))
        assertEquals("com.google.android.youtube", tracker.poll(101_000L))
    }

    @Test
    fun `an older overlapping event does not replace a newer answer`() {
        source.events += ResumedEvent("com.google.android.youtube", 99_000L)
        tracker.poll(100_000L)
        source.events += ResumedEvent("studio.hypertext.curfew", 100_200L)
        assertEquals("studio.hypertext.curfew", tracker.poll(100_500L))
        assertEquals("studio.hypertext.curfew", tracker.poll(101_000L))
    }

    @Test
    fun `reset forgets the last app`() {
        source.events += ResumedEvent("com.google.android.youtube", 99_000L)
        tracker.poll(100_000L)
        source.events.clear()
        tracker.reset()
        assertNull(tracker.poll(200_000L))
    }

    @Test
    fun `tracked foreground apps go through the shared allow-list engine`() {
        val start = 1_000_000L
        val block =
            EnforcementSession(
                sessionId = "work-1",
                purpose = EnforcementPurpose.PROTECTED_WORK,
                startEpochMs = start,
                elapsedRealtimeStartMs = 0L,
                durationMinutes = 60,
                wallClockExpiryEpochMs = start + 60 * 60_000L,
                chosenAppPackages = emptySet(),
                consentRevision = 1,
                state = EnforcementSessionState.ACTIVE,
                allowedAppPackages = setOf("com.slack"),
            )
        val safety =
            SafetyContext(
                curfewPackage = "studio.hypertext.curfew",
                defaultDialerPackage = "com.google.android.dialer",
                mapsPackages = setOf("com.google.android.apps.maps"),
            )
        val engine = EnforcementEngine()
        val intercepted = mutableListOf<String>()
        val fallback = ForegroundAppTracker(source, initialLookbackMs = 60_000L)
        val packages =
            listOf(
                "com.google.android.youtube",
                "com.google.android.dialer",
                "com.google.android.apps.maps",
                "com.android.settings",
                "com.slack",
                "com.android.chrome",
            )
        packages.forEachIndexed { i, pkg ->
            val at = start + 10_000L * (i + 1)
            source.events += ResumedEvent(pkg, at - 100L)
            val foreground = fallback.poll(at) ?: return@forEachIndexed
            engine.processEvent(foreground, block, safety, at, at - start) { intercepted += foreground }
        }
        assertEquals(listOf("com.google.android.youtube", "com.android.chrome"), intercepted)
    }
}
