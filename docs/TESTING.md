# Milestone 1 verification

All fixtures are fictional. Run emulator checks on a fresh disposable test AVD. Never install development APKs over a clinic’s only copy of its records.

## Automated checks

| Command | Coverage |
| --- | --- |
| `./gradlew :domain:test` | Dates and field validation, new PIN policy, clock handling, escalating throttling and the idle deadline |
| `./gradlew :app:testDebugUnitTest` | Room persistence, patient updates, sorting, search, archiving, PIN wrapping, tampering, restart, interrupted setup, idle lock and Compose flows |
| `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lint` | Packaging, Android test compilation, release verification and static checks |
| `./gradlew :app:connectedDebugAndroidTest` | Real Android Keystore API, SQLCipher database creation, encrypted header check, invalid and valid PIN, archive and restore, secure-window flag, background and resume lock |

The JVM Android suite uses Robolectric API 35 with a software device-key substitute and framework SQLite. This isolates repository and credential behavior without pretending to exercise the Android Keystore provider or native SQLCipher on a workstation. The Android device suite runs those adapters. It skips an installation that already has a vault or database and leaves its fictional clinic on the disposable AVD. Use a new AVD for each clean run. Check the skipped count, especially on reruns. Password derivation and dex optimization can take minutes under software CPU emulation.

The Compose tests use a 390 × 840 dp phone, a 720 × 1080 dp portrait tablet, and 1024 × 700 and 1280 × 800 dp landscape tablets. For local visual review only, set `TDZ_LAYOUT_REVIEW=1` and run `./gradlew :app:testDebugUnitTest --tests '*LayoutTest' --rerun-tasks`. The test host writes fictional, synthetic screen captures under the ignored `app/build/layout-review/` directory. This does not change app screenshot protection. Test reports are under each module’s `build/reports/`.

## Device checks before any pilot

1. Start offline on a fresh device. Confirm that setup blocks invalid fields and duplicate PIN confirmation errors. Create a fictional clinic and check that the register starts empty.
2. Create, search, edit, archive and restore a fictional patient. Verify identity, registration date, dashboard counts, alphabetical order and clearing a search. Repeat after force-stopping and restarting the app.
3. Change the timeout, wait without input and confirm a lock. Verify the app also locks after switching away. Exercise wrong PIN cooldown through process restart and reboot. Change the PIN, reject the old one and accept the new one.
4. On supported hardware, exercise biometric opt-in, cancellation, lockout, disablement, new device enrollment and PIN fallback. Confirm that denial or key invalidation never opens a clinic.
5. Check screen recording, screenshots, recents thumbnails, external displays, system backups and device transfers. Inspect application logs for disclosure using synthetic data. Confirm an invalid vault never silently initializes a new clinic.
6. Rotate while editing. Check split-screen resizing, on-screen keyboard, large fonts, dark mode, TalkBack order and touch targets on Android 8 and current tablets. Measure PIN latency, memory, startup and searches on representative hardware.
7. Validate low-storage failures, abrupt shutdowns, migrations, clock changes, key loss and recovery using disposable data. Document unresolved risks before authorizing a clinical pilot.
