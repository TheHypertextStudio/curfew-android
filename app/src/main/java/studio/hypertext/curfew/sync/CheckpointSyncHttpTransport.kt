package studio.hypertext.curfew.sync

import android.content.Context
import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import studio.hypertext.curfew.account.NativeAccountRecoveryTransport
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.alarm.sharedWeek
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.persistence.CheckpointRepository
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.persistence.SyncOutboxDao
import studio.hypertext.curfew.persistence.UnlockRepository
import studio.hypertext.curfew.platform.CheckpointNotifier
import studio.hypertext.curfew.platform.CheckpointScheduling
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import studio.hypertext.curfew.protocols.EncryptedRecord
import studio.hypertext.curfew.protocols.EncryptedRecordNamespace
import studio.hypertext.curfew.security.AccountKeyMaterialStore
import studio.hypertext.curfew.security.AndroidDeviceSigner

/** Reads and writes checkpoint records at `/sync/records` with this device's proof of possession. */
internal class CheckpointSyncHttpTransport(
    context: Context,
    httpClient: HttpClient,
    private val authenticator: NativeDeviceProofAuthenticator,
) : CheckpointSyncTransport {
    private val devices = NativeAccountRecoveryTransport(context, httpClient)
    private val preferences = CurfewPreferences(context)
    private val client = CurfewAuthenticatedClient.forContext(context, httpClient, authenticator)

    override fun currentDeviceId(): String = authenticator.deviceId()

    override suspend fun listDevices(): List<AccountDeviceEnrollment> =
        devices.listDevices().also { listed ->
            listed.firstOrNull { it.deviceId == currentDeviceId() }?.let {
                preferences.recordAccountKeyEpoch(it.keyEpoch)
            }
        }

    override suspend fun fetch(namespace: EncryptedRecordNamespace): List<EncryptedRecord> {
        val response =
            client.execute(
                method = HttpMethod.Get,
                endpoint = "$RECORDS_URL?namespace=${namespace.value}",
                maxBytes = MAX_RECORDS_BYTES,
            )
        val delivery = CurfewSyncCoordinator.classifyHttpStatus(response.statusCode)
        if (delivery != SyncRecordDelivery.DELIVERED) throw CheckpointSyncException(delivery)
        return Json.parseToJsonElement(response.body).jsonArray.mapNotNull { element ->
            runCatching { checkpointWireJson.decodeFromJsonElement<EncryptedRecord>(element) }.getOrNull()
        }
    }

    override suspend fun upload(record: EncryptedRecord): Int =
        client
            .execute(method = HttpMethod.Post, endpoint = RECORDS_URL, jsonBody = Json.encodeToString(record))
            .statusCode

    private companion object {
        val RECORDS_URL = "${ProductionServices.SYNC_ORIGIN}/sync/records"

        // The server returns a whole namespace at once. An entry is about 1 KB, so this holds years of them.
        const val MAX_RECORDS_BYTES = 16 * 1024 * 1024
    }
}

/** Builds the production [AccountWakeReleaseReader] over the Keystore and the sync service. */
internal fun androidWakeReleaseReader(
    appContext: Context,
    proofAuthenticator: NativeDeviceProofAuthenticator,
    httpClient: HttpClient = CurfewHttpClient.shared,
): AccountWakeReleaseReader =
    AccountWakeReleaseReader(
        transport = CheckpointSyncHttpTransport(appContext, httpClient, proofAuthenticator),
        rootKey = { AccountKeyMaterialStore(appContext).accountRootKey() },
    )

/** Builds the production [CheckpointSynchronizer] over Room, the Keystore, and the sync service. */
internal fun androidCheckpointSynchronizer(
    appContext: Context,
    preferences: CurfewPreferences,
    outboxDao: SyncOutboxDao,
    proofAuthenticator: NativeDeviceProofAuthenticator,
    httpClient: HttpClient,
): CheckpointSynchronizer {
    val repository = CheckpointRepository(appContext)
    return CheckpointSynchronizer(
        repository = repository,
        transport = CheckpointSyncHttpTransport(appContext, httpClient, proofAuthenticator),
        rootKey = { AccountKeyMaterialStore(appContext).accountRootKey() },
        signer = AndroidDeviceSigner(),
        reserveWriterCounter = {
            RecordWriterOrder.reserveWhenDrained(outboxDao::oldest, preferences::nextWriterCounter)
        },
        historyClearedAt = preferences::checkpointHistoryClearedAt,
        onDefinitionsChanged = { changed ->
            CheckpointScheduling.rescheduleAll(appContext, knownIds = changed)
            val active = repository.definitions().map { it.id }.toSet()
            (changed - active).forEach { CheckpointNotifier.cancel(appContext, it) }
        },
    )
}

/** Builds the production [UnlockSynchronizer] over Room, the Keystore, and the sync service. */
internal fun androidUnlockSynchronizer(
    appContext: Context,
    preferences: CurfewPreferences,
    outboxDao: SyncOutboxDao,
    proofAuthenticator: NativeDeviceProofAuthenticator,
    httpClient: HttpClient,
): UnlockSynchronizer =
    UnlockSynchronizer(
        repository = UnlockRepository(appContext),
        transport = CheckpointSyncHttpTransport(appContext, httpClient, proofAuthenticator),
        rootKey = { AccountKeyMaterialStore(appContext).accountRootKey() },
        signer = AndroidDeviceSigner(),
        reserveWriterCounter = {
            RecordWriterOrder.reserveWhenDrained(outboxDao::oldest, preferences::nextWriterCounter)
        },
    )

/** Builds the production [ScheduleSynchronizer] over the saved alarm, the Keystore, and the sync service. */
internal fun androidScheduleSynchronizer(
    appContext: Context,
    preferences: CurfewPreferences,
    outboxDao: SyncOutboxDao,
    proofAuthenticator: NativeDeviceProofAuthenticator,
    httpClient: HttpClient,
): ScheduleSynchronizer {
    val scheduler = SunriseScheduler(appContext)
    return ScheduleSynchronizer(
        week =
            AlarmSharedWeekStore(
                readWeek = { scheduler.saved()?.sharedWeek },
                adoptWeek = { scheduler.adopt(it) },
                readAgreed = preferences::sharedWeek,
                writeAgreed = preferences::recordSharedWeek,
            ),
        transport = CheckpointSyncHttpTransport(appContext, httpClient, proofAuthenticator),
        rootKey = { AccountKeyMaterialStore(appContext).accountRootKey() },
        signer = AndroidDeviceSigner(),
        reserveWriterCounter = {
            RecordWriterOrder.reserveWhenDrained(outboxDao::oldest, preferences::nextWriterCounter)
        },
    )
}
