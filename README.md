<img src="docs/images/icon.png" width="96" alt="Hush icon: a pixel crescent moon" />

# Hush

Endless sleep sounds for Android. Free, offline, no ads.

Hush plays one steady sound for as long as you want, through your phone or a Bluetooth speaker. The sounds are generated live on the phone, so there are no recordings and no loop you can hear repeating.

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/T0G12D9ZK5)

| Rain | Womb | Fan | Plane |
| :---: | :---: | :---: | :---: |
| <img src="docs/images/rain.png" width="180" alt="Rain playing" /> | <img src="docs/images/womb.png" width="180" alt="Womb playing" /> | <img src="docs/images/fan.png" width="180" alt="Fan playing" /> | <img src="docs/images/plane.png" width="180" alt="Plane playing" /> |

## Features

- **Ten sounds:** White, Pink, Brown, Womb, Rain, Ocean, Fan, Car, Train and Plane, all set to about the same loudness.
- **Endless play or a sleep timer:** 30 minutes, 1, 2, 4 or 8 hours, with a gentle fade over the last minute.
- **Swipe to choose:** left and right for the sound, up and down for the timer.
- **Pixel look for a dark room:** one soft moonlight blue on a dark screen. Each sound has its own moving background, and the moon button turns it off.
- **Plays all night:** the sound continues with the screen locked or the app closed. After a short interruption such as a call, it starts again.
- **Lock screen controls:** play, pause, change the sound, or move along the timer. Play and pause buttons on a Bluetooth speaker work too.
- **Bluetooth safety:** if the speaker disconnects, Hush pauses instead of jumping to the phone's speaker.
- **Private:** no internet permission, accounts, analytics or purchases. See the [privacy policy](docs/PRIVACY_POLICY.md).

Hush is an ambient sound app, not a medical device. Near a baby, keep the volume low and the speaker at a safe distance.

## Install

Hush needs Android 8.0 or newer. It isn't on Google Play yet, so for now you build it yourself with JDK 17 and the Android SDK (API 36):

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If your phone stops the sound overnight, set Hush's battery usage to **Unrestricted** in Android's app settings. Samsung, Xiaomi and OnePlus phones are the most likely to need this.

## Development

Hush is written in Kotlin with Jetpack Compose. Run the unit tests with:

```bash
./gradlew testDebugUnitTest
```

- [Architecture](docs/ARCHITECTURE.md): code layout, sound generation and playback service
- [Design system](DESIGN.md): the pixel grid, color and type
- [Security](SECURITY.md): offline and audio safety rules
- [Publishing](docs/PUBLISHING.md): phone test checklist, signing and Google Play release
- [Contributor rules](AGENTS.md): for people and AI agents

## License

Copyright © 2026 Maksim Verzakov.

Hush is free software licensed under the [GNU General Public License v3.0](LICENSE). Derivatives must retain attribution and remain open source under GPLv3 (no closed-source/proprietary redistribution).

The bundled Jersey 10 font has its own license, the [SIL Open Font License](docs/licenses/Jersey10-OFL.txt).
