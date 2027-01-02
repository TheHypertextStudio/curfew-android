# Android bedtime and protected work time

Status: opt-in implementation. Bedtime sessions interrupt a chosen block list.
Protected work blocks run in allow-list mode and start on their own from a
weekly schedule, one Android calendar, or the running Docket task. Until the
physical-device testing matrix is complete, the launch claim remains
"Sunrise alarm companion; Android app interruption experimental/opt-in."

## Work blocks

A protected work block intercepts every foreground app that is neither on the
block's allow list nor in the safety set. Curfew requests Home and then opens
its block screen. The screen sets the block's name, its Docket task and a
time-left arc over the Sunrise sky. Below the sky, one line names the blocked
app and says when it can open again. The allowed apps appear as launcher icons,
two rows at most. "Back to work" opens the allowed app used most recently, read
from Usage access, and falls back to Home. A small "End this block" link is the
way out. Bedtime keeps the block-list behavior described below, and an active
bedtime block takes precedence over work claims.

## Ending a work block early

"End this block" does not end the block at once. It asks "Why do you need to
stop?", and "End in 10 minutes" stays off until the answer contains a letter or
a digit. Curfew keeps blocking for the next ten minutes while the block screen
counts down, and "Keep the block" cancels the exit. When the wait runs out the
block ends, its occurrences are suppressed so the schedule, calendar or Docket
cannot restart it, and the exit is logged with its reason. The reason field
stops at 500 characters. Checkpoint history shows each exit on the day it ended,
among that day's checkpoints, as the block's name, the end time, "Ended
early" and the typed reason. Search matches the reason or the block name, and
filtering to one checkpoint hides them. [Checkpoints](CHECKPOINTS.md#early-unlocks)
explains how the exit reaches the owner's other devices.

The request is stored in `EnforcementPreferences` under
`work_block_exit_request` and is tied to one session id, so it survives the app
being killed, a force-stop and a reboot. Whichever runs next, the service tick
(`WorkBlockCoordinator.tick`) or the open block screen, ends the block through
`completeExitIfReady`. The wait checks both the wall clock and elapsed time:
moving the clock forward cannot skip it, and moving it back restarts it. After a
reboot elapsed time restarts, so the wall clock alone decides.

During a work block the notification's button reads "End early" and opens the
same question, and so does the stop button inside Curfew.

Ending bedtime early asks "What can’t wait?", as Curfew for Mac does before it
opens a locked Mac. It takes at least 50 characters (`BedtimeStopPolicy`) and a
three-second hold, then bedtime ends at once. The Mac also waits five minutes;
Android does not. `EnforcementPreferences.endBedtime` saves the reason in the
same log as work block exits, in the write that ends the session. The
notification's "End early" button opens this question in Curfew. A session that
Curfew cannot enforce (access turned off) blocks nothing, so it still ends at
once from the app and records no reason.

## The 24-hour wait

Loosening the schedule waits 24 hours (`SavedSunriseAlarm.changedTo`). The
nights that still block are kept apart from the alarm, in `PendingWeek.lock`,
so an earlier alarm, the alarm switch and a removed check-in cannot end them.
Apps dropped from the bedtime list are held the same way (`HeldApps`). A bedtime
that another session kept from starting is tried again when that session ends.

The wait follows elapsed time, and each date or time change is corrected for
before a restart (`WaitEnd`), so changing the clock does not shorten it. It does
not cover:

- Clearing the app's data or reinstalling it, which erases the schedule.
- Force-stopping Curfew or taking away its accessibility or usage access.
- Changing the phone's date, time or time zone before a night starts. Nights
  start by the phone's clock, which is what makes them right while travelling.
- Restarting the phone, which ends a running bedtime.
- Ending a bedtime early with a written reason, which is the intended way out.

A bedtime that is running ends by elapsed time, so changing the date or time
neither ends nor lengthens it (`EnforcementSession.isExpired`). Crossing a time
zone keeps its length too, and the next night follows the new zone.

Nothing in the wait can hold someone in. Ending a bedtime early works the same
during a wait, the night then stays ended, and calls, emergency apps and the
rest of the safety list stay open even when they are on the bedtime list. Two
nights that do not overlap are never joined, so the hours between them stay free.

Covering an app does not stop its picture-in-picture window. YouTube shrinks
into picture-in-picture when the block screen covers it, and only an
accessibility service can close that window. The block screen therefore holds
media audio focus while it is shown, and players pause when they lose focus.
The small window can stay on screen, but the video stops. Tapping the window
opens YouTube full screen, and Curfew blocks it again.

The safety set always passes. It holds the default dialer and SMS app, every
app that answers dial, SMS, contacts, maps and navigation intents, the HOME
activities, system UI, Settings, enabled input methods, the permission
controller, Curfew itself, and the authenticator and banking apps the owner
adds under "Authenticator and banking". An active call (audio mode in call,
in communication, ringing or call screening) suspends interception entirely.
`SafetyContextResolver` reads these through `<queries>`-scoped intent
resolution, TelecomManager and Telephony. RoleManager only reports holders of
other packages' roles to privileged callers, so Curfew reads the dialer, SMS
and HOME roles through those public holder APIs instead. Curfew never requests
QUERY_ALL_PACKAGES; the app picker lists launchable apps through a
`MAIN`/`LAUNCHER` query.

Bedtime and every work-block list share one full-screen picker. The picker
hides apps that the safety set always leaves open, and it orders the rest by
weekly foreground time when Usage access is granted. A Social, Video or Games
chip stores a `category:` token in the same package set as single apps. The
enforcement host reads `ApplicationInfo.category` for each foreground package,
so a chosen category also covers apps installed after it was chosen. Android
assigns categories from the developer's manifest, so an app that declares no
category is matched only when it is chosen by name.

Three sources produce claims, and `WorkBlockReconciler` merges them into one
session on each tick of the enforcement host's loop:

1. The weekly schedule edited in the app. Each window covers chosen days and a
   start and end time, and may name a profile.
2. Events on one Android calendar the owner chooses (READ_CALENDAR). Every
   non-all-day event is a block. An event whose title matches a saved profile
   name, ignoring case, uses that profile; any other event uses the default
   profile.
3. The active Docket task. Curfew connects with OAuth (PKCE, `work:read` and
   `offline_access`, dynamic client registration), reads
   `docket://hub/active-work` over MCP every 30 seconds when idle and every 5
   seconds during a block, and treats a running, unfinished task as an
   open-ended claim. A failed poll reuses the last answer for ten minutes.

Overlapping claims merge their allow lists. A fixed claim holds the block until
its recorded end, so a calendar edit or a deleted event never shortens a
running block; a later end extends it. A Docket claim lasts only while Docket
reports the task running, so completing the task ends the block unless another
source still holds it. Open-ended blocks are capped at 12 hours. Ending a block
early suppresses every occurrence that held it, so its source cannot restart it
on the next tick.

A reboot resumes a work block that is still inside its wall-clock window, with
its elapsed-time anchor moved into the new boot. A clock rollback or a passed
window expires it. Bedtime still disarms after a reboot.

### The work-block judge

During a protected work block, `WorkBlockGate` sends every foreground app to
`WorkBlockJudge` instead of the plain allow-list check. The judge mirrors the
Mac's judge in TheHypertextStudio/curfew, and its verdicts use the
`WorkBlockVerdict` shape from `schemas/work-block-provider.json` in
curfew-protocols. It answers in this order, and the first answer wins:

1. The list. The safety set described above passes as `safety_set`. The
   block's required apps and its profile allow list, category tokens
   included, pass as `required`. Apps the owner allowed until the block ends
   pass as `owner`. Android has no control for that allowance yet, so the
   set is empty for now.
2. The cache. A model verdict holds for the rest of the block for the same
   package and comes back as `cache`. The cache key covers the session and
   every claim holding it, so a calendar event or Docket task that joins the
   block clears it. Failed answers are never cached.
3. Gemini Nano through the ML Kit GenAI Prompt API, in the Play build only.
   AICore is missing or refuses the feature on many phones. A Pixel on the
   Android 17 beta answered with error 606 (`FEATURE_NOT_FOUND`), and the
   same Pixel on Android 17 release reports the feature as `UNAVAILABLE`. That error,
   and the other errors a retry cannot fix, turn Nano off until the process
   restarts. A readiness answer is trusted for one minute.
   ML Kit's GenAI libraries ship only under the ML Kit Terms of Service, so
   `config/allowed-licenses.json` allows that license. On 2026-12-19 Willie
   chose to keep it so the Play build can use Gemini Nano. The plain build
   carries no ML Kit code.
4. The floor model, Qwen2.5 1.5B Instruct (Q4_K_M, Apache 2.0) running on
   llama.cpp inside Curfew. Both builds carry it. Curfew downloads the 1 GB
   file over Wi-Fi only and checks its size and SHA-256 before it uses it.
   Instead of reading free text, Curfew compares how likely the model's answer
   starts with `allow` against `block`, and it opens the app only when that
   probability is at least 0.9. The model loads outside the judge's
   readiness timeout, and apps decided before it has loaded use the list.
5. The list alone. A block that says nothing about the work never reaches a
   model, because a model asked whether an app fits "Focus" opens almost
   anything. That is a block whose every claim is a placeholder: a manual
   "Focus" without details, a weekly window with only the default name "Work
   block", or an untitled calendar event or one titled only "Focus time" (any
   case) with no notes. A block with no claims and no name counts too. Any name
   or notes the owner wrote, and every Docket task, keep a block's context. The
   list also decides when no model is ready. Every app that is not on it is
   blocked with "This isn't on the block's list." Without a ready model, the judge's `checksWithModel`
   turns false so a later screen can say that this phone checks against the
   list only. A phone works this way until the floor model has downloaded, and
   for good on a phone whose ABI Curfew ships no llama.cpp build for (only
   arm64 phones get one).

