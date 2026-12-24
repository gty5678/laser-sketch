package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.SketchScreen
import com.example.boschlaser.ui.SketchScreenStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchScreenInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val style = SketchScreenStyle(Color.White, 8.dp, 12.dp, 12.dp)

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun Rect.toComposeRect() = Rect(left, top, right, bottom)

    @Test fun floatingDoorDeleteConsumesTapAndHidesDuringEditing() {
        val properties = mutableStateOf(false)
        val editing = mutableStateOf(false)
        var taps = 0
        var deleted = ""
        compose.setContent {
            SketchScreen(properties.value, 0.dp, 20.dp, style,
                canvas = { Box(Modifier.fillMaxSize().clickable { taps++ }) },
                commandBar = {}, mainToolbar = {}, properties = {}, dialogs = {},
                contextRow = { Box(Modifier.fillMaxSize().testTag("quick")) },
                bottomEditor = if (editing.value) { {} } else null,
                floatingDelete = com.example.boschlaser.ui.SketchFloatingDelete("door1", "delete") { deleted = it })
        }
        val button = compose.onNodeWithContentDescription("delete")
        button.assertIsDisplayed().assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
        assertTrue(button.fetchSemanticsNode().boundsInRoot.bottom < bounds("quick").top)
        button.performTouchInput { click() }
        compose.runOnIdle {
            assertEquals("door1", deleted)
            assertEquals(0, taps)
            properties.value = true
        }
        button.assertDoesNotExist()
        compose.runOnIdle { properties.value = false; editing.value = true }
        button.assertDoesNotExist()
    }

    @Test fun insetsAndPropertyHeightPositionOverlaysWithoutChangingCanvas() {
        val showProperties = mutableStateOf(false)
        val propertyHeight = mutableStateOf(80.dp)
        var canvasClicks = 0
        var propertyClicks = 0
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                SketchScreen(showProperties = showProperties.value, topInset = 20.dp, bottomInset = 30.dp, style = style,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas").clickable { canvasClicks++ }) },
                    commandBar = { Box(Modifier.fillMaxWidth().height(48.dp).testTag("command-bar")
                        .clickable { canvasClicks += 1000 }) },
                    mainToolbar = { Box(Modifier.fillMaxWidth().height(56.dp).testTag("main-toolbar")
                        .clickable { canvasClicks += 100 }) },
                    properties = { Box(Modifier.fillMaxWidth().height(propertyHeight.value).testTag("properties")
                        .clickable { propertyClicks++ }) },
                    dialogs = {})
            }
        }
        val canvas = bounds("canvas")
        val density = canvas.height / 500f
        compose.onNodeWithTag("canvas").assertWidthIsEqualTo(300.dp).assertHeightIsEqualTo(500.dp)
        val command = bounds("command-bar")
        val topOverlay = bounds("sketch-top-overlay")
        val main = bounds("main-toolbar")
        assertEquals(canvas.top + 20 * density, command.top, 1f)
        assertEquals(48 * density, command.height, 1f)
        assertEquals(command.bottom, topOverlay.bottom, 1f)
        assertEquals(56 * density, main.height, 1f)
        assertEquals(canvas.bottom, main.bottom, 1f)
        compose.onNodeWithTag("properties").assertDoesNotExist()
        // Top command bar must not pass hits through to the canvas.
        compose.onNodeWithTag("command-bar").performTouchInput { click() }
        compose.onNodeWithTag("sketch-top-overlay").performTouchInput { click(Offset(width / 2f, height - 1f)) }
        compose.runOnIdle { assertEquals(1000, canvasClicks) }
        compose.runOnIdle { canvasClicks = 0; showProperties.value = true }
        fun checkPanel() {
            val property = bounds("properties")
            val movedMain = bounds("main-toolbar")
            assertEquals(canvas.bottom, movedMain.bottom, 1f)
            // The property panel sits above the fixed main toolbar plus the property gap and bottom inset.
            assertEquals(movedMain.top - 12 * density, property.bottom, 1f)
            assertEquals(canvas.left + 12 * density, property.left, 1f)
            assertEquals(canvas.right - 12 * density, property.right, 1f)
            assertTrue(property.top >= topOverlay.bottom - 1f)
            assertTrue(!property.toComposeRect().overlaps(movedMain.toComposeRect()))
            assertEquals(canvas, bounds("canvas"))
        }
        checkPanel()
        compose.runOnIdle { propertyHeight.value = 140.dp }
        checkPanel()
        compose.onNodeWithTag("properties").performClick()
        compose.runOnIdle { assertEquals(1, propertyClicks); assertEquals(0, canvasClicks) }
        compose.runOnIdle { propertyHeight.value = 440.dp }
        val bounded = bounds("properties")
        assertTrue("Tall properties are capped to the remaining space", bounded.height < 440 * density)
        assertTrue("Tall properties stay below the top overlay", bounded.top >= topOverlay.bottom - 1f)
        assertFalse(bounded.toComposeRect().overlaps(bounds("main-toolbar").toComposeRect()))
        compose.runOnIdle { showProperties.value = false }
        compose.onNodeWithTag("properties").assertDoesNotExist()
        compose.onNodeWithTag("canvas").performClick()
        compose.runOnIdle { assertEquals(1, canvasClicks) }
    }

    @Test fun multilineGuidanceExpandsTheActualTopOverlayWithoutResizingCanvas() {
        val guidanceLines = mutableStateOf(0)
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                SketchScreen(false, 10.dp, 10.dp, style,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas")) },
                    commandBar = { Box(Modifier.fillMaxWidth().height(48.dp).testTag("command-bar")) },
                    mainToolbar = { Box(Modifier.fillMaxWidth().height(56.dp).testTag("main-toolbar")) },
                    properties = {}, dialogs = {},
                    guidance = {
                        if (guidanceLines.value > 0) Text(List(guidanceLines.value) { "Guidance line $it" }.joinToString("\n"))
                    })
            }
        }
        val canvas = bounds("canvas")
        val density = canvas.height / 500f
        val command = bounds("command-bar")
        val initialOverlay = bounds("sketch-top-overlay")
        assertEquals(canvas.top + 10 * density + 48 * density, command.bottom, 1f)
        assertEquals(command.bottom, initialOverlay.bottom, 1f)
        compose.runOnIdle { guidanceLines.value = 4 }
        compose.waitForIdle()
        val withLinesOverlay = bounds("sketch-top-overlay")
        assertEquals(command.bottom, bounds("command-bar").bottom, 1f)
        assertEquals(command.bottom, bounds("sketch-guidance").top, 1f)
        assertTrue("Four guidance lines expand the actual top overlay", withLinesOverlay.bottom > initialOverlay.bottom)
        assertEquals(canvas, bounds("canvas"))
        assertEquals(canvas.bottom, bounds("main-toolbar").bottom, 1f)
    }

    @Test fun cameraMappingStaysStableWhenPropertiesExpandAndCollapse() {
        val showProperties = mutableStateOf(false)
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                SketchScreen(showProperties.value, 20.dp, 30.dp, style,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas")) },
                    commandBar = { Box(Modifier.fillMaxWidth().height(48.dp)) },
                    mainToolbar = { Box(Modifier.fillMaxWidth().height(56.dp)) },
                    properties = { Box(Modifier.fillMaxWidth().height(200.dp)) }, dialogs = {})
            }
        }
        val before = bounds("canvas")
        compose.runOnIdle { showProperties.value = true }
        compose.waitForIdle()
        assertEquals(before, bounds("canvas"))
        compose.runOnIdle { showProperties.value = false }
        compose.waitForIdle()
        assertEquals(before, bounds("canvas"))
    }

    @Test fun newChromeStacksCommandContextMainToolbarWithoutResizingCanvasOrAddingBlankRows() {
        val showProperties = mutableStateOf(false)
        val showContext = mutableStateOf(false)
        var canvasClicks = 0
        var contextClicks = 0
        compose.setContent {
            Box(Modifier.requiredSize(360.dp, 760.dp)) {
                SketchScreen(showProperties.value, 0.dp, 0.dp, style,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas").clickable { canvasClicks++ }) },
                    commandBar = { Box(Modifier.fillMaxWidth().height(48.dp).testTag("command-bar")) },
                    contextRow = if (showContext.value && !showProperties.value) {
                        { Box(Modifier.fillMaxWidth().height(48.dp).testTag("context-row")
                            .clickable { contextClicks++ }) }
                    } else null,
                    mainToolbar = { Box(Modifier.fillMaxWidth().height(56.dp).testTag("main-toolbar")) },
                    properties = { Box(Modifier.fillMaxWidth().height(120.dp).testTag("properties")) },
                    dialogs = {})
            }
        }
        val canvas = bounds("canvas")
        val density = canvas.height / 760f
        compose.onNodeWithTag("canvas").assertWidthIsEqualTo(360.dp).assertHeightIsEqualTo(760.dp)
        val command = bounds("command-bar")
        val main = bounds("main-toolbar")
        assertEquals(canvas.left, command.left, 1f)
        assertEquals(canvas.right, command.right, 1f)
        assertEquals(48 * density, command.height, 1f)
        assertEquals(56 * density, main.height, 1f)
        assertEquals(canvas.bottom, main.bottom, 1f)
        compose.onNodeWithTag("context-row").assertDoesNotExist()
        // Empty context row is not built and leaves zero height; empty selection net height is 656 dp.
        assertEquals(760 * density - command.height - main.height, main.top - command.bottom, 1f)
        compose.onNodeWithTag("sketch-context-row").assertDoesNotExist()
        // The stacked bottom bars cannot overlap the top command bar.
        assertTrue(command.bottom <= main.top)
        compose.onNodeWithTag("command-bar").performTouchInput { click() }
        compose.onNodeWithTag("main-toolbar").performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, canvasClicks) }
        compose.runOnIdle { showContext.value = true }
        compose.waitForIdle()
        val context = bounds("context-row")
        val mainWithContext = bounds("main-toolbar")
        assertEquals(48 * density, context.height, 1f)
        assertEquals(canvas.bottom, mainWithContext.bottom, 1f)
        assertEquals(context.bottom, mainWithContext.top, 1f)
        assertEquals(760 * density - command.height - context.height - mainWithContext.height,
            context.top - command.bottom, 1f)
        assertTrue("Context row stays above main toolbar and below top bar", command.bottom <= context.top)
        assertEquals(canvas, bounds("canvas"))
        compose.onNodeWithTag("context-row").performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, contextClicks); assertEquals(0, canvasClicks) }
        compose.runOnIdle { showProperties.value = true }
        compose.waitForIdle()
        compose.onNodeWithTag("context-row").assertDoesNotExist()
        val property = bounds("properties")
        val mainWithProperties = bounds("main-toolbar")
        assertEquals(canvas.bottom, mainWithProperties.bottom, 1f)
        assertTrue("Detailed panel replaces the quick row above the fixed toolbar", property.bottom <= mainWithProperties.top)
        assertEquals(120 * density, property.height, 1f)
        assertEquals(property.bottom, mainWithProperties.top - 12 * density, 1f)
        assertFalse(property.toComposeRect().overlaps(mainWithProperties.toComposeRect()))
        assertEquals(canvas, bounds("canvas"))
        compose.runOnIdle { showProperties.value = false }
        compose.waitForIdle()
        assertEquals(context, bounds("context-row"))
        assertEquals(canvas, bounds("canvas"))
    }
}
