# Milestone 9 · Validation report

Tooth Data Zone 1.0.0-rc.9 (15) · Data Zone · Android 8+

Review branch `milestone-9`, based on Milestone 8 commit `c321c34`. See the [plan and operating guide](docs/MILESTONE_9.md) and [Room 9 changes](docs/MIGRATIONS.md).

## Clinical workflow

- A multi-selection creates a group of original treatment steps in one transaction. Each item retains its own FDI site, surfaces, lifecycle, session notes, costs and photos. Existing individual courses remain available under Treatment details.
- The Android print adapter receives a read-only A4 estimate. The active non-cancelled lines need estimates in one currency. Billing remains an explicit action per completed procedure through the existing editor. Confirm the billing currency and actual amount. One linked invoice covers one completion.
- The worklist opens appointment editors, latest dated medical reviews, individual procedure details and recalls. It separates due and overdue work. Every recall change appends a revision and rejects stale updates. The existing encrypted alarm queue stores times only.

## Test evidence

| Check | Observed result |
| --- | --- |
| Gradle on JDK 17 | Debug APK and instrumentation APK assembled. Android lint finished with 0 errors and 16 version-update warnings. |
| Host tests | 22 domain and 114 Android JVM tests passed, zero failures or skips. Includes 32 Compose tests and upgrades from Room versions 1 through 8. |
| Phone and tablet | Dark portrait 390 × 840 dp opened a recall with reminders off and completed it. Landscape 1280 × 800 dp selected 16 and 26, created a plan and opened its print confirmation. An earlier save notification intercepted taps. Inline confirmation fixed the regression. |
| Offline API 26 x86 emulator | 5 tests passed with airplane mode enabled, Wi-Fi and mobile data off and no active network. SQLCipher 8 → 9, encrypted workflow reopen, A4 estimate, prescription and invoice generation, transient camera buffer. |
| Package | Verified signature, version increase 14 → 15, package ID and certificate against the local Milestone 8 debug APK. No network or broad storage permission. |
| Register | 10,000 synthetic records on Robolectric. Median first page 0.116 ms, exact ID 0.064 ms and infix 2.103 ms. These repository measurements exclude screen rendering. |

Run the commands in [Android verification](docs/TESTING.md). The portable recovery test ran on the host. Device checks used a disposable emulator with fictional data.

The fictional repository scenario estimated $100.25 on FDI 16 and $80.00 on FDI 26. The estimate left the ledger empty. A $30.00 payment against the completed filling on 16 left $70.25 due. A retry and a second attempt after a chart correction both failed safely. Reopening the database showed one invoice, one completed procedure and 26 still planned.

The encrypted emulator scenario used an independent $180.00 estimate and a $25.00 payment against a $100.00 charge. It checked the $75.00 balance, worklist and both teeth after reopening. Room tests also covered transaction rollback, cross-patient rejection, rescheduling, cancellation, superseded reviews, and encrypted TDZ9 export, verification and restore into an empty database.

## Evaluation

Follow [installation and recovery](docs/RELEASE.md). Keep a verified portable backup, preserve the existing installation and require a matching signer. Check the plan, session links, invoice, balance and recall revisions on a separate restored test clinic before accepting an upgrade. Older clients cannot import TDZ9.

Remaining hardware checks include physical printer output, real tablet and phone ergonomics, Android 13+ notification permission transitions, delayed alarm delivery under battery restrictions and backup transfer between two physical devices. The build uses a debug signer. Use fictional data for acceptance testing.
