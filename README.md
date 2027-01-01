# Curfew for Android

An alarm that keeps ringing until you check in, and a way to block distracting apps at bedtime and while you work.

<p>
  <img src="docs/images/alarm.png" width="280" alt="The alarm ringing at 7:00 AM, waiting for a code in the bathroom">
  <img src="docs/images/work-block.png" width="280" alt="A work block with 47 minutes left and the apps you can still use">
</p>

- **Alarm.** Print a code and leave it away from your bed. The alarm repeats until you scan it. There is no snooze button. If you can't scan the code, you can stop the alarm with a written reason and your screen lock.
- **Bedtime.** Set a bedtime for each night and view your week on a chart, or start bedtime by hand. Curfew closes the apps you chose until your morning alarm ends it. When you end bedtime early, Curfew asks for a written reason and shares it with your other devices.
- **Work blocks.** Only the apps you allow stay open during a block. Blocks can start from a weekly schedule, one of your calendars, or your current task in [Docket](https://clearthedocket.com). Calls, messages and maps always work.
- **Checkpoints.** Curfew asks you a few questions you wrote, at times you choose, and plots ratings on a trend chart.
- **Morning and early-unlock sync.** With an optional account, unlocking one device in the morning opens your other devices and stops ringing alarms—including over the same Wi-Fi with no internet. Early unlocks and their reasons appear in history on all devices.

Curfew is free and open source. It works without an account or Google services. An optional Curfew Account syncs your weekly schedule, alarms, checkpoints and history with your other devices using end-to-end encryption.

## Status

Curfew for Android is in beta. It isn't on Google Play yet, and there is no public download. For now, you can build it from source. It needs Android 13 or later.

### Limits and permissions

- Blocking apps is new and hasn't been tested on every phone. It is off until you turn it on.
- Blocking needs either Curfew's accessibility service, or Usage access and permission to display over other apps.
- The alarm needs permission to schedule exact alarms and show notifications. The camera is used only while you scan a code.
- Curfew can't stop you from turning off the phone, force stopping the app or uninstalling it. After a restart, alarms resume once you unlock the phone.

## Build

You need JDK 21 and the Android SDK. The build also needs the source of [curfew-protocols](https://github.com/TheHypertextStudio/curfew-protocols), the data formats Curfew's apps share.

```sh
git clone https://github.com/TheHypertextStudio/curfew-protocols
git clone https://github.com/TheHypertextStudio/curfew-android
cd curfew-android
export CURFEW_PROTOCOLS_CHECKOUT="$PWD/../curfew-protocols"
./gradlew assemblePlainDebug
```

[Development](docs/DEVELOPMENT.md) covers SDK versions, tests and the two editions of the app.

## Code

The app is written in Kotlin with Jetpack Compose.

| Folder      | Contents                                 |
| ----------- | ---------------------------------------- |
| `app`       | The app                                  |
| `llm`       | Runs a small language model on the phone |
| `benchmark` | Speed tests                              |
| `docs`      | Guides and design notes                  |

## Documentation

- [Development](docs/DEVELOPMENT.md)
- [Architecture](docs/ANDROID_ARCHITECTURE.md)
- [How blocking works](docs/ANDROID_ENFORCEMENT.md)
- [Testing](docs/TESTING.md)
- [Privacy](docs/PRIVACY.md) and [security](docs/SECURITY.md)
- [Curfew for Mac](https://github.com/TheHypertextStudio/curfew)

## Contributing

Bug reports and pull requests are welcome. Start with the [contributing guide](https://github.com/TheHypertextStudio/.github/blob/main/CONTRIBUTING.md).

Report security problems [privately on GitHub](https://github.com/TheHypertextStudio/curfew-android/security/advisories/new).

## License

[MIT](LICENSE)
