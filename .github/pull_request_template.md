## Summary
<!-- Concise description of what this PR changes and why -->

## Before / After Screenshots *(Required for any UI change — enforced by CI)*
<!-- Capture via `adb exec-out screencap -p` or Compose preview, upload via `node scripts/upload-pr-screenshots.mjs <pr-number> before-main.png=... after-main.png=...`, and embed below -->
| Screen | Before (`main`) | After (PR) |
| --- | :---: | :---: |
| Main | <!-- `<img src="https://github.com/MaksimVerzakov/hush/blob/pr-assets/pr-XX/before-main.png?raw=true" width="260" />` --> | <!-- `<img src="https://github.com/MaksimVerzakov/hush/blob/pr-assets/pr-XX/after-main.png?raw=true" width="260" />` --> |

## Verification
<!-- Exact commands run and results -->
- [ ] `./gradlew testDebugUnitTest`
- [ ] `./gradlew assembleDebug compileDebugAndroidTestKotlin`
- [ ] `./gradlew assembleRelease` & merged manifest permission check *(if manifest/build/deps changed)*

## Checklist
- [ ] Follows [`AGENTS.md`](AGENTS.md) (branch prefix, Conventional Commits, one milestone per PR)
- [ ] Follows [`DESIGN.md`](DESIGN.md) (always-dark Material 3 tokens, registered components, concise copy) *(if UI changed)*
- [ ] Follows [`SECURITY.md`](SECURITY.md) (zero `INTERNET` permission, Bluetooth noisy-pause safety, no secrets)
- [ ] Before/After UI screenshots uploaded to `pr-assets` and embedded above *(if UI changed)*
