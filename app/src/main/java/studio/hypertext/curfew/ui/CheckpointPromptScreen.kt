package studio.hypertext.curfew.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointQuestion
import studio.hypertext.curfew.checkpoint.CheckpointSession

/**
 * How a checkpoint prompt ended, which selects the message on the finished screen.
 * [SAVED] means answers were stored, [SKIPPED] means the user chose Skip, and [EXPIRED] means the
 * window closed before the user finished.
 */
enum class PromptOutcome { SAVED, SKIPPED, EXPIRED }

/**
 * What [CheckpointPromptScreen] is showing: [Asking] while a session is in progress, then [Finished] once.
 */
sealed interface PromptPhase {
    data class Asking(
        val session: CheckpointSession,
    ) : PromptPhase

    data class Finished(
        val outcome: PromptOutcome,
    ) : PromptPhase
}

/**
 * Fixed header height. Together with [DockHeight] and [SlotHeight] it keeps controls under the thumb
 * stable across question transitions and when Skip appears.
 */
internal val HeaderHeight = 80.dp

/**
 * Fixed height of the bottom dock: primary button, spacing, and the [SlotHeight] slot.
 */
internal val DockHeight = 144.dp

/**
 * Height reserved under the primary button for the Skip button, reserved even while Skip is hidden.
 */
internal val SlotHeight = CurfewControls.MinTouchTarget

/** Vertical gradient transition stop where the prompt backdrop fades into [surface]. */
private const val PROMPT_BACKDROP_GRADIENT_STOP = 0.65f

/** Horizontal slide fraction divisor (1/3 width) between sequential checkpoint questions. */
private const val QUESTION_SLIDE_DIVISOR = 3

/** Header emblem diameter next to the checkpoint name on the full-screen prompt. */
private val PromptHeaderMarkSize = 40.dp

/** Height of the primary Yes/No answer row matching single-row rating tiles. */
private val PromptYesNoRowHeight = 88.dp

/**
 * Number of lines reserved for the question text; longer prompts are ellipsized.
 */
private const val QUESTION_LINES = 3

/**
 * Full-screen checkpoint prompt hosted by `CheckpointActivity`.
 *
 * Stateless: it renders [phase] and reports input through callbacks, so the host owns the session.
 * While [PromptPhase.Asking] it shows the header, an animated question pane keyed on the session
 * index, and a dock with Next/Done. Skip appears in the dock once [secondsUntilSkip] reaches 0.
 * While [PromptPhase.Finished] it shows the outcome and a Close button.
 *
 * Fills the available window and applies system-bar and IME insets itself. On non-compact widths
 * the content is capped at 580dp and centered. Slide transitions are disabled when motion is off.
 *
 * @param name Checkpoint name shown in the header.
 * @param timeLabel Pre-formatted time text shown in the header.
 * @param onAnswer Called with the question id and answer; ignored for panes sliding out.
 * @param onNext Called when the dock button is pressed; the button is enabled only if the session can advance.
 * @param onSkip Called when the Skip button is pressed.
 * @param onClose Called from the Finished phase's Close button.
 */
