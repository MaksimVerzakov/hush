# Hush — Design System

**Read this before adding or modifying any screen, component, sheet, or styling.** Do not invent ad-hoc styles. Every color and typography role is defined in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/` (`Color.kt`, `Type.kt`, `Theme.kt`) and built directly on **Material Design 3**.

**Order of preference:** Reusable UI component (`ui/components/`) → `MaterialTheme` (`colorScheme` / `typography`) → Theme token.

---

## 1. Visual Identity in One Paragraph

Hush is a **clean, minimalistic, dark-first Material 3** sleep sound app designed for calm bedside use in a dark room:
- **Bedside Low-Glare Dark Palette (Default):** Deep velvety midnight slate (`#0E1116`) instead of harsh pure-black/pure-white contrast, paired with subtle tonal surface elevation (`#141820` → `#1A1F29` → `#222936`), soft off-white ink (`#E3E7EE`) to minimize dark-room halation, and a desaturated moonlit blue-slate accent (`#B8C9E2`).
- **Optional Warm Light & System Modes:** A quiet top-bar icon toggles between `Dark` (default), `Light` (warm alabaster `#F7F6F2` + muted slate blue `#3B516E`), and `System`.
- **Single-Screen Simplicity:** Everything needed at bedtime sits on one uncluttered screen — a top Material 3 icon-only segmented bar for the 5 sounds, a borderless two-line sentence readout (`Brown noise` / `30 minutes`) that becomes the live countdown (`29:59`) when playing, global 2D swipe support (left/right for sounds, up/down for timer duration), the tactile Play/Pause button in the bottom half, and a quiet baby-volume safety reminder at the bottom.
- **Tactile Material 3 Geometry & Subtle Motion:** Material 3 `SingleChoiceSegmentedButtonRow` at the top, a centered `16dp`-rounded tonal highlight band for the scrollable timer wheel, an expressive Play/Pause button that morphs from a circle (`48dp` radius) to a soft squircle (`28dp` radius) while playing, and an ultra-dim breathing halo (`max 16%` opacity) that never lights up a dark bedroom.

---

## 2. Hard Rules

1. **Theme tokens only — zero raw colors in feature code.**
   - Never use `Color(0x...)` literals outside `ui/theme/Color.kt`.
   - Always pull colors from `MaterialTheme.colorScheme`.
2. **Type scale only.**
   - Use only `MaterialTheme.typography` roles defined in §4 (`headlineMedium`, `titleLarge`, `titleMedium`, `bodyMedium`, `bodySmall`, `labelLarge`, `labelMedium`). Use tabular numerals (`fontFeatureSettings = "tnum"`) for live timer countdowns so digits never jitter.
3. **Dark-first window launch.**
   - `res/values/themes.xml` sets `android:windowBackground` to `#0E1116` so opening Hush at night never flashes bright white.
4. **Minimalist single-sound model (v1).**
   - Keep the 5-sound `SoundSegmentedBar` strictly single-select (`SingleChoiceSegmentedButtonRow`). Never add sliders, mixers, or multi-select controls in version 1.
5. **Document every reusable UI component.**
   - Every component added to `ui/components/` must be listed in §6 of this file.

---

## 3. Color Palette

Canonical source: [`Color.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Color.kt) & [`Theme.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Theme.kt).

### Dark Palette (Default — Bedside Low-Glare)

| Material 3 Role | Hex | Usage |
| :--- | :--- | :--- |
| `background` / `surface` | `#0E1116` | Main canvas and launch window background |
| `surfaceContainerLowest` | `#090B0F` | Deepest recessed tone |
| `surfaceContainerLow` | `#141820` | Sleep timer `ModalBottomSheet` surface |
| `surfaceContainer` | `#1A1F29` | Unselected sound tiles, inactive sleep timer pill |
| `surfaceContainerHigh` | `#222936` | Paused Play/Pause button fill |
| `surfaceContainerHighest` | `#2B3343` | Highest tonal container |
| `primary` | `#B8C9E2` | Playing Play/Pause fill, selected tile icon, subtle active halo |
| `onPrimary` | `#172233` | Pause glyph on active Play/Pause button |
| `primaryContainer` | `#263449` | Selected sound tile & active timer pill/option fill |
| `onPrimaryContainer` | `#DCE7F7` | Selected sound label & active timer text |
| `secondary` | `#C5BEB4` | Warm muted stone secondary accent |
| `onSurface` | `#E3E7EE` | Primary headings, sound titles, active labels |
| `onSurfaceVariant` | `#9AA3B2` | Status captions, section label, theme icon, baby volume reminder |
| `outlineVariant` | `#2B3342` | Subtle `1dp` hairline borders (`35%` alpha) on tonal tiles |

### Light Palette (Optional — Warm Alabaster)

| Material 3 Role | Hex | Usage |
| :--- | :--- | :--- |
| `background` / `surface` | `#F7F6F2` | Main light canvas |
| `surfaceContainerLow` | `#F1EFEA` | Sleep timer `ModalBottomSheet` surface |
| `surfaceContainer` | `#EAE7E1` | Unselected sound tiles, inactive timer pill |
| `surfaceContainerHigh` | `#E2DFD8` | Paused Play/Pause button fill |
| `primary` | `#3B516E` | Playing Play/Pause fill, selected tile icon |
| `onPrimary` | `#FFFFFF` | Pause glyph on active Play/Pause button |
| `primaryContainer` | `#D7E3F5` | Selected sound tile & active timer fill |
| `onPrimaryContainer` | `#152840` | Selected sound label & active timer text |
| `onSurface` | `#1A1D23` | Primary headings & sound titles |
| `onSurfaceVariant` | `#5B6270` | Secondary labels & baby volume reminder |
| `outlineVariant` | `#D4D2CC` | Subtle `1dp` hairline borders |

