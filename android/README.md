# Apogee for Android

A native Android version of Apogee, the rocket-building game in the repo root. You build a rocket in the hangar and launch it. The goal is to get higher and farther each time: orbit, a moon flyby, a moon landing. Each flight earns cash, which you spend in R&D on new parts and upgrades.

| Hangar | Liftoff | Orbit | Map |
|---|---|---|---|
| ![](app/screenshots/02_hangar.png) | ![](app/screenshots/06_liftoff.png) | ![](app/screenshots/08_orbit.png) | ![](app/screenshots/09_map.png) |

## Stack

- Kotlin 2.1 and Jetpack Compose (Material 3) in a single activity
- Rendering: the game is drawn on a Compose `Canvas` and updated every frame through `withFrameNanos`
- Physics: a fixed-step leapfrog integrator in `sim/Physics.kt`, with no Android dependencies. It models a 2D planet and moon with gravity, drag, Max‑Q, staging, parachutes and time warp.
- Saves: `kotlinx.serialization` writes to SharedPreferences
- Sound is generated in code with `AudioTrack` (no audio assets). Haptics use `VibrationEffect`.
- Tests: JUnit physics tests, plus Robolectric and Roborazzi screenshot tests that play real flights
- Release builds are shrunk with R8 to about 1.3 MB

minSdk 26, target 35. Works in portrait and landscape on phones and tablets. Supports hardware keyboards and gamepads: arrows or A/D rotate, W/S or Shift/Ctrl change throttle, Z sets full throttle and X cuts it, Space stages, P deploys the parachute, M opens the map, `,` and `.` change time warp, R/F/T hold prograde/retrograde/free, Esc pauses, and +/− zoom.

## Build

```sh
cd android
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease      # R8-minified
./gradlew :app:testDebugUnitTest    # physics and screenshot tests
./gradlew :app:recordRoborazziDebug # regenerate app/screenshots/
```

You need JDK 17 or newer and the Android SDK (platform 35). Put the SDK path in `local.properties`.

### Release signing

Set `APOGEE_KEYSTORE` (path), `APOGEE_KEYSTORE_PASSWORD`, `APOGEE_KEY_ALIAS` and `APOGEE_KEY_PASSWORD`. If they are not set, release builds are signed with the debug key so they still install.

### Note on repositories

Gradle and Robolectric pull Maven Central artifacts from Google's mirror (`maven-central.storage-download.googleapis.com`), with Maven Central itself as a fallback. This lets the build work on networks that block Maven's CDN.

## Layout

```
app/src/main/java/com/apogee/game/
  sim/     Parts, designs, physics, prediction, earnings (pure Kotlin)
  data/    Save format and repository
  game/    FlightController (per-flight state, input, camera, HUD) and GameViewModel
  render/  Rocket art, world, map and attitude dial drawing
  audio/   Procedural sound engine
  ui/      Compose screens: hangar, R&D, records, flight, overlays
```

Fonts: Big Shoulders Display and Barlow, both under the SIL Open Font License (see `FONTS-OFL-*.txt`).
