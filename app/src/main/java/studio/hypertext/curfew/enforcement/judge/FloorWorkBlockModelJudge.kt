package studio.hypertext.curfew.enforcement.judge

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.llm.LlamaModel
import studio.hypertext.curfew.llm.LlamaRuntime
import java.io.File

/** Runs one prompt through a loaded model. Null means the model failed. */
fun interface FloorModelSession {
    fun complete(prompt: String): String?
}

/**
 * Judges apps with the floor model through llama.cpp, on every phone that has downloaded it. The
 * grammar holds the answer to `allow` or `block`, so the model cannot answer anything else.
 *
 * Loading the model takes longer than the judge waits for readiness, so the first readiness check
 * starts the load and answers false. Apps decided before the model is loaded use the list.
 */
class FloorWorkBlockModelJudge(
    private val installed: () -> File?,
    private val requestDownload: () -> Unit,
    private val open: (File) -> FloorModelSession?,
) : WorkBlockModelJudge {
    constructor(context: Context) : this(
        installed = { FloorModel.installed(context) },
        requestDownload = { FloorModelDownloadWorker.enqueue(context) },
        open = { file -> openLlama(context.applicationContext, file) },
    )

    override val name: String = "floor"

    // Loading runs outside any caller, because the judge cancels a slow readiness check and a
    // cancelled load would throw the opened model away.
    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var loadJob: Deferred<Unit>? = null

    @Volatile private var session: FloorModelSession? = null

    @Volatile private var failed = false

    override suspend fun isReady(): Boolean {
        if (session != null) return true
        if (failed || installed() == null) return false
        startLoad()
        return session != null
    }

    override suspend fun prepare() {
        if (installed() == null) {
            requestDownload()
            return
        }
        startLoad().await()
    }

    override suspend fun judge(
        request: WorkBlockJudgeRequest,
        input: WorkBlockJudgeInput,
    ): WorkBlockModelAnswer {
        val model = checkNotNull(session) { "The floor model is not loaded" }
        val text =
            withContext(Dispatchers.IO) { model.complete(WorkBlockModelPrompt.build(request, input)) }
                ?: throw IllegalStateException("The floor model did not answer")
        return WorkBlockModelPrompt.parse(text, input)
    }

    @Synchronized
    private fun startLoad(): Deferred<Unit> =
        loadJob ?: loadScope
            .async {
                val file = installed() ?: return@async
                session = open(file)
                // A file that llama.cpp cannot load will not load on the next try either.
                if (session == null) failed = true
            }.also { loadJob = it }

    private companion object {
        const val MAX_TOKENS = 4

        fun openLlama(
            context: Context,
            file: File,
        ): FloorModelSession? {
            if (!LlamaRuntime.load(context)) return null
            val model = LlamaModel.open(file.absolutePath) ?: return null
            return FloorModelSession { prompt -> model.complete(prompt, WorkBlockModelPrompt.GRAMMAR, MAX_TOKENS) }
        }
    }
}
