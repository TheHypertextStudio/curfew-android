package studio.hypertext.curfew.nearby

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import studio.hypertext.curfew.protocols.AccountDeviceEnrollment
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * The account's device list as the service last sent it, for checking a nearby unlock while the
 * service can't be reached. It holds public keys only.
 *
 * A device removed from the account while this phone is offline stays on the list until the phone
 * reaches the service again, or until the list is too old to use.
 */
internal class SavedAccountDevices(
    private val file: File,
    private val now: () -> Instant = Clock.System::now,
) {
    constructor(context: Context) : this(File(context.applicationContext.noBackupFilesDir, FILE_NAME))

    fun save(devices: List<AccountDeviceEnrollment>) {
        try {
            val pending = File(file.path + ".new")
            pending.writeText(Json.encodeToString(Saved(now().toEpochMilliseconds(), devices)))
            if (!pending.renameTo(file)) pending.delete()
        } catch (_: IOException) {
            // The next read of the device list saves it again.
        }
    }

    /** The saved list, or null when there is none or it is over [MAX_AGE] old. */
    fun load(): List<AccountDeviceEnrollment>? =
        try {
            Json
                .decodeFromString<Saved>(file.readText())
                .takeIf { (now() - Instant.fromEpochMilliseconds(it.savedAtMillis)) <= MAX_AGE }
                ?.devices
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        }

    fun clear() {
        file.delete()
    }

    @Serializable
    private class Saved(
        val savedAtMillis: Long,
        val devices: List<AccountDeviceEnrollment>,
    )

    internal companion object {
        const val FILE_NAME = "account-devices.json"
        val MAX_AGE: Duration = 7.days
    }
}
