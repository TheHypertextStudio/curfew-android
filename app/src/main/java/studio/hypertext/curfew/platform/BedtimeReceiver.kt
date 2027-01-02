package studio.hypertext.curfew.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.di.goAsyncBounded
import studio.hypertext.curfew.di.suspendRunCatching
import javax.inject.Inject

/**
 * Fires at a scheduled bedtime and when a waiting week starts. Restoring the schedule starts whichever
 * is due and arms the next one.
 */
@AndroidEntryPoint
class BedtimeReceiver : BroadcastReceiver() {
    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val appContext = context.applicationContext
        goAsyncBounded(applicationScope, ioDispatcher) {
            suspendRunCatching { SunriseScheduler(appContext).restore() }
                .onFailure { android.util.Log.w("ScheduledBedtime", "Saved schedule needs attention") }
        }
    }
}
