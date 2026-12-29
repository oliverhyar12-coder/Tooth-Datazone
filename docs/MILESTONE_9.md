# Milestone 9 implementation plan

Base milestone-8 at c321c34f0c7d8f5b5d18558513a58429219c2b44. GitHub Actions succeeded. The working tree was clean. Main contains Milestone 3. Room 8 stores each tooth course as an append-only chain with separate details and sessions. The odontogram already selects multiple sites. The ledger follows procedure corrections when checking existing charges. An encrypted queue stores local appointment times.

1. Add indexed memberships referencing the original treatment step and append-only patient recalls. Export Room 9 and extend authenticated backup selection and validation.
2. Create courses in one transaction from a multi-selection. Reuse course details, clinical transitions and the invoice editor. Print a read-only estimate using checked minor units.
3. Project due work from the latest revisions and open each record directly. Feed recall times into the existing private alarm queue.
4. Exercise the two-site billing scenario, isolation, data migration, recovery, reminder behavior and responsive layouts. Package a debug build and document measured results.

## Plan a visit

1. Open the active patient's examination. Save pending observations first. Tap **Multi-select**, select at least two FDI teeth and open **Plan treatment** below the findings. A filling is initially selected on each tooth. Review the procedure and surfaces on every line. Add further procedures to a site as needed. The optional start date applies to the initial lines.
2. Pick USD or LBP and enter estimates. Changing the draft currency clears entered estimates. Save once. The database creates the entire group in one transaction. No completed procedure or charge is created at this step.
3. Return to the patient overview and expand the plan identified by its first course number. Each procedure has separate details, priority, dates, sessions and costs. **Treatment details** still lists every course individually, including all older single-tooth plans. Progress counts completed courses out of all non-cancelled courses.
4. **Print estimate** prints the current non-cancelled items, effective today. Each must have an estimated cost in the same currency. The operator can use Android's Save as PDF print destination. Use a trusted print service and private storage. Estimates include completed work and do not represent the balance due. The app regenerates estimates from current values.
5. Select one tooth on the chart for each status change. Confirm the visit date before completion. Each completed item has its own **Invoice FDI** action in the expanded plan. Check the active billing currency and enter the actual charge and any partial payment. The linked invoice editor uses the current chart revision. A corrected procedure keeps its billing identity. Existing partial-payment and exchange-rate rules still apply.

## Worklist and recalls

The dashboard uses the device's local date. A booked visit opens its appointment editor. The task columns separate due work from earlier dates. Tap a row to inspect a specific course, record a new medical review, update a recall or open the patient's profile. Treatment tasks use start dates for planned and scheduled procedures. Scheduling without a date uses the local day of that transition. Starting, pausing, cancelling or completing a course removes its start task. Medical tasks use the latest recorded review deadline. Continue to check unknown or changed history at the visit.

Use **Recalls and follow-up** on a patient to record a checkup, post-op review or unfinished care. Each update retains the earlier date and note. A stale editor cannot overwrite a later decision. Closed recalls remain in history. Create another recall for the next visit.

In Settings enable reminders for visits and recalls. Open recalls share a generic on-device alert around 9 AM local time on the due day. The existing scheduler uses a 9:30 AM reminder slot with a 30-minute lead. Android can delay delivery. Recalls entered after the slot remain visible in the worklist. Multiple items at the same time share one alert. Dismissing an alert leaves clinical status unchanged. Notifications are optional. On-device reminders do not contact patients.

## Recovery

Use the [backup procedure](SECURITY.md) and a Milestone 9 reader for TDZ9. Verify the file, preview it and restore into a separate empty test clinic. Check the selected teeth, each course status, payment balances and superseded recall dates. Enable notifications on the receiving device as needed. The device alarm queue is rebuilt from the restored records.
