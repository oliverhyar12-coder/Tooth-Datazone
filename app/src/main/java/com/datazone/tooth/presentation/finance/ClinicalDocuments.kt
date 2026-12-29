package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.repository.LedgerFilter
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate

import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.datazone.tooth.core.security.TransferProvider
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.presentation.patients.CareDialog
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Composable
internal fun Prescriptions(patient: Patient) = key(patient.id) {
    val repo = LocalFinance.current.repo.clinical
    val docs = LocalDocuments.current
    var creating by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Prescription?>(null) }
    ExpandableCard("Prescriptions", "Medication history and protected PDFs") {
        if (!patient.archived) OutlinedButton({ creating = true }) { Text("New prescription") }
        var limit by remember { mutableIntStateOf(5) }
        Live(patient.id, limit, read = { repo.history(patient.id, limit + 1) }) { history ->
            if (history.isEmpty()) Text("No prescriptions recorded.")
            history.take(limit).forEach { rx ->
                TextButton({ preview = rx }) { Text("${rx.date} · Prescription #${rx.id} · Preview") }
            }
            if (history.size > limit) TextButton({ limit += 5 }) { Text("Earlier prescriptions") }
        }
    }
    if (creating) {
        val original = remember { patient }
        var credentials by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        val meds = remember { mutableStateListOf(Medicine()) }
        CareDialog("Prescription · ${patientNumber(patient.id)}", "Issue prescription", { creating = false }, {
            repo.issue(original, credentials, notes, meds.toList())
        }) {
            Text(original.info.name)
            Live(original.id, read = { repo.review(original.id) }) { review ->
                val confirmed = review?.patientVersion == original.modifiedAt && review.noAllergies
                val status = original.info.allergies.ifBlank { if (confirmed) "None reported · confirmed" else "Unknown" }
                Text("Allergies · $status", color = colors.error)
                if (review != null) Text("Clinical priority · ${review.severity}")
            }
            if (original.info.alerts.isNotBlank()) Text(original.info.alerts, color = colors.error)
            GlassTextField("Qualifications and registration", credentials, { credentials = it })
            meds.forEachIndexed { index, med ->
                HorizontalDivider()
                GlassTextField("Medication ${index + 1}", med.medication, { meds[index] = med.copy(medication = it) })
                GlassTextField("Dosage", med.dosage, { meds[index] = med.copy(dosage = it) })
                Paired({ GlassTextField("Frequency", med.frequency, { meds[index] = med.copy(frequency = it) }) },
                    { GlassTextField("Duration", med.duration, { meds[index] = med.copy(duration = it) }) })
                if (meds.size > 1) TextButton({ meds.removeAt(index) }) { Text("Remove item") }
            }
            if (meds.size < 20) TextButton({ meds.add(Medicine()) }) { Text("Add medication") }
            GlassTextField("Additional instructions", notes, { notes = it }, lines = 3)
            Text("Verify the patient, medicines and all directions before issuing this permanent record.")
        }
    }
    preview?.let { rx ->
        GlassDialog("Prescription #${rx.id}", { preview = null }) {
            FlowRow {
                listOf(Operation.RX_PRINT, Operation.RX_SAVE, Operation.RX_SHARE).forEach { task ->
                    TextButton({ docs.launch(Transfer(task, id = rx.id, patient = patient.id)) }) { Text(task.title) }
                }
            }
            PrescriptionPreview(rx)
        }
    }
}

@Composable
private fun PrescriptionPreview(rx: Prescription) {
    val repo = LocalFinance.current.repo.clinical
    val context = LocalContext.current
    var index by remember(rx.id) { mutableIntStateOf(0) }
    Live(rx.id, index, read = { flow {
        val record = repo.prescription(rx.patientId, rx.id)
        val bytes = ByteArrayOutputStream().also { writePrescription(record, it) }.toByteArray()
        val uri = TransferProvider.grant(context, bytes)
        try {
            val fd = requireNotNull(context.contentResolver.openFileDescriptor(uri, "r"))
            android.graphics.pdf.PdfRenderer(fd).use { pdf ->
                val bitmap = androidx.core.graphics.createBitmap(1190, 1684)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                pdf.openPage(index).use { page ->
                    page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
                emit(bitmap to pdf.pageCount)
            }
        } finally {
            TransferProvider.discard(uri)
        }
    }.flowOn(Dispatchers.IO) }) { (page, count) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ index-- }, enabled = index > 0) { Text("Previous") }
            Text("${index + 1} / $count")
            TextButton({ index++ }, enabled = index + 1 < count) { Text("Next") }
        }
        Image(page.asImageBitmap(), "Prescription preview", Modifier.fillMaxWidth().aspectRatio(595f / 842f))
    }
}

private data class LineInput(val title: String = "", val qty: String = "1", val price: String = "",
    val discount: String = "", val tax: String = "") {
    fun parse(currency: Tender) = InvoiceLine(procedure = title.trim(), quantity = qty.toIntOrNull() ?: 0,
        price = currency.parse(price), discount = discount.takeIf(String::isNotBlank)?.let(currency::parse) ?: 0,
        tax = tax.takeIf(String::isNotBlank)?.let(currency::parse) ?: 0)
}

@Composable
internal fun ItemisedInvoice(patient: Patient, currency: Tender) = key(patient.id, currency) {
    val vm = LocalFinance.current
    var show by remember { mutableStateOf(false) }
    TextButton({ show = true }) { Text("Itemised invoice") }
    if (show) {
        val lines = remember { mutableStateListOf(LineInput()) }
        var category by remember { mutableStateOf(services.first()) }
        var date by remember { mutableStateOf(LocalDate.now().toString()) }
        var payment by remember { mutableStateOf("") }
        var method by remember { mutableStateOf(Method.CASH) }
        CareDialog("Invoice · $currency", "Create invoice", { show = false }, {
            vm.repo.itemize(patient.id, currency, category, date, lines.map { it.parse(currency) }, method,
                payment.takeIf(String::isNotBlank)?.let(currency::parse) ?: 0L)
        }) {
            Text(patient.info.name + " · " + patientNumber(patient.id))
            DateField("Invoice date", date) { date = it }
            Options(category, services, { "Revenue · $it" }, { category = it })
            lines.forEachIndexed { i, row ->
                HorizontalDivider()
                GlassTextField("Procedure ${i+1}", row.title, { lines[i] = row.copy(title = it) })
                Paired({ GlassTextField("Quantity", row.qty, { lines[i] = row.copy(qty = it) }) },
                    { GlassTextField("Unit price", row.price, { lines[i] = row.copy(price = it) }) })
                Paired({ GlassTextField("Discount ($currency)", row.discount, { lines[i] = row.copy(discount = it) }) },
                    { GlassTextField("Tax ($currency)", row.tax, { lines[i] = row.copy(tax = it) }) })
                if (lines.size > 1) TextButton({ lines.removeAt(i) }) { Text("Remove line") }
            }
            if (lines.size < 50) TextButton({ lines.add(LineInput()) }) { Text("Add procedure") }
            val total = runCatching { invoiceTotal(lines.map { it.parse(currency) }) }.getOrNull()
            Text("Total · " + (total?.let(currency::format) ?: "Check line items"), style = type.titleMedium)
            GlassTextField("Initial payment (optional)", payment, { payment = it })
            Options(method, Method.entries, { it.label }, { method = it })
        }
    }
}
