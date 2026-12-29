# Changelog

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

The previous 25 releases belong to the historical private repository; they have not been rewritten or relicensed.