A model gets a short prompt: the block's titles, its details cut to about 600
characters, and the app's name, package and Android category. Calendar event
notes are the details. A Docket task has only a title on Android. The model
answers with one word. Any other answer counts as an error.

The model has 2 seconds. A model that errors or runs out of time blocks the
app with `fail_closed`, because a commitment device that opens on failure is
no commitment. The call runs outside the launch, so a model that ignores
cancellation still cannot hold the launch past 2 seconds. Launches of one app
that arrive together share one model call. List answers arrive before the
foreground event returns. A model answer for an app the owner already left
covers nothing. The judge's reason reaches the block screen state, and the
screen does not show it yet.

Curfew asks every model to download as soon as a weekly schedule or a
calendar is set up, and again when a block starts.

#### Measured on a Pixel

`GeminiNanoJudgeLatencyTest` times the real judge, with every model the
build has, on 30 app and task pairs. It runs only when asked:

```bash
adb shell am instrument -w -e measureJudge true \
  -e class studio.hypertext.curfew.enforcement.judge.GeminiNanoJudgeLatencyTest \
  studio.hypertext.curfew.acceptance.test/androidx.test.runner.AndroidJUnitRunner
```

On 2026-12-18 I ran it on Willie's Pixel (Android 17 release, AICore
`26.11.12.4`). AICore answered `checkStatus` with `UNAVAILABLE` (0), so
Gemini Nano gave no verdicts on this phone, even from the foreground test
process. Whether Nano answers from Curfew's background services cannot be
tested on this phone.

