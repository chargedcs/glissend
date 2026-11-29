# Glissend

An Android messaging client with live refractive controls and local-first data handling. Glissend blends *glissando* and *send*.

## Compatibility

Glissend 0.1 supports SMS and MMS on Android 13 or later with one active SIM. Dual-SIM messaging is currently unsupported. Glissend has no in-app SIM picker, and SMS and MMS routing with two active SIMs is unverified. See [the emulator findings](docs/project.md#dual-sim-compatibility).

## Development on NixOS

From the repository root, use the pinned Nix development shell and the Gradle wrapper.

```sh
nix develop
./gradlew :app:assembleDebug :app:lintDebug
```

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
```

The debug demo uses fictional conversations and sends within app memory. Its large-text check runs at 320 dp and 200% text size, then restores the emulator's display settings. The UI and SMS tests use a disposable AVD whose name starts with `glissend-`. The SMS test covers default-role changes, receipt via the emulator console and submission via Android’s virtual modem. Debug and release builds support Android's SMS role. See [the implementation checklist](docs/project.md) and [the Liquid Glass research](docs/liquid-glass.md).

The signed release also passed [two-way SMS delivery between Cuttlefish guests](docs/project.md#peer-sms-emulator-test).

Use Contact names at the top of the inbox to show names from Android Contacts. This starts off even when Android grants Contacts access with the SMS role. Glissend reads names for visible conversations, keeps them in memory, and shows the phone number beneath the name in one-to-one conversations. The system recipient picker is available independently.

When Contact names is on, inbox search also matches saved contact names in SMS and MMS conversations. Message text and SMS phone-number search are available with either setting.

Incoming notifications show a generic label. Open one to go to its conversation. MMS downloads still require tapping Download MMS in the conversation.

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

On the first MMS download, you can enable group replies or choose Download only. Glissend can use optional Android phone-number access to identify the receiving line locally. If it cannot identify the line, use Set up group replies on the downloaded message, choose your number, and review the reply recipients before opening the group. This choice applies to the downloaded message. A direct MMS with usable address headers offers Send MMS to sender.

The trash icon in an open conversation asks before removing the current unlocked SMS and MMS history, its attachments, and the draft from the device. Messages that arrive after the confirmation opens stay in the conversation, along with locked messages. Run the deletion checks on a disposable AVD with synthetic history.

To remove one unlocked message, open its three-dot menu, choose Delete message, and confirm the preview. Other messages and the draft stay in the conversation.

## Release build

From the repository's Nix shell, assemble and inspect the unsigned APK.

```sh
./gradlew :app:assembleRelease :app:lintRelease
bash scripts/verify-release.sh
```

For a disposable emulator with the debug build already installed, you can sign the release APK with the checkout's development key. Use a separately managed signing key for distribution.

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

## License

Glissend is licensed under [Apache 2.0](LICENSE). The APK includes the [Inter SIL Open Font License](app/src/main/assets/licenses/Inter-OFL.txt) and the [AOSP and Haze notices](app/src/main/assets/licenses/Third-party.txt).
