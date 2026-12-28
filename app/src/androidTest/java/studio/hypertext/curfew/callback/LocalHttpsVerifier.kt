package studio.hypertext.curfew.callback

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import studio.hypertext.curfew.protocols.CallbackDefinition
import studio.hypertext.curfew.sync.CurfewDebugTls
import java.io.BufferedReader
import java.io.Closeable
import java.net.InetAddress
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** A loopback TLS peer. Its certificate is trusted only inside this instrumentation process. */
internal class LocalHttpsVerifier : Closeable {
    private val previousFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
    private val executor = Executors.newSingleThreadExecutor()
    private val socket: SSLServerSocket

    @Volatile var definition: CallbackDefinition? = null

    @Volatile var mode = "pending"
    val requests = AtomicInt(0)
    private var replayApproval: JSONObject? = null

    init {
        val keys =
            KeyStore.getInstance("PKCS12").apply {
                InstrumentationRegistry
                    .getInstrumentation()
                    .context.assets
                    .open("verifier-fixture.p12")
                    .use { load(it, "fixture-only".toCharArray()) }
            }
        val keyManager =
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(keys, "fixture-only".toCharArray())
            }
        val trustManagerFactory =
            TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(keys)
            }
        val tls =
            SSLContext.getInstance("TLS").apply {
                init(keyManager.keyManagers, trustManagerFactory.trustManagers, null)
            }
        val verifierTrustManager =
            trustManagerFactory.trustManagers.filterIsInstance<X509TrustManager>().first()
        HttpsURLConnection.setDefaultSSLSocketFactory(tls.socketFactory)
        CurfewDebugTls.setDelegate(tls.socketFactory to verifierTrustManager)
        socket =
            tls.serverSocketFactory.createServerSocket(0, 10, InetAddress.getByName("127.0.0.1")) as SSLServerSocket
        executor.submit {
            while (!socket.isClosed) {
                runCatching { (socket.accept() as SSLSocket).use(::respond) }
            }
        }
    }

    val endpoint get() = "https://localhost:${socket.localPort}/wake"

    private fun respond(client: SSLSocket) {
        client.soTimeout = 5_000
        val reader = client.inputStream.bufferedReader()
        check(reader.readLine().startsWith("POST /wake "))
        val challenge = JSONObject(readBody(reader))
        val configured = requireNotNull(definition)
        check(challenge.getString("callbackId") == configured.callbackId)
        val unsignedChallenge = JSONObject(challenge.toString()).apply { remove("mac") }
        check(sign(configured, "curfew-callback-request-v1", unsignedChallenge) == challenge.getString("mac"))
        requests.incrementAndFetch()
        val responseMode = mode
        val response = unsignedResponse(challenge, responseMode)
        if (responseMode == "replay-seed") {
            replayApproval =
                JSONObject(response.toString()).apply {
                    put("status", "satisfied")
                    put("mac", sign(configured, "curfew-callback-response-v1", this))
                }
        }
        response
            .put(
                "mac",
                if (responseMode == "forged") "invalid" else sign(configured, "curfew-callback-response-v1", response),
            )
        val body =
            when (responseMode) {
                "malformed" -> "{}"
                "replayed-approval" -> requireNotNull(replayApproval).toString()
                else -> response.toString()
            }
        writeResponse(client, if (responseMode == "unavailable") "503 Service Unavailable" else "200 OK", body)
    }

    private fun readBody(reader: BufferedReader): String {
        var length = 0
        while (true) {
            val header = reader.readLine() ?: error("No request body")
            if (header.isEmpty()) break
            if (header.startsWith("Content-Length:", ignoreCase = true)) {
                length =
                    header.substringAfter(':').trim().toInt()
            }
        }
        require(length in 1..8192)
        val chars = CharArray(length)
        var offset = 0
        while (offset < length) {
            val count = reader.read(chars, offset, length - offset)
            check(count > 0)
            offset += count
        }
        return String(chars)
    }

    private fun unsignedResponse(
        challenge: JSONObject,
        responseMode: String,
    ): JSONObject {
        val now = Clock.System.now()
        return JSONObject().apply {
            put(
                "campaignId",
                if (responseMode == "wrong-occurrence") "another-alarm" else challenge.getString("campaignId"),
            )
            put("nonce", challenge.getString("nonce"))
            put(
                "observedAt",
                when (responseMode) {
                    "expired" -> Instant.parse(challenge.getString("challengedAt"))
                    "future" -> now.plus(60.seconds)
                    else -> now
                }.toString(),
            )
            put(
                "expiresAt",
                when (responseMode) {
                    "expired" -> Instant.parse(challenge.getString("challengedAt")).plus(1.nanoseconds)
                    "future" -> now.plus(90.seconds)
                    else -> now.plus(30.seconds)
                }.toString(),
            )
            put("status", if (responseMode in setOf("pending", "replay-seed")) "pending" else "satisfied")
        }
    }

    private fun writeResponse(
        client: SSLSocket,
        status: String,
        body: String,
    ) {
        val bytes = body.toByteArray()
        client.outputStream
            .write(
                "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    .toByteArray(),
            )
        client.outputStream.write(bytes)
        client.outputStream.flush()
    }

    private fun sign(
        definition: CallbackDefinition,
        info: String,
        body: JSONObject,
    ): String {
        fun hmac(
            key: ByteArray,
            data: ByteArray,
        ): ByteArray =
            Mac.getInstance("HmacSHA256").run {
                init(SecretKeySpec(key, "HmacSHA256"))
                doFinal(data)
            }
        val extracted =
            hmac(
                definition.callbackId.toByteArray(),
                Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(definition.secret),
            )
        val key = hmac(extracted, info.toByteArray() + byteArrayOf(1))
        val canonical =
            body.keys().asSequence().toList().sorted().joinToString(",", "{", "}") {
                JSONObject.quote(it) + ":" + JSONObject.quote(body.getString(it))
            }
        return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(hmac(key, canonical.toByteArray()))
    }

    override fun close() {
        CurfewDebugTls.setDelegate(null)
        socket.close()
        executor.shutdownNow()
        HttpsURLConnection.setDefaultSSLSocketFactory(previousFactory)
    }
}
