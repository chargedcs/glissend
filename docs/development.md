# Development

Glissend is a single-module Kotlin and Jetpack Compose app and part of **Glissuite**, backed by the shared [GlissUI](https://worktree.ca/charged/glissui) design-system library ([GitHub mirror](https://github.com/chargedcs/glissui), `dev.gliss:glissui:0.1.0`). When `../glissui` is checked out beside this repository, `settings.gradle.kts` automatically substitutes it as a Gradle composite build; otherwise it falls back to `mavenLocal()`. Override the path with `-PglissuiDir=<path>` or `GLISSUI_DIR`.

| Path | Purpose |
| --- | --- |
| `app/src/main/kotlin/dev/glissend/ui/` | Screens, theme, and live glass effects |
| `app/src/main/kotlin/dev/glissend/sms/` | Android SMS role, message storage, and SMS/MMS transport |
| `app/src/main/java/dev/glissend/mms/codec/` | Pinned AOSP MMS codec and its provenance |
| `scripts/` | Emulator smoke tests, release checks, and benchmarks |
| `docs/` | Design research, implementation notes, and verification |

## Build on NixOS

From the repository root, use the pinned Nix development shell and the Gradle wrapper.

```sh
nix develop
./gradlew :app:assembleDebug :app:lintDebug
```

On other systems, use JDK 17, Android SDK Platform 37.1 and Build Tools 36.0.0. Set `ANDROID_HOME` to the SDK directory, then run the Gradle wrapper.

## Emulator smoke tests

For emulator testing, open a separate shell with the project SDK and create a disposable API 36 device. Use the path printed by the Nix build.

```sh
sdk="$(nix build .#emulator-sdk --no-link --print-out-paths)/libexec/android-sdk"
ANDROID_HOME="$sdk" "$sdk/cmdline-tools/23.0/bin/avdmanager" create avd \
  --name glissend-test --package 'system-images;android-36;default;x86_64' --device pixel_7
ANDROID_HOME="$sdk" "$sdk/emulator/emulator" @glissend-test -port 5554 -no-snapshot -gpu swiftshader
```

For Android 13, build `.#emulator-sdk-33` and use `system-images;android-33;default;x86_64` with a separate AVD.

Run from the development shell with the emulator booted.

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
scripts/smoke-ui.sh emulator-5554
scripts/smoke-ui.sh emulator-5554 --large-text
scripts/smoke-sms.sh emulator-5554
bash scripts/smoke-notifications.sh emulator-5554
scripts/smoke-drafts.sh emulator-5554
scripts/smoke-contacts.sh emulator-5554
scripts/smoke-contacts.sh emulator-5554 --names
scripts/smoke-contacts.sh emulator-5554 --search
bash scripts/smoke-delete.sh emulator-5554
bash scripts/smoke-delete.sh emulator-5554 --message
bash scripts/smoke-thread-times.sh emulator-5554
bash scripts/smoke-thread-scroll.sh emulator-5554
bash scripts/smoke-settings.sh emulator-5554
bash scripts/smoke-avatars.sh emulator-5554
bash scripts/smoke-features.sh emulator-5554
```

The debug demo uses fictional conversations and sends within app memory. Its large-text check runs at 320 dp and 200% text size, then restores the emulator's display settings. The UI and SMS tests use a disposable AVD whose name starts with `glissend-`. The SMS test covers default-role changes, receipt via the emulator console and submission via Android’s virtual modem. Debug and release builds support Android's SMS role. See [the implementation checklist](project.md) and [the Liquid Glass research](liquid-glass.md).

The signed release also passed [two-way SMS delivery between Cuttlefish guests](project.md#peer-sms-emulator-test).

## MMS carrier fixtures

For the MMS carrier control, use a separate disposable Android 13 default x86_64 AVD with stock Messaging as its SMS app and mobile data enabled.

```sh
bash scripts/smoke-sms-default-sim.sh emulator-5560
scripts/smoke-mms-carrier.sh emulator-5560
scripts/smoke-mms-carrier.sh emulator-5560 --notice
scripts/smoke-mms-carrier.sh emulator-5560 --notice-tap
scripts/smoke-mms-carrier.sh emulator-5560 --download
scripts/smoke-mms-carrier.sh emulator-5560 --delete-download
scripts/smoke-mms-carrier.sh emulator-5560 --role-loss
scripts/smoke-mms-carrier.sh emulator-5560 --send
scripts/smoke-mms-carrier.sh emulator-5560 --send-reject
scripts/smoke-mms-carrier.sh emulator-5560 --reply
scripts/smoke-mms-carrier.sh emulator-5560 --incoming-direct
scripts/smoke-mms-carrier.sh emulator-5560 --incoming-group
scripts/smoke-mms-carrier.sh emulator-5560 --incoming-group-download-only
scripts/smoke-mms-carrier.sh emulator-5560 --incoming-group-manual
scripts/smoke-mms-carrier.sh emulator-5560 --incoming-group-conflict
scripts/smoke-mms-carrier.sh emulator-5560 --send-photo
scripts/smoke-mms-carrier.sh emulator-5560 --send-photo-only
scripts/smoke-mms-history.sh emulator-5560
scripts/smoke-mms-images.sh emulator-5560
```

The SMS default-SIM check uses an installed Glissend build. It temporarily clears the simulated SMS default, checks that the app leaves a synthetic message in the composer without a queued row, restores the default, and reboots that AVD to verify the draft sends exactly once on the restored subscription.

This control temporarily changes the simulated carrier's MMS settings. It verifies a group send and a WAP-triggered download against a loopback-only server, checks Android's Sent and Inbox providers, and restores the original settings. The history smoke test then opens the resulting group message in Glissend. With Glissend installed, the notice control verifies that the app keeps the incoming MMS available after a restart. The download controls exercise explicit retrieval, retry after an invalid carrier response, attachment integrity, and recovery after the SMS role changes. The send controls verify Glissend's group MMS from an Android share intent and from the new-message composer. The reply control verifies the restored draft, the exact carrier recipients, and the original conversation. The photo controls cover a captioned group MMS and a direct photo without a caption.

## Release build

From the repository's Nix shell, assemble and inspect the unsigned APK.

```sh
./gradlew :app:assembleRelease :app:lintRelease
bash scripts/verify-release.sh
```

The build produces `app/build/outputs/apk/release/app-release-unsigned.apk`. To sign it with the local personal release keystore at `~/.local/share/glissend/signing/` (outside the repository) and optionally install an in-place update on an authorized device, run:

```sh
bash scripts/sign-release.sh work/releases/glissend-0.2.0.apk
bash scripts/sign-release.sh work/releases/glissend-0.2.0.apk --install <adb-serial>
```

Override defaults with `GLISSEND_KEYSTORE`, `GLISSEND_KEYSTORE_PASS`, or `GLISSEND_KEY_ALIAS` if needed. The script verifies the unsigned APK, signs without printing the password, verifies the output certificate, and writes a `.sha256` checksum file using the bare APK filename beside the APK (for release uploads and `sha256sum -c`). Preserve the signing key so future updates can install over the existing app.

For a disposable emulator with the debug build already installed, you can also sign the release APK with the checkout's development key.

```sh
sdk_tools="$ANDROID_HOME/build-tools/36.0.0"
mkdir -p work
"$sdk_tools/apksigner" sign --ks "$ANDROID_USER_HOME/debug.keystore" \
  --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android \
  --out work/glissend-release-emulator.apk app/build/outputs/apk/release/app-release-unsigned.apk
"$sdk_tools/apksigner" verify work/glissend-release-emulator.apk
adb -s emulator-5554 install -r work/glissend-release-emulator.apk
```

To measure startup and frames, use a disposable Android 16 AVD in its default portrait layout with a scrollable synthetic inbox. Use the emulator's host GPU for a hardware-rendered sample.

```sh
bash scripts/measure-release.sh emulator-5554 work/glissend-release-emulator.apk
```
