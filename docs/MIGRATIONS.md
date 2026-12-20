# Room migration history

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

## Testing and failure handling

The shared `verifyV1Upgrade` fixture constructs a version 1 database from the original exported JSON. It seeds active and archived patients, clinic and preferences, opens version 2, checks the old data and ID sequence, changes every new field and checks persistence after closing and reopening. It runs with framework SQLite in Robolectric and with SQLCipher in `EncryptedUpgradeTest`. [Testing](TESTING.md) also covers updating a disposable installed version 1 app without clearing it.

On a failed upgrade, preserve the device, database, vault and signing identity. Investigate the error on a disposable reproduction. Do not clear app storage, remove a key, reinstall an older build or construct a replacement clinic. No independent restore mechanism exists yet.

For a future change, increment the version, register an explicit migration, commit the new KSP export alongside earlier schemas and exercise each supported path on encrypted fixtures. Records belonging to a patient can reference `patients.id` through indexed foreign keys. Archiving must preserve associated data.