With no model, the list answered every pair in 1 ms at the median and 3 ms at
the 90th percentile.

SmolLM2 360M, the model Lovelace uses, answered in 0.97 s at the median and
1.1 s at the 90th percentile, but its answers were close to chance. It let
Instagram, TikTok and Reddit through during focused tasks and blocked Google
Docs for a writing task. I then scored four models on this Mac with the same
prompt and llama.cpp release, on 30 labeled pairs and 30 held-out pairs
(34 distractions and 26 apps the task needs). The table counts distractions
let through and needed apps opened at the best threshold that let none or
almost none through:

| Model        | Threshold | Distractions let through | Needed apps opened |
| ------------ | --------- | ------------------------ | ------------------ |
| SmolLM2 360M | 0.7       | 1 of 34                  | 0 of 26            |
| Qwen2.5 0.5B | 0.8       | 1 of 34                  | 2 of 26            |
| SmolLM2 1.7B | 0.8       | 1 of 34                  | 0 of 26            |
| Qwen2.5 1.5B | 0.9       | 0 of 34                  | 16 of 26           |

Qwen2.5 1.5B on the Pixel answered in 1.2 s at the median. Over the first 23
pairs it let no distraction through and opened Google Docs, AnkiDroid,
Calculator and Gmail where the task needed them. The last 7 pairs, run back to
back, went over the 2-second budget and were blocked as `fail_closed`: a
llama.cpp call the judge gave up on keeps running, so the next call waits
behind it, and sustained load slows the CPU. Real launches arrive far apart
and each app is judged once per block, but a burst of new apps during a block
can still be blocked this way.

