package studio.hypertext.curfew.platform

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.callback.AndroidWakeConditionSetup
import studio.hypertext.curfew.callback.CallbackConfigurationRepository
import studio.hypertext.curfew.callback.CallbackPollWorker
import studio.hypertext.curfew.callback.LocalHttpsVerifier
import studio.hypertext.curfew.callback.callbackPollScheduler
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferences
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Runs opt-in emulator fixtures for offline ring/quiet cadence and for observing delivery
 * after process loss. A skipped default CI run does not establish cadence or process-loss acceptance.
 */
class PersistentCadenceJourneyInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val runtime = AlarmRuntimeRepository(context)
    private val scheduler = SunriseScheduler(context)
    private val marker get() = context.cacheDir.resolve("cadence-fixture.json")
    private val timeline get() = context.cacheDir.resolve("cadence-timeline.jsonl")

    private fun requireOptIn() =
        assumeTrue(
            "Run through the controlled emulator acceptance script",
            InstrumentationRegistry.getArguments().getString("persistentCadenceAcceptance") == "true",
        )

    private fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor
                .AutoCloseInputStream(it)
                .readBytes()
                .toString(Charsets.UTF_8)
        }

    private fun audioActive() =
        context
            .getSystemService(AudioManager::class.java)
            .activePlaybackConfigurations
            .any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    private fun offline() = shell("dumpsys connectivity").contains("Active default network: none")

    private suspend fun await(
        description: String,
        timeoutMillis: Long,
        predicate: suspend () -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (predicate()) return
            Thread.sleep(200)
        }
        error("Timed out waiting for $description")
    }

    private fun record(
        phase: String,
        state: AlarmCampaignState,
    ) {
        val entry =
            JSONObject()
                .put("phase", phase)
                .put("observedAt", Clock.System.now().toString())
                .put("elapsedMillis", SystemClock.elapsedRealtime())
                .put("campaignId", state.campaignId)
                .put("alarmAudioActive", audioActive())
                .put("offline", offline())
        when (state) {
            is AlarmCampaignState.Ringing -> {
                entry
                    .put("attempt", state.attempt)
                    .put("ringStartedAt", state.ringStartedAt.toString())
                    .put("ringEndsAt", state.ringEndsAt.toString())
            }

            is AlarmCampaignState.Quiet -> {
                entry
                    .put("completedAttempt", state.completedAttempt)
                    .put("nextAttemptAt", state.nextAttemptAt.toString())
            }

            else -> {
                Unit
            }
        }
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            context.cacheDir
                .resolve("cadence-$phase.png")
                .outputStream()
                .use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        timeline.appendText("$entry\n")
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", "\nCadence evidence: $entry\n") })
    }

    @Test(timeout = 240_000)
    fun scheduledAlarmKeepsDefaultCadenceOffline(): Unit =
        runBlocking {
            requireOptIn()
            assertTrue("The driver must disconnect the emulator", offline())
            assertTrue("The fixture must not replace a pending alarm", runtime.pending().isEmpty())
            val previous = scheduler.state.first()
            assertTrue(
                "The fixture must not replace a saved upcoming alarm",
                previous?.occurrence == null || !previous.schedule.enabled,
            )
            PerpetualAlarmService.ensureChannels(context)
            shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
            shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            val preferences = CurfewPreferences(context)
            preferences.acknowledgeLimitations()
            preferences.setTestSoundConfirmed(true)
            timeline.writeText("")
            val setup = AndroidWakeConditionSetup(context)
            var campaignId: String? = null
            var callbackId: String? = null
            try {
                val definition =
                    LocalHttpsVerifier().use { verifier ->
                        setup.save("Morning check-in", verifier.endpoint, null).also {
                            callbackId = it.callbackId
                            verifier.definition = it
                            assertTrue(setup.verify(it.callbackId))
                        }
                    }
                // The validated peer is now closed. It cannot supply any new approval.
                val (scheduleId, id) = scheduleCadenceAlarm(definition.callbackId)
                campaignId = id
                marker
                    .writeText(
                        JSONObject()
                            .put("scheduleId", scheduleId)
                            .put("campaignId", id)
                            .put("callbackId", definition.callbackId)
                            .toString(),
                    )
                val first = awaitFirstRing(id)
                assertUnavailableVerificationKeepsRinging(id)
                val quiet = awaitQuietAfter(id, first)
                assertQuietHoldsThenSecondRing(id, first, quiet)
            } finally {
                cleanup(campaignId, callbackId)
            }
        }

    @Test fun prepareProcessLossFixture(): Unit =
        runBlocking {
            requireOptIn()
            assertTrue("The fixture must not replace a pending alarm", runtime.pending().isEmpty())
            val previous = scheduler.state.first()
            assertTrue(
                "The fixture must not replace a saved upcoming alarm",
                previous?.occurrence == null || !previous.schedule.enabled,
            )
            PerpetualAlarmService.ensureChannels(context)
            shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
            shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            CurfewPreferences(context).apply {
                acknowledgeLimitations()
                setTestSoundConfirmed(true)
            }
            val setup = AndroidWakeConditionSetup(context)
            var callbackId: String? = null
            var campaignId: String? = null
            try {
                val definition =
                    LocalHttpsVerifier().use { verifier ->
                        setup.save("Morning check-in", verifier.endpoint, null).also {
                            callbackId = it.callbackId
                            verifier.definition = it
                            assertTrue(setup.verify(it.callbackId))
                        }
                    }
                val delaySeconds =
                    InstrumentationRegistry.getArguments().getString("fixtureDelaySeconds")?.toLong() ?: 10L
                require(delaySeconds in 10L..7_200L)
                val zone = TimeZoneContext.System.currentTimeZone()
                val start =
                    Clock.System
                        .now()
                        .plus(delaySeconds.seconds)
                        .toLocalDateTime(zone)
                val scheduleId = "cadence-process-loss-${Uuid.random()}"
                val schedule =
                    SunriseSchedule(scheduleId, start.time, start.date, emptySet(), true, definition.callbackId)
                val saved = scheduler.save(schedule, zone = zone)
                campaignId = requireNotNull(saved.occurrence).campaignId
                marker.writeText(
                    JSONObject()
                        .put("scheduleId", scheduleId)
                        .put("campaignId", campaignId)
                        .put("callbackId", definition.callbackId)
                        .put("startsAt", start.toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE).toString())
                        .toString(),
                )
                // Keeping instrumentation alive would hide Android's normal process lifecycle.
            } catch (failure: Throwable) {
                cleanup(campaignId, callbackId)
                throw failure
            }
        }

    @Test fun assertExactAlarmRevokedFixture(): Unit =
        runBlocking {
            requireOptIn()
            val fixture = JSONObject(marker.readText())
            require(fixture.getString("scheduleId").startsWith("cadence-process-loss-"))
            assertFalse(
                "Android must report revoked exact-alarm access",
                AndroidAlarmClockGateway(context).canScheduleExactAlarms(),
            )
            assertFalse(
                "Readiness must report the missing access",
                AndroidAlarmReadiness(context).evaluate(CurfewPreferences(context).state.first()).canArm,
            )
            val saved = requireNotNull(scheduler.state.first())
            assertEquals(fixture.getString("scheduleId"), saved.schedule.id)
            assertTrue("Revocation must preserve the owner's enabled schedule", saved.schedule.enabled)
            assertEquals(fixture.getString("campaignId"), saved.occurrence?.campaignId)
            assertTrue(
                "Revocation cannot release or advance the saved occurrence",
                runtime.load(fixture.getString("campaignId")) is AlarmCampaignState.Scheduled,
            )
        }

    @Test fun cleanupInterruptedFixture(): Unit =
        runBlocking {
            requireOptIn()
            if (!marker.exists()) return@runBlocking
            val fixture = JSONObject(marker.readText())
            require(fixture.getString("scheduleId").startsWith("cadence-"))
            cleanup(fixture.getString("campaignId"), fixture.getString("callbackId"))
        }

    private suspend fun scheduleCadenceAlarm(callbackId: String): Pair<String, String> {
        val start =
            Clock.System
                .now()
                .plus(4.seconds)
                .toLocalDateTime(TimeZone.UTC)
        val scheduleId = "cadence-${Uuid.random()}"
        val saved =
            scheduler
                .save(
                    SunriseSchedule(
                        scheduleId,
                        start.time,
                        start.date,
                        emptySet(),
                        true,
                        callbackId,
                    ),
                    zone = TimeZone.UTC,
                )
        return scheduleId to requireNotNull(saved.occurrence).campaignId
    }

    private suspend fun awaitFirstRing(id: String): AlarmCampaignState.Ringing {
        await("first alarm-clock delivery and audio", 20_000) {
            runtime.load(id) is AlarmCampaignState.Ringing && audioActive()
        }
        val first = runtime.load(id) as AlarmCampaignState.Ringing
        assertEquals(1, first.attempt)
        assertEquals(2.minutes, first.policy.ringDuration)
        assertEquals(1.minutes, first.policy.quietDuration)
        record("first-ring", first)
        return first
    }

    private suspend fun assertUnavailableVerificationKeepsRinging(id: String) {
        TestListenableWorkerBuilder<CallbackPollWorker>(context)
            .setInputData(Data.Builder().putString(CallbackPollWorker.KEY_CAMPAIGN_ID, id).build())
            .build()
            .doWork()
        assertTrue(
            "Unavailable verification must leave ringing active",
            runtime.load(id) is AlarmCampaignState.Ringing,
        )
        assertTrue(audioActive())
    }

    private suspend fun awaitQuietAfter(
        id: String,
        first: AlarmCampaignState.Ringing,
    ): AlarmCampaignState.Quiet {
        await("real two-minute boundary and quiet audio", 140_000) {
            runtime.load(id) is AlarmCampaignState.Quiet && !audioActive()
        }
        val quiet = runtime.load(id) as AlarmCampaignState.Quiet
        assertEquals(1, quiet.completedAttempt)
        assertEquals(first.ringEndsAt.plus(60.seconds), quiet.nextAttemptAt)
        assertFalse("The ring must not end early", Clock.System.now() < first.ringEndsAt)
        record("quiet", quiet)
        return quiet
    }

    private suspend fun assertQuietHoldsThenSecondRing(
        id: String,
        first: AlarmCampaignState.Ringing,
        quiet: AlarmCampaignState.Quiet,
    ) {
        Thread.sleep(5_000)
        assertTrue("Quiet is still an active occurrence", runtime.load(id) is AlarmCampaignState.Quiet)
        assertFalse(audioActive())
        await("second alarm-clock delivery and audio", 75_000) {
            (runtime.load(id) as? AlarmCampaignState.Ringing)?.attempt == 2 && audioActive()
        }
        val second = runtime.load(id) as AlarmCampaignState.Ringing
        assertEquals(first.campaignId, second.campaignId)
        assertEquals(quiet.nextAttemptAt, second.ringStartedAt)
        assertTrue("The phone must remain offline across the cadence", offline())
        record("second-ring", second)
    }

    private suspend fun cleanup(
        campaignId: String?,
        callbackId: String?,
    ) {
        campaignId?.let { id ->
            val state = runtime.load(id)
            if (state is AlarmCampaignState.Scheduled && Clock.System.now() < state.startsAt) {
                scheduler.state
                    .first()
                    ?.takeIf { it.occurrence?.campaignId == id }
                    ?.let { scheduler.save(it.schedule.copy(enabled = false)) }
            } else if (state is AlarmCampaignState.Ringing || state is AlarmCampaignState.Quiet ||
                state is AlarmCampaignState.Scheduled
            ) {
                val earliest =
                    when (state) {
                        is AlarmCampaignState.Ringing -> state.ringStartedAt
                        is AlarmCampaignState.Quiet -> state.nextAttemptAt.minus(state.policy.quietDuration)
                        is AlarmCampaignState.Scheduled -> state.startsAt
                        else -> error("Expected a pending fixture")
                    }
                // Clock-change acceptance must still remove its controlled occurrence after a rewind.
                val cleanupAt = maxOf(Clock.System.now(), earliest)
                runtime
                    .save(
                        AlarmCampaignEngine()
                            .override(
                                requireNotNull(state),
                                cleanupAt,
                                "cadence-test-cleanup",
                                cleanupAt.plus(60.seconds),
                            ),
                    )
            }
            scheduler.consume(id)
            scheduler.state
                .first()
                ?.takeIf { it.schedule.id.startsWith("cadence-") }
                ?.let { scheduler.save(it.schedule.copy(enabled = false)) }
            AndroidAlarmClockGateway(context).cancel(id)
            context.callbackPollScheduler().cancel(id)
            context.stopService(Intent(context, PerpetualAlarmService::class.java))
            CurfewDatabase.open(context).alarmCampaignDao().delete(id)
        }
        callbackId?.let { CallbackConfigurationRepository(context).delete(it) }
    }
}
