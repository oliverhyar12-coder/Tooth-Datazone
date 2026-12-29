# Android verification

All fixtures are fictional. Run emulator checks on a fresh disposable test AVD. Never install development APKs over a clinic’s only copy of its records.

## Milestone 8

Run `./gradlew :domain:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleEvaluation` and `scripts/verify-test-apks.sh`. Repository tests use Room. Layout tests exercise phone and tablet windows with Robolectric. See [the results](../MILESTONE_8_REPORT.md).

On the isolated Android emulator described below, run the three classes separately after installing the matching application and test APKs. Require the final OK count and check for individual skips. A successful adb process alone does not establish a test pass.

```sh
for suite in DocumentDeviceTest RecoveryTest EncryptedUpgradeTest; do
  adb shell am instrument -w -r -e class "com.datazone.tooth.$suite" \
    com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
done
```

These exercise PDF rendering and transient provider expiry on discard, recovery with independent SQLCipher keys, and seven upgrade paths to schema 8. For hardware acceptance, test a camera app, photo picker, orientation handling, print preview, encrypted sharing, revocation of destination access, and a restore onto a second device. Compare a marked image, issued directions and original payment quote against the source.

## RC6 regression checks

Read the [audit](PRODUCTION_AUDIT.md) for the particular configurations and results. The charts, clinical alerts and modal controls have dedicated narrow portrait, shallow landscape and enlarged-font tests. The host activity is registered in Robolectric. No test activity is needed in an installable build.

- `./gradlew :domain:test :app:testDebugUnitTest :app:testEvaluationUnitTest :app:testReleaseUnitTest` runs the domain suite once and repeats the Android JVM suite against three variants. Repeated cases are not additional unique coverage.
- `python3 scripts/test-update.py -v` uses Android Build Tools 35, Platform 36 and JDK 17 to generate disposable, empty APKs with temporary signers. It covers a valid upgrade, hash mismatch, replay and downgrade, package mismatch, signer mismatch and an unsigned candidate.
- `scripts/verify-test-apks.sh` checks both signed test packages. `scripts/verify-release.sh` checks the optimized package. The shared manifest gate checks version, allowed permissions, exports, backup flags, cleartext policy and native alignment.
- For device recovery, use a disposable emulator only. Run the existing `RecoveryTest` and `EncryptedUpgradeTest` classes after installing the debug and instrumentation APKs. `RecoveryTest` checks an unrelated-key failure without resetting the original encrypted file, model state after reopen and a backup transfer between independent database keys. Process interruption requires the separate script below.

### Offline Android checks

Use the serial of an **expendable emulator with fictional data only**. Install the debug APK and its corresponding instrumentation APK. In Android settings enable airplane mode, disable Wi-Fi and mobile data, and confirm there is no active network. Use one of the following modes at a time.

| Command | Required state and effect |
| --- | --- |
| `ANDROID_SERIAL=emulator-5556 scripts/check-offline.sh fresh` | Fresh debug install. Initializes a fictional clinic and checks encrypted storage, credentials, activity security and automatic locking. |
| `ANDROID_SERIAL=emulator-5556 scripts/check-offline.sh storage` | Runs three recovery cases and the five migration cases in isolated test databases. |
| `ANDROID_SERIAL=emulator-5556 scripts/check-offline.sh synthetic-upgrade` | The same emulator after preparing the earlier version and installing the candidate as an update. Exercises a rejected PIN, so never run it on a clinic's device. |

For an RC5 regression fixture, run the fresh case on RC5, then the three `InstalledUpgradeTest` write phases (`fictionalV1`, `fictionalV2`, `fictionalV3`) in order with the RC5 test APK. Use the V1, V2 and V3 write commands below. Stop the app between phases. Check the APK identity and install RC6 and its own test APK in place with `adb install -r -t`. Run the synthetic-upgrade case, then storage. The reminder check requires notifications to be allowed. Use a separate empty emulator for the candidate's fresh case.

The script requires positive instrumentation results for each expected method. A skip, assumption failure, crash or missing result fails the command. It emits suite names and counts only. For a forced shutdown and reopen, also run the separate interruption drill below.

## Milestone 6 installed candidate

