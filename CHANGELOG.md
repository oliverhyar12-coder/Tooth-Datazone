# Tooth Data Zone change log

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
