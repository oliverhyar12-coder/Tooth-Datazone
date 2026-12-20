package com.datazone.tooth

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.activity.ComponentActivity
import androidx.core.view.drawToBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.datazone.tooth.core.security.CredentialVault
import com.datazone.tooth.data.database.DatabaseFactory
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.data.repository.SessionGateway
import com.datazone.tooth.data.repository.PatientSortStore
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.PatientInfo
import com.datazone.tooth.domain.Preferences
import com.datazone.tooth.domain.ThemeMode
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import com.datazone.tooth.presentation.auth.Welcome
import com.datazone.tooth.presentation.navigation.Workspace
import com.datazone.tooth.presentation.theme.ToothTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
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
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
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

    private fun workspace(mode: ThemeMode, more: Boolean = false) {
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
        val session = SessionViewModel(gateway, PatientSortStore(context))
        val open = Gate.Open(patients, clinic, Preferences(mode), false)
        ui.setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                ToothTheme(mode) { Workspace(open, session, false, null, false, {}) }
            }
        }
        awaitText("Casey Sample")
        ui.onNodeWithText("Welcome, Alex Example").assertIsDisplayed()
        ui.onNodeWithText("Active patients").assertIsDisplayed()
        ui.onNodeWithText("Added this month").assertExists()
        ui.onNodeWithText("Archived patients").assertExists()
        if (more) {
            ui.onNodeWithText("3").assertIsDisplayed()
            ui.onNodeWithText("4").assertIsDisplayed()
        } else ui.onAllNodesWithText("1").assertCountEquals(2)
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun landscapeTabletUsesSidebarAndOpensDetails() {
        workspace(ThemeMode.LIGHT, more = true)
        ui.onNodeWithText("Lock clinic").assertIsDisplayed()
        snapshot("tablet")
        ui.onNodeWithText("Casey Sample").performClick()
        awaitText("Overview")
        ui.onNodeWithText(searchLabel).assertIsDisplayed()
        ui.onAllNodesWithText("Casey Sample").assertCountEquals(2)
        ui.onNodeWithText("2025550102").assertIsDisplayed()
        ui.onNodeWithText("Allergies · Sample allergy").assertIsDisplayed()
        snapshot("register")
        ui.onAllNodesWithText("Planned").assertCountEquals(4)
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

    @Test @Config(qualifiers = "w960dp-h640dp-land-mdpi")
    fun compactTabletEditsMedicalHistoryAndNotesInDarkMode() {
        workspace(ThemeMode.DARK)
        ui.onNodeWithText("Casey Sample").performClick()
        awaitText("Overview")
        ui.onNodeWithText(searchLabel).assertIsDisplayed()
        snapshot("register-dark")
        ui.onNodeWithText("Medical history").performClick()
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
}
