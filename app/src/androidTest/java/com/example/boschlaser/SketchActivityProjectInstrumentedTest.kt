package com.example.boschlaser

import androidx.compose.ui.test.assertTextEquals

import android.content.Intent
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.geometry.Offset
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.SelectionGestureTarget
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.espresso.Espresso.pressBack
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsOff
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchActivityProjectInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun <T> Deferred<T>.awaitResult(): T = runBlocking { withTimeout(5000) { await() } }
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun view(activity: SketchActivity) = SketchActivity::class.java.getDeclaredField("sketchView")
        .apply { isAccessible = true }.get(activity) as SketchView
    private fun awaitDocument(scenario: ActivityScenario<SketchActivity>, document: SketchDocument) {
        var loaded = false
        val deadline = SystemClock.uptimeMillis() + 5000
        while (!loaded && SystemClock.uptimeMillis() < deadline) {
            scenario.onActivity { loaded = view(it).isEnabled && view(it).snapshotDocument() == document }
            if (!loaded) SystemClock.sleep(20)
        }
        assertTrue("Project must load its exact shared document", loaded)
    }
    private fun touch(view: SketchView, action: Int, point: Vec2) {
        val event = MotionEvent.obtain(0, 0, action, point.x.toFloat(), point.y.toFloat(), 0)
        try { view.onTouchEvent(event) } finally { event.recycle() }
    }
    private fun clickToolsItem(label: Int) {
        compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_tools)).performClick()
        compose.onNodeWithContentDescription(context.getString(label)).performScrollTo().performClick()
    }
    private fun clickQuickAction(label: String) {
        if (compose.onAllNodesWithContentDescription(label).fetchSemanticsNodes().isEmpty()) {
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_context_more)).performClick()
        }
        compose.onNodeWithContentDescription(label).performClick()
    }
    private fun openModeItem(label: Int) {
        compose.onNodeWithTag("sketch-mode-menu-button").performClick()
        compose.onNodeWithContentDescription(context.getString(label)).performClick()
    }
    @Test fun sharedCanvasForwardsRealTouchToTheSameEditorAndHonorsDisabledLoadingState() {
        val services = ProjectServices.get(context)
        val project = services.createSketch("Canvas touch fixture").awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, SketchDocument())
            scenario.onActivity {
                view(it).setMode(SketchMode.RECT_COLUMN)
                view(it).setGridSnapEnabled(false)
                view(it).isEnabled = false
            }
            compose.onNodeWithTag("sketch-canvas").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .65f, height * .55f)) }
            scenario.onActivity { assertTrue(view(it).snapshotDocument().columns.isEmpty()); view(it).isEnabled = true }
            compose.onNodeWithTag("sketch-canvas").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .65f, height * .55f)) }
            scenario.onActivity {
                val view = view(it)
                assertEquals(1, view.snapshotDocument().columns.size)
                assertEquals(view.snapshotDocument().columns.keys.single(), view.selectedColumn()?.id)
                assertTrue(view.undo())
                assertTrue(view.snapshotDocument().columns.isEmpty())
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun overlappingOpeningsWarnButStillMoveAndSave() {
        val services = ProjectServices.get(context)
        val wall = Wall("overlap-host", Vec2(-2000.0, 0.0), Vec2(2000.0, 0.0))
        val doorway = Opening("overlap-door", wall.id, 1200.0, 900.0, OpeningType.DOOR, doorStyle = DoorStyle.OPENING)
        val window = Opening("overlap-window", wall.id, 2600.0, 900.0, OpeningType.WINDOW)
        val document = SketchDocument(walls = mapOf(wall.id to wall),
            openings = mapOf(doorway.id to doorway, window.id to window))
        val project = services.createSketch("Overlap warning fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var moved = document
        try {
            awaitDocument(scenario, document)
            val message = context.getString(R.string.sketch_openings_overlap_warning)
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            val event = automation.executeAndWaitForEvent({
                scenario.onActivity {
                    val canvas = view(it)
                    touch(canvas, MotionEvent.ACTION_DOWN, canvas.worldToScreen(Vec2(-800.0, 0.0)))
                    touch(canvas, MotionEvent.ACTION_UP, canvas.worldToScreen(Vec2(-800.0, 0.0)))
                    touch(canvas, MotionEvent.ACTION_DOWN, canvas.worldToScreen(Vec2(-800.0, 0.0)))
                    touch(canvas, MotionEvent.ACTION_MOVE, canvas.worldToScreen(Vec2(200.0, 0.0)))
                    touch(canvas, MotionEvent.ACTION_UP, canvas.worldToScreen(Vec2(200.0, 0.0)))
                    moved = canvas.snapshotDocument()
                    assertEquals(2200.0, moved.openings.getValue(doorway.id).offset, 1.0)
                    assertEquals(window, moved.openings[window.id])
                    assertEquals(document.walls, moved.walls)
                }
            }, { it.eventType == android.view.accessibility.AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED &&
                it.text.any { text -> text.toString().contains(message) } }, 5000)
            event.recycle()
            assertTrue(com.example.boschlaser.shared.geometry.hasEditedOpeningOverlap(document, moved))
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            try { assertEquals(moved, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch) }
            finally { services.delete(project.manifest.projectId).awaitResult() }
        }
    }

    @Test fun bareDoorwayCanBeDraggedFromItsInteriorAndSaved() {
        val services = ProjectServices.get(context)
        val wall = Wall("doorway-host", Vec2(-2000.0, 0.0), Vec2(2000.0, 0.0))
        val doorway = Opening("bare-doorway", wall.id, 2000.0, 1000.0, OpeningType.DOOR,
            doorStyle = DoorStyle.OPENING)
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(doorway.id to doorway))
        val project = services.createSketch("Doorway drag fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var moved = document
        try {
            awaitDocument(scenario, document)
            scenario.onActivity {
                val canvas = view(it)
                val start = canvas.worldToScreen(Vec2(0.0, 0.0))
                touch(canvas, MotionEvent.ACTION_DOWN, start)
                touch(canvas, MotionEvent.ACTION_UP, start)
                val end = canvas.worldToScreen(Vec2(400.0, 0.0))
                touch(canvas, MotionEvent.ACTION_DOWN, start)
                assertEquals(SelectionGestureTarget.Opening(doorway.id), canvas.editorState().selectionGesture?.target)
                touch(canvas, MotionEvent.ACTION_MOVE, end)
                touch(canvas, MotionEvent.ACTION_UP, end)
                moved = canvas.snapshotDocument()
                val result = moved.openings.getValue(doorway.id)
                assertEquals(2400.0, result.offset, 1.0)
                assertEquals(doorway.copy(offset = result.offset), result)
                assertEquals(document.walls, moved.walls)
                assertTrue(canvas.undo())
                assertEquals(document, canvas.snapshotDocument())
            }
            // Repeat through the real pointer path after undo and verify persistence.
            scenario.onActivity {
                val canvas = view(it)
                // Undo clears selection; only a previously selected object can be dragged directly.
                touch(canvas, MotionEvent.ACTION_DOWN, canvas.worldToScreen(Vec2(0.0, 0.0)))
                touch(canvas, MotionEvent.ACTION_UP, canvas.worldToScreen(Vec2(0.0, 0.0)))
                touch(canvas, MotionEvent.ACTION_DOWN, canvas.worldToScreen(Vec2(0.0, 0.0)))
                touch(canvas, MotionEvent.ACTION_MOVE, canvas.worldToScreen(Vec2(400.0, 0.0)))
                touch(canvas, MotionEvent.ACTION_UP, canvas.worldToScreen(Vec2(400.0, 0.0)))
                assertEquals(moved, canvas.snapshotDocument())
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            try { assertEquals(moved, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch) }
            finally { services.delete(project.manifest.projectId).awaitResult() }
        }
    }

    @Test fun selectedDoorPropertiesSwitchStyleAndPersistWithoutChangingGeometry() {
        val services = ProjectServices.get(context)
        val wall = Wall("style-host", Vec2(-2000.0, 0.0), Vec2(2000.0, 0.0))
        val door = Opening("editable-door", wall.id, 2000.123456789, 900.987654321,
            OpeningType.DOOR, flipped = true, hingeFlipped = true)
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door))
        val project = services.createSketch("Door style edit fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var expected = document
        try {
            awaitDocument(scenario, document)
            scenario.onActivity {
                val point = view(it).worldToScreen(com.example.boschlaser.shared.geometry.OpeningGeometry
                    .symbolSegments(door, wall)[2].start)
                touch(view(it), MotionEvent.ACTION_DOWN, point)
                touch(view(it), MotionEvent.ACTION_UP, point)
                assertEquals(door.id, view(it).selectedOpening()?.id)
            }
            val styleChoices = listOf(DoorStyle.DOUBLE to R.string.sketch_door_double,
                DoorStyle.SLIDING to R.string.sketch_door_sliding, DoorStyle.OPENING to R.string.sketch_door_opening,
                DoorStyle.SINGLE to R.string.sketch_door_single)
            styleChoices.forEachIndexed { index, (style, label) ->
                val currentLabel = if (index == 0) R.string.sketch_door_single else styleChoices[index - 1].second
                compose.onNodeWithContentDescription(context.getString(currentLabel)).performClick()
                compose.onNode(hasText(context.getString(label)) and hasAnyAncestor(isDialog())).performClick()
                expected = document.copy(openings = mapOf(door.id to door.copy(doorStyle = style)))
                scenario.onActivity {
                    assertEquals(expected, view(it).snapshotDocument())
                    assertEquals(door.id, view(it).selectedOpening()?.id)
                    assertEquals(DoorStyle.SINGLE, view(it).placementDoorStyle)
                }
                compose.onNodeWithContentDescription(context.getString(label)).assertExists()
            }
            scenario.onActivity {
                assertTrue(view(it).undo())
                expected = document.copy(openings = mapOf(door.id to door.copy(doorStyle = DoorStyle.OPENING)))
                assertEquals(expected, view(it).snapshotDocument())
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            try { assertEquals(expected, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch) }
            finally { services.delete(project.manifest.projectId).awaitResult() }
        }
    }

    @Test fun doorPlacementPickerCreatesAndPersistsAllFourStyles() {
        val services = ProjectServices.get(context)
        val wall = Wall("door-styles-wall", Vec2(-3000.0, 0.0), Vec2(3000.0, 0.0))
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val project = services.createSketch("Door styles fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var expected = document
        try {
            awaitDocument(scenario, document)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_door)).performClick()
            val choices = listOf(
                DoorStyle.SINGLE to R.string.sketch_door_single,
                DoorStyle.DOUBLE to R.string.sketch_door_double,
                DoorStyle.SLIDING to R.string.sketch_door_sliding,
                DoorStyle.OPENING to R.string.sketch_door_opening,
            )
            choices.forEachIndexed { index, (style, label) ->
                val currentLabel = if (index == 0) R.string.sketch_door_single else choices[index - 1].second
                compose.onNodeWithContentDescription(context.getString(currentLabel)).performClick()
                compose.onNode(hasText(context.getString(label)) and hasAnyAncestor(isDialog())).performClick()
                scenario.onActivity {
                    assertEquals(expected, view(it).snapshotDocument())
                    val point = view(it).worldToScreen(Vec2(-2000.0 + index * 1200.0, 0.0))
                    touch(view(it), MotionEvent.ACTION_DOWN, point)
                    touch(view(it), MotionEvent.ACTION_UP, point)
                    expected = view(it).snapshotDocument()
                    assertEquals(index + 1, expected.openings.size)
                    assertEquals(style, expected.openings.values.last().doorStyle)
                }
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            try { assertEquals(expected, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch) }
            finally { services.delete(project.manifest.projectId).awaitResult() }
        }
    }

    @Test fun columnCreationSizeEditsOnlyAffectNextColumn() {
        val services = ProjectServices.get(context)
        val project = services.createSketch("Column placement sizes fixture").awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, SketchDocument())
            clickToolsItem(R.string.sketch_tool_column)
            compose.onNodeWithTag("sketch-canvas").performTouchInput { click(Offset(width * .65f, height * .45f)) }
            lateinit var placed: RectColumn
            scenario.onActivity { placed = view(it).snapshotDocument().columns.values.single() as RectColumn }
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_creation_column_size, "400", "400")).performClick()
            val widthLabel = context.getString(R.string.sketch_column_width)
            val depthLabel = context.getString(R.string.sketch_column_depth)
            val applySize = context.getString(R.string.sketch_property_apply) + " " + widthLabel
            compose.onNodeWithContentDescription(widthLabel).performTextReplacement("550")
            compose.onNodeWithContentDescription(depthLabel).performTextReplacement("")
            compose.onNodeWithContentDescription(applySize).performClick()
            scenario.onActivity { assertEquals(placed, view(it).snapshotDocument().columns[placed.id]) }
            compose.onNodeWithContentDescription(depthLabel).performTextReplacement("800")
            compose.onNodeWithContentDescription(applySize).performClick()
            scenario.onActivity {
                assertEquals(placed, view(it).snapshotDocument().columns[placed.id])
                val point = view(it).worldToScreen(placed.center + Vec2(2000.0, 2000.0))
                touch(view(it), MotionEvent.ACTION_DOWN, point)
                touch(view(it), MotionEvent.ACTION_UP, point)
                val next = view(it).snapshotDocument().columns.values.last() as RectColumn
                assertEquals(550.0, next.width, 0.0)
                assertEquals(800.0, next.depth, 0.0)
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun committedEditSurvivesActivityDestructionWithoutFloatCoordinateRoundTrip() {
        val services = ProjectServices.get(context)
        val wall = Wall("test-wall", Vec2(-1000.123456789, 0.987654321), Vec2(1000.987654321, 0.987654321), 240.5, WallAlignment.RIGHT)
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val project = services.createSketch("Precision test fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java).putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var scenarioClosed = false
        fun closeScenario() {
            if (!scenarioClosed) {
                finishAndCloseScenario(scenario)
                scenarioClosed = true
            }
        }
        try {
            awaitDocument(scenario, document)
            scenario.onActivity { activity ->
                val view = view(activity)
                val point = view.worldToScreen(Vec2(0.0, wall.start.y - wall.thickness / 2))
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_UP, point)
                assertEquals(wall.id, view.selectedWall()?.id)
                assertTrue(view.updateSelectedWallThickness(300f))
            }
            closeScenario()
            services.flush().awaitResult()
            val restored = services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch.walls.getValue(wall.id)
            assertEquals(wall.start, restored.start)
            assertEquals(wall.end, restored.end)
            assertEquals(300.0, restored.thickness, 0.0)
            assertEquals(WallAlignment.RIGHT, restored.alignment)
        } finally { closeScenario(); services.flush().awaitResult(); services.delete(project.manifest.projectId).awaitResult() }
    }
    @Test fun stoppingDuringDragSavesConfirmedDocumentAndRollsBackPreview() {
        val services = ProjectServices.get(context)
        val column = RectColumn("test-column", Vec2(100.123456789, 100.987654321), 400.0, 400.0)
        val document = SketchDocument(columns = mapOf(column.id to column))
        val project = services.createSketch("Cancel test fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java).putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var stoppedView: SketchView? = null
        var scenarioClosed = false
        fun closeScenario() {
            if (!scenarioClosed) {
                finishAndCloseScenario(scenario)
                scenarioClosed = true
            }
        }
        try {
            awaitDocument(scenario, document)
            scenario.onActivity { activity ->
                val view = view(activity)
                stoppedView = view
                view.setGridSnapEnabled(false)
                view.selectEntity(Selection.Column(column.id))
                val point = view.worldToScreen(column.center)
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_MOVE, point + Vec2(60.0, 60.0))
                assertNotEquals(column.center.toSketchPoint(), view.snapshotState().columns.single().center)
            }
            closeScenario()
            services.flush().awaitResult()
            assertEquals(document, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val view = requireNotNull(stoppedView)
                assertEquals(document, view.snapshotDocument())
                assertEquals(column.center.toSketchPoint(), view.snapshotState().columns.single().center)
                assertFalse(view.undo())
            }
        } finally { closeScenario(); services.flush().awaitResult(); services.delete(project.manifest.projectId).awaitResult() }
    }
    @Test fun sharedSnapSwitchDisablesGridInActualWallPlacement() {
        val services = ProjectServices.get(context)
        val project = services.createSketch("Snap fixture").awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java).putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, SketchDocument())
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_snap)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_grid_snap)).performClick().assertIsOff()
            pressBack()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_wall)).performClick()
            val start = Vec2(123.0, 127.0)
            val end = Vec2(1123.0, 427.0)
            scenario.onActivity { activity ->
                val view = view(activity)
                for (point in listOf(start, end)) {
                    val screen = view.worldToScreen(point)
                    touch(view, MotionEvent.ACTION_DOWN, screen)
                    touch(view, MotionEvent.ACTION_UP, screen)
                }
                val wall = view.snapshotDocument().walls.values.single()
                assertEquals(start.x, wall.start.x, 1.0)
                assertEquals(start.y, wall.start.y, 1.0)
                assertEquals(end.x, wall.end.x, 1.0)
                assertEquals(end.y, wall.end.y, 1.0)
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_confirm)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_confirm)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { assertTrue(view(it).snapshotDocument().walls.isEmpty()) }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun sharedDeleteActionDeletesSelectedColumnAndUndoRestoresIt() {
        val services = ProjectServices.get(context)
        val column = RectColumn("action-column", Vec2(0.0, 0.0), 400.0, 400.0)
        val document = SketchDocument(columns = mapOf(column.id to column))
        val project = services.createSketch("Action fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, document)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_delete)).assertDoesNotExist()
            scenario.onActivity { activity ->
                val view = view(activity)
                val point = view.worldToScreen(column.center)
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_UP, point)
            }
            clickQuickAction(context.getString(R.string.sketch_action_delete))
            scenario.onActivity { assertTrue(view(it).snapshotDocument().columns.isEmpty()) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_delete)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun sharedDeleteActionDeletesSelectedRoomAndUndoRestoresIt() {
        val services = ProjectServices.get(context)
        val corners = listOf(Vec2(0.0, 0.0), Vec2(4000.0, 0.0), Vec2(4000.0, 3000.0), Vec2(0.0, 3000.0))
        val walls = corners.indices.associate { index ->
            val id = "room-wall-$index"
            id to Wall(id, corners[index], corners[(index + 1) % corners.size], 200.0)
        }
        val label = RoomLabel("room-label", "Study", Vec2(2000.0, 1500.0))
        val document = SketchDocument(walls = walls, rooms = mapOf(label.id to label))
        val project = services.createSketch("Room action fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, document)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_delete)).assertDoesNotExist()
            scenario.onActivity { view(it).selectRoom(label.id) }
            // Existing room labels open with the quick row, not the full property form.
            compose.onNodeWithTag("sketch-context-row").assertExists()
            compose.onNodeWithText(context.getString(R.string.room_properties)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.room_name)).assertExists()
            compose.onNodeWithContentDescription(context.getString(R.string.room_unit)).assertExists()
            compose.onNodeWithText("10.64 m²").assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.sketch_property_apply)).assertDoesNotExist()
            // Full details are opened explicitly and the first Back closes them while keeping selection and quick row.
            clickQuickAction(context.getString(R.string.sketch_properties_action))
            compose.onNodeWithText(context.getString(R.string.room_properties)).assertExists()
            pressBack()
            compose.onNodeWithText(context.getString(R.string.room_properties)).assertDoesNotExist()
            compose.onNodeWithTag("sketch-context-row").assertExists()
            scenario.onActivity {
                assertEquals(label.id, view(it).editorState().selectedRoomId)
                assertEquals(document, view(it).snapshotDocument())
            }
            // Invalid quick-name input never reaches the document or history.
            clickQuickAction(context.getString(R.string.room_name))
            val nameField = compose.onNode(hasSetTextAction())
            nameField.performTextReplacement("   ")
            compose.onNodeWithText(context.getString(R.string.sketch_property_apply)).performClick()
            scenario.onActivity {
                assertEquals("Study", view(it).snapshotDocument().rooms.getValue(label.id).name)
                assertFalse(view(it).canUndo())
            }
            nameField.performTextReplacement("Study 2")
            compose.onNodeWithText(context.getString(R.string.sketch_property_apply)).performClick()
            scenario.onActivity {
                val updated = view(it).snapshotDocument().rooms.getValue(label.id)
                assertEquals("Study 2", updated.name)
                assertEquals(RoomUnit.METERS, updated.unit)
                assertTrue(view(it).canUndo())
            }
            compose.onNodeWithContentDescription(context.getString(R.string.room_unit)).performClick()
            compose.onNodeWithText("cm²").performClick()
            scenario.onActivity {
                val updated = view(it).snapshotDocument().rooms.getValue(label.id)
                assertEquals("Study 2", updated.name)
                assertEquals(RoomUnit.CENTIMETERS, updated.unit)
            }
            compose.onNodeWithText(context.getString(R.string.sketch_action_delete)).assertDoesNotExist()
            val delete = compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_delete))
            delete.assertExists()
            delete.performClick()
            scenario.onActivity {
                assertTrue(view(it).snapshotDocument().rooms.isEmpty())
                assertNull(view(it).selectedRoom())
            }
            compose.onNodeWithText(context.getString(R.string.room_properties)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_delete)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity {
                val restored = view(it).snapshotDocument().rooms.getValue(label.id)
                assertEquals("Study 2", restored.name)
                assertEquals(RoomUnit.CENTIMETERS, restored.unit)
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun doorAndWindowWidthsUseDismissibleSecondaryDialogs() {
        for (type in OpeningType.entries) {
            val services = ProjectServices.get(context)
            val wall = Wall("dialog-wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
            val opening = Opening("dialog-opening", wall.id, 1500.0, 500.0, type)
            val original = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(opening.id to opening))
            val project = services.createSketch("Opening dialog fixture").awaitResult()
            services.saveSketch(project.manifest.projectId, original).awaitResult()
            val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
                .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
            try {
                awaitDocument(scenario, original)
                scenario.onActivity { view(it).selectEntity(Selection.Opening(opening.id)) }
                val input = context.getString(R.string.sketch_opening_width)
                val summary = context.getString(R.string.sketch_creation_opening_width, "500")
                compose.onNodeWithContentDescription(input).assertDoesNotExist()
                clickQuickAction(summary)
                compose.onNodeWithContentDescription(input).performTextReplacement("999")
                compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
                scenario.onActivity { assertEquals(original, view(it).snapshotDocument()) }
                clickQuickAction(summary)
                compose.onNodeWithContentDescription(input).assertTextContains("500", substring = true)
                compose.onNodeWithContentDescription(input).performTextReplacement("750")
                compose.onNodeWithContentDescription(context.getString(R.string.sketch_property_apply) + " " + input).performClick()
                compose.onNodeWithContentDescription(input).assertDoesNotExist()
                compose.onNodeWithContentDescription(context.getString(R.string.sketch_creation_opening_width, "750")).assertTextContains("750", substring = true)
                val expected = original.copy(openings = mapOf(opening.id to opening.copy(width = 750.0)))
                scenario.onActivity {
                    assertEquals(expected, view(it).snapshotDocument())
                    assertTrue(view(it).undo())
                    assertEquals(original, view(it).snapshotDocument())
                }
            } finally {
                finishAndCloseScenario(scenario)
                services.flush().awaitResult()
                services.delete(project.manifest.projectId).awaitResult()
            }
        }
    }

    @Test fun sharedOpeningWidthAppliesExplicitlyAndPreservesSemanticPrecision() {
        val services = ProjectServices.get(context)
        val wall = Wall("width-wall", Vec2(-1000.123456789, .987654321), Vec2(2000.987654321, .987654321), 240.5)
        val opening = Opening("width-window", wall.id, 1300.123456789, 500.123456789, OpeningType.WINDOW,
            flipped = true, hingeFlipped = true)
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(opening.id to opening))
        val project = services.createSketch("Opening precision fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var closed = false
        fun closeScenario() {
            if (!closed) { finishAndCloseScenario(scenario); closed = true }
        }
        try {
            awaitDocument(scenario, document)
            scenario.onActivity { activity ->
                val view = view(activity)
                val symbol = Vec2(wall.start.x + opening.offset, wall.start.y + wall.thickness / 6)
                val point = view.worldToScreen(symbol)
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_UP, point)
                assertEquals(opening.id, view.selectedOpening()?.id)
                assertEquals(document, view.snapshotDocument())
            }
            val label = context.getString(R.string.sketch_opening_width)
            val applyLabel = context.getString(R.string.sketch_property_apply) + " " + label
            compose.onNodeWithContentDescription(label).assertDoesNotExist()
            clickQuickAction(context.getString(R.string.sketch_creation_opening_width, "500"))
            compose.onNodeWithContentDescription(label).performTextReplacement("750.123456789")
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            compose.onNodeWithContentDescription(applyLabel).performClick()
            compose.onNodeWithContentDescription(label).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_creation_opening_width, "750")).assertTextContains("750", substring = true)
            val expected = document.copy(openings = mapOf(opening.id to opening.copy(width = 750.123456789)))
            scenario.onActivity { activity ->
                val view = view(activity)
                assertEquals(expected, view.snapshotDocument())
                // A legacy flip caller still supplies a Float width; it must not round semantic values.
                assertTrue(view.updateSelectedOpening(view.selectedOpening()!!.width, flip = true))
                assertEquals(opening.offset, view.snapshotDocument().openings.getValue(opening.id).offset, 0.0)
                assertEquals(750.123456789, view.snapshotDocument().openings.getValue(opening.id).width, 0.0)
                assertTrue(view.undo())
                assertEquals(expected, view.snapshotDocument())
            }
            // Undo clears selection; select the actual symbol again before editing its properties.
            scenario.onActivity { activity ->
                val view = view(activity)
                val point = view.worldToScreen(Vec2(wall.start.x + opening.offset, wall.start.y + wall.thickness / 6))
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_UP, point)
                assertEquals(opening.id, view.selectedOpening()?.id)
            }
            clickQuickAction(context.getString(R.string.sketch_creation_opening_width, "750"))
            for (invalid in listOf("", "99", "5000")) {
                compose.onNodeWithContentDescription(label).performTextReplacement(invalid)
                compose.onNodeWithContentDescription(applyLabel).performClick()
                scenario.onActivity { assertEquals(expected, view(it).snapshotDocument()) }
            }
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            for ((type, tool) in listOf(SketchOpeningType.DOOR to R.string.sketch_tool_door,
                SketchOpeningType.WINDOW to R.string.sketch_tool_window)) {
                compose.onNodeWithContentDescription(context.getString(tool)).performClick()
                var originalWidth = 0f
                scenario.onActivity { originalWidth = view(it).placementOpeningWidth(type) }
                clickQuickAction(context.getString(R.string.sketch_creation_opening_width,
                    formatSketchMillimeters(originalWidth.toDouble())))
                compose.onNodeWithContentDescription(label).performTextReplacement("1250.25")
                scenario.onActivity { assertEquals(originalWidth, view(it).placementOpeningWidth(type), 0f) }
                compose.onNodeWithContentDescription(applyLabel).performClick()
                scenario.onActivity { assertEquals(1250.25f, view(it).placementOpeningWidth(type), 0f) }
                clickQuickAction(context.getString(R.string.sketch_creation_opening_width, "1250"))
                compose.onNodeWithContentDescription(label).performTextReplacement("5001")
                compose.onNodeWithContentDescription(applyLabel).performClick()
                scenario.onActivity {
                    assertEquals(1250.25f, view(it).placementOpeningWidth(type), 0f)
                    assertEquals(expected, view(it).snapshotDocument())
                }
                compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            }
            closeScenario()
            services.flush().awaitResult()
            assertEquals(expected, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch)
        } finally { closeScenario(); services.flush().awaitResult(); services.delete(project.manifest.projectId).awaitResult() }
    }

    @Test fun sharedColumnPropertiesKeepDoubleGeometryAndRejectPartialSizeEdits() {
        val services = ProjectServices.get(context)
        val rectangle = RectColumn("property-rect", Vec2(-500.123456789, .987654321), 300.123456789, 400.987654321, 15.123456789)
        val circle = CircularColumn("property-circle", Vec2(800.123456789, .987654321), 500.987654321)
        val document = SketchDocument(columns = mapOf(rectangle.id to rectangle, circle.id to circle))
        val project = services.createSketch("Column properties fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var closed = false
        fun closeScenario() {
            if (!closed) { finishAndCloseScenario(scenario); closed = true }
        }
        fun select(column: Column) {
            scenario.onActivity { activity ->
                val view = view(activity)
                val point = view.worldToScreen(column.center)
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_UP, point)
                assertEquals(column.id, view.selectedColumn()?.id)
            }
        }
        try {
            awaitDocument(scenario, document)
            select(rectangle)
            val widthLabel = context.getString(R.string.sketch_column_width)
            val depthLabel = context.getString(R.string.sketch_column_depth)
            val applySize = context.getString(R.string.sketch_property_apply) + " " + widthLabel
            compose.onNodeWithContentDescription(widthLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.column_rotation_angle)).assertDoesNotExist()
            val sizeSummary = context.getString(R.string.sketch_creation_column_size, "300", "401")
            clickQuickAction(sizeSummary)
            compose.onNodeWithContentDescription(widthLabel).performTextReplacement("999")
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            clickQuickAction(sizeSummary)
            compose.onNodeWithContentDescription(widthLabel).assertTextContains("300", substring = true)
            compose.onNodeWithContentDescription(widthLabel).performTextReplacement("550.123456789")
            compose.onNodeWithContentDescription(depthLabel).performTextReplacement("")
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            compose.onNodeWithContentDescription(applySize).performClick()
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            compose.onNodeWithContentDescription(depthLabel).performTextReplacement("650.987654321")
            compose.onNodeWithContentDescription(applySize).performClick()
            val resized = rectangle.copy(width = 550.123456789, depth = 650.987654321)
            val sizedDocument = document.copy(columns = document.columns + (rectangle.id to resized))
            scenario.onActivity { assertEquals(sizedDocument, view(it).snapshotDocument()) }
            val angleLabel = context.getString(R.string.column_rotation_angle)
            val applyAngle = context.getString(R.string.sketch_property_apply) + " " + angleLabel
            compose.onNodeWithContentDescription(widthLabel).assertDoesNotExist()
            val initialAngle = rectangle.rotationDegrees.toString().removeSuffix(".0")
            clickQuickAction(context.getString(R.string.sketch_creation_column_angle, initialAngle))
            compose.onNodeWithContentDescription(angleLabel).performTextReplacement("-30.125")
            compose.onNodeWithContentDescription(applyAngle).performClick()
            val rotatedDocument = sizedDocument.copy(columns = sizedDocument.columns +
                (rectangle.id to resized.copy(rotationDegrees = 329.875)))
            scenario.onActivity { assertEquals(rotatedDocument, view(it).snapshotDocument()) }
            compose.onNodeWithContentDescription(angleLabel).assertDoesNotExist()
            clickQuickAction(context.getString(R.string.sketch_creation_column_angle, "329.875"))
            compose.onNodeWithContentDescription(angleLabel).performTextReplacement("")
            compose.onNodeWithContentDescription(applyAngle).performClick()
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            scenario.onActivity {
                assertEquals(rotatedDocument, view(it).snapshotDocument())
                assertTrue(view(it).undo())
                assertEquals(sizedDocument, view(it).snapshotDocument())
            }
            select(circle)
            val diameterLabel = context.getString(R.string.sketch_column_diameter)
            val applyDiameter = context.getString(R.string.sketch_property_apply) + " " + diameterLabel
            val diameterSummary = diameterLabel + " 501"
            compose.onNodeWithContentDescription(depthLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(angleLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(widthLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(applyDiameter).assertDoesNotExist()
            clickQuickAction(diameterSummary)
            compose.onNodeWithContentDescription(depthLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(widthLabel).assertDoesNotExist()
            compose.onNodeWithContentDescription(diameterLabel).assertTextContains("500.987654321", substring = true)
            compose.onNodeWithContentDescription(diameterLabel).performTextReplacement("700.123456789")
            compose.onNodeWithContentDescription(applyDiameter).performClick()
            val expected = sizedDocument.copy(columns = sizedDocument.columns +
                (circle.id to circle.copy(diameter = 700.123456789)))
            scenario.onActivity { assertEquals(expected, view(it).snapshotDocument()) }
            closeScenario()
            services.flush().awaitResult()
            assertEquals(expected, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch)
        } finally { closeScenario(); services.flush().awaitResult(); services.delete(project.manifest.projectId).awaitResult() }
    }

    @Test fun propertySheetDismissalPreservesDoubleDocumentAndSelectionAndResetsUnappliedDraftOnReselection() {
        val services = ProjectServices.get(context)
        val wall = Wall("sheet-wall", Vec2(.123456789, -.987654321), Vec2(3000.123456789, -.987654321), 240.987654321)
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val project = services.createSketch("Property sheet fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var closed = false
        fun closeScenario() {
            if (!closed) { finishAndCloseScenario(scenario); closed = true }
        }
        try {
            awaitDocument(scenario, document)
            scenario.onActivity { view(it).selectEntity(Selection.Wall(wall.id)) }
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            clickQuickAction(context.getString(R.string.sketch_properties_action))
            compose.onNodeWithTag("sketch-property-sheet").assertExists()
            val label = context.getString(R.string.sketch_wall_thickness)
            val thicknessEntry = context.getString(R.string.sketch_drawing_wall_thickness, "241")
            compose.onNodeWithText(context.getString(R.string.wall_control_line_label)).assertDoesNotExist()
            val controlLabel = compose.onNodeWithText(context.getString(R.string.sketch_wall_properties)).fetchSemanticsNode().boundsInRoot
            for (option in listOf(R.string.wall_control_line_center, R.string.wall_control_line_inner, R.string.wall_control_line_outer)) {
                val bounds = compose.onNodeWithContentDescription(context.getString(R.string.wall_control_line_label) + " " + context.getString(option))
                    .fetchSemanticsNode().boundsInRoot
                assertEquals(controlLabel.center.y, bounds.center.y, 1f)
                assertTrue(bounds.left >= controlLabel.right)
            }
            compose.onNodeWithText(thicknessEntry).performClick()
            compose.onNodeWithContentDescription(label).performTextReplacement("432.123456789")
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            val density = context.resources.displayMetrics.density
            compose.onNodeWithTag("sketch-property-sheet").performTouchInput {
                down(Offset(width / 2f, 8f * density))
                moveBy(Offset(0f, 120f * density))
                up()
            }
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            scenario.onActivity {
                assertEquals(wall.id, view(it).selectedWall()?.id)
                assertEquals(document, view(it).snapshotDocument())
                assertFalse(view(it).undoPlacement())
            }
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            compose.waitForIdle()
            compose.onNodeWithTag("sketch-context-row").assertExists()
            clickQuickAction(context.getString(R.string.sketch_properties_action))
            compose.onNodeWithTag("sketch-property-sheet").assertExists()
            compose.onNodeWithText(thicknessEntry).performClick()
            compose.onNodeWithContentDescription(label).assertTextContains("241", substring = true)
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            closeScenario()
            services.flush().awaitResult()
            assertEquals(document, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch)
        } finally { closeScenario(); services.flush().awaitResult(); services.delete(project.manifest.projectId).awaitResult() }
    }

    @Test fun sharedWallPropertiesPreserveFixedEndsAndRejectHostedOpeningConflicts() {
        val services = ProjectServices.get(context)
        val wall = Wall("property-wall", Vec2(.123456789, -.987654321), Vec2(3000.123456789, -.987654321), 240.987654321)
        val door = Opening("property-door", wall.id, 2500.123456789, 500.987654321, OpeningType.DOOR)
        val forward = WallDimension("forward", WallFaceReference(wall.id, WallFaceSide.START),
            WallFaceReference(wall.id, WallFaceSide.END), Vec2(1500.0, 600.0))
        val backward = WallDimension("backward", forward.second, forward.first, Vec2(1500.0, -600.0))
        val document = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door),
            dimensions = mapOf(forward.id to forward, backward.id to backward))
        val project = services.createSketch("Wall properties fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        var closed = false
        fun closeScenario() {
            if (!closed) { finishAndCloseScenario(scenario); closed = true }
        }
        try {
            awaitDocument(scenario, document)
            scenario.onActivity { activity ->
                val view = view(activity)
                val point = view.worldToScreen(Vec2(1000.0, wall.start.y))
                touch(view, MotionEvent.ACTION_DOWN, point)
                touch(view, MotionEvent.ACTION_UP, point)
                assertEquals(wall.id, view.selectedWall()?.id)
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_wall_length)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.sketch_wall_move_end)).assertDoesNotExist()
            fun openDimension(dimension: WallDimension) {
                scenario.onActivity {
                    val canvas = view(it)
                    val layout = com.example.boschlaser.shared.geometry.WallDimensionGeometry.layout(canvas.snapshotDocument(), dimension)!!
                    val point = canvas.worldToScreen((layout.line.start + layout.line.end) * .5)
                    touch(canvas, MotionEvent.ACTION_DOWN, point)
                    touch(canvas, MotionEvent.ACTION_UP, point)
                }
            }
            openDimension(forward)
            val lengthLabel = context.getString(R.string.sketch_dimension_value)
            val applyLength = context.getString(R.string.sketch_dimension_apply)
            compose.onNodeWithContentDescription(lengthLabel).performTextReplacement("1200")
            scenario.onActivity { assertEquals(document, view(it).snapshotDocument()) }
            compose.onNodeWithText(applyLength).performClick()
            scenario.onActivity {
                assertEquals(document, view(it).snapshotDocument())
            }
            compose.onNodeWithContentDescription(lengthLabel).assertTextContains("1200", substring = true)
            val length = 3500.123456789
            compose.onNodeWithContentDescription(lengthLabel).performTextReplacement(length.toString())
            compose.onNodeWithText(applyLength).performClick()
            var expected = document.copy(walls = mapOf(wall.id to wall.copy(
                end = Vec2(wall.start.x + length, wall.end.y), measuredLength = length)))
            scenario.onActivity { assertEquals(expected, view(it).snapshotDocument()) }
            val thicknessLabel = context.getString(R.string.sketch_wall_thickness)
            val applyThickness = context.getString(R.string.sketch_wall_thickness_apply) + " " + thicknessLabel
            compose.onNodeWithText(context.getString(R.string.sketch_drawing_wall_thickness, "241")).performClick()
            compose.onNodeWithContentDescription(thicknessLabel).performTextReplacement("49")
            compose.onNodeWithContentDescription(applyThickness).performClick()
            scenario.onActivity { assertEquals(expected, view(it).snapshotDocument()) }
            compose.onNodeWithContentDescription(thicknessLabel).performTextReplacement("300.123456789")
            compose.onNodeWithContentDescription(applyThickness).performClick()
            expected = expected.copy(walls = mapOf(wall.id to expected.walls.getValue(wall.id).copy(thickness = 300.123456789)))
            val lineLabel = context.getString(R.string.wall_control_line_label) + " " + context.getString(R.string.wall_control_line_inner)
            compose.onNodeWithContentDescription(context.getString(R.string.wall_control_line_label) + " " + context.getString(R.string.wall_control_line_center)).performClick()
            compose.onNodeWithContentDescription(lineLabel).performClick()
            compose.onNodeWithContentDescription(lineLabel).assertExists()
            expected = expected.copy(walls = mapOf(wall.id to expected.walls.getValue(wall.id).copy(alignment = WallAlignment.LEFT)))
            scenario.onActivity { assertEquals(expected, view(it).snapshotDocument()) }
            compose.onNodeWithText(context.getString(R.string.sketch_wall_move_start)).assertDoesNotExist()
            scenario.onActivity { assertEquals(expected, view(it).snapshotDocument()) }
            openDimension(backward)
            compose.onNodeWithContentDescription(lengthLabel).performTextReplacement("4000.987654321")
            compose.onNodeWithText(applyLength).performClick()
            scenario.onActivity { activity ->
                val result = view(activity).snapshotDocument()
                val updated = result.walls.getValue(wall.id)
                assertEquals(expected.walls.getValue(wall.id).end, updated.end)
                assertEquals(4000.987654321, updated.measuredLength!!, 0.0)
                assertEquals(4000.987654321, com.example.boschlaser.shared.geometry.Geometry.distance(updated.start, updated.end), 1e-7)
                val oldFixedDistance = length - door.offset
                val newFixedDistance = updated.measuredLength!! - result.openings.getValue(door.id).offset
                assertEquals(oldFixedDistance, newFixedDistance, 1e-7)
                assertEquals(door.width, result.openings.getValue(door.id).width, 0.0)
                expected = result
            }
            closeScenario()
            services.flush().awaitResult()
            assertEquals(expected, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch)
        } finally { closeScenario(); services.flush().awaitResult(); services.delete(project.manifest.projectId).awaitResult() }
    }

    @Test fun sharedDrawingSettingsApplyAtomicallyAndSurviveRecreation() {
        val services = ProjectServices.get(context)
        val project = services.createSketch("Settings fixture").awaitResult()
        val preferences = context.getSharedPreferences("sketch_settings", android.content.Context.MODE_PRIVATE)
        val gridKey = "grid_display_step_mm"
        val magnifierKey = "magnifier_zoom"
        val hadGrid = preferences.contains(gridKey)
        val hadMagnifier = preferences.contains(magnifierKey)
        val oldGrid = preferences.getFloat(gridKey, SketchView.DEFAULT_GRID_DISPLAY_STEP_MM)
        val oldMagnifier = preferences.getFloat(magnifierKey, SketchView.DEFAULT_MAGNIFIER_ZOOM)
        check(preferences.edit().putFloat(gridKey, 101.25f).putFloat(magnifierKey, 2.75f).commit())
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        val gridLabel = context.getString(R.string.sketch_settings_grid)
        val magnifierLabel = context.getString(R.string.sketch_settings_magnifier,
            SketchView.MIN_MAGNIFIER_ZOOM.toInt(), SketchView.MAX_MAGNIFIER_ZOOM.toInt())
        fun open() {
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_more_actions)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_settings)).performClick()
        }
        fun assertSettings(grid: Float, magnifier: Float) {
            scenario.onActivity {
                assertEquals(grid, view(it).gridDisplayStepMm(), 0f)
                assertEquals(magnifier, view(it).magnifierZoom(), 0f)
                assertEquals(SketchDocument(), view(it).snapshotDocument())
            }
        }
        try {
            awaitDocument(scenario, SketchDocument())
            open()
            compose.onNodeWithContentDescription(gridLabel).performTextReplacement("250")
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            assertSettings(101.25f, 2.75f)
            for ((grid, magnifier) in listOf("250" to "99", "9" to "3.25")) {
                open()
                compose.onNodeWithContentDescription(gridLabel).performTextReplacement(grid)
                compose.onNodeWithContentDescription(magnifierLabel).performTextReplacement(magnifier)
                compose.onNodeWithText(context.getString(R.string.sketch_property_apply)).performClick()
                compose.onNodeWithText(context.getString(R.string.sketch_settings_title)).assertExists()
                compose.onNodeWithContentDescription(gridLabel).assertTextContains(grid, substring = true)
                compose.onNodeWithContentDescription(magnifierLabel).assertTextContains(magnifier, substring = true)
                assertSettings(101.25f, 2.75f)
                assertEquals(101.25f, preferences.getFloat(gridKey, 0f), 0f)
                assertEquals(2.75f, preferences.getFloat(magnifierKey, 0f), 0f)
                compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            }
            open()
            compose.onNodeWithContentDescription(gridLabel).performTextReplacement("250.25")
            compose.onNodeWithContentDescription(magnifierLabel).performTextReplacement("3.25")
            compose.onNodeWithText(context.getString(R.string.sketch_property_apply)).performClick()
            assertSettings(250.25f, 3.25f)
            scenario.recreate()
            awaitDocument(scenario, SketchDocument())
            assertSettings(250.25f, 3.25f)
            open()
            compose.onNodeWithContentDescription(gridLabel).assertTextContains("250.25", substring = true)
            compose.onNodeWithContentDescription(magnifierLabel).assertTextContains("3.25", substring = true)
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
        } finally {
            try {
                finishAndCloseScenario(scenario)
                services.flush().awaitResult()
                services.delete(project.manifest.projectId).awaitResult()
            } finally {
                val restore = preferences.edit()
                if (hadGrid) restore.putFloat(gridKey, oldGrid) else restore.remove(gridKey)
                if (hadMagnifier) restore.putFloat(magnifierKey, oldMagnifier) else restore.remove(magnifierKey)
                check(restore.commit())
            }
        }
    }

    @Test fun wallToolsDiscardTemporaryPicksAndPersistThePreviewAsOneChange() {
        val first = Wall("fixed", Vec2(-2000.0, 0.0), Vec2(2000.0, 0.0))
        val second = Wall("diagonal", Vec2(-600.0, -1500.0), Vec2(600.0, 1500.0))
        val original = SketchDocument(walls = listOf(first, second).associateBy { it.id })
        val services = ProjectServices.get(context)
        val id = services.createSketch("Wall edit history").awaitResult().manifest.projectId
        services.saveSketch(id, original).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, id))
        fun click(label: Int) = compose.onNodeWithContentDescription(context.getString(label)).performClick()
        fun pickFirst() = scenario.onActivity {
            view(it).sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(-1500f, 0f))
            view(it).sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(-1500f, 0f))
        }
        try {
            awaitDocument(scenario, original)
            val pairs = listOf(R.string.sketch_join, R.string.sketch_extend, R.string.sketch_perpendicular)
            for (command in pairs) {
                if (command == R.string.sketch_extend) pickFirst()
                if (command == R.string.sketch_perpendicular) click(R.string.sketch_tool_wall)
                compose.onNodeWithTag("sketch-mode-menu-button").performClick()
                for (label in pairs + R.string.sketch_tool_split) {
                    compose.onNodeWithContentDescription(context.getString(label)).assertDoesNotExist()
                }
                pressBack()
                clickToolsItem(command)
                pickFirst()
                click(R.string.sketch_action_undo)
                scenario.onActivity {
                    val canvas = view(it)
                    assertNull(canvas.editorState().selection)
                    assertNull(canvas.editorState().wallEditSession!!.first)
                    assertEquals(original, canvas.snapshotDocument())
                }
                pickFirst()
                lateinit var preview: SketchDocument
                scenario.onActivity {
                    val canvas = view(it)
                    val point = SketchPoint(400f, 1000f)
                    canvas.sendWorldPointer(MotionEvent.ACTION_DOWN, point)
                    preview = canvas.renderDocument()
                    assertNotEquals(original, preview)
                    assertEquals(original, canvas.snapshotDocument())
                    canvas.sendWorldPointer(MotionEvent.ACTION_UP, point)
                    assertEquals(preview, canvas.snapshotDocument())
                    if (command == R.string.sketch_extend) assertEquals(second, preview.walls[second.id])
                    if (command == R.string.sketch_perpendicular) assertEquals(first, preview.walls[first.id])
                }
                click(R.string.sketch_action_undo)
                scenario.onActivity { assertEquals(original, view(it).snapshotDocument()) }
                click(R.string.sketch_action_redo)
                services.flush().awaitResult()
                assertEquals(preview, services.loadSketch(id).awaitResult()!!.sketch)
                click(R.string.sketch_action_undo)
                scenario.onActivity { assertFalse(view(it).canUndo()) }
            }

            clickToolsItem(R.string.sketch_extend)
            pickFirst()
            compose.onNodeWithTag("sketch-canvas").performTouchInput {
                down(0, center)
                down(1, center + Offset(80f, 0f))
                moveTo(1, center + Offset(160f, 40f))
                up(1)
                up(0)
            }
            scenario.onActivity {
                val canvas = view(it)
                assertEquals(original, canvas.renderDocument())
                assertEquals(first.id, canvas.editorState().wallEditSession?.first?.wallId)
                canvas.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(400f, 1000f))
                assertNotEquals(original, canvas.renderDocument())
                it.onBackPressedDispatcher.onBackPressed()
                assertTrue(it.isFinishing)
            }
            compose.waitUntil(5000) { scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
            services.flush().awaitResult()
            assertEquals(original, services.loadSketch(id).awaitResult()!!.sketch)
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(id).awaitResult()
        }
    }

    @Test fun sharedWallPairToolUsesCanvasPicksAndCommitsOneUndoStep() {
        val horizontal = Wall("pair-horizontal", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
        val vertical = Wall("pair-vertical", Vec2(1000.0, -1000.0), Vec2(1000.0, 1000.0))
        val original = SketchDocument(walls = listOf(horizontal, vertical).associateBy { it.id })
        val services = ProjectServices.get(context)
        val project = services.createSketch("Wall pair fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, original).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, original)
            clickToolsItem(R.string.sketch_join)
            scenario.onActivity {
                val canvas = view(it)
                assertEquals(com.example.boschlaser.shared.editor.WallEditOperation.TRIM,
                    canvas.editorState().wallEditSession?.operation)
                canvas.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(100f, 0f))
                canvas.sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(100f, 0f))
                assertEquals(horizontal.id, canvas.editorState().wallEditSession?.first?.wallId)
                assertEquals(original, canvas.snapshotDocument())
            }
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            scenario.onActivity {
                val canvas = view(it)
                canvas.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(1000f, 500f))
                canvas.sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(1000f, 500f))
                assertNull(canvas.editorState().wallEditSession)
                assertEquals(Selection.Wall(vertical.id), canvas.editorState().selection)
                assertEquals(Vec2(1000.0, 0.0), canvas.snapshotDocument().walls.getValue(horizontal.id).end)
                assertEquals(Vec2(1000.0, 0.0), canvas.snapshotDocument().walls.getValue(vertical.id).start)
            }
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            compose.waitForIdle()
            scenario.onActivity { act ->
                fun field(name: String) = SketchActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(act)
            }
            compose.onNodeWithTag("sketch-context-row").assertExists()
            services.flush().awaitResult()
            val saved = services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch!!
            assertEquals(Vec2(1000.0, 0.0), saved.walls.getValue(horizontal.id).end)
            scenario.onActivity {
                assertTrue(view(it).undo())
                assertEquals(original, view(it).snapshotDocument())
                assertFalse(view(it).undo())
            }
            clickToolsItem(R.string.sketch_extend)
            scenario.onActivity {
                view(it).sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(100f, 0f))
                assertNotNull(view(it).editorState().wallEditSession?.first)
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_exit)).performClick()
            scenario.onActivity {
                assertNull(view(it).editorState().wallEditSession)
                assertNull(view(it).editorState().selection)
                assertEquals(original, view(it).snapshotDocument())
                assertFalse(view(it).undo())
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun wallPropertyDraftReadsCoreDoubleBeforeWholeMillimeterFormatting() {
        val thickness = 300.499999999
        val wall = Wall("precise-display", Vec2(0.0, 0.0), Vec2(3000.0, 0.0), thickness)
        val document = SketchDocument(walls = mapOf(wall.id to wall))
        val services = ProjectServices.get(context)
        val project = services.createSketch("Core property display fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, document).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, document)
            scenario.onActivity { view(it).selectEntity(Selection.Wall(wall.id)) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_wall_length)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.sketch_drawing_wall_thickness, "300")).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_wall_thickness))
                .assertTextContains("300", substring = true)
            scenario.onActivity {
                assertEquals(document, view(it).snapshotDocument())
                assertFalse(view(it).undo())
            }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

    @Test fun measureAndSplitToolbarEntriesUseCoreStateAndPersistOnlyCommittedSplit() {
        val wall = Wall("split-fixture", Vec2(-2000.0, 0.0), Vec2(2000.0, 0.0))
        val original = SketchDocument(walls = mapOf(wall.id to wall))
        val services = ProjectServices.get(context)
        val project = services.createSketch("Measure split fixture").awaitResult()
        services.saveSketch(project.manifest.projectId, original).awaitResult()
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        try {
            awaitDocument(scenario, original)
            openModeItem(R.string.sketch_tool_measure)
            scenario.onActivity {
                val canvas = view(it)
                canvas.setGridSnapEnabled(false)
                assertEquals(com.example.boschlaser.shared.editor.ToolType.MEASURE, canvas.editorState().tool)
                for (point in listOf(SketchPoint(-1000f, 1000f), SketchPoint(1000f, 1000f))) {
                    canvas.sendWorldPointer(MotionEvent.ACTION_DOWN, point)
                    canvas.sendWorldPointer(MotionEvent.ACTION_UP, point)
                }
                val measurement = canvas.editorState().preview as com.example.boschlaser.shared.editor.SketchPreview.Measurement
                assertTrue(measurement.complete)
                assertEquals(2000.0, com.example.boschlaser.shared.geometry.Geometry.length(measurement.line), 0.1)
                assertEquals(original, canvas.snapshotDocument())
            }
            services.flush().awaitResult()
            assertEquals(original, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { assertNull(view(it).editorState().preview); assertEquals(original, view(it).snapshotDocument()) }
            clickToolsItem(R.string.sketch_tool_split)
            scenario.onActivity {
                val canvas = view(it)
                assertEquals(com.example.boschlaser.shared.editor.ToolType.SPLIT, canvas.editorState().tool)
                canvas.sendWorldPointer(MotionEvent.ACTION_DOWN, SketchPoint(0f, 0f))
                canvas.sendWorldPointer(MotionEvent.ACTION_UP, SketchPoint(0f, 0f))
                val split = canvas.snapshotDocument()
                assertEquals(2, split.walls.size)
                assertEquals(0.0, split.walls.getValue(wall.id).end.x, 0.1)
                assertEquals(Selection.Wall(split.walls.keys.last()), canvas.editorState().selection)
            }
            services.flush().awaitResult()
            assertEquals(2, services.loadSketch(project.manifest.projectId).awaitResult()!!.sketch!!.walls.size)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { assertEquals(original, view(it).snapshotDocument()); assertFalse(view(it).undo()) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).performClick()
            scenario.onActivity { assertEquals(2, view(it).snapshotDocument().walls.size) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_confirm)).performClick()
            scenario.onActivity { assertEquals(com.example.boschlaser.shared.editor.ToolType.SELECT, view(it).editorState().tool) }
        } finally {
            finishAndCloseScenario(scenario)
            services.flush().awaitResult()
            services.delete(project.manifest.projectId).awaitResult()
        }
    }

}
