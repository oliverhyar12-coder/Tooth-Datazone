# Tooth Data Zone · Milestone 8 validation

**Data Zone · Android 8+ · 1.0.0-rc.8 · version code 14 · evaluation only**

The review branch starts at `0f5dd9b` on `feature/premium-ui-finance`. Keep it separate from main pending review. All checks use fictional data. Read the [baseline audit and clinical workflows](docs/MILESTONE_8.md) before trying the build.

## Implementation and affected files

| Area | Files and change |
| --- | --- |
| Audit | `docs/MILESTONE_8.md` records the RC6 review and phase plan before implementation. |
| Storage | `ToothDatabase.kt`, `ClinicalDao.kt`, `CareDao.kt`, `RegisterQuery.kt`, `BackupDao.kt`, Room exports `7.json` and `8.json`. Existing SQLCipher key and patient tables remain in place. |
| Care | `Care.kt`, `ClinicalRepository.kt`, `ClinicalCare.kt`, `PatientRecord.kt`, `ClinicalRecord.kt`, `ToothTreatments.kt`, `ClinicTrends.kt`. Revision-bound review and critical acknowledgement, plan stages, progress, sessions and estimated and actual costs. |
| Media | `Photography.kt`, `DocumentImages.kt`, `Documents.kt`, `TransferProvider.kt`, `AndroidManifest.xml`, `app/build.gradle.kts`. Camera and picker, indexed clinical copies in encrypted attachment storage, zoom, comparison, point annotations and reversible archival. |
| Documents | `ClinicalDocuments.kt`, `ProtectedDocument.kt`, `Reports.kt`, `PatientFinance.kt`. Clinician-entered prescriptions with issue-time snapshots and native A4 rendering. Itemised invoices with exact quantity, tax, discount, payment and balance. |
| Finance | `Finance.kt`, `FinanceRepository.kt`, `EntryForms.kt`, `Ledger.kt`, `Analytics.kt`. Interactive trends and receipts by service. Invoice-currency credits retain original tender amount and quoted rate. No implied exchange rate or revenue from planned work. |
| Recovery | `ClinicBackup.kt`, `RecoveryChecks.kt`, `Automation.kt` and document transfer controls. Authenticated preview, recheck and transactional import. |
| Verification | `CareTest.kt`, `PatientDataTest.kt`, `LayoutTest.kt`, `MoneyTest.kt`, `UpgradeFixtures.kt`, `EncryptedUpgradeTest.kt`, `DocumentDeviceTest.kt`, `RecoveryTest.kt`, register and finance benchmark scripts, `check-offline.sh`, version, release and operator guides. |

The [migrations](docs/MIGRATIONS.md) add eight tables in Room 7 and one in Room 8. Foreign keys, indexes, patient checks and transaction boundaries protect associations. The portable TDZ8 format extends the 19 earlier tables with the nine clinical and financial relations. The importer still reads TDZ4, TDZ5 and TDZ6. Automatic backups run while unlocked and catch up at the next unlock. They rotate two private copies. Manual export to a selected destination protects against loss of the device.

## Verification

Follow [the test guide](docs/TESTING.md). Counts refer to individual tests, excluding repeated runs.

| Check | Observed result |
| --- | --- |
| Gradle, JDK 17 | Debug, debug Android test and evaluation APKs assembled. Release dependency inventory generated. Debug lint had 0 errors and 16 version-update warnings. Room also warns about embedded Entry keys and indexes. EntryVersion declares its own composite key. |
| Domain and Android JVM | 22 domain and 108 debug tests passed, no failures or skips. Includes 30 Compose layout tests on Robolectric, repository and financial invariants, reviewed allergy state, archived photo notes, incompatible preview rejection, exchange and invoice round trips, legacy restore, and 10,000 fictional patients. |
| Android 8.0 x86 emulator | Airplane mode enabled, Wi-Fi and mobile data disabled, no default network. Two document tests passed for native prescription and invoice generation and first-page A4 dimensions and transient provider round trip and discard. |
| Encrypted storage | All 7 encrypted migrations from schema 1 through 7 to 8 passed. All 3 recovery tests passed, including reopen, wrong-key preservation, and a portable transfer between independent SQLCipher keys with a clinical photo, prescription, plan, invoice and payments. Truncation was rejected with no partial import. The keys were on one emulator. |
| Package safety | Both candidate packages passed manifest, signature, digest and native alignment checks. Neither requests network or broad storage access. Both matched the corresponding local RC6 package and signer with version code 13 → 14. All 6 update-gate tests passed. |
| In-place debug update | The installed candidate test passed in airplane mode. It checked the secure window, PIN unlock, fictional clinic, patient and edited note from RC6, lock on backgrounding, and lack of Internet permission. |

