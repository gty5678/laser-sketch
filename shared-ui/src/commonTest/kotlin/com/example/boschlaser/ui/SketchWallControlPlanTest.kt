package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Wall
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SketchWallControlPlanTest {
    private val a = Wall("A", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))
    private val b = Wall("B", a.end, Vec2(3000.0, 2000.0))
    private val c = Wall("C", Vec2(0.0, 5000.0), Vec2(3000.0, 5000.0))
    private val walls = listOf(a, b, c)

    @Test fun selectedWallShowsOnlyItselfAndConnectedNeighbours() {
        val plan = sketchWallControlPlan(walls, Selection.Wall(a.id), ToolType.SELECT, showSelection = true)
        assertEquals("A", plan.selected?.id)
        assertEquals(listOf("B"), plan.connected.map { it.id })
        val all = listOfNotNull(plan.selected) + plan.connected
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertTrue(plan.connected.none { it.id == "C" || it.id == "A" })
    }

    @Test fun emptySelectionWallDrawingAndHiddenSelectionShowNoWallEditControls() {
        assertEquals(SketchWallControlPlan(), sketchWallControlPlan(walls, null, ToolType.SELECT, true))
        assertEquals(SketchWallControlPlan(), sketchWallControlPlan(walls, Selection.Wall(a.id), ToolType.WALL, true))
        assertEquals(SketchWallControlPlan(), sketchWallControlPlan(walls, Selection.Wall(a.id), ToolType.SELECT, false))
        assertEquals(SketchWallControlPlan(), sketchWallControlPlan(walls, Selection.Wall(a.id), ToolType.DIMENSION, true))
    }
}
