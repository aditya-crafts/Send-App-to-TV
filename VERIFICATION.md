# Preview verification

- Resource compilation/linking with Android SDK 35: passed.
- Java source compilation against SDK 35: passed (ECJ, Java 8 target).
- JUnit 4 test execution: 61 passed, 0 failed. These tests cover retained protocol helpers, terminal transcript and rules, device discovery helpers, and adapted XAPK manifest/OBB validation. They do not exercise the rewritten ADB transport or UI on a TV.
- DEX conversion and APK alignment: passed.
- APK v2/v3 signature verification: passed.
- APK ID: com.aditya.sendapptotv; version code 27; version name 3.0.1-preview.
- Certificate SHA-256 matches the earlier local release signer: 907f4c155627842a387ea2899d8c76e997fb532442d54af77ba1edaf31d59b48.
- Full Gradle build/lint and real Android/TV testing were not performed in this environment. The included GitHub workflow builds and runs the unit tests on push.

Important: This is a migration preview, not a verified replacement for v2.1.1. Do not overwrite your historical GitHub tags or install over the working app unless you are willing to test potentially incomplete behavior. Installing an older version over this newer version may require uninstalling first and losing local settings.

The ADB transport, transfer service, terminal panel and buffer, discovery, and Wi-Fi protocol source files were verified byte-for-byte unchanged from 3.0.0-preview. Restored UI has not been visually compared on a physical Android device.
