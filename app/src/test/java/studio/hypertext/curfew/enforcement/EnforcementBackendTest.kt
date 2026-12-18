package studio.hypertext.curfew.enforcement

import org.junit.Assert.assertEquals
import org.junit.Test

/** Covers every grant combination behind [EnforcementBackend.select]. */
class EnforcementBackendTest {
    @Test
    fun `accessibility wins whenever Android lets it run`() {
        for (usage in listOf(true, false)) {
            for (overlay in listOf(true, false)) {
                assertEquals(EnforcementBackend.ACCESSIBILITY, EnforcementBackend.select(true, usage, overlay))
            }
        }
    }

    @Test
    fun `usage access backend needs both grants`() {
        assertEquals(EnforcementBackend.USAGE_ACCESS, EnforcementBackend.select(false, true, true))
        assertEquals(EnforcementBackend.NONE, EnforcementBackend.select(false, true, false))
        assertEquals(EnforcementBackend.NONE, EnforcementBackend.select(false, false, true))
        assertEquals(EnforcementBackend.NONE, EnforcementBackend.select(false, false, false))
    }
}
