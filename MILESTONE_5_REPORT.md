# Tooth Data Zone · Milestone 5 verification report

**0.6.0 (6) · Android 8.0+ · Room 6 · Evaluation candidate**

The implementation extends Milestone 4 at `7107613` on `feature/premium-ui-finance`. The clinic application remains offline. Builds and dependency review can require network access on a developer machine. The tests use fictional records. No production key or patient data is included.

**Release decision — Hold for clinical use.** No approved production signing credentials were available. The deployment owner must still validate the clinical workflows, independent recovery, signing identity, security and privacy controls on supported devices.

## What changed

| Area | Implementation |
| --- | --- |
| Confidentiality | The existing random database secret, SQLCipher, Android Keystore, PIN throttling, strong per-use biometric prompt, session timeout and secure screen flags remain in place. Credential decoding now checks sizes and structure and clears temporary buffers. The activity filters obscured touches. |
| Document transfer | Starting a picker or print job locks the clinic. A fresh unlock and confirmation are required. Financial PDFs, CSVs and original clinical file copies stream into passphrase-protected AES-256 ZIPs with neutral names. Receipts sent to Android printing leave the app’s protection. |
| Backup and restore | Manual and scheduled encrypted backups retain TDZ5 and read TDZ4. The new verifier authenticates every frame, structure and final marker. Daily or weekly rotation authenticates a synced candidate before atomic replacement. History records successful operations, timestamps and file digests. Restore checks the target, payment links, totals, file continuity, treatment ownership, foreign keys and SQLite integrity before committing. |
| Clinical safety | Shared validation rejects unsupported controls and hidden direction overrides. Patient edits, archive and restore confirmations check the profile timestamp. The repositories retain transactional duplicate review, chart revisions, treatment and payment constraints and reversible archives. |
| Patient register | The app uses a 50-row page and one extra row to detect another page, with bound cursor parameters and the patient ID as a tie breaker. A full TD identifier uses the primary key. New text searches cancel superseded queries. |
| Interface | Previous and next actions, actionable empty states, recovery guidance, secure export confirmation and lower-cost skeleton animation use the existing adaptive glass components and motion settings. |
| Release control | Centralized version metadata, R8 and resource shrinking, release manifest and native alignment verification, external signing with fingerprint checks, dependency inventory and CI artifacts. |

The schema comparison found the same 19 table definitions in versions 5 and 6. The migration adds only `backup_events` and its digest index. This device-specific table is intentionally excluded from portable backups. See [migration details](docs/MIGRATIONS.md).

## Security review

- The app requests biometric and legacy fingerprint access, notifications and boot completion. AndroidX adds a private signature permission. The launcher accepts no document or patient data. AndroidX’s profile receiver requires the privileged DUMP permission. The reminder receiver, provider and Room service are private. There is no internet or general storage permission.
- Source inspection found no direct Android log calls, stack-trace printing or standard output statements in the application and domain sources. SQLCipher’s Java logging target is disabled. A bounded inspection of the emulator’s available log buffer found zero hits for seven selected synthetic strings and no fatal exception markers. This sample cannot establish universal log safety.
- The release runtime inventory resolved 144 Maven coordinates. The offline OSV Maven review on 2026-12-21 found seven coordinate and advisory pairs across six advisories. None of the selected versions fell within the returned affected ranges. The dump SHA-256 was `fba46db611114251d41abb99531fb42b2a028e410a6dc6a77eb568cecce85057`.

| Component | Reviewed advisories | Version and highest listed fix |
| --- | --- | --- |
| Okio and Okio JVM | GHSA-w33c-445m-f8w7 | 3.9.1, fixed by 3.4.0 on the current line |
| Zip4j | GHSA-2pj2-gchf-wmw7, GHSA-2rpm-4x8c-pvqg, GHSA-q62h-jw38-24vh | 2.12.0, highest fix 2.11.3 |
| Kotlin standard library | GHSA-2qp4-g3q3-f92w, GHSA-cqj8-47ch-rvvq | 2.2.21, highest fix 1.6.0 |

