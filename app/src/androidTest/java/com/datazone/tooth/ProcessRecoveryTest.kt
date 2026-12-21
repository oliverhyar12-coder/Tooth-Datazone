package com.datazone.tooth

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Base64
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.core.security.PrivateState
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalPatientRepository
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt in only on a disposable airplane-mode emulator with an initialized synthetic vault.
 * scripts/check-process-recovery.sh stops the process after an uncommitted write.
 * This fixture never opens or deletes the installed clinic database.
 */
@RunWith(AndroidJUnit4::class)
class ProcessRecoveryTest {
    @Test fun recoverInterruptedTransaction() = runBlocking(Dispatchers.IO) {
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("interruptFixture")
        assumeTrue(phase == "prepare" || phase == "check")
        val id = requireNotNull(args.getString("runId"))
        require(id.matches(Regex("[0-9a-f]{32}")))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        System.loadLibrary("sqlcipher")
        val name = "qa-$id.db"
        val marker = File(context.filesDir, "qa-$id.ready")
        val state = PrivateState(context, "qa-$id.secret")
        val secret = if (phase == "prepare") {
            check(!context.getDatabasePath(name).exists() && !state.exists())
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                state.save(Base64.encodeToString(it, Base64.NO_WRAP))
            }
        } else Base64.decode(checkNotNull(state.read()), Base64.NO_WRAP)
        try {
            Room.databaseBuilder(context, ToothDatabase::class.java, name)
                .openHelperFactory(SupportOpenHelperFactory(secret)).build().useDatabase { db ->
                    if (phase == "prepare") {
                        seedRegister(db, 10000)
                        checkRegister(db, fullScan = false)
                        db.withTransaction {
                            db.openHelper.writableDatabase.execSQL("UPDATE patients SET archived=1")
                            check(db.patients().find(1).first()!!.archived)
                            check(marker.createNewFile())
                            delay(120000)
                            error("Expected process interruption")
                        }
                    } else {
                        check(marker.exists())
                        val repo = LocalPatientRepository(db)
                        assertEquals(10_000L, repo.count().first())
                        assertEquals(10_000L, repo.stats(java.time.YearMonth.now()).first().active)
                        assertFalse(repo.find(1).first()!!.archived)
                        db.openHelper.readableDatabase.query("PRAGMA quick_check").use {
                            assertTrue(it.moveToFirst())
                            assertEquals("ok", it.getString(0))
                        }
                    }
                }
        } finally {
            secret.fill(0)
            if (phase == "check") {
                state.clear()
                marker.delete()
                context.deleteDatabase(name)
            }
        }
        Unit
    }
}
