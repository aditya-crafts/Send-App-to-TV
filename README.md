<img src="app/src/main/res/drawable-nodpi/launcher_ambient_art.png" alt="Send App to TV logo" width="128">

# Send App to TV

An open-source Android TV companion for wirelessly installing apps, transferring files, executing ADB commands and controlling TV text input from your Android phone.

[![Download APK](https://img.shields.io/badge/Download-APK-blue?style=for-the-badge)](https://github.com/aditya-crafts/Send-App-to-TV/releases/download/v3.4.0-preview/Send-App-to-TV-v3.4.0-preview.apk)

[![Version](https://img.shields.io/badge/version-3.4.0--preview-blue)](https://github.com/aditya-crafts/Send-App-to-TV/releases/tag/v3.4.0-preview) [![License: MIT](https://img.shields.io/badge/license-MIT-green)](LICENSE) [![Android build](https://github.com/aditya-crafts/Send-App-to-TV/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/aditya-crafts/Send-App-to-TV/actions/workflows/android.yml)

Package/application ID: `com.aditya.sendapptotv`  
Version: `3.4.0-preview` (version code 48)  
Owner: Aditya Raj • `aditya-crafts`


## Project history and credits

- **v1.0.0–v2.1.1 — DropTV-based releases.** Send App to TV began as a personal project based on [DropTV](https://github.com/tanishdt/DropTV), developed by [tanishdt](https://github.com/tanishdt). Credit to tanishdt for the original code and foundation used in these versions. Aditya Raj added features and maintained the subsequent editions.
- **v3.0.0-preview onward — Send App to TV rewrite.** Starting with v3.0.0-preview, Aditya Raj developed and maintained the rewritten application with newly implemented core components, retaining separately authored feature additions. Later versions integrate Aditya Raj's TV Keyboard project and continue development under the Send App to TV name.

Thank you to tanishdt for the original foundation. The current project's original contributions are released under the MIT license. This does not relicense the historical DropTV-based source or establish permission to redistribute it. See [third-party notices](notices/THIRD-PARTY.md) and [source provenance review](PROVENANCE.md) for scope and limitations.

## Screenshots

Captured on an Android emulator running v3.4.0-preview.

| Home | File manager | Terminal |
| :---: | :---: | :---: |
| <img src="screenshots/home.png" alt="Home" width="180"> | <img src="screenshots/file-manager.png" alt="File manager" width="180"> | <img src="screenshots/terminal.png" alt="Terminal" width="180"> |

| Keyboard | Settings | Appearance |
| :---: | :---: | :---: |
| <img src="screenshots/keyboard.png" alt="Keyboard" width="180"> | <img src="screenshots/settings.png" alt="Settings" width="180"> | <img src="screenshots/appearance.png" alt="Appearance" width="180"> |

## Features in the preview

- TV discovery and friendly names; classic ADB over local Wi-Fi, with TV-side authorization.
- ADB file sending and APK/archive installation; local app and storage browser. Live stage, byte and split-upload progress; explicit TV-confirmed success or unconfirmed failure. Negotiated larger ADB packets and direct package-manager streaming for supported TVs, with staged-file fallback before source bytes are consumed.
- Wi-Fi send/receive with file timestamps including last_modified.
- Shell terminal with color-coded phone commands and TV output, history, search, clear and interactive controls. Common commands include TV architecture (supported ABIs) via `getprop ro.product.cpu.abilist`.
- Integrated TV Keyboard from the owner’s TV Keyboard v3.0.3 project. Open the Keyboard tab to discover Android TVs, pair without ADB, and type into a focused TV text field. The original standalone keyboard-only design and encrypted local protocol are retained. A separate new PIN pairing is required because the Android package owns a new private client identity.
- Connection help lives under Settings, with Standard Android TV, Airtel Xstream ADB and TV Keyboard guides. An empty ADB scan offers a Settings → Help shortcut.
- Ambient Glass light/dark palette with a four-size typography hierarchy, 8dp layout rhythm and layered translucent surfaces and grouped Settings: Appearance, Connection help, Support (Report a problem, Suggest a feature, Logs), and About Developer. About Developer shows Aditya Raj, GitHub and the public support email sendapptotv@gmail.com; tapping Email opens a mail composer or copies the address when no mail app is available. Bug reports and feature suggestions submit directly to the owner’s Firebase project; diagnostic logs are optional for bug reports only.

## Compatibility

The phone app requires Android 8.0 (API 26) or later. ADB features require a TV that supports classic network ADB and TV-side authorization. The keyboard requires Android TV Remote Service v5 or later on the TV. Device behavior needs real-device validation; see Preview limitations.

## Installation

Download the preview APK using the button above, open it on your Android phone and follow Android's installation prompts. Updating an existing installation requires the same signing certificate; see the signing note under Building.

## ADB connection

Put the phone and TV on the same local network. Enable network ADB debugging on the TV, discover it in the app or enter its address, then approve the authorization prompt on the TV. This preview supports classic ADB, not TLS pairing by code. For text input, see Keyboard connection below.

## Storage & transfers
Open Settings → Storage & transfers. Choose separate destinations for files received on the phone (default Downloads/Send App to TV) and ADB files sent to the TV (default /sdcard/Download). For phone folders, Android Files opens directly using the system folder picker (local internal storage or SD card only); the existing built-in file browser remains in use for sending files and installations. The folder URI access granted by Android Files is persisted and replaced or released on reset when no other setting uses it. The existing local-path file manager and receive writer still require the app’s shared-storage permission; persisted tree access does not replace that broader permission. Receive destinations require write access. Choose a local subfolder using the Internal storage or SD card location, not a cloud provider. Android 11+ may disallow choosing storage roots and the Downloads root; long-press the phone receive or browser start setting to reset its default. Default reception continues using MediaStore on Android 10+. If a custom receive folder is unavailable, the receiver stops with an error instead of silently saving elsewhere. The file manager start folder is independent, applies on a fresh opening with storage access, and falls back to Downloads/internal storage if unavailable. With scoped storage, the browser lists default app-owned received files only. Reset each setting to its original default. When ADB is connected and idle, the TV transfer folder setting opens a read-only remote directory browser with parent navigation, internal storage, folder selection only for writable public subfolders, and a manual entry/reset fallback. Existing selected SD paths can be browsed; other SD volumes can be entered manually. ADB destinations are validated public shared-storage subfolders; missing writable folders entered manually are created on the TV during sending. Wi-Fi sends use the receiver's chosen folder, and APK installs still use Android's package manager.

Transfer notifications are enabled by default and can be switched off under Storage & transfers. Notifications report confirmed ADB sends, installations, Wi-Fi sends and receives; failed/unconfirmed transfers are distinguished from success, and intentional cancellations do not trigger result alerts. Android notification permissions and channel settings apply. Wi-Fi send retains its foreground-only lifetime; leaving the screen during sending can cancel it. Notification delivery and storage behavior on additional devices remain subject to real-device validation.

## Keyboard connection

Use the **Keyboard** tab, tap **Connect TV**, choose Find TVs or enter an IP address, and confirm the six-character pairing code displayed on the TV. The phone and TV must be on the same local network, and Android TV Remote Service v5+ must be available. ADB is not required for this feature. The last ADB TV address is offered only as an initial hint; it does not authorize a remote session. The focus-sensitive input, paste, clear, backspace, space and enter actions are retained exactly as in TV Keyboard 3.0.3, alongside opt-in reconnect. Use the TV’s usual remote to open a text field; keyboard controls stay disabled until the TV reports focus. Automatic mode remains focus-sensitive. For custom keyboards, select Manual ADB and connect your TV through Home first. Enter basic ASCII text (up to 500 characters) and tap Send text; arrows, OK, Back, Delete and Enter work independently of IME focus. ADB command acceptance does not guarantee that the target app accepts injected text. Manual mode does not log typed content or resend automatically. The keyboard page uses the same glass canvas, cards, buttons, fields, dialogs, light/dark mode, color palette, pure black and interface scaling as the rest of the app. Returning from the keyboard page closes its separate remote connection; the main ADB service is unaffected.

## Open and build

### Required software

| Software | Compatible version | Official download / instructions |
| --- | --- | --- |
| Android Studio | Meerkat 2024.3.1 Patch 2 or another release supporting AGP 8.9.2 | [Download Android Studio](https://developer.android.com/studio) · [Older versions](https://developer.android.com/studio/archive) |
| Java Development Kit (JDK) | 17 (recommended) or 21 | [Temurin JDK 17](https://adoptium.net/temurin/releases/?version=17) · [Temurin JDK 21](https://adoptium.net/temurin/releases/?version=21) |
| Android SDK | Android 15 (API 35), SDK Build-Tools 35.x | [SDK setup guide](https://developer.android.com/about/versions/15/setup-sdk) |
| Gradle | 8.11.1 (included wrapper downloads it automatically) | [Official binary ZIP](https://downloads.gradle.org/distributions/gradle-8.11.1-bin.zip) · [Java compatibility](https://docs.gradle.org/current/userguide/compatibility.html) |
| Git (optional, for cloning) | Current Git for your OS | [Download Git](https://git-scm.com/downloads) |

The project uses Android Gradle Plugin **8.9.2**. You do not need to install Gradle separately. Java 25 is not compatible with the project's Gradle 8.11.1; choose JDK 17 or 21 for Gradle.

### Build in Android Studio

1. Download and extract the repository ZIP or clone the repository.
2. Open Android Studio, choose **Open**, and select the folder containing `settings.gradle`.
3. Open **Tools → SDK Manager**, install Android SDK Platform 35 and Build-Tools 35.x. Accept the SDK licenses.
4. In **Settings → Build, Execution, Deployment → Build Tools → Gradle**, select JDK 17 or JDK 21 as the Gradle JVM. If prompted to use JVM 21 when importing the project, accept.
5. Allow Gradle sync to complete; then choose **Build → Generate App Bundles or APKs → Generate APKs** (menu names may vary slightly between Studio versions).

### Build using the terminal

From the project folder on Windows:

```cmd
gradlew.bat testDebugUnitTest assembleDebug
```

On Linux or macOS:

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. The first build requires internet access to download Gradle and dependencies. If the default Gradle download times out, try the direct official ZIP link above or change the local `distributionUrl` in `gradle/wrapper/gradle-wrapper.properties` to `https\://downloads.gradle.org/distributions/gradle-8.11.1-bin.zip` and set `networkTimeout=120000`. Keep the existing SHA-256 checksum; do not commit personal, machine-specific configuration.

**Signing:** To upgrade a previously released APK, use the same signing certificate. The repository does not contain a private signing key. Android Studio signs debug builds with its local debug key, which may require a separate test device or uninstalling the old app (which removes its data).

## Project structure

The Android app module is in `app/`; `gradle/` contains the Gradle wrapper files. Project tools are in `tools/`, notices in `notices/`, and GitHub configuration in `.github/`. See `CHANGELOG.md` and `VERIFICATION.md` for additional project documentation.

## Verification status

On 2 January 2027, maintainer Aditya Raj reported that physical-device checks of the original published v3.4.0-preview APK were complete and all tested functions worked. This is maintainer-reported validation, not an independently reproduced test or a claim of compatibility with every device. A detailed device/OS and individual test-case log was not supplied.

The [Android checks run for `c166c2c`](https://github.com/aditya-crafts/Send-App-to-TV/actions/runs/53247490788) passed unit tests, debug APK compilation, Android lint and APK identity verification. This run checks the subsequent `main` source (including a folder URI-permission lint fix), not the byte-identical published APK.

See [VERIFICATION.md](VERIFICATION.md) and [TESTING.md](TESTING.md). The [original preview release](https://github.com/aditya-crafts/Send-App-to-TV/releases/tag/v3.4.0-preview) remains unchanged.

## Preview limitations

Classic ADB transport and installation sessions were included in the maintainer's reported successful device checks; broader compatibility is not established. TLS pairing by code is not supported. Reauthorization may be required on the TV because this version creates a new ADB authentication key. Archive selection filters unsupported CPU architectures but does not yet reproduce all previous density/language split selection rules. Detailed OBB transfer and cancellation/cleanup case-level results have not been documented. The home, transfer rows, logs, and navigation have been rebuilt to match the previous Send App to TV glass design, including the original palette and theme settings. The maintainer reports successful physical-device checks; detailed coverage and compatibility on additional devices remain unverified. This remains a preview.

## Contributing

Issues and pull requests are welcome. Build and test using the instructions above; describe the change and include relevant device details. Do not commit signing keys or machine-specific configuration.

## Privacy and security

ADB connections require TV-side authorization. Manual keyboard text is not logged or automatically resent. Feedback is submitted only on request; optional diagnostic logs may contain local device names, IP addresses and filenames. Review logs before submitting.

### Firebase feedback setup
1. In Firebase Console, open project `send-app-to-tv`, enable Anonymous Authentication under Authentication > Sign-in method.
2. Create the default Cloud Firestore database, Standard edition in Native mode, starting in production mode. Choose the database location carefully.
3. Open Firestore > Rules, paste the included `firestore.rules` and publish. Do not use open test-mode rules.
4. After rules propagate, install the preview and submit a test report/suggestion. Check the `bug_reports` and `feature_requests` collections under Data. Wait at least 10 seconds between submissions from the same anonymous account.
   
The lightweight HTTPS client uses the public Firebase client configuration in `app/src/main/res/values/firebase_feedback.xml` and Firebase Auth ID tokens, not an admin key or the Google Services Gradle plugin. It signs in only on explicit feedback submission. The feedback data comprises a description, app version, Android version, a pseudonymous Firebase UID and server timestamp; optional recent logs (up to 20,000 characters) may include local device names, IP addresses and filenames. Feature requests never contain logs. Only an authorized console operator can read reports under the included rules; the app cannot read, edit or delete reports. The per-account cooldown is basic spam mitigation, not bot-proof protection. Cloud configuration and rules must be deployed by the owner; no production probe or submission was made during development.

## License

Copyright © 2026 Aditya Raj (aditya-crafts). Original contributions are licensed under the MIT License; see LICENSE and notices/THIRD-PARTY.md for scope and third-party provenance. The app includes these notices under Settings → About Developer → Copyright & license. Historical releases retain their original terms and provenance; the MIT license is not applied retroactively. Repository visibility is a separate owner decision.

## Developer

Aditya Raj ([aditya-crafts](https://github.com/aditya-crafts))
