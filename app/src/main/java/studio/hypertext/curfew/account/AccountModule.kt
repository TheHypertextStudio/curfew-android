package studio.hypertext.curfew.account

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import studio.hypertext.curfew.R
import studio.hypertext.curfew.account.system.AccountWiper
import studio.hypertext.curfew.account.system.AndroidSystemAccountRegistry
import studio.hypertext.curfew.account.system.LocalAccountWiper
import studio.hypertext.curfew.account.system.SystemAccountReconciler
import studio.hypertext.curfew.account.system.SystemAccountStore
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SyncOutboxDao
import studio.hypertext.curfew.security.SecretStore
import studio.hypertext.curfew.sync.AccountWakeReleaseReader
import studio.hypertext.curfew.sync.AndroidSystemSyncStatusRepository
import studio.hypertext.curfew.sync.CurfewAuthenticatedClient
import studio.hypertext.curfew.sync.CurfewHttpClient
import studio.hypertext.curfew.sync.CurfewSyncCoordinator
import studio.hypertext.curfew.sync.SyncStatusRepository
import studio.hypertext.curfew.sync.WakeOutboxPublisher
import studio.hypertext.curfew.sync.WakeStatusPublisher
import studio.hypertext.curfew.sync.androidWakeReleaseReader
import javax.inject.Singleton

/**
 * Binds the shared Ktor [HttpClient], OAuth token and device-proof infrastructure, authenticated
 * sync client, sync coordinator, account recovery and wiping ports, system `AccountManager`
 * registry and reconciler, wake publishers, and `ContentResolver` sync status repository.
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
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): AccountSignIn = AccountSignIn(OAuthTokenExchange(context, httpClient, ioDispatcher)::exchange)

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
    internal fun provideOAuthTokenRefresher(
        secrets: SecretStore,
        preferences: CurfewPreferences,
        httpClient: HttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): OAuthTokenRefresher =
        OAuthTokenRefresher(
            secrets = secrets,
            setReauthRequired = preferences::setReauthRequired,
            httpClient = httpClient,
            ioDispatcher = ioDispatcher,
        )

    @Provides
    @Singleton
    fun provideDeviceProofAuthenticator(
        @ApplicationContext context: Context,
        httpClient: HttpClient,
    ): NativeDeviceProofAuthenticator = NativeDeviceProofAuthenticator(context, httpClient)

    @Provides
    @Singleton
    internal fun provideAuthenticatedClient(
        httpClient: HttpClient,
        secrets: SecretStore,
        tokenRefresher: OAuthTokenRefresher,
        proofAuthenticator: NativeDeviceProofAuthenticator,
    ): CurfewAuthenticatedClient =
        CurfewAuthenticatedClient(
            httpClient = httpClient,
            readAccessToken = {
                secrets.get(ProductionServices.ACCESS_TOKEN_KEY)?.toString(Charsets.UTF_8)
            },
            refreshToken = tokenRefresher::refresh,
            createProof = { accessToken, method, endpoint, jsonBody ->
                proofAuthenticator.proof(
                    accessToken = accessToken,
                    method = method.value,
                    canonicalUrl = endpoint,
                    jsonBody = jsonBody,
                )
            },
            deviceIdProvider = proofAuthenticator::deviceId,
        )

    @Provides
    @Singleton
    internal fun provideSyncCoordinator(
        @ApplicationContext context: Context,
        preferences: CurfewPreferences,
        outboxDao: SyncOutboxDao,
        secrets: SecretStore,
        proofAuthenticator: NativeDeviceProofAuthenticator,
        accountRecovery: AndroidAccountRecovery,
        tokenRefresher: OAuthTokenRefresher,
        httpClient: HttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): CurfewSyncCoordinator =
        CurfewSyncCoordinator.create(
            context = context,
            preferences = preferences,
            outboxDao = outboxDao,
            secrets = secrets,
            proofAuthenticator = proofAuthenticator,
            accountRecovery = accountRecovery,
            tokenRefresher = tokenRefresher,
            httpClient = httpClient,
            ioDispatcher = ioDispatcher,
        )

    @Provides
    @Singleton
    internal fun provideSystemAccountReconciler(
        @ApplicationContext context: Context,
        preferences: CurfewPreferences,
        systemAccounts: SystemAccountStore,
        wiper: AccountWiper,
        secrets: SecretStore,
        proofAuthenticator: NativeDeviceProofAuthenticator,
    ): SystemAccountReconciler =
        SystemAccountReconciler(
            preferences = preferences,
            systemAccounts = systemAccounts,
            wiper = wiper,
            readAccessToken = {
                secrets.get(ProductionServices.ACCESS_TOKEN_KEY)?.toString(Charsets.UTF_8)
            },
            readDeviceId = proofAuthenticator::deviceId,
            defaultLabel = context.getString(R.string.account_default_label),
            subjectLabel = { preview -> context.getString(R.string.account_subject_label, preview) },
        )

    @Provides
    @Singleton
    fun provideWakeStatusPublisher(
        @ApplicationContext context: Context,
        httpClient: HttpClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): WakeStatusPublisher = WakeStatusPublisher(context, httpClient, ioDispatcher)

    @Provides
    @Singleton
    fun provideWakeOutboxPublisher(
        @ApplicationContext context: Context,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): WakeOutboxPublisher = WakeOutboxPublisher(context, ioDispatcher)

    @Provides
    @Singleton
    internal fun provideWakeReleaseReader(
        @ApplicationContext context: Context,
        proofAuthenticator: NativeDeviceProofAuthenticator,
        httpClient: HttpClient,
    ): AccountWakeReleaseReader = androidWakeReleaseReader(context, proofAuthenticator, httpClient)

    @Provides
    @Singleton
    internal fun provideSyncStatusRepository(
        @ApplicationContext context: Context,
        preferences: CurfewPreferences,
        @ApplicationScope applicationScope: CoroutineScope,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): SyncStatusRepository =
        AndroidSystemSyncStatusRepository(
            context = context,
            preferences = preferences,
            applicationScope = applicationScope,
            ioDispatcher = ioDispatcher,
        )
}
