package com.datazone.tooth.presentation.finance

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.repository.total
import com.datazone.tooth.data.repository.invoiceTotal
import com.datazone.tooth.data.repository.Statement
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.domain.patientNumber
import java.io.OutputStream
import java.time.LocalDate
import java.util.concurrent.Executors

private fun csvField(text: String): String {
    val safe = if (text.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$text" else text
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

fun writeCsv(statement: Statement, output: OutputStream) {
    val writer = output.bufferedWriter()
    writer.write("ID,Date,Type,Currency,Amount,Category,Method,Patient ID,Patient,Invoice ID,Treatment ID,Supplier,Description\r\n")
    for ((entry, patient) in statement.rows) {
        val fields = listOf(entry.id.toString(), entry.date, entry.kind.label, entry.currency.name,
            entry.currency.decimal(entry.amount), entry.category,
            if (entry.kind == EntryKind.CHARGE) "" else entry.method.label,
            entry.patientId?.let(::patientNumber).orEmpty(), patient.orEmpty(), entry.invoiceId?.toString().orEmpty(),
            entry.procedureId?.toString().orEmpty(), entry.supplier, entry.description)
        writer.write(fields.joinToString(",", transform = ::csvField) + "\r\n")
    }
    writer.flush()
}

private class Paper(private val clinic: Clinic, private val title: String) : AutoCloseable {
    private val document = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var pageNo = 0
    private var y = 0f
    private val ink = Color.rgb(13, 39, 62)
    private val teal = Color.rgb(0, 106, 99)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val canvas: Canvas get() = checkNotNull(page).canvas

    private fun nextPage() {
        page?.let(document::finishPage)
        page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, ++pageNo).create())
        pen.color = ink
        canvas.drawRect(0f, 0f, 595f, 72f, pen)
        pen.color = Color.WHITE
        pen.textSize = 17f
        pen.typeface = Typeface.DEFAULT_BOLD
        pen.color = Color.rgb(231, 190, 112)
        canvas.drawCircle(53f, 36f, 19f, pen)
        pen.color = ink
        pen.textAlign = Paint.Align.CENTER
        val initials = clinic.name.split(" ").filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }
        canvas.drawText(initials.uppercase(), 53f, 42f, pen)
        pen.textAlign = Paint.Align.LEFT
        pen.color = Color.WHITE
        canvas.drawText("Tooth Data Zone", 85f, 42f, pen)
        pen.textSize = 12f
        canvas.drawText(title, 554f - pen.measureText(title), 42f, pen)
        pen.color = teal
        pen.textSize = 10f
        canvas.drawText("Private    /    " + LocalDate.now() + "    /    Page $pageNo", 36f, 812f, pen)
        y = 102f
        line(clinic.name, true)
    }

    fun line(value: String, heading: Boolean = false) {
        for (part in value.lines()) {
            var left = part
            do {
                if (page == null || y > 780f) nextPage()
                pen.typeface = if (heading) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                pen.textSize = if (heading) 13f else 11f
                pen.color = if (heading) teal else ink
                val length = pen.breakText(left, true, 520f, null).coerceAtLeast(1).coerceAtMost(left.length)
                canvas.drawText(left.take(length), 36f, y, pen)
                left = left.drop(length)
                y += if (heading) 24f else 17f
            } while (left.isNotEmpty())
        }
    }

    fun finish(output: OutputStream) {
        page?.let(document::finishPage)
        page = null
        document.writeTo(output)
    }

    override fun close() {
        page?.let(document::finishPage)
        document.close()
    }
}

