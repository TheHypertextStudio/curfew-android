package studio.hypertext.curfew.di

import android.content.BroadcastReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Runs [block] inside a suspending context and converts non-cancellation [Throwable] failures
 * into a failed [Result] while rethrowing [CancellationException] so structured cancellation
 * propagates normally.
 */
internal suspend inline fun <T> suspendRunCatching(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        Result.failure(failure)
    }

/**
 * Launches [block] asynchronously from a [BroadcastReceiver.onReceive] call using [goAsync],
 * bound to [scope] on [dispatcher] and guarded by [withTimeout] for [timeoutMs] milliseconds so
 * work finishes well inside Android's ~10s broadcast window. Invokes [onFailure] for
 * non-cancellation throwables and always calls [BroadcastReceiver.PendingResult.finish] in
 * `finally`.
 */
internal fun BroadcastReceiver.goAsyncBounded(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    timeoutMs: Long = 8_500L,
    onFailure: (Throwable) -> Unit = {},
    block: suspend CoroutineScope.() -> Unit,
) {
    val pending = goAsync()
    scope.launch(dispatcher) {
        try {
            withTimeout(timeoutMs) {
                block()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            onFailure(failure)
        } finally {
            pending?.finish()
        }
    }
}
