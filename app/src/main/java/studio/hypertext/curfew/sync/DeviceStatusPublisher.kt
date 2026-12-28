package studio.hypertext.curfew.sync

import android.content.Context
import android.os.SystemClock
import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZoneContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.config.ProductionServices
import studio.hypertext.curfew.enforcement.EnforcementPreferences
import studio.hypertext.curfew.enforcement.EnforcementSession
import studio.hypertext.curfew.persistence.CurfewPreferences
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.io.encoding.Base64
import kotlin.time.Instant

/**
 * Builds `DeviceStatusPublication` JSON matching `curfew-protocols/schemas/sync.json`
 * so Android devices report their live enforcement phase to `POST /sync/status`.
 */
object DeviceStatusFactory {
    private val IANA_ZONE_REGEX = Regex("^[A-Za-z_+-]+(?:/[A-Za-z0-9_+-]+)+$")
    private val secureRandom = SecureRandom()

    /**
     * Builds one `DeviceStatusPublication` payload from the current [session] and clock values.
     *
     * Active bedtime and protected-work sessions report `"locked"` with [activeLockoutEndsAt];
     * expired or absent sessions report `"working"` with a null lockout end.
     */
    fun create(
        deviceId: String,
        session: EnforcementSession?,
        statusVersion: Long,
        nowEpochMs: Long,
        elapsedRealtimeMs: Long,
        timeZoneId: String = TimeZoneContext.System.currentTimeZone().id,
        cursor: String = randomCursor(),
    ): JsonObject {
        require(statusVersion >= 1L) { "statusVersion must be positive" }
        val activeSession = session?.takeUnless { it.isExpired(nowEpochMs, elapsedRealtimeMs) }
        val phase = if (activeSession != null) "locked" else "working"
        val lockoutEndsAt = activeSession?.let { Instant.fromEpochMilliseconds(it.wallClockExpiryEpochMs).toString() }
        val normalizedZone = timeZoneId.takeIf { IANA_ZONE_REGEX.matches(it) } ?: "Etc/UTC"
        val digest = scheduleDigest(activeSession)
        return buildJsonObject {
            put("type", "status")
            put("cursor", cursor)
            put("deviceId", deviceId)
            put("phase", phase)
            put("timeZone", normalizedZone)
            put("scheduleDigest", digest)
            put("statusVersion", statusVersion)
            put("observedAt", Instant.fromEpochMilliseconds(nowEpochMs).toString())
            if (lockoutEndsAt != null) {
                put("activeLockoutEndsAt", lockoutEndsAt)
            } else {
                put("activeLockoutEndsAt", JsonNull)
            }
        }
    }

    /** Computes the 43-character base64url SHA-256 digest required by `DeviceStatusPublication`. */
    fun scheduleDigest(activeSession: EnforcementSession?): String {
        val canonical =
            if (activeSession == null) {
                "android:none"
            } else {
                val allowed = activeSession.allowedAppPackages.sorted().joinToString(",")
                val chosen = activeSession.chosenAppPackages.sorted().joinToString(",")
                "android:${activeSession.purpose.name}:${activeSession.consentRevision}:" +
                    "${activeSession.wallClockExpiryEpochMs}:${activeSession.label}:$chosen:$allowed"
            }
        val hash = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(hash)
    }

    /** Generates a 24-byte random cursor encoded as 32 URL-safe characters. */
    fun randomCursor(): String {
        val bytes = ByteArray(24)
        secureRandom.nextBytes(bytes)
        return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)
    }
}

/**
 * Pure port-based reporter for `POST /sync/status`, advancing the persisted `statusVersion`
 * only after an HTTP 2xx acknowledgement.
 */
internal class DeviceStatusReporter(
    private val loadSession: suspend () -> EnforcementSession?,
    private val resolveDeviceId: () -> String,
    private val readVersion: suspend () -> Long,
    private val saveVersion: suspend (Long) -> Unit,
    private val executePost: suspend (endpoint: String, jsonBody: String) -> Int,
    private val saveStatus: suspend (version: Long, scheduleDigest: String) -> Unit = { version, _ ->
        saveVersion(version)
    },
    private val nowEpochMs: () -> Long = System::currentTimeMillis,
    private val elapsedRealtimeMs: () -> Long = SystemClock::elapsedRealtime,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun publish(): Boolean =
        withContext(ioDispatcher) {
            try {
                val session = loadSession()
                val deviceId = resolveDeviceId()
                val nextVersion = readVersion() + 1L
                val payload =
                    DeviceStatusFactory.create(
                        deviceId = deviceId,
                        session = session,
                        statusVersion = nextVersion,
                        nowEpochMs = nowEpochMs(),
                        elapsedRealtimeMs = elapsedRealtimeMs(),
                    )
                val endpoint = "${ProductionServices.SYNC_ORIGIN}/sync/status"
                val jsonBody = Json.encodeToString(JsonObject.serializer(), payload)
                val statusCode = executePost(endpoint, jsonBody)
                if (statusCode in 200..299) {
                    val digest = payload["scheduleDigest"]!!.jsonPrimitive.content
                    saveStatus(nextVersion, digest)
                    true
                } else {
                    false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: MissingAccessTokenException) {
                false
            } catch (_: Exception) {
                false
            }
        }
}

/** Android entry point that binds [DeviceStatusReporter] to local enforcement state and auth. */
class DeviceStatusPublisher(
    context: Context,
    httpClient: HttpClient = CurfewHttpClient.shared,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val reporter =
        DeviceStatusReporter(
            loadSession = { EnforcementPreferences(appContext).readSession() },
            resolveDeviceId = { NativeDeviceProofAuthenticator(appContext, httpClient).deviceId() },
            readVersion = { CurfewPreferences(appContext).deviceStatusVersion() },
            saveVersion = { CurfewPreferences(appContext).recordDeviceStatusVersion(it) },
            saveStatus = { version, digest ->
                CurfewPreferences(appContext).recordDeviceStatus(version, digest)
            },
            executePost = { endpoint, jsonBody ->
                CurfewAuthenticatedClient
                    .forContext(appContext, httpClient)
                    .execute(
                        method = HttpMethod.Post,
                        endpoint = endpoint,
                        jsonBody = jsonBody,
                    ).statusCode
            },
            ioDispatcher = ioDispatcher,
        )

    suspend fun publish(): Boolean = reporter.publish()
}
