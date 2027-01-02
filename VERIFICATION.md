# Verification

## v3.4.0 stable candidate — 2 January 2027

- Maintainer Aditya Raj reported successful physical-device operation of the signed v3.4.0 APK and an in-place upgrade from v3.4.0-preview without uninstalling. Detailed device/OS and per-case results were not supplied; this is maintainer-reported verification, not independent reproduction or universal compatibility.
- The maintainer's local Gradle invocation of `testDebugUnitTest lintDebug assembleRelease --no-daemon` completed successfully after Windows-specific test adjustments. The symbolic-link test can be skipped when Windows lacks the necessary privilege; exact final pass/skip totals were not supplied.
- The maintainer's Android SDK 35 `aapt dump badging` output confirmed package `com.aditya.sendapptotv`, version code 49, version name 3.4.0.
- The maintainer's `apksigner verify --verbose --print-certs` output confirmed a valid APK Signature Scheme v2 signature, one RSA 2048-bit signer, and the historical Android Debug certificate. The certificate SHA-256 is identical to the previous preview signer: `907f4c155627842a387ea2899d8c76e997fb532442d54af77ba1edaf31d59b48`.
- SHA-256 of the exact signed APK tested by the maintainer: `3049e5ec83f1940952a836a4615b4a052df36bbe652424c76206ac1655842f90`.
- Final CI for the stable commit, artifact-to-source traceability, and licensing provenance review remain pending. The successful local results do not establish a reproducible build or resolve historical licensing concerns.

## Preview verification history

The following records concern earlier preview builds and retain their original historical limitations.

## Post-publication verification — 2 January 2027

