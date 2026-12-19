package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.DrawingSettingsDialog
import com.example.boschlaser.ui.DrawingSettingsLabels
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawingSettingsDialogInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val labels = DrawingSettingsLabels("Settings fixture", "Grid fixture", "Grid hint",
        "Magnifier fixture", "Magnifier hint", "Apply fixture", "Cancel fixture", "Automatic dimensions fixture",
        "Invalid grid", "Invalid magnifier", showAnnotations = "Show annotations",
        groupDrawing = "Drawing group", groupAnnotation = "Annotation group", groupLighting = "Lighting group",
        summaryDrawing = "%1\$s · %2\$s", summaryAnnotation = "%1\$s · %2\$s", summaryLighting = "%1\$s · %2\$s",
        onLabel = "On", offLabel = "Off")

    @Test fun groupedDraftsValidateTogetherExpandErrorsAndCancelWithoutSideEffects() {
        val visible = mutableStateOf(true)
        val applied = mutableListOf<Triple<String, String, Boolean>>()
        val visibility = mutableListOf<Boolean>()
        var dismissed = 0
        compose.setContent { MaterialTheme { if (visible.value) {
            DrawingSettingsDialog("100", "2.6", true, labels,
                { grid, magnifier, automatic, show -> visibility += show; applied += Triple(grid, magnifier, automatic); visible.value = false },
                { dismissed++; visible.value = false })
        } } }
        // Only the common Drawing group is expanded first; other groups show summaries and keep drafts.
        compose.onNodeWithContentDescription("Automatic dimensions fixture").assertDoesNotExist()
        compose.onNodeWithText("Drawing group").assertIsDisplayed()
        compose.onNodeWithText("Annotation group").assertIsDisplayed()
        compose.onNodeWithText("Lighting group").assertIsDisplayed()
        compose.onNodeWithContentDescription("Grid fixture").performTextReplacement("250.25")
        compose.onNodeWithContentDescription("Magnifier fixture").performTextReplacement("")
        compose.onNodeWithText("Annotation group").performClick()
        compose.onNodeWithText("Automatic dimensions fixture").performScrollTo().assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("Show annotations").performScrollTo().assertIsOn().performClick().assertIsOff()
        compose.onNodeWithText("Automatic dimensions fixture").assertIsNotEnabled()
        // Collapsing a group keeps its drafts while hidden.
        compose.onNodeWithText("Drawing group").performClick()
        compose.onNodeWithContentDescription("Grid fixture").assertDoesNotExist()
        compose.onNodeWithText("Apply fixture").performClick()
        // Hidden error group auto-expands and keeps the draft for correction.
        compose.onNodeWithContentDescription("Grid fixture").assertExists().assertTextContains("250.25")
        compose.onNodeWithText("Invalid magnifier").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, applied.size); assertEquals(0, visibility.size) }
        compose.onNodeWithContentDescription("Magnifier fixture").performTextReplacement("3")
        compose.onNodeWithText("Apply fixture").performClick()
        compose.runOnIdle { assertEquals(listOf(Triple("250.25", "3", false)), applied); assertEquals(listOf(false), visibility); visible.value = true }
        compose.onNodeWithContentDescription("Grid fixture").assertTextContains("100")
        compose.onNodeWithText("Annotation group").performClick()
        compose.onNodeWithText("Automatic dimensions fixture").performScrollTo().assertIsOn()
        compose.onNodeWithText("Show annotations").performScrollTo().assertIsOn()
        compose.onNodeWithText("Cancel fixture").performClick()
        compose.runOnIdle { assertEquals(1, dismissed); assertEquals(1, applied.size) }
        compose.onNodeWithText("Settings fixture").assertDoesNotExist()
    }
}