---

## 4. Typography

Canonical source: [`Type.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Type.kt) (clean system `FontFamily.SansSerif`, zero bundled font bloat).

| Material 3 Role | Weight | Size | Line Height | Tracking | Usage |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `headlineMedium` | Regular (400) | `32sp` | `40sp` | `-0.3sp` | Active sound hero title (`Brown noise`) |
| `headlineSmall` | Regular (400) | `22sp` | `30sp` | `0sp` | Borderless sleep timer & live tabular countdown (`30 minutes` → `29:59`) |
| `titleLarge` | Medium (500) | `20sp` | `28sp` | `0.2sp` | Top bar wordmark (`Hush`), bottom sheet title |
| `titleMedium` | Medium (500) | `15sp` | `22sp` | `0.1sp` | Sound grid tile labels |
| `bodyMedium` | Regular (400) | `14sp` | `20sp` | `0.2sp` | Sleep timer fade-out subtitle |
| `bodySmall` | Regular (400) | `12sp` | `16sp` | `0.3sp` | Baby-volume safety reminder footer |
| `labelLarge` | Medium (500) | `14sp` | `20sp` | `0.1sp` | Sleep timer pill (`tnum` enabled) & sheet tiles |
| `labelMedium` | Medium (500) | `12sp` | `16sp` | `0.4sp` | Playback status (`Playing` / `Ready to play`), `Sounds` section header |

---

## 5. Geometry, Spacing & Motion

- **Base Grid:** `4dp` increments (`6dp`, `12dp`, `16dp`, `24dp`, `32dp` horizontal/vertical rhythm). Content max-width is constrained to `520dp` so tablets and landscape layouts stay balanced.
- **Corner Radii:**
  - `CircleShape` (`48dp` → `28dp` animated morph): `PlayPauseButton` (`96dp` diameter, centered in the bottom half)
  - Material 3 segmented bar pill ends: `SoundSegmentedBar` (`60dp` height, 5 segments)
  - `16dp`: Centered tonal selection band inside `SleepTimerWheel` (`52dp` row height, 3 visible rows)
- **Touch Targets:** Minimum `48dp × 48dp` for all interactive controls (`PlayPauseButton` is `96dp`, segmented buttons `60dp` tall, timer wheel rows `52dp` tall, top-bar `IconButton` `48dp`).
- **Icons:** Lightweight bespoke 24dp Material-style vector drawables (`res/drawable/ic_*.xml`) — avoid heavy icon libraries to keep APK size minimal.
- **Motion:**
  - `PlayPauseButton`: `320ms` `FastOutSlowInEasing` corner morph + `300ms` color transition + slow `4.2s` reverse-breathing halo (`0.04`–`0.16` alpha, active only while playing).
  - Active sound title: subtle `AnimatedContent` crossfade (`fadeIn() togetherWith fadeOut()`).
  - `SleepTimerWheel`: native `rememberSnapFlingBehavior` snap-to-center physics + `220ms` highlight tint transition.

---

## 6. Core UI Component Registry

Every reusable component in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/components/` must be listed here:

| Component | Role & Visual Pattern |
| :--- | :--- |
| `SoundSegmentedBar` | Top Material 3 icon-only `SingleChoiceSegmentedButtonRow` with 5 single-select sound icons (`White noise`, `Brown noise`, `Fan`, `Rain`, `Womb`); full active sound title slides full-width directionally below and supports global horizontal swipe switching |
| `SleepTimerDisplay` | Borderless, background-free timer readout paired beneath the sound title so the two lines read like a natural sentence (`Brown noise` / `30 minutes`), seamlessly transforming into the live tabular countdown (`29:59`) on Play and responding to global vertical swipe up/down or tap |
| `PlayPauseButton` | `96dp` primary Material 3 surface button in the bottom half of the screen, morphing between circle (paused, `surfaceContainerHigh`) and `28dp` rounded squircle (playing, `primary`) with a subtle low-luminance breathing halo while playing |

---

## 7. UX Writing & Information Minimalism

Every visible string competes for attention in a dim bedroom. Keep copy calm, plain, and brief:

1. **Maximize Signal-to-Noise Ratio:** Show only what helps pick a sound, toggle playback, or set a timer. Do not add tooltips, onboarding carousels, or marketing copy inside the app.
2. **Quiet Feedback:** When a sound switches or playback starts, the hero title, Play/Pause button morph, and audio output already confirm it — do not show toasts or snackbars for routine actions.
3. **Plain User Language:** Use everyday labels (`White noise`, `Brown noise`, `Fan`, `Rain`, `Womb`, `Endless`, `30 min`, `1 hour`). Never expose DSP or Android service jargon (`44.1 kHz`, `AudioTrack`, `foreground service`, `wake lock`) in the UI.
4. **Safety Without Alarmism:** Keep the baby-volume reminder short, calm, and non-blocking (`"Keep volume low near a baby"`) in the footer rather than a modal popup.
5. **No Medical Claims:** Never describe any sound as *"proven to help babies sleep"* or make clinical claims anywhere in the UI or store listing.

---

## 8. Before Opening Any UI PR

- [ ] Used registered components in `ui/components/` and `MaterialTheme` tokens only.
- [ ] Zero raw `Color(0x...)` literals or off-scale font sizes outside `ui/theme/`.
- [ ] Audited all visible strings against §7 (calm, concise, no technical jargon, no medical claims).
- [ ] Verified Dark (default), Light, and landscape/small-screen scrollability + `>= 48dp` touch targets and `contentDescription` / `Role` semantics.
- [ ] Updated `@Preview` functions in `HushScreen.kt` (and §6 if any new reusable component was added).
