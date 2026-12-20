package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.shared.annotation.AnnotationKind
import com.example.boschlaser.shared.annotation.AnnotationMode
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnnotationSecondaryToolbarInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val labels = AnnotationEditorLabels(
        toolLabels = mapOf(
            AnnotationMode.MOVE to "Select", AnnotationMode.DIMENSION to "Dimension",
            AnnotationMode.TEXT to "Text", AnnotationMode.ANGLE to "Angle", AnnotationMode.AREA to "Area",
        ),
        toolDescriptions = mapOf(
            AnnotationMode.MOVE to "Select annotation", AnnotationMode.DIMENSION to "Dimension",
            AnnotationMode.TEXT to "Text", AnnotationMode.ANGLE to "Angle", AnnotationMode.AREA to "Area",
        ),
        toolHints = AnnotationMode.entries.associateWith { "Hint ${it.name}" },
        selectionLabels = AnnotationKind.entries.associateWith { "Selected ${it.name}" },
        waitingMeasurement = "Waiting for measurement",
        anglePoints = { "Angle $it" },
        areaPoints = { "Area $it" },
        back = "Back fixture", undo = "Undo fixture", redo = "Redo fixture", more = "More fixture",
        share = "Share fixture", saveAlbum = "Save fixture", help = "Help fixture",
        helpMessage = "Help message fixture", statusDetail = "Details fixture", close = "Close fixture",
        properties = "Properties fixture", deleteSelected = "Delete fixture",
        finish = "Finish fixture", cancel = "Cancel fixture",
        placement = "Placement", single = "Single", continuous = "Continuous",
    )

    private fun projection(mode: AnnotationMode = AnnotationMode.MOVE, selection: AnnotationKind? = null,
        areaPoints: Int = 0, waiting: Boolean = false, notice: AnnotationNoticeState = AnnotationNoticeState(),
        panel: Boolean = false, undo: Boolean = false, redo: Boolean = false): AnnotationChromeProjection =
        projectAnnotationChrome(AnnotationChromeInput(
            mode = mode, selectionKind = selection, pendingAreaPoints = areaPoints,
            waitingForMeasurement = waiting, notice = notice, propertyPanelOpen = panel,
            canUndoDocument = undo, canRedoDocument = redo, strings = labels.chromeStrings(),
        ))

    @Test fun topCommandBarStatusDetailUndoRedoAndMoreActionsFollowProjection() {
        val state = mutableStateOf(projection(mode = AnnotationMode.AREA, areaPoints = 2, undo = true))
        val actions = mutableListOf<String>()
        compose.setContent { MaterialTheme {
            AnnotationTopBar(
                mode = state.value.activeTool,
                projection = state.value,
                labels = labels,
                onBack = { actions += "back" },
                onUndo = { actions += "undo" },
                onRedo = { actions += "redo" },
                onShare = { actions += "share" },
                onSaveAlbum = { actions += "save" },
            )
        } }
        compose.onNodeWithContentDescription("Undo fixture").assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Redo fixture").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Select annotation").assertDoesNotExist()
        compose.onNodeWithTag("annotation-status").assertTextEquals("Area 2")
        compose.onNodeWithTag("annotation-status").performClick()
        compose.onNodeWithTag("annotation-status-detail").assertIsDisplayed()
        compose.onNodeWithText("Close fixture").performClick()
        compose.onNodeWithTag("annotation-status-detail").assertDoesNotExist()
        compose.onNodeWithContentDescription("More fixture").performClick()
        compose.onNodeWithContentDescription("Help fixture").performClick()
        compose.onNodeWithTag("annotation-help-detail").assertIsDisplayed()
        compose.onNodeWithText("Close fixture").performClick()
        compose.onNodeWithContentDescription("More fixture").performClick()
        compose.onNodeWithContentDescription("Share fixture").performClick()
        compose.onNodeWithContentDescription("More fixture").performClick()
        compose.onNodeWithContentDescription("Save fixture").performClick()
        compose.runOnIdle { assertEquals(listOf("undo", "share", "save"), actions) }
        compose.runOnIdle { state.value = projection(mode = AnnotationMode.MOVE, selection = AnnotationKind.DIMENSION, redo = true) }
        compose.onNodeWithContentDescription("Redo fixture").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("undo", "share", "save", "redo"), actions) }
        compose.onNodeWithContentDescription("More fixture").assertIsDisplayed()
    }

    @Test fun bottomContextShowsOnlyNeededActionsAndPhotoBoundsStayStable() {
        val state = mutableStateOf(projection(mode = AnnotationMode.MOVE))
        val selected = mutableListOf<String>()
        compose.setContent { MaterialTheme {
            Box(Modifier.requiredSize(320.dp, 600.dp)) {
                val current = state.value
                AnnotationScreen(
                    background = Color.White,
                    topBar = { AnnotationTopBar(current.activeTool, current, labels, {}, {}, {}, {}, {}) },
                    contextBar = if (current.showContext) {
                        {
                            AnnotationBottomContext(current, labels, false, {}, { selected += "properties" },
                                { selected += "delete" }, { selected += "finish" }, { selected += "cancel" })
                        }
                    } else null,
                    canvas = { Box(Modifier.fillMaxSize().testTag("photo")) },
                    bottomBar = { AnnotationBottomTools(current.activeTool, labels, {}) },
                )
            }
        } }
        val photo = compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("annotation-bottom-context").assertDoesNotExist()
        compose.onNodeWithContentDescription("Properties fixture").assertDoesNotExist()
        compose.runOnIdle { state.value = projection(mode = AnnotationMode.MOVE, selection = AnnotationKind.DIMENSION) }
        compose.onNodeWithTag("annotation-bottom-context").assertIsDisplayed()
        compose.onNodeWithContentDescription("Properties fixture").performClick()
        compose.onNodeWithContentDescription("Delete fixture").performClick()
        compose.runOnIdle { selected += "finish-check" }
        compose.onNodeWithContentDescription("Finish fixture").assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("properties", "delete"), selected) }
        assertEquals(photo, compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { state.value = projection(mode = AnnotationMode.AREA, areaPoints = 2) }
        compose.onNodeWithContentDescription("Continuous").assertIsDisplayed()
        compose.onNodeWithContentDescription("Finish fixture").performClick()
        compose.onNodeWithContentDescription("Cancel fixture").performClick()
        compose.runOnIdle { selected += "after-cancel" }
        assertEquals(photo, compose.onNodeWithTag("photo").fetchSemanticsNode().boundsInRoot)
    }

    @Test fun undoPrioritiesComeFromStructuredStateNotTranslatedText() {
        val drag = projection(mode = AnnotationMode.MOVE, undo = true, redo = true)
        val pending = projection(mode = AnnotationMode.AREA, areaPoints = 1, undo = true, redo = true)
        val panel = projection(mode = AnnotationMode.MOVE, selection = AnnotationKind.TEXT, panel = true, undo = true, redo = true)
        assertEquals(AnnotationUndoAction.HISTORY, drag.undoAction)
        assertTrue(drag.canRedo)
        assertEquals(AnnotationUndoAction.PENDING_POINT, pending.undoAction)
        assertFalse(pending.canRedo)
        assertEquals(AnnotationUndoAction.DISCARD_DRAFT, panel.undoAction)
        assertFalse(panel.canRedo)
        assertEquals("Waiting for measurement", projection(waiting = true,
            notice = AnnotationNoticeState(AnnotationNoticeKind.ERROR, "Failure")).status)
    }
}
