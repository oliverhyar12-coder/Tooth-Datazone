package com.datazone.tooth.data.database

import androidx.room.*
import com.datazone.tooth.domain.finance.Tender
import kotlinx.coroutines.flow.Flow

enum class Severity { ROUTINE, CAUTION, CRITICAL }
enum class Priority { ROUTINE, SOON, URGENT }
enum class Phase { BEFORE, DURING, AFTER }

@Entity(tableName = "medical_reviews", indices = [Index("patientId", "id")],
    foreignKeys = [ForeignKey(PatientEntity::class, ["id"], ["patientId"])])
data class MedicalReview(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long, val patientVersion: Long, val noAllergies: Boolean,
    val severity: Severity, val reviewDue: String, val acknowledged: Boolean,
    val recordedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "plan_details", indices = [Index("planId", "id")],
    foreignKeys = [ForeignKey(TreatmentStep::class, ["id"], ["planId"])])
data class PlanDetail(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long, val priority: Priority, val description: String,
    val currency: Tender, val estimate: Long?, val actual: Long?,
    val starts: String?, val expected: String?, val recordedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "plan_sessions", indices = [Index("planId", "id")],
    foreignKeys = [ForeignKey(TreatmentStep::class, ["id"], ["planId"])])
data class PlanSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long, val date: String, val notes: String, val recordedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "clinical_photos", indices = [Index("planId"), Index("phase")],
    foreignKeys = [ForeignKey(ClinicalFile::class, ["id"], ["fileId"]),
        ForeignKey(TreatmentStep::class, ["id"], ["planId"])])
data class ClinicalPhoto(
    @PrimaryKey val fileId: Long, val phase: Phase, val date: String,
    val planId: Long?, val fdi: Int?, val notes: String,
)

@Entity(tableName = "photo_marks", indices = [Index("fileId", "id")],
    foreignKeys = [ForeignKey(ClinicalPhoto::class, ["fileId"], ["fileId"])])
data class PhotoMark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val fileId: Long,
    val xPermille: Int, val yPermille: Int, val notes: String,
    val recordedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "prescriptions", indices = [Index("patientId", "id"), Index("reference", unique = true)],
    foreignKeys = [ForeignKey(PatientEntity::class, ["id"], ["patientId"])])
data class Prescription(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val patientId: Long, val reference: String, val date: String,
    val patientName: String, val birthDate: String, val clinicName: String, val dentist: String,
    val phone: String, val address: String, val credentials: String, val instructions: String,
    val recordedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "medicines", indices = [Index("rxId")],
    foreignKeys = [ForeignKey(Prescription::class, ["id"], ["rxId"])])
data class Medicine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val rxId: Long = 0,
    val medication: String = "", val dosage: String = "", val frequency: String = "", val duration: String = "",
)

@Entity(tableName = "invoice_lines", indices = [Index("invoiceId")],
    foreignKeys = [ForeignKey(Entry::class, ["id"], ["invoiceId"])])
data class InvoiceLine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val invoiceId: Long = 0,
    val procedure: String, val quantity: Int, val price: Long, val discount: Long, val tax: Long,
)

data class GalleryItem(@Embedded val photo: ClinicalPhoto, val archived: Boolean)

@Entity(tableName = "payment_exchange",
    foreignKeys = [ForeignKey(Entry::class, ["id"], ["paymentId"])])
data class PaymentExchange(@PrimaryKey val paymentId: Long, val original: Long, val lbpPerUsd: String)

@Dao
interface ClinicalDao {
    @Insert suspend fun insert(row: PaymentExchange)
    @Query("SELECT * FROM payment_exchange WHERE paymentId=:id")
    fun exchange(id: Long): Flow<PaymentExchange?>

    @Insert suspend fun insert(row: MedicalReview)
    @Insert suspend fun insert(row: PlanDetail)
    @Insert suspend fun insert(row: PlanSession)
    @Insert suspend fun insert(row: ClinicalPhoto)
    @Insert suspend fun insert(row: PhotoMark)
    @Insert suspend fun insert(row: Prescription): Long
    @Insert suspend fun insert(row: Medicine)
    @Insert suspend fun insert(row: InvoiceLine)

    @Query("SELECT * FROM medical_reviews WHERE patientId=:patient ORDER BY id DESC LIMIT 1")
    fun review(patient: Long): Flow<MedicalReview?>

    @Query("SELECT * FROM plan_details WHERE planId=:plan ORDER BY id DESC LIMIT 1")
    fun detail(plan: Long): Flow<PlanDetail?>

    @Query("SELECT * FROM plan_sessions WHERE planId=:plan ORDER BY id DESC LIMIT :limit")
    fun sessions(plan: Long, limit: Int): Flow<List<PlanSession>>

    @Query("""SELECT p.*, f.archived FROM clinical_photos p JOIN clinical_files f ON p.fileId=f.id
        WHERE f.patientId=:patient AND f.archived=:archived AND (:plan IS NULL OR p.planId=:plan)
        ORDER BY f.id DESC LIMIT :limit OFFSET :offset""")
    fun photos(patient: Long, archived: Boolean, plan: Long?, limit: Int, offset: Int): Flow<List<GalleryItem>>

    @Query("SELECT * FROM photo_marks WHERE fileId=:file ORDER BY id")
    fun marks(file: Long): Flow<List<PhotoMark>>

    @Query("SELECT * FROM prescriptions WHERE patientId=:patient ORDER BY id DESC LIMIT :limit")
    fun history(patient: Long, limit: Int): Flow<List<Prescription>>

    @Query("SELECT * FROM prescriptions WHERE patientId=:patient AND id=:id")
    suspend fun prescription(patient: Long, id: Long): Prescription?

    @Query("SELECT * FROM medicines WHERE rxId=:id ORDER BY id")
    suspend fun medicines(id: Long): List<Medicine>

    @Query("SELECT * FROM invoice_lines WHERE invoiceId=:id ORDER BY id")
    suspend fun lines(id: Long): List<InvoiceLine>

    @Query("SELECT * FROM entries WHERE invoiceId=:id AND archived=0 ORDER BY id")
    suspend fun payments(id: Long): List<Entry>
}
