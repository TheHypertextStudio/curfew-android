package studio.hypertext.curfew.enforcement

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.toInstant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.hypertext.curfew.docket.DocketActiveWork
import studio.hypertext.curfew.docket.DocketActiveWorkTask
import studio.hypertext.curfew.docket.DocketTrackingState

/**
 * Tests how the schedule, calendar, and Docket sources start and end protected work blocks, and
 * how the reconciler merges overlapping claims without ever shortening a block.
 */
class WorkBlockSourcesTest {
    private val zone = TimeZoneContext.System.get("America/Chicago")

    /** Wednesday 2026-12-16 at [hour]:[minute] in [zone], as epoch milliseconds. */
    private fun at(
        hour: Int,
        minute: Int = 0,
        second: Int = 0,
    ) = LocalDateTime(2026, 12, 16, hour, minute, second, 0)
        .toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
        .toEpochMilliseconds()

    private val settings =
        WorkBlockSettings(
            defaultPackages = setOf("com.slack"),
            profiles = listOf(AllowListProfile("Writing", setOf("com.google.android.apps.docs"))),
            schedule = listOf(WeeklyWorkWindow("morning", ScheduleWorkSource.WEEKDAYS, 9 * 60, 12 * 60, "Writing")),
        )

    private var ids = 0

    private fun reconcile(
        current: EnforcementSession?,
        claims: List<WorkBlockClaim>,
        now: Long,
        suppressed: Set<String> = emptySet(),
    ) = WorkBlockReconciler.reconcile(current, claims, suppressed, now, now / 10, { "block-${++ids}" })

    @Test
    fun `schedule window starts exactly at its start boundary`() {
        assertTrue(ScheduleWorkSource.claimsAt(settings, at(8, 59, 59), zone).isEmpty())
        val claims = ScheduleWorkSource.claimsAt(settings, at(9), zone)
        assertEquals(1, claims.size)
        assertEquals(at(9), claims.single().startEpochMs)
        assertEquals(at(12), claims.single().endEpochMs)
        assertEquals(setOf("com.google.android.apps.docs"), claims.single().allowedPackages)
    }

    @Test
    fun `schedule block ends exactly at its end boundary`() {
        val started = reconcile(null, ScheduleWorkSource.claimsAt(settings, at(9), zone), at(9)).session
        assertEquals(EnforcementSessionState.ACTIVE, started?.state)
        assertTrue(ScheduleWorkSource.claimsAt(settings, at(12), zone).isEmpty())
        val ended = reconcile(started, emptyList(), at(12)).session
        assertEquals(EnforcementSessionState.EXPIRED, ended?.state)
    }

    @Test
    fun `schedule skips days outside the window`() {
        val saturday =
            LocalDateTime(2026, 12, 19, 10, 0, 0, 0)
                .toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
                .toEpochMilliseconds()
        assertTrue(ScheduleWorkSource.claimsAt(settings, saturday, zone).isEmpty())
    }

    @Test
    fun `next schedule boundary is the coming start or end`() {
        assertEquals(at(9), ScheduleWorkSource.nextBoundaryAfter(settings, at(7), zone))
        assertEquals(at(12), ScheduleWorkSource.nextBoundaryAfter(settings, at(9), zone))
    }

    @Test
    fun `calendar event starts a block with the profile its title names`() {
        val events =
            listOf(
                CalendarEventInstance(1, "  writing ", at(14), at(15), allDay = false),
                CalendarEventInstance(2, "Standup", at(14), at(14, 30), allDay = false),
                CalendarEventInstance(3, "Holiday", at(0), at(23, 59), allDay = true),
            )
        assertTrue(CalendarWorkSource.claimsAt(settings, events, at(13, 59)).isEmpty())
        val claims = CalendarWorkSource.claimsAt(settings, events, at(14))
        assertEquals(listOf("writing", "Standup"), claims.map { it.label })
        assertEquals(setOf("com.google.android.apps.docs"), claims[0].allowedPackages)
        assertEquals(setOf("com.slack"), claims[1].allowedPackages)
        val session = reconcile(null, claims, at(14)).session!!
        assertEquals(EnforcementPurpose.PROTECTED_WORK, session.purpose)
        assertEquals(at(15), session.wallClockExpiryEpochMs)
    }

    @Test
    fun `calendar notes travel with the claim for the judge, cut to the protocol limit`() {
        val notes = "  Outline the launch post in Docs. " + "x".repeat(5_000)
        val claim =
            CalendarWorkSource
                .claimsAt(settings, listOf(CalendarEventInstance(4, "Launch", at(14), at(15), false, notes)), at(14))
                .single()
        assertTrue(claim.details.startsWith("Outline the launch post in Docs."))
        assertEquals(WorkBlockClaim.DETAILS_LIMIT, claim.details.length)
    }

