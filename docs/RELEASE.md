# Installation, signing and recovery

Tooth Data Zone 1.0.0-rc.10 (version code 16) is a release candidate for acceptance testing. Use fictional data. Clinical deployment requires an approved signing identity, a release security review, tested backup recovery, clinical validation and a device management policy. See the [RC6 audit](PRODUCTION_AUDIT.md).

## Get an evaluation build

1. On a disposable Android 8.0 or newer device, open the private repository while signed in. Choose **Actions → Android CI**, then a successful run on the intended commit.
2. Under **Artifacts** choose **tooth-data-zone-evaluation** for a separate first install or **tooth-data-zone-debug** for the debug package. Extract the ZIP in Files. Compare the extracted APK’s SHA-256 with the trusted Actions run summary. The accompanying `SHA256SUMS.txt` can detect accidental damage with `sha256sum -c SHA256SUMS.txt` on a workstation. A file and digest from the same archive cannot prove who distributed it. Open the APK using Android’s package installer. If required, allow installation from that trusted source temporarily, then disable the permission. The artifact expires after 14 days. Sign successive updates with the same key.
3. A workspace APK may have a different developer key from the Actions APK. Compare the signing certificate with the one used for the currently installed package. An Android preview size error means the viewer could not display the file. Download the ZIP and extract the APK locally.
4. On first launch configure the fictional clinic and an unlock method. Keep a PIN fallback and test recovery before relying on biometric access. The app requires no network connection or account.

Debug (`com.datazone.tooth.debug`) and release (`com.datazone.tooth`) use distinct sandboxes. Debug signing keys on temporary CI runners can change with every build. A debug install cannot be upgraded in place to the release package.

## Evaluate alongside an existing installation

Build the separate **TDZ Evaluation** app with `./gradlew :app:assembleEvaluation`. The APK in `app/build/outputs/apk/evaluation/` uses the package `com.datazone.tooth.evaluation`. Install it alongside an existing copy. It uses its own app storage, Keystore entries and database. Create a fictional clinic on first launch. Keep any existing app installed to retain access to its records.

## Verify a downloaded update

The app has no network permission or in-app updater. Download the intended artifact from the private GitHub Actions run over HTTPS. For a signed release or a consistently signed test channel, obtain the expected SHA-256 of the extracted APK from the trusted distributor and keep the original trusted APK used to install the app. Verify on a workstation with Python 3.11 or newer and Android Build Tools 35.

```sh
scripts/verify-update.py original.apk candidate.apk EXPECTED_SHA256_OF_CANDIDATE
```

The script requires a higher Android version code, an identical application ID, a matching single verified signing certificate and the expected file digest. Treat the original APK as a trusted input. The verifier deliberately rejects signer changes and same-version rebuilds. If the original signing key is unavailable, keep the existing installation and use the separate evaluation package on synthetic data.

### Milestone 9 upgrade

Use the same application ID and signing certificate. Check version code 16 and back up the source first. Confirm a restore in an independent empty evaluation installation. After updating, verify the register, chart, payments, photos and prescriptions. The app upgrades older Room schemas to 9. TDZ9 requires a Milestone 9 reader. See the [Milestone 9 guide](MILESTONE_9.md).

### Backups with position observations

If any examination contains a tilt or rotation observation, including a corrected or invalidated version, exported backups require 1.0.0-rc.4 or a later compatible reader. The app also reads earlier TDZ4 and TDZ5 backups. See [format details](MIGRATIONS.md).

## Update without clearing data

1. While the previous installation works, save an encrypted backup outside the device. Keep the password separate. Verify it and rehearse recovery on another empty installation. Versions earlier than 0.4.0 require a matching signed upgrade to a version with backups.
2. Verify the distributor, package, higher version code, APK hash and certificate fingerprint. Keep the existing clinic if the installer refuses the update. Never uninstall, reset app data, force a downgrade or remove the Keystore entries to fix a mismatch.
3. Install over the existing build only if the installer offers **Update**. A managed test device may use `adb install -r path/to/verified.apk`. After installation unlock with the existing credentials. Allow time for Room migrations.
4. Check patient counts, selected charts, appointments, history, attachments, currency balances and preferences. Verify reminders and schedules and create a new external backup. If validation fails, stop writing, preserve the installation and restore a known-good backup into a separate empty installation following [Security](SECURITY.md).

