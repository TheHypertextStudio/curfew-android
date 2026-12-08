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

The component diagram below separates Android platform APIs and components from Curfew's app-defined modules and backend services while showing all system-to-app control, broadcast, binder, storage, and sync edges.

```mermaid
flowchart LR
    subgraph AndroidSystem["Android System APIs and Platform Components"]
        SysSettings["Android Settings App (Passwords & accounts, Account sync, inline preferences)"]
        AM["AccountManager and AccountManagerService"]
        SM["SyncManager and ContentResolver"]
        BroadcastSys["System Broadcast Dispatch (ACTION_ACCOUNT_REMOVED)"]
        CustomTabs["Chrome Custom Tabs (OAuth PKCE browser)"]
        Keystore["Android Keystore (Hardware-backed wrapping and EC keys)"]
        Scheduler["WorkManager and Firebase Cloud Messaging (GMS)"]
    end

    subgraph CurfewApp["Curfew App (Single Process)"]
        subgraph Bridges["System Bridges"]
            AuthSvc["CurfewAuthenticatorService and CurfewAccountAuthenticator"]
            SyncSvc["CurfewWakeSyncService, CurfewWakeSyncAdapter, CurfewWakeStubProvider"]
            RemovedRx["SystemAccountRemovedReceiver"]
        end

        subgraph Domain["Account and Identity Domain"]
            SysRegistry["AndroidSystemAccountRegistry and SystemAccountConfig"]
            Reconciler["SystemAccountReconciler"]
            Wiper["LocalAccountWiper"]
            OAuthFlow["BrowserOAuthEnrollment, OAuthTokenExchange, AccountIdentityParser"]
            Recovery["AndroidAccountRecovery, AccountRecoveryCoordinator, PeerRootKeyDistributor"]
            DevProof["NativeDeviceEnrollmentClient and NativeDeviceProofAuthenticator"]
        end

        subgraph SyncEngine["Sync Engine and Live Observation"]
            SyncPolicy["AndroidSyncPolicy"]
            Coordinator["CurfewSyncCoordinator (Mutex)"]
            StatusRepo["SystemSyncStatusRepository"]
            Transports["Fast Transports (WakeSyncWorker, WakeStatusPollWorker, ForegroundWakeSocket, GmsWakeMessagingService)"]
        end

        subgraph EntryUI["App Entry and UI"]
            AppInit["CurfewApplication"]
            ActivityLaunch["MainActivity, LaunchIntent, LaunchRequest"]
            RespHolder["PendingAuthenticatorResponseHolder"]
            VMs["AccountViewModel and SettingsViewModel"]
            AccountUI["AccountScreen, AccountComponents, SystemSettingsLauncher"]
        end

        subgraph Storage["Local Persistence and Secret Storage"]
            SecretStore["AndroidKeystoreSecretStore and AccountKeyMaterialStore"]
            LocalData["CurfewPreferences (AccountSessionPreferences) and CurfewDatabase (SyncOutboxDao)"]
        end
    end

    subgraph CurfewCloud["Curfew Cloud Services"]
        AccountAPI["account.thecurfew.app (OAuth 2.1, Device Enrollment, Key Distribution)"]
        SyncAPI["sync.thecurfew.app (Encrypted Wake Campaign Sync)"]
    end

    SysSettings -->|"Read accounts, toggle sync, invoke preferences"| AM
    SysSettings -->|"Read/write authority sync settings and manual requestSync"| SM
    SysSettings -->|"Host account_preferences.xml intents"| ActivityLaunch

    AM -->|"Bind non-exported authenticator"| AuthSvc
    AM -->|"Deliver ACTION_ACCOUNT_REMOVED"| BroadcastSys
    BroadcastSys -->|"Invoke exported receiver"| RemovedRx
    SM -->|"Bind non-exported sync adapter and content authority"| SyncSvc
    Scheduler -->|"Execute periodic/push wake jobs"| Transports

    AuthSvc -->|"KEY_INTENT for addAccount"| RespHolder
    AuthSvc -->|"Confirm single account / allow removal"| SysRegistry
    SyncSvc -->|"Trigger manual or periodic wake sync"| Coordinator
    RemovedRx -->|"Confirm absent in AccountManager, then wipe"| SysRegistry
    RemovedRx -->|"Trigger full local credential cleanup"| Wiper

    AppInit -->|"Cold-start session reconciliation"| Reconciler
    Reconciler -->|"Migrate legacy token or wipe removed account"| SysRegistry
    Reconciler -->|"Clear stale local state"| Wiper
    AccountUI -->|"User actions and live status"| VMs
    AccountUI -->|"Open Android Settings sync screen"| SysSettings
    VMs -->|"Launch OAuth / manage recovery / sync now"| OAuthFlow
    VMs -->|"Restore or acknowledge recovery key"| Recovery
    VMs -->|"Toggle wake sync, request manual sync, observe state"| StatusRepo
    VMs -->|"Sign out and remove system account"| SysRegistry
    VMs -->|"Clear local tokens and outbox"| Wiper
    ActivityLaunch -->|"Store AccountAuthenticatorResponse"| RespHolder
    ActivityLaunch -->|"Pass OAuth callback URI"| VMs

    OAuthFlow -->|"Authorize and exchange PKCE code"| CustomTabs
    CustomTabs -->|"Redirect studio.hypertext.curfew callback"| ActivityLaunch
    OAuthFlow -->|"Exchange tokens and resolve claims"| AccountAPI
    OAuthFlow -->|"Register account metadata with null password"| SysRegistry
    OAuthFlow -->|"Initialize device enrollment and keys"| Recovery
    Recovery -->|"Sign requests with device identity"| DevProof
    Recovery -->|"Enroll device and fetch peer root keys"| AccountAPI

    SysRegistry -->|"addAccountExplicitly, setAccountVisibility, rename"| AM
    SysRegistry -->|"Initialize syncable, auto-sync, 1h periodic sync"| SM
    StatusRepo -->|"addOnAccountsUpdatedListener"| AM
    StatusRepo -->|"addStatusChangeListener, getSyncAutomatically, requestSync"| SM
    SyncPolicy -->|"Check master and authority auto-sync"| SM

    Coordinator -->|"Check policy before background sync"| SyncPolicy
    Coordinator -->|"Sign and authorize requests"| DevProof
    Coordinator -->|"Read OAuth tokens and account root key"| SecretStore
    Coordinator -->|"Drain encrypted outbox and record timestamps"| LocalData
    Coordinator -->|"Upload and fetch encrypted wake campaigns"| SyncAPI
    Transports -->|"Delegate background wake sync"| Coordinator

    Wiper -->|"Zero OAuth tokens, root keys, device keys"| SecretStore
    Wiper -->|"Reset session prefs and clear sync_outbox"| LocalData
    OAuthFlow -->|"Encrypt and store tokens"| SecretStore
    OAuthFlow -->|"Persist session flags and display label"| LocalData
    Recovery -->|"Wrap and store root/recovery key material"| SecretStore
    DevProof -->|"Generate and sign with EC keys"| Keystore
    SecretStore -->|"AES-256-GCM master key wrap under noBackupFilesDir"| Keystore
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
