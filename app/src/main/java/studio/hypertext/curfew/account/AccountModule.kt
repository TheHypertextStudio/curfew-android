package studio.hypertext.curfew.account

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import javax.inject.Singleton
import studio.hypertext.curfew.account.system.AccountWiper
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.account.system.LocalAccountWiper
import studio.hypertext.curfew.account.system.SystemAccountStore
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.sync.AndroidSystemSyncStatusRepository
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.SyncStatusRepository

/**
 * Binds the shared Ktor [HttpClient], account recovery adapter, token exchange port, system
 * `AccountManager` registry, credential wiper, and Android `ContentResolver` sync status
 * repository in the application component.
 */
@Module
@InstallIn(SingletonComponent::class)
object AccountModule {
    @Provides
    @Singleton
    internal fun provideHttpClient(): HttpClient = CurfewHttpClient.shared

    @Provides
    @Singleton
    fun provideAccountRecovery(
        @ApplicationContext context: Context,
        httpClient: HttpClient,
    ): AndroidAccountRecovery = AndroidAccountRecovery(context, httpClient)

    @Provides
    @Singleton
    internal fun provideAccountSignIn(
        @ApplicationContext context: Context,
        httpClient: HttpClient,
    ): AccountSignIn = AccountSignIn(OAuthTokenExchange(context, httpClient)::exchange)

    @Provides
    @Singleton
    internal fun provideSystemAccountStore(
        @ApplicationContext context: Context,
    ): SystemAccountStore = AndroidSystemAccountRegistry(context)

    @Provides
    @Singleton
    internal fun provideAccountWiper(
        @ApplicationContext context: Context,
        httpClient: HttpClient,
    ): AccountWiper = LocalAccountWiper(context, httpClient)

    @Provides
    @Singleton
    internal fun provideSyncStatusRepository(
        @ApplicationContext context: Context,
        preferences: CurfewPreferences,
    ): SyncStatusRepository = AndroidSystemSyncStatusRepository(context, preferences)
}
