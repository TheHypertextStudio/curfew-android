package studio.hypertext.curfew.enforcement.judge

import android.content.Context

/**
 * The on-device models the plain build can use. Gemini Nano needs Google Play services, which the
 * plain build never ships, so it has none and judges work blocks against their list only.
 */
object OnDeviceWorkBlockModels {
    /** The models in the order the judge tries them. */
    @Suppress("UNUSED_PARAMETER")
    fun create(context: Context): List<WorkBlockModelJudge> = emptyList()
}
