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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.shared.editor.EditorState
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Stair
import com.example.boschlaser.shared.model.StairDirection
import com.example.boschlaser.shared.model.StairShape
import com.example.boschlaser.ui.*
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchStairContextInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }

    private val labels = SketchContextLabels(
        actionLabels = mapOf(
            SketchContextActionId.STAIR_STRAIGHT to "Straight",
            SketchContextActionId.STAIR_RETURN to "Return",
            SketchContextActionId.STAIR_MIRROR to "Mirror",
            SketchContextActionId.STAIR_UP to "Up",
            SketchContextActionId.STAIR_DOWN to "Down",
            SketchContextActionId.STAIR_DIMENSIONS to "Stair dimensions",
            SketchContextActionId.DELETE to "Delete",
        ),
        more = "More fixture",
        finish = "Finish fixture",
        finishDescription = "Finish description",
        stairLabels = mapOf(
            "stair_width" to "Width", "stair_length" to "Length", "stair_rise" to "Rise",
            "stair_steps" to "Steps", "stair_landing" to "Landing", "stair_gap" to "Gap",
            "stair_rotation" to "Rotation", "stair_invalid" to "Invalid stair",
        ),
        apply = "Apply", cancel = "Cancel",
    )

    @Test fun stairParametersUseAdaptiveOverflowWithFixedFinishAndTouchTargets() {
        val width = mutableStateOf<Dp>(320.dp)
        val stair = mutableStateOf(Stair("placement", shape = StairShape.RETURN, direction = StairDirection.UP))
        val changed = mutableListOf<Stair>()
        var finished = 0
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(width.value).fillMaxWidth()) {
                    SketchContextControls(
                        state = SketchContextState(
                            model = sketchContextRowModel(EditorState(tool = ToolType.STAIR), SketchDocument(), stair = stair.value),
                            contextKey = "stair-${stair.value.shape}-${stair.value.direction}-${stair.value.mirrored}",
                            stair = stair.value,
                        ),
                        labels = labels,
                        callbacks = SketchContextCallbacks(
                            onStairChange = { changed += it; stair.value = it },
                            onFinish = { finished++ },
                        ),
                    )
                }
            }
        }
        val density = compose.activity.resources.displayMetrics.density
        fun bounds(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot
        fun clickAction(label: String) {
            if (compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isEmpty()) {
                compose.onNodeWithContentDescription("More fixture").performClick()
            }
            compose.onNodeWithContentDescription(label).assertExists()
            val actionBounds = bounds(compose.onNodeWithContentDescription(label))
            assertTrue("$label touch target must be at least 48 dp high", actionBounds.height >= 48f * density - 1f)
            compose.onNodeWithContentDescription(label).performClick()
        }
        for (candidate in listOf(320.dp, 360.dp, 430.dp)) {
            compose.runOnIdle { width.value = candidate }
            compose.waitForIdle()
            val row = bounds(compose.onNodeWithTag("sketch-context-row"))
            val finish = bounds(compose.onNodeWithContentDescription("Finish description").assertIsDisplayed())
            assertTrue(finish.height >= 48f * density - 1f)
            assertTrue(finish.left >= row.left && finish.right <= row.right)
            assertTrue("Finish must stay fixed at the visible end", finish.right >= row.right - 1f || finish.right >= row.right - 8f * density)
            if (candidate == 320.dp) {
                // Narrow English labels overflow secondary stair parameters behind More without hiding Finish.
                compose.onNodeWithContentDescription("More fixture").assertExists()
                clickAction("Mirror")
                compose.runOnIdle { assertTrue(changed.last().mirrored) }
                clickAction("Down")
                compose.runOnIdle { assertEquals(StairDirection.DOWN, changed.last().direction) }
                clickAction("Stair dimensions")
                val fields = compose.onAllNodes(hasSetTextAction())
                assertTrue(fields.fetchSemanticsNodes().isNotEmpty())
                // Cancel keeps the draft and document untouched.
                fields[0].performTextReplacement("")
                compose.onNodeWithText("Apply").performClick()
                compose.onNodeWithText("Invalid stair").assertExists()
                compose.onNodeWithText("Cancel").performClick()
                clickAction("Straight")
                compose.runOnIdle { assertEquals(StairShape.STRAIGHT, changed.last().shape) }
                compose.runOnIdle { assertTrue(changed.isNotEmpty()) }
            }
            compose.onNodeWithContentDescription("Finish description").performClick()
        }
        compose.runOnIdle { assertEquals(3, finished) }
    }
}
