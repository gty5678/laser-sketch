package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.*
import com.example.boschlaser.shared.geometry.*
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.*
import com.example.boschlaser.shared.export.sketchDxf
import kotlin.test.*

class StairToolTest {
    private fun context(p: Vec2) = com.example.boschlaser.shared.tool.PointerContext(p,20.0,10.0,10.0,10.0,10.0,10.0)
    private fun tap(e: SketchEditor, p: Vec2) {
        e.pointerDown(p,context(p)); e.pointerUp(p,context(p))
    }
    @Test fun straightEndpointsFixOppositeEndAndPreserveParameters() {
        val original = Stair("s", rotation = 35.0, direction = StairDirection.DOWN)
        val moved = original.movedEndpoint(true, Vec2(-500.0, 200.0))!!
        assertEquals(original.end.x, moved.end.x, 1e-6)
        assertEquals(original.end.y, moved.end.y, 1e-6)
        assertEquals(original.width, moved.width)
        assertEquals(original.rise, moved.rise)
        assertEquals(original.steps, moved.steps)
        assertEquals(original.direction, moved.direction)
        val endMoved = moved.movedEndpoint(false, Vec2(500.0, 2000.0))!!
        assertEquals(moved.origin, endMoved.origin)
        assertEquals(500.0, endMoved.end.x, 1e-6)
        assertEquals(2000.0, endMoved.end.y, 1e-6)
        assertNull(original.movedEndpoint(false, original.origin))
        assertNull(original.movedEndpoint(false, original.origin + Vec2(100001.0, 0.0)))
    }
    @Test fun endpointDragPreservesTouchOffsetPreviewsCancelsAndCommitsOneUndo() {
        for (start in listOf(true, false)) {
            val original = Stair("s")
            val e = SketchEditor(SketchDocument(stairs = mapOf("s" to original)))
            e.select(Selection.Stair("s"))
            val endpoint = if (start) original.origin else original.end
            val down = endpoint + Vec2(5.0, 4.0)
            val moved = down + Vec2(300.0, 500.0)
            e.pointerDown(down, context(down))
            assertTrue(e.state.selectionGesture?.target is SelectionGestureTarget.StairEndpoint)
            e.pointerMove(moved, context(moved))
            val preview = e.renderDocument.stairs.getValue("s")
            val accepted = if (start) preview.origin else preview.end
            assertEquals(endpoint.x + 300.0, accepted.x, 1e-6)
            assertEquals(endpoint.y + 500.0, accepted.y, 1e-6)
            assertEquals(original, e.document.stairs["s"])
            assertEquals(accepted, e.state.magnifierTarget)
            e.cancelPointer()
            assertEquals(original, e.renderDocument.stairs["s"])
            assertFalse(e.canUndo)
            e.pointerDown(down, context(down)); e.pointerUp(down, context(down))
            assertFalse(e.canUndo)
            e.pointerDown(down, context(down)); e.pointerMove(moved, context(moved)); e.pointerUp(moved, context(moved))
            assertTrue(e.undo()); assertEquals(original, e.document.stairs["s"])
            assertFalse(e.canUndo)
            assertTrue(e.redo()); assertEquals(preview, e.document.stairs["s"])
        }
    }
    @Test fun endpointGridAndInvalidDragKeepLastValidPreviewAndNavigationCancels() {
        val original = Stair("s")
        val e = SketchEditor(SketchDocument(stairs = mapOf("s" to original)))
        e.select(Selection.Stair("s"))
        val end = original.end
        val moved = Vec2(3451.0, 249.0)
        e.pointerDown(end, context(end))
        e.pointerMove(moved, context(moved).copy(gridStep = 100.0))
        val preview = e.renderDocument.stairs.getValue("s")
        assertEquals(3500.0, preview.end.x, 1e-6)
        assertEquals(200.0, preview.end.y, 1e-6)
        e.pointerMove(original.origin, context(original.origin))
        assertEquals(preview, e.renderDocument.stairs["s"])
        e.interruptPointerForViewportChange()
        assertEquals(original, e.renderDocument.stairs["s"])
        assertFalse(e.canUndo)
    }
    @Test fun returnBreakCentreStaysOnActualCutPlaneIncludingLanding() {
        for (cutHeight in listOf(900.0, 1200.0, 1500.0)) {
            for (rise in listOf(cutHeight * 2.0, cutHeight * 2.5, cutHeight * 1.5)) {
                for (mirrored in listOf(false, true)) {
                    val stair = Stair("s", origin = Vec2(123.0, 456.0), rotation = 37.0,
                        shape = StairShape.RETURN, rise = rise, mirrored = mirrored)
                    val progress = cutHeight / rise * 2.0
                    val run = if (progress <= 1.0) 0 else 1
                    val travel = stair.length * (progress - run)
                    val expected = stair.world(if (run == 0) travel else stair.length - travel,
                        run * (stair.width + stair.gap))
                    val breaks = StairGeometry.displayLines(stair, cutHeight).takeLast(2)
                    val centre = (breaks[0].start + breaks[0].end + breaks[1].start + breaks[1].end) * .25
                    assertEquals(expected.x, centre.x, 1e-6)
                    assertEquals(expected.y, centre.y, 1e-6)
                    assertTrue(breaks.all { Geometry.distance(it.start, it.end) > stair.width })
                }
            }
        }
    }

