# Repository instructions

Commit messages use one of these scopes: `account`, `alarm`, `callback`, `ci`, `dx`, `sync`, or `ui`.

## Source size and state

No Kotlin source or test file may exceed 500 lines. `./gradlew :app:checkSourceFileLimits`
enforces this and CI runs it. Split by responsibility before the limit, not after.
Compose screens take a composed, screen-scoped UI state and a grouped actions object.
Do not grow a single state class or pass dozens of parameters to a composable.

## Adaptive layout and motion

Do not switch layouts, visibility, surface colors, or responsive padding/spacing with raw
`if` or `when` branches. Adaptive panes and responsive groups must animate with
`LookaheadScope` plus `Modifier.animateBounds` and `movableContentOf`, `AnimatedVisibility`,
`AnimatedContent`, `Modifier.animateContentSize`, `animateColorAsState`, and `animateDpAsState`
using `MaterialTheme.motionScheme` (falling back to `snap()` when system motion is off) so
windowed resizing and orientation changes never jump. Wire predictive back via
`predictivePopTransitionSpec` on `NavDisplay` and `PredictiveBackHandler` with scrubbed
`graphicsLayer` transforms rather than abrupt jumps. Place shared breakpoints, spacing, radii,
and ratios in `CurfewMetrics.kt` instead of repeating raw literals, and decompose nested
composables and modifier blocks into small named helpers.

## Kotlin documentation

Add or update KDoc for every top-level Kotlin declaration you introduce or
change, including private helpers and test fixtures. Explain what owns it,
when it runs, and any input, lifetime, or side-effect constraints a junior
developer needs to use it safely. Document stable identifiers where changing
them would break persisted state or an Android contract.

## Worktree preparation

Run `./bootstrap worktree prepare` for a fresh worktree. Keep native shared
caches intact and keep `node_modules`, `.build`, DerivedData, and application
state local to the checkout. Use existing build and test commands after setup.
Do not replace the shared engine with another dependency installer or setup
framework.


## Visual review

Every screenshot handoff must include a matrix across phone, tablet, and
foldable cover/inner windows in portrait and landscape. Include light and dark
mode and a narrow 200% text profile. Review the full rendered matrix before
presenting it. Keep controls reachable and avoid unnecessary scrolling at normal
text size. Label emulated windows separately from physical-device and hinge
posture evidence. Use `scripts/capture-welcome-matrix.py` for the welcome screen;
it resets only an owned disposable Sunrise emulator and restores its display
settings. Do not substitute one phone capture for this matrix.