## Build and verify

Use the pinned Gradle wrapper and JDK 17. Configure Android Platform 36 and Build Tools 35.0.0 under `ANDROID_HOME`. Keep all secrets out of Gradle and public logs.

```sh
./gradlew :domain:test :app:testDebugUnitTest :app:testEvaluationUnitTest :app:testReleaseUnitTest
./gradlew :app:assembleDebug :app:assembleEvaluation :app:assembleDebugAndroidTest
./gradlew :app:assembleRelease :app:lintDebug :app:lintEvaluation :app:lintRelease :app:releaseInventory buildToolInventory
scripts/verify-release.sh
scripts/verify-test-apks.sh
python3 scripts/test-update.py
git status --porcelain app/schemas
```

Investigate schema differences before signing. Review all three lint reports, test results, the merged manifest, dependency inventory and the R8 mapping. Keep the mapping privately with the release provenance. The manifest check rejects unexpected permissions, debug flags, component exports, package or version changes, system backup, cleartext traffic and incorrect APK or 64-bit ELF alignment. Device testing and clinical review remain separate release gates.

`version.properties` is the version source. Before each distribution increase the positive integer `versionCode` monotonically and set a three-part `versionName` with an optional `-rc.N` suffix. Room schema and portable file format versions change independently. Build from a reviewed, clean commit.

## Sign on a trusted offline release host

Provision an approved keystore outside the checkout and secure its recovery under organizational controls. Retain the same signing identity for subsequent updates. Supply these variables to the signing process only, through a trusted secret manager with shell tracing disabled.

| Environment variable | Value |
| --- | --- |
| `TDZ_KEYSTORE` | Path to the external release keystore |
| `TDZ_KEY_ALIAS` | Approved signing alias |
| `TDZ_STORE_PASSWORD`, `TDZ_KEY_PASSWORD` | Store and private-key passwords |
| `TDZ_CERT_SHA256` | Independently approved certificate fingerprint, hex with optional colons |

Run `scripts/sign-release.sh` after verification. The script checks the certificate before signing, refuses the Android debug identity, enables v2 and v3 signing, validates the resulting APK and prints its SHA-256. It will not overwrite a prior signed output. Clear the variables in the parent process immediately. Archive `app/build/outputs/apk/release/tooth-data-zone-<version>.apk` securely. Verify the published artifact and signer again with `apksigner verify --verbose --print-certs` on the receiving side.

GitHub Actions builds the optimized **unsigned** release, tests JVM code and uploads reports, both test APKs and checksums. It holds no production signing material. A test certificate only validates the workflow. Never distribute a test-signed release.

## Dependency review

Use an isolated build machine with trusted local storage. Never import build outputs or caches from unknown sources. Gradle build caching defaults to off and the CI setup step disables shared caches. Keep the Kotlin plugin finding in the [audit](PRODUCTION_AUDIT.md) open until the fixed toolchain has been qualified.

Download the [OSV Maven ecosystem dump](https://osv-vulnerabilities.storage.googleapis.com/Maven/all.zip) on the build host. Generate and check the runtime and build-plugin inventories separately.

```sh
./gradlew :app:releaseInventory buildToolInventory
python3 scripts/audit-maven.py /path/to/Maven-all.zip
python3 scripts/audit-maven.py /path/to/Maven-all.zip build/reports/build-tools-maven.txt
```

An explicit version match returns a nonzero exit status. Review each affected range, including advisories without enumerated versions. Record the input digest, review date and decisions. The checker does not infer ranges. Review native libraries, the SDK, Gradle distribution, repositories, Actions and platform updates separately. No clinic data is used.

For the stable update channel and signing workflow, see [OTA release and recovery instructions](OTA.md).
