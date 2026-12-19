package studio.hypertext.curfew.enforcement.judge

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException

/**
 * Judges apps with Gemini Nano through the ML Kit GenAI Prompt API, when AICore offers it.
 *
 * AICore is missing or refuses the feature on many phones. Willie's Pixel on the Android 17 beta
 * answers `checkStatus` with error 606 (FEATURE_NOT_FOUND). Such errors turn this model off for
 * the rest of the process, so the judge moves on to the next model or to the list. A transient
 * error during one answer still blocks that one app, through the judge's fail-closed rule.
 */
class GeminiNanoWorkBlockJudge(
    @Suppress("unused") private val context: Context,
) : WorkBlockModelJudge {
    override val name: String = "gemini_nano"

    private val readiness = ModelReadiness(SystemClock::elapsedRealtime)
    private val model: GenerativeModel by lazy { Generation.getClient() }

    override suspend fun isReady(): Boolean {
        readiness.cached()?.let { return it }
        val status = status() ?: return false
        return (status == FeatureStatus.AVAILABLE).also(readiness::record)
    }

    override suspend fun prepare() {
        if (status() != FeatureStatus.DOWNLOADABLE) return
        try {
            model.download().collect {}
            readiness.record(status() == FeatureStatus.AVAILABLE)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            noteFailure(error)
        }
    }

    override suspend fun judge(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
    ): WorkBlockModelAnswer {
        val response =
            try {
                model.generateContent(
                    generateContentRequest(TextPart(WorkBlockModelPrompt.build(request, input))) {
                        temperature = 0f
                        topK = 1
                        maxOutputTokens = MAX_OUTPUT_TOKENS
                    },
                )
            } catch (error: GenAiException) {
                noteFailure(error)
                throw error
            }
        val text =
            response.candidates
                .firstOrNull()
                ?.text
                .orEmpty()
        return WorkBlockModelPrompt.parse(text, input)
    }

    private suspend fun status(): Int? =
        try {
            model.checkStatus()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            noteFailure(error)
            null
        }

    private fun noteFailure(error: Exception) {
        val code = (error as? GenAiException)?.errorCode
        Log.w(TAG, "Gemini Nano is unavailable (code $code)", error)
        if (code == null || code in PERMANENT_ERRORS) readiness.disable() else readiness.record(false)
    }

    private companion object {
        const val TAG = "CurfewJudge"
        const val MAX_OUTPUT_TOKENS = 4

        /** Errors that a retry in this process cannot fix. */
        val PERMANENT_ERRORS =
            setOf(
                GenAiException.ErrorCode.FEATURE_NOT_FOUND,
                GenAiException.ErrorCode.NOT_SUPPORTED,
                GenAiException.ErrorCode.AICORE_INCOMPATIBLE,
                GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE,
                GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED,
            )
    }
}