Use the disposable Android fixture created by the Milestone 5 `DeviceSecurityTest`. With airplane mode enabled, use an in-place install using the fixture’s existing debug signing key. The optional test assumes that synthetic clinic is already present and checks that the candidate opens it and locks again when backgrounded. Keep all of these commands off production devices.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleEvaluation
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
runner=com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class 'com.datazone.tooth.DeviceSecurityTest#installedCandidateRetainsFictionalClinic' -e verifyCandidate yes "$runner"
```

Build the evaluation APK to test an independent clean install. Inspect the verification report for the distinction between device instrumentation, host Room and Robolectric results, and physical-device acceptance. [Milestone 6 report](../MILESTONE_6_REPORT.md)

## Automated checks

| Command | Coverage |
| --- | --- |
| `./gradlew :domain:test` | All 52 FDI positions, valid surfaces, mixed selection, draft validation, age boundaries, optional medical values, email, dates and field validation, new PIN policy, clock handling, escalating throttling and the idle deadline |
| `./gradlew :app:testDebugUnitTest` | All five Room upgrade paths, chart isolation, optimistic concurrency, revision history, zoom geometry, tablet and phone chart interactions, duplicate and stale write handling, dashboard totals, DataStore, patient updates, sorting, search, archiving, PIN wrapping, tampering, restart, interrupted setup, idle lock, payment races, audit history, recurrence, appointments, encrypted backup, v4 backup compatibility, plan completion and rollback, file isolation, calendar navigation, CSV and Compose flows |
| `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lint :app:lintRelease` | Packaging, Android test compilation, release verification and static checks |
| `./gradlew :app:connectedDebugAndroidTest` | Real Android Keystore API, SQLCipher database creation and schema migration, encrypted header check, invalid and valid PIN, archive and restore, secure-window flag, background and resume lock |

The JVM Android suite uses Robolectric API 35 with a software device-key substitute and framework SQLite. This isolates repository and credential behavior without pretending to exercise the Android Keystore provider or native SQLCipher on a workstation. The Android device suite runs those adapters. The fresh-install security test skips an installation that already has a vault or database and leaves its fictional clinic on the disposable AVD. Use a new AVD for each clean run. Check the skipped count, especially on reruns. Password derivation and dex optimization can take minutes under software CPU emulation.

The Compose tests use a 390 × 840 dp phone, a 720 × 1080 dp portrait tablet, and 960 × 640, 1024 × 700 and 1280 × 800 dp landscape tablets. For local visual review only, set `TDZ_LAYOUT_REVIEW=1` and run `./gradlew :app:testDebugUnitTest --tests '*LayoutTest' --rerun-tasks`. The test host writes fictional, synthetic screen captures under the ignored `app/build/layout-review/` directory. This does not change app screenshot protection. Test reports are under each module’s `build/reports/`.

## Milestone 5 coverage

- `RegisterStressTest` seeds 10,000 synthetic rows, closes and reopens the SQLite file, then traverses 200 pages in each of four orders. Tied sort keys, archive changes at the page boundary, formatted phone, exact ID, email and literal wildcard queries exercise stable navigation. It reports median timings without emitting patient data.
- `SecurityTest` verifies protected ZIP reading, bad passwords, tampering, safe names, control rejection, no-write verification, late truncation rollback, successful restore history and refusal of weak new backup secrets.
- `LayoutTest` exercises phone next and previous pages and renders the recovery controls and protected export validation in a tablet workspace. These use simulated Compose hosts. Selecting a Storage Access Framework provider and Android printing still need real-device tests.
- `RecoveryTest` also exports an invoice from the restored encrypted database, reopens the encrypted ZIP and checks the PDF header.
- `InstalledUpgradeTest` takes optional `-e checkPin yes` to verify a rejected PIN before the correct unlock. On the disposable Milestone 4 fixture run only the verify phase with `-e fictionalV3 verify -e checkReminders yes`. This actively tests reminder scheduling and removes the test notification.

### Interrupted SQLCipher write

Install both debug APKs on a **disposable Android emulator** with an initialized fictional clinic, the same developer identity and airplane mode enabled. Use `ANDROID_SERIAL=emulator-5554 scripts/check-process-recovery.sh` with the matching emulator serial. This test kills the debug process, so save unsaved work first. Never run it on a clinic device.

The first process commits 10,000 synthetic patients in an isolated randomly named database. It checks indexed and substring queries, starts an archive update and signals readiness while that transaction remains uncommitted. The script stops the process and starts another instrumented process. Android reports an expected interruption for the first invocation. The second uses a temporary Keystore-protected secret, verifies the active count, original state and database integrity, and removes the fixture. Only the final successful assertion and zero script status count as a pass. Loss of power, storage failure and file-system damage require separate drills.

### Release checks

Use [Release](RELEASE.md) for the packaged manifest and alignment gate, dependency review, signing controls and installation. Recheck the credential error paths and smoke-test startup with an isolated test certificate on a fresh AVD before asking the release owner to sign.

## Milestone 4 coverage

`ScheduleTest` covers calendar and alert boundaries. `CareTest` checks patient isolation, valid surfaces, cancellation, atomic completion, payment totals, stale transitions, appointment conflicts, filtering, audit, backup rotation, corrupted input, foreign procedure links, and restoration of TDZ4, TDZ5 and TDZ6. `VersionFourWriter` generates a synthetic encrypted archive in memory using the version 4 export. `LayoutTest` drives a primary-tooth plan through completion, follows the timeline, checks filters and week/month navigation and reads clinical dashboard values.

Run the following only on a disposable emulator with the already-populated **0.4.0** fictional fixture described below. Keep airplane mode on and use its existing signing identity. This verifies existing data without repeating the fixture writes. The reminder option requires enabled Android notifications and a disabled in-app reminder setting. It posts and clears a generic notification, verifying its text and lock-screen visibility.

```sh
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
runner=com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV3 verify -e checkReminders yes "$runner"
adb shell am instrument -w -e class com.datazone.tooth.EncryptedUpgradeTest "$runner"
adb shell am instrument -w -e class com.datazone.tooth.RecoveryTest "$runner"
```

The recovery test uses two temporary, independently keyed SQLCipher databases. Compare the original chart procedure, invoice link and balance, expense image, visit, ongoing treatment, file bytes and audit count. A test of the reminder delivery function cannot guarantee timing through sleep, reboot or vendor power management. Verify on current devices with notification access granted, denied and revoked.

## In-place upgrade in airplane mode

`EncryptedUpgradeTest` exercises all five earlier exported source schemas in temporary, independently keyed databases and removes only its own files. For a process restart test, `InstalledUpgradeTest` is opt-in. Run it **only** on a disposable AVD containing the fictional clinic left by the Milestone 1 `DeviceSecurityTest`. It attempts the fixture PIN, verifies the expected clinic and original patient before writing, then leaves a second synthetic patient on the AVD. All other installations should skip this test. Use the same debug signing identity for both versions. Set airplane mode and disable Wi-Fi before running the following from the repository root.

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
runner=com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.datazone.tooth.EncryptedUpgradeTest "$runner"
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV1 write "$runner"
adb shell am force-stop com.datazone.tooth.debug
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV1 verify "$runner"
```

