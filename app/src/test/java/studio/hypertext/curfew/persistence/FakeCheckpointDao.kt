package studio.hypertext.curfew.persistence

import studio.hypertext.curfew.checkpoint.ResponseStatus

/** An in-memory [CheckpointDao] that follows the same rules as the Room queries. */
internal class FakeCheckpointDao : CheckpointDao {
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

    override suspend fun definitionsWithTombstones(): List<CheckpointDefinitionEntity> =
        defs.values.sortedBy { it.createdAt }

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
