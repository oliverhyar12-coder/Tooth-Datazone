package com.datazone.tooth

import android.app.Application
import android.view.MotionEvent
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.DialogWindowProvider
import com.datazone.tooth.domain.ThemeMode
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.theme.ToothTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClinicalDialogTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test @Config(qualifiers = "w640dp-h320dp-land-mdpi")
    fun shortLandscapeDialogKeepsFieldsErrorsAndActionsReachableAtLargeFont() {
        var confirmed = false
        ui.setContent {
            ToothTheme(ThemeMode.DARK) {
                CompositionLocalProvider(LocalDensity provides Density(1f, 1.6f)) {
                    GlassDialog("Review duplicate records", {}, "Save as separate patient",
                        error = "Confirm that the two records belong to different people.",
                        confirm = { confirmed = true }, dismissLabel = "Return to patient details") {
                        repeat(8) { Text("Fictional record $it") }
                    }
                }
            }
        }
        ui.onNodeWithText("Review duplicate records").assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        ui.onNodeWithText("Fictional record 7").performScrollTo().assertIsDisplayed()
        ui.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Return to patient details").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Save as separate patient").performScrollTo().assertIsDisplayed().performClick()
        ui.runOnIdle { assertTrue(confirmed) }
    }

    @Test fun protectedDialogRejectsObscuredTouchesBeforeTheyCanRefreshTheSession() {
        lateinit var window: Window
        var interactions = 0
        ui.setContent {
            CompositionLocalProvider(LocalTextInteraction provides { interactions++ }) {
                ToothTheme(ThemeMode.LIGHT) {
                    GlassDialog("Sensitive action", {}) {
                        window = (LocalView.current.parent as DialogWindowProvider).window
                        Text("Example")
                    }
                }
            }
        }
        ui.runOnIdle {
            assertTrue(window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            assertTrue(window.decorView.filterTouchesWhenObscured)
            assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, window.decorView.importantForAutofill)
            assertEquals(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS, window.decorView.importantForContentCapture)
            fun down(flags: Int): Boolean {
                val event = MotionEvent.obtain(1L, 2L, MotionEvent.ACTION_DOWN, 1,
                    arrayOf(MotionEvent.PointerProperties().apply { id = 0 }),
                    arrayOf(MotionEvent.PointerCoords().apply { x = 40f; y = 40f }),
                    0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, flags)
                return try { window.callback.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            assertFalse(down(MotionEvent.FLAG_WINDOW_IS_OBSCURED))
            assertFalse(down(MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))
            assertEquals(0, interactions)
            down(0)
            assertEquals(1, interactions)
        }
    }

    @Test fun loadingSwitchAndExpandableStatesHaveAccessibleDescriptions() {
        ui.setContent {
            ToothTheme(ThemeMode.LIGHT) {
                var enabled by remember { mutableStateOf(false) }
                Column {
                    LoadingSkeleton()
                    LabeledSwitch("Attach to invoice", enabled) { enabled = it }
                    ExpandableCard("History", "Clinical changes") { Text("Details") }
                }
            }
        }
        ui.onNodeWithContentDescription("Loading records").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate))
        ui.onNodeWithText("Attach to invoice").assertIsOff().performClick().assertIsOn()
        ui.onNodeWithText("History").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
            .performClick().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        ui.onNodeWithText("Details").assertIsDisplayed()
    }
}
