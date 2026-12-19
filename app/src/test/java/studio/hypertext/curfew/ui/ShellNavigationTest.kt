package studio.hypertext.curfew.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShellNavigationTest {
    private fun chrome(
        width: Int,
        height: Int,
        keyboardOpen: Boolean = false,
    ) = resolveShellChromeLayout(
        maxWidth = width.dp,
        maxHeight = height.dp,
        showNavigation = true,
        compactKeyboard = false,
        keyboardOpen = keyboardOpen,
    )

    @Test
    fun `phones in portrait keep Settings in the top bar`() {
        val phone = chrome(width = 412, height = 860)
        assertFalse(phone.useBottomBar)
        assertFalse(phone.useRail)
        assertTrue(phone.showSettingsAction)
    }

    @Test
    fun `phones in landscape get the bottom bar`() {
        val landscape = chrome(width = 860, height = 380)
        assertTrue(landscape.useBottomBar)
        assertFalse(landscape.showSettingsAction)
    }

    @Test
    fun `tall wide windows use the rail instead of the bar`() {
        val tablet = chrome(width = 900, height = 1200)
        assertTrue(tablet.useRail)
        assertFalse(tablet.useBottomBar)
    }

    @Test
    fun `the bar steps aside while the keyboard is open`() {
        assertFalse(chrome(width = 860, height = 380, keyboardOpen = true).useBottomBar)
    }

    @Test
    fun `scrolling toward the end hides the bar and scrolling back shows it`() {
        val state = NavigationBarScrollState(thresholdPx = 50f)
        state.onScroll(consumedY = -20f, unconsumedY = 0f)
        assertTrue("small drags are ignored", state.visible)
        state.onScroll(consumedY = -40f, unconsumedY = 0f)
        assertFalse(state.visible)
        state.onScroll(consumedY = 30f, unconsumedY = 0f)
        assertFalse("a short drag back is ignored", state.visible)
        state.onScroll(consumedY = 30f, unconsumedY = 0f)
        assertTrue(state.visible)
    }

    @Test
    fun `reaching the end of a page brings the bar back`() {
        val state = NavigationBarScrollState(thresholdPx = 50f)
        state.onScroll(consumedY = -80f, unconsumedY = 0f)
        assertFalse(state.visible)
        state.onScroll(consumedY = 0f, unconsumedY = -10f)
        assertTrue(state.visible)
    }

    @Test
    fun `opening another destination shows the bar`() {
        val state = NavigationBarScrollState(thresholdPx = 50f)
        state.onScroll(consumedY = -80f, unconsumedY = 0f)
        state.show()
        assertTrue(state.visible)
    }
}
