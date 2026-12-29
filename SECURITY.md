# Security, Privacy & Audio Safety Policy

Hush is a free, offline sleep sound app often used overnight near a sleeping baby and over external Bluetooth speakers. Every agent and contributor must uphold these invariants without exception.

**Reporting a problem:** tell the repository owner privately. Do not post details of a security or safety issue in a public issue or pull request.

---

## 1. Offline-First & Zero Telemetry Invariant

- **No Internet Permission:** The Android app MUST NOT declare `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`, including transitively through any library dependency.
- **Zero Data Collection:** Zero analytics, crash-reporting SDKs, ad networks, in-app purchases, accounts, or external API calls. All procedural audio synthesis and sleep-timer logic run **100% locally on-device**.
- **Links Leave Through the Browser:** The info page has two links (maker and privacy policy). They open in the phone's browser only when tapped. Hush never loads them itself. The app has no donation or payment link.
- **No Cloud Backup:** `android:allowBackup="false"` is set in `AndroidManifest.xml` so even minimal local preferences (last selected sound, timer preset, and paused remaining time) stay strictly on the device.
- **Play Data Safety Alignment:** This invariant directly backs our Google Play Data Safety declaration (*"No data collected, no data shared"*). Before merging any dependency or manifest change, audit the merged release manifest:
  ```bash
  ./gradlew assembleRelease
  grep "uses-permission" app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
  ```

---

## 2. Least-Privilege Android Permissions

The built app declares only the minimum permissions required for reliable overnight media playback and lock-screen controls:

| Permission | Justification |
| :--- | :--- |
| `FOREGROUND_SERVICE` & `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keeps continuous audio synthesis alive with the screen locked or app closed (Android 14+ `mediaPlayback` FGS type). |
| `WAKE_LOCK` | Holds a non-reference-counted `PARTIAL_WAKE_LOCK` **strictly while audio is actively playing** (released immediately on pause, timer expiry, or service destroy) so Doze does not interrupt overnight playback. |

- Zero runtime permissions are requested: Android 13+ exempts `MediaStyle` notifications linked to an active `MediaSession` from `POST_NOTIFICATIONS`, so lock-screen media controls work without interrupting users with a permission prompt.
- Never request `POST_NOTIFICATIONS`, `RECORD_AUDIO` (cry detection is out of scope for v1), `BLUETOOTH_CONNECT`, `LOCATION`, `READ_EXTERNAL_STORAGE`, or `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.
- Adding any new permission requires explicit user approval and updates to this file and [`docs/PRIVACY_POLICY.md`](./docs/PRIVACY_POLICY.md).
- `HushPlaybackService` MUST remain `android:exported="false"`.

---

## 3. Bluetooth Disconnect & Sudden-Volume Safety

- **No Speaker Jump on Disconnect:** `HushPlaybackService` MUST register `AudioManager.ACTION_AUDIO_BECOMING_NOISY` (with `ContextCompat.RECEIVER_NOT_EXPORTED`) whenever playback is active, including the fade-out after a pause. When a Bluetooth speaker (e.g., JBL) disconnects or powers off, playback MUST pause and flush `AudioTrack` **immediately** so noise never blasts out of the phone's built-in speaker.
- **Audio Focus Compliance:** Pause cleanly on `AUDIOFOCUS_LOSS` and `AUDIOFOCUS_LOSS_TRANSIENT` (e.g., incoming phone call), and duck gently on `AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`. Never silently override system volume or force volume upward.
- **Baby-Volume & Click-Free Safety:** Preserve the safe-volume guidance in [`docs/PRIVACY_POLICY.md`](./docs/PRIVACY_POLICY.md) and store listing copy (without cluttering the dark bedside canvas per [`DESIGN.md`](./DESIGN.md)), and avoid any sudden clicks, pops, or full-scale spikes on start, pause, or sound switching.

---

## 4. DSP Numerical Safety & Resource Hygiene

- **Zero Audio Recordings:** All eight sounds are generated procedurally in `audio/dsp/`, eliminating untrusted media decoder surfaces and third-party sound-license exposure.
- **Strict Cross-Sound Loudness Normalization:** Every sound in `SoundType.entries` MUST be calibrated to **`-38.7 dBA ± 1.0 dB`** A-weighted RMS (max `1.5 dB` spread across the catalog) with **`>= 35%`** acoustic energy above `100 Hz` so switching sounds never causes sudden volume jumps near a sleeping baby or drops out on small speakers. Enforced automatically in CI by `SleepSoundSynthesizerTest`.
- **Bounded, Non-Clipping Output:** All sample outputs MUST pass through DC-blocking filters and the `softClip` limiter, guaranteeing finite samples strictly within `[-1.0, 1.0]` (PCM16 `[-32767, 32767]`) with zero `NaN` or `Infinity` values across multi-hour runs.
- **Zero Hot-Path Allocations:** `NoiseGenerator.nextSample()` and `SleepSoundSynthesizer.renderStereoPcm16()` MUST NOT allocate objects per sample or per audio chunk, preventing GC pauses and memory leaks during 8+ hour overnight playback.
- **Wake Lock Leak Prevention:** Every exit path from active playback (`pausePlayback`, `handleTimerExpired`, `stopPlaybackAndService`, `onDestroy`) MUST release the `PARTIAL_WAKE_LOCK`, abandon audio focus, and stop the audio thread. The noisy receiver MUST be unregistered as soon as the sound is gone.

---

## 5. Secret & Release Keystore Hygiene

- Never commit `.env`, `.env.local`, Android signing keystores (`*.jks`, `*.keystore`, `*.p12`), `keystore.properties`, or passwords.
- Release signing in `app/build.gradle.kts` reads credentials strictly from environment variables (`HUSH_KEYSTORE_PATH`, `HUSH_KEYSTORE_PASSWORD`, `HUSH_KEY_ALIAS`, `HUSH_KEY_PASSWORD`) at build time and falls back cleanly to unsigned release builds when unset.
