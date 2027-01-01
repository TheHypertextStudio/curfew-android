package studio.hypertext.curfew.nearby

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import java.io.Closeable
import java.net.NetworkInterface
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap

/**
 * Follows the phone's Wi-Fi and Ethernet networks, including ones without internet, and lets
 * multicast packets through while it is open. VPNs and mobile data are left out.
 */
internal class AndroidNearbyNetworks(
    context: Context,
) : Closeable {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val multicastLock =
        context.applicationContext
            .getSystemService(WifiManager::class.java)
            .createMulticastLock("curfew-nearby-unlock")
            .apply { setReferenceCounted(false) }
    private val links = ConcurrentHashMap<Network, LinkProperties>()
    private val callback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(
                network: Network,
                linkProperties: LinkProperties,
            ) {
                links[network] = linkProperties
            }

            override fun onLost(network: Network) {
                links.remove(network)
            }
        }

    init {
        multicastLock.acquire()
        connectivity.registerNetworkCallback(
            NetworkRequest
                .Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build(),
            callback,
        )
    }

    fun current(): List<NearbyNetwork> =
        links.mapNotNull { (network, link) ->
            val address = link.linkAddresses.joinToString()
            interfaceNamed(link.interfaceName)?.let { NearbyNetwork("$network $address", it, network::bindSocket) }
        }

    override fun close() {
        connectivity.unregisterNetworkCallback(callback)
        if (multicastLock.isHeld) multicastLock.release()
    }

    private fun interfaceNamed(name: String?): NetworkInterface? =
        try {
            name?.let(NetworkInterface::getByName)
        } catch (_: SocketException) {
            null
        }
}
