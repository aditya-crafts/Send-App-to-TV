# Changelog

## Development history

- **v1.0.0–v2.1.1:** Historical releases based on DropTV by tanishdt (https://github.com/tanishdt/DropTV), with additions and maintenance by Aditya Raj.
- **v3.0.0-preview onward:** Rewritten application developed and maintained by Aditya Raj, with newly implemented core components and separately authored additions carried forward. The integrated TV Keyboard is Aditya Raj's prior project. See [PROVENANCE.md](PROVENANCE.md) for review scope and limits.

Historical attribution is preserved; this statement is not a retroactive license grant.

## 3.4.0-preview

### Post-release verification (2027-01-02)
- The maintainer reports successful physical-device checks of the original signed preview APK. See [VERIFICATION.md](VERIFICATION.md) for scope and limits.
- Subsequent `main` CI passed build, unit tests, lint and APK identity checks. The original release files and tags remain unchanged.

### Changes
- Add Manual ADB keyboard mode alongside the existing Automatic paired keyboard.
- Send explicitly entered basic ASCII text using the connected ADB TV; provide directional controls, OK, Back, Delete and Enter for custom onscreen keyboards.
- Serialize keyboard input with existing ADB tasks and avoid logging typed text.
- Add six command construction and confirmation tests. Manual ADB typing depends on the focused app accepting injected text.

## 3.3.3-preview
- Show everyday-language recovery instructions instead of raw connection and transfer exceptions.
- Keep diagnostic details in Logs and preserve terminal command output.
- Add nine error-message regression tests.

## 3.3.2-preview
- Fix ongoing TV notification showing Completed instead of Connected after ADB authorization, commands or transfers.
- Distinguish unavailable connections from successful transfers; existing transfer result notifications are unchanged.
- Add six regression tests for connection notification wording.

## 3.3.1-preview
- Replace launcher artwork with the approved Ambient Transfer phone-to-TV emblem.
- Add a matching Android 13+ monochrome themed icon and safe adaptive-icon margins.
- No changes to transfer, keyboard or terminal functionality.

## 3.3.0-preview
- Introduce Ambient Glass: muted light and dark ambient gradients, layered cards and clearer dialog edges.
- Standardize screen typography to 24/20/16/12sp and align main layout spacing to an 8dp rhythm.
- Retain theme mode, Material You, Monochrome, Pure Black and interface scaling; keep transfer and keyboard workflows.
- Add typography size regression coverage.

## 3.2.7-preview
- Reflow fixed-width legal notices into left-aligned, naturally wrapped paragraphs, with separate header lines, readable text and scrolling.
- Preserve original MIT, Apache and third-party notice assets byte-for-byte.
- Add three formatter regression tests.

## 3.2.6-preview
- Add copyright, MIT license text and third-party notices under About Developer.
- Preserve existing licenses, historical provenance and all transfer and keyboard features.

## 3.2.5-preview (revision 2, version code 41)
- Persist the read/write URI permissions returned by Android Files for local phone folder selections, and release replaced/reset grants if neither setting still uses them. Preserve existing broad shared-storage access and local paths.
- Add a TV ADB directory browser with writable-folder selection, parent and internal storage navigation, and manual/reset fallback. Folder listing is read-only and serialized with existing ADB jobs.
- Add four remote folder navigation, framing, quoting and restricted-path tests.

## 3.2.5-preview
- Open Android Files when selecting the phone receive or file manager start folder in Settings. Start the picker at the selected folder when available.
- Validate local storage document IDs and preserve existing paths on cancellation or an invalid selection. Long-press a phone folder setting to reset it. The existing in-app transfer file browser and TV ADB path setting remain unchanged.
- Add three JVM tests for local document ID resolution and invalid path rejection.

## 3.2.4-preview
- Add TV architecture (supported ABIs) to common terminal commands using `getprop ro.product.cpu.abilist`.

## 3.2.3-preview
- Add Storage & transfers settings with separate phone receive, TV ADB destination and file manager start folders; reset each independently.
- Validate public TV paths, quote shell arguments, check/create writable TV destination, and use the chosen phone volume for free-space checks.
- Add optional notifications for confirmed file transfers and installations, with distinct failures; honor Android notification permissions and channel settings.
- Add four JVM tests for TV destination validation and shell quoting.

## 3.2.2-preview
- Apply the shared appearance theme to the Keyboard screen, including dialogs, system bars, interface scaling and all existing palette choices.
- Use shared glass cards, buttons and text fields instead of the standalone matte palette. Keep the keyboard protocol and controls unchanged.
- Open the email composer directly with the support address and subject populated; retain the copy fallback if no email app can open.

## 3.2.1-preview
- Group Settings into Appearance, Connection, Support and About Developer in that order.
- Simplify About Developer to Aditya Raj, GitHub, and Contact developer with the public support address sendapptotv@gmail.com.
- Open the email composer on tap; copy the address if none is available. No automatic email submission.
- Keep TV Keyboard, ADB, transfers, terminal and Firebase feedback unchanged.

## 3.2.0-preview
- Integrate the owner’s TV Keyboard v3.0.3 as a Keyboard destination in the main app, with separate secure Wi-Fi pairing and no ADB requirement.
- Retain the exact keyboard-only behavior, text-field gating and automatic keyboard opening; offer the last ADB TV IP as a manual-address hint.
- Move connection help into Settings, including the keyboard connection guide; present a troubleshooting link when an ADB scan finds no devices.
- Add four imported test harnesses (keyboard policy, live editor, TLS 1.2 and TLS 1.3) to the existing test suite.

## 3.1.1-preview
- Add a dedicated About developer page in Settings with Aditya Raj, GitHub profile link and current app version.
- Align included Firestore rules and feedback rejection guidance with a 10-second per-account cooldown. Existing Firebase deployment must be updated separately.
- Preserve all transfer, terminal and appearance functionality.

## 3.1.0-preview
- Add direct Firebase bug reporting and feature suggestions from Settings.
- Anonymous authentication only on explicit submit; no manual sign-in or share sheet.
- Optional bounded diagnostics for bug reports only; no logs for suggestions.
- Add create-only Firestore rules, field validation and a 60-second per-account cooldown, with private owner access via Firebase Console.
- Add six form validation and privacy tests.

## 3.0.6-preview
- Replace the Home appearance shortcut with a Settings gear.
- Move Appearance and Logs into Settings, with Home and Terminal as the only bottom tabs.
- Add local problem reports with optional diagnostic logs, copy and Android share sheet. No automatic submission.
- Preserve connection help, existing theme controls, terminal, transfer behavior, and app installer.
- Add four report-formatting and privacy tests.

## 3.0.5-preview
- Negotiate modern ADB frame sizes up to 1 MiB instead of forcing 4 KiB. Retain 4 KiB legacy limit for older peers.
- Stream base and split APKs directly to package-manager install sessions when supported, avoiding a temporary file and separate write/delete commands for every split.
- Fall back to the staged installation path only if direct streaming is unavailable before consuming source bytes. Never automatically replay a partially written package.
- Avoid the extra phone-side cache copy for standalone APKs; archives still require local inspection.
- Fill outgoing frames from short-reading ZIP streams and improve SYNC chunk packing for file uploads.
- Allow up to three minutes for TV package-manager commit to return; actual installation still depends on the TV.
- Add six deterministic transport/streaming tests.

## 3.0.4-preview
- Removed repeated PHONE COMMAND, PHONE INPUT and TV OUTPUT labels from terminal transcripts and examples.
- Mint/teal local prompts and warm amber TV responses, with contrast-adjusted colors for light and dark mode. Muted compact statuses; errors use the theme danger color.
- Removed command background bands and repeated same-device header lines.
- Keep streamed remote output spans coalesced and preserve command history, search, copy and export.
- Added two tests for streaming span coalescence and compact device/status text; updated existing source-separation tests.

## 3.0.3-preview
- Added live per-item progress for ADB uploads and installation, based on bytes acknowledged by the TV.
- Show preparation, split APK upload/registration, installation-session commit, and OBB copy stages separately.
- Show an indeterminate bar during package-manager commit, not a fake percentage.
- Keep success/failure/cancellation and confirmed item totals visible until dismissed or replaced. A successful APK commit is required before reporting installation success.
- Added five progress-state regression tests.

## 3.0.2-preview
- Fixed invisible Connection help card text and icons caused by the opaque foreground drawable. Use a mask-only touch ripple instead.
- Restored the complete standard Android TV setup instructions.
- All Java source, including the home screen, terminal, and ADB implementation, is unchanged from 3.0.1-preview.

## 3.0.1-preview
- Restored the v2.1.1-style home header, connection and device rows, transfer list, icon navigation, and glass palette.
- Restored log panel and colored ADB commands.
- Keep the terminal page mounted across tab changes and explicitly show it when selected.
- No changes to ADB transport, terminal command handling, discovery, or transfer protocols.

## 3.0.0-preview
- New namespace matching the existing application ID.
- Reimplemented ADB transport, identity handling, foreground transfer service, install sessions and home navigation.
- Retained separately authored browser, appearance, terminal, discovery, setup help and compatible Wi-Fi transfer features.
- Added MIT license for original contributions, with separate third-party notices.
- New ADB authorization may be needed; hardware validation and complete split-package regression testing pending.

The previous 25 releases (v1.0.0–v2.1.1) are historical DropTV-based editions and have not been rewritten or relicensed.
