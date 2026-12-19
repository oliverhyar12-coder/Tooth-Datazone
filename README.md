# Tooth Data Zone

**Native, offline dental clinic management for Android · Developed by Data Zone**

Milestone 1 supports one dentist and one clinic per installation. The app runs locally on Android 8.0 and newer. It has no server, external account, subscription, analytics, or runtime network dependency.

> **Evaluation only. Use fictional records.** No backup or recovery system exists in this milestone. A lost PIN, device, or Keystore key can permanently strand all records. Uninstalling the app or clearing its storage can destroy them. See [Security and privacy](docs/SECURITY.md) before evaluation.

## What works

- Set up a clinic, unlock with a local PIN, opt into strong device biometrics, change the PIN, set the idle timeout, or lock immediately.
- View today's date, the configured dentist, the total registered count including archives, and the five most recently updated active patients. A new clinic starts with zero records.
- Create and edit patient records, search by name, formatted phone number or generated ID, sort by registration order, name or last update, and archive or restore records. Registration date and identity survive edits.
- Edit clinic details and select a system, light or dark theme. A full sidebar, compact rail and bottom navigation adapt to the available window width in either orientation.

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
| `domain/` | Kotlin models, repository contracts, validation, idle and retry policies, JVM tests |
| `app/src/main/java/com/datazone/tooth/core/` | Hilt bindings, Keystore and credential vault, date utilities |
| `…/data/database/` | SQLCipher factory, Room entities, DAOs, database version and migration registry |
| `…/data/repository/` | Repository implementations and the authenticated database lifetime |
| `…/presentation/` | Session and patient view models, StateFlow, Navigation Compose, screens, components and Material 3 theme |
| `app/schemas/` | Exported Room schema history |
| `app/src/test/` and `app/src/androidTest/` | Robolectric, Compose and on-device security tests |

Hilt wires platform adapters and the session view model. Successful authentication opens an encrypted Room database. The UI observes repository flows through view models. The patient view model and navigation state live only in the unlocked workspace. Patient lists query summaries and load 50 entries at a time. Date-only values use ISO calendar dates. Creation and modification timestamps use epoch milliseconds.

## Schema changes

Version 1 contains a singleton clinic, singleton settings and patients with stable integer keys. Keep exported schemas in Git. For every schema change, increment the version, add an explicit migration to `ToothDatabase.migrations`, export the new schema and test each supported upgrade path with encrypted fixtures. Never use destructive fallback. Future records can reference `patients.id` using indexed foreign keys. Archival preserves the patient row. There are no appointment, chart, treatment, medical history or financial tables in this milestone.

## Verification

See [Testing](docs/TESTING.md) for the checks, test-installation precautions and device matrix. UI assets include bundled [Manrope](app/src/main/assets/licenses/Manrope.txt) and selected [Lucide](app/src/main/assets/licenses/Lucide.txt) vectors. The local database uses [SQLCipher for Android](https://github.com/sqlcipher/sqlcipher-android).