This inventory check excludes native components embedded in AARs, build plugins, toolchains, the OS and unreported defects. Repeat review at release time and commission an independent mobile security assessment. See [scope and trust boundaries](docs/SECURITY.md).

## Executed verification

| Check | Observed result |
| --- | --- |
| Domain and app tests | 19 domain and 57 Android host tests passed with zero errors, failures or skips. The latter include 18 Compose tests. |
| Clinical and financial workflows | Host coverage includes registration, medical history, stale edits and archive requests, duplicate reviews, FDI surface validation, chart history, patient isolation, treatment completion, overlap rejection, currency and fee calculations, competing payments, outstanding balances and CSV. |
| Android migration and upgrade | On an Android 8.0 x86 emulator in airplane mode all five SQLCipher migration fixtures passed. The installed 0.5.0 synthetic clinic updated to 0.6.0 without a reset. A subsequent verification rejected the wrong PIN, unlocked the prior records, checked the secure-window flag, histories, visit and financial links, PDF signatures, private notification content and background lock. |
| Fresh phone installation | A separate Android 8.0 emulator passed the first-run security test and all five SQLCipher migrations. The test created an encrypted fictional clinic, checked that the stored file lacked a plaintext SQLite header and sample name, verified a wrong PIN rejection and successful unlock, restored an archived patient and checked the secure activity and background lock. All 18 network samples showed airplane mode on with no active default network. |
| Process interruption | The final debug build passed a two-process force-stop test. All 10,000 committed patients were active after interrupting an uncommitted archive update. SQLite quick check returned OK. |
| Backup and transfer | Host tests covered a wrong password, tampering, a late truncated file, rollback, verification without applying rows, an occupied destination, legacy files, linked clinical files, rotating copies and encrypted ZIP decryption. A transfer between independently keyed SQLCipher databases on the emulator preserved invoice totals, the chart, treatment plan, visit and attachment bytes. The restored invoice was exported, decrypted and checked for a PDF header. |
| Static checks and packaging | Debug, test and optimized unsigned release APKs built with JDK 17. Debug and release lint each returned zero errors and 16 version-update warnings. Room warns that the embedded Entry key and indexes do not carry into EntryVersion. The history entity declares its own composite primary key and image index. |
| Release gate | Version, permissions, component visibility, backup flags, alignment of the archive and 64-bit shared libraries passed. Both the debug APK and an older release failed the gate as intended. The release package contained no matching test names from the sample marker check or credential and clinic files from the extension check. |

Tests used a local JVM, Robolectric API 35 and software-emulated Android 8.0 devices at 960 × 640 and 390 × 840. See the [test instructions](docs/TESTING.md) for scope, reproduction and manual gaps. Device runs are separate from GitHub Actions.

### CI follow-up

