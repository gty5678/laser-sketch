package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SelectionActionsInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val quad = listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0))
    private val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))
    private val door = Opening("door", "wall", 1500.0, 900.0, OpeningType.DOOR)
    private val board = Board("board", quad, BoardFill.WHITE, BoardShape.POLYGON)
    private val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door),
        boards = mapOf(board.id to board))
    private val labels = SketchContextLabels(
        actionLabels = mapOf(
            SketchContextActionId.WALL_THICKNESS to "Thickness fixture",
            SketchContextActionId.WALL_CONTROL_LINE to "Reference line fixture",
            SketchContextActionId.STRAIGHTEN to "Align fixture",
            SketchContextActionId.DELETE to "Delete fixture",
            SketchContextActionId.DELETE_VERTEX to "Delete vertex fixture",
            SketchContextActionId.PROPERTIES to "Properties fixture",
            SketchContextActionId.WIDTH to "Width fixture",
            SketchContextActionId.DOOR_STYLE to "Door style fixture",
            SketchContextActionId.FLIP_HINGE to "H",
            SketchContextActionId.FLIP_SIDE to "V",
        ),
        actionDescriptions = mapOf(
            SketchContextActionId.FLIP_HINGE to "Hinge fixture",
            SketchContextActionId.FLIP_SIDE to "Side fixture",
        ),
        more = "More fixture",
        referenceLine = "Reference line",
        alignmentLabels = listOf("Center", "Inside", "Outside"),
        wallFillLabels = listOf("White", "Hatch", "Black"),
        columnFillLabels = listOf("White", "Black"),
        boardFillLabels = listOf("White", "Grid", "Wood"),
        shapeLabels = listOf("Rectangle", "Polygon", "Circle"),
        doorStyleLabels = emptyMap(),
        wallSingle = "Single", wallContinuous = "Continuous",
        objectMenu = "Object menu fixture",
        deleteVertexMinimum = "Keep three fixture", deleteVertexInvalid = "Invalid outline fixture",
        finish = "Finish fixture", finishDescription = "Finish description",
        exit = "Exit fixture", exitDescription = "Exit description",
        wallThicknessTitle = "Thickness (mm)", wallThicknessApply = "Apply thickness", wallThicknessInvalid = "Invalid",
        widthTitle = "Width (mm)", widthInvalid = "Invalid",
        columnWidthTitle = "Width", columnDepthTitle = "Depth", columnSizeInvalid = "Invalid",
        angleTitle = "Angle", angleInvalid = "Invalid", apply = "Apply", cancel = "Cancel",
    )

    @Test fun quickRowsExposeWallStairDoorAndVertexActionsThroughTheirOwnCallbacks() {
        val selection = mutableStateOf<Selection?>(Selection.Wall("wall"))
        val vertex = mutableStateOf<Int?>(null)
        val actions = mutableListOf<String>()
        fun state() = SketchContextState(
            model = sketchContextRowModel(EditorState(ToolType.SELECT, selection = selection.value,
                selectedBoardVertex = vertex.value), document),
            contextKey = "${selection.value}:${vertex.value}",
            objectMenuDeleteLabel = "Delete fixture",
            objectMenuIdentity = "captured:${selection.value}:${vertex.value}",
            displayLabels = mapOf(
                SketchContextActionId.WALL_THICKNESS to "Thickness 240 mm",
                SketchContextActionId.WALL_CONTROL_LINE to "Center",
                SketchContextActionId.WIDTH to "900",
                SketchContextActionId.DOOR_STYLE to "Single",
            ),
        )
        compose.setContent {
            MaterialTheme {
                val current = state()
                val callbacks = SketchContextCallbacks(
                    onStraighten = { actions += "align" },
                    onDeleteVertex = { actions += "delete-vertex" },
                    onProperties = { actions += "properties" },
                    onFlipHinge = { actions += "hinge" },
                    onFlipSide = { actions += "side" },
                    onObjectMenuDelete = { opened -> actions += "delete:$opened" },
                )
                SketchScreen(false, 0.dp, 0.dp, SketchScreenStyle(MaterialTheme.colorScheme.surface, 4.dp, 12.dp, 12.dp),
                    canvas = {}, properties = {}, dialogs = {}, commandBar = {}, mainToolbar = {},
                    contextRow = { SketchContextControls(state = current, labels = labels, callbacks = callbacks) },
                    floatingDelete = current.floatingDelete(labels, callbacks))
            }
        }
        compose.onNodeWithContentDescription("Align fixture").performClick()
        compose.onNodeWithContentDescription("Delete fixture").performClick()
        compose.onNodeWithContentDescription("Properties fixture").performClick()
        compose.runOnIdle { assertEquals(listOf("align", "delete:captured:Wall(id=wall):null", "properties"), actions) }

        compose.runOnIdle { selection.value = Selection.Stair("stair") }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Align fixture").performClick()
        compose.onNodeWithContentDescription("Hinge fixture").assertDoesNotExist()

        compose.runOnIdle { selection.value = Selection.Opening("door") }
        compose.waitForIdle()
        compose.onNodeWithTag("sketch-floating-delete").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("delete:captured:Opening(id=door):null", actions.last()) }
        compose.onNodeWithContentDescription("Hinge fixture").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Side fixture").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Align fixture").assertDoesNotExist()
        compose.runOnIdle { assertTrue(actions.containsAll(listOf("hinge", "side"))) }

        // A selected board vertex shows visible text, disables when blocked, and keeps whole deletion in the object menu.
        compose.runOnIdle {
            selection.value = Selection.Board("board")
            vertex.value = 1
        }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Delete vertex fixture").assertIsDisplayed().assertIsEnabled().performClick()
        compose.onNodeWithContentDescription("Object menu fixture").performClick()
        compose.onNodeWithContentDescription("Delete fixture").performClick()
        compose.runOnIdle {
            assertEquals("delete-vertex", actions[actions.size - 2])
            assertEquals("delete:captured:Board(id=board):1", actions.last())
        }
        compose.onNodeWithContentDescription("Properties fixture").assertIsDisplayed()
    }

    @Test fun blockedVertexCannotDeleteWholeBoard() {
        val triangle = document.copy(boards = mapOf(board.id to board.copy(vertices = quad.take(3))))
        val model = sketchContextRowModel(EditorState(ToolType.SELECT, selection = Selection.Board(board.id),
            selectedBoardVertex = 1), triangle)
        val state = SketchContextState(model, objectMenuIdentity = "triangle:1", deleteVertexReason = labels.deleteVertexMinimum)
        var calls = 0
        compose.setContent {
            val callbacks = SketchContextCallbacks(onDeleteVertex = { calls++ }, onObjectMenuDelete = { calls++ })
            SketchScreen(false, 0.dp, 0.dp, SketchScreenStyle(MaterialTheme.colorScheme.surface, 4.dp, 12.dp, 12.dp),
                canvas = {}, properties = {}, dialogs = {}, commandBar = {}, mainToolbar = {},
                floatingDelete = state.floatingDelete(labels, callbacks))
        }
        compose.onNodeWithContentDescription("Delete vertex fixture Keep three fixture")
            .assertIsDisplayed().assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(0, calls) }
    }

    @Test fun objectMenuInsideRowOverflowStillLocksCapturedIdentity() {
        val actions = mutableListOf<String>()
        val model = sketchContextRowModel(EditorState(ToolType.SELECT, selection = Selection.Board("board"), selectedBoardVertex = 1), document)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(90.dp).fillMaxWidth()) {
                    SketchContextControls(
                        state = SketchContextState(
                            model = model,
                            contextKey = "vertex-overflow",
                            objectMenuDeleteLabel = "Delete fixture",
                            objectMenuIdentity = "vertex-captured-identity",
                            displayLabels = mapOf(
                                SketchContextActionId.WIDTH to "900",
                                SketchContextActionId.DOOR_STYLE to "Single",
                            ),
                        ),
                        labels = labels,
                        callbacks = SketchContextCallbacks(
                            onObjectMenuDelete = { opened -> actions += opened },
                        ),
                    )
                }
            }
        }
        compose.onNodeWithTag("sketch-context-row").assertExists()
        compose.onNodeWithContentDescription("More fixture").assertIsDisplayed().performClick()
        compose.onNode(hasContentDescription("Object menu fixture") and hasAnyAncestor(isPopup()))
            .assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("Delete fixture").performClick()
        compose.runOnIdle { assertEquals(listOf("vertex-captured-identity"), actions) }
    }
}
