# Glissend implementation

Glissend pairs glissando with send. It is a proposed one-word app name and has not had formal trademark clearance. The interface uses ink, silver-blue and sea-glass accents, a scannable inbox and floating glass controls. Compose and search remain reachable by touch, keyboard and screen reader.

- [x] Research optics, animation, licences, public visual references, source code and published release cadence. See [Liquid Glass research](liquid-glass.md).
- [x] Build an Android 13+ Kotlin and Compose app with a pinned Nix shell and isolated Android Emulator. Confirm AGP and Android SDK compatibility, assemble and lint.
- [x] Build original light/dark inbox, conversation and composer chrome using Inter, live edge refraction, touch response and a spring-sized composer. Exercise scrolling, enlarged type and zero animation scale in the emulator.
- [x] Keep inbox, search, and SMS composition usable in a 320 dp viewport at 200% text size.
- [x] Measure startup, inbox scrolling, and composer motion on a signed release. Shrink unused code and resources.
- [x] Compare live refraction with a flat control. Verify legible dock text over scrolling content, press and composer transitions, and reduced motion.
- [x] Exercise SMS-role absence, assignment and removal on a disposable emulator. Read inbox/thread history from the system provider on a worker and clear sensitive presentation state when the role is lost.
- [x] Receive and persist an inbound SMS from the emulator console. Submit single-part and multipart outbound SMS and reconcile the saved row from every modem callback.
- [x] Search full SMS history by message text or address. Load conversations in groups of 60 and thread history in groups of 100. Verify a failed virtual-radio submission remains visible.
- [x] Persist drafts entered from the inbox and from existing threads in app-private storage.
- [x] Choose an SMS recipient through the system picker with access to the selected phone number only.
- [x] Read and search stored MMS text, display group recipients and attachment counts, and update unread state in Android’s provider.
- [x] Persist protected WAP notices in the Android provider, deduplicate delivery and surface an unread MMS notice without fetching its content.
- [x] Download single-sender MMS on demand and persist its text and attachments, including retry and recovery after role loss.
- [x] Preview received images in the conversation and open them in an accessible local viewer.
- [x] Submit text-only outbound MMS to multiple recipients and persist the carrier result.
- [x] Reply to existing MMS groups using the Android thread’s saved recipients and restore group reply drafts after restart.
- [x] Pick and remove a photo in the MMS composer, retain it in a draft, and send it with or without a caption.
- [x] Open downloaded group MMS in the matching conversation when the receiving line is known. Verify exact reply recipients, the receiving subscription and persisted history after restart.
- [x] Reply to standalone direct MMS when the saved address headers identify the sender and a single destination.
- [x] Confirm group membership from saved recipient headers when Android cannot supply the receiving number or phone-number access is declined.
- [x] Delete a confirmed conversation's unlocked SMS and MMS history, including downloaded attachments and its app draft. Preserve locked messages and later arrivals.
- [x] Delete an individual unlocked SMS or MMS from its message menu while preserving other messages and the draft.
- [x] Show optional local contact names in the inbox and thread header. Keep numeric routing and the system recipient picker independent.
- [x] Show Android contact photos with Contacts permission, and keep custom group photos on this device.
- [x] Group consecutive messages by minute, give conversations an animated entry and exit, and use glass styling for message actions.
- [x] Search SMS and MMS conversations by opted-in contact name across stored history, including group participants.
- [x] Route private SMS and MMS notification taps to the matching conversation.
- [x] Verify that a text reply sent from Android's incoming-call screen appears once in Glissend's conversation.
- [x] Verify peer SMS receipt in both directions using two disposable Cuttlefish guests.
- [x] Keep an unsent SMS draft when Android has no default SMS subscription. Verify one send after restoring it.
- [x] Enable protected SMS and MMS entry points in the release APK. Verify WAP notice persistence, attachment download, group addressing and carrier-bound send and reply on a disposable Android emulator.
- [x] Verify release role consent, offline startup and saved history, the APK manifest and notices, and a repeat offline build.

- [x] Move navigation to a floating refractive glass bottom dock with Chats, Contacts, Settings, and a detached Search orb that expands smoothly across the full dock width, including hover, drag-scrub, velocity stretch, and chromatic dispersion.
- [x] Apply the full Android dynamic wallpaper colour scheme (including the ambient background glows) when Wallpaper theme is enabled in Settings.
- [x] Post incoming SMS and MMS notifications on a high-importance `incoming_messages` channel with messaging-style unlocked previews, sender attribution, and private lock-screen redaction.
- [x] Provide a Contacts dock tab that lists Android contacts alphabetically and opens either an existing conversation or a ready-to-send thread, plus a Settings dock tab replacing the modal settings dialogue.
- [x] Open a Conversation Profile screen when tapping the conversation header title, with local group renaming and group photo management, Android contact editor launch for single contacts, and refractive glass tabs for Links, Media, Pinned messages, and per-chat Wallpaper.
- [x] Replace the per-message three-dots menu with a long-press refractive glass reaction and action overlay supporting bi-directional SMS/RCS reaction fallbacks, local message pinning, copying, and deletion.
- [x] Add a single-person Call menu in the conversation header launching Android's dialler, render inline chat photos with natural aspect ratios and fanned multi-photo stacks, and open images in an edge-to-edge full-screen viewer with clear glass overlay controls.

## Implementation structure

