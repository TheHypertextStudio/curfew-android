package studio.hypertext.curfew.enforcement.judge

import android.content.Context

/**
 * The on-device models the plain build can use. Gemini Nano needs Google Play services, which the
 * plain build never ships, so the floor model is its only model.
 */
object OnDeviceWorkBlockModels {
    /** The models in the order the judge tries them. */
    fun create(context: Context): List<WorkBlockModelJudge> =
        listOf(FloorWorkBlockModelJudge(context.applicationContext))
}
