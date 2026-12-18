package studio.hypertext.curfew.platform

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Defers work until the owner first unlocks the phone, and runs it exactly once. [register]
 * starts listening for the unlock, calls its argument when the unlock arrives, and returns a
 * function that stops listening. Kept free of Android types so the once-only guarantee is unit
 * tested; [UserUnlock] supplies the broadcast receiver.
 */
internal class UnlockGate(
    private val isUnlocked: () -> Boolean,
    private val register: (onUnlock: () -> Unit) -> () -> Unit,
) {
    /** Runs [block] now if unlocked, otherwise once when the unlock arrives. */
    fun run(block: () -> Unit) {
        if (isUnlocked()) return block()
        val ran = AtomicBoolean(false)
        lateinit var unregister: () -> Unit
        var registered = false
        val fire = {
            if (ran.compareAndSet(false, true)) {
                if (registered) unregister()
                block()
            }
        }
        unregister = register(fire)
        registered = true
        // The unlock may land between the check and the registration, and Android sends no
        // second ACTION_USER_UNLOCKED, so check again now that the receiver is in place.
        if (isUnlocked()) fire()
    }
}