Check that all three invocations pass. The two installed-app phases use the activity, authentication view model, and actual encrypted repositories. They verify a locked start, successful unlock, the previous general note, registration and clinical edits, archived search and duplicate checks, restore, sorting, restart persistence and background lock. Compose interactions are tested separately in Robolectric. Do not use the write phase a second time on an already modified fixture.

## Milestone 2 installed clinic → Milestone 3

On a disposable offline test AVD with the two fictional records from the Milestone 2 installed upgrade check, build and install the new app and test APKs using the same debug key and the install commands above. Use only the fixture AVD, as the test attempts the fixture PIN. Use these arguments in place of `fictionalV1`.

```sh
runner=com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.datazone.tooth.EncryptedUpgradeTest "$runner"
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV2 write "$runner"
adb shell am force-stop com.datazone.tooth.debug
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV2 verify "$runner"
```

The write phase first verifies the existing clinic and patient details. It adds two exams, a completed procedure and a surface correction. The verify phase reauthenticates, checks the previous and current charts, reason, predecessor link, flags, patient isolation and background lock. Only the verify phase is safe to repeat against the resulting fixture. Use the default fresh-install test separately on a blank disposable AVD.

On a physical tablet, verify crown and number hit testing, zoom and pan, TalkBack navigation by FDI, primary/permanent orientation, mixed-dentition positioning and selection of common surfaces. Check large text and landscape keyboard handling on phones. Test correction, invalidation, concurrent edits, cancellation and lock during a draft. Have a licensed dentist review the [clinical conventions](ODONTOGRAM.md) independently.

## Release validation

Build with `./gradlew :app:assembleRelease :app:lintRelease`. Keep the unsigned release and its mapping file outside source control. For a startup check, sign only a disposable copy with a temporary local test identity and install it in an empty release package on a test AVD. Verify the setup screen appears without a crash. Never reuse a temporary test identity for distribution. The debug instrumentation tests target the debug package.

## Version 0.3.0 installed clinic → 0.4.0

