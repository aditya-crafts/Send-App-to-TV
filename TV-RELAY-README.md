# Send App to TV 2.1.1 — Wi-Fi file timestamp fix

A personal adaptation of [DropTV by tanishdt](https://github.com/tanishdt/DropTV), based on upstream commit
`bb3908fdbb077fee6989e6a05cd0c320ef807d94` (v1.1.0 development).

## Install on your phone
Requires Android 8 or newer. Install the separately supplied Send-App-to-TV.apk.
This app has package ID `com.aditya.sendapptotv` and can be installed beside DropTV.
Version 2.1.1 keeps the application ID `com.aditya.sendapptotv` and signing key of v1.7.2 and can be installed as an update. The package was changed from `dev.aditya.tvrelay` in v1.7.2; installing this over versions older than v1.7.2 creates a separate app.
The test key is retained separately in the private workspace; it is not included in the source patch.

1. Turn on classic TCP ADB / network debugging on a TV you own or administer.
2. Put the phone and TV on the same trusted local network (TV Ethernet is fine).
3. Open Send App to TV. Discovery starts automatically on the Home screen.
4. Tap a discovered ADB device; approve the connection on the TV if prompted.
5. Open Install apps, select APK/APKM/XAPK files or installed phone apps, review, and send.
   Use Send via ADB for ordinary documents/media. You can select multiple items.
6. Disable network debugging when you finish.

Manual connection and reconnect to the last successful device are available.
Friendly names are matched to verified ADB endpoints by exact IPv4 address, never discovery order.
Raw adb- serial identifiers are hidden; devices without usable name metadata show "ADB device"
with the IP until the named device has been connected and approved.

## Wi-Fi timestamp compatibility (2.1.1)
- Fixes the TV receiver's reported missing "last_modified" property after the
  file body was received. Senders now provide last_modified, created, last_read
  as decimal Unix epoch millisecond strings in every file header.
- The local file provider supplies the original modification timestamp and
  filesystem creation/access timestamps where available. MediaStore modification
  timestamps are converted from seconds to milliseconds. If metadata cannot
  be read, unavailable dates use the known modification time or selection time.
- Existing Wi-Fi receiving, ADB sending/installing, terminal, file browser and
  appearance preferences are unchanged. 102 JVM tests passed, including strict
  packet metadata and TCP loopback. Third-party TV finalization still needs an
  on-device confirmation.

## Direct Wi-Fi file sending (2.1.0)
- Home → Send via Wi-Fi opens the built-in file browser without requiring ADB.
  Select files, review, choose the receiver by its advertised name/IP, then Send.
- Open Send Files to TV → Receive on the TV first. Both devices must be on the
  same trusted local network. Discovery uses the existing receiver's DNS-SD
  service type; if discovery fails, enter the TV IPv4 address and receiver port
  (default 40818). Manual and discovered destinations must be on the local subnet.
- Multi-file data is streamed in 64 KiB chunks. Progress, cancel, timeouts and
  final receiver acknowledgement are supported. Keep the sending screen open:
  leaving it cancels an active send. No automatic retries. After an interrupted
  transfer, check the TV for partial/completed files before retrying.
- Wi-Fi sending transfers files only; the receiving app chooses the save location.
  APKs sent this way are not automatically installed. Use Install apps via ADB
  for APK/APKM/XAPK installation, Send via ADB for ordinary ADB transfers, and
  Receive files for existing incoming Wi-Fi transfers.
- This local protocol does not encrypt or authenticate the receiver; confirm the
  destination and use only a trusted network. Compatibility verified against
  this project's receiving protocol in a TCP loopback test (100 JVM tests passed), not on physical
  hardware or the third-party TV app. Relay UI tests require Android/Robolectric.

## Thumbnails, unified install browser and appearance (2.0.0)
- Install apps opens the full-screen browser directly. Package files and Installed
  apps are tabs; both have search, sorting, multi-select and explicit review. Selection
  counts persist across tabs; review sends the current tab's selection, not a mixed
  batch. Installed apps use launcher-visible packages and existing split APK extraction.
- Actual installed app icons and APK archive icons (base APK from common APKM/XAPK
  layouts), image/video/PDF thumbnails where supported, plus distinct fallback file
  icons. Previews are asynchronous, cached, and bounded; no file is executed.
  Unsupported, unreadable, encrypted, or oversized previews fall back to type icons.
- On first opening, the app offers shared storage access if needed and requests
  optional notification permission on supported Android versions. Existing grants
  are respected; storage access can still be granted from the browser if deferred.
- Home palette icon opens Appearance: System/Light/Dark, original Glass,
  Material You wallpaper colors on Android 12+, Monochrome, pure black in dark
  mode, and interface scale 75–125%. Reset restores defaults. Launcher icon is
  unchanged. Preferences persist across screens.
- App ID, signing certificate, TV connection service, receiver and transfer
  protocols are unchanged. 92 non-UI JVM tests pass; no Android hardware UI test.

## Full-screen browser (1.9.1)
- The file list spans the full available width and extends down to the system
  navigation inset instead of being boxed into a rounded card.
- Compact toolbar with on-demand folder search; storage locations, parent folder,
  sort and refresh remain available. Folder rows are compact, with no redundant
  “Folder” subtitle.
- The selection action bar only appears when at least one file is selected.
  Selected files are highlighted and the review step remains unchanged.
- System status/navigation bars remain available. No storage permission or
  transfer protocol changes.

## Built-in file browser (1.9.0)
- Send files and Install apps → package files open the app's own native, full-screen
  file browser instead of Android's external file picker. Includes Downloads, received
  files, Documents, internal storage and detected mounted removable volumes.
- Browse folders, go up/back, search the current folder, refresh, sort by name,
  newest or largest, and select up to 100 files across folders. The install view
  shows folders and APK/APKM/XAPK packages only. Review remains before any transfer.
- Android 11+ needs user-granted All files access for broad shared-storage browsing;
  Android 8–10 uses storage permission where supported. Without broad access on
  Android 10+, the app attempts to show its own completed received downloads.
- Browser is read-only. It excludes hidden files and Android/data and Android/obb;
  private app directories and cloud-provider documents are not browsed. A private,
  non-exported read-only content provider validates canonical paths before streaming.
- Terminal/log export still uses Android's save-location chooser. Receiving and
  existing connection/transfer behavior are unchanged.

## Automatic incoming transfers (1.8.5)
- On the phone, open Home → Receive files. On the TV in Send Files to TV,
  select Send, choose the files and select the phone. Transfer starts immediately
  without a second acceptance prompt.
- Opening the receiver intentionally allows file transfers from nearby devices on
  the same trusted Wi-Fi LAN. The sender label, address and progress are shown.
- Stop receiving, closing the dialog, or leaving the app disables the receiver.
  The receiver times out after three minutes without an incoming connection.
- Files are saved in Downloads/Send App to TV, never automatically installed or
  executed. Existing filename, file-size and partial-file protections remain.

## Connection help cards (1.6.3)
- The question mark opens a short, two-card menu: Standard Android TV connection
  and Enable ADB on Airtel Xstream. Each opens its own complete guide, with Back
  and Done actions. No long instructions are shown in the menu itself.

## App name update (1.6.2)
- Launcher label, Home title, help, and exported log filenames use Send App to TV.
- Package ID and signing certificate are unchanged to preserve upgrade compatibility.

## Airtel Xstream setup guide (1.6.0)
- Tap the question-mark icon on Home to open Connection help. The Airtel ADB setup card is shown alongside the standard Android TV card; full instructions open in a separate guide. Neither card takes up space on Home. Both are accessible before or after connection; Back returns to help.
- Offline instructions distinguish the Android 14 Vantiva UIW4078ATL firmware
  builds 14.48.048-261126 (single OEM broadcast) and 14.46.046-251113
  (ordered service/activity sequence). Includes copyable command blocks and
  verification of adbd state and TCP port.
- Run the displayed commands locally in Termux on the TV box, not in the phone
  terminal; Send App to TV never executes this setup automatically. Use only authorized
  hardware on a trusted network and do not expose port 5555 externally.
- Community source: https://github.com/naviyanka/EnableGreyedADB/blob/master/uiw4078atl/README.md
  (contributors ArchaicScorer and rickjoeantony). The guide also links to it.
  This is not a universal Airtel firmware method or independently verified by Send App to TV.

## Command readability (1.5.1)
- Common TV commands now have bold descriptive headings and independent tinted
  monospace code boxes with a display-only dollar prompt. History uses the same
  code boxes without redundant headings. Tap inserts the exact command (no dollar sign).
- Single-command transcript prompts are highlighted; device and completion lines
  are muted. Remote output remains normal text. Exported text is unchanged.
- The empty-terminal hint explains that adb shell is optional for a single command.
  ADB host operations still use the respective app features; the terminal itself
  targets the TV shell.

## Advanced TV shell terminal (1.5.0)
Connect to an authorized TV and open Terminal.
- **Single command:** enter a command directly or with the optional `adb shell` prefix.
  The transcript shows elapsed time and, on devices advertising shell_v2, the
  actual exit code. Older TVs use the legacy streamed shell with no exit status.
- **Interactive:** tap Open shell (or enter `adb shell` alone). This opens a
  persistent remote PTY shell. Send lines; working directory and shell environment
  persist between commands. For example, send `cd /sdcard`, then `pwd`.
  Ctrl+C and Ctrl+D send the respective control characters to the shell.
  Enter `exit` to close normally or use End shell to close the transport.
- Commands opens 15 read-only TV diagnostic shortcuts. Each shortcut fills the input;
  it is not executed until Run or Send. History retains the 100 most recent distinct
  commands, with previous/next recall arrows and a history list.
- Search highlights up to 1,000 case-insensitive matches in the retained output.
  Next jumps to the next match. Output is a bounded 128 Ki-character transcript;
  the menu includes Export transcript (.txt), Clear output, Clear output and history,
  and adjustable monospace text size. Copy remains available.
- The transcript filters ANSI escape sequences for readability; it does not emulate
  full-screen cursor movement, terminal colors, or raw keystrokes. Interactive mode
  is line-oriented and is not a substitute for a graphical TUI / full terminal emulator.
  Use non-interactive options like `top -b -n 1`. Shell permissions are those of adbd;
  root is not granted by Send App to TV.
- Output and history are process-local, not automatically written to Logs or disk.
  Export is explicit. Avoid entering secrets because typed lines may be in history.
  The font-size preference alone is saved.
- The foreground service shares a serialized ADB worker with file transfers.
  End the interactive shell before installing or sending files. The active session
  is never automatically reopened or replayed after a transport drop; reconnect
  restores the TV connection, not shell state. Stop does not undo remote changes
  or guarantee termination of a detached process.
- One-shot commands retain a two-minute inactivity timeout; an interactive shell
  may remain idle at the prompt until the user ends it or the connection is lost.

## Clearly labelled terminal transcript (1.8.4)
- Phone commands and accepted live-shell input are recorded as explicit source-labelled blocks and highlighted with a teal background and bold monospace text.
- TV output has its own blue label and normal monospace text. Stream chunks are grouped; echoed commands from the TV remain TV output rather than being mistaken for local input.
- Exit status and target information have muted styling; the empty state demonstrates the difference using sample output.
- Copy and export retain the source labels. Command history, clear output, active shell and terminal search are preserved.

## Direct terminal clear output (1.8.3)
- The terminal toolbar has a dedicated trash button (Clear output), separate from the overflow menu.
- Clears the displayed transcript immediately; command history, draft and any running shell remain intact.
- Clear output and history, export and text size remain in the overflow menu.

## Restrained glassmorphism (1.8.1)
- One soft tonal backdrop, translucent frosted panels, subtle edges, consistent teal accent and high-contrast text.
- Compact app bar and device list; grouped Install apps, Send files and Receive files actions.
- Standard bottom navigation, restrained corner radii and native touch feedback.
- No floating navigation, neon glows, layered reflections or live blur. Normal dialogs remain opaque for legibility. The effect is tinted translucency over a smooth backdrop, not live refraction.
- v1.8.2 softens the colorful adaptive launcher icon with a muted teal-blue-lavender palette and less saturated gold/mint arrows.
- All previous transfer, discovery, ADB terminal and setup-help capabilities are retained.

## Reliable connection (1.3.0)
- A connected-device foreground service remains running while the user has a selected TV,
  including when the activity is put in the background. The persistent notification has Disconnect.
- A lightweight, read-only ADB heartbeat runs every 10 seconds while idle. Failed connections
  are silently re-established using the existing authorized key, with slower retries while offline.
- Before starting an installation or file transfer, the app checks the transport again.
  If a safe preparation command (including creation of an empty install session) fails because
  the socket dropped, it reconnects and retries once. It does not replay installation commit,
  write/publish commands, or blindly resend an item whose result may be unknown.
- The TV serial and model (where available) are checked on reconnect. Reconnect cannot send a
  new public authorization key; if the TV requires approval again, disconnect and reconnect manually.
- Force stop, revoked ADB authorization, Wi-Fi loss, vendor battery restrictions or TV reboot can
  still interrupt a connection. The app does not hold a permanent CPU wake lock when idle.

## XAPK installation
- ZIP-format XAPK supports the common package-name.apk/base.apk formats, compatible ABI and
  density splits, and standard main/patch OBB expansion files under Android/obb/<package>/.
- APKs are installed atomically with Package Manager; standard OBB paths are validated against
  the actual binary APK manifest, and files are copied after successful commit with CRC/size checks.
- The app reports separately if the APK installed but the TV denied OBB storage access.
  Nonstandard XAPK variants, encrypted archives and arbitrary additional data paths are not supported.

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
git apply /path/to/Send-App-to-TV.patch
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
The APK was compiled, aligned and signature-verified. 92 JVM tests passed, including thumbnail archive limits, safe local browsing, package filtering, file sorting, receiving file protocol, terminal transcript, recovery, silent ADB authentication, heartbeat, XAPK/OBB, streamed shell-v2 frames and exit codes, legacy fallback, interactive input/interrupts, cancellation, UTF-8, and bounded history.
The binary manifest parser also read the actual signed app APK successfully.
Robolectric UI tests and a physical Android TV test were not run. Actual compatibility
with your model and network must be verified on your own devices.

## Attribution
Original project: DropTV by tanishdt. No license file was found at the upstream commit.
Keep this adaptation for personal evaluation; obtain permission from the upstream author
before publishing or redistributing a derivative.
