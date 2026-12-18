package studio.hypertext.curfew.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import studio.hypertext.curfew.R
import studio.hypertext.curfew.ui.theme.CurfewTheme

/**
 * Every top-bar title must fit one line on a phone at default text size (docs/DESIGN.md). Each
 * title is laid out without a line limit in a real top bar with a back button and a Save action,
 * the tightest bar the app shows, at 360 dp, the narrowest common phone width.
 */
class TopBarTitleFitInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun everyTopBarTitleFitsOneLineOnAPhone() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val titles =
            (
                CurfewDestination.entries.map { context.getString(it.paneTitle) } +
                    listOf(
                        R.string.brand_name,
                        R.string.pane_scan_code,
                        R.string.pane_alarm_recovery,
                        R.string.checkpoint_action_new,
                        R.string.checkpoint_editor_edit_title,
                    ).map(context::getString) +
                    listOf(
                        AppPickerTitles.BEDTIME,
                        AppPickerTitles.WORK,
                        AppPickerTitles.ALWAYS,
                        AppPickerTitles.forBlock("Deep work"),
                    )
            ).distinct()
        val lineCounts = mutableMapOf<String, Int>()

        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f)) {
                CurfewTheme {
                    Column(Modifier.width(PHONE_WIDTH)) {
                        titles.forEach { title ->
                            TopAppBar(
                                title = { Text(title, onTextLayout = { lineCounts[title] = it.lineCount }) },
                                navigationIcon = {
                                    IconButton(onClick = {}) {
                                        Icon(painterResource(R.drawable.ic_close_24), contentDescription = null)
                                    }
                                },
                                actions = { TextButton(onClick = {}) { Text("Save") } },
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()

        assertEquals(titles.toSet(), lineCounts.keys)
        val wrapped = lineCounts.filterValues { it > 1 }.keys
        assertTrue("These top-bar titles wrap at $PHONE_WIDTH: $wrapped", wrapped.isEmpty())
    }

    private companion object {
        val PHONE_WIDTH = 360.dp
    }
}
