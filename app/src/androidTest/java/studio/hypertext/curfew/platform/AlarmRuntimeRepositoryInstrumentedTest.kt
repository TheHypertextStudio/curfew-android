package studio.hypertext.curfew.platform

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.AlarmRecurrencePolicy
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.protocols.UnlockAuthority
import studio.hypertext.curfew.protocols.UnlockRecordV1
import studio.hypertext.curfew.protocols.UnlockSubject
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class AlarmRuntimeRepositoryInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repository = AlarmRuntimeRepository(context)
    private val id = Uuid.random().toString()
    private val now = Instant.parse("2026-10-20T14:00:00Z")
    private val ringing =
        AlarmCampaignEngine().advanceTo(
            AlarmCampaignState.Scheduled(id, now, AlarmRecurrencePolicy.default(), setOf("fixture")),
            now,
        )

    @After
    fun removeFixture() = runBlocking { CurfewDatabase.open(context).alarmCampaignDao().delete(id) }

    @Test
    fun aLatePollCannotReopenAReleasedOccurrence() =
        runBlocking {
            repository.save(ringing, callbackId = "fixture-condition")
            val released = AlarmCampaignEngine().satisfy(ringing, now.plus(1.seconds), "Verified wake")
            repository.save(released)
            repository.save(ringing)
            assertEquals(released, repository.load(id))
            assertEquals("fixture-condition", repository.callbackId(id))
        }

    @Test
    fun aLateApprovalCannotReplaceAnAlreadyRecordedOverride() =
        runBlocking {
            repository.save(ringing)
            val overridden =
                AlarmCampaignEngine().override(ringing, now.plus(1.seconds), "owner-recovery", now.plus(60.seconds))
            repository.save(overridden)
            repository.save(AlarmCampaignEngine().satisfy(ringing, now.plus(2.seconds), "Late approval"))
            assertEquals(overridden, repository.load(id))
        }

    @Test
    fun anOverrideIsKeptInHistoryOnlyWhenItEndsTheAlarm() =
        runBlocking {
            val engine = AlarmCampaignEngine()
            val first = Uuid.random().toString()
            val late = Uuid.random().toString()
            repository.save(ringing)
            listOf(first, late).forEach { overrideId ->
                val overridden = engine.override(ringing, now.plus(1.seconds), overrideId, now.plus(60.seconds))
                repository.saveOverride(overridden as AlarmCampaignState.Overridden, 1, unlock(overrideId))
            }
            val kept =
                CurfewDatabase
                    .open(context)
                    .unlockDao()
                    .all()
                    .map { it.unlockId }
            assertTrue(first in kept)
            assertFalse(late in kept)
        }

    private fun unlock(id: String) =
        UnlockRecordV1(
            authorizedBy = UnlockAuthority.FreshWebAal2,
            id = id,
            kind = UnlockSubject.Alarm,
            reason = "Fixture override",
            schemaVersion = 1,
            startsAt = now.toString(),
            targetDeviceIds = listOf(Uuid.random().toString()),
        )

    @Test
    fun aLateQuietSnapshotCannotMovePlaybackBackToThePreviousAttempt() =
        runBlocking {
            val engine = AlarmCampaignEngine()
            val quiet = engine.advanceTo(ringing, now.plus(120.seconds))
            val nextRing = engine.advanceTo(ringing, now.plus(180.seconds))
            repository.save(nextRing)
            repository.save(quiet)
            assertEquals(nextRing, repository.load(id))
        }
}
