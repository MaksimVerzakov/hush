# Hush

A clean, minimalistic, offline Android sleep sound app built with Kotlin, Jetpack Compose, and Material 3.

## Features (Version 1)

- **8 procedurally generated sounds** (zero recordings, zero loop gaps, zero sound licenses), ordered by type:
  - **Colored noise:** White, Pink, Brown
  - **Organic & nature:** Womb, Rain
  - **Mechanical:** Fan, Car, Plane
- **Single-sound playback** — calm, distraction-free always-dark Material 3 bedside UI with circular 2D swipe gestures (left/right for sounds, up/down for timer).
- **Endless playback & sleep timer** — play endlessly or set a timer for `30 min`, `1 hour`, `2 hours`, `4 hours`, or `8 hours` with a smooth 1-minute fade-out.
- **Lock screen & Bluetooth friendly**:
  - Keeps playing with the screen locked or the app closed via a `mediaPlayback` foreground service.
  - Lock-screen media notification shows the active sound, selected timer preset, Previous/Play-Pause/Next controls, and a scrubbable progress bar for timed presets.
  - Immediately pauses and flushes audio if a Bluetooth speaker (e.g., JBL) disconnects so noise never jumps to the phone's built-in speaker.
- **100% offline & free**:
  - Zero `INTERNET` or network permissions.
  - No ads, no in-app purchases, no accounts, no analytics, no runtime permissions, and no data collection.
  - Safe-volume guidance in [`docs/PRIVACY_POLICY.md`](docs/PRIVACY_POLICY.md) and store listing (zero nagging banners on the dark bedside screen).

## Documentation

- [`AGENTS.md`](AGENTS.md) — Contributor & AI agent workflow rules
- [`DESIGN.md`](DESIGN.md) — Dark-first Material 3 design system, tokens & component registry
- [`SECURITY.md`](SECURITY.md) — Offline-first, zero-telemetry & Bluetooth audio safety policy
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — Package layout, procedural DSP engine & foreground playback service
- [`docs/PRIVACY_POLICY.md`](docs/PRIVACY_POLICY.md) — Plain-language privacy policy (Google Play ready)
- [`docs/PUBLISHING.md`](docs/PUBLISHING.md) — Sideload APK QA checklist & Google Play release guide

## Building & Testing

Requires JDK 17 and Android SDK (API 36).

```bash
# Run all unit tests (DSP engine, monotonic sleep timer, ViewModel)
./gradlew testDebugUnitTest

# Build debug APK (ready for direct sideloading)
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Build minified release APK
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release-unsigned.apk
```

## Release Stage 1: Direct APK Install & Overnight JBL Test

1. Build and install the APK on your phone:
   ```bash
   ./gradlew assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
   *(Or copy `app-debug.apk` to your phone and install directly.)*
2. Connect your JBL (or other Bluetooth speaker) and start a sound in **Hush**.
3. **Verification checks**:
   - Lock the screen and close the app from recents — playback continues seamlessly overnight.
   - Verify the lock screen displays the sound name, timer preset subtitle, Previous/Play-Pause/Next controls, and scrubbable timer progress bar (when timed).
   - Turn off or disconnect the Bluetooth speaker — playback pauses immediately without jumping to the phone speaker.
   - *(Tip for aggressive OEM battery managers such as Samsung/Xiaomi/OnePlus: set Hush's battery usage to **Unrestricted** in Android App Info if the OEM kills background services overnight.)*

## Release Stage 2: Google Play Free Public Release

### Signing & Building the App Bundle (AAB)

Export your upload keystore credentials (never commit keystores or passwords to Git) and run:

```bash
export HUSH_KEYSTORE_PATH=/path/to/hush-upload.jks
export HUSH_KEYSTORE_PASSWORD=...
export HUSH_KEY_ALIAS=...
export HUSH_KEY_PASSWORD=...

./gradlew bundleRelease
# Output: app/build/outputs/bundle/release/app-release.aab
```

### Google Play Checklist
- **Closed test requirement** (personal Play accounts created after 13 Nov 2023): run a closed test with **at least 12 testers opted in for 14 consecutive days** before applying for production access.
- **Data Safety declaration**: No data collected, no data shared, no internet access.
- **Foreground service declaration (`mediaPlayback`)**: Continuous local sleep-sound audio playback controlled by the user from the app and lock-screen media controls.
- **Store listing copy**: Describe Hush simply as a free, offline ambient & sleep sound generator. **Make no medical or "proven to help babies sleep" claims.**

## License

Copyright © 2026 Maksim Verzakov.

Hush is free software licensed under the [GNU General Public License v3.0](LICENSE). Derivatives must retain attribution and remain open source under GPLv3 (no closed-source/proprietary redistribution).
