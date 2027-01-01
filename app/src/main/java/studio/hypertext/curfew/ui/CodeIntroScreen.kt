package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Copy for [CodeIntroScreen], kept together so tests and screenshots name the same words. */
internal object CodeIntroCopy {
    const val TITLE = "Get up to turn it off"
    const val BODY =
        "Your alarm rings until you scan a code you've put away from bed."
    const val ACTION = "Make my code"
    const val SKIP = "Skip for now"
}

/** Width and height of the screen the ringing preview draws before it is scaled down. */
private val PreviewScreenWidth = 360.dp
private val PreviewScreenHeight = 720.dp

/**
 * Explains why Curfew needs a code before setup asks for one, beside the screen the alarm really
 * shows when it rings. It runs as its own back-stack destination during setup and changes no saved
 * state.
 */
@Composable
internal fun CodeIntroScreen(
    onMakeCode: () -> Unit,
    onSkip: () -> Unit = {},
    motionEnabled: Boolean = rememberMotionEnabled(),
) {
    val copyMotion = rememberSunriseMotion(motionEnabled, 0)
    val previewMotion = rememberSunriseMotion(motionEnabled, 80)
    val actionMotion = rememberSunriseMotion(motionEnabled, 120)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("code-intro"),
    ) {
        val wide = maxWidth > maxHeight && maxWidth / fontScale >= 600.dp
        val viewport = maxHeight
        val previewHeight =
            (maxHeight * if (wide) .8f else .48f).coerceIn(240.dp, 560.dp)
        val preview: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier, contentAlignment = Alignment.Center) {
                RingingPreview(previewHeight, Modifier.sunriseEntrance(previewMotion, 16.dp))
            }
        }
        val words: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                CodeIntroCopyBlock(copyMotion, Modifier.fillMaxWidth())
                CodeIntroAction(onMakeCode, onSkip, actionMotion, Modifier.fillMaxWidth())
            }
        }
        val scroll = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = viewport)
        AnimatedContent(wide, label = "code-intro-layout") { paired ->
            if (paired) {
                Row(scroll.padding(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    preview(Modifier.weight(1f))
                    words(Modifier.weight(1f))
                }
            } else {
                Column(
                    scroll.padding(horizontal = 32.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CodeIntroCopyBlock(copyMotion, Modifier.fillMaxWidth())
                    preview(Modifier.fillMaxWidth())
                    CodeIntroAction(onMakeCode, onSkip, actionMotion, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** The ringing screen at [height], drawn by the screen itself so it cannot drift from the real one. */
@Composable
private fun RingingPreview(
    height: Dp,
    modifier: Modifier,
) {
    val scale = height / PreviewScreenHeight
    Surface(
        modifier =
            modifier
                .size(PreviewScreenWidth * scale, height)
                .clearAndSetSemantics { contentDescription = "The alarm ringing" },
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(PreviewScreenWidth, PreviewScreenHeight)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            AlarmRingingScreen(
                time = "7:00",
                conditionLabel = "Bathroom",
                actionLabel = "Scan code",
                onOpenAction = {},
                onRecover = {},
            )
            // The picture takes no touches.
            Box(Modifier.matchParentSize().pointerInput(Unit) {})
        }
    }
}

/** Title and explanation, centered and capped at a readable width. */
@Composable
private fun CodeIntroCopyBlock(
    motion: SunriseMotion,
    modifier: Modifier,
) {
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            CodeIntroCopy.TITLE,
            style = MaterialTheme.typography.displaySmall.copy(lineBreak = LineBreak.Heading),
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

/** The action that makes the code, and the way past it. */
@Composable
private fun CodeIntroAction(
    onMakeCode: () -> Unit,
    onSkip: () -> Unit,
    motion: SunriseMotion,
    modifier: Modifier,
) {
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onMakeCode,
            modifier =
                Modifier
                    .widthIn(max = CurfewControls.MaxActionWidth)
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .sunriseEntrance(motion, 8.dp),
        ) { Text(CodeIntroCopy.ACTION) }
        TextButton(
            onClick = onSkip,
            modifier = Modifier.heightIn(min = 48.dp).sunriseEntrance(motion, 8.dp),
        ) { Text(CodeIntroCopy.SKIP) }
    }
}
