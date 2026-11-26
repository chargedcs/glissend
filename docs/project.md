# Glissend implementation

Glissend pairs glissando with send. It is a proposed one-word app name and has not had formal trademark clearance. The interface uses ink, silver-blue and sea-glass accents, a scannable inbox and floating glass controls. Compose and search remain reachable by touch, keyboard and screen reader.

- [x] Research optics, animation, licenses, public visual references, source code and published release cadence. See [Liquid Glass research](liquid-glass.md).
- [x] Build an Android 13+ Kotlin and Compose app with a pinned Nix shell and isolated Android Emulator. Confirm AGP and Android SDK compatibility, assemble and lint.
- [x] Build original light/dark inbox, conversation and composer chrome using Inter, live edge refraction, touch response and a spring-sized composer. Exercise scrolling, enlarged type and zero animation scale in the emulator.
- [ ] Finish the visual release gate with frame comparisons, contrast and accessibility checks at narrower sizes, and representative release-like measurements.
- [x] Exercise SMS-role absence, assignment and removal on a disposable emulator. Read inbox/thread history from the system provider on a worker and clear sensitive presentation state when the role is lost.
- [x] Receive and persist an inbound SMS from the emulator console. Submit single-part and multipart outbound SMS and reconcile the saved row from every modem callback.
- [x] Search full SMS history by message text or address. Load conversations in groups of 60 and thread history in groups of 100. Verify a failed virtual-radio submission remains visible.
- [x] Persist drafts entered from the inbox and from existing threads in app-private storage.
- [x] Choose an SMS recipient through the system picker with access to the selected phone number only.
- [x] Read and search stored MMS text, display group recipients and attachment counts, and update unread state in Android’s provider.
- [x] Persist protected WAP notices in the Android provider, deduplicate delivery and surface an unread MMS notice without fetching its content.
- [ ] Verify peer delivery and multi-SIM choices. Complete default SMS entry points, contact names and safe deletion.
- [ ] Handle MMS in the SMS role, including WAP push, text attachments, group addressing and carrier-bound send/download. Complete only after representative emulator fixtures pass. Keep external transport within Android telephony and keep incoming media local.
- [ ] Finish release verification across API levels, including manifest, offline startup, carrier fixtures, distribution notices and reproducible tests. No physical phone required.

## Implementation structure

One Android module. Keep `ui` limited to the authored screens, glass and theme, and `sms` to Android role, provider and transport code. The platform provider owns carrier message history. Use app-local state only for private preferences, drafts and durable send bookkeeping where needed. Incoming and outgoing transport use Android telephony with explicitly scoped intents. Persist send requests before transmitting, track parts, and avoid automatically resending a message whose outcome is unknown.

