package com.datazone.tooth

import androidx.room.withTransaction
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.domain.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*

/** Disposable database only. Use deterministic ties on name, date and modification time. */
suspend fun seedRegister(db: ToothDatabase, size: Int) = db.withTransaction {
    check(db.patients().count().first() == 0L && size in 1..10_000)
    db.openHelper.writableDatabase.execSQL("""
        WITH RECURSIVE ids(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM ids WHERE i<?)
        INSERT INTO patients(id,name,nameKey,birthDate,gender,phone,phoneDigits,email,emailKey,address,
            emergencyContact,notes,registered,archived,createdAt,modifiedAt)
        SELECT i,'Example ' || (i%500),'example ' || (i%500),'1990-01-01','UNSPECIFIED',
            printf('20255%05d',i),printf('20255%05d',i),i||'@example.org',i||'@example.org','','','',
            date('2022-01-01','+'||(i%300)||' days'),0,i,i%50 FROM ids
    """, arrayOf(size))
}

suspend fun checkRegister(db: ToothDatabase, fullScan: Boolean) {
    val repo = LocalPatientRepository(db)
    assertEquals(10_000L, repo.count().first())
    suspend fun page(query: PatientQuery) = repo.patients(query).first()
    assertEquals(9999L, page(PatientQuery("TD-009999")).single().id)
    assertEquals(9977L, page(PatientQuery("9977@EXAMPLE.org")).single().id)
    assertEquals(8728L, page(PatientQuery("202-550-8728")).single().id)
    assertTrue(page(PatientQuery("%_")).isEmpty())
    for (order in SortOrder.entries) {
        val ids = mutableSetOf<Long>()
        var query = PatientQuery(order = order)
        repeat(if (fullScan) 200 else 2) {
            val rows = page(query)
            assertEquals(50, rows.size)
            rows.forEach { assertTrue(ids.add(it.id)) }
            query = query.copy(after = rows.last().cursor(order))
        }
        if (fullScan) {
            assertEquals(10_000, ids.size)
            assertTrue(page(query).isEmpty())
        }
    }
}
