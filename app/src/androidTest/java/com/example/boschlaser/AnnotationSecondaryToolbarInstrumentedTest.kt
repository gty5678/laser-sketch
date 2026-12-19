package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnnotationSecondaryToolbarInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    @Test fun combinedContextBarKeepsPhotoBoundsStableAndOffersFullStatus() {
        val state = mutableStateOf(0)
        compose.setContent { MaterialTheme {
            Box(Modifier.requiredSize(360.dp, 600.dp)) {
                AnnotationScreen(Color.White, 12.dp, 10.dp,
                    toolbar = { Box(Modifier.fillMaxWidth().height(48.dp)) },
                    contextBar = { AnnotationContextBar(
                        status = when (state.value) {
                            0 -> "Placement step fixture"
                            1 -> "Selected dimension fixture with a much longer status"
                            else -> "Move gesture hint fixture"
                        },
                        detailTitle = "Details fixture", closeLabel = "Close fixture") {
                        if (state.value == 0) PlacementOptions(true, false, "Placement", "Single", "Continuous", {})
                    } },
                    canvas = { Box(Modifier.fillMaxSize().testTag("photo")) }, actions = {}, properties = {
                        if (state.value == 4) AnnotationEditingPanel {
                            AnnotationDimensionMenu("Dimension", "120 mm", "Done", 1) { Text("Quantity editor") }
                        }
                    })
            }
        } }
        val photo = compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot
        val tools = compose.onNodeWithTag("annotation-context-bar").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("annotation-context-bar").assertHeightIsEqualTo(48.dp)
        compose.onNodeWithContentDescription("Continuous").assertIsDisplayed()
        compose.onNodeWithContentDescription("Details fixture").performClick()
        compose.onNodeWithTag("annotation-status-detail").assertIsDisplayed()
        compose.onNodeWithText("Close fixture").performClick()
        compose.onNodeWithTag("annotation-status-detail").assertDoesNotExist()
        compose.runOnIdle { state.value = 1 }
        compose.onNodeWithContentDescription("Continuous").assertDoesNotExist()
        compose.onNodeWithText("Selected dimension fixture with a much longer status").assertIsDisplayed()
        assertEquals(photo, compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithTag("annotation-context-bar").assertHeightIsEqualTo(48.dp)
        compose.runOnIdle { state.value = 4 }
        compose.onNodeWithTag("annotation-editing-panel").assertIsDisplayed()
        compose.onNodeWithTag("annotation-property-handle").assertDoesNotExist()
        compose.onNodeWithText("Quantity editor").assertDoesNotExist()
        compose.onNodeWithTag("annotation-dimension-menu").performClick()
        compose.onNodeWithText("Quantity editor").assertIsDisplayed()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Quantity editor").assertDoesNotExist()
        assertEquals(photo, compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot)
        assertEquals(tools, compose.onNodeWithTag("annotation-context-bar").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun largeFontUsesOneWindowHeightAcrossToolStatesWithoutMovingPhoto() {
        val state = mutableStateOf(0)
        compose.setContent { MaterialTheme {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
                Box(Modifier.requiredSize(360.dp, 600.dp)) {
                    AnnotationScreen(Color.White, 12.dp, 10.dp,
                        toolbar = { Box(Modifier.fillMaxWidth().height(48.dp)) },
                        contextBar = { AnnotationContextBar("Status $state", "Details", "Close") {
                            if (state.value == 0) PlacementOptions(true, false, "Placement", "Single", "Continuous", {})
                        } },
                        canvas = { Box(Modifier.fillMaxSize().testTag("photo")) }, actions = {}, properties = {})
                }
            }
        } }
        compose.onNodeWithTag("annotation-context-bar").assertHeightIsEqualTo(64.dp)
        val photo = compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { state.value = 1 }
        compose.onNodeWithTag("annotation-context-bar").assertHeightIsEqualTo(64.dp)
        assertEquals(photo, compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot)
    }
}
