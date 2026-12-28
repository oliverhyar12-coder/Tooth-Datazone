package com.datazone.tooth.data.repository

import androidx.sqlite.db.SupportSQLiteDatabase
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.finance.*
import java.time.LocalDate

// Check the same SQLite types on verification and restoration. SQLite affinity alone can
// silently convert a damaged value, including a null INTEGER PRIMARY KEY, on insertion.
internal class RecoveryColumns(db: SupportSQLiteDatabase, table: String, legacy: Boolean) {
    private val schema = buildMap {
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            while (cursor.moveToNext()) {
                val name = cursor.getString(1)
                if (legacy && table == "patients" && (name == "alerts" || name == "dentalHistory")) continue
                put(name, Column(name.removePrefix("item_"), cursor.getString(2), cursor.getInt(3) == 0 && cursor.getInt(5) == 0))
            }
        }
    }

    fun order(names: List<String>): List<Column> {
        check(names.isNotEmpty() && names.size == schema.size && names.toSet() == schema.keys)
        return names.map(schema::getValue)
    }

    internal class Column(val name: String, private val type: String, private val optional: Boolean) {
        fun checkValue(value: Any?) {
            if (value == null) {
                check(optional)
                return
            }
            when (type) {
                "TEXT" -> check(value is String)
                "INTEGER" -> check(value is Long)
                "BLOB" -> check(value is ByteArray)
                else -> error("Unsupported backup field")
            }
            when (name) {
                "id", "changeId", "patientId", "examId", "invoiceId", "procedureId", "toothId",
                "fileId", "imageId", "performedId", "seriesId", "previousId" -> check(value as Long > 0)
                "revision" -> check(value as Long in 1..Int.MAX_VALUE.toLong())
                "archived", "attention" -> check(value == 0L || value == 1L)
                "birthDate", "registered", "examDate", "date" ->
                    check(value is String && value.length == 10 && LocalDate.parse(value).year in 1..9999)
                "theme" -> ThemeMode.valueOf(value as String)
                "timeoutMinutes" -> check(Preferences.timeouts.any { it.toLong() == value })
                "bloodType" -> BloodType.valueOf(value as String)
                "gender" -> Gender.valueOf(value as String)
                "dentition" -> Dentition.valueOf(value as String)
                "fdi" -> check(value is Long && value in 11L..85L && Tooth.from(value.toInt()) != null)
                "recordType" -> RecordType.valueOf(value as String)
                "code" -> Condition.valueOf(value as String)
                "face" -> Face.valueOf(value as String)
                "stage" -> Stage.valueOf(value as String)
                "status" -> VisitStatus.valueOf(value as String)
                "kind" -> EntryKind.valueOf(value as String)
                "currency" -> Tender.valueOf(value as String)
                "method" -> Method.valueOf(value as String)
                "cadence" -> Cadence.valueOf(value as String)
                "amount" -> check(value as Long in 1..MAX_AMOUNT)
                "name", "dentist" -> check((value as String).length in 1..120)
                "faces" -> check((value as String).length <= 9)
                "start" -> check(value as Long in 0..1439L)
                "duration" -> check(value as Long in 5..720L)
                "position", "occurrence" -> check(value as Long >= 0)
                "jpeg" -> check((value as ByteArray).size in 1..700_000)
                "bytes" -> check((value as ByteArray).size in 1..CareRepository.FILE_CHUNK_BYTES)
            }
        }
    }
}

private fun SupportSQLiteDatabase.validateRecoveredSites() {
    // Reuse the same anatomy and procedure definitions as the editor. Check superseded
    // observations too, because the timeline can display them after a restore.
    query("""SELECT t.fdi, f.code, f.recordType, s.face FROM clinical_conditions f
        JOIN dental_changes c ON c.id=f.changeId JOIN exam_teeth t ON t.id=c.toothId
        LEFT JOIN finding_surfaces s ON s.changeId=f.changeId""").use { rows ->
        while (rows.moveToNext()) {
            val code = Condition.valueOf(rows.getString(1))
            if (rows.getString(2) == RecordType.COMPLETED.name) check(code.canRecordProcedure)
            if (!rows.isNull(3)) {
                check(code.supportsFaces && Face.valueOf(rows.getString(3)) in Tooth.require(rows.getInt(0)).faces)
            }
        }
    }
    query("""SELECT t.fdi,s.code,s.faces,s.stage,p.stage,p.code,p.faces FROM treatment_steps s
        JOIN exam_teeth t ON t.id=s.toothId LEFT JOIN treatment_steps p ON p.id=s.previousId""").use { rows ->
        while (rows.moveToNext()) {
            val code = Condition.valueOf(rows.getString(1))
            val raw = rows.getString(2)
            check(code.canRecordProcedure)
            if (raw.isNotEmpty()) {
                val faces = raw.split(",").map(Face::valueOf)
                check(code.supportsFaces && faces.size == faces.toSet().size &&
                    Tooth.require(rows.getInt(0)).faces.containsAll(faces))
            }
            val stage = Stage.valueOf(rows.getString(3))
            if (rows.isNull(4)) check(stage == Stage.PLANNED)
            else check(Stage.valueOf(rows.getString(4)).accepts(stage) &&
                code.name == rows.getString(5) && raw == rows.getString(6))
        }
    }
}