fun writeReport(statement: Statement, clinic: Clinic, output: OutputStream) {
    Paper(clinic, "Financial statement").use { page ->
        val report = statement.report
        val totals = report.totals
        val money = statement.currency
        page.line("${report.range.start} to ${report.range.end}    /    $money")
        page.line("Income   ${money.format(totals.income)}     Expenses   ${money.format(totals.expense)}")
        page.line("Net profit    ${money.format(totals.net)}", true)
        page.line("Cash flow by period", true)
        report.trend.forEach {
            page.line("${it.range.start} - ${it.range.end}     In  ${money.format(it.totals.income)}     Out  ${money.format(it.totals.expense)}")
        }
        if (report.revenue.isNotEmpty()) page.line("Revenue by service", true)
        report.revenue.forEach { (label, amount) -> page.line("$label    ${money.format(amount)}") }
        if (report.distribution.isNotEmpty()) page.line("Expenses by category", true)
        report.distribution.forEach { (label, amount) -> page.line("$label    ${money.format(amount)}") }
        page.line("Outstanding balances as of export", true)
        if (statement.balances.isEmpty()) page.line("No outstanding balances")
        statement.balances.forEach { page.line("${patientNumber(it.patientId)}    ${it.name}    ${money.format(it.due)}") }
        page.line("Transactions and invoices", true)
        page.line("Income includes payments only. Invoices show charges.")
        for ((entry, patient) in statement.rows) {
            page.line("#${entry.id}   ${entry.date}    ${entry.kind.label}    ${money.format(entry.amount)}    ${entry.category}")
            page.line(listOfNotNull(patient, entry.invoiceId?.let { "Invoice #$it" }, entry.supplier.ifBlank { null },
                entry.method.label.takeIf { entry.kind != EntryKind.CHARGE }, entry.description.ifBlank { null }).joinToString("    "))
        }
        page.finish(output)
    }
}

fun writePrescription(record: Pair<Prescription, List<Medicine>>, output: OutputStream) {
    val (rx, items) = record
    require(items.isNotEmpty() && items.all { it.rxId == rx.id })
    val age = java.time.Period.between(LocalDate.parse(rx.birthDate), LocalDate.parse(rx.date)).years
    Paper(Clinic(rx.clinicName, rx.dentist, rx.phone, rx.address), "Prescription").use { page ->
        page.line(rx.dentist + "    /    " + rx.credentials)
        page.line(rx.phone + "    /    " + rx.address)
        page.line(rx.reference, true)
        page.line(rx.date + "    /    " + patientNumber(rx.patientId))
        page.line(rx.patientName + "    /    Age " + age, true)
        items.forEachIndexed { i, item ->
            page.line("${i+1}.  ${item.medication}", true)
            page.line("Dosage    ${item.dosage}")
            page.line("Frequency    ${item.frequency}     /     Duration    ${item.duration}")
        }
        if (rx.instructions.isNotBlank()) {
            page.line("Additional instructions", true)
            page.line(rx.instructions)
        }
        page.line("")
        page.line("Dentist signature    __________________________________")
        page.finish(output)
    }
}

fun writeInvoice(row: LedgerRow, clinic: Clinic, output: OutputStream,
    lines: List<InvoiceLine> = emptyList(), payments: List<Entry> = emptyList()) {
    val entry = row.entry
    require(entry.kind == EntryKind.CHARGE && !entry.archived)
    val currency = entry.currency
    Paper(clinic, "Treatment invoice").use { page ->
        page.line("${clinic.dentist}    /    ${clinic.phone}")
        page.line(clinic.address)
        page.line("Invoice #${entry.id}    /    Version ${entry.revision}    /    ${entry.date}", true)
        page.line("Bill to    ${row.patient}    ${patientNumber(requireNotNull(entry.patientId))}")
        page.line(entry.category, true)
        entry.procedureId?.let { page.line("Chart procedure #$it") }
        if (entry.description.isNotBlank()) page.line(entry.description)
        val items = lines.ifEmpty { listOf(InvoiceLine(invoiceId = entry.id, procedure = entry.category,
            quantity = 1, price = entry.amount, discount = 0, tax = 0)) }
        require(items.all { it.invoiceId == entry.id } && invoiceTotal(items) == entry.amount)
        items.forEach { line ->
            page.line(line.procedure, true)
            page.line("${line.quantity} x ${currency.format(line.price)}    Discount ${currency.format(line.discount)}    Tax ${currency.format(line.tax)}")
            page.line("Line total    ${currency.format(line.total())}")
        }
        payments.forEach {
            require(it.invoiceId == entry.id && it.currency == currency && it.patientId == entry.patientId)
            page.line("${it.date}    ${it.method.label}    ${currency.format(it.amount)}")
        }
        page.line("Invoice amount    $currency    ${currency.format(entry.amount)}")
        page.line("Payments through ${LocalDate.now()}    ${currency.format(row.paid)}")
        page.line("${row.status}    /    Balance due    ${currency.format(row.remaining)}", true)
        page.finish(output)
    }
}