@Composable
fun CheckpointPromptScreen(
    name: String,
    timeLabel: String,
    phase: PromptPhase,
    secondsUntilSkip: Int,
    onAnswer: (String, Answer) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = rememberMotionEnabled()
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(
                    Brush
                        .verticalGradient(
                            0f to scheme.primaryContainer,
                            PROMPT_BACKDROP_GRADIENT_STOP to scheme.surface,
                        ),
                ),
        contentAlignment = Alignment.TopCenter,
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val layoutMode = CurfewLayoutMode.forWidthDp(maxWidth.value.toInt())
            val containerModifier =
                if (layoutMode == CurfewLayoutMode.COMPACT) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.widthIn(max = CurfewPaneRatios.MaxPromptColumnWidth).fillMaxSize()
                }
            val effectsFloat = curfewEffectsSpec<Float>()
            AnimatedContent(
                targetState = phase,
                contentKey = { it::class },
                transitionSpec = { fadeIn(effectsFloat) togetherWith fadeOut(effectsFloat) },
                modifier = containerModifier,
                label = "prompt_phase",
            ) { currentPhase ->
                Column(Modifier.fillMaxSize()) {
                    when (currentPhase) {
                        is PromptPhase.Asking -> {
                            val session = currentPhase.session
                            PromptHeader(name, timeLabel, session)
                            AnimatedContent(
                                targetState = session.index,
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clipToBounds(),
                                transitionSpec = {
                                    if (motion) {
                                        (slideInHorizontally { it / QUESTION_SLIDE_DIVISOR } + fadeIn()) togetherWith
                                            (slideOutHorizontally { -it / QUESTION_SLIDE_DIVISOR } + fadeOut())
                                    } else {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    }
                                },
                                label = "question",
                            ) { index ->
                                val question = session.questions[index.coerceAtMost(session.questions.lastIndex)]
                                QuestionPane(
                                    question = question,
                                    answer = session.answers[question.id],
                                    // Ignore taps arriving on an outgoing slide after advancing.
                                    onAnswer = { answer -> if (index == session.index) onAnswer(question.id, answer) },
                                )
                            }
                            Dock(
                                buttonText =
                                    stringResource(
                                        if (session.index == session.questions.lastIndex) {
                                            R.string.checkpoint_action_done
                                        } else {
                                            R.string.checkpoint_action_next
                                        },
                                    ),
                                buttonEnabled = session.canAdvance,
                                onButton = onNext,
                            ) {
                                AnimatedVisibility(
                                    visible = secondsUntilSkip <= 0,
                                    enter = if (motion) fadeIn() else EnterTransition.None,
                                    exit = ExitTransition.None,
                                ) {
                                    TextButton(onClick = onSkip, modifier = Modifier.height(SlotHeight)) {
                                        Text(
                                            text = stringResource(R.string.checkpoint_action_skip),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        is PromptPhase.Finished -> {
                            // Drop header and counters once the checkpoint is done.
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                FinishedContent(outcome = currentPhase.outcome)
                            }
                            Dock(
                                buttonText = stringResource(R.string.checkpoint_action_close),
                                buttonEnabled = true,
                                onButton = onClose,
                            ) {}
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fixed-height header with the animated mark, the checkpoint [name], and [timeLabel].
 * Shows a "n of m" chip from [session] only when the session has more than one question.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PromptHeader(
    name: String,
    timeLabel: String,
    session: CheckpointSession,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(HeaderHeight)
                .padding(
                    start = CurfewSpacing.Comfortable,
                    end = CurfewSpacing.Comfortable,
                    top = CurfewSpacing.ScreenMargin,
                    bottom = CurfewSpacing.Tight,
                ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
    ) {
        MorphingMark(Modifier.size(PromptHeaderMarkSize), scheme.primary)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(CurfewSpacing.BaselineGap)) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (session.questions.size > 1) {
            Surface(
                shape = CircleShape,
                color = scheme.surface.copy(alpha = CurfewAlpha.ELEVATED_SCRIM),
            ) {
                Text(
                    text =
                        stringResource(
                            R.string.checkpoint_header_step_compact,
                            session.index + 1,
                            session.questions.size,
                        ),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = scheme.onSurface,
                    modifier =
                        Modifier
                            .padding(horizontal = CurfewSpacing.Compact, vertical = CurfewSpacing.ActionCluster),
                )
            }
        }
    }
}

/**
 * One question page: a bottom-anchored prompt in a fixed-height box, a hint line, and the answer control
 * for the question type. [answer] is the stored answer, if any, and every change goes to [onAnswer].
 * Scrolls vertically when the window is too short, for example with the keyboard open or at large text sizes.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QuestionPane(
    question: CheckpointQuestion,
    answer: Answer?,
    onAnswer: (Answer) -> Unit,
) {
    val style = MaterialTheme.typography.headlineLargeEmphasized
    val boxHeight: Dp = with(LocalDensity.current) { style.lineHeight.toDp() } * QUESTION_LINES
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CurfewSpacing.Comfortable),
    ) {
        Spacer(Modifier.height(CurfewSpacing.SheetPadding))
        // Bottom-anchored so a one-line question sits against its answer controls and the
        // controls never move when the next question is longer or shorter.
        Box(Modifier.fillMaxWidth().height(boxHeight), contentAlignment = Alignment.BottomStart) {
            Text(
                text = question.prompt,
                style = style,
                maxLines = QUESTION_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.sectionHeading(),
            )
        }
        Spacer(Modifier.height(CurfewSpacing.SectionPadding))
        when (question) {
            is CheckpointQuestion.Rating -> {
                RatingAnswer(question, answer as? Answer.Rating, onAnswer)
            }

            is CheckpointQuestion.YesNo -> {
                ConnectedOptionRow(
                    labels =
                        listOf(
                            stringResource(R.string.checkpoint_answer_yes),
                            stringResource(R.string.checkpoint_answer_no),
                        ),
                    selected = (answer as? Answer.YesNo)?.let { if (it.value) 0 else 1 },
                    onSelect = { onAnswer(Answer.YesNo(it == 0)) },
                    height = PromptYesNoRowHeight,
                    textStyleBig = true,
                )
            }

            is CheckpointQuestion.Choice -> {
                ConnectedOptionColumn(
                    labels = question.options,
                    selected = (answer as? Answer.Choice)?.index,
                    onSelect = { onAnswer(Answer.Choice(it)) },
                )
            }

            is CheckpointQuestion.Text -> {
                TextAnswer(question, answer as? Answer.Text, onAnswer)
            }
        }
        Spacer(Modifier.height(CurfewSpacing.SheetPadding))
    }
}

/**
 * Fixed-height bottom area holding the primary button ([buttonText], [buttonEnabled], [onButton])
 * and a [SlotHeight] row for [slot], which is centered and may be empty.
 */
@Composable
internal fun Dock(
    buttonText: String,
    buttonEnabled: Boolean,
    onButton: () -> Unit,
    slot: @Composable () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(DockHeight)
                .padding(
                    start = CurfewSpacing.Comfortable,
                    end = CurfewSpacing.Comfortable,
                    top = CurfewSpacing.Tight,
                    bottom = CurfewSpacing.SheetPadding,
                ),
        verticalArrangement = Arrangement.spacedBy(CurfewSpacing.Compact),
    ) {
        ExpressiveButton(text = buttonText, enabled = buttonEnabled, onClick = onButton)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(SlotHeight),
            contentAlignment = Alignment.Center,
        ) { slot() }
    }
}
