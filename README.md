# Gamma Program

A personal Android workout tracker. Your Google Sheet ("Gamma Program Data") stores the plan and the log,
and Claude can edit that same sheet to change your program.

- **One-tap logging**: every set is pre-filled from last time, or bumped up when you hit the top of the
  rep range on every set. Tap ✓, and only touch a number if something changed.
- **Rest timer**: starts automatically with each exercise's rest time. It rings on the alarm stream, so you hear it
  over music or YouTube, with media muted, and with the phone locked.
- **Flexible week**: suggests today's planned workout (Tue A, Fri B, Sun C). If you miss one, it suggests it
  next until the week ends. Partial sessions, swaps, extra exercises and "Other" sessions are all fine.
- **Activities**: log ultimate, climbing or cardio in two taps.
- **Works offline**: everything is saved on the phone first and syncs when there's a connection.

| Today | Workout | Number pad |
|---|---|---|
| ![](docs/today.png) | ![](docs/workout.png) | ![](docs/keypad.png) |

| Progression | History | Settings |
|---|---|---|
| ![](docs/progression_top.png) | ![](docs/history.png) | ![](docs/settings.png) |

- **Progression**: calendar of workouts (red) and climbs (steel blue) with diary photos, week streak,
  weekly volume, volume per workout, sets per muscle group, and climbing days per week and per gym.
- **In the workout**: a big clock (tap to pause), last time's sets for every exercise, PR badges,
  and a plate calculator for barbell lifts.
- **Gyms by location**: save each gym once; the app picks the one you're in.
- **Photos**: add one when finishing a workout or logging a climb; saved to Drive next to the sheet.
- **Strava (optional)**: post finished workouts, and pull in ultimate, runs and climbs (see apps-script/SETUP.md).
- **Updates itself**: checks GitHub for a newer build and installs it from Settings or the Today banner.
- **Sharing**: see [docs/SHARING.md](docs/SHARING.md) for how friends get their own private copy.

## Layout

| Path | What |
|---|---|
| `core/` | Pure Kotlin logic (suggestions, progression, sheet rows), unit-tested on any JVM |
| `app/` | Android app (Jetpack Compose) |
| `apps-script/Code.gs` | Script you paste into the sheet; the app syncs through it |
| `apps-script/SETUP.md` | How to connect the app to the sheet |

## Build

The core tests need only a JDK: `./gradlew -PcoreOnly :core:test`

The app needs the Android SDK, from Android Studio or the command-line tools:
`./gradlew :app:assembleRelease`, which writes `app/build/outputs/apk/release/app-release.apk`.
Copy that file to the phone and open it to install. Android asks you to allow installs from that source once.

## Automatic builds

Every push to `main` builds the app on GitHub (see `.github/workflows/build.yml`) and puts `Gamma-Program.apk` on the
repository's **Releases → Latest build** page. Open that page on your phone to install or update.
