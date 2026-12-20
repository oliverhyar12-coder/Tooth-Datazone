package com.datazone.tooth.presentation.finance

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.R
import com.datazone.tooth.core.util.*
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.repository.LedgerFilter
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.presentation.components.*
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.flow
import android.app.Activity
import android.content.ContentResolver
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.*

enum class Operation(val title: String, val mime: String, val file: String? = null) {
    CSV("Export CSV", "text/csv", "clinic.csv"),
    PDF("Export PDF", "application/pdf", "statement.pdf"),
    BACKUP("Create encrypted backup", "application/octet-stream", "clinic.tdz"),
    RESTORE("Restore backup", "*/*"),
    IMAGE("Attach receipt", "image/*"),
    RECEIPT("Save receipt", "application/pdf", "receipt.pdf"),
}

data class Transfer(
    val task: Operation, val currency: Tender? = null, val range: DateRange? = null,
    val id: Long = 0, val revision: Int = 0,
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
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    GlassDialog(job.task.title, { documents.pending = null }, if (job.task == Operation.RESTORE) "Restore" else "Confirm",
        busy, error, confirm = {
            if (backup && (pass.length !in 12..256 || (job.task == Operation.BACKUP && pass != confirm))) {
                error = "Use a matching passphrase of 12 to 256 characters."
            } else if (!busy) {
                busy = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val files = context.contentResolver
                            val repo = vm.repo
                            when (job.task) {
                                Operation.RESTORE -> files.openInputStream(uri)!!.use { repo.backup.restore(pass, it) }
                                Operation.IMAGE -> repo.attach(job.id, job.revision, receiptImage(files, uri))
                                else -> files.openOutputStream(uri, "wt")!!.use { out ->
                                    when (job.task) {
                                        Operation.BACKUP -> repo.backup.export(pass, out)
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
