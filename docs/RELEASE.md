# Installation, signing and recovery

Tooth Data Zone 0.6.0 is an evaluation candidate. Use fictional data. Clinical deployment requires an approved signing identity, a release security review, tested backup recovery, clinical validation and a device management policy.

## Get an evaluation build

1. On a disposable Android 8.0 or newer device, open the private repository while signed in. Choose **Actions → Android CI**, then a successful run on the intended commit.
2. Under **Artifacts** download **tooth-data-zone-debug**. Extract the ZIP in Files. Open the APK using Android’s package installer. If required, allow installation from that trusted source temporarily, then disable the permission. The artifact expires after 14 days.
3. A workspace APK may have a different developer key from the Actions APK. Compare the signing certificate with the one used for the currently installed package. An Android preview size error means the viewer could not display the file. Download the ZIP and extract the APK locally.
4. On first launch configure the fictional clinic and an unlock method. Keep a PIN fallback and test recovery before relying on biometric access. The app requires no network connection or account.

Debug (`com.datazone.tooth.debug`) and release (`com.datazone.tooth`) use distinct sandboxes. Debug signing keys on temporary CI runners can change with every build. A debug install cannot be upgraded in place to the release package.

## Update without clearing data

1. While the previous installation works, save an encrypted backup outside the device. Keep the password separate. Verify it and rehearse recovery on another empty installation. Versions earlier than 0.4.0 require a matching signed upgrade to a version with backups.
2. Verify the distributor, package, higher version code, APK hash and certificate fingerprint. Keep the existing clinic if the installer refuses the update. Never uninstall, reset app data, force a downgrade or remove the Keystore entries to fix a mismatch.
3. Install over the existing build only if the installer offers **Update**. A managed test device may use `adb install -r path/to/verified.apk`. After installation unlock with the existing credentials. Allow time for Room migrations.
4. Check patient counts, selected charts, appointments, history, attachments, currency balances and preferences. Verify reminders and schedules and create a new external backup. If validation fails, stop writing, preserve the installation and restore a known-good backup into a separate empty installation following [Security](SECURITY.md).

## Build and verify

Use the pinned Gradle wrapper and JDK 17. Configure Android Platform 36 and Build Tools 35.0.0 under `ANDROID_HOME`. Keep all secrets out of Gradle and public logs.

```sh
./gradlew :domain:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
./gradlew :app:assembleRelease :app:lint :app:lintRelease :app:releaseInventory
scripts/verify-release.sh
git status --porcelain app/schemas
```

Investigate schema differences before signing. Review both lint reports, test results, the merged manifest, dependency inventory and the R8 mapping. Keep the mapping privately with the release provenance. The manifest check rejects unexpected permissions, debug flags, component exports, package or version changes, system backup, cleartext traffic and incorrect APK or 64-bit ELF alignment. Device testing and clinical review remain separate release gates.

`version.properties` is the version source. Before each distribution increase the positive integer `versionCode` monotonically and set a three-part `versionName`. Room schema and portable file format versions change independently. Build from a reviewed, clean commit.

## Sign on a trusted offline release host

Provision an approved keystore outside the checkout and secure its recovery under organizational controls. Retain the same signing identity for subsequent updates. Supply these variables to the signing process only, through a trusted secret manager with shell tracing disabled.

| Environment variable | Value |
| --- | --- |
| `TDZ_KEYSTORE` | Path to the external release keystore |
| `TDZ_KEY_ALIAS` | Approved signing alias |
| `TDZ_STORE_PASSWORD`, `TDZ_KEY_PASSWORD` | Store and private-key passwords |
| `TDZ_CERT_SHA256` | Independently approved certificate fingerprint, hex with optional colons |

Run `scripts/sign-release.sh` after verification. The script checks the certificate before signing, refuses the Android debug identity, enables v2 and v3 signing, validates the resulting APK and prints its SHA-256. It will not overwrite a prior signed output. Clear the variables in the parent process immediately. Archive `app/build/outputs/apk/release/tooth-data-zone-<version>.apk` securely. Verify the published artifact and signer again with `apksigner verify --verbose --print-certs` on the receiving side.

GitHub Actions builds the optimized **unsigned** release, tests JVM code and uploads reports and a debug APK. It holds no production signing material. A test certificate only validates the workflow. Never distribute a test-signed release.

## Dependency review

Run `:app:releaseInventory` and download the [OSV Maven ecosystem dump](https://osv-vulnerabilities.storage.googleapis.com/Maven/all.zip) on the build host. Run `python3 scripts/audit-maven.py /path/to/Maven-all.zip`. Review every printed affected range against the installed version, including entries without enumerated versions. Record the input digest, review date and decisions. The script flags explicit version matches and does not infer version ranges. Separately review bundled native libraries, tools, repositories, Gradle plugins, Actions and platform updates. No app data is involved in this process.
