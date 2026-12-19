package com.example.boschlaser

import com.example.boschlaser.shared.editor.Selection

import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.runBlocking
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchActivityDoorPropertiesInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun doorFlipActionsLiveInTheQuickRowAreIndependentAndUndoRestoresHostWidthAndStyle() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val wallId = "wall"
        val doorId = "door"
        val projectId = java.util.UUID.randomUUID().toString()
        val legacy = LegacyProjectFixture.writeSketch(context, projectId)

        val scenario = ActivityScenario.launch<SketchActivity>(
            Intent(context, SketchActivity::class.java).putExtra(SketchActivity.EXTRA_PROJECT_ID, projectId),
        )
        try {
            val deadline = SystemClock.uptimeMillis() + 5000
            var loaded = false
            while (!loaded && SystemClock.uptimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    val view = SketchActivity::class.java.getDeclaredField("sketchView").apply { isAccessible = true }.get(activity) as SketchView
                    loaded = wallId in view.snapshotDocument().walls
                }
                if (!loaded) SystemClock.sleep(20)
            }
            assertTrue("Project must finish asynchronous loading", loaded)
            lateinit var original: com.example.boschlaser.shared.model.Opening
            scenario.onActivity { activity ->
                val sketchView = SketchActivity::class.java.getDeclaredField("sketchView").apply {
                    isAccessible = true
                }.get(activity) as SketchView
                sketchView.selectEntity(Selection.Opening(doorId))
                original = sketchView.renderDocument().openings.getValue(doorId)
            }
            instrumentation.waitForIdleSync()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_select)).assertExists()
            compose.onNodeWithContentDescription("保存草稿").assertDoesNotExist()
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            compose.onNodeWithTag("sketch-context-row").assertExists()
            compose.onAllNodes(hasContentDescription(context.getString(R.string.door_flip_left_right)) and
                hasAnyAncestor(hasTestTag("sketch-property-sheet"))).assertCountEquals(0)

            val hingeLabel = context.getString(R.string.door_flip_left_right)
            val sideLabel = context.getString(R.string.door_flip_up_down)
            fun clickQuickAction(label: String) {
                if (compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isEmpty()) {
                    compose.onNodeWithContentDescription(context.getString(R.string.sketch_context_more)).performClick()
                }
                compose.onNodeWithContentDescription(label).performClick()
            }
            clickQuickAction(hingeLabel)
            scenario.onActivity { activity ->
                val opening = (SketchActivity::class.java.getDeclaredField("sketchView").apply {
                    isAccessible = true
                }.get(activity) as SketchView).selectedOpening()
                assertTrue(opening?.hingeFlipped == true)
                assertTrue(opening?.flipped == false)
                assertEquals(original.hostWallId, opening?.wallId)
                assertEquals(original.width.toDouble(), opening!!.width.toDouble(), 1.0)
                assertEquals(original.doorStyle, opening.doorStyle)
            }
            clickQuickAction(sideLabel)
            scenario.onActivity { activity ->
                val view = SketchActivity::class.java.getDeclaredField("sketchView").apply {
                    isAccessible = true
                }.get(activity) as SketchView
                val opening = view.selectedOpening()
                assertTrue(opening?.hingeFlipped == true)
                assertTrue(opening?.flipped == true)
                val core = view.renderDocument().openings.getValue(doorId)
                assertEquals(original.hostWallId, core.hostWallId)
                assertEquals(original.width, core.width, 0.0)
                assertEquals(original.offset, core.offset, 0.0)
                assertEquals(original.doorStyle, core.doorStyle)
            }
            // Both flips are independent history entries and undo restores the original semantics.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { activity ->
                val view = SketchActivity::class.java.getDeclaredField("sketchView").apply { isAccessible = true }.get(activity) as SketchView
                assertEquals(original, view.renderDocument().openings.getValue(doorId))
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { activity ->
                val view = SketchActivity::class.java.getDeclaredField("sketchView").apply { isAccessible = true }.get(activity) as SketchView
                assertEquals(original, view.renderDocument().openings.getValue(doorId))
                assertFalse(original.hingeFlipped)
                assertFalse(original.flipped)
            }
            // Redo restores both flips without creating a second history stack.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).performClick()
            scenario.onActivity { activity ->
                val view = SketchActivity::class.java.getDeclaredField("sketchView").apply { isAccessible = true }.get(activity) as SketchView
                val restored = view.snapshotDocument().openings.getValue(doorId)
                assertTrue(restored.hingeFlipped && restored.flipped)
                assertEquals(original.hostWallId, restored.hostWallId)
                assertEquals(original.width, restored.width, 0.0)
                assertEquals(original.doorStyle, restored.doorStyle)
            }
            // Opening detailed properties replaces the quick row and never stacks a second flip form.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_properties_action)).let { properties ->
                if (compose.onAllNodesWithContentDescription(context.getString(R.string.sketch_properties_action))
                        .fetchSemanticsNodes().isEmpty()) {
                    compose.onNodeWithContentDescription(context.getString(R.string.sketch_context_more)).performClick()
                }
                properties.performClick()
            }
            compose.onNodeWithTag("sketch-property-sheet").assertExists()
            compose.onAllNodes(hasContentDescription(hingeLabel) and hasAnyAncestor(hasTestTag("sketch-context-row"))).assertCountEquals(0)

            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_wall)).performClick()
            runBlocking {
                val services = ProjectServices.get(context)
                services.flush().await()
                val savedOpening = services.loadSketch("sketch-$projectId").await()?.sketch?.openings?.values?.single()
                assertTrue(savedOpening?.hingeFlipped == true)
                assertTrue(savedOpening?.flipped == true)
                assertEquals(original.hostWallId, savedOpening?.hostWallId)
                assertEquals(original.width, savedOpening?.width)
                assertEquals(original.doorStyle, savedOpening?.doorStyle)
            }
            // Editing the migrated project must not rewrite the preserved original.
            val originalJson = org.json.JSONObject(java.io.File(legacy.directory, "project.json").readText(Charsets.UTF_8))
                .getJSONArray("openings").getJSONObject(0)
            assertTrue(originalJson.getBoolean("hingeFlipped") == false)
            assertTrue(originalJson.getBoolean("flipped") == false)
            legacy.assertUnchanged()
        } finally {
            finishAndCloseScenario(scenario)
            runBlocking {
                val services = ProjectServices.get(context)
                services.flush().await()
                services.delete("sketch-$projectId").await()
            }
            legacy.delete()
        }
    }
}
