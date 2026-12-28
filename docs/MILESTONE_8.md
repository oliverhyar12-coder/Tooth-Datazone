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
