# Tooth Data Zone change log

## 1.0.0-rc.8 · Milestone 8 clinical and financial extensions

- Record dated medical reviews, explicit allergy certainty, severity and acknowledgement against the patient revision. Follow an FDI plan through scheduling, holds, sessions, completion and cancellation.
- Capture or import a private clinical image, compare visits and retain point annotations through archive and restore.
- Issue clinician-authored prescriptions with a snapshot of the clinic and patient. Preview, print or export protected copies. Record and export itemised charges with exact discounts and tax.
- Settle a bill with a quoted currency conversion. Retain the original amount and rate while crediting the invoice currency once. Inspect service collections and trends.
- Migrate existing clinics to Room 8. Preview portable TDZ8 backups before restoring into an empty clinic. Read earlier TDZ4, TDZ5 and TDZ6 archives.
- See [Milestone 8 validation](MILESTONE_8_REPORT.md) for deployment restrictions, test evidence and remaining work.

## 1.0.0-rc.6 · Clinical reliability and privacy review

- Reject stale archive confirmations, birth dates after existing examinations, invalid cross-dentition taps and treatment completions in exams before the plan. Keep historical chart revisions.
- Check for duplicate linked payments on edit and restore. Carry the billing identity of a procedure through corrections. Use generated appointment IDs in patient history.
- Confirm before clearing a draft when changing patients. Prevent a previous patient’s billing details and appointment reason from following the next selection.
- Require fresh biometric proof before removing the PIN. Distinguish a successful PIN change from a failure to retire the unused biometric key. Protect separate dialog windows and report input to the session timer.
- Strengthen backup verification and restore checks for typed fields, arch completeness, surface anatomy, treatment history, invoice ownership, payment links, attachments and audit revisions. Keep the existing Room schema and encrypted backup formats.
- Bound receipt decoding and clinical previews. Import receipt images up to 16 MiB and clinical attachments up to 8 MiB. Stream attachment parts when reading records.
- Compute dashboard balances in SQLite, page through debtor lists, share date updates and reduce unnecessary register invalidation. Preserve exact money formatting for large month-to-month changes.
- Improve large-text dialogs, screen-reader state, narrow chart controls and short tablet windows. See the [audit report](docs/PRODUCTION_AUDIT.md) for verification and residual risks.
- Keep Compose test activities out of APKs. Check native library protections and package permissions in all variants. Verify upgrades with disposable signing fixtures.
- Constrain affected Gradle plugin dependencies separately from the app and disable shared build caches. See the audit for the outstanding Kotlin build-tool advisory.

## 1.0.0-rc.5 · Faster startup and 3D navigation

- Show the setup or unlock screen as soon as local credential status is ready.
- Draw a lighter dental mesh while turning or pinching, then restore full detail when the gesture ends. The camera uses the same framing in both modes.
- Rerun the patient register at midnight only when the current filter depends on the date.

## 1.0.0-rc.4 · Interactive 3D odontogram

- Rotate and zoom both arches, one arch or an isolated tooth. Switch between permanent and primary positions in mixed dentition.
- View the open exam’s recorded findings on anatomical templates. Record qualitative tooth tilt and rotation with the existing save, undo, correction and history workflow.
- Keep Room at version 6. Protect backups containing position codes with a TDZ6 format marker so earlier readers reject them. Continue reading TDZ4 and TDZ5.

## 1.0.0-rc.3 · Gold theme and adaptive layout

- Use gold, ivory and charcoal across both theme modes while retaining dedicated clinical and financial status colors.
- Fill the main tablet workspace, split settings into columns when space permits and show the entire calendar week on narrow phones.
- Keep the clinic database and the debug and evaluation package identities compatible with the previous candidate.

## 1.0.0-rc.2 · Milestone 7

- Refresh the shared Compose theme, form controls and surfaces from an original Tooth Data Zone design guided by the Figma light and dark previews.
- Add adaptive dashboard tiles, a docked tablet sidebar and a shared set of window breakpoints.
- Add accessible financial chart interval navigation and preserve the swipeable phone navigation.

## 1.0.0-rc.1 · Milestone 6

- Reject a repeated identical patient payment inside the invoice transaction. Give separate same-day payments distinct receipt references. Treat expense category collisions consistently on SQLite and SQLCipher.
- Reject recovered payments that precede or disagree with their invoice and reject treatment completions without a completed clinical finding. Roll back inconsistent restores.
- Compute dashboard headline totals without building unused chart intervals and expense distributions.
- Add an opt-in, separately installed evaluation variant and verify update identity, version ordering, certificate and APK digest on a workstation. The core app keeps its offline permissions and Room schema version 6.
- Record host and device validation scope and publication gates in [the Milestone 6 report](MILESTONE_6_REPORT.md).

## 0.6.1 · Navigation and rendering

- Drag across the phone navigation bar to move the glass indicator between sections, or tap a tab as before. Short drags settle back to the selected tab.
- Draw the moving indicator without remeasuring the navigation layout. Reuse surface gradients and combine two glass card fills into one.
- Keep the existing package identity and database schema so updates signed by the same key retain records.

## 0.6.0 · Milestone 5 · Evaluation candidate

### Security and recovery

- Require a fresh unlock and confirmation for file transfers and Android printing. Save reports, invoices, receipts and clinical file copies in password-protected AES-256 ZIPs. Keep encrypted clinic backups in their dedicated TDZ format.
- Validate the structure and size of credential records before use, filter obscured activity touches and reject unsafe control characters across patient, clinic, clinical, schedule and financial writes.
- Add **Verify backup** and device-local backup history with timestamps and abbreviated file fingerprints. Strengthen new backup passphrases while retaining recovery support for existing files and scheduled secrets.
- Read back and authenticate each scheduled file before atomically replacing a previous snapshot. Validate database integrity and linked payments before a restored clinic is committed.
- Upgrade Room from 5 to 6 with an additive history table and index. Preserve the database key, existing records and support for TDZ4 and TDZ5.

### Reliability and interface

- Page the patient register with stable sort-key and patient-ID cursors. Use direct full-ID search and cancel superseded searches. Protect against stale archive and restore actions.
- Improve empty register guidance, previous and next controls, recovery feedback and reduced-motion loading. Shorten the minimum splash animation and move skeleton opacity to a rendering layer.
- Exercise 10,000 synthetic patients, protected exports, migration from five earlier schemas, verification and restore failure, archive conflicts and an interrupted SQLCipher transaction in airplane mode.

### Build and distribution

- Centralize version metadata, inspect packaged release permissions and alignment, produce a Maven inventory and provide a separate, certificate-pinned signing step.
- Extend GitHub Actions verification and publish test reports and a debug artifact. See [installation and release controls](docs/RELEASE.md) and the [verification report](MILESTONE_5_REPORT.md) before evaluating an update.

## Earlier work

- **0.5.0** added treatment planning, patient histories, attachments, calendar views, private reminders and rotating backups.
- **0.4.0** introduced the glass design, offline accounting, patient billing, reports, appointments and portable encrypted backups.
- **0.3.0** added the interactive FDI odontogram and revision history.
- **0.2.0** expanded patient profiles, search, archiving and medical history.
- **0.1.0** established clinic setup, offline authentication and encrypted local storage.
