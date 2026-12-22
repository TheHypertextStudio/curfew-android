package studio.hypertext.curfew.enforcement.judge

import studio.hypertext.curfew.enforcement.EnforcementSession
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Builds the judge's protocol-shaped input from Curfew's stored work-block session. */
object WorkBlockJudgeInputs {
    // Asked whether an app fits "Focus", the floor model opened YouTube, Chrome and Calculator,
    // because the name gives it nothing to compare an app with.
    private val TITLES_WITHOUT_WORK = setOf("", "focus", "focus time", "deep work", "work", "work block")

    /**
     * The input for [session]. The block key covers the session and every claim holding it, so a
     * calendar event or Docket task that joins the block clears earlier model verdicts.
     *
     * Contexts hold only what says something about the work. A one-tap focus block, or a weekly
     * window without a profile, leaves them empty and the judge uses the list alone.
     */
    fun from(
        session: EnforcementSession,
        ownerAllowedApps: Set<String> = emptySet(),
    ): WorkBlockJudgeInput {
        val contexts =
            session.claims
                .map { WorkBlockContext(title = it.label.trim(), details = it.details) }
                .filter { it.details.isNotBlank() || it.title.lowercase() !in TITLES_WITHOUT_WORK }
                .distinct()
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
