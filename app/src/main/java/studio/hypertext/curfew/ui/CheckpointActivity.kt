package studio.hypertext.curfew.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toLocalDateTime
import studio.hypertext.curfew.checkpoint.CheckpointDefinition
import studio.hypertext.curfew.checkpoint.CheckpointExpiry
import studio.hypertext.curfew.checkpoint.CheckpointResponse
import studio.hypertext.curfew.checkpoint.CheckpointSession
import studio.hypertext.curfew.checkpoint.ResponseStatus
import studio.hypertext.curfew.checkpoint.fromSavedState
import studio.hypertext.curfew.checkpoint.toSavedState
import studio.hypertext.curfew.di.ApplicationScope
import studio.hypertext.curfew.di.IoDispatcher
import studio.hypertext.curfew.persistence.CheckpointRepository
import studio.hypertext.curfew.persistence.CurfewPreferences
import studio.hypertext.curfew.platform.CheckpointNotifier
import studio.hypertext.curfew.sync.WakeSyncScheduler
import studio.hypertext.curfew.ui.theme.AppearanceSettings
import studio.hypertext.curfew.ui.theme.CurfewTheme
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/**
 * Shows one open prompt. It is a separate activity from MainActivity so that it can sit over the
 * keyguard without turning the launcher entry point into one, and so it has no way to reach the
 * rest of the app while locked.
 */
@AndroidEntryPoint
class CheckpointActivity : ComponentActivity() {
    @Inject @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject @IoDispatcher
    lateinit var ioDispatcher: CoroutineDispatcher

    @Inject lateinit var curfewPreferences: CurfewPreferences

    @Inject lateinit var checkpointRepository: CheckpointRepository

