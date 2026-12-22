package studio.hypertext.curfew.enforcement.judge

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import studio.hypertext.curfew.enforcement.AppCategory

/**
 * The platform values of `schemas/work-block-provider.json` in curfew-protocols. The serial
 * names are wire values shared with the Mac and must not change.
 */
@Serializable
enum class WorkBlockPlatform {
    @SerialName("macos")
    MACOS,

    @SerialName("android")
    ANDROID,
}

/** An app the work needs, as `WorkBlockRequiredApp` in the protocol. [id] is a package name. */
@Serializable
data class WorkBlockRequiredApp(
    val platform: WorkBlockPlatform,
    val id: String,
    val name: String? = null,
)

/**
 * What the owner is meant to be doing during a work block, as `WorkBlockContext` in the
 * protocol. The coordinator fills it from a calendar event, the Docket task or a schedule window
 * name, and the judge hands [title] and [details] to the on-device model.
 */
@Serializable
data class WorkBlockContext(
    val title: String,
    val details: String = "",
    val requiredApps: List<WorkBlockRequiredApp> = emptyList(),
)

/** The kinds of change the protocol names. Android observes only app activations. */
@Serializable
enum class WorkBlockEnvironmentChangeKind {
    @SerialName("app_launch")
    APP_LAUNCH,

    @SerialName("app_activate")
    APP_ACTIVATE,

    @SerialName("window")
    WINDOW,

    @SerialName("tab")
    TAB,

    @SerialName("chrome_profile")
    CHROME_PROFILE,
}

/**
 * One change to what is in front of the owner, as `WorkBlockEnvironmentChange` in the protocol.
 * [appID] is the package name and [observedAt] a UTC instant such as `2026-12-18T09:00:00Z`.
 */
@Serializable
data class WorkBlockEnvironmentChange(
    val kind: WorkBlockEnvironmentChangeKind,
    val platform: WorkBlockPlatform,
    val appID: String,
    val appName: String? = null,
    val observedAt: String,
)

/** `WorkBlockDecision` in the protocol. */
@Serializable
enum class WorkBlockDecision {
    @SerialName("allow")
    ALLOW,

    @SerialName("block")
    BLOCK,
}

/**
 * Who answered, as `WorkBlockDecidedBy` in the protocol. [FAIL_CLOSED] means no judge answered
 * in time, or no model exists and the app is not on the list, so the change was blocked.
 */
@Serializable
enum class WorkBlockDecidedBy {
    @SerialName("safety_set")
    SAFETY_SET,

    @SerialName("required")
    REQUIRED,

    @SerialName("owner")
    OWNER,

    @SerialName("cache")
    CACHE,

    @SerialName("model")
    MODEL,

    @SerialName("plugin")
    PLUGIN,

    @SerialName("fail_closed")
    FAIL_CLOSED,
}

/** How far a cached verdict reaches, as `WorkBlockVerdictScope` in the protocol. */
@Serializable
enum class WorkBlockVerdictScope {
    @SerialName("exact")
    EXACT,

    @SerialName("host")
    HOST,

    @SerialName("app")
    APP,
}

/**
 * The judge's answer for one change, as `WorkBlockVerdict` in the protocol. [reason] is one
 * short sentence the owner sees on the block screen when the change is blocked.
 */
@Serializable
data class WorkBlockVerdict(
    val decision: WorkBlockDecision,
    val decidedBy: WorkBlockDecidedBy,
    val scope: WorkBlockVerdictScope,
    val reason: String? = null,
) {
    /** True when Curfew must cover the app. */
    val blocks: Boolean get() = decision == WorkBlockDecision.BLOCK
}

/**
 * Everything about the running block that the judge reads. [blockKey] identifies the block and
 * the claims holding it, so a cached verdict never outlives a context change. [profileAllowList]
 * is the merged allow list of the block's profiles, which may hold `category:` tokens.
 * [ownerAllowedApps] holds the apps the owner let through until the block ends. [contexts] is
 * empty when nothing says what the work is, and then no model is asked.
 */
data class WorkBlockJudgeInput(
    val blockKey: String,
    val contexts: List<WorkBlockContext>,
    val profileAllowList: Set<String>,
    val ownerAllowedApps: Set<String> = emptySet(),
) {
    /** Package names any context names as required. */
    val requiredApps: Set<String>
        get() = contexts.flatMapTo(mutableSetOf()) { context -> context.requiredApps.map { it.id } }
}

/**
 * One foreground app to judge. [category] matches `category:` tokens in the allow list, and
 * [categoryTitle] is Android's own name for the app's category, which the model reads.
 */
data class WorkBlockJudgeRequest(
    val change: WorkBlockEnvironmentChange,
    val category: AppCategory? = null,
    val categoryTitle: String? = null,
) {
    /** The package being judged. */
    val packageName: String get() = change.appID
}

/** What an on-device model says about one app. */
data class WorkBlockModelAnswer(
    val decision: WorkBlockDecision,
    val reason: String,
    val scope: WorkBlockVerdictScope = WorkBlockVerdictScope.APP,
)

/**
 * An on-device model that decides apps the list cannot. Android has two: Gemini Nano through
 * ML Kit when AICore offers it, and an embedded floor model. [judge] may throw, and the judge
 * then blocks the app.
 */
interface WorkBlockModelJudge {
    /** A short stable name for logs and docs, such as `gemini_nano`. */
    val name: String

    /** True when [judge] can answer now. It must return quickly and never throw for a missing model. */
    suspend fun isReady(): Boolean

    /**
     * Starts any download the model needs. The enforcement host calls it once work blocks are set
     * up, so the model is ready by the time a block runs. It must not throw.
     */
    suspend fun prepare() {}

    /** Decides [request] for the block described by [input]. */
    suspend fun judge(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
    ): WorkBlockModelAnswer
}
