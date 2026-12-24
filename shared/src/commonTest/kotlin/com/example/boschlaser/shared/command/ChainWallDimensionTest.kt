package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.editor.SketchEditor
import com.example.boschlaser.shared.export.sketchDxf
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.OpeningGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.editor.Selection
import com.example.boschlaser.shared.model.*
import com.example.boschlaser.shared.storage.ProjectSerializer
import kotlin.test.*

class ChainWallDimensionTest {
    private val line = Vec2(0.0, 0.0) to Vec2(4000.0, 0.0)
    private fun wall(id: String, start: Vec2, end: Vec2, thickness: Double = 200.0,
        alignment: WallAlignment = WallAlignment.CENTER) = Wall(id, start, end, thickness, alignment = alignment)

    private fun chainedDocument(alignments: List<WallAlignment> = emptyList()): SketchDocument {
        val original = wall("A", line.first, line.second)
        val firstSplit = SketchDocument(walls = mapOf(original.id to original))
        val afterFirst = assertNotNull(SplitWallCommand(original.id, Vec2(2000.0, 0.0), "B").apply(firstSplit))
        val afterSecond = assertNotNull(SplitWallCommand(original.id, Vec2(1000.0, 0.0), "C").apply(afterFirst))
        val walls = afterSecond.walls.mapValues { (id, value) ->
            val index = when (id) { "A" -> 0; "C" -> 1; else -> 2 }
            val alignment = alignments.getOrElse(index) { WallAlignment.CENTER }
            if (alignment == value.alignment) value else applyAlignment(value, alignment)
        }
        return afterSecond.copy(walls = walls)
    }

    /** Preserve the positioning line endpoints while changing only the alignment. */
    private fun applyAlignment(wall: Wall, alignment: WallAlignment) = wall.copy(alignment = alignment)

    private fun dimension(document: SketchDocument, first: WallFaceReference = WallFaceReference("A", WallFaceSide.START),
        second: WallFaceReference = WallFaceReference("B", WallFaceSide.END)) =
        WallDimension("dim", first, second, Vec2(2000.0, 600.0))

    private fun value(document: SketchDocument, dimension: WallDimension) =
        WallDimensionGeometry.layout(document, dimension)!!.valueMm

    @Test fun threeSegmentChainDrivesFullLengthInBothDirectionsAndUndoRedo() {
        val base = chainedDocument()
        val dimension = dimension(base)
        val initial = base.copy(dimensions = mapOf(dimension.id to dimension))
        val editor = SketchEditor(initial)
        assertTrue(editor.execute(DriveWallDimensionCommand(dimension.id, 4500.0)))
        val grown = editor.document
        assertEquals(1000.0, length(grown, "A"), 1e-6)
        assertEquals(1000.0, length(grown, "C"), 1e-6)
        assertEquals(2500.0, length(grown, "B"), 1e-6)
        assertEquals(base.walls.getValue("A"), grown.walls.getValue("A"))
        assertEquals(base.walls.getValue("C"), grown.walls.getValue("C"))
        assertEquals(4500.0, value(grown, dimension), 1e-6)
        assertEquals(Vec2(4500.0, 0.0), grown.walls.getValue("B").end)
        assertTrue(sketchDxf(grown).contains("4500.0"))

        assertTrue(editor.execute(DriveWallDimensionCommand(dimension.id, 3500.0)))
        val shrunk = editor.document
        assertEquals(1500.0, length(shrunk, "B"), 1e-6)
        assertEquals(3500.0, value(shrunk, dimension), 1e-6)
        assertTrue(editor.undo())
        assertEquals(grown, editor.document)
        assertTrue(editor.undo())
        assertEquals(initial, editor.document)
        assertTrue(editor.redo())
        assertEquals(grown, editor.document)
        assertTrue(editor.redo())
        assertEquals(shrunk, editor.document)

        val project = Project(ProjectManifest("p", "Chain", 1), shrunk)
        assertEquals(project, ProjectSerializer.decode(ProjectSerializer.encode(project)))
    }

