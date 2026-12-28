# Version history

Historical release snapshots reconstructed from the 25 saved source patches. Tags refer to original snapshot contents; commit dates are recovery dates, not original publishing dates. Known issues include confirmed reports and explicitly labelled limitations/preferences.

| Version | Release | Known issues / subsequent fix |
|---|---|---|
| [v2.1.1](docs/personal-releases/v2.1.1.md) | Fix Wi-Fi file timestamp metadata | Fix for the reported metadata error; third-party TV finalization still requires physical-device retest. No further confirmed regression. |
| [v2.1.0](docs/personal-releases/v2.1.0.md) | Direct Wi-Fi sending | CONFIRMED: TV received all bytes but failed finalization because file header omitted last_modified. Fixed in 2.1.1. |
| [v2.0.0](docs/personal-releases/v2.0.0.md) | Thumbnails, unified install and appearance | Physical-device appearance/thumbnail behavior remains unverified; no newly reported regression. |
| [v1.9.1](docs/personal-releases/v1.9.1.md) | Edge-to-edge file browser | File/app thumbnails and unified install tabs were not implemented until 2.0.0. |
| [v1.9.0](docs/personal-releases/v1.9.0.md) | Built-in file manager | Broad shared-storage access required for full browsing; files lacked thumbnails and browser still had surrounding card margins. |
| [v1.8.5](docs/personal-releases/v1.8.5.md) | Automatic receive acceptance | Any local device can offer files while receiver is open; use a trusted LAN. |
| [v1.8.4](docs/personal-releases/v1.8.4.md) | Separate terminal command and output | No new regression recorded; UI hardware test not performed. |
| [v1.8.3](docs/personal-releases/v1.8.3.md) | Visible terminal clear output | Phone input and TV response were still difficult to distinguish; addressed in 1.8.4. |
| [v1.8.2](docs/personal-releases/v1.8.2.md) | Softer launcher icon | Launcher mask and themed icon colors vary by device. |
| [v1.8.1](docs/personal-releases/v1.8.1.md) | Restrained glassmorphism | Glass is simulated translucency, not optical/live blur. |
| [v1.8.0](docs/personal-releases/v1.8.0.md) | Clean Material theme | User preferred restrained glassmorphism (1.8.1); this was a design preference, not functional failure. |
| [v1.7.2](docs/personal-releases/v1.7.2.md) | New Android package ID | New package installs separately; previous app preferences and ADB authorization do not migrate. |
| [v1.7.1](docs/personal-releases/v1.7.1.md) | Colorful launcher icon | User later preferred a softer icon (1.8.2). |
| [v1.7.0](docs/personal-releases/v1.7.0.md) | Wi-Fi receive | Manual receive approval was extra friction; changed in 1.8.5. Receiving must remain open. |
| [v1.6.3](docs/personal-releases/v1.6.3.md) | Connection help cards | No new regression recorded. |
| [v1.6.2](docs/personal-releases/v1.6.2.md) | Rename to Send App to TV | No new functional regression recorded; the external Play Protect scan recommendation cannot be controlled by the app. |
| [v1.6.1](docs/personal-releases/v1.6.1.md) | Connection help cleanup | Standard connection instructions were still inline rather than a card; addressed in 1.6.3. |
| [v1.6.0](docs/personal-releases/v1.6.0.md) | Airtel Xstream setup guide | User preferred the guide inside Connection help (moved in 1.6.1); firmware-specific setup is not universal. |
| [v1.5.1](docs/personal-releases/v1.5.1.md) | Readable command picker | No additional regression was recorded. |
| [v1.5.0](docs/personal-releases/v1.5.0.md) | Advanced terminal | Common command headings and command text were difficult to distinguish; fixed in 1.5.1. |
| [v1.4.0](docs/personal-releases/v1.4.0.md) | ADB terminal | Initial terminal lacked advanced controls requested later. |
| [v1.3.0](docs/personal-releases/v1.3.0.md) | Reliable connection and XAPK | Actual device behavior may vary and XAPK OBB handling has limitations; see version documentation. |
| [v1.2.0](docs/personal-releases/v1.2.0.md) | Friendly TV discovery | Previous signing key was unavailable when this build was produced; upgrading 1.0/1.1 requires uninstalling. Background connection aborts reported and addressed in 1.3.0. |
| [v1.1.0](docs/personal-releases/v1.1.0.md) | Material Glass theme | Device names still could show raw ADB IDs; later addressed in 1.2.0. |
| [v1.0.0](docs/personal-releases/v1.0.0.md) | First personal TV Relay build | Raw discovery labels could show ADB serials instead of friendly TV names (addressed in 1.2.0). |
