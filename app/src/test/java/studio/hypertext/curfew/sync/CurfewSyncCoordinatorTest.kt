package studio.hypertext.curfew.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.account.TokenRefreshResult
import studio.hypertext.curfew.persistence.SyncOutboxEntity

/**
 * Verifies [CurfewSyncCoordinator] policy gating, HTTP result classification, outbox acknowledgments,
 * and last-synced timestamp persistence.
 */
class CurfewSyncCoordinatorTest {
    @Test
    fun backgroundSyncSkipsWhenAutoSyncDisabledButManualRuns() =
        runBlocking {
            var deliveredCount = 0
            var recordedSyncAt: Long? = null
            val coordinator =
                testCoordinator(
                    autoSyncAllowed = false,
                    operations = listOf(sampleOperation("op-1")),
                    deliver = { _, _ ->
                        deliveredCount++
                        SyncRecordDelivery.DELIVERED
                    },
                    onRecordedSync = { recordedSyncAt = it },
                )

            assertEquals(SyncExecutionResult.SkippedDisabled, coordinator.syncWake(manual = false))
            assertEquals(0, deliveredCount)

            assertEquals(SyncExecutionResult.Success(1), coordinator.syncWake(manual = true))
            assertEquals(1, deliveredCount)
            assertEquals(1_700_000_000_000L, recordedSyncAt)
        }

    @Test
    fun mapsHttpAuthIoAndParseFailuresWithoutMarkingSyncSuccess() =
        runBlocking {
            var recordedSyncAt: Long? = null
            val authCoordinator =
                testCoordinator(
                    operations = listOf(sampleOperation("op-auth")),
                    deliver = { _, _ -> CurfewSyncCoordinator.classifyHttpStatus(401) },
                    onRecordedSync = { recordedSyncAt = it },
                )
            assertEquals(SyncExecutionResult.AuthError, authCoordinator.syncWake(manual = true))
            assertEquals(null, recordedSyncAt)

            val ioCoordinator =
                testCoordinator(
                    operations = listOf(sampleOperation("op-io")),
                    deliver = { _, _ -> CurfewSyncCoordinator.classifyHttpStatus(503) },
                    onRecordedSync = { recordedSyncAt = it },
                )
            assertEquals(SyncExecutionResult.IoError, ioCoordinator.syncWake(manual = true))

            val parseCoordinator =
                testCoordinator(
                    operations = listOf(sampleOperation("op-parse")),
                    deliver = { _, _ -> CurfewSyncCoordinator.classifyHttpStatus(422) },
                    onRecordedSync = { recordedSyncAt = it },
                )
            assertEquals(SyncExecutionResult.ParseError, parseCoordinator.syncWake(manual = true))
            assertTrue(recordedSyncAt == null)
        }

    @Test
    fun refreshesAccessTokenOnceOn401AndRetriesDelivery() =
        runBlocking {
            val seenTokens = mutableListOf<String>()
            var recordedSyncAt: Long? = null
            val coordinator =
                testCoordinator(
                    operations = listOf(sampleOperation("op-refresh")),
                    refreshAccessToken = { failed ->
                        assertEquals("bearer-token", failed)
                        TokenRefreshResult.Refreshed("fresh-token")
                    },
                    deliver = { _, token ->
                        seenTokens += token
                        if (token == "bearer-token") SyncRecordDelivery.AUTH_ERROR else SyncRecordDelivery.DELIVERED
                    },
                    onRecordedSync = { recordedSyncAt = it },
                )

            assertEquals(SyncExecutionResult.Success(1), coordinator.syncWake(manual = false))
            assertEquals(listOf("bearer-token", "fresh-token"), seenTokens)
            assertEquals(1_700_000_000_000L, recordedSyncAt)
        }

    @Test
    fun returnsAuthErrorWhenTokenRefreshIsRejected() =
        runBlocking {
            var refreshCalls = 0
            val coordinator =
                testCoordinator(
                    operations = listOf(sampleOperation("op-rejected")),
                    refreshAccessToken = {
                        refreshCalls++
                        TokenRefreshResult.Rejected(401)
                    },
                    deliver = { _, _ -> SyncRecordDelivery.AUTH_ERROR },
                )

            assertEquals(SyncExecutionResult.AuthError, coordinator.syncWake(manual = false))
            assertEquals(1, refreshCalls)
        }

    @Test
    fun throttlesPeerKeyDistributionForAutomaticSyncButRunsOnManualSync() =
        runBlocking {
            var now = 1_700_000_000_000L
            var peerKeyCalls = 0
            val coordinator =
                testCoordinator(
                    operations = emptyList(),
                    distributePeerKeys = { peerKeyCalls++ },
                    deliver = { _, _ -> SyncRecordDelivery.DELIVERED },
                    nowMillis = { now },
                )

            coordinator.syncWake(manual = false)
            assertEquals(1, peerKeyCalls)

            now += 60_000L
            coordinator.syncWake(manual = false)
            assertEquals(1, peerKeyCalls)

            coordinator.syncWake(manual = true)
            assertEquals(2, peerKeyCalls)

            now += CurfewSyncCoordinator.PEER_KEY_DISTRIBUTION_INTERVAL_MS
            coordinator.syncWake(manual = false)
            assertEquals(3, peerKeyCalls)
        }

