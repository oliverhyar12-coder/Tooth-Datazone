# Odontogram and examination history

## Charting a patient

1. Open **Patients**, choose a record and check the name, patient ID and date of birth. The overview shows the most recent examination, active finding count, attention flags and history. It previews up to three active entries, putting flagged entries first. **Open chart** shows the full list, including sites and notes.
2. Choose **New exam**. Confirm the date, choose permanent, primary or mixed dentition, and add an optional examination note. **Create exam** immediately saves the examination and its tooth positions. An empty chart makes no assertion about tooth health, presence, eruption or completed work.
3. Tap a crown or its FDI number. **Select by FDI** provides larger targets. Pinch or use the zoom controls, drag a magnified chart to pan, and use **Fit chart** to reset. **Multi-select** applies a single finding to all selected positions. The most recent selection supplies the detail panel.
4. Choose **Add finding**. Select the condition and, where applicable, a whole tooth or specific surfaces. Check the record type. Optionally enter notes and flag the tooth for clinical attention. **Apply finding** stages the entry. **Undo** reverses a staged action, including an entire multi-tooth action.
5. **Save** opens a review with patient identity, examination date, teeth, observations, procedures and reasons. **Save changes** commits the whole batch. Wait for the saved status before leaving. An idle lock, background lock or process death discards pending work for privacy. Interactive navigation requests confirmation before discarding changes.
6. Select a saved examination to review it. Compare the latest exam with the previous one, or choose an earlier exam and **Compare latest**. Zoom applies to both charts. Select the same FDI number on either to inspect the two records. Entries may differ in notes, surface, status or flags even when the counts agree.
7. **Edit** creates a new version. **Correct** requires a reason. The barred-circle action invalidates a saved finding with a reason, or removes a pending entry. Each saved revision links to its predecessor. **Previous findings** shows the dated record through the selected examination, including superseded entries. A wrong tooth requires invalidating the original and entering a new finding on the correct tooth. Archived patients are read-only.

Examination dates are local calendar dates, inclusive of birth date and today. Same-day exams have distinct IDs and are ordered by descending ID. Exam identity, date, dentition and initial note are fixed once created. Findings belong to one exam. A new exam starts blank to avoid representing an earlier observation as a fresh assessment.

## FDI and anatomy conventions for clinical review

The chart is drawn from the clinician’s view, with the patient’s right on the viewer’s left. The first digit identifies the quadrant, the second counts distally from the midline.

| Patient quadrant | Permanent | Primary |
| --- | --- | --- |
| Upper right | 11–18 | 51–55 |
| Upper left | 21–28 | 61–65 |
| Lower left | 31–38 | 71–75 |
| Lower right | 41–48 | 81–85 |

Positions 1 and 2 are central and lateral incisors, 3 is the canine. Permanent 4 and 5 are premolars and 6 through 8 are molars. Primary 4 and 5 are molars. Mixed mode shows 32 permanent positions and an inner ring of 20 primary positions. Each position is independently chartable. The app makes no assumption about the presence of a primary tooth or its successor.

| Area | Available codes |
| --- | --- |
| Proximal | M mesial toward the midline, D distal away from it |
| Facial | B means buccal on posterior teeth and labial on anterior teeth under this seven-code convention |
| Inner | P palatal on upper teeth, L lingual on lower teeth |
| Biting | I incisal on incisors and canines, O occlusal on premolars and molars |

The diagram maps five conventional surface zones to a crown. The central zone denotes the incisal edge or occlusal area. The enlarged selector reflects the same upper/lower and patient-side orientation with the crown straightened. Mixed selections offer only common codes. The vector drawings communicate tooth class and location. They cannot establish individual cusp morphology, root count, pathology or measurements.

## Recording rules

All conditions default to **Observed**. The clinician may explicitly choose **Completed procedure** for a filling, crown, implant, root canal treatment, bridge, sealant or extraction. Completion records an entry on this exam, without generating a treatment or bill. In the chart, a check mark means at least one procedure was marked completed. A red exclamation mark means a clinician requested attention. The app derives neither from the condition code.

