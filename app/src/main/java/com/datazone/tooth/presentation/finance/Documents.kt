package com.datazone.tooth.presentation.finance

import android.app.Activity
import androidx.activity.result.PickVisualMediaRequest
import com.datazone.tooth.core.security.TransferProvider
import java.time.LocalDate
import android.content.ContentResolver
import android.content.Intent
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
import com.datazone.tooth.core.security.ProtectedDocument
import com.datazone.tooth.core.security.strongPassphrase
import com.datazone.tooth.data.repository.BackupAction
import com.datazone.tooth.data.repository.BackupSchedule
import com.datazone.tooth.data.repository.CareRepository
import com.datazone.tooth.data.repository.FinanceRepository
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
    VERIFY("Verify encrypted backup", "*/*"),
    PRINT("Print receipt", "application/pdf"),
    RESTORE("Restore backup", "*/*"),
    IMAGE("Attach receipt", "image/*"),
    SNAPSHOT("Save encrypted backup", "application/octet-stream", "snapshot.tdz"),
    INVOICE("Save treatment invoice", "application/pdf", "invoice.pdf"),
    RX_SAVE("Save PDF", "application/pdf", "prescription.pdf"),
    RX_PRINT("Print", "application/pdf"),
    RX_SHARE("Share", "application/zip", "prescription.pdf"),
    CAMERA("Record clinical photo", "image/jpeg"),
    PHOTO("Import clinical photo", "image/*"),
    ADD_FILE("Attach clinical file", "*/*"),
    SAVE_PDF("Save attachment", "application/pdf", "document.pdf"),
    SAVE_PNG("Save attachment", "image/png", "image.png"),
    SAVE_IMAGE("Save attachment", "image/jpeg", "image.jpg"),
    RECEIPT("Save receipt", "application/pdf", "receipt.pdf"),
}