On 2026-12-19 Willie chose to download Qwen2.5 1.5B, over Wi-Fi only, to every
phone without Gemini Nano, after seeing that it let no distraction through and
blocked 10 of 26 apps the task needed.

### Distribution and Play policy risk

Decision D9: this build is Willie's own sideloaded debug build, installed over
ADB. Allow-list interception through an AccessibilityService that is not an
accessibility tool is the riskiest use under Play's Accessibility API policy,
and Curfew does not declare `isAccessibilityTool`. Before any Play release,
the feature needs a policy review, the prominent disclosure and consent flow,
the declaration form, and a review video. Android Advanced Protection blocks
non-tool accessibility services outright, so on those phones Curfew falls back
to slower mode, described below. Slower mode adds Usage access, display over
apps and a `specialUse` foreground service, and each of those needs its own
Play declaration.

### Advanced Protection and slower mode

Android 17 Advanced Protection refuses every accessibility service that is not
an accessibility tool, and revokes one that was already on. It does not
restrict Usage access (`PACKAGE_USAGE_STATS`) or display over apps
(`SYSTEM_ALERT_WINDOW`), so Curfew has a second enforcement backend for those
phones, called slower mode.

`EnforcementBackend.select` picks the backend. The accessibility service wins
whenever Android lets it run. Otherwise, when the owner has granted both Usage
access and display over apps, `UsageAccessEnforcementService` runs. It is a
`specialUse` foreground service with a minimum-importance notification, and it
hosts the same `EnforcementHost` the accessibility service hosts: the session
and allow-list state, `EnforcementEngine`, the safety policy, and the
work-block reconciliation loop. Only the source of foreground events differs.
During an active session the service polls `UsageStatsManager.queryEvents` for
`ACTIVITY_RESUMED` every 500 ms (`ForegroundAppTracker`) and stops polling
between sessions. An intercepted app is covered by the block screen rather than
sent Home, because only an accessibility service can press Home. Android lets a
background service open that screen because display over apps is granted.

The service starts when Curfew comes to the front, at `LOCKED_BOOT_COMPLETED`,
after `BOOT_COMPLETED`, and after an update (`EnforcementBootReceiver`), so a
block that is still inside its window resumes after a reboot.

#### Reboot gap and direct boot

`BOOT_COMPLETED` reaches Curfew about 70 s after the owner unlocks a Pixel 8 Pro,
because Android delivers it to every app in turn. Curfew's service and boot
receiver are therefore `directBootAware`. They start at `LOCKED_BOOT_COMPLETED`,
which arrives seconds after boot and before the unlock. The service then waits
for `ACTION_USER_UNLOCKED` through a runtime receiver (`UserUnlock`) and resumes
the block as soon as the phone unlocks. Session state lives in
credential-encrypted storage, so nothing can enforce before the first unlock.
That first unlock is Android's floor.

Hilt injects `CurfewApplication` the moment that early process starts. Every
field it injects must therefore avoid credential-encrypted storage, and any
other dependency comes in through `dagger.Lazy`.
`CurfewApplicationDirectBootTest` checks this. The application's own startup
work runs through `UserUnlock.runWhenUnlocked`.

