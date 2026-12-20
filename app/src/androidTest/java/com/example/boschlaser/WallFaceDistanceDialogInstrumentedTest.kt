package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.DimensionInputLabels
import com.example.boschlaser.ui.DimensionInputPanel
import com.example.boschlaser.ui.DimensionInputState
import com.example.boschlaser.ui.DimensionRecentValue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WallFaceDistanceDialogInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val labels = DimensionInputLabels(
        title = "Dimension fixture", valueLabel = "Value fixture", unit = "mm",
        fixedLabel = "Fixed fixture", movingLabel = "Moving fixture",
        applyLabel = "Apply fixture", cancelLabel = "Cancel fixture",
        recentLabel = "Recent fixture", errorInvalid = "Error fixture", errorGeometry = "Error fixture")

    @Test fun recentMeasurementsRefreshAndOnlySubmitAfterApply() {
        val recent = mutableStateOf(listOf(
            DimensionRecentValue("m4", "500 mm", "500", 500.4), DimensionRecentValue("m3", "1000 mm", "1000", 1000.0),
            DimensionRecentValue("m2", "2000 mm", "2000", 2000.0), DimensionRecentValue("m1", "3000 mm", "3000", 3000.0)))
        val submitted = mutableListOf<String>()
        compose.setContent { MaterialTheme {
            val state = remember { DimensionInputState("900", false) }
            DimensionInputPanel(state, labels, "Wall 1 · left side", "Wall 2 · right side",
                onApply = { submitted += state.text.text; false }, onDismiss = {},
                recentValues = recent.value)
        } }
        compose.onNodeWithText("500 mm").assertDoesNotExist()
        compose.onNodeWithText("2000 mm").performClick()
        compose.onNodeWithContentDescription("Value fixture").assertTextContains("2000")
        compose.runOnIdle { assertEquals(emptyList<String>(), submitted) }
        compose.onNodeWithText("Apply fixture").performClick()
        compose.onNodeWithText("Error fixture").assertIsDisplayed()
        compose.runOnIdle { recent.value = listOf(
            DimensionRecentValue("m5", "4000 mm", "4000", 4000.0), DimensionRecentValue("m4b", "3000 mm", "3000", 3000.0),
            DimensionRecentValue("m2", "2000 mm", "2000", 2000.0)) }
        compose.onNodeWithText("1000 mm").assertDoesNotExist()
        compose.onNodeWithText("4000 mm").performClick()
        compose.onNodeWithText("Error fixture").assertDoesNotExist()
        compose.onNodeWithContentDescription("Value fixture").performImeAction()
        compose.runOnIdle { assertEquals(listOf("2000", "4000"), submitted) }
    }

    @Test fun sameValueRecordsKeepStableKeysAndApplyOnlySubmitsOnce() {
        val submitted = mutableListOf<Double>()
        var applied = false
        compose.setContent { MaterialTheme {
            val state = remember { DimensionInputState("3000", false) }
            DimensionInputPanel(state, labels, "Wall 1 · left side", "Wall 2 · right side",
                onApply = { submitted += it; applied = true; true }, onDismiss = {},
                recentValues = listOf(DimensionRecentValue("first", "3000 mm", "3000", 3000.0),
                    DimensionRecentValue("second", "3000 mm", "3000", 3000.0)))
        } }
        compose.onNodeWithTag("dimension-recent-first").assertExists()
        compose.onNodeWithTag("dimension-recent-second").assertExists()
        compose.onNodeWithText("Apply fixture").performClick()
        compose.onNodeWithContentDescription("Value fixture").performImeAction()
        compose.runOnIdle {
            assertEquals(listOf(3000.0), submitted)
            assertEquals(true, applied)
        }
    }
}
