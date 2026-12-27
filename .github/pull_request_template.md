## Summary
<!-- Concise description of what this PR changes and why -->

## Before / After Screenshots *(Required for any UI change)*
<!-- Attach Compose preview renders or device screenshots (`adb exec-out screencap -p`) for dark and light modes -->
| Screen | Before (`main`) | After (PR) |
| --- | :---: | :---: |
| Main (Dark) | <!-- screenshot --> | <!-- screenshot --> |

## Verification
<!-- Exact commands run and results -->
- [ ] `./gradlew testDebugUnitTest`
- [ ] `./gradlew assembleDebug compileDebugAndroidTestKotlin`
- [ ] `./gradlew assembleRelease` & merged manifest permission check *(if manifest/build/deps changed)*

## Checklist
- [ ] Follows [`AGENTS.md`](AGENTS.md) (branch prefix, Conventional Commits, one milestone per PR)
- [ ] Follows [`DESIGN.md`](DESIGN.md) (dark-first Material 3 tokens, registered components, concise copy) *(if UI changed)*
- [ ] Follows [`SECURITY.md`](SECURITY.md) (zero `INTERNET` permission, Bluetooth noisy-pause safety, no secrets)
