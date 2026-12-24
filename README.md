# Liftlog

Offline Android workout tracker: weekly schedule, reminders, voice logging, progress. See [docs/PLAN.md](docs/PLAN.md).

```sh
scripts/gw :core:test :app:testDebugUnitTest   # tests
scripts/gw :app:assembleRelease                # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Needs JDK 17 (override the path with `LIFTLOG_JAVA_HOME`) and Android SDK 36.1. Runs on Android 13+.
Release builds are signed with this machine's debug key: a build from another machine can't update the app in place.

Font: Plus Jakarta Sans, SIL Open Font License ([docs/PlusJakartaSans-OFL.txt](docs/PlusJakartaSans-OFL.txt)).
