package com.example.boschlaser.ui

import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.editor.ToolType
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SketchDeletionControlsTest {
    private val quad = listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0))
    private val triangle = quad.take(3)
    private val board = Board("board", quad, BoardFill.WOOD, BoardShape.POLYGON)
    private val triangleBoard = board.copy(id = "triangle", vertices = triangle)
    private val ceiling = SketchLine("ceiling", quad, closed = true, purpose = LinePurpose.CEILING_PROJECTION, shape = LineShape.POLYGON)
    private val openLine = SketchLine("open", triangle, closed = false, purpose = LinePurpose.CEILING_PROJECTION, shape = LineShape.POLYGON)
    private val document = SketchDocument(
        walls = mapOf("wall" to Wall("wall", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))),
        boards = mapOf(board.id to board, triangleBoard.id to triangleBoard),
        lines = mapOf(ceiling.id to ceiling, openLine.id to openLine),
    )

    @Test fun sixScenariosRouteWholeAndVertexDeletionSemantics() {
        val none = sketchDeleteControls(document, null, null, null, false, 0, null, ToolType.SELECT)
        assertFalse(none.showWholeDelete); assertFalse(none.showVertexDelete)

        val ordinary = sketchDeleteControls(document, Selection.Wall("wall"), null, null, false, 0, null, ToolType.SELECT)
        assertTrue(ordinary.showWholeDelete)
        assertEquals(WholeDeleteKind.GENERIC, ordinary.wholeDeleteKind)
        assertFalse(ordinary.wholeInObjectMenu)

        val room = sketchDeleteControls(document, null, null, null, false, 0, "room-1", ToolType.SELECT)
        assertTrue(room.showWholeDelete); assertEquals(WholeDeleteKind.GENERIC, room.wholeDeleteKind); assertFalse(room.showVertexDelete)

        val box = sketchDeleteControls(document, null, null, null, true, 2, null, ToolType.SELECT)
        assertTrue(box.showWholeDelete); assertEquals(WholeDeleteKind.GENERIC, box.wholeDeleteKind); assertFalse(box.showVertexDelete)

        val boardVertex = sketchDeleteControls(document, Selection.Board(board.id), 1, null, false, 0, null, ToolType.SELECT)
        assertTrue(boardVertex.showWholeDelete && boardVertex.wholeInObjectMenu)
        assertEquals(WholeDeleteKind.BOARD, boardVertex.wholeDeleteKind)
        assertTrue(boardVertex.showVertexDelete && boardVertex.vertexDeleteEnabled)

        val ceilingVertex = sketchDeleteControls(document, Selection.Line(ceiling.id), null, 2, false, 0, null, ToolType.SELECT)
        assertTrue(ceilingVertex.showWholeDelete && ceilingVertex.wholeInObjectMenu)
        assertEquals(WholeDeleteKind.CEILING, ceilingVertex.wholeDeleteKind)
        assertTrue(ceilingVertex.showVertexDelete && ceilingVertex.vertexDeleteEnabled)
    }

    @Test fun vertexDeletionDisablesAtThreeVerticesAndOpenPolylinesNeverShowVertexActions() {
        val three = sketchDeleteControls(document, Selection.Board(triangleBoard.id), 0, null, false, 0, null, ToolType.SELECT)
        assertTrue(three.showWholeDelete && three.wholeInObjectMenu)
        assertTrue(three.showVertexDelete)
        assertFalse(three.vertexDeleteEnabled)
        assertEquals(VertexDeleteBlock.MINIMUM_VERTICES, three.vertexDeleteBlock)
        assertTrue(document.boards.getValue(triangleBoard.id).removedVertex(0) == null)

        val open = sketchDeleteControls(document, Selection.Line(openLine.id), null, 0, false, 0, null, ToolType.SELECT)
        assertFalse(open.showVertexDelete)
        assertFalse(open.wholeInObjectMenu)
        assertEquals(WholeDeleteKind.GENERIC, open.wholeDeleteKind)
        assertTrue(open.showWholeDelete)
    }

    @Test fun boardWithoutSelectedVertexKeepsTheOrdinaryDeleteAndLeavingSelectHidesDelete() {
        val plainBoard = sketchDeleteControls(document, Selection.Board(board.id), null, null, false, 0, null, ToolType.SELECT)
        assertTrue(plainBoard.showWholeDelete)
        assertFalse(plainBoard.wholeInObjectMenu)
        assertFalse(plainBoard.showVertexDelete)
        val otherTool = sketchDeleteControls(document, Selection.Board(board.id), 1, null, false, 0, null, ToolType.WALL)
        assertFalse(otherTool.showWholeDelete)
        assertFalse(otherTool.showVertexDelete)
    }
}
