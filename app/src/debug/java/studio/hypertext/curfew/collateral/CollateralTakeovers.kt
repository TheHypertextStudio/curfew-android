package studio.hypertext.curfew.collateral

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.createBitmap
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.R
import studio.hypertext.curfew.checkpoint.Answer
import studio.hypertext.curfew.checkpoint.CheckpointSession
import studio.hypertext.curfew.ui.AlarmRingingScreen
import studio.hypertext.curfew.ui.AllowedAppEntry
import studio.hypertext.curfew.ui.BlockTimeLeft
import studio.hypertext.curfew.ui.CheckpointPromptScreen
import studio.hypertext.curfew.ui.PromptPhase
import studio.hypertext.curfew.ui.WorkBlockCopy
import studio.hypertext.curfew.ui.WorkBlockScreen
import studio.hypertext.curfew.ui.WorkBlockScreenActions
import studio.hypertext.curfew.ui.WorkBlockScreenState
import studio.hypertext.curfew.ui.formatTime
import kotlin.time.Instant

/** Side of a drawn app icon in pixels, the size the real block screen loads. */
private const val ICON_PX = 144

/** Corner radius of a drawn app icon. */
private const val ICON_CORNER_PX = 40f

/** Space between the edge of an app icon and its symbol. */
private const val ICON_INSET_PX = 38

/** Seconds until the prompt offers Skip, as it reads just after arriving. */
private const val SECONDS_UNTIL_SKIP = 25

/** The rating chosen on the checkpoint prompt. */
private const val PROMPT_RATING = 4

/** A symbol and background color standing in for one app's launcher icon. */
private data class AppIcon(
    @DrawableRes val symbol: Int,
    @ColorInt val background: Int,
)

/** Icons for the story's work apps, drawn from Curfew's own symbols so no other brand appears. */
private val appIcons =
    mapOf(
        "Calendar" to AppIcon(R.drawable.ic_calendar_month_24, 0xFF2F6DB5.toInt()),
        "Notes" to AppIcon(R.drawable.ic_edit_24, 0xFFC27A12.toInt()),
        "Files" to AppIcon(R.drawable.ic_download_rounded, 0xFF3C7A57.toInt()),
        "Contacts" to AppIcon(R.drawable.ic_person_rounded, 0xFF7A5BA6.toInt()),
        "Clock" to AppIcon(R.drawable.ic_schedule_24, 0xFF44546A.toInt()),
        "Camera" to AppIcon(R.drawable.ic_photo_camera_rounded, 0xFFB04A5A.toInt()),
    )

/** The weekday alarm ringing, waiting for the code to be scanned. */
@Composable
internal fun CollateralRingingAlarm() {
    AlarmRingingScreen(
        time = formatTime(CollateralStory.WAKE_TIME),
        conditionLabel = CollateralStory.PLACE,
        actionLabel = stringResource(R.string.alarm_scan_code),
        onOpenAction = {},
        onRecover = {},
    )
}

/** The screen over a blocked app, with the block's remaining time measured from [now]. */
@Composable
internal fun CollateralWorkBlock(
    now: Instant,
    zone: TimeZone,
) {
    val context = LocalContext.current
    val apps =
        remember(context) {
            val settings = CollateralStory.workBlocks.settings
            val allowed = settings.defaultPackages + settings.alwaysAllowedPackages
            CollateralStory.workApps.filter { it.packageName in allowed }.map { app ->
                AllowedAppEntry(app.packageName, app.name, drawAppIcon(context, appIcons.getValue(app.name)))
            }
        }
    val today = now.toLocalDateTime(zone).date
    val nowMs = now.toEpochMilliseconds()
    val startMs =
        today
            .atTime(CollateralStory.BLOCK_START)
            .toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
            .toEpochMilliseconds()
    val endMs =
        today
            .atTime(CollateralStory.BLOCK_END)
            .toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
            .toEpochMilliseconds()
    val endLabel = formatTime(CollateralStory.BLOCK_END)
    WorkBlockScreen(
        state =
            WorkBlockScreenState(
                label = CollateralStory.BLOCK,
                taskTitle = CollateralStory.TASK,
                timeLeft =
                    BlockTimeLeft(
                        fraction = WorkBlockCopy.fractionLeft(startMs, endMs, nowMs),
                        text = WorkBlockCopy.timeLeftText(endMs - nowMs, endLabel),
                    ),
                blockedLine =
                    WorkBlockCopy.blockedLine(
                        appName = CollateralStory.BLOCKED_APP,
                        // The block screen drops AM and PM from this line.
                        shortEnd = endLabel.takeWhile { it.isDigit() || it == ':' },
                        task = CollateralStory.TASK,
                    ),
                allowedApps = apps,
            ),
        actions = WorkBlockScreenActions(onBackToWork = {}, onOpenApp = {}, onEndBlock = {}),
    )
}

/** The afternoon checkpoint just after it arrives, with its first question answered. */
@Composable
internal fun CollateralCheckpointPrompt() {
    val checkpoint = CollateralStory.checkpoints.first()
    CheckpointPromptScreen(
        name = checkpoint.name,
        timeLabel = formatTime(CollateralStory.CHECKPOINT_TIME),
        phase =
            PromptPhase.Asking(
                CheckpointSession(
                    questions = checkpoint.questions,
                    answers = mapOf(CollateralStory.DAY_QUESTION to Answer.Rating(PROMPT_RATING)),
                ),
            ),
        secondsUntilSkip = SECONDS_UNTIL_SKIP,
        onAnswer = { _, _ -> },
        onNext = {},
        onSkip = {},
        onClose = {},
    )
}

/** Draws [icon] as a round launcher icon with a white symbol. */
private fun drawAppIcon(
    context: Context,
    icon: AppIcon,
): ImageBitmap {
    val bitmap = createBitmap(ICON_PX, ICON_PX)
    val canvas = Canvas(bitmap)
    val side = ICON_PX.toFloat()
    // A rounded square reads as an app icon; a circle reads as one of Curfew's own buttons.
    canvas.drawRoundRect(
        0f,
        0f,
        side,
        side,
        ICON_CORNER_PX,
        ICON_CORNER_PX,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = icon.background },
    )
    checkNotNull(context.getDrawable(icon.symbol)) { "An app icon symbol is missing" }.mutate().apply {
        setTint(Color.WHITE)
        setBounds(ICON_INSET_PX, ICON_INSET_PX, ICON_PX - ICON_INSET_PX, ICON_PX - ICON_INSET_PX)
        draw(canvas)
    }
    return bitmap.asImageBitmap()
}
