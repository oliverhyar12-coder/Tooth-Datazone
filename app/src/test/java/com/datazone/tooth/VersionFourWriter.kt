package com.datazone.tooth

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

/** Frozen v4 writer. Use v4 Room column names to generate encrypted fixtures in memory. */
internal class VersionFourWriter(private val database: ToothDatabase) {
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
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V4")).bufferedReader().use { it.readText() }
        val entities = org.json.JSONObject(schema).getJSONObject("database").getJSONArray("entities")
        val byName = (0 until entities.length()).map { entities.getJSONObject(it) }.associateBy { it.getString("tableName") }
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            for (table in tables) {
                frame(table.toByteArray())
                val fields = byName.getValue(table).getJSONArray("fields")
                val projection = (0 until fields.length()).joinToString(",") { "`" + fields.getJSONObject(it).getString("columnName") + "`" }
                db.query("SELECT $projection FROM $table ORDER BY rowid").use { cursor ->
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
}
