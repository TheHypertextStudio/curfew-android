package studio.hypertext.curfew.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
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

    private fun testCoordinator(
        enrolled: Boolean = true,
        autoSyncAllowed: Boolean = true,
        operations: List<SyncOutboxEntity> = emptyList(),
        deliver: suspend (SyncOutboxEntity, String) -> SyncRecordDelivery,
        onRecordedSync: (Long) -> Unit = {},
    ): CurfewSyncCoordinator =
        CurfewSyncCoordinator(
            isEnrolled = { enrolled },
            syncPolicy =
                object : SyncPolicy {
                    override fun isMasterAutoSyncEnabled(): Boolean = autoSyncAllowed

                    override fun isWakeAutoSyncEnabled(): Boolean = autoSyncAllowed

                    override fun isAutoSyncAllowed(): Boolean = autoSyncAllowed
                },
            distributePeerKeys = {},
            loadOldestOutbox = { operations },
            acknowledgeOutbox = {},
            recordFailure = {},
            readAccessToken = { "bearer-token" },
            deliverOperation = deliver,
            recordLastSyncedAt = onRecordedSync,
            nowMillis = { 1_700_000_000_000L },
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
