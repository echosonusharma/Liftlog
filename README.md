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

Release builds are signed with your machine's debug key, so a build from another machine can't update the app in place.

## Code

- `core/`: plain Kotlin for the transcript parser, schedule, statistics and exercise catalog.
- `app/`: the Android app, using Jetpack Compose and Room.

See [docs/PLAN.md](docs/PLAN.md) for the product and design rules.

## License

[MIT](LICENSE). The bundled font, Plus Jakarta Sans, is under the
[SIL Open Font License](docs/PlusJakartaSans-OFL.txt).
