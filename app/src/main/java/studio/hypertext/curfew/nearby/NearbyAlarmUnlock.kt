package studio.hypertext.curfew.nearby

import android.content.Context
import android.util.Log
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import studio.hypertext.curfew.account.NativeDeviceProofAuthenticator
import studio.hypertext.curfew.di.suspendRunCatching
import studio.hypertext.curfew.platform.AlarmRuntimeRepository
import studio.hypertext.curfew.platform.SunriseScheduler
import studio.hypertext.curfew.security.AccountKeyMaterialStore
import studio.hypertext.curfew.sync.AndroidSyncPolicy
import studio.hypertext.curfew.sync.CheckpointSyncHttpTransport
import studio.hypertext.curfew.sync.CurfewHttpClient

/**
 * Connects this phone's alarm to the account's other devices on the same Wi-Fi, so one morning
 * unlock opens all of them without the internet. It does nothing when signed out or when automatic
 * sync is off.
 */
internal class NearbyAlarmUnlock(
    context: Context,
) {
    private val context = context.applicationContext
    private val runtime = AlarmRuntimeRepository(this.context)

    /**
     * Sends [record], or empty packets when it is null, and stops the alarm of [campaignId] when
     * another device was unlocked. Runs until it is cancelled.
     */
    suspend fun run(
        campaignId: String?,
        record: String? = null,
    ) {
        if (!AndroidSyncPolicy(context).isAutoSyncAllowed()) return
        val key = AccountKeyMaterialStore(context).accountRootKey() ?: return
        val reader = releaseReader()
        try {
            AndroidNearbyNetworks(context).use { networks ->
                NearbyUnlockLink(NearbyUnlockSocket(networks::current), key).run(record) { heard ->
                    if (campaignId != null) {
                        suspendRunCatching { stopAlarm(campaignId, heard, reader) }
                            .onFailure { Log.w(LOG_TAG, "Could not use a nearby unlock") }
                    }
                }
            }
        } finally {
            key.fill(0)
        }
    }

    private suspend fun stopAlarm(
        campaignId: String,
        record: String,
        reader: NearbyWakeReleaseReader,
    ) {
        val local = runtime.load(campaignId) ?: return
        val released = reader.release(record, local) ?: return
        // Saving ends the playback service, which cancels this job before the next alarm is set.
        withContext(NonCancellable) {
            runtime.save(released)
            SunriseScheduler(context).completeOccurrence(campaignId)
        }
    }

    private fun releaseReader() =
        NearbyWakeReleaseReader(
            account =
                CheckpointSyncHttpTransport(
                    context,
                    CurfewHttpClient.shared,
                    NativeDeviceProofAuthenticator(context),
                ),
            savedDevices = SavedAccountDevices(context)::load,
            rootKey = { AccountKeyMaterialStore(context).accountRootKey() },
        )

    private companion object {
        const val LOG_TAG = "NearbyUnlock"
    }
}
