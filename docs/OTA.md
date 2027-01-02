# Stable Android updates

Base commit `016a223` on milestone-9. The existing release pipeline verifies package permissions, signs with apksigner and checks version and certificate when a candidate is supplied. The app uses an authenticated ClinicBackup exporter, encrypted SQLite and additive Room migrations. GitHub reports the source repository as public. This implementation adds a build-time update feed, release-only network and install permissions, a connected WorkManager check and a user-confirmed installer flow. The current Room schema stays at 9.

## Configure release signing and distribution

1. Create the GitHub environment **android-production**, protect stable version tags and restrict release approval to the maintainers. Use environment secrets `TDZ_KEYSTORE_B64`, `TDZ_KEY_ALIAS`, `TDZ_STORE_PASSWORD` and `TDZ_KEY_PASSWORD`. Supply the base64-encoded existing release keystore. Set the environment variable `TDZ_CERT_SHA256` in GitHub Actions **Variables** to the approved certificate fingerprint. Keep a separately secured offline copy of the signing key. Use the same signer for every compatible update.
2. Public repositories default to the GitHub stable release feed at `https://github.com/OWNER/REPOSITORY/releases/latest/download/tdz-update.json`. For a private repository, set the repository variable `TDZ_UPDATE_FEED` to a separate clinic-controlled HTTPS static endpoint, for example `https://updates.example.org/clinic/tdz-update.json`. Restrict access through the clinic VPN or managed network with a trusted HTTPS certificate. Use the same host and directory for the APK and manifest. Copy the signed APK first, verify it and its checksum, then publish the manifest atomically. Keep the versioned APK URL immutable. The client uses no accounts or tokens and cannot read a private GitHub Release directly. Private mirroring is an operator deployment step. The workflow publishes the signed source assets to the repository's own Releases.
3. After review, set a stable `versionName` such as `1.0.0` and increase `versionCode` above the installed and published builds. Commit and push an annotated matching tag such as `v1.0.0`, with a concise user-facing changelog. The workflow builds and tests the source before the protected signing job, verifies the signed APK and compares package, signer and increasing code against the latest stable asset. Approve the signing job to publish. The workflow stages assets on a draft before marking it latest. A failed upload leaves a draft for a maintainer to inspect and remove before retrying. Never replace a published APK in place. To withdraw a release, remove it from the stable channel and ship any correction with a higher version code.
4. The first OTA-capable release is installed manually from its approved distribution source. Android requires the same application ID and signer for an in-place update. Milestone 9 workspace and GitHub evaluation/debug packages may have different package IDs and keys. Keep the old installation and use a verified encrypted backup and restore into a separate empty clinic to transfer records from those packages.

## Operator workflow

On launch the OTA build enqueues a one-time update check. WorkManager also requests a daily check when connectivity is available. Network and scheduling constraints can delay the work. Normal debug, evaluation and unconfigured release builds remain offline-only.

Unlock the clinic to review an update. **Remind me later** suppresses the offered version for 24 hours. If prompted, enable **Allow from this source** for Tooth Data Zone in Android Settings and unlock the clinic again. Enter and confirm a strong recovery passphrase. Progress is displayed during the download. After the APK verifies, the app creates and verifies an encrypted recovery snapshot in private storage, then hands the APK to Android PackageInstaller. The clinic locks before Android displays its installation confirmation. The system's confirmation, policy and managed-device restrictions apply.

A failed or interrupted download can be retried from the beginning. If Android cancels or rejects the install, unlock and try again. File size and SHA-256 must match the release metadata, package and code must match the newer advertised release, and the candidate must have the installed app's single signing certificate. The OS performs its own APK signature and update checks. No installer session starts when verification or backup fails. Update requests carry no patient data, GitHub token or clinical identifier.

The newest verified pre-update snapshot has its own slot alongside scheduled backups. Export it in Settings under **Automatic backups**, even when scheduling is off, then store the passphrase separately. A verified in-place update keeps the Room 9 database and Keystore. Future releases must ship additive migrations for all supported installed versions. To recover after a migration failure, preserve the failed installation and restore a verified copy in an empty compatible installation. Do not downgrade an existing database.

## Verify a candidate locally

Use JDK 17, SDK 36 and build tools 35.0.0. Supply the same feed as the intended build.

```sh
./gradlew -PtdzUpdateFeed=https://updates.example.org/clinic/tdz-update.json \
  :domain:test :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
TDZ_OTA=1 scripts/verify-release.sh
python3 scripts/test-update.py
```

Before clinical rollout, rehearse automatic discovery, permission denial, interrupted download, Android cancellation and successful installation on an Android 8 device and a current managed phone or tablet. Use two approved test APKs with matching signers and increasing codes, a controlled HTTPS feed and fictional records. Reopen the updated clinic and compare patient history, odontogram findings, the financial ledger and settings. Export and restore the automatic copy on a separate device. Inspect the new version and repeat with the network unavailable.
