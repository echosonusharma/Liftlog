# Liftlog

Offline Android workout tracker: weekly schedule on a calendar, reminders, voice logging, progress.
Android 13+, Kotlin/Compose, English, kg. No accounts, network, cloud, analytics SDKs or DI framework.

## Product rules
- Calendar opens on the current week with today selected; no loading screens or spinners.
- Schedule: N days/week spread evenly, or picked by hand; each weekday has its own time; repeats forever.
  A single day can be moved or skipped. Edits affect today onward only.
- Reminder notification at the set time with Start / Snooze / Skip; survives reboot, works offline.
- Workout: timer, push-to-talk per exercise, transcript -> parser -> editable confirm card -> Save.
  Nothing is saved without confirmation. Missing values are flagged, never guessed. Manual entry always works.
- Progress: top weight, volume, estimated 1RM, records; planned vs done, streak, sessions/week, duration.
- Transcripts are always stored. JSON and CSV export.

## Design (see design-reference.png)
Dark only, near-black background, charcoal 24dp cards with 12dp gaps, one lime accent, coloured icons in
round badges, big figure + small muted unit, light copy. Borrow the look, not its content: no greeting,
avatar, calories, tips. Use ui/Components.kt and MaterialTheme tokens; no raw colours in screens.
Touch targets >= 48dp. Functional motion only, <= 200 ms. Sentence case, plain verbs.

## Layout
- `core/`: pure Kotlin, JVM-tested: parse, schedule, stats, exercise catalog
- `app/`: data (Room), one package per screen, ui (theme, shared components, navigation)
- Build with `scripts/gw` (JDK 17, one build at a time): `scripts/gw :core:test :app:assembleDebug`
