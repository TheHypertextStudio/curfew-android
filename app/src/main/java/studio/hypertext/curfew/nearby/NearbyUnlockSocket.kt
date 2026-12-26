package studio.hypertext.curfew.nearby

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import kotlin.concurrent.thread

/** Sends and receives nearby unlock packets. The app uses UDP and tests use memory. */
internal interface NearbyUnlockCarrier : Closeable {
    /** Starts listening. [onPacket] runs on a background thread. */
    fun open(onPacket: (ByteArray) -> Unit)

    /** Sends one packet to everything on each connected network. */
    fun send(packet: ByteArray)
}

/** A connected Wi-Fi or Ethernet network. [bind] keeps a socket on it when mobile data or a VPN is the default. */
internal class NearbyNetwork(
    val id: String,
    val networkInterface: NetworkInterface,
    val bind: (DatagramSocket) -> Unit = {},
)

/**
 * UDP multicast, plus broadcast for routers that drop multicast.
 *
 * Nothing is sent to a named device, so devices need no pairing and don't learn each other's
 * addresses. Packets never leave the local network.
 */
internal class NearbyUnlockSocket(
    private val networks: () -> List<NearbyNetwork>,
    private val udpPort: Int = PORT,
) : NearbyUnlockCarrier {
    private val sockets = mutableMapOf<String, MulticastSocket>()
    private var onPacket: ((ByteArray) -> Unit)? = null

    @Synchronized
    override fun open(onPacket: (ByteArray) -> Unit) {
        this.onPacket = onPacket
        refresh(networks())
    }

    @Synchronized
    override fun send(packet: ByteArray) {
        val current = networks()
        refresh(current)
        current.forEach { network ->
            val socket = sockets[network.id] ?: return@forEach
            val broadcasts = network.networkInterface.interfaceAddresses.mapNotNull { it.broadcast }
            (broadcasts + group).forEach { address ->
                try {
                    socket.send(DatagramPacket(packet, packet.size, address, udpPort))
                } catch (_: IOException) {
                    // The network can drop between two packets. The next one tries again.
                }
            }
        }
    }

    @Synchronized
    override fun close() {
        onPacket = null
        sockets.values.forEach(MulticastSocket::close)
        sockets.clear()
    }

    /** Networks come and go while an alarm rings, such as when Wi-Fi reconnects. */
    private fun refresh(current: List<NearbyNetwork>) {
        val receive = onPacket ?: return
        val ids = current.map { it.id }.toSet()
        (sockets.keys - ids).forEach { sockets.remove(it)?.close() }
        current.filterNot { it.id in sockets }.forEach { network ->
            connect(network)?.let { socket ->
                sockets[network.id] = socket
                thread(isDaemon = true, name = "nearby-unlock") { listen(socket, receive) }
            }
        }
    }

    private fun connect(network: NearbyNetwork): MulticastSocket? {
        val socket = MulticastSocket(null)
        return try {
            socket.apply {
                reuseAddress = true
                broadcast = true
                timeToLive = 1
                network.bind(this)
                bind(InetSocketAddress(ANY_IPV4, udpPort))
                networkInterface = network.networkInterface
                joinGroup(InetSocketAddress(group, udpPort), network.networkInterface)
            }
        } catch (_: IOException) {
            socket.close()
            null
        }
    }

    private fun listen(
        socket: MulticastSocket,
        receive: (ByteArray) -> Unit,
    ) {
        val buffer = ByteArray(NearbyUnlockPacket.SIZE + 1)
        while (!socket.isClosed) {
            try {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                if (packet.length == NearbyUnlockPacket.SIZE) receive(buffer.copyOf(packet.length))
            } catch (_: IOException) {
                // Closing the socket ends the wait. A lost network closes it on the next send.
                Thread.sleep(RECEIVE_RETRY_MILLIS)
            }
        }
    }

    internal companion object {
        const val PORT = 47_823
        private const val RECEIVE_RETRY_MILLIS = 100L

        /** From the range kept for private use inside one network. */
        private val group: InetAddress = InetAddress.getByAddress(byteArrayOf(239.toByte(), 255.toByte(), 71, 23))
        private val ANY_IPV4: InetAddress = InetAddress.getByAddress(ByteArray(4))
    }
}
