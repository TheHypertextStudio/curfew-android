package studio.hypertext.curfew.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.platform.AlarmRuntimeRepository
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.protocols.RemoteOverride
import studio.hypertext.curfew.protocols.WakeCampaignState
import studio.hypertext.curfew.protocols.WakeStatus
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import studio.hypertext.curfew.security.SecretStore
import studio.hypertext.curfew.unlock.EarlyUnlocks
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * WorkManager worker that stops a started alarm once another of the owner's devices is unlocked for
 * the morning. It also polls remote wake-status and active override endpoints for a campaign,
 * applying conditional `ETag`/`If-None-Match` caching on `wake-status` polls and completing local
 * occurrence playback once the campaign reaches a terminal state.
 */
@HiltWorker
class WakeStatusPollWorker
    @AssistedInject
    internal constructor(
        @Assisted appContext: Context,
        @Assisted workerParameters: WorkerParameters,
        private val authenticatedClient: CurfewAuthenticatedClient,
        private val proofAuthenticator: NativeDeviceProofAuthenticator,
        private val secretStore: SecretStore,
        private val runtime: AlarmRuntimeRepository,
        private val releases: AccountWakeReleaseReader,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : CoroutineWorker(appContext, workerParameters) {
        constructor(
            appContext: Context,
            workerParameters: WorkerParameters,
        ) : this(
            appContext = appContext,
            workerParameters = workerParameters,
            authenticatedClient =
                CurfewAuthenticatedClient.forContext(
                    context = appContext,
                    httpClient = CurfewHttpClient.shared,
                ),
            proofAuthenticator = NativeDeviceProofAuthenticator(appContext, CurfewHttpClient.shared),
            secretStore = AndroidKeystoreSecretStore(appContext),
            runtime = AlarmRuntimeRepository(appContext),
            releases = androidWakeReleaseReader(appContext, NativeDeviceProofAuthenticator(appContext)),
            ioDispatcher = Dispatchers.IO,
        )

        override suspend fun doWork(): Result {
            val campaignId = inputData.getString(KEY_CAMPAIGN_ID) ?: return Result.failure()
            val failureCount = inputData.getInt(KEY_FAILURE_COUNT, 0)
            val local = runtime.load(campaignId) ?: return Result.success()
            if (!AndroidSyncPolicy(applicationContext).isAutoSyncAllowed()) {
                return Result.success()
            }
            if (local !is AlarmCampaignState.Scheduled &&
                local !is AlarmCampaignState.Ringing &&
                local !is AlarmCampaignState.Quiet
            ) {
                statusEtags.remove(campaignId)
                return completeCampaign(campaignId)
            }
            withContext(ioDispatcher) {
                secretStore.get(ProductionServices.ACCESS_TOKEN_KEY)?.toString(Charsets.UTF_8)
            } ?: return Result.success()
            val deviceId = withContext(ioDispatcher) { proofAuthenticator.deviceId() }

            suspendRunCatching { releases.release(local) }.getOrNull()?.let { released ->
                runtime.save(released)
                return completeCampaign(campaignId)
            }

            val overrideResult = applyActiveOverride(local, campaignId, deviceId)
            if (overrideResult != null) return overrideResult

            val status =
                suspendRunCatching {
                    fetchWakeStatus(campaignId)
                }.getOrElse {
                    WakeStatusPollScheduler.schedule(
                        applicationContext,
                        campaignId,
                        retryDelay(failureCount),
                        (failureCount + 1).coerceAtMost(30),
                    )
                    return Result.success()
                }
            if (status == null) {
                WakeStatusPollScheduler.schedule(
                    applicationContext,
                    campaignId,
                    pollInterval(local),
                    failureCount = 0,
                )
                return Result.success()
            }

            val terminal = terminalFromStatus(local, status, campaignId, deviceId)

            if (terminal != null) {
                statusEtags.remove(campaignId)
                saveTerminal(terminal, status.statusVersion, deviceId)
                return completeCampaign(campaignId)
            }

            WakeStatusPollScheduler.schedule(
                applicationContext,
                campaignId,
                pollInterval(local),
                failureCount = 0,
            )
            return Result.success()
        }

        private suspend fun applyActiveOverride(
            local: AlarmCampaignState,
            campaignId: String,
            deviceId: String,
        ): Result? {
            val activeOverride =
                suspendRunCatching {
                    fetchWithRefresh<RemoteOverride>("remote-overrides/active", campaignId)
                }.getOrNull()
            if (activeOverride == null || deviceId !in activeOverride.targetDeviceIds) return null
            val terminal =
                runCatching {
                    WakeConvergenceReducer().overrideState(local, activeOverride)
                }.getOrNull() ?: return null
            statusEtags.remove(campaignId)
            val nextVersion = runtime.statusVersion(campaignId) + 1
            saveOverride(terminal, activeOverride, nextVersion, deviceId)
            return completeCampaign(campaignId)
        }

        private suspend fun saveTerminal(
            terminal: RemoteTerminal,
            writerCounter: Long,
            deviceId: String,
        ) {
            val override = terminal.override
            if (override == null) {
                runtime.save(terminal.state, writerCounter = writerCounter)
            } else {
                saveOverride(terminal.state, override, writerCounter, deviceId)
            }
        }

        private suspend fun saveOverride(
            terminal: AlarmCampaignState,
            override: RemoteOverride,
            writerCounter: Long,
            deviceId: String,
        ) {
            val unlock = runCatching { EarlyUnlocks.fromRemoteOverride(override, deviceId) }.getOrNull()
            runtime.saveOverride(terminal as AlarmCampaignState.Overridden, writerCounter, unlock)
            if (unlock != null) WakeSyncScheduler.accelerate(applicationContext)
        }

        private suspend fun terminalFromStatus(
            local: AlarmCampaignState,
            status: WakeStatus,
            campaignId: String,
            deviceId: String,
        ): RemoteTerminal? =
            suspendRunCatching {
                when (status.state) {
                    WakeCampaignState.Satisfied -> {
                        WakeConvergenceReducer()
                            .apply(
                                local,
                                status,
                                runtime.statusVersion(campaignId),
                            ).let {
                                AlarmCampaignEngine().satisfy(
                                    local,
                                    Instant.parse(status.updatedAt),
                                    "Selected device condition",
                                )
                            }.let { RemoteTerminal(it) }
                    }

                    WakeCampaignState.Overridden -> {
                        val override =
                            fetchWithRefresh<RemoteOverride>(
                                "remote-overrides/active",
                                campaignId,
                            )
                        if (deviceId !in override.targetDeviceIds) {
                            null
                        } else {
                            WakeConvergenceReducer().applyOverride(
                                local,
                                override,
                                status.statusVersion,
                            )
                            RemoteTerminal(WakeConvergenceReducer().overrideState(local, override), override)
                        }
                    }

                    WakeCampaignState.QuietInterval,
                    WakeCampaignState.RingingAttempt,
                    WakeCampaignState.Scheduled,
                    -> {
                        null
                    }
                }
            }.getOrNull()

        internal suspend fun completeCampaign(campaignId: String): Result {
            statusEtags.remove(campaignId)
            return try {
                SunriseScheduler(applicationContext, ioDispatcher = ioDispatcher).completeOccurrence(campaignId)
                Result.success()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                android.util.Log.w("SunriseRelease", "Next alarm needs attention")
                Result.retry()
            }
        }

        private suspend fun fetchWakeStatus(campaignId: String): WakeStatus? =
            withContext(ioDispatcher) {
                val endpoint =
                    URLBuilder("${ProductionServices.SYNC_ORIGIN}/sync/wake/status")
                        .apply { parameters.append("campaignId", campaignId) }
                        .buildString()
                val response =
                    authenticatedClient.execute(
                        method = HttpMethod.Get,
                        endpoint = endpoint,
                        ifNoneMatch = statusEtags[campaignId],
                    )
                val status = response.statusCode
                if (status == 304) return@withContext null
                if (status in 300..399) error("sync redirects are rejected")
                if (status !in 200..299) error("sync returned HTTP $status")
                response.etag?.let { statusEtags[campaignId] = it }
                Json.decodeFromString<WakeStatus>(response.body)
            }

        private suspend inline fun <reified T> fetchWithRefresh(
            resource: String,
            campaignId: String,
        ): T =
            withContext(ioDispatcher) {
                val path =
                    when (resource) {
                        "wake-status" -> "sync/wake/status"
                        "remote-overrides/active" -> "sync/remote-overrides/active"
                        else -> error("unsupported sync resource")
                    }
                val endpoint =
                    URLBuilder("${ProductionServices.SYNC_ORIGIN}/$path")
                        .apply { parameters.append("campaignId", campaignId) }
                        .buildString()
                val response =
                    authenticatedClient.execute(
                        method = HttpMethod.Get,
                        endpoint = endpoint,
                    )
                val status = response.statusCode
                if (status in 300..399) error("sync redirects are rejected")
                if (status !in 200..299) error("sync returned HTTP $status")
                Json.decodeFromString(response.body)
            }

        /** The sync socket is closed between rings, so a started alarm asks more often. */
        private fun pollInterval(local: AlarmCampaignState): Duration =
            (if (local is AlarmCampaignState.Quiet) 15 else 60).seconds

        private fun retryDelay(failureCount: Int): Duration {
            val seconds = (15L shl failureCount.coerceIn(0, 2)).coerceAtMost(60L)
            return (seconds).seconds
        }

        /** How a remote status ended the alarm, with the override when that is what did it. */
        private class RemoteTerminal(
            val state: AlarmCampaignState,
            val override: RemoteOverride? = null,
        )

        companion object {
            const val KEY_CAMPAIGN_ID = "campaign_id"
            const val KEY_FAILURE_COUNT = "failure_count"
            private val statusEtags = ConcurrentHashMap<String, String>()
        }
    }

/** Schedules and cancels unique WorkManager wake-status polling work for active campaigns. */
object WakeStatusPollScheduler {
    private const val WORK_TAG = "curfew-wake-status-poll"

    /** Enqueues or replaces the wake-status poll job for [campaignId] when auto-sync is allowed. */
    fun schedule(
        context: Context,
        campaignId: String,
        delay: Duration = Duration.ZERO,
        failureCount: Int = 0,
    ) {
        val appContext = context.applicationContext
        if (!AndroidSyncPolicy(appContext).isAutoSyncAllowed()) return
        val request =
            OneTimeWorkRequestBuilder<WakeStatusPollWorker>()
                .addTag(WORK_TAG)
                .setInputData(
                    Data
                        .Builder()
                        .putString(WakeStatusPollWorker.KEY_CAMPAIGN_ID, campaignId)
                        .putInt(WakeStatusPollWorker.KEY_FAILURE_COUNT, failureCount)
                        .build(),
                ).setInitialDelay(delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "curfew-wake-status-$campaignId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /** Cancels any pending wake-status polling workers after sign-out or sync pause. */
    fun cancelAll(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelAllWorkByTag(WORK_TAG)
    }
}
