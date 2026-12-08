package studio.hypertext.curfew.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.account.DeviceProofAuthException
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.account.OAuthTokenRefresher
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.alarm.AlarmCampaignEngine
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.platform.AlarmRuntimeRepository
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.protocols.RemoteOverride
import studio.hypertext.curfew.protocols.WakeCampaignState
import studio.hypertext.curfew.protocols.WakeStatus
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Bounded status and response payload read while polling sync endpoints. */
private data class PollHttpResult(
    val statusCode: Int,
    val body: String,
)

class WakeStatusPollWorker(
    appContext: Context,
    workerParameters: WorkerParameters,
) : CoroutineWorker(appContext, workerParameters) {
    override suspend fun doWork(): Result {
        val campaignId = inputData.getString(KEY_CAMPAIGN_ID) ?: return Result.failure()
        val failureCount = inputData.getInt(KEY_FAILURE_COUNT, 0)
        val runtime = AlarmRuntimeRepository(applicationContext)
        val local = runtime.load(campaignId) ?: return Result.success()
        if (!AndroidSyncPolicy(applicationContext).isAutoSyncAllowed()) {
            return Result.success()
        }
        if (local !is AlarmCampaignState.Scheduled &&
            local !is AlarmCampaignState.Ringing &&
            local !is AlarmCampaignState.Quiet
        ) {
            return completeCampaign(campaignId)
        }
        var accessToken =
            AndroidKeystoreSecretStore(applicationContext)
                .get(ProductionServices.ACCESS_TOKEN_KEY)
                ?.toString(Charsets.UTF_8)
                ?: return Result.success()
        val proofAuthenticator = NativeDeviceProofAuthenticator(applicationContext)
        val deviceId = proofAuthenticator.deviceId()

        val activeOverride =
            runCatching {
                fetchWithRefresh<RemoteOverride>("remote-overrides/active", campaignId, accessToken, proofAuthenticator, deviceId) {
                    accessToken = it
                }
            }.getOrNull()
        if (activeOverride != null && deviceId in activeOverride.targetDeviceIds) {
            val terminal =
                runCatching {
                    WakeConvergenceReducer().overrideState(local, activeOverride)
                }.getOrNull()
            if (terminal != null) {
                val nextVersion = runtime.statusVersion(campaignId) + 1
                runtime.save(terminal, writerCounter = nextVersion)
                return completeCampaign(campaignId)
            }
        }

        val status =
            runCatching {
                fetchWithRefresh<WakeStatus>("wake-status", campaignId, accessToken, proofAuthenticator, deviceId) {
                    accessToken = it
                }
            }.getOrElse {
                WakeStatusPollScheduler.schedule(
                    applicationContext,
                    campaignId,
                    retryDelay(failureCount),
                    (failureCount + 1).coerceAtMost(30),
                )
                return Result.success()
            }

        val terminal =
            runCatching {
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
                            }
                    }

                    WakeCampaignState.Overridden -> {
                        val override =
                            fetchWithRefresh<RemoteOverride>(
                                "remote-overrides/active",
                                campaignId,
                                accessToken,
                                proofAuthenticator,
                                deviceId,
                            ) { accessToken = it }
                        if (deviceId !in override.targetDeviceIds) return@runCatching null
                        WakeConvergenceReducer().applyOverride(
                            local,
                            override,
                            status.statusVersion,
                        )
                        WakeConvergenceReducer().overrideState(local, override)
                    }

                    WakeCampaignState.QuietInterval,
                    WakeCampaignState.RingingAttempt,
                    WakeCampaignState.Scheduled,
                    -> {
                        null
                    }
                }
            }.getOrNull()

        if (terminal != null) {
            runtime.save(terminal, writerCounter = status.statusVersion)
            return completeCampaign(campaignId)
        }

        WakeStatusPollScheduler.schedule(
            applicationContext,
            campaignId,
            Duration.ofSeconds(60),
            failureCount = 0,
        )
        return Result.success()
    }

    internal suspend fun completeCampaign(campaignId: String): Result =
        try {
            SunriseScheduler(applicationContext).completeOccurrence(campaignId)
            Result.success()
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            android.util.Log.w("SunriseRelease", "Next alarm needs attention")
            Result.retry()
        }

    private suspend inline fun <reified T> fetchWithRefresh(
        resource: String,
        campaignId: String,
        accessToken: String,
        proofAuthenticator: NativeDeviceProofAuthenticator,
        deviceId: String,
        crossinline onRefreshed: (String) -> Unit,
    ): T =
        withContext(Dispatchers.IO) {
            val firstResponse = executeFetch(resource, campaignId, accessToken, proofAuthenticator, deviceId)
            val response =
                if (firstResponse.statusCode == 401 || firstResponse.statusCode == 403) {
                    val refreshed =
                        OAuthTokenRefresher.shared(applicationContext).refresh(accessToken)
                            as? TokenRefreshResult.Refreshed
                    if (refreshed != null) {
                        onRefreshed(refreshed.accessToken)
                        executeFetch(resource, campaignId, refreshed.accessToken, proofAuthenticator, deviceId)
                    } else {
                        firstResponse
                    }
                } else {
                    firstResponse
                }
            val status = response.statusCode
            if (status in 300..399) error("sync redirects are rejected")
            if (status !in 200..299) error("sync returned HTTP $status")
            Json.decodeFromString(response.body)
        }

    private suspend fun executeFetch(
        resource: String,
        campaignId: String,
        accessToken: String,
        proofAuthenticator: NativeDeviceProofAuthenticator,
        deviceId: String,
    ): PollHttpResult {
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
        return try {
            val proof =
                proofAuthenticator.proof(
                    accessToken = accessToken,
                    method = "GET",
                    canonicalUrl = endpoint,
                )
            val response =
                CurfewHttpClient.shared.get(endpoint) {
                    accept(ContentType.Application.Json)
                    bearerAuth(accessToken)
                    header("X-Curfew-Device-ID", deviceId)
                    header("DPoP", proof)
                }
            PollHttpResult(
                statusCode = response.status.value,
                body = response.readBoundedBody(),
            )
        } catch (authFailure: DeviceProofAuthException) {
            PollHttpResult(authFailure.statusCode, "")
        }
    }

    private fun retryDelay(failureCount: Int): Duration {
        val seconds = (15L shl failureCount.coerceIn(0, 2)).coerceAtMost(60L)
        return Duration.ofSeconds(seconds)
    }

    companion object {
        const val KEY_CAMPAIGN_ID = "campaign_id"
        const val KEY_FAILURE_COUNT = "failure_count"
    }
}

object WakeStatusPollScheduler {
    private const val WORK_TAG = "curfew-wake-status-poll"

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
                ).setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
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
