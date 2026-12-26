package studio.hypertext.curfew.ui

import androidx.compose.ui.unit.dp

/**
 * Corner radii expressing elevation and interactive emphasis across Curfew surfaces.
 */
internal object CurfewRadii {
    /** Corner radius for small inline pill tags such as category or count chips. */
    val Chip = 10.dp

    /** Corner radius for destructive tonal icon actions in top app bars (for example Clear). */
    val TopBarDestructive = 12.dp

    /** Pressed-state squircle corner radius for circular top-app-bar icon buttons. */
    val TopBarPressed = 12.dp

    /** Resting squircle radius distinguishing primary feature actions in top app bars. */
    val TopBarPrimary = 14.dp

    /** Corner radius for compact choice tiles and selectable prompt options. */
    val Tile = 16.dp

    /** Corner radius for nested explanatory or input surfaces inside a card or sheet. */
    val NestedCard = 18.dp

    /** Corner radius for inline validation banners and compact option containers. */
    val Banner = 20.dp

    /** Corner radius for supporting-pane list items, summary rows, and wide strip cards. */
    val RowCard = 22.dp

    /** Standard Material 3 card corner radius across lists, settings, and dialogs. */
    val Card = 24.dp

    /** Expanded primary supporting-sheet corner radius, matching M3 large sheets. */
    val Sheet = 28.dp

    /** Expressive rounded container radius reserved for the overview hero stage. */
    val HeroCard = 40.dp
}

/**
 * Shared control footprints, icon dimensions, border strokes, and adaptive chip heights.
 */
internal object CurfewControls {
    /** Widest a task's button grows, so it never spans a wide window. */
    val MaxActionWidth = 400.dp

    /** Narrowest two buttons sharing a row get before they stack. */
    val PairedActionMinWidth = 150.dp

    /** Accessibility minimum interactive target height and width across clickable controls. */
    val MinTouchTarget = 48.dp

    /** Minimum height for standard form submission and secondary flow action buttons. */
    val PrimaryActionHeight = 52.dp

    /** Emphasized height for primary call-to-action buttons on hero and readiness screens. */
    val HeroActionHeight = 56.dp

    /** Minimum width so paired "Back" and "Next" action buttons remain balanced side by side. */
    val BackStepMinWidth = 120.dp

    /** Compact icon size used inside narrow badges, summary metadata lines, and filter chips. */
    val CompactIconSize = 16.dp

    /** Small leading icon size inside primary and tonal buttons and picker rows. */
    val SmallIconSize = 18.dp

    /** Icon size inside prominent circular option badges and medium action buttons. */
    val InlineIconSize = 20.dp

    /** Icon size inside filled tonal hero icon actions and alert cards. */
    val MediumIconSize = 22.dp

    /** Standard Material navigation icon size inside bottom bars and navigation rails. */
    val NavIconSize = 24.dp

    /** Large onboarding/readiness emblem icon inside hero introduction tiles. */
    val FeatureIconSize = 32.dp

    /** Selected outline stroke width for active cards, schedule options, and alert styles. */
    val ActiveBorderWidth = 1.5.dp

    /** Bold selection stroke width highlighting active calendar days and focus outlines. */
    val SelectedDayBorderWidth = 2.dp

    /** Track height for multi-step linear progress bars in the checkpoint editor. */
    val ProgressBarHeight = 4.dp

    /** Compact weekday pill height on phone-sized alarm cards. */
    val CompactDayChipHeight = 32.dp

    /** Expanded weekday pill height on tablet/wide alarm cards. */
    val ExpandedDayChipHeight = 40.dp

    /** Touch-friendly wake-time button height on compact alarm screens. */
    val CompactTimeHeight = 48.dp

    /** Generous wake-time display button height on wide alarm layouts. */
    val ExpandedTimeHeight = 64.dp
}

/**
 * Shared Material opacity constants for disabled states, subtle overlays, and secondary copy.
 */
internal object CurfewAlpha {
    /** Content opacity for disabled icon buttons matching Material 3 disabled foreground ink. */
    const val DISABLED_CONTENT = 0.38f

    /** Muted placeholder or inactive calendar surface opacity. */
    const val MUTED_LABEL = 0.45f

    /** Translucent container opacity for disabled toolbar icon buttons. */
    const val DISABLED_CONTAINER = 0.50f

    /** Slightly softened inactive pill or secondary tint container opacity. */
    const val INACTIVE_CONTAINER = 0.70f

    /** Translucent pill backdrop opacity overlaid on tinted hero or prompt gradients. */
    const val ELEVATED_SCRIM = 0.72f

    /** Softened surface tint for nested preview cards and option controls on containers. */
    const val TRANSLUCENT_SURFACE = 0.78f

    /** High-legibility supporting copy opacity over primary or tertiary container fills. */
    const val SUPPORTING_TEXT_STRONG = 0.85f
}
