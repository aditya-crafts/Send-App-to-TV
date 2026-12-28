# TV Relay 1.2.0 — Material Glass + friendly TV names

A personal adaptation of [DropTV by tanishdt](https://github.com/tanishdt/DropTV), based on upstream commit
`bb3908fdbb077fee6989e6a05cd0c320ef807d94` (v1.1.0 development).

## Install on your phone
Requires Android 8 or newer. Install the separately supplied TV-Relay.apk.
This app has package ID `dev.aditya.tvrelay` and can be installed beside DropTV.
The original 1.0/1.1 test signing key was unavailable after the workspace restarted.
Uninstall the old TV Relay app once before installing 1.2.0 and approve ADB again if prompted.
The new test key is retained separately in the private workspace for future builds; it is not included in the source patch.

1. Turn on classic TCP ADB / network debugging on a TV you own or administer.
2. Put the phone and TV on the same trusted local network (TV Ethernet is fine).
3. Open TV Relay. Discovery starts automatically on the Home screen.
4. Tap a discovered ADB device; approve the connection on the TV if prompted.
5. Open Install apps, select APK/APKM files or installed phone apps, review, and send.
   Use Send files for ordinary documents/media. You can select multiple items.
6. Disable network debugging when you finish.

Manual connection and reconnect to the last successful device are available.
Friendly names are matched to verified ADB endpoints by exact IPv4 address, never discovery order.
Raw adb- serial identifiers are hidden; devices without usable name metadata show "ADB device"
with the IP until the named device has been connected and approved.

## Material Glass theme (1.1.0)
- Native Android Material-inspired typography and pill-shaped touch controls.
- Rounded translucent glass cards, specular edge highlights, a blurred tonal backdrop
  and a floating glass navigation bar.
- Light and dark mode follow the system; wallpaper-derived accent colors are available
  on Android 12+ (fallback palettes on Android 8–11).
- Android 12+ hardware RenderEffect is applied to the decorative backdrop only.
  This is a glass-inspired interface, not a full optical refraction or live content-blur engine.
- Glass styling and the package ID are unchanged from 1.1.0. The new signing certificate requires a one-time reinstall.

## Friendly device names
- Android TV Remote v1/v2 mDNS, Google Cast TXT friendly names, and DIAL/UPnP SSDP
  descriptions are matched to verified classic ADB endpoints by their exact IPv4 address.
- The classic ADB CNXN banner model is a fallback; raw ADB service instance IDs remain
  internal stable identifiers. Names may update during the scan.
- After an explicitly selected and approved connection, use Android's global device_name
  and product model and remember the friendly name for each discovered stable ADB identity.
- No ADB authentication or shell command is sent during scanning. DIAL descriptions are
  fetched only from confirmed local ADB hosts and redirects/external XML entities are rejected.
- Name availability depends on the device advertising readable metadata. No exact model
  string is guessed, and the name remains generic when no metadata exists.

## Discovery implementation
- Classic ADB mDNS (`_adb._tcp.`) plus safe protocol probes on port 5555 in the phone's
  actual local Wi-Fi/Ethernet subnet. Large subnets are bounded to the phone's /24 range.
- Verifies an ADB CNXN or AUTH token reply. No RSA authorization key, command, app install,
  or shell is sent until a device is explicitly selected.
- Probes are network-bound and time-limited, and are stopped when the activity leaves the foreground.
- Newer TLS/pairing-code-only ADB, IPv6-only devices, and devices isolated by a router are not supported.
- Manual IP and port work for classic ADB on a custom port that is not advertised over mDNS.

## Source changes
The supplied zip contains a Git patch, not the entire upstream repository. To rebuild:
```sh
git clone https://github.com/tanishdt/DropTV.git TVRelay
cd TVRelay
git checkout bb3908fdbb077fee6989e6a05cd0c320ef807d94
git apply /path/to/TV-Relay.patch
```
Open in Android Studio with JDK 17+, Android SDK 35 and Android Gradle Plugin 8.9.2.
Build with `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).
Alternatively, on Linux with Android SDK API 35 + Build Tools 35.0.0, Bash, Python 3, zip and JDK:
```sh
ANDROID_HOME=/path/to/sdk tools/build-personal-apk.sh
```
An optional ECJ_JAR variable accepts the Eclipse compiler jar for JRE-only environments.
The release APK here used Android SDK tools and ECJ 3.39.0 because the normal Gradle plugin
could not resolve in the build environment.

## Verification
The APK was compiled, aligned and signature-verified. 39 JVM tests passed, including seven friendly-name tests, four original discovery tests
and the upstream ADB, batch, installer and file-transfer tests.
Robolectric UI tests and a physical Android TV test were not run. Actual compatibility
with your model and network must be verified on your own devices.

## Attribution
Original project: DropTV by tanishdt. No license file was found at the upstream commit.
Keep this adaptation for personal evaluation; obtain permission from the upstream author
before publishing or redistributing a derivative.
