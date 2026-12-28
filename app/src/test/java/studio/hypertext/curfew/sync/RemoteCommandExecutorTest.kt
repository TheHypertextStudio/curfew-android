package studio.hypertext.curfew.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.protocols.CommandCommandEnvelope
import studio.hypertext.curfew.protocols.CommandType
import studio.hypertext.curfew.protocols.DAcknowledgement
import studio.hypertext.curfew.protocols.RejectionCode
import studio.hypertext.curfew.protocols.RemoteCommandDelivery
import studio.hypertext.curfew.protocols.RemoteCommandDeliveryBatch
import studio.hypertext.curfew.protocols.RemoteCommandResult
import studio.hypertext.curfew.protocols.RemoteCommandResultStage
import studio.hypertext.curfew.protocols.SignedRemoteCommandResultReceiptEnvelope
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.COMMAND_ID
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.DEVICE_ID
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.IDEMPOTENCY_KEY
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.SCHEDULE_DIGEST
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.STATUS_VERSION
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.USER_ID
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.commandPayloadJson
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.jwks
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.now
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.signCommand
import studio.hypertext.curfew.sync.RemoteCommandTestFixtures.signReceipt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Unit tests for [RemoteCommandExecutor] lifecycle, strengthening-only lockouts, and durable outbox receipts. */
class RemoteCommandExecutorTest {
    private val keyPair = generateRecordKeys()
    private val rotatedKeyPair = generateRecordKeys()

    private class MemoryStorage : RemoteCommandStateStorage {
        var state = RemoteCommandState()

        override suspend fun load(): RemoteCommandState = state

        override suspend fun save(state: RemoteCommandState) {
            this.state = state
        }
    }

    private class FakeTransport(
        var jwksResponse: CachedRemoteCommandJwks?,
        var batch: RemoteCommandDeliveryBatch = RemoteCommandDeliveryBatch(emptyList()),
        var receiptBuilder: (RemoteCommandResult) -> SignedRemoteCommandResultReceiptEnvelope?,
    ) : RemoteCommandTransport {
        val acknowledged = mutableListOf<DAcknowledgement>()
        val submittedResults = mutableListOf<RemoteCommandResult>()
        var jwksFetches = 0

        override suspend fun fetchJwks(): CachedRemoteCommandJwks? {
            jwksFetches++
            return jwksResponse
        }

        override suspend fun fetchCommands(): RemoteCommandDeliveryBatch? = batch

        override suspend fun acknowledgeDelivery(acknowledgement: DAcknowledgement): Boolean {
            acknowledged += acknowledgement
            return true
        }

        override suspend fun submitResult(result: RemoteCommandResult): SignedRemoteCommandResultReceiptEnvelope? {
            submittedResults += result
            return receiptBuilder(result)
        }
    }

    private fun delivery(
        compactJws: String,
        cursor: String = "018f4f454d347d98a6c54de1bd63a21c",
    ) = RemoteCommandDelivery(
        commandEnvelope = CommandCommandEnvelope(compactJws),
        cursor = cursor,
        type = CommandType.Command,
    )

    private fun snapshot(
        publishedVersion: Long? = STATUS_VERSION,
        publishedDigest: String? = SCHEDULE_DIGEST,
        protectionAvailable: Boolean = true,
        hasChosenApps: Boolean = true,
    ) = RemoteCommandDeviceSnapshot(
        userId = USER_ID,
        deviceId = DEVICE_ID,
        publishedStatusVersion = publishedVersion,
        publishedScheduleDigest = publishedDigest,
        protectionAvailable = protectionAvailable,
        hasChosenApps = hasChosenApps,
    )

