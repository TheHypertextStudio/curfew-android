package studio.hypertext.curfew.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.enforcement.EnforcementPurpose
import studio.hypertext.curfew.enforcement.WorkBlockExitRecord
import studio.hypertext.curfew.persistence.AlarmRecoveryAuditEntity
import studio.hypertext.curfew.protocols.AuthorizedBy
import studio.hypertext.curfew.protocols.OverrideStatus
import studio.hypertext.curfew.protocols.RemoteOverride
import studio.hypertext.curfew.protocols.UnlockAuthority
import studio.hypertext.curfew.protocols.UnlockSubject

/** Specifies how each early unlock on this phone becomes the record every Curfew app shares. */
class EarlyUnlocksTest {
    private val phone = "dddddddd-0000-4000-8000-000000000001"
    private val tablet = "dddddddd-0000-4000-8000-000000000002"
    private val exit = WorkBlockExitRecord("session", "Deep work", "A call came in", 1_000L, 1_800_000_000_000L)

    @Test
    fun `a work block exit keeps its name, reason and end time, with no set length`() {
        val record = EarlyUnlocks.fromWorkBlockExit(exit)
        assertEquals(UnlockSubject.WorkBlock, record.kind)
        assertEquals(UnlockAuthority.Device, record.authorizedBy)
        assertEquals("Deep work", record.label)
        assertEquals("A call came in", record.reason)
        assertEquals("2027-01-15T08:00:00Z", record.startsAt)
        assertNull(record.durationMinutes)
    }

    @Test
    fun `the same exit always gets the same valid ID and another exit gets its own`() {
        val id = EarlyUnlocks.fromWorkBlockExit(exit).id
        assertTrue(EarlyUnlocks.isCanonicalId(id))
        // Fixed on purpose: a different ID would duplicate history that is already on the account.
        assertEquals(
            java.util.UUID
                .nameUUIDFromBytes("curfew.unlock.work_block:session:1800000000000".toByteArray())
                .toString(),
            id,
        )
        assertEquals(id, EarlyUnlocks.fromWorkBlockExit(exit.copy()).id)
        assertNotEquals(id, EarlyUnlocks.fromWorkBlockExit(exit.copy(sessionId = "other")).id)
    }

    @Test
    fun `a bedtime ended early is recorded as a lock, with its reason and no name`() {
        val bedtime = exit.copy(label = "", purpose = EnforcementPurpose.BEDTIME)
        val record = EarlyUnlocks.fromWorkBlockExit(bedtime)
        assertEquals(UnlockSubject.Lock, record.kind)
        assertEquals(UnlockAuthority.Device, record.authorizedBy)
        assertEquals("A call came in", record.reason)
        assertNull(record.label)
        assertNotEquals(EarlyUnlocks.fromWorkBlockExit(exit).id, record.id)
        val sent = record.copy(targetDeviceIds = listOf(phone))
        assertEquals(sent, UnlockRecordCodec.encode(sent)?.let(UnlockRecordCodec::decode))
    }

    @Test
    fun `a blank name is left out and a long one stops at 200 characters`() {
        assertNull(EarlyUnlocks.fromWorkBlockExit(exit.copy(label = "  ")).label)
        assertEquals("😀".repeat(200), EarlyUnlocks.fromWorkBlockExit(exit.copy(label = "😀".repeat(201))).label)
    }

    @Test
    fun `an alarm recovery keeps its request ID and whole reason`() {
        val reason = "x".repeat(700)
        val record = EarlyUnlocks.fromAlarmRecovery(AlarmRecoveryAuditEntity(phone, "campaign", " $reason ", 0L))
        assertEquals(phone, record.id)
        assertEquals(UnlockSubject.Alarm, record.kind)
        assertEquals(reason, record.reason)
        val old = EarlyUnlocks.fromAlarmRecovery(AlarmRecoveryAuditEntity("legacy", "campaign", reason, 0L))
        assertTrue(EarlyUnlocks.isCanonicalId(old.id))
    }

    @Test
    fun `a remote override is described by its own ID, targets, length and authority`() {
        val record = requireNotNull(EarlyUnlocks.fromRemoteOverride(override(), phone))
        assertEquals(override().overrideId, record.id)
        assertEquals(listOf(phone, tablet), record.targetDeviceIds)
        assertEquals(30L, record.durationMinutes)
        assertEquals("2026-12-25T07:00:00Z", record.startsAt)
        assertEquals("Owner asked", record.reason)
        val authorities =
            AuthorizedBy.entries.associateWith {
                EarlyUnlocks.fromRemoteOverride(override().copy(authorizedBy = it), phone)?.authorizedBy?.value
            }
        assertEquals(AuthorizedBy.entries.associateWith { it.value }, authorities)
    }

    @Test
    fun `only the first target device records a remote override`() {
        assertNull(EarlyUnlocks.fromRemoteOverride(override(), tablet))
    }

    @Test
    fun `typing stops at 500 characters and never splits an emoji`() {
        assertEquals("a".repeat(500), UnlockReason.limitTyped("a".repeat(501)))
        assertEquals("a".repeat(499) + "😀", UnlockReason.limitTyped("a".repeat(499) + "😀😀"))
        assertEquals(" short ", UnlockReason.limitTyped(" short "))
    }

    @Test
    fun `the codec refuses a record outside the shared format instead of changing it`() {
        val valid = requireNotNull(EarlyUnlocks.fromRemoteOverride(override(), phone))
        assertEquals(valid, UnlockRecordCodec.decode(requireNotNull(UnlockRecordCodec.encode(valid))))
        assertEquals(
            valid.copy(reason = "😀".repeat(500)),
            UnlockRecordCodec.encode(valid.copy(reason = "😀".repeat(500)))?.let(UnlockRecordCodec::decode),
        )
        val invalid =
            listOf(
                valid.copy(reason = "a".repeat(501)),
                valid.copy(reason = " "),
                valid.copy(id = "legacy"),
                valid.copy(label = ""),
                valid.copy(durationMinutes = 0),
                valid.copy(durationMinutes = 1_441),
                valid.copy(schemaVersion = 2),
                valid.copy(startsAt = "yesterday"),
                valid.copy(targetDeviceIds = emptyList()),
                valid.copy(targetDeviceIds = listOf(phone, phone)),
            )
        invalid.forEach { assertNull(it.toString(), UnlockRecordCodec.encode(it)) }
    }

    private fun override() =
        RemoteOverride(
            authorizedBy = AuthorizedBy.FreshWebAal2,
            durationMinutes = 30,
            overrideId = "eeeeeeee-0000-4000-8000-000000000001",
            reason = " Owner asked ",
            requestId = "eeeeeeee-0000-4000-8000-000000000002",
            startsAt = "2026-12-25T07:00:00Z",
            status = OverrideStatus.Active,
            targetDeviceIds = listOf(phone, tablet),
        )
}
