# Checkpoints

A checkpoint is a scheduled, full-screen prompt that asks the user one to three questions of their own choosing, such as "How is your day going?". The answers go into a local history. The feature exists for reflection, so the interruption is short and the data belongs to the user.

## Behavior

1. **Scheduling.** Each checkpoint has a schedule and a set of weekdays. A fixed schedule fires at one time. A window schedule fires at one random time inside a window of at least 1 minute. An interval schedule fires every N minutes between two times, with N between 30 minutes and 12 hours.
2. **Stable random time.** A window schedule derives its time from the checkpoint id and the calendar date. A reboot, a time-zone change, or a recompute therefore gives the same answer and never moves a prompt that the user has already seen.
3. **Delivery and deferral.** `AlarmManager.setExactAndAllowWhileIdle` fires a receiver (falling back to `setAndAllowWhileIdle` if exact-alarm access is missing), rescheduling past the scheduled timestamp so slightly early delivery never fires twice. A checkpoint does not use `setAlarmClock`, so it never shows as an alarm in the status bar. If a wake alarm is ringing or quiet between attempts, a phone call is active, or Do Not Disturb is active, the receiver defers once by 10 minutes; if still blocked on the retry, it records a `MISSED` entry rather than stacking over a wake alarm.
4. **The prompt.** The screen has no dismiss and no snooze, and Back is disabled until the checkpoint finishes. The user answers each question and presses Next. The skip slot stays empty for 30 seconds and then shows "Skip this one". The prompt never shows a countdown, and nothing moves when Skip appears.
5. **Progress.** A checkpoint with more than one question shows a single compact `1 / 3` pill. A one-question checkpoint shows no progress at all. After the last question the prompt shows a short completion screen with no header or pill, because neither carries information once the checkpoint is done.
6. **Expiry.** A prompt that nobody resolves is recorded as missed 30 minutes after it fired, and late taps past that timeout cannot overwrite the missed outcome. The next firing for the same checkpoint also closes any earlier open prompt as missed.
7. **Where it lives.** Checkpoints is the second primary destination of the app shell, between Daily and Enforcement. The shell supplies the navigation (bar on compact widths, rail on wider ones), the top bar, and Back. History and the editor are pushed destinations of the same back stack, so there is no second navigation bar and no separate app inside the app. Alert readiness comes from the alarm journey's `AlarmReadiness`, and the Checkpoints screen links to the same Readiness destination.
8. **Overview.** The top of the screen is a large stage for the next checkpoint with a dot-matrix of the hours the checkpoints cover. Cards below it summarize each checkpoint with a weekday dot strip.
9. **Editor.** The editor has three single-purpose steps: Name and questions, Schedule, and Alert style. Question details open in a bottom sheet. On expanded widths the form takes the left column and a live preview of the prompt takes the right column, and the actions stay under the form.
10. **History.** History spans years. A month and year navigator with a jump dialog moves through time. A dot-matrix calendar shows activity per day. Search covers every year. Filter chips narrow the list to one checkpoint. Entries are grouped by day in a lazy column, and CSV export has the columns `fired_at,checkpoint,status,question,answer`.

The wording stays neutral. A skip or a miss is recorded as a fact and never as a failure.

## Question types

| Type      | Answer                                 | Limits                    |
| --------- | -------------------------------------- | ------------------------- |
| Rating    | An integer from 1 to the scale maximum | Scale maximum is 3 to 10. |
| Yes or no | A boolean                              |                           |
| Choice    | The index of one option                | 2 to 6 distinct options.  |
| Text      | Trimmed, non-blank text                |                           |

A checkpoint has between one and three questions with distinct UUID ids. A new checkpoint starts with "How is your day going?" on a 1 to 5 scale.

## Architecture

```mermaid
flowchart LR
    Editor[Checkpoint editor] --> Repo[CheckpointRepository]
    Repo --> DB[(Room v3)]
    Repo --> Planner[CheckpointPlanner + Scheduler]
    Planner --> Gateway[AlarmManager exact alarm]
    Gateway --> Receiver[CheckpointReceiver]
    Receiver --> Defer{Wake / Call / DND?}
    Defer -- Defer once 10m --> Gateway
    Defer -- Still blocked --> Repo
    Defer -- Deliver --> Notify[Full-screen notification]
    Notify --> Activity[CheckpointActivity]
    Activity --> Session[CheckpointSession]
    Session --> Repo
    Repo --> History[CheckpointHistory]
    Boot[Boot and time-change receiver] --> Planner
```

`CheckpointScheduler`, `CheckpointPlanner`, `CheckpointDeferralPolicy`, `CheckpointSession`, `CheckpointHistory`, `SessionSavedState`, and `DraftCodec` are pure Kotlin with no Android types. The unit tests cover them with fixed instants. The platform classes are thin wrappers around them.

## Storage