    @Test fun returnBreakFollowsCutFlightAndPreservesOtherFlightAndLanding() {
        for (rise in listOf(3000.0, 1800.0, 2400.0)) {
            val stair = Stair("s", shape = StairShape.RETURN, rise = rise)
            val first = rise >= 2400.0
            val lines = StairGeometry.displayLines(stair)
            val breaks = lines.takeLast(2)
            val centerY = if (first) 0.0 else 1100.0
            val cut = when (rise) { 3000.0 -> 2400.0; 1800.0 -> 2000.0; else -> 3000.0 }
            for (line in breaks) {
                assertFalse(line.dashed)
                assertEquals(centerY - 500.0, line.start.y, 1e-6)
                assertEquals(centerY + 500.0, line.end.y, 1e-6)
                assertTrue(kotlin.math.abs(line.end.x - line.start.x) > 0.0)
            }
            for (line in lines.dropLast(2)) {
                val middle = (line.start + line.end) * .5
                if (kotlin.math.abs(middle.y - centerY) <= 500 && middle.x <= 3000) {
                    val side = (if (first) middle.x - cut else cut - middle.x) - (middle.y - centerY) * .4
                    assertEquals(side > 0.0, line.dashed)
                }
            }
            val otherRun = if (first) 1 else 0
            val other = lines.filter { it.flightIndex == otherRun }
            assertTrue(other.isNotEmpty())
            assertEquals(StairGeometry.lines(stair).filter { it.flightIndex == otherRun }, other)
            val landing = lines.filter { it.start.x > 3000 || it.end.x > 3000 }
            assertTrue(landing.isNotEmpty())
            assertTrue(landing.all { it.dashed == (rise > 2400) })
            for (mirrored in listOf(false, true)) {
                val rotated = stair.copy(rotation = 43.0, mirrored = mirrored)
                lines.zip(StairGeometry.displayLines(rotated)).forEach { (a,b) ->
                    val expected = rotated.world(a.start.x, a.start.y)
                    assertEquals(expected.x, b.start.x, 1e-6)
                    assertEquals(expected.y, b.start.y, 1e-6)
                    assertEquals(a.dashed, b.dashed)
                }
            }
        }
        for (rise in listOf(3000.0, 1800.0)) {
            val touching = Stair("s", shape = StairShape.RETURN, rise = rise, gap = 0.0)
            val otherRun = if (rise > 2400) 1 else 0
            assertEquals(StairGeometry.lines(touching).filter { it.flightIndex == otherRun },
                StairGeometry.displayLines(touching).filter { it.flightIndex == otherRun })
        }
        val down = Stair("s", shape = StairShape.RETURN, direction = StairDirection.DOWN)
        assertEquals(StairGeometry.lines(down), StairGeometry.displayLines(down))
    }

