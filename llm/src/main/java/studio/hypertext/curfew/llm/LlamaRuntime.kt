package studio.hypertext.curfew.llm

import android.content.Context
import android.util.Log

/**
 * Loads llama.cpp once per process. A phone whose ABI Curfew ships no native build for, or whose
 * linker refuses the library, gets `false`, and callers treat that as having no model.
 */
object LlamaRuntime {
    private const val TAG = "CurfewLlm"

    @Volatile private var loaded: Boolean? = null

    /** True once llama.cpp and the CPU build that suits this phone are loaded. */
    @Synchronized
    fun load(context: Context): Boolean {
        loaded?.let { return it }
        val result =
            try {
                System.loadLibrary("curfew_llm")
                nativeInit(context.applicationInfo.nativeLibraryDir)
                true
            } catch (error: UnsatisfiedLinkError) {
                Log.w(TAG, "llama.cpp is not available on this phone", error)
                false
            }
        loaded = result
        return result
    }

    private external fun nativeInit(libraryDir: String)
}

/**
 * One GGUF model held in memory with its context. [score] runs one prompt from an empty
 * context, so answers never depend on earlier prompts. Calls are serialized in native code.
 */
class LlamaModel private constructor(
    private var handle: Long,
) : AutoCloseable {
    /**
     * Runs [prompt] in the model's own chat format and returns how likely the answer starts with
     * [first] rather than [second], from 0 to 1. Returns null when llama.cpp fails.
     */
    fun score(
        prompt: String,
        first: String,
        second: String,
    ): Float? {
        check(handle != 0L) { "The model is closed" }
        return nativeScore(handle, prompt, first, second).takeIf { it >= 0f }
    }

    @Synchronized
    override fun close() {
        if (handle == 0L) return
        nativeFree(handle)
        handle = 0L
    }

    private external fun nativeScore(
        handle: Long,
        prompt: String,
        first: String,
        second: String,
    ): Float

    private external fun nativeFree(handle: Long)

    companion object {
        /** Loads the GGUF file at [path], or returns null. Call [LlamaRuntime.load] first. */
        fun open(path: String): LlamaModel? = nativeLoad(path).takeIf { it != 0L }?.let(::LlamaModel)

        @JvmStatic private external fun nativeLoad(path: String): Long
    }
}
