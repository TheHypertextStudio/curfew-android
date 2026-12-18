package studio.hypertext.curfew

import androidx.hilt.work.HiltWorkerFactory
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.inject.Inject

/**
 * The enforcement boot receiver starts Curfew's process at LOCKED_BOOT_COMPLETED, before the
 * owner unlocks the phone, and Hilt injects [CurfewApplication] right then. Anything injected
 * eagerly there must not touch credential-encrypted storage, so the application may only take
 * types known to be safe and must take everything else through [Lazy].
 */
class CurfewApplicationDirectBootTest {
    @Test
    fun applicationInjectsOnlyDirectBootSafeTypes() {
        val safe =
            setOf(
                HiltWorkerFactory::class.java,
                CoroutineScope::class.java,
                CoroutineDispatcher::class.java,
                Lazy::class.java,
            )
        val injected =
            CurfewApplication::class.java.declaredFields.filter { it.isAnnotationPresent(Inject::class.java) }
        assertTrue(
            "found no injected fields; the check would pass vacuously",
            injected.any { it.name == "accountReconciler" },
        )
        val unsafe =
            injected
                .filterNot { it.type in safe }
                .map { "${it.name}: ${it.type.simpleName}" }
        assertEquals(emptyList<String>(), unsafe)
    }
}
