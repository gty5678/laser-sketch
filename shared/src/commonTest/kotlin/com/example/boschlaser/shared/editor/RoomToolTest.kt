package com.example.boschlaser.shared.editor

import com.example.boschlaser.shared.export.sketchDxf
import com.example.boschlaser.shared.geometry.RoomPlan
import com.example.boschlaser.shared.geometry.RoomPlanCache
import com.example.boschlaser.shared.geometry.Vec2
import com.example.boschlaser.shared.model.Opening
import com.example.boschlaser.shared.model.OpeningType
import com.example.boschlaser.shared.model.Project
import com.example.boschlaser.shared.model.ProjectManifest
import com.example.boschlaser.shared.model.RoomLabel
import com.example.boschlaser.shared.model.RoomUnit
import com.example.boschlaser.shared.model.SketchDocument
import com.example.boschlaser.shared.model.Wall
import com.example.boschlaser.shared.storage.ProjectSerializer
import com.example.boschlaser.shared.tool.PointerContext
import com.example.boschlaser.shared.tool.ToolFailure
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RoomToolTest {
    private val click = Vec2(1000.0, 900.0)

    @Test fun closedRoomUsesPhysicalFacesAndRejectsExteriorAndOpenWalls() {
        val walls = rectangle()
        val plan = RoomPlan.from(walls)
        val room = assertNotNull(plan.at(click))
        assertEquals(10.64, room.areaSquareMeters, .000001)
        assertEquals(13.2, room.perimeterMeters, .000001)
        assertNull(plan.at(Vec2(-500.0, 900.0)))
        assertNull(plan.at(Vec2(10.0, 900.0)))
        assertNull(RoomPlan.from(walls.dropLast(1)).at(click))
    }

    @Test fun slightlyShortPartitionStillSeparatesRoomQuantities() {
        val walls = rectangle().map { it.copy(thickness = 240.0) } +
            Wall("divider", Vec2(2000.0, 200.0), Vec2(2000.0, 2800.0), 240.0)
        val labels = listOf(RoomLabel("left", "Left", click),
            RoomLabel("right", "Right", Vec2(3000.0, 900.0)))
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            rooms = labels.associateBy(RoomLabel::id)))
        val quantities = editor.roomQuantities()
        assertEquals(2, quantities.size)
        quantities.forEach {
            assertEquals(4.8576, assertNotNull(it.region).areaSquareMeters, .000001)
            assertFalse(it.duplicate)
        }
    }

    @Test fun teeJunctionsAndInteriorWallSubtractOnlyTheirActualFootprint() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000) +
            wall("island", 500, 1500, 1000, 1500)
        val plan = RoomPlan.from(walls)
        val left = assertNotNull(plan.at(click))
        val right = assertNotNull(plan.at(Vec2(3000.0, 900.0)))
        assertEquals(4.94, left.areaSquareMeters, .000001)
        assertEquals(10.6, left.perimeterMeters, .000001)
        assertEquals(5.04, right.areaSquareMeters, .000001)
        assertNull(plan.at(Vec2(800.0, 1500.0)))
    }

    @Test fun rotatedRoomsWithAsymmetricThicknessKeepTheirPhysicalArea() {
        val walls = rectangle().mapIndexed { index, wall ->
            if (index == 1) wall.copy(thickness = 400.0) else wall
        }
        val angle = .37
        fun rotate(p: Vec2) = Vec2(
            p.x * kotlin.math.cos(angle) - p.y * kotlin.math.sin(angle),
            p.x * kotlin.math.sin(angle) + p.y * kotlin.math.cos(angle),
        )
        val rotated = walls.map { it.copy(start = rotate(it.start), end = rotate(it.end)) }
        val room = assertNotNull(RoomPlan.from(rotated).at(rotate(click)))
        assertEquals(10.36, room.areaSquareMeters, .000001)
        assertEquals(13.0, room.perimeterMeters, .000001)
    }

    @Test fun hostedDoorKeepsRoomEnclosedAndMergedRoomsCountOnce() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000)
        val door = Opening("door", "divider", 1400.0, 800.0, OpeningType.DOOR)
        val labels = listOf(RoomLabel("left", "Left", click),
            RoomLabel("right", "Right", Vec2(3000.0, 900.0)))
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            openings = mapOf(door.id to door), rooms = labels.associateBy(RoomLabel::id)))
        editor.roomQuantities().forEach {
            assertEquals(5.04, assertNotNull(it.region).areaSquareMeters, .000001)
        }
        assertTrue(editor.execute { it.copy(walls = it.walls - "divider", openings = emptyMap()) })
        val merged = editor.roomQuantities()
        assertEquals(10.64, assertNotNull(merged.first().region).areaSquareMeters, .000001)
        assertNull(merged.last().region)
        assertTrue(merged.last().duplicate)
        assertTrue(editor.undo())
        assertTrue(editor.roomQuantities().all { it.region != null })
    }

    @Test fun cachedQuantitiesFollowWallChangesAndTheCurrentLabelOrder() {
        val cache = RoomPlanCache()
        val first = RoomLabel("first", "First", click)
        val second = RoomLabel("second", "Second", Vec2(3000.0, 900.0))
        val document = SketchDocument(walls = rectangle().associateBy(Wall::id),
            rooms = listOf(first, second).associateBy(RoomLabel::id))
        val initial = cache.quantities(document)
        assertSame(initial, cache.quantities(document.copy()))
        assertEquals(first.id, initial.single { it.region != null }.label.id)

        val reordered = document.copy(rooms = listOf(second, first).associateBy(RoomLabel::id))
        assertEquals(second.id, cache.quantities(reordered).single { it.region != null }.label.id)
        val opened = reordered.copy(walls = reordered.walls - rectangle().last().id)
        assertTrue(cache.quantities(opened).all { it.region == null && !it.duplicate })
    }

    @Test fun concaveEnclosureExcludesTheExteriorNotch() {
        val walls = listOf(
            wall("a", 0, 0, 4000, 0), wall("b", 4000, 0, 4000, 1500),
            wall("c", 4000, 1500, 2200, 1500), wall("d", 2200, 1500, 2200, 3000),
            wall("e", 2200, 3000, 0, 3000), wall("f", 0, 3000, 0, 0),
        )
        val plan = RoomPlan.from(walls)
        val region = assertNotNull(plan.at(click))
        assertEquals(7.94, region.areaSquareMeters, .000001)
        assertEquals(13.2, region.perimeterMeters, .000001)
        assertNull(plan.at(Vec2(3000.0, 2100.0)))
    }

    @Test fun tapPlacesDefaultLabelAndRoundTripsWithHistory() {
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id)),
            roomDefaultName = { "房间$it" }) { "room-1" }
        editor.setTool(ToolType.ROOM)
        val context = PointerContext(click, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0)
        editor.pointerDown(click, context)
        val placed = editor.pointerUp(click, context)
        assertTrue(placed.documentChanged)
        assertNull(placed.editRoom)
        assertEquals("房间1", editor.roomQuantities().single().label.name)

        editor.pointerDown(click, context)
        val existing = editor.pointerUp(click, context)
        assertFalse(existing.documentChanged)
        assertEquals("房间1", assertNotNull(existing.editRoom?.label).name)
        assertFalse(editor.saveRoom(assertNotNull(existing.editRoom), " "))
        val project = Project(ProjectManifest("test", "Example", 0), editor.document)
        val restored = ProjectSerializer.decode(ProjectSerializer.encode(project))
        assertEquals(project, restored)
        assertContains(sketchDxf(restored.sketch), "ROOMS")
        assertContains(sketchDxf(restored.sketch), "10.64")
        assertTrue(editor.undo())
        assertTrue(editor.roomQuantities().isEmpty())
        assertTrue(editor.redo())
        assertEquals("房间1", editor.roomQuantities().single().label.name)
        val right = editor.document.walls.getValue("right")
        assertTrue(editor.execute { current -> current.copy(walls = current.walls + (right.id to right.copy(thickness = 400.0))) })
        assertEquals(10.36, assertNotNull(editor.roomQuantities().single().region).areaSquareMeters, .000001)
        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        assertNull(editor.roomQuantities().single().region)
        assertTrue(editor.undo())
        val editable = assertNotNull(editor.roomAt(click))
        assertTrue(editor.saveRoom(editable, "Bedroom"))
        assertTrue(editor.deleteRoom("room-1"))
        assertTrue(editor.undo())
        assertEquals("Bedroom", editor.roomQuantities().single().label.name)
    }

    @Test fun roomPropertiesConvertQuantitiesAndPersistAsOneUndoableChange() {
        val label = RoomLabel("room", "Room 1", click)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            rooms = mapOf(label.id to label)))
        editor.selectRoom(label.id)
        val original = assertNotNull(editor.selectedRoom())
        assertEquals(RoomUnit.METERS, original.label?.unit)
        assertFalse(editor.saveRoom(original, " ", RoomUnit.CENTIMETERS))
        assertFalse(editor.canUndo)
        assertTrue(editor.saveRoom(original, "Study", RoomUnit.CENTIMETERS))
        val updated = assertNotNull(editor.selectedRoom())
        assertEquals(label.copy(name = "Study", unit = RoomUnit.CENTIMETERS), updated.label)
        assertEquals(original.region, updated.region)
        val region = assertNotNull(updated.region)
        assertEquals(106400.0, RoomUnit.CENTIMETERS.area(region.areaSquareMeters), .000001)
        assertEquals(1320.0, RoomUnit.CENTIMETERS.length(region.perimeterMeters), .000001)
        assertEquals(10640000.0, RoomUnit.MILLIMETERS.area(region.areaSquareMeters), .000001)
        assertEquals(13200.0, RoomUnit.MILLIMETERS.length(region.perimeterMeters), .000001)
        val project = Project(ProjectManifest("test", "Example", 0), editor.document)
        assertEquals(project, ProjectSerializer.decode(ProjectSerializer.encode(project)))
        assertContains(sketchDxf(project.sketch), "Study - 106400.00 cm\\U+00B2 / 1320.00 cm")
        assertTrue(editor.undo())
        assertEquals(label, editor.document.rooms[label.id])
        assertFalse(editor.canUndo)
        assertTrue(editor.redo())
        assertEquals(updated.label, editor.document.rooms[label.id])
    }

    @Test fun roomToolCanOpenPropertiesFromAnUnenclosedLabelHit() {
        val label = RoomLabel("room", "Room 1", click)
        val editor = SketchEditor(SketchDocument(rooms = mapOf(label.id to label)))
        editor.setTool(ToolType.ROOM)
        val context = PointerContext(click, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0)
        editor.pointerDown(click, context)
        val update = editor.pointerUp(click, context.copy(roomLabelId = label.id))
        assertEquals(label, update.editRoom?.label)
        assertNull(update.editRoom?.region)
        assertNull(update.failure)
        assertFalse(editor.canUndo)
    }

    @Test fun defaultNamesSkipExistingLabelsInTheProject() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000)
        val open = RoomLabel("open", "房间2", Vec2(-500.0, -500.0))
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            rooms = mapOf(open.id to open)), roomDefaultName = { "房间$it" })
        editor.setTool(ToolType.ROOM)
        val right = Vec2(3000.0, 900.0)
        for (point in listOf(click, right)) {
            val context = PointerContext(point, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0)
            editor.pointerDown(point, context)
            assertTrue(editor.pointerUp(point, context).documentChanged)
        }
        assertEquals("房间1", editor.roomAt(click)?.label?.name)
        assertEquals("房间3", editor.roomAt(right)?.label?.name)
        assertEquals(open, editor.document.rooms[open.id])
    }

    @Test fun dragPansAndUnenclosedTapHasNoHistory() {
        val editor = SketchEditor()
        editor.setTool(ToolType.ROOM)
        val context = PointerContext(click, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0)
        val moved = click + Vec2(20.0, 0.0)
        editor.pointerDown(click, context)
        assertEquals(Vec2(20.0, 0.0), editor.pointerMove(moved, context.copy(screenPoint = moved)).panBy)
        assertNull(editor.pointerUp(moved, context.copy(screenPoint = moved)).editRoom)
        editor.pointerDown(click, context)
        assertEquals(ToolFailure.ROOM_NOT_ENCLOSED, editor.pointerUp(click, context).failure)
        assertFalse(editor.canUndo)
    }

    @Test fun tapPanThresholdCancelAndModeSwitchKeepRoomCommands() {
        val threshold = 5.0
        fun context(point: Vec2) = PointerContext(point, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, dragThreshold = threshold)
        val walls = rectangle().associateBy(Wall::id)
        val editor = SketchEditor(SketchDocument(walls = walls), roomDefaultName = { "房间$it" }) { "room-1" }
        editor.setTool(ToolType.ROOM)
        val original = editor.document

        // Drag out past the threshold and back: both deltas pan, no tap is committed.
        editor.pointerDown(click, context(click))
        val out = click + Vec2(20.0, 0.0)
        assertEquals(Vec2(20.0, 0.0), editor.pointerMove(out, context(out)).panBy)
        assertEquals(Vec2(-20.0, 0.0), editor.pointerMove(click, context(click)).panBy)
        val returned = editor.pointerUp(click, context(click))
        assertFalse(returned.documentChanged)
        assertNull(returned.editRoom)
        assertEquals(original, editor.document)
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

        // Exactly at the threshold is still a tap and commits the original room command.
        editor.pointerDown(click, context(click))
        val atThreshold = click + Vec2(threshold, 0.0)
        assertEquals(Vec2(0.0, 0.0), editor.pointerMove(atThreshold, context(atThreshold)).panBy)
        assertTrue(editor.pointerUp(atThreshold, context(atThreshold)).documentChanged)
        assertEquals("房间1", editor.roomQuantities().single().label.name)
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
        assertEquals("房间1", editor.roomQuantities().single().label.name)
        assertTrue(editor.undo())

        // Switching tools cancels an unfinished gesture without losing room-tap behavior.
        editor.pointerDown(click, context(click))
        editor.pointerMove(out, context(out))
        editor.setTool(ToolType.SELECT)
        editor.setTool(ToolType.ROOM)
        editor.pointerDown(click, context(click))
        assertTrue(editor.pointerUp(click, context(click)).documentChanged)
        assertEquals("房间1", editor.roomQuantities().single().label.name)
        assertTrue(editor.undo())
        assertEquals(original, editor.document)
        assertFalse(editor.canUndo)
    }

    @Test fun selectModeTapsLabelRenamesAndClearsOnOtherTap() {
        val label = RoomLabel("room", "Bedroom", click)
        val editor = SketchEditor(SketchDocument(walls = rectangle().associateBy(Wall::id),
            rooms = mapOf(label.id to label)))
        val context = PointerContext(click, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0)
        val hit = context.copy(roomLabelId = label.id)
        val far = click + Vec2(20.0, 0.0)
        editor.pointerDown(click, hit)
        assertEquals(Vec2(20.0, 0.0), editor.pointerMove(far, context.copy(screenPoint = far)).panBy)
        editor.pointerUp(far, context.copy(screenPoint = far))
        assertNull(editor.selectedRoom())

        editor.pointerDown(click, hit)
        editor.pointerUp(click, context)
        assertEquals(label, editor.selectedRoom()?.label)
        assertFalse(editor.canUndo)

        editor.pointerDown(click, hit)
        editor.cancelPointer()
        assertEquals(label, editor.selectedRoom()?.label)
        assertTrue(editor.saveRoom(assertNotNull(editor.selectedRoom()), "Study"))
        assertEquals("Study", editor.selectedRoom()?.label?.name)

        val outside = Vec2(-500.0, -500.0)
        editor.pointerDown(outside, context.copy(screenPoint = outside))
        editor.pointerUp(outside, context.copy(screenPoint = outside))
        assertNull(editor.selectedRoom())
    }

    @Test fun deleteSelectionRemovesSelectedRoomAndIsUndoable() {
        val label = RoomLabel("room", "Bedroom", click)
        val walls = rectangle()
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            rooms = mapOf(label.id to label)))
        assertFalse(editor.deleteSelection())
        editor.selectRoom(label.id)
        assertTrue(editor.deleteSelection())
        assertTrue(editor.document.rooms.isEmpty())
        assertEquals(walls, editor.document.walls.values.toList())
        assertNull(editor.selectedRoom())
        assertTrue(editor.undo())
        assertEquals(label, editor.document.rooms[label.id])
        assertTrue(editor.redo())
        assertTrue(editor.document.rooms.isEmpty())
    }

    @Test fun openRoomStaysEditableAndRecoversWhenWallReturns() {
        val document = SketchDocument(walls = rectangle().associateBy(Wall::id))
        val label = RoomLabel("room", "Bedroom", click)
        val editor = SketchEditor(document.copy(rooms = mapOf(label.id to label)))
        assertTrue(editor.execute { it.copy(walls = it.walls - "right") })
        val open = editor.roomQuantities().single()
        assertNull(open.region)
        assertFalse(open.duplicate)
        assertEquals(label, open.label)

        val pointer = PointerContext(click, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, roomLabelId = label.id)
        editor.pointerDown(click, pointer)
        editor.pointerUp(click, pointer)
        assertTrue(editor.saveRoom(assertNotNull(editor.selectedRoom()), "Study"))
        assertTrue(editor.execute { it.copy(walls = document.walls) })
        val recovered = editor.roomQuantities().single()
        assertEquals("Study", recovered.label.name)
        assertEquals(10.64, assertNotNull(recovered.region).areaSquareMeters, .000001)
    }

    @Test fun selectedLabelDragKeepsOffsetAndRegionWithOneUndo() {
        val walls = rectangle() + wall("divider", 2000, 0, 2000, 3000)
        val room = RoomLabel("room", "Bedroom", click)
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            rooms = mapOf(room.id to room)))
        val down = click + Vec2(130.0, 20.0)
        val context = PointerContext(down, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, roomLabelId = room.id)
        editor.pointerDown(down, context)
        editor.pointerUp(down, context)

        val moved = down + Vec2(200.0, 300.0)
        val acrossDivider = down + Vec2(1700.0, 300.0)
        val movedRoom = room.copy(anchor = click + Vec2(200.0, 300.0))
        editor.pointerDown(down, context)
        val update = editor.pointerMove(moved, context.copy(screenPoint = moved))
        assertEquals(Vec2(0.0, 0.0), update.panBy)
        assertEquals(movedRoom, editor.renderDocument.rooms[room.id])
        assertEquals(room, editor.document.rooms[room.id])
        editor.interruptPointerForViewportChange()
        assertEquals(room, editor.renderDocument.rooms[room.id])
        assertFalse(editor.canUndo)

        editor.pointerDown(down, context)
        editor.pointerMove(moved, context.copy(screenPoint = moved))
        val result = editor.pointerUp(acrossDivider, context.copy(screenPoint = acrossDivider))
        assertTrue(result.documentChanged)
        assertEquals(movedRoom, editor.selectedRoom()?.label)
        assertEquals(5.04, assertNotNull(editor.selectedRoom()?.region).areaSquareMeters, .000001)
        assertTrue(editor.undo())
        assertEquals(room, editor.document.rooms[room.id])
        assertFalse(editor.canUndo)
        assertTrue(editor.redo())
        val project = Project(ProjectManifest("test", "Example", 0), editor.document)
        assertEquals(movedRoom, ProjectSerializer.decode(ProjectSerializer.encode(project)).sketch.rooms[room.id])
    }

    @Test fun unclosedLabelCanBeDraggedIntoAnEnclosedRoom() {
        val open = rectangle().filter { it.id != "right" }
        val closed = listOf(
            wall("a", 6000, 0, 9000, 0), wall("b", 9000, 0, 9000, 3000),
            wall("c", 9000, 3000, 6000, 3000), wall("d", 6000, 3000, 6000, 0),
        )
        val room = RoomLabel("room", "Bedroom", click)
        val editor = SketchEditor(SketchDocument(walls = (open + closed).associateBy(Wall::id),
            rooms = mapOf(room.id to room)))
        assertNull(editor.roomQuantities().single().region)
        val down = click + Vec2(30.0, 20.0)
        val context = PointerContext(down, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, roomLabelId = room.id)
        editor.pointerDown(down, context)
        editor.pointerUp(down, context)
        assertNotNull(editor.selectedRoom())

        val target = Vec2(7500.0, 1500.0)
        val up = down + (target - click)
        editor.pointerDown(down, context)
        editor.pointerMove(up, context.copy(screenPoint = up))
        assertEquals(target, editor.renderDocument.rooms[room.id]?.anchor)
        val result = editor.pointerUp(up, context.copy(screenPoint = up))
        assertTrue(result.documentChanged)
        assertEquals(target, editor.document.rooms[room.id]?.anchor)
        assertEquals(7.84, assertNotNull(editor.selectedRoom()?.region).areaSquareMeters, .000001)
        assertTrue(editor.undo())
        assertEquals(room, editor.document.rooms[room.id])
        assertNull(editor.roomQuantities().single().region)
    }

    @Test fun closedLabelCannotLeaveItsRegion() {
        val walls = rectangle()
        val room = RoomLabel("room", "Bedroom", click)
        val editor = SketchEditor(SketchDocument(walls = walls.associateBy(Wall::id),
            rooms = mapOf(room.id to room)))
        val context = PointerContext(click, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, roomLabelId = room.id)
        editor.pointerDown(click, context)
        editor.pointerUp(click, context)
        val inside = click + Vec2(200.0, 200.0)
        val outside = click + Vec2(-5000.0, 0.0)
        editor.pointerDown(click, context)
        editor.pointerMove(inside, context.copy(screenPoint = inside))
        editor.pointerMove(outside, context.copy(screenPoint = outside))
        assertEquals(click + Vec2(200.0, 200.0), editor.renderDocument.rooms[room.id]?.anchor)
        val result = editor.pointerUp(outside, context.copy(screenPoint = outside))
        assertTrue(result.documentChanged)
        assertEquals(click + Vec2(200.0, 200.0), editor.document.rooms[room.id]?.anchor)
        assertNotNull(editor.selectedRoom()?.region)
    }

    @Test fun diagonalArmsStopAtFirstBoundaryIncludingWallIslands() {
        val anchor = Vec2(1500.0, 1500.0)
        val plan = RoomPlan.from(rectangle() + wall("island", 1950, 2000, 2500, 2000))
        val region = assertNotNull(plan.at(anchor))
        assertEquals(2, region.boundaries.size)
        assertEquals(listOf(Vec2(100.0, 100.0), Vec2(2900.0, 100.0),
            Vec2(1950.0, 1950.0), Vec2(100.0, 2900.0)), region.diagonalEnds(anchor))
    }

    private fun rectangle() = listOf(
        wall("top", 0, 0, 4000, 0), wall("right", 4000, 0, 4000, 3000),
        wall("bottom", 4000, 3000, 0, 3000), wall("left", 0, 3000, 0, 0),
    )

    private fun wall(id: String, x1: Int, y1: Int, x2: Int, y2: Int) =
        Wall(id, Vec2(x1.toDouble(), y1.toDouble()), Vec2(x2.toDouble(), y2.toDouble()), 200.0)
}
