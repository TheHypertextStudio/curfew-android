package studio.hypertext.curfew.enforcement

import android.content.Context
import android.os.SystemClock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import studio.hypertext.curfew.docket.DocketConnection
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.WakeSyncScheduler
import javax.inject.Singleton

/**
 * Binds app-wide protection preferences, accessibility status, clocks, and the immediate
 * disarm adapter for Hilt consumers.
 */
@Module
@InstallIn(SingletonComponent::class)
object EnforcementModule {
    @Provides
    @Singleton
    fun provideEnforcementPreferences(
        @ApplicationContext context: Context,
    ): EnforcementPreferences = EnforcementPreferences(context)

    @Provides
    @Singleton
    fun provideAccessibilityChecker(
        @ApplicationContext context: Context,
    ): AccessibilityChecker = AccessibilityChecker { AccessibilityServiceStatus.isEnabled(context) }

    @Provides
    @Singleton
    fun provideProtectionAvailabilityChecker(
        @ApplicationContext context: Context,
    ): ProtectionAvailabilityChecker =
        ProtectionAvailabilityChecker { asked -> ProtectionAvailabilityReader.read(context, asked) }

    /** One Docket connection per process, shared by settings and the OAuth callback. */
    @Provides
    @Singleton
    fun provideDocketConnection(
        @ApplicationContext context: Context,
    ): DocketConnection =
        DocketConnection(
            AndroidKeystoreSecretStore(context),
            CurfewHttpClient.shared,
        )

    @Provides
    internal fun provideProtectionRuntime(
        @ApplicationContext context: Context,
    ): ProtectionRuntime =
        object : ProtectionRuntime {
            override fun wallClockMillis() = System.currentTimeMillis()

            override fun elapsedRealtimeMillis() = SystemClock.elapsedRealtime()

            override fun disarm() = EnforcementHost.disarmAll()

            override fun syncSoon() = WakeSyncScheduler.accelerate(context)
        }
}
