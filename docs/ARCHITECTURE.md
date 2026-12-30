# Hush — Architecture

## 1. Overview

Hush (`com.punktactics.hush`, code in `io.github.maksimverzakov.hush`) is a single-module native Android app built with Kotlin, Jetpack Compose (Material 3), and a pure-Kotlin procedural DSP synthesis engine. It targets `minSdk 26` (Android 8.0+) and `compileSdk`/`targetSdk 36`.

The codebase enforces a strict separation between **pure-JVM testable core logic** (DSP synthesis, monotonic sleep timer, ViewModel state) and **Android framework adapters** (`AudioTrack`, `MediaSessionCompat`, foreground `Service`, `SharedPreferences`).

---

## 2. Package Layout

```text
app/src/main/kotlin/io/github/maksimverzakov/hush/
├── MainActivity.kt                     # Edge-to-edge host and dark system bar styling
├── model/
│   ├── SoundType.kt                    # 10 sounds ordered by type: White, Pink, Brown, Womb, Rain, Ocean, Fan, Car, Train, Plane
│   └── SleepTimerOption.kt             # ∞, 30:00, 1:00:00, 2:00:00, 4:00:00, 8:00:00 + 60s fade-out constant
├── audio/
│   ├── dsp/                            # Pure Kotlin, zero Android imports, zero hot-path allocations
│   │   ├── FastRandom.kt               # Allocation-free xorshift64* PRNG (2^64 - 1 period)
│   │   ├── DspFilters.kt               # OnePoleLowPass, OnePoleHighPass, BiquadFilter, PinkNoiseFilter, softClip
│   │   ├── SoundGenerators.kt          # Procedural NoiseGenerator implementations for all 8 sounds
│   │   └── SleepSoundSynthesizer.kt    # Stereo coordinator: cosine start/stop ramps, 150ms crossfade, fade-out & ducking
│   ├── timer/
│   │   └── SleepTimerEngine.kt         # Monotonic-clock countdown + 1-minute cosine fade-out state machine
│   └── service/
│       ├── HushPlaybackService.kt      # Foreground mediaPlayback Service + AudioTrack + WakeLock + MediaSession
│       ├── PlaybackController.kt       # PlaybackSnapshot, PlaybackRepository StateFlow, PlaybackController boundary
│       └── HushPreferences.kt          # Local SharedPreferences for last sound, timer, paused countdown & visual toggle
└── ui/
    ├── theme/
    │   ├── Color.kt                    # Always-dark bedside low-glare Material 3 palette
    │   ├── Type.kt                     # Material 3 typography scale
    │   └── Theme.kt                    # Always-dark HushTheme
    ├── pixel/                          # Pure Kotlin except PixelText
    │   ├── PixelGrid.kt                # The shared cell grid and where every control sits on it
    │   ├── PixelArt.kt                 # Hand-drawn 1-bit icons, buttons and timer digits
    │   ├── PixelText.kt                # Sound names in the bundled Jersey 10 font, one font pixel per cell
    │   ├── PixelMorph.kt               # Moves the cells of one picture into the next by shortest distance
    │   ├── PixelField.kt               # Generative background, one rule per sound
    │   └── PixelScene.kt               # Puts background and controls together as ARGB cells
    ├── components/
    │   ├── InfoPage.kt                 # Tips, maker's banner, privacy link and version, covering the main screen cell by cell
    │   └── PixelStage.kt               # Draws the scene, paces background frames, touch areas and TalkBack
    ├── HushUiState.kt                  # Immutable UI state + tabular MM:SS / H:MM:SS formatter
    ├── HushViewModel.kt                # UDF state holder combining PlaybackController + local UI state
    └── HushScreen.kt                   # Stateless Compose screen + HushRoute + always-dark @Previews
```

> **Testability Principle:** Everything in `audio/dsp/` and `audio/timer/` is pure Kotlin with zero Android dependencies and runs directly on the JVM (`./gradlew testDebugUnitTest`). `HushViewModel` depends only on the `PlaybackController` interface, so UI state and Compose screens are tested cleanly with fake controllers.

---

## 3. Core Audio & Playback Pipelines

