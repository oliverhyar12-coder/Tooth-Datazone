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

    private fun workspace(mode: ThemeMode) {
        val patients = runBlocking {
            val repo = gateway.setup(clinic, "846291").patients
            repo.add(PatientInfo("Casey Sample", "2000-02-19", phone = "2025550102"))
            repo
        }
        val session = SessionViewModel(gateway)
        val open = Gate.Open(patients, clinic, Preferences(mode), false)
        ui.setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                ToothTheme(mode) { Workspace(open, session, false, null, false, {}) }
            }
        }
        awaitText("Casey Sample")
        ui.onNodeWithText("Welcome, Alex Example").assertIsDisplayed()
        ui.onNodeWithText("1").assertIsDisplayed()
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun landscapeTabletUsesSidebarAndOpensDetails() {
        workspace(ThemeMode.LIGHT)
        ui.onNodeWithText("Lock clinic").assertIsDisplayed()
        snapshot("tablet")
        ui.onNodeWithText("Casey Sample").performClick()
        awaitText("Patient information")
        ui.onNodeWithText("2025550102").assertIsDisplayed()
        ui.onNodeWithText("Edit").performScrollTo().performClick()
        awaitText("Edit patient")
        ui.onNodeWithText("Casey Sample").assertIsDisplayed()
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
        ui.onNodeWithText("Patients").assertIsDisplayed()
        ui.onNodeWithText("Lock clinic").assertDoesNotExist()
        snapshot("phone")
        ui.onNodeWithText("Add patient").performClick()
        awaitText("Full name")
        ui.onNodeWithText("Full name").performTextInput("Test Second")
        ui.onNodeWithText("Date of birth").performTextInput("1999-01-01")
        ui.onNodeWithText("Phone number").performTextInput("2025550103")
        ui.onNodeWithText("Save patient").performScrollTo().performClick()
        awaitText("Patient information")
        ui.onNodeWithText("Test Second").assertIsDisplayed()
        ui.onNodeWithText("Patients").performClick()
        awaitText("Name, phone or ID")
        ui.onNodeWithText("Name, phone or ID").performTextInput("Casey")
        awaitText("Casey Sample")
        ui.onNodeWithText("Test Second").assertDoesNotExist()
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
