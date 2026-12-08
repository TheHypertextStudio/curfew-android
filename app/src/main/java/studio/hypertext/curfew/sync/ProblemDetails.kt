package studio.hypertext.curfew.sync

import kotlinx.serialization.Serializable

/**
 * RFC 7807 Problem Details payload decoded from `application/problem+json` error responses.
 *
 * All properties default to `null` so partially populated error payloads from sync, auth, or
 * edge workers deserialize cleanly through [CurfewHttpClient.json].
 */
@Serializable
internal data class ProblemDetails(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val instance: String? = null,
    val error: String? = null,
) {
    companion object {
        private const val PROBLEM_JSON_MEDIA_TYPE = "application/problem+json"

        /**
         * Returns `true` when [contentType] identifies an RFC 7807 `application/problem+json`
         * payload (ignoring case and optional media type parameters such as `; charset=utf-8`).
         */
        fun isProblemJson(contentType: String?): Boolean =
            contentType?.contains(PROBLEM_JSON_MEDIA_TYPE, ignoreCase = true) == true

        /**
         * Decodes [body] into [ProblemDetails] via [CurfewHttpClient.json] when [contentType]
         * matches `application/problem+json`, returning `null` for non-problem responses or
         * malformed JSON.
         */
        fun parseOrNull(
            contentType: String?,
            body: String,
        ): ProblemDetails? {
            if (!isProblemJson(contentType) || body.isBlank()) {
                return null
            }
            return runCatching {
                CurfewHttpClient.json.decodeFromString<ProblemDetails>(body)
            }.getOrNull()
        }
    }
}