private val Operation.encryptedZip: Boolean
    get() = file != null && this != Operation.BACKUP && this != Operation.SNAPSHOT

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
fun DocumentHost(lock: () -> Unit, content: @Composable () -> Unit) {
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
    val context = LocalContext.current
    var output by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val success = result.resultCode == Activity.RESULT_OK
        val job = request
        val uri = output
        request = null
        output = null
        if (success && uri != null && job != null) {
            TransferProvider.freeze(uri)
            bridge.pending = job to uri
        } else uri?.let(TransferProvider::discard)
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val job = request
        request = null
        if (uri?.scheme == ContentResolver.SCHEME_CONTENT && job != null) bridge.pending = job to uri
    }
    SideEffect {
        bridge.launch = start@{ job ->
            if (request != null || bridge.pending != null) return@start
            // Do not depend on the picker causing onStop (multi-window and overlays).
            lock()
            if (job.task in listOf(Operation.PRINT, Operation.RX_PRINT, Operation.RX_SHARE)) {
                bridge.pending = job to Uri.EMPTY
                return@start
            }
            val file = if (job.task.encryptedZip) "${job.task.file}.zip" else job.task.file
            val intent = Intent(if (file == null) Intent.ACTION_OPEN_DOCUMENT else Intent.ACTION_CREATE_DOCUMENT).apply {
                type = if (job.task.encryptedZip) "application/zip" else job.task.mime
                if (job.task == Operation.ADD_FILE) putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/jpeg", "image/png", "application/pdf"))
                addCategory(Intent.CATEGORY_OPENABLE)
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                if (file != null) putExtra(Intent.EXTRA_TITLE, file)
            }
            request = job
            try {
                when (job.task) {
                    Operation.CAMERA -> {
                        val uri = TransferProvider.grant(context)
                        output = uri
                        val capture = ActivityResultContracts.TakePicture().createIntent(context, uri)
                        capture.clipData = android.content.ClipData.newRawUri("Capture", uri)
                        capture.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                        camera.launch(capture)
                    }
                    Operation.PHOTO -> photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    else -> launcher.launch(intent)
                }
            } catch (_: Exception) {
                output?.let(TransferProvider::discard)
                output = null
                request = null
                bridge.failed = true
            }
        }
    }
    CompositionLocalProvider(LocalDocuments provides bridge, content = content)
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
    var preview by remember(job, uri) { mutableStateOf<com.datazone.tooth.data.repository.BackupProof?>(null) }
    var phase by remember { mutableStateOf(Phase.BEFORE) }
    var captured by remember { mutableStateOf(LocalDate.now().toString()) }
    var tooth by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<Long?>(null) }
    val backup = job.task in setOf(Operation.BACKUP, Operation.RESTORE, Operation.VERIFY)
    var label by remember(job) { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    GlassDialog(job.task.title, {
        if (job.task == Operation.CAMERA) TransferProvider.discard(uri)
        documents.pending = null
    }, if (job.task != Operation.RESTORE) "Confirm" else if (preview == null) "Preview" else "Restore",
        busy, error, confirm = {
            if (job.task == Operation.BACKUP && (!strongPassphrase(pass) || pass != confirm)) {
                error = "Use a matching passphrase with 16–256 characters, at least 8 different characters and no outer spaces."
            } else if (backup && pass.length !in 12..256) {
                error = "Enter the original passphrase of 12 to 256 characters."
            } else if (job.task.encryptedZip && (!ProtectedDocument.accepts(pass) || pass != confirm)) {
                error = "Use a matching passphrase with 16–128 characters, at least 8 different characters and no leading or trailing spaces."
            } else if (job.task == Operation.ADD_FILE && label.trim().length !in 1..100) {
                error = "Enter a file label of 1–100 characters."
            } else if (!busy) {
                busy = true
                scope.launch {
                    try {
                        val repo = vm.repo
                        if (job.task == Operation.RESTORE && preview == null) {
                            val phrase = pass
                            preview = withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)!!.use { repo.backup.verify(phrase, it) }
                            }
                            return@launch
                        }
                        val result = if (job.task == Operation.RX_SHARE) {
                            val zip = withContext(Dispatchers.IO) {
                                ByteArrayOutputStream().also { stream ->
                                    ProtectedDocument.write(stream, "prescription.pdf", pass) {
                                        writePrescription(repo.clinical.prescription(job.patient, job.id), it)
                                    }
                                }.toByteArray()
                            }
                            val shared = TransferProvider.grant(context, zip)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/zip"
                                putExtra(Intent.EXTRA_STREAM, shared)
                                clipData = android.content.ClipData.newRawUri("Protected document", shared)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share encrypted prescription"))
                            "Opened protected sharing"
                        } else if (job.task == Operation.PRINT || job.task == Operation.RX_PRINT) {
                            val bytes = withContext(Dispatchers.IO) {
                                ByteArrayOutputStream().also {
                                    if (job.task == Operation.RX_PRINT) writePrescription(repo.clinical.prescription(job.patient, job.id), it)
                                    else writeReceipt(repo.entryFor(job), clinic, it)
                                }.toByteArray()
                            }
                            LocalPrint("Tooth Data Zone", bytes).launch(context)
                            "Document sent to the Android print dialog"
                        } else withContext(Dispatchers.IO) {
                            val files = context.contentResolver
                            when (job.task) {
                                Operation.CAMERA, Operation.PHOTO -> {
                                    val bytes = if (job.task == Operation.CAMERA) TransferProvider.capture(uri)
                                        else files.openInputStream(uri)!!.use { it.readBounded(12 * 1024 * 1024) }
                                    try {
                                        repo.clinical.photo(job.patient, ClinicalPhoto(0, phase, captured, plan,
                                            tooth.trim().takeIf(String::isNotEmpty)?.toInt(), label), bytes)
                                    } finally {
                                        bytes.fill(0)
                                    }
                                    if (job.task == Operation.CAMERA) TransferProvider.discard(uri)
                                    "Photo saved in the encrypted gallery"
                                }
                                Operation.ADD_FILE -> {
                                    val bytes = files.openInputStream(uri)!!.use { it.readBounded(CareRepository.MAX_FILE_BYTES) }
                                    try {
                                        repo.care.attach(job.patient, label, clinicalMime(bytes), bytes)
                                    } finally {
                                        bytes.fill(0)
                                    }
                                    "Clinical file attached"
                                }
                                Operation.RESTORE -> {
                                    files.openInputStream(uri)!!.use { repo.backup.restore(pass, it, checkNotNull(preview).digest) }
                                    "Clinic restored"
                                }
                                Operation.VERIFY -> {
                                    val proof = files.openInputStream(uri)!!.use { repo.backup.verify(pass, it) }
                                    repo.backup.record(BackupAction.VERIFIED, proof.digest)
                                    "Verified · ${proof.patients} patients · ${proof.entries} ledger entries"
                                }
                                Operation.IMAGE -> {
                                    val jpeg = files.openInputStream(uri)!!.use(::receiptImage)
                                    try {
                                        repo.attach(job.id, job.revision, jpeg)
                                    } finally {
                                        jpeg.fill(0)
                                    }
                                    "Receipt attached"
                                }
                                Operation.BACKUP, Operation.SNAPSHOT -> {
                                    val create = job.task == Operation.BACKUP
                                    val digest = files.openOutputStream(uri, "wt")!!.use { out ->
                                        if (create) repo.backup.export(pass, out)
                                        else BackupSchedule(context).copy(job.id, out)
                                    }
                                    repo.backup.record(if (create) BackupAction.CREATED else BackupAction.COPIED, digest)
                                    "Encrypted copy saved. Verify the saved file in Settings."
                                }
                                else -> {
                                    files.openOutputStream(uri, "wt")!!.use { out ->
                                        ProtectedDocument.write(out, checkNotNull(job.task.file), pass) { zip ->
                                            repo.writeDocument(job, clinic, zip)
                                        }
                                    }
                                    "Encrypted ZIP saved"
                                }
                            }
                        }
                        documents.pending = null
                        vm.show(null)
                        vm.notice = result
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        error = when (job.task) {
                            Operation.IMAGE -> "Couldn’t attach this receipt. Choose a readable image up to 16 MiB and check the expense is still current."
                            Operation.PHOTO, Operation.CAMERA -> "Check the date, FDI number and image. Use a JPEG or PNG up to 12 MiB."
                            Operation.ADD_FILE -> "Check the patient, label and file. Choose a JPEG, PNG or PDF up to 8 MiB."
                            Operation.PRINT -> "Couldn’t start printing. Check your print service and reopen the payment."
                            Operation.RESTORE -> "Restore failed. Check the passphrase, file and empty clinic requirement."
                            Operation.VERIFY -> "Couldn’t verify this backup. Check the file and passphrase. Keep your earlier copies."
                            else -> "Couldn’t finish. Check the file and available storage. Discard any incomplete export."
                        }
                    } finally {
                        busy = false
                    }
                }
            }
        }) {
        when (job.task) {
            Operation.VERIFY -> Text("Authenticate every backup frame and check the file structure without replacing any records.")
            Operation.RX_SAVE, Operation.RX_SHARE -> Text("Release an encrypted copy of prescription #${job.id} for ${patientNumber(job.patient)}?")
            Operation.RX_PRINT -> Text("Print prescription #${job.id}? A print service may retain a readable copy.")
            Operation.PRINT -> Text("Send payment #${job.id} to Android printing? A trusted print service is required. A print spool or saved PDF may keep a readable copy.")
            Operation.BACKUP -> Text("Use 16–256 characters with at least 8 different characters. Keep the passphrase separately to recover the clinic, images and clinical history.")
            Operation.RESTORE -> Text("Restore into a new, empty clinic. This replaces clinic details and preferences and keeps this installation’s unlock credentials.")
            Operation.IMAGE -> Text("Save this receipt with expense #${job.id} in encrypted storage? Choose an image up to 16 MiB.")
            Operation.CAMERA, Operation.PHOTO -> {
                Text("Save clinical copy for ${patientNumber(job.patient)} · up to 2048 px")
                Options(phase, Phase.entries, { it.name }, { phase = it })
                DateField("Captured", captured) { captured = it }
                Live(job.patient, read = { vm.repo.clinical.courses(job.patient) }) { courses ->
                    val plans = courses.associateBy { it.id }
                    Options(plan, listOf(null) + plans.keys, { id ->
                        plans[id]?.let { "#$id · FDI ${it.current.fdi} · ${it.current.step.code}" } ?: "No linked treatment"
                    }, {
                        plan = it
                        tooth = plans[it]?.current?.fdi?.toString().orEmpty()
                    })
                }
                if (plan == null) GlassTextField("FDI tooth (optional)", tooth, { tooth = it })
                GlassTextField("Clinical notes", label, { label = it }, lines = 3)
            }
            Operation.ADD_FILE -> {
                Live(job.patient, read = { vm.patients.find(job.patient) }) { person ->
                    if (person == null || person.archived) Text("Patient unavailable.")
                    else Text("Attach to ${person.info.name} · ${patientNumber(person.id)}?")
                }
                GlassTextField("File label", label, { label = it })
            }
            Operation.SAVE_IMAGE, Operation.SAVE_PNG, Operation.SAVE_PDF -> Text("Save a protected copy for ${patientNumber(job.patient)} outside the clinic, including any original metadata?")
            Operation.SNAPSHOT -> Text("Save the encrypted snapshot from ${job.id.displayTimestamp()}? Keep its original passphrase separately.")
            Operation.INVOICE -> Text("Save invoice #${job.id} with patient and payment information outside the encrypted clinic?")
            Operation.RECEIPT -> Text("Save payment #${job.id} as a PDF outside the encrypted clinic?")
            else -> Text("Save ${job.currency} records from ${job.range!!.start} to ${job.range.end}, including patient details, outside the encrypted clinic?")
        }
        if (job.task.encryptedZip) {
            Text("This file will be saved in an AES-256 ZIP. Use a unique, long random passphrase and share it separately. Open with an AES-compatible ZIP reader.")
            GlassTextField("Export passphrase", pass, { pass = it }, keyboard = KeyboardType.Password)
            GlassTextField("Repeat passphrase", confirm, { confirm = it }, keyboard = KeyboardType.Password)
        }
        if (backup) {
            val verified = preview
            if (verified == null) {
                GlassTextField("Backup passphrase", pass, { if (!busy) pass = it }, keyboard = KeyboardType.Password)
            } else {
                Text("Verified TDZ${verified.format} · ${verified.patients} patients · ${verified.entries} ledger entries")
                Text("${verified.photos} photos · ${verified.prescriptions} prescriptions")
                verified.created?.let { Text("Created ${it.displayTimestamp()}") }
                Text("Restore this verified file? Linked records will be checked before commit.")
            }
            if (job.task == Operation.BACKUP) GlassTextField("Repeat passphrase", confirm, { confirm = it }, keyboard = KeyboardType.Password)
        }
        if (busy) LoadingSkeleton()
    }
}