    private fun executor(
        storage: MemoryStorage,
        transport: FakeTransport,
        deviceSnapshot: RemoteCommandDeviceSnapshot? = snapshot(),
        activeExpiryMs: () -> Long? = { null },
        setActiveExpiryMs: (Long) -> Unit = {},
        nextUnlock: suspend (Instant) -> Instant? = { null },
        onPublishStatus: () -> Unit = {},
    ) = RemoteCommandExecutor(
        storage = storage,
        transport = transport,
        loadDeviceSnapshot = { deviceSnapshot },
        applyLock = { targetMs, _, _ ->
            val current = activeExpiryMs()
            val effective = if (current != null) maxOf(current, targetMs) else targetMs
            setActiveExpiryMs(effective)
            effective
        },
        nextScheduledUnlock = nextUnlock,
        publishStatus = onPublishStatus,
        nowEpochMs = { now.toEpochMilliseconds() },
        elapsedRealtimeMs = { 50_000L },
        ioDispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun appliesFixedDurationLockClearsOutboxOnValidReceiptAndPublishesStatus() =
        runBlocking {
            val storage = MemoryStorage()
            val command = signCommand(keyPair, commandPayloadJson(sequence = 1L))
            val transport =
                FakeTransport(
                    jwksResponse = CachedRemoteCommandJwks(jwks(keyPair), now.toEpochMilliseconds(), 300L),
                    batch = RemoteCommandDeliveryBatch(listOf(delivery(command.compactJws))),
                    receiptBuilder = { signReceipt(keyPair, it) },
                )
            var lockExpiry: Long? = null
            var publishedCount = 0
            val exec =
                executor(
                    storage = storage,
                    transport = transport,
                    activeExpiryMs = { lockExpiry },
                    setActiveExpiryMs = { lockExpiry = it },
                    onPublishStatus = { publishedCount++ },
                )

            assertTrue(exec.reconcile())
            assertEquals((now + 1800.seconds).toEpochMilliseconds(), lockExpiry)
            assertEquals(1, publishedCount)
            assertEquals(1, transport.acknowledged.size)
            assertEquals(1, transport.submittedResults.size)
            assertEquals(RemoteCommandResultStage.Applied, transport.submittedResults.single().stage)
            assertEquals(1L, storage.state.highestSequence)
            assertTrue(storage.state.pendingResults.isEmpty())
        }

    @Test
    fun shorterCommandNeverShortensAnActiveLongerSession() =
        runBlocking {
            val storage = MemoryStorage()
            val existingLongExpiry = (now + 7200.seconds).toEpochMilliseconds()
            var lockExpiry: Long? = existingLongExpiry
            val command = signCommand(keyPair, commandPayloadJson(sequence = 2L))
            val transport =
                FakeTransport(
                    jwksResponse = CachedRemoteCommandJwks(jwks(keyPair), now.toEpochMilliseconds(), 300L),
                    batch = RemoteCommandDeliveryBatch(listOf(delivery(command.compactJws))),
                    receiptBuilder = { signReceipt(keyPair, it) },
                )

            assertTrue(
                executor(
                    storage = storage,
                    transport = transport,
                    activeExpiryMs = { lockExpiry },
                    setActiveExpiryMs = { lockExpiry = it },
                ).reconcile(),
            )
            assertEquals(existingLongExpiry, lockExpiry)
            assertEquals(
                Instant.fromEpochMilliseconds(existingLongExpiry).toString(),
                transport.submittedResults.single().appliedDeadline,
            )
        }

    @Test
    fun resolvesNextScheduledUnlockAndRejectsMissingUnlockDeadline() =
        runBlocking {
            val storage = MemoryStorage()
            val unlockAt = now + 28_800.seconds
            val cmd =
                signCommand(
                    keyPair,
                    commandPayloadJson(
                        sequence = 1L,
                        deadlinePolicy = buildJsonObject { put("kind", "next_scheduled_unlock") },
                    ),
                )
            val transport =
                FakeTransport(
                    jwksResponse = CachedRemoteCommandJwks(jwks(keyPair), now.toEpochMilliseconds(), 300L),
                    batch = RemoteCommandDeliveryBatch(listOf(delivery(cmd.compactJws))),
                    receiptBuilder = { signReceipt(keyPair, it) },
                )
            var lockExpiry: Long? = null
            assertTrue(
                executor(
                    storage = storage,
                    transport = transport,
                    activeExpiryMs = { lockExpiry },
                    setActiveExpiryMs = { lockExpiry = it },
                    nextUnlock = { unlockAt },
                ).reconcile(),
            )
            assertEquals(unlockAt.toEpochMilliseconds(), lockExpiry)

            val cmd2 =
                signCommand(
                    keyPair,
                    commandPayloadJson(
                        commandId = "018f4f45-4d34-7d98-a6c5-4de1bd63a21d",
                        idempotencyKey = "BbCdEfGhIjKlMnOpQrStUvWx",
                        sequence = 2L,
                        deadlinePolicy = buildJsonObject { put("kind", "next_scheduled_unlock") },
                    ),
                )
            transport.batch = RemoteCommandDeliveryBatch(listOf(delivery(cmd2.compactJws, "cursor2")))
            assertFalse(executor(storage, transport, nextUnlock = { null }).reconcile())
            assertEquals(RejectionCode.InvalidDeadline, transport.submittedResults.last().rejectionCode)
        }

    @Test
    fun reportsExpiredAndOutOfOrderCommands() =
        runBlocking {
            val storage =
                MemoryStorage().apply {
                    state =
                        RemoteCommandState(bindingUserId = USER_ID, bindingDeviceId = DEVICE_ID, highestSequence = 5L)
                }
            val transport =
                FakeTransport(
                    jwksResponse = CachedRemoteCommandJwks(jwks(keyPair), now.toEpochMilliseconds(), 300L),
                    receiptBuilder = { signReceipt(keyPair, it) },
                )

            val expired =
                signCommand(
                    keyPair,
                    commandPayloadJson(
                        idempotencyKey = "ExpiredKey000000000001",
                        sequence = 6L,
                        issuedAt = now - 60.seconds,
                        expiresAt = now - 1.seconds,
                    ),
                )
            transport.batch = RemoteCommandDeliveryBatch(listOf(delivery(expired.compactJws, "c1")))
            assertFalse(executor(storage, transport).reconcile())
            assertEquals(RemoteCommandResultStage.Expired, transport.submittedResults.last().stage)

            val outOfOrder =
                signCommand(
                    keyPair,
                    commandPayloadJson(idempotencyKey = "OutOfOrderKey000000001", sequence = 5L),
                )
            transport.batch = RemoteCommandDeliveryBatch(listOf(delivery(outOfOrder.compactJws, "c2")))
            assertFalse(executor(storage, transport).reconcile())
            assertEquals(RejectionCode.OutOfOrder, transport.submittedResults.last().rejectionCode)
        }

    @Test
    fun reportsStaleIneligibleAndDeviceUnavailableCommands() =
        runBlocking {
            val storage =
                MemoryStorage().apply {
                    state =
                        RemoteCommandState(bindingUserId = USER_ID, bindingDeviceId = DEVICE_ID, highestSequence = 5L)
                }
            val transport =
                FakeTransport(
                    jwksResponse = CachedRemoteCommandJwks(jwks(keyPair), now.toEpochMilliseconds(), 300L),
                    receiptBuilder = { signReceipt(keyPair, it) },
                )

            val stale =
                signCommand(
                    keyPair,
                    commandPayloadJson(idempotencyKey = "StaleStatusKey00000001", sequence = 6L, statusVersion = 99L),
                )
            transport.batch = RemoteCommandDeliveryBatch(listOf(delivery(stale.compactJws, "c3")))
            assertFalse(executor(storage, transport).reconcile())
            assertEquals(RejectionCode.StaleStatus, transport.submittedResults.last().rejectionCode)

            val ineligible =
                signCommand(keyPair, commandPayloadJson(idempotencyKey = "IneligibleKey000000001", sequence = 7L))
            transport.batch = RemoteCommandDeliveryBatch(listOf(delivery(ineligible.compactJws, "c4")))
            assertFalse(executor(storage, transport, deviceSnapshot = snapshot(hasChosenApps = false)).reconcile())
            assertEquals(RejectionCode.Ineligible, transport.submittedResults.last().rejectionCode)

            val unavailable =
                signCommand(keyPair, commandPayloadJson(idempotencyKey = "UnavailableKey00000001", sequence = 8L))
            transport.batch = RemoteCommandDeliveryBatch(listOf(delivery(unavailable.compactJws, "c5")))
            assertFalse(
                executor(storage, transport, deviceSnapshot = snapshot(protectionAvailable = false)).reconcile(),
            )
            assertEquals(RejectionCode.DeviceUnavailable, transport.submittedResults.last().rejectionCode)
        }

    @Test
    fun keepsPendingResultInOutboxWhenReceiptIsInvalidOrMismatched() =
        runBlocking {
            val storage = MemoryStorage()
            val command = signCommand(keyPair, commandPayloadJson(sequence = 1L))
            val transport =
                FakeTransport(
                    jwksResponse = CachedRemoteCommandJwks(jwks(keyPair), now.toEpochMilliseconds(), 300L),
                    batch = RemoteCommandDeliveryBatch(listOf(delivery(command.compactJws))),
                    receiptBuilder = {
                        signReceipt(keyPair, it, digestOverride = "ccccccccccccccccccccccccccccccccccccccccccc")
                    },
                )
            assertTrue(executor(storage, transport).reconcile())
            assertEquals(1, storage.state.pendingResults.size)

            transport.receiptBuilder =
                { signReceipt(keyPair, it, expiresAt = now - 1.seconds, acceptedAt = now - 30.seconds) }
            transport.batch = RemoteCommandDeliveryBatch(emptyList())
            assertFalse(executor(storage, transport).reconcile())
            assertEquals(1, storage.state.pendingResults.size)

            transport.receiptBuilder = { signReceipt(keyPair, it) }
            assertFalse(executor(storage, transport).reconcile())
            assertTrue(storage.state.pendingResults.isEmpty())
            assertEquals(COMMAND_ID, storage.state.resultsByIdempotencyKey[IDEMPOTENCY_KEY]?.commandId)
        }

    @Test
    fun refreshesJwksOnceOnUnknownKidAndDropsInvalidEnvelopes() =
        runBlocking {
            val storage =
                MemoryStorage().apply {
                    state =
                        RemoteCommandState(
                            bindingUserId = USER_ID,
                            bindingDeviceId = DEVICE_ID,
                            cachedJwks =
                                CachedRemoteCommandJwks(
                                    jwks(keyPair, kid = "old-key"),
                                    now.toEpochMilliseconds(),
                                    300L,
                                ),
                        )
                }
            val rotatedCommand = signCommand(rotatedKeyPair, commandPayloadJson(sequence = 1L), kid = "rotated-key")
            val forgedCommand = signCommand(keyPair, commandPayloadJson(sequence = 2L), kid = "rotated-key")
            val transport =
                FakeTransport(
                    jwksResponse =
                        CachedRemoteCommandJwks(
                            jwks(rotatedKeyPair, kid = "rotated-key"),
                            now.toEpochMilliseconds(),
                            300L,
                        ),
                    batch =
                        RemoteCommandDeliveryBatch(
                            listOf(delivery(rotatedCommand.compactJws, "c1"), delivery(forgedCommand.compactJws, "c2")),
                        ),
                    receiptBuilder = { signReceipt(rotatedKeyPair, it, kid = "rotated-key") },
                )

            assertTrue(executor(storage, transport).reconcile())
            assertEquals(1, transport.jwksFetches)
            assertEquals(1, transport.submittedResults.size)
            assertEquals(1L, storage.state.highestSequence)
        }
}
