package studio.hypertext.curfew.persistence

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointExpiry
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Pins repository behavior (sync versions, tombstones, response lifecycle, history queries) against an in-memory fake DAO and a fixed clock.
 */
class CheckpointRepositoryTest {
    private var now = Instant.parse("2026-12-01T15:00:00Z")
    private val dao = FakeCheckpointDao()
    private val repo = CheckpointRepository(dao) { now }

    @Test
    fun savingIncrementsSyncVersionAndSoftDeletePreservesTombstone() =
        runBlocking {
            val def = CheckpointDefinition.default("c1", starterQuestionId = "q1")
            repo.save(def)
            assertEquals(1L, dao.rawDefinition("c1")?.syncVersion)

            now = now.plus(60.seconds)
            repo.save(def.copy(name = "Renamed"))
            assertEquals(2L, dao.rawDefinition("c1")?.syncVersion)
            assertEquals("Renamed", repo.definition("c1")?.name)

            now = now.plus(60.seconds)
            repo.delete("c1")
            assertNull(repo.definition("c1"))
            assertTrue(repo.definitions().isEmpty())
            val tombstone = dao.rawDefinition("c1")
            assertNotNull(tombstone?.deletedAt)
            assertEquals(false, tombstone?.enabled)
            assertEquals(3L, tombstone?.syncVersion)
        }

    @Test
    fun openingClosesEarlierOpenResponseForSameCheckpointEvenWithinTimeout() =
        runBlocking {
            val firstId = repo.open("c1", "Afternoon", now)
            now = now.plus(5.minutes)
            val secondId = repo.open("c1", "Afternoon", now)

            assertEquals(ResponseStatus.MISSED, repo.response(firstId)?.status)
            assertEquals(ResponseStatus.OPEN, repo.response(secondId)?.status)
        }

    @Test
    fun resolvingAnExpiredPromptMarksItMissedAndReturnsFalse() =
        runBlocking {
            val def = CheckpointDefinition.default("c1", starterQuestionId = "q1")
            val id = repo.open("c1", def.name, now)
            now = now.plus(CheckpointExpiry.TIMEOUT)

            val resolved = repo.resolve(id, ResponseStatus.ANSWERED, def.questions, mapOf("q1" to Answer.Rating(4)))
            assertFalse(resolved)
            assertEquals(ResponseStatus.MISSED, repo.response(id)?.status)
        }

    @Test
    fun resolvingIsAtomicAndIdempotent() =
        runBlocking {
            val def = CheckpointDefinition.default("c1", starterQuestionId = "q1")
            val id = repo.open("c1", def.name, now)
            now = now.plus(35.seconds)

            assertTrue(repo.resolve(id, ResponseStatus.ANSWERED, def.questions, mapOf("q1" to Answer.Rating(5))))
            assertFalse(repo.resolve(id, ResponseStatus.SKIPPED, def.questions, emptyMap()))
            assertEquals(ResponseStatus.ANSWERED, repo.response(id)?.status)
            assertEquals(Answer.Rating(5), repo.response(id)?.answers?.get("q1"))
        }

    @Test
    fun recordMissedAndAllHistoryCoverEveryRecordOutsideWindow() =
        runBlocking {
            val def = CheckpointDefinition.default("c1", starterQuestionId = "q1")
            val oldId = repo.open("c1", def.name, now)
            repo.resolve(oldId, ResponseStatus.ANSWERED, def.questions, mapOf("q1" to Answer.Rating(3)))

            now = now.plus(40.days)
            repo.recordMissed("c1", def.name, now)

            assertEquals(1, repo.history(now.minus(7.days)).size)
            assertEquals(2, repo.allHistory().size)
        }

    @Test
    fun historyBetweenAndEarliestResponseSupportMultiYearQueries() =
        runBlocking {
            val def = CheckpointDefinition.default("c1", starterQuestionId = "q1")
            assertNull(repo.earliestResponseInstant())

            val yearAgo = Instant.parse("2025-05-10T10:00:00Z")
            val thisMonth = Instant.parse("2026-12-01T15:00:00Z")
            now = yearAgo
            val oldId = repo.open("c1", def.name, yearAgo)
            repo.resolve(oldId, ResponseStatus.ANSWERED, def.questions, mapOf("q1" to Answer.Rating(4)))

            now = thisMonth
            val recentId = repo.open("c1", def.name, thisMonth)
            repo.resolve(recentId, ResponseStatus.ANSWERED, def.questions, mapOf("q1" to Answer.Rating(5)))

            assertEquals(yearAgo, repo.earliestResponseInstant())
            val may2025 =
                repo.historyBetween(
                    Instant.parse("2025-05-01T00:00:00Z"),
                    Instant.parse("2025-06-01T00:00:00Z"),
                )
            assertEquals(1, may2025.size)
            assertEquals(oldId, may2025.single().response.id)
        }
}
