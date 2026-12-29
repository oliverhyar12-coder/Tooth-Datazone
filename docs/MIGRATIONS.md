# Room migration history

## RC6 compatibility

RC6 keeps Room at version 6. There is no DDL change, reset, or data rewrite on an RC5 update. Keep the package ID and signing identity consistent. The v1 through v5 fixtures exercise the registered upgrade paths to v6.

Encrypted TDZ archive recovery is separate from Room migration. Older clinics may have a different physical column order. The reader matches the complete set of column names against the local schema before binding values in archive order. It validates typed values and rejects oversized or malformed frames. Restore requires an empty clinic and validates foreign keys, clinical history, treatment links, attachment parts, invoice ownership, payment currency and ledger revisions in the same transaction. An error rolls back the imported rows and the restore history entry together. Keep the original clinic and a previous verified backup until a full recovery drill succeeds.

## Version 1

The clinic and app settings each have a single row. Patients have an auto-generated integer key, original creation and registration dates, last modification time and a reversible archive flag. The displayed patient number is derived from the integer key. Date-only values are local ISO calendar dates. Timestamps are epoch milliseconds.

## Version 1 → 2

After successful authentication, Room opens the same SQLCipher file with the existing random database secret. `Migration1To2` is registered in `ToothDatabase.migrations`. Room applies the upgrade transaction and validates the resulting schema. There is no destructive fallback or downgrade path.

| Added to patients | Default | Purpose |
| --- | --- | --- |
| `email`, `emailKey` | Empty strings | Display address and lowercased lookup key |
| `bloodType` | `UNKNOWN` | Stable enum name, including unspecified status |
| `allergies`, `chronicDiseases`, `medications`, `surgeries`, `medicalHistory` | Empty strings | Optional medical information. Blank means unknown |

The migration uses additive `ALTER TABLE` statements. It preserves the table, generated ID sequence, archive status, dates, existing demographics, clinic, preferences and `notes`. The former general notes column is now the clinical notes field. Age is derived at display time.

Four new indexes cover `emailKey`, `birthDate`, `(registered, id)` and `(archived, registered, id)`. Existing phone, name, archive and modification indexes remain. Duplicate detection considers equal phone digits, a matching nonempty normalized email, or matching normalized name and birth date. It excludes the current ID on edit. No unique contact constraint prevents separate family members from sharing details. ID is the tie breaker for same-day registrations. Arbitrary substring search uses bound parameters and may scan the matching archive partition. Measure latency with representative volumes before scaling.

## Version 2 → 3

The KSP-generated `@AutoMigration(from = 2, to = 3)` on `ToothDatabase` creates six tables and their indexes. The generated migration uses the version 2 export as input. The existing manual 1 → 2 migration remains registered so version 1 upgrades use both steps in order. The original patient, clinic and settings tables retain their data and keys. A migrated patient has no invented examinations or findings.

| Table | Key and relationship | Contents |
| --- | --- | --- |
| `dental_exams` | Generated ID, indexed by patient, exam date and ID | Local ISO date, dentition, creation time and initial examination note |
| `exam_teeth` | Generated ID, unique examination and FDI number | The 20, 32 or 52 positions for that examination |
| `dental_changes` | Generated ID, indexed by tooth and ID, optional unique predecessor | Immutable action, reason and device timestamp in epoch milliseconds |
| `clinical_conditions` | One-to-one with a change, keyed by change ID | Clinical code, observation or completed procedure, attention flag |
| `finding_surfaces` | Composite key of change ID and face | One row per surface. Zero rows means whole tooth |
| `dental_notes` | One-to-one with a clinical condition | Optional clinical text for that version |

Foreign keys protect each relationship. An additional composite foreign key ties a successor to the same examination tooth as its predecessor. A unique predecessor index prevents branching. A new observation has no predecessor. Editing and correcting create a successor. Invalidation adds a terminal event without a clinical condition. Active findings are condition-bearing revisions with no successor. Entries are ordered by generated ID within an exam so equal timestamps and clock changes do not affect ordering.