    private fun docket(
        tracking: DocketTrackingState,
        stateType: String = "started",
    ) = DocketActiveWork(
        schemaVersion = "active-work/1",
        tracking = tracking,
        recordId = "record-1",
        task = DocketActiveWorkTask("task-1", "org-1", "Write the launch post", stateType),
    )

    @Test
    fun `docket running task starts a block and completing it ends the block`() {
        val running = DocketWorkSource.claimsFor(settings, docket(DocketTrackingState.RUNNING), at(10))
        val started = reconcile(null, running, at(10)).session!!
        assertEquals(EnforcementSessionState.ACTIVE, started.state)
        assertEquals("Write the launch post", started.label)
        assertNull(started.claims.single().endEpochMs)

        val stillRunning = DocketWorkSource.claimsFor(settings, docket(DocketTrackingState.RUNNING), at(11))
        assertEquals(EnforcementSessionState.ACTIVE, reconcile(started, stillRunning, at(11)).session?.state)

        val completed = DocketWorkSource.claimsFor(settings, docket(DocketTrackingState.RUNNING, "completed"), at(11))
        assertTrue(completed.isEmpty())
        assertEquals(EnforcementSessionState.EXPIRED, reconcile(started, completed, at(11)).session?.state)
        assertTrue(DocketWorkSource.claimsFor(settings, docket(DocketTrackingState.PAUSED), at(11)).isEmpty())
    }

    @Test
    fun `overlapping sources merge their allow lists and keep the later end`() {
        val schedule = ScheduleWorkSource.claimsAt(settings, at(11), zone)
        val started = reconcile(null, schedule, at(11)).session!!
        val meeting = CalendarEventInstance(7, "Review", at(11, 30), at(13), allDay = false)
        val calendar = CalendarWorkSource.claimsAt(settings, listOf(meeting), at(11, 30))
        val merged = reconcile(started, schedule + calendar, at(11, 30)).session!!
        assertEquals(started.sessionId, merged.sessionId)
        assertEquals(setOf("com.google.android.apps.docs", "com.slack"), merged.allowedAppPackages)
        assertEquals(at(13), merged.wallClockExpiryEpochMs)
        assertEquals("Writing · Review", merged.label)

        val afterSchedule = reconcile(merged, calendar, at(12, 15)).session!!
        assertEquals(EnforcementSessionState.ACTIVE, afterSchedule.state)
        assertEquals(setOf("com.slack"), afterSchedule.allowedAppPackages)
    }

    @Test
    fun `a source trying to shorten a block is ignored`() {
        val meeting = CalendarEventInstance(9, "Focus", at(14), at(16), allDay = false)
        val started = reconcile(null, CalendarWorkSource.claimsAt(settings, listOf(meeting), at(14)), at(14)).session!!
        val shortened = CalendarWorkSource.claimsAt(settings, listOf(meeting.copy(endEpochMs = at(14, 30))), at(14, 10))
        val afterEdit = reconcile(started, shortened, at(14, 10)).session!!
        assertEquals(at(16), afterEdit.wallClockExpiryEpochMs)
        val afterDelete = reconcile(afterEdit, emptyList(), at(15)).session!!
        assertEquals(EnforcementSessionState.ACTIVE, afterDelete.state)
        assertEquals(at(16), afterDelete.wallClockExpiryEpochMs)
    }

    @Test
    fun `a suppressed occurrence never restarts until its source stops reporting it`() {
        val claims = ScheduleWorkSource.claimsAt(settings, at(10), zone)
        val keys = claims.mapTo(mutableSetOf()) { it.key }
        val cancelled =
            reconcile(null, claims, at(10)).session!!.copy(state = EnforcementSessionState.CANCELLED_EMERGENCY)
        val retry = reconcile(cancelled, claims, at(10, 5), suppressed = keys)
        assertEquals(EnforcementSessionState.CANCELLED_EMERGENCY, retry.session?.state)
        assertEquals(keys, retry.suppressedKeys)
        assertTrue(reconcile(cancelled, emptyList(), at(12), suppressed = keys).suppressedKeys.isEmpty())
    }

    @Test
    fun `an active bedtime session is never replaced by a work block`() {
        val bedtime =
            reconcile(null, ScheduleWorkSource.claimsAt(settings, at(10), zone), at(10))
                .session!!
                .copy(purpose = EnforcementPurpose.BEDTIME, claims = emptyList())
        val result = reconcile(bedtime, ScheduleWorkSource.claimsAt(settings, at(10, 1), zone), at(10, 1))
        assertEquals(bedtime, result.session)
    }
}