    private fun fourSegments(reverseStored: Boolean = false): SketchDocument {
        val original = wall("A", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
        var doc = SketchDocument(walls = mapOf(original.id to original))
        doc = assertNotNull(SplitWallCommand("A", Vec2(1000.0, 0.0), "B").apply(doc))
        doc = assertNotNull(SplitWallCommand("A", Vec2(500.0, 0.0), "D").apply(doc))
        doc = assertNotNull(SplitWallCommand("B", Vec2(3000.0, 0.0), "C").apply(doc))
        // Segments: A(0..500), D(500..1000), B(1000..3000), C(3000..4000).
        if (!reverseStored) return doc
        return doc.copy(walls = doc.walls.mapValues { (id, value) ->
            if (id == "D" || id == "B") value.copy(start = value.end, end = value.start) else value
        })
    }

    @Test fun fourSegmentChainSupportsReverseStoredDirectionsAndReversedDimensionReference() {
        for (reverseStored in listOf(false, true)) {
            val doc = fourSegments(reverseStored)
            val forward = WallDimension("dim", WallFaceReference("A", WallFaceSide.START),
                WallFaceReference("C", WallFaceSide.END), Vec2(2000.0, 600.0))
            val withForward = doc.copy(dimensions = mapOf(forward.id to forward))
            assertEquals(4000.0, value(withForward, forward), 1e-6)
            val driven = assertNotNull(DriveWallDimensionCommand(forward.id, 4300.0).apply(withForward))
            assertEquals(1300.0, length(driven, "C"), 1e-6)
            assertEquals(4300.0, value(driven, forward), 1e-6)
            assertEquals(doc.walls.getValue("A"), driven.walls.getValue("A"))
            assertEquals(doc.walls.getValue("D"), driven.walls.getValue("D"))
            assertEquals(Vec2(4300.0, 0.0), driven.walls.getValue("C").end)

            val reversed = WallDimension("rev", WallFaceReference("C", WallFaceSide.END),
                WallFaceReference("A", WallFaceSide.START), Vec2(2000.0, 900.0))
            val withReversed = doc.copy(dimensions = mapOf(reversed.id to reversed))
            val drivenReversed = assertNotNull(DriveWallDimensionCommand(reversed.id, 3700.0).apply(withReversed))
            // C END at 4000 is fixed; fixed chain is 3500 mm so A shrinks to 200 mm from 500 to 300.
            assertEquals(Vec2(300.0, 0.0), drivenReversed.walls.getValue("A").start)
            assertEquals(200.0, length(drivenReversed, "A"), 1e-6)
            assertEquals(3700.0, value(drivenReversed, reversed), 1e-6)
            assertEquals(doc.walls.getValue("C"), drivenReversed.walls.getValue("C"))
            assertEquals(doc.walls.getValue("B"), drivenReversed.walls.getValue("B"))
        }
    }

    @Test fun reversedStoredMiddleSegmentThreeWallChainDrivesFromEitherEnd() {
        val base = chainedDocument()
        val reversedMiddle = base.walls.getValue("C")
        val doc = base.copy(walls = base.walls + ("C" to reversedMiddle.copy(start = reversedMiddle.end, end = reversedMiddle.start)))
        val reverseDim = WallDimension("dim", WallFaceReference("B", WallFaceSide.END),
            WallFaceReference("A", WallFaceSide.START), Vec2(2000.0, 600.0))
        val initial = doc.copy(dimensions = mapOf(reverseDim.id to reverseDim))
        assertEquals(4000.0, value(initial, reverseDim), 1e-6)
        // B END at 4000 fixed; A START at 0 moves to -500.
        val grown = assertNotNull(DriveWallDimensionCommand(reverseDim.id, 4500.0).apply(initial))
        assertEquals(1500.0, length(grown, "A"), 1e-6)
        assertEquals(Vec2(-500.0, 0.0), grown.walls.getValue("A").start)
        assertEquals(doc.walls.getValue("C"), grown.walls.getValue("C"))
        assertEquals(doc.walls.getValue("B"), grown.walls.getValue("B"))
        assertEquals(4500.0, value(grown, reverseDim), 1e-6)

        val forwardDim = WallDimension("dim", WallFaceReference("A", WallFaceSide.START),
            WallFaceReference("B", WallFaceSide.END), Vec2(2000.0, 300.0))
        val forwardInitial = doc.copy(dimensions = mapOf(forwardDim.id to forwardDim))
        // A START at 0 fixed; B END at 4000 moves to 3500 -> B shrinks to 1500.
        val shrunk = assertNotNull(DriveWallDimensionCommand(forwardDim.id, 3500.0).apply(forwardInitial))
        assertEquals(1500.0, length(shrunk, "B"), 1e-6)
        assertEquals(3500.0, value(shrunk, forwardDim), 1e-6)
    }

    private fun length(document: SketchDocument, id: String) =
        Geometry.length(WallGeometry.referenceLine(document.walls.getValue(id)))

    @Test fun nonCollinearBrokenAndBranchingChainsRejectAtomically() {
        val dim = dimension(SketchDocument())
        val base = chainedDocument().copy(dimensions = mapOf(dim.id to dim))
        // Non-collinear middle wall breaks the straight chain.
        val bent = base.copy(walls = base.walls + ("C" to base.walls.getValue("C").copy(
            start = Vec2(1000.0, 0.0), end = Vec2(1000.0, 500.0))))
        assertNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(bent))
        // Gap between segments.
        val gap = base.copy(walls = base.walls + ("C" to base.walls.getValue("C").copy(
            start = Vec2(1100.0, 0.0), end = Vec2(2000.0, 0.0))))
        assertNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(gap))
        // Collinear branch at the middle junction creates two candidate paths.
        val branch = base.copy(walls = base.walls + ("branch" to wall("branch", Vec2(1000.0, 0.0), Vec2(1000.0, 900.0))))
        // Perpendicular T stems are legal; add a collinear duplicate continuation to force ambiguity.
        assertNotNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(branch))
        val collinearBranch = base.copy(walls = base.walls + ("fork" to wall("fork", Vec2(1000.0, 0.0), Vec2(1500.0, 0.0))))
        assertNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(collinearBranch))
        // A cycle back to an already visited wall is rejected.
        val loopWall = wall("loop", Vec2(4000.0, 0.0), Vec2(0.0, 0.0))
        val loop = base.copy(walls = base.walls + ("loop" to loopWall))
        assertNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(loop))

        val editor = SketchEditor(bent)
        assertFalse(editor.execute(DriveWallDimensionCommand(dim.id, 4500.0)))
        assertEquals(bent, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test fun minimumLengthAndOpeningConflictRejectWhileLegalOpeningsStayFixed() {
        val base = chainedDocument()
        val door = Opening("door", "C", 500.0, 700.0, OpeningType.DOOR)
        val window = Opening("window", "B", 500.0, 500.0, OpeningType.WINDOW)
        val dim = dimension(base)
        val opened = base.copy(openings = mapOf(door.id to door, window.id to window),
            dimensions = mapOf(dim.id to dim))
        val doorCenter = OpeningGeometry.center(door, base.walls.getValue("C"))
        // Fixed chain is 2000 mm; target below fixed + 100 minimum moving length fails atomically.
        assertNull(DriveWallDimensionCommand(dim.id, 2050.0).apply(opened))
        val grown = assertNotNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(opened))
        assertEquals(door, grown.openings.getValue(door.id))
        assertEquals(doorCenter, OpeningGeometry.center(door, grown.walls.getValue("C")))
        assertEquals(2500.0, length(grown, "B"), 1e-6)
        assertEquals(doorCenter, OpeningGeometry.center(door, grown.walls.getValue("C")))
        assertNotNull(grown.openings.getValue(window.id))
        // Moving wall shortening until its opening no longer fits rejects.
        val conflict = opened.copy(openings = mapOf("window" to window.copy(offset = 400.0)))
        assertNull(DriveWallDimensionCommand(dim.id, 2480.0).apply(conflict))
    }

    @Test fun differingWallAlignmentsAndLocatorLinesKeepChainDriveConsistent() {
        val base = chainedDocument(listOf(WallAlignment.LEFT, WallAlignment.CENTER, WallAlignment.RIGHT))
        val dim = dimension(base)
        val initial = base.copy(dimensions = mapOf(dim.id to dim))
        assertEquals(4000.0, value(initial, dim), 1e-6)
        val result = assertNotNull(DriveWallDimensionCommand(dim.id, 4400.0).apply(initial))
        assertEquals(2400.0, length(result, "B"), 1e-6)
        assertEquals(4400.0, value(result, dim), 1e-6)
        assertEquals(base.walls.getValue("A"), result.walls.getValue("A"))
        assertEquals(base.walls.getValue("C"), result.walls.getValue("C"))
    }

    @Test fun unrelatedDisconnectedWallIsNeverTreatedAsSameChain() {
        val first = wall("A", Vec2(0.0, 0.0), Vec2(2000.0, 0.0))
        val second = wall("B", Vec2(2600.0, 0.0), Vec2(4000.0, 0.0))
        val dim = WallDimension("dim", WallFaceReference("A", WallFaceSide.START),
            WallFaceReference("B", WallFaceSide.END), Vec2(1500.0, 600.0))
        val scene = SketchDocument(walls = mapOf(first.id to first, second.id to second),
            dimensions = mapOf(dim.id to dim))
        assertNull(DriveWallDimensionCommand(dim.id, 4500.0).apply(scene))
    }
}
