package studio.hypertext.curfew.platform

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.OwnerRecoveryAuthorization
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.callback.AndroidWakeConditionSetup
import studio.hypertext.curfew.callback.CallbackConfigurationRepository
import studio.hypertext.curfew.callback.LocalHttpsVerifier
import studio.hypertext.curfew.callback.callbackPollScheduler
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Checks that a terminal occurrence left by an interrupted recovery can finish and schedule
 * the following morning.
 */
class RecoveryCompletionResumeInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val runtime = AlarmRuntimeRepository(context)
    private val scheduler = SunriseScheduler(context)

    private fun shell(command: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use {
            ParcelFileDescriptor
                .AutoCloseInputStream(it)
                .readBytes()
        }
    }

    @Test
    fun terminalAlarmTransitionFinishesInterruptedRecoveryAndSchedulesTheNextMorning() =
        runBlocking {
            PerpetualAlarmService.ensureChannels(context)
            shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
            shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            CurfewPreferences(context).apply {
                acknowledgeLimitations()
                setTestSoundConfirmed(true)
            }
            LocalHttpsVerifier().use { verifier ->
                val setup = AndroidWakeConditionSetup(context)
                val definition = setup.save("Recovery continuation fixture", verifier.endpoint, null)
                verifier.definition = definition
                assertTrue(setup.verify(definition.callbackId))
                val start =
                    Clock.System
                        .now()
                        .plus(3.seconds)
                        .toLocalDateTime(TimeZone.UTC)
                val saved =
                    scheduler.save(
                        SunriseSchedule(
                            Uuid.random().toString(),
                            start.time,
                            null,
                            DayOfWeek.entries.toSet(),
                            true,
                            definition.callbackId,
                        ),
                        zone = TimeZone.UTC,
                    )
                val id = requireNotNull(saved.occurrence).campaignId
                var nextId: String? = null
                try {
                    val state = requireNotNull(runtime.load(id))
                    runtime.save(AlarmCampaignEngine().advanceTo(state, requireNotNull(saved.occurrence).startsAt))
                    recoverThroughOwnerHold(id)
                    // Only the atomic outcome survived. No completion callback or schedule cleanup ran.
                    context.sendBroadcast(AndroidAlarmClockGateway(context).transitionCommand(id))
                    nextId = awaitNextOccurrence(id)
                    assertTrue(
                        "A committed recovery must not leave the saved alarm pointing at its terminal occurrence",
                        nextId != null,
                    )
                    assertTrue(runtime.load(requireNotNull(nextId)) is AlarmCampaignState.Scheduled)
                    assertTrue(runtime.load(id) is AlarmCampaignState.Overridden)
                    assertTrue(
                        CurfewDatabase
                            .open(context)
                            .alarmRecoveryAuditDao()
                            .forCampaign(id)
                            .size == 1,
                    )
                } finally {
                    cleanUp(listOfNotNull(id, nextId), definition.callbackId)
                }
            }
        }

    private suspend fun recoverThroughOwnerHold(id: String) {
        var elapsed = 0L
        val authorization = OwnerRecoveryAuthorization { elapsed }
        authorization.beginHold(id, "The controlled check-in is unavailable and I need to leave for work.")
        elapsed = 3_000
        val request = requireNotNull(authorization.requestConfirmation())
        val approval = requireNotNull(authorization.finishConfirmation(request.requestId, true))
        assertTrue(AlarmOwnerRecoveryRepository(context).recover(approval))
    }

    private suspend fun awaitNextOccurrence(id: String): String? {
        var nextId: String? = null
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            val restored = scheduler.state.first()
            nextId = restored?.occurrence?.campaignId?.takeUnless { it == id }
            if (nextId != null) break
            Thread.sleep(100)
        } while (SystemClock.elapsedRealtime() < deadline)
        return nextId
    }

    private suspend fun cleanUp(
        fixtureIds: List<String>,
        callbackId: String,
    ) {
        scheduler.state.first()?.let { scheduler.save(it.schedule.copy(enabled = false)) }
        for (fixtureId in fixtureIds) {
            AndroidAlarmClockGateway(context).cancel(fixtureId)
            context.callbackPollScheduler().cancel(fixtureId)
            CurfewDatabase.open(context).alarmCampaignDao().delete(fixtureId)
            CurfewDatabase.open(context).alarmRecoveryAuditDao().deleteForCampaign(fixtureId)
        }
        CallbackConfigurationRepository(context).delete(callbackId)
    }
}
