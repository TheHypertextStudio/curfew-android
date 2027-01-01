package studio.hypertext.curfew.callback

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.checkin.PlaceApprovalResult
import studio.hypertext.curfew.checkin.PlaceCheckInRepository
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CurfewDatabase
import studio.hypertext.curfew.persistence.CurfewPreferenceState
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.platform.AlarmRuntimeRepository
import studio.hypertext.curfew.platform.AndroidAlarmClockGateway
import studio.hypertext.curfew.platform.AndroidAlarmReadiness
import studio.hypertext.curfew.platform.PerpetualAlarmService
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.platform.createAndroidPlaceCheckInRepository
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Exercises scheduled Sunrise playback and local or verifier release on an isolated Android
 * installation, with a known callback or code.
 */
class SunriseReleaseJourneyInstrumentedTest {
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

    private suspend fun await(
        description: String,
        condition: suspend () -> Boolean,
    ) {
        repeat(200) {
            if (condition()) return
            Thread.sleep(100)
        }
        val readiness = AndroidAlarmReadiness(context).evaluate(CurfewPreferences(context).state.first())
        error(
            "Timed out: $description; pending=${runtime.pending()}; " +
                "notification=${ringingNotification()}; alarmAudio=${alarmAudioIsActive()}; " +
                "exactAccess=${AndroidAlarmClockGateway(context).canScheduleExactAlarms()}; " +
                "readiness=$readiness",
        )
    }

    private fun ringingNotification() =
        context
            .getSystemService(NotificationManager::class.java)
            .activeNotifications
            .any { it.notification.channelId == PerpetualAlarmService.ALARM_CHANNEL_ID }

    private fun alarmAudioIsActive() =
        context
            .getSystemService(AudioManager::class.java)
            .activePlaybackConfigurations
            .any { it.audioAttributes.usage == AudioAttributes.USAGE_ALARM }

    private fun grantNotificationPermission() {
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
    }

    private fun grantExactAlarmAccess() {
        shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        if (Build.VERSION.SDK_INT >= 34) {
            shell("appops set ${context.packageName} USE_FULL_SCREEN_INTENT allow")
        }
    }

    private suspend fun awaitArmable(
        preferences: CurfewPreferences,
        description: String,
    ) {
        await(description) {
            AndroidAlarmReadiness(context).evaluate(preferences.state.first()).canArm
        }
    }

    private suspend fun awaitRinging(
        id: String,
        description: String,
    ) {
        await(description) {
            runtime.load(id) is AlarmCampaignState.Ringing && ringingNotification() && alarmAudioIsActive()
        }
    }

    private suspend fun scheduleOneShotAlarm(callbackId: String): String {
        val start =
            Clock.System
                .now()
                .plus(4.seconds)
                .toLocalDateTime(TimeZone.UTC)
        val saved =
            scheduler.save(
                SunriseSchedule(
                    id = Uuid.random().toString(),
                    wakeTime = start.time,
                    onceDate = start.date,
                    weekdays = emptySet(),
                    enabled = true,
                    callbackId = callbackId,
                ),
                zone = TimeZone.UTC,
            )
        return requireNotNull(saved.occurrence).campaignId
    }

    private suspend fun pollCallback(id: String): CallbackPollWorker {
        val worker =
            TestListenableWorkerBuilder<CallbackPollWorker>(context)
                .setInputData(Data.Builder().putString(CallbackPollWorker.KEY_CAMPAIGN_ID, id).build())
                .build()
        worker.doWork()
        return worker
    }

    private suspend fun assertRejectedApprovalsKeepRinging(
        verifier: LocalHttpsVerifier,
        id: String,
    ) {
        for (mode in listOf(
            "pending",
            "forged",
            "malformed",
            "wrong-occurrence",
            "expired",
            "future",
            "replay-seed",
            "replayed-approval",
            "unavailable",
        )) {
            verifier.mode = mode
            pollCallback(id)
            assertTrue("$mode must not release Sunrise", runtime.load(id) is AlarmCampaignState.Ringing)
            assertTrue("$mode stopped playback presentation", ringingNotification())
            assertTrue("$mode stopped alarm audio", alarmAudioIsActive())
        }
    }

    private suspend fun assertWrongCodeKeepsRinging(
        places: PlaceCheckInRepository,
        id: String,
    ) {
        try {
            places.approve(id, "wrong-code")
            fail("Wrong code released playback")
        } catch (
            _: IllegalArgumentException,
        ) {
        }
        assertTrue(runtime.load(id) is AlarmCampaignState.Ringing)
        assertTrue(ringingNotification())
        assertTrue(alarmAudioIsActive())
    }

    private suspend fun cleanUpCampaign(
        id: String,
        disableSchedule: Boolean,
    ) {
        val remaining = runtime.load(id)
        if (remaining is AlarmCampaignState.Ringing || remaining is AlarmCampaignState.Quiet) {
            runtime.save(
                AlarmCampaignEngine().override(
                    remaining,
                    Clock.System.now(),
                    "test-cleanup",
                    Clock.System.now().plus(60.seconds),
                ),
            )
        }
        scheduler.consume(id)
        if (disableSchedule) {
            scheduler.state.first()?.takeIf { it.occurrence?.campaignId == id }?.let {
                scheduler.save(it.schedule.copy(enabled = false))
            }
        }
        AndroidAlarmClockGateway(context).cancel(id)
        context.callbackPollScheduler().cancel(id)
        context.stopService(Intent(context, PerpetualAlarmService::class.java))
        CurfewDatabase.open(context).alarmCampaignDao().delete(id)
    }

