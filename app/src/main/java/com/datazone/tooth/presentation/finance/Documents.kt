package com.datazone.tooth.presentation.finance

import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

enum class Operation(val title: String, val mime: String, val file: String? = null) {
    CSV("Export CSV", "text/csv", "clinic.csv"),
    PDF("Export PDF", "application/pdf", "statement.pdf"),
    BACKUP("Create encrypted backup", "application/octet-stream", "clinic.tdz"),
    RESTORE("Restore backup", "*/*"),
    IMAGE("Attach receipt", "image/*"),
    SNAPSHOT("Save encrypted backup", "application/octet-stream", "snapshot.tdz"),
    INVOICE("Save treatment invoice", "application/pdf", "invoice.pdf"),
    ADD_FILE("Attach clinical file", "*/*"),
    SAVE_PDF("Save attachment", "application/pdf", "document.pdf"),
    SAVE_PNG("Save attachment", "image/png", "image.png"),
    SAVE_IMAGE("Save attachment", "image/jpeg", "image.jpg"),
    RECEIPT("Save receipt", "application/pdf", "receipt.pdf"),
}

data class Transfer(
    val task: Operation, val currency: Tender? = null, val range: DateRange? = null,
    val id: Long = 0, val revision: Int = 0, val patient: Long = 0,
)

class Documents {
    var launch: (Transfer) -> Unit = {}
    var pending by mutableStateOf<Pair<Transfer, Uri>?>(null)
    var failed by mutableStateOf(false)
}
val LocalDocuments = staticCompositionLocalOf { Documents() }

// File selection can stop the Activity. Only URI and record references survive the lock.
// Completing the request always requires a fresh unlocked workspace.
@Composable
fun DocumentHost(content: @Composable () -> Unit) {
    val bridge = remember { Documents() }
    var request by remember { mutableStateOf<Transfer?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val job = request
        request = null
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && job != null) {
            if (uri?.scheme == ContentResolver.SCHEME_CONTENT) bridge.pending = job to uri
            else bridge.failed = true
        }
    }
    SideEffect {
        bridge.launch = { job ->
            val file = job.task.file
            val intent = Intent(if (file == null) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT).apply {
                type = job.task.mime
                if (job.task == Operation.ADD_FILE) putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png", "application/pdf"))
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                if (file != null) putExtra(Intent.EXTRA_TITLE, file)
            }
            request = job
            try {
                launcher.launch(intent)
            } catch (_: Exception) {
                request = null
                bridge.failed = true
            }
        }
    }
    CompositionLocalProvider(LocalDocuments provides bridge, content = content)
}

private fun readBounded(input: java.io.InputStream): ByteArray {
    val limit = com.datazone.tooth.data.repository.CareRepository.MAX_FILE_BYTES
    val result = ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        require(result.size() + count <= limit)
        result.write(buffer, 0, count)
    }
    return result.toByteArray()
}

private fun clinicalMime(bytes: ByteArray): String {
    if (bytes.take(5).toByteArray().decodeToString() == "%PDF-") return "application/pdf"
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    check(options.outWidth in 1..32768 && options.outHeight in 1..32768)
    return checkNotNull(options.outMimeType).also { check(it in setOf("image/jpeg", "image/png")) }
}

private fun receiptImage(resolver: ContentResolver, uri: Uri): ByteArray {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, options) }
    check(options.outWidth > 0 && options.outHeight > 0)
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1500) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    options.inJustDecodeBounds = false
    val bitmap = resolver.openInputStream(uri)!!.use { checkNotNull(BitmapFactory.decodeStream(it, null, options)) }
    return try {
        val bytes = ByteArrayOutputStream()
        for (quality in listOf(86, 72, 55)) {
            bytes.reset()
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, bytes))
            if (bytes.size() <= 700000) break
        }
        bytes.toByteArray()
    } finally {
        bitmap.recycle()
    }
}

