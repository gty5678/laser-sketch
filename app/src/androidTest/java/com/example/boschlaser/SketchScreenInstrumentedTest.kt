package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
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

    private val style = SketchScreenStyle(Color.White, 8.dp, 52.dp, 10.dp, 14.dp, 14.dp, 12.dp, 12.dp)

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun Rect.toComposeRect() = Rect(left, top, right, bottom)

    @Test fun insetsAndPropertyHeightPositionOverlaysWithoutChangingCanvas() {
        val showProperties = mutableStateOf(false)
        val propertyHeight = mutableStateOf(80.dp)
        var canvasClicks = 0
        var propertyClicks = 0
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                SketchScreen(showProperties.value, 20.dp, 30.dp, style, showEditToolbar = true,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas").clickable { canvasClicks++ }) },
                    toolbar = { Box(Modifier.fillMaxWidth().height(56.dp).testTag("toolbar")) },
                    editToolbar = { Box(Modifier.fillMaxSize().testTag("edit-toolbar")) },
                    actions = { Box(Modifier.size(120.dp, 56.dp).testTag("actions")) },
                    selectionActions = { Box(Modifier.size(56.dp, 120.dp).testTag("selection-actions")) },
                    gridSnap = { Box(Modifier.size(100.dp, 32.dp).testTag("snap")) },
                    properties = { Box(Modifier.fillMaxWidth().height(propertyHeight.value).testTag("properties")
                        .clickable { propertyClicks++ }) }, dialogs = {})
            }
        }
        val canvas = bounds("canvas")
        val density = canvas.height / 500f
        compose.onNodeWithTag("canvas").assertWidthIsEqualTo(300.dp).assertHeightIsEqualTo(500.dp)
        val toolbar = bounds("toolbar")
        val edit = bounds("edit-toolbar")
        val topOverlay = bounds("sketch-top-overlay")
        assertEquals(canvas.top + 20 * density, toolbar.top, 1f)
        assertEquals(toolbar.bottom, edit.top, 1f)
        assertEquals(52 * density, edit.height, 1f)
        assertEquals(edit.bottom, topOverlay.bottom, 1f)
        val actions = bounds("actions")
        assertEquals(topOverlay.bottom + 8 * density, actions.top, 1f)
        assertEquals(canvas.right - 10 * density, actions.right, 1f)
        val selection = bounds("selection-actions")
        assertEquals(canvas.right - 14 * density, selection.right, 1f)
        val snap = bounds("snap")
        assertEquals(canvas.bottom - 44 * density, snap.bottom, 1f)
        assertEquals(canvas.center.x, snap.center.x, 1f)
        assertTrue("Right actions start below the top action row", selection.top >= actions.bottom + 8 * density - 1f)
        assertTrue("Right actions stay above bottom controls", selection.bottom <= snap.top + 1f)
        assertEquals((actions.bottom + 8 * density + snap.top) / 2f, selection.center.y, 1f)
        compose.onNodeWithTag("properties").assertDoesNotExist()
        // Tools and the top overlay must not pass hits through to the canvas.
        compose.onNodeWithTag("toolbar").performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, canvasClicks) }
        compose.runOnIdle { showProperties.value = true }
        fun checkPanel() {
            val property = bounds("properties")
            val movedSnap = bounds("snap")
            assertEquals(canvas.bottom - 44 * density, property.bottom, 1f)
            assertEquals(canvas.left + 12 * density, property.left, 1f)
            assertEquals(canvas.right - 12 * density, property.right, 1f)
            assertEquals(property.top - 12 * density, movedSnap.bottom, 1f)
            assertTrue(property.top >= edit.bottom)
            assertTrue("Right actions must not overlap properties", !selection.toComposeRect().overlaps(property.toComposeRect()))
            assertTrue("Top actions must not overlap properties", !actions.toComposeRect().overlaps(property.toComposeRect()))
            assertTrue("Top actions must not overlap right actions", !actions.toComposeRect().overlaps(selection.toComposeRect()))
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
        assertTrue("Tall properties stay below the top overlay", bounded.top >= edit.bottom)
        assertFalse(actions.toComposeRect().overlaps(bounded.toComposeRect()))
        assertFalse(selection.toComposeRect().overlaps(bounded.toComposeRect()))
        compose.runOnIdle { showProperties.value = false }
        compose.onNodeWithTag("properties").assertDoesNotExist()
        assertEquals(snap, bounds("snap"))
        compose.onNodeWithTag("canvas").performClick()
        compose.runOnIdle { assertEquals(1, canvasClicks) }
    }

    @Test fun emptySecondaryRowConsumesNoHeightAndMultilineGuidanceKeepsActionsBelowIt() {
        val showEditToolbar = mutableStateOf(false)
        val guidanceLines = mutableStateOf(0)
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                SketchScreen(false, 10.dp, 10.dp, style, showEditToolbar = showEditToolbar.value,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas")) },
                    toolbar = { Box(Modifier.fillMaxWidth().height(48.dp).testTag("toolbar")) },
                    editToolbar = { Box(Modifier.fillMaxSize().testTag("edit-toolbar")) },
                    actions = { Box(Modifier.size(64.dp, 56.dp).testTag("actions")) },
                    selectionActions = {},
                    gridSnap = { Box(Modifier.size(100.dp, 32.dp).testTag("snap")) },
                    properties = {}, dialogs = {},
                    guidance = {
                        if (guidanceLines.value > 0) Text(List(guidanceLines.value) { "Guidance line $it" }.joinToString("\n"))
                    })
            }
        }
        val canvas = bounds("canvas")
        val density = canvas.height / 500f
        compose.onNodeWithTag("edit-toolbar").assertDoesNotExist()
        val toolbar = bounds("toolbar")
        val actions = bounds("actions")
        val initialOverlay = bounds("sketch-top-overlay")
        assertEquals(canvas.top + 10 * density + 48 * density, toolbar.bottom, 1f)
        assertEquals(toolbar.bottom, initialOverlay.bottom, 1f)
        assertEquals(initialOverlay.bottom + 8 * density, actions.top, 1f)
        compose.runOnIdle { guidanceLines.value = 4 }
        compose.waitForIdle()
        val toolbarAfterLines = bounds("toolbar")
        val withLinesOverlay = bounds("sketch-top-overlay")
        val withLinesActions = bounds("actions")
        assertEquals(toolbar.bottom, toolbarAfterLines.bottom, 1f)
        assertEquals(toolbar.bottom, bounds("sketch-guidance").top, 1f)
        assertTrue("Four guidance lines expand the actual top overlay", withLinesOverlay.bottom > initialOverlay.bottom)
        assertEquals(withLinesOverlay.bottom + 8 * density, withLinesActions.top, 1f)
        compose.runOnIdle { showEditToolbar.value = true }
        compose.waitForIdle()
        val edit = bounds("edit-toolbar")
        val toolbarWithEdit = bounds("toolbar")
        assertEquals(toolbarWithEdit.bottom, edit.top, 1f)
        assertEquals(52 * density, edit.height, 1f)
        val shownOverlay = bounds("sketch-top-overlay")
        assertEquals(withLinesOverlay.bottom + 52 * density, shownOverlay.bottom, 1f)
        assertEquals(shownOverlay.bottom + 8 * density, bounds("actions").top, 1f)
        assertEquals(canvas, bounds("canvas"))
    }

    @Test fun cameraMappingStaysStableWhenPropertiesExpandAndCollapse() {
        val showProperties = mutableStateOf(false)
        compose.setContent {
            Box(Modifier.requiredSize(300.dp, 500.dp)) {
                SketchScreen(showProperties.value, 20.dp, 30.dp, style,
                    canvas = { Box(Modifier.fillMaxSize().testTag("canvas")) },
                    toolbar = { Box(Modifier.fillMaxWidth().height(56.dp)) },
                    editToolbar = { Box(Modifier.fillMaxSize()) },
                    actions = { Box(Modifier.size(120.dp, 56.dp)) },
                    selectionActions = { Box(Modifier.size(56.dp, 120.dp)) },
                    gridSnap = { Box(Modifier.size(100.dp, 32.dp)) },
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
}
