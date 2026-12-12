package studio.hypertext.curfew.di

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Verifies [suspendRunCatching] preserves coroutine cancellation semantics while capturing normal
 * runtime and I/O exceptions as failed [Result] values.
 */
class CoroutineSafetyTest {
    /** Confirms a direct or nested [CancellationException] is rethrown instead of wrapped. */
    @Test
    fun `rethrows cancellation exception`() {
        val cancelled =
            runCatching {
                runBlocking {
                    suspendRunCatching<Unit> {
                        delay(1)
                        throw CancellationException("job cancelled")
                    }
                }
            }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
    }

    /** Confirms [IllegalStateException] is captured as a failed [Result]. */
    @Test
    fun `captures illegal state exception`() =
        runBlocking {
            val failure = IllegalStateException("invalid state")
            val result =
                suspendRunCatching<Unit> {
                    delay(1)
                    throw failure
                }
            assertTrue(result.isFailure)
            assertEquals(failure, result.exceptionOrNull())
        }

    /** Confirms [IOException] is captured as a failed [Result]. */
    @Test
    fun `captures io exception`() =
        runBlocking {
            val failure = IOException("disk unavailable")
            val result =
                suspendRunCatching<Unit> {
                    delay(1)
                    throw failure
                }
            assertTrue(result.isFailure)
            assertEquals(failure, result.exceptionOrNull())
        }

    /** Confirms normal return values produce a successful [Result]. */
    @Test
    fun `returns success value`() =
        runBlocking {
            val result =
                suspendRunCatching {
                    delay(1)
                    42
                }
            assertTrue(result.isSuccess)
            assertEquals(42, result.getOrNull())
        }
}
