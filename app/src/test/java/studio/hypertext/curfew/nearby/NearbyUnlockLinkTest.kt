package studio.hypertext.curfew.nearby

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.NetworkInterface
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Two devices on one network exchange an unlock, over memory and over real sockets. */
class NearbyUnlockLinkTest {
    private val samples = NearbyUnlockSamples.shared
    private val record = checkNotNull(samples.case("unlock-from-mac").record)
    private val wifi = FakeWifi()

    @Test
    fun aRingingPhoneHearsAnUnlock() =
        withLinks { heard ->
            launch { link().run(null) { heard.send(it) } }
            launch { link().run(record) {} }

            assertEquals(record, heard.receive())
        }

    @Test
    fun aRepeatedUnlockIsNotCheckedEveryTime() =
        withLinks { heard ->
            launch { link().run(null) { heard.send(it) } }
            launch { link().run(record) {} }
            heard.receive()
            wifi.awaitPackets(20)

            assertTrue(heard.tryReceive().isFailure)
        }

    @Test
    fun aRefusedUnlockIsCheckedAgainLater() =
        withLinks { heard ->
            launch { link(retryAfter = 20.milliseconds).run(null) { heard.send(it) } }
            launch { link().run(record) {} }

            assertEquals(List(3) { record }, List(3) { heard.receive() })
        }

    @Test
    fun emptyPacketsAndOtherAccountsAreNeverPassedOn() =
        withLinks { heard ->
            launch { link().run(null) { heard.send(it) } }
            launch { link(rootKey = ByteArray(32) { 9 }).run(record) {} }
            wifi.awaitPackets(20)

            assertTrue(heard.tryReceive().isFailure)
            assertTrue(wifi.sent.all { it.size == NearbyUnlockPacket.SIZE })
        }

    @Test
    fun stoppingClosesTheConnection() =
        withLinks {
            val phone = launch { link().run(null) {} }
            wifi.awaitPackets(1)
            assertEquals(1, wifi.connected)

            phone.cancelAndJoin()
            assertEquals(0, wifi.connected)
        }

    @Test
    fun anUnlockCrossesARealNetwork() {
        val networks = localNetworks()
        assumeTrue("needs a network that can multicast", networks.isNotEmpty())

        runBlocking {
            val heard = CompletableDeferred<String>()
            val phone =
                launch { NearbyUnlockLink(socket(networks), samples.rootKey).run(null) { heard.complete(it) } }
            val mac =
                launch { NearbyUnlockLink(socket(networks), samples.rootKey).run(record) { awaitCancellation() } }

            assertEquals(record, withTimeout(15_000) { heard.await() })
            phone.cancel()
            mac.cancel()
        }
    }

    @Test
    fun sendingStopsAtClockMarksThatHideTheUnlock() {
        val times = listOf("06:31:07", "06:33:40", "06:35:59").map { Instant.parse("2026-12-26T${it}Z") }

        assertEquals(
            listOf("06:40", "06:40", "06:40").map { Instant.parse("2026-12-26T$it:00Z") },
            times.map(NearbyUnlockTimes::firstRunEnds),
        )
        assertEquals(
            List(3) { Instant.parse("2026-12-26T09:00:00Z") },
            times.map(NearbyUnlockTimes::offerEnds),
        )
    }

    private fun withLinks(test: suspend CoroutineScope.(Channel<String>) -> Unit) =
        runBlocking {
            withTimeout(15_000) {
                test(Channel(Channel.UNLIMITED))
                coroutineContext.cancelChildren()
            }
        }

    private suspend fun FakeWifi.awaitPackets(count: Int) {
        while (sent.size < count) delay(1)
    }

    private fun link(
        rootKey: ByteArray = samples.rootKey,
        retryAfter: Duration = 30.seconds,
    ) = NearbyUnlockLink(wifi.carrier(), rootKey, 1.milliseconds..3.milliseconds, retryAfter)

    private fun socket(networks: List<NearbyNetwork>) = NearbyUnlockSocket({ networks }, udpPort = TEST_PORT)

    private fun localNetworks(): List<NearbyNetwork> =
        NetworkInterface
            .getNetworkInterfaces()
            .asSequence()
            .filter { it.isUp && !it.isLoopback && it.supportsMulticast() }
            .filter { network -> network.interfaceAddresses.any { it.broadcast != null } }
            .map { NearbyNetwork(it.name, it) }
            .toList()

    private companion object {
        /** Not the app's port, so a test never reaches a Curfew that is running nearby. */
        const val TEST_PORT = 47_824
    }
}
