# Glissend implementation

Glissend pairs glissando with send. It is a proposed one-word app name and has not had formal trademark clearance. The interface uses ink, silver-blue and sea-glass accents, a scannable inbox and floating glass controls. Compose and search remain reachable by touch, keyboard and screen reader.

- [x] Research optics, animation, licenses, public visual references, source code and published release cadence. See [Liquid Glass research](liquid-glass.md).
- [x] Build an Android 13+ Kotlin and Compose app with a pinned Nix shell and isolated Android Emulator. Confirm AGP and Android SDK compatibility, assemble and lint.
- [ ] Verify the Glass renderer on synthetic moving content. Add original light/dark inbox, conversation and composer chrome, Inter typography, elastic touch and a coherent compose transition. Verify scrolling, layout, motion, contrast and accessibility in the emulator before committing.
- [x] Exercise SMS-role absence, assignment and removal on a disposable emulator. Read inbox/thread history from the system provider on a worker and clear sensitive presentation state when the role is lost.
- [x] Receive and persist an inbound SMS from the emulator console. Submit single-part and multipart outbound SMS and reconcile the saved row from every modem callback.
- [ ] Verify peer delivery, failure callbacks, multi-SIM choices and complete default SMS entry points. Add bounded provider paging, history search, durable drafts, contact names and safe deletion.
- [ ] Handle MMS in the SMS role, including WAP push, text attachments, group addressing and carrier-bound send/download. Complete only after representative emulator fixtures pass. Keep external transport within Android telephony and keep incoming media local.
- [ ] Verify the merged manifest, release build, consent and loss-of-role behavior, offline startup, performance baselines, release notices and reproducible testing documentation. No physical phone required.

## Implementation structure

One Android module. Keep `ui` limited to the authored screens, glass and theme, and `sms` to Android role, provider and transport code. The platform provider owns carrier message history. Use app-local state only for private preferences, drafts and durable send bookkeeping where needed. Incoming and outgoing transport use Android telephony with explicitly scoped intents. Persist send requests before transmitting, track parts, and avoid automatically resending a message whose outcome is unknown.

Use [Android Telephony](https://developer.android.com/reference/android/provider/Telephony), [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager), and the [two-emulator SMS flow](https://developer.android.com/studio/run/emulator-networking-voice). Android grants the SMS role through user consent. Platform APIs also require a protected WAP receiver and respond-via-message service for role eligibility. Treat that as an integration requirement even when verifying SMS separately. SMS privacy here means local app data handling. SMS itself is carried by the mobile network.

## Verified so far

Read the Haze 2.1.0 source and Android captures. Verified the release POM, AGP 9.5.0 and the Kotlin 2.4.21 plugin resolve at their authoritative repositories. The host exposes KVM outside the read-only sandbox. App and emulator checks are pending.

The initial inbox and composer demo passed `scripts/smoke-ui.sh emulator-5554` on an API 36 KVM emulator using SwiftShader. Reviewed screenshots in dark and light. The list visibly refracts under the floating controls. The light dock shows a clipped shadow and SwiftShader's first draw took several seconds on this host. Animation frame checks, accessibility stress tests and performance tuning remain open.

The debug role preview passed `scripts/smoke-sms.sh emulator-5554` with Android API 36 and Emulator 37.3.9. The app displayed an injected incoming SMS after a process restart and cleared the inbox when its role was removed. The virtual modem reported success for one-part and multipart submissions. A second emulator did not receive the outgoing SMS with its port or full simulated number. Legacy modem mode also failed console-to-app receipt on this Android image. These results establish app-to-modem submission and independent modem-to-app receipt. End-to-end peer delivery is still open.

With host OpenGL on an AMD Radeon RX 7600, the debug inbox took eight 390 ms swipes during one API 36 sample. Android gfxinfo recorded 198 frames, 1 janky frame, and 16 ms P95 frame duration. This is a first emulator baseline. The app needs repeated release-like startup, scroll and composer measurements.

The debug and unsigned release variants build and debug lint passes. Release intentionally cannot claim the default SMS role while MMS is incomplete. The debug build declares SMS permissions and omits Internet access, notification bodies, Recents screenshots, app-data cloud backup and device transfer. Android's carrier transport governs SMS delivery.

A second host-GPU run verified the large title scrolls out while the glass brand bar stays pinned. The spring-sized composer and normal inbox walkthrough passed in light mode and with font scale 1.45 and animator scale zero. The updated eight-swipe run again reported 198 frames, 1 janky frame and 16 ms P95. Android reported 492–529 ms initial-display times over four debug launches on this emulator.
