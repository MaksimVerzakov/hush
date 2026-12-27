## Summary
<!-- Concise description of what this PR changes and why -->

## Before / After Screenshots *(Required for visual UI changes — enforced by CI)*
<!--
For visual UI changes:
1. Render Before (main) and After (branch) headlessly with the SAME preview & viewport (no device needed):
   android-cli preview render --build-working-dir <dir>/app --fqn <PreviewFqn> --output <out>
2. Upload to pr-assets:
   node scripts/upload-pr-screenshots.mjs <pr-number> before-<name>.png=... after-<name>.png=...
3. Embed below in 2-column `| Before | After |` tables (one per state with `### <State>` headings) using identical `width="260"` on every `<img>` tag so both columns align 50/50 on mobile and desktop GitHub.

If this PR touches UI files with NO visual changes (e.g. haptics, TalkBack semantics, click/gesture logic), check the box below instead of uploading identical screenshots:
-->
- [ ] No visual changes *(reason: )*

### Main

| Before | After |
| :---: | :---: |
| <!-- `<img src="https://github.com/MaksimVerzakov/hush/blob/pr-assets/pr-XX/before-main.png?raw=true" width="260" />` --> | <!-- `<img src="https://github.com/MaksimVerzakov/hush/blob/pr-assets/pr-XX/after-main.png?raw=true" width="260" />` --> |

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