fun writeReceipt(row: LedgerRow, clinic: Clinic, output: OutputStream) {
    val entry = row.entry
    require(entry.kind == EntryKind.INCOME && !entry.archived)
    Paper(clinic, "Payment receipt").use { page ->
        page.line("${clinic.dentist}    /    ${clinic.phone}")
        page.line(clinic.address)
        page.line("Receipt #${entry.id}    /    Version ${entry.revision}    /    ${entry.date}", true)
        entry.patientId?.let { page.line("Received from    ${row.patient}    ${patientNumber(it)}") }
        entry.invoiceId?.let { page.line("Invoice #$it") }
        page.line(entry.category + "    /    " + entry.method.label)
        page.line("Paid    ${entry.currency}    ${entry.currency.format(entry.amount)}", true)
        page.line(entry.description)
        page.line("")
        page.line("Received by    __________________________")
        page.finish(output)
    }
}

// The system print spooler can request a second write after the Activity locks.
// Hand off only the requested PDF. Keep the live clinic session out of the adapter.
class LocalPrint(private val title: String, private val bytes: ByteArray) : PrintDocumentAdapter() {
    private val worker = Executors.newSingleThreadExecutor()

    fun launch(context: Context) {
        try {
            checkNotNull(context.getSystemService(PrintManager::class.java).print(title, this,
                PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build()))
        } catch (failure: Exception) {
            // Android may never call onFinish if no print service accepts the job.
            onFinish()
            throw failure
        }
    }

    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, signal: CancellationSignal,
        callback: LayoutResultCallback, extras: Bundle?) {
        if (signal.isCanceled) callback.onLayoutCancelled()
        else callback.onLayoutFinished(PrintDocumentInfo.Builder("$title.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), old != new)
    }

    override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor, signal: CancellationSignal,
        callback: WriteResultCallback) {
        worker.execute {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(destination).use {
                    if (!signal.isCanceled) it.write(bytes)
                }
                if (signal.isCanceled) callback.onWriteCancelled()
                else callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (_: Exception) {
                callback.onWriteFailed("Unable to write document")
            }
        }
    }

    @Synchronized override fun onFinish() {
        if (worker.isShutdown) return
        worker.execute { bytes.fill(0) }
        worker.shutdown()
    }
}

fun writeEstimate(estimate: com.datazone.tooth.data.repository.Estimate, output: OutputStream) {
    Paper(estimate.clinic, "Treatment estimate").use { page ->
        page.line("Plan #${estimate.group}    /    Effective ${estimate.effective}    /    ${estimate.currency}", true)
        page.line("${patientNumber(estimate.patient)}    /    ${estimate.name}")
        page.line(estimate.clinic.dentist + "    /    " + estimate.clinic.phone)
        estimate.lines.forEachIndexed { index, item ->
            page.line("${index + 1}.  FDI ${item.fdi}    /    ${estimate.currency.format(item.amount)}", true)
            page.line(item.procedure)
        }
        page.line("Estimated total    " + estimate.currency.format(estimate.total), true)
        page.line("For discussion with your dentist. Billing is separate.")
        page.finish(output)
    }
}
