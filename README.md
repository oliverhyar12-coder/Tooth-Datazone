# Tooth Data Zone

**Native, offline dental clinic management for Android · Developed by Data Zone**

Milestone 3 · 0.3.0 supports one dentist and one clinic per installation. The app runs locally on Android 8.0 and newer. It has no server, external account, subscription, analytics, or runtime network dependency.

> **Evaluation only. Use fictional records.** No backup or recovery system exists in this milestone. A lost PIN, device, or Keystore key can permanently strand all records. Uninstalling the app or clearing its storage can destroy them. See [Security and privacy](docs/SECURITY.md) before evaluation.

## What works

- Set up a clinic, unlock with a local PIN, opt into strong device biometrics, change the PIN, set the idle timeout, or lock immediately.
- The dashboard shows active and archived totals, registrations in the device’s current calendar month, and the five latest registrations. Monthly and recent lists include archived records, which retain their original registration dates. All counts start at zero.
- Register a patient with a name, date of birth and phone number. Add gender, email, residential address and emergency contact when known. The app assigns a stable ID and registration date. Age is calculated from the birth date.
- Search immediately by name, generated ID, formatted phone number or email. Switch between active and archived records. Sort by name, newest or oldest registration, or last update. Confirmation is required before archiving or restoring a record. Archived records are read-only.
- Check potential duplicates before saving. The warning includes active and archived matches and the reason for each. Review the original record before overriding a warning for a genuine separate patient, such as a sibling sharing a phone number.
- Review the overview, medical history and clinical notes in the profile. Blood type, allergies, chronic diseases, medications, previous surgeries and additional history are optional. An empty medical entry means **unknown**. Existing general notes appear under Clinical notes. Each notes or history field accepts up to 4,000 characters.
- The patient register and selected profile share the screen on wide tablets. Phones use a single pane and bottom navigation. Edit clinic details and select a system, light or dark theme.

## Interactive odontogram

The patient profile previews the latest dated exam, current findings and clinician flags. Choose **New exam** to start or **Open chart** to review findings. On landscape tablets the chart sits between the examination timeline and the selected tooth. Smaller windows stack the chart and details. **Select by FDI** and zoom controls supplement touch gestures.

- Record permanent, primary or mixed dentition with FDI numbering. Select one or several teeth, then record whole-tooth or surface-specific findings. The clinician chooses the observation or completed procedure status and any attention flag.
- A new exam starts unassessed. Review the selected tooth’s previous findings, compare a historical chart with the most recent one, or select a different patient’s chart through that patient’s profile.
- **Apply finding** stages an edit. **Undo** reverses the last unsaved action. **Save** reviews and commits the batch. Correcting or invalidating an entry preserves the original and records a reason. Archiving a patient retains the chart history.

See [Odontogram guide](docs/ODONTOGRAM.md) for the clinical assumptions, legend, surface mappings, architecture and validation requirements.

**Planned sections** include treatments, appointments and payments. They are labelled in the overview and have no entry or storage functions in this build.

## Build

Use JDK 17, Android SDK Platform 36 and Build Tools 35.0.0. Set `ANDROID_HOME` or provide an untracked `sdk.dir` in `local.properties`. Open the repository root in an Android Studio version compatible with AGP 8.11.1 or use the checked-in Gradle 8.13 wrapper. A first build needs connectivity to download build tools and dependencies.

```sh
./gradlew :app:assembleDebug
./gradlew :domain:test :app:testDebugUnitTest :app:lint
./gradlew :app:assembleRelease
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`. Run `./gradlew :app:installDebug` with a connected test device. Debug builds use `com.datazone.tooth.debug`. Release builds use `com.datazone.tooth` and remain unsigned. No signing material belongs in the repository. Independently generated debug keys can prevent installing one debug build over another. Do not uninstall a clinic to work around this.

[Android CI](.github/workflows/android.yml) runs on pushes, pull requests and manual dispatch. A successful run publishes **tooth-data-zone-debug** for 14 days under **Actions → Android CI → run → Artifacts**. Extract the ZIP to obtain the APK. The automated job compiles device tests and runs local JVM tests. Device execution is separate.

## Project map

| Location | Responsibility |
| --- | --- |
| `domain/` | Kotlin models, FDI anatomy, chart drafts, validation, repository contracts, security policies and JVM tests |
| `app/src/main/java/com/datazone/tooth/core/` | Hilt bindings, Keystore and credential vault, date utilities |
| `…/data/database/` | SQLCipher factory, Room entities, DAOs, database version and migration registry |
| `…/data/repository/` | SQLCipher-backed repositories, the authenticated database lifetime and the DataStore sort preference |
| `…/presentation/` | Session, patient and dental view models, Canvas odontogram, StateFlow, Navigation Compose and Material 3 |
| `app/schemas/` | Exported Room schema history |
| `app/src/test/`, `app/src/sharedTest/`, `app/src/androidTest/` | Robolectric, Compose, shared migration fixtures and on-device security tests |

Hilt wires platform adapters and the session view model. Successful authentication opens an encrypted Room database. The UI observes repository flows through view models. The patient view model and navigation state live only in the unlocked workspace. Patient lists query summaries and load 50 entries at a time. Date-only values use ISO calendar dates. Creation and modification timestamps use epoch milliseconds.

## Patient data flow

`PatientsViewModel` combines reactive dashboard aggregates with the latest registrations. A changed search cancels the previous Room subscription. The register queries summaries and the selected profile observes the full record by ID. The same view model serves both layouts. The editor snapshots the original modification timestamp to reject stale edits. Validation is shared by the UI and repository. Duplicate checks and writes run in one Room transaction so a new match requires fresh review.

The only value stored in Preferences DataStore is the sort option. Search terms, selected IDs and drafts remain in the unlocked UI. Saved clinical data stays in the encrypted database. Locking the clinic discards unsaved drafts.

## Schema changes

Version 3 adds six linked tables for examination history, tooth positions and clinical revisions. The upgrade retains both earlier schemas and the existing database key. See [Room migrations](docs/MIGRATIONS.md) for the column defaults, indexes, integrity guarantees, and encrypted upgrade test. Keep all exported schemas in Git. Never uninstall to resolve an upgrade or signing error.

## Verification

See [Testing](docs/TESTING.md) for the checks, test-installation precautions and device matrix. UI assets include bundled [Manrope](app/src/main/assets/licenses/Manrope.txt) and selected [Lucide](app/src/main/assets/licenses/Lucide.txt) vectors. The local database uses [SQLCipher for Android](https://github.com/sqlcipher/sqlcipher-android).
