<p align="center">
  <img src="docs/media/glissend-logo.png" width="96" height="96" alt="Glissend app icon">
</p>

<h1 align="center">Glissend</h1>

<p align="center">
  <strong>Android messaging in liquid glass.</strong><br>
  Fast, private, FOSS SMS and MMS with live refraction, switchable glass styles, and fluid motion — part of <strong>Glissuite</strong>.
</p>

<p align="center">
  <a href="#features">Features</a> ·
  <a href="#privacy-by-design">Privacy</a> ·
  <a href="#glissuite">Glissuite</a> ·
  <a href="#performance">Performance</a> ·
  <a href="#getting-started">Getting started</a> ·
  <a href="docs/development.md">Development</a> ·
  <a href="UNLICENSE">Unlicense</a>
</p>

<p align="center">
  <a href="docs/media/inbox-light.webp"><img src="docs/media/inbox-light.webp" width="43%" alt="Glissend light-mode inbox with fictional conversations, colourful avatars, and a floating refractive glass bottom dock"></a>
  <a href="docs/media/conversation-dark.webp"><img src="docs/media/conversation-dark.webp" width="43%" alt="Glissend dark-mode conversation with fictional messages, floating glass reaction badges, Call button, and glass composer"></a>
</p>

<p align="center"><sub>Light-mode inbox and dark-mode conversation with reaction badges, captured on an Android 16 emulator with fictional messages.</sub></p>

## Features

- **Floating refractive glass dock.** Move between **Chats**, **Contacts**, and **Settings** inside a floating capsule that bends the list beneath it, tracks hover and drag-scrubbing with velocity stretch and haptic detents, and pairs with a detached **Search** orb that expands smoothly across the full dock width.
- **Liquid & Frosted glass styles.** Switch in place under **Settings → Appearance** between clear refractive **Liquid glass** with luminous rims and soft satin **Frosted glass**. Choose **Glissend green** or Android’s full dynamic **Wallpaper theme** (including ambient background glows), with light/dark Inter Variable typography and an adaptive themed launcher icon.
- **Conversation profiles & per-chat customization.** Tap any conversation header to open its profile featuring a floating glass pill bar for **Links**, **Media**, **Pinned** messages, and per-chat **Wallpaper** (gradient presets or custom photos). Rename group chats locally, manage private group photos, launch Android’s contacts editor for single contacts, and place calls from the single-person **Call** button in the thread header.
- **Long-press reactions & actions.** Press and hold any message for a choreographed glass reaction bar and action card with quick and expanded emoji pickers, **Pin / Unpin**, **Copy**, and **Delete**. Reactions encode to and parse from standard SMS/MMS fallback text and appear as floating glass badges.
- **Inline photos & edge-to-edge viewer.** Single inline photos preserve their natural aspect ratio without a bubble frame, multi-photo messages fan into a swipeable stack, and tapping any photo opens an edge-to-edge full-screen viewer with spring pinch/double-tap zoom and vertical drag-to-dismiss.
- **Full SMS, MMS, Contacts & unlocked previews.** Exchange SMS and MMS with on-demand attachment downloads and group replies, browse Android contacts alphabetically in the **Contacts** tab, see default-on contact names and crisp high-resolution photos (with **Hide contact names** and **Hide contact photos** toggles), keep local drafts across restarts, search full message history, and read unlocked messaging-style notification previews while lock-screen content stays redacted.

<p align="center">
  <a href="docs/media/profile-dark.webp"><img src="docs/media/profile-dark.webp" width="43%" alt="Glissend dark-mode conversation profile showing the floating glass pill bar for Links, Media, Pinned, and Wallpaper with a shared link card"></a>
  <a href="docs/media/actions-dark.webp"><img src="docs/media/actions-dark.webp" width="43%" alt="Glissend dark-mode long-press glass reaction bar and action card with Pin message, Copy, and Delete message options"></a>
</p>

<p align="center"><sub>Conversation profile pill bar and long-press reaction and action overlay in dark mode, captured on an Android 16 emulator.</sub></p>

## Privacy by design

