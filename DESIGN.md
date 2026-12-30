# Hush — Design System

**Read this before adding or modifying any screen, component, or styling.** Do not invent ad-hoc styles. Every color and typography role is defined in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/` (`Color.kt`, `Type.kt`, `Theme.kt`) and built directly on **Material Design 3**.

**Order of preference:** Reusable UI component (`ui/components/`) → `MaterialTheme` (`colorScheme` / `typography`) → Theme token.

---

## 1. Visual Identity in One Paragraph

Hush is an **always-dark, ultra-minimalistic Material 3** sleep sound app designed for distraction-free bedside use in a dark room:
- **Always-Dark Bedside Palette:** Deep velvety midnight slate (`#0E1116`) instead of harsh pure-black/pure-white contrast, and one desaturated moonlit ink (`#B8C9E2`) for everything on it. There is no second hue and no white. No theme switcher and no light mode.
- **Zero Chrome:** No top header, no segmented bar, no bottom banners or helper prose. Everything lives cleanly in the center of the dark canvas: the sound icon, its name between two arrows, the unified digital sleep timer directly underneath (`30:00` at first launch, then `1:00:00`… and `∞`, + only the next option faded below while paused), and the Play/Pause button in its own circle below. Two small buttons sit in the bottom corners: background on the left, info on the right.
- **One Pixel Grid:** Background, icon, name, timer and buttons are drawn from the same square cells (`3.5dp`, always a whole number of screen pixels). Cells are on or off and nothing is blurred, outlined or faded in.
- **2D Circular Gesture Ergonomics:** Swipe left/right anywhere on the screen to wrap circularly through the 10 sounds; swipe up/down anywhere to wrap circularly through timer durations. When Play is tapped, the selected duration (`30:00`) seamlessly begins counting down (`29:59`) in place.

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

**One ink, three strengths.** Strength says what something is, so never add another hue or tone.

| Tone | Material 3 roles | Hex | Usage |
| :--- | :--- | :--- | :--- |
| Background | `background` / `surface` | `#0E1116` | Main canvas and launch/splash background |
| Ink, full | `primary`, `onSurface`, `onSurfaceVariant`, `onPrimaryContainer` | `#B8C9E2` | Active or tappable: icon, name, timer, arrows, play and pause marks, info page text |
| Ink, quiet (`QUIET_INK_ALPHA`) | `primary` at 41% | about `#545D6A` | Behind, next or rarely needed: the background animation, the next timer, the moon and info buttons, the maker's banner, the app version, and every control while playing |
| Ink, fill | `primaryContainer`, `surfaceContainerHigh` | `#1F242B` | Play/Pause disc, the same while playing and paused |

---

## 4. Typography

Canonical source: [`Type.kt`](./app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/Type.kt) (Jersey 10 for the info page, system `FontFamily.SansSerif` for the rest).

**On the main screen all text is pixels, not `Text`:** the sound name uses the bundled **Jersey 10** font (`res/font/jersey10.ttf`, OFL, [license](./docs/licenses/Jersey10-OFL.txt)) through `PixelText`, 10 cells tall, and durations use the 5-cell digits in `PixelArt`, which all share one width. With a system font scale of 1.5 or more, both double in size. The roles below remain for any other text.

| Material 3 Role | Weight | Size | Line Height | Tracking | Usage |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `headlineMedium` | Regular (400) | `38sp` | `44sp` | `-0.5sp` | Active sound title (`White`, `Pink`, `Brown`, `Womb`, `Rain`, `Ocean`, `Fan`, `Car`, `Train`, `Plane`) |
| `headlineSmall` (Jersey 10) | Regular (400) | `42sp` | `44sp` | `0sp` | Info page title |
| `titleLarge` (Jersey 10) | Regular (400) | `28sp` | `30sp` | `0sp` | Info page tips |
| `bodyLarge` (Jersey 10) | Regular (400) | `20sp` | `22sp` | `0sp` | Info page motto, privacy policy link and version |
| `titleMedium` | Medium (500) | `15sp` | `22sp` | `0.1sp` | Medium emphasis labels |
| `bodyMedium` | Regular (400) | `16sp` | `22sp` | `0.2sp` | Faded prev/next sound previews and faded next timer preview below |
| `bodySmall` | Regular (400) | `12sp` | `16sp` | `0.3sp` | Small captions |
| `labelLarge` | Medium (500) | `14sp` | `20sp` | `0.1sp` | Controls |
| `labelMedium` | Medium (500) | `12sp` | `16sp` | `0.4sp` | Compact labels |

---

## 5. Geometry, Spacing & Motion