The encrypted migration and recovery runs used the milestone build before the AndroidX image metadata change. The final debug JVM, native document and package checks used the updated build. No physical-device, signed production or external clinical acceptance is implied.

## Performance

SQLite 3.53.1 host CPU medians with 10,000 synthetic patients, 31 measurements after five warmups. Register first page 60.831 µs, ID lookup 7.080 µs, name infix 2,347.638 µs and final cursor page 36.414 µs. With 29,091 ledger entries, balance queries took 4.836 ms for USD and 0.799 ms for LBP. The shared-birth-date duplicate search took 2.349 ms. These are query measurements, excluding encryption, device storage, typing, composition and drawing.

The reopened Room register test on Robolectric API 35 measured medians across 21 observations after three warmups. The first 50 took 0.114 ms, next 50 took 0.109 ms, exact ID took 0.065 ms and infix search took 2.919 ms. These figures exclude UI latency. Device search under 200 ms remains unverified.

On a software-emulated Android 8.0 x86 device, Activity Manager force-stop and launch timing for the debug activity was 2,779 ms for the warmup, then 2,936, 3,144 and 3,512 ms. The 3,144 ms median exceeded the two-second goal. This measures launch to initial display. It excludes PIN entry and opening the clinic. Repeat with a release build on intended hardware. There is no measured 60 FPS result.

## Security and release gates

- AndroidX ExifInterface 1.4.2 replaces the platform metadata reader. Clinical images are re-encoded. A private expiring URI grant mediates camera output and encrypted ZIP sharing. PIN, biometrics, session lock, protected windows, device key wrapping and portable password-based recovery remain in use.
- The offline OSV Maven snapshot identified in [the earlier audit](docs/PRODUCTION_AUDIT.md) matched seven advisory/package pairs among 145 resolved release coordinates. Okio and Okio JVM 3.9.1, Zip4j 2.12.0 and Kotlin stdlib 2.2.21 exceed the listed fixed versions. This scan excludes embedded native components. The prior Kotlin Gradle plugin 2.2.21 finding CVE-2026-53914 remains open. Use trusted isolated builds pending a compatible toolchain upgrade.
- Clinical copies are lossy, up to 2048 pixels on the long edge. Preserve diagnostic originals separately. The prescription header uses a clinic monogram. Custom logo upload remains open. Plan each tooth separately. Confirm local prescription, signature, numbering, tax and retention requirements with qualified reviewers.
- Rehearse physical camera and picker round trips, rotation, biometric unlock, print and share destinations, cross-device restore, storage pressure and interrupted transfers. Verify smoothness, battery, accessibility and large media libraries on the intended tablets. External apps may retain exported material.
- This branch has no production signing or independent clinical, regulatory or security approval. Keep real records out of these test packages.

## Installation and upgrade

1. For a fresh trial use the evaluation APK on a test device. Extract the ZIP first if applicable. Verify the digest and package source. Use fictional data.
2. Before updating an existing test installation, make and verify a portable backup, then restore it in a separate empty clinic. Preserve the original and passphrase separately. See [recovery](docs/SECURITY.md).
3. Only update with a higher version of the same application ID and signer. Local debug keys and CI keys can differ. If Android refuses the update, leave the existing app installed and its data intact. Follow the [release guide](docs/RELEASE.md). Never clear storage to fix a signature mismatch.
4. Unlock after migration. Compare patients, charts, plans, balances by currency and media before accepting the result. Create a new verified archive. Older versions cannot read TDZ8. Preserve an independent pre-upgrade backup for rollback to a separate compatible installation.
