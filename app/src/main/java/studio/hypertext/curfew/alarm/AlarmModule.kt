package studio.hypertext.curfew.alarm

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import studio.hypertext.curfew.callback.CallbackPollScheduler
import studio.hypertext.curfew.platform.AndroidAlarmReadiness
import studio.hypertext.curfew.platform.AndroidAlarmSoundPreview
import studio.hypertext.curfew.platform.BootIdProvider
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.readiness.AlarmSoundOutput
import studio.hypertext.curfew.ui.NextAlarmTransition
import javax.inject.Singleton
import kotlin.time.Clock

/**
 * Wires Sunrise, the alarm readiness reader, the clock calculation, and sound output into
 * Hilt. Readiness uses application services, while each sound check gets its own playback
 * resource.
 */
@Module
@InstallIn(SingletonComponent::class)
object AlarmModule {
    @Provides
    @Singleton
    fun provideBootIdProvider(
        @ApplicationContext context: Context,
    ): BootIdProvider =
        BootIdProvider {
            "boot-${Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)}"
        }

    @Provides
    internal fun provideNextAlarmTransition(bootId: BootIdProvider): NextAlarmTransition =
        NextAlarmTransition { snapshot ->
            AlarmRuntimeClock
                .nextTransitionAt(snapshot, Clock.System.now(), SystemClock.elapsedRealtime(), bootId.currentBootId())
        }

    @Provides
    @Singleton
    internal fun provideSunriseScheduler(
        @ApplicationContext context: Context,
        callbackPolling: CallbackPollScheduler,
    ): SunriseScheduler = SunriseScheduler(context, callbackPolling)

    @Provides
    internal fun provideAlarmSoundOutput(
        @ApplicationContext context: Context,
    ): AlarmSoundOutput {
        val preview = AndroidAlarmSoundPreview(context)
        return object : AlarmSoundOutput {
            override suspend fun play() = preview.play()

            override fun stop() = preview.stop()
        }
    }

    @Provides
    @Singleton
    internal fun provideAlarmReadiness(
        @ApplicationContext context: Context,
    ): AlarmReadinessReader = AlarmReadinessReader(AndroidAlarmReadiness(context)::evaluate)
}
