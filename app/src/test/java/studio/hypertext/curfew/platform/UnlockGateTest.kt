package studio.hypertext.curfew.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The direct-boot start must not run credential-storage work before the unlock, and never twice. */
class UnlockGateTest {
    private class FakeUser(
        var unlocked: Boolean,
    ) {
        var listener: (() -> Unit)? = null
        var unregistered = 0

        fun gate() =
            UnlockGate({ unlocked }) { onUnlock ->
                listener = onUnlock
                return@UnlockGate { unregistered++ }
            }
    }

    @Test
    fun unlockedPhoneRunsAtOnceWithoutListening() {
        val user = FakeUser(unlocked = true)
        var runs = 0
        user.gate().run { runs++ }
        assertEquals(1, runs)
        assertEquals(null, user.listener)
    }

    @Test
    fun lockedPhoneWaitsForTheUnlock() {
        val user = FakeUser(unlocked = false)
        var runs = 0
        user.gate().run { runs++ }
        assertEquals(0, runs)
        user.unlocked = true
        user.listener!!.invoke()
        assertEquals(1, runs)
        assertEquals(1, user.unregistered)
    }

    @Test
    fun duplicateUnlockBroadcastsRunTheWorkOnce() {
        val user = FakeUser(unlocked = false)
        var runs = 0
        user.gate().run { runs++ }
        user.unlocked = true
        user.listener!!.invoke()
        user.listener!!.invoke()
        assertEquals(1, runs)
        assertEquals(1, user.unregistered)
    }

    @Test
    fun unlockDuringRegistrationIsNotMissed() {
        val user = FakeUser(unlocked = false)
        var runs = 0
        UnlockGate({ user.unlocked }) { onUnlock ->
            user.listener = onUnlock
            user.unlocked = true
            return@UnlockGate { user.unregistered++ }
        }.run { runs++ }
        assertEquals(1, runs)
        assertTrue(user.unregistered == 1)
    }
}
