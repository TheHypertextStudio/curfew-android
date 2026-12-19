package studio.hypertext.curfew.enforcement.judge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tests how long a model's readiness answer is trusted and that a permanent error sticks. */
class ModelReadinessTest {
    private var now = 1_000L
    private val readiness = ModelReadiness({ now }, ttlMs = 100)

    @Test
    fun `an answer holds until it goes stale`() {
        assertNull(readiness.cached())
        readiness.record(true)
        now += 99
        assertEquals(true, readiness.cached())
        now += 1
        assertNull(readiness.cached())
    }

    @Test
    fun `a disabled model stays off`() {
        readiness.disable()
        readiness.record(true)
        assertEquals(false, readiness.cached())
    }
}
