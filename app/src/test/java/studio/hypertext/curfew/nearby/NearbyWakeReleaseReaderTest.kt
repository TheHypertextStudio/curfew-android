package studio.hypertext.curfew.nearby

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.AlarmRecurrencePolicy
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import java.net.UnknownHostException
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds

/** An unlock heard over Wi-Fi stops the alarm only when the account service would have allowed it. */
class NearbyWakeReleaseReaderTest {
    private val samples = NearbyUnlockSamples.shared
    private val releasedAt = Instant.parse(samples.releasedAt)
    private val phone = samples.devices[1].deviceId
    private val offline: suspend () -> List<AccountDeviceEnrollment> = { throw UnknownHostException("offline") }

    @Test
    fun withoutInternetTheMacsUnlockStopsTheAlarm() =
        runBlocking {
            val released = reader(offline).release(record("unlock-from-mac"), ringing())

            assertEquals(releasedAt, (released as AlarmCampaignState.Satisfied).satisfiedAt)
        }

    @Test
    fun itStopsTheAlarmBetweenRings() =
        runBlocking {
            assertTrue(
                reader(offline).release(record("unlock-from-mac"), quiet()) is AlarmCampaignState.Satisfied,
            )
        }

    @Test
    fun wifiThatNeverAnswersCountsAsNoInternet() =
        runBlocking {
            val stuck = reader(devices = { awaitCancellation() })

            assertTrue(stuck.release(record("unlock-from-mac"), ringing()) is AlarmCampaignState.Satisfied)
        }

    @Test
    fun aRepeatedUnlockDoesNothingMore() =
        runBlocking {
            val first = checkNotNull(reader(offline).release(record("unlock-from-mac"), ringing()))

            assertNull(reader(offline).release(record("unlock-from-mac"), first))
        }

    @Test
    fun yesterdaysUnlockDoesNotStopTodaysAlarm() =
        runBlocking {
            val today = releasedAt.plusSeconds(86_400)

            assertNull(
                reader(offline, now = today.plusSeconds(60)).release(record("unlock-from-mac"), ringing(today)),
            )
        }

    @Test
    fun anUnlockDatedInTheFutureIsIgnored() =
        runBlocking {
            val early = releasedAt.minusSeconds(3_600)

            assertNull(reader(offline, now = early).release(record("unlock-from-mac"), ringing(early)))
        }

    @Test
    fun anAlarmThatHasNotStartedStillRings() =
        runBlocking {
            val scheduled = AlarmCampaignState.Scheduled(CAMPAIGN, releasedAt, POLICY, setOf(phone))

            assertNull(reader(offline).release(record("unlock-from-mac"), scheduled))
        }

    @Test
    fun recordsTheAccountsDevicesDidNotMakeAreIgnored() =
        runBlocking {
            listOf("forged-signature", "removed-device", "other-namespace", "unlock-from-phone").forEach {
                assertNull(it, reader(offline).release(record(it), ringing()))
            }
            assertNull(reader(offline).release("{}", ringing()))
        }

    @Test
    fun aDeviceRemovedFromTheAccountStopsCountingWhenTheServiceAnswers() =
        runBlocking {
            val withoutMac = reader(devices = { samples.devices.drop(1) })

            assertNull(withoutMac.release(record("unlock-from-mac"), ringing()))
        }

    @Test
    fun theSavedListIsNotUsedWhenTheServiceRefusesThisPhone() {
        val refused = reader(devices = { error("encrypted-key recovery returned HTTP 403") })

        val result = runCatching { runBlocking { refused.release(record("unlock-from-mac"), ringing()) } }

        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun withoutASavedListNothingCounts() =
        runBlocking {
            assertNull(reader(offline, saved = null).release(record("unlock-from-mac"), ringing()))
        }

    private fun record(id: String) = checkNotNull(samples.case(id).record)

    private fun reader(
        devices: suspend () -> List<AccountDeviceEnrollment>,
        saved: List<AccountDeviceEnrollment>? = samples.devices,
        now: Instant = releasedAt.plusSeconds(30),
    ) = NearbyWakeReleaseReader(
        account = FakeAccount(phone, devices),
        savedDevices = { saved },
        rootKey = { samples.rootKey },
        now = { now },
        serviceTimeout = 50.milliseconds,
    )

    private fun ringing(startedAt: Instant = releasedAt.minusSeconds(60)) =
        AlarmCampaignState.Ringing(
            campaignId = CAMPAIGN,
            attempt = 1,
            ringStartedAt = startedAt,
            ringEndsAt = startedAt.plus(POLICY.ringDuration),
            policy = POLICY,
            selectedDeviceIds = setOf(phone),
        )

    private fun quiet() =
        AlarmCampaignState.Quiet(
            campaignId = CAMPAIGN,
            completedAttempt = 1,
            nextAttemptAt = releasedAt.plusSeconds(50),
            policy = POLICY,
            selectedDeviceIds = setOf(phone),
        )

    private companion object {
        const val CAMPAIGN = "99999999-0000-4000-8000-999999999999"
        val POLICY = AlarmRecurrencePolicy.default()
    }
}
