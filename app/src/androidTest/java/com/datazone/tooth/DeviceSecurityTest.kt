package com.datazone.tooth

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.core.security.AndroidDeviceKeys
import com.datazone.tooth.core.security.CredentialVault
import com.datazone.tooth.core.security.PinRejected
import com.datazone.tooth.data.database.EncryptedDatabaseFactory
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.SessionGateway
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.PatientQuery
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run only on disposable Android installations that contain synthetic records. */
@RunWith(AndroidJUnit4::class)
class DeviceSecurityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = EncryptedDatabaseFactory(context)
    private fun gateway() = SessionGateway(db, CredentialVault(context, AndroidDeviceKeys()))

    @Test fun installedCandidateRetainsFictionalClinic() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyCandidate") == "yes")
        assertEquals(1, Settings.Global.getInt(context.contentResolver,
            Settings.Global.AIRPLANE_MODE_ON))
        assertTrue(BuildConfig.VERSION_CODE >= 8)
        assertTrue(db.exists())
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: SessionViewModel
            scenario.onActivity {
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                vm = ViewModelProvider(it)[SessionViewModel::class.java]
            }
            withTimeout(300_000) { vm.gate.first { it is Gate.Locked } }
            scenario.onActivity { vm.login("794261") } // Fictional clinic created by the earlier device fixture.
            val gate = withTimeout(300_000) { vm.gate.first { it is Gate.Open } } as Gate.Open
            assertEquals("Fictional Dental", gate.clinic.name)
            val patient = gate.patients.find(1).first()!!
            assertEquals("Fictional Patient", patient.info.name)
            assertEquals("Fictional note for testing", patient.info.notes)
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(vm.gate.value is Gate.Locked)
        }
        assertEquals(PackageManager.PERMISSION_DENIED,
            context.checkSelfPermission(Manifest.permission.INTERNET))
    }

    @Test fun encryptedOfflineRoundTripAndActivityLock() = runBlocking {
        assumeTrue(!db.exists() && gateway().status() == null)
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))
        val pin = "794261"
        val example = PatientInfo("Fictional Patient", "1988-02-29", phone = "2025550104")
        val clinic = Clinic("Fictional Dental", "Example Dentist", "2025550100", "Example Road")
        val id = gateway().setup(clinic, pin).use {
            val id = it.patients.add(example)
            it.patients.edit(id, example.copy(notes = "Fictional note for testing"))
            assertEquals(id, it.patients.patients(PatientQuery("5550104")).first().single().id)
            it.patients.setArchived(id, true)
            id
        }
        val file = context.getDatabasePath(ToothDatabase.NAME)
        val bytes = file.readBytes()
        assertTrue(bytes.size > 16)
        assertFalse(bytes.decodeToString().startsWith("SQLite format 3"))
        assertFalse(bytes.decodeToString().contains(example.name))
        try {
            gateway().login("489271").close()
            fail("Incorrect PIN accepted")
        } catch (_: PinRejected) {
            // Expected.
        }
        gateway().login(pin).use {
            assertTrue(it.patients.find(id).first()!!.archived)
            it.patients.setArchived(id, false)
            assertEquals("Fictional note for testing", it.patients.find(id).first()!!.info.notes)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: SessionViewModel
            scenario.onActivity {
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                vm = ViewModelProvider(it)[SessionViewModel::class.java]
            }
            withTimeout(300_000) { vm.gate.first { it is Gate.Locked } }
            scenario.onActivity { vm.login(pin) }
            withTimeout(300_000) { vm.gate.first { it is Gate.Open } }
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(vm.gate.value is Gate.Locked)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertTrue(vm.gate.value is Gate.Locked)
        }
        Unit
    }
}
