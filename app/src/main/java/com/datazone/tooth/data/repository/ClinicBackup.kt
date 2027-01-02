package com.datazone.tooth.data.repository

import android.database.Cursor
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import com.datazone.tooth.core.security.*
import com.datazone.tooth.data.database.ToothDatabase
import java.io.*
import java.nio.ByteBuffer
import com.datazone.tooth.data.database.BackupEvent
import com.datazone.tooth.domain.chart.Condition
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Fixed table names, schema order and bound values only. No executable SQL from the file.
private val originalTables = listOf(
    "clinic", "app_settings", "patients", "dental_exams", "exam_teeth", "dental_changes",
    "clinical_conditions", "finding_surfaces", "dental_notes", "receipts", "expense_categories",
    "finance_preferences", "entries", "entry_history", "appointments",
)

private val priorTables = originalTables + listOf("treatment_steps", "record_events", "clinical_files", "clinical_file_parts")
private val extensions = listOf("medical_reviews", "plan_details", "plan_sessions", "clinical_photos",
    "photo_marks", "prescriptions", "medicines", "invoice_lines", "payment_exchange")
private val eighth = priorTables + extensions
private val additions = listOf("plan_members", "recalls")
private val tables = eighth + additions
private const val TDZ9 = 0x54445A39
private const val TDZ8 = 0x54445A38
private const val LEGACY = 0x54445A34
private const val TDZ5 = 0x54445A35
private const val TDZ6 = 0x54445A36
private const val FRAME_LIMIT = 900_000

private fun header(index: Long, format: Int) = ByteBuffer.allocate(12).putInt(format).putLong(index).array()

internal fun sha256() = MessageDigest.getInstance("SHA-256")
internal fun MessageDigest.fingerprint() = digest().joinToString("") { "%02x".format(it) }

data class BackupProof(val digest: String, val patients: Long, val entries: Long,
    val format: Int, val photos: Long, val prescriptions: Long, val created: Long?)

enum class BackupAction(val label: String) {
    CREATED("Manual backup"), PRE_UPDATE("Pre-update backup"), ROTATED("Scheduled backup"), COPIED("Exported snapshot"),
    VERIFIED("Integrity verified"), RESTORED("Clinic restored"),
}

// Each row is authenticated separately, so image-heavy clinics never need a full in-memory copy.
// Authenticated table boundaries and an authenticated end marker reject truncation or reordering.
class ClinicBackup(private val database: ToothDatabase) {
    fun lastCreated() = database.backups().lastCreated()
    fun history(limit: Int) = database.backups().history(limit)

    suspend fun record(operation: BackupAction, digest: String) {
        require(digest.matches(Regex("[a-f0-9]{64}")))
        database.backups().record(BackupEvent(operation = operation.name, digest = digest))
    }

    suspend fun export(passphrase: String, stream: OutputStream): String {
        require(strongPassphrase(passphrase))
        return snapshot(passphrase, stream)
    }

