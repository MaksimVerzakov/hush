# Agent Rules

**Read this file first before making any change in this repository.** These rules apply uniformly to every AI coding agent (Antigravity, Claude Code, Codex, Cursor, Gemini CLI) and human contributor so outputs remain consistent, secure, and mergeable.

---

## 1. Worktree Isolation (One Chat = One Worktree)

- Maintain **one worktree per chat/session** under `.worktrees/<branch-name>`. Do all branch work and revisions for a task inside that single worktree instead of spawning parallel worktrees.
- Copy `.env` / `.env.local` (if present in the repository root) into any newly created worktree. Never commit `.env*` files.
- Clean up merged or abandoned worktrees promptly:
  ```bash
  git worktree remove --force .worktrees/<name> && git worktree prune
  ```

---

## 2. Branch & Pull Request Workflow (Never Push to `main`)

- **NEVER commit or push directly to `main`.** Always work on a dedicated branch and open a Pull Request.
- Always create a descriptive branch:
  - `feat/<short-name>` — new features
  - `fix/<short-name>` — bug fixes, audio/DSP tuning, or UI adjustments
  - `chore/<short-name>`, `docs/<short-name>`, `refactor/<short-name>`, `test/<short-name>` — maintenance, docs, or tooling
- Push the branch (`git push -u origin <branch-name>`) and **always open the Pull Request yourself** using `gh pr create` with:
  - A Conventional Commit PR title (`feat: ...`, `fix: ...`, `chore: ...`, `docs: ...`)
  - A concise summary, verification commands run, and Before/After screenshots for UI changes
