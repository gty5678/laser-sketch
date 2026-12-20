package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.AnnotationScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnnotationScreenInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    @Test fun canvasFillsPageAndBottomInputMutuallyExcludesContextAndToolbar() {
        val showProperties = mutableStateOf(false)
        val showInput = mutableStateOf(false)
        var canvasClicks = 0
        var propertyClicks = 0
        var contextClicks = 0
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                AnnotationScreen(
                    background = Color.White,
                    topBar = { Box(Modifier.fillMaxWidth().height(48.dp).testTag("topbar")) },
                    contextBar = { Box(Modifier.fillMaxWidth().height(44.dp).testTag("context").clickable { contextClicks++ }) },
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas").clickable { canvasClicks++ }) },
                    properties = { if (showProperties.value) {
                        Box(Modifier.fillMaxWidth().height(100.dp).testTag("properties").clickable { propertyClicks++ })
                    } },
                    bottomBar = { Box(Modifier.fillMaxWidth().height(56.dp).testTag("bottom")) },
                    bottomInput = if (showInput.value) {
                        { Box(Modifier.fillMaxWidth().height(180.dp).testTag("input")) }
                    } else null,
                )
            }
        }
        compose.onNodeWithTag("canvas").assertWidthIsEqualTo(300.dp).assertHeightIsEqualTo(500.dp)
        val originalCanvas = compose.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot
        val topBar = compose.onNodeWithTag("topbar").fetchSemanticsNode().boundsInRoot
        val bottomBar = compose.onNodeWithTag("bottom").fetchSemanticsNode().boundsInRoot
        assertEquals(originalCanvas.top, topBar.top, 1f)
        assertEquals(originalCanvas.bottom, bottomBar.bottom, 1f)
        compose.onNodeWithTag("context").performClick()
        compose.runOnIdle { assertEquals(1, contextClicks); assertEquals(0, canvasClicks) }
        compose.runOnIdle { showProperties.value = true }
        val properties = compose.onNodeWithTag("properties").fetchSemanticsNode().boundsInRoot
        assertEquals(originalCanvas, compose.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot)
        assertEquals(bottomBar.top, properties.bottom, 1f)
        compose.onNodeWithTag("properties").performClick()
        compose.runOnIdle { assertEquals(1, propertyClicks); assertEquals(0, canvasClicks) }
        compose.runOnIdle { showInput.value = true }
        compose.onNodeWithTag("input").assertIsDisplayed()
        compose.onNodeWithTag("bottom").assertDoesNotExist()
        compose.onNodeWithTag("context").assertDoesNotExist()
        compose.onNodeWithTag("properties").assertDoesNotExist()
        assertEquals(originalCanvas, compose.onNodeWithTag("canvas").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { showInput.value = false }
        compose.onNodeWithTag("bottom").assertIsDisplayed()
        compose.onNodeWithTag("canvas").performClick()
        compose.runOnIdle { assertEquals(1, canvasClicks) }
    }
}
