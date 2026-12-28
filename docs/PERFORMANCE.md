# Android performance review

## 1.0.0-rc.6 register and dashboard

Measured on a two-vCPU Linux host with SQLite 3.53.1, with no emulator or build running. `python3 scripts/benchmark-finance.py` uses the exported v6 schema, 10,000 synthetic patients and 29,091 synthetic ledger rows. It alternates execution order and discards five warm-up pairs before taking the median of 31 pairs. Timings include SQL and Python row conversion and reduction. They exclude SQLCipher, Android runtime, disk latency and rendering.

| Query | RC5 median CPU | RC6 median CPU | Rows returned | Equivalent result |
| --- | ---: | ---: | ---: | --- |
| USD outstanding | 11.779 ms | 3.871 ms | 6,325 → 1 | 59,140,218 cents |
| LBP outstanding | 2.036 ms | 0.744 ms | 1,054 → 1 | 9,855,672 pounds |
| Duplicate review with a shared birth date | 10.133 ms | 1.797 ms | 10,000 → 20 | 20 matches |

The dashboard requests a single exact sum per currency. The balances screen keeps a separate paged query. Duplicate review still considers normalized phone or email matches and legacy whitespace variants. Names with non-ASCII characters can take the broader fallback path. The register skips irrelevant database observers and shares date updates with the session.

`RegisterStressTest` on Robolectric API 35 with framework SQLite traversed four sort orders after reopening 10,000 rows. The initial debug run measured median first-page (50 rows), next-page, exact ID and substring queries of **138 µs, 164 µs, 82 µs and 2,092 µs** respectively. The final debug rerun after the build dependency changes, while the emulator was running other checks, measured **191 µs, 189 µs, 120 µs and 2,051 µs** in the same order. A separate host SQL run of `scripts/benchmark-register.py` measured **31.6 µs, 4.3 µs, 1,683.6 µs and 35.4 µs** for the first page, exact ID, name substring and last page with a known cursor. That script uses an older pre-pagination baseline. Its full gain cannot be attributed to RC6.

### Installed update sample

Used a disposable Android 8.0 x86 software emulator at 390 × 840 mdpi with airplane mode on, no default network and a synthetic clinic. The RC5 and RC6 debug builds used the same package, signing key, device and data. Stopped other build workloads while measuring. For each version, used `adb shell am start -S -W` for a process-cold start, then sampled `dumpsys meminfo` nine seconds after Activity Manager returned. Discarded one warm-up and took the median of three samples.

| Version | Activity Manager TotalTime in ms | Median | Total PSS in KiB | Median |
| --- | --- | ---: | --- | ---: |
| RC5 | 2,575 / 2,562 / 2,521 | 2,562 | 41,134 / 41,568 / 41,814 | 41,568 |
| RC6 | 2,306 / 2,457 / 2,360 | 2,360 | 42,352 / 42,638 / 41,702 | 42,352 |

In this sample median launch time fell by **202 ms** and median memory use rose by **784 KiB**. These three measurements per build cannot isolate a cause. TotalTime covers the initial activity display. It excludes the time to enter a PIN, open the encrypted clinic and load a patient.

These measurements do not establish battery life, physical-device startup time or a frame-rate guarantee. Repeat on mid-range hardware with a release signature, representative encrypted files, sustained gestures and memory pressure.

## 1.0.0-rc.5 renderer measurements

A JDK 17 host benchmark rendered the same synthetic 32-tooth chart across 81 measured rotations and zoom levels after 170 warm-up frames. At 420 × 320 pixels during a drag, median single-thread renderer CPU time fell from **7.05 ms to 4.04 ms** and the 90th percentile fell from **8.20 ms to 4.60 ms**. The motion mesh uses 19,712 triangles, down from 62,976. The full-detail mesh is restored after the gesture. At 1000 × 760 pixels, the full-detail median stayed near 18 ms. These timings exclude mesh construction, Android bitmap allocation, Compose and screen presentation.

The unlock and setup screen now opens as soon as the credential check returns. This removes up to 220 ms of deliberate splash delay on fast starts. Register filters that use dates still refresh at midnight. Other register queries stay subscribed across date changes. Physical-device startup and frame times still need measurement.

## Milestone 6 measurements

The dashboard headline calculations now sum exact minor units without parsing each date or building unused graph intervals and category breakdowns. Date bounds operate on the ISO dates written by the repository. A JDK 17 benchmark compared the previous report path and the new totals-only method on the same 10,000 synthetic subtotals spanning 90 days. The February totals matched. After 120 warm-up operations per path, the median of 31 thread-CPU samples (eight summaries per sample) was **1,371.2 µs → 264.3 µs** per summary. This times the calculation on the host and excludes the database and UI.

