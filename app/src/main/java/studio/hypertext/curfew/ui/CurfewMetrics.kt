package studio.hypertext.curfew.ui

import androidx.compose.ui.unit.dp

/**
 * Window-width and height thresholds that drive navigation chrome, two-column splits, and
 * vertical density adjustments across phones, foldables, tablets, and desktop windows.
 */
internal object CurfewBreakpoints {
    /** Width below which task screens tighten outer horizontal gutters from 24 dp to 16 dp. */
    val NarrowContent = 360.dp

    /** Material 3 medium window-width threshold where navigation chrome leaves the top bar. */
    val MediumWindow = 600.dp

    /** Minimum width where the daily alarm screen splits into two weighted side-by-side columns. */
    val DailyTwoColumn = 720.dp

    /**
     * Minimum content width enabling the Settings two-pane List-Detail layout beside the rail. It
     * admits an upright 800 dp tablet and an unfolded phone, whose detail sheet is then phone width.
     */
    val SettingsListDetailMinWidth = 660.dp

    /** Material 3 expanded window-width threshold enabling side-by-side supporting panes. */
    val ExpandedWindow = 840.dp

    /** Width above which landscape setup tasks split introduction and form side by side. */
    val PairedSetupWidth = 1000.dp

    /** Minimum window height required to display the vertical navigation rail instead of a bar. */
    val NavigationRailMinHeight = 480.dp

    /** Height below which detail hero cards compress their internal vertical padding. */
    val CompactHeroHeight = 540.dp

    /** Remaining height threshold below which check-in screens fold chrome inline above IME. */
    val InlineHeaderMaxHeight = 200.dp
}

/**
 * Shared spacing rhythm across Curfew chrome, cards, sheets, and vertical lists.
 */
internal object CurfewSpacing {
    /** Tight vertical separation between closely paired title and subtitle lines. */
    val BaselineGap = 2.dp

    /** Leading inset when an expanded supporting sheet sits directly beside the rail edge. */
    val RailAdjacentStart = 4.dp

    /** Minimum spacing step between dense grid cells, dot strips, and hairline stack gaps. */
    val Tiny = 4.dp

    /** Horizontal separation between clustered top-app-bar icon buttons and compact icons. */
    val ActionCluster = 6.dp

    /** Standard small gap between related controls inside a row or header. */
    val Tight = 8.dp

    /** Vertical spacing between consecutive cards in scrolling history and question lists. */
    val ListRowGap = 10.dp

    /** Medium spacing separating form sections, pane columns, and card internal rows. */
    val Compact = 12.dp

    /** Vertical breathing room inside option rows and hero card headers. */
    val CardGap = 14.dp

    /** Gap separating adjacent panes in expanded supporting layouts and tablet rows. */
    val PaneGap = 16.dp

    /** Standard compact screen margin aligning outer content with top bar bounds. */
    val ScreenMargin = 16.dp

    /** Horizontal inner padding for dense list cards, summary rows, and alert banners. */
    val CardInset = 18.dp

    /** Internal inset inside expanded supporting-pane detail sheets and bottom sheets. */
    val SheetPadding = 20.dp

    /** Generous outer horizontal padding on medium/expanded screens and hero containers. */
    val Comfortable = 24.dp

    /** Bottom clearance before edge-to-edge scrolling panes and hero sections. */
    val SectionPadding = 28.dp

    /** Extra bottom list clearance for wide horizontal card grids. */
    val ListBottomBreath = 32.dp
}

/**
 * Proportional pane split weights, rail header alignment offsets, and readable column caps.
 */
internal object CurfewPaneRatios {
    /** Primary sheet fraction in expanded supporting-pane screens (58% detail / 42% list). */
    const val SUPPORTING_PRIMARY_WEIGHT = 0.58f

    /** Secondary list fraction paired with [SUPPORTING_PRIMARY_WEIGHT]. */
    const val SUPPORTING_SECONDARY_WEIGHT = 0.42f

    /** Target fraction allocated to the left Settings list pane in List-Detail mode. */
    const val SETTINGS_LIST_WEIGHT = 0.36f

    /** Target fraction allocated to the right Settings detail sheet in List-Detail mode. */
    const val SETTINGS_DETAIL_WEIGHT = 0.64f

    /** Minimum readable width for the left Settings list pane before clamping. */
    val SettingsListMinWidth = 280.dp

    /** Maximum readable width for the left Settings list pane in wide landscape windows. */
    val SettingsListMaxWidth = 360.dp

    /** Primary alarm card weight in the two-column tablet daily alarm view. */
    const val DAILY_PRIMARY_WEIGHT = 1.3f

    /** Secondary readiness and schedule weight paired with [DAILY_PRIMARY_WEIGHT]. */
    const val DAILY_SECONDARY_WEIGHT = 0.9f

    /** Fixed card width inside the horizontal medium-window supporting strip. */
    val MediumStripCardWidth = 300.dp

    /** Collapsed rail header start padding aligning the 48 dp sunrise toggle over rail icons. */
    val RailHeaderCollapsedStart = 24.dp

    /** Expanded rail header start padding aligning the sunrise toggle with destination labels. */
    val RailHeaderExpandedStart = 16.dp

    /** Readable maximum width for single-column task and settings screens. */
    val MaxTaskColumnWidth = 640.dp

