# RC6 production-readiness audit

**Decision — Hold clinical deployment.** Test with fictional records. The checks here establish specific behavior under defined conditions. They cannot establish clinical accuracy, regulatory compliance or safe operation on a particular dentist's device.

## Scope

Reviewed the Android app and Kotlin domain modules, exported Room schemas, migration registry, packaging, CI configuration, tests and operating guides against RC5 (`db84456`). Traced patient identity, payment references and currency from Compose forms through view models and repositories to SQLite. All fixtures were synthetic. No server, extra runtime permission, database migration or new clinical workflow was required.

## Findings and changes

Priority reflects the potential impact on a clinic. It is independent of any third-party vulnerability score.

| Priority | Finding | Change and regression coverage |
| --- | --- | --- |
| Critical | A payment or appointment draft could follow a patient switch. | Bind the draft to the intended patient. Confirm before discarding data when switching patients. Compose tests switch patients during billing and scheduling. |
| High | Edited or restored payments could duplicate revenue. A corrected procedure could be billed again. | Detect matching active payments during mutations, follow procedure revisions and recheck invoice balances in the transaction. Test concurrent payments, multi-step corrections, reversal and currency separation. |
| High | Stale archive confirmations and inconsistent dates could change the wrong record or clinical chronology. | Use the reviewed record version, protect birth dates against existing exam dates and validate plan completion order including same-day examinations. |
| High | Removing a PIN without proving biometric recovery could strand records. Key cleanup failure could obscure a successful PIN change. | Require fresh biometric proof bound to the same database secret. Verify writes and distinguish cleanup failure after commit. Test software-key state changes and cleanup failures. Physical biometric testing remains open. |
| High | An authenticated backup could contain invalid typed values or inconsistent chart and ledger links. | Check field types, lengths and UTF-8. On restore, verify links, anatomy, archives, payment currency, balances and revision consistency before commit. Exercise malformed files, cross-patient references and rollback. |
| High | Large files could exhaust memory and modal windows could miss input protections. | Bound provider reads, sample receipt images, stream attachment parts and extend protected input and idle tracking to dialogs. Cover oversized and truncated files, missing parts and obscured input. |
| High | A stale 3D frame or a dentition change could select an unintended tooth. | Require matching render size and camera state and constrain selection to valid teeth. Test mixed dentition, selection and model controls. |
| Medium | Narrow windows or large text could hide clinical actions. | Wrap toolbars, scroll short layouts, share the 2D and 3D zoom controls and describe state to accessibility services. Exercise alerts, effective touch sizes, zoom and reset on a 320 dp phone and controls in a shallow tablet window. |
| Medium | The dashboard materialized a full debtor list for a single sum. Duplicate review loaded unnecessarily broad results. | Aggregate balances separately in SQL, page through debtors, narrow duplicate candidates and share date observations. Compare results with the previous queries on identical synthetic data. |

## Verification

| Environment | Result and scope |
| --- | --- |
| JDK 17, Gradle 8.13, Android SDK 36 | Debug APK, debug instrumentation APK, separate evaluation APK and R8-optimized unsigned release assembled. Verified both test signatures and SHA-256 files. Signing without an approved external identity stopped before key use. |
| Domain and Android host tests | 21 domain tests plus 99 Android JVM tests per build type, all passing. 318 executions, 120 distinct tests. No skips. Release JVM tests do not execute the final R8 binary. |
| Compose and Room on Robolectric API 35 | The 99 include 28 layout/workflow tests and 3 dialog/accessibility tests per variant, plus patient, chart, finance, scheduling, credential, recovery, document and register tests. Used framework SQLite and test keys. Covered 320 dp portrait, shallow landscape, wide tablets, light/dark mode and 1.6× text in short dialogs. |
| Local update verification | Six tests used actual signed and unsigned disposable APKs. Accepted a higher version with the same signer. Rejected an incorrect digest, replay, downgrade, other package, different signer and missing signature. Local RC5 to RC6 APK checks passed for both test packages. |
| Android lint and schema | Debug, evaluation and release each reported no issues. All six exported Room schemas stayed unchanged. KSP reports that embedding an entry in its history row drops the original key and indices. The history table defines its own composite primary key and receipt index. |
| Android 8.0 x86 software emulator | Enabled airplane mode, with Wi-Fi and mobile data off and no active default network. Initialized RC5, wrote the three synthetic fixtures and installed RC6 in place. Four candidate checks passed, covering PIN rejection, unlock, background locking, two patients, two examinations, revised findings, payment and appointment linkage, outstanding balance, net total, PDF signatures and a privacy-preserving reminder. Physical print output was not tested. |
| Encrypted recovery | All three instrumented recovery cases passed. Tried opening with an unrelated key and compared the file bytes. Verified model isolation across a reopen. Rejected a truncated archive without committing rows or history. Transferred data to a clinic with an independent key and verified attachments, treatment status, appointment, ledger revisions, totals and an encrypted invoice ZIP. |
| Schema and process recovery | All five encrypted migration paths from versions 1 through 5 to version 6 passed. On a separate 10,000-row encrypted register, the test stopped the process during an uncommitted mass archive. The new process found all 10,000 patients active and SQLite returned `ok` from `quick_check`. Android reported the deliberate interruption as a crash. This exercise excludes hardware failure and loss of the filesystem. |
| Clean installation and adaptive setup | On a second offline API 26 emulator the fresh RC6 encrypted storage and lock test passed. The separate Evaluation app exposed its setup heading and six input fields in the accessibility tree at 390 × 840 and 1280 × 780 mdpi. The first phone capture needed a terminal. During resizing an Android launcher error covered the app. The landscape check passed after closing the launcher error and returning to the still running app. These checks cover the blank setup form only. |

