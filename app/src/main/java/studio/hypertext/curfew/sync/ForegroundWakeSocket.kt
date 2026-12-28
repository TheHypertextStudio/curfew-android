package studio.hypertext.curfew.sync

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import studio.hypertext.curfew.config.ProductionServices
import java.net.URI

/**
 * Ktor WebSocket client providing best-effort wake change signals while an alarm is active.
 * Uses [CurfewHttpClient.webSocket] for shared connection-pool reuse, protocol pings, and
 * `TrafficStats`-tagged sockets while keeping [scope] bound to the caller lifecycle.
 */
class ForegroundWakeSocket(
    private val client: HttpClient = CurfewHttpClient.webSocket,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private var socketJob: Job? = null

    fun connect(
        endpoint: URI,
        bearerToken: String,
        deviceId: String,
        deviceProof: String,
        onCiphertextRecordAvailable: () -> Unit,
        onDisconnected: () -> Unit,
        onRemoteCommandAvailable: () -> Unit = {},
    ) {
        require(ProductionServices.isSyncSocket(endpoint))
        require(bearerToken.isNotBlank())
        require(deviceId.isNotBlank())
        require(deviceProof.isNotBlank())
        close()
        val job =
            scope.launch {
                try {
                    client.webSocket(
                        urlString = endpoint.toASCIIString(),
                        request = {
                            bearerAuth(bearerToken)
                            header("X-Curfew-Device-ID", deviceId)
                            header("DPoP", deviceProof)
                        },
                    ) {
                        for (frame in incoming) {
                            val text = (frame as? Frame.Text)?.readText() ?: continue
                            if (text.length <= CurfewHttpClient.DEFAULT_MAX_BYTES) {
                                if (isRemoteCommandFrame(text)) {
                                    onRemoteCommandAvailable()
                                } else {
                                    onCiphertextRecordAvailable()
                                }
                            }
                        }
                    }
                    onDisconnected()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    onDisconnected()
                }
            }
        socketJob = job
    }

    fun close() {
        socketJob?.cancel()
        socketJob = null
    }

    private fun isRemoteCommandFrame(text: String): Boolean {
        val obj = runCatching { CurfewHttpClient.json.decodeFromString<JsonObject>(text) }.getOrNull() ?: return false
        val type = obj["type"] as? JsonPrimitive ?: return false
        return type.isString && type.content == "command"
    }
}
