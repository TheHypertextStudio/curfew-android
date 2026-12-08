package studio.hypertext.curfew.account

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import studio.hypertext.curfew.account.system.AccountWiper
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.account.system.LocalAccountWiper
import studio.hypertext.curfew.account.system.SystemAccountStore
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.sync.AndroidSystemSyncStatusRepository
import studio.hypertext.curfew.sync.SyncStatusRepository

/**
 * Binds the account recovery adapter, token exchange port, system `AccountManager` registry,
 * credential wiper, and Android `ContentResolver` sync status repository in the application
 * component.
 */
@Module
@InstallIn(SingletonComponent::class)
object AccountModule {
    @Provides
    @Singleton
    fun provideAccountRecovery(
        @ApplicationContext context: Context,
    ): AndroidAccountRecovery = AndroidAccountRecovery(context)

    @Provides
    @Singleton
    internal fun provideAccountSignIn(
        @ApplicationContext context: Context,
    ): AccountSignIn = AccountSignIn(OAuthTokenExchange(context)::exchange)

    @Provides
    @Singleton
    internal fun provideSystemAccountStore(
        @ApplicationContext context: Context,
    ): SystemAccountStore = AndroidSystemAccountRegistry(context)

    @Provides
    @Singleton
    internal fun provideAccountWiper(
        @ApplicationContext context: Context,
    ): AccountWiper = LocalAccountWiper(context)

    @Provides
    @Singleton
    internal fun provideSyncStatusRepository(
        @ApplicationContext context: Context,
        preferences: CurfewPreferences,
    ): SyncStatusRepository = AndroidSystemSyncStatusRepository(context, preferences)
}