`LocalDentalRepository` checks the patient is active and the exam belongs to that patient inside the write transaction. It compares the last change ID with the version the editor opened, validates all requested changes against that snapshot, and then inserts all revisions, surfaces and notes together. An invalid or stale change rejects the batch. The DAO exposes no destructive chart operations. This is application-level revision history, without cryptographic integrity guarantees against privileged database modification.

## Version 3 → 4

Room generates the additive migration from the exported version 3 and 4 schemas. It introduces six empty tables. Existing patients, archived records, chart revisions, local credentials and database encryption are unchanged. There are no initial financial postings.

| Table | Data and safeguards |
| --- | --- |
| `entries` | Generated ID, kind, currency, amount in minor units, date, method, description, supplier, cadence, revision and archive flag. Optional foreign keys reference a patient, invoice, original recurring expense, completed clinical condition and receipt. Indexes cover all links, currency with archive and date, patient with currency and date, and active recurrence. Unique series ID and occurrence prevent double posting. |
| `entry_history` | Timestamped snapshots keyed by entry ID and revision. Foreign keys to the ledger and original image preserve the audit trail. |
| `receipts` | Compressed JPEG bytes with generated IDs. List queries leave image bytes out. |
| `expense_categories` | Custom names keyed by a locale-independent lowercase value. Built-in categories ship with the application. |
| `finance_preferences` | Singleton currency selection. A missing row defaults to USD. |
| `appointments` | Patient foreign key, local date, start and duration in minutes, visit reason, status and revision. Indexed by date and start, patient and date, and status with date and start. |

A single Room transaction validates identity, currency, treatment link, invoice capacity and revision, then posts the charge, any initial payment and audit snapshots. Payment rows point to charges. Totals exclude archived entries and count only cash movements. Outstanding balances include archived patients so archiving a patient cannot erase a debt. Appointment overlap checks and writes also share a transaction. No chart edit implicitly changes a financial entry.

## Version 4 → 5

Room generates an additive migration from the checked-in version 4 and 5 schemas. Existing IDs, keys, chart revisions, attachments, invoices, app settings and visits remain in the encrypted file. There is no data deletion or refiling of historical patients. Empty strings are the defaults for the new non-null patient columns `alerts` and `dentalHistory`. These mean unknown.

| Added table | Integrity and access paths |
| --- | --- |
| `treatment_steps` | Append-only plan transitions. Indexed by tooth and stage. A unique predecessor and composite foreign key keep each chain on the same exam tooth. Completion has a unique link to the chart procedure. |
| `record_events` | Patient foreign key, operation, detail and epoch timestamp, indexed by patient and sequence. Captures changes from this upgrade onward. |
| `clinical_files` | Patient foreign key, label, MIME, size, timestamp and reversible archive state. A patient, archive and ID index keeps content out of list queries. |
| `clinical_file_parts` | File foreign key and composite key of file ID and zero-based position. Chunks up to 256 KiB keep each blob below Android cursor-window and backup frame limits. |

The portable writer now emits **TDZ5**, with the four new tables after the original fifteen. The reader accepts both TDZ4 and TDZ5. It checks the authenticated format, row sequence, allowed table order and column sets, required singleton rows, chunk continuity and lengths, plan completion links to the same patient, FDI site and procedure in a compatible exam, completion marker, end of stream and foreign keys. Legacy patient columns receive their new defaults. Unknown formats fail closed. Recovery never copies device credentials or executes SQL supplied by the file. Rehearse restoration on an empty installation before relying on a file.

## Version 5 → 6

Room generates an additive migration from the checked-in version 5 and 6 schemas. It adds `backup_events` with a numeric auto-generated primary key, operation, SHA-256 digest, and epoch-millisecond timestamp plus `index_backup_events_digest`. No patient rows, identifiers, credential envelopes or existing indexes are rewritten. Existing installations begin with empty backup history. The first entry appears after a successful backup, verified read, copy or restore.

