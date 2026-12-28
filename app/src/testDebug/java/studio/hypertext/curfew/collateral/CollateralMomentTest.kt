package studio.hypertext.curfew.collateral

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.checkpoint.CheckpointScheduler
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.ui.SetupDestinations
import java.io.File

/** Checks the release capture list against the screens and content the debug app can draw. */
class CollateralMomentTest {
    private val zone = TimeZoneContext.System.get("America/Los_Angeles")

    private fun at(time: String) = LocalDateTime.parse(time).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)

    @Test
    fun `every captured screen can be drawn and every drawable screen is captured`() {
        val matrix = Json.parseToJsonElement(matrixFile().readText()).jsonObject
        val captured =
            matrix
                .getValue("targets")
                .jsonArray
                .single()
                .jsonObject
                .getValue("moments")
                .jsonArray
                .map {
                    it.jsonObject
                        .getValue("id")
                        .jsonPrimitive
                        .content
                }

        assertEquals(CollateralMoment.entries.map { it.id }.toSet(), captured.toSet())
        assertEquals(captured.size, captured.toSet().size)
    }

    @Test
    fun `an unknown screen fails instead of capturing another one`() {
        assertThrows(IllegalArgumentException::class.java) { CollateralMoment.of("tomorow-morning") }
        assertThrows(IllegalArgumentException::class.java) { CollateralMoment.of(null) }
    }

    @Test
    fun `setup screens open only pages that belong to setup`() {
        val pages = CollateralMoment.entries.filter { it.inSetup }.map { it.destination }

        assertTrue(pages.all { it in SetupDestinations })
    }

    @Test
    fun `the alarm is set for the next workday`() {
        val tuesday = CollateralStory.alarm(at("2026-01-06T09:41:00"), zone)
        val friday = CollateralStory.alarm(at("2026-01-09T09:41:00"), zone)

        assertEquals(LocalDate(2026, 1, 7), tuesday.occurrence?.localDate)
        assertEquals(LocalDate(2026, 1, 12), friday.occurrence?.localDate)
        assertEquals(at("2026-01-07T07:00:00"), tuesday.occurrence?.startsAt)
    }

    @Test
    fun `the afternoon checkpoint is next at the captured time`() {
        val now = at("2026-01-06T09:41:00")
        val next = CheckpointScheduler().next(CollateralStory.checkpoints.first(), now, zone)

        assertEquals(at("2026-01-06T15:00:00"), next)
    }

    @Test
    fun `history has prompts for every day through yesterday, with some left unanswered`() {
        val records = collateralRecords(LocalDate(2026, 1, 27), zone)
        val dates =
            records.map {
                it.response.firedAt
                    .toLocalDateTime(zone)
                    .date
            }

        assertEquals((1..26).map { LocalDate(2026, 1, it) }, dates.distinct())
        assertEquals(
            setOf(ResponseStatus.ANSWERED, ResponseStatus.SKIPPED, ResponseStatus.MISSED),
            records.map { it.response.status }.toSet(),
        )
        assertEquals(records.size, records.map { it.response.id }.toSet().size)
    }

    /** Gradle runs unit tests from the module, and an IDE may run them from the repository root. */
    private fun matrixFile(): File =
        listOf(File("../collateral/matrix.json"), File("collateral/matrix.json")).first { it.isFile }
}