    /** Maximum column width per pane when a setup task splits side by side on wide windows. */
    val PairedSetupMaxColumnWidth = 560.dp

    /** Maximum column width when a setup task renders as one centered single column. */
    val SingleSetupMaxColumnWidth = 720.dp

    /** Maximum width of a setup task's text and buttons inside the Settings detail sheet. */
    val DetailSetupMaxColumnWidth = 480.dp

    /** Narrowest pane beside the navigation rail that still splits a setup task into two columns. */
    val RailPairedSetupMinWidth = 560.dp

    /** Symbol in the tall panel beside a setup task that has little more than one decision. */
    val SetupArtSize = 160.dp

    /** Narrowest hero that fits the full labels of the checkpoint's Edit and New buttons in one row. */
    val HeroFullActionLabelsMinWidth = 440.dp

    /** Readable line-length cap for the full-screen checkpoint prompt column. */
    val MaxPromptColumnWidth = 580.dp

    /** Readable width cap for the work-block screen's centered column. */
    val MaxBlockColumnWidth = 480.dp

    /** Height of the app picker's pill search field. */
    val PickerSearchHeight = 56.dp

    /** Shortest app picker row; fits a 36 dp icon with room to tap. */
    val PickerRowHeight = 60.dp

    /** Launcher icon size in app picker rows. */
    val PickerAppIconSize = 36.dp

    /** Size of each overlapping icon in a category row. */
    val PickerStackIconSize = 28.dp

    /** How far each overlapping category icon sits from the last. */
    val PickerStackStep = 16.dp

    /** Width of a category row's icons: three apps and the dashed "+" slot, three steps apart. */
    val PickerStackWidth = 76.dp

    /** The "+" inside the slot that stands for apps installed later. */
    val PickerFutureIconSize = 16.dp

    /** Vertical padding inside a picker row's category tag. */
    val PickerTagVerticalPadding = 2.dp

    /** Surface-colored ring that separates overlapping category icons. */
    val PickerStackRing = 2.dp

    /** Shortest sky the stacked block screen keeps before it scrolls instead. */
    val BlockMinSkyHeight = 300.dp

    /** Space kept under the block screen's hero so the text clears the hills. */
    val BlockHorizonClearance = 72.dp

    /** Width of the block screen's time-left arc; its height is half this. */
    val BlockArcWidth = 200.dp

    /** Height of the block screen's primary button, sized for a thumb. */
    val BlockPrimaryButtonHeight = 56.dp

    /** Narrowest cell in the block screen's allowed-app grid; sets how many columns fit. */
    val BlockAppCellWidth = 76.dp

    /** Launcher icon size in the block screen's allowed-app grid. */
    val BlockAppIconSize = 48.dp
}

/**
 * Gesture-driven translation, scale, and opacity limits for predictive-back transitions.
 */
internal object CurfewPredictiveBack {
    /** Minimum scale of the foreground page at full predictive-back drag commit. */
    const val EXITING_SURFACE_MIN_SCALE = 0.92f

    /** Starting scale of the revealed previous page as predictive-back drag begins. */
    const val INCOMING_SURFACE_START_SCALE = 0.95f

    /** Minimum opacity of the foreground surface during predictive-back drag. */
    const val EXITING_SURFACE_MIN_ALPHA = 0.84f

    /** Initial/target scale when toolbar icon buttons appear or dismiss inline. */
    const val TOOLBAR_ACTION_ENTER_SCALE = 0.86f

    /** Horizontal slide distance divisor (1/8 width) for standard destination pushes and pops. */
    const val DESTINATION_SLIDE_DIVISOR = 8

    /** Horizontal exit travel divisor (1/6 width) for the foreground route on predictive back. */
    const val EXIT_SLIDE_DIVISOR = 6

    /** Parallax travel divisor (1/12 width) keeping the underlying route anchored behind drag. */
    const val INCOMING_PARALLAX_DIVISOR = 12

    /** Maximum horizontal shift applied to the editor body during step-level predictive back. */
    val EditorDragShift = 28.dp

    /** Maximum horizontal shift applied to the History search field during predictive back. */
    val SearchDragShift = 20.dp
}

/** Sizes of the week chart on the alarm schedule screen. */
internal object CurfewWeekChart {
    /** Narrowest chart, at default text size, that fits seven columns of day names. */
    val ColumnsMinWidth = 440.dp

    /** Height of each night's clock when mornings are columns. */
    val ColumnTrackHeight = 260.dp

    /** Minimum touch height of a morning's row. */
    val RowHeight = 48.dp

    /** Thickness of a night's bar when mornings are rows. */
    val RowBarHeight = 32.dp

    /** Room for the short day name ahead of a row's bar, so every bar starts in line. */
    val DayLabelWidth = 40.dp

    /** How far from an end of a column's bar a finger can grab it. Twice this is the touch area. */
    val GrabReach = 24.dp

    /** Thickness of the handle inside each end of the highlighted night's bar. */
    val HandleThickness = 3.dp

    /** Length of a handle across the bar. */
    val HandleLength = 12.dp

    /** Space between a handle and the end of its bar. */
    val HandleInset = 4.dp

    /** Length of each dash and gap around a day that is off. */
    val OffDash = 4.dp

    /** Corner of the outline around a day that is off. */
    val OffCorner = 8.dp

    /** Outline around the empty clock of a day that is off. */
    val OffOutline = 1.dp
}
