package com.datazone.tooth

import android.graphics.pdf.PdfRenderer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.core.security.TransferProvider
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.finance.writeInvoice
import com.datazone.tooth.presentation.finance.writePrescription
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun verify(output: ByteArrayOutputStream) {
        val bytes = output.toByteArray()
        assertEquals("%PDF", String(bytes, 0, 4, Charsets.US_ASCII))
        val uri = TransferProvider.grant(context, bytes)
        try {
            val fd = requireNotNull(context.contentResolver.openFileDescriptor(uri, "r"))
            PdfRenderer(fd).use { renderer ->
                assertTrue(renderer.pageCount >= 1)
                renderer.openPage(0).use {
                    assertEquals(595, it.width)
                    assertEquals(842, it.height)
                }
            }
        } finally {
            TransferProvider.discard(uri)
        }
        assertTrue(bytes.all { it == 0.toByte() })
    }

    @Test fun estimateUsesPrintableA4() {
        val quote = com.datazone.tooth.data.repository.Estimate(Clinic("Example"), 1, "Fictional", 1,
            java.time.LocalDate.now(), Tender.USD, listOf(16, 26).map {
                com.datazone.tooth.data.repository.QuoteLine(it, "Filling", 12000)
            })
        val output = ByteArrayOutputStream()
        com.datazone.tooth.presentation.finance.writeEstimate(quote, output)
        verify(output)
    }

    @Test fun prescriptionAndItemisedInvoiceRenderOnAndroid() {
        val rx = Prescription(1, 3, "RX-TEST", "2026-01-01", "Synthetic Example", "1990-01-01",
            "Example", "Test Dentist", "000", "Example Road", "Test", "Synthetic")
        val med = Medicine(1, 1, "Fictional", "Example", "Example", "Example")
        val out = ByteArrayOutputStream()
        writePrescription(rx to List(15) { med }, out)
        verify(out)
        out.reset()
        val entry = Entry(1, EntryKind.CHARGE, Tender.USD, 2600, rx.date, services.first(), patientId = 3)
        val line = InvoiceLine(1, 1, "Example", 2, 700, 150, 50)
        val payment = entry.copy(id = 2, kind = EntryKind.INCOME, invoiceId = 1, amount = 100)
        writeInvoice(LedgerRow(entry, rx.patientName, 100), Clinic("Test"), out, listOf(line, line), listOf(payment))
        verify(out)
    }

    @Test fun transientCaptureCanBeReadAndDiscarded() {
        val uri = TransferProvider.grant(context)
        try {
            val bytes = ByteArray(2048) { (it % 128).toByte() }
            context.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
            assertArrayEquals(bytes, TransferProvider.capture(uri))
        } finally {
            TransferProvider.discard(uri)
        }
        assertTrue(runCatching { TransferProvider.capture(uri) }.isFailure)
    }
}
