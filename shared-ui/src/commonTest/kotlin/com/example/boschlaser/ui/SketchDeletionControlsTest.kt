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
    private val closedPlanLine = SketchLine("plan-closed", quad, closed = true, purpose = LinePurpose.PLAN, shape = LineShape.POLYGON)
    private val openPlanLine = SketchLine("plan-open", triangle, closed = false, purpose = LinePurpose.PLAN, shape = LineShape.POLYGON)
    private val document = SketchDocument(
        walls = mapOf("wall" to Wall("wall", Vec2(0.0, 0.0), Vec2(3000.0, 0.0))),
        boards = mapOf(board.id to board, triangleBoard.id to triangleBoard),
        lines = mapOf(ceiling.id to ceiling, openLine.id to openLine,
            closedPlanLine.id to closedPlanLine, openPlanLine.id to openPlanLine),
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

    @Test fun closedPlanLineUsesGenericWholeDeleteLabelWhileCeilingUsesCeilingLabel() {
        val planVertex = sketchDeleteControls(document, Selection.Line(closedPlanLine.id), null, 2, false, 0, null, ToolType.SELECT)
        assertTrue(planVertex.showWholeDelete && planVertex.wholeInObjectMenu)
        assertEquals(WholeDeleteKind.GENERIC, planVertex.wholeDeleteKind)
        assertTrue(planVertex.showVertexDelete && planVertex.vertexDeleteEnabled)

        val openPlan = sketchDeleteControls(document, Selection.Line(openPlanLine.id), null, 0, false, 0, null, ToolType.SELECT)
        assertFalse(openPlan.showVertexDelete)
        assertFalse(openPlan.wholeInObjectMenu)
        assertEquals(WholeDeleteKind.GENERIC, openPlan.wholeDeleteKind)
    }

    @Test fun menuDeleteRequiresCapturedIdentityAndLiveWholeDeleteTarget() {
        val id = "p|SELECT|board:b|1|null|0"
        val controls = sketchDeleteControls(document, Selection.Board(board.id), 1, null, false, 0, null, ToolType.SELECT)
        assertTrue(sketchMenuWholeDeleteAllowed(id, id, controls))
        assertFalse(sketchMenuWholeDeleteAllowed(null, id, controls))
        assertFalse(sketchMenuWholeDeleteAllowed(id, "p|SELECT|board:b|null|null|0", controls))
        assertFalse(sketchMenuWholeDeleteAllowed(id, "p|SELECT|board:b|1|null|board:c", controls))
        assertFalse(sketchMenuWholeDeleteAllowed(id, "q|SELECT|board:b|1|null|0", controls))
        assertFalse(sketchMenuWholeDeleteAllowed(id, "p|SELECT|board:c|1|null|0", controls))
        assertFalse(sketchMenuWholeDeleteAllowed(id, id, SketchDeleteControls(showWholeDelete = false)))
        // Door/window object menus keep the delete item directly rather than moving it into a vertex submenu.
        val doorControls = sketchDeleteControls(document, Selection.Opening("door"), null, null, false, 0, null, ToolType.SELECT)
        assertTrue(doorControls.showWholeDelete && !doorControls.wholeInObjectMenu)
        val doorId = "p|SELECT|opening:door|null|null|0"
        assertTrue(sketchMenuWholeDeleteAllowed(doorId, doorId, doorControls))
        assertFalse(sketchMenuWholeDeleteAllowed(doorId, "p|SELECT|opening:other|null|null|0", doorControls))
        // Vertex selection still locks the captured board + vertex identity and deletes the whole board only.
        val vertexControls = sketchDeleteControls(document, Selection.Board(board.id), 1, null, false, 0, null, ToolType.SELECT)
        assertTrue(vertexControls.showVertexDelete && sketchMenuWholeDeleteAllowed(id, id, vertexControls))
        assertFalse(sketchMenuWholeDeleteAllowed(id, id, vertexControls.copy(showWholeDelete = false)))
    }

    @Test fun legacyArchiveClosedPlanAndCeilingLinesKeepTheirPurposeSpecificDeleteLabels() {
        val files = linkedMapOf(
            "manifest.json" to """{"format":"LaserSketch","formatVersion":1,"projectId":"legacy","name":"Legacy","updatedAt":1,"unit":"mm","assets":[]}""",
            "sketch.json" to """{"formatVersion":1,"walls":[],"openings":[],"columns":[],"bindings":[],"lines":[
                {"id":"plan-closed","vertices":[[0,0],[1200,0],[1000,1000],[0,1000]],"closed":true,"lineStyle":"SOLID"},
                {"id":"ceiling-closed","vertices":[[0,0],[1200,0],[1000,1000],[0,1000]],"closed":true,"purpose":"CEILING_PROJECTION","lineStyle":"DASHED"}
            ]}""",
            "measurements.json" to "[]", "annotations.json" to "[]",
        )
        val restored = com.example.boschlaser.shared.storage.ProjectSerializer.decode(files).sketch
        val plan = sketchDeleteControls(restored, Selection.Line("plan-closed"), null, 2, false, 0, null, ToolType.SELECT)
        val ceiling = sketchDeleteControls(restored, Selection.Line("ceiling-closed"), null, 2, false, 0, null, ToolType.SELECT)
        assertTrue(plan.showVertexDelete && plan.vertexDeleteEnabled)
        assertEquals(WholeDeleteKind.GENERIC, plan.wholeDeleteKind)
        assertTrue(ceiling.showVertexDelete && ceiling.vertexDeleteEnabled)
        assertEquals(WholeDeleteKind.CEILING, ceiling.wholeDeleteKind)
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
