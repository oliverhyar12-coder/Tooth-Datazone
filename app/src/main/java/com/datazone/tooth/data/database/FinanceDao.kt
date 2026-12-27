package com.datazone.tooth.data.database

import androidx.room.*
import com.datazone.tooth.domain.finance.*
import kotlinx.coroutines.flow.Flow

private const val PAID = """COALESCE((SELECT SUM(i.amount) FROM entries i
    WHERE i.invoiceId=e.id AND i.archived=0),0)"""
private const val LEDGER = "SELECT e.*, p.name AS patient, " + PAID + """ AS paid FROM entries e
    LEFT JOIN patients p ON e.patientId=p.id """
private const val ACTIVE_PROCEDURES = """
    FROM clinical_conditions f
    JOIN dental_changes c ON c.id=f.changeId
    JOIN exam_teeth t ON t.id=c.toothId
    JOIN dental_exams x ON x.id=t.examId
    LEFT JOIN dental_changes successor ON successor.previousId=c.id
    WHERE successor.id IS NULL AND f.recordType='COMPLETED' """
private const val BOOKINGS = "SELECT a.*, p.name, p.archived FROM appointments a JOIN patients p ON p.id=a.patientId "
private const val DEBTS = "SELECT IFNULL(e.patientId,0) AS patientId, p.name, SUM(e.amount - " + PAID + """) AS due, p.archived FROM entries e
    JOIN patients p ON e.patientId=p.id
    WHERE e.kind='CHARGE' AND e.archived=0 AND e.currency=:currency
    GROUP BY e.patientId HAVING due > 0 ORDER BY 3 DESC, p.name, e.patientId """

@Dao
interface FinanceDao {
    @Query("SELECT currency FROM finance_preferences WHERE id=1")
    fun currency(): Flow<Tender?>
    @Upsert suspend fun preference(value: FinancePreferences)

    @Query("SELECT name FROM expense_categories ORDER BY name COLLATE NOCASE")
    fun categories(): Flow<List<String>>
    @Insert suspend fun addCategory(value: ExpenseCategory)
    @Query("SELECT EXISTS(SELECT 1 FROM expense_categories WHERE `key`=:key)")
    suspend fun categoryKeyExists(key: String): Boolean
    @Query("SELECT EXISTS(SELECT 1 FROM expense_categories WHERE name=:name)")
    suspend fun knownCategory(name: String): Boolean

    @Insert suspend fun insert(entry: Entry): Long
    @Update suspend fun update(entry: Entry): Int
    @Insert suspend fun log(version: EntryVersion)
    @Insert suspend fun attach(image: ReceiptImage): Long
    @Query("SELECT jpeg FROM receipts WHERE id=:id")
    suspend fun receipt(id: Long): ByteArray
    @Query("SELECT * FROM entry_history WHERE item_id=:id ORDER BY item_revision DESC")
    fun history(id: Long): Flow<List<EntryVersion>>

    @Query("""
        SELECT id FROM entries
        WHERE invoiceId=:invoice AND id!=:exclude AND archived=0 AND kind='INCOME'
          AND amount=:amount AND date=:date AND method=:method AND description=:description
        ORDER BY id DESC LIMIT 1
    """)
    suspend fun matchingPayment(invoice: Long, exclude: Long, amount: Long, date: String, method: Method, description: String): Long?

    @Query(LEDGER + "WHERE e.id=:id")
    suspend fun row(id: Long): LedgerRow?
    // A correction keeps the same billing identity, even when the invoice references an older revision.
    @Query("""
        WITH RECURSIVE
        earlier(id) AS (
            SELECT :procedure
            UNION SELECT c.previousId FROM dental_changes c JOIN earlier e ON c.id=e.id WHERE c.previousId IS NOT NULL
        ),
        later(id) AS (
            SELECT :procedure
            UNION SELECT c.id FROM dental_changes c JOIN later l ON c.previousId=l.id
        )
        SELECT EXISTS(SELECT 1 FROM entries
            WHERE kind='CHARGE' AND archived=0 AND id!=:id
            AND procedureId IN (SELECT id FROM earlier UNION SELECT id FROM later))
    """)
    suspend fun billed(procedure: Long, id: Long): Boolean

    @Query(LEDGER + """
        WHERE e.currency=:currency AND e.archived=:archive AND (:kind IS NULL OR e.kind=:kind)
        AND e.date BETWEEN :start AND :end AND (:patient IS NULL OR e.patientId=:patient)
        AND (:category='' OR e.category=:category)
        AND (:search='' OR instr(lower(e.description || ' ' || e.category || ' ' || e.supplier || ' ' ||
            IFNULL(p.name,'') || ' ' || e.method || ' ' || e.id || ' ' || IFNULL(e.invoiceId,'')), lower(:search))>0)
        ORDER BY e.date DESC, e.id DESC LIMIT :limit""")
    fun rows(currency: Tender, archive: Boolean, kind: EntryKind?, patient: Long?, start: String,
        end: String, category: String, search: String, limit: Int): Flow<List<LedgerRow>>

