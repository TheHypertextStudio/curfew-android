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
import java.time.Duration
import java.time.Instant

/**
 * Pins repository behavior (sync versions, tombstones, response lifecycle, history queries) against an in-memory fake DAO and a fixed clock.
 */
class CheckpointRepositoryTest {
    private class FakeCheckpointDao : CheckpointDao {
        val defs = linkedMapOf<String, CheckpointDefinitionEntity>()
        val questions = linkedMapOf<String, List<CheckpointQuestionEntity>>()
        val responses = linkedMapOf<String, CheckpointResponseEntity>()
        val answers = linkedMapOf<String, List<CheckpointAnswerEntity>>()

        override suspend fun upsertDefinition(definition: CheckpointDefinitionEntity) {
            defs[definition.checkpointId] = definition
        }

        override suspend fun upsertQuestions(questions: List<CheckpointQuestionEntity>) {
            val id = questions.firstOrNull()?.checkpointId ?: return
            this.questions[id] = questions
        }

        override suspend fun deleteQuestions(checkpointId: String) {
            questions.remove(checkpointId)
        }

        override suspend fun deleteDefinition(checkpointId: String) {
            defs.remove(checkpointId)
        }

        override suspend fun softDeleteDefinition(
            checkpointId: String,
            now: Long,
        ) {
            defs[checkpointId]?.let {
                defs[checkpointId] =
                    it.copy(deletedAt = now, enabled = false, updatedAt = now, syncVersion = it.syncVersion + 1)
            }
        }

        override suspend fun definitions(): List<CheckpointDefinitionEntity> =
            defs.values.filter { it.deletedAt == null }.sortedBy { it.createdAt }

        override suspend fun definition(checkpointId: String): CheckpointDefinitionEntity? =
            defs[checkpointId]?.takeIf { it.deletedAt == null }

        override suspend fun rawDefinition(checkpointId: String): CheckpointDefinitionEntity? = defs[checkpointId]

        override suspend fun questions(checkpointId: String): List<CheckpointQuestionEntity> =
            questions[checkpointId].orEmpty().sortedBy { it.position }

        override suspend fun upsertResponse(response: CheckpointResponseEntity) {
            responses[response.responseId] = response
        }

        override suspend fun upsertAnswers(answers: List<CheckpointAnswerEntity>) {
            val id = answers.firstOrNull()?.responseId ?: return
            this.answers[id] = answers
        }

        override suspend fun response(responseId: String): CheckpointResponseEntity? = responses[responseId]

        override suspend fun responsesSince(since: Long): List<CheckpointResponseEntity> =
            responses.values.filter { it.firedAt >= since }.sortedByDescending { it.firedAt }

        override suspend fun responsesBetween(
            startMillis: Long,
            endMillis: Long,
        ): List<CheckpointResponseEntity> =
            responses.values.filter { it.firedAt in startMillis until endMillis }.sortedByDescending { it.firedAt }

        override suspend fun earliestFiredAt(): Long? = responses.values.minOfOrNull { it.firedAt }

        override suspend fun allResponses(): List<CheckpointResponseEntity> =
            responses.values.sortedByDescending { it.firedAt }

        override suspend fun answersFor(responseIds: List<String>): List<CheckpointAnswerEntity> =
            responseIds.flatMap { answers[it].orEmpty() }.sortedWith(compareBy({ it.responseId }, { it.position }))

        override suspend fun closeOpenForCheckpoint(
            checkpointId: String,
            now: Long,
        ) {
            responses.replaceAll { _, r ->
                if (r.checkpointId == checkpointId && r.status == ResponseStatus.OPEN.name) {
                    r
                        .copy(
                            status = ResponseStatus.MISSED.name,
                            resolvedAt = now,
                            updatedAt = now,
                            syncVersion = r.syncVersion + 1,
                        )
                } else {
                    r
                }
            }
        }

        override suspend fun closeStale(
            firedBefore: Long,
            now: Long,
        ): Int {
            var closed = 0
            responses.replaceAll { _, r ->
                if (r.status == ResponseStatus.OPEN.name && r.firedAt <= firedBefore) {
                    closed++
                    r
                        .copy(
                            status = ResponseStatus.MISSED.name,
                            resolvedAt = now,
                            updatedAt = now,
                            syncVersion = r.syncVersion + 1,
                        )
                } else {
                    r
                }
            }
            return closed
        }

        override suspend fun deleteAllAnswers() {
            answers.clear()
        }

        override suspend fun deleteAllResponses() {
            responses.clear()
        }
    }

    private var now = Instant.parse("2026-12-01T15:00:00Z")
    private val dao = FakeCheckpointDao()
    private val repo = CheckpointRepository(dao) { now }

    @Test
    fun savingIncrementsSyncVersionAndSoftDeletePreservesTombstone() =
        runBlocking {
            val def = CheckpointDefinition.default("c1", starterQuestionId = "q1")
            repo.save(def)
            assertEquals(1L, dao.rawDefinition("c1")?.syncVersion)

            now = now.plusSeconds(60)
            repo.save(def.copy(name = "Renamed"))
            assertEquals(2L, dao.rawDefinition("c1")?.syncVersion)
            assertEquals("Renamed", repo.definition("c1")?.name)

            now = now.plusSeconds(60)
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
            now = now.plus(Duration.ofMinutes(5))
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
            now = now.plusSeconds(35)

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

            now = now.plus(Duration.ofDays(40))
            repo.recordMissed("c1", def.name, now)

            assertEquals(1, repo.history(now.minus(Duration.ofDays(7))).size)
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
