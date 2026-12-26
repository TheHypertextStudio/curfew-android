package studio.hypertext.curfew.ui

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

/** Selects Sunday in the week chart and turns it off. */
internal fun ComposeTestRule.turnOffSunday() {
    onNodeWithContentDescription("Sunday,", substring = true).revealed().performClick()
    onNodeWithText("Turn off Sunday").revealed().performClick()
}

/** Asserts Sunday is shown as off in the week chart. */
internal fun ComposeTestRule.assertSundayOff() {
    onNodeWithContentDescription("Sunday, off").assertExists()
}

/** Asserts Sunday is shown ringing, as an alarm saved without bedtimes does. */
internal fun ComposeTestRule.assertSundayOn() {
    onNodeWithContentDescription("Sunday, no bedtime", substring = true).assertExists()
}
