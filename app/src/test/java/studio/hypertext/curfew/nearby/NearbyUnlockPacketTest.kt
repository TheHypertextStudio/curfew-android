package studio.hypertext.curfew.nearby

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone reads and writes the packets Curfew for Mac does, and shows nothing to anyone else. */
class NearbyUnlockPacketTest {
    private val samples = NearbyUnlockSamples.shared
    private val rootKey = samples.rootKey

    @Test
    fun everySharedSampleOpensAsItSays() {
        samples.cases.forEach { case ->
            val expected = if (case.opens == "empty") "" else case.record
            assertEquals(case.id, expected, NearbyUnlockPacket.open(case.packetBytes, rootKey))
        }
    }

    @Test
    fun thePhoneSealsTheSameBytesAsTheSamples() {
        listOf("unlock-from-mac", "unlock-from-phone", "empty").map(samples::case).forEach { case ->
            val nonce = case.packetBytes.copyOf(12)
            assertArrayEquals(case.id, case.packetBytes, NearbyUnlockPacket.seal(case.record, rootKey, nonce))
        }
    }

    @Test
    fun aPacketWithAnUnlockLooksLikeOneWithout() {
        val record = checkNotNull(samples.case("unlock-from-mac").record)
        val unlock = checkNotNull(NearbyUnlockPacket.seal(record, rootKey))
        val empty = checkNotNull(NearbyUnlockPacket.seal(null, rootKey))

        assertEquals(unlock.size, empty.size)
        val text = String(unlock, Charsets.ISO_8859_1)
        listOf("curfew", "campaigns", samples.devices.first().deviceId, "2026").forEach {
            assertFalse(it, text.contains(it, ignoreCase = true))
        }
    }

    @Test
    fun theSameUnlockNeverSendsTheSameBytesTwice() {
        val record = samples.case("unlock-from-mac").record

        assertFalse(
            NearbyUnlockPacket.seal(record, rootKey).contentEquals(NearbyUnlockPacket.seal(record, rootKey)),
        )
    }

    @Test
    fun aRecordThatDoesNotFitIsNotSent() {
        val largest = "a".repeat(NearbyUnlockPacket.MAX_RECORD_BYTES)
        val packet = checkNotNull(NearbyUnlockPacket.seal(largest, rootKey))

        assertEquals(NearbyUnlockPacket.SIZE, packet.size)
        assertEquals(largest, NearbyUnlockPacket.open(packet, rootKey))
        assertNull(NearbyUnlockPacket.seal(largest + "a", rootKey))
    }
}