The reader and writer retain the TDZ4/TDZ5 rules above. The device-local history table stays outside the portable format and the empty-clinic guard. A successful restore logs the file digest in the same transaction. Restoration checks invoice and payment kind, currency, owner, archive status and sums, SQLite quick check and foreign keys before commit. The separate integrity check parses the file without applying rows.

## Testing and failure handling

The shared `verifyUpgrade` fixture constructs a version 1, 2, 3, 4 or 5 database from the corresponding exported JSON. It seeds active and archived patients, clinic and preferences, opens version 6, checks the old data and ID sequence, writes patient, chart and billing fields and checks persistence after closing and reopening. It runs with framework SQLite in Robolectric and with SQLCipher in `EncryptedUpgradeTest`. [Testing](TESTING.md) also covers updating disposable installations of versions 1 through 5 without clearing them.

On a failed upgrade, preserve the device, database, vault and signing identity. Investigate the error on a disposable reproduction. Do not clear app storage, remove a key, reinstall an older build or construct a replacement clinic. A previously verified version 4 or 5 backup can be restored on a separate empty installation. It cannot recover later changes.

For a future change, increment the version, register an explicit migration, commit the new KSP export alongside earlier schemas and exercise each supported path on encrypted fixtures. Records belonging to a patient can reference `patients.id` through indexed foreign keys. Archiving must preserve associated data.

## 1.0.0-rc.4 · Tooth position vocabulary

The six position observations use the existing text condition code, tooth relationship and append-only revisions. No table, schema version, database key or migration changed. The application renders the current examination from those records. It stores no new model files or patient-specific copies.

The writer checks the complete condition history inside the export transaction. When a position code exists, even in a superseded revision, it uses the authenticated **TDZ6** marker. Its 19-table layout is identical to TDZ5. Earlier apps reject the new marker before inserting rows they cannot read. Other backups still use TDZ5. This version reads TDZ4, TDZ5 and TDZ6. The backup marker is independent of Room version 6.

## Milestone 8 · Room 7 and 8

The additive 6 → 7 migration creates medical_reviews, plan_details, plan_sessions, clinical_photos, photo_marks, prescriptions, medicines and invoice_lines. Plan-related data references the first step. A photo reuses a clinical_files primary key and its authenticated chunk store. Medicines reference the prescription, whose reference has a unique index. Lines reference a charge. Empty extension tables are valid for an upgraded clinic. Missing reviews leave allergy status unknown when the old allergy field is blank. The additive 7 → 8 migration adds payment_exchange keyed by payment ID. The original currency is the other member of the two-currency pair. Adding a third currency requires an explicit data migration.

The TDZ8 backup adds those nine tables to the prior 19 and authenticates a schema number and creation timestamp. The writer selects TDZ8 for any extension row or scheduled or on-hold history. Otherwise the compatible TDZ5 or TDZ6 writer applies. The reader accepts TDZ4, TDZ5, TDZ6 and TDZ8. Use a Milestone 8 reader for TDZ8. Backup event history, schedules and device credentials stay with the installation. Validate upgrade and restore separately. Do not downgrade an upgraded database.

## Room 9 · Grouped treatments and recall history

The additive 8 → 9 auto migration creates plan_members and recalls. A plan member links an original treatment step to its group's first step. Both columns reference treatment_steps. Each course can belong to one group, indexed by groupId. New steps, details, sessions and procedures retain the prior schema. An existing course without a membership remains independent.

Patient-owned recalls reference the previous row when rescheduled or closed. A unique previousId index prevents forks. Patient history and open due dates have separate indexes. A TDZ9 archive includes both tables after the TDZ8 tables, with authenticated version and creation time. Import verifies group anchors, examination consistency, enum values, prior ownership, ordering and state before commit. Older backups use their original table sets. The writer keeps the older compatible format when both new tables are empty.
