package com.datazone.tooth

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalDentalRepository
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.chart.Dentition
import com.datazone.tooth.presentation.chart.DentalViewModel
import java.time.LocalDate
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DentalSelectionTest {
    @Test fun staleTapCannotSelectAPermanentToothOnAPrimaryExam() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build().useDatabase { db ->
            val patients = LocalPatientRepository(db)
            val dental = LocalDentalRepository(db)
            val (adult, child) = runBlocking {
                val patient = patients.add(PatientInfo("Test Patient", "2017-02-01", phone = "2025550108"))
                dental.create(patient, LocalDate.now(), Dentition.PERMANENT, "") to
                    dental.create(patient, LocalDate.now(), Dentition.PRIMARY, "")
            }
            val vm = DentalViewModel(1, patients, dental, child)
            fun awaitChart(comparing: Boolean) {
                val main = Shadows.shadowOf(Looper.getMainLooper())
                repeat(500) {
                    main.idle()
                    val data = vm.state.value.data
                    if (data?.saved?.exam?.id == child && (data.comparison != null) == comparing) return
                    Thread.sleep(10)
                }
                fail("Chart did not settle")
            }
            try {
                awaitChart(false)
                vm.select(55)
                vm.select(16)
                vm.select(99)
                assertEquals(setOf(55), vm.state.value.selection.ids)
                vm.show(child, adult)
                awaitChart(true)
                vm.select(16)
                assertEquals(setOf(16), vm.state.value.selection.ids)
                assertFalse(vm.state.value.editable)
            } finally {
                vm.viewModelScope.cancel()
            }
        }
    }
}
