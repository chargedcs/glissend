# Glissend

An Android messaging client with live refractive controls and local-first data handling. Glissend blends *glissando* and *send*.

## Development on NixOS

The app targets Android 13 and later. From the repository root, use the pinned Nix development shell and the Gradle wrapper.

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

Run from the development shell with the emulator booted.

```sh
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
scripts/smoke-ui.sh emulator-5554
```

The demo uses fictional conversations and sends within app memory. See [the implementation checklist](docs/project.md) for current SMS support and [the Liquid Glass research](docs/liquid-glass.md) for the renderer and design decisions.

## License

Apache-2.0. The bundled Inter font has its own [SIL Open Font License](docs/inter-OFL.txt).
