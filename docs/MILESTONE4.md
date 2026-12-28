# Clinical management in 0.5.0

This release extends the same single-clinic, offline installation. Verify the patient ID and date of birth at each encounter. Use fictional records until clinical, security, disaster recovery and privacy reviews are complete.

## At intake

1. Search by name, ID, phone or email. **Advanced filters** combines gender, a recorded allergy field, medical alerts, open plans, age under 18 and registration this month. Search and sort also apply to the archived register. Reset filters if an expected patient is missing.
2. Check duplicate warnings before creating a record. Confirm any shared phone or email with the patient. There is no automatic merge.
3. Review emergency contact, allergies, medicines, chronic conditions, surgeries, medical and dental histories, and medical alerts. Blank medical fields mean unknown. An allergy filter matches any entered text, including a recorded denial. A clinician must interpret it. Review alerts in the profile and chart.
4. Record progress in **Clinical notes**. Profile edits add dated before-and-after entries under **Record history** in the profile. Registration, archiving, restoration, appointment changes and file actions also appear here. Existing pre-upgrade events are not reconstructed.

## At the chair

Open the chart, select one tooth by touch or FDI and save or undo pending chart edits. Choose **Plan treatment**, select a procedure, optional applicable surfaces and notes, and save. Repeat for additional procedures. A plan does not change the observed condition or create a debt.

Select the tooth to start or complete a plan. Choose an exam that includes the tooth and whose date matches the actual visit. A completed procedure is recorded in that exam. A plan may skip the ongoing stage. Cancelling requires a reason. To revise an open plan, cancel it with an explanation and create a new one. Use the chart correction workflow for clinical errors after completion. Review any affected billing separately.

**Overview → Treatment timeline** shows chart observations, corrections, invalidations and plan activity together. Select an exam link to review its context. Active plans appear above the timeline. History is patient-specific and the clock comes from the device. Confirm that device time and the selected exam are correct.

See the [chart guide](ODONTOGRAM.md) for anatomy and assumptions. A dentist must validate the surface rules, permitted combinations, procedure vocabulary, handling of repeated work and the clinical meaning of corrections. There is no automatic diagnosis or suggested treatment.

## Clinical files

From **Clinical notes**, attach a local JPEG, PNG or PDF up to 8 MiB. Return from Android’s picker, unlock as required, verify the patient and label the file. The original bytes including any metadata remain in SQLCipher. Images are checked for decodable dimensions. PDF identification checks the signature only. Import files from trusted sources.

Image previews are sampled and can differ in orientation. They are for identification only. Use **Save copy** to access the original, including for PDFs. Version 0.5.0 created a readable external file. From 0.6.0, unlock again and set a separate passphrase to save the original in an AES ZIP. Control access and retention at the destination. Archive and restore retain the encrypted original. The app does not interpret radiographs or DICOM.

## Calendar and accounts

**Schedule** offers day, Monday-to-Sunday week and calendar month views. Select a date to see bookings or add an appointment on that day. Counts exclude cancellations. An overlapping booking is rejected even if two editors try to save at once. Open an appointment to reschedule or record its outcome. Review a patient’s visits from the profile.

Turn on **Appointment reminders** in Settings and grant notification access when prompted. Android schedules one local, inexact alarm at a time, targeting 30 minutes before a booked visit. Visits booked within that window may prompt immediately. Notifications are generic and grouped. Android power controls, blocked notifications, force-stop, delayed delivery and clock changes can prevent a timely alert. Check the schedule directly.

From **Billing**, link a completed treatment or enter a manual service. Enter an optional first payment, then record subsequent collections against that charge. Open the charge and choose **Save invoice PDF** for its current balance. The invoice and payment receipt have distinct purposes. See [Finance](FINANCE.md).

## Dashboard definitions

| Measure | Source |
| --- | --- |
| New patients | Six local calendar months through today, including archived registrations |
| Treatment completion | Completed plans divided by planned, ongoing and completed plans, counting only the latest step of each chain. Cancelled plans are excluded. |
| Most common treatments | Up to five most frequent current completed chart procedure entries across all exams. Includes direct completions without a plan. |
| Monthly revenue | Posted income excluding archived transactions in the selected currency |
| Outstanding payments | Unpaid invoice balances in that currency, including outstanding debt of archived patients |

Completion history records what the clinician confirmed at the time. Later chart corrections can change procedure counts independently. An invalidation does not silently reverse a plan completion, payment or invoice. Reconcile corrected records before using the figures for operational decisions.

## Recovery

Use **Settings → Automatic backups** to create the first encrypted snapshot and select daily or weekly rotation. Keep a strong separate passphrase. The scheduler checks on unlock and every 15 minutes while unlocked. It catches up after a missed interval when the clinic reopens. The two newest copies share the device’s failure risk. Export a copy to separate protected storage and test a restore on a separate empty installation. Disabling the schedule preserves existing copies. A passphrase change applies to subsequent copies.

[Security and privacy](SECURITY.md) covers keys, exports, verification and residual risks. [Migrations](MIGRATIONS.md) covers both update paths.

## Architecture

The existing session owns Room, SQLCipher, repositories and state flows. `CareRepository` uses `CareDao` for patient-scoped queries, file chunks and aggregates. Plan completion verifies the latest plan step, patient, tooth and target exam version, then calls the chart repository in the same Room transaction. The completed procedure stays the single clinical source for invoice linking. A rejected chart write rolls back the entire transition. Financial and appointment writes retain revision checks.

The unlocked Compose workspace owns `SessionAutomation`. It observes booked times and checks the encrypted backup schedule. `ReminderReceiver` has no database handle and never authenticates the user. Device-specific reminders and backup rules are excluded from portable backups. Configure them on the destination after a restore.
