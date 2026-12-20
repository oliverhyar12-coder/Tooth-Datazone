package com.datazone.tooth.data.repository

import android.database.Cursor
import androidx.room.withTransaction
import com.datazone.tooth.core.security.*
import com.datazone.tooth.data.database.ToothDatabase
import java.io.*
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Fixed table names, schema order and bound values only. No executable SQL from the file.
private val tables = listOf(
    "clinic", "app_settings", "patients", "dental_exams", "exam_teeth", "dental_changes",
    "clinical_conditions", "finding_surfaces", "dental_notes", "receipts", "expense_categories",
    "finance_preferences", "entries", "entry_history", "appointments",
)

private const val MAGIC = 0x54445A34
private const val FRAME_LIMIT = 900_000

private fun header(index: Long) = ByteBuffer.allocate(12).putInt(MAGIC).putLong(index).array()

// Each row is authenticated separately, so image-heavy clinics never need a full in-memory copy.
// Authenticated table boundaries and an authenticated end marker reject truncation or reordering.
class ClinicBackup(private val database: ToothDatabase) {
    suspend fun export(passphrase: String, stream: OutputStream) = withContext(Dispatchers.IO) {
        require(passphrase.length in 12..256) { "Use a backup passphrase of 12 to 256 characters." }
        val output = DataOutputStream(stream.buffered())
        val salt = randomBytes(16)
        val key = pinKey(passphrase, salt)
        output.writeInt(MAGIC)
        output.write(salt)
        var index = 0L
        fun frame(bytes: ByteArray) {
            val cipher = encryptor(key)
            cipher.updateAAD(header(index++))
            val box = cipher.seal(bytes)
            check(box.size <= FRAME_LIMIT)
            output.writeInt(box.size)
            output.write(box)
        }
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            for (table in tables) {
                frame(table.toByteArray())
                db.query("SELECT * FROM $table ORDER BY rowid").use { cursor ->
                    val names = cursor.columnNames
                    frame(names.joinToString(",").toByteArray())
                    while (cursor.moveToNext()) frame(encode(cursor))
                }
                frame(byteArrayOf())
            }
        }
        frame("complete".toByteArray())
        output.flush()
    }

    suspend fun restore(passphrase: String, stream: InputStream) = withContext(Dispatchers.IO) {
        val input = DataInputStream(stream.buffered())
        check(input.readInt() == MAGIC)
        val key = pinKey(passphrase, ByteArray(16).also { input.readFully(it) })
        var index = 0L
        fun read(): ByteArray {
            val size = input.readInt()
            check(size in 28..FRAME_LIMIT)
            val box = ByteArray(size).also { input.readFully(it) }
            return decryptor(key, box).apply { updateAAD(header(index++)) }.open(box)
        }
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            for (table in tables - setOf("clinic", "app_settings", "finance_preferences")) {
                db.query("SELECT 1 FROM $table LIMIT 1").use {
                    require(!it.moveToFirst()) { "Restore requires a new clinic with no records or custom categories." }
                }
            }
            for (table in tables) {
                check(read().decodeToString() == table)
                // Upgraded devices may have columns in a different physical order.
                val names = read().decodeToString().split(",")
                val schema = db.query("SELECT * FROM $table LIMIT 0").use { it.columnNames.toList() }
                check(names.size == schema.size && names.toSet() == schema.toSet())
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
                    db.execSQL("$verb INTO $table ($columns) VALUES ($placeholders)", values)
                    count++
                }
                if (table == "clinic" || table == "app_settings") check(count == 1)
            }
            check(read().decodeToString() == "complete" && input.read() == -1)
            db.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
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
