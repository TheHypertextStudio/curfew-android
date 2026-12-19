package studio.hypertext.curfew.enforcement.judge

import android.content.Context

/** The on-device models the Play build can use, in the order the judge tries them. */
object OnDeviceWorkBlockModels {
    /** Gemini Nano through AICore. */
    fun create(context: Context): List<WorkBlockModelJudge> =
        listOf(GeminiNanoWorkBlockJudge(context.applicationContext))
}
