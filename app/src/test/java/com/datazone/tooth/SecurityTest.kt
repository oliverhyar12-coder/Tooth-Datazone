package com.datazone.tooth

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.core.security.ProtectedDocument
import com.datazone.tooth.core.security.PrivateState
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.domain.*
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.lingala.zip4j.io.inputstream.ZipInputStream
import net.lingala.zip4j.model.enums.AesKeyStrength
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SecurityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun database() = Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build()
    private val profile = PatientInfo("Test Patient", "1998-05-05", phone = "2025550139")

    @Test fun privateStateBindsItsPurposeAndRejectsOversizedOrTruncatedFiles() {
        val dir = context.noBackupFilesDir
        val keys = TestDeviceKeys()
        val first = PrivateState(dir, "qa-rule", keys)
        val other = PrivateState(dir, "qa-times", keys)
        val value = UUID.randomUUID().toString()
        try {
            first.save(value)
            assertEquals(value, first.read())
            val encrypted = java.io.File(dir, "qa-rule").readBytes()
            assertFalse(encrypted.decodeToString().contains(value))
            val wrongFile = java.io.File(dir, "qa-times")
            wrongFile.writeBytes(encrypted)
            assertTrue(runCatching { other.read() }.isFailure)
            wrongFile.writeBytes(encrypted.copyOf(5))
            assertTrue(runCatching { other.read() }.isFailure)
            java.io.RandomAccessFile(wrongFile, "rw").use { it.setLength(9L * 1024 * 1024) }
            assertTrue(runCatching { other.read() }.exceptionOrNull() is IllegalStateException)
            assertEquals(value, first.read())
        } finally {
            first.clear()
            other.clear()
        }
        assertNull(first.read())
    }

    @Test fun exportedDataRequiresPassphraseAndAuthenticatesCiphertext() = runBlocking {
        val phrase = UUID.randomUUID().toString()
        val content = ("Synthetic document " + UUID.randomUUID()).repeat(15).toByteArray()
        val target = ByteArrayOutputStream()
        ProtectedDocument.write(target, "invoice.pdf", phrase) { it.write(content) }
        val archive = target.toByteArray()
        assertFalse(archive.decodeToString().contains("Synthetic document"))
        fun read(password: String, bytes: ByteArray) = ZipInputStream(bytes.inputStream(), password.toCharArray()).use {
            val entry = it.nextEntry
            assertTrue(entry.isEncrypted)
            assertEquals(AesKeyStrength.KEY_STRENGTH_256, entry.aesExtraDataRecord.aesKeyStrength)
            it.readBytes()
        }
        assertArrayEquals(content, read(phrase, archive))
        assertTrue(runCatching { read(UUID.randomUUID().toString(), archive) }.isFailure)
        val corrupted = archive.clone()
        corrupted[82] = (corrupted[82].toInt() xor 1).toByte()
        assertTrue(runCatching { read(phrase, corrupted) }.isFailure)
        assertFalse(ProtectedDocument.accepts("1".repeat(24)))
        assertTrue(runCatching { ProtectedDocument.write(target, "../x", phrase) {} }.isFailure)
    }

    @Test fun verificationIsReadOnlyAndFailedRestoreDoesNotChangeSettings() = runBlocking {
        val pass = UUID.randomUUID().toString()
        val out = ByteArrayOutputStream()
        val clinic = Clinic("Example clinic", "Sample dentist", "2025550171", "Example street")
        database().useDatabase { source ->
            LocalClinicRepository(source).initialize(clinic)
            LocalPatientRepository(source).add(profile)
            val backup = ClinicBackup(source)
            assertTrue(runCatching { backup.export("a".repeat(20), out) }.isFailure)
            assertEquals(0, out.size())
            val digest = backup.export(pass, out)
            val proof = backup.verify(pass, out.toByteArray().inputStream())
            assertEquals(1L, proof.patients)
            assertEquals(digest, proof.digest)
            assertTrue(backup.history(10).first().isEmpty())
            assertEquals(profile.name, source.patients().snapshot(1)!!.name)
        }
        database().useDatabase { destination ->
            val repo = LocalClinicRepository(destination)
            val distinct = clinic.copy(name = "Different test clinic")
            repo.initialize(distinct)
            val backup = ClinicBackup(destination)
            val truncated = out.toByteArray().copyOf(out.size() - 2)
            assertTrue(runCatching { backup.verify(pass, truncated.inputStream()) }.isFailure)
            assertTrue(runCatching { backup.restore(pass, truncated.inputStream()) }.isFailure)
            assertEquals(distinct, repo.observeClinic().first())
            assertEquals(0L, destination.patients().count().first())
            assertTrue(backup.history(10).first().isEmpty())
            backup.restore(pass, out.toByteArray().inputStream())
            assertEquals("RESTORED", backup.history(10).first().single().operation)
            assertEquals(1L, destination.patients().count().first())
        }
    }

    @Test fun preserveNaturalLanguageAndRejectUnsafeControls() = runBlocking {
        assertTrue(profile.copy(name = "مريض تجريبي", notes = "Synthetic line\nSecond line").errors().isEmpty())
        assertTrue(profile.copy(name = "Example\u202Eclinic").errors().containsKey(Field.NAME))
        assertTrue(profile.copy(notes = "Note\u0000after").errors().containsKey(Field.NOTES))
        database().useDatabase { db ->
            val repo = LocalPatientRepository(db)
            assertTrue(runCatching { repo.add(profile.copy(alerts = "Test\u0000alert")) }.isFailure)
            assertEquals(0L, repo.count().first())
        }
    }
}
