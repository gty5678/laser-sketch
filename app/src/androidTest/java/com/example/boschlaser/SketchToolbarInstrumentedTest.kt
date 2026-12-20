package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchToolbarInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val commands = SketchUiCommand.entries.associateWith { command ->
        when (command) {
            SketchUiCommand.MAIN_SELECT, SketchUiCommand.MODE_SELECT -> "Select and move"
            SketchUiCommand.MAIN_WALL -> "Place wall"
            SketchUiCommand.MAIN_DOOR -> "Place door"
            SketchUiCommand.MAIN_WINDOW -> "Place window"
            SketchUiCommand.MAIN_DIMENSION -> "Dimension"
            SketchUiCommand.MAIN_TOOLS -> "Tools"
            SketchUiCommand.MODE_PAN -> "Pan"
            SketchUiCommand.MODE_BOX_SELECT -> "Box Select"
            SketchUiCommand.MODE_TRIM -> "Join two walls"
            SketchUiCommand.MODE_EXTEND -> "Extend wall"
            SketchUiCommand.MODE_PERPENDICULAR -> "Make wall perpendicular"
            SketchUiCommand.MODE_SPLIT -> "Split wall"
            SketchUiCommand.MODE_MEASURE -> "Measure sketch"
            SketchUiCommand.TOOL_RECT_COLUMN -> "Place column"
            SketchUiCommand.TOOL_CIRCLE_COLUMN -> "Round column"
            SketchUiCommand.TOOL_BOARD -> "Board"
            SketchUiCommand.TOOL_FLOOR -> "Floor"
            SketchUiCommand.TOOL_STAIR -> "Stair"
            SketchUiCommand.TOOL_ROOM -> "Room"
            SketchUiCommand.TOOL_CEILING -> "Ceiling projection"
            SketchUiCommand.TOOL_NOTE -> "Text note"
            SketchUiCommand.TOOL_ANGLE -> "Angle dimension"
            SketchUiCommand.TOOL_DECORATION -> "Decoration"
        }
    }
    private val shorts = commands + mapOf(
        SketchUiCommand.MAIN_SELECT to "Select",
        SketchUiCommand.MAIN_WALL to "Wall",
        SketchUiCommand.MAIN_DOOR to "Door",
        SketchUiCommand.MAIN_WINDOW to "Window",
        SketchUiCommand.MAIN_DIMENSION to "Dimension",
        SketchUiCommand.MAIN_TOOLS to "Tools",
        SketchUiCommand.MODE_SELECT to "Select",
        SketchUiCommand.MODE_TRIM to "Join",
        SketchUiCommand.MODE_EXTEND to "Extend",
        SketchUiCommand.MODE_PERPENDICULAR to "Perpendicular",
        SketchUiCommand.MODE_SPLIT to "Split",
        SketchUiCommand.MODE_MEASURE to "Measure",
        SketchUiCommand.TOOL_RECT_COLUMN to "Column",
        SketchUiCommand.TOOL_CIRCLE_COLUMN to "Round column",
        SketchUiCommand.TOOL_CEILING to "Ceiling",
        SketchUiCommand.TOOL_NOTE to "Note",
        SketchUiCommand.TOOL_ANGLE to "Angle",
    )
    private val labels = SketchChromeLabels(
        commandLabels = commands,
        shortCommandLabels = shorts,
        groupLabels = mapOf("wall_edit" to "Wall editing", "building" to "Building", "spaces" to "Spaces",
            "projection" to "Projection", "annotation" to "Annotation"),
        back = "Back fixture", modeMenu = "Mode", undo = "Undo fixture", redo = "Redo fixture",
        snap = "Snap fixture", more = "More fixture", settings = "Settings fixture",
        sharePng = "PNG fixture", exportDxf = "DXF fixture", help = "Help fixture",
        gridSnap = "Grid fixture", moveTogether = "Joints fixture", snapMenuTitle = "Snap settings fixture",
    )

    @Test fun topCommandBarExposesBackModeUndoRedoSnapAndMoreWithoutApplyingOnOpen() {
        val actions = mutableListOf<String>()
        val grid = mutableStateOf(true)
        val together = mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                SketchTopCommandBar(
                    mode = sketchTopModeModel(EditorState()),
                    labels = labels,
                    canUndo = false,
                    canRedo = false,
                    snap = sketchSnapModel(grid.value, detachMultiWayEndpoints = !together.value),
                    onBack = { actions += "back" },
                    onUndo = { actions += "undo" },
                    onRedo = { actions += "redo" },
                    onModeCommand = { actions += "mode:${it.name}" },
                    onGridSnapChange = { grid.value = it; actions += "grid:$it" },
                    onMoveTogetherChange = { together.value = it; actions += "together:$it" },
                    onSettings = { actions += "settings" },
                    onSharePng = { actions += "png" },
                    onExportDxf = { actions += "dxf" },
                    onHelp = { actions += "help" },
                    onSaveAlbum = { actions += "album" },
                )
            }
        }
        compose.onNodeWithContentDescription("Back fixture").assertIsDisplayed()
        compose.onNodeWithContentDescription("Undo fixture").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Redo fixture").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Snap fixture").assertIsDisplayed()
        compose.onNodeWithContentDescription("More fixture").assertIsDisplayed()
        compose.onNodeWithTag("sketch-mode-menu-button").assertIsDisplayed().performClick()
        compose.onNodeWithText("Pan").assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<String>(), actions) }
        compose.onNodeWithText("Pan").performClick()
        compose.runOnIdle { assertEquals(listOf("mode:MODE_PAN"), actions) }

        compose.onNodeWithContentDescription("More fixture").performClick()
        compose.onNodeWithText("PNG fixture").assertIsDisplayed()
        compose.onNodeWithText("Settings fixture").performClick()
        compose.runOnIdle { assertEquals("settings", actions.last()) }

        compose.onNodeWithContentDescription("Snap fixture").performClick()
        compose.onNodeWithContentDescription("Grid fixture").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithContentDescription("Joints fixture").assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(listOf("mode:MODE_PAN", "settings", "grid:false", "together:true"), actions) }
    }

    @Test fun mainToolbarHasSixEqualCellsAndToolsPanelGroupsReachHiddenTools() {
        val actions = mutableListOf<SketchUiCommand>()
        val editor = EditorState(tool = ToolType.SELECT)
        compose.setContent {
            MaterialTheme {
                SketchMainToolbar(
                    model = sketchMainToolbarModel(editor),
                    labels = labels,
                    tools = sketchToolsMenuModel(editor),
                    onCommand = { actions += it },
                )
            }
        }
        val cellIds = listOf(
            SketchUiCommand.MAIN_SELECT, SketchUiCommand.MAIN_WALL, SketchUiCommand.MAIN_DOOR,
            SketchUiCommand.MAIN_WINDOW, SketchUiCommand.MAIN_DIMENSION, SketchUiCommand.MAIN_TOOLS,
        )
        val bounds = cellIds.map {
            compose.onNodeWithContentDescription(commands.getValue(it)).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot
        }
        bounds.forEach { assertEquals(bounds.first().width, it.width, 1f) }
        for (index in 1 until bounds.size) {
            assertEquals(bounds.first().top, bounds[index].top, 1f)
            assertEquals(bounds.first().bottom, bounds[index].bottom, 1f)
            assertTrue(bounds[index - 1].right <= bounds[index].left)
        }
        compose.onNodeWithContentDescription(commands.getValue(SketchUiCommand.MAIN_SELECT)).assertIsSelected()
        compose.onNodeWithContentDescription(commands.getValue(SketchUiCommand.MAIN_WALL)).performClick()
        compose.runOnIdle { assertEquals(listOf(SketchUiCommand.MAIN_WALL), actions) }

        compose.onNodeWithContentDescription(commands.getValue(SketchUiCommand.MAIN_TOOLS)).performClick()
        for (group in listOf("Wall editing", "Building", "Spaces", "Projection", "Annotation")) {
            compose.onNodeWithText(group).assertExists()
        }
        val expectedTools = listOf(SketchUiCommand.MODE_TRIM, SketchUiCommand.MODE_EXTEND,
            SketchUiCommand.MODE_PERPENDICULAR, SketchUiCommand.MODE_SPLIT, SketchUiCommand.TOOL_RECT_COLUMN, SketchUiCommand.TOOL_CIRCLE_COLUMN,
            SketchUiCommand.TOOL_BOARD, SketchUiCommand.TOOL_STAIR, SketchUiCommand.TOOL_ROOM,
            SketchUiCommand.TOOL_FLOOR, SketchUiCommand.TOOL_CEILING, SketchUiCommand.TOOL_NOTE,
            SketchUiCommand.TOOL_ANGLE)
        expectedTools.forEach { compose.onNodeWithContentDescription(commands.getValue(it)).assertExists() }
        compose.onNodeWithContentDescription(commands.getValue(SketchUiCommand.TOOL_DECORATION)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, actions.size) }
        compose.onNodeWithContentDescription(commands.getValue(SketchUiCommand.TOOL_CIRCLE_COLUMN)).performClick()
        compose.runOnIdle { assertEquals(SketchUiCommand.TOOL_CIRCLE_COLUMN, actions.last()) }
        compose.onNodeWithContentDescription(commands.getValue(SketchUiCommand.TOOL_CIRCLE_COLUMN)).assertDoesNotExist()
    }
}