    @Query(LEDGER + """WHERE e.kind='CHARGE' AND e.archived=0 AND e.patientId=:patient
        AND e.currency=:currency ORDER BY e.date DESC, e.id DESC""")
    fun invoices(patient: Long, currency: Tender): Flow<List<LedgerRow>>

    @Query(LEDGER + """WHERE e.currency=:currency AND e.archived=0 AND e.date BETWEEN :start AND :end
        ORDER BY e.date, e.id""")
    suspend fun exportRows(currency: Tender, start: String, end: String): List<LedgerRow>

    @Query("""SELECT date, category,
        SUM(CASE WHEN kind='INCOME' THEN amount ELSE 0 END) AS income,
        SUM(CASE WHEN kind='EXPENSE' THEN amount ELSE 0 END) AS expense
        FROM entries WHERE archived=0 AND kind!='CHARGE' AND currency=:currency AND date BETWEEN :start AND :end
        GROUP BY date, category ORDER BY date""")
    fun totals(currency: Tender, start: String, end: String): Flow<List<Subtotal>>

    // Same per-invoice arithmetic as printed statements. The dashboard needs no
    // patient names, sorting, or in-memory list of every outstanding balance.
    @Query("SELECT COALESCE(SUM(e.amount - " + PAID + "),0) FROM entries e " +
        "WHERE e.kind='CHARGE' AND e.archived=0 AND e.currency=:currency")
    fun outstanding(currency: Tender): Flow<Long>

    @Query(DEBTS + "LIMIT :limit OFFSET :offset")
    fun debts(currency: Tender, limit: Int, offset: Int): Flow<List<Debt>>
    @Query(DEBTS)
    suspend fun balances(currency: Tender): List<Debt>

    @Query("""SELECT e.*, COALESCE((SELECT MAX(i.occurrence) FROM entries i WHERE i.seriesId=e.id),0)+1 AS next
        FROM entries e WHERE e.cadence!='ONCE' AND e.archived=0 AND e.currency=:currency""")
    fun recurring(currency: Tender): Flow<List<Recurring>>

    @Query("SELECT COALESCE(MAX(occurrence),0)+1 FROM entries WHERE seriesId=:series")
    suspend fun nextIndex(series: Long): Long

    @Query("SELECT c.id as changeId, t.fdi, f.code, x.examDate " + ACTIVE_PROCEDURES +
        "AND x.patientId=:patient ORDER BY x.examDate DESC, c.id DESC")
    suspend fun procedures(patient: Long): List<Procedure>

    @Query("SELECT (SELECT COUNT(*) FROM appointments WHERE date=:date AND status!='CANCELLED') AS today, " +
        "(SELECT COUNT(*) FROM appointments WHERE status='BOOKED' AND (date>:date OR (date=:date AND start>=:minute))) AS upcoming")
    fun visitCounts(date: String, minute: Int): Flow<VisitCounts>

    @Query("SELECT COUNT(*) " + ACTIVE_PROCEDURES)
    fun completed(): Flow<Int>

    @Query("SELECT EXISTS(SELECT 1 " + ACTIVE_PROCEDURES + "AND x.patientId=:patient AND c.id=:procedure)")
    suspend fun activeProcedure(patient: Long, procedure: Long): Boolean

    @Query(BOOKINGS + "WHERE a.date=:date ORDER BY a.start, a.id")
    fun schedule(date: String): Flow<List<Booking>>
    @Query(BOOKINGS + """WHERE a.status='BOOKED' AND (a.date>:date OR (a.date=:date AND a.start>=:minute))
        ORDER BY a.date, a.start LIMIT :limit""")
    fun upcoming(date: String, minute: Int, limit: Int): Flow<List<Booking>>
    @Query(BOOKINGS + "WHERE a.patientId=:patient ORDER BY a.date DESC, a.start DESC")
    fun visits(patient: Long): Flow<List<Booking>>
    @Query("""SELECT EXISTS(SELECT 1 FROM appointments WHERE id!=:ignore AND date=:date AND status IN ('BOOKED','ATTENDED')
        AND start<:end AND start+duration>:start)""")
    suspend fun overlaps(ignore: Long, date: String, start: Int, end: Int): Boolean
    @Query("SELECT * FROM appointments WHERE id=:id")
    suspend fun visit(id: Long): Visit?
    @Insert suspend fun book(value: Visit): Long
    @Update suspend fun reschedule(value: Visit): Int
}
