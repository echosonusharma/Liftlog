# Liftlog

An offline workout tracker for Android. Plan your week, get reminded, say what you lifted, watch your progress.

> This is a vibe coded app: it was built with an AI coding assistant. It has unit tests, but expect rough edges.

<img src="docs/demo.gif" width="320" alt="Demo: browsing the calendar, logging bench press by voice, finishing the workout and viewing progress">

## What it does

- **Calendar:** see planned, done and missed workouts by week or month.
- **Schedule:** train N days a week, spread evenly or on days you pick, each with its own time. Move or skip a single day.
- **Reminders:** a notification at workout time, with Start, Snooze and Skip.
- **Voice logging:** say "bench press three sets of eight at eighty kilos", check the result, save. Typing works too.
- **Progress:** top weight, estimated 1RM, volume, records, streaks, and planned vs done.
- **Export:** JSON or CSV.

Everything stays on your phone. There is no account and the app has no internet permission. Speech is turned into text by
Android's on-device recognizer, and a rule-based parser turns that text into sets. Android may need to download its speech
model once.

English and kilograms only. Weights spoken in pounds are converted.

## Install

Download the APK from [Releases](https://github.com/echosonusharma/Liftlog/releases) and open it on your phone. Android
will ask you to allow installs from your browser or file manager. Versions below 1.0 are early and marked as pre-release.

## Requirements

- Android 13 or newer. Voice logging also needs a phone with on-device speech recognition.
- To build: JDK 17 and Android SDK 36.1.

## Build

Set `ANDROID_HOME` to your Android SDK and `JAVA_HOME` to JDK 17, then:

```sh
./gradlew :core:test :app:testDebugUnitTest   # tests
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Your own builds are signed with your machine's debug key, so they can't update an app installed from Releases, or the
other way round. Uninstalling deletes your workouts, so export them first. There is no import yet.

## Releasing

Every push and pull request to `main` is tested, linted and built. To publish a version, open **Actions > Release > Run
workflow** on `main` and pick which part of the version to raise. It tests, builds and signs the APK, tags the commit, and
creates a GitHub release listing the commits since the last one. The first release is always 0.1.0.

It needs two repository secrets: `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD`.

## Code

- `core/`: plain Kotlin for the transcript parser, schedule, statistics and exercise catalog.
- `app/`: the Android app, using Jetpack Compose and Room.

See [docs/PLAN.md](docs/PLAN.md) for the product and design rules.

## License

[MIT](LICENSE). The bundled font, Plus Jakarta Sans, is under the
[SIL Open Font License](docs/PlusJakartaSans-OFL.txt).
