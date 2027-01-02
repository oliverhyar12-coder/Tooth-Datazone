# Tooth Data Zone

**Native, offline dental clinic management for Android · Developed by Data Zone**

Version 1.0.0-rc.10 supports one dentist and one clinic per installation. The app runs locally on Android 8.0 and newer. It has no server, external account, subscription, tracking SDK, or runtime network dependency for clinic work.

> **Evaluation only. Use fictional records.** Make a passphrase-protected backup in **Settings** and rehearse recovery on a separate empty installation. A lost device, Keystore key or only unlock method can strand records created since the last usable backup. Uninstalling the app or clearing its storage can destroy them. See [Security and privacy](docs/SECURITY.md) before evaluation.

## Stable updates

Configured release builds can discover and verify signed GitHub Releases and take an encrypted recovery copy before handing off to Android's installer. See [OTA release and recovery instructions](docs/OTA.md).

## Milestone 9

Select several teeth in the chart to create one plan with independently tracked procedures. Print an itemised estimate, then invoice completed work from the patient overview. Today’s worklist brings together booked visits, procedure starts, recalls and medical reviews. See [workflows and recovery](docs/MILESTONE_9.md) and the [validation report](MILESTONE_9_REPORT.md).

## Milestone 8

Open a patient overview for prescriptions, clinical photography, treatment sessions and itemised invoices. Use Medical history for clinician-confirmed allergy status and review reminders. Finance reports collections by service. Invoice payments support an explicit historical LBP per USD rate. Read the [workflow guide](docs/MILESTONE_8.md), [recovery instructions](docs/SECURITY.md) and [validation report](MILESTONE_8_REPORT.md).

## RC6 validation history

Read the [production-readiness audit](docs/PRODUCTION_AUDIT.md) for the test evidence, security findings, performance measurements and remaining acceptance gates. The RC6 evidence predates the new clinical records.

- Confirm patient changes before clearing an appointment reason or billing draft. Reopen a changed profile before archiving it. Check the birth date against existing exams.
- Follow the original completed procedure through chart corrections when invoicing. A payment duplicate check also runs on edits and restores. Use a distinct receipt reference for a separate, otherwise identical payment.
- Verify a fresh biometric unlock before removing the fallback PIN. Retain a PIN unless there is a tested alternative recovery path.
- Use the [update guide](docs/RELEASE.md) before installing over an existing copy. An independently signed GitHub Actions APK can be rejected as an update. Keep the existing app and its data intact.

## 3D dental chart

Open **Patients → patient → Open chart → 3D**. For a first visit, create an exam and choose the dentition. Drag to turn the model, pinch to zoom and slide two fingers to pan. Choose **Upper**, **Lower** or **Both**, or select a tooth and choose **Tooth** for a close-up. Tap **2D** for the numbered chart.

