# Gymcel

Native Android (Kotlin + Jetpack Compose) workout tracker.

## Build & run

```sh
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease          # minified, signed with the key keystore.properties points at (debug key if missing)
./gradlew testDebugUnitTest        # logic, persistence and stress tests
```

Needs the Android SDK (`local.properties` → `sdk.dir`) with platform 37 and JDK 21+.

## Layout

- `domain/` – pure Kotlin: data model, exercise catalog, calorie math, and every state transition (`Logic`).
  No Android imports, so it runs (and is fuzzed) on the JVM.
- `data/` – `DurableFile` (atomic, fsync'd writes with crash recovery) and `Store` (single source of truth).
- `ui/` – Compose screens matching the prototype.
- `RestAlarm.kt` – exact alarm + notification when a rest timer ends in the background.

## Durability

- State is split into `library.json` (routines, settings), `history.json` and `session.json`
  (active workout, rest timer, draft, current screen) under `files/gymcel/`.
- Every change is written in the background immediately (conflated), and flushed synchronously on
  `onPause`/`onStop`. Writes go to `*.tmp` + fsync, then atomic renames; loading falls back
  `main → tmp → prev`, and a corrupt file is kept as `*.corrupt-<time>`.
- Timers are wall-clock timestamps, so the workout clock and rest timer keep running across
  process death and reboots. The rest alarm is re-derived from saved state on every start.
- Loaded data is sanitised (dangling ids, impossible screens) before use.

## Tests

- `CatalogTest` – formatting / calorie numbers checked against values produced by the prototype's own JS.
- `LogicTest` – workout flows (logging, ghost values, rest, summary save-back, reopen, history actions…).
- `PersistenceTest` – torn writes, crash between renames, corrupt files, unknown future fields, process death.
- `StressTest` – 150 × 1,500 random actions (stale ids, junk input, double taps) checking invariants and
  JSON round-trips; 20 × 800 actions with random graceful/hard restarts; a 3,000-workout history.
