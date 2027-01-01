package studio.hypertext.curfew.sync

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.platform.AlarmRuntimeRepository
import studio.hypertext.curfew.protocols.WakeCampaignState
import studio.hypertext.curfew.protocols.WakeStatus
import kotlin.time.Clock
import kotlin.time.Instant

/** Builds serialized [WakeStatus] wire payloads from local [AlarmCampaignState] values. */
object WakeStatusFactory {
    fun create(
        state: AlarmCampaignState,
        statusVersion: Long,
        updatedAt: Instant,
    ): WakeStatus {
        require(statusVersion > 0)
        val campaignState =
            when (state) {
                is AlarmCampaignState.Scheduled -> WakeCampaignState.Scheduled
                is AlarmCampaignState.Ringing -> WakeCampaignState.RingingAttempt
                is AlarmCampaignState.Quiet -> WakeCampaignState.QuietInterval
                is AlarmCampaignState.Satisfied -> WakeCampaignState.Satisfied
                is AlarmCampaignState.Overridden -> WakeCampaignState.Overridden
            }
        val attemptNumber =
            when (state) {
                is AlarmCampaignState.Scheduled -> 0

                is AlarmCampaignState.Ringing -> state.attempt

                is AlarmCampaignState.Quiet -> state.completedAttempt

                is AlarmCampaignState.Satisfied,
                is AlarmCampaignState.Overridden,
                -> 0
            }
        return WakeStatus(
            attemptNumber = attemptNumber.toLong(),
            campaignId = state.campaignId,
            selectedDeviceIds = state.selectedDeviceIds.sorted(),
            state = campaignState,
            statusVersion = statusVersion,
            updatedAt = updatedAt.toString(),
        )
    }
}

/**
 * Publishes campaign state transitions to `/sync/wake/status` using optimistic concurrency on
 * `statusVersion` and updating the local writer counter on acceptance.
 */
class WakeStatusPublisher(
    context: Context,
    private val httpClient: HttpClient = CurfewHttpClient.shared,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext

    suspend fun publish(
        state: AlarmCampaignState,
        updatedAt: Instant = Clock.System.now(),
    ): Boolean =
        withContext(ioDispatcher) {
            val repository = AlarmRuntimeRepository(appContext)
            var nextVersion = repository.statusVersion(state.campaignId) + 1
            val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/wake/status"
            val authenticatedClient = CurfewAuthenticatedClient.forContext(appContext, httpClient)
            repeat(3) {
                val status = WakeStatusFactory.create(state, nextVersion, updatedAt)
                val jsonBody = Json.encodeToString(status)
                val response =
                    try {
                        authenticatedClient.execute(
                            method = HttpMethod.Post,
                            endpoint = endpoint,
                            jsonBody = jsonBody,
                            readBodyOnStatuses = setOf(409),
                        )
                    } catch (_: MissingAccessTokenException) {
                        return@withContext false
                    }
                val responseCode = response.statusCode
                if (responseCode in 200..299) {
                    repository.save(state, writerCounter = nextVersion)
                    return@withContext true
                }
                if (responseCode in 300..399 || responseCode != 409) return@withContext false
                val responseBody = response.body
                val current =
                    runCatching {
                        Json.decodeFromJsonElement<WakeStatus>(
                            Json.parseToJsonElement(responseBody).jsonObject.getValue("current"),
                        )
                    }.getOrNull() ?: return@withContext false
                if (
                    current.campaignId != state.campaignId ||
                    current.selectedDeviceIds.toSet() != state.selectedDeviceIds ||
                    current.state == WakeCampaignState.Satisfied ||
                    current.state == WakeCampaignState.Overridden
                ) {
                    return@withContext false
                }
                nextVersion = current.statusVersion + 1
            }
            false
        }
}
