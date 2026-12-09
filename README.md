<p align="center">
  <img src="docs/media/glissend-logo.png" width="96" height="96" alt="Glissend app icon">
</p>

<h1 align="center">Glissend</h1>

<p align="center">
  <strong>Android messaging in liquid glass.</strong><br>
  Private, lightweight SMS and MMS with live refraction and responsive motion.
</p>

<p align="center">
  <a href="#features">Features</a> ·
  <a href="#performance">Performance</a> ·
  <a href="#getting-started">Getting started</a> ·
  <a href="docs/development.md">Development</a>
</p>

<p align="center">
  <img src="docs/media/inbox-light.webp" width="43%" alt="Glissend light-mode inbox with fictional conversations and a floating glass dock">
  <img src="docs/media/conversation-dark.webp" width="43%" alt="Glissend dark-mode conversation with fictional messages and a floating glass composer">
</p>

<p align="center"><sub>Captured on an Android emulator with fictional conversations.</sub></p>

## Features

- **Live liquid glass.** The floating controls refract the inbox underneath as it scrolls. The composer expands with spring motion, the inbox shifts gently beneath the chat as you open or close it, and message menus use the same glass styling. Light and dark themes use Inter, support enlarged text, and respect Android’s animation settings.
- **SMS and MMS.** Send and receive texts, exchange photos, reply to MMS groups, and open saved attachments. Incoming MMS downloads start when you tap **Download MMS**.
- **Search and drafts.** Search saved SMS and MMS by text, SMS number, or opted-in contact name. Drafts survive app restarts, and Android’s contact picker can fill the recipient field.
- **A cleaner conversation.** Messages in the same minute share a timestamp. Photos from Android Contacts appear when Contacts access is granted. Tap the avatar in a group chat to set a private photo for that group on your device.
- **Message management.** Delete an individual message or a conversation after reviewing a confirmation. Locked messages and messages arriving after the confirmation opens stay in place.
- **Private by default.** No account, analytics, cloud sync, or app-level internet permission. SMS previews respect Android’s sensitive notification setting, contact names are off by default, and Android backup and device transfer exclude Glissend’s private app data. Your mobile carrier transports SMS and MMS.

## Performance

| Signed 0.1.0 test APK | Initial display | Inbox scrolling | Composer motion |
| :---: | :---: | :---: | :---: |
| **3.17 MB** | **132 ms** median | **18 ms** P95 frame time | **16 ms** P95 frame time |

Release optimization cut the APK size by **88.4%**, from 27.34 MB. Timing figures come from repeated runs on an Android 16 emulator with host OpenGL on a Radeon RX 7600 and a synthetic inbox. They describe that test setup. [Measurements and methodology](docs/project.md#release-size-and-performance)

## Getting started

Glissend supports **Android 13 or later with one active SIM**. Dual-SIM messaging is currently unsupported. [Compatibility and emulator findings](docs/project.md#dual-sim-compatibility)

Install a signed APK, open Glissend, and choose **Set as default SMS app**. Android asks you to confirm the switch. Glissend reads the existing SMS and MMS history from Android’s message storage.

To build from source on x86-64 Linux with Nix, run these commands from the checkout.

```sh
nix develop
./gradlew :app:assembleRelease :app:lintRelease
bash scripts/verify-release.sh
```

See the [development guide](docs/development.md) for the Android SDK, signing, and emulator setup.

## Project links

- [Liquid Glass research](docs/liquid-glass.md) covers optics, animation, type, and renderer selection.
- [Implementation and verification](docs/project.md) records accessibility checks, performance, and end-to-end SMS and MMS tests.
- [Development guide](docs/development.md) explains the source layout, local build, and test fixtures.

## License

Glissend’s original code is dedicated to the public domain under the [Unlicense](UNLICENSE). The AOSP MMS codec, Haze Glass, and Gradle wrapper use [Apache 2.0](app/src/main/assets/licenses/Apache-2.0.txt). Inter uses the [SIL Open Font License](app/src/main/assets/licenses/Inter-OFL.txt). The APK includes the project license and the [third-party notices](app/src/main/assets/licenses/Third-party.txt).
