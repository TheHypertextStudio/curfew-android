package studio.hypertext.curfew.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The phone trusts the last device list it received for a week, and only that one. */
class SavedAccountDevicesTest {
    @get:Rule val folder = TemporaryFolder()

    private val devices = NearbyUnlockSamples.shared.devices
    private var now = Instant.parse("2026-12-26T14:00:00Z")
    private val saved by lazy { SavedAccountDevices(folder.root.resolve("devices.json")) { now } }

    @Test
    fun theLatestListReplacesTheOneBefore() {
        saved.save(devices)
        saved.save(devices.drop(1))

        assertEquals(devices.drop(1), saved.load())
    }

    @Test
    fun aListOlderThanAWeekDoesNotCount() {
        saved.save(devices)
        now = now.plus(7.days)
        assertEquals(devices, saved.load())

        now = now.plus(1.seconds)
        assertNull(saved.load())
    }

    @Test
    fun nothingIsLeftAfterSigningOut() {
        saved.save(devices)
        saved.clear()

        assertNull(saved.load())
        assertEquals(
            0,
            folder.root
                .listFiles()
                .orEmpty()
                .size,
        )
    }

    @Test
    fun aDamagedListDoesNotCount() {
        folder.root.resolve("devices.json").writeText("{\"savedAtMillis\":")

        assertNull(saved.load())
    }
}
