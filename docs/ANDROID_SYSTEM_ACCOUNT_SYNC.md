# Android System Account and Sync Integration

This guide explains how Curfew Android integrates with Android's `AccountManager`, `AbstractAccountAuthenticator`, and `AbstractThreadedSyncAdapter` on Android 13 through 16 (`minSdk = 33`, `targetSdk = 36`). Users see and manage Curfew inside **Settings → Passwords, passkeys & accounts**, toggle **Alarms & check-in** sync natively, trigger manual **Sync now**, and remove the account from system Settings while all secrets stay isolated in Android Keystore.

```
SYSTEM SETTINGS + ACCOUNT MANAGER ──▶ CurfewAuthenticatorService (exported=false, main process)
                                         └─ MainActivity OAuth PKCE + AccountIdentityParser
                                         └─ SystemAccountRemovedReceiver -> LocalAccountWiper
SYSTEM SETTINGS + SYNC MANAGER    ──▶ CurfewWakeSyncService + CurfewWakeStubProvider (exported=false)
                                         └─ CurfewSyncCoordinator ◀── WorkManager / FCM / Socket
```

## Architecture and process boundaries

Curfew runs `CurfewAuthenticatorService`, `CurfewWakeSyncService`, `CurfewWakeStubProvider`, Room (`CurfewDatabase`), DataStore (`CurfewPreferences`), and `AndroidKeystoreSecretStore` inside Curfew's single Android process. Omitting `android:process=":sync"` prevents cross-process Keystore alias races and DataStore corruption while still letting Android's `system_server` bind to both private (`exported="false"`) services.

```mermaid
flowchart LR
    subgraph AndroidSystem["Android System"]
        SysSettings["Settings App"]
        AM["AccountManager"]
        SM["SyncManager and ContentResolver"]
    end

    subgraph CurfewProcess["Curfew App (Single Process)"]
        AuthSvc["CurfewAuthenticatorService"]
        MainAct["MainActivity"]
        RemovedRx["SystemAccountRemovedReceiver"]
        SyncSvc["CurfewWakeSyncService"]
        StubProv["CurfewWakeStubProvider"]
        Coordinator["CurfewSyncCoordinator (Mutex)"]
        FastPaths["WakeSyncWorker, WakeStatusPollWorker, ForegroundWakeSocket, GMS FCM"]
        Secrets["AndroidKeystoreSecretStore and AccountKeyMaterialStore"]
        LocalStore["CurfewDatabase and CurfewPreferences"]
    end

    subgraph Cloud["Curfew Backend"]
        AccountOrigin["account.thecurfew.app"]
        SyncOrigin["sync.thecurfew.app"]
    end

    SysSettings --> AM
    SysSettings --> SM
    SysSettings -->|"account_preferences.xml & KEY_INTENT"| MainAct
    AM -->|"bind (exported=false)"| AuthSvc
    AM -->|"ACTION_ACCOUNT_REMOVED"| RemovedRx
    SM -->|"bind (exported=false)"| SyncSvc
    SM --- StubProv
    MainAct --> AccountOrigin
    MainAct --> AM
    MainAct --> Secrets
    RemovedRx --> Secrets
    RemovedRx --> LocalStore
    SyncSvc --> Coordinator
    FastPaths --> Coordinator
    Coordinator -->|"check AndroidSyncPolicy"| SM
    Coordinator --> Secrets
    Coordinator --> LocalStore
    Coordinator --> SyncOrigin
```

## System account lifecycle

Every native account action flows through one shared registry (`AndroidSystemAccountRegistry`) and one cleanup boundary (`LocalAccountWiper`):

```mermaid
sequenceDiagram
    participant User
    participant Settings as Android Settings
    participant AM as AccountManager / SyncManager
    participant Curfew as Curfew App
    participant Cloud as Curfew Backend

    User->>Settings: Tap Add account -> Curfew
    Settings->>AM: addAccount(curfewAccountType)
    AM->>Curfew: CurfewAccountAuthenticator.addAccount
    Curfew-->>AM: Bundle(KEY_INTENT -> MainActivity, response)
    Settings->>Curfew: Launch MainActivity (SYSTEM_ADD_ACCOUNT)
    Curfew->>Cloud: Custom Tab OAuth PKCE + device enrollment
    Cloud-->>Curfew: Tokens + recovery state
    Curfew->>Curfew: Save secrets in Keystore & parse display identity
    Curfew->>AM: addAccountExplicitly(account, password=null, metadata)
    Curfew->>AM: setIsSyncable + setSyncAutomatically + addPeriodicSync
    Curfew-->>Settings: AccountAuthenticatorResponse.onResult

    User->>Settings: Tap Sync now or toggle Alarms & check-in
    Settings->>AM: requestSync(account, wakeAuthority)
    AM->>Curfew: CurfewWakeSyncAdapter.onPerformSync
    Curfew->>Curfew: CurfewSyncCoordinator.syncWake(manual)
    Curfew->>Cloud: Drain encrypted outbox records
    Curfew-->>AM: Record SyncResult stats

    User->>Settings: Tap Remove account
    AM->>Curfew: getAccountRemovalAllowed -> true
    AM->>Curfew: Broadcast ACTION_ACCOUNT_REMOVED
    Curfew->>Curfew: LocalAccountWiper wipes tokens, keys, outbox, and prefs
```

## Non-secret registry vs Keystore secret storage

- **`AccountManager` stores only display and diagnostic metadata**: `Account.name` holds the display label resolved by `AccountIdentityParser` from `id_token` or `access_token` JWT claims (falling back from `email` to `preferred_username`, `name`, shortened `sub`, or `"Curfew Account"`), `password` is always `null`, and `userData` stores only `account_issuer`, `account_subject`, `device_id`, and `enrollment_state`.
- **Single-account enforcement and visibility**: `CurfewAccountAuthenticator.addAccount` rejects adding a second account on the same device, and `AndroidSystemAccountRegistry` sets legacy package visibility to `VISIBILITY_NOT_VISIBLE` so third-party apps cannot enumerate Curfew accounts without `GET_ACCOUNTS`.
- **Upgrades and silent removals**: `CurfewApplication` runs `SystemAccountReconciler` in the background on cold start to wipe leftover local tokens if the system account was removed while the process was stopped, or migrate previously signed-in installs into `AccountManager`.

## Unified sync coordinator and Android settings UI

- **Honest authority mapping**: Only `.sync.wake` (**Alarms & check-in**) is exposed because wake campaigns and peer root-key distribution are the only encrypted sync transports implemented on Android today. Additional authorities (such as Checkpoints or Schedule & settings) wait until their encrypted sync endpoints ship.
- **Policy gating across transports**: `CurfewWakeSyncAdapter`, `WakeSyncWorker`, `WakeStatusPollWorker`, `AccountPlaceCheckInPublisher`, `PerpetualAlarmService`'s `ForegroundWakeSocket`, and `GmsWakeMessagingService` check `AndroidSyncPolicy.isAutoSyncAllowed()` before running automatic background sync. Manual **Sync now** requests bypass auto-sync switches when an enrolled account is present. Local alarms and local check-ins continue running even when Android auto-sync is off.
- **Build-variant isolation**: `resValue` strings and `manifestPlaceholders` parameterize `curfew_account_type`, `curfew_sync_authority_wake`, and Settings intent actions across `studio.hypertext.curfew` and `.acceptance` builds so debug and acceptance APKs install side by side without `INSTALL_FAILED_CONFLICTING_PROVIDER`.