    internal suspend fun snapshot(passphrase: String, stream: OutputStream) = withContext(Dispatchers.IO) {
        require(passphrase.length in 12..256) { "Use a backup passphrase of 12 to 256 characters." }
        val hash = sha256()
        val output = DataOutputStream(DigestOutputStream(stream.buffered(), hash))
        val context = currentCoroutineContext()
        val salt = randomBytes(16)
        val key = pinKey(passphrase, salt)
        var index = 0L
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            // An older reader cannot decode position findings, including superseded revisions.
            // Choose the authenticated format inside the same snapshot as the exported rows.
            val codes = Condition.entries.filter { it.axis != null }.joinToString { "'${it.name}'" }
            val grouped = additions.any { name ->
                db.query("SELECT 1 FROM $name LIMIT 1").use { it.moveToFirst() }
            }
            val extended = grouped || extensions.any { name ->
                db.query("SELECT 1 FROM $name LIMIT 1").use { it.moveToFirst() }
            } || db.query("SELECT 1 FROM treatment_steps WHERE stage IN ('HOLD','SCHEDULED') LIMIT 1")
                .use { it.moveToFirst() }
            val format = if (grouped) TDZ9 else if (extended) TDZ8 else db.query("SELECT 1 FROM clinical_conditions WHERE code IN ($codes) LIMIT 1").use {
                if (it.moveToFirst()) TDZ6 else TDZ5
            }
            output.writeInt(format)
            output.write(salt)
            fun frame(bytes: ByteArray) {
                context.ensureActive()
                val cipher = encryptor(key)
                cipher.updateAAD(header(index++, format))
                val box = try { cipher.seal(bytes) } finally { bytes.fill(0) }
                check(box.size <= FRAME_LIMIT)
                output.writeInt(box.size)
                output.write(box)
            }
            if (extended) frame(ByteBuffer.allocate(12).putInt(format and 15).putLong(System.currentTimeMillis()).array())
            for (table in if (grouped) tables else if (extended) eighth else priorTables) {
                frame(table.toByteArray())
                db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
                    val names = cursor.columnNames
                    frame(names.joinToString(",").toByteArray())
                    while (cursor.moveToNext()) frame(encode(cursor))
                }
                frame(byteArrayOf())
            }
            frame("complete".toByteArray())
        }
        output.flush()
        hash.fingerprint()
    }

    /** Parse every authenticated frame and column without writing to the clinic. */
    suspend fun verify(passphrase: String, stream: InputStream) = readArchive(passphrase, stream, apply = false)

    suspend fun restore(passphrase: String, stream: InputStream, expectedDigest: String? = null) {
        readArchive(passphrase, stream, apply = true, expectedDigest = expectedDigest)
    }

    private suspend fun readArchive(passphrase: String, stream: InputStream, apply: Boolean, expectedDigest: String? = null) = withContext(Dispatchers.IO) {
        require(passphrase.length in 12..256)
        val hash = sha256()
        val context = currentCoroutineContext()
        val input = DataInputStream(DigestInputStream(stream.buffered(), hash))
        var patients = 0L
        var entries = 0L
        val format = input.readInt()
        check(format == TDZ9 || format == TDZ8 || format == TDZ6 || format == TDZ5 || format == LEGACY)
        val source = when (format) {
            LEGACY -> originalTables
            TDZ9 -> tables
            TDZ8 -> eighth
            else -> priorTables
        }
        var photos = 0L
        var prescriptions = 0L
        val key = pinKey(passphrase, ByteArray(16).also { input.readFully(it) })
        var index = 0L
        fun read(): ByteArray {
            context.ensureActive()
            val size = input.readInt()
            check(size in 28..FRAME_LIMIT)
            val box = ByteArray(size).also { input.readFully(it) }
            return decryptor(key, box).apply { updateAAD(header(index++, format)) }.open(box)
        }
        // Copy the schema once. Authenticating a file must not hold a Room write lock
        // while waiting for the document provider or validating a large archive.
        val schema = database.withTransaction {
            val db = database.openHelper.writableDatabase
            source.associateWith { RecoveryColumns(db, it, format == LEGACY) }
        }
        fun parse(destination: SupportSQLiteDatabase?): BackupProof {
            val created = if (format == TDZ8 || format == TDZ9) {
                val metadata = ByteBuffer.wrap(read())
                check(metadata.remaining() == 12 && metadata.int == (format and 15))
                metadata.long.also { check(it > 0) }
            } else null
            for (table in source) {
                check(read().decodeToString(throwOnInvalidSequence = true) == table)
                // Upgrades can change physical column order. Only verified local names enter SQL.
                // Even an authenticated file is untrusted. A header must fit our fixed schema.
                val names = read().also { check(it.size <= 2048) }
                    .decodeToString(throwOnInvalidSequence = true).split(",", limit = 64)
                val ordered = schema.getValue(table).order(names)
                val singleton = table == "clinic" || table == "app_settings" || table == "finance_preferences"
                val verb = if (singleton) "INSERT OR REPLACE" else "INSERT"
                val columns = names.joinToString(",") { "`$it`" }
                val placeholders = names.joinToString(",") { "?" }
                var count = 0L
                destination?.compileStatement("$verb INTO $table ($columns) VALUES ($placeholders)").use { insert ->
                    while (true) {
                        val row = read()
                        if (row.isEmpty()) break
                        val values = try { decode(row, ordered) } finally { row.fill(0) }
                        try {
                            if (singleton) check(count == 0L && values[names.indexOf("id")] == 1L)
                            if (insert != null) {
                                SimpleSQLiteQuery.bind(insert, values)
                                insert.execute()
                                insert.clearBindings()
                            }
                            count++
                        } finally {
                            values.forEach { if (it is ByteArray) it.fill(0) }
                        }
                    }
                }
                when (table) {
                    "clinical_photos" -> photos = count
                    "prescriptions" -> prescriptions = count
                    "patients" -> patients = count
                    "entries" -> entries = count
                    "clinic", "app_settings" -> check(count == 1L)
                    "finance_preferences" -> if (count == 0L) {
                        // No preference in the source means the default, even if the target selected LBP.
                        destination?.execSQL("INSERT OR REPLACE INTO finance_preferences(id,currency) VALUES(1,'USD')")
                    }
                }
            }
            check(read().decodeToString() == "complete" && input.read() == -1)
            context.ensureActive()
            return BackupProof(hash.fingerprint(), patients, entries, format and 15, photos, prescriptions, created)
        }
        if (!apply) return@withContext parse(null)
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            for (table in tables - setOf("clinic", "app_settings", "finance_preferences")) {
                db.query("SELECT 1 FROM $table LIMIT 1").use {
                    require(!it.moveToFirst()) { "Restore requires a new clinic with no records or custom categories." }
                }
            }
            val proof = parse(db)
            check(expectedDigest == null || expectedDigest == proof.digest)
            db.validateRecoveredClinic()
            context.ensureActive()
            record(BackupAction.RESTORED, proof.digest)
            proof
        }
    }

    private fun encode(row: Cursor): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            for (i in 0 until row.columnCount) {
                val type = row.getType(i)
                out.writeByte(type)
                when (type) {
                    Cursor.FIELD_TYPE_NULL -> Unit
                    Cursor.FIELD_TYPE_INTEGER -> out.writeLong(row.getLong(i))
                    Cursor.FIELD_TYPE_STRING, Cursor.FIELD_TYPE_BLOB -> {
                        val bytes = if (type == Cursor.FIELD_TYPE_BLOB) row.getBlob(i) else row.getString(i).toByteArray()
                        out.writeInt(bytes.size)
                        out.write(bytes)
                    }
                    else -> error("Unsupported column")
                }
            }
        }
        return buffer.toByteArray()
    }

    private fun decode(row: ByteArray, columns: List<RecoveryColumns.Column>): Array<Any?> {
        val input = DataInputStream(row.inputStream())
        val values = Array<Any?>(columns.size) { index ->
            val value = when (val type = input.readUnsignedByte()) {
                Cursor.FIELD_TYPE_NULL -> null
                Cursor.FIELD_TYPE_INTEGER -> input.readLong()
                Cursor.FIELD_TYPE_STRING, Cursor.FIELD_TYPE_BLOB -> {
                    val length = input.readInt()
                    check(length in 0..input.available())
                    val bytes = ByteArray(length).also { input.readFully(it) }
                    if (type == Cursor.FIELD_TYPE_BLOB) bytes else bytes.decodeToString(throwOnInvalidSequence = true)
                }
                else -> error("Unsupported value")
            }
            columns[index].checkValue(value)
            value
        }
        check(input.available() == 0)
        return values
    }
}