Room version 3 adds four tables: `checkpoint_definitions`, `checkpoint_questions`, `checkpoint_responses`, and `checkpoint_answers`. Version 2 already shipped with alarm campaign data, so the 2 to 3 step is an `AutoMigration` and the database has no destructive fallback. The tables are normalized so that no JSON library is needed. Definitions and responses carry `updatedAt`, soft-delete tombstones (`deletedAt`), and `syncVersion` columns, plus snapshots of prompt, options, checkpoint name, and scale maximum, so history stays intact after edits or deletions. Without a Curfew Account, everything stays on the device.

## Sync

When the device is signed in to a Curfew Account, checkpoints and finished entries sync with the account's other devices. The device encrypts every record before upload with a key that Hypertext Studio does not hold. Open prompts never sync.

`CheckpointSynchronizer` runs inside each `CurfewSyncCoordinator` pass, after the wake outbox. It fetches the `checkpoints` and `checkpoint_entries` records and compares them with Room by record id. The newest `updatedAt` wins. It compares state instead of queueing changes, so an entry saved before sign-in, or lost to a failed upload, is found again on the next pass. A saved, deleted, or answered checkpoint also requests a pass at once.

```mermaid
sequenceDiagram
    participant Room
    participant Sync as CheckpointSynchronizer
    participant Account as Curfew Sync
    Sync->>Account: Get devices and checkpoint records
    Sync->>Sync: Verify each signature, then decrypt
    Sync->>Room: Store records newer than the local copy
    Sync->>Sync: Reschedule alarms if a checkpoint changed
    Room-->>Sync: Rows that are missing or older on the account
    Sync->>Account: Upload each one at the next version
```

Four rules keep the devices in agreement:

1. A record is opened only when the key of an enrolled device verifies its signature. Any other record is ignored and never replaced by an older local copy.
2. A received row keeps the sender's `updatedAt`, so the device does not send it back.
3. The server refuses a writer counter lower than one it has accepted. `RecordWriterOrder` therefore holds checkpoint uploads while a wake record waits in the outbox.
4. Clearing history deletes the entries on this device and records the time. Entries asked before that time are not downloaded again. The wire format has no tombstone for an entry, so the account and the other devices keep their copies.

A sync pass sends the outbox first, because it holds the morning unlock that opens the other devices. Peer keys, checkpoints and early unlock history follow. Checkpoints and early unlocks each send at most ten records in a pass, so a long first copy never uses up the account service's request limit while someone unlocks a device. The rest goes in later passes. A checkpoint record the service calls malformed moves to the end of the line, so it can't fill every pass.

The Mac app asks its questions at the start and end of the day. Android has no matching trigger, so it shows the Mac's answers in History and skips the Mac's `day_start` and `bedtime` checkpoints.

## Early unlocks

History also shows every time the owner ended a work block, an alarm or bedtime early, with the reason they gave. The shared format is `UnlockRecordV1` from `curfew-protocols`, stored encrypted in the account's `unlocks` namespace. A normal morning unlock is not one of these.

Work block exits, bedtime stops and alarm recoveries keep their own local logs, written in the same step that ends the block, bedtime or the alarm. `UnlockRepository` copies those logs into the `unlocks` table each time it reads, which also brings over history from older versions. Each ID comes from the entry itself, so copying again adds nothing. A remote override has no local log, so `AlarmRuntimeRepository.saveOverride` writes its record in the transaction that ends the alarm. Its ID is the override's, and only the first target device writes it.

`UnlockSynchronizer` runs after the checkpoints in each pass. It fetches the namespace, keeps records signed by an enrolled device under its current key epoch, and uploads this phone's records that the account lacks. Nothing is queued. A conflict means the account already has the record, and a service that refuses the namespace does not count as a failed sync, so neither can hold up other records. A reason longer than 500 characters stays on the phone whole and is not uploaded.

Clearing the checkpoint history keeps early unlocks.

## Code layout

No Kotlin file in the repository may exceed 500 lines. `./gradlew :app:checkSourceFileLimits` fails the build otherwise, and CI runs it. Each screen owns a small composed UI state (`CheckpointsOverviewUiState`, `CheckpointEditorUiState`, `CheckpointHistoryUiState`) and a matching actions group, so a composable never takes dozens of parameters and a state class never becomes the place where unrelated concerns pile up.

## Play policy and readiness

The app already declares `USE_FULL_SCREEN_INTENT` for the ringing wake alarm. A checkpoint prompt is not an alarm, and Google restricts the permission on Android 14 and later to alarm and calling apps. The checkpoint code therefore treats full-screen access as optional. When `canUseFullScreenIntent()` is false, the same notification arrives as a high-priority heads-up that opens the same screen. The feature works either way. `PLAY_POLICY.md` states this, and the Checkpoints screen shows an inline readiness card whenever notifications, exact alarms, or full-screen alert access are turned off.