- **Two Circles (in cells):** the main circle, `38` in radius (`47` with large text), holds the icon, name, arrows and timer. The Play/Pause button is the second circle, `8` below it. The main circle is not drawn and has no backdrop: the background runs behind it and only keeps `2` cells away from each lit cell of the icon, text and arrows. Womb and Fan start from its edge. Icons with a closed outline are solid: the background never shows inside them, so the plane flies over the ground and the car drives on the road.
- **Centered Focal Composition (in cells):** inside the main circle, `24` icon → `5` → `10` name → `7` → `5` timer → `7` → `5` next timer in quiet ink. The button is `28` wide. The arrows sit `28` cells from the middle of the name. `PixelGrid` owns this layout. When a window is too short for the stack, such as a phone in landscape, the button moves beside the main circle.
- **One Position Drives Everything:** a horizontal drag moves a single number. The icon, name and background are all drawn from it, so letting go, catching a swipe midway or reversing it never jumps. A swipe commits after `52dp` or on a quick flick, and settles with the speed of the finger.
- **Main Circle in the Middle:** it is centered on the screen, and moves up only when the button would not fit below it.
- **The Timer Scrolls Like a List:** the times move up and down with a vertical drag, and the next one below becomes the active one. A time that leaves loses its pixels within half a step, and the name is drawn on top, so nothing covers the sound name. The next time is hidden while playing and shows again during a drag.
- **Arrows Open With the Swipe:** both arrows grow and move outward by up to `2` cells halfway through, then spring back.
- **Background Button:** the moon of the app icon in the bottom left corner, always in quiet ink. It is filled while the background is on. Turned off, it loses its inner cells over `450ms` until only the outline is left.
- **Info Page:** the button in the bottom right corner opens it. It is always in quiet ink, because it is rarely needed. While the page is open, the close button takes the same place. The page covers the main screen cell by cell over `400ms`, in random order, and leaves the same way. It holds the three controls, the maker's banner, the privacy policy link (Google Play requires it in the app) and the app version, and nothing else. The tips are in the middle, the privacy policy and version come below them, and the banner is the very last thing on the screen, in one row with the close button. On short screens everything above that row scrolls. Links open in the browser, because Hush has no internet access.
- **Maker's Banner:** at the bottom of the info page, the small Punk Tactics pixel logo (`PunkTacticsArt`) with the motto in italics beside it, in quiet ink. Its cells are about half the usual size (`1.6dp`). A tap opens the website, and the logo dips while pressed.
- **App Icon:** a pixel crescent (`#B8C9E2`) alone on the night canvas, in `3dp` cells. The themed icon and the splash use the same crescent, and the notification icon is the same moon in `2dp` cells.
- **Media Player (`NotificationArt`):** Android draws the card, its font and, from Android 13, its buttons. Hush supplies the picture, and the card takes its colors from it. From Android 13 the picture fills the card: a still frame of the sound's background on the night canvas, in full ink because Android darkens it to about the quiet strength, coming from around the play button and falling apart before the text. Older versions show the sound's pixel icon in a square, with pixel arrows and Play/Pause.
- **Pixels Travel:** in every icon, name and Play/Pause change each cell moves to a place in the next picture (`PixelMorph`, shortest total distance). Never crossfade.
- **Background (`PixelField`):** one rule per sound, a few percent of cells lit, about 20 frames a second while playing and drawn off the main thread:
  - White: every cell has an equal chance to light up. Pink: small to large grains share the light equally. Brown: slow random-walk lines. Womb: a ring per lub and a fainter one per dub at 66 beats a minute. Rain: falling drops with splashes. Ocean: swells coming in from the top, short glints far out, joined and foaming near the sand, where they run up and dissolve. Fan: four sweeping blades. Car: a winding night road seen from behind the car. It is always straight and centered under the car, bends more the further away it is, and its horizon sits high so there is road ahead to see. Plane: seen from above like an old flying game, with one solid map of coast, woods, fields and sea scrolling down below it, exactly one cell per frame at 15 frames a second so it never stutters. Train: midnight, seen from the side. The icon is a vintage express engine. Its tender and lit cars follow it off the screen under a trail of steam, and the arches of a viaduct pass below at the plane's pace. Hills pass five times slower, under a crescent moon and stars that stay put.
  - Pictures seen head-on or from above (Womb, Fan) are centered on the main circle, as if it made the sound.
  - On pause nothing new appears (`Emission`). What is already there keeps moving and loses its cells over `2.6s`, until the screen is empty. Playing again starts from an empty picture. Fading out removes cells instead of dimming them. The picture holds still when the phone is set to remove animations.
- **Controls Dim While Playing:** `2s` after Play is tapped the icon, name, arrows, timer and pause mark go from full to quiet ink over `1.5s`, all together. The disc keeps its fill, so pause is easy to find in the dark. A finger on the screen brings them back in `200ms` and they dim again `2s` after it lifts. The touch also does its normal job, so pausing always takes one tap. Paused controls never dim.
- **Touch Targets:** every control has a touch area of at least `48dp`, in addition to full-screen swipes.

---

## 6. Core UI Component Registry

Every public `@Composable` in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/components/` must be listed here:

| Component | Role & Visual Pattern |
| :--- | :--- |
| `PixelStage` | The whole main screen as one pixel picture: generative background, sound icon and name, timer, arrows, Play/Pause, background and info buttons on one shared grid, with invisible touch areas on top that carry clicks and TalkBack labels |
| `InfoPage` | The page behind the info button: three tips with pixel pictures, the maker's small pixel logo and motto, the privacy policy link and the app version. Real text in Jersey 10, so it wraps, scrolls and follows the system font size |

---

## 7. UX Writing & Information Minimalism

1. **Zero Filler Copy:** Show only the active sound, its duration/countdown, and faint adjacent previews that afford swiping. Never add status text (`Ready to play`, `Playing`), helper sentences, headers, or toasts to the main screen. How the app works is explained on the info page only.
2. **Unified Digital Time Format:** Always use `∞`, `30:00`, `1:00:00`, `2:00:00`, `4:00:00`, `8:00:00` so switching from paused selection to live countdown changes only the ticking digits.
3. **No Medical Claims:** Never claim Hush is *"proven to help babies sleep"* in the app or store listing.

---

## 8. Before Opening Any UI PR

- [ ] Used registered components in `ui/components/` and `MaterialTheme` tokens only.
- [ ] Zero raw `Color(0x...)` literals or off-scale font sizes outside `ui/theme/`.
- [ ] All WCAG AA contrast pairs and component-registry checks pass (`DesignSystemGuardrailTest`).
- [ ] Verified circular horizontal/vertical swipe transitions and live countdown in `HushScreenRobolectricTest`.
