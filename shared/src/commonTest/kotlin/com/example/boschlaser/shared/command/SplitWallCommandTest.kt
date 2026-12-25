package com.example.boschlaser.shared.command

import com.example.boschlaser.shared.export.sketchDxf
import com.example.boschlaser.shared.geometry.Geometry
import com.example.boschlaser.shared.geometry.OpeningGeometry
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.geometry.WallDimensionGeometry
import com.example.boschlaser.shared.geometry.WallGeometry
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.OpeningFrameReference
import com.example.boschlaser.shared.model.OpeningFrameSide
import com.example.boschlaser.shared.model.OpeningType
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.model.WallAlignment
import com.example.boschlaser.shared.model.WallDimension
import com.example.boschlaser.shared.model.WallFaceReference
import com.example.boschlaser.shared.model.WallFaceSide
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.topology.WallEndpoint
import com.example.boschlaser.shared.topology.SketchTopology
import com.example.boschlaser.shared.topology.WallEndpointRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SplitWallCommandTest {
    private val wall = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0))
    @Test
    fun splitKeepsOpeningWorldPositionAndUndoRestoresHost() {
        val door = Opening("door", wall.id, 3000.0, 900.0, OpeningType.DOOR)
        val initial = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door))
        val manager = CommandManager(initial)
        assertTrue(manager.execute(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second")))
        val updated = manager.document.openings.getValue(door.id)
        assertEquals("second", updated.hostWallId)
        assertEquals(1000.0, updated.offset)
        assertEquals(Vec2(3000.0, 0.0), OpeningGeometry.center(updated, manager.document.walls.getValue("second")))
        manager.undo()
        assertEquals(initial, manager.document)
    }
    @Test
    fun splitThroughDoorOrOffWallOrAtEndpointFailsAtomically() {
        val door = Opening("door", wall.id, 2000.0, 900.0, OpeningType.DOOR)
        val scene = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door))
        assertNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(scene))
        assertNull(SplitWallCommand(wall.id, Vec2(1000.0, 100.0), "second").apply(scene))
        assertNull(SplitWallCommand(wall.id, wall.start, "second").apply(scene))
        assertNull(SplitWallCommand(wall.id, Vec2(1000.0, 0.0), wall.id).apply(scene))
        assertEquals(1, scene.walls.size)
    }
    @Test
    fun explicitEndpointMergeConnectsBothWallsAndIsUndoable() {
        val second = wall.copy(id = "second", start = Vec2(4200.0, 100.0), end = Vec2(4200.0, 2100.0))
        val initial = SketchDocument(walls = linkedMapOf(wall.id to wall, second.id to second))
        val manager = CommandManager(initial)
        val point = Vec2(4000.0, 0.0)
        assertTrue(manager.execute(JoinWallsCommand(WallEndpointRef(wall.id, WallEndpoint.END),
            WallEndpointRef(second.id, WallEndpoint.START), point)))
        assertEquals(point, manager.document.walls.getValue(second.id).start)
        manager.undo()
        assertEquals(initial, manager.document)
    }
    @Test fun explicitSplitsCreateFourWayJunctionWhileMathematicalCrossingStaysDisconnected() {
        val horizontal = wall.copy(start = Vec2(-2000.0, 0.0), end = Vec2(2000.0, 0.0))
        val vertical = wall.copy(id = "vertical", start = Vec2(0.0, -2000.0), end = Vec2(0.0, 2000.0))
        val original = SketchDocument(walls = linkedMapOf(horizontal.id to horizontal, vertical.id to vertical))
        val origin = Vec2(0.0, 0.0)
        assertNull(SketchTopology(original).junctionAt(origin))
        val manager = CommandManager(original)
        assertTrue(manager.execute(SplitWallCommand(horizontal.id, origin, "horizontal-right")))
        val tee = assertNotNull(SketchTopology(manager.document).junctionAt(origin))
        assertEquals(2, tee.endpoints.size)
        assertEquals(setOf(vertical.id), tee.hostWallIds)
        val afterFirst = manager.document
        assertTrue(manager.execute(SplitWallCommand(vertical.id, origin, "vertical-bottom")))
        val cross = assertNotNull(SketchTopology(manager.document).junctionAt(origin))
        assertEquals(setOf(WallEndpointRef(horizontal.id, WallEndpoint.END),
            WallEndpointRef("horizontal-right", WallEndpoint.START),
            WallEndpointRef(vertical.id, WallEndpoint.END),
            WallEndpointRef("vertical-bottom", WallEndpoint.START)), cross.endpoints)
        assertTrue(cross.hostWallIds.isEmpty())
        val reversed = manager.document.copy(walls = manager.document.walls.entries.toList().asReversed()
            .associate { it.key to it.value })
        assertEquals(cross, SketchTopology(reversed).junctionAt(origin))
        assertTrue(manager.undo())
        assertEquals(afterFirst, manager.document)
        assertTrue(manager.undo())
        assertEquals(original, manager.document)
        assertNull(SketchTopology(manager.document).junctionAt(origin))
        assertTrue(manager.redo())
        assertTrue(manager.redo())
        assertEquals(cross, SketchTopology(manager.document).junctionAt(origin))
    }

    @Test fun endpointMergeWithOpeningConflictKeepsAllWallsAndHistoryUnchanged() {
        val second = wall.copy(id = "second", start = Vec2(4200.0, 100.0), end = Vec2(4200.0, 2100.0))
        val door = Opening("door", wall.id, 3500.0, 900.0, OpeningType.DOOR)
        val original = SketchDocument(walls = linkedMapOf(wall.id to wall, second.id to second),
            openings = mapOf(door.id to door))
        val manager = CommandManager(original)
        assertFalse(manager.execute(JoinWallsCommand(WallEndpointRef(wall.id, WallEndpoint.END),
            WallEndpointRef(second.id, WallEndpoint.START), Vec2(3000.0, 0.0))))
        assertEquals(original, manager.document)
        assertFalse(manager.canUndo)
        assertFalse(manager.canRedo)
        assertFalse(manager.undo())
        assertEquals(original, manager.document)
    }


    @Test fun splitMigratesEndReferenceSoFullSpanDimensionKeepsValueAndRoundTrips() {
        val dimension = WallDimension("dim", WallFaceReference(wall.id, WallFaceSide.START),
            WallFaceReference(wall.id, WallFaceSide.END), Vec2(2000.0, 600.0))
        val door = Opening("door", wall.id, 3000.0, 900.0, OpeningType.DOOR)
        val initial = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(door.id to door),
            dimensions = mapOf(dimension.id to dimension))
        val doorCenter = OpeningGeometry.center(door, wall)
        val manager = CommandManager(initial)
        assertTrue(manager.execute(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second")))
        val split = manager.document
        val migrated = split.dimensions.getValue(dimension.id)
        assertEquals(WallFaceReference(wall.id, WallFaceSide.START), migrated.first)
        assertEquals(WallFaceReference("second", WallFaceSide.END), migrated.second)
        assertEquals(dimension.position, migrated.position)
        assertEquals(4000.0, WallDimensionGeometry.layout(split, migrated)!!.valueMm, 1e-6)
        val migratedDoor = split.openings.getValue(door.id)
        assertEquals("second", migratedDoor.hostWallId)
        assertEquals(doorCenter, OpeningGeometry.center(migratedDoor, split.walls.getValue("second")))
        assertTrue(sketchDxf(split).contains("4000.0"))
        val project = Project(ProjectManifest("p", "Split", 1), split)
        assertEquals(project, ProjectSerializer.decode(ProjectSerializer.encode(project)))
        assertTrue(manager.undo())
        assertEquals(initial, manager.document)
        assertTrue(manager.redo())
        assertEquals(split, manager.document)
    }

    @Test fun reverseStoredOrderAndBothDriveDirectionsResizeOnlyTheMovingOuterSegment() {
        val forward = WallDimension("dim", WallFaceReference(wall.id, WallFaceSide.START),
            WallFaceReference(wall.id, WallFaceSide.END), Vec2(2000.0, 600.0))
        val initial = SketchDocument(walls = mapOf(wall.id to wall), dimensions = mapOf(forward.id to forward))
        val split = assertNotNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(initial))
        val migratedForward = split.dimensions.getValue(forward.id)
        val manager = CommandManager(split)
        assertTrue(manager.execute(DriveWallDimensionCommand(forward.id, 4500.0)))
        assertEquals(split.walls.getValue(wall.id), manager.document.walls.getValue(wall.id))
        assertEquals(2500.0, Geometry.length(WallGeometry.referenceLine(manager.document.walls.getValue("second"))), 1e-6)
        assertEquals(4500.0, WallDimensionGeometry.layout(manager.document, migratedForward)!!.valueMm, 1e-6)
        assertTrue(manager.execute(DriveWallDimensionCommand(forward.id, 3500.0)))
        assertEquals(1500.0, Geometry.length(WallGeometry.referenceLine(manager.document.walls.getValue("second"))), 1e-6)
        assertTrue(manager.undo())
        assertTrue(manager.undo())
        assertEquals(split, manager.document)

        val reverse = WallDimension("dim", WallFaceReference(wall.id, WallFaceSide.END),
            WallFaceReference(wall.id, WallFaceSide.START), Vec2(2000.0, 600.0))
        val reversedInitial = initial.copy(dimensions = mapOf(reverse.id to reverse))
        val reversedSplit = assertNotNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(reversedInitial))
        val migrated = reversedSplit.dimensions.getValue(reverse.id)
        assertEquals(WallFaceReference("second", WallFaceSide.END), migrated.first)
        assertEquals(WallFaceReference(wall.id, WallFaceSide.START), migrated.second)
        assertEquals(4000.0, WallDimensionGeometry.layout(reversedSplit, migrated)!!.valueMm, 1e-6)
        val reversedManager = CommandManager(reversedSplit)
        assertTrue(reversedManager.execute(DriveWallDimensionCommand(reverse.id, 4500.0)))
        assertEquals(reversedSplit.walls.getValue("second"), reversedManager.document.walls.getValue("second"))
        val firstSegment = reversedManager.document.walls.getValue(wall.id)
        assertEquals(-500.0, firstSegment.start.x, 1e-6)
        assertEquals(2500.0, Geometry.length(WallGeometry.referenceLine(firstSegment)), 1e-6)
        assertEquals(4500.0, WallDimensionGeometry.layout(reversedManager.document, migrated)!!.valueMm, 1e-6)
    }

    @Test fun parallelFaceDimensionsFollowPositionAndAmbiguousAnchorRejectsSplitAtomically() {
        val other = Wall("other", Vec2(0.0, 3000.0), Vec2(4000.0, 3000.0), 200.0)
        for (side in listOf(WallFaceSide.LEFT, WallFaceSide.RIGHT, WallFaceSide.CENTER, WallFaceSide.CONTROL)) {
            for ((positionX, owner) in listOf(1000.0 to wall.id, 3000.0 to "second")) {
                val dimension = WallDimension("dim", WallFaceReference(wall.id, side),
                    WallFaceReference(other.id, WallFaceSide.LEFT), Vec2(positionX, 1500.0))
                val initial = SketchDocument(walls = mapOf(wall.id to wall, other.id to other),
                    dimensions = mapOf(dimension.id to dimension))
                val before = assertNotNull(WallDimensionGeometry.layout(initial, dimension))
                val result = assertNotNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(initial))
                val migrated = result.dimensions.getValue(dimension.id)
                assertEquals(WallFaceReference(owner, side), migrated.first, "$side at $positionX")
                assertEquals(dimension.second, migrated.second)
                val after = assertNotNull(WallDimensionGeometry.layout(result, migrated))
                assertEquals(before.valueMm, after.valueMm, 1e-6)
            }
        }
        val ambiguous = WallDimension("dim", WallFaceReference(wall.id, WallFaceSide.LEFT),
            WallFaceReference(other.id, WallFaceSide.LEFT), Vec2(2000.0, 1500.0))
        val initial = SketchDocument(walls = mapOf(wall.id to wall, other.id to other),
            dimensions = mapOf(ambiguous.id to ambiguous))
        assertNotNull(WallDimensionGeometry.layout(initial, ambiguous))
        assertNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(initial))
    }

    @Test fun angularDimensionKeepsFarRaySegmentAcrossVertexPositions() {
        val other = Wall("other", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
        val fromStart = WallDimension("angle", WallFaceReference(wall.id, WallFaceSide.CONTROL),
            WallFaceReference(other.id, WallFaceSide.CONTROL), Vec2(500.0, 500.0), angular = true)
        val startScene = SketchDocument(walls = mapOf(wall.id to wall, other.id to other),
            dimensions = mapOf(fromStart.id to fromStart))
        val startSplit = assertNotNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(startScene))
        val startMigrated = startSplit.dimensions.getValue(fromStart.id)
        assertEquals(WallFaceReference("second", WallFaceSide.CONTROL), startMigrated.first)
        assertEquals(90.0, WallDimensionGeometry.layout(startSplit, startMigrated)!!.valueMm, 1e-6)

        val atEnd = Wall("other", Vec2(4000.0, 0.0), Vec2(4000.0, 2000.0), 200.0)
        val endScene = startScene.copy(walls = mapOf(wall.id to wall, atEnd.id to atEnd))
        val endSplit = assertNotNull(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "second").apply(endScene))
        val endMigrated = endSplit.dimensions.getValue(fromStart.id)
        assertEquals(WallFaceReference(wall.id, WallFaceSide.CONTROL), endMigrated.first)
        assertEquals(90.0, WallDimensionGeometry.layout(endSplit, endMigrated)!!.valueMm, 1e-6)

        val straddling = Wall("wall", Vec2(-2000.0, 0.0), Vec2(4000.0, 0.0), 200.0)
        val straddlingOther = Wall("other", Vec2(0.0, 0.0), Vec2(0.0, 2000.0), 200.0)
        val vertexAtSplit = WallDimension("angle", WallFaceReference("wall", WallFaceSide.CONTROL),
            WallFaceReference("other", WallFaceSide.CONTROL), Vec2(500.0, 500.0), angular = true)
        val straddlingScene = SketchDocument(walls = mapOf("wall" to straddling, "other" to straddlingOther),
            dimensions = mapOf(vertexAtSplit.id to vertexAtSplit))
        val straddlingSplit = assertNotNull(SplitWallCommand("wall", Vec2(0.0, 0.0), "right").apply(straddlingScene))
        val straddlingMigrated = straddlingSplit.dimensions.getValue(vertexAtSplit.id)
        assertEquals(WallFaceReference("right", WallFaceSide.CONTROL), straddlingMigrated.first)
        assertEquals(90.0, WallDimensionGeometry.layout(straddlingSplit, straddlingMigrated)!!.valueMm, 1e-6)
    }

    @Test fun splitPreservesOpeningWorldPositionAndDimensionForEveryAlignment() {
        for (alignment in WallAlignment.entries) {
            val aligned = wall.copy(alignment = alignment, thickness = 300.0)
            val dimension = WallDimension("dim", WallFaceReference(aligned.id, WallFaceSide.START),
                WallFaceReference(aligned.id, WallFaceSide.END), Vec2(2000.0, 700.0))
            val door = Opening("door", aligned.id, 3000.0, 800.0, OpeningType.DOOR)
            val initial = SketchDocument(walls = mapOf(aligned.id to aligned), openings = mapOf(door.id to door),
                dimensions = mapOf(dimension.id to dimension))
            val before = OpeningGeometry.center(door, aligned)
            val split = assertNotNull(SplitWallCommand(aligned.id, Vec2(2000.0, 0.0), "second").apply(initial))
            val second = split.walls.getValue("second")
            assertEquals(alignment, second.alignment)
            assertEquals(300.0, second.thickness)
            val moved = split.openings.getValue(door.id)
            assertEquals(before, OpeningGeometry.center(moved, second))
            assertEquals(4000.0, WallDimensionGeometry.layout(split, split.dimensions.getValue("dim"))!!.valueMm, 1e-6)
            assertTrue(sketchDxf(split).contains("4000.0"))
        }
    }

    @Test fun hostedOpeningFrameDimensionFollowsOpeningToSecondWall() {
        val main = Wall("wall", Vec2(0.0, 0.0), Vec2(4000.0, 0.0), 240.0)
        val other = Wall("other", Vec2(0.0, 3000.0), Vec2(4000.0, 3000.0), 240.0)
        val door = Opening("door", main.id, 3000.0, 900.0, OpeningType.DOOR)
        val dimension = WallDimension("dim", OpeningFrameReference(door.id, OpeningFrameSide.LEFT),
            WallFaceReference(other.id, WallFaceSide.RIGHT), Vec2(3000.0, 1500.0))
        val initial = SketchDocument(walls = mapOf(main.id to main, other.id to other),
            openings = mapOf(door.id to door), dimensions = mapOf(dimension.id to dimension))
        val before = assertNotNull(WallDimensionGeometry.layout(initial, dimension))
        val frameBefore = assertNotNull(WallDimensionGeometry.face(initial, dimension.first))
        val split = assertNotNull(SplitWallCommand(main.id, Vec2(2000.0, 0.0), "second").apply(initial))
        assertEquals("second", split.openings.getValue(door.id).hostWallId)
        val migrated = split.dimensions.getValue(dimension.id)
        assertEquals(dimension.first, migrated.first)
        val after = assertNotNull(WallDimensionGeometry.layout(split, migrated))
        assertEquals(before.valueMm, after.valueMm, 1e-6)
        assertEquals(frameBefore, WallDimensionGeometry.face(split, migrated.first))
    }

    @Test fun splitThatWouldMakeHostWallEqualToOpeningWidthFailsAtomically() {
        // First segment equals the door width: serializer/Add/Update reject opening.width >= wall length.
        val firstDoor = Opening("door", wall.id, 450.0, 900.0, OpeningType.DOOR)
        val firstScene = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(firstDoor.id to firstDoor))
        val firstManager = CommandManager(firstScene)
        assertNull(SplitWallCommand(wall.id, Vec2(900.0, 0.0), "second").apply(firstScene))
        assertFalse(firstManager.execute(SplitWallCommand(wall.id, Vec2(900.0, 0.0), "second")))
        assertEquals(firstScene, firstManager.document)
        assertFalse(firstManager.canUndo)

        // Second segment equals the door width (door retained on the new wall).
        val secondDoor = Opening("door", wall.id, 3550.0, 900.0, OpeningType.DOOR)
        val secondScene = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(secondDoor.id to secondDoor))
        val secondManager = CommandManager(secondScene)
        assertNull(SplitWallCommand(wall.id, Vec2(3100.0, 0.0), "second").apply(secondScene))
        assertFalse(secondManager.execute(SplitWallCommand(wall.id, Vec2(3100.0, 0.0), "second")))
        assertEquals(secondScene, secondManager.document)
        assertFalse(secondManager.canUndo)
    }

    @Test fun splitRetainsOpeningsOnlyWhenBothSegmentsStrictlyExceedOpeningWidth() {
        for (type in listOf(OpeningType.DOOR, OpeningType.WINDOW)) {
            // Window/door width 900, split at 900.5 leaves a 900.5 first segment (> 900) that still hosts it.
            val opening = Opening("opening", wall.id, 450.0, 900.0, type)
            val scene = SketchDocument(walls = mapOf(wall.id to wall), openings = mapOf(opening.id to opening))
            val split = assertNotNull(SplitWallCommand(wall.id, Vec2(900.5, 0.0), "second").apply(scene))
            val retained = split.openings.getValue(opening.id)
            assertEquals(wall.id, retained.hostWallId)
            assertEquals(opening.offset, retained.offset)
            assertTrue(OpeningGeometry.fits(retained, split.walls.getValue(wall.id)))
            assertTrue(retained.width < Geometry.length(WallGeometry.referenceLine(split.walls.getValue(wall.id))))
            assertEquals(split, ProjectSerializer.decode(ProjectSerializer.encode(Project(ProjectManifest("p", "Split", 1), split))).sketch)
            val manager = CommandManager(scene)
            assertTrue(manager.execute(SplitWallCommand(wall.id, Vec2(900.5, 0.0), "second")))
            assertTrue(manager.undo())
            assertEquals(scene, manager.document)
            assertTrue(manager.redo())
            assertEquals(split, manager.document)
        }
    }

    @Test fun splitWithMultipleOpeningsRejectsWhenAnyRetainedOpeningWouldNotFitStrictly() {
        val valid = Opening("valid", wall.id, 450.0, 900.0, OpeningType.DOOR)
        val conflicting = Opening("conflicting", wall.id, 3550.0, 900.0, OpeningType.WINDOW)
        val scene = SketchDocument(walls = mapOf(wall.id to wall),
            openings = linkedMapOf(valid.id to valid, conflicting.id to conflicting))
        assertNull(SplitWallCommand(wall.id, Vec2(3100.0, 0.0), "second").apply(scene))
        val manager = CommandManager(scene)
        assertFalse(manager.execute(SplitWallCommand(wall.id, Vec2(3100.0, 0.0), "second")))
        assertEquals(scene, manager.document)
        assertFalse(manager.canUndo)
        assertNull(SplitWallCommand(wall.id, Vec2(3100.0, 0.0), "second").apply(scene))
    }

    @Test fun consecutiveSplitsKeepFullSpanReferenceAtCurrentOuterEnds() {
        val dimension = WallDimension("dim", WallFaceReference(wall.id, WallFaceSide.START),
            WallFaceReference(wall.id, WallFaceSide.END), Vec2(2000.0, 600.0))
        val initial = SketchDocument(walls = mapOf(wall.id to wall), dimensions = mapOf(dimension.id to dimension))
        val manager = CommandManager(initial)
        assertTrue(manager.execute(SplitWallCommand(wall.id, Vec2(2000.0, 0.0), "right")))
        assertTrue(manager.execute(SplitWallCommand(wall.id, Vec2(1000.0, 0.0), "middle")))
        var current = manager.document.dimensions.getValue(dimension.id)
        assertEquals(WallFaceReference(wall.id, WallFaceSide.START), current.first)
        assertEquals(WallFaceReference("right", WallFaceSide.END), current.second)
        assertEquals(4000.0, WallDimensionGeometry.layout(manager.document, current)!!.valueMm, 1e-6)
        assertTrue(manager.execute(SplitWallCommand("right", Vec2(3000.0, 0.0), "right2")))
        current = manager.document.dimensions.getValue(dimension.id)
        assertEquals(WallFaceReference(wall.id, WallFaceSide.START), current.first)
        assertEquals(WallFaceReference("right2", WallFaceSide.END), current.second)
        assertEquals(4000.0, WallDimensionGeometry.layout(manager.document, current)!!.valueMm, 1e-6)
        assertEquals(setOf(wall.id, "middle", "right", "right2"), manager.document.walls.keys)
        repeat(3) { assertTrue(manager.undo()) }
        assertEquals(initial, manager.document)
    }
}