A fresh run of `scripts/benchmark-register.py` with 10,000 rows measured **34.0 µs** for the first page, **4.5 µs** for exact ID, **2.184 ms** for a name substring and **37.3 µs** for the last page with a known cursor. These are host SQLite 3.53.1 medians and repeat the existing indexing benchmark. The candidate keeps these query shapes. Frame rate, battery, startup and memory on representative Android hardware still need measurement.

## Milestone 5 register

`PatientsViewModel` delays a new text search for 140 ms and cancels obsolete subscriptions. Room binds the filter arguments and reads up to 51 summaries. The view displays 50 and tests the extra row for availability of another page. Navigation keeps a cursor of the last visible sort key and integer ID per visited page. Changing criteria resets the cursor history. An archived or modified record may move when data changes. The list reflects live data and the selected profile still observes its own ID.

Run `python3 scripts/benchmark-register.py` in a checkout with the Milestone 4 commit available. The script builds the v6 schema in host SQLite memory with the same 10,000-row synthetic fixture as the tests. It compares the historical SQL at `7107613` with equivalent current query shapes, asserting identical displayed records. Each measurement includes Python row creation. Timings are medians of 31 process CPU samples after five warmups using SQLite 3.53.1.

| Operation | 0.5.0 µs | 0.6.0 µs |
| --- | ---: | ---: |
| First 50 patients | 77.8 | 64.1 |
| Full TD identifier | 4,597.1 | 4.5 |
| Infix of name | 4,580.8 | 3,353.1 |
| Read page 200 with previous boundary known | 10,053.7 | 38.4 |

The full ID uses the primary key. The latest-first register uses the existing archived, registered and ID index. The prior screen loaded all 10,000 summaries by the last page. These figures measure one page request with the boundary known. They exclude traversal of earlier pages, SQLCipher, Flow and UI. General substring search still scans matching status rows. Profile it on representative hardware before adding any full-text index.

The launch animation now waits up to 220 ms of explicit delay instead of 490 ms when animations are enabled. The UI still waits for credential status. Skeleton alpha changes use a graphics layer to avoid redrawing the entire surrounding composition each frame. No always-on background task or additional blur pass is required. See the [Milestone 5 report](../MILESTONE_5_REPORT.md) for Android results.

## Earlier local measurements

The same offline, software-emulated x86 Android 8.0 AVD held two synthetic patients and their historical chart. The app was stopped and started three times per version. Timing is Android Activity Manager’s first activity launch time. Memory is the first total PSS column from `dumpsys meminfo`, sampled nine seconds after each launch at the locked screen. The upgrade used the same debug signature and no app data reset.

| Debug version | Cold launches, ms | Median, ms | PSS, KiB | Median, KiB |
| --- | --- | ---: | --- | ---: |
| 0.3.0 | 4,995 / 3,230 / 4,471 | 4,471 | 40,297 / 40,838 / 40,738 | 40,738 |
| 0.4.0 evaluation build | 4,305 / 3,706 / 3,967 | 3,967 | 42,656 / 41,651 / 42,075 | 42,075 |

Median startup was 504 ms lower in this small sample and median PSS was 1,337 KiB higher. Startup distributions overlap. The virtual CPU, software graphics, host scheduling, clock drift and small sample make this unsuitable for estimating user-facing speed or proving an improvement. These measurements preceded the final ledger controls and formatter reuse. They exclude PIN derivation, clinic unlock, database migration, the interactive dashboard and the optimized release build.

The optimized, unsigned 0.4.0 release APK is approximately 10.1 MiB versus 17.4 MiB for 0.3.0, a decrease of about 42%. The debug download includes debugging support and remains larger. APK size excludes the installed database, user files, device compilation caches and backups.

### Repeat on a test AVD

```sh
pkg=com.datazone.tooth.debug
for attempt in 1 2 3; do
  adb shell am start -S -W -n "$pkg/com.datazone.tooth.MainActivity"
  sleep 9
  adb shell dumpsys meminfo "$pkg"
done
adb shell am force-stop "$pkg"
```

## Index check

A separate host experiment created the exported version 4 schema in in-memory SQLite 3.53.1 with 100,000 synthetic, evenly dated income and expense entries in two currencies and 50,000 short visits. Each median covers eleven warm reads including row retrieval. It compares the same database before and after creating the Room indexes. It excludes Room dispatch, SQLCipher, storage and UI overhead. Other build tasks were running on the host.

