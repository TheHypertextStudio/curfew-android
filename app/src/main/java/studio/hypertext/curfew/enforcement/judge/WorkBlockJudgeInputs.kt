package studio.hypertext.curfew.enforcement.judge

import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.ScheduleWorkSource
import studio.hypertext.curfew.enforcement.WorkBlockClaim
import studio.hypertext.curfew.enforcement.WorkBlockSource
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Builds the judge's protocol-shaped input from Curfew's stored work-block session. */
object WorkBlockJudgeInputs {
    /**
     * The input for [session]. The block key covers the session and every claim holding it, so a
     * calendar event or Docket task that joins the block clears earlier model verdicts.
     *
     * Some blocks say nothing about the work: a manual "Focus" with no details, a weekly window
     * with only the default name, an untitled calendar event or one titled only "Focus time", or
     * a block with no claims and no name. When every claim is like that, the contexts are empty
     * and the judge uses the list alone. Asked whether an app fits "Focus", the floor model opened YouTube,
     * Chrome and Calculator. Every other block keeps a context, from its claims or its name.
     */
    fun from(
        session: EnforcementSession,
        ownerAllowedApps: Set<String> = emptySet(),
    ): WorkBlockJudgeInput {
        val described = session.claims.filterNot { it.saysNothing() }
        val oneTap = described.isEmpty() && (session.claims.isNotEmpty() || session.label.isBlank())
        val contexts =
            described
                .map { WorkBlockContext(title = it.label.trim(), details = it.details) }
                .filter { it.title.isNotEmpty() || it.details.isNotEmpty() }
                .distinct()
                .ifEmpty {
                    if (oneTap) {
                        emptyList()
                    } else {
                        listOf(
                            WorkBlockContext(title = session.label.ifBlank { "Work block" }),
                        )
                    }
                }
        return WorkBlockJudgeInput(
            blockKey = (listOf(session.sessionId) + session.claims.map { it.key }.sorted()).joinToString("+"),
            contexts = contexts,
            profileAllowList = session.allowedAppPackages,
            ownerAllowedApps = ownerAllowedApps,
        )
    }

    /** An `app_activate` change for [packageName] seen at [epochMs]. */
    fun appActivated(
        packageName: String,
        appName: String?,
        epochMs: Long,
    ): WorkBlockEnvironmentChange =
        WorkBlockEnvironmentChange(
            kind = WorkBlockEnvironmentChangeKind.APP_ACTIVATE,
            platform = WorkBlockPlatform.ANDROID,
            appID = packageName,
            appName = appName,
            observedAt = Instant.ofEpochMilli(epochMs).truncatedTo(ChronoUnit.MILLIS).toString(),
        )

    /** Names a source gives a block when the owner wrote nothing, compared without case. */
    private val placeholderTitles: Map<WorkBlockSource, Set<String>> =
        mapOf(
            WorkBlockSource.SCHEDULE to setOf(ScheduleWorkSource.DEFAULT_LABEL),
            WorkBlockSource.CALENDAR to setOf(ScheduleWorkSource.DEFAULT_LABEL, "Focus time"),
        )

    private fun WorkBlockClaim.saysNothing(): Boolean =
        details.isBlank() &&
            (
                source == WorkBlockSource.MANUAL ||
                    placeholderTitles[source].orEmpty().any { it.equals(label.trim(), ignoreCase = true) }
            )
}
