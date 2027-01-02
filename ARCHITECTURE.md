# Architecture

Send App to TV is an Android phone companion written primarily in Java. It connects to a compatible TV over the local network for installation, file operations, terminal commands and text input. This document describes the current preview source, not guarantees about every TV.

## Repository map

`app/src/main/java/com/aditya/sendapptotv/` contains app logic and screens. Android resources and the manifest are under `app/src/main/`; tests are under `app/src/test/`.

## UI and service

`MainActivity` extends `ThemedActivity` and binds to `TransferService`. The service keeps the endpoint and ADB link, runs work on executors, tracks progress and holds terminal output. Screens and helpers handle presentation and preferences.

## Connection and ADB

`TvDiscovery`, `LanProbe`, `Endpoint` and connection helpers find and describe targets. `AdbLink` implements classic ADB over an authenticated socket using Android Keystore. Its source notes one stream per socket and no TLS pairing. The TV must authorize the phone; use trusted networks and devices.

## Installation, files and input

Installation uses the `install/` package and service. File browsing uses local and TV helpers, while Wi-Fi send and receive have separate discovery and protocol helpers. `TerminalPanel` and `TerminalBuffer` present output; `AdbKeyboardCommands` supports TV text input. Device permissions and TV capabilities affect these paths.

## Feedback and verification

`FeedbackForm` and `FirebaseFeedbackClient` handle submitted feedback, anonymous Firebase authentication and optional bug-report logs. See [PRIVACY.md](PRIVACY.md) and [SECURITY.md](SECURITY.md). Automated tests complement, but do not replace, physical phone and TV testing. See [CONTRIBUTING.md](CONTRIBUTING.md) and [ROADMAP.md](ROADMAP.md).