Measured on the Pixel 8 Pro with Advanced Protection on, 18 Dec 2026, before
the lazy injection: `LOCKED_BOOT_COMPLETED` started the process 5 s after boot,
and the process crashed opening the keystore secret store. The unlock came 25 s
later, and the block returned through `BOOT_COMPLETED` 70 s after the unlock. It stops itself when the accessibility service
comes on, and the accessibility service stops it on bind, so two hosts never
tick the work-block loop at once. Ending early reaches whichever host runs
through `EnforcementHost.disarmAll`.

Curfew reads `AdvancedProtectionManager.isAdvancedProtectionEnabled()` (API 36
and later, normal permission `QUERY_ADVANCED_PROTECTION_MODE`). It also reads
the `no_non_tool_accessibility_service` user restriction, and it remembers that
the owner opened Accessibility settings from Curfew, so a service that stays
off afterwards is reported as refused even when the reason is unknown. The pure
decision lives in `ProtectionAvailability.resolve`. `READY_SLOWER` means slower
mode is granted and blocks work.

When accessibility is refused and slower mode is not granted, the Bedtime &
focus screen shows a red card that explains slower mode (blocks land within
about a second instead of instantly) with one "Turn on slower mode" button. The
button opens Usage access settings, then display over apps on the next press.
Once both are granted the card turns into a neutral "Curfew is in slower mode"
note. A stored session that cannot enforce is shown as "This session isn't
blocking any apps" with a button to end it, and never as active. Start buttons
stay disabled until some backend can block.

On a test phone the two grants can also be set over ADB:

```bash
adb shell appops set studio.hypertext.curfew GET_USAGE_STATS allow
```

```bash
adb shell appops set studio.hypertext.curfew SYSTEM_ALERT_WINDOW allow
```

The manifest declares both permissions; without the declarations Android
reverts these grants.

## Supported scope

Current Android implements saved Sunrise schedules, place-code or authenticated
HTTPS check-ins, persistent ring/quiet campaigns, readiness, and credential-gated
local owner recovery. Accounts and encrypted coordination have source clients;
changing their destination does not prove a real enrolled cross-device journey.
Bedtime sessions and protected work blocks run through the opt-in
accessibility service described above. The macOS daemon and Chrome
extension cannot control arbitrary apps on this phone.

The smallest useful personal-phone implementation is an explicitly enabled,
local app-opening interruption for a small set of chosen entertainment apps.
Use the same local session mechanism for a bedtime interval or a protected work
interval. State the actual limit: Curfew can interrupt supported launches while
its service is enabled. It cannot make Android unbreakable, secure an enterprise
kiosk, block every web page inside an allowed app, or defeat force-stop,
uninstall, reboot, permission revocation, or manufacturer restrictions.

## API choice and limits

| Approach                        | Actual capability                                                                                                                                                                                                          | Decision                                                                                                                                                |
| ------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------- |
| AccessibilityService            | Receives configured window events and can request the Home global action. It requires explicit system enablement; success and OEM behavior need device tests.                                                              | Smallest candidate for app-opening interruption, after separate in-app disclosure and consent.                                                          |
| VpnService                      | Routes network traffic after system consent, with per-app routing. An app excluded from the VPN uses the system network. It does not prevent launching an app or offline content. Only one VPN is active per user/profile. | Do not add for this first app-opening feature. It would also conflict with an existing VPN and require a packet-forwarding design and Play declaration. |
| DevicePolicyManager / lock task | Package suspension is restricted to device/profile owners or authorized delegates. Lock task is intended for managed dedicated devices.                                                                                    | Do not provision a personal phone or request device admin for this feature.                                                                             |
| UsageStats or overlays alone    | Observation or a window does not confer general authority to suspend another app.                                                                                                                                          | Do not claim either is an OS lock.                                                                                                                      |

