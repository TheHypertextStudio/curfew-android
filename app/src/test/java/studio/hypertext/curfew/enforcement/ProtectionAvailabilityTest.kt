package studio.hypertext.curfew.enforcement

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests that every way Android can refuse the service maps to a named, visible reason. */
class ProtectionAvailabilityTest {
    private fun resolve(
        enabled: Boolean = false,
        ap: Boolean? = false,
        restriction: Boolean = false,
        asked: Boolean = false,
        fallback: Boolean = false,
    ) = ProtectionAvailability.resolve(enabled, ap, restriction, asked, fallback)

    @Test
    fun `an enabled service is ready even if Advanced Protection reports on`() {
        assertEquals(ProtectionAvailability.READY, resolve(enabled = true, ap = true))
    }

    @Test
    fun `Advanced Protection blocks the service`() {
        assertEquals(ProtectionAvailability.BLOCKED_BY_ADVANCED_PROTECTION, resolve(ap = true))
    }

    @Test
    fun `the restriction backstop names Advanced Protection when the API is unavailable`() {
        assertEquals(ProtectionAvailability.BLOCKED_BY_ADVANCED_PROTECTION, resolve(ap = null, restriction = true))
    }

    @Test
    fun `a refusal after the owner turned the service on is never silent`() {
        assertEquals(ProtectionAvailability.REFUSED_BY_ANDROID, resolve(asked = true))
        assertEquals(ProtectionAvailability.REFUSED_BY_ANDROID, resolve(ap = false, restriction = true))
    }

    @Test
    fun `a fresh install only needs access`() {
        assertEquals(ProtectionAvailability.NEEDS_ACCESS, resolve(ap = null))
    }

    @Test
    fun `the Usage access fallback makes Advanced Protection phones ready in slower mode`() {
        assertEquals(ProtectionAvailability.READY_SLOWER, resolve(ap = true, fallback = true))
        assertEquals(ProtectionAvailability.READY_SLOWER, resolve(asked = true, fallback = true))
    }

    @Test
    fun `the accessibility service still wins over the fallback`() {
        assertEquals(ProtectionAvailability.READY, resolve(enabled = true, fallback = true))
    }

    @Test
    fun `only the ready states can block`() {
        val blocking = ProtectionAvailability.entries.filter { it.canBlock }
        assertEquals(listOf(ProtectionAvailability.READY, ProtectionAvailability.READY_SLOWER), blocking)
    }
}
