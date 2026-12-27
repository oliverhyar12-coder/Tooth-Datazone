package com.datazone.tooth.data.repository

import android.database.Cursor
import androidx.room.withTransaction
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

private val tables = originalTables + listOf("treatment_steps", "record_events", "clinical_files", "clinical_file_parts")
private const val LEGACY = 0x54445A34
private const val TDZ5 = 0x54445A35
private const val TDZ6 = 0x54445A36
private const val FRAME_LIMIT = 900_000

private fun header(index: Long, format: Int) = ByteBuffer.allocate(12).putInt(format).putLong(index).array()

internal fun sha256() = MessageDigest.getInstance("SHA-256")
internal fun MessageDigest.fingerprint() = digest().joinToString("") { "%02x".format(it) }

data class BackupProof(val digest: String, val patients: Long, val entries: Long)

enum class BackupAction(val label: String) {
    CREATED("Manual backup"), ROTATED("Scheduled backup"), COPIED("Exported snapshot"),
    VERIFIED("Integrity verified"), RESTORED("Clinic restored"),
}

// Each row is authenticated separately, so image-heavy clinics never need a full in-memory copy.
// Authenticated table boundaries and an authenticated end marker reject truncation or reordering.
class ClinicBackup(private val database: ToothDatabase) {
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
            val format = db.query("SELECT 1 FROM clinical_conditions WHERE code IN ($codes) LIMIT 1").use {
                if (it.moveToFirst()) TDZ6 else TDZ5
            }
            output.writeInt(format)
            output.write(salt)
            fun frame(bytes: ByteArray) {
                context.ensureActive()
                val cipher = encryptor(key)
                cipher.updateAAD(header(index++, format))
                val box = cipher.seal(bytes)
                check(box.size <= FRAME_LIMIT)
                output.writeInt(box.size)
                output.write(box)
            }
            for (table in tables) {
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

    suspend fun restore(passphrase: String, stream: InputStream) {
        readArchive(passphrase, stream, apply = true)
    }

    private suspend fun readArchive(passphrase: String, stream: InputStream, apply: Boolean) = withContext(Dispatchers.IO) {
        require(passphrase.length in 12..256)
        val hash = sha256()
        val context = currentCoroutineContext()
        val input = DataInputStream(DigestInputStream(stream.buffered(), hash))
        var patients = 0L
        var entries = 0L
        val format = input.readInt()
        check(format == TDZ6 || format == TDZ5 || format == LEGACY)
        val source = if (format == LEGACY) originalTables else tables
        val key = pinKey(passphrase, ByteArray(16).also { input.readFully(it) })
        var index = 0L
        fun read(): ByteArray {
            context.ensureActive()
            val size = input.readInt()
            check(size in 28..FRAME_LIMIT)
            val box = ByteArray(size).also { input.readFully(it) }
            return decryptor(key, box).apply { updateAAD(header(index++, format)) }.open(box)
        }
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            if (apply) for (table in tables - setOf("clinic", "app_settings", "finance_preferences")) {
                db.query("SELECT 1 FROM $table LIMIT 1").use {
                    require(!it.moveToFirst()) { "Restore requires a new clinic with no records or custom categories." }
                }
            }
            for (table in source) {
                check(read().decodeToString() == table)
                // Upgraded devices may have columns in a different physical order.
                val names = read().decodeToString().split(",")
                val schema = db.query("SELECT * FROM $table LIMIT 0").use { it.columnNames.toList() }
                val expected = if (format == LEGACY && table == "patients")
                    schema - setOf("alerts", "dentalHistory") else schema
                check(names.size == expected.size && names.toSet() == expected.toSet())
                val singleton = table in setOf("clinic", "app_settings", "finance_preferences")
                val verb = if (singleton) "INSERT OR REPLACE" else "INSERT"
                val columns = names.joinToString(",") { "`$it`" }
                val placeholders = names.joinToString(",") { "?" }
                var count = 0
                while (true) {
                    val row = read()
                    if (row.isEmpty()) break
                    val values = decode(row, names.size)
                    if (singleton) check(count == 0 && values[names.indexOf("id")] == 1L)
                    if (apply) db.execSQL("$verb INTO $table ($columns) VALUES ($placeholders)", values)
                    count++
                }
                if (table == "patients") patients = count.toLong()
                if (table == "entries") entries = count.toLong()
                if (table == "clinic" || table == "app_settings") check(count == 1)
            }
            check(read().decodeToString() == "complete" && input.read() == -1)
            val proof = BackupProof(hash.fingerprint(), patients, entries)
            if (!apply) return@withTransaction proof
            db.query("""SELECT f.id FROM clinical_files f LEFT JOIN clinical_file_parts p ON f.id=p.fileId
                GROUP BY f.id HAVING f.size NOT BETWEEN 1 AND 8388608 OR COUNT(p.position)=0
                OR MIN(p.position)!=0 OR MAX(p.position)+1!=COUNT(p.position) OR SUM(length(p.bytes))!=f.size""")
                .use { check(!it.moveToFirst()) }
            // The completion may be on a later exam, but never on another patient or FDI site.
            db.query("""SELECT s.id FROM treatment_steps s
                JOIN exam_teeth planned ON planned.id=s.toothId
                JOIN dental_exams origin ON origin.id=planned.examId
                LEFT JOIN clinical_conditions f ON f.changeId=s.performedId
                LEFT JOIN dental_changes c ON c.id=f.changeId
                LEFT JOIN exam_teeth performed ON performed.id=c.toothId
                LEFT JOIN dental_exams visit ON visit.id=performed.examId
                WHERE (s.stage='COMPLETED') != (s.performedId IS NOT NULL)
                 OR (s.performedId IS NOT NULL AND
                     (f.changeId IS NULL OR visit.patientId!=origin.patientId OR visit.examDate<origin.examDate
                      OR planned.fdi!=performed.fdi OR f.recordType!='COMPLETED' OR f.code!=s.code))
                LIMIT 1""").use { check(!it.moveToFirst()) }
            db.query("""SELECT p.id FROM entries p LEFT JOIN entries bill ON p.invoiceId=bill.id
                WHERE p.invoiceId IS NOT NULL AND (bill.id IS NULL OR p.kind!='INCOME' OR bill.kind!='CHARGE'
                OR p.patientId IS NULL OR bill.patientId IS NOT p.patientId OR bill.currency!=p.currency
                OR (p.archived=0 AND (bill.archived!=0 OR p.date<bill.date OR p.category!=bill.category))) LIMIT 1""").use { check(!it.moveToFirst()) }
            db.query("""SELECT bill.id FROM entries bill JOIN entries p ON p.invoiceId=bill.id
                WHERE p.archived=0 GROUP BY bill.id HAVING SUM(p.amount)>bill.amount LIMIT 1""")
                .use { check(!it.moveToFirst()) }
            db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
            db.query("PRAGMA quick_check(1)").use { check(it.moveToFirst() && it.getString(0) == "ok") }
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

    private fun decode(row: ByteArray, size: Int): Array<Any?> {
        val input = DataInputStream(row.inputStream())
        val values = Array<Any?>(size) {
            when (val type = input.readUnsignedByte()) {
                Cursor.FIELD_TYPE_NULL -> null
                Cursor.FIELD_TYPE_INTEGER -> input.readLong()
                Cursor.FIELD_TYPE_STRING, Cursor.FIELD_TYPE_BLOB -> {
                    val length = input.readInt()
                    check(length in 0..input.available())
                    val bytes = ByteArray(length).also { input.readFully(it) }
                    if (type == Cursor.FIELD_TYPE_BLOB) bytes else bytes.decodeToString()
                }
                else -> error("Unsupported value")
            }
        }
        check(input.available() == 0)
        return values
    }
}
