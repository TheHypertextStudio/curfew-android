package studio.hypertext.curfew.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performScrollTo

/**
 * Scrolls the node into view when it lives inside scrolling content, and leaves it alone when it is
 * pinned outside it, such as a setup action in the bottom bar. [performScrollTo] throws for a pinned
 * node, so tests that do not care where an action is placed use this instead.
 */
internal fun SemanticsNodeInteraction.revealed(): SemanticsNodeInteraction {
    var parent = fetchSemanticsNode().parent
    while (parent != null) {
        if (parent.config.contains(SemanticsActions.ScrollBy)) return performScrollTo()
        parent = parent.parent
    }
    return this
}
