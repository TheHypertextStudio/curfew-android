package studio.hypertext.curfew.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Copy for [CodeIntroScreen], kept together so tests and screenshots name the same words. */
internal object CodeIntroCopy {
    const val TITLE = "Get up to turn it off"
    const val BODY =
        "When Sunrise rings, walk to a code you've placed away from bed and scan it. " +
            "That short walk is what gets you up."
    const val ACTION = "Make my code"
    const val SKIP = "Skip for now"
}

/**
 * Explains why Curfew needs a code before setup asks for one. It shares the Sunrise sky of
 * [CurfewWelcomeScreen]: copy on the surface above the horizon and one action on the ground below.
 * It runs as its own back-stack destination during setup and changes no saved state.
 */
@Composable
internal fun CodeIntroScreen(
    onMakeCode: () -> Unit,
    onSkip: () -> Unit = {},
    motionEnabled: Boolean = rememberMotionEnabled(),
) {
    val colors = MaterialTheme.colorScheme
    val copyMotion = rememberSunriseMotion(motionEnabled, 0)
    val sunMotion = rememberSunriseMotion(motionEnabled, 80)
    val actionMotion = rememberSunriseMotion(motionEnabled, 120)
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.secondaryContainer).testTag("code-intro")) {
        val landscapeHeight = (maxHeight * .28f).coerceIn(112.dp, 256.dp)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
        ) {
            CodeIntroCopyBlock(copyMotion, Modifier.fillMaxWidth().weight(1f).background(colors.surface))
            SunriseLandscape(sunMotion, Modifier.fillMaxWidth().height(landscapeHeight).background(colors.surface))
            CodeIntroAction(onMakeCode, onSkip, actionMotion, Modifier.fillMaxWidth())
        }
    }
}

/** Title and explanation above the horizon, centered and capped at a readable width. */
@Composable
private fun CodeIntroCopyBlock(
    motion: SunriseMotion,
    modifier: Modifier,
) {
    Column(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            CodeIntroCopy.TITLE,
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 520.dp).sunriseEntrance(motion, 16.dp).semantics { heading() },
        )
        Text(
            CodeIntroCopy.BODY,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 440.dp).sunriseEntrance(motion, 16.dp),
        )
    }
}

/** The single action on the ground below the horizon. */
@Composable
private fun CodeIntroAction(
    onMakeCode: () -> Unit,
    onSkip: () -> Unit,
    motion: SunriseMotion,
    modifier: Modifier,
) {
    Column(
        modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 32.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onMakeCode,
            modifier =
                Modifier
                    .widthIn(max = 424.dp)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .sunriseEntrance(motion, 8.dp),
        ) { Text(CodeIntroCopy.ACTION) }
        androidx.compose.material3.TextButton(
            onClick = onSkip,
            modifier = Modifier.heightIn(min = 48.dp).sunriseEntrance(motion, 8.dp),
        ) { Text(CodeIntroCopy.SKIP) }
    }
}