// Validate links after all rows have been inserted but before publishing the transaction.
// Do not apply current editing policy retroactively to historical observations or invoices.
internal fun SupportSQLiteDatabase.validateRecoveredClinic() {
    fun reject(sql: String) = query(sql).use { check(!it.moveToFirst()) }

    reject("PRAGMA foreign_key_check")
    reject("""SELECT id FROM appointments WHERE start+duration>1440 LIMIT 1""")
    reject("""SELECT id FROM clinical_files WHERE mime NOT IN ('application/pdf','image/jpeg','image/png') LIMIT 1""")
    reject("""SELECT f.id FROM clinical_files f LEFT JOIN clinical_file_parts p ON f.id=p.fileId
        GROUP BY f.id HAVING f.size NOT BETWEEN 1 AND ${CareRepository.MAX_FILE_BYTES} OR COUNT(p.position)=0
        OR MIN(p.position)!=0 OR MAX(p.position)+1!=COUNT(p.position) OR SUM(length(p.bytes))!=f.size LIMIT 1""")

    // Unique (examId, fdi) plus valid FDI values and these totals guarantee one complete arch set.
    reject("""SELECT x.id FROM dental_exams x LEFT JOIN exam_teeth t ON x.id=t.examId
        GROUP BY x.id HAVING COUNT(t.id)!=CASE x.dentition WHEN 'PERMANENT' THEN 32 WHEN 'PRIMARY' THEN 20 ELSE 52 END
        OR (x.dentition='PERMANENT' AND MAX(t.fdi)>48)
        OR (x.dentition='PRIMARY' AND MIN(t.fdi)<51) LIMIT 1""")
    reject("""SELECT c.id FROM dental_changes c LEFT JOIN clinical_conditions f ON f.changeId=c.id
        WHERE c.action NOT IN ('ADD','EDIT','CORRECT','INVALIDATE')
        OR (c.action='INVALIDATE')!=(f.changeId IS NULL)
        OR (c.action='ADD')!=(c.previousId IS NULL) OR c.previousId>=c.id LIMIT 1""")
    validateRecoveredSites()

    // The completion may be on a later exam, but never on another patient or FDI site.
    reject("""SELECT s.id FROM treatment_steps s
        JOIN exam_teeth planned ON planned.id=s.toothId
        JOIN dental_exams origin ON origin.id=planned.examId
        LEFT JOIN clinical_conditions f ON f.changeId=s.performedId
        LEFT JOIN dental_changes c ON c.id=f.changeId
        LEFT JOIN exam_teeth performed ON performed.id=c.toothId
        LEFT JOIN dental_exams visit ON visit.id=performed.examId
        WHERE (s.stage='COMPLETED') != (s.performedId IS NOT NULL) OR s.previousId>=s.id
         OR (s.performedId IS NOT NULL AND
             (f.changeId IS NULL OR visit.patientId!=origin.patientId OR visit.examDate<origin.examDate
              OR planned.fdi!=performed.fdi OR f.recordType!='COMPLETED' OR f.code!=s.code))
        LIMIT 1""")

    // Invoices keep their original immutable procedure revision after a clinical correction.
    reject("""SELECT e.id FROM entries e
        JOIN clinical_conditions f ON e.procedureId=f.changeId
        JOIN dental_changes c ON c.id=f.changeId
        JOIN exam_teeth t ON t.id=c.toothId JOIN dental_exams x ON x.id=t.examId
        WHERE e.kind!='CHARGE' OR e.patientId IS NOT x.patientId OR f.recordType!='COMPLETED' LIMIT 1""")
    reject("""SELECT id FROM entries WHERE (kind='CHARGE' AND patientId IS NULL)
        OR (kind='EXPENSE' AND patientId IS NOT NULL)
        OR (kind='INCOME' AND (invoiceId IS NULL)!=(patientId IS NULL))
        OR (kind!='EXPENSE' AND (imageId IS NOT NULL OR seriesId IS NOT NULL OR cadence!='ONCE')) LIMIT 1""")
    reject("""SELECT p.id FROM entries p LEFT JOIN entries bill ON p.invoiceId=bill.id
        WHERE p.invoiceId IS NOT NULL AND (bill.id IS NULL OR p.kind!='INCOME' OR bill.kind!='CHARGE'
        OR p.patientId IS NULL OR bill.patientId IS NOT p.patientId OR bill.currency!=p.currency
        OR (p.archived=0 AND (bill.archived!=0 OR p.date<bill.date OR p.category!=bill.category))) LIMIT 1""")
    reject("""SELECT bill.id FROM entries bill JOIN entries p ON p.invoiceId=bill.id
        WHERE p.archived=0 GROUP BY bill.id HAVING SUM(p.amount)>bill.amount LIMIT 1""")
    reject("""SELECT e.id FROM entries e LEFT JOIN entry_history h ON h.item_id=e.id
        GROUP BY e.id HAVING COUNT(h.item_revision)!=e.revision OR MAX(h.item_revision)!=e.revision LIMIT 1""")
    reject("""SELECT h.item_id FROM entry_history h JOIN entries e ON h.item_id=e.id
        WHERE e.patientId IS NOT h.item_patientId OR e.invoiceId IS NOT h.item_invoiceId
        OR e.procedureId IS NOT h.item_procedureId OR e.currency!=h.item_currency OR e.kind!=h.item_kind
        OR (h.item_revision=e.revision AND (e.amount!=h.item_amount OR e.archived!=h.item_archived
            OR e.date!=h.item_date OR e.category!=h.item_category OR e.method!=h.item_method
            OR e.description!=h.item_description OR e.supplier!=h.item_supplier OR e.imageId IS NOT h.item_imageId
            OR e.cadence!=h.item_cadence OR e.seriesId IS NOT h.item_seriesId OR e.occurrence!=h.item_occurrence))
        LIMIT 1""")
    query("PRAGMA quick_check(1)").use { check(it.moveToFirst() && it.getString(0) == "ok") }
}
