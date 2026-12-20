package com.datazone.tooth

import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.WindowManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Only for the disposable v1 DeviceSecurityTest clinic. Run the two phases as
 * separate instrumentation processes, with an explicit force-stop in between.
 */
@RunWith(AndroidJUnit4::class)
class InstalledUpgradeTest {
    @Test fun upgradeInAirplaneMode() = runBlocking {
        val phase = InstrumentationRegistry.getArguments().getString("fictionalV1")
        assumeTrue(phase == "write" || phase == "verify")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET))

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: SessionViewModel
            scenario.onActivity {
                assertTrue(it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                vm = ViewModelProvider(it)[SessionViewModel::class.java]
            }
            withTimeout(300_000) { vm.gate.first { it is Gate.Locked } }
            scenario.onActivity { vm.login("794261") } // DeviceSecurityTest's synthetic fixture
            val session = withTimeout(300_000) { vm.gate.first { it is Gate.Open } } as Gate.Open
            val repo = session.patients
            check(session.clinic == Clinic("Fictional Dental", "Example Dentist", "2025550100", "Example Road"))
            val v1 = repo.find(1).first()!!
            check(v1.info == PatientInfo("Fictional Patient", "1988-02-29", phone = "2025550104",
                notes = "Fictional note for testing"))
            val sample = PatientInfo("Avery Example", "1986-03-26", Gender.OTHER, "2025550182",
                email = "avery@example.org", address = "Fictional Road", emergencyContact = "Example contact")
            val updated = sample.copy(bloodType = BloodType.A_NEG, allergies = "Sample allergy",
                medications = "Sample medicine", chronicDiseases = "Example condition",
                surgeries = "Example procedure", medicalHistory = "Sample history", notes = "Test clinical note")
            if (phase == "write") {
                check(repo.count().first() == 1L)
                val id = repo.add(sample)
                repo.edit(id, updated)
                repo.setArchived(id, true)
                assertEquals(id, repo.patients(PatientQuery("AVERY@", archived = true)).first().single().id)
                try {
                    repo.add(sample)
                    fail("Expected duplicate review")
                } catch (e: PotentialDuplicates) {
                    assertEquals(id, e.matches.single().patient.id)
                    assertEquals(MatchReason.entries.toSet(), e.matches.single().reasons)
                }
                repo.setArchived(id, false)
            }
            val record = repo.patients(PatientQuery("555-0182")).first().single()
            assertEquals(updated, repo.find(record.id).first()!!.info)
            assertEquals(listOf(record.id, 1L), repo.patients(PatientQuery(order = SortOrder.NAME)).first().map { it.id })
            assertEquals(record.id, repo.recent().first().first().id)
            scenario.moveToState(Lifecycle.State.CREATED)
            assertTrue(vm.gate.value is Gate.Locked)
            scenario.moveToState(Lifecycle.State.RESUMED)
            assertTrue(vm.gate.value is Gate.Locked)
        }
        Unit
    }
}
