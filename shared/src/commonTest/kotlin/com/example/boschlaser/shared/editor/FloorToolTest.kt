package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.command.MoveWallCommand
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Board
import com.example.boschlaser.shared.model.BoardFill
import com.example.boschlaser.shared.model.BoardShape
import com.example.boschlaser.shared.model.Floor
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.tool.PointerContext
import com.example.boschlaser.shared.tool.ToolFailure
import com.example.boschlaser.shared.tool.ToolUpdate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FloorToolTest {
    private val click = Vec2(1000.0, 900.0)
    private val rightClick = Vec2(3000.0, 900.0)

    private fun context(point: Vec2) = PointerContext(point, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0)

    private fun tap(editor: SketchEditor, point: Vec2): ToolUpdate {
        editor.pointerDown(point, context(point))
        return editor.pointerUp(point, context(point))
    }

    @Test fun tapClosedRoomFillsInnerFaceWithoutRoomLabel() {
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)), idFactory = { "floor-1" })
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true, floorFill = BoardFill.WOOD)
        assertTrue(tap(editor, click).documentChanged)
        val floor = editor.document.floors.getValue("floor-1")
        assertEquals(click, floor.anchor)
        assertEquals(BoardFill.WOOD, floor.fill)
        assertTrue(editor.document.rooms.isEmpty())
        val region = assertNotNull(editor.roomPlan().at(floor.anchor))
        assertEquals(10.64, region.areaSquareMeters, .000001)
        assertEquals(13.2, region.perimeterMeters, .000001)
        assertTrue(editor.undo())
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.redo())
        assertEquals(floor, editor.document.floors["floor-1"])
    }

    @Test fun floorWarningTracksTheLastFailedTapUntilSuccess() {
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)))
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true)
        val outside = Vec2(-500.0, 900.0)
        tap(editor, outside)
        assertEquals(listOf(outside), editor.state.openFloorAnchors)
        tap(editor, click)
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        tap(editor, outside)
        tap(editor, click) // Same material, no document change.
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        tap(editor, outside)
        editor.placement = editor.placement.copy(boardFloor = false)
        editor.setTool(ToolType.SELECT)
        editor.cancelPointer()
        assertEquals(listOf(outside), editor.state.openFloorAnchors)
        editor.restore(SketchDocument())
        assertTrue(editor.state.openFloorAnchors.isEmpty())
    }

    @Test fun warningSurvivesOtherEditsUntilTheOpeningIsClosed() {
        val walls = rectangle().associateBy(Wall::id)
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = walls, floors = mapOf(floor.id to floor)))
        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        editor.setTool(ToolType.WALL)
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.execute { it.copy(walls = it.walls - "left") })
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.undo())
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.redo())
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.execute { it.copy(walls = walls) })
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.undo())
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.redo())
        assertTrue(editor.state.openFloorAnchors.isEmpty())
    }

    @Test fun fillingAnotherRoomKeepsTheWarningForTheOpenRoom() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000)
        val floor = Floor("floor", rightClick, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true)
        assertTrue(tap(editor, click).documentChanged)
        assertEquals(listOf(rightClick), editor.state.openFloorAnchors)
        assertTrue(editor.undo())
        assertEquals(listOf(rightClick), editor.state.openFloorAnchors)
        assertTrue(editor.undo())
        assertTrue(editor.state.openFloorAnchors.isEmpty())
    }

    @Test fun unenclosedTapFailsAndDragPansWithoutHistory() {
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)))
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true)
        assertEquals(ToolFailure.FLOOR_NOT_ENCLOSED, tap(editor, Vec2(-500.0, 900.0)).failure)
        assertTrue(editor.document.floors.isEmpty())
        assertFalse(editor.canUndo)

        val moved = click + Vec2(20.0, 0.0)
        editor.pointerDown(click, context(click))
        assertEquals(Vec2(20.0, 0.0), editor.pointerMove(moved, context(moved)).panBy)
        assertNull(editor.pointerUp(moved, context(moved)).failure)
        assertTrue(editor.document.floors.isEmpty())

        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        assertEquals(ToolFailure.FLOOR_NOT_ENCLOSED, tap(editor, click).failure)
        assertTrue(editor.document.floors.isEmpty())
    }

    @Test fun tapPanThresholdCancelAndModeSwitchKeepFloorCommands() {
        val threshold = 5.0
        fun context(point: Vec2) = PointerContext(point, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, dragThreshold = threshold)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)), idFactory = { "floor-1" })
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true, floorFill = BoardFill.WOOD)
        val original = editor.document

        // Drag out past the threshold and back: both deltas pan, no floor is committed.
        editor.pointerDown(click, context(click))
        val out = click + Vec2(20.0, 0.0)
        assertEquals(Vec2(20.0, 0.0), editor.pointerMove(out, context(out)).panBy)
        assertEquals(Vec2(-20.0, 0.0), editor.pointerMove(click, context(click)).panBy)
        assertFalse(editor.pointerUp(click, context(click)).documentChanged)
        assertEquals(original, editor.document)
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        assertFalse(editor.canUndo)

        // First move beyond the threshold pans by the full displacement, later moves incrementally.
        editor.pointerDown(click, context(click))
        val crossed = click + Vec2(6.0, 0.0)
        val further = click + Vec2(10.0, 0.0)
        assertEquals(Vec2(6.0, 0.0), editor.pointerMove(crossed, context(crossed)).panBy)
        assertEquals(Vec2(4.0, 0.0), editor.pointerMove(further, context(further)).panBy)
        assertFalse(editor.pointerUp(further, context(further)).documentChanged)
        assertEquals(original, editor.document)
        assertFalse(editor.canUndo)

        // Exactly at the threshold is still a tap and commits the original floor command.
        editor.pointerDown(click, context(click))
        val atThreshold = click + Vec2(threshold, 0.0)
        assertEquals(Vec2(0.0, 0.0), editor.pointerMove(atThreshold, context(atThreshold)).panBy)
        assertTrue(editor.pointerUp(atThreshold, context(atThreshold)).documentChanged)
        assertEquals(click + Vec2(threshold, 0.0), editor.document.floors.getValue("floor-1").anchor)
        assertTrue(editor.undo())
        assertEquals(original, editor.document)

        // Cancelled gesture does not leak into the next tap.
        editor.pointerDown(click, context(click))
        editor.pointerMove(out, context(out))
        editor.cancelPointer()
        assertFalse(editor.pointerUp(click, context(click)).documentChanged)
        assertEquals(original, editor.document)
        editor.pointerDown(click, context(click))
        assertTrue(editor.pointerUp(click, context(click)).documentChanged)
        assertEquals(click, editor.document.floors.getValue("floor-1").anchor)
        assertTrue(editor.undo())

        // Switching tools cancels an unfinished gesture without losing floor-tap behavior.
        editor.pointerDown(click, context(click))
        editor.pointerMove(out, context(out))
        editor.setTool(ToolType.SELECT)
        editor.setTool(ToolType.BOARD)
        editor.pointerDown(click, context(click))
        assertTrue(editor.pointerUp(click, context(click)).documentChanged)
        assertEquals(click, editor.document.floors.getValue("floor-1").anchor)
        assertTrue(editor.undo())
        assertEquals(original, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test fun tappingExistingFloorReplacesMaterialWithOneHistoryEntry() {
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)), idFactory = { "floor-1" })
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true, floorFill = BoardFill.WOOD)
        assertTrue(tap(editor, click).documentChanged)
        assertTrue(editor.undo())
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.redo())

        assertFalse(tap(editor, click).documentChanged)
        assertTrue(editor.undo())
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.redo())

        editor.placement = editor.placement.copy(floorFill = BoardFill.GRID)
        assertTrue(tap(editor, click).documentChanged)
        assertEquals(1, editor.document.floors.size)
        assertEquals(BoardFill.GRID, editor.document.floors.getValue("floor-1").fill)
        assertTrue(editor.undo())
        assertEquals(BoardFill.WOOD, editor.document.floors.getValue("floor-1").fill)
        assertTrue(editor.redo())
        assertEquals(BoardFill.GRID, editor.document.floors.getValue("floor-1").fill)
    }

    @Test fun floorKeepsInteriorHolesAndIsRemovedWhenItsRoomOpens() {
        val walls = rectangle() + wall("island", 1950, 2000, 2500, 2000)
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        val region = assertNotNull(editor.roomPlan().floorRegions(editor.document.floors.values).single().region)
        assertEquals(2, region.boundaries.size)
        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        assertTrue(editor.document.floors.isEmpty())
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.undo())
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        assertEquals(2, assertNotNull(editor.roomPlan().floorRegions(editor.document.floors.values).single().region).boundaries.size)
        assertTrue(editor.redo())
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.document.floors.isEmpty())
    }

    @Test fun openingAndReenclosingARoomDoesNotAutoFillTheFloorAgain() {
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.execute { it.copy(walls = it.walls + ("right" to wall("right", 4000, 0, 4000, 3000))) })
        assertTrue(editor.document.floors.isEmpty())
        assertNotNull(editor.roomPlan().at(click))
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        assertTrue(editor.undo())
        assertTrue(editor.undo())
        assertEquals(floor, editor.document.floors["floor"])
    }

    @Test fun mergingRoomsRemovesFloorInsteadOfFillingTheNeighbor() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000)
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        val left = assertNotNull(editor.roomPlan().at(click))
        val right = assertNotNull(editor.roomPlan().at(rightClick))
        assertTrue(left !== right)
        assertTrue(editor.execute { it.copy(walls = it.walls - "divider") })
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        assertTrue(editor.undo())
        assertEquals(floor, editor.document.floors["floor"])
        assertTrue(editor.roomPlan().at(rightClick) !== editor.roomPlan().at(click))
    }

    @Test fun unrelatedWallEditsKeepTheFloor() {
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        assertTrue(editor.execute { it.copy(walls = it.walls + ("extra" to wall("extra", 10000, 0, 12000, 0))) })
        assertEquals(floor, editor.document.floors["floor"])
    }

    @Test fun committingWallDragThatResizesRoomRemovesFloorAndCancelKeepsIt() {
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        editor.preview(MoveWallCommand("right", Vec2(5000.0, 0.0)))
        editor.cancelEdit()
        assertEquals(floor, editor.document.floors["floor"])
        editor.preview(MoveWallCommand("right", Vec2(5000.0, 0.0)))
        assertTrue(editor.commitEdit())
        assertTrue(editor.document.floors.isEmpty())
        assertNotNull(editor.roomPlan().at(click))
        assertTrue(editor.state.openFloorAnchors.isEmpty())
        assertTrue(editor.undo())
        assertEquals(floor, editor.document.floors["floor"])

        assertTrue(editor.preview { it.copy(walls = it.walls - "right") })
        assertTrue(editor.commitEdit())
        assertNull(editor.roomPlan().at(click))
        assertEquals(listOf(click), editor.state.openFloorAnchors)
        assertTrue(editor.undo())
        assertEquals(floor, editor.document.floors["floor"])
    }

    @Test fun smallGapsAtPartitionEndsKeepRoomsAndFloorSeparate() {
        // A divider snapped 80 mm short of the outer wall faces still closes each room.
        val walls = walls().map { it.copy(thickness = 240.0) } +
            Wall("divider", Vec2(2000.0, 200.0), Vec2(2000.0, 2800.0), 240.0)
        val plan = RoomPlan.from(walls)
        val left = assertNotNull(plan.at(click))
        val right = assertNotNull(plan.at(rightClick))
        assertTrue(left !== right)
        assertEquals(4.8576, left.areaSquareMeters, .000001)
        assertEquals(4.8576, right.areaSquareMeters, .000001)

        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id)), idFactory = { "floor-1" })
        editor.setTool(ToolType.BOARD)
        editor.placement = editor.placement.copy(boardFloor = true, floorFill = BoardFill.WOOD)
        assertTrue(tap(editor, click).documentChanged)
        val region = assertNotNull(editor.roomPlan().floorRegions(editor.document.floors.values).single().region)
        assertEquals(4.8576, region.areaSquareMeters, .000001)
        assertTrue(editor.roomPlan().at(rightClick) !== region)
    }

    @Test fun wideOpeningStillKeepsOneSharedRegion() {
        val walls = walls().map { it.copy(thickness = 240.0) } +
            Wall("divider", Vec2(2000.0, 800.0), Vec2(2000.0, 2880.0), 240.0)
        val plan = RoomPlan.from(walls)
        assertSame(plan.at(click), plan.at(rightClick))
    }

    @Test fun attachingWallOutsideDoesNotDropFloor() {
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            floors = mapOf(floor.id to floor)))
        val attached = wall("extra", 4000, 1000, 6000, 1000)
        assertTrue(editor.execute { it.copy(walls = it.walls + (attached.id to attached)) })
        assertEquals(floor, editor.document.floors["floor"])
        assertEquals(10.64, assertNotNull(editor.roomPlan().at(click)).areaSquareMeters, .000001)
    }

    @Test fun constructingEditorDropsOrphanedFloors() {
        val walls = rectangle().associateBy(Wall::id)
        val floor = Floor("floor", click, BoardFill.WOOD)
        val open = SketchEditor(SketchDocument(walls = walls - "right", floors = mapOf(floor.id to floor)))
        assertTrue(open.document.floors.isEmpty())
        val closed = SketchEditor(SketchDocument(walls = walls, floors = mapOf(floor.id to floor)))
        assertEquals(floor, closed.document.floors["floor"])
    }

    @Test fun restoreDropsFloorsWhoseRoomIsOpen() {
        val walls = rectangle().associateBy(Wall::id)
        val floor = Floor("floor", click, BoardFill.WOOD)
        val editor = SketchEditor()
        editor.restore(SketchDocument(walls = walls - "right", floors = mapOf(floor.id to floor)))
        assertTrue(editor.document.floors.isEmpty())
        editor.restore(SketchDocument(walls = walls, floors = mapOf(floor.id to floor)))
        assertEquals(floor, editor.document.floors["floor"])
    }

    @Test fun mergedRoomsKeepOnlyTheFirstFloorInTheSharedRegion() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000)
        val first = Floor("first", click, BoardFill.WOOD)
        val second = Floor("second", rightClick, BoardFill.GRID)
        val plan = RoomPlan.from(walls)
        assertEquals(listOf(true, true), plan.floorRegions(listOf(first, second)).map { it.region != null })
        val merged = RoomPlan.from(rectangle())
        val regions = merged.floorRegions(listOf(first, second))
        assertEquals(first.id, regions.first().floor.id)
        assertNotNull(regions.first().region)
        assertNull(regions.last().region)
    }

    @Test fun floorSelectionSitsBelowEntitiesAndSupportsDeleteUndoAndPersistence() {
        val floor = Floor("floor", click, BoardFill.WOOD)
        val board = Board("board", listOf(Vec2(500.0, 500.0), Vec2(1200.0, 500.0),
            Vec2(1200.0, 1200.0), Vec2(500.0, 1200.0)), BoardFill.WHITE)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            floors = mapOf(floor.id to floor), boards = mapOf(board.id to board)))
        editor.pointerDown(Vec2(800.0, 800.0), context(Vec2(800.0, 800.0)))
        editor.pointerUp(Vec2(800.0, 800.0), context(Vec2(800.0, 800.0)))
        assertEquals(Selection.Board(board.id), editor.state.selection)

        editor.pointerDown(Vec2(2000.0, 1800.0), context(Vec2(2000.0, 1800.0)))
        editor.pointerUp(Vec2(2000.0, 1800.0), context(Vec2(2000.0, 1800.0)))
        assertEquals(Selection.Floor(floor.id), editor.state.selection)

        assertTrue(editor.setFloorFill(floor.id, BoardFill.GRID))
        assertEquals(BoardFill.GRID, editor.document.floors.getValue(floor.id).fill)
        assertTrue(editor.deleteSelection())
        assertTrue(editor.document.floors.isEmpty())
        assertTrue(editor.undo())
        assertEquals(BoardFill.GRID, editor.document.floors.getValue(floor.id).fill)
        assertEquals(walls(), editor.document.walls.values.toList().filter { it.id != "island" })
        assertTrue(editor.redo())
        assertTrue(editor.undo())

        for (fill in BoardFill.entries) {
            val project = Project(ProjectManifest("test", "Example", 0),
                SketchDocument(walls = rectangle().associateBy(Wall::id),
                    floors = mapOf(floor.id to floor.copy(fill = fill))))
            val encoded = ProjectSerializer.encode(project)
            assertContains(encoded.getValue("sketch.json"), "\"floors\"")
            assertEquals(project, ProjectSerializer.decode(encoded))
        }
    }

    @Test fun floorModeIsASubmodeOfBoardToolAndSwitchingTypesDropsDrafts() {
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)), idFactory = { "floor-1" })
        editor.setTool(ToolType.BOARD)
        tap(editor, click)
        assertEquals(1, editor.state.boardPoints.size)
        assertTrue(editor.document.floors.isEmpty())

        editor.placement = editor.placement.copy(boardFloor = true, floorFill = BoardFill.GRID)
        assertTrue(editor.state.boardPoints.isEmpty())
        assertTrue(tap(editor, click).documentChanged)
        assertEquals(BoardFill.GRID, editor.document.floors.getValue("floor-1").fill)

        editor.placement = editor.placement.copy(boardFloor = false, boardShape = BoardShape.RECTANGLE)
        tap(editor, Vec2(2000.0, 1500.0))
        assertEquals(1, editor.document.floors.size)
        assertEquals(1, editor.state.boardPoints.size)
    }

    @Test fun oldProjectsWithoutFloorsRemainReadableAndUnchanged() {
        val old = Project(ProjectManifest("old", "fixture", 0))
        val encoded = ProjectSerializer.encode(old)
        assertFalse(encoded.getValue("sketch.json").contains("floors"))
        assertTrue(ProjectSerializer.decode(encoded).sketch.floors.isEmpty())
    }

    private fun rectangle() = walls()

    private fun walls() = listOf(
        wall("top", 0, 0, 4000, 0), wall("right", 4000, 0, 4000, 3000),
        wall("bottom", 4000, 3000, 0, 3000), wall("left", 0, 3000, 0, 0),
    )

    private fun wall(id: String, x1: Int, y1: Int, x2: Int, y2: Int) =
        Wall(id, Vec2(x1.toDouble(), y1.toDouble()), Vec2(x2.toDouble(), y2.toDouble()), 200.0)
}
