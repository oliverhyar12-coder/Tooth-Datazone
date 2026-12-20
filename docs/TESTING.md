# Milestone 3 verification

All fixtures are fictional. Run emulator checks on a fresh disposable test AVD. Never install development APKs over a clinic’s only copy of its records.

## Automated checks

| Command | Coverage |
| --- | --- |
| `./gradlew :domain:test` | All 52 FDI positions, valid surfaces, mixed selection, draft validation, age boundaries, optional medical values, email, dates and field validation, new PIN policy, clock handling, escalating throttling and the idle deadline |
| `./gradlew :app:testDebugUnitTest` | Both Room upgrade paths, chart isolation, optimistic concurrency, revision history, zoom geometry, tablet and phone chart interactions, duplicate and stale write handling, dashboard totals, DataStore, patient updates, sorting, search, archiving, PIN wrapping, tampering, restart, interrupted setup, idle lock and Compose flows |
| `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lint :app:lintRelease` | Packaging, Android test compilation, release verification and static checks |
| `./gradlew :app:connectedDebugAndroidTest` | Real Android Keystore API, SQLCipher database creation and schema migration, encrypted header check, invalid and valid PIN, archive and restore, secure-window flag, background and resume lock |

The JVM Android suite uses Robolectric API 35 with a software device-key substitute and framework SQLite. This isolates repository and credential behavior without pretending to exercise the Android Keystore provider or native SQLCipher on a workstation. The Android device suite runs those adapters. The fresh-install security test skips an installation that already has a vault or database and leaves its fictional clinic on the disposable AVD. Use a new AVD for each clean run. Check the skipped count, especially on reruns. Password derivation and dex optimization can take minutes under software CPU emulation.

The Compose tests use a 390 × 840 dp phone, a 720 × 1080 dp portrait tablet, and 960 × 640, 1024 × 700 and 1280 × 800 dp landscape tablets. For local visual review only, set `TDZ_LAYOUT_REVIEW=1` and run `./gradlew :app:testDebugUnitTest --tests '*LayoutTest' --rerun-tasks`. The test host writes fictional, synthetic screen captures under the ignored `app/build/layout-review/` directory. This does not change app screenshot protection. Test reports are under each module’s `build/reports/`.

## In-place upgrade in airplane mode

`EncryptedUpgradeTest` exercises both exported source schemas in temporary, independently keyed databases and removes only its own files. For a process restart test, `InstalledUpgradeTest` is opt-in. Run it **only** on a disposable AVD containing the fictional clinic left by the Milestone 1 `DeviceSecurityTest`. It attempts the fixture PIN, verifies the expected clinic and original patient before writing, then leaves a second synthetic patient on the AVD. All other installations should skip this test. Use the same debug signing identity for both versions. Set airplane mode and disable Wi-Fi before running the following from the repository root.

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

## Device checks before any pilot

1. Start offline on a fresh device. Confirm that setup blocks invalid fields and duplicate PIN confirmation errors. Create a fictional clinic and check that the register starts empty.
2. Create, search, edit, archive and restore a fictional patient. Verify identity, registration date, dashboard counts, alphabetical order and clearing a search. Repeat after force-stopping and restarting the app.
3. Change the timeout, wait without input and confirm a lock. Verify the app also locks after switching away. Exercise wrong PIN cooldown through process restart and reboot. Change the PIN, reject the old one and accept the new one.
4. On supported hardware, exercise biometric opt-in, cancellation, lockout, disablement, new device enrollment and PIN fallback. Confirm that denial or key invalidation never opens a clinic.
5. Check screen recording, screenshots, recents thumbnails, external displays, system backups and device transfers. Inspect application logs for disclosure using synthetic data. Confirm an invalid vault never silently initializes a new clinic.
6. Rotate while editing. Check split-screen resizing, on-screen keyboard, large fonts, dark mode, TalkBack order and touch targets on Android 8 and current tablets. Measure PIN latency, memory, startup and searches on representative hardware.
7. Validate low-storage failures, abrupt shutdowns, migrations, clock changes, key loss and recovery using disposable data. Document unresolved risks before authorizing a clinical pilot.