| Read | Without secondary indexes | With indexes | Indexed plan |
| --- | ---: | ---: | --- |
| Latest 40 active USD entries, entry columns only | 13.38 ms | 0.04 ms | `index_entries_currency_archived_date_id` |
| Active monthly USD sums grouped by date and category | 14.04 ms | 0.32 ms | `index_entries_currency_archived_date_id` |
| One day of appointments joined to patient details | 2.94 ms | 0.02 ms | `index_appointments_date_start` |

The comparison isolates specific index lookups. The production ledger additionally resolves patient names and linked payments. Actual query latency depends on the record mix, device and cache state.

## Implementation and trade-offs

- **Startup and battery.** The existing authentication gate delays opening SQLCipher until unlock. Dashboard flows run with lifecycle-aware subscribers. The minute clock stops when unobserved. Recurrence is computed on demand and posted by confirmation. Optional reminders use a single local alarm. Backup checks run only within an unlocked clinic session. There is no network synchronization or always-running service.
- **Rendering.** Compose draws charts with Canvas using up to twelve time intervals and localized animation state. Amounts stay exact until coordinate conversion. Cards layer translucent colors directly. Supporting hardware can blur behind a dialog through Android’s cross-window API. The radius is capped at 48 px. Low-memory devices, power saving, disabled animations and unavailable blur support select a tinted fallback. This avoids copying or filtering the entire screen per card.
- **Data access.** Indexes support scoped ledger and patient lookups, invoice payments, recurring series and calendar time windows. Cash totals aggregate by date and category before chart processing off the main thread. The ledger lazily composes 40-row increments. Patient queries use 50-row increments. Searching free text within a currency still scans matching rows. A very large patient history or all-time report can need substantial memory.
- **Images and export.** Receipt images are sampled before decoding, compressed with a 700,000-byte limit and fetched separately from metadata. Backups authenticate a row at a time. Documents and reports use background dispatchers. A long export holds a database snapshot and can delay writers. PDF statements materialize rows for the selected period. Narrow the dates for large clinics.
- **Packaging.** The release variant uses R8 optimization, code shrinking and resource shrinking. It remains unsigned. Keep the matching mapping file private for any signed release.

## Hardware acceptance work

1. Run release-like builds with stable signing and the same fixture on a maintained midrange phone and a high-refresh tablet. Test portrait, landscape, keyboard resize, split screen and reduced motion.
2. Run AndroidX Macrobenchmark cold and warm starts, encrypted unlock, chart panning, scrolling the register, recording a payment and running a year report. Compare frame deadlines at 60, 90 and 120 Hz. Measure CPU, GPU overdraw, heap, GC, thermal throttling and power with and without dialog blur.
3. Repeat with a large synthetic register, several years of payments and many image attachments. Inspect query plans, restore duration and peak disk use. Evaluate full-text search and a custom Baseline Profile from measured hot paths. No custom Baseline Profile or frame-rate guarantee is included here.

## Milestone 4 implementation

Clinical list reads select file metadata only. Previews load when requested and subsample images to a maximum dimension of about 2,048 pixels. The encrypted database stores the original bytes in 256 KiB chunks. Patient history and timelines initially request ten visible events plus a next-page check. Calendar reads are date bounded. Dashboard counts, groupings and top procedures run in SQLite. The unlocked workspace observes distinct calendar dates for reminders, avoiding a whole-workspace update at each minute tick. A single inexact alarm handles the next eligible visit.

### Patient plan lookup

A host experiment used the exported version 5 schema in SQLite 3.53.1 in memory with automatic indexes disabled and no prior `ANALYZE`. It populated 10,000 fictional patients with one exam and ten teeth each, and one open plan for each of the 100,000 teeth. The lookup requested all open plans for patient 3489. Both variants returned the same ten rows including the exam metadata. The query materialized each result in Python. Measurements use process CPU time, with five warm-up reads and the median of 31 subsequent reads.

| Query | Initial index | Median CPU time |
| --- | --- | ---: |
| Original ordinary join order | `index_treatment_steps_stage` | 9.960 ms |
| Patient exams first | `index_dental_exams_patientId_examDate_id` | 0.013 ms |

SQLite can start with every planned or ongoing step when statistics are absent. The patient and filter queries use SQLite’s explicit `CROSS JOIN` ordering with join predicates so the planner seeks that patient’s exams and teeth before reading plan steps. The stage index remains available for clinic-wide aggregates. These timings isolate a query pattern on the host. SQLCipher costs, device storage, distribution of active plans, planner statistics and Compose rendering will affect actual latency.

Room serializes writes during a consistent backup. Measure contention, storage headroom and recovery time with realistic file volumes before rollout. Earlier 0.4.0 measurements above are historical. They do not establish frame rate, energy use or device performance for 0.5.0.
