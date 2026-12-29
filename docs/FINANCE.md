# Clinic operations

## Record a treatment and collect payment

1. Choose **Patients**, open an active record and check the name and patient ID. Under **Billing**, choose USD or LBP. The preference applies across the clinic.
2. Choose **New invoice**. Select a completed procedure from this patient's odontogram if applicable, or enter a manual service. Supply a treatment cost, transaction date and description. A clinical observation alone cannot generate a charge.
3. Leave **Paid now** blank for an unpaid invoice, enter the amount received for a partial payment, or choose **Mark paid in full**. Select the method and save. The charge and any initial payment commit together.
4. Use **Record payment** for subsequent payments. Select an open invoice and enter the amount, or choose **Pay full balance**. The application rejects amounts exceeding the unpaid balance, a mismatched patient or currency, and payments predating the invoice.
5. Open an active charge and select **Save invoice PDF**. Confirm the clinic, patient, service, paid amount and balance before sharing. Saved documents now require an AES-compatible ZIP reader and the export passphrase. Protect extracted invoices and receipts. Validate local numbering and tax requirements separately.
6. Expand **Payment history** and open the payment. Choose **Print receipt** for Android printing or **Save receipt** for a PDF. The receipt includes the invoice reference where applicable, payment ID, version, method and amount.

**Finance → Income** also accepts standalone income, such as an unlinked consultation. Turn on **Apply to a patient invoice** for a patient payment. Enter each receipt once. **Balances** lists receivables per patient in the chosen currency. A manual invoice is a charge for one service. The clinical chart remains the source for the completed treatment count, including unbilled completed procedures. Clinical corrections and financial adjustments require separate review.

### Itemised invoices and quoted payments

Use **Itemised invoice** for up to 50 lines. Each subtotal is quantity multiplied by unit price, less a fixed discount, plus a fixed tax amount. The dentist determines both adjustments. Check every line and the total before saving. Service collections use the category of the invoice. Planned costs, completed procedures and unpaid invoices contribute no cash receipts.

For another currency, choose **Record payment**, select the open invoice, then enable **Received in**. Enter the original amount and the agreed LBP per USD rate. Check the credit against the balance. A USD 10.00 payment at 90,000 on an LBP invoice credits LBP 900,000 exactly once. Review the original quote in payment history. Archive and replace an incorrect conversion. The app does not revalue earlier payments.

### Corrections and duplicate payments

Review the selected patient and invoice before saving. Changing patients with a filled draft requires confirmation. A corrected completed procedure retains its original billing identity. Check its existing invoice before creating a charge. The ledger checks for matching active payments during creation, editing and restoration. For two genuinely distinct receipts that otherwise match, record their separate receipt references. The dashboard sums unpaid charges by currency. Paging through the outstanding list does not change the total.

## Expenses and recurring charges

Choose **Finance → Expense**. Select a category and method, enter the amount and date, and optionally add a supplier and description. **New expense category** adds a reusable category. Open a saved expense to attach a local image. Unlock the clinic after the system picker if prompted, then confirm the transfer. Images are sampled, re-encoded to JPEG and stored in SQLCipher. Opening audit history allows access to earlier attachments. Keep originals separately where retention rules require them.

Weekly, monthly and annual expenses use the first posted date as their anchor. For example, a January 31 monthly expense falls on the last day of February and March 31. The **Recurring** tab shows the next date. Confirm a due occurrence with **Post expense**. A unique series and occurrence pair prevents double posting. The original entry supplies the amount and supplier for subsequent postings. A new occurrence has its own receipt. Archiving a posting does not generate it again. Use **Stop repeating** to end the schedule and keep all postings. Archiving the original removes its amount from totals and stops future postings.

## Audit and reporting

- The searchable register supports date, type, category and archive filters. Search covers descriptions, suppliers, patients, categories, methods and reference numbers. Tap an entry to edit, archive, restore or inspect **Audit history**.
- Every ledger mutation stores a timestamped snapshot. Corrections recompute current balances and reports using the transaction date. This is a cash ledger with reversible archiving. It has no closed-period accounting, tax engine, refunds, signed audit trail or multi-user attribution.
- A charge increases the amount owed. Only received payments and standalone income count as income. A payment belongs to a single invoice and is itself the income row. Net profit equals active income less active expenses. Current balances use all dates. Reports use both inclusive calendar boundaries in local clinic time. Weeks start on Monday. Choose a date in the desired day, week, month or year, or enter a custom range. Tap a chart interval to view exact amounts.
- USD stores integer cents and LBP stores whole pounds. The ledger uses positive amounts with up to 15 minor-unit digits and exact integer sums. Decimal entry uses a dot. Each currency has separate reports, balances and exports. An explicit cross-currency invoice payment preserves the amount received and the historical LBP per USD quote. The ledger uses just the invoice currency credit rounded half up once. No other entry changes currency. A display preference change never rewrites amounts.
- The dashboard shows today’s cash receipts, current month, previous month comparison and recent ledger activity. The range selector controls the cash flow chart. In **Finance → Reports**, it also controls expense distribution and exports. The PDF includes a separate current receivables section. The CSV includes invoice rows labelled separately from income. Text is quoted and spreadsheet formula prefixes are escaped.
- Saved PDF and CSV files use passphrase-protected AES ZIP archives. Unlock again to confirm, then use a trusted AES-compatible reader. Protect extracted files and use private local destinations. Android print services receive the chosen receipt. Use a trusted service. See [security and recovery](SECURITY.md).

## Calendar

**Schedule** shows a day, week or month, the selected day’s bookings and upcoming appointments. Enable optional private reminders in Settings. Android may delay delivery. See the [clinical guide](MILESTONE4.md). Select a day using the date button or arrows. Create a visit from the dashboard, schedule or patient profile. Times use the device’s local calendar and a 24-hour clock. The single-dentist schedule rejects overlaps and durations outside 5–720 minutes or crossing midnight. Open a booking to edit, mark attended or missed, or cancel. Today’s count excludes cancellations. Upcoming appointments include future bookings today. Calendar status does not automatically create clinical findings or payments.

## Architecture

The JVM domain package `domain.finance` contains exact amounts, recurrence rules, date ranges, chart intervals and totals. Room uses the existing authenticated clinic database. `FinanceRepository` validates changes inside write transactions and exposes query flows. `FinanceViewModel` is scoped to the unlocked clinic and coordinates modal state, reporting, saves and errors. `Live` scopes a lifecycle-aware collector to its query parameters. Profile and finance views use the same repository. The activity holds the system file picker outside the locked workspace. Only the URI and operation references survive a background lock.

Compose uses an original translucent palette with adaptive navigation, shared glass surfaces and dialog windows. Android 12 and later supply cross-window blur where enabled and supported. Text and controls use a tinted surface when the system disables blur. The interface honours system animation duration, uses optional haptics and includes text equivalents for chart values. Android 8 uses the translucent fallback.