### A. Procedural Stereo DSP Engine (`audio/dsp/`)
- **44.1 kHz Stereo PCM16** (`44,100` Hz for universal Bluetooth A2DP compatibility without resampling artifacts).
- Each active sound instantiates two independent `NoiseGenerator` instances (left and right channels with distinct PRNG seeds) for wide, natural stereo decorrelation that still sums cleanly to mono.
- **8 Sound Recipes (ordered by type — colored, organic/nature, mechanical):**
  - **White noise:** flat random spectrum with gentle 10 kHz low-pass + 40 Hz DC block.
  - **Pink noise:** Paul Kellet 7-stage `-3 dB/oct` filter with warm 7.5 kHz low-pass + 35 Hz DC block.
  - **Brown noise:** sample-rate-compensated leaky integrator (1/f²) + warm low-mid speaker body + 38 Hz DC block + 1.05 kHz warm roll-off.
  - **Womb:** 2-stage low-pass muffled fluid cocoon + gentle ~66 BPM lub-dub muffled thump and arterial blood-flow swoosh.
  - **Rain:** distant warm rain wash + gust-modulated pink rain curtain + stochastic filtered-noise micro-bursts for organic raindrop patter (zero tonal sine pings).
  - **Ocean:** steady distant sea + overlapping waves of uneven length, spacing and strength, each a low swell, a mid-band break and high foam that runs out last. Both channels share the wave timing.
  - **Fan:** band-shaped pink airflow + subtle 114 Hz/228 Hz motor hum + slow 0.19 Hz breeze LFO.
  - **Car:** enclosed highway tire-on-asphalt road roar with slow pavement undulation + subdued ~76 Hz cruising engine purr with gentle road-grade drift + soft sealed-window wind hush.
  - **Train:** muffled rolling rumble with slow sway + soft outside air + four rounded knocks per 1.6 s rail (two, then two fainter), with a pace that drifts by 3%.
  - **Plane:** broad pressurized cabin airflow and fuselage slipstream + steady twin-engine ~92 Hz fuselage drone with subtle beat shimmer + warm pressurized cabin floor.
- **Strict Loudness Normalization:** Every sound in `SoundType.entries` is calibrated to `-38.7 dBA ± 1.0 dB` A-weighted RMS (max `1.5 dB` catalog spread) with `>= 35%` energy above `100 Hz` for consistent perceived volume across phone and Bluetooth speakers (enforced in CI by `SleepSoundSynthesizerTest`). A fixed output gain of `-9.6 dB` puts the loudest sound (Womb) at `-23 LUFS`, the EBU R 128 broadcast level.
- **Click-Free Transitions:**
  - Start/resume: ~120 ms raised-cosine play envelope ramp starting from exact zero.
  - Pause: `1.5 s` cosine `AudioTrack.setVolume()` fade while the thread keeps writing sound. Play during the fade raises the same sound again.
  - Phone calls and other apps: ~90 ms cosine mixer ramp. Every stop ends at exact zero + 20 ms settle margin before `pause()`/`flush()` so buffered low-frequency waves (such as Womb) are never hard-chopped mid-cycle.
  - Sound switching: `1.5 s` equal-power sine/cosine crossfade between outgoing and incoming generators. A switch during a crossfade carries on from the levels each sound has at that moment.
  - Sleep timer fade-out & audio-focus ducking: per-sample one-pole gain smoothing (~20 ms) preventing zipper noise.
  - Output limiting: `tanh` soft-clipping guarantees strict `[-1f, 1f]` bounds.

### B. Overnight Foreground Playback Service (`HushPlaybackService`)
1. **Audio Thread & Buffer:** Dedicated `HushAudioThread` at `Process.THREAD_PRIORITY_AUDIO` writes `1,024`-frame stereo chunks into a ~250 ms `AudioTrack` (`USAGE_MEDIA`, `CONTENT_TYPE_MUSIC`, `MODE_STREAM`) to survive overnight CPU frequency scaling and Bluetooth A2DP jitter without underruns. An ordinary pause updates the screen at once while this thread fades out on its own (`1.5 s`); a Play during that fade continues on the same thread. Bluetooth disconnect, stop and timer expiry still wait until the sound is gone.
2. **Doze & Screen-Off Reliability:** Runs as an Android 14+ `FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK` foreground service and acquires a non-reference-counted `PARTIAL_WAKE_LOCK` strictly while actively playing.
3. **Bluetooth Disconnect Protection:** Registers `AudioManager.ACTION_AUDIO_BECOMING_NOISY` while playing and until a pause has faded out. On speaker disconnect, immediately pauses and flushes `AudioTrack` (skipping the fade) so audio never leaps onto the phone's built-in speaker.
4. **Lock Screen Controls:** Publishes full sound name, selected timer preset subtitle (e.g., `30 min`, `4 hours`, `Endless` — without remaining-time text), Previous/Next sound switching, Play/Pause, a scrubbable timed wave progress bar, and a pixel picture of the sound (`NotificationArt`) that also sets the card's colors, through `MediaSessionCompat` and a `NotificationCompat.MediaStyle` public lock-screen notification. Hardware Play/Pause and Previous/Next buttons on Bluetooth speakers route through `MediaSessionCompat.Callback`. About a minute after a pause Android stops the service; a speaker Play press then restarts it through `MediaButtonReceiver`, and `onStartCommand` starts the sound at once.

### C. Monotonic Sleep Timer (`SleepTimerEngine`)
- Driven by `SystemClock.elapsedRealtime()` (monotonic uptime clock) rather than wall-clock time so overnight countdowns are immune to NTP or timezone shifts.
- During the final 60 seconds, `SleepSoundSynthesizer.computeFadeOutGain()` computes a smooth half-cosine S-curve (`1.0 → 0.0`) evaluated on every audio chunk (~23 ms).
- UI/notification tick updates run once per second **only when a timer is active**; when set to `Endless`, no per-second timer wakeup runs.
