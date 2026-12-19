package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorActionsInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val chromeLabels = SketchChromeLabels(
        commandLabels = SketchUiCommand.entries.associateWith { it.name },
        back = "Back fixture", modeMenu = "Mode", undo = "Undo fixture", redo = "Redo fixture",
        snap = "Snap fixture", more = "More fixture", settings = "Settings fixture",
        sharePng = "PNG fixture", exportDxf = "DXF fixture", help = "Help fixture",
        gridSnap = "Grid fixture", moveTogether = "Joints fixture",
    )

    @Test fun topCommandBarEnablesUndoAndRedoFromRealState() {
        val canUndo = mutableStateOf(false)
        val canRedo = mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                SketchTopCommandBar(
                    mode = sketchTopModeModel(EditorState()),
                    labels = chromeLabels,
                    canUndo = canUndo.value,
                    canRedo = canRedo.value,
                    snap = sketchSnapModel(true, true),
                    onBack = {}, onUndo = { actions += "undo" }, onRedo = { actions += "redo" },
                    onModeCommand = {}, onGridSnapChange = {}, onMoveTogetherChange = {},
                    onSettings = {}, onSharePng = {}, onExportDxf = {}, onHelp = {},
                )
            }
        }
        compose.onNodeWithContentDescription("Undo fixture").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Redo fixture").assertIsNotEnabled()
        compose.runOnIdle { canUndo.value = true }
        compose.onNodeWithContentDescription("Undo fixture").assertIsEnabled().performClick()
        compose.runOnIdle { canUndo.value = false; canRedo.value = true }
        compose.onNodeWithContentDescription("Undo fixture").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Redo fixture").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("undo", "redo"), actions) }
    }

    @Test fun parameterRowKeepsExitAtTheVisibleEndWithoutFloatingActions() {
        val actions = mutableListOf<String>()
        val model = sketchContextRowModel(EditorState(tool = ToolType.PAN), null)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxWidth()) {
                    SketchContextControls(
                        state = SketchContextState(model = model, contextKey = "pan"),
                        labels = SketchContextLabels(
                            finish = "Finish fixture", finishDescription = "Finish description",
                            exit = "Exit fixture", exitDescription = "Exit description",
                            apply = "Apply", cancel = "Cancel",
                        ),
                        callbacks = SketchContextCallbacks(onFinish = { actions += "finish" }, onExit = { actions += "exit" }),
                    )
                }
            }
        }
        compose.onNodeWithContentDescription("Finish description").assertDoesNotExist()
        val exit = compose.onNodeWithContentDescription("Exit description").assertIsDisplayed()
        val bounds = exit.fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithTag("sketch-context-row").fetchSemanticsNode().boundsInRoot
        assertEquals(row.right, bounds.right, 8f)
        exit.performClick()
        compose.runOnIdle { assertEquals(listOf("exit"), actions) }
    }
}