- **No account, analytics, or internet permission.** Glissend never phones home, never logs message contents, recipients, drafts, or raw PDUs, and keeps Android backup and device transfer disabled for app-private data.
- **Local customization.** Group names, group photos, pinned messages, chat wallpapers, drafts, and appearance preferences stay strictly on your device.
- **System telephony & private lock screen.** Android’s telephony provider remains the single source of truth for SMS/MMS history. Unlocked notifications show messaging-style previews while lock-screen notifications hide sensitive text under `VISIBILITY_PRIVATE`. Your mobile carrier transports SMS and MMS.

## Performance

| Signed test APK | Initial display | Inbox scrolling | Composer motion |
| :---: | :---: | :---: | :---: |
| **3.17 MB** (0.1.0 baseline) | **132 ms** median | **18 ms** P95 frame time | **16 ms** P95 frame time |

Release optimization cut the baseline APK size by **88.4%**, from 27.34 MB. The current signed **0.2.2** release APK is **3.4 MB** (`3,514,560` bytes) with R8 shrinking enabled. Timing figures come from repeated runs on an Android 16 emulator with host OpenGL on a Radeon RX 7600 and a synthetic inbox. [Measurements and methodology](docs/project.md#release-size-and-performance)

## Glissuite

Glissend is part of **Glissuite** — a suite of fast, privacy-respecting FOSS Android apps with a unified liquid glass aesthetic — alongside [Glisscall](https://worktree.ca/charged/glisscall) ([GitHub mirror](https://github.com/chargedcs/glisscall)) and [Glisscalc](https://worktree.ca/charged/glisscalc) ([GitHub mirror](https://github.com/chargedcs/glisscalc)). All three apps share the [GlissUI](https://worktree.ca/charged/glissui) design-system backbone ([GitHub mirror](https://github.com/chargedcs/glissui), `dev.gliss:glissui:0.1.0`) for theme tokens, Inter Variable typography, Haze Glass 2.1.0 optics, floating dock physics, shared vector glyphs, contacts directory UI, and the Settings layout.

## Getting started

Glissend supports **Android 13 or later with one active SIM**. Dual-SIM messaging is currently unsupported. [Compatibility and emulator findings](docs/project.md#dual-sim-compatibility)

Install a signed APK, open Glissend, and choose **Set as default SMS app**. Android asks you to confirm the switch. Glissend reads existing SMS and MMS history directly from Android’s message storage.

To build from source on x86-64 Linux with Nix (with [GlissUI](https://worktree.ca/charged/glissui) checked out beside this repository as `../glissui`, or published via `mavenLocal()`), run these commands from the checkout.

```sh
nix develop
./gradlew :app:assembleRelease :app:lintRelease
bash scripts/verify-release.sh
```

See the [development guide](docs/development.md) for the Android SDK, signing, and emulator setup.

## Project links

- **Source Code**: [worktree.ca/charged/glissend](https://worktree.ca/charged/glissend)
- **Source Code (Mirror)**: [github.com/chargedcs/glissend](https://github.com/chargedcs/glissend)
- **Shared UI Library (GlissUI)**: [worktree.ca/charged/glissui](https://worktree.ca/charged/glissui) ([GitHub mirror](https://github.com/chargedcs/glissui))
- **Companion App (Glisscall)**: [worktree.ca/charged/glisscall](https://worktree.ca/charged/glisscall) ([GitHub mirror](https://github.com/chargedcs/glisscall))
- **Companion App (Glisscalc)**: [worktree.ca/charged/glisscalc](https://worktree.ca/charged/glisscalc) ([GitHub mirror](https://github.com/chargedcs/glisscalc))
- [Liquid Glass research](docs/liquid-glass.md) covers optics, animation, type, and renderer selection.
- [Implementation and verification](docs/project.md) records accessibility checks, performance, and end-to-end SMS and MMS tests.
- [Development guide](docs/development.md) explains the source layout, local build, and test fixtures.

## Licence

Glissend’s original code is dedicated to the public domain under the [Unlicense](UNLICENSE). The AOSP MMS codec, Haze Glass, and Gradle wrapper use [Apache 2.0](app/src/main/assets/licenses/Apache-2.0.txt). Inter uses the [SIL Open Font License](app/src/main/assets/licenses/Inter-OFL.txt). The APK includes the project licence and the [third-party notices](app/src/main/assets/licenses/Third-party.txt).