    private var activeCheckpointId by mutableStateOf<String?>(null)
    private var activeResponseId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!loadRouteFromIntent(intent)) {
            finish()
            return
        }
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent {
            val prefs by curfewPreferences.state.collectAsStateWithLifecycle(initialValue = null)
            CurfewTheme(appearance = prefs?.appearance ?: AppearanceSettings()) {
                val checkpointId = activeCheckpointId
                val responseId = activeResponseId
                if (checkpointId != null && responseId != null) {
                    CheckpointHost(checkpointId, responseId, onClose = ::finish)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!loadRouteFromIntent(intent)) {
            finish()
        }
    }

    private fun loadRouteFromIntent(intent: Intent): Boolean {
        val checkpointId = intent.getStringExtra(EXTRA_CHECKPOINT_ID) ?: return false
        val responseId = intent.getStringExtra(EXTRA_RESPONSE_ID) ?: return false
        activeCheckpointId = checkpointId
        activeResponseId = responseId
        return true
    }

    companion object {
        private const val EXTRA_CHECKPOINT_ID = "checkpoint_id"
        private const val EXTRA_RESPONSE_ID = "response_id"

        fun intent(
            context: Context,
            checkpointId: String,
            responseId: String,
        ): Intent =
            Intent(context, CheckpointActivity::class.java)
                .putExtra(EXTRA_CHECKPOINT_ID, checkpointId)
                .putExtra(EXTRA_RESPONSE_ID, responseId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    private data class LoadedPrompt(
        val definition: CheckpointDefinition,
        val response: CheckpointResponse,
    )

    @Composable
    private fun CheckpointHost(
        checkpointId: String,
        responseId: String,
        onClose: () -> Unit,
    ) {
        val context = LocalContext.current
        val repository = checkpointRepository
        val loaded by produceState<LoadedPrompt?>(null, checkpointId, responseId) {
            val definition = repository.definition(checkpointId)
            val response = repository.response(responseId)
            val expired =
                response != null &&
                    CheckpointExpiry.isExpired((Clock.System.now() - response.firedAt))
            if (definition == null || response == null || response.status != ResponseStatus.OPEN || expired) {
                repository.expireStale()
                CheckpointNotifier.cancel(context, checkpointId)
                onClose()
            } else {
                value = LoadedPrompt(definition, response)
            }
        }
        val current = loaded
        if (current == null) {
            BackHandler(enabled = true) {}
        } else {
            PromptSession(current, repository, onClose)
        }
    }

    @Composable
    private fun PromptSession(
        prompt: LoadedPrompt,
        repository: CheckpointRepository,
        onClose: () -> Unit,
    ) {
        val definition = prompt.definition
        val responseId = prompt.response.id
        val appContext = LocalContext.current.applicationContext
        val locale = rememberAppLocale()
        val saver =
            remember(definition, responseId) {
                Saver<CheckpointSession, List<String>>(
                    save = { it.toSavedState() },
                    restore = { CheckpointSession.fromSavedState(definition.questions, it) },
                )
            }
        var session by rememberSaveable(responseId, stateSaver = saver) {
            mutableStateOf(CheckpointSession(definition.questions))
        }
        var outcomeName by rememberSaveable(responseId) { mutableStateOf<String?>(null) }
        val outcome = outcomeName?.let(PromptOutcome::valueOf)
        var submitting by remember { mutableStateOf(false) }

        // Block Back while asking; allow Back to close once finished.
        BackHandler(enabled = outcome == null) {}

        // Measured from when the screen first appears, so opening the prompt late does not skip the pause.
        val openedAt by rememberSaveable(responseId) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        var elapsedMillis by remember(responseId) { mutableLongStateOf(SystemClock.elapsedRealtime() - openedAt) }
        LaunchedEffect(openedAt, responseId, outcome) {
            while (outcome == null) {
                elapsedMillis = SystemClock.elapsedRealtime() - openedAt
                if (CheckpointExpiry.isExpired((Clock.System.now() - prompt.response.firedAt))) {
                    applicationScope.launch(ioDispatcher) {
                        withContext(NonCancellable) { repository.expireStale() }
                    }
                    CheckpointNotifier.cancel(appContext, definition.id)
                    outcomeName = PromptOutcome.EXPIRED.name
                    break
                }
                delay(250)
            }
        }

        val timeLabel =
            remember(prompt.response.firedAt, locale) {
                DateTimeFormatter
                    .ofLocalizedTime(FormatStyle.SHORT)
                    .withLocale(locale)
                    .format(
                        prompt.response.firedAt
                            .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                            .toJavaLocalDateTime(),
                    )
            }

        fun submitResolution(
            status: ResponseStatus,
            answers: Map<String, studio.hypertext.curfew.checkpoint.Answer>,
            target: PromptOutcome,
        ) {
            if (submitting || outcome != null) return
            submitting = true
            applicationScope.launch(ioDispatcher) {
                val saved =
                    withContext(NonCancellable) {
                        repository.resolve(responseId, status, definition.questions, answers)
                    }
                CheckpointNotifier.cancel(appContext, definition.id)
                WakeSyncScheduler.accelerate(appContext)
                withContext(Dispatchers.Main) {
                    submitting = false
                    outcomeName = if (saved) target.name else PromptOutcome.EXPIRED.name
                }
            }
        }

        CheckpointPromptScreen(
            name = definition.name,
            timeLabel = timeLabel,
            phase = if (outcome == null) PromptPhase.Asking(session) else PromptPhase.Finished(outcome),
            secondsUntilSkip = session.secondsUntilSkip((elapsedMillis).milliseconds),
            onAnswer = { questionId, answer -> session = session.answerFor(questionId, answer) },
            onNext = {
                val next = session.advanceIfReady()
                session = next
                if (next.isComplete) {
                    submitResolution(ResponseStatus.ANSWERED, next.answers, PromptOutcome.SAVED)
                }
            },
            // A skip records the prompt as skipped and nothing else, so partial answers are not kept.
            onSkip = {
                submitResolution(ResponseStatus.SKIPPED, emptyMap(), PromptOutcome.SKIPPED)
            },
            onClose = onClose,
        )
    }
}
