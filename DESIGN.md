# Hush — Design System

**Read this before adding or modifying any screen, component, or styling.** Do not invent ad-hoc styles. Every color and typography role is defined in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/` (`Color.kt`, `Type.kt`, `Theme.kt`) and built directly on **Material Design 3**.

**Order of preference:** Reusable UI component (`ui/components/`) → `MaterialTheme` (`colorScheme` / `typography`) → Theme token.

---

## 1. Visual Identity in One Paragraph

Hush is an **always-dark, ultra-minimalistic Material 3** sleep sound app designed for distraction-free bedside use in a dark room:
- **Always-Dark Bedside Palette:** Deep velvety midnight slate (`#0E1116`) instead of harsh pure-black/pure-white contrast, paired with subtle tonal elevation (`#141820` → `#1A1F29` → `#222936`), soft off-white ink (`#E3E7EE`) to minimize dark-room halation, and a desaturated moonlit blue-slate accent (`#B8C9E2`). No theme switcher and no light mode.
- **Zero Chrome:** No top header, no segmented bar, no bottom banners or helper prose. Everything lives cleanly in the center of the dark canvas: the circular sound carousel (`prev | icon + active | next`), the unified digital sleep timer directly underneath (`∞`, `30:00`, `1:00:00`… + only the next option faded below), and the morphing Play/Pause button right below it.
- **2D Circular Gesture Ergonomics:** Swipe left/right anywhere on the screen to wrap circularly through the 8 sounds; swipe up/down anywhere to wrap circularly through timer durations. When Play is tapped, the selected duration (`30:00`) seamlessly begins counting down (`29:59`) in place.

---

## 2. Hard Rules

1. **Theme tokens only — zero raw colors in feature code.**
   - Never use `Color(0x...)` literals outside `ui/theme/Color.kt`.
   - Always pull colors from `MaterialTheme.colorScheme`.
2. **Type scale only.**
   - Use only `MaterialTheme.typography` roles defined in §4. Use tabular numerals (`fontFeatureSettings = "tnum"`) for timer durations and live countdowns so digits never jitter.
3. **Dark launch everywhere.**
   - Both `res/values/themes.xml` and `res/values-v31/themes.xml` (`android:windowSplashScreenBackground`) use `#0E1116` so launching Hush at night never flashes bright white.
4. **Minimalist single-sound model (v1).**
   - Strictly one sound at a time (no mixers or sliders in version 1).
5. **Document every reusable UI component.**
   - Every public `@Composable` in `ui/components/` must be listed in §6 of this file (enforced by `DesignSystemGuardrailTest`).

---

## 3. Color Palette (Always-Dark Bedside)

Canonical source: [`Color.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Color.kt) & [`Theme.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Theme.kt).

| Material 3 Role | Hex | Usage |
| :--- | :--- | :--- |
| `background` / `surface` | `#0E1116` | Main canvas and launch/splash background |
| `surfaceContainerLowest` | `#090B0F` | Deepest recessed tone |
| `surfaceContainerLow` | `#141820` | Low tonal surface |
| `surfaceContainer` | `#1A1F29` | Mid tonal surface |
| `surfaceContainerHigh` | `#222936` | Paused Play/Pause button fill |
| `surfaceContainerHighest` | `#2B3343` | Highest tonal container |
| `primary` | `#B8C9E2` | Active sound icon, active countdown text, subtle playing border, radial breathing glow |
| `onPrimary` | `#172233` | High-contrast ink on `primary` |
| `primaryContainer` | `#263449` | Playing Play/Pause low-glare fill |
| `onPrimaryContainer` | `#DCE7F7` | Pause glyph on active Play/Pause button |
| `secondary` | `#C5BEB4` | Warm muted stone secondary accent |
| `onSurface` | `#E3E7EE` | Active sound title |
| `onSurfaceVariant` | `#9AA3B2` | Paused timer duration, faded adjacent carousel previews |
| `outlineVariant` | `#2B3342` | Subtle hairline borders if needed |

---

## 4. Typography