Use [Android Telephony](https://developer.android.com/reference/android/provider/Telephony), [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager), and the [two-emulator SMS flow](https://developer.android.com/studio/run/emulator-networking-voice). Android grants the SMS role through user consent. Platform APIs also require a protected WAP receiver and respond-via-message service for role eligibility. Treat that as an integration requirement even when verifying SMS separately. SMS privacy here means local app data handling. SMS itself is carried by the mobile network.

## Current verification

- The API 36 SwiftShader emulator passed `scripts/smoke-ui.sh emulator-5554`. A host-OpenGL emulator on the Radeon RX 7600 also passed the compose flow at default settings and at font scale 1.45 with animations disabled. Reviewed light and dark captures. The brand bar stays pinned as the title scrolls away, and the list bends under the floating controls.
- Two host-OpenGL eight-swipe samples each reported 198 frames, one janky frame and 16 ms P95. Android reported 492–529 ms initial display over four debug launches during the UI milestone. SwiftShader had much slower first-draw behavior. These are emulator baselines for the demo inbox.
- The API 36 SMS test verified persistent console-injected receipt, unread state when receipt happens while a conversation is backgrounded, and message-specific single- and multipart send settlement. The unread regression reproduced on the earlier APK and passed after the lifecycle fix. It also verified role removal without explicitly force-stopping the activity. On the second emulator, canceling the actual Android consent dialog left the inbox gated. A queued SENDTO kept the active draft and was consumed once.
- Virtual-modem acceptance is verified. The peer did not receive an outgoing text addressed to its port or full simulated number. Legacy modem mode also failed console-to-app receipt with this image. Successful peer delivery and replay of saved outcomes after a provider failure need independent checks.
- Debug and unsigned release variants build offline and debug lint passes. The debug manifest grants SMS role eligibility and declares no Internet permission. Release excludes the WAP receiver and SMS permissions while MMS is incomplete. Notification previews are generic, Recents screenshots are disabled, and the app excludes its private data from Android backup and device transfer.

The tagged Gradle wrapper JAR and distribution checksums match Gradle's official 9.8.2 values. [Gradle release checksums](https://gradle.org/release-checksums/)

The provider-backed history regression found an older text whose preview had been replaced by a newer text. The older APK failed that test. Two synthetic paging fixtures verified that the first 60 conversations and first 100 messages can expand to reveal older records. A separate airplane-mode sample verified that an actual negative modem callback leaves the outbound message visible as Send failed.

The UI and SMS smoke scripts passed on Android 13 (API 33) using the pinned `emulator-sdk-33` output. The API 33 sender's modem accepted the peer-addressed message, but the receiving emulator did not display it. Peer routing remains unverified on both tested Android generations.

The Android 16 `scripts/smoke-drafts.sh emulator-5556` check reproduced draft loss on the previous APK. It passed with local new-message and reply drafts, including reopening after process restart and clearing a draft after send. The SMS suite passed again. Shared SENDTO drafts remain separate in memory and do not replace saved local drafts.

The Android 16 contact-picker smoke test covers cancellation and choosing a synthetic number from the system Contacts app. The APK declares neither contacts nor Internet permissions. Glissend copies the selected number into the editable recipient field. Debug and unsigned release assemblies, debug lint, and the Android 16 SMS smoke suite passed with the picker installed.

A control using stock Android Messaging on both Android 13 emulators reproduced the peer-routing failure. The virtual radio returned a successful SEND_SMS result for the peer's console port, and the peer inbox remained empty. Use separate virtual modem submission and console-injected receipt tests until peer routing works. [Android's documented emulator SMS flow](https://developer.android.com/studio/run/emulator-networking-voice)

The Android 13 simulated T-Mobile carrier ships with MMS disabled. The stock control in `scripts/smoke-mms-carrier.sh emulator-5560` temporarily enables carrier MMS and points that one emulator's APN at a host-loopback MMSC. Android's cellular MMS service posts the group text with both synthetic recipients, consumes the matching carrier confirmation, and exposes the assigned message ID in the Sent provider. The fixture restores the APN and the disabled setting on exit. This verifies the outbound carrier test path for later Glissend integration. [Android MMS API](https://developer.android.com/reference/android/telephony/SmsManager) · [Emulator loopback address](https://developer.android.com/studio/run/emulator-networking-address)

Glissend still needs content staging, send outcomes and user-triggered MMS download/persistence. The AOSP telephony codec is a candidate for parsing and composing PDUs. Its current maintenance includes bounds and nesting fixes that aren't present in the archived Klinker parser. Keep the app free of an Internet permission and use Android's subscription-scoped MMS service for transport. [AOSP codec fix](https://android.googlesource.com/platform/frameworks/base/+/1c37e9ef69ea9e3768e0c70423fc72383abc2226) · [Android MMS service](https://android.googlesource.com/platform/packages/services/Mms/)

The Android 13 MMS history smoke test opens the stock group fixture in Glissend and searches for its saved body. A second, older synthetic incoming row with text and an attachment verifies that the inbox still marks the thread unread when its newest message is outgoing. Viewing the thread sets read and seen in Android's provider. Pure MMS threads display history with no composer during this milestone. The Android 16 SMS and demo UI suites passed with the merged history build.

The same Android 13 carrier fixture now verifies inbound MMS using the emulator's SMS framework injection hook. The stock app received a synthetic WAP notification, fetched its text through Android's MMS service, and stored it in the Inbox provider. Emulator 37.3.9 accepted the raw console command but delivered neither a raw text PDU nor the raw WAP PDU on this image. The framework hook is packaged only as a disposable test helper. [AOSP SMS injection entry point](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/telephony/java/com/android/internal/telephony/ISms.aidl) · [OMA MMS encapsulation specification](https://www.openmobilealliance.org/release/MMS/V1_3-20110511-C/OMA-TS-MMS-ENC-V1_3-20080128-C.pdf)

The Android 13 debug flow accepts the framework-injected MMS notice under the SMS role. The emulator verified one persistent provider row after replaying the same transaction, a pending notice after restarting Glissend, and zero retrieval requests. Debug and unsigned release builds and debug lint passed. The codec is pinned and used only in the debug variant during MMS integration. [Codec provenance](../app/src/debug/java/dev/glissend/mms/codec/README.md)
