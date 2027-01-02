package studio.hypertext.curfew.enforcement

import org.junit.Assert.assertEquals
import org.junit.Test
import studio.hypertext.curfew.alarm.DeviceClock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class HeldAppsTest {
    @Test
    fun `a removed app stays blocked for a day unless it is added again`() {
        val held = HeldApps().after(setOf("video", "social"), emptySet(), clock(0.hours))

        assertEquals(setOf("video", "social"), held.at(clock(23.hours)))
        assertEquals(emptySet<String>(), held.at(clock(24.hours)))
        assertEquals(setOf("social"), held.after(emptySet(), setOf("video"), clock(1.hours)).at(clock(2.hours)))
    }

    @Test
    fun `stored holds keep their ends and skip damaged entries`() {
        val held = HeldApps().after(setOf("video"), emptySet(), clock(0.hours))

        assertEquals(held, HeldApps.decode(held.encode() + "damaged"))
    }

    private fun clock(after: Duration) = DeviceClock(Instant.parse("2026-10-19T13:00:00Z") + after, after.inWholeMilliseconds, "boot-1")
}
