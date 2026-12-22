package studio.hypertext.curfew.collateral

import studio.hypertext.curfew.ui.CurfewDestination

/**
 * What `collateral/matrix.json` captures, by the moment's [id].
 *
 * [destination] is the page the moment opens inside the app shell, or null for a screen that
 * takes over the phone. [inSetup] shows the page as a new person meets it, before any alarm exists.
 */
internal enum class CollateralMoment(
    val id: String,
    val destination: CurfewDestination?,
    val inSetup: Boolean = false,
) {
    TOMORROW_MORNING("tomorrow-morning", CurfewDestination.Daily),
    SETUP_WELCOME("setup-welcome", CurfewDestination.Welcome, inSetup = true),
    SETUP_WAKE_TIME("setup-wake-time", CurfewDestination.Edit, inSetup = true),
    SETUP_CODE("setup-code", CurfewDestination.CodeIntro, inSetup = true),
    SETUP_PRINT_CODE("setup-print-code", CurfewDestination.PlaceCode, inSetup = true),
    SETUP_ALARM_SOUND("setup-alarm-sound", CurfewDestination.Readiness, inSetup = true),
    SETUP_REVIEW("setup-review", CurfewDestination.Review, inSetup = true),
    ALARM_RINGING("alarm-ringing", destination = null),
    WORK_BLOCK("work-block", destination = null),
    CHECKPOINT_PROMPT("checkpoint-prompt", destination = null),
    CHECKPOINTS("checkpoints", CurfewDestination.Checkpoints),
    CHECKPOINT_EDITOR("checkpoint-editor", CurfewDestination.CheckpointEditor),
    CHECKPOINT_HISTORY("checkpoint-history", CurfewDestination.CheckpointHistory),
    SETTINGS("settings", CurfewDestination.Settings),
    APP_BLOCKING("app-blocking", CurfewDestination.Enforcement),
    APPEARANCE("appearance", CurfewDestination.Appearance),
    ACCOUNT("account", CurfewDestination.Account),
    ;

    companion object {
        /** The moment named [id]. An unknown name fails, so a matrix typo never captures another screen. */
        fun of(id: String?): CollateralMoment =
            requireNotNull(entries.firstOrNull { it.id == id }) { "No collateral moment is named $id" }
    }
}
