# Milestone 8 · Audit and implementation plan

Base 0f5dd9b on feature/premium-ui-finance, clean and synchronized with GitHub. Main ends at Milestone 3. The exported Room history spans 1–6, with an explicit first migration and additive auto migrations thereafter.

## Audit

- The RC6 README accurately describes patient paging, allergy text, clinical event history, 2D/3D FDI charts, appointments, charges, collections, expenses, filtered reports and locked document transfers. The acceptance evidence in PRODUCTION_AUDIT.md belongs to RC6. Online CI lint also offered 16 dependency updates.
- CareRepository appends one step per status, with atomic completion through LocalDentalRepository. Four statuses, free text and general attachments provide partial coverage. Missing features include plan economics, sessions, photo comparisons, review dates, allergy certainty and acknowledgement.
- FinanceRepository implements independent USD/LBP ledgers, receipts, recurring expenses and cash accounting. Reports.kt provides A4 output and Documents.kt handles reauthentication, SAF and encrypted ZIP. Missing features include prescription history, itemisation, reductions, taxes and line trends.
- SQLCipher, Keystore, PIN, biometrics, protected windows and a permission allowlist are already in place. The Kotlin plugin build-cache advisory remains open. File transfer leaves the authenticated workspace, so retaining clinical drafts in saved state would create a privacy risk. External apps can retain exports.
- ClinicBackup authenticates row frames and restores into an empty clinic transactionally. It enumerates tables manually. Any extension requires both format selection and relational checks. Daily and weekly snapshots run on unlock. Existing automation rotates two local copies.
- Workspace uses Navigation Compose, adaptive rails and patient panes. The domain module owns rules. Some feature repositories are exposed via the finance view model and some editors own business logic. Reuse session scope, Live, CareDialog and native Compose theme controls. Keep validation in repositories and domain types.

## Execution plan

1. Capture this baseline and branch from RC6.
2. Add indexed Room relations via additive 6 to 7 migration and test old schemas.
3. Extend medical reviews, acknowledgement, plan states, details and sessions with patient and revision checks.
4. Reuse encrypted attachment chunks for clinical images, add capture, gallery, annotations and comparison.
5. Add clinician-entered prescriptions and exact itemised charges with A4 output and protected transfers.
6. Extend analytics on posted cash flows. Keep plan costs separate from posted income.
7. Include clinical relations in authenticated portable backups, add a restore preview and rehearse rollback and recovery.
8. Exercise phone and tablet flows, migration and regression suites, package checks and benchmarks. Record limits and publish the reviewed branch for further validation.

## Clinical workflow

**Medical history.** Edit the patient’s existing allergy, blood type, condition, surgery, medication, emergency and note fields. Use Medical history → Review medical history to choose severity, record acknowledgement and set the next review date. Empty allergy text stays unknown until the clinician explicitly confirms absence. A new patient revision invalidates that confirmation and prompts review. Severity is entered by a clinician. Review reminders use the device calendar while the profile is open. Critical reviews require acknowledgement. Clinical decisions, contraindication checks and medication reconciliation remain the dentist’s responsibility.

**Treatment.** Select a tooth in the odontogram and use Plan treatment. Each course follows the initial treatment step ID through later status rows. In the patient overview open Treatment details to filter by status and record priority, costs, dates, description and dated sessions. Use the chart to schedule, start, pause, resume or complete a plan. Scheduling a treatment status is separate from booking an appointment. Completion records a chart procedure in the selected examination. Each site has an independent course. For multi-tooth care, plan each FDI tooth individually. Progress counts completed courses out of all non-cancelled courses. Actual and estimated costs have no automatic ledger effect.

**Photography.** Open Clinical photos. Capture or import a JPEG or PNG, unlock again, confirm patient, phase and date, and optionally link a plan or tooth. Plan linkage fixes the FDI site. Capture supports up to 12 MiB of input. The app stores an orientation-adjusted JPEG clinical copy with a maximum long edge of 2048 pixels. Keep original diagnostic files separately under appropriate controls. The general attachment workflow also supports original files up to 8 MiB. The gallery pages six photos at a time and retains a small in-memory thumbnail cache. Tap one image to zoom, pan or place a point and note. Use Compare on the first, tap a second, then choose Slider to reveal the second photo. Images use their own aspect ratios with no automated registration. Confirmed archive retains marks, notes and the clinical copy. Restore from Archived photos. Explicit protected export is under Clinical notes → Clinical attachments.

**Prescriptions.** Enter professional credentials, medication, dosage, frequency and duration for every item. Review all directions before issue. The clinician enters every medication field. Issued records retain the patient, clinic, credentials, date and reference at issue. The A4 header uses a clinic-initials monogram. Use the history to preview pages, send to Android printing or save and share an encrypted ZIP. There is a handwritten signature area. Validate applicable prescription rules and printing with a licensed prescriber.

**Invoices.** Choose Billing → Itemised invoice. Enter a service category for the invoice and each procedure’s quantity, unit price, line discount and tax in the invoice currency. Discount and tax are fixed amounts. Optional initial collections and subsequent payments alone enter revenue. A charge retains its line total. Correct a mistaken amount by archiving linked payments and then archiving and reissuing the invoice. For direct linkage to a completed chart procedure use New invoice. Invoice PDFs include active payment methods and current status.

**Exchange.** To settle an invoice in the other currency use Record payment, choose the invoice and enable Received in. Enter the amount received and LBP per USD. The app credits the invoice ledger once and stores the original amount and quote in payment details. Conversion uses decimal arithmetic and rounds half up once to the invoice currency’s smallest unit. A correction requires archiving and re-entering the converted payment. Reports in each currency show collections by the invoice’s service category. There is no combined-currency total.

## Architecture and verification

- The domain layer owns lifecycle transitions, exact conversion and revenue aggregation. Room stores immutable reviews, treatment revisions, sessions, annotation points, issued documents, invoice lines and payment quotes. The session-scoped finance repository exposes the clinical repository through the existing view model. Compose observes keyed flows and discards draft UI state across a lock.
- The chart and register use the existing treatment step graph. SQL foreign keys protect references, transactions recheck active patients and restore validates record ownership. See [migrations](MIGRATIONS.md) and [security](SECURITY.md).
- Use JDK 17 and the [build guide](RELEASE.md). Run the domain, Android JVM and lint tasks and install the matching debug and debugAndroidTest APKs on an isolated, offline emulator. Run DocumentDeviceTest for actual Android A4 PDFs and camera-buffer I/O. Run scripts/check-offline.sh storage for SQLCipher migration and recovery checks. Use only synthetic fixtures.
