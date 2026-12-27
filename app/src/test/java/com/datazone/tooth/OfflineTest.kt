package com.datazone.tooth

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.core.security.CredentialVault
import com.datazone.tooth.core.security.DeviceKeys
import com.datazone.tooth.core.security.PinRejected
import com.datazone.tooth.core.security.randomBytes
import com.datazone.tooth.data.database.DatabaseFactory
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.SessionGateway
import com.datazone.tooth.data.repository.PatientSortStore
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import java.io.File
import java.time.Duration
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** The Android device suite covers the two adapters replaced here. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OfflineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val keys = TestDeviceKeys()
    private val clinic = Clinic("Fictional Clinic", "Alex Example", "2025550101", "10 Example Lane")
    private val pin = "742619"
    private val profile = PatientInfo("Zoë Sample", "2001-05-22", Gender.FEMALE, "+1 202-555-0102")
    private val database = object : DatabaseFactory {
        override fun exists() = context.getDatabasePath(ToothDatabase.NAME).exists()
        override fun build(secret: ByteArray) =
            Room.databaseBuilder(context, ToothDatabase::class.java, ToothDatabase.NAME).build()
    }

    private fun gateway() = SessionGateway(database, CredentialVault(context, keys))

    @Test fun biometricOnlySetupAndOptionalPinKeepOneUnlockMethod() = runBlocking {
        val gateway = gateway()
        val vault = gateway.vault
        gateway.setupBiometric(clinic, vault.prepareSetup()).use {
            assertFalse(vault.status()!!.hasPin)
            assertTrue(runCatching { vault.disableBiometric() }.isFailure)
            it.addPin(vault, pin)
        }
        gateway.login(pin).use { it.removePin(vault, vault.preparePinRemoval(pin)) }
        assertFalse(vault.status()!!.hasPin)
        assertTrue(runCatching { gateway.login(pin) }.isFailure)
        gateway.login(vault.prepareBiometric(false)).use {
            assertEquals(clinic, it.clinic.observeClinic().first())
        }
    }

    @Test fun biometricFailureOrAbandonedConfirmationPreservesThePin() = runBlocking {
        val gateway = gateway()
        val vault = gateway.vault
        gateway.setup(clinic, pin).use { session ->
            session.enableBiometric(vault, vault.prepareBiometric(true))
            assertThrows(PinRejected::class.java) { vault.preparePinRemoval("398176") }
            vault.preparePinRemoval(pin) // Dismiss the prompt without completing it.
            assertTrue(vault.status()!!.hasPin)
            keys.replaceBiometricKey()
            val changed = vault.preparePinRemoval(pin)
            assertThrows(java.security.GeneralSecurityException::class.java) { session.removePin(vault, changed) }
            assertTrue(vault.status()!!.hasPin)
        }
        gateway.login(pin).use { assertEquals(clinic, it.clinic.observeClinic().first()) }
    }

    @Test fun closedSessionCannotBindAWipedDatabaseSecret() = runBlocking {
        val gateway = gateway()
        val vault = gateway.vault
        val closed = gateway.setupBiometric(clinic, vault.prepareSetup())
        closed.close()
        assertThrows(IllegalStateException::class.java) { closed.addPin(vault, pin) }
        assertFalse(vault.status()!!.hasPin)
        gateway.login(vault.prepareBiometric(false)).use { it.addPin(vault, pin) }
        val second = gateway.login(pin)
        val removal = vault.preparePinRemoval(pin)
        second.close()
        assertThrows(IllegalStateException::class.java) { second.removePin(vault, removal) }
        vault.disableBiometric()
        val enrollment = vault.prepareBiometric(true)
        assertThrows(IllegalStateException::class.java) { second.enableBiometric(vault, enrollment) }
        assertFalse(vault.status()!!.biometric)
        gateway.login(pin).use { assertEquals(clinic, it.clinic.observeClinic().first()) }
    }

    @Test fun offlineWorkflowPersistsAcrossReopening() = runBlocking {
        assertNull(gateway().status())
        val id = gateway().setup(clinic, pin).use { session ->
            val patients = session.patients
            assertEquals(0L, patients.count().first())
            val id = patients.add(profile)
            patients.add(profile.copy(name = "Alex Example", phone = "2025550103"))
            suspend fun search(q: String) = patients.patients(PatientQuery(q)).first().map { it.id }
            assertEquals(listOf(id), search("ZOË"))
            assertEquals(listOf(id), search("555 0102"))
            assertEquals(listOf(id), search(patientNumber(id)))
            assertTrue(search("%_").isEmpty())
            assertEquals(id, patients.patients(PatientQuery(order = SortOrder.NAME)).first().last().id)
            val original = patients.find(id).first()!!
            patients.edit(id, profile.copy(name = "Updated Example", notes = "Imaginary notes"))
            assertEquals(original.registered, patients.find(id).first()!!.registered)
            assertTrue(search("zoë").isEmpty())
            patients.setArchived(id, true)
            assertTrue(search("updated").isEmpty())
            assertEquals(id, patients.patients(PatientQuery(archived = true)).first().single().id)
            session.clinic.updatePreferences(Preferences(ThemeMode.DARK, 2))
            id
        }
        gateway().login(pin).use {
            assertEquals(clinic, it.clinic.observeClinic().first())
            assertEquals(Preferences(ThemeMode.DARK, 2), it.clinic.observePreferences().first())
            assertEquals(2L, it.patients.count().first())
            val reopened = it.patients.find(id).first()!!
            assertEquals("Imaginary notes", reopened.info.notes)
            assertTrue(reopened.archived)
            it.patients.setArchived(id, false)
            assertFalse(it.patients.find(id).first()!!.archived)
        }
    }

    @Test fun interruptedSetupAndPinRotationRetainTheSameDatabaseKey() = runBlocking {
        val secret = gateway().vault.create(clinic, pin)
        assertFalse(database.exists())
        gateway().login(pin).use { assertEquals(clinic, it.clinic.observeClinic().first()) }
        val vault = gateway().vault
        assertNull(vault.pendingClinic(secret))
        val newPin = "948163"
        vault.changePin(pin, newPin)
        assertThrows(PinRejected::class.java) { vault.unlock(pin) }
        assertArrayEquals(secret, gateway().vault.unlock(newPin))
        val file = File(context.noBackupFilesDir, "access.v1")
        assertFalse(file.readBytes().decodeToString().contains(newPin))
        file.writeBytes(file.readBytes().apply { this[lastIndex] = (last() + 1).toByte() })
        assertThrows(Exception::class.java) { gateway().status() }
        Unit
    }

    private fun await(condition: () -> Boolean) {
        val main = Shadows.shadowOf(Looper.getMainLooper())
        repeat(600) {
            main.idle()
            if (condition()) return
            Thread.sleep(25)
        }
        fail("Session transition timed out")
    }

    @Test fun aFailedBiometricKeyCleanupDoesNotHideACommittedPinChange() {
        val gateway = gateway()
        runBlocking {
            gateway.setup(clinic, pin).use { it.enableBiometric(gateway.vault, gateway.vault.prepareBiometric(true)) }
        }
        val session = SessionViewModel(gateway, PatientSortStore(context))
        await { session.gate.value is Gate.Locked && !session.busy.value }
        session.login(pin)
        await { session.gate.value is Gate.Open && !session.busy.value }
        keys.failCleanup = true
        val replacement = pin.reversed()
        session.changePin(pin, replacement)
        await { !session.busy.value }
        assertFalse((session.gate.value as Gate.Locked).biometric)
        assertTrue(session.message.value!!.contains("PIN changed"))
        assertTrue(session.message.value!!.contains("unused key"))
        assertThrows(PinRejected::class.java) { gateway.vault.unlock(pin) }
        assertFalse(gateway.status()!!.biometric)
        runBlocking {
            gateway.login(replacement).use { assertEquals(clinic, it.clinic.observeClinic().first()) }
        }
    }

    @Test fun restartRequiresLoginAndInactivityClearsTheOpenSession() {
        runBlocking {
            gateway().setup(clinic, pin).use {
                it.clinic.updatePreferences(Preferences(timeoutMinutes = 1))
            }
        }
        val main = Shadows.shadowOf(Looper.getMainLooper())
        val session = SessionViewModel(gateway(), PatientSortStore(context))
        await { session.gate.value is Gate.Locked && !session.busy.value }
        session.login(pin)
        await { session.gate.value is Gate.Open }
        main.idleFor(Duration.ofSeconds(45))
        session.touch()
        main.idleFor(Duration.ofSeconds(45))
        assertTrue(session.gate.value is Gate.Open)
        main.idleFor(Duration.ofSeconds(16))
        assertTrue(session.gate.value is Gate.Locked)
        session.touch()
        await { !session.busy.value }
        assertTrue(session.gate.value is Gate.Locked)
    }

    @Test fun rateLimitSurvivesRecreatingTheVault() {
        gateway().vault.create(clinic, pin)
        repeat(5) { assertThrows(PinRejected::class.java) { gateway().vault.unlock("398176") } }
        assertTrue(gateway().status()!!.delayMillis > 0)
        assertThrows(PinRejected::class.java) { gateway().vault.unlock(pin) }
    }

    @Test fun databaseWithoutKeyNeverOffersFreshSetup() = runBlocking {
        gateway().setup(clinic, pin).close()
        File(context.noBackupFilesDir, "access.v1").delete()
        assertThrows(IllegalStateException::class.java) { gateway().status() }
        Unit
    }
}

internal class TestDeviceKeys : DeviceKeys {
    var failCleanup = false
    private val device = SecretKeySpec(randomBytes(32), "AES")
    private var bio = SecretKeySpec(randomBytes(32), "AES")
    fun replaceBiometricKey() { bio = SecretKeySpec(randomBytes(32), "AES") }
    override fun vault(create: Boolean): SecretKey = device
    override fun biometric(create: Boolean): SecretKey = bio
    override fun forgetBiometric() {
        if (failCleanup) throw java.security.KeyStoreException()
    }
}
