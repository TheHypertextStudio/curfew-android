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

Room version 3 adds four tables: `checkpoint_definitions`, `checkpoint_questions`, `checkpoint_responses`, and `checkpoint_answers`. Version 2 already shipped with alarm campaign data, so the 2 to 3 step is an `AutoMigration` and the database has no destructive fallback. The tables are normalized so that no JSON library is needed. Definitions and responses carry `updatedAt`, soft-delete tombstones (`deletedAt`), and `syncVersion` columns, plus snapshots of prompt, options, checkpoint name, and scale maximum, so history stays intact after edits or deletions. Answers stay on the device.

## Code layout

No Kotlin file in the repository may exceed 500 lines. `./gradlew :app:checkSourceFileLimits` fails the build otherwise, and CI runs it. Each screen owns a small composed UI state (`CheckpointsOverviewUiState`, `CheckpointEditorUiState`, `CheckpointHistoryUiState`) and a matching actions group, so a composable never takes dozens of parameters and a state class never becomes the place where unrelated concerns pile up.

## Play policy and readiness

The app already declares `USE_FULL_SCREEN_INTENT` for the ringing wake alarm. A checkpoint prompt is not an alarm, and Google restricts the permission on Android 14 and later to alarm and calling apps. The checkpoint code therefore treats full-screen access as optional. When `canUseFullScreenIntent()` is false, the same notification arrives as a high-priority heads-up that opens the same screen. The feature works either way. `PLAY_POLICY.md` states this, and the Checkpoints screen shows an inline readiness card whenever notifications, exact alarms, or full-screen alert access are turned off.

## Out of scope

Encrypted sync of definitions and answers, and any wire format in `curfew-protocols`. Both need the three-repository change process and a separate design.
