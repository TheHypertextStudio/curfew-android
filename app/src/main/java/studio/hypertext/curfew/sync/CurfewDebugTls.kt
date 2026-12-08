package studio.hypertext.curfew.sync

import okhttp3.OkHttpClient
import studio.hypertext.curfew.BuildConfig
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Holds a temporary TLS socket/trust override for debug instrumentation fixtures such as loopback
 * callback verifiers. Refuses mutation outside debug builds so release binaries stay locked to the
 * platform trust store.
 */
internal object CurfewDebugTls {
    @Volatile
    private var delegate: Pair<SSLSocketFactory, X509TrustManager>? = null

    /** Installs or clears the active debug TLS [delegate] while asserting [BuildConfig.DEBUG]. */
    fun setDelegate(delegate: Pair<SSLSocketFactory, X509TrustManager>?) {
        check(BuildConfig.DEBUG) { "Test TLS delegates are forbidden in release builds" }
        this.delegate = delegate
    }

    internal fun currentSocketFactory(): SSLSocketFactory? = delegate?.first

    internal fun currentTrustManager(): X509TrustManager? = delegate?.second
}

/**
 * Configures [OkHttpClient.Builder] to consult [CurfewDebugTls] in debug builds while leaving
 * release builds on the unmodified platform trust anchors.
 */
internal fun OkHttpClient.Builder.configureDebugTlsDelegate(): OkHttpClient.Builder =
    if (BuildConfig.DEBUG) {
        sslSocketFactory(
            CurfewDebugSslSocketFactory { CurfewDebugTls.currentSocketFactory() },
            CurfewDebugTrustManager { CurfewDebugTls.currentTrustManager() },
        )
    } else {
        this
    }

/**
 * Debug-only [SSLSocketFactory] that delegates to a temporary loopback verifier factory when set
 * during instrumentation tests, falling back to the platform default factory.
 */
private class CurfewDebugSslSocketFactory(
    private val overrideProvider: () -> SSLSocketFactory?,
) : SSLSocketFactory() {
    private val platformFactory: SSLSocketFactory by lazy {
        getDefault() as SSLSocketFactory
    }

    override fun getDefaultCipherSuites(): Array<String> =
        (overrideProvider() ?: platformFactory).defaultCipherSuites

    override fun getSupportedCipherSuites(): Array<String> =
        (overrideProvider() ?: platformFactory).supportedCipherSuites

    override fun createSocket(): Socket = (overrideProvider() ?: platformFactory).createSocket()

    override fun createSocket(
        s: Socket?,
        host: String?,
        port: Int,
        autoClose: Boolean,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(s, host, port, autoClose)

    override fun createSocket(
        host: String?,
        port: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(host, port)

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(host, port, localHost, localPort)

    override fun createSocket(
        host: InetAddress?,
        port: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(host, port)

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
    ): Socket = (overrideProvider() ?: platformFactory).createSocket(address, port, localAddress, localPort)
}

/**
 * Debug-only [X509ExtendedTrustManager] that delegates to a temporary loopback verifier trust
 * manager during instrumentation tests and otherwise enforces the platform system trust store.
 */
private class CurfewDebugTrustManager(
    private val overrideProvider: () -> X509TrustManager?,
) : X509ExtendedTrustManager() {
    private val systemTrustManager: X509TrustManager by lazy {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) {
        (overrideProvider() ?: systemTrustManager).checkClientTrusted(chain, authType)
    }

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkClientTrusted(chain, authType, socket)
            else -> active.checkClientTrusted(chain, authType)
        }
    }

    override fun checkClientTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkClientTrusted(chain, authType, engine)
            else -> active.checkClientTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
    ) {
        (overrideProvider() ?: systemTrustManager).checkServerTrusted(chain, authType)
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        socket: Socket,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkServerTrusted(chain, authType, socket)
            else -> active.checkServerTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        engine: SSLEngine,
    ) {
        when (val active = overrideProvider() ?: systemTrustManager) {
            is X509ExtendedTrustManager -> active.checkServerTrusted(chain, authType, engine)
            else -> active.checkServerTrusted(chain, authType)
        }
    }

    @Suppress("unused")
    fun checkServerTrusted(
        chain: Array<X509Certificate>,
        authType: String,
        host: String,
    ): List<X509Certificate> {
        checkServerTrusted(chain, authType)
        return chain.toList()
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> =
        (overrideProvider() ?: systemTrustManager).acceptedIssuers
}
