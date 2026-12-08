package studio.hypertext.curfew.account.system

/**
 * Non-secret projection of Curfew's registered system [android.accounts.Account] metadata.
 */
data class SystemAccountSnapshot(
    val accountName: String,
    val accountType: String,
    val subject: String?,
    val deviceId: String?,
    val enrolled: Boolean,
)

/**
 * Live Android sync state observed from [android.content.ContentResolver] and persisted sync timestamps.
 */
data class SystemSyncState(
    val accountName: String? = null,
    val masterAutoSyncEnabled: Boolean = true,
    val wakeSyncEnabled: Boolean = true,
    val syncActive: Boolean = false,
    val syncPending: Boolean = false,
    val lastSyncedAtEpochMs: Long? = null,
)
