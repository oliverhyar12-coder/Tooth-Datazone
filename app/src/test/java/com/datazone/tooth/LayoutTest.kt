package com.datazone.tooth

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.core.view.drawToBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.core.security.CredentialVault
import com.datazone.tooth.data.database.DatabaseFactory
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.LocalDentalRepository
import com.datazone.tooth.data.repository.SessionGateway
import com.datazone.tooth.data.repository.PatientSortStore
import com.datazone.tooth.domain.chart.*
import com.datazone.tooth.domain.finance.*
import com.datazone.tooth.data.database.Entry
import com.datazone.tooth.data.repository.FinanceRepository
import com.datazone.tooth.domain.Clinic
import java.time.LocalDate
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.Preferences
import com.datazone.tooth.domain.SortOrder
import com.datazone.tooth.domain.ThemeMode
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import com.datazone.tooth.presentation.auth.Welcome
import com.datazone.tooth.presentation.navigation.Workspace
import com.datazone.tooth.presentation.finance.*
import com.datazone.tooth.data.repository.LocalPatientRepository
import com.datazone.tooth.presentation.theme.ToothTheme
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutTest {
    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletGroupsTwoSelectedTeeth() {
        openChart(Dentition.PERMANENT, ThemeMode.LIGHT)
        ui.onNodeWithText("Multi-select").performClick()
        ui.onNodeWithTag("tooth-16").performClick()
        ui.onNodeWithTag("tooth-26").performClick()
        awaitText("Plan treatment · 2 teeth")
        ui.onNodeWithText("Plan treatment · 2 teeth").performScrollTo().performClick()
        awaitText("Multi-tooth treatment plan")
        ui.onNodeWithText("Save plan").performClick()
        ui.waitUntil(15_000) { ui.onAllNodesWithText("Multi-tooth treatment plan").fetchSemanticsNodes().isEmpty() }
        ui.onNodeWithContentDescription("Back to patient").performClick()
        awaitText("Plan #1 · 16, 26")
        val group = ui.onNodeWithText("Plan #1 · 16, 26")
        group.performScrollTo()
        ui.waitForIdle()
        group.assertIsDisplayed().performClick()
        ui.waitForIdle()
        snapshot("group-expanded")
        ui.onNodeWithText("Print estimate").performScrollTo().assertIsDisplayed().performClick()
        awaitText("Print estimate #1")
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phoneRecallWorksWithNotificationsOff() {
        workspace(ThemeMode.DARK)
        val repo = FinanceRepository(database)
        runBlocking {
            repo.planning.recall(1, com.datazone.tooth.data.database.RecallReason.POST_OP,
                LocalDate.now().toString(), "Synthetic follow-up")
        }
        awaitText("Due today · 1")
        ui.onNodeWithText("Post-op review · ${LocalDate.now()}").performScrollTo().performClick()
        awaitText("Synthetic follow-up")
        ui.onNodeWithText("Complete").performScrollTo().performClick()
        awaitText("Complete recall?")
        ui.onNodeWithText("Confirm").performClick()
        awaitText("Recall updated. Check the patient history.")
        assertTrue(runBlocking { repo.planning.due(LocalDate.now()).first().isEmpty() })
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phoneOpensClinicalGalleryAndPrescriptionForm() {
        workspace(ThemeMode.LIGHT)
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("Clinical photos")
        ui.onNodeWithText("Clinical photos").performScrollTo().performClick()
        awaitText("Import image")
        ui.onNodeWithText("Take photo").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Prescriptions").performScrollTo().performClick()
        awaitText("New prescription")
        ui.onNodeWithText("New prescription").performScrollTo().performClick()
        awaitText("Medication 1")
        ui.onNodeWithText("Dosage").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Issue prescription").performClick()
        awaitText("Enter professional information up to 160 characters.")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletShowsReviewAndItemisedInvoice() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("Medical review due")
        ui.onNodeWithText("Medical history").performScrollTo().performClick()
        awaitText("Review medical history")
        ui.onNodeWithText("Overview").performScrollTo().performClick()
        awaitText("Itemised invoice")
        ui.onNodeWithText("Itemised invoice").performScrollTo().performClick()
        awaitText("Procedure 1")
        ui.onNodeWithText("Add procedure").performScrollTo().performClick()
        awaitText("Procedure 2")
    }
    @get:Rule val ui = composeHostRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, ToothDatabase::class.java).build()
    private val gateway = SessionGateway(object : DatabaseFactory {
        override fun exists() = false
        override fun build(secret: ByteArray) = database
    }, CredentialVault(context, TestDeviceKeys()))
    private val clinic = Clinic("Example Dental", "Alex Example", "2025550100", "Example Road")

    @After fun close() = database.close()

    private fun snapshot(name: String) {
        if (System.getenv("TDZ_LAYOUT_REVIEW") != "1") return
        val bitmap = ui.runOnIdle { ui.activity.window.decorView.drawToBitmap() }
        val file = File("build/layout-review/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun awaitText(text: String) {
        ui.waitUntil(15_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private val searchLabel = "Name, ID, phone or email"

    private fun workspace(mode: ThemeMode, more: Boolean = false, documents: Documents = Documents()) {
        val patients = runBlocking {
            val repo = gateway.setup(clinic, "846291").patients
            if (more) {
                val old = repo.add(PatientInfo("Blair Example", "1995-08-23", phone = "2025550147"))
                repo.setArchived(old, true)
                repo.add(PatientInfo("Morgan Test", "1987-05-12", phone = "2025550145"))
                repo.add(PatientInfo("Avery Sample", "1977-01-06", phone = "2025550146"))
            }
            repo.add(PatientInfo("Casey Sample", "2000-02-19", phone = "2025550102",
                email = "casey@example.org", allergies = "Sample allergy"))
            repo
        }
        // The preferences delegate survives across tests in a Robolectric sandbox.
        // Each new fictional clinic starts with its own known register order.
        val sort = PatientSortStore(context)
        runBlocking { sort.write(SortOrder.NEWEST) }
        val session = SessionViewModel(gateway, sort)
        val open = Gate.Open(patients, clinic, Preferences(mode), false, LocalDentalRepository(database),
            com.datazone.tooth.data.repository.FinanceRepository(database))
        ui.setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides null, LocalDocuments provides documents) {
                ToothTheme(mode) { Workspace(open, session, false, null, false, {}) }
            }
        }
        awaitText("Today’s appointments")
        awaitText("Monthly net profit")
        awaitText("Casey Sample")
        ui.onNodeWithText("Welcome, Alex Example").assertIsDisplayed()
        ui.onNodeWithText("Active patients").assertIsDisplayed()
        ui.onNodeWithText("Added this month").assertExists()
        ui.onNodeWithText("Archived patients").assertExists()
        if (more) {
            ui.onNodeWithText("3").assertIsDisplayed()
            ui.onAllNodesWithText("4").onFirst().assertIsDisplayed()
        } else ui.onAllNodesWithText("1").assertCountEquals(3)
    }

    @Test @Config(qualifiers = "w1680dp-h1050dp-land-mdpi")
    fun wideTabletUsesTheFullDashboardWorkspace() {
        workspace(ThemeMode.LIGHT, more = true)
        val dashboard = ui.onNodeWithTag("clinic-page-content").getUnclippedBoundsInRoot()
        assertTrue("Dashboard should use the space beside the sidebar", (dashboard.right - dashboard.left) > 1370.dp)
        snapshot("gold-wide-tablet")
    }

    @Test @Config(qualifiers = "w320dp-h760dp-port-mdpi")
    fun smallPhoneShowsTheEntireCalendarWeek() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithText("Schedule").performClick()
        awaitText("New appointment")
        ui.onNodeWithText("Month").performClick()
        awaitText("Mo")
        ui.onNodeWithText("Mo").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Su").assertIsDisplayed()
        val monday = ui.onNodeWithText("Mo").getUnclippedBoundsInRoot()
        val sunday = ui.onNodeWithText("Su").getUnclippedBoundsInRoot()
        val page = ui.onNodeWithTag("clinic-page-content").getUnclippedBoundsInRoot()
        assertTrue(monday.left >= page.left && sunday.right <= page.right)
        snapshot("gold-small-phone")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun landscapeTabletUsesSidebarAndOpensDetails() {
        workspace(ThemeMode.LIGHT, more = true)
        ui.onNodeWithText("Lock clinic").assertIsDisplayed()
        snapshot("tablet")
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("Overview")
        ui.onNodeWithText(searchLabel).assertIsDisplayed()
        awaitText("Avery Sample")
        ui.onAllNodesWithText("Casey Sample").assertCountEquals(2)
        ui.onNodeWithText("2025550102").assertIsDisplayed()
        ui.onNodeWithText("Allergies · Sample allergy").assertIsDisplayed()
        snapshot("register")
        ui.onNodeWithText("Billing").assertExists()
        ui.onNodeWithText("Avery Sample").performClick()
        awaitText("Allergies · Unknown")
        ui.onNodeWithText("Edit").performScrollTo().performClick()
        awaitText("Edit patient")
        ui.onNodeWithText("Full name").performTextReplacement("Avery Updated")
        ui.onNodeWithText("Save changes").performScrollTo().performClick()
        awaitText("Overview")
        awaitText("Avery Updated")
        ui.onAllNodesWithText("Avery Updated").assertCountEquals(2)
    }

    @Test @Config(qualifiers = "w720dp-h1080dp-port-mdpi")
    fun portraitTabletUsesCompactRailAndDarkTheme() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithContentDescription("Patients").assertIsDisplayed()
        snapshot("portrait")
        ui.onNodeWithContentDescription("Settings").performClick()
        awaitText("Clinic information")
        ui.onNodeWithText("Example Dental").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phoneNavigationSupportsRegistrationAndSearch() {
        workspace(ThemeMode.LIGHT)
        ui.onAllNodesWithText("Patients").onLast().assertIsDisplayed()
        ui.onNodeWithText("Lock clinic").assertDoesNotExist()
        snapshot("phone")
        ui.onNodeWithText("Add patient").performClick()
        awaitText("Full name")
        ui.onNodeWithText("Full name").performTextInput("Test Second")
        ui.onNodeWithText("Date of birth").performTextInput("1999-01-01")
        ui.onNodeWithText("Phone number").performTextInput("2025550103")
        ui.onNodeWithText("Save patient").performScrollTo().performClick()
        awaitText("Overview")
        ui.onNodeWithText("Test Second").assertIsDisplayed()
        ui.onNodeWithText(searchLabel).assertDoesNotExist()
        snapshot("phone-profile")
        ui.onAllNodesWithText("Patients").onFirst().performClick()
        awaitText(searchLabel)
        ui.onNodeWithText("Newest first").performClick()
        ui.onNodeWithText("Name A–Z").performClick()
        ui.onNodeWithText("Name A–Z").assertIsDisplayed()
        ui.onNodeWithText(searchLabel).performTextInput("Casey")
        ui.waitUntil(15_000) {
            ui.onAllNodesWithText("Casey Sample").fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithText("Test Second").fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithText("Test Second").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phoneGlassNavigationSupportsSwipesAndTaps() {
        workspace(ThemeMode.DARK)
        val bar = ui.onNodeWithTag("glass-navigation")
        val home = hasText("Home") and isSelectable()
        val patients = hasText("Patients") and isSelectable()
        ui.onNode(home).assertIsSelected()

        bar.performTouchInput {
            swipe(Offset(width * .1f, centerY), Offset(width * .17f, centerY), 350)
        }
        ui.onNode(home).assertIsSelected()

        bar.performTouchInput {
            down(Offset(width * .1f, centerY))
            moveTo(Offset(width * .3f, centerY), delayMillis = 60)
        }
        ui.onNode(home).assertIsSelected()
        bar.performTouchInput { cancel() }
        ui.onNode(home).assertIsSelected()

        bar.performTouchInput {
            swipe(Offset(width * .1f, centerY), Offset(width * .3f, centerY), 400)
        }
        ui.onNode(patients).assertIsSelected()
        awaitText(searchLabel)

        bar.performTouchInput {
            swipe(Offset(width * .3f, centerY), Offset(width * .1f, centerY), 400)
        }
        ui.onNode(home).assertIsSelected()
        awaitText("Today’s appointments")

        ui.onNode(patients).performClick()
        ui.onNode(patients).assertIsSelected()
        awaitText(searchLabel)
    }

    @Test @Config(qualifiers = "w960dp-h640dp-land-mdpi")
    fun compactTabletEditsMedicalHistoryAndNotesInDarkMode() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("Overview")
        ui.onNodeWithText(searchLabel).assertIsDisplayed()
        snapshot("register-dark")
        ui.onNodeWithText("Medical history").performScrollTo().performClick()
        awaitText("Additional history")
        ui.onNodeWithText("Edit").performScrollTo().performClick()
        awaitText("Edit medical history")
        ui.onNodeWithText("Current medications").performScrollTo().performTextInput("Example medicine")
        ui.onNodeWithText("Save changes").performScrollTo().performClick()
        awaitText("Clinical notes")
        awaitText("Example medicine")
        snapshot("medical")
        ui.onNodeWithText("Clinical notes").performScrollTo().performClick()
        awaitText("No clinical notes recorded.")
        ui.onNodeWithText("Edit").performScrollTo().performClick()
        awaitText("Edit clinical notes")
        ui.onNodeWithText("General clinical notes").performTextInput("Sample note")
        ui.onNodeWithText("Save changes").performScrollTo().performClick()
        awaitText("Overview")
        awaitText("Sample note")
        ui.onNodeWithText("Allergies · Sample allergy").assertExists()
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun duplicateWarningAndArchiveConfirmationProtectChanges() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithText("Add patient").performClick()
        awaitText("Full name")
        ui.onNodeWithText("Save patient").performScrollTo().performClick()
        awaitText("Check the highlighted patient details above.")
        ui.onNodeWithText("Full name").performScrollTo().performTextInput("Test Sibling")
        ui.onNodeWithText("Date of birth").performTextInput("2001-06-03")
        ui.onNodeWithText("Phone number").performScrollTo().performTextInput("202-555-0102")
        ui.onNodeWithText("Save patient").performScrollTo().performClick()
        awaitText("Possible duplicate")
        ui.onNodeWithText("Matches phone number").assertExists()
        ui.onNodeWithText("Review details").performClick()
        ui.onNodeWithText("Save patient").performScrollTo().performClick()
        awaitText("Possible duplicate")
        ui.onNodeWithText("Save anyway").performClick()
        awaitText("Overview")
        ui.onNodeWithText("Archive").performClick()
        awaitText("Archive patient?")
        ui.onAllNodesWithText("Archive").onLast().performClick()
        awaitText(searchLabel)
        ui.onNodeWithText("Archived").performClick()
        awaitText("Test Sibling")
        ui.onNodeWithText("Test Sibling").performClick()
        awaitText("Restore")
        ui.onNodeWithText("Edit").assertDoesNotExist()
        ui.onNodeWithText("Restore").performClick()
        awaitText("Restore patient?")
        ui.onAllNodesWithText("Restore").onLast().performClick()
        awaitText("Archive is empty")
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun archiveRequiresTheExactPatientVersionThatOpenedTheDialog() {
        workspace(ThemeMode.LIGHT)
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("Archive")
        ui.onNodeWithText("Archive").performClick()
        awaitText("Archive patient?")
        val patients = LocalPatientRepository(database)
        runBlocking {
            val original = patients.find(1).first()!!
            patients.edit(1, original.info.copy(name = "Updated Sample"))
        }
        awaitText("Updated Sample")
        ui.onAllNodesWithText("Archive").onLast().performClick()
        awaitText("This record changed. Reopen the patient before making further changes.")
        assertTrue(runBlocking { patients.find(1).first()!!.archived == false })
    }

    private fun openChart(mode: Dentition, theme: ThemeMode) {
        workspace(theme)
        runBlocking {
            val dental = LocalDentalRepository(database)
            val previous = dental.create(1, LocalDate.now().minusMonths(1), Dentition.PERMANENT, "")
            dental.save(1, previous, 0, listOf(Change(16, Finding(Condition.HEALTHY))))
            val exam = dental.create(1, LocalDate.now(), mode, "Sample check-up")
            val molar = if (mode == Dentition.PRIMARY) 55 else 16
            val findings = mutableListOf(
                Change(molar, Finding(Condition.CARIES, setOf(Face.M, Face.O), notes = "Sample finding", attention = true)),
                Change(molar, Finding(Condition.FILLING, setOf(Face.D), RecordType.COMPLETED)),
            )
            if (mode != Dentition.PRIMARY) findings.addAll(listOf(
                Change(22, Finding(Condition.FRACTURE, setOf(Face.I))),
                Change(24, Finding(Condition.CROWN)),
                Change(36, Finding(Condition.ROOT_CANAL)),
                Change(46, Finding(Condition.HEALTHY)),
                Change(48, Finding(Condition.MISSING)),
            ))
            dental.save(1, exam, 0, findings)
        }
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("Open chart")
        ui.onNodeWithText("Open chart").performScrollTo().performClick()
        awaitText("Tooth details")
    }

    private fun modelShows(text: String) = SemanticsMatcher("Model contains $text") {
        text in it.config[androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
    }

    private fun awaitModel(id: Int) {
        ui.waitUntil(15_000) { ui.onAllNodesWithTag("model-tooth-$id").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletModelPicksVisibleMolarAndSharesDraftSelectionAndHistoryWithChart() {
        openChart(Dentition.PERMANENT, ThemeMode.LIGHT)
        ui.onNodeWithText("3D").performClick()
        awaitModel(16)
        ui.onNodeWithTag("model-tooth-55").assertDoesNotExist()
        snapshot("model-tablet")
        ui.onNodeWithTag("model-tooth-16").performTouchInput { click() }
        ui.mainClock.advanceTimeBy(600)
        awaitText("Sample finding")
        ui.onNodeWithTag("model-tooth-16").assertIsSelected()
        ui.onNodeWithText("Tooth").performClick()
        awaitModel(16)
        ui.onNodeWithTag("model-tooth-11").assertDoesNotExist()
        ui.onNodeWithTag("dental-model").performTouchInput {
            swipe(center, center + Offset(70f, -85f), 400)
        }
        ui.onNodeWithText("Record tilt or rotation").performClick()
        awaitText("Tooth position")
        ui.onNodeWithText("Select a condition").performClick()
        ui.onNodeWithText("Facial crown tilt").performClick()
        ui.onNodeWithText("Apply finding").performClick()
        awaitText("1 unsaved")
        awaitModel(16)
        ui.onNodeWithTag("model-tooth-16").assert(modelShows("Observed Facial crown tilt"))
        snapshot("model-detail")
        ui.onNodeWithText("2D").performClick()
        ui.onNodeWithTag("tooth-16").assertIsSelected()
        ui.onNodeWithContentDescription("Undo").performClick()
        ui.onNodeWithText("1 unsaved").assertDoesNotExist()
        ui.onNodeWithText("3D").performClick()
        awaitModel(16)
        ui.onNodeWithTag("model-tooth-16").assert(!modelShows("Facial crown tilt"))
        ui.onNodeWithText("Compare previous").performScrollTo().performClick()
        awaitText("Chart comparison")
        ui.onNodeWithTag("dental-model").assertDoesNotExist()
        ui.onAllNodesWithTag("tooth-16").assertCountEquals(2)
    }

    @Test @Config(qualifiers = "w360dp-h800dp-port-mdpi")
    fun phoneModelShowsBothGenerationsAndSavesPrimaryPosition() {
        openChart(Dentition.MIXED, ThemeMode.DARK)
        ui.onNodeWithText("3D").performClick()
        awaitModel(11)
        ui.onNodeWithText("Primary  ·  20").performClick()
        awaitModel(55)
        ui.onNodeWithTag("model-tooth-11").assertDoesNotExist()
        ui.onNodeWithText("Upper").performClick()
        awaitModel(55)
        ui.onNodeWithTag("model-tooth-85").assertDoesNotExist()
        ui.onNodeWithTag("model-tooth-55").performClick()
        awaitText("Upper right primary second molar")
        ui.onNodeWithContentDescription("Zoom in").performClick()
        ui.onNodeWithText("125%").assertExists()
        ui.onNodeWithContentDescription("Reset 3D view").performClick()
        ui.onNodeWithText("100%").assertExists()
        ui.waitUntil(15_000) { ui.onAllNodesWithTag("model-ready").fetchSemanticsNodes().isNotEmpty() }
        snapshot("model-phone")
        ui.onNodeWithText("Record tilt or rotation").performScrollTo().performClick()
        awaitText("Tooth position")
        ui.onNodeWithText("Select a condition").performClick()
        ui.onNodeWithText("Mesial crown tilt").performClick()
        ui.onNodeWithText("Apply finding").performClick()
        awaitText("1 unsaved")
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Save changes").assertIsDisplayed().performClick()
        awaitText("Saved")
        awaitModel(55)
        ui.onNodeWithTag("model-tooth-55").assert(modelShows("Mesial crown tilt"))
        ui.onNodeWithText("Both").performScrollTo().performClick()
        awaitModel(85)
        ui.onNodeWithText("Multi-select").performClick()
        ui.onNodeWithText("Permanent  ·  32").performClick()
        awaitModel(31)
        ui.onNodeWithTag("model-tooth-31").performClick()
        awaitText("Add to 2 teeth")
        ui.onNodeWithText("2D").performClick()
        ui.onNodeWithTag("tooth-55").assertIsSelected()
        ui.onNodeWithTag("tooth-31").assertIsSelected()
    }

    @Test @Config(qualifiers = "w320dp-h720dp-port-mdpi")
    fun narrowPhoneKeepsBothChartToolbarsReachable() {
        openChart(Dentition.MIXED, ThemeMode.LIGHT)
        fun checkZoomTools(reset: String) {
            for (label in listOf("Zoom out", "Zoom in", reset)) {
                // Material icons are 40 dp visually. Check the actual pointer target on both axes.
                ui.onNodeWithContentDescription(label).performScrollTo().assertIsDisplayed()
                    .assertTouchWidthIsEqualTo(48.dp).assertTouchHeightIsEqualTo(48.dp)
            }
            ui.onNodeWithContentDescription("Zoom in").performClick()
            ui.onNodeWithText("125%").assertIsDisplayed()
            ui.onNodeWithContentDescription(reset).performClick()
            ui.onNodeWithText("100%").assertIsDisplayed()
        }
        ui.onNodeWithText("Review alerts", substring = true).performClick()
        ui.onNodeWithText("Alerts and allergies").assertIsDisplayed()
        ui.onNodeWithText("Allergies · Sample allergy").assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        checkZoomTools("Fit chart")
        ui.onNodeWithText("3D").performScrollTo().performClick()
        awaitModel(11)
        checkZoomTools("Reset 3D view")
        ui.onNodeWithText("Legend").performScrollTo().assertIsDisplayed()
        snapshot("chart-narrow")
    }

    @Test @Config(qualifiers = "w1024dp-h420dp-land-mdpi")
    fun shallowTabletWindowCanScrollBetweenModelAndDetails() {
        openChart(Dentition.PERMANENT, ThemeMode.LIGHT)
        ui.onNodeWithText("3D").performScrollTo().performClick()
        awaitModel(16)
        ui.onNodeWithTag("dental-model").assertHeightIsAtLeast(200.dp)
        ui.onNodeWithText("Tooth details").performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("Reset 3D view").performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun tabletChartShowsClinicalDetailsAndComparesExams() {
        openChart(Dentition.PERMANENT, ThemeMode.LIGHT)
        ui.onNodeWithText("Examinations").assertIsDisplayed()
        ui.onNodeWithTag("tooth-16").performClick()
        awaitText("FDI 16")
        ui.onNodeWithText("Upper right first molar").assertIsDisplayed()
        ui.onNodeWithText("M · O").assertIsDisplayed()
        ui.onNodeWithText("Completed procedure").assertExists()
        snapshot("chart-tablet")
        ui.onNodeWithText("Compare previous").performScrollTo().performClick()
        awaitText("Chart comparison")
        ui.onAllNodesWithTag("tooth-16").onLast().performClick()
        awaitText("Healthy tooth")
        ui.onNodeWithText("Add finding").assertDoesNotExist()
        snapshot("chart-comparison")
    }

    @Test @Config(qualifiers = "w960dp-h640dp-land-mdpi")
    fun mixedChartHas52TeethAndRestrictsBulkFaces() {
        openChart(Dentition.MIXED, ThemeMode.DARK)
        Tooth.all.forEach { ui.onNodeWithTag("tooth-"+it.fdi).assertExists() }
        ui.onNodeWithText("Multi-select").performClick()
        ui.onNodeWithTag("tooth-55").performClick()
        ui.onNodeWithTag("tooth-31").performClick()
        awaitText("Add to 2 teeth")
        snapshot("chart-mixed")
        ui.onNodeWithText("Add to 2 teeth").performClick()
        ui.onNodeWithText("Select a condition").performClick()
        ui.onAllNodesWithText("Dental caries").onLast().performClick()
        ui.onNodeWithText("M · Mesial").assertExists()
        ui.onNodeWithText("P · Palatal").assertDoesNotExist()
        ui.onNodeWithText("L · Lingual").assertDoesNotExist()
        ui.onNodeWithText("O · Occlusal").assertDoesNotExist()
        ui.onNodeWithText("I · Incisal").assertDoesNotExist()
        ui.onNodeWithText("Apply to 2 teeth").performClick()
        awaitText("2 unsaved")
        ui.onNodeWithContentDescription("Back to patient").performClick()
        awaitText("Discard unsaved changes?")
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithContentDescription("Undo").performClick()
        ui.onNodeWithText("2 unsaved").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phoneCreatesPrimaryExamAndSavesSurfaceFinding() {
        workspace(ThemeMode.LIGHT)
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("New exam")
        ui.onNodeWithText("New exam").performScrollTo().performClick()
        awaitText("New examination")
        ui.onNodeWithText("Create exam").performClick()
        ui.onNodeWithText("Select the dentition for this examination.").assertIsDisplayed()
        ui.onNodeWithText("Primary").performScrollTo().performClick()
        ui.onNodeWithText("Create exam").performClick()
        awaitText("Tooth details")
        ui.onNodeWithTag("tooth-16").assertDoesNotExist()
        ui.onNodeWithTag("tooth-55").performClick()
        awaitText("Upper right primary second molar")
        snapshot("chart-phone")
        ui.onNodeWithText("Add finding").performScrollTo().performClick()
        ui.onNodeWithText("Select a condition").performClick()
        ui.onNodeWithText("Dental caries").performClick()
        ui.onNodeWithText("O · Occlusal").performScrollTo().performClick()
        ui.onNodeWithText("P · Palatal").performScrollTo().performClick()
        ui.onNodeWithText("Apply finding").performClick()
        awaitText("1 unsaved")
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Save changes").performClick()
        awaitText("Saved")
        awaitText("P · O")
        ui.onNodeWithContentDescription("Zoom in").performScrollTo().performClick()
        ui.onNodeWithText("125%").assertExists()
        ui.onNodeWithContentDescription("Fit chart").performClick()
        ui.onNodeWithText("100%").assertExists()
        ui.onNodeWithContentDescription("Back to patient").performClick()
        awaitText("Open chart")
        ui.onNodeWithText("1 finding", substring = true).assertExists()
        awaitText("FDI 55  ·  Dental caries  ·  Observed")
        ui.onNodeWithText("FDI 55  ·  Dental caries  ·  Observed").performScrollTo().assertIsDisplayed()
        snapshot("chart-profile")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun clinicalCorrectionsAndInvalidationRetainTheOriginal() {
        openChart(Dentition.PERMANENT, ThemeMode.DARK)
        ui.onNodeWithTag("tooth-16").performClick()
        awaitText("Sample finding")
        ui.onAllNodesWithText("Correct").onFirst().performScrollTo().performClick()
        awaitText("Correct finding")
        ui.onNodeWithText("B · Buccal").performScrollTo().performClick()
        ui.onNodeWithText("Apply finding").performClick()
        awaitText("Record a reason for this change.")
        ui.onNodeWithText("Record a reason for this change.").assertIsDisplayed()
        snapshot("chart-correction")
        ui.onNodeWithText("Reason for change").performScrollTo().performTextInput("Surface review")
        ui.onNodeWithText("Apply finding").performClick()
        awaitText("1 unsaved")
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Save changes").performClick()
        awaitText("Saved on device")
        awaitText("M · B · O")
        ui.onAllNodesWithContentDescription("Invalidate finding").onLast().performScrollTo().performClick()
        awaitText("Invalidate finding?")
        ui.onNodeWithText("Reason for change").performTextInput("Example reason")
        ui.onNodeWithText("Invalidate").performClick()
        awaitText("1 unsaved")
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Save changes").performClick()
        awaitText("Saved on device")
        ui.onNodeWithText("Sample finding").assertDoesNotExist()
        ui.onNodeWithText("Previous findings").performScrollTo().performClick()
        awaitText("Reason  ·  Example reason")
        ui.onNodeWithText("M · O").assertExists()
        ui.onNodeWithText("Reason  ·  Surface review").assertExists()
    }

    @Test @Config(qualifiers = "w1024dp-h700dp-land-mdpi")
    fun setupIsScrollableAndValidatesBeforeSubmission() {
        ui.setContent {
            ToothTheme {
                Welcome(Gate.Setup, false, null, false, { _, _ -> error("Incomplete form") }, {}, {}, {})
            }
        }
        ui.onNodeWithText("Set up your clinic").assertIsDisplayed()
        snapshot("setup")
        ui.onNodeWithText("Create clinic").performScrollTo().performClick()
        ui.onNodeWithText("Use 6 to 12 digits.").performScrollTo().assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun patientInvoicePaymentUpdatesFinancialReports() {
        workspace(ThemeMode.LIGHT)
        ui.onNodeWithText("Casey Sample").performScrollTo().performClick()
        awaitText("New invoice")
        ui.onNodeWithText("New invoice").performScrollTo().performClick()
        awaitText("Treatment cost (USD)")
        ui.onNodeWithText("Treatment cost (USD)").performTextInput("120.20")
        ui.onNodeWithText("Paid now (USD, optional)").performTextInput("30.10")
        ui.onNodeWithText("Save").performClick()
        awaitText("$90.10 due")
        ui.mainClock.advanceTimeBy(5_000) // Allow the save confirmation to leave the hit area.
        ui.onNodeWithText("$90.10 due").performScrollTo()
        ui.onNodeWithText("Record payment").assertIsDisplayed().performClick()
        awaitText("Choose invoice")
        ui.onNodeWithText("Choose invoice").performClick()
        ui.onAllNodesWithText("#1 · Dental consultation · $90.10 due").onLast().performClick()
        ui.onNodeWithText("Pay full balance").performScrollTo().performClick()
        ui.onNodeWithText("Save").performClick()
        awaitText("Invoice #1 · Paid")
        ui.onNodeWithText("Invoice #1 · Paid").performScrollTo()
        ui.mainClock.advanceTimeBy(5_000)
        snapshot("billing")
        ui.onNodeWithText("Finance").performClick()
        awaitText("Search transactions")
        awaitText("Income #3")
        ui.onNodeWithText("Reports").performClick()
        awaitText("Net  $120.20")
        ui.onNodeWithText("Export PDF").performScrollTo().assertIsDisplayed()
        snapshot("reports")
        ui.onNodeWithText("Dashboard").performClick()
        awaitText("Net  $120.20")
        ui.onNodeWithText("Pending payments").assertExists()
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun changingPatientNeverTransfersAVisitReason() {
        workspace(ThemeMode.DARK, more = true)
        ui.onNodeWithText("Schedule").performClick()
        awaitText("New appointment")
        ui.onNodeWithText("New appointment").performClick()
        val first = "Casey Sample  ·  TD-000004"
        awaitText(first)
        ui.onNodeWithText(first).performClick()
        ui.onNodeWithText("Reason").performScrollTo().performTextInput("First patient only")
        ui.onNodeWithText("Change").performScrollTo().performClick()
        ui.onNodeWithText("Change patient?").assertExists()
        ui.onNodeWithText("Clear details").performClick()
        val next = "Avery Sample  ·  TD-000003"
        awaitText(next)
        ui.onNodeWithText(next).performScrollTo().performClick()
        ui.onNodeWithText("First patient only").assertDoesNotExist()
        ui.onNodeWithText("Reason").performScrollTo().performTextInput("Second visit")
        ui.onNodeWithText("Save").performClick()
        awaitText("Second visit")
        runBlocking {
            val repo = FinanceRepository(database)
            assertTrue(repo.visits(4).first().isEmpty())
            assertTrue(repo.visits(3).first().single().visit.reason == "Second visit")
        }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun changingPatientClearsInvoiceDraftAndCancellingKeepsIt() {
        workspace(ThemeMode.LIGHT, more = true)
        ui.onNodeWithText("Finance").performClick()
        awaitText("Search transactions")
        ui.onAllNodesWithText("Invoice").onFirst().performClick()
        val first = "Casey Sample  ·  TD-000004"
        awaitText(first)
        ui.onNodeWithText(first).performClick()
        ui.onNodeWithText("Treatment cost (USD)").performScrollTo().performTextInput("82.75")
        ui.onNodeWithText("Description").performScrollTo().performTextInput("First invoice draft")
        ui.onNodeWithText("Change").performScrollTo().performClick()
        ui.onNodeWithText("Clear billing details?").assertExists()
        ui.onAllNodesWithText("Cancel").onLast().performClick()
        ui.onNodeWithText("First invoice draft").assertExists()
        ui.onNodeWithText("Change").performScrollTo().performClick()
        ui.onNodeWithText("Clear details").performClick()
        val next = "Avery Sample  ·  TD-000003"
        awaitText(next)
        ui.onNodeWithText(next).performScrollTo().performClick()
        ui.onNodeWithText("82.75").assertDoesNotExist()
        ui.onNodeWithText("First invoice draft").assertDoesNotExist()
        ui.onNodeWithText("Treatment cost (USD)").performScrollTo().performTextInput("15.50")
        ui.onNodeWithText("Save").performClick()
        awaitText("Invoice #1 · Unpaid")
        runBlocking {
            val repo = FinanceRepository(database)
            assertTrue(repo.invoices(4, Tender.USD).first().isEmpty())
            val saved = repo.invoices(3, Tender.USD).first().single().entry
            assertTrue(saved.amount == 1550L && saved.description.isEmpty())
        }
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phoneRecordsExpenseSearchesAndBooksVisit() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithText("Finance").performClick()
        awaitText("Search transactions")
        ui.onAllNodesWithText("Expense").onFirst().performClick()
        awaitText("Record expense")
        ui.onNodeWithText("Supplier (optional)").performTextInput("Supply Example")
        ui.onNodeWithText("Amount (USD)").performScrollTo().performTextInput("17.96")
        ui.onNodeWithText("Save").performClick()
        awaitText("Expense #1")
        ui.onNodeWithText("Search transactions").performTextInput("supply")
        awaitText("Expense #1")
        ui.onNodeWithText("Expense #1").performScrollTo().assertIsDisplayed()
        ui.mainClock.advanceTimeBy(5_000)
        snapshot("finance-phone")
        ui.onNodeWithText("Schedule").performClick()
        awaitText("New appointment")
        ui.onNodeWithText("New appointment").performClick()
        awaitText("Casey Sample  ·  TD-000001")
        ui.onNodeWithText("Casey Sample  ·  TD-000001").performClick()
        ui.onNodeWithText("Reason").performScrollTo().performTextInput("Routine check")
        ui.onNodeWithText("Save").performClick()
        awaitText("Routine check")
        ui.onAllNodesWithText("Routine check").onFirst().performScrollTo().assertIsDisplayed()
        ui.mainClock.advanceTimeBy(5_000)
        snapshot("schedule-phone")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun chartAndReportsFollowTransactionsAndCurrency() {
        val repo = FinanceRepository(database)
        val day = LocalDate.now()
        runBlocking {
            repeat(5) { n ->
                val date = day.withDayOfMonth(1).plusDays(n * 4L).coerceAtMost(day).toString()
                repo.save(Entry(kind = EntryKind.INCOME, amount = (n + 1) * 15000L, currency = Tender.USD,
                    date = date, category = services[n]))
                repo.save(Entry(kind = EntryKind.EXPENSE, amount = (6 - n) * 2500L, currency = Tender.USD,
                    date = date, category = expenses[n]))
            }
        }
        workspace(ThemeMode.LIGHT)
        awaitText("Net  $1,750.00")
        ui.onNodeWithContentDescription("Next chart interval").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Previous chart interval").assertIsEnabled().performClick()
        awaitText("Full period")
        awaitText("Net  $1,750.00")
        snapshot("clinic-dashboard")
        ui.onNodeWithText("LBP").performClick()
        ui.waitForIdle()
        ui.waitUntil(10000) { runBlocking { repo.currency.first() } == Tender.LBP }
        awaitText("No cash flow yet")
        ui.onNodeWithText("Net  $1,750.00").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun chartPlanMovesToProcedureAndPatientTimeline() {
        openChart(Dentition.MIXED, ThemeMode.LIGHT)
        ui.onNodeWithTag("tooth-55").performClick()
        awaitText("Plan treatment")
        ui.onNodeWithText("Plan treatment").performScrollTo().performClick()
        awaitText("Save plan")
        ui.onNodeWithText("Plan notes").performScrollTo().performTextInput("Sample restoration")
        ui.onNodeWithText("Save plan").performClick()
        fun awaitDialogClosed(title: String) {
            ui.waitUntil(15_000) { ui.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty() }
        }
        awaitDialogClosed("Plan treatment · FDI 55")
        awaitText("Start")
        ui.onNodeWithText("Start").performScrollTo().performClick()
        awaitText("Ongoing · FDI 55")
        ui.onNodeWithText("Confirm").performClick()
        // Both planned and ongoing steps allow completion. Wait for Room's updated
        // row and the confirmation dialog to close before acting on the next step.
        awaitDialogClosed("Ongoing · FDI 55")
        ui.waitUntil(15_000) {
            ui.onAllNodesWithText("Ongoing · ", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                ui.onAllNodesWithText("Start").fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithText("Complete").performScrollTo().assertIsDisplayed()
        snapshot("active-treatment")
        ui.onNodeWithText("Complete").performClick()
        awaitText("Completed · FDI 55")
        ui.onNodeWithText("Confirm").performClick()
        awaitDialogClosed("Completed · FDI 55")
        awaitText("Completed procedure")
        ui.onNodeWithContentDescription("Back to patient").performClick()
        awaitText("Treatment timeline")
        ui.onNodeWithText("Treatment timeline").performScrollTo().performClick()
        awaitText("Sample restoration")
        ui.onAllNodesWithText("Sample restoration").onFirst().performScrollTo().assertIsDisplayed()
        snapshot("timeline")
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun filterPatientsAndNavigateCalendarViews() {
        workspace(ThemeMode.DARK, more = true)
        ui.onNodeWithText("Patients").performClick()
        awaitText("Advanced filters")
        ui.onNodeWithText("Advanced filters").performClick()
        ui.onNodeWithText("Allergy field recorded").performClick()
        ui.onNodeWithText("Apply filters").performClick()
        awaitText("Filters  ·  1")
        awaitText("Casey Sample")
        ui.onNodeWithText("Avery Sample").assertDoesNotExist()
        ui.onNodeWithText("Schedule").performClick()
        awaitText("Week")
        ui.onNodeWithText("Week").performClick()
        awaitText("Mo")
        ui.onNodeWithContentDescription("Next week").performClick()
        awaitText("Go to today")
        ui.onNodeWithText("Month").performClick()
        awaitText("Mo")
        ui.onNodeWithText("Go to today").performClick()
        awaitText("Mo")
        snapshot("calendar-phone")
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun dashboardShowsRealCareActivity() {
        openChart(Dentition.PERMANENT, ThemeMode.LIGHT)
        val exam = runBlocking { LocalDentalRepository(database).exams(1).first().first() }
        runBlocking {
            FinanceRepository(database).care.plan(1, exam.id, 36, Condition.CROWN, emptySet(), "Sample")
        }
        ui.onNodeWithContentDescription("Back to patient").performClick()
        awaitText("Patient profile")
        ui.onNodeWithText("Dashboard").performClick()
        awaitText("Most common treatments")
        awaitText("0 of 1")
        ui.onNodeWithText("Filling").performScrollTo().assertIsDisplayed()
        snapshot("clinical-activity")
    }

    @Test @Config(qualifiers = "w390dp-h840dp-port-mdpi")
    fun phonePagesAndResetsWhenSearchChanges() {
        workspace(ThemeMode.DARK)
        val patients = LocalPatientRepository(database)
        runBlocking {
            repeat(54) {
                patients.add(PatientInfo("Synthetic $it", "1990-01-01", phone = "20255502" + it.toString().padStart(2, '0')))
            }
        }
        ui.onNodeWithText("Patients").performClick()
        // The header appears before Room emits results. Wait for the register itself to
        // contain a row, since the outgoing dashboard can show the same recent patient.
        fun openSecondPage() {
            val populated = hasScrollToIndexAction() and hasAnyDescendant(hasText(searchLabel)) and
                hasAnyDescendant(hasText("Synthetic 53"))
            ui.waitUntil(15_000) { ui.onAllNodes(populated).fetchSemanticsNodes().size == 1 }
            ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Next patients"))
            ui.onNodeWithText("Next patients").performClick()
            awaitText("Previous patients")
            awaitText("Synthetic 3")
        }
        openSecondPage()
        ui.onNodeWithText("Previous patients").performClick()
        openSecondPage()
        // The newest patient's ID is before the current cursor. Searching must reset it.
        ui.onNodeWithText(searchLabel).performTextInput("TD-000055")
        awaitText("Synthetic 53")
        ui.onNodeWithText("Previous patients").assertDoesNotExist()
        ui.onNodeWithText("Synthetic 3").assertDoesNotExist()
    }

    @Test @Config(qualifiers = "w1024dp-h700dp-land-mdpi")
    fun tabletRecoveryControlsAndProtectedExport() {
        val documents = Documents()
        workspace(ThemeMode.LIGHT, documents = documents)
        ui.onNodeWithText("Settings").performClick()
        awaitText("Verify backup")
        ui.onNodeWithText("Verify backup").performScrollTo().assertIsDisplayed()
        snapshot("recovery-tablet")
        ui.onNodeWithText("Backup history").performScrollTo().assertIsDisplayed()
        ui.runOnIdle { documents.pending = Transfer(Operation.INVOICE, id = 1, revision = 1) to android.net.Uri.EMPTY }
        awaitText("Export passphrase")
        ui.onNodeWithText("Confirm").performClick()
        ui.onNodeWithText("Use a matching passphrase", substring = true).assertExists()
        snapshot("export-tablet")
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Export passphrase").assertDoesNotExist()
    }
}