    @Test fun diagonalBreakIsTheOnlySolidDashedBoundary() {
        for (rotation in listOf(0.0, 37.0, 180.0)) for (mirrored in listOf(false, true)) {
            val stair = Stair("s", rotation = rotation, mirrored = mirrored)
            val along = Geometry.normalize(stair.end - stair.origin)
            val across = stair.world(0.0, 1.0) - stair.origin
            val lines = StairGeometry.displayLines(stair).dropLast(2)
            for (line in lines) {
                for (fraction in listOf(.01, .5, .99)) {
                    val local = line.start + (line.end - line.start) * fraction - stair.origin
                    val side = local.dot(along) - 1200.0 - local.dot(across) * .4
                    assertTrue(kotlin.math.abs(side) >= 49.999)
                    assertEquals(side > 0.0, line.dashed, "All linework on each side must share one line type")
                }
            }
        }
        val lines = StairGeometry.displayLines(Stair("s")).dropLast(2)
        for (side in listOf(-500.0, 500.0)) {
            assertEquals(2, lines.count { it.start.y == side && it.end.y == side })
        }
        val crossingTread = lines.filter { kotlin.math.abs(it.start.x - 1200.0) < 1e-6 && kotlin.math.abs(it.end.x - 1200.0) < 1e-6 }
        assertTrue(crossingTread.any { it.dashed })
        assertTrue(crossingTread.any { !it.dashed })
    }

    @Test fun straightPlanBreakIsDiagonalClearsTreadsAndRotatesWithStair() {
        val stair = Stair("s")
        val lines = StairGeometry.displayLines(stair)
        val breaks = lines.takeLast(2)
        for (line in breaks) {
            assertFalse(line.dashed)
            assertEquals(400.0, line.end.x - line.start.x, 1e-6)
            assertEquals(1000.0, line.end.y - line.start.y, 1e-6)
        }
        assertTrue(lines.dropLast(2).none { line ->
            val middle = (line.start + line.end) * .5
            kotlin.math.abs(middle.x - 1200.0 - middle.y * .4) < 49.999
        })
        val rotated = stair.copy(rotation = 90.0, mirrored = true)
        val transformed = StairGeometry.displayLines(rotated).takeLast(2)
        breaks.zip(transformed).forEach { (a, b) ->
            val expected = rotated.world(a.start.x, a.start.y)
            assertEquals(expected.x, b.start.x, 1e-6)
            assertEquals(expected.y, b.start.y, 1e-6)
        }
        for (unchanged in listOf(stair.copy(direction = StairDirection.DOWN), stair.copy(rise = 1200.0))) {
            assertEquals(StairGeometry.lines(unchanged), StairGeometry.displayLines(unchanged))
        }
        for (rise in listOf(1200.001, 100000.0)) {
            StairGeometry.displayLines(stair.copy(rise = rise)).takeLast(2).forEach {
                assertTrue(it.start.x >= 0 && it.end.x <= stair.length)
            }
        }
    }

    @Test fun twoReleasedPointsCreateOneUndoableStairAndCancelLeavesNoHistory() {
        val e = SketchEditor()
        e.setTool(ToolType.STAIR)
        tap(e,Vec2(0.0,0.0))
        e.pointerMove(Vec2(0.0,2500.0),context(Vec2(0.0,2500.0)))
        assertTrue(e.document.stairs.isEmpty()); assertFalse(e.canUndo)
        tap(e,Vec2(0.0,2500.0))
        val stair = e.document.stairs.values.single()
        assertEquals(2500.0,stair.length,1e-6); assertEquals(90.0,stair.rotation,1e-6)
        assertEquals(Selection.Stair(stair.id),e.state.selection)
        assertTrue(e.undo()); assertTrue(e.document.stairs.isEmpty()); assertNull(e.state.selection)
        assertTrue(e.redo()); assertEquals(stair,e.document.stairs[stair.id])
        tap(e,Vec2(5000.0,0.0)); e.cancelPointer()
        assertNull(e.state.stairAnchor); assertEquals(1,e.document.stairs.size)
        tap(e,Vec2(5000.0,0.0)); assertTrue(e.undoPlacement()); assertNull(e.state.stairAnchor)
    }
    @Test fun returnDragSnapsBothPointsAndEndpointEditingPreservesPlatform() {
        val e = SketchEditor()
        e.setTool(ToolType.STAIR)
        val preset = Stair("preset", shape = StairShape.RETURN, mirrored = true, landing = 800.0, gap = 200.0)
        e.placement = e.placement.copy(stair = preset)
        val down = Vec2(147.0, 243.0)
        val end = Vec2(148.0, 3249.0)
        fun grid(p: Vec2) = context(p).copy(gridStep = 100.0)
        e.pointerDown(down, grid(down))
        e.pointerMove(end, grid(end))
        val draft = assertIs<SketchPreview.Stair>(e.state.preview).stair
        assertEquals(Vec2(100.0, 200.0), draft.origin)
        assertEquals(3000.0, draft.length, 1e-6)
        assertEquals(90.0, draft.rotation, 1e-6)
        e.placement = e.placement.copy(stair = preset.copy(mirrored = false))
        assertFalse(assertIs<SketchPreview.Stair>(e.state.preview).stair.mirrored)
        assertTrue(e.document.stairs.isEmpty())
        e.interruptPointerForViewportChange()
        assertNull(e.state.preview)
        assertFalse(e.canUndo)

        e.pointerDown(down, grid(down))
        e.pointerMove(end, grid(end))
        assertTrue(e.pointerUp(end, grid(end)).documentChanged)
        val placed = e.document.stairs.values.single()
        assertEquals(draft.copy(id = placed.id, mirrored = false), placed)
        e.setTool(ToolType.SELECT)
        val newEnd = placed.end + Vec2(500.0, 500.0)
        e.pointerDown(placed.end, context(placed.end))
        e.pointerMove(newEnd, context(newEnd))
        e.pointerUp(newEnd, context(newEnd))
        val edited = e.document.stairs.getValue(placed.id)
        assertEquals(newEnd.x, edited.end.x, 1e-6)
        assertEquals(newEnd.y, edited.end.y, 1e-6)
        assertEquals(placed, edited.copy(length = placed.length, rotation = placed.rotation))
        assertTrue(e.undo())
        assertEquals(placed, e.document.stairs.getValue(placed.id))
        assertTrue(e.undo())
        assertTrue(e.document.stairs.isEmpty())
    }

