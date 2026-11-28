<p align="center"><img src="docs/icon.png" width="96" alt="Gymcel icon"></p>

# Gymcel

**A free gym app with public source code.** No ads, no subscription, no account.

Gymcel is for people who want to enjoy the gym and just need something simple to
log their workouts with, every day. It does that one job and stays out of the way.

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home screen: one tap starts your workout">
  <img src="docs/screenshots/active.png" width="23%" alt="Logging sets with the rest timer running">
  <img src="docs/screenshots/detail.png" width="23%" alt="A finished workout in history">
  <img src="docs/screenshots/progress.png" width="23%" alt="Progress of one exercise over time">
</p>

## Get it

- **Google Play:** coming soon.
- **Right now:** download the APK from the [latest release](https://github.com/NAM-likestocode/Gymcel/releases/latest)
  and open it on your phone. Android will ask you to allow installing from your browser or
  file manager the first time.

## What it does

- **Start in one tap.** Open the app, tap "Workout?", lift. Star several routines and it
  shows which one you did last, with the next one on top.
- **Log a set in one tap.** Your numbers from last time are already filled in. Tap the
  tick if you matched them, or type the new ones.
- **Rest timer.** Starts by itself after each set and tells you when it's time, even with
  the phone locked.
- **See your progress.** Every exercise has a chart of your best set per workout, and
  each workout shows what went up or down since last time.
- **Your routines, your exercises.** Build routines from 140+ exercises or add your own.
  Left and right sides can be logged separately.
- **Share a routine** with a friend by message or QR code.
- **Cardio too**, with estimated calories.
- **Your data stays on your phone.** Nothing is uploaded and there is no account. You can
  export everything to a file and import it on another phone.

## What it doesn't do

No ads. No paywall or "premium". No sign-up. No tracking. No social feed.

## Feedback

Gymcel gets better from the people who use it. If something is confusing, broken or
missing, please tell us:

**[Open an issue on GitHub](https://github.com/NAM-likestocode/Gymcel/issues)**

Bug reports, ideas and "this took me too many taps" are all welcome. For a bug, it helps
to say what you did, what you expected and what happened instead.

## License

Gymcel is free to use, copy, change and share, **as long as it's not for making money**
and **you say where it came from**. Keep the licence and the copyright line with any
copy or modified version you pass on, so nobody presents it as their own.

The full terms are in [LICENSE.md](LICENSE.md)
([PolyForm Noncommercial 1.0.0](https://polyformproject.org/licenses/noncommercial/1.0.0)).
Want to use it commercially? Open an issue and ask.

The bundled Inter font (SIL Open Font License) and Phosphor icons (MIT) belong to their
authors and stay under their own licences.

## For developers

Gymcel is a native Android app written in Kotlin with Jetpack Compose.

### Build & run

```sh
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease          # minified, signed with the key keystore.properties points at (debug key if missing)
./gradlew testDebugUnitTest        # logic, persistence and stress tests
```

Needs the Android SDK (`local.properties` → `sdk.dir`) with platform 37 and JDK 21+.

### Layout

- `domain/` – pure Kotlin: data model, exercise catalog, calorie math, and every state transition (`Logic`).
  No Android imports, so it runs (and is fuzzed) on the JVM.
- `data/` – `DurableFile` (atomic, fsync'd writes with crash recovery) and `Store` (single source of truth).
- `ui/` – the Compose screens.
- `RestAlarm.kt` – exact alarm + notification when a rest timer ends in the background.

### Durability

- State is split into `library.json` (routines, settings), `history.json` and `session.json`
  (active workout, rest timer, draft, current screen) under `files/gymcel/`.
- Every change is written in the background immediately (conflated), and flushed synchronously on
  `onPause`/`onStop`. Writes go to `*.tmp` + fsync, then atomic renames; loading falls back
  `main → tmp → prev`, and a corrupt file is kept as `*.corrupt-<time>`.
- Timers are wall-clock timestamps, so the workout clock and rest timer keep running across
  process death and reboots. The rest alarm is re-derived from saved state on every start.
- Loaded data is sanitised (dangling ids, impossible screens) before use.

### Tests

- `CatalogTest` – formatting and calorie numbers checked against known values.
- `LogicTest` – workout flows (logging, ghost values, rest, summary save-back, reopen, history actions…).
- `PersistenceTest` – torn writes, crash between renames, corrupt files, unknown future fields, process death.
- `StressTest` – 150 × 1,500 random actions (stale ids, junk input, double taps) checking invariants and
  JSON round-trips; 20 × 800 actions with random graceful/hard restarts; a 3,000-workout history.
