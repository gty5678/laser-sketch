package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.tool.PointerContext
import kotlin.test.*

class BoxSelectionTest {
    private val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
    private val column = CircularColumn("column", Vec2(3500.0, 700.0), 400.0)
    private val opening = Opening("door", wall.id, 2000.0, 800.0, OpeningType.DOOR, doorStyle = DoorStyle.OPENING)
    private val dimension = WallDimension("length", WallFaceReference(wall.id, WallFaceSide.START),
        WallFaceReference(wall.id, WallFaceSide.END), Vec2(0.0, -600.0))
    private val document = SketchDocument(
        walls = mapOf(wall.id to wall), columns = mapOf(column.id to column),
        openings = mapOf(opening.id to opening), dimensions = mapOf(dimension.id to dimension),
    )

    @Test fun hiddenDimensionsCannotBeTappedOrBoxSelected() {
        val editor = SketchEditor(document)
        val point = Vec2(2000.0, -600.0)
        editor.setBoxSelectionEnabled(true)
        fun tap() {
            editor.pointerDown(point, context(point))
            editor.pointerUp(point, context(point))
        }
        tap()
        assertEquals(setOf(Selection.Dimension(dimension.id)), editor.state.boxSelection?.selected)
        editor.annotationsVisible = false
        assertTrue(editor.state.boxSelection!!.selected.isEmpty())
        tap()
        assertTrue(editor.state.boxSelection!!.selected.isEmpty())
        drag(editor, Vec2(2200.0, -700.0), Vec2(1800.0, -500.0))
        assertTrue(editor.state.boxSelection!!.selected.isEmpty())
        editor.annotationsVisible = true
        drag(editor, Vec2(2200.0, -700.0), Vec2(1800.0, -500.0))
        assertEquals(setOf(Selection.Dimension(dimension.id)), editor.state.boxSelection?.selected)
        assertEquals(document, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test fun reversingTheSameRectangleSwitchesFromContainmentToCrossing() {
        val left = Vec2(3200.0, -200.0)
        val right = Vec2(3800.0, 1000.0)
        assertEquals(setOf(Selection.Column(column.id)), selectInWindow(document, SelectionWindow(left, right)))
        assertEquals(setOf(Selection.Wall(wall.id), Selection.Column(column.id)),
            selectInWindow(document, SelectionWindow(right, left)))
    }

    @Test fun crossingUsesFootprintsAndCanPickADoorwayWithoutItsWall() {
        val doorway = SelectionWindow(Vec2(2050.0, 50.0), Vec2(1950.0, -50.0))
        assertEquals(setOf(Selection.Opening(opening.id)), selectInWindow(document, doorway))
        val outsideCircle = SelectionWindow(Vec2(3310.0, 520.0), Vec2(3300.0, 500.0))
        assertTrue(selectInWindow(document, outsideCircle).isEmpty())
        val tangentToCircle = SelectionWindow(Vec2(3300.0, 710.0), Vec2(3200.0, 690.0))
        assertEquals(setOf(Selection.Column(column.id)), selectInWindow(document, tangentToCircle))
    }

    @Test fun rectanglesAccumulateAndNavigationCancelsOnlyThePendingWindow() {
        val editor = SketchEditor(document)
        editor.setBoxSelectionEnabled(true)
        drag(editor, Vec2(3200.0, 450.0), Vec2(3800.0, 1000.0))
        val start = Vec2(900.0, 80.0)
        val end = Vec2(400.0, -80.0)
        editor.pointerDown(start, context(start))
        editor.pointerMove(end, context(end))
        assertEquals(setOf(Selection.Wall(wall.id)), editor.state.boxSelection?.candidates)
        editor.interruptPointerForViewportChange()
        editor.pointerUp(end, context(end))
        assertEquals(setOf(Selection.Column(column.id)), editor.state.boxSelection?.selected)
        assertNull(editor.state.boxSelection?.window)
        drag(editor, start, end)
        assertEquals(setOf(Selection.Column(column.id), Selection.Wall(wall.id)), editor.state.boxSelection?.selected)
        assertEquals(setOf(Selection.Opening(opening.id), Selection.Dimension(dimension.id)),
            editor.state.boxSelection?.dependent)
        assertEquals(document, editor.document)
        assertFalse(editor.canUndo)

        assertTrue(editor.deleteSelection())
        assertTrue(editor.document.walls.isEmpty())
        assertTrue(editor.document.columns.isEmpty())
        assertTrue(editor.document.openings.isEmpty())
        assertTrue(editor.document.dimensions.isEmpty())
        assertTrue(editor.state.boxSelection?.selected.orEmpty().isEmpty())
        assertTrue(editor.undo())
        assertEquals(document, editor.document)
        assertFalse(editor.canUndo)
        assertTrue(editor.redo())
        editor.setTool(ToolType.PAN)
        assertNull(editor.state.boxSelection)
    }

    @Test fun tappingAnObjectTogglesItAndTappingBlankClearsSelection() {
        val editor = SketchEditor(document)
        editor.setBoxSelectionEnabled(true)
        drag(editor, column.center, column.center)
        assertEquals(setOf(Selection.Column(column.id)), editor.state.boxSelection?.selected)
        drag(editor, column.center, column.center)
        assertTrue(editor.state.boxSelection?.selected.orEmpty().isEmpty())
        drag(editor, openingCenter, openingCenter)
        assertEquals(setOf(Selection.Opening(opening.id)), editor.state.boxSelection?.selected)
        val blank = Vec2(7000.0, 7000.0)
        drag(editor, blank, blank)
        assertTrue(editor.state.boxSelection?.selected.orEmpty().isEmpty())
    }

    private val openingCenter = Vec2(2000.0, 0.0)

    private fun drag(editor: SketchEditor, start: Vec2, end: Vec2) {
        editor.pointerDown(start, context(start))
        editor.pointerUp(end, context(end))
    }

    private fun context(point: Vec2) = PointerContext(point, 10.0, 10.0, 10.0, 10.0, 10.0, 10.0)
}