| Code | Meaning | Site |
| --- | --- | --- |
| H | Healthy tooth | Whole |
| Ca | Dental caries | Whole or surfaces |
| M | Missing tooth | Whole |
| Fr | Fractured tooth | Whole or surfaces |
| Im | Impacted tooth | Whole |
| Mo | Mobility | Whole |
| F | Existing filling or completed filling | Whole or surfaces |
| Cr | Crown | Whole |
| DI | Dental implant | Whole |
| RC | Root canal treatment | Whole |
| Br | Bridge | Whole |
| S | Sealant | Whole or surfaces |
| RR | Retained root | Whole |
| U | Unerupted tooth | Whole |
| Ex | Extracted tooth | Whole |
| + | Other clinical finding | Whole or surfaces, description required |

A trailing plus indicates additional entries. Select the tooth to read all codes and surfaces, especially when colour overlays overlap. The tooth code **M** for missing and the surface code **M** for mesial appear in separate contexts.

- Healthy describes an exclusively healthy position. A finding with the same condition on overlapping surfaces, or a second whole-tooth entry for it, requires reviewing the existing finding. Different descriptive “Other” entries may coexist.
- A missing or extracted natural tooth may have an implant or bridge at that site. An implant may coexist with a crown, bridge or mobility. Other descriptive findings can accompany these states. These basic consistency rules do not establish clinical compatibility of all other combinations.
- Each finding supports 4,000 characters of notes. Correction and invalidation reasons allow 500 characters. No automatic diagnosis, treatment recommendation, tooth eruption prediction or billing follows a change.

## Architecture

The Kotlin domain package `domain.chart` defines tooth anatomy, FDI layouts, record types, validation, selection, immutable draft steps and the repository contract. `ChartDraft` represents a staged addition with a negative temporary ID. Edits to a pending entry never create persistent intermediate versions. Replacing a saved finding creates a linked new event.

The authenticated `ClinicSession` creates `LocalDentalRepository` over the existing SQLCipher Room connection. SQL projections retrieve exam summaries without loading clinical note text for every patient. Detail queries are scoped by patient and exam, or patient and tooth. The repository validates and writes under a Room transaction. [Migration details](MIGRATIONS.md) cover the schema and concurrency checks.

Navigation Compose scopes a `DentalViewModel` to the open chart. Its StateFlow combines the patient, examination timeline, selected chart and optional comparison. The aggregate and detail queries must agree on the latest revision ID before display. Zoom, selection, dialogs, drafts and undo history use transient state. Canvas drawing, hit detection and accessibility nodes share tooth positions. Themes and form components come from the existing Material 3 design system.

## Independent validation before care

A licensed dentist should verify the orientation and numbering of every quadrant, seven-code surface vocabulary, primary and mixed positions, missing-tooth replacement conventions, condition combinations, procedure status and comparison workflow. Review the symbols with clinicians who have colour-vision differences. Validate clinical completeness for local recordkeeping, including whole-exam corrections, authorship, sign-off, change retention and audit requirements. The app uses the device clock and a single shared clinic identity. Revision history has no independent trusted timestamp, signature or tamper-proof audit service.

Use fictional records until these checks, independent validation of encrypted recovery, security assessment and physical-device usability testing are complete. See [Security](SECURITY.md) and [Testing](TESTING.md).

## Planning in Milestone 4

Select one tooth with no pending chart changes and choose **Plan treatment**. Surface constraints and procedure labels follow the chart model. A plan may begin on an earlier examination and be completed on that or a later compatible examination. Confirm the visit date before completing. A plan is separate from the observed condition and does not replace it. A missing tooth and incompatible proposed restoration will prevent completion until a clinician reviews the record.

The treatment timeline and clinical revision history are linked. Status changes append a new row. Completion writes a chart procedure and a reference to it atomically. Corrections remain visible in chart history. Review billing and plan history after a correction. See [Clinical management](MILESTONE4.md).
