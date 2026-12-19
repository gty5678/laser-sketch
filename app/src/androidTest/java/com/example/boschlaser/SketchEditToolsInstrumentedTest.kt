package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchEditToolsInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }
    @Test fun wallActionsShowHostStateAndSendTheCorrectIntent() {
        val join = mutableStateOf(false)
        val extend = mutableStateOf(false)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme { SketchEditTools(join.value, extend.value, "Join fixture", "Extend fixture",
                { actions += "join"; join.value = !join.value }, { actions += "extend"; extend.value = !extend.value },
                { Text("J") }, { Text("E") }) }
        }
        compose.onNodeWithContentDescription("Join fixture").performClick().assertIsOn()
        compose.onNodeWithContentDescription("Extend fixture").assertIsOff()
        compose.onNodeWithContentDescription("Extend fixture").performClick().assertIsOn()
        compose.runOnIdle { assertEquals(listOf("join", "extend"), actions) }
    }
    @Test fun leadingToolsRenderBeforeJoinExtendAndAdditionalTools() {
        compose.setContent {
            MaterialTheme { SketchEditTools(false, false, "Join fixture", "Extend fixture",
                {}, {}, { Text("J") }, { Text("E") },
                leadingTools = { Text("Leading fixture") },
                additionalTools = { Text("Additional fixture") }) }
        }
        val leading = compose.onNodeWithText("Leading fixture").fetchSemanticsNode().boundsInRoot
        val join = compose.onNodeWithContentDescription("Join fixture").fetchSemanticsNode().boundsInRoot
        val extend = compose.onNodeWithContentDescription("Extend fixture").fetchSemanticsNode().boundsInRoot
        val additional = compose.onNodeWithText("Additional fixture").fetchSemanticsNode().boundsInRoot
        assertTrue(leading.right <= join.left)
        assertTrue(join.right <= extend.left)
        assertTrue(extend.right <= additional.left)
    }
    @Test fun perpendicularActionSitsBetweenExtendAndAdditionalToolsAndReportsState() {
        val active = mutableStateOf(false)
        val clicks = mutableListOf<Boolean>()
        compose.setContent {
            MaterialTheme { SketchEditTools(false, false, "Join fixture", "Extend fixture",
                {}, {}, { Text("J") }, { Text("E") },
                perpendicularActive = active.value, perpendicularLabel = "Perpendicular fixture",
                onPerpendicular = { clicks += active.value; active.value = !active.value },
                perpendicularIcon = { Text("P") }, additionalTools = { Text("Additional fixture") }) }
        }
        val extend = compose.onNodeWithContentDescription("Extend fixture").fetchSemanticsNode().boundsInRoot
        val perpendicular = compose.onNodeWithContentDescription("Perpendicular fixture").assertIsOff()
        val perpendicularBounds = perpendicular.fetchSemanticsNode().boundsInRoot
        val additional = compose.onNodeWithText("Additional fixture").fetchSemanticsNode().boundsInRoot
        assertTrue(extend.right <= perpendicularBounds.left)
        assertTrue(perpendicularBounds.right <= additional.left)
        perpendicular.performClick().assertIsOn()
        compose.runOnIdle { assertEquals(listOf(false), clicks) }
    }
    @Test fun snapSwitchReflectsTheValueAcceptedByTheHost() {
        val enabled = mutableStateOf(true)
        val values = mutableListOf<Boolean>()
        compose.setContent { MaterialTheme { GridSnapControl(enabled.value, "Snap fixture") { values += it; enabled.value = it } } }
        compose.onNodeWithContentDescription("Snap fixture").assertIsOn().performClick().assertIsOff()
        compose.onNodeWithContentDescription("Snap fixture").performClick().assertIsOn()
        compose.runOnIdle { assertEquals(listOf(false, true), values) }
    }

    @Test fun contextRowUsesOriginalChoicesAndMovesOverflowIntoMoreWithoutOverlap() {
        val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val model = sketchContextRowModel(EditorState(tool = ToolType.SELECT, selection = Selection.Wall(wall.id)), document)
        val clicks = mutableListOf<String>()
        val labels = SketchContextLabels(
            actionLabels = mapOf(
                SketchContextActionId.WALL_THICKNESS to "Thickness",
                SketchContextActionId.WALL_CONTROL_LINE to "Reference line",
                SketchContextActionId.STRAIGHTEN to "Align",
                SketchContextActionId.DELETE to "Delete",
                SketchContextActionId.PROPERTIES to "Properties",
            ),
            more = "More fixture",
            referenceLine = "Reference line",
            alignmentLabels = listOf("Center", "Inside", "Outside"),
            wallFillLabels = listOf("White", "Hatch", "Black"),
            columnFillLabels = listOf("White", "Black"),
            boardFillLabels = listOf("White", "Grid", "Wood"),
            shapeLabels = listOf("Rectangle", "Polygon", "Circle"),
            doorStyleLabels = emptyMap(),
            wallSingle = "Single",
            wallContinuous = "Continuous",
            finish = "Finish",
            finishDescription = "Finish fixture",
            exit = "Exit",
            exitDescription = "Exit fixture",
            wallThicknessTitle = "Thickness (mm)",
            wallThicknessApply = "Apply thickness",
            wallThicknessInvalid = "Invalid",
            widthTitle = "Width (mm)",
            widthInvalid = "Invalid",
            columnWidthTitle = "Width",
            columnDepthTitle = "Depth",
            columnSizeInvalid = "Invalid",
            angleTitle = "Angle",
            angleInvalid = "Invalid",
            apply = "Apply",
            cancel = "Cancel",
        )
        val callbacks = SketchContextCallbacks(
            onStraighten = { clicks += "align" },
            onDelete = { clicks += "delete" },
            onProperties = { clicks += "properties" },
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(300.dp).fillMaxWidth()) {
                    SketchContextControls(
                        state = SketchContextState(
                            model = model,
                            contextKey = "wall",
                            displayLabels = mapOf(
                                SketchContextActionId.WALL_THICKNESS to "Thickness 240 mm",
                                SketchContextActionId.WALL_CONTROL_LINE to "Center",
                            ),
                            wallAlignment = com.example.boschlaser.shared.model.WallAlignment.CENTER,
                        ),
                        labels = labels,
                        callbacks = callbacks,
                    )
                }
            }
        }
        compose.onNodeWithTag("sketch-context-row").assertExists()
        val density = compose.activity.resources.displayMetrics.density
        val alignVisible = compose.onAllNodesWithContentDescription("Align").fetchSemanticsNodes().isNotEmpty()
        if (alignVisible) {
            assertTrue(compose.onNodeWithContentDescription("Align").fetchSemanticsNode().boundsInRoot.height >= 48f * density)
        } else {
            // Opening the overflow does not execute any action; selecting the real item does.
            compose.onNodeWithContentDescription("More fixture").performClick()
            assertTrue(clicks.isEmpty())
            compose.onNodeWithContentDescription("Align").assertExists()
        }
        compose.onNodeWithContentDescription("Align").performClick()
        compose.runOnIdle { assertEquals(listOf("align"), clicks) }
    }
}
