package studio.hypertext.curfew.account

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Reads the challenge that every signed request to Curfew Sync starts with. */
class DeviceProofChallengeTest {
    @Test
    fun readsTheNonceFromTheResponseCurfewSyncSends() {
        // Copied from curfew-sync's own answer to POST /sync/device-proof/challenge.
        val body =
            """{"coordinatorNonce":"dYjNOZdxyvsoti_mpNTvtMmZ0_ATfDQYJCPgzYpXNrM",""" +
                """"expiresAt":"2026-12-26T09:46:59.427Z","keyEpoch":1}"""

        assertEquals("dYjNOZdxyvsoti_mpNTvtMmZ0_ATfDQYJCPgzYpXNrM", deviceProofNonce(body))
    }

    @Test
    fun rejectsAResponseWithoutANonce() {
        assertThrows(SerializationException::class.java) {
            deviceProofNonce("""{"keyEpoch":1}""")
        }
    }
}
