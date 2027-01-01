package studio.hypertext.curfew.platform

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.alarm.AlarmRecurrencePolicy
import studio.hypertext.curfew.persistence.CurfewDatabase
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class AlarmFixtureCleanupInstrumentedTest {
    @Test fun cleanupRefusesToStopAnUnrelatedCampaign() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val repository = AlarmRuntimeRepository(context)
            check(repository.pending().isEmpty())
            val other = Uuid.random().toString()
            val missingFixture = Uuid.random().toString()
            val dao = CurfewDatabase.open(context).alarmCampaignDao()
            try {
                repository
                    .save(
                        AlarmCampaignState
                            .Scheduled(
                                other,
                                Clock.System.now().plus(3600.seconds),
                                AlarmRecurrencePolicy.default(),
                                setOf("fixture"),
                            ),
                    )
                var refused = false
                try {
                    cleanupAlarmFixture(context, missingFixture)
                } catch (_: IllegalStateException) {
                    refused = true
                }
                assertTrue("Fixture cleanup must refuse app-wide shutdown around another campaign", refused)
                assertNotNull(dao.find(other))
            } finally {
                dao.delete(other)
            }
        }
}