Canonical source: [`Type.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Type.kt) (clean system `FontFamily.SansSerif`).

| Material 3 Role | Weight | Size | Line Height | Tracking | Usage |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `headlineMedium` | Regular (400) | `38sp` | `44sp` | `-0.5sp` | Active sound title (`White`, `Pink`, `Brown`, `Womb`, `Rain`, `Fan`, `Car`, `Plane`) |
| `headlineSmall` | Regular (400) | `26sp` | `32sp` | `0sp` | Active sleep timer & live tabular countdown (`∞`, `30:00` → `29:59`, 1.46× hierarchy ratio) |
| `titleLarge` | Medium (500) | `20sp` | `28sp` | `0.2sp` | Secondary title scale |
| `titleMedium` | Medium (500) | `15sp` | `22sp` | `0.1sp` | Medium emphasis labels |
| `bodyMedium` | Regular (400) | `16sp` | `22sp` | `0.2sp` | Faded prev/next sound previews and faded next timer preview below |
| `bodySmall` | Regular (400) | `12sp` | `16sp` | `0.3sp` | Small captions |
| `labelLarge` | Medium (500) | `14sp` | `20sp` | `0.1sp` | Controls |
| `labelMedium` | Medium (500) | `12sp` | `16sp` | `0.4sp` | Compact labels |

---

## 5. Geometry, Spacing & Motion

- **Centered Focal Composition:** `40dp` Icon → `12dp` → Sound title row (`prev | active | next`, `>= 56dp` row height, `0.52` preview alpha) → `12dp` → `SleepTimerDisplay` (active timer → `8dp` → next preview at `0.48` alpha inside a `>= 52dp` touch box) → `28dp` → `PlayPauseButton` (`144dp` glow frame around `96dp` button), centered inside the full-screen 2D swipe surface.
- **Circular Motion & Direct Manipulation:**
  - Full-screen 2D swipe surface locks horizontal vs vertical axis after `12dp` slop and tracks the thumb with rubber-band damping (`SoundCarousel`'s title row horizontally up to `±52dp` while its top icon stays stationary, `SleepTimerDisplay` vertically up to `±32dp`), springing back cleanly on sub-threshold drags.
  - `SoundCarousel`: stationary centered `MorphingSoundIcon` with smart optimal anti-twist 4-stroke silhouette morphing, directional accent trim choreography, live thumb-scrubbing during horizontal drags, and spring settle (`dampingRatio = 0.80`, `stiffness = 340`) with a subtle midpoint breath and directional rotation whisper; `260ms` `FastOutSlowInEasing` full-width horizontal slide on the title row respecting circular wrap-around direction (`Plane → White` slides forward cleanly). All 8 custom sound icons share a uniform `1.8dp` rounded stroke weight.
  - `SleepTimerDisplay`: `240ms` `FastOutSlowInEasing` vertical slide respecting circular wrap-around direction (`8:00:00 → ∞` slides upward cleanly); softly dims countdown ink during the final 60s fade-out.
  - `PlayPauseButton`: `320ms` circle (`48dp` radius) ↔ squircle (`28dp` radius) morph + crossfaded/scaled Play↔Pause glyph + feathered `4.2s` radial moonlight glow (`0.08`–`0.24` alpha while playing, softened during the final 60s fade-out).
  - `AcousticTurbulenceBackground`: full-bleed single-ink (`primary`) 1-bit Bayer-dithered turbulence field running at `18 fps` while visible, softly attenuated behind the centered controls and dimmed during pause/fade-out; toggled via a whisper-quiet `48dp` icon button in the top-right corner (`ic_ambient_visual_on` / `ic_ambient_visual_off`).
- **Touch Targets:** `PlayPauseButton` is `96dp`; the top-right ambient visual toggle and adjacent sound/timer previews have `>= 48dp` accessible touch targets in addition to full-screen 2D swipe gestures.

---

## 6. Core UI Component Registry

Every public `@Composable` in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/components/` must be listed here:

| Component | Role & Visual Pattern |
| :--- | :--- |
| `MorphingSoundIcon` | Stationary `40dp` pure-Compose smart vector morphing icon: optimal anti-twist 4-stroke silhouette morphing, directional trim-path accents, live thumb-scrubbing on horizontal drag, and expressive spring settle with zero external dependencies |
| `SoundCarousel` | Circular sound picker centered on screen: stationary `MorphingSoundIcon` (`40dp`) stacked on top, active sound title (`headlineMedium`) dead-center below it, flanked by smaller faded previous/next sound labels melting into horizontal edge vignettes |
| `SleepTimerDisplay` | Borderless digital timer directly below `SoundCarousel` (`∞`, `30:00`, `1:00:00`, `2:00:00`, `4:00:00`, `8:00:00`) that seamlessly becomes the live tabular countdown (`29:59`) on Play, with ONLY the next circular option faded below |
| `PlayPauseButton` | `96dp` primary Material 3 surface button morphing between circle (paused, `surfaceContainerHigh`) and `28dp` rounded squircle (playing, low-glare `primaryContainer` + subtle `primary` hairline border) with a crossfaded Play/Pause glyph and feathered radial breathing glow while playing |
| `AcousticTurbulenceBackground` | Full-bleed single-ink (`primary`) ordered 1-bit Bayer-dithered procedural turbulence background tailored to each of the 8 sounds, smoothly morphing on sound changes, softening when paused or fading out, and respecting a center quiet mask for text legibility |

---

## 7. UX Writing & Information Minimalism

1. **Zero Filler Copy:** Show only the active sound, its duration/countdown, and faint adjacent previews that afford swiping. Never add status text (`Ready to play`, `Playing`), helper sentences, headers, or toasts.
2. **Unified Digital Time Format:** Always use `∞`, `30:00`, `1:00:00`, `2:00:00`, `4:00:00`, `8:00:00` so switching from paused selection to live countdown changes only the ticking digits.
3. **No Medical Claims:** Never claim Hush is *"proven to help babies sleep"* in the app or store listing.

---

## 8. Before Opening Any UI PR

- [ ] Used registered components in `ui/components/` and `MaterialTheme` tokens only.
- [ ] Zero raw `Color(0x...)` literals or off-scale font sizes outside `ui/theme/`.
- [ ] All WCAG AA contrast pairs and component-registry checks pass (`DesignSystemGuardrailTest`).
- [ ] Verified circular horizontal/vertical swipe transitions and live countdown in `HushScreenRobolectricTest`.