private suspend fun FinanceRepository.entryFor(job: Transfer): LedgerRow =
    checkNotNull(row(job.id)).also { check(it.entry.revision == job.revision) }

private suspend fun FinanceRepository.writeDocument(job: Transfer, clinic: Clinic, out: java.io.OutputStream) {
    when (job.task) {
        Operation.RECEIPT -> writeReceipt(entryFor(job), clinic, out)
        Operation.RX_SAVE -> writePrescription(clinical.prescription(job.patient, job.id), out)
        Operation.INVOICE -> {
            val (bill, lines, payments) = invoice(job.id, job.revision)
            writeInvoice(bill, clinic, out, lines, payments)
        }
        Operation.SAVE_IMAGE, Operation.SAVE_PNG, Operation.SAVE_PDF -> {
            val bytes = care.read(job.patient, job.id)
            try { out.write(bytes) } finally { bytes.fill(0) }
        }
        Operation.PDF, Operation.CSV -> {
            val data = statement(checkNotNull(job.currency), checkNotNull(job.range))
            if (job.task == Operation.PDF) writeReport(data, clinic, out) else writeCsv(data, out)
        }
        else -> error("Unsupported document")
    }
}

@Composable
fun PrintPayment(row: LedgerRow) {
    val files = LocalDocuments.current
    TextButton({ files.launch(Transfer(Operation.PRINT, id = row.entry.id, revision = row.entry.revision)) }) {
        Glyph(R.drawable.ic_printer)
        Spacer(Modifier.width(6.dp))
        Text("Print receipt")
    }
}
