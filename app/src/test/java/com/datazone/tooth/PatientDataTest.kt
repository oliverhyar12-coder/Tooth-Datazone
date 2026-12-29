package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.data.repository.PatientSortStore
import com.datazone.tooth.domain.*
import java.time.YearMonth
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PatientDataTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val info = PatientInfo("Taylor Example", "1980-06-15", phone = "202-555-0123", email = "test@example.org")
    private fun database() = Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build()

    @Test fun upgradeUsesOriginalExportAndPreservesExistingData() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V1")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV2PreservesMedicalHistoryAndPersistsChart() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V2")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV8RetainsAttachmentsAlertsAndPlans() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V8")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV7RetainsAttachmentsAlertsAndPlans() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V7")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV6RetainsAttachmentsAlertsAndPlans() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V6")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV5RetainsAttachmentsAlertsAndPlans() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V5")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV4PreservesVisitsCurrencyAndLedger() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V4")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun upgradeV3PreservesChartAndPersistsPayments() = runBlocking {
        val schema = checkNotNull(javaClass.getResourceAsStream("/$SCHEMA_V3")).bufferedReader().use { it.readText() }
        verifyUpgrade(context, schema, FrameworkSQLiteOpenHelperFactory())
    }

    @Test fun matchingIncludesArchivedRecordsAndRequiresExplicitReview() = runBlocking {
        database().useDatabase { db ->
            val patients = LocalPatientRepository(db)
            val first = patients.add(info)
            patients.setArchived(first, true)
            val duplicate = info.copy(name = " TAYLOR    example ", phone = "(202) 555 0123", email = "TEST@example.org")
            val warning = runCatching { patients.add(duplicate) }.exceptionOrNull() as PotentialDuplicates
            assertEquals(MatchReason.entries.toSet(), warning.matches.single().reasons)
            assertTrue(warning.matches.single().patient.archived)
            assertEquals(1L, patients.count().first())
            val family = duplicate.copy(name = "Other Example", email = "")
            val phoneOnly = runCatching { patients.add(family) }.exceptionOrNull() as PotentialDuplicates
            assertEquals(setOf(MatchReason.PHONE), phoneOnly.matches.single().reasons)
            val second = patients.add(family, reviewed = setOf(first))
            assertTrue(runCatching { patients.add(duplicate, setOf(first)) }.exceptionOrNull() is PotentialDuplicates)
            val emailOnly = family.copy(phone = "2025550199", name = "Third Person", email = duplicate.email)
            val edit = runCatching { patients.edit(second, emailOnly) }.exceptionOrNull() as PotentialDuplicates
            assertEquals(setOf(MatchReason.EMAIL), edit.matches.single().reasons)
            assertEquals(family.normalized(), patients.find(second).first()!!.info)
            patients.edit(second, emailOnly, setOf(first))
            assertEquals(emailOnly, patients.find(second).first()!!.info)
        }
    }

    @Test fun shortNameQueriesDoNotReturnEveryIdAndLegacyIdentityStillMatches() = runBlocking {
        database().useDatabase { db ->
            val repo = LocalPatientRepository(db)
            val first = repo.add(info.copy(name = "Taylor   Example", email = ""))
            val second = repo.add(info.copy(name = "Élodie", email = "", phone = "2025550106"))
            val old = db.patients().snapshot(first)!!
            db.patients().update(old.copy(nameKey = old.name.searchKey()))
            suspend fun search(text: String) = repo.patients(PatientQuery(text)).first().map { it.id }
            assertEquals(listOf(first), search("T"))
            assertEquals(listOf(second), search("d"))
            assertEquals(listOf(second), search("TD-000002"))
            assertTrue(search("-").isEmpty())
            for ((name, id) in listOf("TAYLOR EXAMPLE" to first, "ÉLODIE" to second)) {
                val warning = runCatching {
                    repo.add(info.copy(name = name, phone = "2025550119", email = ""))
                }.exceptionOrNull() as PotentialDuplicates
                assertEquals(id, warning.matches.single().patient.id)
                assertEquals(setOf(MatchReason.IDENTITY), warning.matches.single().reasons)
            }
        }
    }

    @Test fun concurrentRegistrationsAreCheckedInsideTheWriteTransaction() = runBlocking {
        database().useDatabase { db ->
            val repo = LocalPatientRepository(db)
            val results = List(2) { async { runCatching { repo.add(info) } } }.awaitAll()
            assertEquals(1, results.count { it.isSuccess })
            assertEquals(1, results.count { it.exceptionOrNull() is PotentialDuplicates })
            assertEquals(1L, repo.count().first())
        }
    }

    @Test fun editPreservesDatesRejectsStaleChangesAndRecentUsesRegistrationOrder() = runBlocking {
        database().useDatabase { db ->
            val repo = LocalPatientRepository(db)
            val month = YearMonth.now()
            assertEquals(PatientStats(0, 0, 0), repo.stats(month).first())
            val id = repo.add(info)
            val original = repo.find(id).first()!!
            val ids = (0..4).map {
                repo.add(info.copy(name = "Fictional $it", phone = "202555013$it", email = ""))
            }
            repo.edit(id, info.copy(allergies = "Example"), expectedModifiedAt = original.modifiedAt)
            val changed = repo.find(id).first()!!
            assertTrue(changed.modifiedAt > original.modifiedAt)
            assertEquals(original.registered, changed.registered)
            assertEquals(ids.reversed(), repo.recent().first().map { it.id })
            assertTrue(runCatching {
                repo.edit(id, info, expectedModifiedAt = original.modifiedAt)
            }.exceptionOrNull() is StalePatient)
            assertTrue(runCatching {
                repo.setArchived(id, true, original.modifiedAt)
            }.exceptionOrNull() is StalePatient)
            assertFalse(repo.find(id).first()!!.archived)
            repo.setArchived(id, true, changed.modifiedAt)
            assertTrue(runCatching { repo.edit(id, info) }.exceptionOrNull() is StalePatient)
            assertEquals(PatientStats(5, 1, 6), repo.stats(month).first())
            repo.setArchived(id, false)
            assertEquals(PatientStats(6, 0, 6), repo.stats(month).first())
            assertEquals(changed.info, repo.find(id).first()!!.info)
            assertEquals(id, repo.patients(PatientQuery(order = SortOrder.UPDATED)).first().first().id)
        }
    }

    @Test fun directoryOrderPersistsInDataStore() = runBlocking {
        val store = PatientSortStore(context)
        store.write(SortOrder.NAME)
        assertEquals(SortOrder.NAME, PatientSortStore(context).read())
    }
}