Official sources reviewed 2026-10-29:
[AccessibilityService](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService),
[Play Accessibility API policy](https://support.google.com/googleplay/android-developer/answer/10964491),
[Android VPN](https://developer.android.com/develop/connectivity/vpn),
[Play VPN policy](https://support.google.com/googleplay/android-developer/answer/12564964),
[package suspension](<https://developer.android.com/reference/android/app/admin/DevicePolicyManager#setPackagesSuspended(android.content.ComponentName,%20java.lang.String[],%20boolean)>),
and [lock task](https://developer.android.com/work/dpc/dedicated-devices/lock-task-mode).
This is an implementation choice derived from those APIs, not a claim of Play
approval. Recheck policy and target-device restrictions before adding the service.

## Smallest complete implementation contract

1. Keep Sunrise data and alarm services independent. Add local session storage
   with an explicit start/end instant, purpose (bedtime or work), chosen app
   identifiers, protected apps, consent revision, and a cancelled/expired state.
   A session never starts merely because a desktop schedule arrived.
2. Bedtime offers only a narrowly reviewed set of entertainment apps, and
   unknown packages remain available. Protected work blocks are the exception:
   they block every package outside the allow list and the safety set. Never
   request QUERY_ALL_PACKAGES.
3. Keep phone/emergency dialing, messages, contacts, maps/navigation, transport
   and ticket apps, banking/payment apps, authenticators/password managers,
   Settings, system UI, launcher and Curfew available. Never intercept these
   packages, system/credential windows, or in-call/ongoing-navigation contexts.
   Resolve actual device packages/roles and let the owner add protected apps;
   category guesses or a short hardcoded package list are not sufficient proof.
   If classification or active safety context is uncertain, permit access.
4. Present a separate disclosure before opening Android Accessibility settings:
   Curfew receives the foreground app identity to interrupt only the owner's
   chosen apps during active sessions; it does not read screen text, collect
   browsing history, send app activity to a server, or enable itself. Declining
   leaves Sunrise usable. Do not declare isAccessibilityTool=true for a general
   focus app. Play requires its declaration, review video and affirmative consent.
5. Configure only the minimum window-state event information, no window-content
   retrieval, screenshots, gestures, text input or key filtering. Evaluate a
   deterministic local policy on each event. When enabled and eligible, request
   Home and show the current session in Curfew; if the action fails, report
   protection unavailable. No repeated foreground-stealing loop or system UI trap.
6. Provide an always-reachable way to end early in Curfew and the ongoing
   session notification. Bedtime asks for a written reason and a three-second
   hold; a work block asks for a reason and waits ten minutes. Neither needs
   account access, network, PIN, secret or another device. Bedtime's stop has no
   waiting period and persists cancellation before any further interception. Keep Android disable/uninstall controls reachable. A
   failed cancellation write disarms the in-memory actuator and reports the
   persistence failure; never assert success while interception continues.
7. Use elapsed-time bounds for a running session and a conservative wall-clock
   expiry for persistence. Clock rollback, stale restore, missing consent,
   revoked access, app upgrade or unresolved state must not silently prolong or
   re-arm it. Bedtime resumes disarmed after a reboot until a deliberate local
   confirmation; a work block inside its window resumes.
8. Keep all decisions local. No activity-history log, package-event upload,
   remote permission grants, hidden monitoring or remote lock command. Any later
   shared schedule/actuation schema must go through curfew-protocols first,
   then coordinator and clients; no parallel Android wire format.

## Acceptance before calling phone protection usable

Use failing-first policy tests for start/end boundaries, clock rollback,
permission loss, stale restore, emergency-stop races, protected-app precedence,
unknown packages and missing safety context. Add an installed service test that
proves actual event delivery and Home-action success on the owned API34 runtime;
no production phone grant is part of unattended automation.

After the owner explicitly consents to installation and each sensitive access,
verify on the actual phone: blocked chosen app, untouched protected apps, active
call/navigation behavior, locked-screen and split-screen cases, reboot and
force-stop disclosure, revoked service, clock/timezone change, offline use,
ending early from the notification, ending early during an interception and after process
recreation. Verify the phone's existing VPN and Sunrise alarms still work.

Review both decline and revoke flows and the complete phone/tablet/foldable
window and large-text matrix under AGENTS.md. Host tests and emulator success do
not establish real-phone acceptance. Until these results exist, the launch claim
must remain “Sunrise alarm companion; Android app interruption not released.”
