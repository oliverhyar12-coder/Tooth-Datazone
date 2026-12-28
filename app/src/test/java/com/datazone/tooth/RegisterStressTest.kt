package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.domain.*
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RegisterStressTest {
    @Test fun tenThousandPatientsAcrossFourOrdersAndReopen() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "synthetic-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, ToothDatabase::class.java, name).build()
        try {
            open().useDatabase { seedRegister(it, 10_000) }
            open().useDatabase { db ->
                checkRegister(db, true)
                val repo = LocalPatientRepository(db)
                val first = repo.patients(PatientQuery()).first()
                val next = PatientQuery(after = first.last().cursor(SortOrder.NEWEST))
                val second = repo.patients(next).first()
                repo.setArchived(first.last().id, true)
                assertEquals(second, repo.patients(next).first())
                repo.setArchived(first.last().id, false)
                suspend fun measure(label: String, query: PatientQuery) {
                    val times = mutableListOf<Long>()
                    repeat(24) { n ->
                        val start = System.nanoTime()
                        assertTrue(repo.patients(query).first().isNotEmpty())
                        if (n >= 3) times.add((System.nanoTime() - start) / 1000)
                    }
                    // Aggregate durations only. CI must never emit identifiers or patient details.
                    println("Register benchmark $label median_us=" + times.sorted()[10])
                }
                measure("first50", PatientQuery())
                measure("next50", next)
                measure("exactID", PatientQuery("TD-009999"))
                measure("infix", PatientQuery("ample 499"))
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
