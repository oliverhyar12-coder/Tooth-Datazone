# Milestone 6 · Production validation and clinical reliability

Tooth Data Zone by Data Zone · Android 8.0+ · 1.0.0-rc.1 · version code 8

This candidate is for acceptance testing with synthetic data. It uses the existing native Compose app and maintains the main, debug and evaluation package identities. Room stays at schema 6. The release keeps the existing SQLCipher database, Android Keystore integration, PIN and supported strong biometric unlock, session locks and protected exports.

## Changes reviewed

| Area | Scope and change |
|---|---|
| Ledger | Check an identical active new patient payment within the invoice write transaction. Compare invoice, amount, date, payment method and description. A distinct same-day payment needs a distinct receipt reference. Existing revision, currency and outstanding balance checks still run. Expense category duplicates now give consistent feedback across SQLite drivers. |
| Recovery | Check recovered active payment dates and categories against the invoice and require a valid finding for linked treatment completions. Any failed logical or foreign-key check rolls back the restore. Legacy TDZ4 and TDZ5 archives keep the same format. |
| Dashboard | Compute the monthly, previous-month and daily headline totals without allocating charts and expense distributions for those three summaries. Cash totals remain in integer minor units with currencies reported separately. |
| Interface | Phone swipes move one drawn glass indicator. The glass card background uses one cached tint gradient. Tablet sidebar, patient split pane, pediatric and adult odontograms and payment screens use their existing navigation. |
| Distribution | The new evaluation build has a separate package and its own storage. GitHub Actions builds the Android variants, runs host tests and lint, verifies release metadata and publishes an evaluation APK. Use the workspace APK for updates to workspace-signed installations. Private GitHub runners can sign future builds with different debug keys. |

## Test results

The final host suite passed 81 tests with zero failures or skips. It includes 19 JVM domain tests and 62 Robolectric tests, including the 19 Compose tests. The Room fixture migrates all five prior schema versions. The stress fixture reopens storage and traverses 800 pages across four orders with 10,000 synthetic patients.

The financial tests verify partial and full payments, input polarity and decimal precision, insufficient balances, recurrence, currency separation, expenses, CSV escaping and reconciliation. New cases cover concurrent repeats of a partial payment, a separate referenced payment, duplicate expense categories, transaction rollback on recovery of an authenticated but inconsistent archive, and preservation of archived payment history after an invoice correction.

Clinical and UI tests cover chart revisions and invalidation, FDI adult and pediatric tooth selection, cross-patient isolation, treatment-to-invoice linkage, chart zoom and phone and tablet layouts. The host suite also covers rejected PINs, idle locking, encrypted backup and document protection using synthetic fixtures and simulated Android services.

The debug, standalone evaluation, instrumentation and optimized unsigned release APKs compiled with JDK 17. Android lint completed for the debug, evaluation and release variants with zero errors. The packaged release passed the version, permissions, exported-component and 16 KiB alignment checks. Production signing requires an approved key and certificate. The repository and build environment contain no production signing inputs.

The Android 8 emulator accepted the regular candidate over a workspace-signed 0.6.0 installation in airplane mode. It also installed the distinct candidate evaluation package alongside it. The first device instrumentation attempt to read the synthetic clinic exceeded its 300-second authentication deadline on the software emulator. Package installation and signer verification do not establish successful data access. Use the device verification procedure and complete this gate before clinical deployment.

## Security review

Reviewed the manifest permissions, authorization boundaries, encrypted database opening, session locking, transaction guards, exported file paths, recovery checks, audit records and build signing. The release manifest permits biometric prompts, notifications and the boot reminder receiver. No internet or broad storage permission is required. The app requires fresh authentication for sensitive document export and printing. Exported PDFs and CSVs are protected in password-encrypted ZIPs. Android print services and user-extracted copies can leave readable data outside the app.

Local audit records support review and stale-write protection. They have no trusted external timestamp or independent tamper-evident ledger. Biometrics, OS privacy settings, device key recovery, capture controls and external print behavior require testing on managed hardware. Review native AAR contents and build tooling separately from the resolved Maven dependency inventory.

The OSV Maven snapshot downloaded over HTTPS on 2026-12-21 reported seven advisory/package pairs across 144 resolved coordinates. The resolved versions were above the fixed versions in all seven reviewed pairs. The snapshot SHA-256 is `386a99214f70044647401d5a3e8286d25930a03843c14841c4ddf198817d1a8b`. This review excludes native binary contents, toolchain components and unpublished issues.

## Performance

A fresh register benchmark on 10,000 synthetic rows measured 34.0 µs for the first page, 4.5 µs for exact ID, 2.184 ms for name substring search and 37.3 µs for the last page with a known cursor. A JDK 17 test over 10,000 synthetic day/category totals produced identical sums and measured 1.371 ms for building a report to read its total and 0.264 ms for summing directly. Both results are host CPU medians. [Methods and hardware limitations](docs/PERFORMANCE.md)

## Update verification

GitHub Actions artifacts are a manual HTTPS distribution channel. The app has no runtime updater. The workstation verifier compares an independently trusted APK digest, original APK signature, package name and Android version code. Android performs installation and enforces signing continuity. Keep the old installation if either verifier rejects the update. The evaluation variant allows a fresh installation alongside the old clinic and cannot read or transfer its data.

## Physical-device acceptance checklist

- Verify challenge, fallback PIN and automatic lock after timeout, backgrounding and restart on the supported Android versions and enrolled biometric hardware.
- Run an M1 and M5 upgrade on a device using knowledge of the installed signer. Check patient IDs, archived records, allergies, notes, charts, appointments, documents and payment balances. Validate portrait, landscape, dark mode and tablet keyboard control.
- Review adult, primary and mixed dentition with a licensed dentist. Validate chart corrections, treatment stages and audit visibility. Compare invoice balances and USD/LBP reports against independently calculated synthetic fixtures.
- Make a portable backup to authorized storage and verify its digest. Recover it into a fresh installation and compare clinical and financial records. Test interruption, insufficient storage and a failed restore. Keep a second encrypted external copy and its passphrase separately.
- Confirm readable documents are visible only to the intended recipient. Check the device printing and file provider policies. Benchmark startup, frame times, memory and battery on representative hardware.
- Approve dependency exceptions, privacy obligations, clinical protocols and the signing certificate. Sign on a trusted offline release host and verify the signed APK before distribution.

Installation, signer checks and recovery steps are described in [Installation and recovery](docs/RELEASE.md). See [the security guide](docs/SECURITY.md) for the device, storage and offline threat boundaries.
