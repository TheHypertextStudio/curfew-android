# Development

## Quickstart

Build and test a fresh clone with public tools only.

Install these first:

- JDK 21 (CI uses Temurin 21; the Kotlin code targets JVM 17). `./gradlew` downloads Gradle 9.8.2 itself.
- The Android SDK with platform `android-37.0` and build tools `37.0.0`, for example `sdkmanager "platforms;android-37.0" "build-tools;37.0.0"`. Point `ANDROID_HOME` at it or set `sdk.dir` in `local.properties`.
- Git.

The shared wire types come from the `curfew-protocols` contract, at the version `curfewProtocols` names in `gradle/libs.versions.toml`. Its published artifact sits on a GitHub Packages registry that needs a token, so build against the source instead. Clone it next to this repository and point `CURFEW_PROTOCOLS_CHECKOUT` at it:

```sh
git clone https://github.com/TheHypertextStudio/curfew-protocols.git ../curfew-protocols
export CURFEW_PROTOCOLS_CHECKOUT="$PWD/../curfew-protocols"
```

Then run, from the repository root:

```sh
./gradlew testPlainDebugUnitTest testGmsDebugUnitTest
./gradlew checkSourceFileLimits lintPlainDebug lintGmsDebug
./gradlew assemblePlainDebug assembleGmsDebug
```

The `plain` and `gms` distributions differ only in optional Google Play Services support; build and test both. The release tasks, runtime isolation check and license check listed under [Editions and release builds](#editions-and-release-builds) are not needed for a contribution. Release builds stay unsigned without the protected signing variables.

No device or emulator is needed for these commands. The [testing guide](TESTING.md) describes the instrumented and screenshot suites that do need one.

`checkSourceFileLimits` fails when any Kotlin file under `app/src` has more than 500 lines. Split such a file by responsibility and give each screen its own composed UI state instead of widening one state class.

## Editions and release builds

Both editions use the application ID `studio.hypertext.curfew`, the same version and the same signing key.

- `plain` is an APK people install directly. It contains no Firebase, Google Play Services or other Google runtime dependency.
- `gms` is the Google Play edition. It adds optional push messages, which only make sync faster. Alarms never depend on them.

Both editions use exact alarms that Android shows to the owner, and both sign in through the system browser, so `plain` can use an account without Play Services.

To build against the published `curfew-protocols` artifact instead of its source, set `GITHUB_ACTOR` and a `GITHUB_TOKEN` with `read:packages`, or the Gradle properties `gpr.user` and `gpr.key`. A build against the source doesn't prove that the published artifact works.

```sh
./gradlew assemblePlainRelease assembleGmsRelease bundleGmsRelease
./gradlew verifyPlainRuntimeIsolation generateCurfewSbom writeReleaseChecksums writeBuildProvenance
./gradlew :app:checkLicense --no-parallel --no-configuration-cache
```

Release builds are signed only when these environment variables are set:

- `CURFEW_ANDROID_KEYSTORE`
- `CURFEW_ANDROID_STORE_PASSWORD`
- `CURFEW_ANDROID_KEY_ALIAS`
- `CURFEW_ANDROID_KEY_PASSWORD`

[Play publishing](PLAY_PUBLISHING.md) describes how the `gms` edition reaches Google Play.

## Shared checks

`./run setup` installs the pinned Studio toolchain and Git hooks. `./run check` runs ktlint and `./gradlew check`, which covers Android lint, unit tests, the source file limit, the `plain` dependency check and the license check. `./run connected` runs the instrumented tests on a connected emulator. CI runs the same commands.

## Screenshots

The [screenshot catalog](SCREENSHOT_CATALOG.md) renders every screen in every state. [Release screenshots](RELEASE_COLLATERAL.md) covers the images that ship with a release.