    @Test fun doubleBreakRemainsOpenAt1200OnEitherSideOfTheLanding() {
        for (rise in listOf(2399.0, 2400.0, 2401.0)) {
            val stair = Stair("s", shape = StairShape.RETURN, rise = rise)
            val firstFlight = rise >= 2400.0
            val lines = StairGeometry.displayLines(stair)
            val breaks = lines.takeLast(2)
            val cutX = if (firstFlight) 3000.0 * 2400.0 / rise else 3000.0 * (2 - 2400.0 / rise)
            val centreY = if (firstFlight) 0.0 else 1100.0
            val midpoints = breaks.map { (it.start + it.end) * .5 }
            assertEquals(cutX, (midpoints[0].x + midpoints[1].x) / 2, 1e-6)
            assertEquals(100.0, kotlin.math.abs(midpoints[0].x - midpoints[1].x), 1e-6)
            assertTrue(breaks.all { kotlin.math.abs(it.end.x - it.start.x) > 399.999 })
            assertTrue(breaks.any { maxOf(it.start.x, it.end.x) > stair.length })
            val shaft = StairGeometry.arrowShaft(stair).filter { it.start.y == centreY && it.end.y == centreY }
            assertEquals(2, shaft.size)
            assertTrue(shaft.all { maxOf(it.start.x, it.end.x) <= cutX - 49.999 ||
                minOf(it.start.x, it.end.x) >= cutX + 49.999 })
        }
    }