    private suspend fun restoreCallbackSelection(
        preferences: CurfewPreferences,
        previous: CurfewPreferenceState,
    ) {
        previous.selectedCallbackId?.let {
            preferences.selectCallback(it)
            if (previous.verifiedCallbackId == it) {
                preferences.markCallbackVerifiedIfSelected(it)
            }
        }
    }

    @Test
    fun scheduleRingsPendingAndInvalidApprovalStayActiveAndValidApprovalStopsPlayback() =
        runBlocking {
            PerpetualAlarmService.ensureChannels(context)
            grantNotificationPermission()
            grantExactAlarmAccess()
            val preferences = CurfewPreferences(context)
            // These fixtures satisfy stored readiness only; this emulator test cannot establish physical sound.
            preferences.acknowledgeLimitations()
            preferences.setTestSoundConfirmed(true)
            val setup = AndroidWakeConditionSetup(context)
            var campaignId: String? = null
            var callbackId: String? = null
            LocalHttpsVerifier().use { verifier ->
                try {
                    val definition = setup.save("Morning check-in", verifier.endpoint, null)
                    callbackId = definition.callbackId
                    verifier.definition = definition
                    assertTrue(setup.verify(definition.callbackId))
                    assertTrue(preferences.state.first().isCallbackReady(definition.callbackId))
                    awaitArmable(preferences, "granted setup capabilities become available")
                    val id = scheduleOneShotAlarm(definition.callbackId)
                    campaignId = id
                    awaitRinging(id, "scheduled alarm starts through Android AlarmManager")
                    assertRejectedApprovalsKeepRinging(verifier, id)
                    verifier.mode = "satisfied"
                    val worker = pollCallback(id)
                    await("authenticated release stops foreground playback") {
                        runtime.load(id) is AlarmCampaignState.Satisfied && !ringingNotification() &&
                            !alarmAudioIsActive()
                    }
                    assertEquals("Morning check-in", (runtime.load(id) as AlarmCampaignState.Satisfied).conditionLabel)
                    assertEquals(null, scheduler.state.first()?.occurrence)
                    assertNotNull(scheduler.state.first()?.completedThrough)
                    assertTrue("Expected actual TLS callback exchanges", verifier.requests.load() >= 11)
                    worker.doWork()
                    assertFalse(ringingNotification())
                } finally {
                    campaignId?.let { cleanUpCampaign(it, disableSchedule = true) }
                    callbackId?.let { CallbackConfigurationRepository(context).delete(it) }
                }
            }
        }

    @Test
    fun enrolledPlaceCodeReleasesActualPlaybackWithoutAVerifier() =
        runBlocking {
            assertTrue("Do not replace an active alarm", runtime.pending().isEmpty())
            val secrets = AndroidKeystoreSecretStore(context)
            assertNull("This fixture must not use a live account", secrets.get(ProductionServices.ACCESS_TOKEN_KEY))
            PerpetualAlarmService.ensureChannels(context)
            grantNotificationPermission()
            shell("pm grant ${context.packageName} android.permission.CAMERA")
            grantExactAlarmAccess()
            val preferences = CurfewPreferences(context)
            val previous = preferences.state.first()
            preferences.acknowledgeLimitations()
            preferences.setTestSoundConfirmed(true)
            val places = createAndroidPlaceCheckInRepository(context)
            assertNull("Do not replace a printable draft", places.draft())
            val draft = places.begin("Fixture bathroom")
            var campaignId: String? = null
            try {
                places.enroll(draft.enrollment.id, draft.payload)
                awaitArmable(preferences, "local code and platform readiness become available")
                val id = scheduleOneShotAlarm(draft.enrollment.id)
                campaignId = id
                awaitRinging(id, "local-code alarm starts through AlarmManager")
                assertWrongCodeKeepsRinging(places, id)
                assertEquals(PlaceApprovalResult.CHECKED_IN, places.approve(id, draft.payload))
                await("place approval stops actual foreground playback") {
                    runtime.load(id) is AlarmCampaignState.Satisfied && !ringingNotification() && !alarmAudioIsActive()
                }
                assertEquals("Fixture bathroom", (runtime.load(id) as AlarmCampaignState.Satisfied).conditionLabel)
                assertNull(scheduler.state.first()?.occurrence)
                assertNotNull(scheduler.state.first()?.completedThrough)
                assertEquals(PlaceApprovalResult.NOT_ACTIVE, places.approve(id, draft.payload))
                assertFalse(ringingNotification())
            } finally {
                campaignId?.let { cleanUpCampaign(it, disableSchedule = false) }
                places.remove(draft.enrollment.id)
                places.cancelDraft()
                restoreCallbackSelection(preferences, previous)
            }
        }
}
