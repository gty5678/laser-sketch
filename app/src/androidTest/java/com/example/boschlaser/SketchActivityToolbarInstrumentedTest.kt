package com.example.boschlaser

import android.content.Intent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SketchActivityToolbarInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun view(activity: SketchActivity) = SketchActivity::class.java.getDeclaredField("sketchView")
        .apply { isAccessible = true }.get(activity) as SketchView
    private fun awaitLoaded(scenario: ActivityScenario<SketchActivity>) {
        compose.waitUntil(5000) {
            var loaded = false
            scenario.onActivity { loaded = view(it).isEnabled }
            loaded
        }
    }
    private fun launchSketch(title: String): Pair<ActivityScenario<SketchActivity>, String> {
        val services = ProjectServices.get(context)
        val project = runBlocking { services.createSketch(title).await() }
        val scenario = ActivityScenario.launch<SketchActivity>(Intent(context, SketchActivity::class.java)
            .putExtra(SketchActivity.EXTRA_PROJECT_ID, project.manifest.projectId))
        awaitLoaded(scenario)
        return scenario to project.manifest.projectId
    }
    private fun close(scenario: ActivityScenario<SketchActivity>, projectId: String) {
        finishAndCloseScenario(scenario)
        runBlocking {
            val services = ProjectServices.get(context)
            services.flush().await()
            services.delete(projectId).await()
        }
    }
    private fun clickToolsItem(label: Int) {
        compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_tools)).performClick()
        compose.onNodeWithContentDescription(context.getString(label)).performScrollTo().performClick()
    }
    private fun assertMode(fullLabel: Int) {
        compose.onNodeWithTag("sketch-mode-menu-button")
            .assertContentDescriptionEquals(context.getString(R.string.sketch_mode_menu) + ": " + context.getString(fullLabel))
    }
    private fun clickQuickAction(label: String) {
        if (compose.onNodeWithContentDescription(label).isDisplayed()) {
            compose.onNodeWithContentDescription(label).performClick()
        } else {
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_context_more)).performClick()
            compose.onNode(hasContentDescription(label) and hasAnyAncestor(isPopup())).performClick()
        }
    }

    @Test fun bottomToolbarHasSixEqualCellsAndToolsPanelGroupsReachEveryExtensionTool() {
        val (scenario, projectId) = launchSketch("Toolbar fixture")
        try {
            compose.onNodeWithTag("sketch-top-command-bar").assertExists()
            compose.onNodeWithTag("sketch-main-toolbar").assertExists()
            compose.onNodeWithTag("sketch-context-row").assertDoesNotExist()
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            val cells = listOf(
                R.string.sketch_tool_select, R.string.sketch_tool_wall, R.string.sketch_tool_door,
                R.string.sketch_tool_window, R.string.sketch_tool_dimension, R.string.sketch_tool_tools,
            ).map { compose.onNodeWithContentDescription(context.getString(it)).assertIsDisplayed()
                .fetchSemanticsNode().boundsInRoot }
            val width = cells.first().width
            cells.forEach { assertEquals(width, it.width, 1f) }
            for (index in 1 until cells.size) {
                assertEquals(cells.first().top, cells[index].top, 1f)
                assertEquals(cells.first().bottom, cells[index].bottom, 1f)
                assertTrue(cells[index - 1].right <= cells[index].left)
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_select)).assertIsSelected()

            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_tools)).performClick()
            for (group in listOf(R.string.sketch_tool_group_wall_edit, R.string.sketch_tool_group_building, R.string.sketch_tool_group_spaces,
                R.string.sketch_tool_group_projection, R.string.sketch_tool_group_annotation)) {
                compose.onNodeWithText(context.getString(group)).assertExists()
            }
            val extensionItems = listOf(
                R.string.sketch_tool_column, R.string.sketch_tool_circle_column, R.string.sketch_tool_board,
                R.string.sketch_tool_stair, R.string.room_tool, R.string.sketch_tool_floor,
                R.string.sketch_tool_line, R.string.sketch_tool_note, R.string.sketch_tool_angle,
            )
            extensionItems.forEach { compose.onNodeWithContentDescription(context.getString(it)).assertExists() }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_decoration)).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.sketch_tool_decoration)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_circle_column)).performClick()
            compose.onNodeWithText(context.getString(R.string.sketch_tool_group_building)).assertDoesNotExist()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_circle_column)).assertIsSelected()
            assertMode(R.string.sketch_tool_circle_column)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_tools)).assertIsSelected()

            clickToolsItem(R.string.sketch_tool_floor)
            assertMode(R.string.sketch_tool_floor)
            scenario.onActivity { assertTrue(view(it).boardFloor) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_tools)).assertIsSelected()
            clickToolsItem(R.string.sketch_tool_board)
            assertMode(R.string.sketch_tool_board)
            scenario.onActivity { assertFalse(view(it).boardFloor) }
        } finally { close(scenario, projectId) }
    }

    private val wallCommands = mapOf(
        R.string.sketch_join to R.string.sketch_trim_pick_first,
        R.string.sketch_extend to R.string.sketch_extend_pick_first,
        R.string.sketch_perpendicular to R.string.sketch_perpendicular_pick_reference,
        R.string.sketch_tool_split to R.string.sketch_split_hint,
    )

    @Test fun wallCommandsStartWithoutPreselectionAndOnlyHighlightTools() {
        val (scenario, projectId) = launchSketch("Wall commands")
        try {
            for ((command, hint) in wallCommands) {
                clickToolsItem(command)
                assertMode(command)
                compose.onNodeWithText(context.getString(hint)).assertIsDisplayed()
                compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_select)).assertIsNotSelected()
                compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_tools))
                    .assertIsSelected().performClick()
                for (item in wallCommands.keys) {
                    val entry = compose.onNodeWithContentDescription(context.getString(item))
                    if (item == command) entry.assertIsSelected() else entry.assertIsNotSelected()
                }
                pressBack()
                val exit = if (command == R.string.sketch_tool_split) R.string.sketch_action_confirm
                    else R.string.sketch_action_exit
                compose.onNodeWithContentDescription(context.getString(exit)).performClick()
                assertMode(R.string.sketch_tool_select)
                scenario.onActivity { assertFalse(view(it).canUndo()) }
            }
        } finally { close(scenario, projectId) }
    }

    @Test fun modeMenuSnapMenuAndMoreMenuOnlyApplyRealCommands() {
        val (scenario, projectId) = launchSketch("Mode menu fixture")
        try {
            assertMode(R.string.sketch_tool_select)
            compose.onNodeWithTag("sketch-mode-menu-button").performClick()
            for (label in listOf(R.string.sketch_tool_select, R.string.sketch_tool_pan, R.string.sketch_box_select,
                R.string.sketch_tool_measure)) {
                compose.onNodeWithText(context.getString(label)).assertExists()
            }
            for (label in wallCommands.keys) {
                compose.onNodeWithContentDescription(context.getString(label)).assertDoesNotExist()
            }
            // Opening the menu does not switch tools or write the document.
            scenario.onActivity {
                assertEquals(com.example.boschlaser.shared.editor.ToolType.SELECT, view(it).editorState().tool)
                assertFalse(view(it).canUndo())
            }
            compose.onNodeWithText(context.getString(R.string.sketch_tool_pan)).performClick()
            assertMode(R.string.sketch_tool_pan)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_exit)).performClick()
            assertMode(R.string.sketch_tool_select)

            compose.onNodeWithContentDescription(context.getString(R.string.sketch_snap)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_grid_snap)).assertIsOn()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_endpoint_move_together)).assertIsOff()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_grid_snap)).performClick().assertIsOff()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_endpoint_move_together)).assertIsOff()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_endpoint_move_together)).performClick().assertIsOn()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_grid_snap)).assertIsOff()
            pressBack()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_grid_snap)).assertDoesNotExist()
            assertMode(R.string.sketch_tool_select)
            // Re-opening the menu does not rewrite preferences; both switches remain independent.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_snap)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_grid_snap)).assertIsOff()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_endpoint_move_together)).assertIsOn()
            pressBack()

            compose.onNodeWithContentDescription(context.getString(R.string.sketch_more_actions)).performClick()
            for (label in listOf(R.string.sketch_settings, R.string.sketch_export_png, R.string.sketch_export_dxf, R.string.sketch_help)) {
                compose.onNodeWithContentDescription(context.getString(label)).assertExists()
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_settings)).performClick()
            compose.onNodeWithText(context.getString(R.string.sketch_settings_title)).assertExists()
            compose.onNodeWithText(context.getString(R.string.sketch_settings_cancel)).performClick()
            assertEquals(com.example.boschlaser.shared.model.SketchDocument(), runBlocking {
                ProjectServices.get(context).loadSketch(projectId).await()?.sketch
            })
        } finally { close(scenario, projectId) }
    }

    @Test fun undoRedoAndDraftGuardUseTheSingleEditorHistory() {
        val (scenario, projectId) = launchSketch("History fixture")
        try {
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_wall)).performClick()
            val canvas = compose.onNodeWithTag("sketch-canvas")
            canvas.performTouchInput {
                click(Offset(width * .25f, height * .5f))
                click(Offset(width * .75f, height * .5f))
            }
            scenario.onActivity { assertEquals(1, view(it).snapshotDocument().walls.size) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_confirm)).performClick()
            assertMode(R.string.sketch_tool_select)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            scenario.onActivity { assertTrue(view(it).snapshotDocument().walls.isEmpty()) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).assertIsEnabled().performClick()
            scenario.onActivity { assertEquals(1, view(it).snapshotDocument().walls.size) }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).assertIsNotEnabled()

            // Undo leaves redo available, but an unfinished placement preview blocks redo and is never committed by it.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_undo)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_wall)).performClick()
            canvas.performTouchInput { click(Offset(width * .35f, height * .6f)) }
            scenario.onActivity {
                assertNotNull(view(it).editorState().wallAnchor)
                assertTrue(view(it).snapshotDocument().walls.isEmpty())
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).assertIsNotEnabled()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_select)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_redo)).assertIsEnabled().performClick()
            scenario.onActivity { assertEquals(1, view(it).snapshotDocument().walls.size) }
        } finally { close(scenario, projectId) }
    }

    @Test fun parameterRowQuickPropertiesAndBackStackKeepSingleSemantics() {
        val (scenario, projectId) = launchSketch("Parameters fixture")
        try {
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_wall)).performClick()
            val wallThicknessAction = context.getString(R.string.sketch_drawing_wall_thickness, "240")
            compose.onNodeWithContentDescription(wallThicknessAction).assertIsDisplayed().performClick()
            val thicknessLabel = context.getString(R.string.sketch_wall_thickness)
            compose.onNodeWithContentDescription(thicknessLabel).assertTextContains("240")
            compose.onNodeWithContentDescription(thicknessLabel).performTextReplacement("300")
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_wall_thickness_apply) + " " + thicknessLabel).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_drawing_wall_thickness, "300")).assertIsDisplayed()

            val reference = context.getString(R.string.wall_control_line_label)
            clickQuickAction("$reference " + context.getString(R.string.wall_control_line_center))
            val inside = "$reference " + context.getString(R.string.wall_control_line_inner)
            compose.onNodeWithContentDescription(inside).performClick()
            if (!compose.onNodeWithContentDescription(inside).isDisplayed()) {
                compose.onNodeWithContentDescription(context.getString(R.string.sketch_context_more)).performClick()
                compose.onNode(hasContentDescription(inside) and hasAnyAncestor(isPopup())).assertIsDisplayed()
                pressBack()
            } else {
                compose.onNodeWithContentDescription(inside).assertIsDisplayed()
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_confirm)).performClick()
            assertMode(R.string.sketch_tool_select)

            // Draw a wall, select it, then explicitly open detailed properties from the quick row.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_wall)).performClick()
            val canvas = compose.onNodeWithTag("sketch-canvas")
            canvas.performTouchInput {
                click(Offset(width * .25f, height * .5f))
                click(Offset(width * .75f, height * .5f))
            }
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_confirm)).performClick()
            canvas.performTouchInput { click(Offset(width * .5f, height * .5f)) }
            compose.onNodeWithTag("sketch-context-row").assertExists()
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            clickQuickAction(context.getString(R.string.sketch_properties_action))
            compose.onNodeWithTag("sketch-property-sheet").assertExists()
            compose.onNodeWithTag("sketch-context-row").assertDoesNotExist()
            pressBack()
            compose.onNodeWithTag("sketch-property-sheet").assertDoesNotExist()
            compose.onNodeWithTag("sketch-context-row").assertExists()
            scenario.onActivity { assertFalse(it.isFinishing) }

            // Dimension tool shares one state between the inline linear/angle switch and the Tools entry.
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_dimension)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_tool_angle)).performClick()
            assertMode(R.string.sketch_tool_angle)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_linear_dimension)).performClick()
            assertMode(R.string.sketch_tool_dimension)
            compose.onNodeWithContentDescription(context.getString(R.string.sketch_action_exit)).performClick()
            assertMode(R.string.sketch_tool_select)
            clickToolsItem(R.string.sketch_tool_angle)
            assertMode(R.string.sketch_tool_angle)
        } finally { close(scenario, projectId) }
    }
}
