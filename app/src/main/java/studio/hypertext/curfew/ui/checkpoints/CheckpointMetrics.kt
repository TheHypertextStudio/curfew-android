package studio.hypertext.curfew.ui.checkpoints

import androidx.compose.ui.unit.dp

/**
 * Shared layout dimensions used across multiple screens and components in the Checkpoints feature.
 */
internal object CheckpointMetrics {
    /** Circular numbered index badge size beside each question on the overview detail pane. */
    val QuestionIndexBadgeSize = 32.dp

    /** Circular numbered index badge size beside editable questions inside the checkpoint editor. */
    val EditorQuestionIndexBadgeSize = 38.dp

    /** Minimum touch height for tappable question cards and calendar header tiles. */
    val QuestionListRowMinHeight = 72.dp

    /** Diameter of each day cell inside the monthly dot-matrix history calendar. */
    val CalendarCellHeight = 32.dp

    /** Minimum button height for month options inside the month/year jump dialog grid. */
    val CalendarMonthMinHeight = 44.dp

    /** Diameter of compact read-only weekday indicator dots inside summary cards. */
    val WeekdayDotCompactSize = 22.dp

    /** Visual circle diameter of interactive weekday toggles (with 48 dp touch target height). */
    val WeekdayDotInteractiveSize = 40.dp

    /** Tight horizontal gap separating the seven compact weekday dots on summary cards. */
    val WeekdayDotCompactGap = 3.dp

    /** Fixed height for hero action buttons and single-line text input preview boxes. */
    val CompactHeroActionHeight = 54.dp

    /** Minimum card height for alert-cue selector tiles in the checkpoint editor. */
    val AlertOptionTileMinHeight = 104.dp

    /** Vertical padding inside status pill badges on history entry rows. */
    val PillBadgeVerticalPadding = 7.dp

    /** Resting zero elevation and border width used to animate selection borders in cleanly. */
    val FlatSurfaceElevation = 0.dp
}
