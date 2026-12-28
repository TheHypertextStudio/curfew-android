package studio.hypertext.curfew.persistence

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointExpiry
import studio.hypertext.curfew.checkpoint.ResponseStatus
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Room instrumented tests against an in-memory [CurfewDatabase] for alarm campaign, outbox and checkpoint persistence round trips.
 * Each instance builds its own database on the main thread and closes it after every test, so nothing persists between tests.
 */
@RunWith(AndroidJUnit4::class)
class CurfewDatabaseInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database =
        Room
            .inMemoryDatabaseBuilder(
                context,
                CurfewDatabase::class.java,
            ).allowMainThreadQueries()
            .build()

    @After
    fun close() = database.close()

    @Test
    fun campaignAndOutboxSurviveRepositoryRoundTrip() =
        runBlocking {
            val campaign =
                AlarmCampaignEntity(
                    campaignId = "campaign-1",
                    protocolJson = "{\"campaignId\":\"campaign-1\"}",
                    state = "ringing_attempt",
                    finalDeadlineAt = Instant.parse("2026-08-10T14:16:00Z").toEpochMilliseconds(),
                    persistedAtWall = Instant.parse("2026-08-10T14:00:00Z").toEpochMilliseconds(),
                    persistedAtElapsed = 100L,
                    bootId = "boot-a",
                    writerCounter = 4,
                )
            database.alarmCampaignDao().upsert(campaign)

            assertEquals(campaign, database.alarmCampaignDao().find("campaign-1"))

            val outbox =
                SyncOutboxEntity(
                    operationId = "operation-1",
                    namespace = "wake-campaigns",
                    encryptedPayload = byteArrayOf(1, 2, 3),
                    createdAt = 10L,
                    attemptCount = 0,
                )
            database.syncOutboxDao().enqueue(outbox)
            assertEquals(
                "operation-1",
                database
                    .syncOutboxDao()
                    .oldest(1)
                    .single()
                    .operationId,
            )
        }

    @Test
    fun cancellingFutureScheduleDoesNotDeleteRingingOrReleasedState() =
        runBlocking {
            val dao = database.alarmCampaignDao()
            val scheduled =
                AlarmCampaignEntity(
                    "future",
                    "{}",
                    "scheduled",
                    Long.MAX_VALUE,
                    0,
                    0,
                    "boot",
                    0,
                    "condition",
                )
            dao.upsert(scheduled)
            dao.upsert(scheduled.copy(campaignId = "active", state = "ringing"))
            dao.upsert(scheduled.copy(campaignId = "released", state = "satisfied"))

            dao.deleteScheduled("future")
            dao.deleteScheduled("active")
            dao.deleteScheduled("released")

            assertNull(dao.find("future"))
            assertNotNull(dao.find("active"))
            assertNotNull(dao.find("released"))
        }

    @Test
    fun observedCampaignReportsItsPersistedRelease() =
        runBlocking {
            val dao = database.alarmCampaignDao()
            val ringing =
                AlarmCampaignEntity(
                    "active",
                    "{}",
                    "ringing",
                    Long.MAX_VALUE,
                    0,
                    0,
                    "boot",
                    0,
                    "condition",
                )
            dao.upsert(ringing)
            assertEquals("ringing", dao.observe("active").first()?.state)

            dao.upsert(ringing.copy(state = "satisfied"))

            assertEquals("satisfied", dao.observe("active").first()?.state)
        }

    @Test
    fun checkpointDefinitionsAndResponsesSurviveSqliteRoundTrip() =
        runBlocking {
            var now = Instant.parse("2026-12-01T15:00:00Z")
            val dao = database.checkpointDao()
            val repo = CheckpointRepository(dao) { now }
            val def = CheckpointDefinition.default("chk-1", starterQuestionId = "q-1")
            repo.save(def)
            assertEquals(listOf(def), repo.definitions())

            val open1 = repo.open(def.id, def.name, now)
            now = now.plus(2.minutes)
            val open2 = repo.open(def.id, def.name, now)
            assertEquals(ResponseStatus.MISSED, repo.response(open1)?.status)

            now = now.plus(35.seconds)
            assertTrue(repo.resolve(open2, ResponseStatus.ANSWERED, def.questions, mapOf("q-1" to Answer.Rating(4))))
            val history = repo.allHistory()
            assertEquals(2, history.size)
            assertEquals(5, history.first().scaleMax["q-1"])
            assertEquals(def.name, history.first().response.checkpointName)

            now = now.plus(CheckpointExpiry.TIMEOUT)
            val open3 = repo.open(def.id, def.name, now)
            now = now.plus(CheckpointExpiry.TIMEOUT)
            assertFalse(repo.resolve(open3, ResponseStatus.ANSWERED, def.questions, mapOf("q-1" to Answer.Rating(1))))
            assertEquals(ResponseStatus.MISSED, repo.response(open3)?.status)

            repo.delete(def.id)
            assertNull(repo.definition(def.id))
            assertNotNull(dao.rawDefinition(def.id)?.deletedAt)
        }
}
