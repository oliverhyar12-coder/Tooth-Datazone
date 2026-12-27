package com.datazone.tooth.data.database

import androidx.room.*
import com.datazone.tooth.domain.finance.*

@Entity(tableName = "receipts")
data class ReceiptImage(@PrimaryKey(autoGenerate = true) val id: Long = 0, val jpeg: ByteArray)

@Entity(tableName = "expense_categories")
data class ExpenseCategory(@PrimaryKey val key: String, val name: String)

@Entity(tableName = "finance_preferences")
data class FinancePreferences(@PrimaryKey val id: Int = 1, val currency: Tender)

@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(PatientEntity::class, ["id"], ["patientId"]),
        ForeignKey(Entry::class, ["id"], ["invoiceId"]),
        ForeignKey(Entry::class, ["id"], ["seriesId"]),
        ForeignKey(ClinicalConditionEntity::class, ["changeId"], ["procedureId"]),
        ForeignKey(ReceiptImage::class, ["id"], ["imageId"]),
    ],
    indices = [
        Index("currency", "archived", "date", "id"), Index("patientId", "currency", "date"),
        Index("invoiceId", "archived"), Index("procedureId"), Index("imageId"),
        Index("seriesId", "occurrence", unique = true), Index("cadence", "archived"),
    ],
)
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: EntryKind,
    val currency: Tender,
    val amount: Long,
    val date: String,
    val category: String,
    val method: Method = Method.CASH,
    val description: String = "",
    val supplier: String = "",
    val patientId: Long? = null,
    val invoiceId: Long? = null,
    val procedureId: Long? = null,
    val imageId: Long? = null,
    val cadence: Cadence = Cadence.ONCE,
    val seriesId: Long? = null,
    val occurrence: Long = 0,
    val archived: Boolean = false,
    val revision: Int = 1,
)

@Entity(
    tableName = "entry_history",
    primaryKeys = ["item_id", "item_revision"],
    foreignKeys = [
        ForeignKey(Entry::class, ["id"], ["item_id"]),
        ForeignKey(ReceiptImage::class, ["id"], ["item_imageId"]),
    ],
    indices = [Index("item_imageId")],
)
data class EntryVersion(@Embedded(prefix = "item_") val item: Entry, val action: String, val timestamp: Long)

@Entity(
    tableName = "appointments",
    foreignKeys = [ForeignKey(PatientEntity::class, ["id"], ["patientId"])],
    indices = [Index("date", "start"), Index("patientId", "date"), Index("status", "date", "start")],
)
data class Visit(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long,
    val date: String,
    val start: Int,
    val duration: Int,
    val reason: String,
    val status: VisitStatus = VisitStatus.BOOKED,
    val revision: Int = 1,
)

data class Booking(@Embedded val visit: Visit, val name: String, val archived: Boolean)
data class LedgerRow(@Embedded val entry: Entry, val patient: String?, val paid: Long) {
    val remaining get() = entry.amount - paid
    val status get() = when {
        entry.archived -> "Archived"
        remaining == 0L -> "Paid"
        paid == 0L -> "Unpaid"
        else -> "Partial"
    }
}

data class Debt(val patientId: Long, val name: String, val due: Long, val archived: Boolean)
data class Procedure(val changeId: Long, val fdi: Int, val code: com.datazone.tooth.domain.chart.Condition, val examDate: String)
data class Recurring(@Embedded val entry: Entry, val next: Long)
data class VisitCounts(val today: Int, val upcoming: Int)
data class CalendarCounts(val today: Int, val upcoming: Int, val completed: Int)
