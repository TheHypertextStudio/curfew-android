package studio.hypertext.curfew.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import studio.hypertext.curfew.account.DeviceProofAuthException
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.account.OAuthTokenRefresher
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.alarm.AlarmCampaignState
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.platform.AlarmRuntimeRepository
import studio.hypertext.curfew.protocols.WakeCampaignState
import studio.hypertext.curfew.protocols.WakeStatus
import studio.hypertext.curfew.security.AndroidKeystoreSecretStore
import java.net.URI
import java.time.Instant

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

class WakeStatusPublisher(
    context: Context,
) {
    private val appContext = context.applicationContext

    suspend fun publish(
        state: AlarmCampaignState,
        updatedAt: Instant = Instant.now(),
    ): Boolean =
        withContext(Dispatchers.IO) {
            var accessToken =
                AndroidKeystoreSecretStore(appContext)
                    .get(ProductionServices.ACCESS_TOKEN_KEY)
                    ?.toString(Charsets.UTF_8)
                    ?: return@withContext false
            val repository = AlarmRuntimeRepository(appContext)
            var nextVersion = repository.statusVersion(state.campaignId) + 1
            val endpoint = URI("${ProductionServices.SYNC_ORIGIN}/sync/wake/status")
            val proofAuthenticator = NativeDeviceProofAuthenticator(appContext)
            val deviceId = proofAuthenticator.deviceId()
            var refreshedOnce = false
            repeat(3) {
                val status = WakeStatusFactory.create(state, nextVersion, updatedAt)
                val jsonBody = Json.encodeToString(status)
                val response =
                    try {
                        val proof =
                            proofAuthenticator.proof(
                                accessToken = accessToken,
                                method = "POST",
                                canonicalUrl = endpoint.toASCIIString(),
                                jsonBody = jsonBody,
                            )
                        val request =
                            Request
                                .Builder()
                                .url(endpoint.toASCIIString())
                                .post(jsonBody.toRequestBody(CurfewHttpClient.JSON_MEDIA_TYPE))
                                .header("Accept", "application/json")
                                .header("Authorization", "Bearer $accessToken")
                                .header("X-Curfew-Device-ID", deviceId)
                                .header("DPoP", proof)
                                .build()
                        CurfewHttpClient.execute(request)
                    } catch (authFailure: DeviceProofAuthException) {
                        BoundedHttpResponse(authFailure.statusCode, "")
                    }
                val responseCode = response.statusCode
                if (responseCode in 200..299) {
                    repository.save(state, writerCounter = nextVersion)
                    return@withContext true
                }
                if ((responseCode == 401 || responseCode == 403) && !refreshedOnce) {
                    refreshedOnce = true
                    val refresh = OAuthTokenRefresher.shared(appContext).refresh(accessToken)
                    if (refresh is TokenRefreshResult.Refreshed) {
                        accessToken = refresh.accessToken
                        return@repeat
                    }
                    return@withContext false
                }
                if (responseCode in 300..399 || responseCode != 409) return@withContext false
                val errorBody = response.body
                val current =
                    runCatching {
                        Json.decodeFromJsonElement<WakeStatus>(
                            Json.parseToJsonElement(errorBody).jsonObject.getValue("current"),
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
