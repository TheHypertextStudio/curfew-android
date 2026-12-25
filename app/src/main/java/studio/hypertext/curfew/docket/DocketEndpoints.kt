package studio.hypertext.curfew.docket

import studio.hypertext.curfew.BuildConfig

/**
 * Docket's OAuth and MCP addresses. Production builds use clearthedocket.com; every other
 * environment uses Docket staging, matching the macOS development flavor.
 */
data class DocketEndpoints(
    val mcpResource: String,
    val authorizationEndpoint: String,
    val registrationEndpoint: String,
    val tokenEndpoint: String,
    val webOrigin: String,
) {
    /** Endpoint sets and the selection for this build. */
    companion object {
        /** Builds the endpoint set Docket serves from [webOrigin] and [apiOrigin]. */
        fun of(
            webOrigin: String,
            apiOrigin: String,
        ) = DocketEndpoints(
            mcpResource = "$apiOrigin/mcp",
            authorizationEndpoint = "$webOrigin/api/auth/oauth2/authorize",
            registrationEndpoint = "$apiOrigin/api/auth/oauth2/register",
            tokenEndpoint = "$apiOrigin/api/auth/oauth2/token",
            webOrigin = webOrigin,
        )

        /** Docket production. */
        val PRODUCTION = of("https://clearthedocket.com", "https://api.clearthedocket.com")

        /** Docket staging, used by debug, acceptance and staging builds. */
        val STAGING = of("https://docket-staging.hypertext.studio", "https://docket-api-staging.hypertext.studio")

        /** The endpoint set for the running build. */
        val current: DocketEndpoints get() = if (BuildConfig.CURFEW_ENVIRONMENT == "production") PRODUCTION else STAGING
    }
}