One Android module. Keep `ui` limited to the authored screens, glass and theme, and `sms` to Android role, provider and transport code. The platform provider owns carrier message history. Use app-local state only for private preferences, drafts and durable send bookkeeping where needed. Incoming and outgoing transport use Android telephony with explicitly scoped intents. Persist send requests before transmitting, track parts, and avoid automatically resending a message whose outcome is unknown.

Use [Android Telephony](https://developer.android.com/reference/android/provider/Telephony), [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager), and the [two-emulator SMS flow](https://developer.android.com/studio/run/emulator-networking-voice). Android grants the SMS role through user consent. Platform APIs also require a protected WAP receiver and respond-via-message service for role eligibility. Treat that as an integration requirement even when verifying SMS separately. SMS privacy here means local app data handling. SMS itself is carried by the mobile network.

## Current verification

- The API 36 SwiftShader emulator passed `scripts/smoke-ui.sh emulator-5554`. A host-OpenGL emulator on the Radeon RX 7600 also passed the compose flow at default settings and at font scale 1.45 with animations disabled. Reviewed light and dark captures. The brand bar stays pinned as the title scrolls away, and the list bends under the floating controls.
- `scripts/smoke-ui.sh SERIAL --large-text` checks the compact layout at 320 dp and 200% text size. The original Search label wrapped a letter per line, and UI automation could no longer find the control by its label. Android 13 and 16 can now open Search, filter the seeded inbox, reach a conversation, and compose and send a demo text. The compact inbox puts timestamps below previews, and conversation headings can wrap. The Android 16 run covers both themes and the default layout. The Android 13 SMS smoke test at the same size covers provider-backed receipt, role changes, and modem acceptance of single-part and multipart SMS. Debug and unsigned release builds and debug lint passed offline.
- Android 16 captures show the large-text composer above the soft keyboard in both themes. Six background samples across the settled Search dock gave minimum contrast ratios of 5.11:1 in light mode and 4.52:1 in dark mode against the configured Search foreground. This is a spot check of one backdrop in each theme. The later frame-by-frame check covers motion. [WCAG contrast calculation](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)
- Two host-OpenGL eight-swipe samples each reported 198 frames, one janky frame and 16 ms P95. Android reported 492–529 ms initial display over four debug launches during the UI milestone. SwiftShader had much slower first-draw behaviour. These are emulator baselines for the demo inbox.
- The API 36 SMS test verified persistent console-injected receipt, unread state when receipt happens while a conversation is backgrounded, and message-specific single- and multipart send settlement. The unread regression reproduced on the earlier APK and passed after the lifecycle fix. It also verified role removal without explicitly force-stopping the activity. On the second emulator, cancelling the actual Android consent dialogue left the inbox gated. A queued SENDTO kept the active draft and was consumed once.
- The Android Studio emulator verified outbound virtual-modem acceptance. Its legacy modem mode also failed console-to-app receipt with this image. The Cuttlefish test later verified peer delivery. Replay of saved outcomes after a provider failure still needs a dedicated fault-injection check.
- Debug and release share Android SMS-role integration. Android controls the display of sensitive SMS previews, Recents screenshots are disabled, and the app excludes its private data from Android backup and device transfer. The release APK check rejects an Internet permission, unexpected exports and permissions, missing entry-point protection, absent licence notices, or a debuggable manifest.

The tagged Gradle wrapper JAR and distribution checksums match Gradle's official 9.8.2 values. [Gradle release checksums](https://gradle.org/release-checksums/)

The provider-backed history regression found an older text whose preview had been replaced by a newer text. The older APK failed that test. Two synthetic paging fixtures verified that the first 60 conversations and first 100 messages can expand to reveal older records. A separate airplane-mode sample verified that an actual negative modem callback leaves the outbound message visible as Send failed.

The UI and SMS smoke scripts passed on Android 13 (API 33) using the pinned `emulator-sdk-33` output. The API 33 sender's modem accepted the peer-addressed message, but the receiving emulator did not display it. Peer routing remains unverified on both tested Android generations.

The Android 16 `scripts/smoke-drafts.sh emulator-5556` check reproduced draft loss on the previous APK. It passed with local new-message and reply drafts, including reopening after process restart and clearing a draft after send. The SMS suite passed again. Shared SENDTO drafts remain separate in memory and do not replace saved local drafts.

The Android 16 contact-picker smoke test covers cancellation and choosing a synthetic number from the system Contacts app. The picker runs independently of the optional name-display setting and gives Glissend access to the selected number for the editable recipient field. Debug and unsigned release assemblies, debug lint, and the Android 16 SMS smoke suite passed with the picker installed.

A control using stock Android Messaging on both Android 13 emulators reproduced the peer-routing failure. The virtual radio returned a successful SEND_SMS result for the peer's console port, and the peer inbox remained empty. [Android's documented emulator SMS flow](https://developer.android.com/studio/run/emulator-networking-voice)

A follow-up on Emulator 37.3.9 used Android 13 stock Messaging with explicit simulator modem ports. A stock send to the receiving modem port settled as Sent. A connection trace showed the sender reach the intended host loopback port, but a listener inspecting only the frame length saw an empty SMS payload. Forwarding the unmodified frame to the receiving emulator's host modem produced no Inbox row. The observed failure is upstream of the messaging app. The emulator source reads a host ID for remote messages, and the modem PDU builder returns an empty payload when the host ID is not four digits. The [Cuttlefish peer test](#peer-sms-emulator-test) provides a working pairing. [Emulator modem configuration](https://android.googlesource.com/platform/external/qemu/+/emu-master-dev/android/third_party/modem-simulator/emulator_config.cpp#49) · [Remote SMS PDU construction](https://android.googlesource.com/device/google/cuttlefish/+/refs/heads/main/host/commands/modem_simulator/pdu_parser.cpp#187)

On the signed Android 13 release, clearing the default SMS subscription showed the Android Settings guidance in the composer and created no queued provider row. Glissend retained the draft through a reboot. With the original simulated subscription restored, retrying produced exactly one Sent row on that subscription. Repeat with `bash scripts/smoke-sms-default-sim.sh emulator-5560`. This control uses one active simulated SIM.

The Android 13 simulated T-Mobile carrier ships with MMS disabled. The stock control in `scripts/smoke-mms-carrier.sh emulator-5560` temporarily enables carrier MMS and points that one emulator's APN at a host-loopback MMSC. Android's cellular MMS service posts the group text with both synthetic recipients, consumes the matching carrier confirmation, and exposes the assigned message ID in the Sent provider. The fixture restores the APN and the disabled setting on exit. This verifies the outbound carrier test path for later Glissend integration. [Android MMS API](https://developer.android.com/reference/android/telephony/SmsManager) · [Emulator loopback address](https://developer.android.com/studio/run/emulator-networking-address)

Glissend still needs to establish inbound group membership from the downloaded MMS. The app uses a pinned copy of the AOSP telephony codec for parsing and composing PDUs. Its current maintenance includes bounds and nesting fixes that aren't present in the archived Klinker parser. Keep the app free of an Internet permission and use Android's subscription-scoped MMS service for transport. [AOSP codec fix](https://android.googlesource.com/platform/frameworks/base/+/1c37e9ef69ea9e3768e0c70423fc72383abc2226) · [Android MMS service](https://android.googlesource.com/platform/packages/services/Mms/)

The Android 13 MMS history smoke test opens the stock group fixture in Glissend and searches for its saved body. A second, older synthetic incoming row with text and an attachment verifies that the inbox still marks the thread unread when its newest message is outgoing. Viewing the thread sets read and seen in Android's provider. At that milestone, pure MMS threads displayed history only. The Android 16 SMS and demo UI suites passed with the merged history build.

The same Android 13 carrier fixture now verifies inbound MMS using the emulator's SMS framework injection hook. The stock app received a synthetic WAP notification, fetched its text through Android's MMS service, and stored it in the Inbox provider. Emulator 37.3.9 accepted the raw console command but delivered neither a raw text PDU nor the raw WAP PDU on this image. The framework hook is packaged only as a disposable test helper. [AOSP SMS injection entry point](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/telephony/java/com/android/internal/telephony/ISms.aidl) · [OMA MMS encapsulation specification](https://www.openmobilealliance.org/release/MMS/V1_3-20110511-C/OMA-TS-MMS-ENC-V1_3-20080128-C.pdf)

The Android 13 debug flow accepts the framework-injected MMS notice under the SMS role. The emulator verified one persistent provider row after replaying the same transaction, a pending notice after restarting Glissend, and zero retrieval requests. The pinned codec was subsequently promoted into the shared build. [Codec provenance](../app/src/main/java/dev/glissend/mms/codec/README.md)

The Android 13 Glissend download test verified that a tap initiates carrier retrieval for the notice's subscription. A malformed synthetic response leaves the notice retryable. The next response stores text and a PNG in Android's provider, with an exact image checksum after restart. The acknowledgement identifies the retrieval response's transaction and suppresses delivery reports. A separate delayed response test revoked Glissend's role during the request. A tap after restoring the role recovered the bounded private payload without making a second GET. Inbound group membership, multi-attachment coverage and the alternate carrier-configured acknowledgement route remain open. [Android MMS download API](https://developer.android.com/reference/android/telephony/SmsManager) · [AOSP acknowledgement routing](https://android.googlesource.com/platform/packages/apps/Messaging/+/refs/heads/main/src/com/android/messaging/sms/MmsSender.java#120)

The Android 13 image smoke test failed on the previous APK and passed with the thumbnail and local viewer. The viewer decodes provider-backed images off the UI thread with bounded output dimensions and two concurrent decodes. Debug and unsigned release builds and debug lint passed. [Android ImageDecoder](https://developer.android.com/reference/android/graphics/ImageDecoder)

Glissend's Android 13 carrier tests now send group MMS text. The earlier APK could not open the MMS share intent. The updated build sends it to both synthetic recipients and stores the matching carrier confirmation in Android's Sent provider. A separate case creates the group in Glissend's composer and verifies that a carrier rejection remains visible after process restart. Confirmed submissions use the platform's subscription-scoped transport. Group replies were pending in this milestone. [Android MMS send API](https://developer.android.com/reference/android/telephony/SmsManager#sendMultimediaMessage(android.content.Context,android.net.Uri,java.lang.String,android.os.Bundle,android.app.PendingIntent))

The Android 13 photo controls verify selecting and removing a synthetic photo, retaining it across a process restart, rotating with the picker open, and sending a captioned group photo or a direct photo without a caption. The carrier and provider JPEG checksums match and the image opens in Glissend's viewer. Direct photo conversations keep the reply composer. Photo preparation bounds decode size and re-encodes the selected image as JPEG within the carrier limit. The APK has no media library or Internet permission. [Android Photo Picker](https://developer.android.com/training/data-storage/shared/photo-picker)

The Android 13 group reply test starts from a stock group message. Glissend restores the draft by conversation ID after restart, and the carrier fixture verifies the exact recipient set and returns a distinct confirmation for the reply. Android stores the two messages in the same conversation. Searching for an older incoming message in that thread retains the group composer. Both SMS and MMS replies check that the resolved recipient set belongs to the open conversation before submitting. [AOSP thread recipient lookup](https://android.googlesource.com/platform/packages/apps/Messaging/+/master/src/com/android/messaging/sms/MmsUtils.java#722)

The Android 13 incoming group control starts without phone-number permission and grants it through Android's consent dialogue. The received carrier fixture contains two To addresses and one Cc address. The app stores all original headers in Android's provider, opens the group after download, and replies only to the three other participants. Android stores both messages under the same conversation and subscription. The group and downloaded image survive restart. The Download only control verifies that the message and image stay in the sender conversation and the group composer stays unavailable. SIM lookup stays local and requires Android permission. Both controls use one SIM. [Android subscription number API](https://developer.android.com/reference/android/telephony/SubscriptionManager#getPhoneNumber(int))

At this milestone, the Android 13 carrier suite passed both incoming-group commands, `--download`, `--role-loss` and `--reply`. The same APK passed `scripts/smoke-sms.sh emulator-5554` and `scripts/smoke-ui.sh emulator-5554` on Android 16. A privileged fixture on Android 13 also called the protected `RESPOND_VIA_MESSAGE` service with a synthetic recipient. Android persisted exactly one Sent SMS after the virtual modem callback.

The Android 13 `--incoming-direct` control reproduces the missing composer on the previous APK. The updated app offers Send MMS to sender after download, the carrier accepts exactly one recipient, and Android stores the reply in the same thread with the receiving subscription. Restarting Glissend preserves the reply option. The direct composer requires a matching From address and one well-formed destination in the saved To and Cc headers. Messages with incomplete address data remain readable. The carrier test uses one simulated SIM. [OMA MMS retrieval headers](https://www.openmobilealliance.org/release/MMS/V1_3-20110511-C/OMA-TS-MMS-ENC-V1_3-20080128-C.pdf#page=26)

The direct-reply build also passed `--incoming-group` and `--incoming-group-download-only`. After moving the checkout, the offline debug and release builds, debug lint, Android 13 `--send-photo-only` and `--download`, and Android 16 `scripts/smoke-sms.sh emulator-5554` passed from the new checkout. The normal Git-backed `nix develop` shell resolves the project-local Gradle cache and emulator home. [Nix flake references](https://nix.dev/manual/nix/2.34/command-ref/new-cli/nix3-flake.html#path-like-syntax)

The Android 13 `--incoming-group-manual` control downloads without phone-number access and restarts before setup. It verifies cancellation, the exact previewed recipients, and a carrier-confirmed reply that excludes the chosen line. Both messages persist in the same group on the receiving subscription. The selection applies to that message and stays on the device. The `--incoming-group-conflict` control verifies that conflicting notice and retrieval senders leave the text and image readable without offering a reply. The same build passed `--incoming-group`, `--incoming-group-download-only`, `--incoming-direct`, `--reply`, the Android 16 UI smoke test, offline builds and debug lint. Carrier tests used one simulated SIM.

The conversation deletion fixture failed on the previous APK at the missing Delete conversation control. Android 13 and 16 now pass `bash scripts/smoke-delete.sh` with their respective emulator serials. The test verifies that cancellation preserves SMS, MMS and the draft. Confirmation removes the unlocked snapshot and per-message MMS download staging and preserves a locked SMS, a new SMS sent after Delete becomes enabled, and an unrelated conversation. Restart confirms that the old draft stays deleted. Android 13 `--delete-download` also verifies removal of a carrier-downloaded image file and its provider rows. Android 16 SMS smoke, offline debug and release builds, and debug lint passed. [Android's MMS provider file deletion](https://android.googlesource.com/platform/packages/providers/TelephonyProvider/+/master/src/com/android/providers/telephony/MmsProvider.java)

Android 13 and 16 pass the new `bash scripts/smoke-delete.sh` mode `--message`. It reproduces the missing options menu on the previous APK. The updated APK verifies cancellation, individual SMS and MMS removal, provider part and download-cache cleanup, and draft preservation after restart. It also verifies that a row locked after the confirmation opens survives, as does a replacement SMS that uses the selected row ID. Both deletion modes bind the confirmed rows to their original provider timestamps. Offline debug and release builds and debug lint passed. [Android's SMS and MMS table schemas](https://android.googlesource.com/platform/packages/providers/TelephonyProvider/+/main/src/com/android/providers/telephony/MmsSmsDatabaseHelper.java)

Android 13 and 16 passed `scripts/smoke-contacts.sh` with and without `--names`. Names start off even with a pre-granted Android Contacts permission. The fixture checks the numbered thread, opt-in, a live rename in the open header, permission revocation and regrant, and opt-out after restart. Glissend resolves visible rows and the open header by phone number on an I/O dispatcher with a bounded in-memory cache. The debug build declares read-only Contacts access, and neither variant declares Internet or Contacts write access. Offline builds and debug lint passed. [Android phone-number lookup](https://developer.android.com/reference/android/provider/ContactsContract.PhoneLookup)

Android 13 and 16 passed `scripts/smoke-contacts.sh` with `--search`. A partial contact name finds a direct SMS thread after 62 newer conversations and an MMS group that stores the contact's number in international format. Disabling names removes these results for the name query. Message text and SMS phone-number searches still work. The previous APK failed to find the SMS by name. Glissend uses Android's local directory and keeps the matching numbers in memory for the search. Offline builds and debug lint passed. [Android Contacts phone filter](https://developer.android.com/reference/android/provider/ContactsContract.CommonDataKinds.Phone#CONTENT_FILTER_URI)

Android 13 and 16 passed `bash scripts/smoke-notifications.sh`. A real SMS notification opens the conversation after a cold process launch. Two simultaneous notices open different threads on a running process, and the previous thread retains its draft. Android rejects direct external launches of the private alias. Android 13 `--notice-tap` opens the pending MMS without a retrieval request. The previous APK stopped at the inbox after a tap. The notification tap carries the provider row ID, timestamp and message type. Offline builds and debug lint passed. [Android activity aliases](https://developer.android.com/guide/topics/manifest/activity-alias-element)

The Android 13 stock Dialer quick reply produced one Sent SMS with Android Telecom as the creator while Glissend held the SMS role. The reply appeared in Glissend's inbox and opened in the matching conversation after a cold launch. Glissend keeps the separately tested protected service for system callers that delegate the quick reply to the default SMS app. Glissend has no call UI. This check used one simulated SIM. [Android Telecom quick-reply implementation](https://android.googlesource.com/platform/packages/services/Telecomm/+/refs/heads/android14-dev/src/com/android/server/telecom/RespondViaSmsManager.java#146)

To repeat on the disposable Android 13 AVD, set Glissend as the default SMS app and return to the unlocked Home screen. Run `adb -s emulator-5560 emu gsm call 2025550161`. Open the named call from the notification shade, swipe inward from the bottom-left message icon, and choose a canned reply. Open Glissend and check the new outgoing bubble. Compare the matching Sent row count before and after the test to check for duplicates. If the Dialer stops showing the incoming call after a cancelled attempt, reboot that AVD before retrying. Restore the AVD's previous SMS app when finished.

The signed non-debuggable release build passed Android 16's SMS-role consent, `scripts/smoke-sms.sh`, and `bash scripts/smoke-notifications.sh`. Sending the debug demo launch extra still showed the release role gate. Android 13 passed the carrier fixture modes `--download`, `--send`, `--incoming-group`, `--role-loss`, `--send-photo-only`, and `--notice-tap`. They cover notice deduplication, retry, persisted image bytes, group recipients and subscription, interrupted-download recovery, a picker rotation, and private navigation without an automatic fetch. With no active Android network, the release cold-started and opened a saved MMS on Android 13, and searched for and opened a stored SMS conversation on Android 16.

Both builds and lint variants passed offline. `bash scripts/verify-release.sh` rejects the old APK without SMS-role entry points and accepts the new release. The APK signature and 16 KiB alignment checks passed, and a forced offline rebuild produced an identical unsigned APK. These checks use the pinned Nix toolchain and the repository development signing key on disposable emulators. [Release build instructions](development.md#release-build)

## Release size and performance

Android's release optimizer reduced the signed APK from 27.34 MB to 3.17 MB, an 88.4% reduction. The paired test used the same Android 16 emulator, the Radeon RX 7600 host OpenGL renderer, and a synthetic inbox. Both builds used profile-guided compilation. Each sample took five process-cold launches, eight swipes, and four composer open and close cycles. [Android app optimization](https://developer.android.com/topic/performance/app-optimization/customize-which-resources-to-keep) · [Android frame metrics](https://developer.android.com/tools/dumpsys)

| Measurement | Previous release | Optimized release |
| --- | ---: | ---: |
| Median initial display | 136 ms | 132 ms |
| Inbox scroll P95 | 16 ms | 18 ms |
| Inbox scroll janky frames | 9 of 192 | 5 of 196 |
| Composer transition P95 | 16 ms | 16 ms |
| Composer transition janky frames | 8 of 176 | 8 of 176 |

The timing sample shows similar startup and rendering on this host. The software-rendered baseline was substantially slower. These are emulator measurements. [Repeat the release measurement](development.md#release-build)

The optimized signed release passed SMS and private notification tests on Android 16 and the Android 13 carrier fixtures `--download`, `--send-photo-only`, and `--notice-tap`. Release lint, APK signing, 16 KiB alignment, and the permission and licence check passed. A forced offline rebuild of the optimized unsigned APK matched byte for byte.

The visual check used a signed release in the Android 16 host-OpenGL emulator at 1080 × 2400. Synthetic messages supplied moving stripes, text, and coloured avatars beneath the dock. Aligned still captures of the same inbox at 21 dp and zero lens displacement showed the entry details bending near the glass edge. In one backdrop crop, 1,325 light-theme and 2,225 dark-theme pixels changed by more than eight RGB levels. All 2,528 solid New message foreground pixels matched in each theme.

The contrast check sampled adjacent backdrop pixels in 96 scrolling frames per theme at default text size. The original Search foreground measured as low as 4.21:1 in light mode and 3.34:1 in dark mode. The stronger foreground measured at least 10:1 in light mode and 6.49:1 in dark mode. The expanded search prompt reached at least 10:1 and 5.92:1 over 89 sampled frames per theme. The minimum New message ratios were 8.57:1 and 4.95:1. [WCAG contrast calculation](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)

Frame-stepping the dark-theme release showed the localized press highlight and the dock's spring resize. Staggering the foreground fades removed the readable overlap between Search and the composer fields in the sampled transition frames. Animation scale zero showed the settled composer without the resize transition. Switching between two synthetic threads cleared the previous thread's content. Android 13 demo smoke tests covered regular and large text. The final debug and release builds, both lint variants, and the release APK check passed offline.

## Conversation polish in 0.1.1

`scripts/smoke-thread-times.sh` checks that adjacent incoming and outgoing messages in one minute share a timestamp and that a failed send retains its status. `scripts/smoke-avatars.sh` uses a synthetic Android contact and the system photo picker to check contact photos with names off, group photo persistence after restart, and removal. With Android animation scale zero, the inbox and thread still round trip. Frame captures with motion enabled show the thread sliding over the inbox without the text from each screen blending together.

The message menu uses a tinted surface and highlight rim inside the platform popup. The individual deletion fixture passed on Android 13, including cancellation, locked and concurrently changed messages, and draft preservation. The large-text smoke test passed at 320 dp and 200% font scale.

The signed Android 13 upgrade from 0.1.0 preserved the default SMS role and existing history. The signed APK passed inbound and outbound SMS checks and sent image-only MMS through the loopback carrier. Both build variants, lint, signing, 16 KiB alignment, and release permission and licence checks passed.

## Glissend 0.1.2

- SMS notifications show the sender and text when Android allows sensitive previews. When Android hides sensitive lock-screen content, the notification says “New text message.”
- Fixed new messages slipping behind the composer in an open chat. The chat follows new messages at the bottom and keeps your place when you’re reading older messages.
- The Glissend launcher icon follows your Android accent colours when themed icons are enabled.
- The keyboard stays available after sending. “Sent” appears only on the latest message, while failure and pending statuses remain visible.
- Settings lets you switch between Glissend green and the Android wallpaper accent and control the display of contact names and photos.

### Verification

On a PIN-locked Android 13 emulator configured to hide sensitive notifications, an incoming SMS showed only “New text message.” The same notification showed the sender and text after unlocking. The SMS fixture also verified conversation routing after cold and warm launches. [Android notification visibility](https://developer.android.com/develop/ui/compose/notifications/create-notification)

The conversation follows new messages when it is already at the bottom. When the reader scrolls into older messages, the list retains its current position on incoming SMS. `scripts/smoke-thread-scroll.sh` reproduced a new bubble rendering behind the composer on 0.1.1. The fixed debug build passed incoming and outgoing SMS, an arrival while reading older history, and resumed following after returning to the bottom on Android 13 and 16.

On Android 13, the scroll fixture also covers back-to-back sends with the keyboard open, starting a conversation from New message, and removal of “Sent” when a reply becomes the newest message.

The Android 13 emulator loaded the launcher icon as an adaptive drawable, rendered its navy background and mint bubble, and tinted the monochrome layer while preserving the transparent paper-plane cutout. [Android adaptive icon guidance](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)

The Android 13 settings fixture verified that both accent choices survive a restart. Light and dark captures showed the wallpaper accent on the Settings controls and inbox accents. All settings rows and Done remained visible at 320 dp and 200% text size. [Android Material dynamic colour](https://developer.android.com/develop/ui/compose/designsystems/material3#dynamic_color)

## Dock, profile, reactions, and media update

- **Refractive glass bottom dock**: Replaced the old search-and-compose bottom bar with a floating glass capsule (`Chats`, `Contacts`, `Settings`) paired with a detached trailing `Search` orb that morphs smoothly across the full dock width when opened. The lens droplet tracks pointer hover, touch drag-scrubbing, and horizontal velocity stretch over the dock labels, with a soft bottom scroll-edge fade and frosted backing for legibility in light and dark themes.
- **Full wallpaper theme**: Switching to `Wallpaper theme` in Settings now applies Android's full dynamic dark/light colour scheme and derives the ambient background glows from the theme palette rather than keeping Glissend's teal/green glows.
- **Unlocked notification previews**: Incoming SMS and MMS notifications migrate from the legacy channel to a high-importance `incoming_messages` channel using `CATEGORY_MESSAGE` and `MessagingStyle` so unlocked heads-up previews show the sender and message text while keeping lock-screen content redacted under `VISIBILITY_PRIVATE`.
- **Contacts & Settings tabs**: Contacts lists Android directory entries sorted alphabetically and opens either the matching conversation or an empty thread ready to send. Settings replaces the modal dialogue as a full dock tab.
- **Conversation profile & Call menu**: Tapping the conversation header opens the profile screen with a group photo context menu (moved from the thread header), local group renaming, Android contact editor launch for single contacts, a single-person Call menu in the thread header, and four refractive glass tabs (`Links`, `Media`, `Pinned`, `Wallpaper`) for per-chat links, attachments, local pinned messages, and chat-specific gradient or photo wallpapers.
- **Long-press actions & reactions**: Removed the per-message three-dots button. Pressing and holding any message opens a frosted glass reaction and action overlay with quick and expanded emoji pickers, Pin/Unpin, Copy, and Delete. Outgoing and incoming SMS/RCS fallback reaction messages (for text and media) are encoded and parsed into floating glass reaction badges.
- **Inline photos & full-screen viewer**: Single inline photos preserve natural aspect ratio without a bubble frame, multi-photo messages render as a swipeable fanned stack, and tapping any photo opens an edge-to-edge full-screen viewer with pinch/double-tap zoom, vertical drag dismiss, and clear glass overlay controls.

### Verification

- Offline debug and release builds, `lintDebug`, `lintRelease`, R8 shrinking, and `bash scripts/verify-release.sh` passed with zero added permissions, the unchanged export allowlist, and packaged licences intact.
- Passed on the disposable API 36 emulator (`emulator-5554`, host GPU): `smoke-ui.sh` (default and `--large-text` at 320 dp / 200% font scale), `smoke-settings.sh`, `smoke-notifications.sh`, `smoke-sms.sh`, `smoke-contacts.sh` (picker, `--names`, `--search`), `smoke-drafts.sh`, `smoke-delete.sh` (conversation via Profile and `--message` via long-press), `smoke-thread-times.sh`, `smoke-thread-scroll.sh`, `smoke-avatars.sh`, and the new `smoke-features.sh` covering dock tabs, Contacts navigation, outgoing/incoming reactions, pinning, chat wallpaper, single-person Call menu absence on groups, and local group rename.
- Verified an unlocked heads-up notification banner visually on the Home screen showing the sender and message preview on the `incoming_messages` channel (`mImportance=4`, legacy `incoming_sms` deleted).
- Visually reviewed dark, light, scrolled dock, expanded Search, Contacts, Settings, Wallpaper theme (confirming zero green/teal background glow), thread reaction badges, long-press action overlay, profile tabs, and wallpaper swatch captures at normal font scale (`1.0`).

## Glissend 0.2.1

- **Profile pill bar**: Upgraded `GlassSegmentedTabs` into a `56.dp` floating glass capsule (`5.dp` inner inset) with a luminous gradient rim, persistent active pill capsule, and a moving refractive lens droplet across `Links`, `Media`, `Pinned`, and `Wallpaper`. Fixed the Haze self-capture issue by wrapping only the sibling `Atmosphere` backdrop behind the scrolling list.
- **Contacts editor launch**: Updated `onEditContact` to use the activity context with proper `setDataAndType(lookup, Contacts.CONTENT_ITEM_TYPE)` on `ACTION_EDIT` (falling back to `ACTION_VIEW`), and `Intents.Insert.ACTION` (falling back to `ACTION_INSERT_OR_EDIT`) for unsaved numbers. `ContactNames.contactLookupUri` now prefers `PhoneLookup.CONTACT_ID`, and launch failures surface directly inside the profile header.
- **Settings About section**: Added an `About` card at the bottom of Settings displaying `Glissend 0.2.1`, the Unlicense / third-party notices summary, and a clickable `Source code` row opening `https://github.com/chargedcs/glissend`.
- **Consistent top bar alignment**: Locked the main top bar row to `heightIn(min = 49.dp)` and animated the Compose orb inside its slot with `AnimatedVisibility` so the `Glissend` pill keeps identical vertical bounds across `Chats`, `Contacts`, and `Settings`.
- **Frosted & Liquid glass toggle**: Added a persisted `Glass style` setting switching in place between `Liquid glass` (clear edge refraction and chromatic dispersion) and `Frosted glass` (velvety satin blur with animated surface backing and softer rims).
- **Motion & tactile polish**: Added choreographed enter/exit animations, staggered emoji entrance, elastic press bounce, and `HapticFeedbackType.LongPress` feedback on the long-press reaction/action overlay, plus tactile spring press scaling on dock controls, rows, settings items, and composer actions. Animated theme colour transitions, inline photo/error reveals, and spring-backed full-screen image zoom/drag snap-back.
- **Crisp high-resolution avatars**: Preferred `PHOTO_URI` (falling back to `PHOTO_THUMBNAIL_URI`) for Android contact photos and notification senders, raised cached group avatar size from `160 px` to `384 px`, and enabled `FilterQuality.High` on avatar and wallpaper images.
- **Scroll-edge scrim refinement**: Moved top and bottom scroll-edge gradients inside `hazeSource(haze)` so glass controls sample the faded backdrop without garbled glyph refraction or row slicing against the expanded search bar and keyboard edge.

### Verification

- Offline debug and release builds, `lintDebug`, `lintRelease`, R8 shrinking, and `bash scripts/verify-release.sh` passed with zero added permissions, the unchanged export allowlist, and packaged licence notices intact.
- Passed on the disposable API 36 emulator (`emulator-5554`, host GPU): `smoke-ui.sh` (default and `--large-text` at 320 dp / 200% font scale), `smoke-settings.sh` (updated to verify `Glass style` persistence and the `About` card), `smoke-avatars.sh` (updated to verify `384 × 384` group photos), `smoke-delete.sh --message`, and `smoke-features.sh`.
- Verified pixel-identical `Glissend` pill bounds across `Chats`, `Contacts`, and `Settings` (`[176, 221, 348, 272]`).
- Verified Android Contacts editor launches cleanly inside Glissend's task stack (`com.android.contacts/.activities.ContactEditorActivity`) for both a saved synthetic contact and an unsaved phone number.
- Visually inspected dark and light captures across `Liquid glass` and `Frosted glass`, expanded Search, `Settings` / `About`, Conversation Profile pill bar, and the long-press reaction/action overlay (`v6-*.png` and `v5-05-action-overlay-liquid.png`).

## Glissend 0.2.2

- **About source links**: Updated the `About` card in Settings to list `Source Code` (`https://worktree.ca/charged/glissend`) first and `Source Code (Mirror)` (`https://github.com/chargedcs/glissend`) directly beneath it.
- **Scroll-driven top scrim**: Hoisted scroll state across `Chats`, `Contacts`, `Settings`, and conversation threads so the top scroll-edge gradient only fades in once content actually scrolls toward the floating header (`alpha = 0` at the top of each tab and in short threads, eliminating the unintended shadow over unscrolled headings).
- **Startup smoothness**: Deferred eager contact-directory loading until the initial conversation query completes, gated the empty-state message behind `conversationsLoading`, disabled initial fade-in churn on conversation and message list items, and applied `graphicsLayer` scaling only while rows or bubbles are actively pressed so idle rounded cards avoid offscreen layer artifacts on launch.
- **Default-on Contacts & Hide toggles**: Defaulted contact names and contact photos to visible (`hide_names = false`, `hide_photos = false`), switched Settings to `Hide contact names` and `Hide contact photos`, and added an inline `Allow Contacts` action when Contacts permission is not granted. Updated `notifyIncoming` to use the same default-on preferences.

### Verification

- Offline debug and release builds, `lintDebug`, `lintRelease`, R8 shrinking, and `bash scripts/verify-release.sh` passed with zero added permissions, unchanged export allowlist, and packaged licence notices intact.
- Passed on the disposable API 36 emulator (`emulator-5554`, host GPU): `smoke-ui.sh`, `smoke-settings.sh` (verifying both `Source Code` and `Source Code (Mirror)` links), `smoke-contacts.sh --names`, `smoke-contacts.sh --search`, `smoke-avatars.sh`, and `smoke-features.sh`.
- Visually verified unscrolled and scrolled dark-mode captures (`v7-01`–`v7-05`): full-brightness `"Messages"`, `"Contacts"`, and `"Settings"` headings with zero top scrim at rest, smooth scrim fade-in when scrolled with clean `Glissend` pill optics, aligned `Hide contact names` / `Hide contact photos` rows, and exact `About` source URLs.

## Dual-SIM compatibility

The 0.1 release supports one active SIM. Dual-SIM messaging remains unsupported, including per-message SIM selection and validated SMS or MMS routing with two active subscriptions.

- [ ] For future dual-SIM support, verify SMS and MMS routing with two distinct, active simulated subscriptions.

Cuttlefish API 37 build 16968706 booted with one simulated SIM. With two modem ports, its Android radio service exited because it expected a single integer port. Cuttlefish API 34 build 17044392 booted under QEMU using its original signed partitions. With dual-SIM mode and two host modem ports, Android created a second phone stack, but the guest registered radio services for only the first slot and reported one active subscription. The official Android 14 CTS mock modem returns a response indicating that sending SMS is unsupported and simulates data calls only for internet and IMS APNs. This leaves no round-trip dual-SIM carrier test in the current setup. [Cuttlefish modem count](https://google.github.io/android-cuttlefish/cvd/assemble__cvd__flags_8cpp.html) · [CTS SMS transport](https://android.googlesource.com/platform/cts/+/refs/tags/android-cts-14.0_r14/tests/tests/telephony/current/mockmodem/src/android/telephony/mockmodem/IRadioMessagingImpl.java#243) · [CTS data transport](https://android.googlesource.com/platform/cts/+/refs/tags/android-cts-14.0_r14/tests/tests/telephony/current/mockmodem/src/android/telephony/mockmodem/IRadioDataImpl.java#235)

## Peer SMS emulator test

The signed release passed two-way delivery on Cuttlefish build 16968706 (API 37). Each direction produced one Sent row and one Inbox row containing the same synthetic message, and the receiving app displayed it after a cold launch. The test relays the unmodified SMS frame from the abstract socket named for each destination's dialable port to the matching four-digit modem ID. Each guest has one SIM. [Cuttlefish multi-tenancy](https://source.android.com/docs/devices/cuttlefish/multi-tenancy) · [Cuttlefish modem IDs and ADB ports](https://android.googlesource.com/device/google/cuttlefish/+/213d16fc7/host/commands/assemble_cvd/flags.cc#1562)

From the repository, use an existing Docker setup with KVM and a signed test release as described in the [release build instructions](development.md#release-build). The Cuttlefish assets go under `work/`. The container attaches only the virtual devices needed for the test and publishes no host ports.

```sh
image=us-docker.pkg.dev/android-cuttlefish-artifacts/cuttlefish-orchestration/cuttlefish-orchestration@sha256:b3ff94770ac3a1e3948d1fb2b34fbb75a95a0b7570e43d53db8a14e4d07f4f56
mkdir -p work/cuttlefish
docker run --rm -e USER=root --user "$(id -u):$(id -g)" \
  --mount "type=bind,src=$PWD/work/cuttlefish,dst=/workspace" --entrypoint /usr/bin/cvd "$image" \
  fetch --default_build=16968706/aosp_cf_x86_64_only_phone-userdebug --target_directory=/workspace
docker run --rm -d --name glissend-cf --device /dev/kvm --device /dev/net/tun \
  --device /dev/vhost-net --device /dev/vhost-vsock --cap-add NET_ADMIN \
  --security-opt seccomp=unconfined --mount "type=bind,src=$PWD/work/cuttlefish,dst=/workspace" "$image"
docker exec glissend-cf cvd create --group_name=glissend --num_instances=2 \
  --host_path=/workspace --product_path=/workspace --modem_simulator_count=1,1 \
  --cpus=2 --memory_mb=2560 --gpu_mode=guest_swiftshader --start_webrtc=false \
  --report_anonymous_usage_stats=n
docker cp work/glissend-release-emulator.apk glissend-cf:/tmp/glissend-release.apk
docker exec -i glissend-cf python3 -u - /tmp/glissend-release.apk < scripts/smoke-sms-peer-cuttlefish.py
docker stop glissend-cf
```
