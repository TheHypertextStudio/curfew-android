package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.HingeInfo
import androidx.compose.material3.adaptive.Posture
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.bottom
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.left
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.right
import androidx.compose.ui.test.top
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.ui.theme.CurfewTheme

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
class SetupPostureInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private var origin = Offset.Zero
    private var hinge = Rect.Zero

    @Test fun compactPurposeAndActionStayTogether() {
        compose.setContent {
            CurfewTheme {
                Box(Modifier.width(320.dp).height(700.dp)) {
                    SetupTaskContent(introduction = { Text("Check-in prerequisite") }) {
                        Button(onClick = {}) { Text("Save for later") }
                    }
                }
            }
        }
        val purpose = compose.onNodeWithText("Check-in prerequisite").getUnclippedBoundsInRoot()
        val action = compose.onNodeWithText("Save for later").getUnclippedBoundsInRoot()
        assertTrue(
            "The action must stay beside its prerequisite: $purpose, $action",
            action.top - purpose.bottom < 96.dp,
        )
    }

    private fun show(book: Boolean) {
        compose.setContent {
            val window = LocalWindowInfo.current.containerSize
            hinge =
                if (book) {
                    Rect(window.width / 2f - 12, 0f, window.width / 2f + 12, window.height.toFloat())
                } else {
                    Rect(0f, window.height / 2f - 12, window.width.toFloat(), window.height / 2f + 12)
                }
            val posture =
                Posture(
                    isTabletop = !book,
                    hingeList =
                        listOf(
                            HingeInfo(
                                hinge,
                                isFlat = false,
                                isVertical = book,
                                isSeparating = true,
                                isOccluding = true,
                            ),
                        ),
                )
            CurfewTheme {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
                        SetupTaskContent(
                            posture = posture,
                            introduction = { Text("Your check-in", style = MaterialTheme.typography.headlineMedium) },
                        ) {
                            Button(onClick = {}) { Text("Continue") }
                        }
                    }
                }
            }
        }
    }

    @Test fun bookKeepsPurposeAndActionOnSeparateDisplays() {
        show(true)
        val purpose = compose.onNodeWithTag("setup-purpose").fetchSemanticsNode().boundsInRoot
        val work = compose.onNodeWithTag("setup-work").fetchSemanticsNode().boundsInRoot
        assertTrue(purpose.right + origin.x <= hinge.left)
        assertTrue(work.left + origin.x >= hinge.right)
        compose.onNodeWithText("Continue").performScrollTo().assertIsDisplayed()
    }

    @Test fun tabletopKeepsBothRegionsClearOfTheHinge() {
        show(false)
        val purpose = compose.onNodeWithTag("setup-purpose").fetchSemanticsNode().boundsInRoot
        val work = compose.onNodeWithTag("setup-work").fetchSemanticsNode().boundsInRoot
        assertTrue(purpose.bottom + origin.y <= hinge.top)
        assertTrue(work.top + origin.y >= hinge.bottom)
        compose.onNodeWithText("Continue").performScrollTo().assertIsDisplayed()
    }
}
