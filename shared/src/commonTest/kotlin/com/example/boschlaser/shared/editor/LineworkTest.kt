package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.AddLineCommand
import com.example.boschlaser.shared.command.ConvertLinePurposeCommand
import com.example.boschlaser.shared.command.DeleteLineCommand
import com.example.boschlaser.shared.command.TranslateLineCommand
import com.example.boschlaser.shared.command.UpdateLineHeightCommand
import com.example.boschlaser.shared.command.UpdateLineShapeCommand
import com.example.boschlaser.shared.command.UpdateLineStyleCommand
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.LineworkGeometry
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.LinePurpose
import com.example.boschlaser.shared.model.LineShape
import com.example.boschlaser.shared.model.LineStyle
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.SketchLine
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.tool.PointerContext
import com.example.boschlaser.shared.tool.ToolFailure
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LineworkTest {
    private fun context(point: Vec2, grid: Double? = null) = PointerContext(
        point, endpointTolerance = 24.0, wallTolerance = 20.0, columnTolerance = 14.0,
        openingTolerance = 14.0, snapTolerance = 18.0, columnSnapTolerance = 12.0,
        gridStep = grid, dragThreshold = 4.0, viewportScale = 1.0,
    )

    private fun tap(editor: SketchEditor, point: Vec2, context: PointerContext = context(point)) {
        editor.pointerDown(point, context)
        editor.pointerUp(point, context)
    }

    private fun roomWalls(): Map<String, Wall> {
        // 100 mm walls centred on a 6100 x 4100 rectangle give a 6000 x 4000 clear room.
        val list = listOf(
            Wall("top", Vec2(50.0, 50.0), Vec2(6150.0, 50.0), 100.0),
            Wall("right", Vec2(6150.0, 50.0), Vec2(6150.0, 4150.0), 100.0),
            Wall("bottom", Vec2(6150.0, 4150.0), Vec2(50.0, 4150.0), 100.0),
            Wall("left", Vec2(50.0, 4150.0), Vec2(50.0, 50.0), 100.0),
        )
        return list.associateBy(Wall::id)
    }

    @Test fun t01NewLinesAlwaysUseDashedCeilingProjection() {
        var next = 0
        val editor = SketchEditor(idFactory = { "line-${++next}" })
        assertTrue(editor.addLine(listOf(Vec2(0.0, 0.0), Vec2(3000.0, 0.0))))
        val open = editor.document.lines.getValue("line-1")
        assertEquals(LinePurpose.CEILING_PROJECTION, open.purpose)
        assertEquals(LineStyle.DASHED, open.lineStyle)
        assertFalse(open.closed)
        assertNull(open.heightMm)
        assertEquals(SketchLine.DEFAULT_CEILING_HEIGHT, open.ceilingHeightMm)

        assertTrue(editor.addLine(listOf(Vec2(0.0, 100.0), Vec2(3000.0, 100.0), Vec2(3000.0, 400.0)),
            closed = true))
        val closed = editor.document.lines.getValue("line-2")
        assertEquals(LinePurpose.CEILING_PROJECTION, closed.purpose)
        assertEquals(LineStyle.DASHED, closed.lineStyle)
        assertTrue(closed.closed)
        assertEquals(3, closed.vertices.size)
        assertTrue(editor.undo())
        assertNull(editor.document.lines["line-2"])
        assertTrue(editor.redo())
        assertEquals(closed, editor.document.lines["line-2"])
    }

    @Test fun t02ChangingPlanLineToDashedNeverTurnsItIntoCeilingProjection() {
        val line = SketchLine("line", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0)))
        val editor = SketchEditor(SketchDocument(lines = mapOf(line.id to line)))
        assertTrue(editor.updateLineStyle(line.id, LineStyle.DASHED))
        val updated = editor.document.lines.getValue(line.id)
        assertEquals(LineStyle.DASHED, updated.lineStyle)
        assertEquals(LinePurpose.PLAN, updated.purpose)
        assertTrue(editor.updateLineStyle(line.id, LineStyle.DASH_DOT))
        assertEquals(LineStyle.DASH_DOT, editor.document.lines.getValue(line.id).lineStyle)
        assertFalse(editor.updateLineStyle(line.id, LineStyle.DASH_DOT))
        editor.select(Selection.Line(line.id))
        assertEquals(LineStyle.DASH_DOT, editor.document.lines.getValue(line.id).lineStyle)
        assertEquals(LinePurpose.PLAN, editor.document.lines.getValue(line.id).purpose)
        assertTrue(editor.undo())
        assertEquals(LineStyle.DASHED, editor.document.lines.getValue(line.id).lineStyle)
        assertTrue(editor.undo())
        assertEquals(line, editor.document.lines.getValue(line.id))
    }

    @Test fun t03LineToolDrawsOpenAndClosedCeilingContoursWithoutWalls() {
        var next = 0
        val editor = SketchEditor(idFactory = { "line-${++next}" })
        editor.setTool(ToolType.LINE)
        assertEquals(ToolType.LINE, editor.state.tool)

        tap(editor, Vec2(0.0, 0.0))
        tap(editor, Vec2(1200.0, 0.0))
        assertEquals(2, editor.state.linePoints.size)
        assertTrue(editor.finishLinePlacement().documentChanged)
        val open = editor.document.lines.getValue("line-1")
        assertFalse(open.closed)
        assertEquals(listOf(Vec2(0.0, 0.0), Vec2(1200.0, 0.0)), open.vertices)
        assertEquals(LineStyle.DASHED, open.lineStyle)
        assertEquals(LinePurpose.CEILING_PROJECTION, open.purpose)

        tap(editor, Vec2(0.0, 0.0))
        tap(editor, Vec2(1000.0, 0.0))
        tap(editor, Vec2(1000.0, 500.0))
        tap(editor, Vec2(0.0, 500.0))
        tap(editor, Vec2(0.0, 0.0)) // tap the first point to close
        val closed = editor.document.lines.getValue("line-2")
        assertTrue(closed.closed)
        assertEquals(4, closed.vertices.size)
        assertEquals(3000.0, LineworkGeometry.length(closed), 1e-9)

        // A single confirmed point is discarded by Finish and never creates a degenerate line.
        tap(editor, Vec2(2000.0, 2000.0))
        val discarded = editor.finishLinePlacement()
        assertFalse(discarded.documentChanged)
        assertNull(discarded.failure)
        assertTrue(editor.state.linePoints.isEmpty())
        assertEquals(2, editor.document.lines.size)

        // Two points tapped at the same first point cannot create a duplicate/self-closing line.
        tap(editor, Vec2(3000.0, 0.0))
        tap(editor, Vec2(4000.0, 0.0))
        tap(editor, Vec2(3000.0, 0.0))
        assertEquals(2, editor.state.linePoints.size)
        editor.cancelPointer()
    }

    @Test fun switchingToolsCancelsCeilingDraftWithoutChangingDocument() {
        val editor = SketchEditor()
        editor.setTool(ToolType.LINE)
        tap(editor, Vec2(0.0, 0.0))
        tap(editor, Vec2(1000.0, 0.0))
        assertEquals(2, editor.state.linePoints.size)
        editor.setTool(ToolType.SELECT)
        assertTrue(editor.state.linePoints.isEmpty())
        assertNull(editor.state.preview)
        assertTrue(editor.document.lines.isEmpty())
        assertFalse(editor.canUndo)
        editor.setTool(ToolType.WALL)
        assertTrue(editor.document.lines.isEmpty())
    }

    @Test fun t04T05CeilingProjectionOverlaysRoomWithoutChangingAreaOrWalls() {
        val walls = roomWalls()
        val source = SketchDocument(walls = walls)
        val editor = SketchEditor(source)
        val originalRoom = assertNotNull(editor.roomPlan().at(Vec2(3000.0, 2000.0)))
        assertEquals(24.0, originalRoom.areaSquareMeters, 1e-9)

        editor.setTool(ToolType.LINE)
        val beam = listOf(Vec2(1000.0, 500.0), Vec2(1300.0, 500.0), Vec2(1300.0, 3500.0), Vec2(1000.0, 3500.0))
        for (point in beam) tap(editor, point)
        tap(editor, beam.first())
        val line = editor.document.lines.values.single()
        assertTrue(line.closed)
        assertEquals(300.0, Geometry.distance(line.vertices[0], line.vertices[1]), 1e-9)
        assertEquals(3000.0, Geometry.distance(line.vertices[1], line.vertices[2]), 1e-9)

        // Overlap/cross walls as well; wall geometry and room topology must stay untouched.
        tap(editor, Vec2(50.0, 50.0))
        tap(editor, Vec2(6150.0, 50.0))
        tap(editor, Vec2(3000.0, 50.0))
        tap(editor, Vec2(3000.0, 4150.0))
        assertTrue(editor.finishLinePlacement().documentChanged)
        assertEquals(2, editor.document.lines.size)
        assertEquals(walls, editor.document.walls)
        assertEquals(4, editor.document.walls.size)
        assertEquals(24.0, assertNotNull(editor.roomPlan().at(Vec2(3000.0, 2000.0))).areaSquareMeters, 1e-9)
        assertTrue(editor.document.openings.isEmpty())
        assertTrue(editor.document.rooms.isEmpty())
        assertTrue(editor.document.floors.isEmpty())
        // Wall-level operations still only see walls.
        val plan = RoomPlan.from(editor.document.walls.values)
        assertEquals(24.0, assertNotNull(plan.at(Vec2(3000.0, 2000.0))).areaSquareMeters, 1e-9)
    }

    @Test fun t06T07CeilingGeometryIsAlwaysVisibleAndAnnotationToggleDoesNotAffectIt() {
        val line = SketchLine("ceiling", listOf(Vec2(0.0, 0.0), Vec2(2000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION, heightMm = 2450.0)
        val plan = SketchLine("plan", listOf(Vec2(0.0, 500.0), Vec2(2000.0, 500.0)))
        val source = SketchDocument(lines = linkedMapOf(line.id to line, plan.id to plan))
        val editor = SketchEditor(source)
        val hit = HitTestEngine()
        val hitContext = HitTestContext(24.0, 14.0, 14.0, 20.0)

        assertEquals(listOf(HitResult.Line("ceiling")), hit.hitTest(source, Vec2(1000.0, 0.0), hitContext))
        editor.select(Selection.Line(line.id))
        assertEquals(Selection.Line(line.id), editor.state.selection)
        // Hiding annotations never hides ceiling geometry or clears its selection.
        editor.annotationsVisible = false
        assertEquals(Selection.Line(line.id), editor.state.selection)
        assertEquals(source, editor.document)
        assertFalse(editor.canUndo)
        assertTrue(hit.hitTest(source, Vec2(1000.0, 0.0), hitContext.copy(includeCeiling = false)).isEmpty())
        assertTrue(editor.snapEngine.snapLinework(source, Vec2(2.0, 2.0),
            SnapContext(10.0, gridStep = 100.0), includeCeiling = false).type == SnapType.GRID)
        assertEquals(SnapType.ENDPOINT, editor.snapEngine.snapLinework(source, Vec2(2.0, 2.0),
            SnapContext(10.0, gridStep = 100.0), includeCeiling = true).type)
        assertNotNull(SelectionManager.valid(source, Selection.Line(line.id)))

        val window = selectInWindow(source, SelectionWindow(Vec2(-10.0, -10.0), Vec2(2010.0, 510.0)),
            includeDimensions = true, includeCeiling = true)
        assertEquals(setOf(Selection.Line(plan.id), Selection.Line(line.id)), window)

        // Showing annotations again keeps ceiling selection and tap behavior unchanged.
        editor.annotationsVisible = true
        editor.setTool(ToolType.SELECT)
        editor.pointerDown(Vec2(1000.0, 0.0), context(Vec2(1000.0, 0.0)))
        editor.pointerUp(Vec2(1000.0, 0.0), context(Vec2(1000.0, 0.0)))
        assertEquals(Selection.Line(line.id), editor.state.selection)
        assertEquals(source, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test fun t08DashedGapHitSnapAndSelectionUseFullLogicalGeometry() {
        val dashed = SketchLine("dash", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED)
        val dotDash = SketchLine("dot", listOf(Vec2(0.0, 300.0), Vec2(1000.0, 300.0)), lineStyle = LineStyle.DASH_DOT)
        val source = SketchDocument(lines = linkedMapOf(dashed.id to dashed, dotDash.id to dotDash))
        val hit = HitTestEngine()
        val hitContext = HitTestContext(24.0, 14.0, 14.0, 20.0)
        assertEquals(listOf(HitResult.Line("dash")), hit.hitTest(source, Vec2(500.0, 0.0), hitContext))
        assertEquals(listOf(HitResult.Line("dot")), hit.hitTest(source, Vec2(500.0, 300.0), hitContext))
        assertEquals(1000.0, LineworkGeometry.length(dashed), 1e-9)
        assertTrue(LineworkGeometry.hit(dashed, Vec2(500.0, 12.0), 20.0))
        assertFalse(LineworkGeometry.hit(dashed, Vec2(500.0, 25.0), 20.0))

        val editor = SketchEditor(source)
        val snapped = editor.snapEngine.snapLinework(source, Vec2(500.0, 6.0),
            SnapContext(20.0, gridStep = 100.0))
        assertEquals(SnapType.OBJECT_EDGE, snapped.type)
        assertEquals(Vec2(500.0, 0.0), snapped.point)
        assertEquals("dash", snapped.targetId)
        val endpoint = editor.snapEngine.snapLinework(source, Vec2(3.0, 2.0),
            SnapContext(20.0, gridStep = 100.0))
        assertEquals(SnapType.ENDPOINT, endpoint.type)
        assertEquals(Vec2(0.0, 0.0), endpoint.point)

        editor.setTool(ToolType.SELECT)
        editor.pointerDown(Vec2(500.0, 0.0), context(Vec2(500.0, 0.0)))
        editor.pointerUp(Vec2(500.0, 0.0), context(Vec2(500.0, 0.0)))
        assertEquals(Selection.Line("dash"), editor.state.selection)
        assertEquals(1000.0, LineworkGeometry.length(editor.document.lines.getValue("dash")), 1e-9)
    }

    @Test fun t09T10CeilingHeightIsAValidatedLinePropertyWithUndoRedo() {
        val ceiling = SketchLine("beam", listOf(Vec2(0.0, 0.0), Vec2(3000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION)
        val plan = SketchLine("plan", listOf(Vec2(0.0, 500.0), Vec2(1000.0, 500.0)))
        val editor = SketchEditor(SketchDocument(lines = linkedMapOf(ceiling.id to ceiling, plan.id to plan)))
        assertNull(ceiling.heightMm)
        assertEquals(3000.0, ceiling.ceilingHeightMm)
        assertEquals(3000.0, SketchLine.DEFAULT_CEILING_HEIGHT)

        assertTrue(editor.updateLineHeight(ceiling.id, 2450.0))
        assertEquals(2450.0, editor.document.lines.getValue(ceiling.id).heightMm)
        assertEquals(2450.0, editor.document.lines.getValue(ceiling.id).ceilingHeightMm)
        assertFalse(editor.updateLineHeight(ceiling.id, 2450.0))
        assertTrue(editor.undo())
        assertNull(editor.document.lines.getValue(ceiling.id).heightMm)
        assertTrue(editor.redo())
        assertEquals(2450.0, editor.document.lines.getValue(ceiling.id).heightMm)
        assertTrue(editor.undo())

        // Height applies to ceiling projections only; invalid values are rejected atomically.
        assertFalse(editor.updateLineHeight(plan.id, 3000.0))
        assertFalse(editor.updateLineHeight("missing", 3000.0))
        for (bad in listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY, 100001.0)) {
            assertFalse(editor.updateLineHeight(ceiling.id, bad), bad.toString())
        }
        assertNull(editor.document.lines.getValue(ceiling.id).heightMm)
        assertTrue(editor.updateLineHeight(ceiling.id, 100000.0))
        assertEquals(100000.0, editor.document.lines.getValue(ceiling.id).heightMm)
        assertTrue(editor.undo())

        // Setting a value and clearing back to the 3000 mm default are undoable steps.
        assertTrue(editor.updateLineHeight(ceiling.id, 2700.0))
        assertTrue(editor.updateLineHeight(ceiling.id, null))
        assertNull(editor.document.lines.getValue(ceiling.id).heightMm)
        assertEquals(3000.0, editor.document.lines.getValue(ceiling.id).ceilingHeightMm)
        assertTrue(editor.undo())
        assertEquals(2700.0, editor.document.lines.getValue(ceiling.id).heightMm)
    }

    @Test fun t11MoveEditConvertDeleteAndUndoRedoPreserveSemanticsStyleAndHeight() {
        val ceiling = SketchLine("line", listOf(Vec2(0.0, 0.0), Vec2(3000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION, heightMm = 2450.0)
        val source = SketchDocument(lines = mapOf(ceiling.id to ceiling))
        val editor = SketchEditor(source)
        editor.setTool(ToolType.SELECT)

        // Move the whole line; the height property travels with it.
        editor.pointerDown(Vec2(1500.0, 0.0), context(Vec2(1500.0, 0.0)))
        editor.pointerUp(Vec2(1500.0, 0.0), context(Vec2(1500.0, 0.0)))
        assertEquals(Selection.Line(ceiling.id), editor.state.selection)
        editor.pointerDown(Vec2(1500.0, 0.0), context(Vec2(1500.0, 0.0)))
        editor.pointerMove(Vec2(1800.0, 400.0), context(Vec2(1800.0, 400.0)))
        assertEquals(ceiling, editor.document.lines.getValue(ceiling.id))
        val previewLine = editor.renderDocument.lines.getValue(ceiling.id)
        assertEquals(Vec2(300.0, 400.0), previewLine.vertices[0])
        assertEquals(2450.0, previewLine.heightMm)
        editor.pointerUp(Vec2(1800.0, 400.0), context(Vec2(1800.0, 400.0)))
        val movedLine = editor.document.lines.getValue(ceiling.id)
        assertEquals(listOf(Vec2(300.0, 400.0), Vec2(3300.0, 400.0)), movedLine.vertices)
        assertEquals(2450.0, movedLine.heightMm)
        assertTrue(editor.undo())
        assertEquals(source, editor.document)
        assertTrue(editor.redo())
        assertEquals(movedLine, editor.document.lines.getValue(ceiling.id))
        assertTrue(editor.undo())

        // Drag one endpoint vertex; style and height stay unchanged.
        editor.select(Selection.Line(ceiling.id))
        editor.pointerDown(Vec2(3000.0, 0.0), context(Vec2(3000.0, 0.0)))
        assertEquals(SelectionGestureTarget.LineVertex(ceiling.id, 1), editor.state.selectionGesture?.target)
        editor.pointerMove(Vec2(3500.0, 500.0), context(Vec2(3500.0, 500.0)))
        editor.pointerUp(Vec2(3500.0, 500.0), context(Vec2(3500.0, 500.0)))
        val edited = editor.document.lines.getValue(ceiling.id)
        assertEquals(listOf(Vec2(0.0, 0.0), Vec2(3500.0, 500.0)), edited.vertices)
        assertEquals(2450.0, edited.heightMm)
        assertTrue(editor.undo())
        assertEquals(source, editor.document)

        // Explicit style change, conversion clears height, and reverse conversion uses defaults.
        assertTrue(editor.updateLineStyle(ceiling.id, LineStyle.DASH_DOT))
        assertTrue(editor.convertLinePurpose(ceiling.id, LinePurpose.PLAN))
        val converted = editor.document.lines.getValue(ceiling.id)
        assertEquals(LinePurpose.PLAN, converted.purpose)
        assertEquals(LineStyle.SOLID, converted.lineStyle)
        assertNull(converted.heightMm)
        assertTrue(editor.undo())
        val restoredCeiling = editor.document.lines.getValue(ceiling.id)
        assertEquals(LinePurpose.CEILING_PROJECTION, restoredCeiling.purpose)
        assertEquals(LineStyle.DASH_DOT, restoredCeiling.lineStyle)
        assertEquals(2450.0, restoredCeiling.heightMm)
        assertTrue(editor.undo())
        assertEquals(LineStyle.DASHED, editor.document.lines.getValue(ceiling.id).lineStyle)
        assertEquals(source, editor.document)

        assertTrue(editor.convertLinePurpose(ceiling.id, LinePurpose.PLAN))
        assertTrue(editor.convertLinePurpose(ceiling.id, LinePurpose.CEILING_PROJECTION))
        val reconverted = editor.document.lines.getValue(ceiling.id)
        assertEquals(LineStyle.DASHED, reconverted.lineStyle)
        assertNull(reconverted.heightMm)
        assertTrue(editor.undo())
        assertTrue(editor.undo())

        // Deleting the line is one atomic undo step.
        assertTrue(editor.deleteLine(ceiling.id))
        assertTrue(editor.document.lines.isEmpty())
        assertTrue(editor.undo())
        assertEquals(source, editor.document)
    }

    @Test fun t18OverlappingLinesPreferCeilingProjectionAndCycleOnRepeatedTaps() {
        val plan = SketchLine("plan", listOf(Vec2(0.0, 0.0), Vec2(2000.0, 0.0)))
        val ceiling = SketchLine("ceiling", listOf(Vec2(0.0, 0.0), Vec2(2000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION)
        var next = 0
        val editor = SketchEditor(SketchDocument(lines = linkedMapOf(plan.id to plan, ceiling.id to ceiling)),
            idFactory = { "line-${++next}" })
        editor.setTool(ToolType.SELECT)
        val point = Vec2(1000.0, 0.0)

        // Ceiling projection has no selectable mode, so it always wins the initial overlap hit.
        editor.pointerDown(point, context(point))
        editor.pointerUp(point, context(point))
        assertEquals(Selection.Line("ceiling"), editor.state.selection)

        // Repeated taps at the same overlapping location cycle to the other line.
        editor.pointerDown(point, context(point))
        editor.pointerUp(point, context(point))
        assertEquals(Selection.Line("plan"), editor.state.selection)
        editor.pointerDown(point, context(point))
        editor.pointerUp(point, context(point))
        assertEquals(Selection.Line("ceiling"), editor.state.selection)

        // The ceiling tool always adds dashed ceiling projections without altering existing geometry.
        editor.setTool(ToolType.LINE)
        editor.pointerDown(point, context(point))
        editor.pointerUp(point, context(point))
        editor.pointerDown(Vec2(2000.0, 1000.0), context(Vec2(2000.0, 1000.0)))
        editor.pointerUp(Vec2(2000.0, 1000.0), context(Vec2(2000.0, 1000.0)))
        assertTrue(editor.finishLinePlacement().documentChanged)
        val added = editor.document.lines.getValue("line-1")
        assertEquals(LinePurpose.CEILING_PROJECTION, added.purpose)
        assertEquals(LineStyle.DASHED, added.lineStyle)
        assertEquals(LinePurpose.CEILING_PROJECTION, editor.document.lines.getValue("ceiling").purpose)
        assertEquals(plan, editor.document.lines.getValue("plan"))
        assertEquals(ceiling, editor.document.lines.getValue("ceiling"))
    }

    @Test fun commandsValidateInputsAndSketchLineRejectsInvalidHeights() {
        val line = SketchLine("line", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION)
        val document = SketchDocument(lines = mapOf(line.id to line))
        assertNull(AddLineCommand(line).apply(document))
        assertNull(UpdateLineStyleCommand("missing", LineStyle.DASHED).apply(document))
        assertNull(UpdateLineHeightCommand("missing", 2500.0).apply(document))
        assertNull(UpdateLineHeightCommand(line.id, 0.0).apply(document))
        assertNull(UpdateLineHeightCommand(line.id, -5.0).apply(document))
        assertNull(UpdateLineHeightCommand(line.id, Double.NaN).apply(document))
        assertNull(UpdateLineHeightCommand(line.id, 100001.0).apply(document))
        assertNull(UpdateLineHeightCommand(line.id, null).apply(document))
        val withHeight = UpdateLineHeightCommand(line.id, 2500.0).apply(document)
        assertNotNull(withHeight)
        assertEquals(2500.0, withHeight.lines.getValue(line.id).heightMm)
        assertNull(UpdateLineHeightCommand(line.id, 2500.0).apply(withHeight))
        assertNull(ConvertLinePurposeCommand("missing", LinePurpose.PLAN).apply(document))
        assertNull(ConvertLinePurposeCommand(line.id, LinePurpose.CEILING_PROJECTION).apply(document))
        assertNull(TranslateLineCommand("missing", Vec2(1.0, 1.0)).apply(document))
        assertNull(TranslateLineCommand(line.id, Vec2(0.0, 0.0)).apply(document))
        assertNull(DeleteLineCommand("missing").apply(document))
        val plan = SketchLine("plan", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0)))
        assertNull(UpdateLineHeightCommand(plan.id, 2500.0).apply(document.copy(lines = mapOf(plan.id to plan))))

        assertFailsWith<IllegalArgumentException> { SketchLine("bad", listOf(Vec2(0.0, 0.0))) }
        assertFailsWith<IllegalArgumentException> { SketchLine("bad", listOf(Vec2(0.0, 0.0), Vec2(0.0, 0.0))) }
        assertFailsWith<IllegalArgumentException> { SketchLine("bad", listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0)), closed = true) }
        assertFailsWith<IllegalArgumentException> { SketchLine("bad", listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0)), heightMm = 2500.0) }
        for (bad in listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY, 100001.0)) {
            assertFailsWith<IllegalArgumentException> {
                SketchLine("bad", listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0)), purpose = LinePurpose.CEILING_PROJECTION, heightMm = bad)
            }
        }
        assertEquals(100000.0, SketchLine("ok", listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0)),
            purpose = LinePurpose.CEILING_PROJECTION, heightMm = 100000.0).heightMm)
        assertEquals(LineStyle.SOLID, line.withPurpose(LinePurpose.PLAN).lineStyle)
        assertNull(line.copy(heightMm = 2500.0).withPurpose(LinePurpose.PLAN).heightMm)
    }

    @Test fun polygonalOutlineToolPlacesRectangleAndCircleAsClosedShapes() {
        var next = 0
        val editor = SketchEditor(idFactory = { "line-${++next}" })
        editor.setTool(ToolType.LINE)
        editor.placement = editor.placement.copy(ceilingShape = LineShape.RECTANGLE)

        tap(editor, Vec2(0.0, 0.0))
        assertEquals(1, editor.state.linePoints.size)
        assertEquals(LineShape.RECTANGLE, (editor.state.preview as? SketchPreview.Line)?.shape)
        // Switching shape discards the pending draft instead of mixing placement modes.
        editor.placement = editor.placement.copy(ceilingShape = LineShape.CIRCLE)
        assertTrue(editor.state.linePoints.isEmpty())
        assertNull(editor.state.preview)
        editor.placement = editor.placement.copy(ceilingShape = LineShape.RECTANGLE)

        tap(editor, Vec2(0.0, 0.0))
        tap(editor, Vec2(1000.0, 500.0))
        val rectangle = editor.document.lines.getValue("line-1")
        assertTrue(rectangle.closed)
        assertEquals(LineShape.RECTANGLE, rectangle.shape)
        assertEquals(listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(1000.0, 500.0), Vec2(0.0, 500.0)), rectangle.vertices)
        assertEquals(LinePurpose.CEILING_PROJECTION, rectangle.purpose)
        assertEquals(LineStyle.DASHED, rectangle.lineStyle)
        assertEquals(3000.0, LineworkGeometry.length(rectangle), 1e-9)
        assertEquals(4, rectangle.controls.size)
        assertTrue(rectangle.edgeMidpoints.isEmpty())
        assertTrue(LineworkGeometry.hit(rectangle, Vec2(500.0, 0.0), 1.0))
        assertFalse(LineworkGeometry.hit(rectangle, Vec2(500.0, 250.0), 2.0))
        assertEquals(Vec2(10.0, 10.0), rectangle.translated(Vec2(10.0, 10.0)).vertices.first())
        assertEquals(LineShape.RECTANGLE, rectangle.translated(Vec2(10.0, 10.0)).shape)

        // A zero-width second corner is rejected and leaves no partial line.
        tap(editor, Vec2(2000.0, 0.0))
        editor.pointerDown(Vec2(2000.0, 800.0), context(Vec2(2000.0, 800.0)))
        assertEquals(ToolFailure.INVALID_LINE, editor.pointerUp(Vec2(2000.0, 0.0), context(Vec2(2000.0, 0.0))).failure)
        assertEquals(1, editor.document.lines.size)
        editor.cancelPointer()

        // Circle placement samples 64 vertices yet hits, measures and draws as a true circle.
        editor.placement = editor.placement.copy(ceilingShape = LineShape.CIRCLE)
        tap(editor, Vec2(1000.0, 1000.0))
        assertEquals(LineShape.CIRCLE, (editor.state.preview as? SketchPreview.Line)?.shape)
        tap(editor, Vec2(1300.0, 1000.0))
        val circle = editor.document.lines.getValue("line-2")
        assertEquals(LineShape.CIRCLE, circle.shape)
        assertTrue(circle.closed)
        assertEquals(SketchLine.CIRCLE_SAMPLES, circle.vertices.size)
        assertEquals(1000.0, circle.center.x, 1e-9)
        assertEquals(1000.0, circle.center.y, 1e-9)
        assertEquals(300.0, circle.radius, 1e-9)
        assertEquals(2.0 * PI * 300.0, LineworkGeometry.length(circle), 1e-9)
        assertEquals(0.0, LineworkGeometry.distance(circle, Vec2(1000.0, 1300.0)), 1e-9)
        assertEquals(300.0, LineworkGeometry.distance(circle, Vec2(1000.0, 1000.0)), 1e-9)
        assertTrue(LineworkGeometry.hit(circle, Vec2(1000.0, 1300.0), 1e-6))
        assertFalse(LineworkGeometry.hit(circle, Vec2(1000.0, 1000.0), 1.0))
        assertFalse(LineworkGeometry.hit(circle, Vec2(1220.0, 1220.0), 10.0))
        assertEquals(4, circle.controls.size)
        circle.controls.forEach { control ->
            assertEquals(300.0, Geometry.distance(circle.center, control), 1e-9)
        }
        assertEquals(300.0, circle.controls[0].x - circle.center.x, 1e-9)
        val resized = assertNotNull(circle.editedControl(0, Vec2(1500.0, 1000.0)))
        assertEquals(500.0, resized.radius, 1e-9)
        assertEquals(circle.center, resized.center)
        assertEquals(LineShape.CIRCLE, resized.shape)
        assertNull(circle.editedControl(0, circle.center))
        assertNull(circle.insertedVertex(0))
        assertNull(circle.removedVertex(0))
        val moved = circle.translated(Vec2(50.0, -50.0))
        assertEquals(LineShape.CIRCLE, moved.shape)
        assertEquals(1050.0, moved.center.x, 1e-9)
        assertEquals(300.0, moved.radius, 1e-9)

        // A degenerate radius is rejected just like a zero-size rectangle.
        tap(editor, Vec2(2000.0, 2000.0))
        editor.pointerDown(Vec2(2000.0, 2000.0), context(Vec2(2000.0, 2000.0)))
        assertEquals(ToolFailure.INVALID_LINE, editor.pointerUp(Vec2(2000.0, 2000.0), context(Vec2(2000.0, 2000.0))).failure)
        assertEquals(2, editor.document.lines.size)
        editor.cancelPointer()

        // Self-intersecting polygon outlines are rejected on close while keeping the draft.
        editor.placement = editor.placement.copy(ceilingShape = LineShape.POLYGON)
        for (point in listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(0.0, 1000.0), Vec2(1000.0, 1000.0))) {
            tap(editor, point)
        }
        assertEquals(4, editor.state.linePoints.size)
        editor.pointerDown(Vec2(0.0, 0.0), context(Vec2(0.0, 0.0)))
        assertEquals(ToolFailure.INVALID_LINE, editor.pointerUp(Vec2(0.0, 0.0), context(Vec2(0.0, 0.0))).failure)
        assertEquals(2, editor.document.lines.size)
        assertEquals(4, editor.state.linePoints.size)
        editor.cancelPointer()
    }

    @Test fun polygonLineAddsDeletesVerticesAndConvertsBetweenShapes() {
        val polygon = SketchLine("poly", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0),
            Vec2(1000.0, 1000.0), Vec2(0.0, 1000.0)), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON)
        assertEquals(4, polygon.edgeMidpoints.size)
        val editor = SketchEditor(SketchDocument(lines = mapOf(polygon.id to polygon)))
        editor.setTool(ToolType.SELECT)
        editor.select(Selection.Line(polygon.id))

        // Tapping an edge midpoint inserts a vertex and dragging moves it in one undo step.
        val midpoint = Vec2(1000.0, 500.0)
        editor.pointerDown(midpoint, context(midpoint))
        assertEquals(SelectionGestureTarget.LineEdge(polygon.id, 1), editor.state.selectionGesture?.target)
        assertEquals(2, editor.state.selectedLineVertex)
        val dragged = Vec2(1200.0, 500.0)
        editor.pointerMove(dragged, context(dragged))
        editor.pointerUp(dragged, context(dragged))
        val edited = editor.document.lines.getValue(polygon.id)
        assertEquals(5, edited.vertices.size)
        assertEquals(Vec2(1200.0, 500.0), edited.vertices[2])
        assertEquals(LineShape.POLYGON, edited.shape)
        assertTrue(edited.closed)
        assertEquals(LinePurpose.CEILING_PROJECTION, edited.purpose)
        assertEquals(LineStyle.DASHED, edited.lineStyle)
        assertTrue(editor.undo())
        assertEquals(polygon, editor.document.lines.getValue(polygon.id))
        assertTrue(editor.redo())
        assertEquals(edited, editor.document.lines.getValue(polygon.id))

        // Selecting a vertex enables deletion; undo restores the exact five-vertex contour.
        editor.select(Selection.Line(polygon.id))
        editor.pointerDown(dragged, context(dragged))
        assertEquals(SelectionGestureTarget.LineVertex(polygon.id, 2), editor.state.selectionGesture?.target)
        editor.pointerUp(dragged, context(dragged))
        assertEquals(2, editor.state.selectedLineVertex)
        assertTrue(editor.deleteSelectedLineVertex())
        assertNull(editor.state.selectedLineVertex)
        assertEquals(polygon, editor.document.lines.getValue(polygon.id))
        assertTrue(editor.undo())
        assertEquals(edited, editor.document.lines.getValue(polygon.id))

        // Invalid edits are rejected atomically; at least three vertices must remain.
        val triangle = SketchLine("tri", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0), Vec2(500.0, 800.0)), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON)
        assertNull(triangle.removedVertex(0))
        val quad = assertNotNull(triangle.insertedVertex(1))
        assertEquals(4, quad.vertices.size)
        assertEquals(Vec2(750.0, 400.0), quad.vertices[2])
        assertEquals(3, assertNotNull(quad.removedVertex(2)).vertices.size)
        assertNull(polygon.editedControl(0, Vec2(1000.0, 0.0))) // duplicate corner degenerates an edge
        assertNull(polygon.editedControl(0, Vec2(1500.0, 500.0))) // crossing edges are rejected
        assertFalse(SketchEditor(SketchDocument(lines = mapOf(triangle.id to triangle)))
            .apply { select(Selection.Line(triangle.id)); setTool(ToolType.SELECT) }.deleteSelectedLineVertex())
        assertNull(polygon.insertedVertex(-1))
        assertNull(polygon.insertedVertex(4))
        assertNull(polygon.removedVertex(4))

        // Shape conversion keeps the bounding box: rectangle -> circle -> polygon and back.
        val converter = SketchEditor(SketchDocument(lines = mapOf(polygon.id to polygon)))
        assertTrue(converter.updateLineShape(polygon.id, LineShape.RECTANGLE))
        val rectangle = converter.document.lines.getValue(polygon.id)
        assertEquals(LineShape.RECTANGLE, rectangle.shape)
        assertEquals(4, rectangle.vertices.size)
        assertEquals(polygon.vertices, rectangle.vertices)
        assertFalse(converter.updateLineShape(polygon.id, LineShape.RECTANGLE))
        assertTrue(converter.updateLineShape(polygon.id, LineShape.CIRCLE))
        val circle = converter.document.lines.getValue(polygon.id)
        assertEquals(LineShape.CIRCLE, circle.shape)
        assertEquals(SketchLine.CIRCLE_SAMPLES, circle.vertices.size)
        assertEquals(500.0, circle.center.x, 1e-9)
        assertEquals(500.0, circle.center.y, 1e-9)
        assertEquals(500.0, circle.radius, 1e-9)
        assertTrue(converter.undo())
        assertEquals(rectangle, converter.document.lines.getValue(polygon.id))
        assertTrue(converter.undo())
        assertEquals(polygon, converter.document.lines.getValue(polygon.id))
        assertTrue(converter.redo())
        assertTrue(converter.redo())
        assertEquals(circle, converter.document.lines.getValue(polygon.id))
        assertTrue(converter.updateLineShape(polygon.id, LineShape.POLYGON))
        val materialized = converter.document.lines.getValue(polygon.id)
        assertEquals(LineShape.POLYGON, materialized.shape)
        assertEquals(circle.vertices, materialized.vertices)
        assertTrue(converter.updateLineShape(polygon.id, LineShape.RECTANGLE))
        val rebound = converter.document.lines.getValue(polygon.id)
        assertEquals(LineShape.RECTANGLE, rebound.shape)
        assertEquals(4, rebound.vertices.size)

        // Plan lines never convert and degenerate bounds cannot become circles.
        val plan = SketchLine("plan", listOf(Vec2(0.0, 0.0), Vec2(1000.0, 0.0)))
        assertFalse(SketchEditor(SketchDocument(lines = mapOf(plan.id to plan))).updateLineShape(plan.id, LineShape.RECTANGLE))
        assertNull(UpdateLineShapeCommand("missing", LineShape.CIRCLE).apply(converter.document))
        val collinear = SketchLine("flat", listOf(Vec2(0.0, 0.0), Vec2(500.0, 0.0), Vec2(1000.0, 0.0)), closed = true,
            purpose = LinePurpose.CEILING_PROJECTION, lineStyle = LineStyle.DASHED, shape = LineShape.POLYGON)
        assertNull(collinear.withShape(LineShape.CIRCLE))
    }
}