    @Test
    fun theMorningUnlockGoesBeforeAllOtherSyncWork() =
        runBlocking {
            val order = mutableListOf<String>()
            val coordinator =
                testCoordinator(
                    operations = listOf(sampleOperation("unlock")),
                    distributePeerKeys = { order += "keys" },
                    deliver = { operation, _ ->
                        order += operation.operationId
                        SyncRecordDelivery.DELIVERED
                    },
                    syncCheckpoints = {
                        order += "checkpoints"
                        SyncRecordDelivery.DELIVERED
                    },
                    syncUnlocks = {
                        order += "history"
                        SyncRecordDelivery.DELIVERED
                    },
                )

            coordinator.syncWake(manual = false)

            assertEquals(listOf("unlock", "keys", "checkpoints", "history"), order)
        }

    @Test
    fun checkpointsSyncWithAnEmptyOutboxAndReportTheirFailure() =
        runBlocking {
            var passes = 0
            val coordinator =
                testCoordinator(
                    deliver = { _, _ -> SyncRecordDelivery.DELIVERED },
                    syncCheckpoints = {
                        passes += 1
                        if (passes == 1) SyncRecordDelivery.DELIVERED else SyncRecordDelivery.IO_ERROR
                    },
                )

            assertEquals(SyncExecutionResult.Success(syncedOperations = 0), coordinator.syncWake(manual = false))
            assertEquals(SyncExecutionResult.IoError, coordinator.syncWake(manual = false))
        }

    @Test
    fun unlocksSyncAfterCheckpointsAndNeverHideTheirFailure() =
        runBlocking {
            var checkpoints = SyncRecordDelivery.DELIVERED
            var unlocks = SyncRecordDelivery.IO_ERROR
            var unlockPasses = 0
            val coordinator =
                testCoordinator(
                    deliver = { _, _ -> SyncRecordDelivery.DELIVERED },
                    syncCheckpoints = { checkpoints },
                    syncUnlocks = {
                        unlockPasses += 1
                        unlocks
                    },
                )

            assertEquals(SyncExecutionResult.IoError, coordinator.syncWake(manual = false))
            checkpoints = SyncRecordDelivery.PARSE_ERROR
            unlocks = SyncRecordDelivery.DELIVERED
            assertEquals(SyncExecutionResult.ParseError, coordinator.syncWake(manual = false))
            assertEquals(2, unlockPasses)
            checkpoints = SyncRecordDelivery.AUTH_ERROR
            assertEquals(SyncExecutionResult.AuthError, coordinator.syncWake(manual = false))
            assertEquals(2, unlockPasses)
        }

    private fun testCoordinator(
        enrolled: Boolean = true,
        autoSyncAllowed: Boolean = true,
        operations: List<SyncOutboxEntity> = emptyList(),
        distributePeerKeys: suspend () -> Unit = {},
        refreshAccessToken: suspend (String) -> TokenRefreshResult = { TokenRefreshResult.MissingCredentials },
        deliver: suspend (SyncOutboxEntity, String) -> SyncRecordDelivery,
        onRecordedSync: (Long) -> Unit = {},
        syncCheckpoints: suspend () -> SyncRecordDelivery = { SyncRecordDelivery.DELIVERED },
        syncUnlocks: suspend () -> SyncRecordDelivery = { SyncRecordDelivery.DELIVERED },
        nowMillis: () -> Long = { 1_700_000_000_000L },
    ): CurfewSyncCoordinator =
        CurfewSyncCoordinator(
            isEnrolled = { enrolled },
            syncPolicy =
                object : SyncPolicy {
                    override fun isMasterAutoSyncEnabled(): Boolean = autoSyncAllowed

                    override fun isWakeAutoSyncEnabled(): Boolean = autoSyncAllowed

                    override fun isAutoSyncAllowed(): Boolean = autoSyncAllowed
                },
            distributePeerKeys = distributePeerKeys,
            loadOldestOutbox = { operations },
            acknowledgeOutbox = {},
            recordFailure = {},
            readAccessToken = { "bearer-token" },
            deliverOperation = deliver,
            recordLastSyncedAt = onRecordedSync,
            refreshAccessToken = refreshAccessToken,
            syncCheckpoints = syncCheckpoints,
            syncUnlocks = syncUnlocks,
            nowMillis = nowMillis,
        )

    private fun sampleOperation(id: String): SyncOutboxEntity =
        SyncOutboxEntity(
            operationId = id,
            namespace = "campaigns",
            encryptedPayload = """{"ok":true}""".toByteArray(),
            createdAt = 1L,
            attemptCount = 0,
        )
}
