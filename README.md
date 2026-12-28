# Send App to TV

A personal Android utility for installing APKs and sending files to Android TV from a phone. Adapted from [DropTV by tanishdt](https://github.com/tanishdt/DropTV) at commit `bb3908fdbb077fee6989e6a05cd0c320ef807d94`.

**Current version: v2.1.1** · Android 8 or newer · Package: `com.aditya.sendapptotv`

## Features

- Discover TVs on a trusted local network by name or connect manually.
- Install APK, APKM, XAPK and installed phone apps over classic TCP ADB.
- Send files over ADB or direct Wi-Fi; receive files using compatible Wi-Fi senders.
- Built-in file browser, multi-selection, media/app icon previews and transfer progress.
- ADB terminal with interactive shell, history, separate input/output and visible clear button.
- Material-inspired glass theme with adjustable appearance, and standard Android TV/Airtel Xstream setup guides.

## Install and use

Download the latest APK in this repository's **Releases** section. For Wi-Fi transfers, keep both devices on the same trusted LAN and open Receive on the TV before sending. For install/ADB transfers, enable network debugging and authorize your phone on a TV you own or administer. Disable debugging when finished.

Wi-Fi protocol traffic is not encrypted or authenticated; use trusted networks. The v2.1.1 APK adds file timestamps to address the receiver's reported missing metadata error. Physical TV confirmation is still needed.

## Edit and build

Open the repository root in Android Studio, using JDK 17, Android SDK Platform 35 and Build Tools 35.0.0.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Windows: `gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`.

The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`. The dependency-free SDK build alternative is `tools/build-personal-apk.sh`. Keep signing keys outside Git. A newly generated signing key cannot upgrade earlier APKs signed with another key; use the original privately held key if you control it, or uninstall the incompatible build first (local settings will be erased).

## History

- [Version history](CHANGELOG.md): all 25 saved snapshots, v1.0.0–v2.1.1, with features, changes and known issues.
- Each recovered snapshot has a version tag, original compiled APK and release notes. The commits were reconstructed from saved cumulative patches; timestamps reflect reconstruction, not original publication dates.
- [Detailed documentation](TV-RELAY-README.md)
- [Upstream documentation and attribution](UPSTREAM-README.md)

No upstream license file was found in the baseline; the repository is intended for private personal use. Do not publicly redistribute upstream code or APKs without appropriate permission. The original upstream project is credited, and no ownership of third-party code is claimed.
