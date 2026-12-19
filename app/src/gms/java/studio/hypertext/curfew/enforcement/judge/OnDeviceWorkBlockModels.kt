package studio.hypertext.curfew.enforcement.judge

import android.content.Context

/**
 * The on-device models the Play build can use, in the order the judge tries them: Gemini Nano
 * through AICore, then the floor model on phones where AICore offers no Nano.
 */
object OnDeviceWorkBlockModels {
    fun create(context: Context): List<WorkBlockModelJudge> =
        listOf(
            GeminiNanoWorkBlockJudge(context.applicationContext),
            FloorWorkBlockModelJudge(context.applicationContext),
        )
}