The initial [push run](https://github.com/oliverhyar12-coder/Tooth-Datazone/actions/runs/50782473842) failed a phone pagination assertion while the [pull request run](https://github.com/oliverhyar12-coder/Tooth-Datazone/actions/runs/50782481521) passed. The test tried to scroll after the search header appeared, which can precede the first Room result. Waiting for the newest row passed three standalone runs, but the full suite exposed a second issue. A preceding phone test writes alphabetical order to the shared preferences. Each new UI fixture now initializes its order explicitly. The pagination test waits for the newest patient in the register, goes forward, back and forward again, then searches from page two for an ID on page one. The updated pagination test passed both GitHub jobs.

A separate [push run](https://github.com/oliverhyar12-coder/Tooth-Datazone/actions/runs/50830761169) timed out in the chart-to-timeline test while the [pull request](https://github.com/oliverhyar12-coder/Tooth-Datazone/actions/runs/50830769913) passed. A standalone reproduction timed out waiting for the completed procedure. The Complete action is available at both the planned and ongoing stages, so its presence alone cannot verify a transition. The test now waits for each confirmation dialog to close and the ongoing status to appear before selecting Complete. It passed six consecutive standalone runs with these checks. CI retains test results on failed checks and publishes the debug APK only after success. These follow-ups change tests, documentation and workflow reporting. The tested application code is unchanged.

### Performance measurements

The [register benchmark](docs/PERFORMANCE.md) used 10,000 synthetic patients on host SQLite 3.53.1. With the preceding cursor known, retrieving the final page dropped from 10.054 ms to 0.038 ms of median process CPU time. Exact ID lookup took 0.0045 ms versus 4.597 ms previously. Infix lookup still took 3.353 ms. These are SQL and row-fetch measurements. The separate Room test visited every record exactly once in each of the four sort orders.

In the full Robolectric run under concurrent build and emulator load, Room Flow medians over 21 post-warmup reads were 0.294 ms for the first page, 0.337 ms for the next, 0.171 ms for a full ID and 11.944 ms for the infix query. These wall-clock measurements include query dispatch and first emission.

| Debug build | Cold process launches in ms | Median | Locked-screen PSS in KiB | Median |
| --- | --- | ---: | --- | ---: |
| 0.5.0 | 3,964 / 5,889 / 3,249 | 3,964 | 41,362 / 41,416 / 41,793 | 41,416 |
| 0.6.0 | 4,147 / 4,568 / 3,346 | 4,147 | 43,293 / 42,423 / 42,834 | 42,834 |

The emulator used the same synthetic two-patient clinic, airplane mode and debug certificate. Each Activity Manager launch stopped the process first. Memory was sampled seven seconds after launch. An initial baseline run had a timeout, so the entire baseline was repeated on a running emulator. These three-sample medians increased by 183 ms and 1,418 KiB. They do not demonstrate an Android startup or memory improvement. The timed activity launches exclude PIN derivation and the open clinic. Software emulation, host load and cache state affect the results.

## Build, installation and distribution

The final unsigned release APK was 10,744,282 bytes. The debug APK was 22,583,156 bytes. The release script rejected missing credentials and a mismatched fingerprint. With a temporary QA identity it signed a separate copy, verified v2 and v3 signatures and passed the packaged checks. The optimized copy installed and opened clinic setup in airplane mode. The first automation attempt needed a terminal for the UI dump. The corrected setup check passed. The test identity, test-signed file and isolated release installation were removed. The existing debug clinic was retained.

The local debug APK used for verification had SHA-256 `6077031cb7305aee755d6665d37953f3a73b181107849b8c0672c0514a1098e2`. Extracting the local ZIP reproduced it byte for byte. Independent GitHub Actions builds can have different signatures and hashes. Use the debug package exclusively for evaluation. GitHub Actions runs on pushes and pull requests, and publishes debug and verification artifacts for successful runs. Check the run attached to the commit for remote results.

The [release guide](docs/RELEASE.md) covers installation, same-signer updates, version management, failure handling and secret custody. Keep the original installation intact. Back up externally and verify recovery on a separate device. Never use an uninstall to work around a signature mismatch.

## Remaining risks and required validation

1. Test hardware-backed key behavior, strong biometrics, enrollment changes and key invalidation on current, patched Android devices. Test overlays, lock races, screenshots, recording and vendor-specific device migration. Enforce managed keyboard, accessibility and device policies.
2. Rehearse full recovery on a separate physical device with realistic attachment volumes, interrupted storage operations, low disk space and independent reconciliation. Scheduled copies run only while unlocked and catch up on unlock. A lost device can take local snapshots and their saved secret with it.
3. Protect printed and extracted documents. AES ZIP compatibility requires a high-entropy export password. Metadata and file sizes can be visible. Test specific local providers, printers and readers. A successful structure check cannot detect a complete but stale backup.
4. Repeat tablet, phone and large-font workflows with clinicians. Review odontogram semantics, medical alerts, billing and both currencies. Benchmark GPU frame times, power and memory on target hardware. These tests do not establish a frame-rate target.
5. Establish role and access policy, independent audit review, retention and legal requirements for the intended jurisdiction. This is a single-dentist, local-device model. There is no centralized revocation, key escrow or tamper-proof audit service.

## Changed files

55 files belong to this change. Generated builds, device fixtures, credentials and working databases stay outside version control. Here A means added and M means modified.

```text
M  .github/workflows/android.yml
M  .gitignore
A  CHANGELOG.md
A  MILESTONE_5_REPORT.md
M  README.md
M  app/build.gradle.kts
A  app/schemas/com.datazone.tooth.data.database.ToothDatabase/6.json
M  app/src/androidTest/java/com/datazone/tooth/EncryptedUpgradeTest.kt
M  app/src/androidTest/java/com/datazone/tooth/InstalledUpgradeTest.kt
A  app/src/androidTest/java/com/datazone/tooth/ProcessRecoveryTest.kt
M  app/src/androidTest/java/com/datazone/tooth/RecoveryTest.kt
A  app/src/main/assets/licenses/Zip4j.txt
M  app/src/main/java/com/datazone/tooth/MainActivity.kt
M  app/src/main/java/com/datazone/tooth/core/security/CredentialVault.kt
A  app/src/main/java/com/datazone/tooth/core/security/ProtectedDocument.kt
A  app/src/main/java/com/datazone/tooth/data/database/BackupDao.kt
M  app/src/main/java/com/datazone/tooth/data/database/PatientDao.kt
A  app/src/main/java/com/datazone/tooth/data/database/RegisterQuery.kt
M  app/src/main/java/com/datazone/tooth/data/database/ToothDatabase.kt
M  app/src/main/java/com/datazone/tooth/data/repository/BackupSchedule.kt
M  app/src/main/java/com/datazone/tooth/data/repository/CareRepository.kt
M  app/src/main/java/com/datazone/tooth/data/repository/ClinicBackup.kt
M  app/src/main/java/com/datazone/tooth/data/repository/FinanceRepository.kt
M  app/src/main/java/com/datazone/tooth/data/repository/LocalDentalRepository.kt
M  app/src/main/java/com/datazone/tooth/data/repository/LocalPatientRepository.kt
M  app/src/main/java/com/datazone/tooth/presentation/components/Glass.kt
M  app/src/main/java/com/datazone/tooth/presentation/components/Inputs.kt
M  app/src/main/java/com/datazone/tooth/presentation/finance/Documents.kt
M  app/src/main/java/com/datazone/tooth/presentation/finance/Ledger.kt
M  app/src/main/java/com/datazone/tooth/presentation/patients/PatientList.kt
M  app/src/main/java/com/datazone/tooth/presentation/patients/PatientsViewModel.kt
M  app/src/main/java/com/datazone/tooth/presentation/settings/Automation.kt
M  app/src/main/java/com/datazone/tooth/presentation/settings/Settings.kt
A  app/src/sharedTest/java/com/datazone/tooth/RegisterFixture.kt
M  app/src/sharedTest/java/com/datazone/tooth/UpgradeFixtures.kt
M  app/src/test/java/com/datazone/tooth/LayoutTest.kt
M  app/src/test/java/com/datazone/tooth/PatientDataTest.kt
A  app/src/test/java/com/datazone/tooth/RegisterStressTest.kt
A  app/src/test/java/com/datazone/tooth/SecurityTest.kt
M  docs/FINANCE.md
M  docs/MIGRATIONS.md
M  docs/MILESTONE4.md
M  docs/PERFORMANCE.md
A  docs/RELEASE.md
M  docs/SECURITY.md
M  docs/TESTING.md
M  domain/src/main/kotlin/com/datazone/tooth/domain/Models.kt
M  domain/src/main/kotlin/com/datazone/tooth/domain/Validation.kt
M  domain/src/main/kotlin/com/datazone/tooth/domain/chart/ChartDraft.kt
A  scripts/audit-maven.py
A  scripts/benchmark-register.py
A  scripts/check-process-recovery.sh
A  scripts/sign-release.sh
A  scripts/verify-release.sh
A  version.properties
```
