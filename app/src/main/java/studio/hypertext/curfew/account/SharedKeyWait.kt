package studio.hypertext.curfew.account

import kotlinx.coroutines.delay
import studio.hypertext.curfew.di.suspendRunCatching
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Another signed-in device shares the account key a few minutes after a phone joins, so asking once
 * during sign-in is too early.
 */
private val SHARED_KEY_RETRY_INTERVAL = 15.seconds

/** Asks [receive] until it has the key. A failed try, such as one without a connection, is tried again. */
internal suspend fun awaitSharedKey(
    retryEvery: Duration = SHARED_KEY_RETRY_INTERVAL,
    receive: suspend () -> Boolean,
) {
    while (!suspendRunCatching { receive() }.getOrDefault(false)) delay(retryEvery)
}