Only on the disposable airplane-mode AVD left by the preceding Milestone 3 fixture, install the new APKs with the matching debug key. Run the write phase exactly once. The runner checks patient identity, previous exams and corrections before billing a completed procedure. It records a partial payment, expense and appointment. The verify phase reopens the authenticated clinic after a force-stop and rechecks procedure linkage, balance, profit, appointment, patient isolation and lock. The Android platform renders PDF report and receipt bytes. The host suite checks CSV output separately.

```sh
runner=com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV3 write "$runner"
adb shell am force-stop com.datazone.tooth.debug
adb shell am instrument -w -e class com.datazone.tooth.InstalledUpgradeTest -e fictionalV3 verify "$runner"
adb shell am instrument -w -e class com.datazone.tooth.RecoveryTest "$runner"
```

`RecoveryTest` uses two new temporary SQLCipher databases with different keys. It transfers a fictional patient, chart, invoice, payment, expense, attachment, audit trail and visit. It never clears the installed clinic. The separate host tests also check rollback on truncation and refuse to overwrite a populated clinic.

## Device checks before any pilot

1. Start offline on a fresh device. Confirm that setup blocks invalid fields and duplicate PIN confirmation errors. Create a fictional clinic and check that the register starts empty.
2. Create, search, edit, archive and restore a fictional patient. Verify identity, registration date, dashboard counts, alphabetical order and clearing a search. Repeat after force-stopping and restarting the app.
3. Change the timeout, wait without input and confirm a lock. Verify the app also locks after switching away. Exercise wrong PIN cooldown through process restart and reboot. Change the PIN, reject the old one and accept the new one.
4. On supported hardware, exercise biometric opt-in, cancellation, lockout, disablement, new device enrollment and PIN fallback. Confirm that denial or key invalidation never opens a clinic.
5. Check screen recording, screenshots, recents thumbnails, external displays, system backups and device transfers. Inspect application logs for disclosure using synthetic data. Confirm an invalid vault never silently initializes a new clinic.
6. Rotate while editing. Check split-screen resizing, on-screen keyboard, large fonts, dark mode, TalkBack order and touch targets on Android 8 and current tablets. Measure PIN latency, memory, startup and searches on representative hardware.
7. Validate low-storage failures, abrupt shutdowns, migrations, clock changes, key loss and recovery using disposable data. Document unresolved risks before authorizing a clinical pilot.
8. Test biometric-only setup, PIN removal, adding a PIN and recovery from enrollment changes on a spare device. Verify the backup passphrase and restore onto a second device before simulating key loss.
9. Reconcile manual charges and linked treatments, partial payments and reversals. Check USD and LBP separately. Check month-end repeats, date filters and overlapping visits. View and print PDFs, open CSV in the intended spreadsheet software and import a large receipt from each approved file provider. Validate page breaks and non-Latin names.

## 3D chart

`DentalModelTest` projects every FDI site, checks picking after camera changes, rotates each individual tooth and verifies how active revisions affect the mesh. The two model workflows in `LayoutTest` use a 1280 × 800 tablet and a 360 × 800 phone. Run them with `TDZ_LAYOUT_REVIEW=1` to save synthetic previews under `app/build/layout-review/`. The device test `RecoveryTest.patientModelsAfterEncryptedReopen` renders two fictional mixed exams after closing and reopening an isolated SQLCipher database. On target hardware, check drag latency, two-finger gestures, selection under occlusion, screen reader controls and both orientations.

## Milestone 9 workflow checks

Run `./gradlew :domain:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`. CareTest covers independent completion, billing retries before and after correction, a file-backed reopen, task dates, patient isolation, duplicate reschedule prevention, and portable TDZ9 restore. PatientDataTest includes the Room 8 export. LayoutTest includes a landscape multi-selection and a portrait recall with reminders off.

On an isolated API 26 or newer test emulator with Wi-Fi and mobile data off, install matching debug and instrumentation APKs. Verify airplane mode and no active default network. Run these classes individually.

```sh
for suite in PlanningDeviceTest DocumentDeviceTest 'EncryptedUpgradeTest#upgradeFromV8'; do
  adb shell am instrument -w -r -e class "com.datazone.tooth.$suite" \
    com.datazone.tooth.debug.test/androidx.test.runner.AndroidJUnitRunner
done
```

PlanningDeviceTest uses a disposable random-key SQLCipher file. DocumentDeviceTest opens generated PDFs with Android's PDF renderer and checks A4 dimensions. Confirm actual print output separately. Use a disposable clinic to test reminder delivery under power saving, permission changes, a reboot and timezone changes.
