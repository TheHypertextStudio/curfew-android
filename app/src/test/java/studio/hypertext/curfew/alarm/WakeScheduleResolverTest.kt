package studio.hypertext.curfew.alarm

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Instant

class WakeScheduleResolverTest {
    private val resolver = WakeScheduleResolver()
    private val losAngeles = TimeZoneContext.System.get("America/Los_Angeles")

    @Test
    fun `DST gap resolves to the first valid instant`() {
        val resolved =
            resolver.resolve(
                date = LocalDate(2026, 3, 8),
                time = LocalTime(2, 30),
                zoneId = losAngeles,
            )

        assertEquals(Instant.parse("2026-03-08T10:00:00Z"), resolved)
        assertEquals(LocalTime(3, 0), resolved.toLocalDateTime(losAngeles).time)
    }

    @Test
    fun `DST overlap uses the first occurrence`() {
        val resolved =
            resolver.resolve(
                date = LocalDate(2026, 11, 1),
                time = LocalTime(1, 30),
                zoneId = losAngeles,
            )

        assertEquals(Instant.parse("2026-11-01T08:30:00Z"), resolved)
    }
}