- **Physical-device testing (published APK):** On 2 January 2027, maintainer Aditya Raj reported that physical-device checks of the original published v3.4.0-preview APK were complete and all tested functions worked. This is maintainer-reported validation, not an independently reproduced test or a claim of compatibility with every device. A detailed device/OS and individual test-case log was not supplied.
- **CI (post-release main):** The [Android checks run for `c166c2c`](https://github.com/aditya-crafts/Send-App-to-TV/actions/runs/53247490788) passed unit tests, debug APK compilation, Android lint and APK identity verification. This run checks the subsequent `main` source (including a folder URI-permission lint fix), not the byte-identical published APK.
- **Artifact identity:** `v3.4.0-preview`, version code 48, original package ID and signing certificate; no APK, archive or tag replacement. The folder-picker source change on `main` is not included in the original APK and has not been separately confirmed by physical-device testing.

## Historical build verification

3.4.0-preview: resource linking, Java compilation, 124 JVM tests, DEX packaging and original certificate verification passed. Six tests check explicit ADB text encoding, shell quoting, literal percent-s, invalid input, permitted navigation keys and command confirmation. Existing automatic keyboard protocol tests pass. At the time of the original build, manual UI, ADB command acceptance by the user’s custom keyboard and full Gradle lint had not been independently verified; see the post-publication record above. Some TV apps may ignore injected text even when the input command succeeds.

3.3.3-preview: resource linking, Java compilation, 118 JVM tests, DEX packaging and original certificate verification passed. Nine new tests cover friendly error mapping, including the user-reported unreachable-host error. Existing keyboard-specific diagnostics and purpose-built input validation remain unchanged. Real-device UI testing and full Gradle lint remain unverified.

3.3.2-preview: resource linking, Java compilation, 109 JVM tests, DEX packaging and original certificate verification passed. Six new regression tests cover ongoing connection status separately from successful transfer results. Real-device notification rendering and full Gradle lint remain unverified.

3.3.1-preview: resource linking, Java compilation, 103 JVM tests, DEX packaging and signing verification passed. Java source files match v3.3.0-preview byte-for-byte. Approved launcher art fitted to adaptive-icon-safe margins, with a monochrome resource on API 33+. Actual device launcher masks/themed icon rendering and full Gradle lint remain unverified.

3.3.0-preview: resource linking, Java compilation, 103 JVM tests, DEX packaging and signature verification passed. Four-size typography regression test added. Ambient layering uses translucent themed gradients, not live background blur. Actual Android UI rendering, accessibility at extreme font/display sizes and TV operation remain unverified.

- Resource compilation/linking with Android SDK 35: passed.
- Java source compilation against SDK 35: passed (ECJ, Java 8 target).
- JUnit 4 test execution: 124 passed, 0 failed. These tests cover retained protocol helpers, terminal transcript and rules, device discovery helpers, and adapted XAPK manifest/OBB validation. They do not exercise the rewritten ADB transport or UI on a TV.
- DEX conversion and APK alignment: passed.
- APK v2/v3 signature verification: passed.
- APK ID: com.aditya.sendapptotv; version code 48; version name 3.4.0-preview.
- Certificate SHA-256 matches the earlier local release signer: 907f4c155627842a387ea2899d8c76e997fb532442d54af77ba1edaf31d59b48.
- Full Gradle build/lint and real Android/TV testing were not performed in this environment. The included GitHub workflow builds and runs the unit tests on push.

Important: This is a migration preview, not a verified replacement for v2.1.1. Do not overwrite your historical GitHub tags or install over the working app unless you are willing to test potentially incomplete behavior. Installing an older version over this newer version may require uninstalling first and losing local settings.

The ADB transport, transfer service, terminal panel and buffer, discovery, and Wi-Fi protocol source files were verified byte-for-byte unchanged from 3.0.0-preview. Restored UI has not been visually compared on a physical Android device.

For 3.0.2-preview, XML structure checks confirmed that both connection help cards have their own background, icon and text children, and a mask-only ripple as foreground. All Java source matches 3.0.1-preview byte for byte. Device visual verification remains pending.

For 3.0.3-preview, five new JVM tests verify byte progress vs actual completion, cancellation during commit, partial-batch failure, large files and independent progress phases. Existing terminal source is unchanged. Actual Airtel TV upload and visual UI progress still require device testing.

For 3.0.4-preview, terminal tests validate that remote output is marked separately (even when it resembles a prompt), that streaming output spans coalesce, and that duplicate target headers are omitted. Transfer service, APK installation, and ADB transport remain unchanged. Physical-device contrast and rendering still require visual verification.

For 3.0.5-preview, six new tests exercise payload negotiation, full packet construction from short reads, incomplete and oversized input, acknowledged-byte progress, streamed package-manager replies, and early exec rejection. These use deterministic fake ADB frames, not real TV hardware. Exact performance gains and direct exec compatibility on the Airtel IPTV box remain to be measured.

For 3.0.6-preview, four new tests verify inclusion/exclusion of opt-in diagnostic logs, missing logs and validation of blank problem descriptions. The existing ADB, file transfer, Wi-Fi and terminal implementations are unchanged from 3.0.5-preview. Settings navigation, report/share UI and theme rendering still require physical-device verification.

For 3.1.0-preview, six new JVM tests validate opt-in logging, feature-request privacy, log size, required description and description length. Firebase project configuration matches the package and the APK signature matches prior previews. No production Firebase data was written. Actual Android submission and production rules deployment require owner testing.

Local Firestore emulator 1.19.8: 10/10 HTTP rule checks passed using the disposable demo-satv-feedback project and synthetic anonymous identities, including valid bug/feature creation, denied client read, cooldown, feature log rejection, missing throttle, unexpected fields, oversized description, unauthenticated submission and UID spoofing. This does not test live Firebase Auth or actual device HTTPS. The emulator-only test script is included under tools/test_feedback_rules.py.

For 3.1.1-preview, Java/resource compilation and all 84 JVM tests passed. The local Firestore emulator passed 11/11 checks, including a second immediate submission being rejected and a submission after 11 seconds being accepted. The new About developer page requires physical-device UI verification and the live 10-second rule requires owner publication if not already changed. No live Firebase data or repository changes were made.

For 3.2.0-preview, 88/88 JVM tests passed, including the four imported TV Keyboard v3.0.3 test harnesses: input whitelist/focus availability, live-editor behavior, and local mutual TLS 1.2/1.3 pairing, wrong PIN retry, certificate pinning, key and Unicode text messaging. Resource linking, DEX, APK identity and signature passed. The remote engine uses the exact v3.0.3 source except package/version branding and integration navigation; device discovery, Android Keystore, TV pairing, Android keyboard display, actual streaming and screenshots still need real-device checks. The existing Firebase rules, transfer service and terminal code have not changed from v3.1.1-preview.

For 3.2.1-preview, SDK 35 resources and ECJ Java compilation, all 88 JVM tests, DEX conversion, APK alignment and the existing signer check passed. The Settings grouping and Contact developer email use the owner-supplied public address; email is opened with ACTION_SENDTO, or copied if no handler exists. No email was sent. Physical-device rendering, mail app behavior, and full Gradle lint remain unverified.

For 3.2.2-preview, SDK 35 resource and Java compilation, all 88 JVM tests, DEX conversion, APK alignment and existing signer verification passed. The keyboard activity inherits ThemedActivity and uses the shared AppTheme and drawables, including the inherited dialog theme and system bars. The email action launches ACTION_SENDTO with recipient and subject. No device UI, external mail composer or live TV pairing was exercised; full Gradle lint was not run.

For 3.2.3-preview, SDK 35 linking, Java compilation, all 92 JVM tests, DEX conversion, APK alignment and existing signer verification passed. Four new tests cover valid and invalid shared-storage TV paths, mounted SD card destinations, spaces and shell quotation. Physical folder picker, Android scoped-storage and SD card writes, TV mkdir/writability, notification permission/channel and real completed transfers have not been device-tested. Full Gradle lint has not been run.

For 3.2.4-preview, SDK 35 resource linking, Java compilation, all 92 JVM tests, DEX conversion, APK alignment and original signing certificate verified. The command and label arrays remain aligned, with the new architecture preset directly below Android version. Physical TV execution and full Gradle lint remain unverified.

For 3.2.5-preview, 95 JVM tests, resource linking, Java compilation, DEX conversion, alignment and original signing certificate verification passed. Three new tests validate local document ID conversion for mounted internal and SD volumes, unsafe path rejection, and legitimate colon characters. System Files UI, folder permission, OEM provider behavior, and actual transfer writes on a phone are unverified. Full Gradle lint was not run.

For 3.2.5-preview revision 2, four additional JVM tests cover remote directory path navigation, NUL-framed listing parsing, unsafe paths and shell quoting. Resource linking, Java compilation, all 99 JVM tests, DEX conversion, APK alignment and signing verification passed. Persistent URI grants are recorded and retained, but shared-storage operations continue to use validated paths and existing storage access. Actual picker permission persistence, TV directory listing and transfers on physical devices, and full Gradle lint remain unverified.

For 3.2.6-preview: Android SDK 35 resource linking and Java compilation passed; 99 JVM tests passed; DEX, APK alignment and same signing certificate verified. All three license assets were verified inside the signed APK. The new About Developer dialog has not been visually tested on a phone. Full Gradle lint and physical TV testing remain pending.

For 3.2.7-preview: 102 JVM tests passed, including three notice formatting tests. APK compiled, aligned and verified with the original signer; all three bundled notice assets match v3.2.6-preview byte-for-byte. Actual mobile dialog rendering and full Gradle lint remain unverified.
