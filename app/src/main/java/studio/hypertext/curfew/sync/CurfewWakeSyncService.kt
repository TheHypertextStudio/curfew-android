package studio.hypertext.curfew.sync

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Bound service exposing [CurfewWakeSyncAdapter] to Android's system `SyncManager`. Runs inside
 * Curfew's primary process (`exported="false"`, no `android:process`) to preserve single-process
 * Keystore and DataStore guarantees.
 */
class CurfewWakeSyncService : Service() {
    override fun onCreate() {
        super.onCreate()
        synchronized(adapterLock) {
            if (syncAdapter == null) {
                syncAdapter = CurfewWakeSyncAdapter(applicationContext, autoInitialize = true)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = syncAdapter?.syncAdapterBinder

    private companion object {
        val adapterLock = Any()
        var syncAdapter: CurfewWakeSyncAdapter? = null
    }
}