    @Test fun cutHeightSplitsEdgesAtExactly1200AndDownstairsRemainSolid() {
        val stair = Stair("s",length = 3000.0,rise = 3000.0,steps = 10)
        val edges = StairGeometry.lines(stair)
        val solidEdge = edges.single { it.start == Vec2(0.0,-500.0) && it.end.y == -500.0 }
        assertEquals(Vec2(1200.0,-500.0),solidEdge.end); assertFalse(solidEdge.dashed)
        assertTrue(edges.single { it.start == solidEdge.end && it.end == Vec2(3000.0,-500.0) }.dashed)
        assertFalse(edges.single { it.start == Vec2(1200.0,-500.0) && it.end == Vec2(1200.0,500.0) }.dashed)
        assertTrue(edges.single { it.start == Vec2(1500.0,-500.0) && it.end == Vec2(1500.0,500.0) }.dashed)
        assertTrue(StairGeometry.lines(stair.copy(direction = StairDirection.DOWN)).none { it.dashed })
        assertTrue(StairGeometry.lines(stair.copy(rise = 1200.0)).none { it.dashed })
    }
    @Test fun returnLandingAndSecondFlightFollowHeightAndMirrorPreservesLength() {
        val stair = Stair("s",shape = StairShape.RETURN)
        val lines = StairGeometry.lines(stair)
        assertTrue(lines.filter { it.start.x == 4000.0 || it.end.x == 4000.0 }.all { it.dashed })
        assertTrue(lines.filter { it.start.y == 1600.0 && it.end.y == 600.0 }.all { it.dashed })
        val arrow = StairGeometry.arrow(stair)
        assertEquals(4,arrow.size); assertEquals(1100.0,arrow.last().y,1e-6)
        val mirrored = StairGeometry.lines(stair.copy(mirrored = true))
        lines.zip(mirrored).forEach { (a,b) ->
            assertEquals(a.start.x,b.start.x,1e-6); assertEquals(a.start.y,-b.start.y,1e-6)
            assertEquals(a.dashed,b.dashed)
        }
        assertFalse(stair.contains(Vec2(1500.0,550.0)))
        assertTrue(stair.contains(Vec2(3500.0,550.0)))
    }
    @Test fun selectionMoveCancelUpdateDeleteAndHistoryRetainStair() {
        val stair = Stair("s")
        val e = SketchEditor(SketchDocument(stairs = mapOf("s" to stair)))
        val a = Vec2(500.0,0.0); val b = Vec2(800.0,200.0)
        tap(e,a); assertEquals(Selection.Stair("s"),e.state.selection)
        e.pointerDown(a,context(a)); e.pointerMove(b,context(b))
        assertEquals(stair,e.document.stairs["s"])
        assertEquals(Vec2(300.0,200.0),e.renderDocument.stairs.getValue("s").origin)
        e.cancelPointer(); assertEquals(stair,e.renderDocument.stairs["s"])
        e.pointerDown(a,context(a)); e.pointerMove(b,context(b)); e.pointerUp(b,context(b))
        assertTrue(e.undo()); assertEquals(stair,e.document.stairs["s"])
        assertTrue(e.execute(UpdateStairCommand(stair.copy(direction = StairDirection.DOWN))))
        assertTrue(e.execute(DeleteStairCommand("s"))); assertNull(e.state.selection)
        assertTrue(e.undo()); assertEquals(StairDirection.DOWN,e.document.stairs.getValue("s").direction)
        assertTrue(e.undo()); assertEquals(stair,e.document.stairs["s"])
    }
    @Test fun allVariantsRoundTripAndOldProjectsRemainReadable() {
        for (shape in StairShape.entries) for (direction in StairDirection.entries) {
            val stair = Stair("s",Vec2(.123456789,200.0),33.0,shape,direction,mirrored = true)
            val project = Project(ProjectManifest("p","fixture",0),SketchDocument(stairs = mapOf("s" to stair)))
            assertEquals(project,ProjectSerializer.decode(ProjectSerializer.encode(project)))
        }
        val old = Project(ProjectManifest("p","fixture",0))
        val encoded = ProjectSerializer.encode(old)
        assertFalse(encoded.getValue("sketch.json").contains("stairs"))
        assertEquals(old,ProjectSerializer.decode(encoded))
        assertFailsWith<IllegalArgumentException> { Stair("s",rise = Double.NaN) }
        assertFailsWith<IllegalArgumentException> { Stair("s",steps = 0) }
        assertFailsWith<IllegalArgumentException> { Stair("s",gap = -1.0) }
    }
    @Test fun stairOnlyBoundsAndCadIncludeGeometryAndDashSegments() {
        val stair = Stair("s",origin = Vec2(10000.0,10000.0),shape = StairShape.RETURN)
        val doc = SketchDocument(stairs = mapOf("s" to stair))
        val bounds = sketchContentBounds(doc)
        stair.corners.forEach { assertTrue(it.x >= bounds.min.x && it.x <= bounds.max.x && it.y >= bounds.min.y && it.y <= bounds.max.y) }
        val dxf = sketchDxf(doc)
        assertTrue(dxf.contains("STAIRS_ABOVE")); assertTrue(dxf.contains("UP"))
        assertFalse(sketchDxf(doc.copy(stairs = mapOf("s" to stair.copy(direction = StairDirection.DOWN)))).contains("STAIRS_ABOVE"))
    }
}