- **Merge only when every check on the latest commit is green.** Stacked PRs (a PR based on another PR's branch) should be merged from the bottom up.
- **Visual UI PRs require Before/After screenshots (enforced by CI in `.github/workflows/pr-rules.yml`):** Whenever a PR makes visual changes under `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/` (excluding `HushViewModel.kt` and `HushUiState.kt`), `app/src/main/res/drawable/`, or `app/src/main/res/mipmap-anydpi-v26/`:
  - If the change is **strictly non-visual** (e.g. haptics, TalkBack semantics, click/gesture handling), check `- [x] No visual changes` in the PR body (or add the `no-visual-change` label) instead of uploading identical screenshots.
  - Otherwise:
    1. Capture **Before (`main`)** and **After (branch)** PNGs **headlessly with identical viewport & dimensions** (no device required) using `android-cli preview render`:
       ```bash
       android-cli preview render \
         --build-working-dir <dir>/app \
         --fqn io.github.maksimverzakov.hush.ui.HushScreenKt.HushScreenPausedPreview \
         --fqn io.github.maksimverzakov.hush.ui.HushScreenKt.HushScreenPlayingPreview \
         --output <out-dir>
       ```
       *(Or capture both Before and After on the same connected Android device via `adb exec-out screencap -p`.)*
    2. Upload matching `before-<name>.png` / `after-<name>.png` pairs to the dedicated orphan `pr-assets` branch so `main` stays free of binary PR assets:
       ```bash
       node scripts/upload-pr-screenshots.mjs <pr-number> \
         before-paused.png=/path/to/before-paused.png \
         after-paused.png=/path/to/after-paused.png
       ```
    3. Embed a **2-column `| Before | After |`** comparison table per state (with `### <State>` headings above) using GitHub's `?raw=true` blob URLs and **identical `width="260"`** attributes on every `<img>` tag (CI rejects 3+ column screenshot tables, missing/mismatched `width` attributes, mismatched source pixel dimensions, and byte-identical Before/After pairs so mobile and desktop GitHub always render 50/50 side-by-side comparisons):
       ```markdown
       ### Paused

       | Before | After |
       | :---: | :---: |
       | <img src="https://github.com/MaksimVerzakov/hush/blob/pr-assets/pr-<N>/before-paused.png?raw=true" width="260" /> | <img src="https://github.com/MaksimVerzakov/hush/blob/pr-assets/pr-<N>/after-paused.png?raw=true" width="260" /> |
       ```

---

## 3. Conventional Commits

- Use Conventional Commits for all commits and PR titles (`feat:`, `fix:`, `feat!:`, `chore:`, `docs:`, `refactor:`, `test:`).
- Keep commits focused and self-contained so individual PRs stay easy to review, revert, or stack.

---

## 4. Incremental, Quota-Conscious Delivery (One Milestone = One PR)

- Break multi-step work into small, self-contained milestones (do not use Linear or external issue trackers).
- **Never bundle unrelated milestones into one monolithic PR.** When asked to deliver multiple milestones together, deliver them as a clean PR stack.
- Complete, test, push, and open the PR for **one milestone at a time**, and end every session with a clear **Next Step** so work can resume seamlessly across sessions or agents.
- **Concise PR Handoff:** Do not repeat a full change summary in chat after opening/updating a PR — the PR already describes it. Only share the PR link and the **Next Step** needed from the user.

---

## 5. Design System Gate (Read `DESIGN.md` Before Any UI Work)

- Before adding or modifying any screen, component, sheet, or control, read [`DESIGN.md`](./DESIGN.md).
- **Single Source of Truth:** All colors, type scales, and theme rules live in `app/src/main/kotlin/io/github/maksimverzakov/hush/ui/theme/`.
- **Order of preference:** Reusable UI component (`ui/components/`) → `MaterialTheme` colorScheme/typography → Theme token. Never hardcode raw hex colors (`Color(0x...)`) or off-scale font sizes in feature screens.
- Keep Hush **dark-first, calm, and minimalistic**: avoid visual clutter, nagging banners, or bright elements that disturb a dark bedroom.
- Every reusable UI component added to `ui/components/` must be documented in §6 of `DESIGN.md`.

---

## 6. Security, Privacy & Audio Safety (Read `SECURITY.md`)

- **Offline-First / Zero Telemetry:** Never add `android.permission.INTERNET`, `ACCESS_NETWORK_STATE`, analytics SDKs, crash reporters, ad networks, or in-app billing libraries. Any exception requires explicit user approval and updates to [`SECURITY.md`](./SECURITY.md) and [`docs/PRIVACY_POLICY.md`](./docs/PRIVACY_POLICY.md).
- **Zero Recordings / Procedural Audio Only:** All sleep sounds in Hush are procedurally synthesized in pure Kotlin (`audio/dsp/`) so there are no loop seams and no third-party audio licenses to clear.
- **Strict Volume Normalization for All Sounds (CI-Enforced):** Every new or modified sound MUST be loudness-normalized to **`-38.7 dBA ± 1.0 dB`** (A-weighted RMS, with max **`1.5 dB`** spread across all `SoundType.entries`) and maintain **`>= 35%`** energy above `100 Hz` so switching sounds never causes sudden volume jumps or drops out on small phone/Bluetooth speakers. Enforced automatically in CI by `SleepSoundSynthesizerTest.everySound_isNormalizedToTargetLoudnessAndAudibleAbove100Hz` — never loosen or bypass these thresholds.
- **Bluetooth Disconnect Safety:** Playback MUST pause and flush `AudioTrack` immediately on `AudioManager.ACTION_AUDIO_BECOMING_NOISY` so sound never jumps unexpectedly to the phone's built-in speaker when a Bluetooth speaker disconnects.
- **Baby Safety & Store Compliance:** Preserve the safe-volume note in [`docs/PRIVACY_POLICY.md`](./docs/PRIVACY_POLICY.md) and Play Store copy (keeping the dark bedside canvas free of permanent banners per [`DESIGN.md`](./DESIGN.md)), avoid sudden clicks/pops/volume spikes, and never make medical or *"proven to help babies sleep"* claims in the app or store listing.
- **Version 1 Scope Guardrail:** Do not add sound mixing, saved mixes, heartbeat sound, or cry detection unless explicitly requested for a later version.
- **Secret Hygiene:** Never commit `.env*`, signing keystores (`*.jks`, `*.keystore`, `*.p12`), `keystore.properties`, or credentials.

---

## 7. Architecture & Verification

- App structure, procedural DSP synthesis, foreground `mediaPlayback` service, and monotonic sleep timer details are documented in [`docs/ARCHITECTURE.md`](./docs/ARCHITECTURE.md).
- Publishing, signing, sideloading, and Play Store closed-test steps are documented in [`docs/PUBLISHING.md`](./docs/PUBLISHING.md).
- Always run Android verification before committing:
  ```bash
  ./gradlew testDebugUnitTest assembleDebug compileDebugAndroidTestKotlin
  ```
- When changing manifest entries, permissions, ProGuard rules, or build config, also verify the minified release build and merged manifest permissions:
  ```bash
  ./gradlew assembleRelease
  grep "uses-permission" app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
  ```

---

## 8. Verify Named References Before Implementing

- Whenever the user cites an existing product, app, UI pattern, or spec as a reference (for example, *"use the Material 3 bottom sheet"* or *"like Android lock-screen media controls"*), verify the actual reference (official docs, real visuals, or exact API behavior) before designing or building.
- If you cannot directly inspect or verify how the reference actually looks or behaves, **stop and ask the user to clarify (or share a screenshot/description)** instead of guessing and implementing an approximation.
