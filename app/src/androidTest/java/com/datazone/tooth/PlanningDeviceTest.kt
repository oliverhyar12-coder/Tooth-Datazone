package com.datazone.tooth

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.data.database.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.*
import com.datazone.tooth.domain.chart.Dentition
import com.datazone.tooth.domain.finance.EntryKind
import com.datazone.tooth.domain.finance.Tender
import java.security.SecureRandom
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanningDeviceTest {
    @Test fun encryptedPlanAndRecallReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "plan-${UUID.randomUUID()}.db"
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        val today = LocalDate.now()
        fun open() = Room.databaseBuilder(context, ToothDatabase::class.java, file)
            .openHelperFactory(encryptedStorage(key.copyOf())).build()
        try {
            open().useDatabase { db ->
                LocalClinicRepository(db).initialize(Clinic("Example", "Test Dentist", "2025550198", "Test Road"))
                LocalPatientRepository(db).add(PatientInfo("Fictional Example", "1990-01-03", phone = "2025550181"))
                val chart = LocalDentalRepository(db)
                chart.create(1, today, Dentition.PERMANENT, "")
                val exam = chart.exams(1).first().single()
                val repo = FinanceRepository(db)
                val group = repo.planning.create(exam, listOf(PlannedSite(16, estimate = "100"),
                    PlannedSite(26, estimate = "80")), Tender.USD, today.toString())
                assertEquals(18000L, repo.planning.estimate(1, group).total)
                assertTrue(repo.invoices(1, Tender.USD).first().isEmpty())
                repo.care.advance(1, group, Stage.COMPLETED, "", exam)
                val procedure = repo.procedures(1).single()
                assertEquals(16, procedure.fdi)
                val charge = Entry(kind = EntryKind.CHARGE, currency = Tender.USD, amount = 10000, category = "Filling",
                    date = today.toString(), patientId = 1, procedureId = procedure.changeId)
                repo.save(charge, 2500)
                assertTrue(runCatching { repo.save(charge, 2500) }.isFailure)
                repo.planning.recall(1, RecallReason.POST_OP, today.toString(), "")
            }
            open().useDatabase { db ->
                val repo = FinanceRepository(db)
                assertEquals(7500L, repo.invoices(1, Tender.USD).first().single().remaining)
                assertEquals(26, repo.care.pending(1).first().single().fdi)
                assertEquals(16, repo.procedures(1).single().fdi)
                assertEquals(1, repo.planning.groups(1).first().single().completed)
                assertEquals(setOf("PLAN", "RECALL"), repo.planning.due(today).first().map { it.source }.toSet())
            }
        } finally {
            key.fill(0)
            context.deleteDatabase(file)
        }
    }
}
