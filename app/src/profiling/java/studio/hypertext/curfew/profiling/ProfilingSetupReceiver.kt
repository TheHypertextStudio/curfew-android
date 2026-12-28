package studio.hypertext.curfew.profiling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import studio.hypertext.curfew.alarm.SunriseSchedule
import studio.hypertext.curfew.persistence.FirstUsePreferences
import studio.hypertext.curfew.platform.SunriseScheduler

/**
 * Finishes setup with a made-up alarm, where a Baseline Profile journey starts. The alarm is off,
 * so it never rings on the recording device. Only the builds profiles are recorded from and
 * measured on contain this receiver.
 */
class ProfilingSetupReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val firstUse = FirstUsePreferences(app)
            firstUse.chooseContinue()
            firstUse.clearDraft()
            SunriseScheduler(app).save(
                SunriseSchedule(
                    id = "profiling",
                    wakeTime = LocalTime(7, 0),
                    onceDate = null,
                    weekdays = DayOfWeek.entries.toSet(),
                    enabled = false,
                ),
            )
            pending.resultCode = PREPARED
            pending.finish()
        }
    }

    private companion object {
        const val PREPARED = 1
    }
}
