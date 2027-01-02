# Privacy

This document describes data handling in Send App to TV v3.4.0-preview. The app is open source; see the repository for the implementation. Behavior can change in later versions.

## Files and device access

The app accesses files and folders for browsing, transfer and installation. It declares external storage permissions, including all-files access on supported Android versions; Android may ask you to grant access. You can manage permissions in Android settings.

## Network and ADB

The app uses network access to discover and communicate with devices and to send files, commands or keyboard input to the device you choose. ADB requires authorization on the target and can perform powerful operations. Use trusted devices and networks, and disable debugging when finished. Internet access is also used for feedback described below.

## Feedback

Feedback is sent only when you submit it. The app uses Google Firebase Authentication with an anonymous account and writes to Firestore over HTTPS. It stores an authentication refresh token in app-private preferences. A submission includes the description, app version, Android version, anonymous user ID and a server timestamp; a rate-limit record is also maintained.

Bug reports can include diagnostic logs if you choose to include them; feature requests do not include logs. Review descriptions and logs before submitting and remove personal information. Google processes network requests as the service provider; consult Google's privacy information for its practices.

## Contact

For privacy questions or requests about submitted feedback, contact Aditya Raj at sendapptotv@gmail.com. Do not send passwords, ADB keys or other secrets. For security issues, see [SECURITY.md](SECURITY.md).
