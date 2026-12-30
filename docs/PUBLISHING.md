# Publishing & Release Guide (Direct APK & Google Play)

This guide covers both release stages from the Version 1 spec for **Hush** (`com.punktactics.hush`):
1. Direct APK install on your own phone for the overnight JBL Bluetooth test.
2. Free public release on Google Play (including the 12-tester / 14-day closed test requirement).

---

## 1. Stage 1 — Direct APK Install & Overnight JBL Test

Build and install the debug APK directly onto your phone:

```bash
export JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"

./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

*(Alternatively, transfer `app/build/outputs/apk/debug/app-debug.apk` to your phone and install it manually.)*

### Physical Device & Overnight QA Checklist
Before moving to Google Play, verify on a real Android phone + JBL (or other Bluetooth) speaker:
1. **All 10 sounds:** Play White, Pink, Brown, Womb, Rain, Ocean, Fan, Car, Train, and Plane. Confirm each sound is smooth, pleasant, and starts/stops/switches cleanly with zero clicks or loop gaps.
2. **Bluetooth speaker disconnect:** While playing through the JBL, power off or disconnect the speaker. Confirm playback pauses **immediately** and never jumps to the phone's built-in speaker.
3. **Lock screen controls & timer:** Set a sleep timer (e.g., `30 min`), start playback, and lock the screen. Confirm the lock screen shows the active sound name, timer preset subtitle (`30 min`), Previous/Play-Pause/Next controls, and a scrubbable timer progress bar, and that Play/Pause and Skip work from the lock screen and from the JBL's hardware buttons.
4. **1-minute fade-out:** Confirm playback fades gently over the last 60 seconds and stops cleanly at `00:00`.
5. **Full-night acceptance test:** Set timer to **Endless**, connect to the JBL, close the app from recents, lock the screen, and let it play for a full night (~8 hours). It passes when playback runs continuously all night without stopping.
   - *OEM battery note:* On aggressive OEM battery managers (Samsung, Xiaomi, OnePlus), set Hush's battery setting to **Unrestricted** in Android App Info if the OEM terminates background media services overnight.
6. **Offline check:** Enable Airplane Mode (with Bluetooth on) and confirm every feature works identically with zero internet access.

---

## 2. Generate & Secure Your Android Upload Keystore (One-Time)

> **Never commit `*.jks`, `*.keystore`, or passwords to Git.**

Run on your local Mac outside the repository (e.g., `~/HushKeys/`):

```bash
mkdir -p ~/HushKeys
keytool -genkeypair -v \
  -keystore ~/HushKeys/hush-upload.jks \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -alias hush-upload
```

Back up `hush-upload.jks` and its passwords in a password manager. When enrolled in **Google Play App Signing**, Google manages the final distribution key and this keystore serves as your **upload key**.

---

## 3. Build Signed `.aab` and `.apk` Locally

Export the signing environment variables (never hardcode them in `app/build.gradle.kts`):

```bash
export JAVA_HOME="/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export HUSH_KEYSTORE_PATH="$HOME/HushKeys/hush-upload.jks"
export HUSH_KEYSTORE_PASSWORD="<your-keystore-password>"
export HUSH_KEY_ALIAS="hush-upload"
export HUSH_KEY_PASSWORD="<your-key-password>"

./gradlew testDebugUnitTest bundleRelease assembleRelease
```

Artifacts produced:
- **Play Store Bundle (`.aab`):** `app/build/outputs/bundle/release/app-release.aab`
- **Direct Install Release APK (`.apk`):** `app/build/outputs/apk/release/app-release.apk` (~1.1 MB with R8 shrinking)
- **R8 Deobfuscation Mapping:** `app/build/outputs/mapping/release/mapping.txt`

Audit merged release permissions before uploading (confirm zero `INTERNET` permission):

```bash
grep "uses-permission" app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
```

---

## 4. Publish the Privacy Policy URL

Google Play requires a public HTTPS URL for [`docs/PRIVACY_POLICY.md`](./PRIVACY_POLICY.md):
- **Option A:** Link directly to `https://github.com/Punk-Tactics/hush/blob/main/docs/PRIVACY_POLICY.md` (or enable GitHub Pages for a clean web page).
- **Option B:** Host `PRIVACY_POLICY.md` on your personal website or Cloudflare Pages.

---

## 5. Google Play Console Checklist

### A. Store Listing Copy (Zero Medical Claims)
> **Important:** Make **no** *"proven to help babies sleep"* or medical/therapeutic claims anywhere in the listing, screenshots, or release notes.

- **App Name (max 30 chars):** `Hush — Offline Sleep Sounds`
- **Short Description (max 80 chars):**  
  `Endless offline white noise and sleep sounds. Free, no ads, no accounts.`
- **Full Description:**
  > **Hush** plays steady, gapless ambient and sleep sounds for as long as you want — through your phone or a Bluetooth speaker — completely offline and free.
  >
  > **Features**
  > • **8 generated sounds:** White, Pink, Brown, Womb, Rain, Fan, Car, and Plane. Every sound is generated live on your device with no recordings and no loop gaps.
  > • **Endless playback or sleep timer:** Play continuously until you stop, or set a timer for 30 minutes, 1, 2, 4, or 8 hours with a gentle 1-minute fade-out.
  > • **Lock screen & Bluetooth friendly:** Keeps playing with the screen locked or the app closed, shows the active sound, timer progress, and playback controls on your lock screen, and pauses automatically if your Bluetooth speaker disconnects so noise doesn't jump to your phone.
  > • **Minimal dark-first design:** Calm, low-glare Material 3 interface built for bedside use.
  > • **100% offline & free:** No internet connection required, no ads, no in-app purchases, no account, and no data collection.
  >
  > *Tip: Always keep speaker volume low and at a safe distance near a baby.*

### B. Play Console Declarations
- **Pricing:** Free, no in-app purchases, no ads.
- **App Access:** All functionality is available without login.
- **Data Safety:** Does your app collect or share any of the required user data types? → **No**.
- **Foreground Service Permission (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`):**
  - Justification: *"Plays user-initiated local ambient and sleep sounds continuously with the screen locked or app closed, with Previous/Play-Pause/Next controls and sleep-timer progress on the lock screen via MediaSession."*
- **Content Rating (IARC):** Utility / Lifestyle — Everyone / PEGI 3.
- **Closed Testing Requirement:** Personal Google Play Developer accounts created after 13 November 2023 must run a **Closed Testing track with at least 12 opted-in testers for 14 consecutive days** before Production access is unlocked.