The illustration reflects the selected exam’s findings, including tooth surfaces and recorded crown positions. **Record tilt or rotation** adds an observation to the same draft and correction history. Unassessed positions use shared anatomical templates. Tooth dimensions, roots, spacing and angles are illustrative. Use the clinical record and appropriate imaging for clinical decisions. See [3D controls and limitations](docs/ODONTOGRAM.md#3d-view).

## Milestone 7

- The adaptive Compose workspace uses a docked tablet sidebar, swipeable phone navigation, an adaptive dashboard, dedicated metric tiles and consistent light and dark surfaces across clinical and administrative screens.
- Financial chart intervals can be selected from the chart or with the interval buttons.
- See the [design system and responsive layout guide](docs/DESIGN_SYSTEM.md) and the [Milestone 7 report](MILESTONE_7_REPORT.md).

## Milestone 6

- Review repeated patient payment attempts and verify linked invoices, treatment completions and attachment records during backup recovery.
- Swipe across the bottom navigation on phones. Use **TDZ Evaluation** to install alongside a copy signed by a different key.
- Verify the release and confirm physical-device acceptance requirements before clinical deployment. [Milestone 6 validation report](MILESTONE_6_REPORT.md) · [installation and recovery](docs/RELEASE.md)

## Milestone 5

- Search and page through the encrypted register in groups of 50. Full IDs such as `TD-000123` use a direct lookup. Previous and next controls work with all four sort orders and filters.
- Protect exported PDFs, CSVs and clinical files with a separate AES-256 ZIP passphrase. Unlock again before approving a file transfer or print. Printing hands a readable document to Android.
- Verify a backup in Settings before relying on it. Review local timestamps and file fingerprints in **Backup history**. A successful integrity check still needs a restore drill.
- Updated credential checks, input validation, archive conflict handling and release verification are described in the [Milestone 5 report](MILESTONE_5_REPORT.md) and [change log](CHANGELOG.md).

## Clinical workflows

Read the [clinical workflow and recovery guide](docs/MILESTONE4.md) for a complete walkthrough.

- Combine patient filters, review medical alerts and dental history, and follow dated changes in the profile. Attach original JPEG, PNG or PDF files to clinical notes.
- Plan multiple treatments per FDI tooth and surface. Start, complete or cancel each plan. A confirmed completion adds one chart procedure that can be linked to an invoice.
- Browse day, week and month schedules. Enable private Android reminders locally. Export treatment invoices and track partial or full payments.
- Compare six months of registrations, the most common procedures and plan completion with the existing financial dashboard.
- Enable daily or weekly encrypted snapshots. The clinic checks for missed backups at unlock. Save copies outside the device and test recovery.

## What works

- Set up a clinic with a PIN, strong device biometrics or both. Configure the idle timeout or lock immediately. Keep a PIN fallback when possible.
- The dashboard shows active and archived totals, registrations in the device’s current calendar month, and the five latest registrations. Monthly and recent lists include archived records, which retain their original registration dates. All counts start at zero.
- Register a patient with a name, date of birth and phone number. Add gender, email, residential address and emergency contact when known. The app assigns a stable ID and registration date. Age is calculated from the birth date.
- Search immediately by name, generated ID, formatted phone number or email. Switch between active and archived records. Sort by name, newest or oldest registration, or last update. Confirmation is required before archiving or restoring a record. Archived records are read-only.
- Check potential duplicates before saving. The warning includes active and archived matches and the reason for each. Review the original record before overriding a warning for a genuine separate patient, such as a sibling sharing a phone number.
- Review the overview, medical history and clinical notes in the profile. Blood type, allergies, chronic diseases, medications, previous surgeries and additional history are optional. An empty medical entry means **unknown**. Existing general notes appear under Clinical notes. Each notes or history field accepts up to 4,000 characters.
- Wide tablets place the register beside the selected patient and use a sidebar. Smaller windows switch to single-pane pages with a floating navigation bar. Swipe across the phone bar to glide between sections, or tap a tab. Edit clinic details and select system, light or dark appearance. Translucent surfaces, adaptive dialog blur and motion follow Android capabilities.

## Interactive odontogram

The patient profile previews the latest dated exam, current findings and clinician flags. Choose **New exam** to start or **Open chart** to review findings. On landscape tablets the chart sits between the examination timeline and the selected tooth. Smaller windows stack the chart and details. **Select by FDI** and zoom controls supplement touch gestures.

- Record permanent, primary or mixed dentition with FDI numbering. Select one or several teeth, then record whole-tooth or surface-specific findings. The clinician chooses the observation or completed procedure status and any attention flag.
- A new exam starts unassessed. Review the selected tooth’s previous findings, compare a historical chart with the most recent one, or select a different patient’s chart through that patient’s profile.
- **Apply finding** stages an edit. **Undo** reverses the last unsaved action. **Save** reviews and commits the batch. Correcting or invalidating an entry preserves the original and records a reason. Archiving a patient retains the chart history.

See [Odontogram guide](docs/ODONTOGRAM.md) for the clinical assumptions, legend, surface mappings, architecture and validation requirements.

## Finance and schedule

- **Patient → Billing** creates a treatment invoice, optionally linked to a completed odontogram procedure. Record an initial payment or settle the remaining balance later. Open a payment to save or print a receipt.
- **Finance** includes a searchable cash register, paid and outstanding charges, recurring expenses, custom expense categories, suppliers and image receipts. Entries retain revision history when edited, archived or restored.
- **Dashboard** shows actual visits, completed procedures, recent activity, pending balances, income, expenses and monthly net profit. Reports support day, week, month, year and custom dates. Explore chart intervals and export PDF statements or CSV transactions.
- **USD and LBP** have independent balances and totals. Change the currency selector to view the other ledger. There is no automatic conversion. Charges establish the amount due. Each payment counts once as income. Net profit equals collected income less posted expenses.
- **Schedule** books patient visits, checks overlaps and keeps attended, missed and cancelled visits. It works offline with the local clock.

See the [finance and scheduling guide](docs/FINANCE.md) for workflows, architecture and accounting assumptions.

## Installation and updates

Follow the [release guide](docs/RELEASE.md) for versioning, artifact verification, signing and recovery.

Keep the same package and signing certificate. The system installer must offer an update for an installed build. If signatures differ, keep the existing installation intact. Version 0.3.0 has no export facility, so it needs a matching signed upgrade first. The release candidate can restore TDZ4, TDZ5, TDZ6, TDZ8 and TDZ9 backups into a separate fresh clinic. Do a test restore and compare records before retiring any installation.

## Build

Use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or provide an untracked `sdk.dir` in `local.properties`. Open the repository root in an Android Studio version compatible with AGP 8.11.1 or use the checked-in Gradle 8.13 wrapper. A first build needs connectivity to download build tools and dependencies.

```sh
./gradlew :app:assembleDebug :app:assembleEvaluation :app:assembleDebugAndroidTest
./gradlew :domain:test :app:testDebugUnitTest :app:testEvaluationUnitTest :app:testReleaseUnitTest
./gradlew :app:assembleRelease :app:lintDebug :app:lintEvaluation :app:lintRelease :app:releaseInventory buildToolInventory
scripts/verify-release.sh
scripts/verify-test-apks.sh
python3 scripts/test-update.py
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Run `./gradlew :app:installDebug` with a connected test device. Debug builds use `com.datazone.tooth.debug`. Release builds use `com.datazone.tooth` and are unsigned until the separate offline signing step. No signing material belongs in the repository. Independently generated debug keys can prevent installing one debug build over another. Do not uninstall a clinic to work around this.

[Android CI](.github/workflows/android.yml) runs on pushes, pull requests and manual dispatch. A successful run publishes **tooth-data-zone-debug** and **tooth-data-zone-evaluation** for 14 days under **Actions → Android CI → run → Artifacts**. Use Evaluation for a separate app. Extract the ZIP, verify the APK digest against the run summary and follow the [installation guide](docs/RELEASE.md). The automated job compiles device tests and runs local JVM tests. The verification-records artifact includes separate runtime and build-tool Maven inventories and test and lint reports. Device execution is separate.

## Project map

| Location | Responsibility |
| --- | --- |
| `domain/` | Kotlin models, FDI anatomy, chart drafts, validation, repository contracts, security policies, exact money arithmetic, calendar rules and JVM tests |
| `app/src/main/java/com/datazone/tooth/core/` | Hilt bindings, Keystore, credential vault, local reminder receiver and date utilities |
| `…/data/database/` | SQLCipher factory, Room entities, DAOs, database version and migration registry |
| `…/data/repository/` | SQLCipher-backed repositories, authenticated backup and transactional recovery checks, session lifetime and DataStore sort preference |
| `…/presentation/` | Session, patient, chart and finance view models, Canvas, PDF and print adapters, Navigation Compose and glass Material 3 components |
| `app/schemas/` | Exported Room schema history |
| `app/src/test/`, `app/src/sharedTest/`, `app/src/androidTest/` | Robolectric, Compose, shared migration fixtures and on-device security tests |

Hilt wires platform adapters and the session view model. Successful authentication opens an encrypted Room database. The UI observes repository flows through view models. The patient view model and navigation state live only in the unlocked workspace. Patient lists query summaries and load 50 entries at a time. Date-only values use ISO calendar dates. Creation and modification timestamps use epoch milliseconds.

## Patient data flow

`PatientsViewModel` combines reactive dashboard aggregates with the latest registrations. A changed search cancels the previous Room subscription. The register queries summaries and the selected profile observes the full record by ID. The same view model serves both layouts. The editor snapshots the original modification timestamp to reject stale edits. Validation is shared by the UI and repository. Duplicate checks and writes run in one Room transaction so a new match requires fresh review.

The only value stored in Preferences DataStore is the sort option. Search terms, selected IDs and drafts remain in the unlocked UI. Saved clinical data stays in the encrypted database. Locking the clinic discards unsaved drafts.

## Schema changes

Room 9 adds treatment groups and recall revisions to Room 8. Backups containing these additions use TDZ9. Room version 6 added a device-local backup history table and a digest index. Earlier compatible backups use TDZ6 when the chart history includes tooth position findings and TDZ5 otherwise. Version 5 added medical alerts, dental history, treatment steps, patient events and chunked clinical files. It preserves the ledger, invoice links, receipt images, patient charts and appointments added in earlier releases. The additive upgrade retains earlier patient and examination tables and the existing database key. See [Room migrations](docs/MIGRATIONS.md) for the column defaults, indexes, integrity guarantees, and encrypted upgrade test. Keep all exported schemas in Git. Never uninstall to resolve an upgrade or signing error.

## Verification

See [Testing](docs/TESTING.md) for test commands and precautions, and [Performance](docs/PERFORMANCE.md) for measured costs and remaining hardware work. UI assets include bundled [Manrope](app/src/main/assets/licenses/Manrope.txt) and selected [Lucide](app/src/main/assets/licenses/Lucide.txt) vectors. Protected documents use [Zip4j](app/src/main/assets/licenses/Zip4j.txt). The local database uses [SQLCipher for Android](https://github.com/sqlcipher/sqlcipher-android).
