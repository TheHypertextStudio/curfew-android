package studio.hypertext.curfew.enforcement.judge

import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.enforcement.WorkBlockSource
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Builds the judge's protocol-shaped input from Curfew's stored work-block session. */
object WorkBlockJudgeInputs {
    /**
     * The input for [session]. The block key covers the session and every claim holding it, so a
     * calendar event or Docket task that joins the block clears earlier model verdicts.
     *
     * A one-tap focus block says nothing about the work: its only claim is a manual "Focus" with
     * no details, or it has no claims and no name. Its contexts are empty, so the judge uses the
     * list alone. Asked whether an app fits "Focus", the floor model opened YouTube, Chrome and
     * Calculator. Every other block keeps a context, from its claims or its name.
     */
    fun from(
        session: EnforcementSession,
        ownerAllowedApps: Set<String> = emptySet(),
    ): WorkBlockJudgeInput {
        val described = session.claims.filter { it.source != WorkBlockSource.MANUAL || it.details.isNotBlank() }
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
}
