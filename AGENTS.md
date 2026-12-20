# Glissend

Glissend is an original, privacy-first Android text messaging client with live refractive controls. Start with [the development guide](docs/development.md), [the Liquid Glass research](docs/liquid-glass.md) and [the implementation checklist](docs/project.md). Keep the checklist and latest verified commands current before handing off.

- Work on `master`. Commit only verified features, with both author and committer set to `Gemini <200291788+gemini-code-assist@users.noreply.github.com>` for the commit. Leave global Git identity alone.
- Keep SDKs, Gradle caches, emulator state, samples, traces, and third-party reference captures local. Run `nix develop` from the Git checkout so ignored local artifacts stay out of the flake input. Use the shell without installing packages systemwide or changing NixOS configuration.
- Keep release signing keys and passwords outside the repository. The local personal release keystore lives at `~/.local/share/glissend/signing/` (`glissend-release.p12` and `password`); use `bash scripts/sign-release.sh [out.apk] [--install <serial>]` from `nix develop` when updating an authorized device, and never print or store signing secrets in the repository. Publish only emulator screenshots with fictional messages.
- Use only disposable emulators and synthetic messages for testing. Every ADB command must use an explicit emulator serial. Do not connect or access a physical phone unless the user explicitly asks to try the app and authorizes that session.
- Use the [Cuttlefish peer test](docs/project.md#peer-sms-emulator-test) to verify round-trip SMS between two guests. The test uses an isolated container and an SMS-only modem relay.
- Use `scripts/smoke-mms-carrier.sh` on a disposable Android 13 AVD for the loopback stock MMS send and download control. Its carrier settings are restored after the test.
- For conversation UI changes, use the timestamp, scroll, avatar, and individual deletion fixtures in the development guide. Keep contact photos under the Android Contacts permission and group photos in app-private storage.
- For settings changes, run the settings and contact fixtures. Keep appearance and contact preferences on the device and preserve the default green palette.
- Debug and release use the same protected SMS/MMS transport. Keep demo mode debug-only and rerun the release APK check and carrier fixtures after changes to role components.
- Keep the Android app small. Use the system telephony provider as the source of truth, and scope glass rendering to the current in-app backdrop. Never log message contents, recipients, drafts, or raw PDUs. No analytics, accounts, network access, or app cloud backup.
- Use original layouts, iconography, and assets. Glissend’s original code uses the [Unlicense](UNLICENSE). Preserve third-party licences and notices in source and in the APK. Pin the glass renderer and check upstream releases when updating.