The CLI update checks apply to these exact APKs. Independent debug keys on GitHub Actions runners can prevent a future in-place install. Keep the original installation and use the separate Evaluation package for a first trial. An installer error alone does not identify the original failure on a user's phone.

The [test guide](TESTING.md) covers the commands and required fixture states. [Performance measurements](PERFORMANCE.md) distinguish host SQL, Robolectric, and emulated Android. See [migration notes](MIGRATIONS.md) for the difference between an in-place update and an archive restore.

## Security and supply chain

- Checked packaged application IDs, version codes, explicit exports, permission allowlists, system backup and cleartext flags. The launch activity is intentionally public. The AndroidX profile installer receiver requires the system DUMP permission. The shared checker rejected the old debug package's extra exported test activity. Compose tests now register an isolated activity inside Robolectric.
- A search of both production source sets found no calls to Android Log, Timber, standard streams, `println` or `printStackTrace`. File names and common private-key and token patterns were checked before committing. These are limited checks on the current tree. Operating systems, keyboard providers, native code and external applications still require review.
- The command-line upgrade gate checks an independently trusted digest, application ID, higher version code, verified signing scheme and signer. The Android installer makes the final decision. There is no network updater. Use the [installation and recovery guide](RELEASE.md).
- All three APKs passed the shared checks for 5 allowed permissions, no Internet or broad storage permission, expected public components, system backup disabled and 16 KiB 64-bit native alignment. Each contained the expected SQLCipher, AndroidX path and DataStore shared counter libraries across four ABIs. All 12 libraries per package had non-executable stack markers, RELRO and no writable executable load segments. A separate readelf inspection of the release libraries also found immediate binding and no text relocations. These hardening checks leave a native code and CVE review outstanding.
- The offline OSV Maven snapshot last modified 2026-12-25 had SHA-256 `0080c510e80a17d663dc990a553f9de436f150209f856df776015c986c93bbb0`. The 144 resolved release coordinates produced 7 advisory and package matches. Reviewed the affected ranges for Okio and Okio JVM 3.9.1, Zip4j 2.12.0 and Kotlin stdlib 2.2.21. The resolved versions were beyond the listed fixes. The snapshot excludes unreported defects and does not cover code bundled inside native libraries.
- Separately inventoried the Gradle plugin classpath. Against the same snapshot, explicit matches fell from **51 across 155 coordinates to 1 across 158**. Added build-only constraints for Guava 33.7.2-jre, Netty 4.1.142.Final, Commons Compress 1.28.0, jose4j 0.9.7, Bouncy Castle 1.87 and JDOM 2.0.6.1. The release Maven inventory remained byte-for-byte identical. The remaining explicit match is **CVE-2026-53914** in Kotlin Gradle plugin 2.2.21. Keep clean workspaces and trusted, isolated build environments. The project disables the Gradle build cache by default and CI disables shared Gradle cache reuse. These controls reduce exposure to untrusted compiler metadata. The plugin still needs a supported coordinated upgrade to Kotlin 2.4.20 or later with compatible AGP, KSP, Gradle, JDK and Hilt, followed by full regression testing. The plugin is a build tool and is absent from the app runtime inventory.

## Acceptance checklist

- [ ] Use an approved release signing identity and protect its recovery. Verify the same signed build on maintained phones and tablets, including low-memory hardware. Exercise Android upgrades, low storage, power loss and interrupted updates. Never uninstall an existing clinic to address a signature mismatch.
- [ ] Test strong biometric enrollment changes, lockout, cancellation, Keystore invalidation and PIN fallback. Exercise task switching, multi-window use and interrupted document selection. Check screen recording, recents, OEM logs and device policies.
- [ ] Rehearse [backup recovery](SECURITY.md) on a separate device. Compare archived patients, exams, revisions, attachments, balances by currency and reminders. Test removable media and damaged files. Scheduled snapshots depend on unlock. Without an independent usable backup, a lost key can strand records.
- [ ] Check TalkBack, large text, external keyboards, file providers, printing and notifications on managed devices. Protected exports cannot control decrypted copies held by external applications.
- [ ] Ask a licensed dentist to validate FDI mapping, chart orientation, illustrative 3D anatomy, examination corrections and treatment status. Verify accounting requirements with the clinic. Obtain independent privacy, clinical, legal and mobile security review.

## Remaining technical debt

- Editing, confirmation and presentation are still coupled in several large Compose screens. Extract the remaining patient-scoped state as each workflow changes. Keep final consistency checks in transactions.
- The Room schema, archive reader and typed validators evolve together. Keep an upgrade and restore fixture for each previous format. Record the first compatible reader for new observations.
- Substring searches still scan candidate rows. Wide date ranges can allocate substantial report data. Profile with realistic encrypted files before selecting another indexing or export strategy.
- A single practitioner shares one local identity. The change history can help with corrections. It cannot prove authorship or resist a privileged device owner altering local state.
