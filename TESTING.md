# Testing and release verification

This checklist defines tests; it is not a per-case record of passed tests. Automated checks and emulator screenshots do not replace physical-device testing.

## Maintainer validation record

On 2 January 2027, maintainer Aditya Raj reported that physical-device checks of the original published v3.4.0-preview APK were complete and all tested functions worked. This is maintainer-reported validation, not an independently reproduced test or a claim of compatibility with every device. A detailed device/OS and individual test-case log was not supplied.

The [Android checks run for `c166c2c`](https://github.com/aditya-crafts/Send-App-to-TV/actions/runs/53247490788) passed unit tests, debug APK compilation, Android lint and APK identity verification. This run checks the subsequent `main` source (including a folder URI-permission lint fix), not the byte-identical published APK.

The case matrix below remains available for future releases and more detailed compatibility evidence.

## Automated checks

Run `./gradlew testDebugUnitTest lintDebug assembleDebug --no-daemon`. CI uploads available reports and the debug APK; a debug APK is not a release.

## Physical-device matrix

Record the commit, app version and signing certificate, phone and TV models and OS versions, network, date, results and issue links. Mark each case pass, fail or not tested on each device.

| Area | Verify |
| --- | --- |
| ADB connection | Discovery, authorization, reconnection and timeouts. |
| App installation | APK, APKM, XAPK and split APKs; successful and failed installs. |
| File transfer | Wi-Fi and ADB, large files, cancellation and timestamps. |
| Terminal | Commands, history, output and error handling. |
| Keyboard | Automatic pairing and manual ADB input. |
| Appearance | Light, Dark, Material You and Black themes. |
| Storage | Internal storage, SD card and folder permissions. |
| Feedback | Submission, privacy choices and spam protection; use only data safe for submission. |
| Compatibility | Record results on physical Android phones and TV devices. |
| Upgrade | Install over an earlier signed release and check retained data; verify signing compatibility first. |

## Release gate

Resolve or document failures and known issues. A stable release requires successful checks, physical-device verification and developer review of the signed APK, source, checksums and release notes. Do not rename a preview APK as stable.