@Composable
fun DocumentConfirmation(clinic: Clinic) {
    val documents = LocalDocuments.current
    val vm = LocalFinance.current
    val context = LocalContext.current
    if (documents.failed) {
        GlassDialog("File unavailable", { documents.failed = false }) { Text("Choose a local document provider.") }
    }
    val (job, uri) = documents.pending ?: return
    val backup = job.task == Operation.BACKUP || job.task == Operation.RESTORE
    var label by remember(job) { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    GlassDialog(job.task.title, { documents.pending = null }, if (job.task == Operation.RESTORE) "Restore" else "Confirm",
        busy, error, confirm = {
            if (backup && (pass.length !in 12..256 || (job.task == Operation.BACKUP && pass != confirm))) {
                error = "Use a matching passphrase of 12 to 256 characters."
            } else if (job.task == Operation.ADD_FILE && label.trim().length !in 1..100) {
                error = "Enter a file label of 1–100 characters."
            } else if (!busy) {
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val files = context.contentResolver
                            val repo = vm.repo
                            when (job.task) {
                                Operation.ADD_FILE -> {
                                    val bytes = files.openInputStream(uri)!!.use { readBounded(it) }
                                    repo.care.attach(job.patient, label, clinicalMime(bytes), bytes)
                                }
                                Operation.RESTORE -> files.openInputStream(uri)!!.use { repo.backup.restore(pass, it) }
                                Operation.IMAGE -> repo.attach(job.id, job.revision, receiptImage(files, uri))
                                else -> files.openOutputStream(uri, "wt")!!.use { out ->
                                    when (job.task) {
                                        Operation.BACKUP -> repo.backup.export(pass, out)
                                        Operation.SNAPSHOT -> com.datazone.tooth.data.repository.BackupSchedule(context).copy(job.id, out)
                                        Operation.INVOICE -> {
                                            val row = checkNotNull(repo.row(job.id))
                                            check(row.entry.revision == job.revision)
                                            writeInvoice(row, clinic, out)
                                        }
                                        Operation.SAVE_IMAGE, Operation.SAVE_PNG, Operation.SAVE_PDF -> out.write(repo.care.read(job.patient, job.id))
                                        Operation.RECEIPT -> {
                                            val row = checkNotNull(repo.row(job.id))
                                            check(row.entry.revision == job.revision)
                                            writeReceipt(row, clinic, out)
                                        }
                                        else -> {
                                            val data = repo.statement(job.currency!!, job.range!!)
                                            if (job.task == Operation.PDF) writeReport(data, clinic, out)
                                            else writeCsv(data, out)
                                        }
                                    }
                                }
                            }
                        }
                        documents.pending = null
                        vm.show(null)
                        vm.notice = when (job.task) {
                            Operation.ADD_FILE -> "Clinical file attached"
                            Operation.IMAGE -> "Receipt attached"
                            Operation.RESTORE -> "Clinic restored"
                            else -> "File saved"
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        error = if (job.task == Operation.RESTORE) "Restore failed. Check the passphrase, file and empty clinic requirement."
                            else "Operation failed. Check the file, storage and entry, then retry."
                    } finally {
                        busy = false
                    }
                }
            }
        }) {
        when (job.task) {
            Operation.BACKUP -> Text("Keep the passphrase separately. You’ll need it to recover this clinic, including images and audit history.")
            Operation.RESTORE -> Text("Restore into a new, empty clinic. This replaces clinic details and preferences and keeps this installation’s unlock credentials.")
            Operation.IMAGE -> Text("Save the selected receipt with expense #${job.id} in encrypted storage?")
            Operation.ADD_FILE -> {
                Live(job.patient, read = { vm.patients.find(job.patient) }) { person ->
                    if (person == null || person.archived) Text("Patient unavailable.")
                    else Text("Attach to ${person.info.name} · ${patientNumber(person.id)}?")
                }
                GlassTextField("File label", label, { label = it })
            }
            Operation.SAVE_IMAGE, Operation.SAVE_PNG, Operation.SAVE_PDF -> Text("Save an unencrypted copy for ${patientNumber(job.patient)} outside the clinic, including any original metadata?")
            Operation.SNAPSHOT -> Text("Save the encrypted snapshot from ${job.id.displayTimestamp()}? Keep its original passphrase separately.")
            Operation.INVOICE -> Text("Save invoice #${job.id} with patient and payment information outside the encrypted clinic?")
            Operation.RECEIPT -> Text("Save payment #${job.id} as a PDF outside the encrypted clinic?")
            else -> Text("Save ${job.currency} records from ${job.range!!.start} to ${job.range.end}, including patient details, outside the encrypted clinic?")
        }
        if (backup) {
            GlassTextField("Backup passphrase", pass, { pass = it }, keyboard = KeyboardType.Password)
            if (job.task == Operation.BACKUP) GlassTextField("Repeat passphrase", confirm, { confirm = it }, keyboard = KeyboardType.Password)
        }
        if (busy) LoadingSkeleton()
    }
}

@Composable
fun PrintPayment(row: LedgerRow, clinic: Clinic) {
    val context = LocalContext.current
    val vm = LocalFinance.current
    TextButton({
        vm.save("Receipt sent to system print dialog") {
            val pdf = withContext(Dispatchers.IO) {
                check(vm.repo.row(row.entry.id)?.entry == row.entry)
                ByteArrayOutputStream().also { writeReceipt(row, clinic, it) }.toByteArray()
            }
            LocalPrint("Tooth Data Zone receipt", pdf).launch(context)
        }
    }, enabled = !vm.saving) {
        Glyph(R.drawable.ic_printer)
        Spacer(Modifier.width(6.dp))
        Text("Print receipt")
    }
}
