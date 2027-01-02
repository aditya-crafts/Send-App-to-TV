# Release process

The draft release workflow is a starting point. Its signing and release-creation path has not yet been tested end to end. Do not publish a stable release until the physical-device checks in [TESTING.md](TESTING.md) pass.

## Signing setup

The maintainer must configure the original release signing key securely. Use the same key as existing releases to preserve Android upgrade compatibility; do not generate a replacement casually. Never commit the keystore or passwords, or post them in issues, pull requests or logs.

In GitHub Actions, the workflow expects these secrets: `RELEASE_KEYSTORE_BASE64` (the base64-encoded keystore), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`. The repository variable `RELEASE_CERT_SHA256` must contain the trusted signing certificate's SHA-256 fingerprint. Verify it independently against a trusted existing release, not only against the key being configured.

Configuring these credentials gives the workflow access to the signing key. The maintainer should review the workflow and GitHub access controls before entering them. Keep a secure backup of the original key outside the repository.

## Prepare a draft

1. Choose a tested commit on main. Update the app version and changelog, complete the physical-device matrix in [TESTING.md](TESTING.md), and resolve release blockers.
2. Create a tag `v<versionName>` pointing to that commit. It must match `versionName` in `app/build.gradle`, and the commit must be an ancestor of main.
3. In Actions, run **Draft release** from main and supply the tag. The workflow runs tests, lint and a release build, then signs and verifies the APK and creates a draft. A hyphenated tag is marked prerelease.
4. Inspect the run, artifacts, signing certificate and checksums. Review the draft's APK and source archive, replace all TODO notes with features, fixes, known issues and test results, and verify the upgrade path on real devices.
5. Only the maintainer publishes after reviewing the draft and confirming all gates pass. A failed or untested signing path is not a release.
